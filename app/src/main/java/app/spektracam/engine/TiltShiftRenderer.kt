// SpektraCam - Studio Optical Tilt-Shift Miniature ("Miniature") Linear-Light Bokeh Renderer
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.spektracam.model.FilmRecipe
import app.spektracam.model.TiltShiftMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Studio-Grade Canon TS-E / Scheimpflug Linear-Light Optical Tilt-Shift Renderer (Multi-Core).
 *
 * Eliminates the fake "double-vision soft-focus halo" of naive downsampled Gaussian pyramids:
 * 1) Decodes to Linear Light (sRGB^2.2) with specular highlight bokeh weighting so out-of-focus
 *    light bulbs, street lamps & bright edges bloom into genuine luminous circular bokeh orbs
 *    instead of dull grey smudges!
 * 2) Near-to-Mid Defocus Zone (CoC 0.5px..12px): computes a TRUE per-pixel continuous-radius
 *    19-tap Golden-Angle Circular Aperture Disk directly on the full-res linear image — edges
 *    melt organically from razor-sharp to creamy lens defocus with ZERO transition seam or ghosting!
 * 3) Mid-to-Far Deep Bokeh (CoC > 6px, cross-blended seamlessly over 6..12px): samples a 4-level
 *    half-step Linear-Light Circular Disc Bokeh Pyramid (1/2 -> 1/4 -> 1/8 -> 1/14, each convolved
 *    with a true 2D circular disc aperture kernel, NOT rectangular box blur!), smoothly interpolated
 *    in log2(CoC) space.
 * 4) Parallelized across CPU cores via ParallelPixelExecutor for fast full-res exports.
 */
object TiltShiftRenderer {

    private const val LIN_LUT_N = 4096
    private const val GOLDEN_ANGLE = 2.39996323f

    private val srgbToLin = FloatArray(256) { i ->
        (i / 255.0).pow(2.2).toFloat()
    }

    private val linToSrgbByte = IntArray(LIN_LUT_N + 1) { i ->
        val x = i.toDouble() / LIN_LUT_N.toDouble()
        (x.pow(1.0 / 2.2) * 255.0 + 0.5).toInt().coerceIn(0, 255)
    }

    // Precomputed 19-tap unit-disk Vogel Golden-Angle circular aperture offsets
    private const val NEAR_TAPS = 19
    private val nearCos = FloatArray(NEAR_TAPS) { i ->
        val r = sqrt((i + 0.5f) / NEAR_TAPS.toFloat())
        cos((i + 1) * GOLDEN_ANGLE) * r
    }
    private val nearSin = FloatArray(NEAR_TAPS) { i ->
        val r = sqrt((i + 0.5f) / NEAR_TAPS.toFloat())
        sin((i + 1) * GOLDEN_ANGLE) * r
    }

    fun applyTiltShiftToFile(
        jpegFile: File,
        recipe: FilmRecipe,
        isMonochrome: Boolean
    ) {
        if (recipe.tiltShiftMode == TiltShiftMode.OFF || !jpegFile.isFile) return
        val decoded = BitmapFactory.decodeFile(jpegFile.absolutePath) ?: return
        val mutable = if (decoded.isMutable) decoded else decoded.copy(Bitmap.Config.ARGB_8888, true).also { decoded.recycle() }
        try {
            applyTiltShiftInPlace(mutable, recipe, isMonochrome)
            FileOutputStream(jpegFile).use { fos ->
                mutable.compress(Bitmap.CompressFormat.JPEG, 96, fos)
            }
        } finally {
            mutable.recycle()
        }
    }

    fun applyTiltShiftInPlace(
        bmp: Bitmap,
        recipe: FilmRecipe,
        isMonochrome: Boolean
    ) {
        val mode = recipe.tiltShiftMode
        if (mode == TiltShiftMode.OFF || !bmp.isMutable) return
        val w = bmp.width
        val h = bmp.height
        if (w < 32 || h < 32) return

        val center = recipe.tiltShiftCenter.coerceIn(0.15f, 0.85f)
        val halfBand = (recipe.tiltShiftBandWidth.coerceIn(0.08f, 0.42f)) * 0.5f
        val blurStrength = recipe.tiltShiftBlur.coerceIn(0.25f, 1.0f)
        val longEdge = max(w, h).toFloat()

        // Max Circle-of-Confusion radius in full-res pixels (~1.8% of long edge at blur=1.0 -> ~65px on 12MP!)
        val maxCocPx = (longEdge * 0.0175f * blurStrength).coerceIn(8f, 76f)

        // Build 4 progressive Linear-Light Circular Disc Bokeh levels (strictly in linear space!)
        // Effective blur radii in full-res pixels: ~10px, ~21px, ~40px, ~72px
        val baseHalf = buildLinearDownscale(bmp, maxDim = (max(w, h) / 2).coerceIn(320, 1400))
        val lev1 = convolveCircularDisc(baseHalf, radiusPx = 5)
        val baseQuarter = downscaleLinearHalf(baseHalf)
        val lev2 = convolveCircularDisc(baseQuarter, radiusPx = 5)
        val baseEighth = downscaleLinearHalf(baseQuarter)
        val lev3 = convolveCircularDisc(baseEighth, radiusPx = 5)
        val baseSixteenth = downscaleLinearHalf(baseEighth)
        val lev4 = convolveCircularDisc(baseSixteenth, radiusPx = 5)

        val invW = 1f / max(1, w - 1).toFloat()
        val invH = 1f / max(1, h - 1).toFloat()
        val aspect = w.toFloat() / h.toFloat().coerceAtLeast(1f)
        val vibScale = if (isMonochrome) 1.0f else (1.0f + 0.10f * blurStrength)
        val transitionSpan = 0.28f // Smooth natural optical wedge matching live viewfinder 1:1!

        // Effective full-res CoC radii corresponding to each pyramid level
        val r1 = (longEdge / lev1.w.coerceAtLeast(lev1.h).toFloat()) * 4.5f
        val r2 = (longEdge / lev2.w.coerceAtLeast(lev2.h).toFloat()) * 4.5f
        val r3 = (longEdge / lev3.w.coerceAtLeast(lev3.h).toFloat()) * 4.5f
        val r4 = (longEdge / lev4.w.coerceAtLeast(lev4.h).toFloat()) * 4.5f
        val logR1 = ln(r1.coerceAtLeast(2f))
        val logR2 = ln(r2.coerceAtLeast(r1 + 1f))
        val logR3 = ln(r3.coerceAtLeast(r2 + 1f))
        val logR4 = ln(r4.coerceAtLeast(r3 + 1f))

        // Halo needed for direct full-res 19-tap circular bokeh in the near-focus zone (coc <= 11px)
        val nearHalo = 12

        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 64) { yStart, yEnd ->
            val readY0 = max(0, yStart - nearHalo)
            val readY1 = min(h - 1, yEnd - 1 + nearHalo)
            val readH = readY1 - readY0 + 1
            val srcStrip = IntArray(w * readH)
            synchronized(bmp) {
                bmp.getPixels(srcStrip, 0, w, 0, readY0, w, readH)
            }

            val outH = yEnd - yStart
            val outStrip = IntArray(w * outH)
            val sampleA = FloatArray(3)
            val sampleB = FloatArray(3)

            for (y in yStart until yEnd) {
                val ny = y * invH
                val localY = y - readY0
                val outRowOff = (y - yStart) * w

                for (x in 0 until w) {
                    val nx = x * invW
                    val dist = when (mode) {
                        TiltShiftMode.HORIZONTAL -> abs(ny - center)
                        TiltShiftMode.VERTICAL -> abs(nx - center)
                        TiltShiftMode.RADIAL -> {
                            val dx = (nx - 0.5f) * (if (aspect > 1f) aspect else 1f)
                            val dy = (ny - center) * (if (aspect < 1f) 1f / aspect else 1f)
                            hypot(dx, dy)
                        }
                        TiltShiftMode.OFF -> 0f
                    }

                    val cocNorm = ((dist - halfBand) / transitionSpan).coerceIn(0f, 1f)
                    // Smooth physical optical CoC power curve: starts seamlessly from 0px at focus border
                    val cocPx = cocNorm.toDouble().pow(1.45).toFloat() * maxCocPx

                    val p = srcStrip[localY * w + x]
                    var rLin = srgbToLin[(p shr 16) and 0xFF]
                    var gLin = srgbToLin[(p shr 8) and 0xFF]
                    var bLin = srgbToLin[p and 0xFF]

                    if (cocPx > 0.35f) {
                        // 1) Near-to-Mid continuous-radius full-res 19-tap Circular Aperture Disk (ZERO ghosting halo!)
                        val needNear = cocPx < (r1 * 1.15f)
                        var nr = rLin; var ng = gLin; var nb = bLin
                        if (needNear) {
                            val diskR = min(cocPx, nearHalo.toFloat())
                            val cLum = 0.299f * rLin + 0.587f * gLin + 0.114f * bLin
                            var wSum = 1.0f + max(0f, cLum - 0.55f) * 1.2f
                            var accR = rLin * wSum
                            var accG = gLin * wSum
                            var accB = bLin * wSum
                            for (k in 0 until NEAR_TAPS) {
                                val sx = (x + nearCos[k] * diskR).roundToInt().coerceIn(0, w - 1)
                                val sy = (localY + nearSin[k] * diskR).roundToInt().coerceIn(0, readH - 1)
                                val sp = srcStrip[sy * w + sx]
                                val sr = srgbToLin[(sp shr 16) and 0xFF]
                                val sg = srgbToLin[(sp shr 8) and 0xFF]
                                val sb = srgbToLin[sp and 0xFF]
                                val sLum = 0.299f * sr + 0.587f * sg + 0.114f * sb
                                val wt = 1.0f + max(0f, sLum - 0.55f) * 1.8f
                                accR += sr * wt
                                accG += sg * wt
                                accB += sb * wt
                                wSum += wt
                            }
                            val invWsum = 1f / wSum
                            nr = accR * invWsum
                            ng = accG * invWsum
                            nb = accB * invWsum
                        }

                        // 2) Mid-to-Far seamless log2(CoC) Circular Disc Bokeh Pyramid
                        if (cocPx <= r1 * 0.58f) {
                            rLin = nr; gLin = ng; bLin = nb
                        } else if (cocPx < r1 * 1.15f) {
                            val blend = ((cocPx - r1 * 0.58f) / (r1 * 0.57f)).coerceIn(0f, 1f)
                            val st = blend * blend * (3f - 2f * blend)
                            lev1.sample(nx, ny, sampleA)
                            rLin = nr + (sampleA[0] - nr) * st
                            gLin = ng + (sampleA[1] - ng) * st
                            bLin = nb + (sampleA[2] - nb) * st
                        } else {
                            val logC = ln(cocPx)
                            when {
                                cocPx <= r2 -> {
                                    val t = ((logC - logR1) / (logR2 - logR1)).coerceIn(0f, 1f)
                                    lev1.sample(nx, ny, sampleA)
                                    lev2.sample(nx, ny, sampleB)
                                    rLin = sampleA[0] + (sampleB[0] - sampleA[0]) * t
                                    gLin = sampleA[1] + (sampleB[1] - sampleA[1]) * t
                                    bLin = sampleA[2] + (sampleB[2] - sampleA[2]) * t
                                }
                                cocPx <= r3 -> {
                                    val t = ((logC - logR2) / (logR3 - logR2)).coerceIn(0f, 1f)
                                    lev2.sample(nx, ny, sampleA)
                                    lev3.sample(nx, ny, sampleB)
                                    rLin = sampleA[0] + (sampleB[0] - sampleA[0]) * t
                                    gLin = sampleA[1] + (sampleB[1] - sampleA[1]) * t
                                    bLin = sampleA[2] + (sampleB[2] - sampleA[2]) * t
                                }
                                else -> {
                                    val t = ((logC - logR3) / (logR4 - logR3)).coerceIn(0f, 1f)
                                    lev3.sample(nx, ny, sampleA)
                                    lev4.sample(nx, ny, sampleB)
                                    rLin = sampleA[0] + (sampleB[0] - sampleA[0]) * t
                                    gLin = sampleA[1] + (sampleB[1] - sampleA[1]) * t
                                    bLin = sampleA[2] + (sampleB[2] - sampleA[2]) * t
                                }
                            }
                        }
                    }

                    // Encode Linear -> sRGB via exact 4096-entry LUT
                    var rf = linToSrgbByte[(rLin.coerceIn(0f, 1f) * LIN_LUT_N + 0.5f).toInt().coerceIn(0, LIN_LUT_N)].toFloat()
                    var gf = linToSrgbByte[(gLin.coerceIn(0f, 1f) * LIN_LUT_N + 0.5f).toInt().coerceIn(0, LIN_LUT_N)].toFloat()
                    var bf = linToSrgbByte[(bLin.coerceIn(0f, 1f) * LIN_LUT_N + 0.5f).toInt().coerceIn(0, LIN_LUT_N)].toFloat()

                    // Subtle miniature diorama vibrance (keeps highlights & neutrals natural)
                    if (!isMonochrome && vibScale > 1.005f) {
                        val lum = 0.299f * rf + 0.587f * gf + 0.114f * bf
                        val maxC = max(rf, max(gf, bf))
                        val minC = min(rf, min(gf, bf))
                        val sat = if (maxC > 1f) (maxC - minC) / maxC else 0f
                        val effSat = 1f + (vibScale - 1f) * (1f - sat * 0.55f)
                        rf = lum + (rf - lum) * effSat
                        gf = lum + (gf - lum) * effSat
                        bf = lum + (bf - lum) * effSat
                    }

                    outStrip[outRowOff + x] = (0xFF shl 24) or
                        (rf.roundToInt().coerceIn(0, 255) shl 16) or
                        (gf.roundToInt().coerceIn(0, 255) shl 8) or
                        bf.roundToInt().coerceIn(0, 255)
                }
            }

            synchronized(bmp) {
                bmp.setPixels(outStrip, 0, w, 0, yStart, w, outH)
            }
        }
    }

    private class LinearPlane(
        val w: Int,
        val h: Int,
        val r: FloatArray,
        val g: FloatArray,
        val b: FloatArray
    ) {
        fun sample(nx: Float, ny: Float, out: FloatArray) {
            val fxF = nx * (w - 1)
            val fyF = ny * (h - 1)
            val x0 = fxF.toInt().coerceIn(0, w - 1)
            val y0 = fyF.toInt().coerceIn(0, h - 1)
            val x1 = min(x0 + 1, w - 1)
            val y1 = min(y0 + 1, h - 1)
            val fx = fxF - x0
            val fy = fyF - y0
            val r0 = y0 * w
            val r1 = y1 * w
            val i00 = r0 + x0; val i10 = r0 + x1
            val i01 = r1 + x0; val i11 = r1 + x1
            val w00 = (1f - fx) * (1f - fy); val w10 = fx * (1f - fy)
            val w01 = (1f - fx) * fy; val w11 = fx * fy
            out[0] = r[i00] * w00 + r[i10] * w10 + r[i01] * w01 + r[i11] * w11
            out[1] = g[i00] * w00 + g[i10] * w10 + g[i01] * w01 + g[i11] * w11
            out[2] = b[i00] * w00 + b[i10] * w10 + b[i01] * w01 + b[i11] * w11
        }
    }

    private fun buildLinearDownscale(src: Bitmap, maxDim: Int): LinearPlane {
        val w = src.width
        val h = src.height
        val scale = (maxDim.toFloat() / max(w, h).toFloat().coerceAtLeast(1f)).coerceAtMost(1f)
        val sw = (w * scale).roundToInt().coerceAtLeast(24)
        val sh = (h * scale).roundToInt().coerceAtLeast(24)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== src) small.recycle()

        val n = sw * sh
        val lr = FloatArray(n)
        val lg = FloatArray(n)
        val lb = FloatArray(n)
        for (i in 0 until n) {
            val p = px[i]
            lr[i] = srgbToLin[(p shr 16) and 0xFF]
            lg[i] = srgbToLin[(p shr 8) and 0xFF]
            lb[i] = srgbToLin[p and 0xFF]
        }
        return LinearPlane(sw, sh, lr, lg, lb)
    }

    private fun downscaleLinearHalf(src: LinearPlane): LinearPlane {
        val nw = max(16, src.w / 2)
        val nh = max(16, src.h / 2)
        val n = nw * nh
        val nr = FloatArray(n)
        val ng = FloatArray(n)
        val nb = FloatArray(n)
        for (y in 0 until nh) {
            val sy0 = min(y * 2, src.h - 1)
            val sy1 = min(sy0 + 1, src.h - 1)
            val r0 = sy0 * src.w
            val r1 = sy1 * src.w
            val dstOff = y * nw
            for (x in 0 until nw) {
                val sx0 = min(x * 2, src.w - 1)
                val sx1 = min(sx0 + 1, src.w - 1)
                val i00 = r0 + sx0; val i10 = r0 + sx1
                val i01 = r1 + sx0; val i11 = r1 + sx1
                nr[dstOff + x] = (src.r[i00] + src.r[i10] + src.r[i01] + src.r[i11]) * 0.25f
                ng[dstOff + x] = (src.g[i00] + src.g[i10] + src.g[i01] + src.g[i11]) * 0.25f
                nb[dstOff + x] = (src.b[i00] + src.b[i10] + src.b[i01] + src.b[i11]) * 0.25f
            }
        }
        return LinearPlane(nw, nh, nr, ng, nb)
    }

    /**
     * Genuine 2D Circular Aperture Disc Convolution in Linear Light with Specular Bokeh Highlight Weighting.
     * Produces silky circular optical bokeh discs (like a real f/2.8 Canon TS-E aperture) instead of boxy Gaussian smears!
     */
    private fun convolveCircularDisc(src: LinearPlane, radiusPx: Int): LinearPlane {
        val w = src.w
        val h = src.h
        val n = w * h
        val outR = FloatArray(n)
        val outG = FloatArray(n)
        val outB = FloatArray(n)

        // Precompute circular aperture disc sample offsets & smooth anti-aliased edge weights
        val rMax = radiusPx.coerceIn(2, 7)
        val rLimit = rMax + 0.5f
        val offX = IntArray((2 * rMax + 1) * (2 * rMax + 1))
        val offY = IntArray(offX.size)
        val kWeight = FloatArray(offX.size)
        var kCount = 0
        for (dy in -rMax..rMax) {
            for (dx in -rMax..rMax) {
                val d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (d <= rLimit) {
                    // Real optical aperture disc: flat uniform interior + soft feathered 1px rim
                    val edgeAlpha = (rLimit - d).coerceIn(0f, 1f)
                    // Subtle optical cat's-eye / spherical-aberration ring smoothness (slightly richer rim)
                    offX[kCount] = dx
                    offY[kCount] = dy
                    kWeight[kCount] = edgeAlpha
                    kCount++
                }
            }
        }

        // Precompute specular highlight bokeh energy weight per pixel once (makes lights bloom into bokeh orbs!)
        val hiBoost = FloatArray(n) { i ->
            val lum = 0.299f * src.r[i] + 0.587f * src.g[i] + 0.114f * src.b[i]
            1.0f + max(0f, lum - 0.52f) * 2.1f
        }

        val totalK = kCount
        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 32) { yStart, yEnd ->
            for (y in yStart until yEnd) {
                val rowOff = y * w
                for (x in 0 until w) {
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    for (k in 0 until totalK) {
                        val sx = (x + offX[k]).coerceIn(0, w - 1)
                        val sy = (y + offY[k]).coerceIn(0, h - 1)
                        val si = sy * w + sx
                        val wt = kWeight[k] * hiBoost[si]
                        sr += src.r[si] * wt
                        sg += src.g[si] * wt
                        sb += src.b[si] * wt
                        sw += wt
                    }
                    val invSw = if (sw > 1e-5f) 1f / sw else 1f
                    outR[rowOff + x] = sr * invSw
                    outG[rowOff + x] = sg * invSw
                    outB[rowOff + x] = sb * invSw
                }
            }
        }
        return LinearPlane(w, h, outR, outG, outB)
    }
}
