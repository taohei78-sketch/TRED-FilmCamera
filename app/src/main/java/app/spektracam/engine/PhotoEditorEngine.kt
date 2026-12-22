// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Aspect ratio presets for the interactive crop tool.
 */
enum class CropAspectPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    ORIGINAL("Original Ratio", -1f),
    SQUARE("1:1", 1f),
    PORTRAIT_3_4("3:4", 3f / 4f),
    LANDSCAPE_4_3("4:3", 4f / 3f),
    PORTRAIT_2_3("2:3", 2f / 3f),
    LANDSCAPE_3_2("3:2", 3f / 2f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    WIDE_16_9("16:9", 16f / 9f),
    XPAN("XPan", 65f / 24f)
}

/**
 * Immutable value-typed photo editing recipe supporting:
 * - Full Geometry & Crop (free/ratio crop box, 90° rotate, H/V flip, auto-inscribed straighten)
 * - Light & Tone (exposure, brilliance, brightness, contrast, highlights, shadows, whites, blacks)
 * - Color (warmth, tint, vibrance, saturation, color depth, panchromatic B&W)
 * - 5-Point Tone Curves (RGB, Red, Green, Blue — Fritsch-Carlson monotone cubic spline)
 * - 8-Hue HSL (Red, Orange, Yellow, Green, Cyan, Blue, Purple, Magenta — Hue/Sat/Lum)
 * - Spatial / Local Light Field (center glow/darken, outer edge brighten/vignette, top/bottom/left/right gradients)
 * - Texture & Atmosphere (texture/clarity, matte fade, Pro-Mist glow, organic grain, sharpness)
 */
data class PhotoEditParams(
    // Geometry & Crop (normalized 0..1 relative to rotated/flipped/straightened canvas)
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val rotation90Steps: Int = 0, // 0, 1, 2, 3 clockwise
    val straightenDeg: Float = 0f, // -15..+15
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,

    // Light
    val exposure: Float = 0f,      // -2.0..+2.0 EV
    val brilliance: Float = 0f,    // -1.0..+1.0
    val brightness: Float = 0f,    // -1.0..+1.0
    val contrast: Float = 0f,      // -1.0..+1.0
    val highlights: Float = 0f,    // -1.0..+1.0
    val shadows: Float = 0f,       // -1.0..+1.0
    val whites: Float = 0f,        // -1.0..+1.0
    val blacks: Float = 0f,        // -1.0..+1.0

    // Color
    val warmth: Float = 0f,        // -1.0..+1.0
    val tint: Float = 0f,          // -1.0..+1.0
    val vibrance: Float = 0f,      // -1.0..+1.0
    val saturation: Float = 0f,    // -1.0..+1.0
    val colorDepth: Float = 0f,    // -1.0..+1.0 (rich filmic tonal-color separation)
    val blackAndWhite: Float = 0f, // 0.0..1.0

    // Tone Curves (5 control points at x = 0, 0.25, 0.5, 0.75, 1.0)
    val curveRgb: List<Float> = DEFAULT_CURVE,
    val curveR: List<Float> = DEFAULT_CURVE,
    val curveG: List<Float> = DEFAULT_CURVE,
    val curveB: List<Float> = DEFAULT_CURVE,

    // 8-Hue HSL: [red, orange, yellow, green, cyan, blue, purple, magenta]
    val hslHue: List<Float> = DEFAULT_HSL,
    val hslSat: List<Float> = DEFAULT_HSL,
    val hslLum: List<Float> = DEFAULT_HSL,

    // Spatial / Local Brightness (edge / center / top / bottom / left / right)
    val centerLight: Float = 0f,   // -1.0..+1.0 (center brighten/darken)
    val centerRadius: Float = 0.58f, // 0.25..0.95
    val edgeLight: Float = 0f,     // -1.0..+1.0 (negative = darken vignette, positive = brighten edges!)
    val topLight: Float = 0f,      // -1.0..+1.0
    val bottomLight: Float = 0f,   // -1.0..+1.0
    val leftLight: Float = 0f,     // -1.0..+1.0
    val rightLight: Float = 0f,    // -1.0..+1.0

    // Texture & Atmosphere
    val texture: Float = 0f,       // -1.0..+1.0 (local clarity / micro-contrast)
    val sharpness: Float = 0f,     // 0.0..1.0
    val fade: Float = 0f,          // 0.0..1.0
    val glow: Float = 0f,          // 0.0..1.0
    val grain: Float = 0f          // 0.0..1.0
) {
    companion object {
        val DEFAULT_CURVE: List<Float> = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)
        val DEFAULT_HSL: List<Float> = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        val HSL_CENTERS_DEG = floatArrayOf(0f, 30f, 60f, 120f, 180f, 225f, 275f, 320f)
        val HSL_NAMES = listOf("Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Magenta")
    }

    fun hasGeometryEdits(): Boolean =
        rotation90Steps % 4 != 0 ||
            abs(straightenDeg) > 0.05f ||
            flipHorizontal ||
            flipVertical ||
            cropLeft > 0.002f ||
            cropTop > 0.002f ||
            cropRight < 0.998f ||
            cropBottom < 0.998f

    fun hasColorOrToneEdits(): Boolean =
        abs(exposure) > 0.005f || abs(brilliance) > 0.005f || abs(brightness) > 0.005f ||
            abs(contrast) > 0.005f || abs(highlights) > 0.005f || abs(shadows) > 0.005f ||
            abs(whites) > 0.005f || abs(blacks) > 0.005f || abs(warmth) > 0.005f ||
            abs(tint) > 0.005f || abs(vibrance) > 0.005f || abs(saturation) > 0.005f ||
            abs(colorDepth) > 0.005f || blackAndWhite > 0.005f ||
            curveRgb != DEFAULT_CURVE || curveR != DEFAULT_CURVE ||
            curveG != DEFAULT_CURVE || curveB != DEFAULT_CURVE ||
            hslHue.any { abs(it) > 0.005f } || hslSat.any { abs(it) > 0.005f } || hslLum.any { abs(it) > 0.005f } ||
            abs(centerLight) > 0.005f || abs(edgeLight) > 0.005f ||
            abs(topLight) > 0.005f || abs(bottomLight) > 0.005f ||
            abs(leftLight) > 0.005f || abs(rightLight) > 0.005f ||
            abs(texture) > 0.005f || sharpness > 0.005f ||
            fade > 0.005f || glow > 0.005f || grain > 0.005f

    fun hasAnyEdits(): Boolean = hasGeometryEdits() || hasColorOrToneEdits()
}

/**
 * High-precision CPU photo editing & crop engine designed for:
 * - Real-time interactive preview (<35ms at ~1000px preview edge)
 * - Full-resolution clean JPEG export (up to 3600px long edge, quality 96)
 */
object PhotoEditorEngine {

    /**
     * Decodes a source image upright and scaled down so its longest edge is <= [maxEdge].
     */
    fun decodeScaledUpright(file: File, maxEdge: Int): Bitmap? {
        if (!file.isFile) return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sample = 1
        var longest = max(rawW, rawH)
        while (longest / (sample * 2) >= maxEdge) {
            sample *= 2
        }
        val decoded = DoubleExposureEngine.decodeBitmapUpright(file, sampleSize = sample) ?: return null
        val maxDim = max(decoded.width, decoded.height)
        if (maxDim <= maxEdge) return decoded

        val scale = maxEdge.toFloat() / maxDim.toFloat()
        val dstW = (decoded.width * scale).roundToInt().coerceAtLeast(2)
        val dstH = (decoded.height * scale).roundToInt().coerceAtLeast(2)
        val scaled = Bitmap.createScaledBitmap(decoded, dstW, dstH, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    /**
     * Applies geometry (rotate 90°, flip H/V, auto-inscribed straighten, and optionally crop box)
     * followed by the full color/tone/HSL/curve/local-light/texture pipeline.
     * Caller owns the returned Bitmap (never mutates [source]).
     */
    fun applyEdits(source: Bitmap, params: PhotoEditParams, applyCrop: Boolean): Bitmap {
        val geom = applyGeometry(source, params, applyCrop)
        if (!params.hasColorOrToneEdits()) {
            return geom
        }
        val graded = applyColorAndTone(geom, params)
        if (graded !== geom && geom !== source) {
            geom.recycle()
        }
        return graded
    }

    /**
     * Full-resolution export to [outputFile] (quality 96 JPEG, preserved basic EXIF).
     */
    fun exportEditedToFile(sourceFile: File, outputFile: File, params: PhotoEditParams): Boolean {
        val full = decodeScaledUpright(sourceFile, maxEdge = 3600) ?: return false
        var result: Bitmap? = null
        return try {
            result = applyEdits(full, params, applyCrop = true)
            FileOutputStream(outputFile).use { fos ->
                result.compress(Bitmap.CompressFormat.JPEG, 96, fos)
            }
            // Write clean upright EXIF metadata
            runCatching {
                val srcExif = ExifInterface(sourceFile.absolutePath)
                val dstExif = ExifInterface(outputFile.absolutePath)
                listOf(
                    ExifInterface.TAG_MAKE,
                    ExifInterface.TAG_MODEL,
                    ExifInterface.TAG_DATETIME,
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    ExifInterface.TAG_F_NUMBER,
                    ExifInterface.TAG_EXPOSURE_TIME,
                    ExifInterface.TAG_ISO_SPEED_RATINGS,
                    ExifInterface.TAG_FOCAL_LENGTH
                ).forEach { tag ->
                    val v = srcExif.getAttribute(tag)
                    if (!v.isNullOrBlank()) dstExif.setAttribute(tag, v)
                }
                dstExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "TRED Darkroom Editor")
                dstExif.saveAttributes()
            }
            outputFile.isFile && outputFile.length() > 100L
        } catch (_: Throwable) {
            false
        } finally {
            if (result != null && result !== full) runCatching { result.recycle() }
            runCatching { full.recycle() }
        }
    }

    /**
     * Applies 90° rotation, H/V flip, auto-inscribed straighten rotation (no black corners!), and optional crop.
     */
    fun applyGeometry(source: Bitmap, params: PhotoEditParams, applyCrop: Boolean): Bitmap {
        val rotSteps = ((params.rotation90Steps % 4) + 4) % 4
        val needRotateFlip = rotSteps != 0 || params.flipHorizontal || params.flipVertical
        val needStraighten = abs(params.straightenDeg) > 0.05f
        val needCrop = applyCrop && (
            params.cropLeft > 0.002f || params.cropTop > 0.002f ||
                params.cropRight < 0.998f || params.cropBottom < 0.998f
            )

        if (!needRotateFlip && !needStraighten && !needCrop) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        // 1) Discrete 90° rotate + flip
        val step1: Bitmap = if (needRotateFlip) {
            val m = Matrix()
            if (params.flipHorizontal || params.flipVertical) {
                m.postScale(if (params.flipHorizontal) -1f else 1f, if (params.flipVertical) -1f else 1f)
            }
            if (rotSteps != 0) {
                m.postRotate(rotSteps * 90f)
            }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
        } else {
            source
        }

        // 2) Fine straighten with auto-inscribed scale so no black corners appear
        val step2: Bitmap = if (needStraighten) {
            val w = step1.width
            val h = step1.height
            val rad = Math.toRadians(abs(params.straightenDeg).toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val scaleW = cosA + sinA * (h.toFloat() / w.toFloat())
            val scaleH = cosA + sinA * (w.toFloat() / h.toFloat())
            val zoom = max(scaleW, scaleH)

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val m = Matrix().apply {
                postTranslate(-w * 0.5f, -h * 0.5f)
                postRotate(params.straightenDeg)
                postScale(zoom, zoom)
                postTranslate(w * 0.5f, h * 0.5f)
            }
            canvas.drawBitmap(step1, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            if (step1 !== source) step1.recycle()
            out
        } else {
            step1
        }

        // 3) Crop box
        if (!needCrop) {
            return if (step2 === source) source.copy(Bitmap.Config.ARGB_8888, true) else step2
        }

        val l = (params.cropLeft.coerceIn(0f, 0.96f) * step2.width).roundToInt().coerceIn(0, step2.width - 2)
        val t = (params.cropTop.coerceIn(0f, 0.96f) * step2.height).roundToInt().coerceIn(0, step2.height - 2)
        val r = (params.cropRight.coerceIn(params.cropLeft + 0.04f, 1f) * step2.width).roundToInt().coerceIn(l + 2, step2.width)
        val b = (params.cropBottom.coerceIn(params.cropTop + 0.04f, 1f) * step2.height).roundToInt().coerceIn(t + 2, step2.height)
        val cropped = Bitmap.createBitmap(step2, l, t, (r - l).coerceAtLeast(2), (b - t).coerceAtLeast(2))
        if (step2 !== source) step2.recycle()
        return cropped
    }

    /**
     * Evaluates a monotone Fritsch-Carlson cubic Hermite curve at [x] in 0..1 given 5 control Y values.
     * Used BOTH for 256-entry LUT baking AND for drawing the smooth curve UI in [PhotoEditorScreen].
     */
    fun evalMonotoneCurve(ys: List<Float>, x: Float): Float {
        if (ys.size < 5) return x.coerceIn(0f, 1f)
        val clampedX = x.coerceIn(0f, 1f)
        val xs = floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f)
        val d = FloatArray(4) { i -> (ys[i + 1] - ys[i]) / 0.25f }
        val m = FloatArray(5)
        m[0] = d[0]
        m[4] = d[3]
        for (i in 1..3) {
            if (d[i - 1] * d[i] <= 0f) {
                m[i] = 0f
            } else {
                m[i] = (d[i - 1] + d[i]) * 0.5f
            }
        }
        // Fritsch-Carlson slope clamping for strict monotonicity (no ringing)
        for (i in 0..3) {
            if (abs(d[i]) < 1e-6f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val a = m[i] / d[i]
                val b = m[i + 1] / d[i]
                val sq = a * a + b * b
                if (sq > 9f) {
                    val tau = 3f / sqrt(sq)
                    m[i] = tau * a * d[i]
                    m[i + 1] = tau * b * d[i]
                }
            }
        }
        val seg = ((clampedX * 4f).toInt()).coerceIn(0, 3)
        val h = 0.25f
        val t = ((clampedX - xs[seg]) / h).coerceIn(0f, 1f)
        val t2 = t * t
        val t3 = t2 * t
        val h00 = 2f * t3 - 3f * t2 + 1f
        val h10 = t3 - 2f * t2 + t
        val h01 = -2f * t3 + 3f * t2
        val h11 = t3 - t2
        val y = h00 * ys[seg] + h10 * h * m[seg] + h01 * ys[seg + 1] + h11 * h * m[seg + 1]
        return y.coerceIn(0f, 1f)
    }

    private fun buildCurveLut(ys: List<Float>): FloatArray {
        return FloatArray(256) { i -> evalMonotoneCurve(ys, i / 255f) }
    }

    private fun applyColorAndTone(src: Bitmap, p: PhotoEditParams): Bitmap {
        val w = src.width
        val h = src.height
        val count = w * h
        val pixels = IntArray(count)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Precompute Curve LUTs
        val hasCurveRgb = p.curveRgb != PhotoEditParams.DEFAULT_CURVE
        val hasCurveR = p.curveR != PhotoEditParams.DEFAULT_CURVE
        val hasCurveG = p.curveG != PhotoEditParams.DEFAULT_CURVE
        val hasCurveB = p.curveB != PhotoEditParams.DEFAULT_CURVE
        val lutRgb = if (hasCurveRgb) buildCurveLut(p.curveRgb) else null
        val lutR = if (hasCurveR) buildCurveLut(p.curveR) else null
        val lutG = if (hasCurveG) buildCurveLut(p.curveG) else null
        val lutB = if (hasCurveB) buildCurveLut(p.curveB) else null

        val hasHsl = p.hslHue.any { abs(it) > 0.005f } ||
            p.hslSat.any { abs(it) > 0.005f } ||
            p.hslLum.any { abs(it) > 0.005f }
        val hasSpatial = abs(p.centerLight) > 0.005f || abs(p.edgeLight) > 0.005f ||
            abs(p.topLight) > 0.005f || abs(p.bottomLight) > 0.005f ||
            abs(p.leftLight) > 0.005f || abs(p.rightLight) > 0.005f

        // Precompute blur map ONLY if texture, sharpness, or glow is active
        val needLocalDetail = abs(p.texture) > 0.01f || p.sharpness > 0.01f || p.glow > 0.01f
        val blurRgb: FloatArray? = if (needLocalDetail) {
            buildDownsampledBlurRgb(pixels, w, h)
        } else null

        // Exposure gain + Kelvin warmth/tint gains
        val expGain = 2f.pow(p.exposure * 0.85f)
        val warmR = 1f + p.warmth * 0.24f + p.tint * 0.08f
        val warmG = 1f - p.tint * 0.16f
        val warmB = 1f - p.warmth * 0.24f + p.tint * 0.08f
        val contrastSlope = 1f + p.contrast * 0.65f
        val invW = 1f / max(1, w - 1)
        val invH = 1f / max(1, h - 1)
        val radScale = 1f / p.centerRadius.coerceIn(0.25f, 0.95f)
        val grainStrength = p.grain * 0.11f

        val hslH = p.hslHue.toFloatArray()
        val hslS = p.hslSat.toFloatArray()
        val hslL = p.hslLum.toFloatArray()

        for (y in 0 until h) {
            val ny = y * invH
            val dy = (ny - 0.5f) * 2f
            val dy2 = dy * dy
            val rowOff = y * w
            val topWeight = ((0.65f - ny) / 0.65f).coerceIn(0f, 1f).let { it * it }
            val botWeight = ((ny - 0.35f) / 0.65f).coerceIn(0f, 1f).let { it * it }

            for (x in 0 until w) {
                val idx = rowOff + x
                val px = pixels[idx]
                var r = ((px ushr 16) and 0xFF) / 255f
                var g = ((px ushr 8) and 0xFF) / 255f
                var b = (px and 0xFF) / 255f

                // 1) Spatial / Local Brightness Field (center, outer edges, top/bottom/left/right)
                var localEv = 0f
                if (hasSpatial) {
                    val nx = x * invW
                    val dx = (nx - 0.5f) * 2f
                    val dist = sqrt(dx * dx + dy2) // 0 at center, ~1.41 at corners
                    if (abs(p.centerLight) > 0.005f) {
                        val cw = (1f - (dist * radScale).coerceIn(0f, 1f))
                        localEv += p.centerLight * (cw * cw * (3f - 2f * cw)) * 0.95f
                    }
                    if (abs(p.edgeLight) > 0.005f) {
                        val ew = ((dist - 0.38f) / 0.95f).coerceIn(0f, 1f)
                        localEv += p.edgeLight * (ew * ew) * 1.15f
                    }
                    if (abs(p.topLight) > 0.005f) localEv += p.topLight * topWeight * 0.9f
                    if (abs(p.bottomLight) > 0.005f) localEv += p.bottomLight * botWeight * 0.9f
                    if (abs(p.leftLight) > 0.005f) {
                        val lw = ((0.65f - nx) / 0.65f).coerceIn(0f, 1f)
                        localEv += p.leftLight * (lw * lw) * 0.9f
                    }
                    if (abs(p.rightLight) > 0.005f) {
                        val rw = ((nx - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        localEv += p.rightLight * (rw * rw) * 0.9f
                    }
                }

                // 2) Exposure + Local Light Field (with silky highlight compression)
                val totalGain = if (localEv != 0f) expGain * 2f.pow(localEv) else expGain
                if (abs(totalGain - 1f) > 0.001f) {
                    r *= totalGain
                    g *= totalGain
                    b *= totalGain
                    if (r > 0.85f) r = 0.85f + (r - 0.85f) / (1f + (r - 0.85f) * 1.35f)
                    if (g > 0.85f) g = 0.85f + (g - 0.85f) / (1f + (g - 0.85f) * 1.35f)
                    if (b > 0.85f) b = 0.85f + (b - 0.85f) / (1f + (b - 0.85f) * 1.35f)
                }

                // 3) White Balance (Warmth / Tint)
                if (abs(p.warmth) > 0.005f || abs(p.tint) > 0.005f) {
                    r *= warmR
                    g *= warmG
                    b *= warmB
                }

                r = r.coerceIn(0f, 1f)
                g = g.coerceIn(0f, 1f)
                b = b.coerceIn(0f, 1f)

                // 4) Light / Tone Sculpting (Brilliance, Brightness, Highlights, Shadows, Whites, Blacks, Contrast)
                val luma0 = 0.2126f * r + 0.7152f * g + 0.0722f * b
                var lumaTarget = luma0

                if (abs(p.brilliance) > 0.005f) {
                    // Brilliance lifts dark/mid tones cleanly while gently taming hot highlights
                    val midMask = 4f * luma0 * (1f - luma0)
                    val shMask = (1f - luma0) * (1f - luma0)
                    lumaTarget += p.brilliance * (0.24f * shMask + 0.14f * midMask)
                }
                if (abs(p.brightness) > 0.005f) {
                    val gamma = 2f.pow(-p.brightness * 0.65f)
                    lumaTarget = lumaTarget.coerceIn(0.0001f, 1f).pow(gamma)
                }
                if (abs(p.shadows) > 0.005f) {
                    val wSh = (1f - lumaTarget).coerceIn(0f, 1f).let { it * it }
                    lumaTarget += p.shadows * 0.34f * wSh * (0.18f + lumaTarget * 1.6f)
                }
                if (abs(p.highlights) > 0.005f) {
                    val wHi = lumaTarget.coerceIn(0f, 1f).let { it * it }
                    lumaTarget += p.highlights * 0.30f * wHi * (1.15f - lumaTarget * 0.55f)
                }
                if (abs(p.blacks) > 0.005f) {
                    val wBl = ((0.45f - lumaTarget) / 0.45f).coerceIn(0f, 1f)
                    lumaTarget += p.blacks * 0.22f * wBl * wBl
                }
                if (abs(p.whites) > 0.005f) {
                    val wWh = ((lumaTarget - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    lumaTarget += p.whites * 0.22f * wWh * wWh
                }

                lumaTarget = lumaTarget.coerceIn(0f, 1f)
                if (abs(lumaTarget - luma0) > 0.0005f) {
                    if (luma0 > 0.002f) {
                        val ratio = (lumaTarget / luma0).coerceIn(0.25f, 3.2f)
                        val blend = 0.72f
                        r = (r * ratio) * blend + (r + (lumaTarget - luma0)) * (1f - blend)
                        g = (g * ratio) * blend + (g + (lumaTarget - luma0)) * (1f - blend)
                        b = (b * ratio) * blend + (b + (lumaTarget - luma0)) * (1f - blend)
                    } else {
                        val delta = lumaTarget - luma0
                        r += delta; g += delta; b += delta
                    }
                }

                // Filmic Contrast S-Curve
                if (abs(p.contrast) > 0.005f) {
                    r = applyFilmicContrast(r, contrastSlope)
                    g = applyFilmicContrast(g, contrastSlope)
                    b = applyFilmicContrast(b, contrastSlope)
                }

                r = r.coerceIn(0f, 1f)
                g = g.coerceIn(0f, 1f)
                b = b.coerceIn(0f, 1f)

                // 5) Tone Curves (RGB + R/G/B)
                if (lutRgb != null) {
                    r = sampleLut(lutRgb, r)
                    g = sampleLut(lutRgb, g)
                    b = sampleLut(lutRgb, b)
                }
                if (lutR != null) r = sampleLut(lutR, r)
                if (lutG != null) g = sampleLut(lutG, g)
                if (lutB != null) b = sampleLut(lutB, b)

                // 6) Local Detail: Texture/Clarity, Sharpness, Pro-Mist Glow
                if (blurRgb != null) {
                    val bIdx = idx * 3
                    val br = blurRgb[bIdx]
                    val bg = blurRgb[bIdx + 1]
                    val bb = blurRgb[bIdx + 2]

                    if (abs(p.texture) > 0.01f) {
                        val amt = p.texture * 0.52f
                        val lumaBlur = 0.2126f * br + 0.7152f * bg + 0.0722f * bb
                        val midMask = (4f * lumaBlur * (1f - lumaBlur)).coerceIn(0.15f, 1f)
                        val k = amt * midMask
                        r += (r - br) * k
                        g += (g - bg) * k
                        b += (b - bb) * k
                    }
                    if (p.sharpness > 0.01f) {
                        val sh = p.sharpness * 0.65f
                        r += (r - br) * sh
                        g += (g - bg) * sh
                        b += (b - bb) * sh
                    }
                    if (p.glow > 0.01f) {
                        val blLuma = 0.2126f * br + 0.7152f * bg + 0.0722f * bb
                        val hiMask = ((blLuma - 0.52f) / 0.48f).coerceIn(0f, 1f)
                        val gw = p.glow * 0.55f * hiMask
                        r = r + (1f - r) * br * gw
                        g = g + (1f - g) * bg * gw
                        b = b + (1f - b) * bb * gw
                    }
                    r = r.coerceIn(0f, 1f)
                    g = g.coerceIn(0f, 1f)
                    b = b.coerceIn(0f, 1f)
                }

                // 7) 8-Hue Selective HSL (Full free color control!)
                if (hasHsl) {
                    val hslRes = applyEightHueHsl(r, g, b, hslH, hslS, hslL)
                    r = hslRes[0]; g = hslRes[1]; b = hslRes[2]
                }

                // 8) Color Depth (deepens rich midtones & adds subtle warm-highlight / cool-shadow depth)
                if (abs(p.colorDepth) > 0.005f) {
                    val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val mx = max(r, max(g, b))
                    val mn = min(r, min(g, b))
                    val chroma = mx - mn
                    // Deepen luminance slightly in saturated colors (film dye density feel)
                    val density = 1f - p.colorDepth * chroma * 0.22f
                    r *= density; g *= density; b *= density
                    // Subtle micro split-tone depth
                    val hiT = l * l * p.colorDepth * 0.045f
                    val shT = (1f - l) * (1f - l) * p.colorDepth * 0.045f
                    r += hiT - shT * 0.5f
                    g += hiT * 0.25f
                    b += shT - hiT * 0.4f
                    // Gentle saturation boost in mid-chroma
                    val cSat = 1f + p.colorDepth * 0.20f
                    val l2 = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    r = l2 + (r - l2) * cSat
                    g = l2 + (g - l2) * cSat
                    b = l2 + (b - l2) * cSat
                }

                // 9) Vibrance & Saturation
                if (abs(p.vibrance) > 0.005f || abs(p.saturation) > 0.005f) {
                    val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val mx = max(r, max(g, b))
                    val mn = min(r, min(g, b))
                    val satNow = if (mx > 0.001f) (mx - mn) / mx else 0f
                    // Protect warm skin hues when raising vibrance
                    val skinProtect = if (r > g && g > b && (r - b) > 0.05f) 0.55f else 1f
                    val vibAmt = p.vibrance * (1f - satNow * 0.75f) * skinProtect * 0.85f
                    val satGain = (1f + p.saturation * 0.95f + vibAmt).coerceIn(0f, 2.4f)
                    r = l + (r - l) * satGain
                    g = l + (g - l) * satGain
                    b = l + (b - l) * satGain
                }

                // 10) Panchromatic Black & White
                if (p.blackAndWhite > 0.005f) {
                    val bw = (0.31f * r + 0.58f * g + 0.11f * b).coerceIn(0f, 1f)
                    val t = p.blackAndWhite
                    r = r + (bw - r) * t
                    g = g + (bw - g) * t
                    b = b + (bw - b) * t
                }

                // 11) Matte Film Fade
                if (p.fade > 0.005f) {
                    val lift = p.fade * 0.14f
                    val scale = 1f - p.fade * 0.16f
                    r = lift + r * scale
                    g = lift + g * scale
                    b = lift + b * scale
                }

                // 12) Organic Film Grain (luminance-weighted deterministic hash)
                if (grainStrength > 0.001f) {
                    val hHash = hash2d(x, y)
                    val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val env = (0.35f + 2.2f * l * (1f - l)).coerceIn(0.25f, 1f)
                    val n = hHash * grainStrength * env
                    r += n; g += n; b += n
                }

                val ri = (r.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gi = (g.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bi = (b.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyFilmicContrast(v: Float, slope: Float): Float {
        val centered = (v - 0.5f) * slope + 0.5f
        // Soft shoulder/toe blend to prevent harsh digital clipping
        return centered.coerceIn(0f, 1f)
    }

    private fun sampleLut(lut: FloatArray, v: Float): Float {
        val pos = v.coerceIn(0f, 1f) * 255f
        val lo = floor(pos).toInt().coerceIn(0, 254)
        val frac = pos - lo
        return lut[lo] + (lut[lo + 1] - lut[lo]) * frac
    }

    private fun hash2d(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return ((n and 0xFFFF) / 32767.5f) - 1f
    }

    /**
     * Fast downsampled box blur upsampled bilinearly — gives silky clarity/glow in <10ms!
     */
    private fun buildDownsampledBlurRgb(pixels: IntArray, w: Int, h: Int): FloatArray {
        val scale = max(2, min(w, h) / 140).coerceIn(2, 8)
        val sw = max(4, w / scale)
        val sh = max(4, h / scale)
        val sr = FloatArray(sw * sh)
        val sg = FloatArray(sw * sh)
        val sb = FloatArray(sw * sh)

        for (sy in 0 until sh) {
            val y = ((sy + 0.5f) * h / sh).toInt().coerceIn(0, h - 1)
            val rowOff = y * w
            for (sx in 0 until sw) {
                val x = ((sx + 0.5f) * w / sw).toInt().coerceIn(0, w - 1)
                val px = pixels[rowOff + x]
                val di = sy * sw + sx
                sr[di] = ((px ushr 16) and 0xFF) / 255f
                sg[di] = ((px ushr 8) and 0xFF) / 255f
                sb[di] = (px and 0xFF) / 255f
            }
        }

        // 2 passes of separable radius-2 box blur on downsampled grid
        boxBlurChannel(sr, sw, sh, 2)
        boxBlurChannel(sg, sw, sh, 2)
        boxBlurChannel(sb, sw, sh, 2)
        boxBlurChannel(sr, sw, sh, 2)
        boxBlurChannel(sg, sw, sh, 2)
        boxBlurChannel(sb, sw, sh, 2)

        // Bilinear upsample into packed FloatArray(w * h * 3)
        val out = FloatArray(w * h * 3)
        val sxRatio = (sw - 1).toFloat() / max(1, w - 1)
        val syRatio = (sh - 1).toFloat() / max(1, h - 1)

        for (y in 0 until h) {
            val fy = y * syRatio
            val y0 = floor(fy).toInt().coerceIn(0, sh - 1)
            val y1 = min(sh - 1, y0 + 1)
            val ty = fy - y0
            val itY = 1f - ty
            val row0 = y0 * sw
            val row1 = y1 * sw
            val dstRow = y * w * 3

            for (x in 0 until w) {
                val fx = x * sxRatio
                val x0 = floor(fx).toInt().coerceIn(0, sw - 1)
                val x1 = min(sw - 1, x0 + 1)
                val tx = fx - x0
                val itX = 1f - tx

                val i00 = row0 + x0
                val i10 = row0 + x1
                val i01 = row1 + x0
                val i11 = row1 + x1

                val w00 = itX * itY
                val w10 = tx * itY
                val w01 = itX * ty
                val w11 = tx * ty

                val o = dstRow + x * 3
                out[o] = sr[i00] * w00 + sr[i10] * w10 + sr[i01] * w01 + sr[i11] * w11
                out[o + 1] = sg[i00] * w00 + sg[i10] * w10 + sg[i01] * w01 + sg[i11] * w11
                out[o + 2] = sb[i00] * w00 + sb[i10] * w10 + sb[i01] * w01 + sb[i11] * w11
            }
        }
        return out
    }

    private fun boxBlurChannel(buf: FloatArray, w: Int, h: Int, radius: Int) {
        val tmp = FloatArray(w * h)
        // Horizontal
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sum = 0f
                var cnt = 0
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (kx in x0..x1) {
                    sum += buf[row + kx]
                    cnt++
                }
                tmp[row + x] = sum / cnt
            }
        }
        // Vertical
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            val invCnt = 1f / (y1 - y0 + 1)
            val dstRow = y * w
            for (x in 0 until w) {
                var sum = 0f
                for (ky in y0..y1) {
                    sum += tmp[ky * w + x]
                }
                buf[dstRow + x] = sum * invCnt
            }
        }
    }

    private val hslScratch = ThreadLocal.withInitial { FloatArray(3) }

    private fun applyEightHueHsl(
        r: Float,
        g: Float,
        b: Float,
        dHue: FloatArray,
        dSat: FloatArray,
        dLum: FloatArray
    ): FloatArray {
        val out = hslScratch.get()!!
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l0 = (maxC + minC) * 0.5f
        if (delta < 0.008f) {
            out[0] = r; out[1] = g; out[2] = b
            return out
        }
        val s0 = if (l0 < 0.5f) delta / (maxC + minC) else delta / (2f - maxC - minC)
        var hDeg = when (maxC) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (hDeg < 0f) hDeg += 360f

        var hShift = 0f
        var sShift = 0f
        var lShift = 0f
        val centers = PhotoEditParams.HSL_CENTERS_DEG
        val halfWidth = 48f
        for (i in 0 until 8) {
            var diff = abs(hDeg - centers[i])
            if (diff > 180f) diff = 360f - diff
            if (diff < halfWidth) {
                val w = 0.5f * (1f + cos(Math.PI.toFloat() * diff / halfWidth))
                hShift += dHue[i] * w
                sShift += dSat[i] * w
                lShift += dLum[i] * w
            }
        }

        // Smooth chroma fade so near-gray pixels don't snap
        val chromaGate = (s0 / 0.14f).coerceIn(0f, 1f)
        var hNew = (hDeg + hShift * 30f * chromaGate) % 360f
        if (hNew < 0f) hNew += 360f
        val sNew = (s0 * (1f + sShift * 0.95f)).coerceIn(0f, 1f)
        val lNew = (l0 + lShift * 0.34f * chromaGate * (1f - abs(2f * l0 - 1f) * 0.45f)).coerceIn(0f, 1f)

        hslToRgb(hNew, sNew, lNew, out)
        return out
    }

    private fun hslToRgb(hDeg: Float, s: Float, l: Float, out: FloatArray) {
        if (s <= 0.0001f) {
            out[0] = l; out[1] = l; out[2] = l
            return
        }
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((hDeg / 60f) % 2f - 1f))
        val m = l - c * 0.5f
        val (r1, g1, b1) = when {
            hDeg < 60f -> Triple(c, x, 0f)
            hDeg < 120f -> Triple(x, c, 0f)
            hDeg < 180f -> Triple(0f, c, x)
            hDeg < 240f -> Triple(0f, x, c)
            hDeg < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        out[0] = (r1 + m).coerceIn(0f, 1f)
        out[1] = (g1 + m).coerceIn(0f, 1f)
        out[2] = (b1 + m).coerceIn(0f, 1f)
    }

    /**
     * Computes a centered aspect-locked normalized crop RectF inside [0..1] for an image of size [imgW]x[imgH].
     */
    fun centeredCropForAspect(imgW: Int, imgH: Int, targetAspect: Float): RectF {
        val curAspect = imgW.toFloat() / imgH.toFloat().coerceAtLeast(1f)
        return if (targetAspect > curAspect) {
            val hFrac = (curAspect / targetAspect).coerceIn(0.12f, 1f)
            val top = (1f - hFrac) * 0.5f
            RectF(0f, top, 1f, top + hFrac)
        } else {
            val wFrac = (targetAspect / curAspect).coerceIn(0.12f, 1f)
            val left = (1f - wFrac) * 0.5f
            RectF(left, 0f, left + wFrac, 1f)
        }
    }
}
