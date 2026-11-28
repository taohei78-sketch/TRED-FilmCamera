// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import app.spektracam.model.DevelopJob
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Authentic 35mm Silver-Halide Darkroom Contact Sheet Generator (v2.8.0):
 * Composes 2–9 selected film frames onto a matte obsidian archival contact-print sheet
 * with physical KS-1870 sprocket perforations on every strip, optical frame numbers (`01A`, `02A`),
 * film stock emulsion codes, and header roll metadata!
 */
object ContactSheetRenderer {

    fun generateContactSheetToFile(
        jobs: List<DevelopJob>,
        outputFile: File,
        rollNumber: Int = 1
    ): Boolean {
        val validJobs = jobs.filter { !it.isVideo && !it.outputPath.isNullOrBlank() && File(it.outputPath).isFile }
            .take(9)
        if (validJobs.size < 2) return false

        val cols = if (validJobs.size <= 4) 2 else 3
        val rows = ceil(validJobs.size.toDouble() / cols.toDouble()).toInt()

        val canvasW = 2400
        val outerPadX = 96
        val headerH = 220
        val footerH = 124
        val stripGapY = 58
        val stripRailH = 74
        val frameGapX = 28
        val stripPadX = 36

        val stripW = canvasW - outerPadX * 2
        val innerFramesW = stripW - stripPadX * 2 - frameGapX * (cols - 1)
        val cellW = innerFramesW / cols
        // Classic 35mm 3:2 horizontal cell framing (handles portrait & landscape cleanly with center-crop!)
        val cellH = (cellW * 0.72f).roundToInt()
        val stripH = stripRailH * 2 + cellH

        val canvasH = headerH + rows * stripH + (rows - 1) * stripGapY + footerH
        val sheet = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)

        // 1) Deep archival darkroom contact-paper black
        c.drawColor(Color.rgb(9, 9, 11))

        // 2) Editorial Darkroom Header
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(242, 238, 228)
            textSize = 48f
            letterSpacing = 0.14f
        }
        c.drawText("TRED · CONTACT SHEET", outerPadX.toFloat(), 112f, titlePaint)

        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val uniqueStocks = validJobs.map { it.stockName }.distinct().take(2).joinToString(" / ")
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = Color.rgb(154, 150, 142)
            textSize = 26f
            letterSpacing = 0.06f
        }
        c.drawText(
            "ROLL #%02d  ·  %d FRAMES  ·  %s  ·  %s".format(rollNumber, validJobs.size, uniqueStocks.uppercase(Locale.US), dateStr),
            outerPadX.toFloat(),
            164f,
            subPaint
        )

        val amberBadge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(232, 168, 56)
            textSize = 28f
            textAlign = Paint.Align.RIGHT
            letterSpacing = 0.10f
        }
        c.drawText("35MM PROOF PRINT", (canvasW - outerPadX).toFloat(), 112f, amberBadge)

        val hairline = Paint().apply {
            color = Color.argb(42, 255, 255, 255)
            strokeWidth = 1.5f
        }
        c.drawLine(outerPadX.toFloat(), 192f, (canvasW - outerPadX).toFloat(), 192f, hairline)

        // 3) Render each 35mm film strip row
        val stripBg = Paint().apply { color = Color.rgb(4, 4, 5) }
        val stripBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(30, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        val sprocketFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 28, 32) }
        val sprocketEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val edgeCodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            textScaleX = 0.85f
            color = Color.rgb(228, 166, 62)
            textSize = 20f
            letterSpacing = 0.08f
        }
        val frameNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(232, 174, 72)
            textSize = 21f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        for (r in 0 until rows) {
            val stripTop = headerH + r * (stripH + stripGapY)
            val stripRect = RectF(
                outerPadX.toFloat(),
                stripTop.toFloat(),
                (outerPadX + stripW).toFloat(),
                (stripTop + stripH).toFloat()
            )
            c.drawRect(stripRect, stripBg)
            c.drawRect(stripRect, stripBorder)

            // KS-1870 sprocket perforations along top & bottom rails
            val holeW = 42f
            val holeH = 26f
            val holeStep = 76f
            val topHoleY = stripTop + 34f
            val botHoleY = stripTop + stripH - 34f - holeH
            var hx = outerPadX + 34f
            while (hx + holeW < outerPadX + stripW - 24f) {
                val rTop = RectF(hx, topHoleY, hx + holeW, topHoleY + holeH)
                val rBot = RectF(hx, botHoleY, hx + holeW, botHoleY + holeH)
                c.drawRoundRect(rTop, 6f, 6f, sprocketFill)
                c.drawRoundRect(rTop, 6f, 6f, sprocketEdge)
                c.drawRoundRect(rBot, 6f, 6f, sprocketFill)
                c.drawRoundRect(rBot, 6f, 6f, sprocketEdge)
                hx += holeStep
            }

            // Top outer rail emulsion header
            val rowFirstJob = validJobs[r * cols]
            c.drawText(
                "TRED SAFETY FILM 5063   ▶   ${rowFirstJob.stockName.uppercase(Locale.US).take(22)}",
                outerPadX + 36f,
                stripTop + 24f,
                edgeCodePaint
            )

            // Draw frames in this strip
            val imgTop = stripTop + stripRailH
            for (col in 0 until cols) {
                val idx = r * cols + col
                if (idx >= validJobs.size) break
                val job = validJobs[idx]
                val fx = outerPadX + stripPadX + col * (cellW + frameGapX)
                val dst = RectF(fx.toFloat(), imgTop.toFloat(), (fx + cellW).toFloat(), (imgTop + cellH).toFloat())

                val photoBmp = DoubleExposureEngine.decodeBitmapUpright(File(job.outputPath!!), sampleSize = 2)
                if (photoBmp != null) {
                    try {
                        drawCenterCroppedRounded(c, photoBmp, dst, 6f, bitmapPaint)
                    } finally {
                        photoBmp.recycle()
                    }
                } else {
                    c.drawRect(dst, Paint().apply { color = Color.rgb(22, 22, 26) })
                }

                // Bottom outer rail authentic frame code (`01A · CineStill 800T`)
                val codeLabel = "%02dA  ·  %s".format(idx + 1, job.stockName.take(18))
                c.drawText(
                    codeLabel,
                    fx + 4f,
                    (stripTop + stripH - 9).toFloat(),
                    frameNumPaint
                )
            }
        }

        // 4) Minimal archival footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = Color.rgb(112, 112, 122)
            textSize = 22f
            letterSpacing = 0.08f
        }
        c.drawText(
            "PRINTED BY TRED DARKROOM · DUAL PHYSICAL SPECTRAL ENGINE",
            outerPadX.toFloat(),
            (canvasH - 48).toFloat(),
            footerPaint
        )

        return try {
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos ->
                sheet.compress(Bitmap.CompressFormat.JPEG, 95, fos)
            }
            outputFile.isFile && outputFile.length() > 1024L
        } finally {
            sheet.recycle()
        }
    }

    private fun drawCenterCroppedRounded(
        canvas: Canvas,
        src: Bitmap,
        dst: RectF,
        cornerRadius: Float,
        paint: Paint
    ) {
        val sw = src.width.toFloat()
        val sh = src.height.toFloat()
        val dw = dst.width()
        val dh = dst.height()
        val srcRatio = sw / sh.coerceAtLeast(1f)
        val dstRatio = dw / dh.coerceAtLeast(1f)

        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (sh * dstRatio).roundToInt().coerceIn(1, src.width)
            val x0 = ((src.width - cropW) / 2).coerceAtLeast(0)
            Rect(x0, 0, x0 + cropW, src.height)
        } else {
            val cropH = (sw / dstRatio).roundToInt().coerceIn(1, src.height)
            val y0 = ((src.height - cropH) / 2).coerceAtLeast(0)
            Rect(0, y0, src.width, y0 + cropH)
        }

        val save = canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(dst, cornerRadius, cornerRadius, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(src, srcRect, dst, paint)
        canvas.restoreToCount(save)
    }
}
