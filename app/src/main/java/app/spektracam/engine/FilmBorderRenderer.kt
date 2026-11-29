// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import app.spektracam.model.DateStampStyle
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRebateStyle
import app.spektracam.model.FilmRecipe
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-speed zero-closure 3D LUT direct developer + auto-best dynamic range enhancer
 * + film gate cropper + authentic film rebate border & quartz date stamp renderer.
 */
object FilmBorderRenderer {

    private const val MAX_FAST_EDGE = 3072

    /**
     * One-Tap Direct Mode developer:
     * 1) Scales safely to <= 3072px long edge for crisp quality & blazing speed on all OEM phones
     * 2) Automatically balances exposure/shadows/highlights when [smartDrAmount] > 0
     * 3) Applies the real physics-baked 17x17x17 3D LUT with flat zero-allocation trilinear loop
     * 4) Optionally adds subtle silver grain, film rebate sprocket border, and quartz date stamp
     */
    fun applyLutFast(
        source: Bitmap,
        lut: ByteArray,
        lutSize: Int,
        strength: Float,
        grainAmount: Float,
        smartDrAmount: Float = 0f,
        gate: FilmGate,
        rebateEnabled: Boolean,
        rebateStyle: FilmRebateStyle = if (rebateEnabled) FilmRebateStyle.KODAK_35MM else FilmRebateStyle.OFF,
        whiteBorderEnabled: Boolean = false,
        whiteBorderExifEnabled: Boolean = false,
        whiteBorderSignature: String = "",
        whiteBorderExifMask: Int = FilmRecipe.EXIF_PLATE_DEFAULT,
        exifCaption: String = "",
        dateStampStyle: DateStampStyle,
        stockLabel: String,
        frameNumber: Int,
        digitalZoomCrop: Float = 1.0f
    ): Bitmap {
        val croppedRaw = cropToGate(source, gate, digitalZoomCrop)
        val longEdge = max(croppedRaw.width, croppedRaw.height)
        val cropped = if (longEdge > MAX_FAST_EDGE) {
            val scale = MAX_FAST_EDGE.toFloat() / longEdge.toFloat()
            val scaled = Bitmap.createScaledBitmap(
                croppedRaw,
                (croppedRaw.width * scale).roundToInt().coerceAtLeast(1),
                (croppedRaw.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
            if (croppedRaw !== source) croppedRaw.recycle()
            scaled
        } else {
            croppedRaw
        }

        val w = cropped.width
        val h = cropped.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        val maxIdx = (lutSize - 1).toFloat()
        val lutLast = lutSize - 1
        val strideG = lutSize * 3
        val strideB = lutSize * lutSize * 3
        val s = strength.coerceIn(0f, 1f)
        val invS = 1f - s
        val grainAmp = grainAmount * 13f
        var rng = (System.nanoTime().toInt() xor 0x5DEECE66)

        // Quick 32x32 auto-exposure analysis for One-Tap Auto-Best mode:
        // gently lifts severely underexposed scenes while preserving dark moody intent.
        var autoGain = 1.0f
        if (smartDrAmount > 0.05f) {
            var sumLuma = 0.0
            var count = 0
            val stepX = max(1, w / 32)
            val stepY = max(1, h / 32)
            var y = stepY / 2
            while (y < h) {
                var x = stepX / 2
                while (x < w) {
                    val px = cropped.getPixel(x, y)
                    val l = 0.299 * ((px shr 16) and 0xFF) + 0.587 * ((px shr 8) and 0xFF) + 0.114 * (px and 0xFF)
                    sumLuma += l / 255.0
                    count++
                    x += stepX
                }
                y += stepY
            }
            val meanLuma = if (count > 0) (sumLuma / count).toFloat() else 0.45f
            if (meanLuma in 0.06f..0.34f) {
                autoGain = (0.38f / meanLuma).coerceIn(1.0f, 1.48f)
            } else if (meanLuma > 0.74f) {
                autoGain = (0.68f / meanLuma).coerceIn(0.76f, 1.0f)
            }
        }

        for (y in 0 until h) {
            cropped.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                var orF = (((p shr 16) and 0xFF) * (1f / 255f) * autoGain).coerceIn(0f, 1f)
                var ogF = (((p shr 8) and 0xFF) * (1f / 255f) * autoGain).coerceIn(0f, 1f)
                var obF = ((p and 0xFF) * (1f / 255f) * autoGain).coerceIn(0f, 1f)

                if (smartDrAmount > 0.01f) {
                    val luma = (0.299f * orF + 0.587f * ogF + 0.114f * obF).coerceIn(0f, 1f)
                    val invL = 1f - luma
                    val shadowLift = invL * invL * 0.23f * smartDrAmount
                    val hiT = ((luma - 0.66f) * (1f / 0.34f)).coerceIn(0f, 1f)
                    val hiCompress = (hiT * hiT * (3f - 2f * hiT)) * 0.16f * smartDrAmount
                    val target = (luma + shadowLift - hiCompress).coerceIn(0f, 1f)
                    val ratio = if (luma > 0.002f) target / luma else 1f
                    val mixRatio = 0.15f + 0.85f * ratio
                    orF = (orF * mixRatio).coerceIn(0f, 1f)
                    ogF = (ogF * mixRatio).coerceIn(0f, 1f)
                    obF = (obF * mixRatio).coerceIn(0f, 1f)
                }

                val rf = orF * maxIdx
                val gf = ogF * maxIdx
                val bf = obF * maxIdx

                val r0 = rf.toInt().coerceIn(0, lutLast)
                val g0 = gf.toInt().coerceIn(0, lutLast)
                val b0 = bf.toInt().coerceIn(0, lutLast)
                val r1 = if (r0 < lutLast) r0 + 1 else lutLast
                val g1 = if (g0 < lutLast) g0 + 1 else lutLast
                val b1 = if (b0 < lutLast) b0 + 1 else lutLast

                val dr = rf - r0
                val dg = gf - g0
                val db = bf - b0

                val i000 = b0 * strideB + g0 * strideG + r0 * 3
                val i100 = b0 * strideB + g0 * strideG + r1 * 3
                val i010 = b0 * strideB + g1 * strideG + r0 * 3
                val i110 = b0 * strideB + g1 * strideG + r1 * 3
                val i001 = b1 * strideB + g0 * strideG + r0 * 3
                val i101 = b1 * strideB + g0 * strideG + r1 * 3
                val i011 = b1 * strideB + g1 * strideG + r0 * 3
                val i111 = b1 * strideB + g1 * strideG + r1 * 3

                // R channel
                val r00 = (lut[i000].toInt() and 0xFF) + ((lut[i100].toInt() and 0xFF) - (lut[i000].toInt() and 0xFF)) * dr
                val r10 = (lut[i010].toInt() and 0xFF) + ((lut[i110].toInt() and 0xFF) - (lut[i010].toInt() and 0xFF)) * dr
                val r01 = (lut[i001].toInt() and 0xFF) + ((lut[i101].toInt() and 0xFF) - (lut[i001].toInt() and 0xFF)) * dr
                val r11 = (lut[i011].toInt() and 0xFF) + ((lut[i111].toInt() and 0xFF) - (lut[i011].toInt() and 0xFF)) * dr
                val lr = (r00 + (r10 - r00) * dg) + ((r01 + (r11 - r01) * dg) - (r00 + (r10 - r00) * dg)) * db

                // G channel
                val g00 = (lut[i000 + 1].toInt() and 0xFF) + ((lut[i100 + 1].toInt() and 0xFF) - (lut[i000 + 1].toInt() and 0xFF)) * dr
                val g10 = (lut[i010 + 1].toInt() and 0xFF) + ((lut[i110 + 1].toInt() and 0xFF) - (lut[i010 + 1].toInt() and 0xFF)) * dr
                val g01 = (lut[i001 + 1].toInt() and 0xFF) + ((lut[i101 + 1].toInt() and 0xFF) - (lut[i001 + 1].toInt() and 0xFF)) * dr
                val g11 = (lut[i011 + 1].toInt() and 0xFF) + ((lut[i111 + 1].toInt() and 0xFF) - (lut[i011 + 1].toInt() and 0xFF)) * dr
                val lg = (g00 + (g10 - g00) * dg) + ((g01 + (g11 - g01) * dg) - (g00 + (g10 - g00) * dg)) * db

                // B channel
                val b00 = (lut[i000 + 2].toInt() and 0xFF) + ((lut[i100 + 2].toInt() and 0xFF) - (lut[i000 + 2].toInt() and 0xFF)) * dr
                val b10 = (lut[i010 + 2].toInt() and 0xFF) + ((lut[i110 + 2].toInt() and 0xFF) - (lut[i010 + 2].toInt() and 0xFF)) * dr
                val b01 = (lut[i001 + 2].toInt() and 0xFF) + ((lut[i101 + 2].toInt() and 0xFF) - (lut[i001 + 2].toInt() and 0xFF)) * dr
                val b11 = (lut[i011 + 2].toInt() and 0xFF) + ((lut[i111 + 2].toInt() and 0xFF) - (lut[i011 + 2].toInt() and 0xFF)) * dr
                val lb = (b00 + (b10 - b00) * dg) + ((b01 + (b11 - b01) * dg) - (b00 + (b10 - b00) * dg)) * db

                var nr = lr * s + (orF * 255f) * invS
                var ng = lg * s + (ogF * 255f) * invS
                var nb = lb * s + (obF * 255f) * invS

                if (grainAmp > 0.2f) {
                    rng = rng xor (rng shl 13)
                    rng = rng xor (rng ushr 17)
                    rng = rng xor (rng shl 5)
                    val noise = (((rng and 0xFF) * (1f / 127.5f)) - 1f) * grainAmp
                    nr += noise
                    ng += noise
                    nb += noise
                }

                val ri = nr.roundToInt().coerceIn(0, 255)
                val gi = ng.roundToInt().coerceIn(0, 255)
                val bi = nb.roundToInt().coerceIn(0, 255)
                row[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        if (cropped !== source) cropped.recycle()

        val decorated = applyGateBorderAndDate(
            source = out,
            gate = FilmGate.FULL,
            rebateEnabled = rebateEnabled,
            rebateStyle = rebateStyle,
            whiteBorderEnabled = whiteBorderEnabled,
            whiteBorderExifEnabled = whiteBorderExifEnabled,
            whiteBorderSignature = whiteBorderSignature,
            whiteBorderExifMask = whiteBorderExifMask,
            exifCaption = exifCaption,
            dateStampStyle = dateStampStyle,
            stockLabel = stockLabel,
            frameNumber = frameNumber
        )
        if (decorated !== out) out.recycle()
        return decorated
    }

    fun cropToGate(source: Bitmap, gate: FilmGate, digitalZoomCrop: Float = 1.0f): Bitmap {
        val zoom = digitalZoomCrop.coerceIn(1.0f, 4.0f)
        if (gate == FilmGate.FULL && zoom <= 1.01f) return source
        val srcW = source.width
        val srcH = source.height
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val baseW: Int
        val baseH: Int
        if (gate == FilmGate.FULL) {
            baseW = srcW
            baseH = srcH
        } else {
            val targetRatio = if (gate.isPanoramic) {
                gate.aspectW / gate.aspectH
            } else if (srcW >= srcH) {
                maxOf(gate.aspectW, gate.aspectH) / minOf(gate.aspectW, gate.aspectH)
            } else {
                minOf(gate.aspectW, gate.aspectH) / maxOf(gate.aspectW, gate.aspectH)
            }
            if (srcRatio > targetRatio) {
                baseH = srcH
                baseW = (srcH * targetRatio).roundToInt().coerceIn(1, srcW)
            } else {
                baseW = srcW
                baseH = (srcW / targetRatio).roundToInt().coerceIn(1, srcH)
            }
        }
        val cropW = (baseW / zoom).roundToInt().coerceIn(1, srcW)
        val cropH = (baseH / zoom).roundToInt().coerceIn(1, srcH)
        val x0 = ((srcW - cropW) / 2).coerceAtLeast(0)
        val y0 = ((srcH - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(source, x0, y0, cropW, cropH)
    }

    fun applyGateBorderAndDate(
        source: Bitmap,
        gate: FilmGate,
        rebateEnabled: Boolean,
        rebateStyle: FilmRebateStyle = if (rebateEnabled) FilmRebateStyle.KODAK_35MM else FilmRebateStyle.OFF,
        whiteBorderEnabled: Boolean = false,
        whiteBorderExifEnabled: Boolean = false,
        whiteBorderSignature: String = "",
        whiteBorderExifMask: Int = FilmRecipe.EXIF_PLATE_DEFAULT,
        exifCaption: String = "",
        dateStampStyle: DateStampStyle,
        stockLabel: String,
        frameNumber: Int,
        digitalZoomCrop: Float = 1.0f
    ): Bitmap {
        val cropped = cropToGate(source, gate, digitalZoomCrop)
        val base = cropped.copy(Bitmap.Config.ARGB_8888, true)
        if (cropped !== source) cropped.recycle()

        if (dateStampStyle != DateStampStyle.OFF) {
            drawQuartzDateStamp(base, dateStampStyle)
        }

        if (whiteBorderEnabled) {
            val framed = applyGalleryWhiteBorder(
                source = base,
                includeExifPlate = whiteBorderExifEnabled,
                stockLabel = stockLabel,
                exifCaption = exifCaption,
                signature = whiteBorderSignature,
                exifMask = whiteBorderExifMask
            )
            if (framed !== base) base.recycle()
            return framed
        }

        val resolvedStyle = when {
            rebateStyle != FilmRebateStyle.OFF -> rebateStyle
            rebateEnabled -> FilmRebateStyle.KODAK_35MM
            else -> FilmRebateStyle.OFF
        }
        if (resolvedStyle == FilmRebateStyle.OFF) return base

        val framed = FilmRebateRenderer.applyRebate(base, resolvedStyle, stockLabel, frameNumber)
        if (framed !== base) base.recycle()
        return framed
    }

    private fun drawQuartzDateStamp(bitmap: Bitmap, style: DateStampStyle) {
        val canvas = Canvas(bitmap)
        val dateText = SimpleDateFormat("''yy  MM  dd", Locale.US).format(Date())
        val textSize = (min(bitmap.width, bitmap.height) * 0.042f).coerceIn(22f, 92f)
        val marginX = bitmap.width * 0.055f
        val marginY = bitmap.height * 0.055f

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 255, 86, 20)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            this.textSize = textSize
            letterSpacing = if (style == DateStampStyle.DOT) 0.20f else 0.10f
            setShadowLayer(textSize * 0.35f, 0f, 0f, Color.rgb(255, 68, 12))
        }
        val corePaint = Paint(glowPaint).apply {
            color = Color.argb(235, 255, 134, 42)
            clearShadowLayer()
        }

        val textW = corePaint.measureText(dateText)
        val x = bitmap.width - marginX - textW
        val y = bitmap.height - marginY
        canvas.drawText(dateText, x, y, glowPaint)
        canvas.drawText(dateText, x, y, corePaint)
    }

    /**
     * Automatic Aspect-Ratio-Adaptive Museum Gallery White Border (v2.0.0).
     *
     * Automatically chooses the most harmonious archival white mat proportions for ANY aspect ratio:
     * - Landscape 4:3 / 3:2 / 7:6 -> Balanced 1:1 square gallery canvas with crisp ~2.2% side margin
     *   and generous symmetric top/bottom white space (exact editorial gallery look!).
     * - Panoramic XPan (aspect >= 1.95) -> Balanced 4:3 museum cinema print mat (~3.5% sides, spacious top/bottom).
     * - Square 1:1 (6x6) -> Classic uniform 7.5% gallery white border on all 4 edges.
     * - Portrait 6:7 (aspect 0.82..0.94) -> Balanced 1:1 square canvas with crisp ~2.4% top/bottom margin.
     * - Portrait 3:4 / 2:3 (aspect < 0.82) -> Golden 4:5 (0.80) editorial portrait canvas with crisp
     *   ~3.2% top/bottom breathing margin and elegant left/right whitespace.
     */
    fun applyGalleryWhiteBorder(
        source: Bitmap,
        includeExifPlate: Boolean = false,
        stockLabel: String = "",
        exifCaption: String = "",
        signature: String = "",
        exifMask: Int = FilmRecipe.EXIF_PLATE_DEFAULT
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source

        val ratio = w.toFloat() / h.toFloat()
        val canvasW: Int
        var canvasH: Int

        when {
            // Ultra-wide panoramic (e.g. XPan 65:24): frame cleanly into a 4:3 gallery art print
            ratio >= 1.95f -> {
                val sidePad = (w * 0.036f).roundToInt().coerceAtLeast(24)
                canvasW = w + sidePad * 2
                canvasH = max(
                    (canvasW * 0.75f).roundToInt(),
                    h + (w * 0.14f).roundToInt() * 2
                )
            }
            // Landscape (4:3, 3:2, 7:6, 16:9): frame cleanly into a 1:1 square gallery canvas
            ratio > 1.06f -> {
                val sidePad = (w * 0.022f).roundToInt().coerceAtLeast(18)
                val sq = w + sidePad * 2
                canvasW = sq
                canvasH = max(sq, h + sidePad * 2)
            }
            // Square (6x6 1:1): classic symmetric museum mat
            ratio >= 0.94f -> {
                val pad = (max(w, h) * 0.075f).roundToInt().coerceAtLeast(28)
                canvasW = w + pad * 2
                canvasH = h + pad * 2
            }
            // Near-square portrait (6x7): frame into a 1:1 square canvas with crisp vertical margin
            ratio >= 0.82f -> {
                val vertPad = (h * 0.024f).roundToInt().coerceAtLeast(18)
                val sq = h + vertPad * 2
                canvasW = max(sq, w + vertPad * 2)
                canvasH = sq
            }
            // Portrait (3:4, 2:3, half-frame): frame into balanced 4:5 (0.80) gallery portrait canvas
            else -> {
                val vertPad = (h * 0.032f).roundToInt().coerceAtLeast(22)
                canvasH = h + vertPad * 2
                val minSidePad = (w * 0.055f).roundToInt().coerceAtLeast(24)
                canvasW = max((canvasH * 0.80f).roundToInt(), w + minSidePad * 2)
            }
        }

        // Ensure generous museum nameplate footer band when EXIF Film Nameplate is enabled
        val minPlateBandH = if (includeExifPlate) (min(canvasW, canvasH) * 0.115f).roundToInt().coerceAtLeast(116) else 0
        val baseTopPad = ((canvasH - h) * 0.5f).roundToInt()
        val topOffset: Float
        if (includeExifPlate && baseTopPad < minPlateBandH) {
            val extraBottom = minPlateBandH - baseTopPad
            canvasH += extraBottom
            topOffset = baseTopPad.toFloat()
        } else if (includeExifPlate) {
            // Slightly lift image toward optical gallery center above the bottom nameplate
            topOffset = ((canvasH - h) * 0.44f).coerceAtLeast(min(canvasW, canvasH) * 0.025f)
        } else {
            topOffset = (canvasH - h) * 0.5f
        }

        val framed = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(framed)
        canvas.drawColor(Color.WHITE)

        val left = (canvasW - w) * 0.5f
        canvas.drawBitmap(source, left, topOffset, null)

        if (includeExifPlate) {
            val imgBottom = topOffset + h
            val footerH = (canvasH - imgBottom).coerceAtLeast(60f)
            val cx = canvasW * 0.5f
            val baseSize = (min(canvasW, canvasH) * 0.022f).coerceIn(20f, 58f)
            val maxTextW = canvasW * 0.88f

            val cleanSig = signature.trim().take(28)
            val showStock = (exifMask and FilmRecipe.EXIF_PLATE_STOCK) != 0
            val cleanStock = stockLabel.trim().ifEmpty { "35MM FILM" }.uppercase(Locale.US)
            val line1 = when {
                cleanSig.isNotEmpty() && showStock -> "$cleanSig  ·  $cleanStock"
                cleanSig.isNotEmpty() -> cleanSig
                showStock -> "TRED  ·  $cleanStock"
                else -> "TRED"
            }

            val cleanMeta = filterExifCaptionByMask(exifCaption, exifMask)

            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                color = Color.rgb(24, 24, 28)
                textSize = baseSize
                letterSpacing = 0.14f
                textAlign = Paint.Align.CENTER
            }
            val w1 = brandPaint.measureText(line1)
            if (w1 > maxTextW && w1 > 1f) {
                brandPaint.textSize = (baseSize * (maxTextW / w1)).coerceAtLeast(16f)
            }

            val midY = imgBottom + footerH * 0.52f
            if (cleanMeta.isBlank()) {
                canvas.drawText(line1, cx, midY + brandPaint.textSize * 0.34f, brandPaint)
            } else {
                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                    color = Color.rgb(122, 122, 130)
                    textSize = (baseSize * 0.72f).coerceAtLeast(15f)
                    letterSpacing = 0.08f
                    textAlign = Paint.Align.CENTER
                }
                val w2 = metaPaint.measureText(cleanMeta)
                if (w2 > maxTextW && w2 > 1f) {
                    metaPaint.textSize = (metaPaint.textSize * (maxTextW / w2)).coerceAtLeast(13f)
                }
                val lineGap = baseSize * 1.18f
                canvas.drawText(line1, cx, midY - lineGap * 0.18f, brandPaint)
                canvas.drawText(cleanMeta, cx, midY + lineGap * 0.76f, metaPaint)
            }
        }
        return framed
    }

    private fun filterExifCaptionByMask(rawCaption: String, mask: Int): String {
        val wantFocal = (mask and FilmRecipe.EXIF_PLATE_FOCAL) != 0
        val wantExposure = (mask and FilmRecipe.EXIF_PLATE_EXPOSURE) != 0
        val wantDate = (mask and FilmRecipe.EXIF_PLATE_DATE) != 0
        if (!wantFocal && !wantExposure && !wantDate) return ""

        val focalRegex = Regex("^\\d+(?:\\.\\d+)?mm$", RegexOption.IGNORE_CASE)
        val dateRegex = Regex("^\\d{4}[./-]\\d{2}[./-]\\d{2}$")
        val shutterRegex = Regex("^(?:1/\\d+|\\d+(?:\\.\\d+)?)s?$", RegexOption.IGNORE_CASE)

        val out = mutableListOf<String>()
        var hasDate = false
        rawCaption.split("·").map { it.trim() }.filter { it.isNotEmpty() }.forEach { tok ->
            when {
                focalRegex.matches(tok) -> if (wantFocal) out.add(tok)
                dateRegex.matches(tok) -> if (wantDate) {
                    out.add(tok)
                    hasDate = true
                }
                tok.startsWith("f/", ignoreCase = true) ||
                    tok.startsWith("ISO", ignoreCase = true) ||
                    shutterRegex.matches(tok) -> if (wantExposure) out.add(tok)
            }
        }
        if (wantDate && !hasDate) {
            out.add(SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date()))
        }
        return out.joinToString("  ·  ")
    }

    /**
     * Convenience file-to-file white border helper for SpektraLab native JPEG export outputs.
     */
    fun applyGalleryWhiteBorderToFile(
        jpegFile: File,
        includeExifPlate: Boolean = false,
        stockLabel: String = "",
        exifCaption: String = "",
        signature: String = "",
        exifMask: Int = FilmRecipe.EXIF_PLATE_DEFAULT
    ): Boolean {
        val src = DoubleExposureEngine.decodeBitmapUpright(jpegFile) ?: return false
        return try {
            val framed = applyGalleryWhiteBorder(
                source = src,
                includeExifPlate = includeExifPlate,
                stockLabel = stockLabel,
                exifCaption = exifCaption,
                signature = signature,
                exifMask = exifMask
            )
            try {
                java.io.FileOutputStream(jpegFile).use { fos ->
                    framed.compress(Bitmap.CompressFormat.JPEG, 96, fos)
                }
                true
            } finally {
                if (framed !== src) framed.recycle()
            }
        } finally {
            src.recycle()
        }
    }
}
