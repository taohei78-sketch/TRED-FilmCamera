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
import app.spektracam.BuildConfig
import app.spektracam.SpektraCamApp
import app.spektracam.audio.MechanicalShutterSound
import app.spektracam.camera.Camera2Controller
import app.spektracam.camera.CameraHardwareState
import app.spektracam.camera.HorizonLevelSensor
import app.spektracam.camera.HorizonLevelState
import app.spektracam.camera.LocationTagHelper
import app.spektracam.engine.ContactSheetRenderer
import app.spektracam.engine.CustomLutEngine
import app.spektracam.engine.DoubleExposureEngine
import app.spektracam.engine.OpenDrtCameraEngine
import app.spektracam.engine.RecipeShareCodec
import app.spektracam.gl.FilmPreviewRenderer
import app.spektracam.gl.FilmVideoRecorder
import app.spektracam.gl.LiveHistogramData
import app.spektracam.model.AppleStylePreset
import app.spektracam.model.CameraLensOption
import app.spektracam.model.CameraUiStyle
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.CustomPreset
import app.spektracam.model.DateStampStyle
import app.spektracam.model.DevelopJob
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.DoubleExposureState
import app.spektracam.model.DynamicRangeLevel
import app.spektracam.model.EngineType
import app.spektracam.model.FilmCatalogMemory
import app.spektracam.model.FilmCategory
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRebateStyle
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import app.spektracam.model.ShootingMode
import app.spektracam.model.ShutterSoundProfile
import app.spektracam.model.ShutterTimerOption
import app.spektracam.model.TiltShiftMode
import app.spektracam.model.VideoBitratePreset
import app.spektracam.model.VideoCodecFormat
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
    CHANGELOG,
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

    private val _shootingMode = MutableStateFlow(
        runCatching {
            ShootingMode.valueOf(prefs.getString("shooting_mode", ShootingMode.PHOTO.name)!!)
        }.getOrDefault(ShootingMode.PHOTO)
    )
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

    private val _videoBitratePreset = MutableStateFlow(
        runCatching {
            VideoBitratePreset.valueOf(prefs.getString("video_bitrate_preset", VideoBitratePreset.MAX.name)!!)
        }.getOrDefault(VideoBitratePreset.MAX)
    )
    val videoBitratePreset: StateFlow<VideoBitratePreset> = _videoBitratePreset.asStateFlow()

    private val _videoCustomBitrateMbps = MutableStateFlow(
        prefs.getInt("video_custom_bitrate_mbps", 60).coerceIn(10, 150)
    )
    val videoCustomBitrateMbps: StateFlow<Int> = _videoCustomBitrateMbps.asStateFlow()

    private val _videoCodecFormat = MutableStateFlow(
        runCatching {
            val saved = prefs.getString("video_codec_format", null)
            if (saved != null) VideoCodecFormat.valueOf(saved)
            else if (FilmVideoRecorder.isHardwareHevcSupported()) VideoCodecFormat.HEVC
            else VideoCodecFormat.AVC
        }.getOrDefault(VideoCodecFormat.HEVC)
    )
    val videoCodecFormat: StateFlow<VideoCodecFormat> = _videoCodecFormat.asStateFlow()

    private val _maxHardwareVideoBitrateMbps = MutableStateFlow(
        FilmVideoRecorder.queryMaxHardwareBitrateMbps(_videoCodecFormat.value)
    )
    val maxHardwareVideoBitrateMbps: StateFlow<Int> = _maxHardwareVideoBitrateMbps.asStateFlow()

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

    // v2.9.0+: Automatic One-Time "What's New" Modal when upgrading to a newer version
    private val _showWhatsNew = MutableStateFlow(
        prefs.getInt("last_seen_changelog_code", 0) < BuildConfig.VERSION_CODE
    )
    val showWhatsNew: StateFlow<Boolean> = _showWhatsNew.asStateFlow()

    // v2.8.0: Starred / Favorite Film Stocks (persisted)
    private val _favoriteStockUids = MutableStateFlow(
        prefs.getStringSet("favorite_stock_uids", emptySet())?.toSet() ?: emptySet()
    )
    val favoriteStockUids: StateFlow<Set<String>> = _favoriteStockUids.asStateFlow()

    // Frequently & recently used film stocks (persisted MRU + frequency counts)
    private val _recentStockUids = MutableStateFlow(loadRecentStockUids())
    val recentStockUids: StateFlow<List<String>> = _recentStockUids.asStateFlow()

    // Persisted Film Catalog tab & filter memory so reopening NEVER resets back to "Featured"
    private val _catalogMemory = MutableStateFlow(loadCatalogMemory())
    val catalogMemory: StateFlow<FilmCatalogMemory> = _catalogMemory.asStateFlow()

    private fun loadRecentStockUids(): List<String> {
        val raw = prefs.getString("recent_stock_uids", "").orEmpty()
        val parsed = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(16)
        val savedActive = prefs.getString("stock_uid", null)?.takeIf { it.isNotBlank() }
        return if (savedActive != null && savedActive !in parsed) {
            (listOf(savedActive) + parsed).take(16)
        } else parsed
    }

    private fun loadStockUsageCounts(): MutableMap<String, Int> {
        val map = mutableMapOf<String, Int>()
        val raw = prefs.getString("stock_usage_counts", "").orEmpty()
        raw.split(';').forEach { entry ->
            val sep = entry.indexOf('=')
            if (sep > 0 && sep < entry.length - 1) {
                val uid = entry.substring(0, sep).trim()
                val cnt = entry.substring(sep + 1).trim().toIntOrNull() ?: 0
                if (uid.isNotEmpty() && cnt > 0) map[uid] = cnt
            }
        }
        return map
    }

    private fun recordStockUsage(stockUid: String) {
        if (stockUid.isBlank()) return
        val counts = loadStockUsageCounts()
        counts[stockUid] = (counts[stockUid] ?: 0) + 1
        // Keep MRU head as active stock, followed by most-frequently/recently used rolls
        val cur = _recentStockUids.value.filter { it != stockUid }
        val combined = (listOf(stockUid) + cur).distinct().take(16)
        val ordered = listOf(combined.first()) + combined.drop(1).sortedWith(
            compareByDescending<String> { counts[it] ?: 0 }
                .thenBy { combined.indexOf(it) }
        )
        _recentStockUids.value = ordered
        val countsStr = counts.entries
            .sortedByDescending { it.value }
            .take(40)
            .joinToString(";") { "${it.key}=${it.value}" }
        prefs.edit()
            .putString("recent_stock_uids", ordered.joinToString(","))
            .putString("stock_usage_counts", countsStr)
            .apply()
    }

    private fun loadCatalogMemory(): FilmCatalogMemory {
        val hasVisited = prefs.getBoolean("catalog_mem_visited", false)
        val engRaw = prefs.getString("catalog_mem_engine", "").orEmpty()
        val eng = if (engRaw.isBlank()) null else runCatching { EngineType.valueOf(engRaw) }.getOrNull()
        val catRaw = prefs.getString("catalog_mem_category", FilmCategory.RECOMMENDED.name)
            ?: FilmCategory.RECOMMENDED.name
        val cat = runCatching { FilmCategory.valueOf(catRaw) }.getOrDefault(FilmCategory.RECOMMENDED)
        val favOnly = prefs.getBoolean("catalog_mem_fav_only", false)
        val recOnly = prefs.getBoolean("catalog_mem_rec_only", false)
        return FilmCatalogMemory(
            engineFilter = eng,
            categoryFilter = cat,
            favoritesOnly = favOnly,
            recentsOnly = recOnly,
            hasUserVisited = hasVisited
        )
    }

    fun updateCatalogMemory(memory: FilmCatalogMemory) {
        val next = memory.copy(hasUserVisited = true)
        _catalogMemory.value = next
        prefs.edit()
            .putBoolean("catalog_mem_visited", true)
            .putString("catalog_mem_engine", next.engineFilter?.name ?: "")
            .putString("catalog_mem_category", next.categoryFilter.name)
            .putBoolean("catalog_mem_fav_only", next.favoritesOnly)
            .putBoolean("catalog_mem_rec_only", next.recentsOnly)
            .apply()
    }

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

    // Privacy-first optional GPS location tagging for photos & videos (OFF by default)
    private val locationHelper = LocationTagHelper(application)
    private val _locationTagEnabled = MutableStateFlow(
        prefs.getBoolean("location_tag_enabled", false) && locationHelper.hasLocationPermission()
    )
    val locationTagEnabled: StateFlow<Boolean> = _locationTagEnabled.asStateFlow()

    // Persisted Rule-of-Thirds Composition Grid (survives app kill/restart)
    private val _gridEnabled = MutableStateFlow(
        prefs.getBoolean("grid_enabled", false)
    )
    val gridEnabled: StateFlow<Boolean> = _gridEnabled.asStateFlow()

    // Live Half-Screen Split Compare (Left: Original / Right: Film Look)
    private val _splitCompareEnabled = MutableStateFlow(
        prefs.getBoolean("split_compare_enabled", false)
    )
    val splitCompareEnabled: StateFlow<Boolean> = _splitCompareEnabled.asStateFlow()

    private val _splitComparePosition = MutableStateFlow(0.50f)
    val splitComparePosition: StateFlow<Float> = _splitComparePosition.asStateFlow()

    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    private var lastDisplayRotation: Int = Surface.ROTATION_0

    private val _recipe = MutableStateFlow(loadPersistedRecipe())
    val recipe: StateFlow<FilmRecipe> = _recipe.asStateFlow()

    private fun loadPersistedRecipe(): FilmRecipe {
        val savedRebate = runCatching {
            FilmRebateStyle.valueOf(prefs.getString("rebate_style", FilmRebateStyle.OFF.name)!!)
        }.getOrDefault(FilmRebateStyle.OFF)
        val whiteBorder = if (savedRebate != FilmRebateStyle.OFF) {
            false
        } else {
            prefs.getBoolean("white_border_enabled", false)
        }
        val savedGate = runCatching {
            FilmGate.valueOf(prefs.getString("film_gate", FilmGate.GATE_135.name)!!)
        }.getOrDefault(FilmGate.GATE_135)
        val savedDateStamp = runCatching {
            DateStampStyle.valueOf(prefs.getString("date_stamp_style", DateStampStyle.OFF.name)!!)
        }.getOrDefault(DateStampStyle.OFF)
        val savedCaptureMode = runCatching {
            CapturePipelineMode.valueOf(prefs.getString("capture_mode", CapturePipelineMode.SPECTRAL_RAW.name)!!)
        }.getOrDefault(CapturePipelineMode.SPECTRAL_RAW)
        val savedDr = runCatching {
            DynamicRangeLevel.valueOf(prefs.getString("dynamic_range_level", DynamicRangeLevel.STANDARD.name)!!)
        }.getOrDefault(DynamicRangeLevel.STANDARD)
        val savedTiltShift = runCatching {
            TiltShiftMode.valueOf(prefs.getString("tilt_shift_mode", TiltShiftMode.OFF.name)!!)
        }.getOrDefault(TiltShiftMode.OFF)
        val savedApplePreset = runCatching {
            AppleStylePreset.valueOf(prefs.getString("apple_style_preset", AppleStylePreset.STANDARD.name)!!)
        }.getOrDefault(AppleStylePreset.STANDARD)
        return FilmRecipe(
            stockUid = prefs.getString("stock_uid", "spk:cinestill_800t") ?: "spk:cinestill_800t",
            paperId = prefs.getString("paper_id", "kodak_2383") ?: "kodak_2383",
            exposureEv = prefs.getFloat("recipe_exposure_ev", 0f).coerceIn(-2f, 2f),
            warmth = prefs.getFloat("recipe_warmth", 0f).coerceIn(-1f, 1f),
            tint = prefs.getFloat("recipe_tint", 0f).coerceIn(-1f, 1f),
            grainAmount = prefs.getFloat("recipe_grain", 0.45f).coerceIn(0f, 1f),
            halationAmount = prefs.getFloat("recipe_halation", 0.25f).coerceIn(0f, 1f),
            filmStrength = prefs.getFloat("recipe_strength", 1.0f).coerceIn(0f, 1f),
            gate = savedGate,
            rebateStyle = savedRebate,
            rebateEnabled = savedRebate != FilmRebateStyle.OFF,
            whiteBorderEnabled = whiteBorder,
            whiteBorderExifEnabled = prefs.getBoolean("white_border_exif_enabled", false),
            whiteBorderSignature = prefs.getString("white_border_signature", "") ?: "",
            whiteBorderExifMask = prefs.getInt("white_border_exif_mask", FilmRecipe.EXIF_PLATE_DEFAULT),
            dateStampStyle = savedDateStamp,
            captureMode = savedCaptureMode,
            smartExposureEnabled = prefs.getBoolean("smart_exposure_v7", true),
            dynamicRangeLevel = savedDr,
            tiltShiftMode = savedTiltShift,
            tiltShiftCenter = prefs.getFloat("tilt_shift_center", 0.50f).coerceIn(0.15f, 0.85f),
            tiltShiftBandWidth = prefs.getFloat("tilt_shift_width", 0.22f).coerceIn(0.08f, 0.42f),
            tiltShiftBlur = prefs.getFloat("tilt_shift_blur", 0.72f).coerceIn(0.25f, 1.0f),
            appleStylePreset = savedApplePreset,
            appleTone = prefs.getFloat("apple_tone", 0f).coerceIn(-1f, 1f),
            appleColor = prefs.getFloat("apple_color", 0f).coerceIn(-1f, 1f),
            applePalette = run {
                val raw = prefs.getFloat("apple_palette", 0f).coerceIn(0f, 1f)
                val savedT = prefs.getFloat("apple_tone", 0f)
                val savedC = prefs.getFloat("apple_color", 0f)
                if (savedApplePreset == AppleStylePreset.STANDARD &&
                    abs(savedT) < 0.01f && abs(savedC) < 0.01f &&
                    !prefs.getBoolean("apple_palette_v2", false)
                ) 0f else raw
            }
        )
    }

    private fun persistRecipe(r: FilmRecipe) {
        val activeRebate = r.activeRebateStyle
        prefs.edit()
            .putString("stock_uid", r.stockUid)
            .putString("paper_id", r.paperId)
            .putFloat("recipe_exposure_ev", r.exposureEv)
            .putFloat("recipe_warmth", r.warmth)
            .putFloat("recipe_tint", r.tint)
            .putFloat("recipe_grain", r.grainAmount)
            .putFloat("recipe_halation", r.halationAmount)
            .putFloat("recipe_strength", r.filmStrength)
            .putString("film_gate", r.gate.name)
            .putString("rebate_style", activeRebate.name)
            .putBoolean("white_border_enabled", r.whiteBorderEnabled)
            .putBoolean("white_border_exif_enabled", r.whiteBorderExifEnabled)
            .putString("white_border_signature", r.whiteBorderSignature)
            .putInt("white_border_exif_mask", r.whiteBorderExifMask)
            .putString("date_stamp_style", r.dateStampStyle.name)
            .putString("capture_mode", r.captureMode.name)
            .putBoolean("smart_exposure_v7", r.smartExposureEnabled)
            .putString("dynamic_range_level", r.dynamicRangeLevel.name)
            .putString("tilt_shift_mode", r.tiltShiftMode.name)
            .putFloat("tilt_shift_center", r.tiltShiftCenter)
            .putFloat("tilt_shift_width", r.tiltShiftBandWidth)
            .putFloat("tilt_shift_blur", r.tiltShiftBlur)
            .putString("apple_style_preset", r.appleStylePreset.name)
            .putFloat("apple_tone", r.appleTone)
            .putFloat("apple_color", r.appleColor)
            .putFloat("apple_palette", r.applePalette)
            .apply()
    }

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
    private var modeSwitchJob: Job? = null
    private var continuousFocalSettleJob: Job? = null
    private var videoTickerJob: Job? = null
    private var timerCountdownJob: Job? = null

    val cameraController = Camera2Controller(application) { w, h ->
        previewRenderer?.setDeferredCameraBufferSize(w, h)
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
                    val list = stocks.value
                    val current = list.firstOrNull { it.uid == _recipe.value.stockUid } ?: list.firstOrNull()
                    if (current != null) {
                        if (current.uid != _recipe.value.stockUid) {
                            val fixed = _recipe.value.copy(stockUid = current.uid, paperId = current.defaultPaperId)
                            _recipe.value = fixed
                            persistRecipe(fixed)
                        }
                        refreshRawStreamFlag()
                        syncRendererUniforms(_recipe.value, overrideStock = current)
                        scheduleLutBake(immediate = true)
                    }
                }
            }
        }
    }

    fun attachRenderer(renderer: FilmPreviewRenderer) {
        previewRenderer = renderer
        renderer.setDisplayRotation(lastDisplayRotation)
        renderer.histogramEnabled = _histogramEnabled.value
        syncSplitCompareToRenderer()
        syncRendererUniforms(_recipe.value)
        cameraController.setAutoExposureGuardEnabled(_recipe.value.smartExposureEnabled)
        syncVideoModeConfigToCamera()
        val de = _doubleExposure.value
        val stockIsOpenCam = activeStock.value?.engine?.isDirectDigital == true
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
        showToast(if (next) "Live histogram on" else "Live histogram off")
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
        showToast("Edited photo saved and synced to gallery")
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

    fun dismissWhatsNew() {
        _showWhatsNew.value = false
        prefs.edit().putInt("last_seen_changelog_code", BuildConfig.VERSION_CODE).apply()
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
        val name = stocks.value.firstOrNull { it.uid == stockUid }?.name ?: "Film"
        showToast(if (stockUid in next) "Added “$name” to favorites ★" else "Removed “$name” from favorites")
    }

    fun setShutterTimer(option: ShutterTimerOption) {
        cancelShutterCountdown()
        _shutterTimer.value = option
        prefs.edit().putString("shutter_timer", option.name).apply()
        showToast(if (option == ShutterTimerOption.OFF) "Self-timer off" else "Self-timer: ${option.seconds}s")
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
        showToast(if (next) "Electronic level on" else "Electronic level off")
    }

    fun toggleGridEnabled() {
        val next = !_gridEnabled.value
        _gridEnabled.value = next
        prefs.edit().putBoolean("grid_enabled", next).apply()
        showToast(if (next) "Composition grid on" else "Composition grid off")
    }

    private var lastSplitStageFrac: Float = 0.50f

    private fun syncSplitCompareToRenderer() {
        val effective = _splitCompareEnabled.value && !_doubleExposure.value.enabled
        previewRenderer?.updateSplitCompare(effective, lastSplitStageFrac)
    }

    fun toggleSplitCompare() {
        val next = !_splitCompareEnabled.value
        _splitCompareEnabled.value = next
        prefs.edit().putBoolean("split_compare_enabled", next).apply()
        syncSplitCompareToRenderer()
        showToast(if (next) "Split compare on (original left / film right)" else "Split compare off")
    }

    fun updateSplitComparePosition(gateFrac: Float, stageFrac: Float) {
        val clampedGate = gateFrac.coerceIn(0.10f, 0.90f)
        if (abs(_splitComparePosition.value - clampedGate) > 0.0005f) {
            _splitComparePosition.value = clampedGate
        }
        lastSplitStageFrac = stageFrac.coerceIn(0.02f, 0.98f)
        syncSplitCompareToRenderer()
    }

    fun toggleWhiteBorderExif() {
        val next = !_recipe.value.whiteBorderExifEnabled
        val updated = _recipe.value.copy(
            whiteBorderExifEnabled = next,
            whiteBorderEnabled = if (next) true else _recipe.value.whiteBorderEnabled,
            rebateEnabled = if (next) false else _recipe.value.rebateEnabled,
            rebateStyle = if (next) FilmRebateStyle.OFF else _recipe.value.rebateStyle
        )
        _recipe.value = updated
        persistRecipe(updated)
        showToast(if (next) "White border EXIF film plate on" else "White border plate off")
    }

    fun setWhiteBorderSignature(signature: String) {
        val clean = signature.replace('\n', ' ').take(28)
        if (_recipe.value.whiteBorderSignature == clean) return
        val updated = _recipe.value.copy(whiteBorderSignature = clean)
        _recipe.value = updated
        persistRecipe(updated)
    }

    fun toggleWhiteBorderExifField(bit: Int) {
        val curMask = _recipe.value.whiteBorderExifMask
        val nextMask = curMask xor bit
        val updated = _recipe.value.copy(whiteBorderExifMask = nextMask)
        _recipe.value = updated
        persistRecipe(updated)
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
        persistRecipe(finalRecipe)
        recordStockUsage(finalRecipe.stockUid)
        cameraController.setAutoExposureGuardEnabled(finalRecipe.smartExposureEnabled)
        refreshRawStreamFlag()
        syncRendererUniforms(finalRecipe, overrideStock = targetStock)
        scheduleLutBake(immediate = true)
        showToast("Recipe imported: ${targetStock?.name ?: decoded.label}")
        return true
    }

    fun importSingleAlbumPhoto(uri: Uri) {
        importAlbumPhotos(listOf(uri))
    }

    fun importAlbumPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        val batch = uris.take(9)
        viewModelScope.launch {
            var imported = 0
            for (uri in batch) {
                val copied = withContext(Dispatchers.IO) { copySystemUriToRolls(uri) } ?: continue
                val exifMap = withContext(Dispatchers.IO) { extractBasicExifFromFile(copied) }
                app.developQueue.enqueueCapture(
                    sourceFile = copied,
                    isRaw = false,
                    recipe = currentRecipe,
                    stock = stock,
                    exifMap = exifMap
                )
                imported++
            }
            when {
                imported == 0 -> showToast("Failed to read photos from system gallery")
                imported == 1 -> showToast("1 photo imported · developing with “${stock.name}”")
                else -> showToast("$imported photos imported · developing with “${stock.name}”")
            }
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
        if (out.isEmpty()) out["focal"] = "Gallery Import"
        return out
    }

    fun generateContactSheet(jobIds: List<String>) {
        val selected = developJobs.value.filter { it.id in jobIds && !it.isVideo }
        if (selected.size < 2) {
            showToast("Select at least 2 photos to make a contact sheet")
            return
        }
        val currentRecipe = _recipe.value
        val rollNum = (developJobs.value.size / 36) + 1
        showToast("Printing ${selected.size}-frame 35mm contact sheet...")
        viewModelScope.launch {
            val outFile = File(app.developQueue.rollsDir, "CONTACT_${System.currentTimeMillis()}.jpg")
            val ok = withContext(Dispatchers.IO) {
                ContactSheetRenderer.generateContactSheetToFile(selected, outFile, rollNumber = rollNum)
            }
            if (ok) {
                app.developQueue.enqueueContactSheet(outFile, selected.size, currentRecipe)
                showToast("35mm contact sheet saved to system gallery")
            } else {
                showToast("Contact sheet failed — make sure the selected photos finished developing")
            }
        }
    }

    fun setShootingMode(mode: ShootingMode) {
        if (_isRecordingVideo.value) {
            stopVideoRecording()
        }
        val prev = _shootingMode.value
        if (prev == mode) return
        _shootingMode.value = mode
        prefs.edit().putString("shooting_mode", mode.name).apply()
        if (mode != ShootingMode.PHOTO && _doubleExposure.value.enabled) {
            toggleDoubleExposureMode()
        }
        val crossesVideoAspect = (prev == ShootingMode.VIDEO) != (mode == ShootingMode.VIDEO)
        modeSwitchJob?.cancel()
        if (crossesVideoAspect) {
            // Capture outgoing 4:3 or 16:9 frame into FBO FIRST before Camera2 tears down session
            // so switching Photo <-> Video is 100% squish-free!
            previewRenderer?.startModeSwitchBridge()
            modeSwitchJob = viewModelScope.launch {
                delay(16L)
                syncVideoModeConfigToCamera()
                refreshRawStreamFlag()
            }
        } else {
            syncVideoModeConfigToCamera()
            refreshRawStreamFlag()
        }
        showToast(
            when (mode) {
                ShootingMode.PHOTO -> "Photo mode"
                ShootingMode.LIVE_PHOTO -> "Live Photo mode · ${_livePhotoDurationSec.value}s"
                ShootingMode.VIDEO -> "Video mode · ${_videoCodecFormat.value.shortLabel} ${_videoResolution.value.label} ${_videoFrameRate.value.shortLabel}fps"
            }
        )
    }

    private fun syncVideoModeConfigToCamera() {
        val isVideo = _shootingMode.value == ShootingMode.VIDEO
        cameraController.setVideoModeConfig(
            isVideoMode = isVideo,
            targetFps = if (isVideo) _videoFrameRate.value.fps else 0,
            prefer4k = isVideo && _videoResolution.value == VideoResolution.UHD_4K
        )
    }

    /**
     * Releases CameraDevice whenever opaque / full-screen UI (Settings, Film Catalog, Gallery,
     * Photo Editor, Guide, Logs) covers the viewfinder so Android's CameraServiceProxy lifts
     * its system-wide 60Hz cap and unlocks true native 120Hz/144Hz across ALL OEM ROMs!
     */
    fun setHighRefreshUiCoveringCamera(covering: Boolean) {
        if (covering && (_isRecordingVideo.value || _isCapturingLivePhoto.value || hardwareState.value.isCapturing)) {
            return
        }
        cameraController.setUiPausedForHighRefresh(covering)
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
            showToast("Stop recording before changing resolution")
            return
        }
        _videoResolution.value = res
        prefs.edit().putString("video_resolution", res.name).apply()
        if (_shootingMode.value == ShootingMode.VIDEO) {
            syncVideoModeConfigToCamera()
        }
        AppLogger.i(TAG, "Video spec -> ${res.label} ${_videoFrameRate.value.fps}fps")
        showToast("Video quality: ${res.label} · ${_videoFrameRate.value.shortLabel}fps")
    }

    fun setVideoFrameRate(fps: VideoFrameRate) {
        if (_isRecordingVideo.value) {
            showToast("Stop recording before changing frame rate")
            return
        }
        _videoFrameRate.value = fps
        prefs.edit().putString("video_fps", fps.name).apply()
        if (_shootingMode.value == ShootingMode.VIDEO) {
            syncVideoModeConfigToCamera()
        }
        AppLogger.i(TAG, "Video spec -> ${_videoResolution.value.label} ${fps.fps}fps")
        showToast("Video quality: ${_videoResolution.value.label} · ${fps.shortLabel}fps")
    }

    fun setVideoBitratePreset(preset: VideoBitratePreset) {
        if (_isRecordingVideo.value) {
            showToast("Stop recording before changing bitrate")
            return
        }
        _videoBitratePreset.value = preset
        prefs.edit().putString("video_bitrate_preset", preset.name).apply()
        val effMbps = effectiveVideoBitrateMbps()
        AppLogger.i(TAG, "Video bitrate preset -> ${preset.label} (eff=${effMbps}Mbps)")
        showToast("Video bitrate: ${preset.label} (about ${effMbps} Mbps)")
    }

    fun setVideoCustomBitrateMbps(mbps: Int) {
        if (_isRecordingVideo.value) return
        val clamped = mbps.coerceIn(10, 150)
        _videoCustomBitrateMbps.value = clamped
        if (_videoBitratePreset.value != VideoBitratePreset.CUSTOM) {
            _videoBitratePreset.value = VideoBitratePreset.CUSTOM
            prefs.edit().putString("video_bitrate_preset", VideoBitratePreset.CUSTOM.name).apply()
        }
        prefs.edit().putInt("video_custom_bitrate_mbps", clamped).apply()
    }

    fun setVideoCodecFormat(codec: VideoCodecFormat) {
        if (_isRecordingVideo.value) {
            showToast("Stop recording before changing codec")
            return
        }
        if (codec == VideoCodecFormat.HEVC && !FilmVideoRecorder.isHardwareHevcSupported()) {
            showToast("This device has no hardware HEVC encoder — staying on H.264")
            return
        }
        _videoCodecFormat.value = codec
        prefs.edit().putString("video_codec_format", codec.name).apply()
        _maxHardwareVideoBitrateMbps.value = FilmVideoRecorder.queryMaxHardwareBitrateMbps(codec)
        val effMbps = effectiveVideoBitrateMbps()
        AppLogger.i(TAG, "Video codec -> ${codec.label} (hwMax=${_maxHardwareVideoBitrateMbps.value}Mbps, eff=${effMbps}Mbps)")
        showToast("Video codec: ${codec.shortLabel} · about ${effMbps} Mbps")
    }

    fun effectiveVideoBitrateMbps(): Int {
        val raw = _videoResolution.value.bitrateFor(
            fps = _videoFrameRate.value,
            preset = _videoBitratePreset.value,
            customMbps = _videoCustomBitrateMbps.value
        ) / 1_000_000
        return raw.coerceAtMost(_maxHardwareVideoBitrateMbps.value)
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
        val isOpenCam = activeStock.value?.engine?.isDirectDigital == true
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
        showToast(if (next) "Landscape capture on" else "Locked to portrait capture")
    }

    fun onSurfaceTextureReady(st: SurfaceTexture) {
        cameraController.attachSurfaceTexture(st)
    }

    fun hasLocationPermission(): Boolean = locationHelper.hasLocationPermission()

    fun setLocationTagEnabled(enabled: Boolean) {
        if (enabled && !locationHelper.hasLocationPermission()) {
            _locationTagEnabled.value = false
            prefs.edit().putBoolean("location_tag_enabled", false).apply()
            locationHelper.stop()
            cameraController.currentLocation = null
            showToast("Location permission not granted — capture location stays off")
            return
        }
        _locationTagEnabled.value = enabled
        prefs.edit().putBoolean("location_tag_enabled", enabled).apply()
        if (enabled) {
            locationHelper.start()
            cameraController.currentLocation = locationHelper.latestLocation()
            showToast("Photo location on")
        } else {
            locationHelper.stop()
            cameraController.currentLocation = null
            showToast("Photo location off")
        }
    }

    private fun currentGeoLocation(): android.location.Location? {
        if (!_locationTagEnabled.value) return null
        val loc = locationHelper.latestLocation()
        cameraController.currentLocation = loc
        return loc
    }

    fun startCamera() {
        cameraController.start()
        if (_horizonLevelEnabled.value) horizonSensor.start()
        if (_locationTagEnabled.value) {
            if (locationHelper.hasLocationPermission()) {
                locationHelper.start()
                cameraController.currentLocation = locationHelper.latestLocation()
            } else {
                _locationTagEnabled.value = false
                prefs.edit().putBoolean("location_tag_enabled", false).apply()
                cameraController.currentLocation = null
            }
        }
    }
    fun stopCamera() {
        cancelShutterCountdown()
        horizonSensor.stop()
        locationHelper.stop()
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
        showToast("Switched to ${next.label}")
    }

    fun toggleSmartExposure() {
        val next = !_recipe.value.smartExposureEnabled
        val updated = _recipe.value.copy(smartExposureEnabled = next)
        _recipe.value = updated
        persistRecipe(updated)
        cameraController.setAutoExposureGuardEnabled(next)
        syncRendererUniforms(updated)
        showToast(if (next) "Highlight Protect A on" else "Highlight Protect A off")
    }

    fun toggleWhiteBorder() {
        val next = !_recipe.value.whiteBorderEnabled
        val updated = _recipe.value.copy(
            whiteBorderEnabled = next,
            rebateEnabled = if (next) false else _recipe.value.rebateEnabled,
            rebateStyle = if (next) FilmRebateStyle.OFF else _recipe.value.rebateStyle
        )
        _recipe.value = updated
        persistRecipe(updated)
        showToast(if (next) "Auto white border on" else "Auto white border off")
    }

    fun setRebateStyle(style: FilmRebateStyle) {
        val enabled = style != FilmRebateStyle.OFF
        val updated = _recipe.value.copy(
            rebateStyle = style,
            rebateEnabled = enabled,
            whiteBorderEnabled = if (enabled) false else _recipe.value.whiteBorderEnabled
        )
        _recipe.value = updated
        persistRecipe(updated)
        showToast(if (enabled) "Film border: ${style.label}" else "Film border off")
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
        showToast("Shutter sound: ${profile.label}")
    }

    // ---- Instant 0ms Live Kelvin White Balance & Tint ----

    fun setWarmth(warmth: Float) {
        val clamped = warmth.coerceIn(-1f, 1f)
        val next = _recipe.value.copy(warmth = clamped)
        _recipe.value = next
        persistRecipe(next)
        previewRenderer?.updateKelvinWhiteBalance(next.warmth, next.tint)
    }

    fun setTint(tint: Float) {
        val clamped = tint.coerceIn(-1f, 1f)
        val next = _recipe.value.copy(tint = clamped)
        _recipe.value = next
        persistRecipe(next)
        previewRenderer?.updateKelvinWhiteBalance(next.warmth, next.tint)
    }

    fun resetWhiteBalance() {
        val next = _recipe.value.copy(warmth = 0f, tint = 0f)
        _recipe.value = next
        persistRecipe(next)
        previewRenderer?.updateKelvinWhiteBalance(0f, 0f)
    }

    // ---- Rangefinder Bright-Line Focal Frameline Controls ----

    fun baseWideFocalMm(): Int =
        hardwareState.value.availableLenses.firstOrNull { it.id == "main" }?.focalEqMm ?: 24

    fun toggleFramelineMode() {
        val hw = hardwareState.value
        if (hw.isFrontCamera && !_framelineEnabled.value) {
            showToast("Frameline is only available on the rear camera")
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
            showToast("Frameline on (${_framelineFocalMm.value}mm)")
        } else {
            showToast("Frameline off")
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
            syncSplitCompareToRenderer()
            showToast("Double exposure off")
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
            syncSplitCompareToRenderer()
            showToast("Double exposure on · shoot frame 1 or pick from gallery")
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
        showToast("Frame 1 cleared — shoot again or pick a photo")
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
                showToast("Failed to read gallery photo, please try again")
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
            syncSplitCompareToRenderer()
            uploadGhostToRenderer(file)
            _screen.value = AppScreen.CAMERA
            showToast("Negative ① loaded — frame your shot and take photo 2")
        }
    }

    fun useGalleryJobAsDoubleExposureFirst(job: DevelopJob) {
        if (job.isVideo) {
            showToast("Double exposure is not available in video")
            return
        }
        val pickPath = if (!job.isRaw && File(job.sourcePath).isFile) {
            job.sourcePath
        } else {
            job.outputPath ?: job.sourcePath
        }
        val file = File(pickPath)
        if (!file.isFile) {
            showToast("Negative file not found")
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
        syncSplitCompareToRenderer()
        uploadGhostToRenderer(file)
        _screen.value = AppScreen.CAMERA
        showToast("Negative ① loaded — frame your shot and take photo 2")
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
                exifMap = mapOf("focal" to "Two-Photo Studio")
            )
            showToast("Compositing double exposure (${mode.label})")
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
        persistRecipe(next)
        recordStockUsage(stock.uid)
        refreshRawStreamFlag()
        syncRendererUniforms(next, overrideStock = stock)
        scheduleLutBake(immediate = true)
    }

    fun selectOriginalDirectStock() {
        val direct = stocks.value.firstOrNull { OpenDrtCameraEngine.isOriginalDirect(it) } ?: return
        selectStock(direct)
        showToast("Switched: unfiltered original (no filter)")
    }

    fun selectPaper(paperId: String) {
        val next = _recipe.value.copy(paperId = paperId)
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
        scheduleLutBake(immediate = true)
    }

    fun updateRecipe(transform: (FilmRecipe) -> FilmRecipe, rebakeLut: Boolean = false) {
        val next = transform(_recipe.value)
        _recipe.value = next
        persistRecipe(next)
        cameraController.setAutoExposureGuardEnabled(next.smartExposureEnabled)
        syncRendererUniforms(next)
        if (rebakeLut) {
            scheduleLutBake(immediate = false)
        }
    }

    fun saveCurrentPreset(name: String) {
        val stockName = activeStock.value?.name ?: "Film"
        val saved = app.presetRepository.savePreset(name, stockName, _recipe.value)
        showToast("Saved preset “${saved.name}”")
    }

    fun applyPreset(preset: CustomPreset) {
        _recipe.value = preset.recipe
        persistRecipe(preset.recipe)
        recordStockUsage(preset.recipe.stockUid)
        cameraController.setAutoExposureGuardEnabled(preset.recipe.smartExposureEnabled)
        refreshRawStreamFlag()
        syncRendererUniforms(preset.recipe)
        scheduleLutBake(immediate = true)
        showToast("Applied “${preset.name}”")
    }

    fun deletePreset(id: String) {
        app.presetRepository.deletePreset(id)
        showToast("Preset deleted")
    }

    fun toggleCaptureMode() {
        val next = if (_recipe.value.captureMode == CapturePipelineMode.FAST_LUT) {
            CapturePipelineMode.SPECTRAL_RAW
        } else {
            CapturePipelineMode.FAST_LUT
        }
        val updated = _recipe.value.copy(captureMode = next)
        _recipe.value = updated
        persistRecipe(updated)
        refreshRawStreamFlag()
        showToast(
            if (next == CapturePipelineMode.SPECTRAL_RAW) "RAW lossless negative on"
            else "Switched to fast JPEG output"
        )
    }

    fun setGate(gate: FilmGate) {
        val updated = _recipe.value.copy(gate = gate)
        _recipe.value = updated
        persistRecipe(updated)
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
                showToast("${lens.focalEqMm}mm frameline")
                return
            } else {
                _framelineEnabled.value = false
                prefs.edit().putBoolean("frameline_enabled", false).apply()
            }
        }
        if (!hw.isFrontCamera && hw.activeLensId == lens.id && hw.activeFocalEqMm == lens.focalEqMm) return
        continuousFocalSettleJob?.cancel()

        val oldMm = if (hw.activeFocalEqMm > 0) hw.activeFocalEqMm
            else hw.availableLenses.firstOrNull { it.id == hw.activeLensId }?.focalEqMm ?: baseMm
        _focalHudMm.value = lens.focalEqMm
        focalHudJob?.cancel()
        focalHudJob = viewModelScope.launch {
            delay(950L)
            _focalHudMm.value = null
        }

        if (hardwareState.value.aeAfLocked) {
            _focusPoint.value = null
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

    fun selectContinuousFocalMm(mm: Int, isFinal: Boolean = false) {
        val hw = hardwareState.value
        if (hw.isFrontCamera) return
        val baseMm = baseWideFocalMm()
        if (_framelineEnabled.value) {
            if (mm in baseMm..85) {
                setFramelineFocalMm(mm)
                _focalHudMm.value = mm
                focalHudJob?.cancel()
                focalHudJob = viewModelScope.launch {
                    delay(850L)
                    _focalHudMm.value = null
                }
                return
            } else {
                _framelineEnabled.value = false
                prefs.edit().putBoolean("frameline_enabled", false).apply()
            }
        }
        val oldMm = if (hw.activeFocalEqMm > 0) hw.activeFocalEqMm else baseMm
        _focalHudMm.value = mm
        focalHudJob?.cancel()
        focalHudJob = viewModelScope.launch {
            delay(850L)
            _focalHudMm.value = null
        }

        continuousFocalSettleJob?.cancel()
        if (isFinal) {
            val targetLens = cameraController.resolveLensForContinuousMm(mm)
            if (targetLens != null && cameraController.willLensRequireSessionSwitch(targetLens)) {
                previewRenderer?.startFocalBridgeTransition(oldMm, mm)
                continuousFocalSettleJob = viewModelScope.launch {
                    delay(16L)
                    cameraController.setContinuousFocalMm(mm, commitHardwareSwitch = true)
                }
            } else {
                cameraController.setContinuousFocalMm(mm, commitHardwareSwitch = true)
            }
        } else {
            // Instant 60fps zoom without reopening sensors mid-drag; commit physical switch only after pause!
            cameraController.setContinuousFocalMm(mm, commitHardwareSwitch = false)
            continuousFocalSettleJob = viewModelScope.launch {
                delay(180L)
                val latestMm = hardwareState.value.activeFocalEqMm
                val targetLens = cameraController.resolveLensForContinuousMm(mm)
                if (targetLens != null && cameraController.willLensRequireSessionSwitch(targetLens)) {
                    previewRenderer?.startFocalBridgeTransition(latestMm, mm)
                    delay(16L)
                }
                cameraController.setContinuousFocalMm(mm, commitHardwareSwitch = true)
            }
        }
    }

    fun setZoom(zoom: Float) = cameraController.setZoom(zoom)
    fun cycleFlash() {
        val next = cameraController.cycleFlash()
        showToast("Flash: ${next.label}")
    }
    fun switchCamera() {
        if (hardwareState.value.aeAfLocked) {
            _focusPoint.value = null
        }
        previewRenderer?.startFocalBridgeTransition(24, 28)
        cameraController.switchCamera()
    }

    fun onTapFocus(normX: Float, normY: Float, pixelOffset: Offset) {
        val wasLocked = hardwareState.value.aeAfLocked
        cameraController.triggerTapFocus(normX, normY)
        _focusPoint.value = pixelOffset
        focusClearJob?.cancel()
        focusClearJob = viewModelScope.launch {
            delay(1100L)
            _focusPoint.value = null
        }
        if (wasLocked) {
            showToast("AE/AF unlocked and refocused")
        }
    }

    fun onLongPressAeAfLock(normX: Float, normY: Float, pixelOffset: Offset) {
        focusClearJob?.cancel()
        _focusPoint.value = pixelOffset
        cameraController.lockAeAf(normX, normY)
        showToast("AE/AF locked · tap the frame or the top badge to unlock")
    }

    fun unlockAeAf() {
        cameraController.unlockAeAf()
        focusClearJob?.cancel()
        _focusPoint.value = null
        showToast("AE/AF unlocked")
    }

    // ---- Master Shutter: Photo / Live Photo / Film Video ----

    fun captureShutter(hasAudioPermission: Boolean = false) {
        if (_timerCountdownRemaining.value > 0) {
            cancelShutterCountdown()
            showToast("Self-timer cancelled")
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
        val codec = _videoCodecFormat.value
        val targetBitrate = res.bitrateFor(
            fps = fps,
            preset = _videoBitratePreset.value,
            customMbps = _videoCustomBitrateMbps.value
        )
        val effMbps = effectiveVideoBitrateMbps()
        val mp4File = File(app.developQueue.rollsDir, "VID_${System.currentTimeMillis()}.mp4")
        val flCrop = if (_framelineEnabled.value && !hardwareState.value.isFrontCamera) framelineCropFactor.value else 1.0f
        val loc = currentGeoLocation()
        val ok = renderer.startGpuRecording(
            outputFile = mp4File,
            targetAspectRatio = computeCurrentOutputAspect(),
            cropFactor = flCrop,
            maxEdge = res.longEdgePx,
            bitrate = targetBitrate,
            fps = fps.fps,
            codec = codec,
            enableAudio = hasAudioPermission,
            locationLat = loc?.latitude?.toFloat(),
            locationLon = loc?.longitude?.toFloat()
        )
        if (!ok) {
            showToast("Recording failed to start — try another codec or a lower bitrate")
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
        showToast("Recording · ${codec.shortLabel} ${res.label} ${fps.shortLabel}fps · ${effMbps}M")
    }

    private fun stopVideoRecording() {
        val renderer = previewRenderer ?: return
        val stock = activeStock.value ?: return
        val currentRecipe = _recipe.value
        videoTickerJob?.cancel()
        _isRecordingVideo.value = false
        renderer.stopGpuRecordingWithMetrics { res ->
            viewModelScope.launch {
                _recordingElapsedMs.value = 0L
                if (res != null && res.file.isFile && res.durationMs > 0L) {
                    val longEdge = maxOf(res.width, res.height)
                    val resTag = when {
                        longEdge >= 2800 -> "4K"
                        longEdge >= 1600 -> "1080P"
                        else -> "720P"
                    }
                    val realSpecLabel = "${res.codecLabel}·${resTag}·${"%.1f".format(res.measuredFps)}fps·${"%.1f".format(res.measuredMbps)}M"
                    app.developQueue.enqueueVideoRecording(res.file, res.durationMs, currentRecipe, stock, realSpecLabel)
                    showToast("Video saved · ${res.codecLabel} ${"%.1f".format(res.measuredFps)}fps · ${"%.1f".format(res.measuredMbps)}Mbps")
                } else {
                    showToast("Recording too short — not saved")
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

        // 1) Record smooth 30fps H.264 AVC GPU-filtered MP4 clip (AVC mandatory for universal 6-OEM Motion Photo playback!)
        val motionFile = File(app.developQueue.rollsDir, "LIVE_${System.currentTimeMillis()}.mp4")
        val recStarted = renderer.startGpuRecording(
            outputFile = motionFile,
            targetAspectRatio = computeCurrentOutputAspect(),
            cropFactor = flCrop,
            maxEdge = 1080,
            bitrate = 5_000_000,
            fps = 30,
            codec = VideoCodecFormat.AVC,
            enableAudio = hasAudioPermission
        )

        // 2) Thread-safe handoff between Camera2 still capture & 1s–6s MP4 clip completion
        val targetLiveDurationMs = (_livePhotoDurationSec.value.coerceIn(1, 6)) * 1000L
        val liveLock = Any()
        var createdJobId: String? = null
        var pendingMotionReady: File? = null
        var pendingMotionDurMs: Long = targetLiveDurationMs
        var motionClipFailed = false

        // Use crisp full-resolution JPEG during Live Photo so the 30fps motion clip NEVER stutters!
        val captureLoc = currentGeoLocation()
        cameraController.capturePhoto(
            destDir = app.developQueue.rollsDir,
            preferRaw = false
        ) { captured ->
            if (captured == null) {
                showToast("Live Photo capture incomplete, please retry")
                return@capturePhoto
            }
            val totalCrop = (captured.digitalZoomCrop * flCrop).coerceIn(1.0f, 3.8f)
            val enrichedExif = if (flEnabled && flCrop > 1.02f) {
                captured.exifSummary + ("framelineMm" to flMm.toString())
            } else captured.exifSummary

            val readyMp4: File?
            val readyDurMs: Long
            val stillAwaiting: Boolean
            synchronized(liveLock) {
                readyMp4 = pendingMotionReady
                readyDurMs = pendingMotionDurMs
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
                motionDurationMs = readyDurMs,
                awaitingMotionVideo = stillAwaiting,
                gpsLatitude = captureLoc?.latitude,
                gpsLongitude = captureLoc?.longitude,
                gpsAltitude = if (captureLoc?.hasAltitude() == true) captureLoc.altitude else null
            )
            var lateMp4: File? = null
            var lateDurMs: Long = targetLiveDurationMs
            var lateFailed = false
            synchronized(liveLock) {
                createdJobId = job.id
                if (readyMp4 == null && pendingMotionReady != null) {
                    lateMp4 = pendingMotionReady
                    lateDurMs = pendingMotionDurMs
                } else if (stillAwaiting && motionClipFailed) {
                    lateFailed = true
                }
            }
            lateMp4?.let { app.developQueue.attachMotionVideoToJob(job.id, it, lateDurMs) }
            if (lateFailed) app.developQueue.cancelPendingMotionVideo(job.id)
        }

        // 3) Drive user-selected 1s–6s Live Photo sweep ring and deliver completed MP4 cleanly into DevelopQueue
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
                                pendingMotionDurMs = dur
                            } else {
                                motionClipFailed = true
                            }
                        }
                        if (outMp4 != null && outMp4.isFile && dur > 0L) {
                            if (jid != null) {
                                app.developQueue.attachMotionVideoToJob(jid, outMp4, dur)
                            }
                            showToast("Live Photo captured — writing to system gallery")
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
            !stock.engine.isDirectDigital &&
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

        val captureLoc = currentGeoLocation()
        cameraController.capturePhoto(
            destDir = app.developQueue.rollsDir,
            preferRaw = preferRaw
        ) { captured ->
            if (captured == null) {
                showToast("Capture incomplete, please retry")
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
                showToast("Frame 1 done — align the overlay and shoot frame 2")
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
                    wasFlashFired = captured.wasFlashFired,
                    gpsLatitude = captureLoc?.latitude,
                    gpsLongitude = captureLoc?.longitude,
                    gpsAltitude = if (captureLoc?.hasAltitude() == true) captureLoc.altitude else null
                )
                _doubleExposure.value = de.copy(
                    firstFramePath = null,
                    firstFrameCropZoom = 1.0f,
                    firstFrameFromGallery = false
                )
                previewRenderer?.setDoubleExposureGhost(null)
                showToast("Developing double exposure (${de.mode.label})")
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
                originalPreviewPath = if (captured.isRaw) rawOrigFile?.absolutePath else null,
                gpsLatitude = captureLoc?.latitude,
                gpsLongitude = captureLoc?.longitude,
                gpsAltitude = if (captureLoc?.hasAltitude() == true) captureLoc.altitude else null
            )
            if (captured.isRaw) {
                createdRawJobId = job.id
                rawOrigFile?.let { app.developQueue.attachOriginalPreviewToJob(job.id, it) }
            }
            val tag = when {
                flEnabled && flCrop > 1.02f -> "Developing ${flMm}mm photo"
                stock.engine.isDirectDigital -> "${stock.name} · saving"
                captured.isRaw -> "Developing RAW negative"
                else -> "Developing photo"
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
        showToast("Re-developed: ${stock.name}")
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
        showToast("Re-compositing in “${mode.label}”")
    }

    fun deleteJob(jobId: String) {
        app.developQueue.deleteJob(jobId)
    }

    fun deleteJobs(jobIds: List<String>) {
        val count = app.developQueue.deleteJobs(jobIds)
        if (count > 0) {
            showToast("Deleted $count items")
        }
    }

    fun batchRedevelopJobs(jobIds: List<String>, newStock: FilmStock) {
        val idSet = jobIds.toSet()
        val targets = developJobs.value.filter { it.id in idSet && !it.isVideo }
        if (targets.isEmpty()) {
            showToast("None of the selected items can be re-developed")
            return
        }
        val papers = app.engineManager.papersFor(newStock)
        val paperId = papers.firstOrNull { it.id == newStock.defaultPaperId }?.id
            ?: papers.firstOrNull()?.id
            ?: newStock.defaultPaperId
        targets.forEach { job ->
            val updatedRecipe = job.recipe.copy(
                stockUid = newStock.uid,
                paperId = paperId
            )
            app.developQueue.redevelopJob(job.id, updatedRecipe, newStock)
        }
        showToast("Switched to “${newStock.name}” · re-developing ${targets.size} photos")
    }

    fun batchExportJobs(jobIds: List<String>) {
        if (jobIds.isEmpty()) return
        showToast("Exporting ${jobIds.size} items to system gallery...")
        viewModelScope.launch {
            val exported = withContext(Dispatchers.IO) {
                var ok = 0
                for (id in jobIds) {
                    if (app.developQueue.exportJobToSystemGallery(id)) ok++
                }
                ok
            }
            if (exported > 0) {
                showToast("Exported $exported items to system gallery")
            } else {
                showToast("Selected items are still developing — cannot export yet")
            }
        }
    }

    fun setTiltShiftMode(mode: TiltShiftMode) {
        val next = _recipe.value.copy(tiltShiftMode = mode)
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
        if (mode != TiltShiftMode.OFF) {
            showToast("Tilt-shift miniature: ${mode.label}")
        } else {
            showToast("Tilt-shift off")
        }
    }

    fun setTiltShiftCenter(center: Float) {
        val next = _recipe.value.copy(tiltShiftCenter = center.coerceIn(0.15f, 0.85f))
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
    }

    fun setTiltShiftBandWidth(width: Float) {
        val next = _recipe.value.copy(tiltShiftBandWidth = width.coerceIn(0.08f, 0.42f))
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
    }

    fun setTiltShiftBlur(blur: Float) {
        val next = _recipe.value.copy(tiltShiftBlur = blur.coerceIn(0.25f, 1.0f))
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
    }

    fun resetTiltShift() {
        val next = _recipe.value.copy(
            tiltShiftMode = TiltShiftMode.OFF,
            tiltShiftCenter = 0.50f,
            tiltShiftBandWidth = 0.22f,
            tiltShiftBlur = 0.72f
        )
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
        showToast("Tilt-shift reset")
    }

    // ==================== 1:1 Apple Photographic Styles Palette ====================

    fun selectAppleStylePreset(preset: AppleStylePreset) {
        val next = _recipe.value.copy(
            appleStylePreset = preset,
            appleTone = preset.defaultTone,
            appleColor = preset.defaultColor,
            applePalette = preset.defaultPalette
        )
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
        if (preset == AppleStylePreset.STANDARD) {
            showToast("Palette: Standard (natural)")
        } else {
            showToast("Palette: ${preset.label}")
        }
    }

    fun updateAppleToneColor(tone: Float, color: Float) {
        val next = _recipe.value.copy(
            appleTone = tone.coerceIn(-1f, 1f),
            appleColor = color.coerceIn(-1f, 1f)
        )
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
    }

    fun updateApplePaletteStrength(palette: Float) {
        val next = _recipe.value.copy(applePalette = palette.coerceIn(0f, 1f))
        _recipe.value = next
        prefs.edit().putBoolean("apple_palette_v2", true).apply()
        persistRecipe(next)
        syncRendererUniforms(next)
    }

    fun resetApplePalette() {
        val next = _recipe.value.copy(
            appleStylePreset = AppleStylePreset.STANDARD,
            appleTone = 0f,
            appleColor = 0f,
            applePalette = 0f
        )
        _recipe.value = next
        persistRecipe(next)
        syncRendererUniforms(next)
        showToast("Palette reset")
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
        val isPureOriginal = OpenDrtCameraEngine.isOriginalDirect(st)
        val opt = when {
            isPureOriginal -> floatArrayOf(0f, 1f, 1f, 1f, 0f)
            st?.engine == EngineType.OPEN_CAMERA -> OpenDrtCameraEngine.liveOpticalParams(st, r)
            st?.engine == EngineType.CUSTOM_LUT -> CustomLutEngine.liveOpticalParams(st, r)
            else -> floatArrayOf(0f, 1f, 1f, 1f, 0f)
        }
        previewRenderer?.apply {
            filmStrength = if (isPureOriginal) 0f else r.filmStrength
            grainAmount = if (isPureOriginal) 0f else r.grainAmount
            halationAmount = if (isPureOriginal) 0f else r.halationAmount
            highlightMeterEnabled = r.smartExposureEnabled
            histogramEnabled = _histogramEnabled.value
            smartDrAmount = if (!isPureOriginal && r.smartExposureEnabled) {
                when (r.dynamicRangeLevel) {
                    DynamicRangeLevel.STANDARD -> 0.55f
                    DynamicRangeLevel.STRONG -> 0.85f
                    DynamicRangeLevel.EXTREME -> 1.0f
                }
            } else 0f
            updateKelvinWhiteBalance(r.warmth, r.tint)
            updateLiveOptics(opt[0], opt[1], opt[2], opt[3], opt[4])
            updateTiltShift(r.tiltShiftMode.shaderIndex, r.tiltShiftCenter, r.tiltShiftBandWidth, r.tiltShiftBlur)
            updateApplePalette(r.appleStylePreset, r.appleTone, r.appleColor, r.applePalette)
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
        locationHelper.stop()
        cleanupTempFirstFrame(_doubleExposure.value)
        cameraController.release()
    }
}
