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
    val flashMode: FlashMode = FlashMode.OFF,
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

    private var activeCameraId: String = "0"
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
    @Volatile private var sessionHasJpeg: Boolean = true
    @Volatile private var isOpening: Boolean = false
    @Volatile private var pendingReopenCameraId: String? = null
    @Volatile private var liveZoomRatio: Float = 1.0f
    @Volatile private var zoomRampGeneration: Int = 0
    @Volatile var onLensHandoffReady: (() -> Unit)? = null

    // Live hardware telemetry updated smoothly on every preview frame (zero GC)
    @Volatile private var lastRawIso: Int = 100
    @Volatile private var lastRawShutterNs: Long = 16_666_666L
    @Volatile private var lastAeState: Int = CaptureResult.CONTROL_AE_STATE_INACTIVE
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
        if (!autoExposureGuardEnabled || s.manualExposure || s.isCapturing || abs(s.evCompensationStops) > 0.05f) {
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
            emaClipped > 0.09f -> -1.85f
            emaClipped > 0.045f || (emaClipped > 0.020f && emaBright > 0.25f) -> -1.45f
            emaClipped > 0.015f || (emaClipped > 0.006f && emaBright > 0.16f) -> -0.95f
            emaClipped > 0.007f -> -0.50f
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

    private fun shouldAttachRawForCurrentLens(rawCapable: Boolean): Boolean {
        if (!rawStreamRequested || !rawCapable) return false
        // When explicitly targeting a physical telephoto/ultrawide sub-camera, attach RAW only if 1.0x & supported
        if (activePhysicalSubId != null) {
            return _state.value.zoomRatio in 0.98f..1.25f
        }
        val z = _state.value.zoomRatio
        // On logical main camera: keep 12-bit RAW attached for 24mm (1.0x), 28mm (1.17x), 35mm (1.46x).
        // Detach RAW for ultrawide (<0.98x) and telephoto (>1.56x) so vendor HAL unlocks optical lenses!
        return z in 0.98f..1.56f
    }

    fun setRawStreamEnabled(enabled: Boolean) {
        if (rawStreamRequested == enabled) return
        rawStreamRequested = enabled
        bgHandler.post {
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

    private fun discoverBackLenses() {
        try {
            val backIds = cameraManager.cameraIdList.filter { id ->
                runCatching {
                    val c = cameraManager.getCameraCharacteristics(id)
                    val facing = c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                    val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    val maxJpeg = map?.getOutputSizes(ImageFormat.JPEG)
                        ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                    facing && maxJpeg != null && maxJpeg.width >= 1280 && maxJpeg.height >= 720
                }.getOrDefault(false)
            }
            if (backIds.isEmpty()) return

            // Exact v1.0.0 primary back camera selection
            val primaryId = cameraManager.cameraIdList.firstOrNull { id ->
                runCatching {
                    cameraManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }.getOrDefault(false)
            } ?: backIds.first()
            val primaryChars = cameraManager.getCameraCharacteristics(primaryId)
            val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                primaryChars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            } else null

            val minZ = zoomRange?.lower ?: 1.0f
            val maxZ = zoomRange?.upper ?: (primaryChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4.0f)

            data class PhysCam(
                val id: String,
                val eqMm: Int,
                val maxZ: Float,
                val rawCap: Boolean,
                val isSubCameraOfPrimary: Boolean
            )

            val standalonePhys = mutableListOf<PhysCam>()
            val primarySubPhys = mutableListOf<PhysCam>()

            val rawPrimaryEq = estimate35mmFocal(primaryChars)
            val baseMm = when {
                rawPrimaryEq in 22..25 -> 24
                rawPrimaryEq in 26..27 -> 26
                else -> rawPrimaryEq.coerceIn(22, 28)
            }

            val diagLines = StringBuilder()
            diagLines.append("PrimaryId=").append(primaryId)
                .append(" base=").append(baseMm).append("mm")
                .append(" zoom=[").append("%.2f".format(minZ)).append("..").append("%.1f".format(maxZ)).append("]\n")

            // 1) Inspect all standalone back cameras in cameraIdList
            for (id in backIds) {
                runCatching {
                    val c = cameraManager.getCameraCharacteristics(id)
                    val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return@runCatching
                    if (map.getOutputSizes(SurfaceTexture::class.java).isNullOrEmpty()) return@runCatching
                    val eq = estimate35mmFocal(c)
                    val mz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: 4f
                    } else {
                        c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
                    }
                    val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                    val hasRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) &&
                        !map.getOutputSizes(ImageFormat.RAW_SENSOR).isNullOrEmpty()
                    val maxJpg = map.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                    val physIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        runCatching { c.physicalCameraIds.joinToString(",") }.getOrDefault("")
                    } else ""
                    diagLines.append("  cam=").append(id)
                        .append(" eq=").append(eq).append("mm")
                        .append(" raw=").append(hasRaw)
                        .append(" maxZ=").append("%.1f".format(mz))
                        .append(" jpg=").append(maxJpg?.width ?: 0).append('x').append(maxJpg?.height ?: 0)
                        .append(if (physIds.isNotEmpty()) " phys=[$physIds]" else "")
                        .append('\n')
                    if (eq in 11..260) {
                        standalonePhys.add(PhysCam(id, eq, mz, hasRaw, isSubCameraOfPrimary = false))
                    }
                }
            }

            // 2) Inspect Android P+ physical sub-cameras behind logical primaryId (e.g. OPPO/OnePlus/Xiaomi 3x/6x periscopes!)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val subIds = runCatching { primaryChars.physicalCameraIds }.getOrDefault(emptySet())
                for (subId in subIds) {
                    runCatching {
                        val c = cameraManager.getCameraCharacteristics(subId)
                        if (c.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) return@runCatching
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
                        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                        val hasRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) &&
                            !map.getOutputSizes(ImageFormat.RAW_SENSOR).isNullOrEmpty()
                        diagLines.append("  subPhys=").append(subId)
                            .append(" eq=").append(eq).append("mm")
                            .append(" raw=").append(hasRaw)
                            .append(" jpg=").append(maxJpg.width).append('x').append(maxJpg.height)
                            .append('\n')
                        if (eq in 11..260) {
                            primarySubPhys.add(PhysCam(subId, eq, mz, hasRaw, isSubCameraOfPrimary = true))
                        }
                    }
                }
            }

            val lenses = mutableListOf<CameraLensOption>()

            // Ultrawide option (14mm / 16mm)
            val discreteUw = standalonePhys.filter { it.id != primaryId && it.eqMm < (baseMm * 0.78f) }.minByOrNull { it.eqMm }
            val subUw = primarySubPhys.filter { it.eqMm < (baseMm * 0.78f) }.minByOrNull { it.eqMm }
            when {
                discreteUw != null -> {
                    val uwMm = discreteUw.eqMm.coerceIn(12, 18)
                    lenses.add(CameraLensOption("mm_$uwMm", "${uwMm}mm", discreteUw.id, 1.0f, uwMm, null))
                }
                minZ < 0.90f -> {
                    val uwMm = (baseMm * minZ).roundToInt().let { if (it <= 15) 14 else 16 }
                    lenses.add(CameraLensOption("mm_$uwMm", "${uwMm}mm", primaryId, minZ, uwMm, null))
                }
                subUw != null -> {
                    val uwMm = subUw.eqMm.coerceIn(12, 18)
                    lenses.add(CameraLensOption("mm_$uwMm", "${uwMm}mm", primaryId, 1.0f, uwMm, subUw.id))
                }
            }

            // Main wide option (24mm / 26mm)
            lenses.add(CameraLensOption("main", "${baseMm}mm", primaryId, 1.0f, baseMm, null))

            val discreteTeles = standalonePhys.filter { it.id != primaryId && it.eqMm >= (baseMm * 1.55f) }
            val subTeles = primarySubPhys.filter { it.eqMm >= (baseMm * 1.55f) }

            val maxReachMm = maxOf(
                (baseMm * maxZ).roundToInt(),
                standalonePhys.maxOfOrNull { (it.eqMm * it.maxZ).roundToInt() } ?: (baseMm * 4),
                subTeles.maxOfOrNull { (it.eqMm * it.maxZ).roundToInt() } ?: (baseMm * 4)
            )

            for (mm in listOf(28, 35, 50, 70, 85, 120, 135, 200)) {
                if (mm <= baseMm + 1) continue
                if (mm > maxReachMm + 6) continue

                // Priority 1: Standalone physical telephoto camera in cameraIdList (direct open!)
                // Require mm >= 45 & tight 1.06x ceiling so 35mm stays true 35mm on 24mm 12-bit RAW
                // instead of jumping prematurely to a 40-50mm portrait/telephoto lens.
                val standaloneMatch = if (mm >= 45) {
                    discreteTeles
                        .filter { it.eqMm <= (mm * 1.06f).roundToInt() && (mm.toFloat() / it.eqMm) <= it.maxZ }
                        .maxByOrNull { it.eqMm }
                } else null
                if (standaloneMatch != null) {
                    val z = (mm.toFloat() / standaloneMatch.eqMm.coerceAtLeast(10)).coerceIn(1.0f, standaloneMatch.maxZ)
                    lenses.add(CameraLensOption("mm_$mm", "${mm}mm", standaloneMatch.id, z, mm, null))
                    continue
                }

                // Priority 2: Physical periscope sub-camera behind logical primaryId (bound via OutputConfiguration.setPhysicalCameraId!)
                val subMatch = if (mm >= 45) {
                    subTeles
                        .filter { it.eqMm <= (mm * 1.06f).roundToInt() && (mm.toFloat() / it.eqMm) <= it.maxZ }
                        .maxByOrNull { it.eqMm }
                } else null
                if (subMatch != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val z = (mm.toFloat() / subMatch.eqMm.coerceAtLeast(10)).coerceIn(1.0f, subMatch.maxZ)
                    lenses.add(CameraLensOption("mm_$mm", "${mm}mm", primaryId, z, mm, subMatch.id))
                    continue
                }

                // Priority 3: Logical zoom on primaryId (with RAW detached above 1.56x so HAL switches optical periscope!)
                val logicalRatio = mm.toFloat() / baseMm.toFloat()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && logicalRatio >= minZ * 0.96f && logicalRatio <= maxZ) {
                    val clamped = logicalRatio.coerceIn(minZ, maxZ)
                    lenses.add(CameraLensOption("mm_$mm", "${mm}mm", primaryId, clamped, mm, null))
                } else {
                    val bestPhys = standalonePhys.filter { it.eqMm <= (mm * 1.15f) }.maxByOrNull { it.eqMm }
                    if (bestPhys != null) {
                        val z = (mm.toFloat() / bestPhys.eqMm.toFloat()).coerceIn(1.0f, bestPhys.maxZ)
                        lenses.add(CameraLensOption("mm_$mm", "${mm}mm", bestPhys.id, z, mm, null))
                    }
                }
            }

            diagLines.append("Lenses: ").append(
                lenses.joinToString(" | ") {
                    "${it.label}(cam=${it.cameraId}${if (it.physicalCameraId != null) ":phys=${it.physicalCameraId}" else ""},z=${"%.2f".format(it.zoomRatio)})"
                }
            )
            AppLogger.setCameraSummary(diagLines.toString())
            AppLogger.i(TAG, "Discovered lenses:\n$diagLines")

            _state.value = _state.value.copy(
                availableLenses = lenses,
                activeLensId = "main",
                minZoom = minZ,
                maxZoom = maxZ
            )
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Lens discovery failed", t)
        }
    }

    private fun estimate35mmFocal(chars: CameraCharacteristics): Int {
        val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.5f
        val sensor = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (sensor == null || sensor.width <= 0f || sensor.height <= 0f) return 24
        val diag = hypot(sensor.width.toDouble(), sensor.height.toDouble()).toFloat()
        if (diag <= 0.1f) return 24
        return ((focal * 43.27f) / diag).roundToInt().coerceIn(10, 260)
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
        val wantRaw = if (!rawStreamRequested || !s.rawSupported) {
            false
        } else if (lens.physicalCameraId != null) {
            lens.zoomRatio in 0.98f..1.25f
        } else {
            lens.zoomRatio in 0.98f..1.56f
        }
        val currentlyHasRaw = rawReader != null
        return wantRaw != currentlyHasRaw || (!wantRaw && !sessionHasJpeg)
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
            _state.value = _state.value.copy(
                activeLensId = lens.id,
                zoomRatio = lens.zoomRatio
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
                val wantRaw = shouldAttachRawForCurrentLens(effectiveRawCap)
                val currentlyHasRaw = rawReader != null
                if (cam != null && chars != null && (physChanged || wantRaw != currentlyHasRaw || (!wantRaw && !sessionHasJpeg))) {
                    liveZoomRatio = lens.zoomRatio
                    createSession(
                        camera = cam,
                        chars = chars,
                        allowRaw = wantRaw,
                        includeJpeg = true,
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
            if (previewSurfaceTexture != null && cameraDevice == null && !isOpening) {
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
            _state.value = _state.value.copy(
                isFrontCamera = nextFront,
                zoomRatio = 1f,
                activeLensId = if (nextFront) "front" else "main",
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
            val wantRaw = shouldAttachRawForCurrentLens(s.rawSupported)
            if (cam != null && chars != null && wantRaw != (rawReader != null)) {
                createSession(cam, chars, allowRaw = wantRaw, includeJpeg = true, physicalSubId = activePhysicalSubId)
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
        val clamped = if (fps <= 0) 0 else fps.coerceIn(24, 60)
        if (targetVideoFps == clamped) return
        targetVideoFps = clamped
        AppLogger.i(TAG, "setTargetVideoFps -> $clamped")
        bgHandler.post { updateRepeatingPreview() }
    }

    fun triggerTapFocus(normX: Float, normY: Float) {
        bgHandler.post {
            val chars = activePhysicalSubChars ?: characteristics ?: return@post
            val session = captureSession ?: return@post
            val device = cameraDevice ?: return@post
            val surface = previewSurface ?: return@post
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return@post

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
            val region = MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1)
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
        val useRaw = (pendingCapturePreferRaw && s.rawSupported && rawReader != null &&
            ((activePhysicalSubId != null && z in 0.98f..1.25f) || (activePhysicalSubId == null && z in 0.98f..1.56f))) ||
            (jpegReader == null && rawReader != null)

        val willFireFlash = flashStrategy == FlashCaptureStrategy.AE_ALWAYS_FLASH ||
            flashStrategy == FlashCaptureStrategy.AE_AUTO_FLASH_FIRE ||
            flashStrategy == FlashCaptureStrategy.TORCH_METERED ||
            flashStrategy == FlashCaptureStrategy.TORCH_CONTINUOUS
        val usedTempTorch = flashStrategy == FlashCaptureStrategy.TORCH_METERED

        val activeAutoBias = if (abs(s.evCompensationStops) < 0.05f && autoExposureGuardEnabled && !willFireFlash && s.flashMode == FlashMode.OFF) {
            s.autoHighlightBiasEv
        } else 0f

        synchronized(captureLock) {
            pendingCaptureWantRaw = useRaw
            pendingCaptureZoomCrop = if (useRaw) z.coerceIn(1.0f, 1.56f) else 1.0f
            pendingCaptureUserEv = s.evCompensationStops
            pendingCaptureAutoBiasEv = activeAutoBias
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
                runCatching { builder.set(CaptureRequest.JPEG_QUALITY, 97.toByte()) }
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
                        AppLogger.i(
                            TAG,
                            "Still completed: strategy=$flashStrategy flashState=$fState aeMode=$aeModeRes " +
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
        if (isOpening) {
            pendingReopenCameraId = selectedId
            return
        }
        pendingReopenCameraId = null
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
                        allowRaw = shouldAttachRawForCurrentLens(rawAvailable),
                        includeJpeg = true,
                        physicalSubId = activePhysicalSubId
                    )
                }

                override fun onDisconnected(camera: CameraDevice) {
                    isOpening = false
                    AppLogger.w(TAG, "CameraDevice disconnected cam=$selectedId")
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    isOpening = false
                    AppLogger.e(TAG, "CameraDevice error=$error cam=$selectedId")
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                }
            }, bgHandler)
        } catch (t: Throwable) {
            isOpening = false
            AppLogger.e(TAG, "openSpecificCameraInternal failed for $selectedId", t)
        }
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

        val previewSize = chooseBestSize(map.getOutputSizes(SurfaceTexture::class.java), 1920, 1440)
        st.setDefaultBufferSize(previewSize.width, previewSize.height)
        onPreviewSizeSelected(previewSize.width, previewSize.height)

        previewSurface?.release()
        previewSurface = Surface(st)

        jpegReader?.close()
        jpegReader = null
        rawReader?.close()
        rawReader = null

        val surfaces = mutableListOf(previewSurface!!)
        if (includeJpeg || !allowRaw) {
            // Up to 4656x3500 (~16MP 4:3) so 4096x3072 / 4080x3072 Sony 50MP-binned sensors are NEVER filtered out!
            val jpegSize = chooseBestSize(map.getOutputSizes(ImageFormat.JPEG), 4656, 3500)
            AppLogger.i(TAG, "Selected JPEG size: ${jpegSize.width}x${jpegSize.height} (cam=$activeCameraId phys=${physicalSubId ?: "-"})")
            jpegReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        val dir = pendingCaptureDestDir ?: context.cacheDir
                        val outFile = File(dir, "CAP_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(outFile).use { it.write(bytes) }
                        val exif = buildExifSummary(pendingCaptureResult)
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

        if (allowRaw) {
            val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR)
            if (!rawSizes.isNullOrEmpty()) {
                val rawSize = rawSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }!!
                rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        synchronized(captureLock) {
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
                    // If OEM rejected explicit physical sub-camera binding, fall back cleanly to logical zoom on primaryId
                    physicalSubId != null -> {
                        activePhysicalSubId = null
                        activePhysicalSubChars = null
                        // Recompute logical zoom ratio for current focal length on primaryId
                        val currentLens = _state.value.availableLenses.firstOrNull { it.id == _state.value.activeLensId }
                        val mainLens = _state.value.availableLenses.firstOrNull { it.id == "main" }
                        if (currentLens != null && mainLens != null && mainLens.focalEqMm > 0) {
                            val fallbackLogicalZ = (currentLens.focalEqMm.toFloat() / mainLens.focalEqMm.toFloat())
                                .coerceIn(_state.value.minZoom, _state.value.maxZoom)
                            _state.value = _state.value.copy(zoomRatio = fallbackLogicalZ)
                        }
                        createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                    }
                    // Tier 2: Keep 12-bit RAW alive via Android Camera2 CDD-guaranteed 2-surface [Preview + RAW]
                    allowRaw && includeJpeg -> createSession(camera, chars, allowRaw = true, includeJpeg = false, physicalSubId = null)
                    // Tier 3: Fall back to JPEG-only
                    allowRaw && !includeJpeg -> createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val configs = surfaces.map { srf ->
                    OutputConfiguration(srf).apply {
                        if (physicalSubId != null) {
                            setPhysicalCameraId(physicalSubId)
                        }
                    }
                }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    configs,
                    bgExecutor,
                    sessionCallback
                )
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
                        activePhysicalSubId = null
                        activePhysicalSubChars = null
                        createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
                    }
                    allowRaw && includeJpeg -> createSession(camera, chars, allowRaw = true, includeJpeg = false, physicalSubId = null)
                    allowRaw && !includeJpeg -> createSession(camera, chars, allowRaw = false, includeJpeg = true, physicalSubId = null)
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
                FileOutputStream(dngFile).use { fos ->
                    creator.writeImage(fos, img)
                }
            }
            val exif = buildExifSummary(res)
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
            val b = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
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
        runCatching { builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) }

        // Enable Hardware OIS whenever available (essential for crisp telephoto shots!)
        if (oisSupported) {
            runCatching {
                builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
            }
        }

        // Silent zero-flicker capture-time highlight protection:
        // Only runs on the single captured still frame when a bright sky/sunset was detected,
        // shortening shutter time cleanly (faster shutter = sharper!) without ever flickering preview!
        val useSilentShutterGuard = isStill &&
            !s.manualExposure &&
            !isFlashActive &&
            s.flashMode == FlashMode.OFF &&
            abs(s.evCompensationStops) < 0.05f &&
            silentHighlightBiasEv <= -0.35f &&
            aeOffSupported &&
            lastRawShutterNs > 0L &&
            lastRawIso > 0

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
        } else if (useSilentShutterGuard) {
            val factor = 2.0.pow(silentHighlightBiasEv.toDouble())
            val idealShutter = (lastRawShutterNs * factor).toLong()
            val clampedShutter = idealShutter.coerceIn(s.shutterRangeNs.first, s.shutterRangeNs.last)
            val remainingRatio = if (idealShutter < clampedShutter && clampedShutter > 0L) {
                idealShutter.toDouble() / clampedShutter.toDouble()
            } else 1.0
            val targetIso = (lastRawIso * remainingRatio).roundToInt()
                .coerceIn(s.isoRange.first, s.isoRange.last)
            runCatching {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, targetIso)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, clampedShutter)
                builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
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
            val jpegHighlightBias = if (isJpegStill && !isFlashActive && abs(s.evCompensationStops) < 0.05f) -1 else 0
            val evSteps = ((s.evCompensationStops / s.evStep.coerceAtLeast(0.05f)).roundToInt() + jpegHighlightBias)
                .coerceIn(s.evRange.first, s.evRange.last)
            runCatching { builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps) }
        }

        // For 8-bit JPEG stills:
        // - Optical telephoto (>=1.6x or telephoto physical lens): enable HIGH_QUALITY MFNR/Super-Res pipeline!
        // - 1x wide non-RAW fallback: disable ISP digital oversharpening (EDGE_MODE_OFF + MINIMAL NR).
        if (isJpegStill && chars != null) {
            val activeFocalMm = s.availableLenses.firstOrNull { it.id == s.activeLensId }?.focalEqMm ?: 24
            val isTelephoto = s.zoomRatio >= 1.6f || activeFocalMm >= 48 || activePhysicalSubId != null
            val edgeModes = chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
            val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
            if (isTelephoto) {
                if (edgeModes != null && edgeModes.contains(CaptureRequest.EDGE_MODE_HIGH_QUALITY)) {
                    runCatching { builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY) }
                }
                if (nrModes != null && nrModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)) {
                    runCatching { builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY) }
                }
            } else {
                if (edgeModes != null && edgeModes.contains(CaptureRequest.EDGE_MODE_OFF)) {
                    runCatching { builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF) }
                }
                if (nrModes != null && nrModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL)) {
                    runCatching { builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL) }
                }
            }
        }

        // Optional video target FPS range (only active in Video Mode so photo low-light AE stays untouched!)
        if (!isStill && targetVideoFps > 0 && chars != null) {
            val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            if (!fpsRanges.isNullOrEmpty()) {
                val chosen = fpsRanges.firstOrNull { it.lower == targetVideoFps && it.upper == targetVideoFps }
                    ?: fpsRanges.filter { it.upper >= targetVideoFps }.minByOrNull { abs(it.upper - targetVideoFps) * 10 + abs(it.lower - targetVideoFps) }
                    ?: fpsRanges.maxByOrNull { it.upper }
                if (chosen != null) {
                    runCatching { builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosen) }
                }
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
                        if (now - lastUiUpdateMs > 300L) {
                            lastUiUpdateMs = now
                            if (iso != null || exp != null) {
                                _state.value = _state.value.copy(
                                    liveIso = iso ?: _state.value.liveIso,
                                    liveShutterNs = exp ?: _state.value.liveShutterNs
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
        isOpening = false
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

    private fun buildExifSummary(result: TotalCaptureResult?): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val iso = result?.get(CaptureResult.SENSOR_SENSITIVITY) ?: _state.value.liveIso
        val expNs = result?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: _state.value.liveShutterNs
        val aperture = result?.get(CaptureResult.LENS_APERTURE)
        val focal = result?.get(CaptureResult.LENS_FOCAL_LENGTH)
        map["iso"] = iso.toString()
        if (expNs > 0) {
            val sec = expNs / 1_000_000_000.0
            map["shutter"] = if (sec < 1.0) "1/${(1.0 / sec).roundToInt()}" else "%.1fs".format(sec)
        }
        if (aperture != null) map["aperture"] = "f/%.1f".format(aperture)
        if (focal != null) map["focal"] = "%.1fmm".format(focal)
        return map
    }
}
