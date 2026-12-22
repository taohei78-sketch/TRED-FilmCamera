// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Base64
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.DateStampStyle
import app.spektracam.model.DynamicRangeLevel
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRebateStyle
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Shareable TRED Film Recipe Code (`TRED1:...`) & Museum Darkroom Recipe Card Poster Generator (v2.8.0).
 * Users can copy a compact share code or export a 4:5 editorial darkroom recipe card for Xiaohongshu / QQ groups,
 * and anyone pasting the text back into TRED restores the exact film stock, paper, Kelvin WB, grain, halation & borders!
 */
object RecipeShareCodec {

    private const val PREFIX = "TRED1:"
    private val TOKEN_REGEX = Regex("""TRED1:[A-Za-z0-9_\-+=]+""")

    data class DecodedRecipe(
        val recipe: FilmRecipe,
        val label: String
    )

    fun encodeToken(recipe: FilmRecipe, stockName: String): String {
        val obj = JSONObject().apply {
            put("v", 1)
            put("n", stockName.take(36))
            put("s", recipe.stockUid)
            put("p", recipe.paperId)
            put("e", (recipe.exposureEv * 100f).roundToInt() / 100.0)
            put("w", (recipe.warmth * 100f).roundToInt() / 100.0)
            put("t", (recipe.tint * 100f).roundToInt() / 100.0)
            put("g", (recipe.grainAmount * 100f).roundToInt() / 100.0)
            put("h", (recipe.halationAmount * 100f).roundToInt() / 100.0)
            put("f", (recipe.filmStrength * 100f).roundToInt() / 100.0)
            put("gt", recipe.gate.id)
            put("rb", recipe.activeRebateStyle.id)
            put("wb", recipe.whiteBorderEnabled)
            put("wbe", recipe.whiteBorderExifEnabled)
            if (recipe.whiteBorderSignature.isNotBlank()) put("wbs", recipe.whiteBorderSignature.take(28))
            put("wbm", recipe.whiteBorderExifMask)
            put("ds", recipe.dateStampStyle.id)
            put("se", recipe.smartExposureEnabled)
            put("dr", recipe.dynamicRangeLevel.tierIndex)
        }
        val b64 = Base64.encodeToString(
            obj.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "$PREFIX$b64"
    }

    fun buildShareSnippet(recipe: FilmRecipe, stockName: String): String {
        val token = encodeToken(recipe, stockName)
        return "[TRED Film Recipe · $stockName]\n" +
            "White Balance ${recipe.approxKelvin()}K · Exposure %+.1fEV · Grain ${(recipe.grainAmount * 100).roundToInt()}%% · Halation ${(recipe.halationAmount * 100).roundToInt()}%%\n"
                .format(recipe.exposureEv) +
            "$token\n" +
            "Copy this whole message, open TRED → Darkroom Recipe → “Import Code” to recreate the same look in one tap"
    }

    fun decodeFromText(rawText: String, baseRecipe: FilmRecipe = FilmRecipe()): DecodedRecipe? {
        val match = TOKEN_REGEX.find(rawText.trim()) ?: return null
        val payload = match.value.removePrefix(PREFIX)
        return try {
            val jsonBytes = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP)
            val o = JSONObject(String(jsonBytes, Charsets.UTF_8))
            val stockUid = o.optString("s", "").ifBlank { return null }
            val paperId = o.optString("p", baseRecipe.paperId)
            val gateId = o.optString("gt", baseRecipe.gate.id)
            val gate = FilmGate.entries.firstOrNull { it.id == gateId } ?: baseRecipe.gate
            val rbId = o.optString("rb", FilmRebateStyle.OFF.id)
            val rebateStyle = FilmRebateStyle.entries.firstOrNull { it.id == rbId } ?: FilmRebateStyle.OFF
            val wb = o.optBoolean("wb", false)
            val wbe = o.optBoolean("wbe", false)
            val dsId = o.optString("ds", DateStampStyle.OFF.id)
            val dateStamp = DateStampStyle.entries.firstOrNull { it.id == dsId } ?: DateStampStyle.OFF
            val drTier = o.optInt("dr", DynamicRangeLevel.STANDARD.tierIndex)
            val drLevel = DynamicRangeLevel.entries.firstOrNull { it.tierIndex == drTier } ?: DynamicRangeLevel.STANDARD

            val decoded = baseRecipe.copy(
                stockUid = stockUid,
                paperId = paperId,
                exposureEv = o.optDouble("e", 0.0).toFloat().coerceIn(-2f, 2f),
                warmth = o.optDouble("w", 0.0).toFloat().coerceIn(-1f, 1f),
                tint = o.optDouble("t", 0.0).toFloat().coerceIn(-1f, 1f),
                grainAmount = o.optDouble("g", 0.45).toFloat().coerceIn(0f, 1f),
                halationAmount = o.optDouble("h", 0.25).toFloat().coerceIn(0f, 1f),
                filmStrength = o.optDouble("f", 1.0).toFloat().coerceIn(0f, 1f),
                gate = gate,
                whiteBorderEnabled = wb,
                whiteBorderExifEnabled = wbe,
                whiteBorderSignature = o.optString("wbs", baseRecipe.whiteBorderSignature).take(28),
                whiteBorderExifMask = o.optInt("wbm", baseRecipe.whiteBorderExifMask),
                rebateStyle = if (wb) FilmRebateStyle.OFF else rebateStyle,
                rebateEnabled = !wb && rebateStyle != FilmRebateStyle.OFF,
                dateStampStyle = dateStamp,
                smartExposureEnabled = o.optBoolean("se", true),
                dynamicRangeLevel = drLevel,
                captureMode = baseRecipe.captureMode
            )
            DecodedRecipe(
                recipe = decoded,
                label = o.optString("n", stockUid).ifBlank { stockUid }
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Generates a 1080×1350 (4:5) museum-grade Darkroom Recipe Poster Card ready for sharing!
     */
    fun renderRecipeCardBitmap(
        recipe: FilmRecipe,
        stock: FilmStock?,
        paperName: String
    ): Bitmap {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val accentInt = (stock?.accentColorHex?.toInt() ?: 0xFFE8B84B.toInt()) or (0xFF shl 24)
        val stockName = stock?.name ?: "TRED Film"
        val engineLabel = stock?.engine?.displayName ?: "Darkroom Film"
        val token = encodeToken(recipe, stockName)

        // 1) Matte Obsidian Background + subtle top ambient warmth
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(Color.rgb(18, 18, 22), Color.rgb(10, 10, 13), Color.rgb(8, 8, 10)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // 2) Authentic 35mm Left Film Sprocket Rail Strip
        val railW = 92f
        val railPaint = Paint().apply { color = Color.rgb(7, 7, 9) }
        c.drawRect(0f, 0f, railW, h.toFloat(), railPaint)
        val railLine = Paint().apply {
            color = Color.argb(38, 255, 255, 255)
            strokeWidth = 1.5f
        }
        c.drawLine(railW, 0f, railW, h.toFloat(), railLine)

        val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 26, 31) }
        val holeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        var hy = 52f
        while (hy < h - 60f) {
            val rect = RectF(24f, hy, 68f, hy + 34f)
            c.drawRoundRect(rect, 7f, 7f, holePaint)
            c.drawRoundRect(rect, 7f, 7f, holeStroke)
            hy += 72f
        }

        val leftX = railW + 58f
        val rightX = w - 62f
        val contentW = rightX - leftX

        // 3) Header Brand Bar
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(232, 184, 75)
            textSize = 26f
            letterSpacing = 0.16f
        }
        c.drawText("TRED · FILM RECIPE CARD", leftX, 108f, monoPaint)

        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = Color.rgb(132, 132, 144)
            textSize = 22f
            textAlign = Paint.Align.RIGHT
        }
        c.drawText(dateStr, rightX, 108f, datePaint)

        // Accent film stripe bar
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentInt }
        c.drawRoundRect(RectF(leftX, 142f, leftX + 116f, 150f), 4f, 4f, accentPaint)

        // 4) Hero Film Stock Title
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            color = Color.rgb(245, 243, 238)
            textSize = if (stockName.length > 18) 54f else 66f
        }
        c.drawText(stockName.take(26), leftX, 240f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            color = Color.rgb(156, 156, 168)
            textSize = 28f
        }
        c.drawText("${stock?.brand ?: "TRED"} · $engineLabel · ${recipe.gate.label}", leftX, 292f, subPaint)

        // Hairline divider
        val divPaint = Paint().apply {
            color = Color.argb(34, 255, 255, 255)
            strokeWidth = 1.5f
        }
        c.drawLine(leftX, 340f, rightX, 340f, divPaint)

        // 5) 2-Column Editorial Optical Spec Grid
        val specs = listOf(
            "Photo Paper / Texture" to paperName.take(18),
            "Aspect Ratio" to recipe.gate.label,
            "White Balance / Tint" to "${recipe.approxKelvin()}K · T %+.0f".format(recipe.tint * 100f),
            "Darkroom Exposure" to "%+.1f EV".format(recipe.exposureEv),
            "Film Strength" to "${(recipe.filmStrength * 100).roundToInt()}%",
            "Highlight Protect A" to if (recipe.smartExposureEnabled) "On · ${recipe.dynamicRangeLevel.label}" else "Off",
            "Border Style" to when {
                recipe.whiteBorderEnabled && recipe.whiteBorderExifEnabled -> "Gallery White Border + Plate"
                recipe.whiteBorderEnabled -> "Auto Gallery White Border"
                recipe.activeRebateStyle != FilmRebateStyle.OFF -> recipe.activeRebateStyle.label
                else -> "No Border"
            },
            "Date Stamp" to recipe.dateStampStyle.label
        )

        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 20, 25) }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(26, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(138, 138, 150)
            textSize = 22f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            color = Color.rgb(240, 238, 232)
            textSize = 27f
        }

        val colGap = 20f
        val cellW = (contentW - colGap) * 0.5f
        val cellH = 104f
        val startY = 376f
        specs.forEachIndexed { idx, (k, v) ->
            val col = idx % 2
            val row = idx / 2
            val cx = leftX + col * (cellW + colGap)
            val cy = startY + row * (cellH + 18f)
            val box = RectF(cx, cy, cx + cellW, cy + cellH)
            c.drawRoundRect(box, 16f, 16f, cardBg)
            c.drawRoundRect(box, 16f, 16f, cardStroke)
            c.drawText(k, cx + 22f, cy + 40f, keyPaint)
            c.drawText(v, cx + 22f, cy + 80f, valPaint)
        }

        // 6) Visual Film Texture Bars (Grain & Halation)
        val barSectionY = 890f
        drawTextureMeter(c, leftX, barSectionY, contentW, "SILVER GRAIN", recipe.grainAmount, Color.rgb(232, 184, 75))
        drawTextureMeter(c, leftX, barSectionY + 88f, contentW, "RED-ORANGE HALATION", recipe.halationAmount, Color.rgb(232, 102, 74))

        // 7) Bottom Share Token Panel
        val tokTop = 1088f
        val tokBox = RectF(leftX, tokTop, rightX, 1272f)
        c.drawRoundRect(tokBox, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 21, 18) })
        c.drawRoundRect(
            tokBox, 18f, 18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 232, 184, 75)
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
        )
        val tokHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(232, 184, 75)
            textSize = 21f
        }
        c.drawText("RECIPE CODE · Open TRED “Darkroom Recipe → Import Code” to recreate", leftX + 24f, tokTop + 44f, tokHeader)

        val tokPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = Color.rgb(206, 204, 198)
            textSize = 18f
        }
        val line1 = token.take(48)
        val line2 = token.drop(48).take(48)
        val line3 = token.drop(96).take(48)
        c.drawText(line1, leftX + 24f, tokTop + 86f, tokPaint)
        if (line2.isNotEmpty()) c.drawText(line2, leftX + 24f, tokTop + 116f, tokPaint)
        if (line3.isNotEmpty()) c.drawText(line3, leftX + 24f, tokTop + 146f, tokPaint)

        return bmp
    }

    private fun drawTextureMeter(
        c: Canvas,
        x: Float,
        y: Float,
        w: Float,
        label: String,
        fraction: Float,
        barColor: Int
    ) {
        val lbl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(176, 176, 186)
            textSize = 22f
        }
        val pct = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = barColor
            textSize = 24f
            textAlign = Paint.Align.RIGHT
        }
        c.drawText(label, x, y + 22f, lbl)
        c.drawText("${(fraction.coerceIn(0f, 1f) * 100f).roundToInt()}%", x + w, y + 22f, pct)

        val track = RectF(x, y + 40f, x + w, y + 54f)
        c.drawRoundRect(track, 7f, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 36) })
        val fillW = (w * fraction.coerceIn(0.02f, 1f)).coerceAtLeast(16f)
        c.drawRoundRect(
            RectF(x, y + 40f, x + fillW, y + 54f),
            7f, 7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor }
        )
    }
}
