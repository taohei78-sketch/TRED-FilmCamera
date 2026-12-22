// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.spektracam.model.DateStampStyle
import app.spektracam.model.ShootingMode
import app.spektracam.ui.AppScreen
import app.spektracam.ui.CameraViewModel
import app.spektracam.ui.camera.UnifiedCameraCallbacks
import app.spektracam.ui.camera.UnifiedCameraScreen
import app.spektracam.ui.camera.UnifiedCameraUiState
import app.spektracam.ui.changelog.ChangelogScreen
import app.spektracam.ui.changelog.WhatsNewModalDialog
import app.spektracam.ui.components.OnboardingCoachOverlay
import app.spektracam.ui.components.rememberOnboardingTargetsState
import app.spektracam.ui.gallery.FilmRollScreen
import app.spektracam.ui.guide.GuideScreen
import app.spektracam.ui.licenses.LicensesScreen
import app.spektracam.ui.logs.LogScreen
import app.spektracam.ui.sheets.DoubleExposureStudioSheet
import app.spektracam.ui.sheets.FilmCatalogSheet
import app.spektracam.ui.sheets.RecipeSheet
import app.spektracam.ui.theme.CamColors
import app.spektracam.ui.theme.SpektraCamTheme
import app.spektracam.ui.util.RefreshRateHelper
import app.spektracam.util.AppLogger

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Explicit dark transparent edge-to-edge prevents API 26-30 / MIUI light-mode scrims
        // and notch-compat misalignment without changing Android 12+ behavior.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.P) {
            runCatching {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = lp
            }
        }
        requestMaxDisplayRefreshRate()
        setContent {
            SpektraCamTheme {
                val landscapeEnabled by viewModel.landscapeEnabled.collectAsState()
                val configuration = LocalConfiguration.current

                LaunchedEffect(landscapeEnabled) {
                    runCatching {
                        requestedOrientation = if (landscapeEnabled) {
                            ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                    viewModel.updateDisplayRotation(safeDisplayRotation())
                }

                LaunchedEffect(configuration.orientation) {
                    viewModel.updateDisplayRotation(safeDisplayRotation())
                }

                SpektraCamRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        requestMaxDisplayRefreshRate()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) requestMaxDisplayRefreshRate()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        requestMaxDisplayRefreshRate()
        runCatching {
            viewModel.updateDisplayRotation(safeDisplayRotation())
        }
    }

    /**
     * Unlocks native 120Hz / 144Hz UI refresh rate on ColorOS (OPPO/OnePlus/Realme), HyperOS (Xiaomi),
     * OriginOS (vivo), and OneUI (Samsung) where camera apps with a 30fps GLSurfaceView are otherwise
     * down-throttled to 60Hz by the OS LTPO frame-rate governor!
     */
    private fun requestMaxDisplayRefreshRate() {
        RefreshRateHelper.applyHighRefreshRateToWindow(window)
    }

    @Suppress("DEPRECATION")
    private fun safeDisplayRotation(): Int = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        } else {
            windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    }.getOrDefault(Surface.ROTATION_0)

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (viewModel.screen.value == AppScreen.CAMERA &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (event?.repeatCount == 0) {
                val hasAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                viewModel.captureShutter(hasAudioPermission = hasAudio)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (viewModel.screen.value == AppScreen.CAMERA &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}

@Composable
private fun SpektraCamRoot(viewModel: CameraViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (granted) viewModel.startCamera()
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPerm = granted
        viewModel.captureShutter(hasAudioPermission = granted)
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.setLocationTagEnabled(granted)
    }

    val pickDeFirstLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.useSystemPhotoAsDoubleExposureFirst(uri)
        }
    }

    val pickMultiAlbumLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 9)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAlbumPhotos(uris)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner, hasCameraPerm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (hasCameraPerm) viewModel.startCamera()
                Lifecycle.Event.ON_PAUSE -> viewModel.stopCamera()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val screen by viewModel.screen.collectAsState()
    val uiStyle by viewModel.uiStyle.collectAsState()
    val stocks by viewModel.stocks.collectAsState()
    val activeStock by viewModel.activeStock.collectAsState()
    val activePapers by viewModel.activePapers.collectAsState()
    val recipe by viewModel.recipe.collectAsState()
    val hw by viewModel.hardwareState.collectAsState()
    val jobs by viewModel.developJobs.collectAsState()
    val frameCounter by viewModel.frameCounter.collectAsState()
    val shootingMode by viewModel.shootingMode.collectAsState()
    val videoResolution by viewModel.videoResolution.collectAsState()
    val videoFrameRate by viewModel.videoFrameRate.collectAsState()
    val videoCodecFormat by viewModel.videoCodecFormat.collectAsState()
    val videoBitratePreset by viewModel.videoBitratePreset.collectAsState()
    val videoCustomBitrateMbps by viewModel.videoCustomBitrateMbps.collectAsState()
    val maxHardwareVideoBitrateMbps by viewModel.maxHardwareVideoBitrateMbps.collectAsState()
    val isRecordingVideo by viewModel.isRecordingVideo.collectAsState()
    val recordingElapsedMs by viewModel.recordingElapsedMs.collectAsState()
    val isCapturingLivePhoto by viewModel.isCapturingLivePhoto.collectAsState()
    val livePhotoProgress by viewModel.livePhotoProgress.collectAsState()
    val livePhotoDurationSec by viewModel.livePhotoDurationSec.collectAsState()
    val shutterSoundProfile by viewModel.shutterSoundProfile.collectAsState()
    val landscapeEnabled by viewModel.landscapeEnabled.collectAsState()
    val histogramEnabled by viewModel.histogramEnabled.collectAsState()
    val histogramData by viewModel.histogramData.collectAsState()
    val showOnboarding by viewModel.showOnboarding.collectAsState()
    val showWhatsNew by viewModel.showWhatsNew.collectAsState()
    val favoriteStockUids by viewModel.favoriteStockUids.collectAsState()
    val recentStockUids by viewModel.recentStockUids.collectAsState()
    val catalogMemory by viewModel.catalogMemory.collectAsState()
    val shutterTimer by viewModel.shutterTimer.collectAsState()
    val timerCountdownRemaining by viewModel.timerCountdownRemaining.collectAsState()
    val horizonLevelEnabled by viewModel.horizonLevelEnabled.collectAsState()
    val horizonLevelState by viewModel.horizonLevelState.collectAsState()
    val locationTagEnabled by viewModel.locationTagEnabled.collectAsState()
    val gridEnabled by viewModel.gridEnabled.collectAsState()
    val splitCompareEnabled by viewModel.splitCompareEnabled.collectAsState()
    val splitComparePosition by viewModel.splitComparePosition.collectAsState()
    val updateCheckState by viewModel.updateCheckState.collectAsState()
    val framelineEnabled by viewModel.framelineEnabled.collectAsState()
    val framelineFocalMm by viewModel.framelineFocalMm.collectAsState()
    val framelineCropFactor by viewModel.framelineCropFactor.collectAsState()
    val focalHudMm by viewModel.focalHudMm.collectAsState()
    val doubleExposure by viewModel.doubleExposure.collectAsState()
    val customPresets by viewModel.customPresets.collectAsState()
    val shutterFlashTick by viewModel.shutterFlashTick.collectAsState()
    val focusPoint by viewModel.focusPoint.collectAsState()
    val isBakingLut by viewModel.isBakingLut.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val initStatus by viewModel.initStatus.collectAsState()
    val engineReady by viewModel.engineReady.collectAsState()
    val diagnostics by viewModel.engineDiagnostics.collectAsState()

    var showCatalogSheet by remember { mutableStateOf(false) }
    var showRecipeSheet by remember { mutableStateOf(false) }
    var showDoubleExposureStudio by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    // Unlock TRUE 120Hz/144Hz across ALL OEM ROMs (ColorOS/HyperOS/OriginOS/OneUI):
    // While opaque overlays (Settings, 119-roll Film Catalog, Gallery, 120fps Photo Editor, Guide, Logs)
    // cover the viewfinder, release CameraDevice so Android's CameraServiceProxy lifts its 60Hz cap!
    val highRefreshOverlayCoveringCamera = screen != AppScreen.CAMERA ||
        showSettingsSheet ||
        showCatalogSheet ||
        showDoubleExposureStudio
    LaunchedEffect(highRefreshOverlayCoveringCamera, hasCameraPerm) {
        if (hasCameraPerm) {
            viewModel.setHighRefreshUiCoveringCamera(highRefreshOverlayCoveringCamera)
        }
    }
    var askedAudioOnce by remember { mutableStateOf(false) }
    var lastOverlayScreen by remember { mutableStateOf(AppScreen.GALLERY) }
    val onboardingTargets = rememberOnboardingTargetsState()
    var onboardingReady by remember { mutableStateOf(false) }
    LaunchedEffect(showOnboarding, hasCameraPerm, screen) {
        if (showOnboarding && hasCameraPerm && screen == AppScreen.CAMERA) {
            kotlinx.coroutines.delay(280L)
            onboardingReady = true
        } else {
            onboardingReady = false
        }
    }
    if (screen != AppScreen.CAMERA) {
        lastOverlayScreen = screen
    }

    BackHandler(enabled = screen != AppScreen.CAMERA) {
        viewModel.navigateTo(AppScreen.CAMERA)
    }

    // Keep live runtime snapshot synced for the Diagnostic Center
    LaunchedEffect(activeStock, recipe, shootingMode, videoResolution, videoFrameRate, videoCodecFormat, hw.activeLensId, hw.flashMode, uiStyle, framelineEnabled, doubleExposure.enabled, histogramEnabled) {
        AppLogger.setRuntimeSnapshot(
            "UI=${uiStyle.label} | Mode=${shootingMode.label} | Style=${activeStock?.name ?: "-"} (${activeStock?.engine?.displayName ?: "-"}) " +
                "| Frame=${recipe.gate.shortLabel} | Negative=${recipe.captureMode.shortLabel} | HighlightA=${recipe.smartExposureEnabled} " +
                "| WhiteBorder=${recipe.whiteBorderEnabled} | Histogram=$histogramEnabled | Lens=${hw.activeLensId} | Flash=${hw.flashMode.label} " +
                "| Frameline=${if (framelineEnabled) "${framelineFocalMm}mm" else "Off"} | DoubleExp=${doubleExposure.enabled} " +
                "| Video=${videoCodecFormat.shortLabel} ${videoResolution.label}@${videoFrameRate.fps}fps"
        )
    }

    val onCaptureAction: () -> Unit = {
        if (shootingMode == ShootingMode.VIDEO && !isRecordingVideo && !hasAudioPerm && !askedAudioOnce) {
            askedAudioOnce = true
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.captureShutter(hasAudioPermission = hasAudioPerm)
        }
    }

    val onToggleRebate: () -> Unit = {
        viewModel.updateRecipe({ r ->
            val next = !r.rebateEnabled
            val nextStyle = if (next) {
                if (r.rebateStyle != app.spektracam.model.FilmRebateStyle.OFF) r.rebateStyle
                else app.spektracam.model.FilmRebateStyle.KODAK_35MM
            } else {
                app.spektracam.model.FilmRebateStyle.OFF
            }
            r.copy(
                rebateEnabled = next,
                rebateStyle = nextStyle,
                whiteBorderEnabled = if (next) false else r.whiteBorderEnabled
            )
        }, rebakeLut = false)
    }
    val onCycleDateStamp: () -> Unit = {
        viewModel.updateRecipe({ r ->
            val next = DateStampStyle.entries[(DateStampStyle.entries.indexOf(r.dateStampStyle) + 1) % DateStampStyle.entries.size]
            r.copy(dateStampStyle = next)
        }, rebakeLut = false)
    }
    val onPickSystemFirstForDe: () -> Unit = {
        pickDeFirstLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasCameraPerm) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("TRED needs camera permission", color = CamColors.PaperIvory, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("For live viewfinder, film capture and video recording", color = CamColors.SilverMuted, fontSize = 13.sp)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White)
                ) {
                    Text("Grant Camera Permission", color = Color.Black, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            // 1) Persistent Seamless Unified Camera Screen:
            // Keeps GLSurfaceView + Camera2 hot across Minimal <-> Retro AND Gallery/Guide/Logs transitions!
            val cameraCallbacks = remember(viewModel, onCaptureAction, onToggleRebate, onCycleDateStamp, onPickSystemFirstForDe, locationPermLauncher) {
                UnifiedCameraCallbacks(
                    onRendererCreated = viewModel::attachRenderer,
                    onSurfaceTextureReady = viewModel::onSurfaceTextureReady,
                    onHighlightMeterSample = viewModel::onHighlightMeterSample,
                    onHistogramSample = viewModel::onHistogramSample,
                    onTapFocus = viewModel::onTapFocus,
                    onLongPressAeAfLock = viewModel::onLongPressAeAfLock,
                    onUnlockAeAf = viewModel::unlockAeAf,
                    onPinchZoom = viewModel::onPinchZoom,
                    onSelectShootingMode = viewModel::setShootingMode,
                    onSelectLiveDurationSec = viewModel::setLivePhotoDurationSec,
                    onSelectVideoResolution = viewModel::setVideoResolution,
                    onSelectVideoFrameRate = viewModel::setVideoFrameRate,
                    onSelectVideoCodec = viewModel::setVideoCodecFormat,
                    onSelectVideoBitratePreset = viewModel::setVideoBitratePreset,
                    onSetVideoCustomBitrateMbps = viewModel::setVideoCustomBitrateMbps,
                    onCycleVideoResolution = viewModel::cycleVideoSpecQuick,
                    onCycleVideoFrameRate = viewModel::cycleVideoFpsQuick,
                    onToggleUiStyle = viewModel::toggleUiStyle,
                    onToggleCaptureMode = viewModel::toggleCaptureMode,
                    onToggleSmartExposure = viewModel::toggleSmartExposure,
                    onToggleWhiteBorder = viewModel::toggleWhiteBorder,
                    onToggleWhiteBorderExif = viewModel::toggleWhiteBorderExif,
                    onSetWhiteBorderSignature = viewModel::setWhiteBorderSignature,
                    onToggleWhiteBorderExifField = viewModel::toggleWhiteBorderExifField,
                    onToggleFrameline = viewModel::toggleFramelineMode,
                    onSetFramelineFocalMm = viewModel::setFramelineFocalMm,
                    onToggleDoubleExposure = viewModel::toggleDoubleExposureMode,
                    onToggleHistogram = viewModel::toggleHistogramEnabled,
                    onToggleHorizonLevel = viewModel::toggleHorizonLevel,
                    onToggleLocationTag = {
                        if (viewModel.locationTagEnabled.value) {
                            viewModel.setLocationTagEnabled(false)
                        } else if (viewModel.hasLocationPermission()) {
                            viewModel.setLocationTagEnabled(true)
                        } else {
                            locationPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    onToggleGrid = viewModel::toggleGridEnabled,
                    onToggleSplitCompare = viewModel::toggleSplitCompare,
                    onSplitComparePositionChange = viewModel::updateSplitComparePosition,
                    onSelectShutterTimer = viewModel::setShutterTimer,
                    onCycleShutterTimer = viewModel::cycleShutterTimer,
                    onCancelTimerCountdown = viewModel::cancelShutterCountdown,
                    onReplayOnboarding = viewModel::replayOnboarding,
                    onCheckForUpdates = viewModel::checkForUpdates,
                    onSetDoubleExposureMode = viewModel::setDoubleExposureMode,
                    onSetDoubleExposureBalance = viewModel::setDoubleExposureBalance,
                    onToggleDoubleExposureFlip = viewModel::toggleDoubleExposureFlipFirst,
                    onRetakeDoubleExposureFirst = viewModel::retakeDoubleExposureFirst,
                    onPickSystemFirstForDe = onPickSystemFirstForDe,
                    onOpenDoubleExposureStudio = { showDoubleExposureStudio = true },
                    onSelectShutterSound = viewModel::setShutterSoundProfile,
                    onToggleLandscape = viewModel::toggleLandscapeEnabled,
                    onSelectStock = viewModel::selectStock,
                    onSelectLens = viewModel::selectLens,
                    onSelectContinuousFocalMm = viewModel::selectContinuousFocalMm,
                    onSetGate = viewModel::setGate,
                    onSetEv = viewModel::setEv,
                    onSetWarmth = viewModel::setWarmth,
                    onSetTint = viewModel::setTint,
                    onResetWhiteBalance = viewModel::resetWhiteBalance,
                    onSetTiltShiftMode = viewModel::setTiltShiftMode,
                    onSetTiltShiftCenter = viewModel::setTiltShiftCenter,
                    onSetTiltShiftBandWidth = viewModel::setTiltShiftBandWidth,
                    onSetTiltShiftBlur = viewModel::setTiltShiftBlur,
                    onSelectAppleStylePreset = viewModel::selectAppleStylePreset,
                    onUpdateAppleToneColor = viewModel::updateAppleToneColor,
                    onUpdateApplePalette = viewModel::updateApplePaletteStrength,
                    onResetApplePalette = viewModel::resetApplePalette,
                    onSettingsSheetVisibleChanged = { showSettingsSheet = it },
                    onToggleRebate = onToggleRebate,
                    onSelectRebateStyle = viewModel::setRebateStyle,
                    onCycleDateStamp = onCycleDateStamp,
                    onSetManual = viewModel::setManualExposure,
                    onCycleFlash = viewModel::cycleFlash,
                    onSwitchCamera = viewModel::switchCamera,
                    onOpenCatalog = { showCatalogSheet = true },
                    onOpenRecipe = { showRecipeSheet = true },
                    onOpenGuide = { viewModel.navigateTo(AppScreen.GUIDE) },
                    onOpenChangelog = { viewModel.navigateTo(AppScreen.CHANGELOG) },
                    onOpenLogs = { viewModel.navigateTo(AppScreen.LOGS) },
                    onOpenGallery = { viewModel.navigateTo(AppScreen.GALLERY) },
                    onOpenLicenses = { viewModel.navigateTo(AppScreen.LICENSES) },
                    onCapture = onCaptureAction
                )
            }
            UnifiedCameraScreen(
                ui = UnifiedCameraUiState(
                    uiStyle = uiStyle,
                    stocks = stocks,
                    activeStock = activeStock,
                    recipe = recipe,
                    hw = hw,
                    jobs = jobs,
                    frameCounter = frameCounter,
                    shootingMode = shootingMode,
                    videoResolution = videoResolution,
                    videoFrameRate = videoFrameRate,
                    videoCodecFormat = videoCodecFormat,
                    videoBitratePreset = videoBitratePreset,
                    videoCustomBitrateMbps = videoCustomBitrateMbps,
                    maxHardwareVideoBitrateMbps = maxHardwareVideoBitrateMbps,
                    isRecordingVideo = isRecordingVideo,
                    recordingElapsedMs = recordingElapsedMs,
                    isCapturingLivePhoto = isCapturingLivePhoto,
                    livePhotoProgress = livePhotoProgress,
                    livePhotoDurationSec = livePhotoDurationSec,
                    shutterSoundProfile = shutterSoundProfile,
                    landscapeEnabled = landscapeEnabled,
                    histogramEnabled = histogramEnabled,
                    histogramData = histogramData,
                    horizonLevelEnabled = horizonLevelEnabled,
                    horizonLevelState = horizonLevelState,
                    locationTagEnabled = locationTagEnabled,
                    gridEnabled = gridEnabled,
                    splitCompareEnabled = splitCompareEnabled,
                    splitComparePosition = splitComparePosition,
                    shutterTimer = shutterTimer,
                    timerCountdownRemaining = timerCountdownRemaining,
                    favoriteStockUids = favoriteStockUids,
                    recentStockUids = recentStockUids,
                    onboardingTargets = onboardingTargets,
                    updateCheckState = updateCheckState,
                    framelineEnabled = framelineEnabled,
                    framelineFocalMm = framelineFocalMm,
                    framelineCropFactor = framelineCropFactor,
                    focalHudMm = focalHudMm,
                    doubleExposure = doubleExposure,
                    shutterFlashTick = shutterFlashTick,
                    focusPoint = focusPoint,
                    isBakingLut = isBakingLut
                ),
                actions = cameraCallbacks
            )

            // 2) Smooth Fluid Spring Secondary Screen Overlay (Zero camera reload lag on return!)
            AnimatedVisibility(
                visible = screen != AppScreen.CAMERA,
                enter = fadeIn(tween(210)) +
                    slideInVertically(spring(dampingRatio = 0.86f, stiffness = 400f)) { it / 14 } +
                    scaleIn(initialScale = 0.965f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 400f)),
                exit = fadeOut(tween(160)) +
                    slideOutVertically(tween(190)) { it / 14 } +
                    scaleOut(targetScale = 0.97f, animationSpec = tween(170)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(10f)
            ) {
                when (lastOverlayScreen) {
                    AppScreen.GALLERY -> {
                        FilmRollScreen(
                            jobs = jobs,
                            stocks = stocks,
                            papersForStock = viewModel::papersForStock,
                            onBack = { viewModel.navigateTo(AppScreen.CAMERA) },
                            onImportAlbumPhoto = {
                                pickMultiAlbumLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onGenerateContactSheet = viewModel::generateContactSheet,
                            onOpenDoubleExposureStudio = { showDoubleExposureStudio = true },
                            onRedevelop = viewModel::redevelopJob,
                            onRedevelopDoubleExposure = viewModel::redevelopDoubleExposureJob,
                            onUseAsDoubleExposureFirst = viewModel::useGalleryJobAsDoubleExposureFirst,
                            onSaveEditedPhoto = viewModel::saveEditedJobPhoto,
                            onDelete = viewModel::deleteJob,
                            onBatchDelete = viewModel::deleteJobs,
                            onBatchRedevelop = viewModel::batchRedevelopJobs,
                            onBatchExport = viewModel::batchExportJobs
                        )
                    }
                    AppScreen.GUIDE -> {
                        GuideScreen(
                            onBack = { viewModel.navigateTo(AppScreen.CAMERA) },
                            onReplayOnboarding = viewModel::replayOnboarding,
                            onOpenChangelog = { viewModel.navigateTo(AppScreen.CHANGELOG) }
                        )
                    }
                    AppScreen.CHANGELOG -> {
                        ChangelogScreen(
                            onBack = { viewModel.navigateTo(AppScreen.CAMERA) },
                            onOpenGuide = { viewModel.navigateTo(AppScreen.GUIDE) }
                        )
                    }
                    AppScreen.LOGS -> {
                        LogScreen(onBack = { viewModel.navigateTo(AppScreen.CAMERA) })
                    }
                    AppScreen.LICENSES -> {
                        LicensesScreen(
                            engineDiagnostics = diagnostics,
                            stockCount = stocks.size,
                            onBack = { viewModel.navigateTo(AppScreen.CAMERA) }
                        )
                    }
                    AppScreen.CAMERA -> Unit
                }
            }
        }

        val banner = toastMessage ?: if (!engineReady) initStatus else null
        AnimatedVisibility(
            visible = banner != null,
            enter = fadeIn(tween(180)) +
                slideInVertically(spring(dampingRatio = 0.78f, stiffness = 460f)) { -it / 2 } +
                scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.92f, animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(20f)
                .padding(top = 56.dp)
        ) {
            if (banner != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xD8141418))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(text = banner, color = Color.White, fontSize = 12.sp)
                }
            }
        }

        // 3) Precision Optical Spotlight Interactive Onboarding (First-launch & replayable, pixel-exact!)
        AnimatedVisibility(
            visible = onboardingReady &&
                showOnboarding &&
                hasCameraPerm &&
                screen == AppScreen.CAMERA &&
                !showCatalogSheet &&
                !showRecipeSheet &&
                !showDoubleExposureStudio,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(30f)
        ) {
            OnboardingCoachOverlay(
                targets = onboardingTargets,
                onFinish = viewModel::completeOnboarding
            )
        }
    }

    if (showWhatsNew &&
        !showOnboarding &&
        hasCameraPerm &&
        screen == AppScreen.CAMERA &&
        !showCatalogSheet &&
        !showRecipeSheet &&
        !showDoubleExposureStudio
    ) {
        WhatsNewModalDialog(
            onOpenFullChangelog = {
                viewModel.dismissWhatsNew()
                viewModel.navigateTo(AppScreen.CHANGELOG)
            },
            onDismiss = viewModel::dismissWhatsNew
        )
    }

    if (showCatalogSheet) {
        FilmCatalogSheet(
            stocks = stocks,
            selectedUid = recipe.stockUid,
            customPresets = customPresets,
            favoriteStockUids = favoriteStockUids,
            recentStockUids = recentStockUids,
            catalogMemory = catalogMemory,
            onCatalogMemoryChanged = viewModel::updateCatalogMemory,
            onToggleFavorite = viewModel::toggleFavoriteStock,
            onApplyPreset = viewModel::applyPreset,
            onSelect = viewModel::selectStock,
            onDismiss = { showCatalogSheet = false }
        )
    }

    if (showRecipeSheet) {
        RecipeSheet(
            stock = activeStock,
            papers = activePapers,
            recipe = recipe,
            customPresets = customPresets,
            onSavePreset = viewModel::saveCurrentPreset,
            onApplyPreset = viewModel::applyPreset,
            onDeletePreset = viewModel::deletePreset,
            onImportRecipeCode = viewModel::applyImportedRecipeCode,
            onSelectPaper = viewModel::selectPaper,
            onUpdateRecipe = { transform, rebake -> viewModel.updateRecipe(transform, rebake) },
            onDismiss = { showRecipeSheet = false }
        )
    }

    if (showDoubleExposureStudio) {
        DoubleExposureStudioSheet(
            stocks = stocks,
            initialRecipe = recipe,
            onImportUri = viewModel::importSystemImageUri,
            onComposeAndDevelop = viewModel::composeTwoAlbumPhotos,
            onDismiss = { showDoubleExposureStudio = false }
        )
    }
}
