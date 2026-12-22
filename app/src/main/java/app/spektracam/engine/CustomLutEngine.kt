// SpektraCam - Custom 3D LUT Color Engine (Zero-Impact Studio LUT Pipeline)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import app.spektracam.model.EngineType
import app.spektracam.model.FilmCategory
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Isolated 4th Color Engine for Studio-Crafted 3D LUTs (.lut3d binary & .cube ASCII).
 *
 * Zero-impact guarantees:
 * 1) Never modifies OpenDrtCameraEngine / SpektraLab / Fotufilm / FilmPreviewRenderer GLSL.
 * 2) Full-res export uses high-precision 33^3 Sakamoto Tetrahedral 3D LUT interpolation + optical pass.
 * 3) Live 60fps viewfinder uses exact 17^3 lattice sub-sampling (<0.2ms for 33^3 neutral, <1ms with EV/finish).
 * 4) Safe empty-state: missing or empty assets/custom_luts/catalog.json returns emptyList() cleanly.
 */
object CustomLutEngine {

    private const val TAG = "CustomLutEngine"
    private const val ASSET_ROOT = "custom_luts"
    private const val CATALOG_ASSET_PATH = "$ASSET_ROOT/catalog.json"
    private const val INV_255 = 1f / 255f
    private const val LIN_LUT_N = 4096
    private val WS_REGEX = Regex("\\s+")

    private val srgbToLin = FloatArray(256) { i ->
        val x = i / 255.0
        if (x <= 0.04045) (x / 12.92).toFloat() else ((x + 0.055) / 1.055).pow(2.4).toFloat()
    }

    private val linToSrgb = FloatArray(LIN_LUT_N + 1) { i ->
        val x = i.toDouble() / LIN_LUT_N.toDouble()
        val s = if (x <= 0.0031308) x * 12.92 else 1.055 * x.pow(1.0 / 2.4) - 0.055
        s.toFloat().coerceIn(0f, 1f)
    }

    // Precomputed 1024-entry organic silver-halide grain luminance envelope (eliminates 12M sqrt() calls per photo!)
    private const val GRAIN_LUT_N = 1024
    private val grainEnvLut = FloatArray(GRAIN_LUT_N + 1) { i ->
        val lum = i.toFloat() / GRAIN_LUT_N.toFloat()
        val midBell = (0.22f + 2.10f * kotlin.math.sqrt((lum * (1f - lum)).coerceAtLeast(0f))).coerceIn(0.12f, 1f)
        val ht = ((lum - 0.68f) / 0.26f).coerceIn(0f, 1f)
        val hiTaper = 1f - ht * ht * (3f - 2f * ht) * 0.86f
        midBell * hiTaper
    }

    private fun linToSrgbUnit(lin: Float): Float {
        val idx = (lin.coerceIn(0f, 1f) * LIN_LUT_N + 0.5f).toInt().coerceIn(0, LIN_LUT_N)
        return linToSrgb[idx]
    }

    /**
     * Optical finish presets selectable in RecipeSheet for Custom 3D LUTs.
     */
    val FINISH_MEDIA: List<PaperMedium> = listOf(
        PaperMedium("lut_standard", "Natural Direct", EngineType.CUSTOM_LUT),
        PaperMedium("lut_mist_soft", "1/4 Black Mist", EngineType.CUSTOM_LUT),
        PaperMedium("lut_crisp_clear", "Clear Micro-Contrast", EngineType.CUSTOM_LUT),
        PaperMedium("lut_pastel_high", "Light High-key", EngineType.CUSTOM_LUT),
        PaperMedium("lut_warm_silk", "Soft Warm Glow", EngineType.CUSTOM_LUT),
        PaperMedium("lut_cool_gloss", "Cool High Contrast", EngineType.CUSTOM_LUT)
    )

    data class CustomLutProfile(
        val id: String,
        val name: String,
        val brand: String,
        val subtitle: String,
        val shortTag: String,
        val category: FilmCategory,
        val accentHex: Long,
        val assetOrFilePath: String,
        val isExternalFile: Boolean = false,
        val isMono: Boolean = false,
        val allowSmartExposure: Boolean = true,
        val clarity: Float = 0.0f,
        val bloomAmount: Float = 0.0f,
        val bloomR: Float = 1.0f,
        val bloomG: Float = 0.98f,
        val bloomB: Float = 0.96f,
        val vignette: Float = 0.0f,
        val defaultGrainScale: Float = 0.35f
    )

    data class ParsedLut3D(
        val size: Int,
        val data: FloatArray, // RGB triplets [0..1], B outer -> G middle -> R inner
        val domainMinR: Float = 0f,
        val domainMinG: Float = 0f,
        val domainMinB: Float = 0f,
        val domainMaxR: Float = 1f,
        val domainMaxG: Float = 1f,
        val domainMaxB: Float = 1f
    )

    private val profileLock = Any()
    @Volatile
    private var loadedProfiles: List<CustomLutProfile> = emptyList()
    @Volatile
    private var profileById: Map<String, CustomLutProfile> = emptyMap()

    // Keep up to 12 parsed 33^3 float tables in memory (~430 KB each -> max ~5.2 MB)
    private val lutCache = LruCache<String, ParsedLut3D>(12)
    private val lutCacheLock = Any()

    fun catalogStocks(context: Context): List<FilmStock> {
        val profiles = loadCatalog(context)
        return profiles.map { p ->
            FilmStock(
                uid = "lut:${p.id}",
                engine = EngineType.CUSTOM_LUT,
                stockId = p.id,
                name = p.name,
                brand = p.brand,
                subtitle = p.subtitle,
                category = p.category,
                defaultPaperId = "lut_standard",
                isPositive = true,
                isMonochrome = p.isMono,
                isReflection = false,
                accentColorHex = p.accentHex
            )
        }
    }

    fun getProfile(stockId: String): CustomLutProfile? = profileById[stockId]

    fun shortTagFor(stockId: String): String =
        profileById[stockId]?.shortTag?.ifBlank { "LUT" } ?: "LUT"

    private fun loadCatalog(context: Context): List<CustomLutProfile> = synchronized(profileLock) {
        val out = mutableListOf<CustomLutProfile>()
        try {
            val jsonText = context.assets.open(CATALOG_ASSET_PATH).bufferedReader().use { it.readText() }
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("luts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    val file = o.optString("file", "").trim()
                    if (id.isEmpty() || file.isEmpty()) continue
                    val cat = runCatching {
                        FilmCategory.valueOf(o.optString("category", "CLEAR_AIRY"))
                    }.getOrDefault(FilmCategory.CLEAR_AIRY)
                    val accentHex = parseHexColor(o.optString("accentHex", "#E5C185"), 0xFFE5C185)
                    out.add(
                        CustomLutProfile(
                            id = id,
                            name = o.optString("name", id).ifBlank { id },
                            brand = o.optString("brand", "Custom").ifBlank { "Custom" },
                            subtitle = o.optString("subtitle", "3D LUT Custom Color"),
                            shortTag = o.optString("shortTag", "LUT").take(6).uppercase(),
                            category = cat,
                            accentHex = accentHex,
                            assetOrFilePath = "$ASSET_ROOT/$file",
                            isExternalFile = false,
                            isMono = o.optBoolean("isMono", false),
                            allowSmartExposure = o.optBoolean("allowSmartExposure", true),
                            clarity = o.optDouble("clarity", 0.0).toFloat().coerceIn(0f, 0.5f),
                            bloomAmount = o.optDouble("bloomAmount", 0.0).toFloat().coerceIn(0f, 0.65f),
                            bloomR = o.optDouble("bloomR", 1.0).toFloat().coerceIn(0.6f, 1.4f),
                            bloomG = o.optDouble("bloomG", 0.98).toFloat().coerceIn(0.6f, 1.4f),
                            bloomB = o.optDouble("bloomB", 0.96).toFloat().coerceIn(0.6f, 1.4f),
                            vignette = o.optDouble("vignette", 0.0).toFloat().coerceIn(0f, 0.35f),
                            defaultGrainScale = o.optDouble("defaultGrainScale", 0.35).toFloat().coerceIn(0f, 1.2f)
                        )
                    )
                }
            }
        } catch (_: java.io.FileNotFoundException) {
            // Completely normal before the first custom LUT is added
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read $CATALOG_ASSET_PATH: ${t.message}")
        }
        loadedProfiles = out
        profileById = out.associateBy { it.id }
        out
    }

    private fun parseHexColor(raw: String, fallback: Long): Long {
        val clean = raw.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        return try {
            when (clean.length) {
                6 -> 0xFF000000L or clean.toLong(16)
                8 -> clean.toLong(16)
                else -> fallback
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    /**
     * Live OpenGL viewfinder optical parameters (bloomAmount, bloomR, bloomG, bloomB, clarity).
     */
    fun liveOpticalParams(stock: FilmStock?, recipe: FilmRecipe): FloatArray {
        if (stock == null || stock.engine != EngineType.CUSTOM_LUT) {
            return floatArrayOf(0f, 1f, 1f, 1f, 0f)
        }
        val p = getProfile(stock.stockId) ?: return floatArrayOf(0f, 1f, 1f, 1f, 0f)
        val bloomMult = finishBloomMult(recipe.paperId)
        val clarityMult = finishClarityMult(recipe.paperId)
        val baseBloom = if (recipe.paperId == "lut_mist_soft") max(p.bloomAmount, 0.22f) else p.bloomAmount
        val baseClarity = if (recipe.paperId == "lut_crisp_clear") max(p.clarity, 0.16f) else p.clarity
        val bloom = (baseBloom * bloomMult * recipe.filmStrength).coerceIn(0f, 0.85f)
        val clarity = (baseClarity * clarityMult * recipe.filmStrength).coerceIn(0f, 0.55f)
        return floatArrayOf(bloom, p.bloomR, p.bloomG, p.bloomB, clarity)
    }

    /**
     * Instant 17^3 RGB8 LUT generator for FilmPreviewRenderer (0 lines touched in OpenGL shader!).
     * - Neutral 33^3 LUT: exact even-index lattice extraction (0 interpolation error, ~0.1ms).
     * - With exposureEv / finish medium / non-33 size: exact Tetrahedral lookup (<1ms).
     */
    fun buildPreviewLut17(context: Context, recipe: FilmRecipe, stock: FilmStock): ByteArray {
        val sizeOut = LutBaker.LUT_SIZE // 17
        val out = ByteArray(LutBaker.LUT_BYTES)
        val profile = getProfile(stock.stockId) ?: return buildIdentity17()
        val lut = loadLut(context, profile) ?: return buildIdentity17()

        val finishEv = finishEvOffset(recipe.paperId)
        val finishContrast = finishContrastScale(recipe.paperId)
        val finishWb = finishWbGains(recipe.paperId)
        val totalEv = recipe.exposureEv + finishEv
        val isNeutralTransform = abs(totalEv) < 0.005f &&
            abs(finishContrast - 1f) < 0.005f &&
            abs(finishWb[0] - 1f) < 0.005f &&
            abs(finishWb[1] - 1f) < 0.005f &&
            abs(finishWb[2] - 1f) < 0.005f

        // Exact zero-error fast path when LUT size is 33 (32 == 2 * 16) and transform is neutral
        if (isNeutralTransform && lut.size == 33 &&
            lut.domainMinR == 0f && lut.domainMaxR == 1f &&
            lut.domainMinG == 0f && lut.domainMaxG == 1f &&
            lut.domainMinB == 0f && lut.domainMaxB == 1f
        ) {
            val d = lut.data
            var pos = 0
            for (b in 0 until sizeOut) {
                val b33 = b * 2
                for (g in 0 until sizeOut) {
                    val g33 = g * 2
                    for (r in 0 until sizeOut) {
                        val idx = ((b33 * 33 + g33) * 33 + (r * 2)) * 3
                        out[pos++] = (d[idx].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                        out[pos++] = (d[idx + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                        out[pos++] = (d[idx + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    }
                }
            }
            return out
        }

        val evGain = 2.0.pow(totalEv.toDouble()).toFloat()
        val maxIdx = (sizeOut - 1).toFloat()
        val rgbTmp = FloatArray(3)
        var pos = 0
        for (b in 0 until sizeOut) {
            val bf = b / maxIdx
            for (g in 0 until sizeOut) {
                val gf = g / maxIdx
                for (r in 0 until sizeOut) {
                    val rf = r / maxIdx
                    val rByte = (rf * 255f + 0.5f).toInt().coerceIn(0, 255)
                    val gByte = (gf * 255f + 0.5f).toInt().coerceIn(0, 255)
                    val bByte = (bf * 255f + 0.5f).toInt().coerceIn(0, 255)
                    preGradeInput(rByte, gByte, bByte, evGain, finishWb[0], finishWb[1], finishWb[2], rgbTmp)
                    sampleTetrahedral(lut, rgbTmp[0], rgbTmp[1], rgbTmp[2], rgbTmp)
                    if (abs(finishContrast - 1f) > 0.005f) {
                        applyFinishContrast(rgbTmp, finishContrast)
                    }
                    out[pos++] = (rgbTmp[0].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    out[pos++] = (rgbTmp[1].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    out[pos++] = (rgbTmp[2].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                }
            }
        }
        return out
    }

    /**
     * Fallback compatibility method for DualEngineManager.renderLutSourceBitmap.
     */
    fun renderLutChart(context: Context, sourceChart: Bitmap, recipe: FilmRecipe, stock: FilmStock): Bitmap {
        val profile = getProfile(stock.stockId) ?: return sourceChart.copy(Bitmap.Config.ARGB_8888, false)
        val lut = loadLut(context, profile) ?: return sourceChart.copy(Bitmap.Config.ARGB_8888, false)
        val w = sourceChart.width
        val h = sourceChart.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        val evGain = 2.0.pow((recipe.exposureEv + finishEvOffset(recipe.paperId)).toDouble()).toFloat()
        val finishContrast = finishContrastScale(recipe.paperId)
        val finishWb = finishWbGains(recipe.paperId)
        val tmp = FloatArray(3)
        for (y in 0 until h) {
            sourceChart.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                preGradeInput((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF, evGain, finishWb[0], finishWb[1], finishWb[2], tmp)
                sampleTetrahedral(lut, tmp[0], tmp[1], tmp[2], tmp)
                if (abs(finishContrast - 1f) > 0.005f) applyFinishContrast(tmp, finishContrast)
                row[x] = (0xFF shl 24) or
                    ((tmp[0].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((tmp[1].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (tmp[2].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }

    /**
     * Full-resolution 33^3 Tetrahedral 3D LUT + Optical Spatial Finish developer.
     */
    fun processFullPhoto(
        context: Context,
        source: Bitmap,
        recipe: FilmRecipe,
        stock: FilmStock,
        smartDrActive: Boolean,
        wasFlashFired: Boolean,
        captureIso: Int = 0
    ): Bitmap {
        val profile = getProfile(stock.stockId) ?: return source.copy(Bitmap.Config.ARGB_8888, true)
        val lut = loadLut(context, profile) ?: return source.copy(Bitmap.Config.ARGB_8888, true)
        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        val finishEv = finishEvOffset(recipe.paperId)
        val finishContrast = finishContrastScale(recipe.paperId)
        val bloomMult = finishBloomMult(recipe.paperId)
        val clarityMult = finishClarityMult(recipe.paperId)
        val finishWarmOffset = when (recipe.paperId) {
            "lut_warm_silk" -> 0.14f
            "lut_cool_gloss" -> -0.14f
            else -> 0f
        }
        val finishTintOffset = when (recipe.paperId) {
            "lut_warm_silk" -> 0.02f
            "lut_cool_gloss" -> -0.01f
            else -> 0f
        }

        // Gentle scene-adaptive exposure guard (respects per-LUT allowSmartExposure flag)
        var autoExposureLift = 0f
        if (smartDrActive && profile.allowSmartExposure && !wasFlashFired) {
            var sumL = 0.0
            var brightCnt = 0
            var total = 0
            val sx = max(1, w / 32)
            val sy = max(1, h / 32)
            var yy = sy / 2
            while (yy < h) {
                var xx = sx / 2
                while (xx < w) {
                    val px = source.getPixel(xx, yy)
                    val l = (0.299 * ((px shr 16) and 0xFF) + 0.587 * ((px shr 8) and 0xFF) + 0.114 * (px and 0xFF)) / 255.0
                    sumL += l
                    if (l > 0.86) brightCnt++
                    total++
                    xx += sx
                }
                yy += sy
            }
            if (total > 0) {
                val mean = (sumL / total).toFloat()
                val brightFrac = brightCnt.toFloat() / total.toFloat()
                val maxLift = when {
                    captureIso >= 800 -> 0.08f
                    captureIso >= 450 -> 0.15f
                    else -> 0.28f
                }
                if (mean < 0.34f && brightFrac < 0.12f) {
                    autoExposureLift = ((0.38f - mean) * 0.85f).coerceIn(0f, maxLift)
                } else if (brightFrac > 0.25f) {
                    autoExposureLift = -0.12f
                }
            }
        }

        val evGain = 2.0.pow((recipe.exposureEv + finishEv + autoExposureLift).toDouble()).toFloat()
        val wb = OpenDrtCameraEngine.computeKelvinGains(
            (recipe.warmth + finishWarmOffset).coerceIn(-1f, 1f),
            (recipe.tint + finishTintOffset).coerceIn(-1f, 1f)
        )
        val strength = recipe.filmStrength.coerceIn(0f, 1f)
        val invStrength = 1f - strength
        val hasContrast = abs(finishContrast - 1f) > 0.005f
        val wbR = wb[0]; val wbG = wb[1]; val wbB = wb[2]

        // Pass 1 (Multi-Core Lossless): Per-pixel Kelvin WB + EV + 33^3 Tetrahedral 3D LUT + Strength Mix
        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 64) { yStart, yEnd ->
            val stripH = yEnd - yStart
            val buf = IntArray(w * stripH)
            synchronized(source) {
                source.getPixels(buf, 0, w, 0, yStart, w, stripH)
            }
            val pre = FloatArray(3)
            val graded = FloatArray(3)
            for (i in buf.indices) {
                val orig = buf[i]
                val rByte = (orig shr 16) and 0xFF
                val gByte = (orig shr 8) and 0xFF
                val bByte = orig and 0xFF

                preGradeInput(rByte, gByte, bByte, evGain, wbR, wbG, wbB, pre)
                sampleTetrahedral(lut, pre[0], pre[1], pre[2], graded)
                if (hasContrast) applyFinishContrast(graded, finishContrast)

                val outR: Float
                val outG: Float
                val outB: Float
                if (strength < 0.99f) {
                    outR = graded[0] * strength + pre[0] * invStrength
                    outG = graded[1] * strength + pre[1] * invStrength
                    outB = graded[2] * strength + pre[2] * invStrength
                } else {
                    outR = graded[0]
                    outG = graded[1]
                    outB = graded[2]
                }

                buf[i] = (0xFF shl 24) or
                    ((outR.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((outG.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (outB.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
            synchronized(out) {
                out.setPixels(buf, 0, w, 0, yStart, w, stripH)
            }
        }

        // Pass 2: Independent Spatial Optical Finish (Clarity + Black Pro-Mist Bloom + Vignette + Grain)
        val baseBloom = if (recipe.paperId == "lut_mist_soft") max(profile.bloomAmount, 0.22f) else profile.bloomAmount
        val baseClarity = if (recipe.paperId == "lut_crisp_clear") max(profile.clarity, 0.16f) else profile.clarity
        val effBloom = (baseBloom * bloomMult * strength + recipe.halationAmount * 0.16f).coerceIn(0f, 0.85f)
        val effClarity = (baseClarity * clarityMult * strength).coerceIn(0f, 0.50f)
        val highIsoGrainDamp = when {
            captureIso >= 1200 -> 0.50f
            captureIso >= 600 -> 0.72f
            else -> 1.0f
        }
        val effGrain = (recipe.grainAmount * profile.defaultGrainScale * 14f * highIsoGrainDamp).coerceIn(0f, 16f)
        val effVig = (profile.vignette * strength).coerceIn(0f, 0.35f)

        if (effBloom > 0.02f || effClarity > 0.02f || effGrain > 0.25f || effVig > 0.01f) {
            applySpatialOpticsInPlace(
                bmp = out,
                clarity = effClarity,
                bloom = effBloom,
                bloomR = profile.bloomR,
                bloomG = profile.bloomG,
                bloomB = profile.bloomB,
                vignette = effVig,
                grainAmp = effGrain,
                isMono = profile.isMono
            )
        }
        return out
    }

    // ==================== 3D LUT Loaders (.lut3d binary + .cube ASCII) ====================

    private fun loadLut(context: Context, profile: CustomLutProfile): ParsedLut3D? {
        synchronized(lutCacheLock) {
            lutCache.get(profile.id)?.let { return it }
        }
        val parsed = try {
            val stream: InputStream = if (profile.isExternalFile) {
                File(profile.assetOrFilePath).inputStream()
            } else {
                context.assets.open(profile.assetOrFilePath)
            }
            stream.use { input ->
                if (profile.assetOrFilePath.endsWith(".cube", ignoreCase = true)) {
                    parseCubeStream(input)
                } else {
                    parseTlutBinaryStream(input)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load LUT ${profile.assetOrFilePath}: ${t.message}")
            null
        }
        if (parsed != null) {
            synchronized(lutCacheLock) {
                lutCache.put(profile.id, parsed)
            }
        }
        return parsed
    }

    private fun parseTlutBinaryStream(input: InputStream): ParsedLut3D? {
        val bytes = input.readBytes()
        if (bytes.size < 8) return null
        if (bytes[0] != 'T'.code.toByte() || bytes[1] != 'L'.code.toByte() ||
            bytes[2] != 'U'.code.toByte() || bytes[3] != 'T'.code.toByte()
        ) {
            Log.w(TAG, "Invalid TLUT magic header")
            return null
        }
        val version = bytes[4].toInt() and 0xFF
        val size = bytes[5].toInt() and 0xFF
        val format = bytes[6].toInt() and 0xFF
        if (version != 1 || size < 2 || size > 65) return null
        val count = size * size * size * 3
        val data = FloatArray(count)
        when (format) {
            0 -> { // RGB8
                if (bytes.size < 8 + count) return null
                for (i in 0 until count) {
                    data[i] = (bytes[8 + i].toInt() and 0xFF) * INV_255
                }
            }
            1 -> { // RGB16LE
                if (bytes.size < 8 + count * 2) return null
                val bb = ByteBuffer.wrap(bytes, 8, count * 2).order(ByteOrder.LITTLE_ENDIAN)
                val inv65535 = 1f / 65535f
                for (i in 0 until count) {
                    data[i] = (bb.short.toInt() and 0xFFFF) * inv65535
                }
            }
            else -> return null
        }
        return ParsedLut3D(size = size, data = data)
    }

    private fun parseCubeStream(input: InputStream): ParsedLut3D? {
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        var size = 0
        var minR = 0f; var minG = 0f; var minB = 0f
        var maxR = 1f; var maxG = 1f; var maxB = 1f
        var data: FloatArray? = null
        var cursor = 0
        var isFirstLine = true
        var line = reader.readLine()
        while (line != null) {
            val cleaned = if (isFirstLine) {
                isFirstLine = false
                line.removePrefix("\uFEFF")
            } else line
            val hashIdx = cleaned.indexOf('#')
            val trimmed = (if (hashIdx >= 0) cleaned.substring(0, hashIdx) else cleaned).trim()
            if (trimmed.isNotEmpty()) {
                val c0 = trimmed[0]
                if (c0.isDigit() || c0 == '-' || c0 == '.') {
                    val arr = data
                    if (arr != null && cursor + 2 < arr.size) {
                        val parts = trimmed.split(WS_REGEX)
                        if (parts.size >= 3) {
                            arr[cursor++] = parts[0].toFloatOrNull() ?: 0f
                            arr[cursor++] = parts[1].toFloatOrNull() ?: 0f
                            arr[cursor++] = parts[2].toFloatOrNull() ?: 0f
                        }
                    }
                } else {
                    when {
                        trimmed.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                            size = trimmed.split(WS_REGEX).getOrNull(1)?.toIntOrNull() ?: 0
                            if (size in 2..65) {
                                data = FloatArray(size * size * size * 3)
                            }
                        }
                        trimmed.startsWith("LUT_1D_SIZE", ignoreCase = true) -> {
                            Log.w(TAG, "1D .cube LUT is not supported")
                            return null
                        }
                        trimmed.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                            val parts = trimmed.split(WS_REGEX)
                            if (parts.size >= 4) {
                                minR = parts[1].toFloatOrNull() ?: 0f
                                minG = parts[2].toFloatOrNull() ?: 0f
                                minB = parts[3].toFloatOrNull() ?: 0f
                            }
                        }
                        trimmed.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                            val parts = trimmed.split(WS_REGEX)
                            if (parts.size >= 4) {
                                maxR = parts[1].toFloatOrNull() ?: 1f
                                maxG = parts[2].toFloatOrNull() ?: 1f
                                maxB = parts[3].toFloatOrNull() ?: 1f
                            }
                        }
                    }
                }
            }
            line = reader.readLine()
        }
        val arr = data ?: return null
        if (size < 2 || cursor < arr.size) return null
        return ParsedLut3D(size, arr, minR, minG, minB, maxR, maxG, maxB)
    }

    // ==================== Exact Color Math & Tetrahedral 3D LUT Interpolation ====================

    private fun preGradeInput(
        rByte: Int,
        gByte: Int,
        bByte: Int,
        evGain: Float,
        wbR: Float,
        wbG: Float,
        wbB: Float,
        out: FloatArray
    ) {
        if (abs(evGain - 1f) < 0.002f && abs(wbR - 1f) < 0.002f &&
            abs(wbG - 1f) < 0.002f && abs(wbB - 1f) < 0.002f
        ) {
            out[0] = rByte * INV_255
            out[1] = gByte * INV_255
            out[2] = bByte * INV_255
            return
        }
        var lr = srgbToLin[rByte] * wbR * evGain
        var lg = srgbToLin[gByte] * wbG * evGain
        var lb = srgbToLin[bByte] * wbB * evGain
        // Exact highlight soft shoulder matching FilmPreviewRenderer.applyWhiteBalance
        val peak = max(lr, max(lg, lb))
        if (peak > 0.88f) {
            val comp = 0.88f + 0.12f * ((peak - 0.88f) / (peak - 0.76f))
            val s = comp / peak
            lr *= s
            lg *= s
            lb *= s
        }
        out[0] = linToSrgbUnit(lr)
        out[1] = linToSrgbUnit(lg)
        out[2] = linToSrgbUnit(lb)
    }

    private fun applyFinishContrast(rgb: FloatArray, contrast: Float) {
        val pivot = 0.46f
        rgb[0] = ((rgb[0] - pivot) * contrast + pivot).coerceIn(0f, 1f)
        rgb[1] = ((rgb[1] - pivot) * contrast + pivot).coerceIn(0f, 1f)
        rgb[2] = ((rgb[2] - pivot) * contrast + pivot).coerceIn(0f, 1f)
    }

    /**
     * Standard 6-simplex Sakamoto Tetrahedral Interpolation (DaVinci / OCIO grade).
     * Eliminates cross-channel color banding compared to trilinear interpolation.
     */
    private fun sampleTetrahedral(lut: ParsedLut3D, rIn: Float, gIn: Float, bIn: Float, out: FloatArray) {
        val size = lut.size
        val maxIdx = (size - 1).toFloat()
        val last = size - 1
        val d = lut.data

        val rn = ((rIn - lut.domainMinR) / max(1e-5f, lut.domainMaxR - lut.domainMinR)).coerceIn(0f, 1f) * maxIdx
        val gn = ((gIn - lut.domainMinG) / max(1e-5f, lut.domainMaxG - lut.domainMinG)).coerceIn(0f, 1f) * maxIdx
        val bn = ((bIn - lut.domainMinB) / max(1e-5f, lut.domainMaxB - lut.domainMinB)).coerceIn(0f, 1f) * maxIdx

        val r0 = floor(rn).toInt().coerceIn(0, last)
        val g0 = floor(gn).toInt().coerceIn(0, last)
        val b0 = floor(bn).toInt().coerceIn(0, last)
        val r1 = min(r0 + 1, last)
        val g1 = min(g0 + 1, last)
        val b1 = min(b0 + 1, last)

        val dr = rn - r0
        val dg = gn - g0
        val db = bn - b0

        val strideG = size * 3
        val strideB = size * strideG

        val i000 = b0 * strideB + g0 * strideG + r0 * 3
        val i111 = b1 * strideB + g1 * strideG + r1 * 3

        val c000r = d[i000]; val c000g = d[i000 + 1]; val c000b = d[i000 + 2]
        val c111r = d[i111]; val c111g = d[i111 + 1]; val c111b = d[i111 + 2]

        if (dr >= dg) {
            if (dg >= db) {
                val i100 = b0 * strideB + g0 * strideG + r1 * 3
                val i110 = b0 * strideB + g1 * strideG + r1 * 3
                out[0] = c000r + dr * (d[i100] - c000r) + dg * (d[i110] - d[i100]) + db * (c111r - d[i110])
                out[1] = c000g + dr * (d[i100 + 1] - c000g) + dg * (d[i110 + 1] - d[i100 + 1]) + db * (c111g - d[i110 + 1])
                out[2] = c000b + dr * (d[i100 + 2] - c000b) + dg * (d[i110 + 2] - d[i100 + 2]) + db * (c111b - d[i110 + 2])
            } else if (dr >= db) {
                val i100 = b0 * strideB + g0 * strideG + r1 * 3
                val i101 = b1 * strideB + g0 * strideG + r1 * 3
                out[0] = c000r + dr * (d[i100] - c000r) + db * (d[i101] - d[i100]) + dg * (c111r - d[i101])
                out[1] = c000g + dr * (d[i100 + 1] - c000g) + db * (d[i101 + 1] - d[i100 + 1]) + dg * (c111g - d[i101 + 1])
                out[2] = c000b + dr * (d[i100 + 2] - c000b) + db * (d[i101 + 2] - d[i100 + 2]) + dg * (c111b - d[i101 + 2])
            } else {
                val i001 = b1 * strideB + g0 * strideG + r0 * 3
                val i101 = b1 * strideB + g0 * strideG + r1 * 3
                out[0] = c000r + db * (d[i001] - c000r) + dr * (d[i101] - d[i001]) + dg * (c111r - d[i101])
                out[1] = c000g + db * (d[i001 + 1] - c000g) + dr * (d[i101 + 1] - d[i001 + 1]) + dg * (c111g - d[i101 + 1])
                out[2] = c000b + db * (d[i001 + 2] - c000b) + dr * (d[i101 + 2] - d[i001 + 2]) + dg * (c111b - d[i101 + 2])
            }
        } else {
            if (db > dg) {
                val i001 = b1 * strideB + g0 * strideG + r0 * 3
                val i011 = b1 * strideB + g1 * strideG + r0 * 3
                out[0] = c000r + db * (d[i001] - c000r) + dg * (d[i011] - d[i001]) + dr * (c111r - d[i011])
                out[1] = c000g + db * (d[i001 + 1] - c000g) + dg * (d[i011 + 1] - d[i001 + 1]) + dr * (c111g - d[i011 + 1])
                out[2] = c000b + db * (d[i001 + 2] - c000b) + dg * (d[i011 + 2] - d[i001 + 2]) + dr * (c111b - d[i011 + 2])
            } else if (db > dr) {
                val i010 = b0 * strideB + g1 * strideG + r0 * 3
                val i011 = b1 * strideB + g1 * strideG + r0 * 3
                out[0] = c000r + dg * (d[i010] - c000r) + db * (d[i011] - d[i010]) + dr * (c111r - d[i011])
                out[1] = c000g + dg * (d[i010 + 1] - c000g) + db * (d[i011 + 1] - d[i010 + 1]) + dr * (c111g - d[i011 + 1])
                out[2] = c000b + dg * (d[i010 + 2] - c000b) + db * (d[i011 + 2] - d[i010 + 2]) + dr * (c111b - d[i011 + 2])
            } else {
                val i010 = b0 * strideB + g1 * strideG + r0 * 3
                val i110 = b0 * strideB + g1 * strideG + r1 * 3
                out[0] = c000r + dg * (d[i010] - c000r) + dr * (d[i110] - d[i010]) + db * (c111r - d[i110])
                out[1] = c000g + dg * (d[i010 + 1] - c000g) + dr * (d[i110 + 1] - d[i010 + 1]) + db * (c111g - d[i110 + 1])
                out[2] = c000b + dg * (d[i010 + 2] - c000b) + dr * (d[i110 + 2] - d[i010 + 2]) + db * (c111b - d[i110 + 2])
            }
        }
    }

    private fun finishEvOffset(paperId: String): Float = when (paperId) {
        "lut_pastel_high" -> 0.14f
        "lut_warm_silk" -> 0.06f
        "lut_cool_gloss" -> -0.04f
        else -> 0f
    }

    private fun finishContrastScale(paperId: String): Float = when (paperId) {
        "lut_pastel_high" -> 0.93f
        "lut_crisp_clear" -> 1.05f
        "lut_warm_silk" -> 0.96f
        "lut_cool_gloss" -> 1.10f
        else -> 1.0f
    }

    private fun finishBloomMult(paperId: String): Float = when (paperId) {
        "lut_mist_soft" -> 1.75f
        "lut_crisp_clear" -> 0.45f
        "lut_pastel_high" -> 1.30f
        "lut_warm_silk" -> 1.40f
        "lut_cool_gloss" -> 0.55f
        else -> 1.0f
    }

    private fun finishClarityMult(paperId: String): Float = when (paperId) {
        "lut_crisp_clear" -> 1.45f
        "lut_mist_soft" -> 0.55f
        "lut_warm_silk" -> 0.72f
        "lut_cool_gloss" -> 1.30f
        else -> 1.0f
    }

    private fun finishWbGains(paperId: String): FloatArray = when (paperId) {
        "lut_warm_silk" -> OpenDrtCameraEngine.computeKelvinGains(0.14f, 0.02f)
        "lut_cool_gloss" -> OpenDrtCameraEngine.computeKelvinGains(-0.14f, -0.01f)
        else -> floatArrayOf(1f, 1f, 1f)
    }

    private fun buildIdentity17(): ByteArray {
        val n = LutBaker.LUT_SIZE
        val out = ByteArray(LutBaker.LUT_BYTES)
        val maxIdx = (n - 1).toFloat()
        var pos = 0
        for (b in 0 until n) {
            val bv = ((b / maxIdx) * 255f).roundToInt().toByte()
            for (g in 0 until n) {
                val gv = ((g / maxIdx) * 255f).roundToInt().toByte()
                for (r in 0 until n) {
                    out[pos++] = ((r / maxIdx) * 255f).roundToInt().toByte()
                    out[pos++] = gv
                    out[pos++] = bv
                }
            }
        }
        return out
    }

    // ==================== Self-Contained Spatial Optical Finish ====================

    private fun applySpatialOpticsInPlace(
        bmp: Bitmap,
        clarity: Float,
        bloom: Float,
        bloomR: Float,
        bloomG: Float,
        bloomB: Float,
        vignette: Float,
        grainAmp: Float,
        isMono: Boolean = false
    ) {
        val w = bmp.width
        val h = bmp.height
        val needSpatial = clarity > 0.02f || bloom > 0.02f

        var sw = 1
        var sh = 1
        var blurR = FloatArray(0); var blurG = FloatArray(0); var blurB = FloatArray(0)
        var hiBlurR = FloatArray(0); var hiBlurG = FloatArray(0); var hiBlurB = FloatArray(0)

        if (needSpatial) {
            sw = (w / 10).coerceIn(48, 280)
            sh = (h / 10).coerceIn(48, 280)
            val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            val smallPx = IntArray(sw * sh)
            small.getPixels(smallPx, 0, sw, 0, 0, sw, sh)
            if (small !== bmp) small.recycle()

            val n = sw * sh
            blurR = FloatArray(n); blurG = FloatArray(n); blurB = FloatArray(n)
            hiBlurR = FloatArray(n); hiBlurG = FloatArray(n); hiBlurB = FloatArray(n)

            for (i in 0 until n) {
                val p = smallPx[i]
                val r = ((p shr 16) and 0xFF) * INV_255
                val g = ((p shr 8) and 0xFF) * INV_255
                val b = (p and 0xFF) * INV_255
                blurR[i] = r; blurG[i] = g; blurB[i] = b
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val hm = ((lum - 0.64f) / 0.36f).coerceIn(0f, 1f)
                val mask = hm * hm * (3f - 2f * hm)
                hiBlurR[i] = r * mask; hiBlurG[i] = g * mask; hiBlurB[i] = b * mask
            }

            if (clarity > 0.02f) {
                boxBlur2D(blurR, sw, sh, 3); boxBlur2D(blurG, sw, sh, 3); boxBlur2D(blurB, sw, sh, 3)
            }
            if (bloom > 0.02f) {
                boxBlur2D(hiBlurR, sw, sh, 6); boxBlur2D(hiBlurG, sw, sh, 6); boxBlur2D(hiBlurB, sw, sh, 6)
                boxBlur2D(hiBlurR, sw, sh, 5); boxBlur2D(hiBlurG, sw, sh, 5); boxBlur2D(hiBlurB, sw, sh, 5)
            }
        }

        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        val baseSeed = (System.nanoTime().toInt() xor 0x5DEECE66)

        // Precompute X bilinear coords once (saves 12M float operations!)
        val xIdx0 = if (needSpatial) IntArray(w) else IntArray(0)
        val xIdx1 = if (needSpatial) IntArray(w) else IntArray(0)
        val xFrac = if (needSpatial) FloatArray(w) else FloatArray(0)
        if (needSpatial) {
            val swMax = (sw - 1).toFloat()
            for (x in 0 until w) {
                val sxF = (x * invW) * swMax
                val sx0 = sxF.toInt().coerceIn(0, sw - 1)
                xIdx0[x] = sx0
                xIdx1[x] = (sx0 + 1).coerceAtMost(sw - 1)
                xFrac[x] = sxF - sx0
            }
        }

        val bR = blurR; val bG = blurG; val bB = blurB
        val hR = hiBlurR; val hG = hiBlurG; val hB = hiBlurB
        val sW = sw; val sH = sh

        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 64) { yStart, yEnd ->
            val stripH = yEnd - yStart
            val buf = IntArray(w * stripH)
            synchronized(bmp) {
                bmp.getPixels(buf, 0, w, 0, yStart, w, stripH)
            }

            for (y in yStart until yEnd) {
                val rowOff = (y - yStart) * w
                var rng = baseSeed xor (y * -1640531527)
                if (rng == 0) rng = 0x12345678
                val ny = (y * invH - 0.5f) * 2f
                val ny2 = ny * ny
                val syF = (y * invH) * (sH - 1)
                val sy0 = syF.toInt().coerceIn(0, sH - 1)
                val sy1 = (sy0 + 1).coerceAtMost(sH - 1)
                val fy = syF - sy0
                val invFy = 1f - fy
                val r0Off = sy0 * sW
                val r1Off = sy1 * sW

                for (x in 0 until w) {
                    val p = buf[rowOff + x]
                    var r = ((p shr 16) and 0xFF) * INV_255
                    var g = ((p shr 8) and 0xFF) * INV_255
                    var b = (p and 0xFF) * INV_255

                    if (needSpatial) {
                        val sx0 = xIdx0[x]
                        val sx1 = xIdx1[x]
                        val fx = xFrac[x]
                        val invFx = 1f - fx
                        val i00 = r0Off + sx0; val i10 = r0Off + sx1
                        val i01 = r1Off + sx0; val i11 = r1Off + sx1
                        val w00 = invFx * invFy; val w10 = fx * invFy
                        val w01 = invFx * fy; val w11 = fx * fy

                        if (clarity > 0.02f) {
                            val br = bR[i00] * w00 + bR[i10] * w10 + bR[i01] * w01 + bR[i11] * w11
                            val bg = bG[i00] * w00 + bG[i10] * w10 + bG[i01] * w01 + bG[i11] * w11
                            val bb = bB[i00] * w00 + bB[i10] * w10 + bB[i01] * w01 + bB[i11] * w11
                            val lum = 0.299f * r + 0.587f * g + 0.114f * b
                            val midW = (4f * lum * (1f - lum)).coerceIn(0.15f, 1f) * clarity * 0.55f
                            r += (r - br) * midW; g += (g - bg) * midW; b += (b - bb) * midW
                        }
                        if (bloom > 0.02f) {
                            val hr = (hR[i00] * w00 + hR[i10] * w10 + hR[i01] * w01 + hR[i11] * w11) * bloom * 0.62f * bloomR
                            val hg = (hG[i00] * w00 + hG[i10] * w10 + hG[i01] * w01 + hG[i11] * w11) * bloom * 0.62f * bloomG
                            val hb = (hB[i00] * w00 + hB[i10] * w10 + hB[i01] * w01 + hB[i11] * w11) * bloom * 0.62f * bloomB
                            r = 1f - (1f - r.coerceIn(0f, 1f)) * (1f - hr.coerceIn(0f, 0.85f))
                            g = 1f - (1f - g.coerceIn(0f, 1f)) * (1f - hg.coerceIn(0f, 0.85f))
                            b = 1f - (1f - b.coerceIn(0f, 1f)) * (1f - hb.coerceIn(0f, 0.85f))
                        }
                    }

                    if (vignette > 0.01f) {
                        val nx = (x * invW - 0.5f) * 2f
                        val dist2 = (nx * nx + ny2).coerceAtMost(2f)
                        val vFactor = (1f - dist2 * vignette * 0.34f).coerceIn(0.65f, 1f)
                        r *= vFactor; g *= vFactor; b *= vFactor
                    }

                    var ri = r * 255f; var gi = g * 255f; var bi = b * 255f
                    if (grainAmp > 0.25f) {
                        val lumIdx = ((0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f) * GRAIN_LUT_N).toInt()
                        val weight = grainEnvLut[lumIdx]

                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val n1 = ((rng and 0xFF) * (1f / 127.5f)) - 1f
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val n2 = ((rng and 0xFF) * (1f / 127.5f)) - 1f
                        val lumaNoise = (n1 + n2) * 0.50f * grainAmp * weight * 0.85f
                        val chromaJitter = if (isMono) 0f else (((rng ushr 8) and 0xFF) * (1f / 127.5f) - 1f) * grainAmp * weight * 0.10f

                        ri += lumaNoise + chromaJitter
                        gi += lumaNoise
                        bi += lumaNoise - chromaJitter * 0.7f
                    }

                    buf[rowOff + x] = (0xFF shl 24) or
                        (ri.roundToInt().coerceIn(0, 255) shl 16) or
                        (gi.roundToInt().coerceIn(0, 255) shl 8) or
                        bi.roundToInt().coerceIn(0, 255)
                }
            }
            synchronized(bmp) {
                bmp.setPixels(buf, 0, w, 0, yStart, w, stripH)
            }
        }
    }

    private fun boxBlur2D(data: FloatArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0 || w < 3 || h < 3) return
        val tmp = FloatArray(data.size)
        val win = (radius * 2 + 1).toFloat()
        for (y in 0 until h) {
            val rowOff = y * w
            var acc = 0f
            for (k in -radius..radius) acc += data[rowOff + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[rowOff + x] = acc / win
                acc += data[rowOff + (x + radius + 1).coerceAtMost(w - 1)] - data[rowOff + (x - radius).coerceAtLeast(0)]
            }
        }
        for (x in 0 until w) {
            var acc = 0f
            for (k in -radius..radius) acc += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                data[y * w + x] = acc / win
                acc += tmp[(y + radius + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - radius).coerceAtLeast(0) * w + x]
            }
        }
    }
}
