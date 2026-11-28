// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.spektracam.SpektraCamApp
import app.spektracam.audio.MechanicalShutterSound
import app.spektracam.camera.Camera2Controller
import app.spektracam.camera.CameraHardwareState
import app.spektracam.camera.HorizonLevelSensor
import app.spektracam.camera.HorizonLevelState
import app.spektracam.engine.ContactSheetRenderer
import app.spektracam.engine.DoubleExposureEngine
import app.spektracam.engine.OpenDrtCameraEngine
import app.spektracam.engine.RecipeShareCodec
import app.spektracam.gl.FilmPreviewRenderer
import app.spektracam.gl.LiveHistogramData
import app.spektracam.model.CameraLensOption
import app.spektracam.model.CameraUiStyle
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.CustomPreset
import app.spektracam.model.DevelopJob
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.DoubleExposureState
import app.spektracam.model.DynamicRangeLevel
import app.spektracam.model.EngineType
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRebateStyle
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import app.spektracam.model.ShootingMode
import app.spektracam.model.ShutterSoundProfile
import app.spektracam.model.ShutterTimerOption
import app.spektracam.model.VideoFrameRate
import app.spektracam.model.VideoResolution
import app.spektracam.util.AppLogger
import app.spektracam.util.AppUpdateChecker
import app.spektracam.util.UpdateCheckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AppScreen {
    CAMERA,
    GALLERY,
    GUIDE,
    LOGS,
    LICENSES
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "CameraViewModel"
        private const val LIVE_PHOTO_DURATION_MS = 1800L
    }

    private val app = application as SpektraCamApp
    private val prefs = application.getSharedPreferences("spektracam_prefs", Context.MODE_PRIVATE)

    val engineReady: StateFlow<Boolean> = app.engineManager.ready
    val initStatus: StateFlow<String> = app.engineManager.initStatus
    val stocks: StateFlow<List<FilmStock>> = app.engineManager.stocks
    val engineDiagnostics: StateFlow<String> = app.engineManager.engineDiagnostics
    val developJobs: StateFlow<List<DevelopJob>> = app.developQueue.jobs
    val frameCounter: StateFlow<Int> = app.developQueue.frameCounter
    val customPresets: StateFlow<List<CustomPreset>> = app.presetRepository.presets

    private val _screen = MutableStateFlow(AppScreen.CAMERA)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _uiStyle = MutableStateFlow(
        runCatching {
            CameraUiStyle.valueOf(prefs.getString("ui_style", CameraUiStyle.RANGEFINDER.name)!!)
        }.getOrDefault(CameraUiStyle.RANGEFINDER)
    )
    val uiStyle: StateFlow<CameraUiStyle> = _uiStyle.asStateFlow()

    private val _shootingMode = MutableStateFlow(ShootingMode.PHOTO)
    val shootingMode: StateFlow<ShootingMode> = _shootingMode.asStateFlow()

    private val _videoResolution = MutableStateFlow(
        runCatching {
            VideoResolution.valueOf(prefs.getString("video_resolution", VideoResolution.FHD_1080.name)!!)
        }.getOrDefault(VideoResolution.FHD_1080)
    )
    val videoResolution: StateFlow<VideoResolution> = _videoResolution.asStateFlow()

    private val _videoFrameRate = MutableStateFlow(
        runCatching {
            VideoFrameRate.valueOf(prefs.getString("video_fps", VideoFrameRate.FPS_30.name)!!)
        }.getOrDefault(VideoFrameRate.FPS_30)
    )
    val videoFrameRate: StateFlow<VideoFrameRate> = _videoFrameRate.asStateFlow()

    private val _isRecordingVideo = MutableStateFlow(false)
    val isRecordingVideo: StateFlow<Boolean> = _isRecordingVideo.asStateFlow()

    private val _recordingElapsedMs = MutableStateFlow(0L)
    val recordingElapsedMs: StateFlow<Long> = _recordingElapsedMs.asStateFlow()

    private val _isCapturingLivePhoto = MutableStateFlow(false)
    val isCapturingLivePhoto: StateFlow<Boolean> = _isCapturingLivePhoto.asStateFlow()

    private val _livePhotoProgress = MutableStateFlow(0f)
    val livePhotoProgress: StateFlow<Float> = _livePhotoProgress.asStateFlow()

    private val _livePhotoDurationSec = MutableStateFlow(
        prefs.getInt("live_duration_sec", 2).coerceIn(1, 6)
    )
    val livePhotoDurationSec: StateFlow<Int> = _livePhotoDurationSec.asStateFlow()

    private val _shutterSoundProfile = MutableStateFlow(
        runCatching {
            val saved = prefs.getString("shutter_sound_profile", null)
            if (saved != null) {
                ShutterSoundProfile.valueOf(saved)
            } else if (!prefs.getBoolean("shutter_sound", true)) {
                ShutterSoundProfile.SILENT
            } else {
                ShutterSoundProfile.LEICA_M
            }
        }.getOrDefault(ShutterSoundProfile.LEICA_M).also {
            MechanicalShutterSound.activeProfile = it
        }
    )
    val shutterSoundProfile: StateFlow<ShutterSoundProfile> = _shutterSoundProfile.asStateFlow()

    private val _landscapeEnabled = MutableStateFlow(
        prefs.getBoolean("landscape_enabled", false)
    )
    val landscapeEnabled: StateFlow<Boolean> = _landscapeEnabled.asStateFlow()

    private val _histogramEnabled = MutableStateFlow(
        prefs.getBoolean("histogram_enabled", false)
    )
    val histogramEnabled: StateFlow<Boolean> = _histogramEnabled.asStateFlow()

    private val _histogramData = MutableStateFlow<LiveHistogramData?>(null)
    val histogramData: StateFlow<LiveHistogramData?> = _histogramData.asStateFlow()

    // v2.8.0: First-launch Precision Spotlight Onboarding
    private val _showOnboarding = MutableStateFlow(
        !prefs.getBoolean("onboarding_v28_done", false)
    )
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    // v2.8.0: Starred / Favorite Film Stocks (persisted)
    private val _favoriteStockUids = MutableStateFlow(
        prefs.getStringSet("favorite_stock_uids", emptySet())?.toSet() ?: emptySet()
    )
    val favoriteStockUids: StateFlow<Set<String>> = _favoriteStockUids.asStateFlow()

    // v2.8.0: Self-Timer Shutter (OFF / 3s / 5s / 10s)
    private val _shutterTimer = MutableStateFlow(
        runCatching {
            ShutterTimerOption.valueOf(prefs.getString("shutter_timer", ShutterTimerOption.OFF.name)!!)
        }.getOrDefault(ShutterTimerOption.OFF)
    )
    val shutterTimer: StateFlow<ShutterTimerOption> = _shutterTimer.asStateFlow()

    private val _timerCountdownRemaining = MutableStateFlow(0)
    val timerCountdownRemaining: StateFlow<Int> = _timerCountdownRemaining.asStateFlow()

    // v2.8.0: Leica/Ricoh-Style Electronic Horizon Level
    private val horizonSensor = HorizonLevelSensor(application)
    private val _horizonLevelEnabled = MutableStateFlow(
        prefs.getBoolean("horizon_level_enabled", false)
    )
    val horizonLevelEnabled: StateFlow<Boolean> = _horizonLevelEnabled.asStateFlow()
    val horizonLevelState: StateFlow<HorizonLevelState> = horizonSensor.state

    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    private var lastDisplayRotation: Int = Surface.ROTATION_0

    private val _recipe = MutableStateFlow(
        run {
            val savedRebate = runCatching {
                FilmRebateStyle.valueOf(prefs.getString("rebate_style", FilmRebateStyle.OFF.name)!!)
            }.getOrDefault(FilmRebateStyle.OFF)
            FilmRecipe(
                smartExposureEnabled = prefs.getBoolean("smart_exposure_v7", true),
                whiteBorderEnabled = prefs.getBoolean("white_border_enabled", false),
                whiteBorderExifEnabled = prefs.getBoolean("white_border_exif_enabled", false),
                rebateStyle = savedRebate,
                rebateEnabled = savedRebate != FilmRebateStyle.OFF
            )
        }
    )
    val recipe: StateFlow<FilmRecipe> = _recipe.asStateFlow()

    // Rangefinder Bright-Line Focal Frameline Mode
    private val _framelineEnabled = MutableStateFlow(
        prefs.getBoolean("frameline_enabled", false)
    )
    val framelineEnabled: StateFlow<Boolean> = _framelineEnabled.asStateFlow()

    private val _framelineFocalMm = MutableStateFlow(
        prefs.getInt("frameline_focal_mm", 40).coerceIn(24, 85)
    )
    val framelineFocalMm: StateFlow<Int> = _framelineFocalMm.asStateFlow()
    private var framelineFloatMm: Float = _framelineFocalMm.value.toFloat()

    // Studio-Grade Live Double Exposure State
    private val _doubleExposure = MutableStateFlow(DoubleExposureState())
    val doubleExposure: StateFlow<DoubleExposureState> = _doubleExposure.asStateFlow()

    private val _isBakingLut = MutableStateFlow(false)
    val isBakingLut: StateFlow<Boolean> = _isBakingLut.asStateFlow()

    private val _shutterFlashTick = MutableStateFlow(0L)
    val shutterFlashTick: StateFlow<Long> = _shutterFlashTick.asStateFlow()

    private val _focusPoint = MutableStateFlow<Offset?>(null)
    val focusPoint: StateFlow<Offset?> = _focusPoint.asStateFlow()

    private val _focalHudMm = MutableStateFlow<Int?>(null)
    val focalHudMm: StateFlow<Int?> = _focalHudMm.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val activeStock: StateFlow<FilmStock?> = combine(stocks, _recipe) { list, r ->
        list.firstOrNull { it.uid == r.stockUid } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val activePapers: StateFlow<List<PaperMedium>> = combine(activeStock, engineReady) { st, _ ->
        if (st == null) emptyList() else app.engineManager.papersFor(st)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var previewRenderer: FilmPreviewRenderer? = null
    private var lutBakeJob: Job? = null
    private var focusClearJob: Job? = null
    private var focalHudJob: Job? = null
    private var lensSwitchJob: Job? = null
    private var videoTickerJob: Job? = null
    private var timerCountdownJob: Job? = null

    val cameraController = Camera2Controller(application) { w, h ->
        previewRenderer?.setCameraBufferSize(w, h)
    }
    val hardwareState: StateFlow<CameraHardwareState> = cameraController.state

    val framelineCropFactor: StateFlow<Float> = combine(
        _framelineEnabled,
        _framelineFocalMm,
        hardwareState
    ) { enabled, targetMm, hw ->
        if (!enabled || hw.isFrontCamera) {
            1.0f
        } else {
            val baseMm = hw.availableLenses.firstOrNull { it.id == "main" }?.focalEqMm ?: 24
            (targetMm.toFloat() / baseMm.toFloat().coerceAtLeast(18f)).coerceIn(1.0f, 3.6f)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)

    init {
        cameraController.onLensHandoffReady = {
            previewRenderer?.notifyNewLensLive()
        }
        cameraController.setAutoExposureGuardEnabled(_recipe.value.smartExposureEnabled)
        viewModelScope.launch {
            engineReady.collect { ready ->
                if (ready) {
                    val current = activeStock.value
                    if (current != null) {
                        syncRendererUniforms(_recipe.value)
                        scheduleLutBake(immediate = true)
                    }
                }
            }
        }
    }

    fun attachRenderer(renderer: FilmPreviewRenderer) {
        previewRenderer = renderer
        renderer.setDisplayRotation(lastDisplayRotation)
        syncRendererUniforms(_recipe.value)
        cameraController.setAutoExposureGuardEnabled(_recipe.value.smartExposureEnabled)
        cameraController.setTargetVideoFps(if (_shootingMode.value == ShootingMode.VIDEO) _videoFrameRate.value.fps else 0)
        val de = _doubleExposure.value
        val stockIsOpenCam = activeStock.value?.engine == EngineType.OPEN_CAMERA
        cameraController.setRawStreamEnabled(
            !de.enabled && !stockIsOpenCam && _shootingMode.value != ShootingMode.VIDEO &&
                _recipe.value.captureMode == CapturePipelineMode.SPECTRAL_RAW
        )
        renderer.updateDoubleExposureParams(de.mode.shaderIndex, de.balance, de.flipFirstHorizontal)
        if (de.enabled && de.firstFramePath != null) {
            uploadGhostToRenderer(File(de.firstFramePath))
        } else {
            renderer.setDoubleExposureGhost(null)
        }
        if (engineReady.value) {
            scheduleLutBake(immediate = true)
        }
    }

    fun onHighlightMeterSample(clippedFraction: Float, brightFraction: Float, meanLuma: Float) {
        cameraController.onLiveHighlightMeterSample(clippedFraction, brightFraction, meanLuma)
    }

    fun onHistogramSample(data: LiveHistogramData) {
        _histogramData.value = data
    }

    fun toggleHistogramEnabled() {
        val next = !_histogramEnabled.value
        _histogramEnabled.value = next
        prefs.edit().putBoolean("histogram_enabled", next).apply()
        previewRenderer?.histogramEnabled = next
        if (!next) _histogramData.value = null
        showToast(if (next) "实时直方图已开启" else "实时直方图已关闭")
    }

    fun checkForUpdates() {
        if (_updateCheckState.value is UpdateCheckState.Checking) return
        _updateCheckState.value = UpdateCheckState.Checking
        viewModelScope.launch {
            _updateCheckState.value = AppUpdateChecker.checkLatestVersion()
        }
    }

    fun saveEditedJobPhoto(jobId: String, editedFile: File) {
        app.developQueue.saveEditedPhotoForJob(jobId, editedFile)
        showToast("已保存编辑成片并同步相册")
    }

    fun updateDisplayRotation(surfaceRotation: Int) {
        lastDisplayRotation = surfaceRotation
        cameraController.setDisplayRotation(surfaceRotation)
        previewRenderer?.setDisplayRotation(surfaceRotation)
        horizonSensor.setDisplayRotation(surfaceRotation)
    }

    // ---- v2.8.0: Onboarding, Favorites, Self-Timer, Horizon Level, Album Import, Recipe Share & Contact Sheet ----

    fun completeOnboarding() {
        _showOnboarding.value = false
        prefs.edit().putBoolean("onboarding_v28_done", true).apply()
    }

    fun replayOnboarding() {
        _screen.value = AppScreen.CAMERA
        _showOnboarding.value = true
    }

    fun toggleFavoriteStock(stockUid: String) {
        val cur = _favoriteStockUids.value
        val next = if (stockUid in cur) cur - stockUid else cur + stockUid
        _favoriteStockUids.value = next
        prefs.edit().putStringSet("favorite_stock_uids", next.toSet()).apply()
        val name = stocks.value.firstOrNull { it.uid == stockUid }?.name ?: "胶卷"
        showToast(if (stockUid in next) "已收藏「$name」★" else "已取消收藏「$name」")
    }

    fun setShutterTimer(option: ShutterTimerOption) {
        cancelShutterCountdown()
        _shutterTimer.value = option
        prefs.edit().putString("shutter_timer", option.name).apply()
        showToast(if (option == ShutterTimerOption.OFF) "定时自拍已关闭" else "定时自拍：${option.seconds} 秒")
    }

    fun cycleShutterTimer() {
        val entries = ShutterTimerOption.entries
        val next = entries[(entries.indexOf(_shutterTimer.value) + 1) % entries.size]
        setShutterTimer(next)
    }

    fun cancelShutterCountdown() {
        timerCountdownJob?.cancel()
        timerCountdownJob = null
        if (_timerCountdownRemaining.value > 0) {
            _timerCountdownRemaining.value = 0
        }
    }

    fun toggleHorizonLevel() {
        val next = !_horizonLevelEnabled.value
        _horizonLevelEnabled.value = next
        prefs.edit().putBoolean("horizon_level_enabled", next).apply()
        if (next) horizonSensor.start() else horizonSensor.stop()
        showToast(if (next) "电子水平仪已开启" else "电子水平仪已关闭")
    }

    fun toggleWhiteBorderExif() {
        val next = !_recipe.value.whiteBorderExifEnabled
        _recipe.value = _recipe.value.copy(
            whiteBorderExifEnabled = next,
            whiteBorderEnabled = if (next) true else _recipe.value.whiteBorderEnabled,
            rebateEnabled = if (next) false else _recipe.value.rebateEnabled,
            rebateStyle = if (next) FilmRebateStyle.OFF else _recipe.value.rebateStyle
        )
        prefs.edit()
            .putBoolean("white_border_exif_enabled", next)
            .putBoolean("white_border_enabled", _recipe.value.whiteBorderEnabled)
            .apply { if (next) putString("rebate_style", FilmRebateStyle.OFF.name) }
            .apply()
        showToast(if (next) "白框底部 EXIF 胶片铭牌已开启" else "白框底部铭牌已关闭")
    }

    fun applyImportedRecipeCode(rawText: String): Boolean {
        val decoded = RecipeShareCodec.decodeFromText(rawText, _recipe.value) ?: return false
        val targetStock = app.engineManager.getStockByUid(decoded.recipe.stockUid)
        val finalRecipe = if (targetStock != null) {
            decoded.recipe
        } else {
            val fallback = activeStock.value ?: return false
            decoded.recipe.copy(stockUid = fallback.uid, paperId = fallback.defaultPaperId)
        }
        _recipe.value = finalRecipe
        prefs.edit()
            .putBoolean("smart_exposure_v7", finalRecipe.smartExposureEnabled)
            .putBoolean("white_border_enabled", finalRecipe.whiteBorderEnabled)
            .putBoolean("white_border_exif_enabled", finalRecipe.whiteBorderExifEnabled)
            .putString("rebate_style", finalRecipe.rebateStyle.name)
            .apply()
        cameraController.setAutoExposureGuardEnabled(finalRecipe.smartExposureEnabled)
        refreshRawStreamFlag()
        syncRendererUniforms(finalRecipe, overrideStock = targetStock)
        scheduleLutBake(immediate = true)
        showToast("已导入配方：${targetStock?.name ?: decoded.label}")
        return true
    }

    fun importSingleAlbumPhoto(uri: Uri) {
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) { copySystemUriToRolls(uri) }
            if (copied == null) {
                showToast("读取系统相册照片失败")
                return@launch
            }
            val exifMap = withContext(Dispatchers.IO) { extractBasicExifFromFile(copied) }
            app.developQueue.enqueueCapture(
                sourceFile = copied,
                isRaw = false,
                recipe = currentRecipe,
                stock = stock,
                exifMap = exifMap
            )
            showToast("已导入照片 · 正在以「${stock.name}」冲洗")
        }
    }

    private fun extractBasicExifFromFile(file: File): Map<String, String> {
        val out = mutableMapOf<String, String>()
        runCatching {
            val exif = androidx.exifinterface.media.ExifInterface(file.absolutePath)
            exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)
                ?.toIntOrNull()?.takeIf { it in 10..600 }?.let { out["focal"] = "${it}mm" }
            exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER)
                ?.toDoubleOrNull()?.takeIf { it > 0.5 }?.let { out["aperture"] = "f/${"%.1f".format(it)}" }
            exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME)
                ?.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { exp ->
                    out["shutter"] = if (exp < 0.5) "1/${(1.0 / exp).roundToInt()}s" else "${"%.1f".format(exp)}s"
                }
            exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                ?.toIntOrNull()?.takeIf { it > 0 }?.let { out["iso"] = it.toString() }
        }
        if (out.isEmpty()) out["focal"] = "相册导入"
        return out
    }

    fun generateContactSheet(jobIds: List<String>) {
        val selected = developJobs.value.filter { it.id in jobIds && !it.isVideo }
        if (selected.size < 2) {
            showToast("请至少选择 2 张照片生成暗房印样")
            return
        }
        val currentRecipe = _recipe.value
        val rollNum = (developJobs.value.size / 36) + 1
        showToast("正在印制 ${selected.size} 格 35mm 暗房印样...")
        viewModelScope.launch {
            val outFile = File(app.developQueue.rollsDir, "CONTACT_${System.currentTimeMillis()}.jpg")
            val ok = withContext(Dispatchers.IO) {
                ContactSheetRenderer.generateContactSheetToFile(selected, outFile, rollNumber = rollNum)
            }
            if (ok) {
                app.developQueue.enqueueContactSheet(outFile, selected.size, currentRecipe)
                showToast("35mm 暗房印样已完成并存入系统相册")
            } else {
                showToast("生成印样失败，请确保所选照片已冲洗完成")
            }
        }
    }

    fun setShootingMode(mode: ShootingMode) {
        if (_isRecordingVideo.value) {
            stopVideoRecording()
        }
        if (_shootingMode.value == mode) return
        _shootingMode.value = mode
        if (mode != ShootingMode.PHOTO && _doubleExposure.value.enabled) {
            toggleDoubleExposureMode()
        }
        cameraController.setTargetVideoFps(if (mode == ShootingMode.VIDEO) _videoFrameRate.value.fps else 0)
        refreshRawStreamFlag()
        showToast(
            when (mode) {
                ShootingMode.PHOTO -> "照片模式"
                ShootingMode.LIVE_PHOTO -> "实况模式 · ${_livePhotoDurationSec.value}秒"
                ShootingMode.VIDEO -> "视频模式 · ${_videoResolution.value.label} ${_videoFrameRate.value.shortLabel}帧"
            }
        )
    }

    fun setLivePhotoDurationSec(seconds: Int) {
        if (_isCapturingLivePhoto.value) return
        val clamped = seconds.coerceIn(1, 6)
        if (_livePhotoDurationSec.value == clamped) return
        _livePhotoDurationSec.value = clamped
        prefs.edit().putInt("live_duration_sec", clamped).apply()
    }

    fun setVideoResolution(res: VideoResolution) {
        if (_isRecordingVideo.value) {
            showToast("请先结束当前录像再切换分辨率")
            return
        }
        _videoResolution.value = res
        prefs.edit().putString("video_resolution", res.name).apply()
        AppLogger.i(TAG, "Video spec -> ${res.label} ${_videoFrameRate.value.fps}fps")
        showToast("视频画质：${res.label} · ${_videoFrameRate.value.shortLabel}帧")
    }

    fun setVideoFrameRate(fps: VideoFrameRate) {
        if (_isRecordingVideo.value) {
            showToast("请先结束当前录像再切换帧率")
            return
        }
        _videoFrameRate.value = fps
        prefs.edit().putString("video_fps", fps.name).apply()
        if (_shootingMode.value == ShootingMode.VIDEO) {
            cameraController.setTargetVideoFps(fps.fps)
        }
        AppLogger.i(TAG, "Video spec -> ${_videoResolution.value.label} ${fps.fps}fps")
        showToast("视频画质：${_videoResolution.value.label} · ${fps.shortLabel}帧")
    }

    fun cycleVideoSpecQuick() {
        if (_isRecordingVideo.value) return
        val nextRes = when (_videoResolution.value) {
            VideoResolution.HD_720 -> VideoResolution.FHD_1080
            VideoResolution.FHD_1080 -> VideoResolution.UHD_4K
            VideoResolution.UHD_4K -> VideoResolution.HD_720
        }
        setVideoResolution(nextRes)
    }

    fun cycleVideoFpsQuick() {
        if (_isRecordingVideo.value) return
        val nextFps = when (_videoFrameRate.value) {
            VideoFrameRate.FPS_24 -> VideoFrameRate.FPS_30
            VideoFrameRate.FPS_30 -> VideoFrameRate.FPS_60
            VideoFrameRate.FPS_60 -> VideoFrameRate.FPS_24
        }
        setVideoFrameRate(nextFps)
    }

    private fun refreshRawStreamFlag() {
        val de = _doubleExposure.value
        val isOpenCam = activeStock.value?.engine == EngineType.OPEN_CAMERA
        val wantRaw = !de.enabled &&
            !isOpenCam &&
            _shootingMode.value != ShootingMode.VIDEO &&
            _recipe.value.captureMode == CapturePipelineMode.SPECTRAL_RAW
        cameraController.setRawStreamEnabled(wantRaw)
    }

    fun toggleLandscapeEnabled() {
        val next = !_landscapeEnabled.value
        _landscapeEnabled.value = next
        prefs.edit().putBoolean("landscape_enabled", next).apply()
        showToast(if (next) "横屏拍摄已开启" else "已锁定竖屏拍摄")
    }

    fun onSurfaceTextureReady(st: SurfaceTexture) {
        cameraController.attachSurfaceTexture(st)
    }

    fun startCamera() {
        cameraController.start()
        if (_horizonLevelEnabled.value) horizonSensor.start()
    }
    fun stopCamera() {
        cancelShutterCountdown()
        horizonSensor.stop()
        if (_isRecordingVideo.value) {
            stopVideoRecording()
        }
        cameraController.stop()
    }

    fun navigateTo(target: AppScreen) {
        if (target != AppScreen.CAMERA && _isRecordingVideo.value) {
            stopVideoRecording()
        }
        _screen.value = target
    }

    fun toggleUiStyle() {
        val next = if (_uiStyle.value == CameraUiStyle.SKEUOMORPHIC) {
            CameraUiStyle.RANGEFINDER
        } else {
            CameraUiStyle.SKEUOMORPHIC
        }
        _uiStyle.value = next
        prefs.edit().putString("ui_style", next.name).apply()
        showToast("已切换至${next.label}")
    }

    fun toggleSmartExposure() {
        val next = !_recipe.value.smartExposureEnabled
        val updated = _recipe.value.copy(smartExposureEnabled = next)
        _recipe.value = updated
        prefs.edit().putBoolean("smart_exposure_v7", next).apply()
        cameraController.setAutoExposureGuardEnabled(next)
        syncRendererUniforms(updated)
        showToast(if (next) "高光保护 A 已开启" else "高光保护 A 已关闭")
    }

    fun toggleWhiteBorder() {
        val next = !_recipe.value.whiteBorderEnabled
        _recipe.value = _recipe.value.copy(
            whiteBorderEnabled = next,
            rebateEnabled = if (next) false else _recipe.value.rebateEnabled,
            rebateStyle = if (next) FilmRebateStyle.OFF else _recipe.value.rebateStyle
        )
        prefs.edit()
            .putBoolean("white_border_enabled", next)
            .apply { if (next) putString("rebate_style", FilmRebateStyle.OFF.name) }
            .apply()
        showToast(if (next) "自动白框已开启" else "自动白框已关闭")
    }

    fun setRebateStyle(style: FilmRebateStyle) {
        val enabled = style != FilmRebateStyle.OFF
        _recipe.value = _recipe.value.copy(
            rebateStyle = style,
            rebateEnabled = enabled,
            whiteBorderEnabled = if (enabled) false else _recipe.value.whiteBorderEnabled
        )
        prefs.edit()
            .putString("rebate_style", style.name)
            .apply { if (enabled) putBoolean("white_border_enabled", false) }
            .apply()
        showToast(if (enabled) "胶片黑边：${style.label}" else "胶片黑边已关闭")
    }

    fun setShutterSoundProfile(profile: ShutterSoundProfile) {
        _shutterSoundProfile.value = profile
        MechanicalShutterSound.activeProfile = profile
        prefs.edit()
            .putString("shutter_sound_profile", profile.name)
            .putBoolean("shutter_sound", !profile.isSilent)
            .apply()
        if (!profile.isSilent) {
            MechanicalShutterSound.play(profile)
        }
        showToast("快门声音：${profile.label}")
    }

    // ---- Instant 0ms Live Kelvin White Balance & Tint ----

    fun setWarmth(warmth: Float) {
        val clamped = warmth.coerceIn(-1f, 1f)
        val next = _recipe.value.copy(warmth = clamped)
        _recipe.value = next
        previewRenderer?.updateKelvinWhiteBalance(next.warmth, next.tint)
    }

    fun setTint(tint: Float) {
        val clamped = tint.coerceIn(-1f, 1f)
        val next = _recipe.value.copy(tint = clamped)
        _recipe.value = next
        previewRenderer?.updateKelvinWhiteBalance(next.warmth, next.tint)
    }

    fun resetWhiteBalance() {
        val next = _recipe.value.copy(warmth = 0f, tint = 0f)
        _recipe.value = next
        previewRenderer?.updateKelvinWhiteBalance(0f, 0f)
    }

    // ---- Rangefinder Bright-Line Focal Frameline Controls ----

    fun baseWideFocalMm(): Int =
        hardwareState.value.availableLenses.firstOrNull { it.id == "main" }?.focalEqMm ?: 24

    fun toggleFramelineMode() {
        val hw = hardwareState.value
        if (hw.isFrontCamera && !_framelineEnabled.value) {
            showToast("焦段取景框仅支持后置镜头")
            return
        }
        val next = !_framelineEnabled.value
        _framelineEnabled.value = next
        prefs.edit().putBoolean("frameline_enabled", next).apply()
        if (next) {
            val baseMm = baseWideFocalMm()
            if (_framelineFocalMm.value <= baseMm + 1) {
                val initMm = if (baseMm < 35) 35 else 40
                _framelineFocalMm.value = initMm
                framelineFloatMm = initMm.toFloat()
                prefs.edit().putInt("frameline_focal_mm", initMm).apply()
            } else {
                framelineFloatMm = _framelineFocalMm.value.toFloat()
            }
            ensureMainWideBaseForFrameline()
            showToast("焦段取景框已开启 (${_framelineFocalMm.value}mm)")
        } else {
            showToast("焦段取景框已关闭")
        }
    }

    fun setFramelineFocalMm(mm: Int) {
        val baseMm = baseWideFocalMm()
        val clamped = mm.coerceIn(baseMm, 85)
        framelineFloatMm = clamped.toFloat()
        if (_framelineFocalMm.value != clamped) {
            _framelineFocalMm.value = clamped
            prefs.edit().putInt("frameline_focal_mm", clamped).apply()
        }
        if (!_framelineEnabled.value && !hardwareState.value.isFrontCamera) {
            _framelineEnabled.value = true
            prefs.edit().putBoolean("frameline_enabled", true).apply()
        }
        ensureMainWideBaseForFrameline()
    }

    fun onPinchZoom(scaleFactor: Float) {
        val hw = hardwareState.value
        if (_framelineEnabled.value && !hw.isFrontCamera) {
            val baseMm = baseWideFocalMm()
            framelineFloatMm = (framelineFloatMm * scaleFactor).coerceIn(baseMm.toFloat(), 85f)
            val rounded = framelineFloatMm.roundToInt().coerceIn(baseMm, 85)
            if (rounded != _framelineFocalMm.value) {
                _framelineFocalMm.value = rounded
                prefs.edit().putInt("frameline_focal_mm", rounded).apply()
            }
            ensureMainWideBaseForFrameline()
        } else {
            cameraController.setZoom(hw.zoomRatio * scaleFactor)
        }
    }

    private fun ensureMainWideBaseForFrameline() {
        val hw = hardwareState.value
        if (hw.isFrontCamera) return
        val mainLens = hw.availableLenses.firstOrNull { it.id == "main" }
        if (mainLens != null && (hw.activeLensId != mainLens.id || abs(hw.zoomRatio - 1.0f) > 0.02f)) {
            cameraController.selectLens(mainLens)
        }
    }

    // ---- Studio Double Exposure Controls ----

    fun toggleDoubleExposureMode() {
        val cur = _doubleExposure.value
        if (cur.enabled) {
            cleanupTempFirstFrame(cur)
            _doubleExposure.value = cur.copy(
                enabled = false,
                firstFramePath = null,
                firstFrameCropZoom = 1.0f,
                firstFrameFromGallery = false
            )
            refreshRawStreamFlag()
            previewRenderer?.setDoubleExposureGhost(null)
            showToast("双重曝光已关闭")
        } else {
            if (_shootingMode.value != ShootingMode.PHOTO) {
                _shootingMode.value = ShootingMode.PHOTO
                cameraController.setTargetVideoFps(0)
            }
            _doubleExposure.value = cur.copy(
                enabled = true,
                firstFramePath = null,
                firstFrameCropZoom = 1.0f,
                firstFrameFromGallery = false
            )
            cameraController.setRawStreamEnabled(false)
            previewRenderer?.setDoubleExposureGhost(null)
            previewRenderer?.updateDoubleExposureParams(cur.mode.shaderIndex, cur.balance, cur.flipFirstHorizontal)
            showToast("双重曝光已开启 · 拍第 1 张或从相册选图")
        }
    }

    fun setDoubleExposureMode(mode: DoubleExposureMode) {
        val next = _doubleExposure.value.copy(mode = mode)
        _doubleExposure.value = next
        previewRenderer?.updateDoubleExposureParams(next.mode.shaderIndex, next.balance, next.flipFirstHorizontal)
    }

    fun setDoubleExposureBalance(balance: Float) {
        val clamped = balance.coerceIn(0.15f, 0.85f)
        val next = _doubleExposure.value.copy(balance = clamped)
        _doubleExposure.value = next
        previewRenderer?.updateDoubleExposureParams(next.mode.shaderIndex, next.balance, next.flipFirstHorizontal)
    }

    fun toggleDoubleExposureFlipFirst() {
        val next = _doubleExposure.value.copy(flipFirstHorizontal = !_doubleExposure.value.flipFirstHorizontal)
        _doubleExposure.value = next
        previewRenderer?.updateDoubleExposureParams(next.mode.shaderIndex, next.balance, next.flipFirstHorizontal)
    }

    fun retakeDoubleExposureFirst() {
        val cur = _doubleExposure.value
        cleanupTempFirstFrame(cur)
        _doubleExposure.value = cur.copy(
            firstFramePath = null,
            firstFrameCropZoom = 1.0f,
            firstFrameFromGallery = false
        )
        previewRenderer?.setDoubleExposureGhost(null)
        showToast("已重置第 1 张，请重新拍摄或选图")
    }

    fun importSystemImageUri(uri: Uri, onImported: (File?) -> Unit) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { copySystemUriToRolls(uri) }
            onImported(saved)
        }
    }

    fun useSystemPhotoAsDoubleExposureFirst(uri: Uri) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { copySystemUriToRolls(uri) }
            if (file == null || !file.isFile) {
                showToast("读取相册照片失败，请重试")
                return@launch
            }
            val cur = _doubleExposure.value
            cleanupTempFirstFrame(cur)
            if (_shootingMode.value != ShootingMode.PHOTO) {
                _shootingMode.value = ShootingMode.PHOTO
                cameraController.setTargetVideoFps(0)
            }
            val next = cur.copy(
                enabled = true,
                firstFramePath = file.absolutePath,
                firstFrameCropZoom = 1.0f,
                firstFrameFromGallery = false
            )
            _doubleExposure.value = next
            cameraController.setRawStreamEnabled(false)
            previewRenderer?.updateDoubleExposureParams(next.mode.shaderIndex, next.balance, next.flipFirstHorizontal)
            uploadGhostToRenderer(file)
            _screen.value = AppScreen.CAMERA
            showToast("已载入底片①，对准画面拍第 2 张")
        }
    }

    fun useGalleryJobAsDoubleExposureFirst(job: DevelopJob) {
        if (job.isVideo) {
            showToast("视频暂不支持双重曝光")
            return
        }
        val pickPath = if (!job.isRaw && File(job.sourcePath).isFile) {
            job.sourcePath
        } else {
            job.outputPath ?: job.sourcePath
        }
        val file = File(pickPath)
        if (!file.isFile) {
            showToast("未找到底片文件")
            return
        }
        val cur = _doubleExposure.value
        cleanupTempFirstFrame(cur)
        if (_shootingMode.value != ShootingMode.PHOTO) {
            _shootingMode.value = ShootingMode.PHOTO
            cameraController.setTargetVideoFps(0)
        }
        val next = cur.copy(
            enabled = true,
            firstFramePath = file.absolutePath,
            firstFrameCropZoom = if (pickPath == job.sourcePath) job.digitalZoomCrop else 1.0f,
            firstFrameFromGallery = true
        )
        _doubleExposure.value = next
        cameraController.setRawStreamEnabled(false)
        previewRenderer?.updateDoubleExposureParams(next.mode.shaderIndex, next.balance, next.flipFirstHorizontal)
        uploadGhostToRenderer(file)
        _screen.value = AppScreen.CAMERA
        showToast("已载入底片①，对准画面拍第 2 张")
    }

    fun composeTwoAlbumPhotos(
        file1: File,
        file2: File,
        mode: DoubleExposureMode,
        balance: Float,
        flipFirstH: Boolean,
        flipSecondH: Boolean,
        customRecipe: FilmRecipe
    ) {
        val stock = app.engineManager.getStockByUid(customRecipe.stockUid) ?: activeStock.value ?: return
        viewModelScope.launch {
            val actualFile2 = if (flipSecondH) {
                withContext(Dispatchers.IO) {
                    val bmp = DoubleExposureEngine.decodeBitmapUpright(file2) ?: return@withContext file2
                    val m = Matrix().apply { postScale(-1f, 1f) }
                    val flipped = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                    if (flipped !== bmp) bmp.recycle()
                    val out = File(app.developQueue.rollsDir, "DE_F2_${System.currentTimeMillis()}.jpg")
                    try {
                        FileOutputStream(out).use { fos -> flipped.compress(Bitmap.CompressFormat.JPEG, 96, fos) }
                        out
                    } finally {
                        flipped.recycle()
                    }
                }
            } else file2

            app.developQueue.enqueueDoubleExposureCapture(
                firstSourceFile = file1,
                secondSourceFile = actualFile2,
                firstZoomCrop = 1.0f,
                secondZoomCrop = 1.0f,
                mode = mode,
                balance = balance,
                flipFirstH = flipFirstH,
                recipe = customRecipe,
                stock = stock,
                exifMap = mapOf("focal" to "双图工坊")
            )
            showToast("正在合成双图重曝 (${mode.label})")
            _screen.value = AppScreen.GALLERY
        }
    }

    private fun copySystemUriToRolls(uri: Uri): File? {
        return try {
            val dst = File(app.developQueue.rollsDir, "ALBUM_${System.currentTimeMillis()}_${(Math.random() * 9999).toInt()}.jpg")
            app.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dst).use { output ->
                    input.copyTo(output, bufferSize = 65536)
                }
            }
            if (dst.isFile && dst.length() > 100L) dst else null
        } catch (t: Throwable) {
            AppLogger.w(TAG, "copySystemUriToRolls failed", t)
            null
        }
    }

    private fun uploadGhostToRenderer(file: File) {
        viewModelScope.launch {
            val ghost = withContext(Dispatchers.IO) {
                DoubleExposureEngine.loadGhostPreviewBitmap(file, maxEdge = 1080)
            }
            if (ghost != null) {
                previewRenderer?.setDoubleExposureGhost(ghost)
                ghost.recycle()
            }
        }
    }

    private fun cleanupTempFirstFrame(state: DoubleExposureState) {
        val path = state.firstFramePath ?: return
        if (!state.firstFrameFromGallery) {
            val referenced = developJobs.value.any { it.sourcePath == path || it.secondSourcePath == path }
            if (!referenced) {
                runCatching { File(path).delete() }
            }
        }
    }

    // ---- Film Stock, Recipe & Presets ----

    fun selectStock(stock: FilmStock) {
        val papers = app.engineManager.papersFor(stock)
        val paperId = papers.firstOrNull { it.id == stock.defaultPaperId }?.id
            ?: papers.firstOrNull()?.id
            ?: stock.defaultPaperId
        val next = _recipe.value.copy(
            stockUid = stock.uid,
            paperId = paperId
        )
        _recipe.value = next
        refreshRawStreamFlag()
        syncRendererUniforms(next, overrideStock = stock)
        scheduleLutBake(immediate = true)
    }

    fun selectPaper(paperId: String) {
        val next = _recipe.value.copy(paperId = paperId)
        _recipe.value = next
        syncRendererUniforms(next)
        scheduleLutBake(immediate = true)
    }

    fun updateRecipe(transform: (FilmRecipe) -> FilmRecipe, rebakeLut: Boolean = false) {
        val next = transform(_recipe.value)
        _recipe.value = next
        prefs.edit()
            .putBoolean("smart_exposure_v7", next.smartExposureEnabled)
            .putBoolean("white_border_enabled", next.whiteBorderEnabled)
            .putBoolean("white_border_exif_enabled", next.whiteBorderExifEnabled)
            .apply()
        cameraController.setAutoExposureGuardEnabled(next.smartExposureEnabled)
        syncRendererUniforms(next)
        if (rebakeLut) {
            scheduleLutBake(immediate = false)
        }
    }

    fun saveCurrentPreset(name: String) {
        val stockName = activeStock.value?.name ?: "Film"
        val saved = app.presetRepository.savePreset(name, stockName, _recipe.value)
        showToast("已保存预设「${saved.name}」")
    }

    fun applyPreset(preset: CustomPreset) {
        _recipe.value = preset.recipe
        prefs.edit()
            .putBoolean("smart_exposure_v7", preset.recipe.smartExposureEnabled)
            .putBoolean("white_border_enabled", preset.recipe.whiteBorderEnabled)
            .apply()
        cameraController.setAutoExposureGuardEnabled(preset.recipe.smartExposureEnabled)
        refreshRawStreamFlag()
        syncRendererUniforms(preset.recipe)
        scheduleLutBake(immediate = true)
        showToast("已应用「${preset.name}」")
    }

    fun deletePreset(id: String) {
        app.presetRepository.deletePreset(id)
        showToast("已删除预设")
    }

    fun toggleCaptureMode() {
        val next = if (_recipe.value.captureMode == CapturePipelineMode.FAST_LUT) {
            CapturePipelineMode.SPECTRAL_RAW
        } else {
            CapturePipelineMode.FAST_LUT
        }
        _recipe.value = _recipe.value.copy(captureMode = next)
        refreshRawStreamFlag()
        showToast(
            if (next == CapturePipelineMode.SPECTRAL_RAW) "已开启 RAW 无损底片"
            else "已切换为 JPEG 快速直出"
        )
    }

    fun setGate(gate: FilmGate) {
        _recipe.value = _recipe.value.copy(gate = gate)
    }

    fun setEv(evStops: Float) {
        cameraController.setEvCompensation(evStops)
    }

    fun setManualExposure(enabled: Boolean, iso: Int? = null, shutterNs: Long? = null) {
        val hw = hardwareState.value
        cameraController.setManualExposure(
            enabled = enabled,
            iso = iso ?: hw.manualIso,
            shutterNs = shutterNs ?: hw.manualShutterNs
        )
    }

    fun selectLens(lens: CameraLensOption) {
        val hw = hardwareState.value
        val baseMm = baseWideFocalMm()
        if (_framelineEnabled.value && !hw.isFrontCamera) {
            if (lens.focalEqMm in baseMm..85) {
                setFramelineFocalMm(lens.focalEqMm)
                showToast("${lens.focalEqMm}mm 取景框")
                return
            } else {
                _framelineEnabled.value = false
                prefs.edit().putBoolean("frameline_enabled", false).apply()
            }
        }
        if (!hw.isFrontCamera && hw.activeLensId == lens.id) return

        val oldMm = hw.availableLenses.firstOrNull { it.id == hw.activeLensId }?.focalEqMm ?: baseMm
        _focalHudMm.value = lens.focalEqMm
        focalHudJob?.cancel()
        focalHudJob = viewModelScope.launch {
            delay(950L)
            _focalHudMm.value = null
        }

        lensSwitchJob?.cancel()
        if (cameraController.willLensRequireSessionSwitch(lens)) {
            previewRenderer?.startFocalBridgeTransition(oldMm, lens.focalEqMm)
            lensSwitchJob = viewModelScope.launch {
                // Single 16ms frame so GPU FBO grabs crisp outgoing snapshot before Camera2 closes session!
                delay(16L)
                cameraController.selectLens(lens)
            }
        } else {
            cameraController.selectLens(lens)
        }
    }

    fun setZoom(zoom: Float) = cameraController.setZoom(zoom)
    fun cycleFlash() {
        val next = cameraController.cycleFlash()
        showToast("闪光灯：${next.label}")
    }
    fun switchCamera() {
        previewRenderer?.startFocalBridgeTransition(24, 28)
        cameraController.switchCamera()
    }

    fun onTapFocus(normX: Float, normY: Float, pixelOffset: Offset) {
        cameraController.triggerTapFocus(normX, normY)
        _focusPoint.value = pixelOffset
        focusClearJob?.cancel()
        focusClearJob = viewModelScope.launch {
            delay(1100L)
            _focusPoint.value = null
        }
    }

    // ---- Master Shutter: Photo / Live Photo (实况) / Film Video (视频) ----

    fun captureShutter(hasAudioPermission: Boolean = false) {
        if (_timerCountdownRemaining.value > 0) {
            cancelShutterCountdown()
            showToast("已取消定时自拍")
            return
        }
        val timerSec = _shutterTimer.value.seconds
        if (timerSec > 0 && _shootingMode.value != ShootingMode.VIDEO) {
            if (hardwareState.value.isCapturing || _isCapturingLivePhoto.value) return
            timerCountdownJob?.cancel()
            timerCountdownJob = viewModelScope.launch {
                for (rem in timerSec downTo 1) {
                    _timerCountdownRemaining.value = rem
                    MechanicalShutterSound.playCountdownTick(isFinalSecond = rem == 1)
                    delay(1000L)
                }
                _timerCountdownRemaining.value = 0
                executeCaptureNow(hasAudioPermission)
            }
            return
        }
        executeCaptureNow(hasAudioPermission)
    }

    private fun executeCaptureNow(hasAudioPermission: Boolean) {
        when (_shootingMode.value) {
            ShootingMode.VIDEO -> {
                if (_isRecordingVideo.value) stopVideoRecording() else startVideoRecording(hasAudioPermission)
            }
            ShootingMode.LIVE_PHOTO -> captureLivePhoto(hasAudioPermission)
            ShootingMode.PHOTO -> captureStillPhoto()
        }
    }

    private fun computeCurrentOutputAspect(): Float {
        val gate = _recipe.value.gate
        val isLand = lastDisplayRotation == Surface.ROTATION_90 || lastDisplayRotation == Surface.ROTATION_270
        return when {
            gate == FilmGate.FULL -> if (isLand) 4f / 3f else 3f / 4f
            gate.isPanoramic -> gate.aspectW / gate.aspectH
            isLand -> maxOf(gate.aspectW, gate.aspectH) / minOf(gate.aspectW, gate.aspectH)
            else -> minOf(gate.aspectW, gate.aspectH) / maxOf(gate.aspectW, gate.aspectH)
        }
    }

    private fun startVideoRecording(hasAudioPermission: Boolean) {
        val renderer = previewRenderer ?: return
        if (_isRecordingVideo.value) return
        val res = _videoResolution.value
        val fps = _videoFrameRate.value
        val mp4File = File(app.developQueue.rollsDir, "VID_${System.currentTimeMillis()}.mp4")
        val flCrop = if (_framelineEnabled.value && !hardwareState.value.isFrontCamera) framelineCropFactor.value else 1.0f
        val ok = renderer.startGpuRecording(
            outputFile = mp4File,
            targetAspectRatio = computeCurrentOutputAspect(),
            cropFactor = flCrop,
            maxEdge = res.longEdgePx,
            bitrate = res.bitrateFor(fps),
            fps = fps.fps,
            enableAudio = hasAudioPermission
        )
        if (!ok) {
            showToast("录像启动失败，请尝试切换至 1080P 30帧")
            return
        }
        _isRecordingVideo.value = true
        _recordingElapsedMs.value = 0L
        videoTickerJob?.cancel()
        videoTickerJob = viewModelScope.launch {
            while (_isRecordingVideo.value) {
                _recordingElapsedMs.value = renderer.currentRecordingDurationMs()
                delay(100L)
            }
        }
        showToast("开始录像 · ${res.label} ${fps.shortLabel}帧")
    }

    private fun stopVideoRecording() {
        val renderer = previewRenderer ?: return
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        val specLabel = "${_videoResolution.value.label}·${_videoFrameRate.value.shortLabel}帧"
        videoTickerJob?.cancel()
        _isRecordingVideo.value = false
        renderer.stopGpuRecording { outFile, durationMs ->
            viewModelScope.launch {
                _recordingElapsedMs.value = 0L
                if (outFile != null && outFile.isFile && durationMs > 0L) {
                    app.developQueue.enqueueVideoRecording(outFile, durationMs, currentRecipe, stock, specLabel)
                    showToast("视频已保存 (${"%.1f".format(durationMs / 1000f)}s)")
                } else {
                    showToast("录制时间过短，未保存")
                }
            }
        }
    }

    private fun captureLivePhoto(hasAudioPermission: Boolean = false) {
        if (hardwareState.value.isCapturing || _isCapturingLivePhoto.value) return
        val renderer = previewRenderer ?: return
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        val flEnabled = _framelineEnabled.value && !hardwareState.value.isFrontCamera
        val flCrop = if (flEnabled) framelineCropFactor.value else 1.0f
        val flMm = _framelineFocalMm.value

        _isCapturingLivePhoto.value = true
        _livePhotoProgress.value = 0.05f
        MechanicalShutterSound.play()
        _shutterFlashTick.value = System.currentTimeMillis()

        // 1) Record 1.8s smooth 30fps GPU-filtered MP4 clip (with ambient audio if mic permission granted)
        val motionFile = File(app.developQueue.rollsDir, "LIVE_${System.currentTimeMillis()}.mp4")
        val recStarted = renderer.startGpuRecording(
            outputFile = motionFile,
            targetAspectRatio = computeCurrentOutputAspect(),
            cropFactor = flCrop,
            maxEdge = 1080,
            bitrate = 5_000_000,
            fps = 30,
            enableAudio = hasAudioPermission
        )

        // 2) Thread-safe handoff between Camera2 still capture & 1.8s MP4 clip completion
        val liveLock = Any()
        var createdJobId: String? = null
        var pendingMotionReady: File? = null
        var motionClipFailed = false

        // Use crisp full-resolution JPEG during Live Photo so the 30fps motion clip NEVER stutters!
        cameraController.capturePhoto(
            destDir = app.developQueue.rollsDir,
            preferRaw = false
        ) { captured ->
            if (captured == null) {
                showToast("实况拍摄未完成，请重试")
                return@capturePhoto
            }
            val totalCrop = (captured.digitalZoomCrop * flCrop).coerceIn(1.0f, 3.8f)
            val enrichedExif = if (flEnabled && flCrop > 1.02f) {
                captured.exifSummary + ("framelineMm" to flMm.toString())
            } else captured.exifSummary

            val readyMp4: File?
            val stillAwaiting: Boolean
            synchronized(liveLock) {
                readyMp4 = pendingMotionReady
                stillAwaiting = recStarted && readyMp4 == null && !motionClipFailed
            }

            val job = app.developQueue.enqueueCapture(
                sourceFile = captured.file,
                isRaw = captured.isRaw,
                recipe = currentRecipe,
                stock = stock,
                exifMap = enrichedExif,
                digitalZoomCrop = totalCrop,
                captureUserEv = captured.userEvStops,
                captureAutoBiasEv = captured.autoBiasEv,
                wasFlashFired = captured.wasFlashFired,
                originalPreviewPath = null,
                motionVideoPath = readyMp4?.absolutePath,
                awaitingMotionVideo = stillAwaiting
            )
            var lateMp4: File? = null
            var lateFailed = false
            synchronized(liveLock) {
                createdJobId = job.id
                if (readyMp4 == null && pendingMotionReady != null) {
                    lateMp4 = pendingMotionReady
                } else if (stillAwaiting && motionClipFailed) {
                    lateFailed = true
                }
            }
            lateMp4?.let { app.developQueue.attachMotionVideoToJob(job.id, it) }
            if (lateFailed) app.developQueue.cancelPendingMotionVideo(job.id)
        }

        // 3) Drive user-selected 1s–6s Live Photo sweep ring and deliver completed MP4 cleanly into DevelopQueue
        val targetLiveDurationMs = (_livePhotoDurationSec.value.coerceIn(1, 6)) * 1000L
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            while (true) {
                val dt = System.currentTimeMillis() - t0
                _livePhotoProgress.value = (dt.toFloat() / targetLiveDurationMs.toFloat()).coerceIn(0f, 1f)
                if (dt >= targetLiveDurationMs) break
                delay(40L)
            }
            if (recStarted) {
                renderer.stopGpuRecording { outMp4, dur ->
                    viewModelScope.launch {
                        _isCapturingLivePhoto.value = false
                        _livePhotoProgress.value = 0f
                        val jid: String?
                        synchronized(liveLock) {
                            jid = createdJobId
                            if (outMp4 != null && outMp4.isFile && dur > 0L) {
                                pendingMotionReady = outMp4
                            } else {
                                motionClipFailed = true
                            }
                        }
                        if (outMp4 != null && outMp4.isFile && dur > 0L) {
                            if (jid != null) {
                                app.developQueue.attachMotionVideoToJob(jid, outMp4, dur)
                            }
                            showToast("实况拍摄完成，正在写入系统相册")
                        } else {
                            if (jid != null) {
                                app.developQueue.cancelPendingMotionVideo(jid)
                            }
                            AppLogger.w(TAG, "Live Photo motion clip failed or too short (dur=$dur)")
                        }
                    }
                }
            } else {
                val jid: String?
                synchronized(liveLock) {
                    motionClipFailed = true
                    jid = createdJobId
                }
                _isCapturingLivePhoto.value = false
                _livePhotoProgress.value = 0f
                jid?.let { app.developQueue.cancelPendingMotionVideo(it) }
            }
        }
    }

    private fun captureStillPhoto() {
        if (hardwareState.value.isCapturing) return
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        val de = _doubleExposure.value
        val flEnabled = _framelineEnabled.value && !hardwareState.value.isFrontCamera
        val flCrop = if (flEnabled) framelineCropFactor.value else 1.0f
        val flMm = _framelineFocalMm.value

        val preferRaw = !de.enabled &&
            stock.engine != EngineType.OPEN_CAMERA &&
            currentRecipe.captureMode == CapturePipelineMode.SPECTRAL_RAW

        MechanicalShutterSound.play()
        _shutterFlashTick.value = System.currentTimeMillis()

        var rawOrigFile: File? = null
        var createdRawJobId: String? = null
        if (preferRaw) {
            captureRawOriginalSnapshotAsync { saved ->
                rawOrigFile = saved
                val jid = createdRawJobId
                if (saved != null && jid != null) {
                    app.developQueue.attachOriginalPreviewToJob(jid, saved)
                }
            }
        }

        cameraController.capturePhoto(
            destDir = app.developQueue.rollsDir,
            preferRaw = preferRaw
        ) { captured ->
            if (captured == null) {
                showToast("拍摄未完成，请重试")
                return@capturePhoto
            }

            val totalCrop = (captured.digitalZoomCrop * flCrop).coerceIn(1.0f, 3.8f)
            val enrichedExif = if (flEnabled && flCrop > 1.02f) {
                captured.exifSummary + ("framelineMm" to flMm.toString())
            } else {
                captured.exifSummary
            }

            if (de.enabled && !de.hasFirstFrame) {
                _doubleExposure.value = de.copy(
                    firstFramePath = captured.file.absolutePath,
                    firstFrameCropZoom = totalCrop,
                    firstFrameFromGallery = false
                )
                previewRenderer?.updateDoubleExposureParams(de.mode.shaderIndex, de.balance, de.flipFirstHorizontal)
                uploadGhostToRenderer(captured.file)
                showToast("已拍第 1 张，对准叠影拍第 2 张")
                return@capturePhoto
            }

            if (de.enabled && de.hasFirstFrame) {
                val firstFile = File(de.firstFramePath!!)
                app.developQueue.enqueueDoubleExposureCapture(
                    firstSourceFile = firstFile,
                    secondSourceFile = captured.file,
                    firstZoomCrop = de.firstFrameCropZoom,
                    secondZoomCrop = totalCrop,
                    mode = de.mode,
                    balance = de.balance,
                    flipFirstH = de.flipFirstHorizontal,
                    recipe = currentRecipe,
                    stock = stock,
                    exifMap = enrichedExif,
                    captureUserEv = captured.userEvStops,
                    captureAutoBiasEv = captured.autoBiasEv,
                    wasFlashFired = captured.wasFlashFired
                )
                _doubleExposure.value = de.copy(
                    firstFramePath = null,
                    firstFrameCropZoom = 1.0f,
                    firstFrameFromGallery = false
                )
                previewRenderer?.setDoubleExposureGhost(null)
                showToast("双重曝光 (${de.mode.label}) 冲洗中")
                return@capturePhoto
            }

            val job = app.developQueue.enqueueCapture(
                sourceFile = captured.file,
                isRaw = captured.isRaw,
                recipe = currentRecipe,
                stock = stock,
                exifMap = enrichedExif,
                digitalZoomCrop = totalCrop,
                captureUserEv = captured.userEvStops,
                captureAutoBiasEv = captured.autoBiasEv,
                wasFlashFired = captured.wasFlashFired,
                originalPreviewPath = if (captured.isRaw) rawOrigFile?.absolutePath else null
            )
            if (captured.isRaw) {
                createdRawJobId = job.id
                rawOrigFile?.let { app.developQueue.attachOriginalPreviewToJob(job.id, it) }
            }
            val tag = when {
                flEnabled && flCrop > 1.02f -> "${flMm}mm 成片冲洗中"
                stock.engine == EngineType.OPEN_CAMERA -> "${stock.name} · 保存中"
                captured.isRaw -> "RAW 底片冲洗中"
                else -> "成片冲洗中"
            }
            showToast(tag)
        }
    }

    private fun captureRawOriginalSnapshotAsync(onSaved: (File?) -> Unit) {
        val renderer = previewRenderer ?: run { onSaved(null); return }
        renderer.captureUngradedRawSnapshot { bmp ->
            if (bmp == null) {
                onSaved(null)
                return@captureUngradedRawSnapshot
            }
            viewModelScope.launch(Dispatchers.IO) {
                val out = File(app.developQueue.rollsDir, "ORIG_${System.currentTimeMillis()}.jpg")
                val ok = try {
                    FileOutputStream(out).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos) }
                    out.isFile && out.length() > 100L
                } catch (_: Throwable) {
                    false
                } finally {
                    runCatching { if (!bmp.isRecycled) bmp.recycle() }
                }
                onSaved(if (ok) out else null)
            }
        }
    }

    fun redevelopJob(jobId: String, newRecipe: FilmRecipe) {
        val stock = app.engineManager.getStockByUid(newRecipe.stockUid) ?: activeStock.value ?: return
        app.developQueue.redevelopJob(jobId, newRecipe, stock)
        showToast("已重新冲洗：${stock.name}")
    }

    fun redevelopDoubleExposureJob(
        jobId: String,
        newRecipe: FilmRecipe,
        mode: DoubleExposureMode,
        balance: Float,
        flipFirstH: Boolean
    ) {
        val stock = app.engineManager.getStockByUid(newRecipe.stockUid) ?: activeStock.value ?: return
        app.developQueue.redevelopDoubleExposureJob(jobId, newRecipe, stock, mode, balance, flipFirstH)
        showToast("正在以「${mode.label}」重新合成")
    }

    fun deleteJob(jobId: String) {
        app.developQueue.deleteJob(jobId)
    }

    fun papersForStock(stock: FilmStock): List<PaperMedium> = app.engineManager.papersFor(stock)

    private fun showToast(msg: String) {
        _toastMessage.value = msg
        viewModelScope.launch {
            delay(2100L)
            if (_toastMessage.value == msg) _toastMessage.value = null
        }
    }

    private fun syncRendererUniforms(r: FilmRecipe, overrideStock: FilmStock? = null) {
        val st = overrideStock ?: activeStock.value
        val opt = OpenDrtCameraEngine.liveOpticalParams(st, r)
        previewRenderer?.apply {
            filmStrength = r.filmStrength
            grainAmount = r.grainAmount
            halationAmount = r.halationAmount
            highlightMeterEnabled = r.smartExposureEnabled
            histogramEnabled = _histogramEnabled.value
            smartDrAmount = if (r.smartExposureEnabled) {
                when (r.dynamicRangeLevel) {
                    DynamicRangeLevel.STANDARD -> 0.55f
                    DynamicRangeLevel.STRONG -> 0.85f
                    DynamicRangeLevel.EXTREME -> 1.0f
                }
            } else 0f
            updateKelvinWhiteBalance(r.warmth, r.tint)
            updateLiveOptics(opt[0], opt[1], opt[2], opt[3], opt[4])
        }
    }

    private fun scheduleLutBake(immediate: Boolean) {
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        lutBakeJob?.cancel()
        lutBakeJob = viewModelScope.launch {
            if (!immediate) delay(160L)
            _isBakingLut.value = true
            try {
                val lut = app.lutBaker.getOrBakeLut(currentRecipe, stock)
                previewRenderer?.updateLut(lut)
            } finally {
                _isBakingLut.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cancelShutterCountdown()
        horizonSensor.stop()
        cleanupTempFirstFrame(_doubleExposure.value)
        cameraController.release()
    }
}
