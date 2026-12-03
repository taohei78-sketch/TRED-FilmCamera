// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import android.util.LruCache
import app.spektracam.model.EngineType
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * Real-time Physical 3D LUT Baker.
 *
 * Encodes a 17x17x17 identity RGB color cube into an 800x800 tiled patch chart
 * (72x72 patches of 11x11 px each), runs the REAL SpektraLab (Vulkan) or Fotufilm
 * (Halide) spectral engine on it, and samples the center of every patch back into
 * a compact 17x17x17 RGB8 3D LUT (~14.7 KB) for 60fps OpenGL ES 3.0 viewfinder preview
 * and fast direct capture.
 */
class LutBaker(
    private val context: Context,
    private val engineManager: DualEngineManager
) {
    companion object {
        private const val TAG = "LutBaker"
        const val LUT_SIZE = 17
        const val LUT_BYTES = LUT_SIZE * LUT_SIZE * LUT_SIZE * 3
        private const val GRID = 72       // 72 * 72 = 5184 >= 4913 (= 17^3)
        private const val PATCH = 11      // 72 * 11 = 792, padded to 800x800
        private const val CHART_DIM = 800
    }

    private val memoryCache = LruCache<String, ByteArray>(32)
    private val diskDir = File(context.cacheDir, "baked_luts_v4_v1exact").apply { mkdirs() }

    private val identityChartBitmap: Bitmap by lazy { buildIdentityChart() }

    val identityLut: ByteArray by lazy { buildIdentityLutBytes() }

    suspend fun getOrBakeLut(recipe: FilmRecipe, stock: FilmStock): ByteArray = withContext(Dispatchers.Default) {
        if (OpenDrtCameraEngine.isOriginalDirect(stock)) {
            return@withContext identityLut
        }
        if (stock.engine == EngineType.CUSTOM_LUT) {
            return@withContext CustomLutEngine.buildPreviewLut17(context, recipe, stock)
        }
        val key = cacheKey(recipe, stock)
        memoryCache.get(key)?.let { return@withContext it }

        val diskFile = File(diskDir, "$key.lut3d")
        if (diskFile.isFile && diskFile.length() == LUT_BYTES.toLong()) {
            val loaded = diskFile.readBytes()
            memoryCache.put(key, loaded)
            return@withContext loaded
        }

        val t0 = System.currentTimeMillis()
        val rendered = engineManager.renderLutSourceBitmap(identityChartBitmap, recipe, stock)
        if (rendered == null) {
            Log.w(TAG, "Physical bake returned null for ${stock.uid}, using fallback identity LUT")
            return@withContext identityLut
        }
        try {
            val lut = extractLutFromRenderedChart(rendered)
            memoryCache.put(key, lut)
            try {
                diskFile.writeBytes(lut)
            } catch (_: Throwable) { }
            Log.i(TAG, "Baked 17^3 spectral LUT for ${stock.uid} in ${System.currentTimeMillis() - t0} ms")
            lut
        } finally {
            rendered.recycle()
        }
    }

    private fun buildIdentityChart(): Bitmap {
        val bmp = Bitmap.createBitmap(CHART_DIM, CHART_DIM, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(CHART_DIM * CHART_DIM)
        // Neutral 18% grey background so auto-levels / filters stay centered
        pixels.fill(Color.rgb(118, 118, 118))

        val offset = (CHART_DIM - GRID * PATCH) / 2
        val maxIdx = (LUT_SIZE - 1).toFloat()
        var idx = 0
        for (b in 0 until LUT_SIZE) {
            val bv = ((b / maxIdx) * 255f).roundToInt().coerceIn(0, 255)
            for (g in 0 until LUT_SIZE) {
                val gv = ((g / maxIdx) * 255f).roundToInt().coerceIn(0, 255)
                for (r in 0 until LUT_SIZE) {
                    val rv = ((r / maxIdx) * 255f).roundToInt().coerceIn(0, 255)
                    val color = (0xFF shl 24) or (rv shl 16) or (gv shl 8) or bv
                    val gx = idx % GRID
                    val gy = idx / GRID
                    val x0 = offset + gx * PATCH
                    val y0 = offset + gy * PATCH
                    for (py in 0 until PATCH) {
                        val rowStart = (y0 + py) * CHART_DIM + x0
                        for (px in 0 until PATCH) {
                            pixels[rowStart + px] = color
                        }
                    }
                    idx++
                }
            }
        }
        bmp.setPixels(pixels, 0, CHART_DIM, 0, 0, CHART_DIM, CHART_DIM)
        return bmp
    }

    private fun extractLutFromRenderedChart(rendered: Bitmap): ByteArray {
        val out = ByteArray(LUT_BYTES)
        val w = rendered.width
        val h = rendered.height
        val scaleX = w.toFloat() / CHART_DIM.toFloat()
        val scaleY = h.toFloat() / CHART_DIM.toFloat()
        val offset = (CHART_DIM - GRID * PATCH) / 2f
        val allPx = IntArray(w * h)
        rendered.getPixels(allPx, 0, w, 0, 0, w, h)

        var outPos = 0
        var idx = 0
        val total = LUT_SIZE * LUT_SIZE * LUT_SIZE
        while (idx < total) {
            val gx = idx % GRID
            val gy = idx / GRID
            val cx = ((offset + gx * PATCH + PATCH * 0.5f) * scaleX).roundToInt().coerceIn(0, w - 1)
            val cy = ((offset + gy * PATCH + PATCH * 0.5f) * scaleY).roundToInt().coerceIn(0, h - 1)
            // Average clean 5x5 interior core of each 11x11 patch to eliminate any sub-pixel dither/noise
            var sumR = 0
            var sumG = 0
            var sumB = 0
            var cnt = 0
            val y0 = (cy - 2).coerceAtLeast(0)
            val y1 = (cy + 2).coerceAtMost(h - 1)
            val x0 = (cx - 2).coerceAtLeast(0)
            val x1 = (cx + 2).coerceAtMost(w - 1)
            for (py in y0..y1) {
                val rowOff = py * w
                for (px in x0..x1) {
                    val p = allPx[rowOff + px]
                    sumR += (p shr 16) and 0xFF
                    sumG += (p shr 8) and 0xFF
                    sumB += p and 0xFF
                    cnt++
                }
            }
            val half = cnt / 2
            out[outPos++] = ((sumR + half) / cnt).coerceIn(0, 255).toByte()
            out[outPos++] = ((sumG + half) / cnt).coerceIn(0, 255).toByte()
            out[outPos++] = ((sumB + half) / cnt).coerceIn(0, 255).toByte()
            idx++
        }
        return out
    }

    private fun buildIdentityLutBytes(): ByteArray {
        val out = ByteArray(LUT_BYTES)
        val maxIdx = (LUT_SIZE - 1).toFloat()
        var pos = 0
        for (b in 0 until LUT_SIZE) {
            val bv = ((b / maxIdx) * 255f).roundToInt().toByte()
            for (g in 0 until LUT_SIZE) {
                val gv = ((g / maxIdx) * 255f).roundToInt().toByte()
                for (r in 0 until LUT_SIZE) {
                    val rv = ((r / maxIdx) * 255f).roundToInt().toByte()
                    out[pos++] = rv
                    out[pos++] = gv
                    out[pos++] = bv
                }
            }
        }
        return out
    }

    private fun cacheKey(recipe: FilmRecipe, stock: FilmStock): String {
        // Kelvin warmth & tint run live at 0ms in GLSL shader, so LUT cache stays warm & instant!
        // v8_true_spectral: reflects true andreavolpato/spektrafilm hue_correction=0.0 + clean Fotufilm grain:0 + authentic paper mapping!
        val ver = "v8_true_spectral"
        val evStep = (recipe.exposureEv * 10f).roundToInt()
        val raw = "$ver|${stock.uid}|${recipe.paperId}|ev$evStep"
        val md = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return md.take(12).joinToString("") { "%02x".format(it) }
    }
}
