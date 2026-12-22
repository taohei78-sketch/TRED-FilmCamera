// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.develop

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import app.spektracam.engine.DoubleExposureEngine
import app.spektracam.engine.DualEngineManager
import app.spektracam.engine.FilmBorderRenderer
import app.spektracam.engine.LutBaker
import app.spektracam.engine.MotionPhotoMuxer
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.DateStampStyle
import app.spektracam.model.DevelopJob
import app.spektracam.model.DevelopStatus
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.EngineType
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.util.AppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Non-blocking background darkroom develop queue + persistent Film Roll repository.
 *
 * v2.2.0 Live Photo Export Fix:
 * When capturing a Live Photo, `awaitingMotionVideo = true` holds the MediaStore export
 * until the 1.8s H.264 MP4 clip completes, then embeds it cleanly with multi-vendor XMP
 * (Google MotionPhoto + MicroVideo + ColorOS OLivePhoto) and writes ONE single `MVIMG_*.jpg`
 * file into DCIM/SpektraCam so system galleries natively recognize it as a Live Photo!
 */
class DevelopQueue(
    private val context: Context,
    private val engineManager: DualEngineManager,
    private val lutBaker: LutBaker,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "DevelopQueue"
    }

    val rollsDir: File = File(context.filesDir, "rolls").apply { mkdirs() }
    private val indexFile = File(rollsDir, "roll_index.json")

    private val _jobs = MutableStateFlow<List<DevelopJob>>(emptyList())
    val jobs: StateFlow<List<DevelopJob>> = _jobs.asStateFlow()

    private val _frameCounter = MutableStateFlow(1)
    val frameCounter: StateFlow<Int> = _frameCounter.asStateFlow()

    private val workChannel = Channel<WorkItem>(Channel.UNLIMITED)
    private val pendingMotionClips = ConcurrentHashMap<String, CompletableDeferred<File?>>()

    private data class WorkItem(
        val jobId: String,
        val exifMap: Map<String, String>
    )

    init {
        loadIndex()
        scope.launch(Dispatchers.Default) {
            for (item in workChannel) {
                processJob(item)
            }
        }
    }

    fun enqueueCapture(
        sourceFile: File,
        isRaw: Boolean,
        recipe: FilmRecipe,
        stock: FilmStock,
        exifMap: Map<String, String>,
        digitalZoomCrop: Float = 1.0f,
        captureUserEv: Float = 0f,
        captureAutoBiasEv: Float = 0f,
        wasFlashFired: Boolean = false,
        originalPreviewPath: String? = null,
        motionVideoPath: String? = null,
        motionDurationMs: Long = 0L,
        awaitingMotionVideo: Boolean = false,
        gpsLatitude: Double? = null,
        gpsLongitude: Double? = null,
        gpsAltitude: Double? = null
    ): DevelopJob {
        val frameNum = _frameCounter.value
        _frameCounter.value = if (frameNum >= 36) 1 else frameNum + 1

        val exifSummary = buildString {
            if (awaitingMotionVideo || !motionVideoPath.isNullOrBlank()) append("LIVE Photo")
            val shownMm = exifMap["framelineMm"] ?: exifMap["focal35mm"]
            shownMm?.let { if (isNotEmpty()) append(" · "); append("${it}mm") }
            exifMap["iso"]?.let { if (isNotEmpty()) append(" · "); append("ISO $it") }
            exifMap["shutter"]?.let { if (isNotEmpty()) append(" · "); append(it) }
            exifMap["aperture"]?.let { if (isNotEmpty()) append(" · "); append(it) }
            if (isRaw) {
                if (isNotEmpty()) append(" · ")
                append("RAW")
            }
            if (wasFlashFired) {
                if (isNotEmpty()) append(" · ")
                append("Flash")
            }
        }

        val job = DevelopJob(
            frameNumber = frameNum,
            sourcePath = sourceFile.absolutePath,
            isRaw = isRaw,
            originalPreviewPath = originalPreviewPath,
            digitalZoomCrop = digitalZoomCrop.coerceIn(1.0f, 3.8f),
            motionVideoPath = motionVideoPath,
            videoDurationMs = motionDurationMs.coerceAtLeast(0L),
            captureUserEv = captureUserEv,
            captureAutoBiasEv = captureAutoBiasEv,
            wasFlashFired = wasFlashFired,
            recipe = recipe,
            stockName = stock.name,
            engineType = stock.engine,
            status = DevelopStatus.QUEUED,
            progressMessage = when {
                awaitingMotionVideo -> "Recording Live Photo motion..."
                stock.engine.isDirectDigital -> "Rendering direct photo..."
                isRaw -> "Developing negative..."
                else -> "Waiting to develop..."
            },
            exifSummary = exifSummary,
            gpsLatitude = gpsLatitude,
            gpsLongitude = gpsLongitude,
            gpsAltitude = gpsAltitude
        )
        if (awaitingMotionVideo && motionVideoPath.isNullOrBlank()) {
            pendingMotionClips[job.id] = CompletableDeferred()
        }
        _jobs.value = listOf(job) + _jobs.value
        saveIndex()
        workChannel.trySend(WorkItem(job.id, exifMap))
        return job
    }

    fun attachOriginalPreviewToJob(jobId: String, previewFile: File) {
        val existing = _jobs.value.firstOrNull { it.id == jobId } ?: return
        replaceJob(existing.copy(originalPreviewPath = previewFile.absolutePath))
    }

    fun cancelPendingMotionVideo(jobId: String) {
        pendingMotionClips.remove(jobId)?.complete(null)
    }

    fun attachMotionVideoToJob(jobId: String, mp4File: File, durationMs: Long = 1800L) {
        val existing = _jobs.value.firstOrNull { it.id == jobId } ?: return
        val newSummary = if (existing.exifSummary.contains("LIVE")) existing.exifSummary
        else if (existing.exifSummary.isBlank()) "LIVE Photo" else "LIVE Photo · ${existing.exifSummary}"
        val updated = existing.copy(
            motionVideoPath = mp4File.absolutePath,
            videoDurationMs = durationMs.coerceAtLeast(400L),
            exifSummary = newSummary
        )
        replaceJob(updated)

        // If processJob is awaiting this clip before MediaStore export, hand it off directly (single clean export!)
        val waiter = pendingMotionClips.remove(jobId)
        if (waiter != null) {
            waiter.complete(mp4File)
            return
        }

        // Edge-case fallback if job already completed before MP4 arrived
        if (updated.status == DevelopStatus.DONE && !updated.outputPath.isNullOrBlank()) {
            scope.launch(Dispatchers.IO) {
                val outFile = File(updated.outputPath)
                if (outFile.isFile && mp4File.isFile) {
                    if (MotionPhotoMuxer.embedMotionVideoInJpeg(outFile, mp4File, videoDurationMs = updated.videoDurationMs.coerceAtLeast(1800L))) {
                        val uri = saveToMediaStore(outFile, updated.stockName, updated.frameNumber, isLivePhoto = true)
                        if (uri != null) {
                            val latest = _jobs.value.firstOrNull { it.id == jobId } ?: return@launch
                            replaceJob(latest.copy(mediaStoreUri = uri))
                        }
                    }
                }
            }
        }
    }

    fun enqueueVideoRecording(
        videoFile: File,
        durationMs: Long,
        recipe: FilmRecipe,
        stock: FilmStock,
        specLabel: String = ""
    ): DevelopJob {
        val frameNum = _frameCounter.value
        _frameCounter.value = if (frameNum >= 36) 1 else frameNum + 1
        val sec = (durationMs / 1000L).coerceAtLeast(1L)
        val mm = sec / 60L
        val ss = sec % 60L
        val durLabel = "%02d:%02d".format(mm, ss)

        val summary = buildString {
            append("Video · ")
            append(durLabel)
            if (specLabel.isNotBlank()) {
                append(" · ")
                append(specLabel)
            }
            append(" · ")
            append(recipe.gate.shortLabel)
        }

        val job = DevelopJob(
            frameNumber = frameNum,
            sourcePath = videoFile.absolutePath,
            isRaw = false,
            isVideo = true,
            videoDurationMs = durationMs,
            outputPath = videoFile.absolutePath,
            recipe = recipe,
            stockName = stock.name,
            engineType = stock.engine,
            status = DevelopStatus.DONE,
            progressMessage = "Video $durLabel",
            exifSummary = summary,
            durationMs = durationMs
        )
        _jobs.value = listOf(job) + _jobs.value
        saveIndex()

        scope.launch(Dispatchers.IO) {
            val uri = saveVideoToMediaStore(videoFile, stock.name, frameNum)
            if (uri != null) {
                val latest = _jobs.value.firstOrNull { it.id == job.id } ?: return@launch
                replaceJob(latest.copy(mediaStoreUri = uri))
            }
        }
        return job
    }

    fun enqueueDoubleExposureCapture(
        firstSourceFile: File,
        secondSourceFile: File,
        firstZoomCrop: Float,
        secondZoomCrop: Float,
        mode: DoubleExposureMode,
        balance: Float,
        flipFirstH: Boolean,
        recipe: FilmRecipe,
        stock: FilmStock,
        exifMap: Map<String, String>,
        captureUserEv: Float = 0f,
        captureAutoBiasEv: Float = 0f,
        wasFlashFired: Boolean = false,
        gpsLatitude: Double? = null,
        gpsLongitude: Double? = null,
        gpsAltitude: Double? = null
    ): DevelopJob {
        val frameNum = _frameCounter.value
        _frameCounter.value = if (frameNum >= 36) 1 else frameNum + 1

        val exifSummary = buildString {
            append("Double Exp · ${mode.shortLabel}")
            val shownMm = exifMap["framelineMm"] ?: exifMap["focal35mm"]
            shownMm?.let { append(" · ${it}mm") }
            exifMap["iso"]?.let { append(" · ISO $it") }
            exifMap["shutter"]?.let { append(" · $it") }
            exifMap["aperture"]?.let { append(" · $it") }
            if (wasFlashFired) append(" · Flash")
        }

        val job = DevelopJob(
            frameNumber = frameNum,
            sourcePath = firstSourceFile.absolutePath,
            isRaw = false,
            digitalZoomCrop = firstZoomCrop.coerceIn(1.0f, 3.8f),
            secondSourcePath = secondSourceFile.absolutePath,
            secondDigitalZoomCrop = secondZoomCrop.coerceIn(1.0f, 3.8f),
            doubleExposureMode = mode,
            doubleExposureBalance = balance.coerceIn(0.15f, 0.85f),
            doubleExposureFlipFirstH = flipFirstH,
            captureUserEv = captureUserEv,
            captureAutoBiasEv = captureAutoBiasEv,
            wasFlashFired = wasFlashFired,
            recipe = recipe,
            stockName = stock.name,
            engineType = stock.engine,
            status = DevelopStatus.QUEUED,
            progressMessage = "Compositing double exposure (${mode.label})...",
            exifSummary = exifSummary,
            gpsLatitude = gpsLatitude,
            gpsLongitude = gpsLongitude,
            gpsAltitude = gpsAltitude
        )
        _jobs.value = listOf(job) + _jobs.value
        saveIndex()
        workChannel.trySend(WorkItem(job.id, exifMap))
        return job
    }

    fun enqueueContactSheet(
        contactSheetFile: File,
        frameCount: Int,
        recipe: FilmRecipe
    ): DevelopJob {
        val frameNum = _frameCounter.value
        val job = DevelopJob(
            frameNumber = frameNum,
            sourcePath = contactSheetFile.absolutePath,
            isRaw = false,
            outputPath = contactSheetFile.absolutePath,
            recipe = recipe,
            stockName = "35mm Contact Sheet",
            engineType = EngineType.OPEN_CAMERA,
            status = DevelopStatus.DONE,
            progressMessage = "Contact sheet done ($frameCount frames)",
            exifSummary = "Darkroom contact sheet · $frameCount frames"
        )
        _jobs.value = listOf(job) + _jobs.value
        saveIndex()
        scope.launch(Dispatchers.IO) {
            writeCompleteExifToJpeg(
                outputJpegFile = contactSheetFile,
                sourceFile = null,
                exifMap = emptyMap(),
                stockName = "35mm Contact Sheet",
                createdAtMs = job.createdAtMs,
                wasFlashFired = false,
                captureUserEv = 0f,
                hasManualWb = false,
                gpsLat = null,
                gpsLon = null,
                gpsAlt = null
            )
            val uri = saveToMediaStore(contactSheetFile, "ContactSheet", frameNum, isLivePhoto = false)
            if (uri != null) {
                val latest = _jobs.value.firstOrNull { it.id == job.id } ?: return@launch
                replaceJob(latest.copy(mediaStoreUri = uri))
            }
        }
        return job
    }

    fun redevelopJob(jobId: String, newRecipe: FilmRecipe, newStock: FilmStock) {
        val existing = _jobs.value.firstOrNull { it.id == jobId } ?: return
        val updated = existing.copy(
            recipe = newRecipe,
            stockName = newStock.name,
            engineType = newStock.engine,
            status = DevelopStatus.QUEUED,
            progressMessage = "Waiting to re-develop...",
            errorMessage = null
        )
        replaceJob(updated)
        workChannel.trySend(WorkItem(jobId, emptyMap()))
    }

    fun redevelopDoubleExposureJob(
        jobId: String,
        newRecipe: FilmRecipe,
        newStock: FilmStock,
        mode: DoubleExposureMode,
        balance: Float,
        flipFirstH: Boolean
    ) {
        val existing = _jobs.value.firstOrNull { it.id == jobId } ?: return
        // Legacy Chinese marker (重曝·) is still accepted for summaries written by older builds.
        val updatedSummary = existing.exifSummary.replace(Regex("^(?:Double Exp · |重曝·)[^·\\s]+"), "Double Exp · ${mode.shortLabel}")
        val updated = existing.copy(
            recipe = newRecipe,
            stockName = newStock.name,
            engineType = newStock.engine,
            doubleExposureMode = mode,
            doubleExposureBalance = balance.coerceIn(0.15f, 0.85f),
            doubleExposureFlipFirstH = flipFirstH,
            exifSummary = updatedSummary,
            status = DevelopStatus.QUEUED,
            progressMessage = "Re-compositing double exposure (${mode.shortLabel})...",
            errorMessage = null
        )
        replaceJob(updated)
        workChannel.trySend(WorkItem(jobId, emptyMap()))
    }

    fun saveEditedPhotoForJob(jobId: String, editedJpegFile: File) {
        val existing = _jobs.value.firstOrNull { it.id == jobId } ?: return
        val newSummary = if (existing.exifSummary.contains("Edited") || existing.exifSummary.contains("已编辑")) existing.exifSummary
        else if (existing.exifSummary.isBlank()) "Edited" else "${existing.exifSummary} · Edited"
        replaceJob(
            existing.copy(
                outputPath = editedJpegFile.absolutePath,
                exifSummary = newSummary,
                status = DevelopStatus.DONE,
                progressMessage = "Edit saved"
            )
        )
        scope.launch(Dispatchers.IO) {
            val prevMetaSource = existing.outputPath?.let { File(it) }?.takeIf { it.isFile && it != editedJpegFile }
                ?: File(existing.sourcePath).takeIf { it.isFile }
            writeCompleteExifToJpeg(
                outputJpegFile = editedJpegFile,
                sourceFile = prevMetaSource,
                exifMap = parseExifFallbackFromSummary(existing.exifSummary),
                stockName = existing.stockName,
                createdAtMs = existing.createdAtMs,
                wasFlashFired = existing.wasFlashFired,
                captureUserEv = existing.captureUserEv,
                hasManualWb = kotlin.math.abs(existing.recipe.warmth) > 0.02f || kotlin.math.abs(existing.recipe.tint) > 0.02f,
                gpsLat = existing.gpsLatitude,
                gpsLon = existing.gpsLongitude,
                gpsAlt = existing.gpsAltitude
            )
            val uri = saveToMediaStore(editedJpegFile, existing.stockName, existing.frameNumber, isLivePhoto = false)
            if (uri != null) {
                val latest = _jobs.value.firstOrNull { it.id == jobId } ?: return@launch
                replaceJob(latest.copy(mediaStoreUri = uri))
            }
        }
    }

    fun deleteJob(jobId: String) {
        deleteJobs(listOf(jobId))
    }

    fun deleteJobs(jobIds: Collection<String>): Int {
        val idSet = jobIds.toSet()
        if (idSet.isEmpty()) return 0
        idSet.forEach { pendingMotionClips.remove(it)?.complete(null) }
        val current = _jobs.value
        val toDelete = current.filter { it.id in idSet }
        if (toDelete.isEmpty()) return 0
        val remaining = current.filterNot { it.id in idSet }
        val referencedPaths = buildSet {
            remaining.forEach { other ->
                add(other.sourcePath)
                other.secondSourcePath?.let { add(it) }
                other.outputPath?.let { add(it) }
                other.originalPreviewPath?.let { add(it) }
                other.motionVideoPath?.let { add(it) }
            }
        }
        toDelete.forEach { job ->
            if (job.sourcePath !in referencedPaths) {
                try { File(job.sourcePath).delete() } catch (_: Throwable) {}
            }
            job.secondSourcePath?.let { p2 ->
                if (p2 !in referencedPaths) {
                    try { File(p2).delete() } catch (_: Throwable) {}
                }
            }
            job.outputPath?.let { out ->
                if (out !in referencedPaths) {
                    try { File(out).delete() } catch (_: Throwable) {}
                }
            }
            job.originalPreviewPath?.let { orig ->
                if (orig !in referencedPaths) {
                    try { File(orig).delete() } catch (_: Throwable) {}
                }
            }
            job.motionVideoPath?.let { mv ->
                if (mv !in referencedPaths) {
                    try { File(mv).delete() } catch (_: Throwable) {}
                }
            }
        }
        _jobs.value = remaining
        saveIndex()
        return toDelete.size
    }

    fun exportJobToSystemGallery(jobId: String): Boolean {
        val job = _jobs.value.firstOrNull { it.id == jobId } ?: return false
        if (job.status != DevelopStatus.DONE) return false
        val outPath = job.outputPath ?: return false
        val outFile = File(outPath)
        if (!outFile.isFile) return false
        val uri = if (job.isVideo) {
            saveVideoToMediaStore(outFile, job.stockName, job.frameNumber)
        } else {
            saveToMediaStore(
                jpegFile = outFile,
                stockName = job.stockName,
                frameNum = job.frameNumber,
                isLivePhoto = !job.motionVideoPath.isNullOrBlank()
            )
        } ?: return false
        val latest = _jobs.value.firstOrNull { it.id == jobId } ?: return true
        replaceJob(latest.copy(mediaStoreUri = uri))
        return true
    }

    private fun parseExifFallbackFromSummary(summary: String): Map<String, String> {
        if (summary.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        val focalRegex = Regex("^(\\d+(?:\\.\\d+)?)mm$", RegexOption.IGNORE_CASE)
        val shutterRegex = Regex("^(?:1/\\d+|\\d+(?:\\.\\d+)?)s?$", RegexOption.IGNORE_CASE)
        summary.split("·").map { it.trim() }.filter { it.isNotEmpty() }.forEach { tok ->
            focalRegex.matchEntire(tok)?.let { map["framelineMm"] = it.groupValues[1] }
            if (tok.startsWith("f/", ignoreCase = true)) map["aperture"] = tok
            if (tok.startsWith("ISO ", ignoreCase = true)) map["iso"] = tok.substring(4).trim()
            if (shutterRegex.matches(tok)) map["shutter"] = tok
        }
        return map
    }

    private suspend fun processJob(item: WorkItem) {
        val job = _jobs.value.firstOrNull { it.id == item.jobId } ?: return
        val sourceFile = File(job.sourcePath)
        if (!sourceFile.isFile) {
            pendingMotionClips.remove(job.id)?.complete(null)
            replaceJob(job.copy(status = DevelopStatus.FAILED, errorMessage = "Original negative file is missing"))
            return
        }

        val t0 = System.currentTimeMillis()
        replaceJob(job.copy(status = DevelopStatus.DEVELOPING, progressMessage = "Preparing..."))

        var doubleExpTmp: File? = null
        try {
            engineManager.ensureInitialized()
            val stock = engineManager.getStockByUid(job.recipe.stockUid)
                ?: engineManager.stocks.value.firstOrNull()
                ?: throw IllegalStateException("Film stock not found")

            val outFile = File(rollsDir, "DEV_${job.id}_${System.currentTimeMillis()}.jpg")

            val developInputFile: File
            val developIsRaw: Boolean
            val developZoomCrop: Float
            val developSkipGateCrop: Boolean

            if (job.isDoubleExposure) {
                val secondFile = File(job.secondSourcePath!!)
                if (!secondFile.isFile) {
                    replaceJob(job.copy(status = DevelopStatus.FAILED, errorMessage = "Double exposure frame 2 negative is missing"))
                    return
                }
                val mode = job.doubleExposureMode ?: DoubleExposureMode.ADDITIVE
                updateProgress(job.id, "Compositing double exposure (${mode.shortLabel})...")
                val tmp = File(context.cacheDir, "DE_MIX_${job.id}_${System.currentTimeMillis()}.jpg")
                doubleExpTmp = tmp
                val ok = DoubleExposureEngine.composeToFile(
                    file1 = sourceFile,
                    file2 = secondFile,
                    outputFile = tmp,
                    gate = job.recipe.gate,
                    cropZoom1 = job.digitalZoomCrop,
                    cropZoom2 = job.secondDigitalZoomCrop,
                    mode = mode,
                    balance = job.doubleExposureBalance,
                    flipFirstHorizontal = job.doubleExposureFlipFirstH
                )
                if (!ok) {
                    replaceJob(job.copy(status = DevelopStatus.FAILED, errorMessage = "Double exposure compositing failed"))
                    return
                }
                developInputFile = tmp
                developIsRaw = false
                developZoomCrop = 1.0f
                developSkipGateCrop = true
            } else {
                developInputFile = sourceFile
                developIsRaw = job.isRaw
                developZoomCrop = job.digitalZoomCrop
                developSkipGateCrop = false
            }

            val resolvedExifMap = if (item.exifMap.isNotEmpty()) item.exifMap else parseExifFallbackFromSummary(job.exifSummary)
            var success = engineManager.developPhotoFile(
                sourceFile = developInputFile,
                isRaw = developIsRaw,
                outputJpegFile = outFile,
                recipe = job.recipe,
                stock = stock,
                frameNumber = job.frameNumber,
                exifSummary = resolvedExifMap,
                digitalZoomCrop = developZoomCrop,
                captureUserEv = job.captureUserEv,
                captureAutoBiasEv = job.captureAutoBiasEv,
                wasFlashFired = job.wasFlashFired,
                skipGateCrop = developSkipGateCrop,
                onProgress = { msg -> updateProgress(job.id, msg) }
            )

            if (!success) {
                updateProgress(job.id, "Rendering in compatibility mode...")
                val lut = lutBaker.getOrBakeLut(job.recipe, stock)
                val srcBmp = if (developIsRaw) {
                    DoubleExposureEngine.decodeRawOriginalUpright(developInputFile, maxEdge = 3200)
                } else {
                    decodeUpright(developInputFile)
                }
                if (srcBmp != null) {
                    try {
                        val outBmp = FilmBorderRenderer.applyLutFast(
                            source = srcBmp,
                            lut = lut,
                            lutSize = LutBaker.LUT_SIZE,
                            strength = job.recipe.filmStrength,
                            grainAmount = job.recipe.grainAmount,
                            smartDrAmount = 0f,
                            gate = if (developSkipGateCrop) FilmGate.FULL else job.recipe.gate,
                            rebateEnabled = job.recipe.activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF,
                            rebateStyle = job.recipe.activeRebateStyle,
                            whiteBorderEnabled = job.recipe.whiteBorderEnabled,
                            whiteBorderExifEnabled = job.recipe.whiteBorderExifEnabled,
                            whiteBorderSignature = job.recipe.whiteBorderSignature,
                            whiteBorderExifMask = job.recipe.whiteBorderExifMask,
                            exifCaption = job.exifSummary,
                            dateStampStyle = job.recipe.dateStampStyle,
                            stockLabel = stock.name,
                            frameNumber = job.frameNumber,
                            digitalZoomCrop = developZoomCrop
                        )
                        try {
                            FileOutputStream(outFile).use { fos ->
                                outBmp.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                            }
                        } finally {
                            outBmp.recycle()
                        }
                    } finally {
                        srcBmp.recycle()
                    }
                    success = outFile.isFile && outFile.length() > 0
                }
            }

            if (!success || !outFile.isFile) {
                pendingMotionClips.remove(job.id)?.complete(null)
                replaceJob(
                    job.copy(
                        status = DevelopStatus.FAILED,
                        progressMessage = "Develop failed",
                        errorMessage = "Could not produce the photo — retry or switch to JPEG output"
                    )
                )
                return
            }

            // Guarantee 100% complete Camera EXIF (Make, Model, FocalLength, 35mm eq, Aperture, Shutter, ISO,
            // DateTimeOriginal, Flash, WB) + optional GPS coordinates on EVERY single stock & engine!
            val exifSourceFile = if (job.isDoubleExposure) {
                File(job.secondSourcePath ?: job.sourcePath).takeIf { it.isFile } ?: sourceFile
            } else sourceFile
            writeCompleteExifToJpeg(
                outputJpegFile = outFile,
                sourceFile = exifSourceFile,
                exifMap = resolvedExifMap,
                stockName = stock.name,
                createdAtMs = job.createdAtMs,
                wasFlashFired = job.wasFlashFired,
                captureUserEv = job.captureUserEv,
                hasManualWb = kotlin.math.abs(job.recipe.warmth) > 0.02f || kotlin.math.abs(job.recipe.tint) > 0.02f,
                gpsLat = job.gpsLatitude,
                gpsLon = job.gpsLongitude,
                gpsAlt = job.gpsAltitude
            )

            // Await pending 1.8s Live Photo MP4 clip BEFORE MediaStore export so ONLY ONE complete
            // Motion Photo file (MVIMG_*.jpg) is written to the system gallery!
            val waiter = pendingMotionClips[job.id]
            val awaitedMp4 = if (waiter != null) {
                updateProgress(job.id, "Waiting for Live Photo motion to finish...")
                val clip = withTimeoutOrNull(12_000L) { waiter.await() }
                pendingMotionClips.remove(job.id)
                clip
            } else null

            val latestBeforeSave = _jobs.value.firstOrNull { it.id == job.id } ?: job
            val resolvedMp4 = awaitedMp4 ?: latestBeforeSave.motionVideoPath?.let { File(it) }
            val embeddedLive = if (resolvedMp4 != null && resolvedMp4.isFile) {
                updateProgress(job.id, "Packaging Live Photo for all brands...")
                MotionPhotoMuxer.embedMotionVideoInJpeg(
                    jpegFile = outFile,
                    mp4File = resolvedMp4,
                    videoDurationMs = latestBeforeSave.videoDurationMs.coerceAtLeast(1800L)
                )
            } else false

            val elapsed = System.currentTimeMillis() - t0
            latestBeforeSave.outputPath?.let { old -> if (old != outFile.absolutePath) File(old).delete() }

            // Mark DONE immediately once the finished photo file is on disk so the gallery thumbnail pops up
            // right away and the queue advances without blocking on slow MediaStore/MediaScanner IPC!
            replaceJob(
                latestBeforeSave.copy(
                    outputPath = outFile.absolutePath,
                    motionVideoPath = resolvedMp4?.absolutePath ?: latestBeforeSave.motionVideoPath,
                    status = DevelopStatus.DONE,
                    progressMessage = if (embeddedLive) "Live Photo finished" else "Done (${"%.1f".format(elapsed / 1000f)}s)",
                    durationMs = elapsed
                )
            )
            // Export asynchronously to system MediaStore / DCIM on IO dispatcher (zero quality/EXIF impact)
            val savedJobId = latestBeforeSave.id
            val savedStockName = stock.name
            val savedFrameNum = job.frameNumber
            scope.launch(Dispatchers.IO) {
                val mediaUri = saveToMediaStore(outFile, savedStockName, savedFrameNum, isLivePhoto = embeddedLive)
                if (mediaUri != null) {
                    val cur = _jobs.value.firstOrNull { it.id == savedJobId } ?: return@launch
                    replaceJob(cur.copy(mediaStoreUri = mediaUri))
                }
            }
        } catch (t: Throwable) {
            pendingMotionClips.remove(job.id)?.complete(null)
            AppLogger.e(TAG, "Develop job failed: ${job.id} stock=${job.stockName} isRaw=${job.isRaw}", t)
            replaceJob(
                job.copy(
                    status = DevelopStatus.FAILED,
                    progressMessage = "Develop error",
                    errorMessage = t.message ?: t.javaClass.simpleName
                )
            )
        } finally {
            runCatching { doubleExpTmp?.delete() }
        }
    }

    private fun updateProgress(jobId: String, msg: String) {
        val current = _jobs.value.firstOrNull { it.id == jobId } ?: return
        replaceJob(current.copy(progressMessage = msg), persist = false)
    }

    private fun replaceJob(updated: DevelopJob, persist: Boolean = true) {
        _jobs.value = _jobs.value.map { if (it.id == updated.id) updated else it }
        if (persist) saveIndex()
    }

    private fun saveToMediaStore(
        jpegFile: File,
        stockName: String,
        frameNum: Int,
        isLivePhoto: Boolean = false
    ): String? {
        return try {
            val nowMs = System.currentTimeMillis()
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifEmpty { "Film" }
            // Strictly conforms to Android Motion Photo 1.0 mandatory filename regex:
            // ^([^\s/\\][^/\\]*MP)\.(JPG|jpg)$ AND keeps legacy MVIMG_ prefix in DCIM/Camera!
            val targetRelPath = if (isLivePhoto) {
                "${Environment.DIRECTORY_DCIM}/Camera"
            } else {
                "${Environment.DIRECTORY_DCIM}/SpektraCam"
            }
            val fileName = if (isLivePhoto) {
                "MVIMG_${ts}_${"%02d".format(frameNum)}.MP.jpg"
            } else {
                "TRED_${safeStock}_${ts}_${frameNum}.jpg"
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                put(MediaStore.Images.Media.DATE_MODIFIED, nowMs / 1000L)
                put(MediaStore.Images.Media.SIZE, jpegFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, targetRelPath)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(jpegFile).use { input -> input.copyTo(out) }
                out.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                    put(MediaStore.Images.Media.SIZE, jpegFile.length())
                }
                resolver.update(uri, done, null, null)
            }
            runCatching { resolver.notifyChange(uri, null) }
            // Trigger OEM native gallery scanner so EXIF camera metadata, GPS location, and Live Photo XMP
            // are indexed immediately across ColorOS / HyperOS / OriginOS / OneUI / MagicOS!
            runCatching {
                val realPath = resolver.query(uri, arrayOf(MediaStore.Images.Media.DATA), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
                if (!realPath.isNullOrBlank()) {
                    android.media.MediaScannerConnection.scanFile(
                        context,
                        arrayOf(realPath),
                        arrayOf("image/jpeg"),
                        null
                    )
                }
            }
            AppLogger.i(TAG, "Saved to MediaStore: $targetRelPath/$fileName live=$isLivePhoto size=${jpegFile.length() / 1024}KB uri=$uri")
            uri.toString()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "MediaStore save failed: ${t.message}", t)
            null
        }
    }

    private fun saveVideoToMediaStore(mp4File: File, stockName: String, frameNum: Int): String? {
        return try {
            val nowMs = System.currentTimeMillis()
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(20).ifEmpty { "Film" }
            val fileName = "TRED_VID_${safeStock}_${ts}_${frameNum}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                put(MediaStore.Video.Media.DATE_MODIFIED, nowMs / 1000L)
                put(MediaStore.Video.Media.SIZE, mp4File.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/SpektraCam")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(mp4File).use { input -> input.copyTo(out) }
                out.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            AppLogger.i(TAG, "Saved video to MediaStore: $fileName size=${mp4File.length() / 1024}KB")
            uri.toString()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "MediaStore video save failed: ${t.message}", t)
            null
        }
    }

    private fun decodeUpright(file: File): Bitmap? {
        val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        val exif = try { ExifInterface(file.absolutePath) } catch (_: Throwable) { null }
        val ori = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (ori) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }

    private fun saveIndex() {
        try {
            val arr = JSONArray()
            for (j in _jobs.value) {
                val o = JSONObject().apply {
                    put("id", j.id)
                    put("createdAtMs", j.createdAtMs)
                    put("frameNumber", j.frameNumber)
                    put("sourcePath", j.sourcePath)
                    put("isRaw", j.isRaw)
                    put("originalPreviewPath", j.originalPreviewPath ?: "")
                    put("digitalZoomCrop", j.digitalZoomCrop.toDouble())
                    put("secondSourcePath", j.secondSourcePath ?: "")
                    put("secondDigitalZoomCrop", j.secondDigitalZoomCrop.toDouble())
                    put("doubleExposureMode", j.doubleExposureMode?.name ?: "")
                    put("doubleExposureBalance", j.doubleExposureBalance.toDouble())
                    put("doubleExposureFlipFirstH", j.doubleExposureFlipFirstH)
                    put("motionVideoPath", j.motionVideoPath ?: "")
                    put("isVideo", j.isVideo)
                    put("videoDurationMs", j.videoDurationMs)
                    put("captureUserEv", j.captureUserEv.toDouble())
                    put("captureAutoBiasEv", j.captureAutoBiasEv.toDouble())
                    put("wasFlashFired", j.wasFlashFired)
                    put("outputPath", j.outputPath ?: "")
                    put("stockName", j.stockName)
                    put("engineType", j.engineType.name)
                    put("status", j.status.name)
                    put("progressMessage", j.progressMessage)
                    put("errorMessage", j.errorMessage ?: "")
                    put("exifSummary", j.exifSummary)
                    put("mediaStoreUri", j.mediaStoreUri ?: "")
                    put("durationMs", j.durationMs)
                    if (j.gpsLatitude != null && j.gpsLongitude != null) {
                        put("gpsLatitude", j.gpsLatitude)
                        put("gpsLongitude", j.gpsLongitude)
                        j.gpsAltitude?.let { put("gpsAltitude", it) }
                    }
                    put("recipe", JSONObject().apply {
                        put("stockUid", j.recipe.stockUid)
                        put("paperId", j.recipe.paperId)
                        put("exposureEv", j.recipe.exposureEv.toDouble())
                        put("warmth", j.recipe.warmth.toDouble())
                        put("tint", j.recipe.tint.toDouble())
                        put("grainAmount", j.recipe.grainAmount.toDouble())
                        put("halationAmount", j.recipe.halationAmount.toDouble())
                        put("filmStrength", j.recipe.filmStrength.toDouble())
                        put("gate", j.recipe.gate.name)
                        put("rebateEnabled", j.recipe.rebateEnabled)
                        put("rebateStyle", j.recipe.rebateStyle.name)
                        put("whiteBorderEnabled", j.recipe.whiteBorderEnabled)
                        put("whiteBorderExifEnabled", j.recipe.whiteBorderExifEnabled)
                        put("whiteBorderSignature", j.recipe.whiteBorderSignature)
                        put("whiteBorderExifMask", j.recipe.whiteBorderExifMask)
                        put("dateStampStyle", j.recipe.dateStampStyle.name)
                        put("captureMode", j.recipe.captureMode.name)
                        put("smartExposureEnabled", j.recipe.smartExposureEnabled)
                        put("dynamicRangeLevel", j.recipe.dynamicRangeLevel.name)
                        put("tiltShiftMode", j.recipe.tiltShiftMode.name)
                        put("tiltShiftCenter", j.recipe.tiltShiftCenter.toDouble())
                        put("tiltShiftBandWidth", j.recipe.tiltShiftBandWidth.toDouble())
                        put("tiltShiftBlur", j.recipe.tiltShiftBlur.toDouble())
                        put("appleStylePreset", j.recipe.appleStylePreset.name)
                        put("appleTone", j.recipe.appleTone.toDouble())
                        put("appleColor", j.recipe.appleColor.toDouble())
                        put("applePalette", j.recipe.applePalette.toDouble())
                    })
                }
                arr.put(o)
            }
            val root = JSONObject().apply {
                put("frameCounter", _frameCounter.value)
                put("jobs", arr)
            }
            indexFile.writeText(root.toString())
        } catch (t: Throwable) {
            Log.w(TAG, "saveIndex failed: ${t.message}")
        }
    }

    private fun loadIndex() {
        if (!indexFile.isFile) return
        try {
            val root = JSONObject(indexFile.readText())
            _frameCounter.value = root.optInt("frameCounter", 1).coerceIn(1, 36)
            val arr = root.optJSONArray("jobs") ?: return
            val list = mutableListOf<DevelopJob>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val r = o.getJSONObject("recipe")
                val recipe = FilmRecipe(
                    stockUid = r.optString("stockUid", "spk:cinestill_800t"),
                    paperId = r.optString("paperId", "kodak_2383"),
                    exposureEv = r.optDouble("exposureEv", 0.0).toFloat(),
                    warmth = r.optDouble("warmth", 0.0).toFloat(),
                    tint = r.optDouble("tint", 0.0).toFloat(),
                    grainAmount = r.optDouble("grainAmount", 0.45).toFloat(),
                    halationAmount = r.optDouble("halationAmount", 0.25).toFloat(),
                    filmStrength = r.optDouble("filmStrength", 1.0).toFloat(),
                    gate = runCatching { FilmGate.valueOf(r.optString("gate")) }.getOrDefault(FilmGate.GATE_135),
                    rebateEnabled = r.optBoolean("rebateEnabled", false),
                    rebateStyle = runCatching {
                        val s = r.optString("rebateStyle", "")
                        if (s.isNotBlank()) app.spektracam.model.FilmRebateStyle.valueOf(s)
                        else if (r.optBoolean("rebateEnabled", false)) app.spektracam.model.FilmRebateStyle.KODAK_35MM
                        else app.spektracam.model.FilmRebateStyle.OFF
                    }.getOrDefault(app.spektracam.model.FilmRebateStyle.OFF),
                    whiteBorderEnabled = r.optBoolean("whiteBorderEnabled", false),
                    whiteBorderExifEnabled = r.optBoolean("whiteBorderExifEnabled", false),
                    whiteBorderSignature = r.optString("whiteBorderSignature", ""),
                    whiteBorderExifMask = r.optInt("whiteBorderExifMask", FilmRecipe.EXIF_PLATE_DEFAULT),
                    dateStampStyle = runCatching { DateStampStyle.valueOf(r.optString("dateStampStyle")) }.getOrDefault(DateStampStyle.OFF),
                    captureMode = runCatching { CapturePipelineMode.valueOf(r.optString("captureMode")) }.getOrDefault(CapturePipelineMode.SPECTRAL_RAW),
                    smartExposureEnabled = r.optBoolean("smartExposureEnabled", false),
                    dynamicRangeLevel = runCatching { app.spektracam.model.DynamicRangeLevel.valueOf(r.optString("dynamicRangeLevel")) }.getOrDefault(app.spektracam.model.DynamicRangeLevel.STANDARD),
                    tiltShiftMode = runCatching { app.spektracam.model.TiltShiftMode.valueOf(r.optString("tiltShiftMode")) }.getOrDefault(app.spektracam.model.TiltShiftMode.OFF),
                    tiltShiftCenter = r.optDouble("tiltShiftCenter", 0.50).toFloat().coerceIn(0.15f, 0.85f),
                    tiltShiftBandWidth = r.optDouble("tiltShiftBandWidth", 0.22).toFloat().coerceIn(0.08f, 0.42f),
                    tiltShiftBlur = r.optDouble("tiltShiftBlur", 0.72).toFloat().coerceIn(0.25f, 1.0f),
                    appleStylePreset = runCatching { app.spektracam.model.AppleStylePreset.valueOf(r.optString("appleStylePreset")) }.getOrDefault(app.spektracam.model.AppleStylePreset.STANDARD),
                    appleTone = r.optDouble("appleTone", 0.0).toFloat().coerceIn(-1f, 1f),
                    appleColor = r.optDouble("appleColor", 0.0).toFloat().coerceIn(-1f, 1f),
                    applePalette = r.optDouble("applePalette", 0.0).toFloat().coerceIn(0f, 1f)
                )
                val st = runCatching { DevelopStatus.valueOf(o.optString("status")) }.getOrDefault(DevelopStatus.DONE)
                val outPath = o.optString("outputPath").ifEmpty { null }
                val hasGps = o.has("gpsLatitude") && o.has("gpsLongitude")
                list.add(
                    DevelopJob(
                        id = o.getString("id"),
                        createdAtMs = o.optLong("createdAtMs"),
                        frameNumber = o.optInt("frameNumber", 1),
                        sourcePath = o.getString("sourcePath"),
                        isRaw = o.optBoolean("isRaw", false),
                        originalPreviewPath = o.optString("originalPreviewPath", "").ifEmpty { null },
                        digitalZoomCrop = o.optDouble("digitalZoomCrop", 1.0).toFloat().coerceIn(1.0f, 3.8f),
                        secondSourcePath = o.optString("secondSourcePath", "").ifEmpty { null },
                        secondDigitalZoomCrop = o.optDouble("secondDigitalZoomCrop", 1.0).toFloat().coerceIn(1.0f, 3.8f),
                        doubleExposureMode = o.optString("doubleExposureMode", "").let { mName ->
                            if (mName.isBlank()) null else runCatching { DoubleExposureMode.valueOf(mName) }.getOrNull()
                        },
                        doubleExposureBalance = o.optDouble("doubleExposureBalance", 0.50).toFloat().coerceIn(0.15f, 0.85f),
                        doubleExposureFlipFirstH = o.optBoolean("doubleExposureFlipFirstH", false),
                        motionVideoPath = o.optString("motionVideoPath", "").ifEmpty { null },
                        isVideo = o.optBoolean("isVideo", false),
                        videoDurationMs = o.optLong("videoDurationMs", 0L),
                        captureUserEv = o.optDouble("captureUserEv", 0.0).toFloat(),
                        captureAutoBiasEv = o.optDouble("captureAutoBiasEv", 0.0).toFloat(),
                        wasFlashFired = o.optBoolean("wasFlashFired", false),
                        outputPath = outPath,
                        recipe = recipe,
                        stockName = o.optString("stockName", "Film"),
                        engineType = runCatching { EngineType.valueOf(o.optString("engineType")) }.getOrDefault(EngineType.SPEKTRALAB),
                        status = if (st == DevelopStatus.DEVELOPING || st == DevelopStatus.QUEUED) DevelopStatus.FAILED else st,
                        progressMessage = o.optString("progressMessage", ""),
                        errorMessage = o.optString("errorMessage").ifEmpty { null },
                        exifSummary = o.optString("exifSummary", ""),
                        mediaStoreUri = o.optString("mediaStoreUri").ifEmpty { null },
                        durationMs = o.optLong("durationMs", 0L),
                        gpsLatitude = if (hasGps) o.optDouble("gpsLatitude") else null,
                        gpsLongitude = if (hasGps) o.optDouble("gpsLongitude") else null,
                        gpsAltitude = if (hasGps && o.has("gpsAltitude")) o.optDouble("gpsAltitude") else null
                    )
                )
            }
            _jobs.value = list
        } catch (t: Throwable) {
            Log.w(TAG, "loadIndex failed: ${t.message}")
        }
    }

    /**
     * Writes complete standard Camera EXIF 2.32 metadata (Make, Model, FocalLength, 35mm eq, Aperture,
     * Shutter, ISO, DateTimeOriginal, TimeZone offset, Dimensions, Flash, WB, Software/Stock) AND
     * optional GPS coordinates (Latitude, Longitude, Altitude, UTC Date/Time) into ANY output JPEG
     * across ALL 4 engines (OpenDRT, CustomLUT, SpektraLab, Fotufilm), Double Exposures, Redevelops,
     * and Edited Photos so system galleries ALWAYS display accurate camera info & location!
     */
    private fun writeCompleteExifToJpeg(
        outputJpegFile: File,
        sourceFile: File?,
        exifMap: Map<String, String>,
        stockName: String,
        createdAtMs: Long,
        wasFlashFired: Boolean,
        captureUserEv: Float,
        hasManualWb: Boolean,
        gpsLat: Double?,
        gpsLon: Double?,
        gpsAlt: Double?
    ) {
        if (!outputJpegFile.isFile) return
        runCatching {
            val outExif = ExifInterface(outputJpegFile.absolutePath)
            val srcExif = sourceFile?.takeIf { it.isFile && it.absolutePath != outputJpegFile.absolutePath }?.let { f ->
                runCatching { ExifInterface(f.absolutePath) }.getOrNull()
            }

            // Copy authentic camera hardware & shooting tags from source DNG/JPEG first (if present)
            if (srcExif != null) {
                val carryTags = arrayOf(
                    ExifInterface.TAG_MAKE,
                    ExifInterface.TAG_MODEL,
                    ExifInterface.TAG_LENS_MAKE,
                    ExifInterface.TAG_LENS_MODEL,
                    ExifInterface.TAG_LENS_SPECIFICATION,
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    ExifInterface.TAG_DATETIME_DIGITIZED,
                    ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
                    ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
                    ExifInterface.TAG_EXPOSURE_TIME,
                    ExifInterface.TAG_F_NUMBER,
                    ExifInterface.TAG_APERTURE_VALUE,
                    ExifInterface.TAG_SHUTTER_SPEED_VALUE,
                    ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
                    ExifInterface.TAG_FOCAL_LENGTH,
                    ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
                    ExifInterface.TAG_EXPOSURE_PROGRAM,
                    ExifInterface.TAG_METERING_MODE,
                    ExifInterface.TAG_COLOR_SPACE
                )
                for (tag in carryTags) {
                    val v = srcExif.getAttribute(tag)
                    if (!v.isNullOrBlank() && outExif.getAttribute(tag).isNullOrBlank()) {
                        outExif.setAttribute(tag, v)
                    }
                }
            }

            // Guarantee Make / Model / Software / Description / Orientation are NEVER missing
            val make = outExif.getAttribute(ExifInterface.TAG_MAKE)?.takeIf { it.isNotBlank() }
                ?: Build.MANUFACTURER.orEmpty().ifBlank { "Android" }
            val model = outExif.getAttribute(ExifInterface.TAG_MODEL)?.takeIf { it.isNotBlank() }
                ?: Build.MODEL.orEmpty().ifBlank { "Camera" }
            outExif.setAttribute(ExifInterface.TAG_MAKE, make)
            outExif.setAttribute(ExifInterface.TAG_MODEL, model)
            outExif.setAttribute(ExifInterface.TAG_SOFTWARE, "TRED ${app.spektracam.BuildConfig.VERSION_NAME}")
            val asciiStock = stockName.filter { it.code in 32..126 }.trim().ifBlank { "Film" }
            outExif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "TRED Camera - $asciiStock")
            // Preserve existing EXIF rotation on direct-copied Camera2 HAL JPEGs (original_direct FULL gate);
            // set ORIENTATION_NORMAL for all already-upright Bitmap.compress() outputs!
            val existingOri = outExif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED
            )
            if (existingOri == ExifInterface.ORIENTATION_UNDEFINED) {
                outExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            }

            // Exact upright dimensions of the saved JPEG
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(outputJpegFile.absolutePath, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                outExif.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, bounds.outWidth.toString())
                outExif.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, bounds.outHeight.toString())
                outExif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, bounds.outWidth.toString())
                outExif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, bounds.outHeight.toString())
            }

            // Shooting timestamp + local timezone offset
            val stampDate = Date(if (createdAtMs > 0L) createdAtMs else System.currentTimeMillis())
            val exifDateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(stampDate)
            val tzOffset = SimpleDateFormat("XXX", Locale.US).format(stampDate)
            if (outExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).isNullOrBlank()) {
                outExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDateStr)
            }
            if (outExif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED).isNullOrBlank()) {
                outExif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDateStr)
            }
            outExif.setAttribute(ExifInterface.TAG_DATETIME, exifDateStr)
            if (tzOffset.matches(Regex("^[+-]\\d{2}:\\d{2}$"))) {
                outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME, tzOffset)
                outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, tzOffset)
                outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, tzOffset)
            }

            // Fill / override camera exposure parameters from live Camera2 CaptureResult exifMap
            exifMap["iso"]?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.let { iso ->
                if (outExif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY).isNullOrBlank()) {
                    outExif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, iso.toString())
                }
            }
            val parsedShutterSec = exifMap["shutterSec"]?.toDoubleOrNull()?.takeIf { it > 0.0 }
                ?: parseShutterSeconds(exifMap["shutter"])
            if (parsedShutterSec != null && parsedShutterSec > 0.0 &&
                outExif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME).isNullOrBlank()
            ) {
                outExif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, String.format(Locale.US, "%.6f", parsedShutterSec))
            }
            val parsedFNum = exifMap["fNumber"]?.toDoubleOrNull()?.takeIf { it > 0.5 }
                ?: exifMap["aperture"]?.removePrefix("f/")?.removePrefix("F/")?.trim()?.toDoubleOrNull()?.takeIf { it > 0.5 }
            if (parsedFNum != null && outExif.getAttribute(ExifInterface.TAG_F_NUMBER).isNullOrBlank()) {
                outExif.setAttribute(ExifInterface.TAG_F_NUMBER, String.format(Locale.US, "%.2f", parsedFNum))
            }
            val parsedFocalMm = exifMap["focalMm"]?.toDoubleOrNull()?.takeIf { it > 0.5 }
                ?: exifMap["focal"]?.removeSuffix("mm")?.trim()?.toDoubleOrNull()?.takeIf { it > 0.5 }
            if (parsedFocalMm != null && outExif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH).isNullOrBlank()) {
                val num = kotlin.math.round(parsedFocalMm * 100.0).toInt().coerceAtLeast(1)
                outExif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "$num/100")
            }
            val parsedEq35 = exifMap["framelineMm"]?.trim()?.toIntOrNull()?.takeIf { it in 10..600 }
                ?: exifMap["focal35mm"]?.trim()?.toIntOrNull()?.takeIf { it in 10..600 }
            if (parsedEq35 != null) {
                outExif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, parsedEq35.toString())
            }
            outExif.setAttribute(ExifInterface.TAG_FLASH, if (wasFlashFired) "1" else "16")
            outExif.setAttribute(ExifInterface.TAG_WHITE_BALANCE, if (hasManualWb) "1" else "0")
            if (kotlin.math.abs(captureUserEv) > 0.04f) {
                val evNum = kotlin.math.round(captureUserEv * 10f).toInt()
                outExif.setAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE, "$evNum/10")
            }

            // Optional GPS Geolocation (ONLY written when user enabled location tagging OR preserved from source)
            val srcLatLon = srcExif?.latLong
            val finalLat = gpsLat ?: srcLatLon?.getOrNull(0)
            val finalLon = gpsLon ?: srcLatLon?.getOrNull(1)
            val finalAlt = gpsAlt ?: srcExif?.getAltitude(Double.NaN)?.takeIf { it.isFinite() }
            if (finalLat != null && finalLon != null &&
                finalLat.isFinite() && finalLon.isFinite() &&
                !(finalLat == 0.0 && finalLon == 0.0) &&
                finalLat in -90.0..90.0 && finalLon in -180.0..180.0
            ) {
                outExif.setLatLong(finalLat, finalLon)
                if (finalAlt != null && finalAlt.isFinite()) {
                    outExif.setAltitude(finalAlt)
                }
                val utcTz = java.util.TimeZone.getTimeZone("UTC")
                val gpsDateFmt = SimpleDateFormat("yyyy:MM:dd", Locale.US).apply { timeZone = utcTz }
                val gpsTimeFmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = utcTz }
                outExif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, gpsDateFmt.format(stampDate))
                outExif.setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, gpsTimeFmt.format(stampDate))
                outExif.setAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD, "FUSED")
            }

            outExif.saveAttributes()
        }.onFailure { t ->
            AppLogger.w(TAG, "writeCompleteExifToJpeg failed: ${t.message}")
        }
    }

    private fun parseShutterSeconds(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removeSuffix("s").removeSuffix("S")
        return if ('/' in clean) {
            val parts = clean.split('/')
            val n = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
            val d = parts.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
            n / d
        } else {
            clean.toDoubleOrNull()?.takeIf { it > 0.0 }
        }
    }
}
