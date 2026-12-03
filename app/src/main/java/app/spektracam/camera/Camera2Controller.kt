// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import app.spektracam.model.CameraLensOption
import app.spektracam.model.FlashMode
import app.spektracam.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

data class CapturedPhoto(
    val file: File,
    val isRaw: Boolean,
    val exifSummary: Map<String, String>,
    val digitalZoomCrop: Float = 1.0f,
    val userEvStops: Float = 0f,
    val autoBiasEv: Float = 0f,
    val wasFlashFired: Boolean = false
)

private enum class FlashCaptureStrategy {
    NONE,
    AE_ALWAYS_FLASH,
    AE_AUTO_FLASH_FIRE,
    AE_AUTO_FLASH_NO_FIRE,
    TORCH_METERED,
    TORCH_CONTINUOUS
}

data class CameraHardwareState(
    val isFrontCamera: Boolean = false,
    val rawSupported: Boolean = false,
    val flashSupported: Boolean = false,
    val evRange: IntRange = -12..12,
    val evStep: Float = 1f / 3f,
    val isoRange: IntRange = 50..3200,
    val shutterRangeNs: LongRange = 1_000_000L..250_000_000L,
    val minZoom: Float = 1f,
    val maxZoom: Float = 4f,
    val liveIso: Int = 100,
    val liveShutterNs: Long = 16_666_666L,
    val manualExposure: Boolean = false,
    val manualIso: Int = 200,
    val manualShutterNs: Long = 8_333_333L,
    val evCompensationStops: Float = 0f,
    val autoHighlightBiasEv: Float = 0f,
    val zoomRatio: Float = 1.0f,
    val availableLenses: List<CameraLensOption> = emptyList(),
    val activeLensId: String = "main",
    val activeFocalEqMm: Int = 24,
    val flashMode: FlashMode = FlashMode.OFF,
    val aeAfLocked: Boolean = false,
    val isCapturing: Boolean = false
)

/**
 * Production Camera2 Pro Controller (v1.8.0):
 * - Physical telephoto & ultrawide hardware access via standalone IDs + Android P+ OutputConfiguration.setPhysicalCameraId()
 * - Full-resolution JPEG (up to 4656x3500 / 16MP) + OIS + High-Quality telephoto MFNR pipeline
 * - 12-bit RAW DNG on 24/28/35mm main lens with 3-tier session fallback (Preview+JPEG+RAW -> Preview+RAW -> Preview+JPEG)
 * - Real 2-phase Camera2 AE Precapture + FLASH_MODE_SINGLE / FLASH_MODE_TORCH flash engine
 * - Zero-flicker silent highlight-protection AE (native butter-smooth live preview + capture-time highlight-safe shutter!)
 */
class Camera2Controller(
    private val context: Context,
    private val onPreviewSizeSelected: (Int, Int) -> Unit
) {
    companion object {
        private const val TAG = "Camera2Controller"
    }

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val bgThread: HandlerThread = HandlerThread("SpektraCam2").apply { start() }
    private val bgHandler: Handler = Handler(bgThread.looper)
    private val bgExecutor: Executor = Executor { cmd -> bgHandler.post(cmd) }

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var characteristics: CameraCharacteristics? = null
    @Volatile private var previewSurfaceTexture: SurfaceTexture? = null
    private var previewSurface: Surface? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null

    private data class DiscoveredPhysCam(
        val id: String,
        val eqMm: Int,
        val maxZ: Float,
        val rawCap: Boolean,
        val isSubCameraOfPrimary: Boolean,
        val isPublic: Boolean,
        val maxJpegPixels: Long
    )

    private var activeCameraId: String = "0"
    private var primaryBackId: String = "0"
    private var primaryBaseMm: Int = 24
    private var primaryMinZoom: Float = 1.0f
    private var primaryMaxZoom: Float = 4.0f
    private var discoveredStandalonePhys: List<DiscoveredPhysCam> = emptyList()
    private var discoveredPrimarySubPhys: List<DiscoveredPhysCam> = emptyList()
    private val failedCameraIds = mutableSetOf<String>()
    private val failedPhysicalSubIds = mutableSetOf<String>()
    private var activePhysicalSubId: String? = null
    private var activePhysicalSubChars: CameraCharacteristics? = null
    private var sensorOrientation: Int = 90
    private var aeOffSupported: Boolean = false
    private var aeAlwaysFlashSupported: Boolean = false
    private var aeAutoFlashSupported: Boolean = false
    private var oisSupported: Boolean = false
    private var flashAvailable: Boolean = false

    @Volatile private var displayRotationSurface: Int = Surface.ROTATION_0
    @Volatile private var rawStreamRequested: Boolean = true
    @Volatile private var autoExposureGuardEnabled: Boolean = true
    @Volatile private var targetVideoFps: Int = 0
    @Volatile private var videoSessionMode: Boolean = false
    @Volatile private var videoPrefer4kPreview: Boolean = false
    @Volatile private var uiPausedForHighRefresh: Boolean = false
    @Volatile private var sessionHasJpeg: Boolean = true
    @Volatile private var isOpening: Boolean = false
    @Volatile private var pendingReopenCameraId: String? = null
    @Volatile private var openRequestGeneration: Int = 0
    @Volatile private var liveZoomRatio: Float = 1.0f
    @Volatile private var zoomRampGeneration: Int = 0
    @Volatile private var aeAfLocked: Boolean = false
    private var lockedMeterRegion: MeteringRectangle? = null
    @Volatile var onLensHandoffReady: (() -> Unit)? = null

    // Live hardware telemetry updated smoothly on every preview frame (zero GC; reset on close/lens switch)
    @Volatile private var lastRawIso: Int = 0
    @Volatile private var lastRawShutterNs: Long = 0L
    @Volatile private var lastAeState: Int = CaptureResult.CONTROL_AE_STATE_INACTIVE
    @Volatile var currentLocation: android.location.Location? = null
    @Volatile private var emaClipped: Float = 0f
    @Volatile private var emaBright: Float = 0f
    @Volatile private var emaLuma: Float = 0.4f

    private val _state = MutableStateFlow(CameraHardwareState())
    val state: StateFlow<CameraHardwareState> = _state.asStateFlow()

    // Pending capture & 2-tier AE-metered flash state
    private var pendingCaptureCallback: ((CapturedPhoto?) -> Unit)? = null
    private var pendingCaptureWantRaw: Boolean = false
    private var pendingCaptureZoomCrop: Float = 1.0f
    private var pendingCaptureUserEv: Float = 0f
    private var pendingCaptureAutoBiasEv: Float = 0f
    private var pendingCaptureFlashFired: Boolean = false
    private var pendingCaptureDestDir: File? = null
    private var pendingCapturePreferRaw: Boolean = true
    private var pendingRawImage: Image? = null
    private var pendingCaptureResult: TotalCaptureResult? = null
    private var awaitingPrecapture: Boolean = false
    private var precaptureStartedSeen: Boolean = false
    private var precaptureStartMs: Long = 0L
    private var awaitingTorchMeter: Boolean = false
    private var torchMeterStartMs: Long = 0L
    private var torchMeterSearchingSeen: Boolean = false
    private val captureLock = Any()

    private val captureWatchdog = Runnable {
        val timedOut: Boolean
        synchronized(captureLock) {
            timedOut = _state.value.isCapturing
        }
        if (timedOut) {
            AppLogger.w(TAG, "Capture watchdog triggered; releasing shutter state")
            val hadTempTorch = awaitingTorchMeter
            awaitingPrecapture = false
            awaitingTorchMeter = false
            if (hadTempTorch) updateRepeatingPreview()
            finishCapture(null)
        }
    }

    private val precaptureFallback = Runnable {
        if (awaitingPrecapture) {
            awaitingPrecapture = false
            val mode = _state.value.flashMode
            val wantFlash = mode == FlashMode.ON ||
                (mode == FlashMode.AUTO && lastAeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED)
            AppLogger.i(
                TAG,
                "Precapture timeout (seen=$precaptureStartedSeen mode=$mode lastAe=$lastAeState wantFlash=$wantFlash)"
            )
            when {
                precaptureStartedSeen && mode == FlashMode.ON ->
                    executeStillCaptureInternal(FlashCaptureStrategy.AE_ALWAYS_FLASH, ranPrecapture = true)
                precaptureStartedSeen && mode == FlashMode.AUTO && wantFlash ->
                    executeStillCaptureInternal(FlashCaptureStrategy.AE_AUTO_FLASH_FIRE, ranPrecapture = true)
                !precaptureStartedSeen && wantFlash ->
                    // HAL ignored AE_PRECAPTURE_TRIGGER_START on this lens -> switch to Torch-Metered AE flash!
                    runTorchMeteredFlashPhase()
                else ->
                    executeStillCaptureInternal(FlashCaptureStrategy.NONE, ranPrecapture = precaptureStartedSeen)
            }
        }
    }

    private val torchMeterFallback = Runnable {
        if (awaitingTorchMeter) {
            awaitingTorchMeter = false
            AppLogger.i(TAG, "Torch-metered AE window ready -> shooting still (lastAe=$lastAeState)")
            executeStillCaptureInternal(FlashCaptureStrategy.TORCH_METERED, ranPrecapture = false)
        }
    }

    init {
        bgHandler.post { discoverBackLenses() }
    }

    fun setDisplayRotation(surfaceRotation: Int) {
        displayRotationSurface = surfaceRotation
    }

    fun setAutoExposureGuardEnabled(enabled: Boolean) {
        autoExposureGuardEnabled = enabled
        if (!enabled) {
            emaClipped = 0f
            emaBright = 0f
            if (abs(_state.value.autoHighlightBiasEv) > 0.01f) {
                _state.value = _state.value.copy(autoHighlightBiasEv = 0f)
            }
        }
    }

    /**
     * SILENT, ZERO-FLICKER highlight-protection meter:
     * NEVER pokes live preview CONTROL_AE_EXPOSURE_COMPENSATION (so the viewfinder stays 100%
     * smooth like a native phone camera with ZERO frame-by-frame brightness jumping!).
     * Instead, smoothly tracks highlight clipping via EMA and applies exact highlight-safe
     * shutter speed ONLY on the captured still frame (paired with SpektraLab RFC-023 sceneLatitude).
     */
    fun onLiveHighlightMeterSample(clippedFraction: Float, brightFraction: Float, meanLuma: Float) {
        val s = _state.value
        if (!autoExposureGuardEnabled || s.manualExposure || s.aeAfLocked || s.isCapturing || abs(s.evCompensationStops) > 0.05f) {
            if (abs(s.autoHighlightBiasEv) > 0.01f) {
                _state.value = s.copy(autoHighlightBiasEv = 0f)
            }
            return
        }

        // Smooth EMA filtering so brief hand movements never cause jitter
        emaClipped = emaClipped * 0.65f + clippedFraction * 0.35f
        emaBright = emaBright * 0.65f + brightFraction * 0.35f
        emaLuma = emaLuma * 0.65f + meanLuma * 0.35f

        val targetBias = when {
            emaClipped > 0.12f -> -1.50f
            emaClipped > 0.06f || (emaClipped > 0.030f && emaBright > 0.28f) -> -1.00f
            emaClipped > 0.018f || (emaClipped > 0.010f && emaBright > 0.20f) -> -0.50f
            else -> 0f
        }

        val clampedBias = if (emaLuma < 0.14f && emaClipped < 0.04f) {
            targetBias.coerceAtLeast(-0.85f)
        } else {
            targetBias
        }

        if (abs(clampedBias - s.autoHighlightBiasEv) > 0.08f) {
            _state.value = s.copy(autoHighlightBiasEv = clampedBias)
        }
    }

    private fun shouldAttachRawForLens(
        cameraId: String,
        physicalSubId: String?,
        zoomRatio: Float,
        rawCapable: Boolean
    ): Boolean {
        if (!rawStreamRequested || !rawCapable) return false
        // Keep 12-bit RAW strictly on primary back main lens for 24mm (1.0x), 28mm (1.17x), 35mm (1.46x).
        // Detach RAW on all ultrawide (<0.98x), telephoto (>1.56x), and standalone/sub physical lenses
        // so OEM HALs unlock optical telephotos, OIS, and HIGH_QUALITY MFNR JPEG pipeline without failing session configure!
        if (cameraId != primaryBackId || physicalSubId != null) return false
        return zoomRatio in 0.98f..1.56f
    }

    private fun shouldAttachRawForCurrentLens(rawCapable: Boolean): Boolean {
        return shouldAttachRawForLens(
            cameraId = activeCameraId,
            physicalSubId = activePhysicalSubId,
            zoomRatio = _state.value.zoomRatio,
            rawCapable = rawCapable
        )
    }

    fun setRawStreamEnabled(enabled: Boolean) {
        if (rawStreamRequested == enabled) return
        rawStreamRequested = enabled
        bgHandler.post {
            if (videoSessionMode || uiPausedForHighRefresh) return@post
            val cam = cameraDevice ?: return@post
            val chars = characteristics ?: return@post
            createSession(
                camera = cam,
                chars = chars,
                allowRaw = shouldAttachRawForCurrentLens(_state.value.rawSupported),
                includeJpeg = true,
                physicalSubId = activePhysicalSubId
            )
        }
    }

    /**
     * Releases CameraDevice cleanly while full-screen / high-coverage UI (Settings, Film Catalog,
     * Gallery, 120fps Photo Editor, Guide, Logs) covers the viewfinder.
     *
     * Why this unlocks true 120Hz/144Hz on ALL Android 12-16 OEM ROMs (ColorOS/HyperOS/OriginOS/OneUI):
     * Android's system_server CameraServiceProxy installs a package-wide 60Hz refresh-rate cap
     * whenever any CameraDevice is open. Closing the device while the viewfinder is covered
     * immediately lifts the OS 60Hz ceiling (while GLSurfaceView holds its last rendered frame
     * smoothly with zero black flash until reopened!).
     */
    fun setUiPausedForHighRefresh(paused: Boolean) {
        bgHandler.post {
            if (uiPausedForHighRefresh == paused) return@post
            if (paused && _state.value.isCapturing) return@post
            uiPausedForHighRefresh = paused
            AppLogger.i(TAG, "setUiPausedForHighRefresh -> $paused")
            if (paused) {
                closeCameraInternal()
            } else if (previewSurfaceTexture != null && cameraDevice == null && !isOpening) {
                openCurrentCameraInternal()
            }
        }
    }

    private fun discoverBackLenses() {
        try {
            val publicIds = cameraManager.cameraIdList.toList()
            val publicIdSet = publicIds.toSet()
            val publicBackIds = publicIds.filter { id ->
                runCatching {
                    val c = cameraManager.getCameraCharacteristics(id)
                    val facing = c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                    val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    val maxJpeg = map?.getOutputSizes(ImageFormat.JPEG)
                        ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                    facing && maxJpeg != null && maxJpeg.width >= 1280 && maxJpeg.height >= 720
                }.getOrDefault(false)
            }
            if (publicBackIds.isEmpty()) return

            // Exact v1.0.0 primary back camera selection (preserves 24/28/35mm 12-bit RAW color science)
            val primaryId = publicIds.firstOrNull { id ->
                runCatching {
                    cameraManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }.getOrDefault(false)
            } ?: publicBackIds.first()
            primaryBackId = primaryId

            val primaryChars = cameraManager.getCameraCharacteristics(primaryId)
            val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                primaryChars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            } else null

            val minZ = zoomRange?.lower ?: 1.0f
            val maxZ = zoomRange?.upper ?: (primaryChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4.0f)
            primaryMinZoom = minZ
            primaryMaxZoom = maxZ

            val rawPrimaryEq = estimate35mmFocal(primaryChars)
            val baseMm = when {
                rawPrimaryEq in 22..25 -> 24
                rawPrimaryEq in 26..27 -> 26
                else -> rawPrimaryEq.coerceIn(22, 28)
            }
            primaryBaseMm = baseMm

            val diagLines = StringBuilder()
            diagLines.append("PrimaryId=").append(primaryId)
                .append(" public=[").append(publicIds.joinToString(",")).append("]")
                .append(" base=").append(baseMm).append("mm")
                .append(" zoom=[").append("%.2f".format(minZ)).append("..").append("%.1f".format(maxZ)).append("]\n")

            // Build universal candidate ID pool:
            // 1) All public cameraIdList entries
            // 2) Concurrent camera IDs (API 30+, occasionally includes aux IDs omitted from cameraIdList)
            // 3) All Android P+ physicalCameraIds under public back cameras
            // 4) Hidden OEM auxiliary physical IDs (OPPO/OnePlus 4..9, Xiaomi 20..29 & 60..65, vivo 2..9, Samsung 50..60, etc.)
            val candidateIds = LinkedHashSet<String>()
            candidateIds.addAll(publicIds)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    cameraManager.concurrentCameraIds.forEach { set -> candidateIds.addAll(set) }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (pid in publicBackIds) {
                    runCatching {
                        cameraManager.getCameraCharacteristics(pid).physicalCameraIds.forEach { candidateIds.add(it) }
                    }
                }
            }
            for (n in 0..99) {
                candidateIds.add(n.toString())
            }

            val standalonePhys = mutableListOf<DiscoveredPhysCam>()
            val primarySubPhys = mutableListOf<DiscoveredPhysCam>()
            val inspectedIds = HashSet<String>()
            val extraPhysFromHiddenLogical = LinkedHashSet<String>()
            val skippedProbed = mutableListOf<String>()

            fun inspectStandaloneCandidate(id: String) {
                if (!inspectedIds.add(id)) return
                val isPublic = id in publicIdSet
                runCatching {
                    val c = cameraManager.getCameraCharacteristics(id)
                    val facing = c.get(CameraCharacteristics.LENS_FACING)
                    if (facing != CameraCharacteristics.LENS_FACING_BACK) {
                        if (!isPublic) skippedProbed.add("$id(facing=$facing)")
                        return@runCatching
                    }
                    val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    if (map == null) {
                        if (!isPublic) skippedProbed.add("$id(noMap)")
                        return@runCatching
                    }
                    if (map.getOutputSizes(SurfaceTexture::class.java).isNullOrEmpty()) {
                        if (!isPublic) skippedProbed.add("$id(noST)")
                        return@runCatching
                    }
                    val maxJpg = map.getOutputSizes(ImageFormat.JPEG)
                        ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                    if (maxJpg == null) {
                        if (!isPublic) skippedProbed.add("$id(noJpg)")
                        return@runCatching
                    }
                    val maxJpgPx = maxJpg.width.toLong() * maxJpg.height.toLong()
                    if (isPublic) {
                        if (maxJpg.width < 1280 || maxJpg.height < 720) return@runCatching
                    } else {
                        // Filter out 2MP (1600x1200 = 1.92MP) junk macro/depth sensors on hidden IDs while keeping all real 3MP..200MP telephotos!
                        if (maxJpg.width < 1600 || maxJpg.height < 1200 || maxJpgPx < 2_500_000L) {
                            skippedProbed.add("$id(small=${maxJpg.width}x${maxJpg.height})")
                            return@runCatching
                        }
                    }
                    val focalLengths = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    val primaryFocal = focalLengths?.firstOrNull()
                    if (primaryFocal == null || primaryFocal <= 0.1f) {
                        if (!isPublic) skippedProbed.add("$id(noFl)")
                        return@runCatching
                    }

                    val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                    val isMonochrome = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME)
                    if (isMonochrome && id != primaryId) {
                        if (!isPublic) skippedProbed.add("$id(mono)")
                        return@runCatching
                    }

                    val physIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        runCatching { c.physicalCameraIds }.getOrDefault(emptySet())
                    } else emptySet()
                    if (physIds.isNotEmpty()) {
                        extraPhysFromHiddenLogical.addAll(physIds)
                    }
                    val isLogicalMulti = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) &&
                        physIds.size >= 2

                    val eq = estimate35mmFocal(c)
                    val mz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: 4f
                    } else {
                        c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
                    }
                    val hasRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) &&
                        !map.getOutputSizes(ImageFormat.RAW_SENSOR).isNullOrEmpty()
                    val physStr = physIds.joinToString(",")
                    diagLines.append("  cam=").append(id)
                        .append(" eq=").append(eq).append("mm")
                        .append(" fl=").append("%.2f".format(primaryFocal))
                        .append(" raw=").append(hasRaw)
                        .append(" maxZ=").append("%.1f".format(mz))
                        .append(" jpg=").append(maxJpg.width).append('x').append(maxJpg.height)
                        .append(if (isLogicalMulti) " logical" else "")
                        .append(if (!isPublic) " [hidden]" else "")
                        .append(if (physStr.isNotEmpty()) " phys=[$physStr]" else "")
                        .append('\n')

                    // Only standalone physical cameras (non-logical multi-cam) enter standalonePhys for direct opening!
                    if (!isLogicalMulti && eq in 10..320) {
                        standalonePhys.add(
                            DiscoveredPhysCam(
                                id = id,
                                eqMm = eq,
                                maxZ = mz.coerceAtLeast(1.0f),
                                rawCap = hasRaw,
                                isSubCameraOfPrimary = false,
                                isPublic = isPublic,
                                maxJpegPixels = maxJpgPx
                            )
                        )
                    }
                }
            }

            // Pass 1: inspect public + concurrent + hidden 0..99
            for (id in candidateIds) {
                inspectStandaloneCandidate(id)
            }
            // Pass 2: inspect any physicalCameraIds uncovered inside hidden logical cameras
            for (id in extraPhysFromHiddenLogical) {
                inspectStandaloneCandidate(id)
            }
            if (skippedProbed.isNotEmpty()) {
                diagLines.append("  probedSkipped=").append(skippedProbed.joinToString(",")).append('\n')
            }

            // 2) Inspect Android P+ physical sub-cameras behind logical primaryId
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val subIds = runCatching { primaryChars.physicalCameraIds }.getOrDefault(emptySet())
                for (subId in subIds) {
                    runCatching {
                        val c = cameraManager.getCameraCharacteristics(subId)
                        if (c.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) return@runCatching
                        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                        if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME)) return@runCatching
                        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return@runCatching
                        val maxJpg = map.getOutputSizes(ImageFormat.JPEG)
                            ?.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: return@runCatching
                        if (maxJpg.width < 1280) return@runCatching
                        val eq = estimate35mmFocal(c)
                        val mz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: 4f
                        } else {
                            c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
                        }
                        val hasRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) &&
                            !map.getOutputSizes(ImageFormat.RAW_SENSOR).isNullOrEmpty()
                        diagLines.append("  subPhys=").append(subId)
                            .append(" eq=").append(eq).append("mm")
                            .append(" raw=").append(hasRaw)
                            .append(" jpg=").append(maxJpg.width).append('x').append(maxJpg.height)
                            .append('\n')
                        if (eq in 10..320) {
                            primarySubPhys.add(
                                DiscoveredPhysCam(
                                    id = subId,
                                    eqMm = eq,
                                    maxZ = mz.coerceAtLeast(1.0f),
                                    rawCap = hasRaw,
                                    isSubCameraOfPrimary = true,
                                    isPublic = subId in publicIdSet,
                                    maxJpegPixels = maxJpg.width.toLong() * maxJpg.height.toLong()
                                )
                            )
                        }
                    }
                }
            }

            discoveredStandalonePhys = standalonePhys
            discoveredPrimarySubPhys = primarySubPhys

            val lenses = rebuildLensOptionsLocked(preserveActiveId = false, diagPrefix = diagLines.toString())
            if (lenses.isNotEmpty()) {
                _state.value = _state.value.copy(
                    minZoom = minZ,
                    maxZoom = maxZ
                )
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Lens discovery failed", t)
        }
    }

    private fun dedupePhysByFocal(list: List<DiscoveredPhysCam>): List<DiscoveredPhysCam> {
        val sorted = list.sortedWith(
            compareByDescending<DiscoveredPhysCam> { it.isPublic }
                .thenBy { it.id.toIntOrNull() ?: Int.MAX_VALUE }
                .thenByDescending { it.maxJpegPixels }
        )
        val picked = mutableListOf<DiscoveredPhysCam>()
        for (cam in sorted) {
            if (picked.none { abs(it.eqMm - cam.eqMm) <= 3 }) {
                picked.add(cam)
            }
        }
        return picked
    }

    private fun rebuildLensOptionsLocked(
        preserveActiveId: Boolean,
        diagPrefix: String? = null
    ): List<CameraLensOption> {
        val primaryId = primaryBackId
        val baseMm = primaryBaseMm
        val minZ = primaryMinZoom
        val maxZ = primaryMaxZoom

        val usableStandalone = discoveredStandalonePhys.filter { it.id !in failedCameraIds }
        val usableSub = discoveredPrimarySubPhys.filter { it.id !in failedPhysicalSubIds }

        val lenses = mutableListOf<CameraLensOption>()

        // 1) Ultrawide option (12mm..18mm)
        val discreteUw = dedupePhysByFocal(
            usableStandalone.filter { it.id != primaryId && it.eqMm < (baseMm * 0.78f) }
        ).minByOrNull { it.eqMm }
        val subUw = dedupePhysByFocal(
            usableSub.filter { it.eqMm < (baseMm * 0.78f) }
        ).minByOrNull { it.eqMm }
        when {
            discreteUw != null -> {
                val uwMm = discreteUw.eqMm.coerceIn(12, 18)
                lenses.add(CameraLensOption("mm_$uwMm", "${uwMm}mm", discreteUw.id, 1.0f, uwMm, null, isOpticalNative = true))
            }
            minZ < 0.90f -> {
                val uwMm = (baseMm * minZ).roundToInt().let { if (it <= 15) 14 else 16 }
                lenses.add(CameraLensOption("mm_$uwMm", "${uwMm}mm", primaryId, minZ, uwMm, null, isOpticalNative = true))
            }
            subUw != null -> {
                val uwMm = subUw.eqMm.coerceIn(12, 18)
                lenses.add(CameraLensOption("mm_$uwMm", "${uwMm}mm", primaryId, 1.0f, uwMm, subUw.id, isOpticalNative = true))
            }
        }

        // 2) Main wide option (24mm / 26mm)
        lenses.add(CameraLensOption("main", "${baseMm}mm", primaryId, 1.0f, baseMm, null, isOpticalNative = true))

        // 3) Deduplicated physical telephotos & periscopes (standalone + sub-camera)
        val discreteTeles = dedupePhysByFocal(
            usableStandalone.filter { it.id != primaryId && it.eqMm >= (baseMm * 1.55f) }
        )
        val subTeles = dedupePhysByFocal(
            usableSub.filter { it.eqMm >= (baseMm * 1.55f) }
        )
        val allOpticalTeles = dedupePhysByFocal(discreteTeles + subTeles).sortedBy { it.eqMm }

        val maxReachMm = maxOf(
            (baseMm * maxZ).roundToInt(),
            discreteTeles.maxOfOrNull { (it.eqMm * it.maxZ).roundToInt() } ?: (baseMm * 4),
            subTeles.maxOfOrNull { (it.eqMm * it.maxZ).roundToInt() } ?: (baseMm * 4)
        ).coerceAtMost(300)

        // Start from classic photography focal lengths, and align nearby telephoto slots to each
        // physical telephoto/periscope's exact native focal length (e.g., 75mm / 80mm / 115mm / 135mm)
        // so EVERY physical optical lens gets a guaranteed 1.00x native zero-crop slot!
        val targetSlots = mutableListOf(28, 35, 50, 70, 85, 120, 135, 200)
        for (tele in allOpticalTeles) {
            val nativeMm = tele.eqMm
            if (nativeMm < 48 || nativeMm > 280) continue
            val nearestIdx = targetSlots.indices
                .filter { targetSlots[it] >= 48 }
                .minByOrNull { abs(targetSlots[it] - nativeMm) }
            if (nearestIdx != null) {
                val nearest = targetSlots[nearestIdx]
                val diffRatio = abs(nearest - nativeMm).toFloat() / nearest.toFloat()
                if (diffRatio <= 0.10f) {
                    targetSlots[nearestIdx] = nativeMm
                } else if (targetSlots.none { abs(it - nativeMm) <= 4 }) {
                    targetSlots.add(nativeMm)
                }
            } else {
                targetSlots.add(nativeMm)
            }
        }
        val orderedSlots = targetSlots.distinct().sorted()

        for (mm in orderedSlots) {
            if (mm <= baseMm + 1) continue
            if (mm > maxReachMm + 6) continue

            // Priority 1: Standalone physical telephoto camera (public or probed hidden ID — direct open!)
            // Require mm >= 45 & tight 1.06x ceiling so 35mm stays true 35mm on 24mm 12-bit RAW.
            val standaloneMatch = if (mm >= 45) {
                discreteTeles
                    .filter { it.eqMm <= (mm * 1.06f).roundToInt() && (mm.toFloat() / it.eqMm) <= it.maxZ }
                    .maxByOrNull { it.eqMm }
            } else null
            if (standaloneMatch != null) {
                val z = (mm.toFloat() / standaloneMatch.eqMm.coerceAtLeast(10)).coerceIn(1.0f, standaloneMatch.maxZ)
                val isNative = z <= 1.06f
                lenses.add(CameraLensOption("mm_$mm", "${mm}mm", standaloneMatch.id, z, mm, null, isOpticalNative = isNative))
                continue
            }

            // Priority 2: Physical periscope sub-camera behind logical primaryId (bound via OutputConfiguration.setPhysicalCameraId)
            val subMatch = if (mm >= 45) {
                subTeles
                    .filter { it.eqMm <= (mm * 1.06f).roundToInt() && (mm.toFloat() / it.eqMm) <= it.maxZ }
                    .maxByOrNull { it.eqMm }
            } else null
            if (subMatch != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val z = (mm.toFloat() / subMatch.eqMm.coerceAtLeast(10)).coerceIn(1.0f, subMatch.maxZ)
                val isNative = z <= 1.06f
                lenses.add(CameraLensOption("mm_$mm", "${mm}mm", primaryId, z, mm, subMatch.id, isOpticalNative = isNative))
                continue
            }

            // Priority 3: Logical zoom on primaryId (with RAW detached above 1.56x so HAL SAT switches optical periscope!)
            val logicalRatio = mm.toFloat() / baseMm.toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && logicalRatio >= minZ * 0.96f && logicalRatio <= maxZ) {
                val clamped = logicalRatio.coerceIn(minZ, maxZ)
                lenses.add(CameraLensOption("mm_$mm", "${mm}mm", primaryId, clamped, mm, null))
            } else {
                val bestPhys = usableStandalone.filter { it.eqMm <= (mm * 1.15f) }.maxByOrNull { it.eqMm }
                if (bestPhys != null) {
                    val z = (mm.toFloat() / bestPhys.eqMm.toFloat()).coerceIn(1.0f, bestPhys.maxZ)
                    lenses.add(CameraLensOption("mm_$mm", "${mm}mm", bestPhys.id, z, mm, null))
                }
            }
        }

        val summaryLine = "Lenses: " + lenses.joinToString(" | ") {
            "${it.label}(cam=${it.cameraId}${if (it.physicalCameraId != null) ":phys=${it.physicalCameraId}" else ""},z=${"%.2f".format(it.zoomRatio)})"
        }
        if (diagPrefix != null) {
            val fullDiag = diagPrefix + summaryLine
            AppLogger.setCameraSummary(fullDiag)
            AppLogger.i(TAG, "Discovered lenses:\n$fullDiag")
        } else {
            AppLogger.i(TAG, "Rebuilt lenses (failedCam=$failedCameraIds failedPhys=$failedPhysicalSubIds):\n$summaryLine")
        }

        val nextActiveId = if (preserveActiveId) {
            val curId = _state.value.activeLensId
            if (lenses.any { it.id == curId }) curId else "main"
        } else {
            "main"
        }

        val activeMm = lenses.firstOrNull { it.id == nextActiveId }?.focalEqMm ?: baseMm
        _state.value = _state.value.copy(
            availableLenses = lenses,
            activeLensId = nextActiveId,
            activeFocalEqMm = activeMm
        )
        return lenses
    }

    /**
     * Resolves any continuous millimeter value (e.g. 14mm..200mm from the focal ruler dial)
     * to the best physical sensor + exact zoomRatio while preserving 24-35mm RAW & optical telephotos.
     */
    fun resolveLensForContinuousMm(targetMm: Int): CameraLensOption? {
        val lenses = _state.value.availableLenses
        if (lenses.isEmpty()) return null
        val minMm = lenses.minOf { it.focalEqMm }
        val maxMm = lenses.maxOf { it.focalEqMm }
        val mm = targetMm.coerceIn(minMm, maxMm)
        lenses.firstOrNull { it.focalEqMm == mm }?.let { return it }

        val baseMm = primaryBaseMm.coerceAtLeast(18)
        val uwLens = lenses.firstOrNull { it.focalEqMm < baseMm }
        if (mm < baseMm && uwLens != null) {
            if (uwLens.cameraId == primaryBackId && uwLens.physicalCameraId == null) {
                val z = (mm.toFloat() / baseMm.toFloat()).coerceIn(primaryMinZoom, 1.0f)
                return CameraLensOption("mm_$mm", "${mm}mm", primaryBackId, z, mm, null, isOpticalNative = false)
            }
            val z = (mm.toFloat() / uwLens.focalEqMm.coerceAtLeast(10)).coerceIn(1.0f, 2.0f)
            return CameraLensOption("mm_$mm", "${mm}mm", uwLens.cameraId, z, mm, uwLens.physicalCameraId, isOpticalNative = false)
        }

        // Check optical telephoto lenses for mm >= 45
        val usableStandalone = discoveredStandalonePhys.filter { it.id !in failedCameraIds && it.id != primaryBackId && it.eqMm >= (baseMm * 1.55f) }
        val usableSub = discoveredPrimarySubPhys.filter { it.id !in failedPhysicalSubIds && it.eqMm >= (baseMm * 1.55f) }
        if (mm >= 45) {
            val stand = usableStandalone
                .filter { it.eqMm <= mm && (mm.toFloat() / it.eqMm) <= it.maxZ }
                .maxByOrNull { it.eqMm }
            if (stand != null) {
                val z = (mm.toFloat() / stand.eqMm.coerceAtLeast(10)).coerceIn(1.0f, stand.maxZ)
                return CameraLensOption("mm_$mm", "${mm}mm", stand.id, z, mm, null, isOpticalNative = z <= 1.03f)
            }
            val sub = usableSub
                .filter { it.eqMm <= mm && (mm.toFloat() / it.eqMm) <= it.maxZ }
                .maxByOrNull { it.eqMm }
            if (sub != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val z = (mm.toFloat() / sub.eqMm.coerceAtLeast(10)).coerceIn(1.0f, sub.maxZ)
                return CameraLensOption("mm_$mm", "${mm}mm", primaryBackId, z, mm, sub.id, isOpticalNative = z <= 1.03f)
            }
        }
        val logicalZ = (mm.toFloat() / baseMm.toFloat()).coerceIn(primaryMinZoom, primaryMaxZoom)
        return CameraLensOption("mm_$mm", "${mm}mm", primaryBackId, logicalZ, mm, null, isOpticalNative = mm == baseMm)
    }

    /**
     * Immediate zero-ramp continuous focal adjustment for silky ruler scrubbing (14mm..200mm).
     * Stays on the active session at 60fps when sensor & RAW state are unchanged, and seamlessly
     * triggers session/sensor handoff only when crossing a physical optical boundary!
     */
    /**
     * Silky 60fps continuous focal-length update for the Leica Scroll-Wheel Ruler:
     * - While [commitHardwareSwitch] is false (finger actively dragging): NEVER tears down the
     *   CameraDevice or CaptureSession mid-swipe! Applies hardware zoom immediately at 60fps
     *   within the currently open camera's zoom range so 14mm..200mm scrubbing has ZERO stutter.
     * - When [commitHardwareSwitch] is true (finger lifted or paused 160ms): cleanly performs at
     *   most ONE physical sensor or RAW-stream handoff if needed.
     */
    fun setContinuousFocalMm(targetMm: Int, commitHardwareSwitch: Boolean = true) {
        val lens = resolveLensForContinuousMm(targetMm) ?: return
        bgHandler.post {
            zoomRampGeneration++
            val prevLens = _state.value.availableLenses.minByOrNull { abs(it.focalEqMm - lens.focalEqMm) }
            val matchedId = if (prevLens != null && abs(prevLens.focalEqMm - lens.focalEqMm) == 0) prevLens.id else lens.id
            val needReopen = activeCameraId != lens.cameraId || cameraDevice == null
            val physChanged = activePhysicalSubId != lens.physicalCameraId
            val effectiveRawCap = computeEffectiveRawSupported(characteristics, activePhysicalSubChars)
            val wantRaw = shouldAttachRawForLens(lens.cameraId, lens.physicalCameraId, lens.zoomRatio, effectiveRawCap)
            val rawChanged = wantRaw != (rawReader != null) || (!wantRaw && !sessionHasJpeg)

            if (!needReopen && !physChanged && !rawChanged) {
                liveZoomRatio = lens.zoomRatio
                _state.value = _state.value.copy(
                    activeLensId = matchedId,
                    activeFocalEqMm = lens.focalEqMm,
                    zoomRatio = lens.zoomRatio
                )
                updateRepeatingPreview()
                return@post
            }

            if (!commitHardwareSwitch) {
                // Mid-drag fast path: keep preview silky on the currently open camera without
                // reopening hardware or tearing down CaptureSession until drag settles!
                val curChars = characteristics
                if (cameraDevice != null && captureSession != null && curChars != null) {
                    val curBaseMm = if (activeCameraId == primaryBackId) {
                        primaryBaseMm.coerceAtLeast(18)
                    } else {
                        estimate35mmFocal(curChars).coerceAtLeast(12)
                    }
                    val curRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        curChars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                    } else null
                    val curMinZ = curRange?.lower ?: 1.0f
                    val curMaxZ = (curRange?.upper ?: (curChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4.0f))
                        .coerceAtMost(10.0f)
                    val desiredCurZoom = (lens.focalEqMm.toFloat() / curBaseMm.toFloat()).coerceIn(curMinZ, curMaxZ)
                    liveZoomRatio = desiredCurZoom
                    _state.value = _state.value.copy(
                        activeLensId = matchedId,
                        activeFocalEqMm = lens.focalEqMm,
                        zoomRatio = desiredCurZoom
                    )
                    updateRepeatingPreview()
                } else {
                    _state.value = _state.value.copy(
                        activeLensId = matchedId,
                        activeFocalEqMm = lens.focalEqMm
                    )
                }
                return@post
            }

            selectLens(lens.copy(id = matchedId))
        }
    }

    private fun estimate35mmFocal(chars: CameraCharacteristics): Int {
        val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.5f
        val sensor = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (sensor == null || sensor.width <= 0f || sensor.height <= 0f) return 24
        val diag = hypot(sensor.width.toDouble(), sensor.height.toDouble()).toFloat()
        if (diag <= 0.1f) return 24
        return ((focal * 43.27f) / diag).roundToInt().coerceIn(10, 320)
    }

    /**
     * Quickly predicts whether switching to [lens] requires reopening a physical CameraDevice
     * or rebuilding the CameraCaptureSession (physical sub-ID change or RAW attach/detach).
     * Used by ViewModel to trigger the seamless GPU Optical Bridge transition on frame 0!
     */
    fun willLensRequireSessionSwitch(lens: CameraLensOption): Boolean {
        val s = _state.value
        if (s.isFrontCamera) return true
        if (activeCameraId != lens.cameraId || cameraDevice == null) return true
        if (activePhysicalSubId != lens.physicalCameraId) return true
        val wantRaw = if (videoSessionMode) false else shouldAttachRawForLens(
            cameraId = lens.cameraId,
            physicalSubId = lens.physicalCameraId,
            zoomRatio = lens.zoomRatio,
            rawCapable = s.rawSupported
        )
        val currentlyHasRaw = rawReader != null
        return wantRaw != currentlyHasRaw || (!videoSessionMode && !wantRaw && !sessionHasJpeg)
    }

    private fun startSmoothZoomRampLocked(fromZoom: Float, toZoom: Float) {
        val gen = ++zoomRampGeneration
        val startZ = fromZoom.coerceAtLeast(0.4f)
        val endZ = toZoom.coerceAtLeast(0.4f)
        if (abs(endZ - startZ) < 0.015f) {
            liveZoomRatio = endZ
            updateRepeatingPreview()
            return
        }
        val lnStart = ln(startZ.toDouble())
        val lnEnd = ln(endZ.toDouble())
        val startMs = SystemClock.uptimeMillis()
        val durationMs = 200L

        val stepper = object : Runnable {
            override fun run() {
                if (gen != zoomRampGeneration || cameraDevice == null || captureSession == null) return
                val elapsed = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L)
                val p = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                // Crisp cubic ease-out in logarithmic focal space: instant zero-latency start + buttery settle!
                val inv = 1f - p
                val eased = 1f - inv * inv * inv
                liveZoomRatio = if (p >= 1f) {
                    endZ
                } else {
                    exp(lnStart + (lnEnd - lnStart) * eased.toDouble()).toFloat()
                }
                updateRepeatingPreview()
                if (p < 1f) {
                    bgHandler.postDelayed(this, 16L)
                }
            }
        }
        stepper.run()
    }

    fun selectLens(lens: CameraLensOption) {
        bgHandler.post {
            val prevZoom = liveZoomRatio
            zoomRampGeneration++
            if (_state.value.isFrontCamera) {
                _state.value = _state.value.copy(isFrontCamera = false)
            }
            val needReopen = activeCameraId != lens.cameraId || cameraDevice == null
            val physChanged = activePhysicalSubId != lens.physicalCameraId
            activePhysicalSubId = lens.physicalCameraId
            activePhysicalSubChars = lens.physicalCameraId?.let { pid ->
                runCatching { cameraManager.getCameraCharacteristics(pid) }.getOrNull()
            }
            aeAfLocked = false
            lockedMeterRegion = null
            emaClipped = 0f
            emaBright = 0f
            _state.value = _state.value.copy(
                activeLensId = lens.id,
                activeFocalEqMm = lens.focalEqMm,
                zoomRatio = lens.zoomRatio,
                aeAfLocked = false,
                autoHighlightBiasEv = 0f
            )
            AppLogger.i(
                TAG,
                "selectLens: ${lens.label} cam=${lens.cameraId} phys=${lens.physicalCameraId ?: "-"} zoom=${"%.2f".format(lens.zoomRatio)} reopen=$needReopen"
            )
            if (needReopen) {
                liveZoomRatio = lens.zoomRatio
                closeCameraInternal()
                openSpecificCameraInternal(lens.cameraId)
            } else {
                val cam = cameraDevice
                val chars = characteristics
                val effectiveRawCap = computeEffectiveRawSupported(chars, activePhysicalSubChars)
                _state.value = _state.value.copy(rawSupported = effectiveRawCap)
                val wantRaw = if (videoSessionMode) false else shouldAttachRawForCurrentLens(effectiveRawCap)
                val currentlyHasRaw = rawReader != null
                if (cam != null && chars != null && (physChanged || wantRaw != currentlyHasRaw || (!videoSessionMode && !wantRaw && !sessionHasJpeg))) {
                    liveZoomRatio = lens.zoomRatio
                    createSession(
                        camera = cam,
                        chars = chars,
                        allowRaw = wantRaw,
                        includeJpeg = !videoSessionMode,
                        physicalSubId = activePhysicalSubId
                    )
                } else {
                    startSmoothZoomRampLocked(prevZoom, lens.zoomRatio)
                }
            }
        }
    }

    fun attachSurfaceTexture(st: SurfaceTexture) {
        previewSurfaceTexture = st
        bgHandler.post {
            closeCameraInternal()
            openCurrentCameraInternal()
        }
    }

    fun start() {
        bgHandler.post {
            if (!uiPausedForHighRefresh && previewSurfaceTexture != null && cameraDevice == null && !isOpening) {
                openCurrentCameraInternal()
            }
        }
    }

    fun stop() {
        bgHandler.post {
            closeCameraInternal()
        }
    }

    fun release() {
        bgHandler.post {
            closeCameraInternal()
            bgThread.quitSafely()
        }
    }

    fun switchCamera() {
        bgHandler.post {
            zoomRampGeneration++
            liveZoomRatio = 1f
            val nextFront = !_state.value.isFrontCamera
            activePhysicalSubId = null
            activePhysicalSubChars = null
            aeAfLocked = false
            lockedMeterRegion = null
            _state.value = _state.value.copy(
                isFrontCamera = nextFront,
                zoomRatio = 1f,
                activeLensId = if (nextFront) "front" else "main",
                activeFocalEqMm = primaryBaseMm,
                aeAfLocked = false,
                flashMode = if (nextFront) FlashMode.OFF else _state.value.flashMode
            )
            closeCameraInternal()
            openCurrentCameraInternal()
        }
    }

    fun setEvCompensation(evStops: Float) {
        val clamped = evStops.coerceIn(-2.5f, 2.5f)
        _state.value = _state.value.copy(
            evCompensationStops = clamped,
            autoHighlightBiasEv = if (abs(clamped) > 0.05f) 0f else _state.value.autoHighlightBiasEv,
            manualExposure = false
        )
        bgHandler.post { updateRepeatingPreview() }
    }

    fun setManualExposure(enabled: Boolean, iso: Int = _state.value.manualIso, shutterNs: Long = _state.value.manualShutterNs) {
        val s = _state.value
        _state.value = s.copy(
            manualExposure = enabled,
            manualIso = iso.coerceIn(s.isoRange.first, s.isoRange.last),
            manualShutterNs = shutterNs.coerceIn(s.shutterRangeNs.first, s.shutterRangeNs.last)
        )
        bgHandler.post { updateRepeatingPreview() }
    }

    fun setZoom(zoom: Float) {
        val s = _state.value
        val clamped = zoom.coerceIn(s.minZoom, s.maxZoom.coerceAtMost(10f))
        zoomRampGeneration++
        liveZoomRatio = clamped
        _state.value = s.copy(zoomRatio = clamped)
        bgHandler.post {
            val cam = cameraDevice
            val chars = characteristics
            val wantRaw = if (videoSessionMode) false else shouldAttachRawForCurrentLens(s.rawSupported)
            if (cam != null && chars != null && wantRaw != (rawReader != null)) {
                createSession(cam, chars, allowRaw = wantRaw, includeJpeg = !videoSessionMode, physicalSubId = activePhysicalSubId)
            } else {
                updateRepeatingPreview()
            }
        }
    }

    fun cycleFlash(): FlashMode {
        val next = if (!flashAvailable || _state.value.isFrontCamera) {
            FlashMode.OFF
        } else {
            when (_state.value.flashMode) {
                FlashMode.OFF -> FlashMode.AUTO
                FlashMode.AUTO -> FlashMode.ON
                FlashMode.ON -> FlashMode.TORCH
                FlashMode.TORCH -> FlashMode.OFF
            }
        }
        _state.value = _state.value.copy(flashMode = next)
        AppLogger.i(TAG, "cycleFlash -> $next (flashAvailable=$flashAvailable)")
        bgHandler.post { updateRepeatingPreview() }
        return next
    }

    fun setTargetVideoFps(fps: Int) {
        setVideoModeConfig(
            isVideoMode = fps > 0,
            targetFps = if (fps > 0) fps else 0,
            prefer4k = videoPrefer4kPreview
        )
    }

    /**
     * Switches between Photo/Live-Photo Session (Preview + 16MP JPEG + 12-bit RAW) and
     * Dedicated High-FPS Video Session (Preview-Only + TEMPLATE_RECORD + 60fps sensor readout).
     *
     * Detaching RAW_SENSOR & 16MP JPEG in Video Mode is CRITICAL: Qualcomm/MediaTek/ColorOS HALs
     * hard-cap the sensor readout to 30fps whenever a RAW or high-res JPEG stream is attached!
     */
    fun setVideoModeConfig(isVideoMode: Boolean, targetFps: Int, prefer4k: Boolean) {
        val clampedFps = if (!isVideoMode || targetFps <= 0) 0 else targetFps.coerceIn(24, 60)
        val effPrefer4k = isVideoMode && prefer4k
        val prevVideo = videoSessionMode
        val prevFps = targetVideoFps
        val prev4k = videoPrefer4kPreview
        if (prevVideo == isVideoMode && prevFps == clampedFps && prev4k == effPrefer4k) return

        val needSessionRebuild = (prevVideo != isVideoMode) ||
            (isVideoMode && ((prevFps >= 50) != (clampedFps >= 50) || prev4k != effPrefer4k))

        videoSessionMode = isVideoMode
        targetVideoFps = clampedFps
        videoPrefer4kPreview = effPrefer4k
        AppLogger.i(TAG, "setVideoModeConfig: video=$isVideoMode fps=$clampedFps 4k=$effPrefer4k rebuild=$needSessionRebuild")

        bgHandler.post {
            if (uiPausedForHighRefresh) return@post
            val cam = cameraDevice ?: return@post
            val chars = characteristics ?: return@post
            if (needSessionRebuild) {
                createSession(
                    camera = cam,
                    chars = chars,
                    allowRaw = if (videoSessionMode) false else shouldAttachRawForCurrentLens(_state.value.rawSupported),
                    includeJpeg = !videoSessionMode,
                    physicalSubId = activePhysicalSubId
                )
            } else {
                updateRepeatingPreview()
            }
        }
    }

    private fun computeMeteringRegion(chars: CameraCharacteristics, normX: Float, normY: Float): MeteringRectangle? {
        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
        val nx = normX.coerceIn(0.05f, 0.95f)
        val ny = normY.coerceIn(0.05f, 0.95f)
        val (sensorX, sensorY) = when (displayRotationSurface) {
            Surface.ROTATION_90 -> Pair((nx * activeArray.width()).roundToInt(), (ny * activeArray.height()).roundToInt())
            Surface.ROTATION_270 -> Pair(((1f - nx) * activeArray.width()).roundToInt(), ((1f - ny) * activeArray.height()).roundToInt())
            else -> Pair((ny * activeArray.width()).roundToInt(), ((1f - nx) * activeArray.height()).roundToInt())
        }
        val halfW = (activeArray.width() * 0.08f).roundToInt()
        val halfH = (activeArray.height() * 0.08f).roundToInt()
        val rect = Rect(
            (sensorX - halfW).coerceIn(0, activeArray.width() - 1),
            (sensorY - halfH).coerceIn(0, activeArray.height() - 1),
            (sensorX + halfW).coerceIn(1, activeArray.width()),
            (sensorY + halfH).coerceIn(1, activeArray.height())
        )
        return MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1)
    }

    fun triggerTapFocus(normX: Float, normY: Float) {
        bgHandler.post {
            val chars = activePhysicalSubChars ?: characteristics ?: return@post
            val session = captureSession ?: return@post
            val device = cameraDevice ?: return@post
            val surface = previewSurface ?: return@post
            val region = computeMeteringRegion(chars, normX, normY) ?: return@post

            if (aeAfLocked) {
                aeAfLocked = false
                lockedMeterRegion = null
                _state.value = _state.value.copy(aeAfLocked = false)
            }

            runCatching {
                val builder = createPreviewBuilder(device, surface) ?: return@runCatching
                val maxAf = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
                val maxAe = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0
                if (maxAf > 0) {
                    builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(region))
                    builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                }
                if (maxAe > 0) {
                    builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(region))
                }
                session.capture(builder.build(), null, bgHandler)
                updateRepeatingPreview()
            }
        }
    }

    /**
     * Long-press AE/AF Lock: locks focus distance, auto-exposure, and white balance on the chosen
     * metering region so street & backlit recomposition never shifts brightness or focus!
     */
    fun lockAeAf(normX: Float, normY: Float) {
        bgHandler.post {
            val chars = activePhysicalSubChars ?: characteristics ?: return@post
            val session = captureSession ?: return@post
            val device = cameraDevice ?: return@post
            val surface = previewSurface ?: return@post
            val region = computeMeteringRegion(chars, normX, normY) ?: return@post

            aeAfLocked = true
            lockedMeterRegion = region
            _state.value = _state.value.copy(aeAfLocked = true, autoHighlightBiasEv = 0f)

            runCatching {
                val builder = createPreviewBuilder(device, surface) ?: return@runCatching
                val maxAf = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
                val maxAe = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0
                if (maxAf > 0) {
                    builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(region))
                    builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                }
                if (maxAe > 0) {
                    builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(region))
                }
                builder.set(CaptureRequest.CONTROL_AE_LOCK, true)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, true)
                session.capture(builder.build(), null, bgHandler)
                updateRepeatingPreview()
            }
            AppLogger.i(TAG, "AE/AF locked at (%.2f, %.2f)".format(normX, normY))
        }
    }

    fun unlockAeAf() {
        bgHandler.post {
            if (!aeAfLocked && !_state.value.aeAfLocked) return@post
            aeAfLocked = false
            lockedMeterRegion = null
            _state.value = _state.value.copy(aeAfLocked = false)
            val session = captureSession
            val device = cameraDevice
            val surface = previewSurface
            if (session != null && device != null && surface != null) {
                runCatching {
                    val cancelBuilder = createPreviewBuilder(device, surface)
                    if (cancelBuilder != null) {
                        cancelBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_CANCEL)
                        cancelBuilder.set(CaptureRequest.CONTROL_AE_LOCK, false)
                        cancelBuilder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
                        session.capture(cancelBuilder.build(), null, bgHandler)
                    }
                }
                updateRepeatingPreview()
            }
            AppLogger.i(TAG, "AE/AF unlocked")
        }
    }

    fun capturePhoto(
        destDir: File,
        preferRaw: Boolean,
        onComplete: (CapturedPhoto?) -> Unit
    ) {
        bgHandler.post {
            val device = cameraDevice
            val session = captureSession
            if (device == null || session == null) {
                onComplete(null)
                return@post
            }
            zoomRampGeneration++
            liveZoomRatio = _state.value.zoomRatio

            synchronized(captureLock) {
                if (_state.value.isCapturing) {
                    onComplete(null)
                    return@post
                }
                _state.value = _state.value.copy(isCapturing = true)
                pendingCaptureDestDir = destDir.apply { mkdirs() }
                pendingCapturePreferRaw = preferRaw
                pendingCaptureCallback = onComplete
                pendingRawImage?.close()
                pendingRawImage = null
                pendingCaptureResult = null
            }

            bgHandler.removeCallbacks(captureWatchdog)
            bgHandler.postDelayed(captureWatchdog, 7500L)

            val s = _state.value
            val wantAeFlash = flashAvailable && !s.isFrontCamera && !s.manualExposure &&
                (s.flashMode == FlashMode.ON || s.flashMode == FlashMode.AUTO)

            when {
                s.flashMode == FlashMode.TORCH && flashAvailable && !s.isFrontCamera -> {
                    executeStillCaptureInternal(FlashCaptureStrategy.TORCH_CONTINUOUS, ranPrecapture = false)
                }
                wantAeFlash && previewSurface != null -> {
                    val aeFlashSupported = if (s.flashMode == FlashMode.ON) aeAlwaysFlashSupported else aeAutoFlashSupported
                    if (aeFlashSupported) {
                        runFlashPrecapturePhase(device, session, previewSurface!!, s.flashMode)
                    } else if (s.flashMode == FlashMode.ON) {
                        // Secondary camera without AE_MODE_ON_ALWAYS_FLASH -> use Torch-Metered AE flash!
                        runTorchMeteredFlashPhase()
                    } else {
                        executeStillCaptureInternal(FlashCaptureStrategy.NONE, ranPrecapture = false)
                    }
                }
                else -> {
                    executeStillCaptureInternal(FlashCaptureStrategy.NONE, ranPrecapture = false)
                }
            }
        }
    }

    /**
     * Tier 1 (AOSP / CameraX Standard Camera2 AE-Metered Flash):
     * Sends CONTROL_AE_PRECAPTURE_TRIGGER_START with CONTROL_AE_MODE_ON_ALWAYS_FLASH (or ON_AUTO_FLASH)
     * and FLASH_MODE_OFF so the HAL fires a metering pre-flash on the active lens, calculates exact
     * flash ISO/shutter/LED power, and then fires the synchronized metered main flash in Phase 2
     * while KEEPING the same CONTROL_AE_MODE (NEVER overriding with un-metered FLASH_MODE_SINGLE!).
     */
    private fun runFlashPrecapturePhase(
        device: CameraDevice,
        session: CameraCaptureSession,
        surface: Surface,
        mode: FlashMode
    ) {
        try {
            val builder = createPreviewBuilder(device, surface)
            if (builder == null) {
                if (mode == FlashMode.ON) runTorchMeteredFlashPhase()
                else executeStillCaptureInternal(FlashCaptureStrategy.NONE, ranPrecapture = false)
                return
            }
            val aeMode = if (mode == FlashMode.ON) {
                CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
            } else {
                CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
            }
            runCatching { builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode) }
            runCatching { builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF) }
            runCatching { builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START) }

            awaitingPrecapture = true
            precaptureStartedSeen = false
            precaptureStartMs = SystemClock.uptimeMillis()
            bgHandler.removeCallbacks(precaptureFallback)
            bgHandler.postDelayed(precaptureFallback, 1500L)

            AppLogger.i(TAG, "Starting AE precapture for flash mode=$mode (cam=$activeCameraId phys=${activePhysicalSubId ?: "-"})")
            session.capture(builder.build(), null, bgHandler)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Flash precapture failed, using torch-metered fallback", t)
            awaitingPrecapture = false
            if (mode == FlashMode.ON) runTorchMeteredFlashPhase()
            else executeStillCaptureInternal(FlashCaptureStrategy.NONE, ranPrecapture = false)
        }
    }

    /**
     * Tier 2 Universal Metered Flash Fallback:
     * Used ONLY if a secondary lens / OEM HAL ignores CONTROL_AE_PRECAPTURE_TRIGGER_START or does not
     * advertise CONTROL_AE_MODE_ON_ALWAYS_FLASH. Briefly illuminates the subject with FLASH_MODE_TORCH
     * so standard AE meters the real LED-lit scene cleanly (ZERO blind +4 EV overexposure!), captures
     * the balanced frame, and immediately shuts the LED off on completion.
     */
    private fun runTorchMeteredFlashPhase() {
        bgHandler.removeCallbacks(precaptureFallback)
        awaitingPrecapture = false
        if (!flashAvailable || previewSurface == null) {
            executeStillCaptureInternal(FlashCaptureStrategy.NONE, ranPrecapture = false)
            return
        }
        AppLogger.i(TAG, "Starting Torch-Metered AE flash phase (cam=$activeCameraId phys=${activePhysicalSubId ?: "-"})")
        awaitingTorchMeter = true
        torchMeterStartMs = SystemClock.uptimeMillis()
        torchMeterSearchingSeen = false
        updateRepeatingPreview(forceTempTorch = true)
        bgHandler.removeCallbacks(torchMeterFallback)
        bgHandler.postDelayed(torchMeterFallback, 650L)
    }

    private fun executeStillCaptureInternal(
        flashStrategy: FlashCaptureStrategy,
        ranPrecapture: Boolean
    ) {
        bgHandler.removeCallbacks(precaptureFallback)
        bgHandler.removeCallbacks(torchMeterFallback)
        awaitingPrecapture = false
        awaitingTorchMeter = false

        val device = cameraDevice
        val session = captureSession
        if (device == null || session == null) {
            finishCapture(null)
            return
        }

        val s = _state.value
        val z = s.zoomRatio
        val rawEligible = (pendingCapturePreferRaw && rawReader != null &&
            shouldAttachRawForLens(activeCameraId, activePhysicalSubId, z, s.rawSupported))
        // Intelligent Low-Light High-ISO MFNR Guard:
        // - Good light (ISO < 450): 100% untouched v1.0.0 12-bit RAW DNG pipeline!
        // - Dim indoor / night light (ISO >= 450, or ISO >= 320 with slow shutter >= 1/30s) in Auto exposure:
        //   Single-frame smartphone RAW has ZERO hardware multi-frame noise reduction (MFNR), causing severe
        //   Bayer RGB blotches. Seamlessly route to the session's HIGH_QUALITY MFNR JPEG (0ms switch) so
        //   indoor & night film shots match flagship Leica/Ricoh/Sony optical purity!
        val lowLightMfnrPreferred = rawEligible && jpegReader != null && !s.manualExposure &&
            (lastRawIso >= 450 || (lastRawIso >= 320 && lastRawShutterNs >= 33_000_000L))
        val useRaw = (rawEligible && !lowLightMfnrPreferred) ||
            (jpegReader == null && rawReader != null)
        if (lowLightMfnrPreferred) {
            AppLogger.i(
                TAG,
                "Low-light high-ISO MFNR guard: iso=$lastRawIso shutterMs=${lastRawShutterNs / 1_000_000L} -> HIGH_QUALITY MFNR JPEG"
            )
        }

        val willFireFlash = flashStrategy == FlashCaptureStrategy.AE_ALWAYS_FLASH ||
            flashStrategy == FlashCaptureStrategy.AE_AUTO_FLASH_FIRE ||
            flashStrategy == FlashCaptureStrategy.TORCH_METERED ||
            flashStrategy == FlashCaptureStrategy.TORCH_CONTINUOUS
        val usedTempTorch = flashStrategy == FlashCaptureStrategy.TORCH_METERED

        val activeAutoBias = if (abs(s.evCompensationStops) < 0.05f && autoExposureGuardEnabled && !willFireFlash && s.flashMode == FlashMode.OFF && !aeAfLocked) {
            s.autoHighlightBiasEv
        } else 0f
        val stillBiasSteps = when {
            activeAutoBias <= -1.25f -> -2
            activeAutoBias <= -0.45f -> -1
            else -> 0
        }
        val appliedAutoBiasEv = (stillBiasSteps * s.evStep.coerceAtLeast(0.05f)).coerceIn(-0.67f, 0f)

        synchronized(captureLock) {
            pendingCaptureWantRaw = useRaw
            pendingCaptureZoomCrop = if (useRaw) z.coerceIn(1.0f, 1.56f) else 1.0f
            pendingCaptureUserEv = s.evCompensationStops
            pendingCaptureAutoBiasEv = appliedAutoBiasEv
            pendingCaptureFlashFired = willFireFlash
        }

        AppLogger.i(
            TAG,
            "captureStill: cam=$activeCameraId phys=${activePhysicalSubId ?: "-"} lens=${s.activeLensId} " +
                "zoom=${"%.2f".format(z)} useRaw=$useRaw flash=${s.flashMode}/strategy=$flashStrategy " +
                "userEv=${"%.2f".format(s.evCompensationStops)} silentAutoBias=${"%.2f".format(activeAutoBias)} " +
                "liveIso=$lastRawIso liveShutterNs=$lastRawShutterNs"
        )

        try {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            if (useRaw && rawReader != null) {
                builder.addTarget(rawReader!!.surface)
            } else if (jpegReader != null) {
                builder.addTarget(jpegReader!!.surface)
            } else {
                if (ranPrecapture || usedTempTorch) restorePreviewAfterFlash(ranPrecapture)
                finishCapture(null)
                return
            }

            applyCommonControls(
                builder = builder,
                isRawStill = useRaw,
                isJpegStill = !useRaw,
                flashStrategy = flashStrategy,
                silentHighlightBiasEv = activeAutoBias
            )

            if (!useRaw) {
                runCatching { builder.set(CaptureRequest.JPEG_QUALITY, 98.toByte()) }
                runCatching { builder.set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation()) }
            }

            session.capture(
                builder.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        val fState = result.get(CaptureResult.FLASH_STATE)
                        val aeModeRes = result.get(CaptureResult.CONTROL_AE_MODE)
                        val aeStateRes = result.get(CaptureResult.CONTROL_AE_STATE)
                        val isoRes = result.get(CaptureResult.SENSOR_SENSITIVITY)
                        val expRes = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                        val focalRes = result.get(CaptureResult.LENS_FOCAL_LENGTH)
                        val activePhysRes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            runCatching { result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID) }.getOrNull()
                        } else null
                        AppLogger.i(
                            TAG,
                            "Still completed: cam=$activeCameraId activePhys=${activePhysRes ?: "-"} " +
                                "focal=${focalRes?.let { "%.2fmm".format(it) } ?: "-"} " +
                                "strategy=$flashStrategy flashState=$fState aeMode=$aeModeRes " +
                                "aeState=$aeStateRes iso=$isoRes expNs=$expRes"
                        )
                        synchronized(captureLock) {
                            if (fState == CaptureResult.FLASH_STATE_FIRED) {
                                pendingCaptureFlashFired = true
                            }
                            pendingCaptureResult = result
                            if (pendingCaptureWantRaw) {
                                tryFinalizeRawDngLocked()
                            }
                        }
                        if (ranPrecapture || usedTempTorch) {
                            bgHandler.post { restorePreviewAfterFlash(ranPrecapture) }
                        }
                    }

                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: android.hardware.camera2.CaptureFailure
                    ) {
                        AppLogger.e(TAG, "Still capture failed reason=${failure.reason}")
                        if (ranPrecapture || usedTempTorch) {
                            bgHandler.post { restorePreviewAfterFlash(ranPrecapture) }
                        }
                        finishCapture(null)
                    }
                },
                bgHandler
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "executeStillCaptureInternal threw", t)
            if (ranPrecapture || usedTempTorch) {
                restorePreviewAfterFlash(ranPrecapture)
            }
            finishCapture(null)
        }
    }

    private fun restorePreviewAfterFlash(cancelPrecapture: Boolean) {
        val device = cameraDevice
        val session = captureSession
        val surface = previewSurface
        if (cancelPrecapture && device != null && session != null && surface != null) {
            runCatching {
                val cancelBuilder = createPreviewBuilder(device, surface)
                if (cancelBuilder != null) {
                    cancelBuilder.set(
                        CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER,
                        CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_CANCEL
                    )
                    session.capture(cancelBuilder.build(), null, bgHandler)
                }
            }
        }
        updateRepeatingPreview(forceTempTorch = false)
    }

    private fun openCurrentCameraInternal() {
        val s = _state.value
        val selectedLens = s.availableLenses.firstOrNull { it.id == s.activeLensId }
        val targetId = if (s.isFrontCamera) {
            activePhysicalSubId = null
            activePhysicalSubChars = null
            cameraManager.cameraIdList.firstOrNull { id ->
                runCatching {
                    cameraManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
                }.getOrDefault(false)
            }
        } else {
            activePhysicalSubId = selectedLens?.physicalCameraId
            activePhysicalSubChars = selectedLens?.physicalCameraId?.let { pid ->
                runCatching { cameraManager.getCameraCharacteristics(pid) }.getOrNull()
            }
            selectedLens?.cameraId
                ?: cameraManager.cameraIdList.firstOrNull { cid ->
                    runCatching {
                        cameraManager.getCameraCharacteristics(cid)
                            .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                    }.getOrDefault(false)
                }
        } ?: cameraManager.cameraIdList.firstOrNull() ?: return
        openSpecificCameraInternal(targetId)
    }

    private fun computeEffectiveRawSupported(
        logicalChars: CameraCharacteristics?,
        subChars: CameraCharacteristics?
    ): Boolean {
        val c = subChars ?: logicalChars ?: return false
        val isFront = c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        if (isFront) return false
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val rawCap = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSizes = if (rawCap) map?.getOutputSizes(ImageFormat.RAW_SENSOR) else null
        return rawCap && !rawSizes.isNullOrEmpty()
    }

    @SuppressLint("MissingPermission")
    private fun openSpecificCameraInternal(selectedId: String) {
        if (uiPausedForHighRefresh) return
        if (isOpening) {
            pendingReopenCameraId = selectedId
            return
        }
        pendingReopenCameraId = null
        val reqGen = ++openRequestGeneration
        try {
            isOpening = true
            activeCameraId = selectedId
            val chars = cameraManager.getCameraCharacteristics(selectedId)
            characteristics = chars
            sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val isFront = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            flashAvailable = (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) && !isFront

            val aeModes = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES) ?: IntArray(0)
            aeOffSupported = aeModes.contains(CaptureRequest.CONTROL_AE_MODE_OFF)
            aeAlwaysFlashSupported = aeModes.contains(CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
            aeAutoFlashSupported = aeModes.contains(CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH)
            val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
            oisSupported = oisModes.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
            AppLogger.i(
                TAG,
                "openCam=$selectedId flash=$flashAvailable aeAlwaysFlash=$aeAlwaysFlashSupported " +
                    "aeAutoFlash=$aeAutoFlashSupported ois=$oisSupported"
            )

            val rawAvailable = computeEffectiveRawSupported(chars, activePhysicalSubChars)

            val evRangeObj: Range<Int>? = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            val evStepRat = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
            val evStep = evStepRat?.toFloat() ?: (1f / 3f)
            val isoRangeObj: Range<Int>? = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val expRangeObj: Range<Long>? = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            } else null
            val minZ = zoomRange?.lower ?: 1.0f
            val maxZ = zoomRange?.upper ?: (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f)

            _state.value = _state.value.copy(
                rawSupported = rawAvailable,
                flashSupported = flashAvailable,
                evRange = (evRangeObj?.lower ?: -12)..(evRangeObj?.upper ?: 12),
                evStep = evStep,
                isoRange = (isoRangeObj?.lower ?: 50)..(isoRangeObj?.upper ?: 3200),
                shutterRangeNs = (expRangeObj?.lower ?: 100_000L)..(expRangeObj?.upper?.coerceAtMost(500_000_000L) ?: 250_000_000L),
                minZoom = minZ,
                maxZoom = maxZ.coerceAtLeast(1f)
            )

            cameraManager.openCamera(selectedId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (reqGen != openRequestGeneration || uiPausedForHighRefresh) {
                        isOpening = false
                        runCatching { camera.close() }
                        return
                    }
                    isOpening = false
                    val queued = pendingReopenCameraId
                    if (queued != null && queued != selectedId) {
                        pendingReopenCameraId = null
                        runCatching { camera.close() }
                        openSpecificCameraInternal(queued)
                        return
                    }
                    pendingReopenCameraId = null
                    cameraDevice = camera
                    createSession(
                        camera = camera,
                        chars = chars,
                        allowRaw = if (videoSessionMode) false else shouldAttachRawForCurrentLens(rawAvailable),
                        includeJpeg = !videoSessionMode,
                        physicalSubId = activePhysicalSubId
                    )
                }

                override fun onDisconnected(camera: CameraDevice) {
                    if (reqGen == openRequestGeneration) isOpening = false
                    AppLogger.w(TAG, "CameraDevice disconnected cam=$selectedId")
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    if (reqGen != openRequestGeneration) {
                        runCatching { camera.close() }
                        return
                    }
                    isOpening = false
                    AppLogger.e(TAG, "CameraDevice error=$error cam=$selectedId")
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    handleAuxiliaryCameraFailureLocked(
                        failedCamId = selectedId,
                        failedPhysSubId = activePhysicalSubId,
                        reason = "onError($error)"
                    )
                }
            }, bgHandler)
        } catch (t: Throwable) {
            isOpening = false
            AppLogger.e(TAG, "openSpecificCameraInternal failed for $selectedId", t)
            handleAuxiliaryCameraFailureLocked(
                failedCamId = selectedId,
                failedPhysSubId = activePhysicalSubId,
                reason = "openException(${t.javaClass.simpleName})"
            )
        }
    }

    /**
     * Universal zero-regression self-healing fallback:
     * If a probed hidden auxiliary telephoto camera ID or physical sub-camera binding is rejected
     * by an OEM HAL/SELinux policy, blacklist that ID for this session, rebuild lens options using
     * the next best physical/logical candidate, sync BOTH zoomRatio & liveZoomRatio, and seamlessly
     * reopen the working camera without ever leaving the user on a black screen!
     */
    private fun handleAuxiliaryCameraFailureLocked(
        failedCamId: String,
        failedPhysSubId: String?,
        reason: String
    ): Boolean {
        if (_state.value.isFrontCamera) return false
        val currentLens = _state.value.availableLenses.firstOrNull { it.id == _state.value.activeLensId }
        val targetMm = currentLens?.focalEqMm ?: primaryBaseMm

        val added = when {
            failedPhysSubId != null -> failedPhysicalSubIds.add(failedPhysSubId)
            failedCamId != primaryBackId -> failedCameraIds.add(failedCamId)
            else -> false
        }
        if (!added) return false

        AppLogger.w(
            TAG,
            "Auxiliary lens cam=$failedCamId phys=${failedPhysSubId ?: "-"} rejected ($reason); " +
                "blacklisting and falling back cleanly for ${targetMm}mm"
        )
        closeCameraInternal()
        val rebuilt = rebuildLensOptionsLocked(preserveActiveId = true)
        val fallbackLens = rebuilt.firstOrNull { it.id == _state.value.activeLensId }
            ?: rebuilt.minByOrNull { abs(it.focalEqMm - targetMm) }
            ?: rebuilt.firstOrNull { it.id == "main" }
            ?: return false

        activePhysicalSubId = fallbackLens.physicalCameraId
        activePhysicalSubChars = fallbackLens.physicalCameraId?.let { pid ->
            runCatching { cameraManager.getCameraCharacteristics(pid) }.getOrNull()
        }
        liveZoomRatio = fallbackLens.zoomRatio
        _state.value = _state.value.copy(
            activeLensId = fallbackLens.id,
            zoomRatio = fallbackLens.zoomRatio
        )
        openSpecificCameraInternal(fallbackLens.cameraId)
        return true
    }

    @Suppress("DEPRECATION")
    private fun createSession(
        camera: CameraDevice,
        chars: CameraCharacteristics,
        allowRaw: Boolean,
        includeJpeg: Boolean = true,
        physicalSubId: String? = null
    ) {
        val st = previewSurfaceTexture ?: return
        val streamChars = if (physicalSubId != null) (activePhysicalSubChars ?: chars) else chars
        val map = streamChars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return

        try { captureSession?.close() } catch (_: Throwable) {}
        captureSession = null

        val isVideoOnly = videoSessionMode
        val effectiveAllowRaw = allowRaw && !isVideoOnly
        val effectiveIncludeJpeg = (includeJpeg || !effectiveAllowRaw) && !isVideoOnly

        val previewSize = if (isVideoOnly) {
            chooseBestVideoPreviewSize(map, targetVideoFps, videoPrefer4kPreview)
        } else {
            chooseBestSize(map.getOutputSizes(SurfaceTexture::class.java), 1920, 1440)
        }
        val minDurNs = runCatching {
            map.getOutputMinFrameDuration(SurfaceTexture::class.java, previewSize)
        }.getOrDefault(0L)
        val estMaxFps = if (minDurNs > 0L) (1_000_000_000.0 / minDurNs.toDouble()).roundToInt() else 0
        AppLogger.i(
            TAG,
            "PreviewSize=${previewSize.width}x${previewSize.height} videoOnly=$isVideoOnly targetFps=$targetVideoFps maxHwFps=$estMaxFps"
        )
        st.setDefaultBufferSize(previewSize.width, previewSize.height)
        onPreviewSizeSelected(previewSize.width, previewSize.height)

        previewSurface?.release()
        previewSurface = Surface(st)

        jpegReader?.close()
        jpegReader = null
        rawReader?.close()
        rawReader = null

        val surfaces = mutableListOf(previewSurface!!)
        if (effectiveIncludeJpeg) {
            // Up to 4656x3500 (~16MP 4:3) so 4096x3072 / 4080x3072 Sony 50MP-binned sensors are NEVER filtered out!
            val jpegSize = chooseBestSize(map.getOutputSizes(ImageFormat.JPEG), 4656, 3500)
            AppLogger.i(TAG, "Selected JPEG size: ${jpegSize.width}x${jpegSize.height} (cam=$activeCameraId phys=${physicalSubId ?: "-"})")
            jpegReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    val expectJpeg = synchronized(captureLock) {
                        pendingCaptureCallback != null && !pendingCaptureWantRaw
                    }
                    if (!expectJpeg) {
                        img.close()
                        return@setOnImageAvailableListener
                    }
                    try {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        val dir = pendingCaptureDestDir ?: context.cacheDir
                        val outFile = File(dir, "CAP_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(outFile).use { it.write(bytes) }
                        val exif = buildExifSummary(pendingCaptureResult, savedJpegFile = outFile)
                        finishCapture(
                            CapturedPhoto(
                                file = outFile,
                                isRaw = false,
                                exifSummary = exif,
                                digitalZoomCrop = 1.0f,
                                userEvStops = pendingCaptureUserEv,
                                autoBiasEv = pendingCaptureAutoBiasEv,
                                wasFlashFired = pendingCaptureFlashFired
                            )
                        )
                    } catch (t: Throwable) {
                        AppLogger.e(TAG, "JPEG save failed", t)
                        finishCapture(null)
                    } finally {
                        img.close()
                    }
                }, bgHandler)
            }
            surfaces.add(jpegReader!!.surface)
        }
        sessionHasJpeg = jpegReader != null

        if (effectiveAllowRaw) {
            val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR)
            if (!rawSizes.isNullOrEmpty()) {
                val rawSize = rawSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }!!
                rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        synchronized(captureLock) {
                            if (pendingCaptureCallback == null || !pendingCaptureWantRaw) {
                                img.close()
                                return@setOnImageAvailableListener
                            }
                            pendingRawImage?.close()
                            pendingRawImage = img
                            tryFinalizeRawDngLocked()
                        }
                    }, bgHandler)
                }
                surfaces.add(rawReader!!.surface)
            }
        }

        val sessionCallback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice !== camera) {
                    try { session.close() } catch (_: Throwable) {}
                    return
                }
                AppLogger.i(
                    TAG,
                    "Session configured: cam=$activeCameraId phys=${physicalSubId ?: "-"} " +
                        "allowRaw=$allowRaw hasRaw=${rawReader != null} hasJpeg=$sessionHasJpeg"
                )
                captureSession = session
                updateRepeatingPreview()
                onLensHandoffReady?.invoke()
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                AppLogger.w(
                    TAG,
                    "Session configure failed (cam=$activeCameraId phys=${physicalSubId ?: "-"} allowRaw=$allowRaw includeJpeg=$includeJpeg)"
                )
                if (cameraDevice !== camera) return
                when {
                    // If a 4K high-fps preview stream was rejected by a front/aux HAL, gracefully drop to 1080p60 video!
                    videoSessionMode && videoPrefer4kPreview -> {
                        AppLogger.w(TAG, "4K video preview session rejected; falling back cleanly to 1080p video session")
                        videoPrefer4kPreview = false
                        createSession(camera, chars, allowRaw = false, includeJpeg = false, physicalSubId = physicalSubId)
                    }
                    // If OEM rejected explicit physical sub-camera binding, blacklist & fall back cleanly to logical zoom on primaryId
                    physicalSubId != null -> {
                        failedPhysicalSubIds.add(physicalSubId)
                        activePhysicalSubId = null
                        activePhysicalSubChars = null
                        val currentLens = _state.value.availableLenses.firstOrNull { it.id == _state.value.activeLensId }
                        val mainLens = _state.value.availableLenses.firstOrNull { it.id == "main" }
                        if (currentLens != null && mainLens != null && mainLens.focalEqMm > 0) {
                            val fallbackLogicalZ = (currentLens.focalEqMm.toFloat() / mainLens.focalEqMm.toFloat())
                                .coerceIn(_state.value.minZoom, _state.value.maxZoom)
                            liveZoomRatio = fallbackLogicalZ
                            _state.value = _state.value.copy(zoomRatio = fallbackLogicalZ)
                        }
                        rebuildLensOptionsLocked(preserveActiveId = true)
                        createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                    }
                    // Tier 2: Keep 12-bit RAW alive via Android Camera2 CDD-guaranteed 2-surface [Preview + RAW]
                    allowRaw && includeJpeg -> createSession(camera, chars, allowRaw = true, includeJpeg = false, physicalSubId = null)
                    // Tier 3: Fall back to JPEG-only
                    allowRaw && !includeJpeg -> createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                    // Tier 4: Standalone auxiliary/hidden camera rejected even plain JPEG session -> self-heal to next lens!
                    activeCameraId != primaryBackId && !_state.value.isFrontCamera -> {
                        handleAuxiliaryCameraFailureLocked(
                            failedCamId = activeCameraId,
                            failedPhysSubId = null,
                            reason = "sessionConfigureFailed"
                        )
                    }
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val availUseCases = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching {
                        streamChars.get(CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES)
                            ?: chars.get(CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES)
                    }.getOrNull()
                } else null
                val supportsVideoRecordUseCase = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    availUseCases?.contains(CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_VIDEO_RECORD.toLong()) == true

                val configs = surfaces.map { srf ->
                    OutputConfiguration(srf).apply {
                        if (physicalSubId != null) {
                            setPhysicalCameraId(physicalSubId)
                        }
                        if (isVideoOnly && supportsVideoRecordUseCase && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                setStreamUseCase(CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_VIDEO_RECORD.toLong())
                            }
                        }
                    }
                }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    configs,
                    bgExecutor,
                    sessionCallback
                )
                // CRITICAL FOR QUALCOMM CAMX / MEDIATEK / COLOROS TRUE 60FPS SENSOR READOUT:
                // The HAL selects 30fps vs 60fps hardware sensor readout mode AT SESSION CREATION TIME
                // from SessionConfiguration.setSessionParameters() — NOT from setRepeatingRequest alone!
                if (isVideoOnly && targetVideoFps > 0) {
                    runCatching {
                        val spBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                        val chosenFps = selectBestVideoFpsRange(streamChars, targetVideoFps)
                        if (chosenFps != null) {
                            spBuilder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosenFps)
                        }
                        spBuilder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                        if (oisSupported) {
                            spBuilder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
                        }
                        val eisModes = streamChars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                        if (eisModes != null && eisModes.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)) {
                            spBuilder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)
                        }
                        sessionConfig.setSessionParameters(spBuilder.build())
                        AppLogger.i(
                            TAG,
                            "Video SessionParameters applied: fpsRange=$chosenFps useCaseVideo=$supportsVideoRecordUseCase"
                        )
                    }
                }
                camera.createCaptureSession(sessionConfig)
            } else {
                camera.createCaptureSession(surfaces, sessionCallback, bgHandler)
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "createCaptureSession failed (cam=$activeCameraId phys=${physicalSubId ?: "-"} allowRaw=$allowRaw)", t)
            if (t is CameraAccessException && t.reason == CameraAccessException.CAMERA_DISCONNECTED) {
                return
            }
            if (cameraDevice === camera) {
                when {
                    physicalSubId != null -> {
                        failedPhysicalSubIds.add(physicalSubId)
                        activePhysicalSubId = null
                        activePhysicalSubChars = null
                        val currentLens = _state.value.availableLenses.firstOrNull { it.id == _state.value.activeLensId }
                        val mainLens = _state.value.availableLenses.firstOrNull { it.id == "main" }
                        if (currentLens != null && mainLens != null && mainLens.focalEqMm > 0) {
                            val fallbackLogicalZ = (currentLens.focalEqMm.toFloat() / mainLens.focalEqMm.toFloat())
                                .coerceIn(_state.value.minZoom, _state.value.maxZoom)
                            liveZoomRatio = fallbackLogicalZ
                            _state.value = _state.value.copy(zoomRatio = fallbackLogicalZ)
                        }
                        rebuildLensOptionsLocked(preserveActiveId = true)
                        createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                    }
                    allowRaw && includeJpeg -> createSession(camera, chars, allowRaw = true, includeJpeg = false, physicalSubId = null)
                    allowRaw && !includeJpeg -> createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                    activeCameraId != primaryBackId && !_state.value.isFrontCamera -> {
                        handleAuxiliaryCameraFailureLocked(
                            failedCamId = activeCameraId,
                            failedPhysSubId = null,
                            reason = "createSessionException(${t.javaClass.simpleName})"
                        )
                    }
                }
            }
        }
    }

    private fun tryFinalizeRawDngLocked() {
        val img = pendingRawImage ?: return
        val res = pendingCaptureResult ?: return
        val chars = activePhysicalSubChars ?: characteristics ?: return
        val dir = pendingCaptureDestDir ?: context.cacheDir
        val zoomCrop = pendingCaptureZoomCrop
        val userEv = pendingCaptureUserEv
        val autoBias = pendingCaptureAutoBiasEv
        val flashFired = pendingCaptureFlashFired
        pendingRawImage = null
        try {
            val dngFile = File(dir, "RAW_${System.currentTimeMillis()}.dng")
            DngCreator(chars, res).use { creator ->
                creator.setOrientation(computeExifOrientation())
                currentLocation?.let { loc -> runCatching { creator.setLocation(loc) } }
                FileOutputStream(dngFile).use { fos ->
                    creator.writeImage(fos, img)
                }
            }
            val exif = buildExifSummary(res, savedJpegFile = null)
            finishCapture(
                CapturedPhoto(
                    file = dngFile,
                    isRaw = true,
                    exifSummary = exif,
                    digitalZoomCrop = zoomCrop,
                    userEvStops = userEv,
                    autoBiasEv = autoBias,
                    wasFlashFired = flashFired
                )
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "DNG write failed", t)
            finishCapture(null)
        } finally {
            img.close()
        }
    }

    private fun finishCapture(photo: CapturedPhoto?) {
        bgHandler.removeCallbacks(captureWatchdog)
        bgHandler.removeCallbacks(precaptureFallback)
        bgHandler.removeCallbacks(torchMeterFallback)
        awaitingPrecapture = false
        awaitingTorchMeter = false
        val cb: ((CapturedPhoto?) -> Unit)?
        synchronized(captureLock) {
            _state.value = _state.value.copy(isCapturing = false)
            cb = pendingCaptureCallback
            pendingCaptureCallback = null
            pendingRawImage?.close()
            pendingRawImage = null
            pendingCaptureResult = null
        }
        cb?.invoke(photo)
    }

    private fun createPreviewBuilder(
        device: CameraDevice,
        surface: Surface,
        forceTempTorch: Boolean = false
    ): CaptureRequest.Builder? {
        return try {
            val template = if (videoSessionMode) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
            val b = device.createCaptureRequest(template)
            b.addTarget(surface)
            applyCommonControls(
                builder = b,
                isRawStill = false,
                isJpegStill = false,
                flashStrategy = if (forceTempTorch) FlashCaptureStrategy.TORCH_METERED else FlashCaptureStrategy.NONE,
                silentHighlightBiasEv = 0f
            )
            b
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyCommonControls(
        builder: CaptureRequest.Builder,
        isRawStill: Boolean = false,
        isJpegStill: Boolean = false,
        flashStrategy: FlashCaptureStrategy = FlashCaptureStrategy.NONE,
        silentHighlightBiasEv: Float = 0f
    ) {
        val s = _state.value
        val chars = activePhysicalSubChars ?: characteristics
        val isStill = isRawStill || isJpegStill
        val isFlashActive = flashStrategy != FlashCaptureStrategy.NONE

        runCatching { builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO) }
        val holdLock = aeAfLocked && !s.manualExposure && !isFlashActive
        if (holdLock) {
            runCatching { builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO) }
            runCatching { builder.set(CaptureRequest.CONTROL_AE_LOCK, true) }
            runCatching { builder.set(CaptureRequest.CONTROL_AWB_LOCK, true) }
            val reg = lockedMeterRegion
            if (reg != null && chars != null) {
                val maxAf = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
                val maxAe = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0
                if (maxAf > 0) runCatching { builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(reg)) }
                if (maxAe > 0) runCatching { builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(reg)) }
            }
        } else {
            val afMode = if (!isStill && videoSessionMode) {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            } else {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            }
            runCatching { builder.set(CaptureRequest.CONTROL_AF_MODE, afMode) }
            runCatching { builder.set(CaptureRequest.CONTROL_AE_LOCK, false) }
            runCatching { builder.set(CaptureRequest.CONTROL_AWB_LOCK, false) }
        }

        // Enable Hardware OIS whenever available (essential for crisp telephoto & smooth video!)
        if (oisSupported) {
            runCatching {
                builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
            }
        }
        if (!isStill && videoSessionMode && chars != null) {
            val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            if (eisModes != null && eisModes.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)) {
                runCatching {
                    builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)
                }
            }
        }

        // Zero-flicker HDR-safe Auto Exposure control:
        // NEVER switch a single Auto still capture from CONTROL_AE_MODE_ON to CONTROL_AE_MODE_OFF!
        // On modern smartphone HALs (Qualcomm CamX / MediaTek / ColorOS / HyperOS / OriginOS),
        // single-frame AE_OFF disables hardware Multi-Frame HDR / ADRC / In-Sensor DAG-HDR and omits
        // CONTROL_POST_RAW_SENSITIVITY_BOOST, causing bright skies / hazy sun to intermittently clip
        // into a blown-out white orb! Keeping CONTROL_AE_MODE_ON preserves hardware HDR/ADRC/MFNR &
        // consistent AWB on EVERY shot, while gentle capture-only EV compensation + SpektraLab RFC-023
        // sceneLatitude cleanly protect highlights without ever flickering live preview.
        if (s.manualExposure) {
            runCatching {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, s.manualIso)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, s.manualShutterNs)
                if (s.flashMode == FlashMode.TORCH && flashAvailable) {
                    builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                } else {
                    builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                }
            }
        } else {
            // Proper Camera2 AE-Metered Flash Control:
            // - AE_ALWAYS_FLASH / AE_AUTO_FLASH_*: KEEP CONTROL_AE_MODE_ON_*_FLASH + FLASH_MODE_OFF so the HAL
            //   fires the exact AE-calibrated strobe power & exposure computed during Phase 1 precapture!
            // - NEVER switch to CONTROL_AE_MODE_ON + FLASH_MODE_SINGLE after precapture (that discards AE flash
            //   metering and causes +4 EV blown highlights on non-24mm lenses!).
            when {
                (flashStrategy == FlashCaptureStrategy.TORCH_METERED ||
                    flashStrategy == FlashCaptureStrategy.TORCH_CONTINUOUS ||
                    s.flashMode == FlashMode.TORCH) && flashAvailable -> {
                    runCatching {
                        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                    }
                }
                flashStrategy == FlashCaptureStrategy.AE_ALWAYS_FLASH && flashAvailable && aeAlwaysFlashSupported -> {
                    runCatching {
                        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
                        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                    }
                }
                (flashStrategy == FlashCaptureStrategy.AE_AUTO_FLASH_FIRE ||
                    flashStrategy == FlashCaptureStrategy.AE_AUTO_FLASH_NO_FIRE) && flashAvailable && aeAutoFlashSupported -> {
                    runCatching {
                        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH)
                        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                    }
                }
                else -> {
                    val aeMode = when {
                        !flashAvailable || s.isFrontCamera -> CaptureRequest.CONTROL_AE_MODE_ON
                        s.flashMode == FlashMode.AUTO && aeAutoFlashSupported -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                        s.flashMode == FlashMode.ON && aeAlwaysFlashSupported -> CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                        else -> CaptureRequest.CONTROL_AE_MODE_ON
                    }
                    runCatching {
                        builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
                        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                    }
                }
            }

            // On preview: ONLY apply user's own manual EV slider (ZERO auto-stepping flicker!).
            // On Auto stills (RAW & JPEG): ONLY apply gentle HDR-safe highlight protection when strong
            // clipping is detected; NEVER underexpose dim indoor/night scenes or kill hardware HDR/ADRC!
            val stillHighlightBias = if (isStill && !holdLock && !isFlashActive && abs(s.evCompensationStops) < 0.05f) {
                when {
                    silentHighlightBiasEv <= -1.25f -> -2
                    silentHighlightBiasEv <= -0.45f -> -1
                    else -> 0
                }
            } else 0
            val evSteps = ((s.evCompensationStops / s.evStep.coerceAtLeast(0.05f)).roundToInt() + stillHighlightBias)
                .coerceIn(s.evRange.first, s.evRange.last)
            runCatching { builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps) }
        }

        // For 12-bit RAW DNG stills: explicitly request STATISTICS_LENS_SHADING_MAP_MODE_ON per Android
        // Camera2 DngCreator specification so every DNG embeds accurate lens-shading GainMap metadata
        // (prevents exaggerated center-bright / corner-dark optical falloff!).
        if (isRawStill && chars != null) {
            val lscStatModes = chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES)
            if (lscStatModes != null && lscStatModes.contains(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE_ON)) {
                runCatching {
                    builder.set(
                        CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE,
                        CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE_ON
                    )
                }
            }
            val shadingModes = chars.get(CameraCharacteristics.SHADING_AVAILABLE_MODES)
            if (shadingModes != null && shadingModes.contains(CaptureRequest.SHADING_MODE_HIGH_QUALITY)) {
                runCatching { builder.set(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY) }
            }
        }

        // For 8-bit JPEG stills (ALL lenses: 1x wide, ultrawide, and telephoto):
        // ALWAYS enable HIGH_QUALITY hardware Noise Reduction (unlocks OEM MFNR multi-frame chroma/luma denoising!)
        // and optical shading/hot-pixel/aberration corrections so indoor & night shots stay Leica/Sony clean.
        // Use EDGE_MODE_HIGH_QUALITY on telephoto/zoom and EDGE_MODE_FAST on 1x wide (crisp detail without cartoon halos).
        if (isJpegStill) {
            currentLocation?.let { loc ->
                runCatching { builder.set(CaptureRequest.JPEG_GPS_LOCATION, loc) }
            }
        }
        if (isJpegStill && chars != null) {
            val activeFocalMm = s.availableLenses.firstOrNull { it.id == s.activeLensId }?.focalEqMm ?: 24
            val isTelephoto = s.zoomRatio >= 1.6f || activeFocalMm >= 48 || activePhysicalSubId != null
            val edgeModes = chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
            val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
            val hotPixelModes = chars.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES)
            val shadingModes = chars.get(CameraCharacteristics.SHADING_AVAILABLE_MODES)
            val aberrModes = chars.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES)

            if (nrModes != null) {
                val chosenNr = when {
                    nrModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY) -> CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
                    nrModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_FAST) -> CaptureRequest.NOISE_REDUCTION_MODE_FAST
                    else -> null
                }
                if (chosenNr != null) runCatching { builder.set(CaptureRequest.NOISE_REDUCTION_MODE, chosenNr) }
            }
            if (edgeModes != null) {
                val chosenEdge = if (isTelephoto) {
                    when {
                        edgeModes.contains(CaptureRequest.EDGE_MODE_HIGH_QUALITY) -> CaptureRequest.EDGE_MODE_HIGH_QUALITY
                        edgeModes.contains(CaptureRequest.EDGE_MODE_FAST) -> CaptureRequest.EDGE_MODE_FAST
                        else -> null
                    }
                } else {
                    when {
                        edgeModes.contains(CaptureRequest.EDGE_MODE_FAST) -> CaptureRequest.EDGE_MODE_FAST
                        edgeModes.contains(CaptureRequest.EDGE_MODE_HIGH_QUALITY) -> CaptureRequest.EDGE_MODE_HIGH_QUALITY
                        else -> null
                    }
                }
                if (chosenEdge != null) runCatching { builder.set(CaptureRequest.EDGE_MODE, chosenEdge) }
            }
            if (hotPixelModes != null && hotPixelModes.contains(CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY)) {
                runCatching { builder.set(CaptureRequest.HOT_PIXEL_MODE, CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY) }
            }
            if (shadingModes != null && shadingModes.contains(CaptureRequest.SHADING_MODE_HIGH_QUALITY)) {
                runCatching { builder.set(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY) }
            }
            if (aberrModes != null && aberrModes.contains(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)) {
                runCatching { builder.set(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY) }
            }
        }

        // Optional video target FPS range (only active in Video Mode so photo low-light AE stays untouched!)
        if (!isStill && targetVideoFps > 0 && chars != null) {
            val chosen = selectBestVideoFpsRange(chars, targetVideoFps)
            if (chosen != null) {
                runCatching { builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosen) }
            }
        }

        // Exact v1.0.0 zoom behavior: NEVER touch zoom controls at 1.0x or on RAW stills!
        val effectiveZoom = if (isStill) s.zoomRatio else liveZoomRatio
        if (!isRawStill && abs(effectiveZoom - 1.0f) > 0.01f) {
            if (activePhysicalSubId != null) {
                // Physical sub-camera bound via setPhysicalCameraId: apply clean crop ratio within that sensor
                applyLegacyZoomCrop(builder, chars, effectiveZoom)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val clamped = effectiveZoom.coerceIn(s.minZoom, s.maxZoom)
                val ok = runCatching { builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clamped) }.isSuccess
                if (!ok) applyLegacyZoomCrop(builder, chars, effectiveZoom)
            } else {
                applyLegacyZoomCrop(builder, chars, effectiveZoom)
            }
        }
    }

    private fun applyLegacyZoomCrop(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics?,
        zoomRatio: Float
    ) {
        val activeRect = chars?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        if (zoomRatio > 1.01f) {
            val cropW = (activeRect.width() / zoomRatio).roundToInt().coerceAtLeast(16)
            val cropH = (activeRect.height() / zoomRatio).roundToInt().coerceAtLeast(16)
            val left = (activeRect.width() - cropW) / 2
            val top = (activeRect.height() - cropH) / 2
            runCatching {
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
            }
        }
    }

    private fun updateRepeatingPreview(forceTempTorch: Boolean = false) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val surface = previewSurface ?: return
        val builder = createPreviewBuilder(device, surface, forceTempTorch = forceTempTorch) ?: return
        try {
            session.setRepeatingRequest(
                builder.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    private var lastUiUpdateMs = 0L
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
                        val exp = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                        val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                        val flashState = result.get(CaptureResult.FLASH_STATE)
                        if (iso != null && iso > 0) lastRawIso = iso
                        if (exp != null && exp > 0L) lastRawShutterNs = exp
                        if (aeState != null) lastAeState = aeState

                        // Tier 1: Drive Camera2 AE-Metered Flash Precapture cleanly
                        if (awaitingPrecapture && aeState != null) {
                            val elapsed = SystemClock.uptimeMillis() - precaptureStartMs
                            val mode = _state.value.flashMode
                            if (aeState == CaptureResult.CONTROL_AE_STATE_PRECAPTURE ||
                                aeState == CaptureResult.CONTROL_AE_STATE_SEARCHING ||
                                flashState == CaptureResult.FLASH_STATE_FIRED
                            ) {
                                precaptureStartedSeen = true
                            } else if (precaptureStartedSeen && (
                                    aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                                    aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED ||
                                    aeState == CaptureResult.CONTROL_AE_STATE_LOCKED
                                )
                            ) {
                                awaitingPrecapture = false
                                val strategy = when {
                                    mode == FlashMode.ON -> FlashCaptureStrategy.AE_ALWAYS_FLASH
                                    aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED -> FlashCaptureStrategy.AE_AUTO_FLASH_FIRE
                                    else -> FlashCaptureStrategy.AE_AUTO_FLASH_NO_FIRE
                                }
                                executeStillCaptureInternal(strategy, ranPrecapture = true)
                            } else if (!precaptureStartedSeen && elapsed >= 320L &&
                                mode == FlashMode.AUTO &&
                                aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED
                            ) {
                                // Bright scene in AUTO flash mode: HAL correctly skipped pre-flash
                                awaitingPrecapture = false
                                executeStillCaptureInternal(FlashCaptureStrategy.AE_AUTO_FLASH_NO_FIRE, ranPrecapture = false)
                            } else if (!precaptureStartedSeen && elapsed >= 700L &&
                                (mode == FlashMode.ON || aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED)
                            ) {
                                // This secondary lens / HAL ignored AE_PRECAPTURE_TRIGGER_START -> switch to
                                // Tier 2 Torch-Metered AE flash so exposure is ALWAYS properly metered!
                                runTorchMeteredFlashPhase()
                            }
                        } else if (awaitingTorchMeter && aeState != null) {
                            // Tier 2: Wait for regular AE to settle cleanly under the live LED torch
                            val elapsed = SystemClock.uptimeMillis() - torchMeterStartMs
                            if (aeState == CaptureResult.CONTROL_AE_STATE_SEARCHING) {
                                torchMeterSearchingSeen = true
                            }
                            if (elapsed >= 280L &&
                                (aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                                    aeState == CaptureResult.CONTROL_AE_STATE_LOCKED) &&
                                (torchMeterSearchingSeen || elapsed >= 450L)
                            ) {
                                awaitingTorchMeter = false
                                executeStillCaptureInternal(FlashCaptureStrategy.TORCH_METERED, ranPrecapture = false)
                            }
                        }

                        val now = System.currentTimeMillis()
                        // Do NOT spam root Compose recompositions every 300ms during Auto preview!
                        // lastRawIso & lastRawShutterNs are already updated in lock-free volatile fields;
                        // only push to UI StateFlow when manual exposure HUD is actively reading them.
                        if (_state.value.manualExposure && now - lastUiUpdateMs > 400L) {
                            lastUiUpdateMs = now
                            val nextIso = iso ?: _state.value.liveIso
                            val nextExp = exp ?: _state.value.liveShutterNs
                            if (nextIso != _state.value.liveIso || nextExp != _state.value.liveShutterNs) {
                                _state.value = _state.value.copy(
                                    liveIso = nextIso,
                                    liveShutterNs = nextExp
                                )
                            }
                        }
                    }
                },
                bgHandler
            )
        } catch (t: Throwable) {
            Log.w(TAG, "updateRepeatingPreview failed: ${t.message}")
        }
    }

    private fun closeCameraInternal() {
        zoomRampGeneration++
        openRequestGeneration++
        isOpening = false
        aeAfLocked = false
        lockedMeterRegion = null
        // Clear live AE/highlight telemetry so reopening after Settings/Gallery/lens-switch
        // NEVER leaks stale indoor/previous-scene ISO, shutter, or clip bias into the next shot!
        lastRawIso = 0
        lastRawShutterNs = 0L
        lastAeState = CaptureResult.CONTROL_AE_STATE_INACTIVE
        emaClipped = 0f
        emaBright = 0f
        emaLuma = 0.4f
        if (_state.value.aeAfLocked || abs(_state.value.autoHighlightBiasEv) > 0.01f) {
            _state.value = _state.value.copy(aeAfLocked = false, autoHighlightBiasEv = 0f)
        }
        awaitingPrecapture = false
        awaitingTorchMeter = false
        bgHandler.removeCallbacks(precaptureFallback)
        bgHandler.removeCallbacks(torchMeterFallback)
        try { captureSession?.close() } catch (_: Throwable) {}
        captureSession = null
        try { cameraDevice?.close() } catch (_: Throwable) {}
        cameraDevice = null
        try { jpegReader?.close() } catch (_: Throwable) {}
        jpegReader = null
        try { rawReader?.close() } catch (_: Throwable) {}
        rawReader = null
        try { previewSurface?.release() } catch (_: Throwable) {}
        previewSurface = null
    }

    private fun selectBestVideoFpsRange(chars: CameraCharacteristics, targetFps: Int): Range<Int>? {
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        if (fpsRanges.isNullOrEmpty()) return null
        // Strictly prefer fixed [60, 60] (or [target, target]) so indoor light NEVER drops AE shutter to 1/30s!
        return fpsRanges.firstOrNull { it.lower == targetFps && it.upper == targetFps }
            ?: fpsRanges.filter { it.upper >= targetFps && it.lower >= targetFps - 10 }
                .minByOrNull { abs(it.upper - targetFps) * 10 + abs(it.lower - targetFps) }
            ?: fpsRanges.filter { it.upper >= targetFps }
                .minByOrNull { abs(it.upper - targetFps) * 10 + abs(it.lower - targetFps) }
            ?: fpsRanges.maxByOrNull { it.upper * 100 + it.lower }
    }

    private fun chooseBestSize(sizes: Array<Size>?, maxW: Int, maxH: Int): Size {
        if (sizes.isNullOrEmpty()) return Size(1920, 1440)
        val targetRatio = 4.0 / 3.0
        val candidates = sizes.filter { it.width <= maxW && it.height <= maxH }
        val pool = if (candidates.isNotEmpty()) candidates else sizes.toList()
        return pool.minByOrNull { s ->
            val ratioDiff = abs((s.width.toDouble() / s.height.toDouble()) - targetRatio)
            val areaPenalty = -((s.width.toDouble() * s.height.toDouble()) / (maxW.toDouble() * maxH.toDouble())) * 0.28
            ratioDiff + areaPenalty
        } ?: sizes[0]
    }

    /**
     * Picks the highest-clarity SurfaceTexture preview size that genuinely supports the requested
     * video frame rate (verified via hardware getOutputMinFrameDuration!).
     * Never chooses a 30fps-capped size when 60fps is selected, unlocking buttery 4K60 / 1080p60!
     */
    private fun chooseBestVideoPreviewSize(
        map: android.hardware.camera2.params.StreamConfigurationMap,
        targetFps: Int,
        prefer4k: Boolean
    ): Size {
        val sizes = map.getOutputSizes(SurfaceTexture::class.java)
        if (sizes.isNullOrEmpty()) return Size(1920, 1080)
        val maxW = if (prefer4k) 3840 else 1920
        val maxH = if (prefer4k) 2160 else 1440
        val wantHighFps = targetFps >= 50
        val maxDurNs = 18_500_000L // <= 18.5ms -> genuinely >= 54fps capable (60fps sensor mode)

        val withinCap = sizes.filter { it.width <= maxW && it.height <= maxH && it.width >= 1280 }
        val pool0 = if (withinCap.isNotEmpty()) withinCap else sizes.filter { it.width <= 1920 && it.height <= 1440 }
        val fastPool = if (wantHighFps) {
            pool0.filter { s ->
                val dur = runCatching { map.getOutputMinFrameDuration(SurfaceTexture::class.java, s) }.getOrDefault(0L)
                dur in 1L..maxDurNs
            }
        } else emptyList()

        // If 4K requested at 60fps and a 4K size supports 60fps, pick it; otherwise pick 1080p/1440p @ 60fps
        val finalPool = when {
            fastPool.isNotEmpty() -> fastPool
            pool0.isNotEmpty() -> pool0
            else -> sizes.toList()
        }
        // Prefer standard 16:9 / 4:3 high-resolution video streams with maximum pixel area
        val targetRatio = if (prefer4k) 16.0 / 9.0 else 4.0 / 3.0
        return finalPool.maxByOrNull { s ->
            val pixels = s.width.toDouble() * s.height.toDouble()
            val ratio = s.width.toDouble() / s.height.toDouble().coerceAtLeast(1.0)
            val ratioBonus = if (abs(ratio - targetRatio) < 0.12) 1.25 else if (abs(ratio - 16.0 / 9.0) < 0.12 || abs(ratio - 4.0 / 3.0) < 0.12) 1.10 else 0.90
            pixels * ratioBonus
        } ?: Size(1920, 1080)
    }

    private fun computeJpegOrientation(): Int {
        val deviceDeg = when (displayRotationSurface) {
            Surface.ROTATION_0 -> 0
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (_state.value.isFrontCamera) {
            (sensorOrientation + deviceDeg) % 360
        } else {
            (sensorOrientation - deviceDeg + 360) % 360
        }
    }

    private fun computeExifOrientation(): Int {
        return when (computeJpegOrientation()) {
            90 -> androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90
            180 -> androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180
            270 -> androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270
            else -> androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun buildExifSummary(result: TotalCaptureResult?, savedJpegFile: File? = null): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val chars = activePhysicalSubChars ?: characteristics
        val fileExif = savedJpegFile?.takeIf { it.isFile }?.let { f ->
            runCatching { androidx.exifinterface.media.ExifInterface(f.absolutePath) }.getOrNull()
        }

        val iso = result?.get(CaptureResult.SENSOR_SENSITIVITY)
            ?: fileExif?.getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0)?.takeIf { it > 0 }
            ?: lastRawIso.takeIf { it > 0 }
            ?: 100
        map["iso"] = iso.toString()

        val expSecFromRes = result?.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.takeIf { it > 0L }?.let { it / 1_000_000_000.0 }
        val expSecFromFile = fileExif?.getAttributeDouble(androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME, 0.0)?.takeIf { it > 0.0 }
        val expSec = expSecFromRes ?: expSecFromFile ?: (lastRawShutterNs.takeIf { it > 0L }?.let { it / 1_000_000_000.0 })
        if (expSec != null && expSec > 0.0) {
            map["shutterSec"] = String.format(Locale.US, "%.6f", expSec)
            map["shutter"] = if (expSec < 0.5) "1/${(1.0 / expSec).roundToInt().coerceAtLeast(1)}" else String.format(Locale.US, "%.1fs", expSec)
        }

        val aperture = result?.get(CaptureResult.LENS_APERTURE)?.takeIf { it > 0.5f }
            ?: fileExif?.getAttributeDouble(androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER, 0.0)?.takeIf { it > 0.5 }?.toFloat()
            ?: chars?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull()?.takeIf { it > 0.5f }
        if (aperture != null) {
            map["aperture"] = String.format(Locale.US, "f/%.1f", aperture)
            map["fNumber"] = String.format(Locale.US, "%.2f", aperture)
        }

        val focal = result?.get(CaptureResult.LENS_FOCAL_LENGTH)?.takeIf { it > 0.5f }
            ?: fileExif?.getAttributeDouble(androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH, 0.0)?.takeIf { it > 0.5 }?.toFloat()
            ?: chars?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()?.takeIf { it > 0.5f }
        if (focal != null) {
            map["focal"] = String.format(Locale.US, "%.1fmm", focal)
            map["focalMm"] = String.format(Locale.US, "%.2f", focal)
        }

        val eq35 = _state.value.activeFocalEqMm.takeIf { it in 10..600 }
            ?: fileExif?.getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)?.takeIf { it in 10..600 }
            ?: _state.value.availableLenses.firstOrNull { it.id == _state.value.activeLensId }?.focalEqMm?.takeIf { it in 10..600 }
        if (eq35 != null) {
            map["focal35mm"] = eq35.toString()
        }
        return map
    }
}
