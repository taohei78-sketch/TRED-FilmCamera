// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.camera

import android.content.res.Configuration
import android.graphics.SurfaceTexture
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.spektracam.camera.CameraHardwareState
import app.spektracam.camera.HorizonLevelState
import app.spektracam.gl.FilmPreviewRenderer
import app.spektracam.gl.LiveHistogramData
import app.spektracam.model.CameraLensOption
import app.spektracam.model.CameraUiStyle
import app.spektracam.model.DevelopJob
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.DoubleExposureState
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRebateStyle
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import app.spektracam.model.AppleStylePreset
import app.spektracam.model.FlashMode
import app.spektracam.model.ShootingMode
import app.spektracam.model.ShutterSoundProfile
import app.spektracam.model.ShutterTimerOption
import app.spektracam.model.TiltShiftMode
import app.spektracam.model.VideoBitratePreset
import app.spektracam.model.VideoCodecFormat
import app.spektracam.model.VideoFrameRate
import app.spektracam.model.VideoResolution
import app.spektracam.ui.components.AppleLiquidGlassBottomDeck
import app.spektracam.ui.components.AppleLiquidGlassLandscapeDeck
import app.spektracam.ui.components.AppleLiquidGlassLandscapeViewfinderHud
import app.spektracam.ui.components.AppleLiquidGlassTopHeader
import app.spektracam.ui.components.AppleLiquidGlassViewfinderHud
import app.spektracam.ui.components.ApplePaletteGlyphIcon
import app.spektracam.ui.components.RetroCameraChassisBackdrop
import app.spektracam.ui.components.RetroCanisterFloatingDrawer
import app.spektracam.ui.components.RetroFilmMemoWindowButton
import app.spektracam.ui.components.RetroMechanicalFrameCounter
import app.spektracam.ui.components.RetroMechanicalShutterButton
import app.spektracam.ui.components.VideoBitrateSettings
import app.spektracam.ui.components.BottomRightCameraFilmButton
import app.spektracam.ui.components.CameraViewfinder
import app.spektracam.ui.components.DoubleExposureHudPill
import app.spektracam.ui.components.DoubleExposureMixBar
import app.spektracam.ui.components.DynamicShutterButton
import app.spektracam.ui.components.KelvinColorTempBar
import app.spektracam.ui.components.LiveCaptureBadge
import app.spektracam.ui.components.LiveDurationDialBar
import app.spektracam.ui.components.LiveDurationTopPill
import app.spektracam.ui.components.MillimeterFocalBar
import app.spektracam.ui.components.MinimalSingleSliderBar
import app.spektracam.ui.components.OnboardingTarget
import app.spektracam.ui.components.OnboardingTargetsState
import app.spektracam.ui.components.QuickSettingsSheet
import app.spektracam.ui.components.RealisticFilmCanisterCard
import app.spektracam.ui.components.ShootingModePillBar
import app.spektracam.ui.components.TiltShiftControlBar
import app.spektracam.ui.components.UiStyleSwitchPill
import app.spektracam.ui.components.VideoRecBadge
import app.spektracam.ui.components.VideoSpecQuickPill
import app.spektracam.ui.components.onboardingTarget
import app.spektracam.util.UpdateCheckState
import kotlin.math.abs

private enum class UnifiedControlBar {
    NONE,
    FOCAL_MM,
    EXPOSURE,
    WARMTH,
    LIVE_DURATION,
    TILT_SHIFT,
    APPLE_PALETTE
}

/**
 * Grouped immutable UI state holder for [UnifiedCameraScreen].
 * Keeps Compose method parameter count & Dalvik register pressure tiny (< 80 regs)
 * so ART never hits DEX 255-register VerifyError on any Android 8-17 device!
 */
data class UnifiedCameraUiState(
    val uiStyle: CameraUiStyle,
    val stocks: List<FilmStock>,
    val activeStock: FilmStock?,
    val recipe: FilmRecipe,
    val hw: CameraHardwareState,
    val jobs: List<DevelopJob>,
    val frameCounter: Int,
    val shootingMode: ShootingMode,
    val videoResolution: VideoResolution,
    val videoFrameRate: VideoFrameRate,
    val videoCodecFormat: VideoCodecFormat = VideoCodecFormat.HEVC,
    val videoBitratePreset: VideoBitratePreset = VideoBitratePreset.MAX,
    val videoCustomBitrateMbps: Int = 60,
    val maxHardwareVideoBitrateMbps: Int = 120,
    val isRecordingVideo: Boolean,
    val recordingElapsedMs: Long,
    val isCapturingLivePhoto: Boolean,
    val livePhotoProgress: Float,
    val livePhotoDurationSec: Int,
    val shutterSoundProfile: ShutterSoundProfile,
    val landscapeEnabled: Boolean,
    val histogramEnabled: Boolean,
    val histogramData: LiveHistogramData?,
    val horizonLevelEnabled: Boolean = false,
    val horizonLevelState: HorizonLevelState = HorizonLevelState(),
    val locationTagEnabled: Boolean = false,
    val gridEnabled: Boolean = false,
    val splitCompareEnabled: Boolean = false,
    val splitComparePosition: Float = 0.50f,
    val shutterTimer: ShutterTimerOption = ShutterTimerOption.OFF,
    val timerCountdownRemaining: Int = 0,
    val favoriteStockUids: Set<String> = emptySet(),
    val recentStockUids: List<String> = emptyList(),
    val onboardingTargets: OnboardingTargetsState? = null,
    val updateCheckState: UpdateCheckState,
    val framelineEnabled: Boolean,
    val framelineFocalMm: Int,
    val framelineCropFactor: Float,
    val focalHudMm: Int? = null,
    val doubleExposure: DoubleExposureState,
    val shutterFlashTick: Long,
    val focusPoint: Offset?,
    val isBakingLut: Boolean
)

/**
 * Grouped callback holder for [UnifiedCameraScreen].
 */
class UnifiedCameraCallbacks(
    val onRendererCreated: (FilmPreviewRenderer) -> Unit,
    val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    val onHighlightMeterSample: (Float, Float, Float) -> Unit,
    val onHistogramSample: (LiveHistogramData) -> Unit,
    val onTapFocus: (Float, Float, Offset) -> Unit,
    val onLongPressAeAfLock: (Float, Float, Offset) -> Unit = { _, _, _ -> },
    val onUnlockAeAf: () -> Unit = {},
    val onPinchZoom: (Float) -> Unit,
    val onSelectShootingMode: (ShootingMode) -> Unit,
    val onSelectLiveDurationSec: (Int) -> Unit,
    val onSelectVideoResolution: (VideoResolution) -> Unit,
    val onSelectVideoFrameRate: (VideoFrameRate) -> Unit,
    val onSelectVideoCodec: (VideoCodecFormat) -> Unit = {},
    val onSelectVideoBitratePreset: (VideoBitratePreset) -> Unit = {},
    val onSetVideoCustomBitrateMbps: (Int) -> Unit = {},
    val onCycleVideoResolution: () -> Unit,
    val onCycleVideoFrameRate: () -> Unit,
    val onToggleUiStyle: () -> Unit,
    val onToggleCaptureMode: () -> Unit,
    val onToggleSmartExposure: () -> Unit,
    val onToggleWhiteBorder: () -> Unit,
    val onToggleWhiteBorderExif: () -> Unit = {},
    val onSetWhiteBorderSignature: (String) -> Unit = {},
    val onToggleWhiteBorderExifField: (Int) -> Unit = {},
    val onToggleFrameline: () -> Unit,
    val onSetFramelineFocalMm: (Int) -> Unit,
    val onToggleDoubleExposure: () -> Unit,
    val onToggleHistogram: () -> Unit,
    val onToggleHorizonLevel: () -> Unit = {},
    val onToggleLocationTag: () -> Unit = {},
    val onToggleGrid: () -> Unit = {},
    val onToggleSplitCompare: () -> Unit = {},
    val onSplitComparePositionChange: (Float, Float) -> Unit = { _, _ -> },
    val onSelectShutterTimer: (ShutterTimerOption) -> Unit = {},
    val onCycleShutterTimer: () -> Unit = {},
    val onCancelTimerCountdown: () -> Unit = {},
    val onReplayOnboarding: () -> Unit = {},
    val onCheckForUpdates: () -> Unit,
    val onSetDoubleExposureMode: (DoubleExposureMode) -> Unit,
    val onSetDoubleExposureBalance: (Float) -> Unit,
    val onToggleDoubleExposureFlip: () -> Unit,
    val onRetakeDoubleExposureFirst: () -> Unit,
    val onPickSystemFirstForDe: () -> Unit,
    val onOpenDoubleExposureStudio: () -> Unit,
    val onSelectShutterSound: (ShutterSoundProfile) -> Unit,
    val onToggleLandscape: () -> Unit,
    val onSelectStock: (FilmStock) -> Unit,
    val onSelectLens: (CameraLensOption) -> Unit,
    val onSelectContinuousFocalMm: (Int, Boolean) -> Unit = { _, _ -> },
    val onSetGate: (FilmGate) -> Unit,
    val onSetEv: (Float) -> Unit,
    val onSetWarmth: (Float) -> Unit,
    val onSetTint: (Float) -> Unit,
    val onResetWhiteBalance: () -> Unit,
    val onSetTiltShiftMode: (TiltShiftMode) -> Unit = {},
    val onSetTiltShiftCenter: (Float) -> Unit = {},
    val onSetTiltShiftBandWidth: (Float) -> Unit = {},
    val onSetTiltShiftBlur: (Float) -> Unit = {},
    val onSelectAppleStylePreset: (AppleStylePreset) -> Unit = {},
    val onUpdateAppleToneColor: (Float, Float) -> Unit = { _, _ -> },
    val onUpdateApplePalette: (Float) -> Unit = {},
    val onResetApplePalette: () -> Unit = {},
    val onSettingsSheetVisibleChanged: (Boolean) -> Unit = {},
    val onToggleRebate: () -> Unit,
    val onSelectRebateStyle: (FilmRebateStyle) -> Unit,
    val onCycleDateStamp: () -> Unit,
    val onSetManual: (Boolean, Int?, Long?) -> Unit,
    val onCycleFlash: () -> Unit,
    val onSwitchCamera: () -> Unit,
    val onOpenCatalog: () -> Unit,
    val onOpenRecipe: () -> Unit,
    val onOpenGuide: () -> Unit,
    val onOpenChangelog: () -> Unit = {},
    val onOpenLogs: () -> Unit,
    val onOpenGallery: () -> Unit,
    val onOpenLicenses: () -> Unit,
    val onCapture: () -> Unit
)

/**
 * Unified Zero-Stutter Camera Screen:
 * Keeps ONE SINGLE persistent GLSurfaceView & Camera2 pipeline alive when morphing seamlessly
 * between Minimalist and Classic Retro modes!
 */
@Composable
fun UnifiedCameraScreen(
    ui: UnifiedCameraUiState,
    actions: UnifiedCameraCallbacks
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isRetro = ui.uiStyle == CameraUiStyle.SKEUOMORPHIC

    var activeBar by remember { mutableStateOf(UnifiedControlBar.NONE) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showRetroCanisterDrawer by remember { mutableStateOf(false) }

    LaunchedEffect(ui.shootingMode) {
        if (ui.shootingMode != ShootingMode.LIVE_PHOTO && activeBar == UnifiedControlBar.LIVE_DURATION) {
            activeBar = UnifiedControlBar.NONE
        }
    }
    LaunchedEffect(isRetro, showMoreSheet, activeBar) {
        if (!isRetro || showMoreSheet || activeBar == UnifiedControlBar.APPLE_PALETTE) {
            showRetroCanisterDrawer = false
        }
    }
    LaunchedEffect(showMoreSheet) {
        actions.onSettingsSheetVisibleChanged(showMoreSheet)
    }

    BackHandler(enabled = showRetroCanisterDrawer) {
        showRetroCanisterDrawer = false
    }
    BackHandler(enabled = activeBar == UnifiedControlBar.APPLE_PALETTE && !showMoreSheet) {
        activeBar = UnifiedControlBar.NONE
    }

    val orderedRetroStocks = remember(ui.stocks, ui.favoriteStockUids, ui.recentStockUids) {
        if (ui.favoriteStockUids.isEmpty() && ui.recentStockUids.isEmpty()) {
            ui.stocks
        } else {
            val recentRank = ui.recentStockUids.withIndex().associate { it.value to it.index }
            ui.stocks.sortedWith(
                compareBy<FilmStock> { if (it.uid in ui.favoriteStockUids) 0 else if (it.uid in recentRank) 1 else 2 }
                    .thenBy { recentRank[it.uid] ?: 9999 }
            )
        }
    }

    val chassisBg by animateColorAsState(
        targetValue = if (isRetro) Color(0xFF0E0E11) else Color.Black,
        animationSpec = tween(260),
        label = "chassisBg"
    )
    // Pure RenderThread GPU animation progress (0 = Minimal, 1 = Retro) — ZERO GLSurfaceView resize!
    val retroProgress by animateFloatAsState(
        targetValue = if (isRetro) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "retroProgress"
    )

    val showFramelineInViewfinder = ui.framelineEnabled && !ui.hw.isFrontCamera

    Box(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
            UnifiedLandscapeCameraLayout(
                ui = ui,
                actions = actions,
                isRetro = isRetro,
                chassisBg = chassisBg,
                activeBar = activeBar,
                showFramelineInViewfinder = showFramelineInViewfinder,
                onSetActiveBar = { activeBar = it },
                onOpenMoreSheet = { showMoreSheet = true }
            )
        } else {
            UnifiedPortraitCameraLayout(
                ui = ui,
                actions = actions,
                isRetro = isRetro,
                chassisBg = chassisBg,
                retroProgress = retroProgress,
                activeBar = activeBar,
                showFramelineInViewfinder = showFramelineInViewfinder,
                onSetActiveBar = { activeBar = it },
                onOpenRetroCanisterDrawer = { showRetroCanisterDrawer = true },
                onOpenMoreSheet = { showMoreSheet = true }
            )
        }

        // Retro Mode Floating 35mm Canister Quick-Swap Drawer (pops over bottom deck — ZERO Viewfinder Shrink!)
        AnimatedVisibility(
            visible = !isLandscape && isRetro && showRetroCanisterDrawer && !showMoreSheet,
            enter = fadeIn(tween(200)) +
                slideInVertically(spring(dampingRatio = 0.82f, stiffness = 360f)) { it / 6 } +
                scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f)),
            exit = fadeOut(tween(150)) + slideOutVertically(tween(170)) { it / 6 },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(15f)
        ) {
            RetroCanisterFloatingDrawer(
                stocks = orderedRetroStocks,
                activeStockUid = ui.activeStock?.uid,
                favoriteStockUids = ui.favoriteStockUids,
                onSelectStock = actions.onSelectStock,
                onOpenFullCatalog = actions.onOpenCatalog,
                onClose = { showRetroCanisterDrawer = false }
            )
        }

        // Native 120Hz/144Hz In-Activity Settings Overlay (zero Dialog window 60Hz throttling!)
        AnimatedVisibility(
            visible = showMoreSheet,
            enter = fadeIn(tween(200)) +
                slideInVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) { it / 6 } +
                scaleIn(initialScale = 0.97f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)),
            exit = fadeOut(tween(150)) + slideOutVertically(tween(170)) { it / 6 },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(25f)
        ) {
            QuickSettingsSheet(
                uiStyle = ui.uiStyle,
                recipe = ui.recipe,
                framelineEnabled = showFramelineInViewfinder,
                doubleExposureEnabled = ui.doubleExposure.enabled,
                histogramEnabled = ui.histogramEnabled,
                horizonLevelEnabled = ui.horizonLevelEnabled,
                locationTagEnabled = ui.locationTagEnabled,
                splitCompareEnabled = ui.splitCompareEnabled,
                shutterTimer = ui.shutterTimer,
                shutterSoundProfile = ui.shutterSoundProfile,
                videoResolution = ui.videoResolution,
                videoFrameRate = ui.videoFrameRate,
                videoBitrateSettings = VideoBitrateSettings(
                    codecFormat = ui.videoCodecFormat,
                    preset = ui.videoBitratePreset,
                    customMbps = ui.videoCustomBitrateMbps,
                    maxHardwareMbps = ui.maxHardwareVideoBitrateMbps,
                    onSelectCodec = actions.onSelectVideoCodec,
                    onSelectPreset = actions.onSelectVideoBitratePreset,
                    onSetCustomMbps = actions.onSetVideoCustomBitrateMbps
                ),
                landscapeEnabled = ui.landscapeEnabled,
                showGrid = ui.gridEnabled,
                updateCheckState = ui.updateCheckState,
                onCheckForUpdates = actions.onCheckForUpdates,
                onToggleUiStyle = actions.onToggleUiStyle,
                onToggleCaptureMode = actions.onToggleCaptureMode,
                onToggleSmartExposure = actions.onToggleSmartExposure,
                onToggleWhiteBorder = actions.onToggleWhiteBorder,
                onToggleWhiteBorderExif = actions.onToggleWhiteBorderExif,
                onSetWhiteBorderSignature = actions.onSetWhiteBorderSignature,
                onToggleWhiteBorderExifField = actions.onToggleWhiteBorderExifField,
                onToggleFrameline = actions.onToggleFrameline,
                onToggleDoubleExposure = actions.onToggleDoubleExposure,
                onToggleHistogram = actions.onToggleHistogram,
                onToggleHorizonLevel = actions.onToggleHorizonLevel,
                onToggleLocationTag = actions.onToggleLocationTag,
                onToggleSplitCompare = actions.onToggleSplitCompare,
                onSelectShutterTimer = actions.onSelectShutterTimer,
                onReplayOnboarding = actions.onReplayOnboarding,
                onOpenDoubleExposureStudio = actions.onOpenDoubleExposureStudio,
                onSelectShutterSound = actions.onSelectShutterSound,
                onSelectVideoResolution = actions.onSelectVideoResolution,
                onSelectVideoFrameRate = actions.onSelectVideoFrameRate,
                onToggleLandscape = actions.onToggleLandscape,
                onToggleGrid = actions.onToggleGrid,
                onToggleRebate = actions.onToggleRebate,
                onSelectRebateStyle = actions.onSelectRebateStyle,
                onCycleDateStamp = actions.onCycleDateStamp,
                onOpenRecipe = actions.onOpenRecipe,
                onOpenGuide = actions.onOpenGuide,
                onOpenChangelog = actions.onOpenChangelog,
                onOpenLogs = actions.onOpenLogs,
                onOpenLicenses = actions.onOpenLicenses,
                onDismiss = { showMoreSheet = false }
            )
        }
    }
}

@Composable
private fun UnifiedLandscapeCameraLayout(
    ui: UnifiedCameraUiState,
    actions: UnifiedCameraCallbacks,
    isRetro: Boolean,
    chassisBg: Color,
    activeBar: UnifiedControlBar,
    showFramelineInViewfinder: Boolean,
    onSetActiveBar: (UnifiedControlBar) -> Unit,
    onOpenMoreSheet: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val baseWideMm = ui.hw.availableLenses.firstOrNull { it.id == "main" }?.focalEqMm ?: 24
    val isPaletteMode = activeBar == UnifiedControlBar.APPLE_PALETTE

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(chassisBg)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isPaletteMode) {
            LandscapeLeftIconRail(
                ui = ui,
                actions = actions,
                chassisBg = chassisBg,
                activeBar = activeBar,
                onSetActiveBar = onSetActiveBar,
                onOpenMoreSheet = onOpenMoreSheet
            )
            Spacer(Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!isPaletteMode) {
                LandscapeTopHudRow(
                    ui = ui,
                    actions = actions,
                    isRetro = isRetro,
                    chassisBg = chassisBg,
                    activeBar = activeBar,
                    onSetActiveBar = onSetActiveBar
                )
            }

            // Single persistent unobstructed viewfinder (maximizes height in normal & full-height in Palette Mode!)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .zIndex(0f)
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                CameraViewfinder(
                    modifier = Modifier.fillMaxSize(),
                    gate = ui.recipe.gate,
                    evStops = ui.hw.evCompensationStops,
                    shutterFlashTick = ui.shutterFlashTick,
                    focusPoint = ui.focusPoint,
                    aeAfLocked = ui.hw.aeAfLocked,
                    isBakingLut = ui.isBakingLut,
                    showGridLines = ui.gridEnabled,
                    splitCompareEnabled = ui.splitCompareEnabled && !ui.doubleExposure.enabled && !isPaletteMode,
                    splitComparePosition = ui.splitComparePosition,
                    tiltShiftMode = ui.recipe.tiltShiftMode,
                    tiltShiftCenter = ui.recipe.tiltShiftCenter,
                    tiltShiftBandWidth = ui.recipe.tiltShiftBandWidth,
                    showTiltShiftGuide = activeBar == UnifiedControlBar.TILT_SHIFT,
                    framelineEnabled = showFramelineInViewfinder,
                    framelineFocalMm = ui.framelineFocalMm,
                    framelineCropFactor = ui.framelineCropFactor,
                    focalHudMm = ui.focalHudMm,
                    histogramEnabled = ui.histogramEnabled,
                    histogramData = ui.histogramData,
                    horizonLevelEnabled = ui.horizonLevelEnabled,
                    horizonLevelState = ui.horizonLevelState,
                    timerCountdownRemaining = ui.timerCountdownRemaining,
                    onCancelTimerCountdown = actions.onCancelTimerCountdown,
                    maskColor = chassisBg,
                    onRendererCreated = actions.onRendererCreated,
                    onSurfaceTextureReady = actions.onSurfaceTextureReady,
                    onHighlightMeterSample = actions.onHighlightMeterSample,
                    onHistogramSample = actions.onHistogramSample,
                    onTapFocus = actions.onTapFocus,
                    onLongPressAeAfLock = actions.onLongPressAeAfLock,
                    onUnlockAeAf = actions.onUnlockAeAf,
                    onSplitComparePositionChange = actions.onSplitComparePositionChange,
                    onDragEv = actions.onSetEv,
                    onPinchZoom = actions.onPinchZoom
                )

                val sw = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val sh = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val targetRatio = when {
                    ui.recipe.gate == FilmGate.FULL -> 4f / 3f
                    ui.recipe.gate.isPanoramic -> ui.recipe.gate.aspectW / ui.recipe.gate.aspectH
                    else -> maxOf(ui.recipe.gate.aspectW, ui.recipe.gate.aspectH) /
                        minOf(ui.recipe.gate.aspectW, ui.recipe.gate.aspectH)
                }
                val fw = (if (sw / sh > targetRatio) sh * targetRatio else sw).coerceIn(1f, sw)
                val fh = (if (sw / sh > targetRatio) sh else sw / targetRatio).coerceIn(1f, sh)
                val density = LocalDensity.current

                androidx.compose.animation.AnimatedVisibility(
                    visible = isPaletteMode,
                    enter = fadeIn(tween(240)) + scaleIn(initialScale = 0.95f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f)),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(140)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                ) {
                    AppleLiquidGlassLandscapeViewfinderHud(
                        preset = ui.recipe.appleStylePreset,
                        tone = ui.recipe.appleTone,
                        color = ui.recipe.appleColor,
                        palette = ui.recipe.applePalette,
                        gateLabel = ui.recipe.gate.shortLabel,
                        stageHeightDp = with(density) { sh.toDp() },
                        frameWidthDp = with(density) { fw.toDp() },
                        frameHeightDp = with(density) { fh.toDp() },
                        onCycleGate = {
                            val next = FilmGate.entries[(FilmGate.entries.indexOf(ui.recipe.gate) + 1) % FilmGate.entries.size]
                            actions.onSetGate(next)
                        },
                        onSelectPreset = actions.onSelectAppleStylePreset
                    )
                }
            }

            if (!isPaletteMode) {
                Spacer(Modifier.height(4.dp))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        activeBar == UnifiedControlBar.LIVE_DURATION && ui.shootingMode == ShootingMode.LIVE_PHOTO -> {
                            LiveDurationDialBar(
                                selectedSec = ui.livePhotoDurationSec,
                                disabled = ui.isCapturingLivePhoto,
                                onSelectSec = actions.onSelectLiveDurationSec
                            )
                        }
                        activeBar == UnifiedControlBar.TILT_SHIFT -> {
                            TiltShiftControlBar(
                                mode = ui.recipe.tiltShiftMode,
                                center = ui.recipe.tiltShiftCenter,
                                bandWidth = ui.recipe.tiltShiftBandWidth,
                                blur = ui.recipe.tiltShiftBlur,
                                onSelectMode = { mode ->
                                    actions.onSetTiltShiftMode(mode)
                                    if (mode == TiltShiftMode.OFF) {
                                        onSetActiveBar(UnifiedControlBar.NONE)
                                    }
                                },
                                onSetCenter = actions.onSetTiltShiftCenter,
                                onSetBandWidth = actions.onSetTiltShiftBandWidth,
                                onSetBlur = actions.onSetTiltShiftBlur
                            )
                        }
                        activeBar == UnifiedControlBar.WARMTH -> {
                            KelvinColorTempBar(
                                warmth = ui.recipe.warmth,
                                tint = ui.recipe.tint,
                                onSetWarmth = actions.onSetWarmth,
                                onSetTint = actions.onSetTint,
                                onReset = actions.onResetWhiteBalance
                            )
                        }
                        ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame -> {
                            DoubleExposureMixBar(
                                state = ui.doubleExposure,
                                onSelectMode = actions.onSetDoubleExposureMode,
                                onSetBalance = actions.onSetDoubleExposureBalance
                            )
                        }
                        !ui.hw.isFrontCamera && ui.hw.availableLenses.isNotEmpty() -> {
                            MillimeterFocalBar(
                                lenses = ui.hw.availableLenses,
                                activeLensId = ui.hw.activeLensId,
                                activeFocalEqMm = ui.hw.activeFocalEqMm,
                                onSelectLens = { lens ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    actions.onSelectLens(lens)
                                },
                                onSelectContinuousMm = actions.onSelectContinuousFocalMm,
                                framelineEnabled = showFramelineInViewfinder,
                                framelineFocalMm = ui.framelineFocalMm,
                                baseWideMm = baseWideMm,
                                onToggleFrameline = actions.onToggleFrameline,
                                onSetFramelineFocalMm = actions.onSetFramelineFocalMm
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        AnimatedContent(
            targetState = isPaletteMode,
            transitionSpec = {
                if (targetState) {
                    (fadeIn(tween(240)) +
                        slideInHorizontally(spring(dampingRatio = 0.84f, stiffness = 360f)) { it / 3 } +
                        scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f))) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally(tween(150)) { it / 4 }) using SizeTransform(clip = false) { _, _ -> snap() }
                } else {
                    (fadeIn(tween(210)) + slideInHorizontally(spring(dampingRatio = 0.84f, stiffness = 380f)) { it / 4 }) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally(tween(150)) { it / 3 }) using SizeTransform(clip = false) { _, _ -> snap() }
                }
            },
            label = "landscapeRightDeck",
            modifier = Modifier
                .fillMaxHeight()
                .zIndex(2f)
                .background(chassisBg)
        ) { paletteOpen ->
            if (paletteOpen) {
                AppleLiquidGlassLandscapeDeck(
                    preset = ui.recipe.appleStylePreset,
                    tone = ui.recipe.appleTone,
                    color = ui.recipe.appleColor,
                    palette = ui.recipe.applePalette,
                    onUpdateToneColor = actions.onUpdateAppleToneColor,
                    onUpdatePalette = actions.onUpdateApplePalette,
                    onReset = actions.onResetApplePalette,
                    onCapture = actions.onCapture,
                    onClose = { onSetActiveBar(UnifiedControlBar.NONE) },
                    modifier = Modifier.fillMaxHeight()
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(78.dp)
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BottomRightCameraFilmButton(
                        activeStock = ui.activeStock,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.onOpenCatalog()
                        }
                    )

                    if (isRetro) {
                        RetroMechanicalShutterButton(
                            shootingMode = ui.shootingMode,
                            isCapturing = ui.hw.isCapturing,
                            isRecordingVideo = ui.isRecordingVideo,
                            isCapturingLivePhoto = ui.isCapturingLivePhoto,
                            livePhotoProgress = ui.livePhotoProgress,
                            isDoubleExposureStep2 = ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame,
                            size = 68.dp,
                            onClick = actions.onCapture
                        )
                    } else {
                        DynamicShutterButton(
                            shootingMode = ui.shootingMode,
                            isCapturing = ui.hw.isCapturing,
                            isRecordingVideo = ui.isRecordingVideo,
                            isCapturingLivePhoto = ui.isCapturingLivePhoto,
                            livePhotoProgress = ui.livePhotoProgress,
                            isDoubleExposureStep2 = ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame,
                            isRetroStyle = false,
                            size = 68.dp,
                            onClick = actions.onCapture
                        )
                    }

                    GalleryThumbButton(
                        jobs = ui.jobs,
                        onClick = actions.onOpenGallery,
                        modifier = Modifier.size(46.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LandscapeLeftIconRail(
    ui: UnifiedCameraUiState,
    actions: UnifiedCameraCallbacks,
    chassisBg: Color,
    activeBar: UnifiedControlBar,
    onSetActiveBar: (UnifiedControlBar) -> Unit,
    onOpenMoreSheet: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val flashIcon = flashIconFor(ui.hw.flashMode)
    val flashTint = flashTintFor(ui.hw.flashMode)
    // Spacious 7-icon column (224dp total) — never clips Cameraswitch on any landscape aspect ratio!
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(42.dp)
            .zIndex(2f)
            .background(chassisBg)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        UnifiedIconBtn(Icons.Default.MoreHoriz, "Settings", size = 32.dp, iconSize = 18.dp, onClick = onOpenMoreSheet)
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (ui.recipe.smartExposureEnabled) Color.White else Color.Transparent)
                .border(1.1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    actions.onToggleSmartExposure()
                },
            contentAlignment = Alignment.Center
        ) {
            Text("A", color = if (ui.recipe.smartExposureEnabled) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        UnifiedIconBtn(
            icon = Icons.Default.Thermostat,
            desc = "White Balance",
            tint = if (activeBar == UnifiedControlBar.WARMTH || abs(ui.recipe.warmth) > 0.04f) Color(0xFF8CC8FF) else Color.White.copy(alpha = 0.86f),
            size = 32.dp,
            iconSize = 18.dp,
            onClick = {
                onSetActiveBar(if (activeBar == UnifiedControlBar.WARMTH) UnifiedControlBar.NONE else UnifiedControlBar.WARMTH)
            }
        )
        UnifiedIconBtn(
            icon = Icons.Default.BlurOn,
            desc = "Tilt-Shift Miniature",
            tint = if (activeBar == UnifiedControlBar.TILT_SHIFT || ui.recipe.tiltShiftMode != TiltShiftMode.OFF) Color(0xFFE8B84B) else Color.White.copy(alpha = 0.86f),
            size = 32.dp,
            iconSize = 18.dp,
            onClick = {
                val opening = activeBar != UnifiedControlBar.TILT_SHIFT
                onSetActiveBar(if (opening) UnifiedControlBar.TILT_SHIFT else UnifiedControlBar.NONE)
                if (opening && ui.recipe.tiltShiftMode == TiltShiftMode.OFF) {
                    actions.onSetTiltShiftMode(TiltShiftMode.HORIZONTAL)
                }
            }
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSetActiveBar(
                        if (activeBar == UnifiedControlBar.APPLE_PALETTE) UnifiedControlBar.NONE
                        else UnifiedControlBar.APPLE_PALETTE
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            ApplePaletteGlyphIcon(
                tint = if (activeBar == UnifiedControlBar.APPLE_PALETTE || ui.recipe.isApplePaletteActive) {
                    Color(0xFFFFD60A)
                } else Color.White.copy(alpha = 0.86f),
                size = 17.dp
            )
        }
        UnifiedIconBtn(flashIcon, "Flash", tint = flashTint, size = 32.dp, iconSize = 18.dp, onClick = actions.onCycleFlash)
        UnifiedIconBtn(Icons.Default.Cameraswitch, "Flip", size = 32.dp, iconSize = 18.dp, onClick = actions.onSwitchCamera)
    }
}

@Composable
private fun LandscapeTopHudRow(
    ui: UnifiedCameraUiState,
    actions: UnifiedCameraCallbacks,
    isRetro: Boolean,
    chassisBg: Color,
    activeBar: UnifiedControlBar,
    onSetActiveBar: (UnifiedControlBar) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(2f)
            .background(chassisBg)
            .padding(bottom = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF161618))
                    .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                    .clickable {
                        val next = FilmGate.entries[(FilmGate.entries.indexOf(ui.recipe.gate) + 1) % FilmGate.entries.size]
                        actions.onSetGate(next)
                    }
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(ui.recipe.gate.shortLabel, color = Color.White, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
            }
            when (ui.shootingMode) {
                ShootingMode.PHOTO -> {
                    DoubleExposureHudPill(
                        state = ui.doubleExposure,
                        onToggleMode = actions.onToggleDoubleExposure,
                        onFlipFirst = actions.onToggleDoubleExposureFlip,
                        onRetakeFirst = actions.onRetakeDoubleExposureFirst,
                        onPickSystemFirst = actions.onPickSystemFirstForDe,
                        onOpenTwoPhotoStudio = actions.onOpenDoubleExposureStudio
                    )
                }
                ShootingMode.VIDEO -> {
                    VideoSpecQuickPill(
                        resolution = ui.videoResolution,
                        frameRate = ui.videoFrameRate,
                        disabled = ui.isRecordingVideo,
                        onCycleResolution = actions.onCycleVideoResolution,
                        onCycleFrameRate = actions.onCycleVideoFrameRate
                    )
                }
                ShootingMode.LIVE_PHOTO -> {
                    LiveDurationTopPill(
                        durationSec = ui.livePhotoDurationSec,
                        expanded = activeBar == UnifiedControlBar.LIVE_DURATION,
                        disabled = ui.isCapturingLivePhoto,
                        onClick = {
                            onSetActiveBar(
                                if (activeBar == UnifiedControlBar.LIVE_DURATION) UnifiedControlBar.NONE
                                else UnifiedControlBar.LIVE_DURATION
                            )
                        }
                    )
                }
            }
            if (isRetro) {
                Text(
                    text = "%02d/36".format(ui.frameCounter),
                    color = Color(0xFFF2A640),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            UnifiedIconBtn(
                icon = Icons.Default.Compare,
                desc = "Split Compare",
                tint = if (ui.splitCompareEnabled) Color(0xFFE8B84B) else Color.White.copy(alpha = 0.82f),
                size = 28.dp,
                iconSize = 16.dp,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    actions.onToggleSplitCompare()
                }
            )
            UnifiedIconBtn(
                icon = Icons.Default.Tune,
                desc = "Recipe",
                size = 28.dp,
                iconSize = 16.dp,
                onClick = actions.onOpenRecipe
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                ui.isRecordingVideo -> VideoRecBadge(elapsedMs = ui.recordingElapsedMs)
                ui.isCapturingLivePhoto -> LiveCaptureBadge(
                    progress = ui.livePhotoProgress,
                    durationSec = ui.livePhotoDurationSec
                )
                else -> ShootingModePillBar(
                    currentMode = ui.shootingMode,
                    disabled = ui.isRecordingVideo || ui.isCapturingLivePhoto,
                    onSelectMode = actions.onSelectShootingMode
                )
            }
            UiStyleSwitchPill(currentStyle = ui.uiStyle, onToggle = actions.onToggleUiStyle)
        }
    }
}

@Composable
private fun UnifiedPortraitCameraLayout(
    ui: UnifiedCameraUiState,
    actions: UnifiedCameraCallbacks,
    isRetro: Boolean,
    chassisBg: Color,
    retroProgress: Float,
    activeBar: UnifiedControlBar,
    showFramelineInViewfinder: Boolean,
    onSetActiveBar: (UnifiedControlBar) -> Unit,
    onOpenRetroCanisterDrawer: () -> Unit,
    onOpenMoreSheet: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val baseWideMm = ui.hw.availableLenses.firstOrNull { it.id == "main" }?.focalEqMm ?: 24
    val activeLens = ui.hw.availableLenses.firstOrNull { it.id == ui.hw.activeLensId }
        ?: ui.hw.availableLenses.firstOrNull()
    val currentMm = if (ui.framelineEnabled && !ui.hw.isFrontCamera) {
        ui.framelineFocalMm
    } else if (ui.hw.activeFocalEqMm > 0) {
        ui.hw.activeFocalEqMm
    } else {
        activeLens?.focalEqMm ?: 24
    }
    val flashIcon = flashIconFor(ui.hw.flashMode)
    val flashTint = flashTintFor(ui.hw.flashMode)
    val capsuleIdleBg = if (isRetro) Color(0xFF191A20) else Color(0xFF161618)
    val capsuleIdleBorder = if (isRetro) Color(0xFF3A3C46) else Color.White.copy(alpha = 0.13f)
    val isPaletteMode = activeBar == UnifiedControlBar.APPLE_PALETTE

    // Portrait Seamless Unified Layout: ONE unbroken full-size CameraViewfinder across Minimal <-> Retro <-> Palette Mode!
    // Retro Mode renders a tactile Leica M6 / Contax T2 brushed titanium & vulcanite leatherette chassis.
    // Dedicated Apple Palette Mode replaces top bar & bottom deck completely (ZERO background buttons bleeding through!).
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(chassisBg)
    ) {
        if (!isPaletteMode) {
            RetroCameraChassisBackdrop(alpha = retroProgress)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1) Top Bar: Seamless Spring Morph between Normal Top Utility Bar & Apple Liquid Glass Header
            AnimatedContent(
                targetState = isPaletteMode,
                transitionSpec = {
                    if (targetState) {
                        (fadeIn(tween(240)) +
                            slideInVertically(spring(dampingRatio = 0.84f, stiffness = 400f)) { -it / 2 } +
                            scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 400f))) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(150)) { -it / 3 }) using SizeTransform(clip = false) { _, _ -> snap() }
                    } else {
                        (fadeIn(tween(220)) + slideInVertically(spring(dampingRatio = 0.84f, stiffness = 400f)) { -it / 3 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(150)) { -it / 2 } + scaleOut(targetScale = 0.94f, animationSpec = tween(140))) using SizeTransform(clip = false) { _, _ -> snap() }
                    }
                },
                label = "portraitTopBarMorph",
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f)
            ) { paletteHeader ->
                if (paletteHeader) {
                    AppleLiquidGlassTopHeader(
                        preset = ui.recipe.appleStylePreset,
                        tone = ui.recipe.appleTone,
                        color = ui.recipe.appleColor,
                        palette = ui.recipe.applePalette,
                        gateLabel = ui.recipe.gate.shortLabel,
                        onCycleGate = {
                            val next = FilmGate.entries[(FilmGate.entries.indexOf(ui.recipe.gate) + 1) % FilmGate.entries.size]
                            actions.onSetGate(next)
                        },
                        onClose = { onSetActiveBar(UnifiedControlBar.NONE) },
                        modifier = Modifier
                            .height(48.dp)
                            .background(chassisBg)
                    )
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val topBarBgModifier = if (isRetro) {
                            Modifier.background(
                                Brush.verticalGradient(listOf(Color(0xFF1B1C20), Color(0xFF121317)))
                            )
                        } else {
                            Modifier.background(chassisBg)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(topBarBgModifier)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .onboardingTarget(ui.onboardingTargets, OnboardingTarget.TOP_UTILITY),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(
                            visible = isRetro && !ui.doubleExposure.enabled,
                            enter = fadeIn(tween(220)),
                            exit = fadeOut(tween(180))
                        ) {
                            RetroMechanicalFrameCounter(frameCounter = ui.frameCounter)
                        }

                        when (ui.shootingMode) {
                            ShootingMode.PHOTO -> {
                                DoubleExposureHudPill(
                                    state = ui.doubleExposure,
                                    onToggleMode = actions.onToggleDoubleExposure,
                                    onFlipFirst = actions.onToggleDoubleExposureFlip,
                                    onRetakeFirst = actions.onRetakeDoubleExposureFirst,
                                    onPickSystemFirst = actions.onPickSystemFirstForDe,
                                    onOpenTwoPhotoStudio = actions.onOpenDoubleExposureStudio
                                )
                            }
                            ShootingMode.VIDEO -> {
                                VideoSpecQuickPill(
                                    resolution = ui.videoResolution,
                                    frameRate = ui.videoFrameRate,
                                    disabled = ui.isRecordingVideo,
                                    onCycleResolution = actions.onCycleVideoResolution,
                                    onCycleFrameRate = actions.onCycleVideoFrameRate
                                )
                            }
                            ShootingMode.LIVE_PHOTO -> {
                                LiveDurationTopPill(
                                    durationSec = ui.livePhotoDurationSec,
                                    expanded = activeBar == UnifiedControlBar.LIVE_DURATION,
                                    disabled = ui.isCapturingLivePhoto,
                                    onClick = {
                                        onSetActiveBar(
                                            if (activeBar == UnifiedControlBar.LIVE_DURATION) UnifiedControlBar.NONE
                                            else UnifiedControlBar.LIVE_DURATION
                                        )
                                    }
                                )
                            }
                        }

                        if (ui.isRecordingVideo) {
                            VideoRecBadge(elapsedMs = ui.recordingElapsedMs)
                        } else if (ui.isCapturingLivePhoto) {
                            LiveCaptureBadge(
                                progress = ui.livePhotoProgress,
                                durationSec = ui.livePhotoDurationSec
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (ui.shutterTimer != ShutterTimerOption.OFF && !ui.doubleExposure.enabled && ui.shootingMode != ShootingMode.VIDEO) {
                            Row(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFF1D1A12))
                                    .border(0.75.dp, Color(0xFFE8B84B).copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        actions.onCycleShutterTimer()
                                    }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.Timer, contentDescription = "Self-Timer", tint = Color(0xFFE8B84B), modifier = Modifier.size(12.dp))
                                Text(ui.shutterTimer.label, color = Color(0xFFE8B84B), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }

                        if (ui.recipe.whiteBorderEnabled && !ui.doubleExposure.enabled) {
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFFF2F2F4))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        actions.onToggleWhiteBorder()
                                    }
                                    .padding(horizontal = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("White Border", color = Color.Black, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        // Optical Tilt-Shift Miniature ("Tilt / Miniature") Top-Bar Icon Button
                        if (!ui.doubleExposure.enabled) {
                            val tiltOpen = activeBar == UnifiedControlBar.TILT_SHIFT
                            val tiltActive = ui.recipe.tiltShiftMode != TiltShiftMode.OFF
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            tiltOpen -> Color(0xFFE8B84B)
                                            tiltActive -> Color(0xFF282112)
                                            else -> capsuleIdleBg
                                        }
                                    )
                                    .border(
                                        width = if (tiltOpen || tiltActive) 0.9.dp else 0.6.dp,
                                        color = if (tiltOpen || tiltActive) Color(0xFFE8B84B) else capsuleIdleBorder,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val opening = !tiltOpen
                                        onSetActiveBar(if (opening) UnifiedControlBar.TILT_SHIFT else UnifiedControlBar.NONE)
                                        if (opening && !tiltActive) {
                                            actions.onSetTiltShiftMode(TiltShiftMode.HORIZONTAL)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BlurOn,
                                    contentDescription = "Tilt-Shift Miniature",
                                    tint = when {
                                        tiltOpen -> Color.Black
                                        tiltActive -> Color(0xFFE8B84B)
                                        else -> Color.White.copy(alpha = 0.88f)
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (!ui.doubleExposure.enabled && ui.shootingMode != ShootingMode.VIDEO) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (ui.splitCompareEnabled) Color(0xFFE8B84B) else capsuleIdleBg)
                                    .border(
                                        width = if (ui.splitCompareEnabled) 0.9.dp else 0.6.dp,
                                        color = if (ui.splitCompareEnabled) Color(0xFFE8B84B) else capsuleIdleBorder,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        actions.onToggleSplitCompare()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Compare,
                                    contentDescription = "Split Compare",
                                    tint = if (ui.splitCompareEnabled) Color.Black else Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (!ui.doubleExposure.enabled) {
                            UiStyleSwitchPill(
                                currentStyle = ui.uiStyle,
                                onToggle = actions.onToggleUiStyle
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF161618))
                                .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable(onClick = onOpenMoreSheet),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreHoriz,
                                contentDescription = "Camera Settings",
                                tint = Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (isRetro) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .zIndex(2f)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xFF1D1E23),
                                        Color(0xFF454852),
                                        Color(0xFF2B2D35),
                                        Color(0xFF454852),
                                        Color(0xFF1D1E23)
                                    )
                                )
                            )
                    )
                    Spacer(Modifier.height(4.dp))
                }
                    }
                }
            }

            // 2) SINGLE PERSISTENT FULL-SIZE VIEWFINDER STAGE (ZERO recreation & ZERO resize across Minimal / Retro / Palette!)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .zIndex(0f)
                    .clipToBounds()
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                CameraViewfinder(
                    modifier = Modifier.fillMaxSize(),
                    gate = ui.recipe.gate,
                    evStops = ui.hw.evCompensationStops,
                    shutterFlashTick = ui.shutterFlashTick,
                    focusPoint = ui.focusPoint,
                    aeAfLocked = ui.hw.aeAfLocked,
                    isBakingLut = ui.isBakingLut,
                    showGridLines = ui.gridEnabled,
                    splitCompareEnabled = ui.splitCompareEnabled && !ui.doubleExposure.enabled && !isPaletteMode,
                    splitComparePosition = ui.splitComparePosition,
                    tiltShiftMode = ui.recipe.tiltShiftMode,
                    tiltShiftCenter = ui.recipe.tiltShiftCenter,
                    tiltShiftBandWidth = ui.recipe.tiltShiftBandWidth,
                    showTiltShiftGuide = activeBar == UnifiedControlBar.TILT_SHIFT,
                    framelineEnabled = showFramelineInViewfinder,
                    framelineFocalMm = ui.framelineFocalMm,
                    framelineCropFactor = ui.framelineCropFactor,
                    focalHudMm = ui.focalHudMm,
                    histogramEnabled = ui.histogramEnabled,
                    histogramData = ui.histogramData,
                    horizonLevelEnabled = ui.horizonLevelEnabled,
                    horizonLevelState = ui.horizonLevelState,
                    timerCountdownRemaining = ui.timerCountdownRemaining,
                    onCancelTimerCountdown = actions.onCancelTimerCountdown,
                    onboardingTargets = ui.onboardingTargets,
                    extraBottomInsetDp = 0f,
                    maskColor = Color.Black,
                    maskColorProvider = { chassisBg },
                    onRendererCreated = actions.onRendererCreated,
                    onSurfaceTextureReady = actions.onSurfaceTextureReady,
                    onHighlightMeterSample = actions.onHighlightMeterSample,
                    onHistogramSample = actions.onHistogramSample,
                    onTapFocus = actions.onTapFocus,
                    onLongPressAeAfLock = actions.onLongPressAeAfLock,
                    onUnlockAeAf = actions.onUnlockAeAf,
                    onSplitComparePositionChange = actions.onSplitComparePositionChange,
                    onDragEv = actions.onSetEv,
                    onPinchZoom = actions.onPinchZoom
                )

                val sw = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val sh = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val targetRatio = when {
                    ui.recipe.gate == FilmGate.FULL -> 3f / 4f
                    ui.recipe.gate.isPanoramic -> ui.recipe.gate.aspectW / ui.recipe.gate.aspectH
                    else -> minOf(ui.recipe.gate.aspectW, ui.recipe.gate.aspectH) /
                        maxOf(ui.recipe.gate.aspectW, ui.recipe.gate.aspectH)
                }
                val fw = (if (sw / sh > targetRatio) sh * targetRatio else sw).coerceIn(1f, sw)
                val fh = (if (sw / sh > targetRatio) sh else sw / targetRatio).coerceIn(1f, sh)
                val density = LocalDensity.current

                androidx.compose.animation.AnimatedVisibility(
                    visible = isPaletteMode,
                    enter = fadeIn(tween(250)) + scaleIn(initialScale = 0.95f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f)),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.96f, animationSpec = tween(140)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                ) {
                    AppleLiquidGlassViewfinderHud(
                        preset = ui.recipe.appleStylePreset,
                        stageHeightDp = with(density) { sh.toDp() },
                        frameWidthDp = with(density) { fw.toDp() },
                        frameHeightDp = with(density) { fh.toDp() },
                        onSelectPreset = actions.onSelectAppleStylePreset,
                        onCapture = actions.onCapture,
                        galleryThumbContent = {
                            GalleryThumbButton(
                                jobs = ui.jobs,
                                onClick = actions.onOpenGallery,
                                circular = true
                            )
                        }
                    )
                }
            }

            // 3) Bottom Deck: Locked-120fps Spring Transition between Normal Controls & Dedicated Liquid Glass Deck!
            // Fixed matching 242dp height guarantees ZERO GLSurfaceView resize/reallocation during the morph!
            AnimatedContent(
                targetState = isPaletteMode,
                transitionSpec = {
                    if (targetState) {
                        (fadeIn(tween(240)) +
                            slideInVertically(spring(dampingRatio = 0.82f, stiffness = 360f)) { it / 4 } +
                            scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f))) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 6 } + scaleOut(targetScale = 0.96f, animationSpec = tween(150))) using SizeTransform(clip = false) { _, _ -> snap() }
                    } else {
                        (fadeIn(tween(230)) + slideInVertically(spring(dampingRatio = 0.84f, stiffness = 380f)) { it / 5 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 4 } + scaleOut(targetScale = 0.94f, animationSpec = tween(150))) using SizeTransform(clip = false) { _, _ -> snap() }
                    }
                },
                label = "portraitBottomDeckMorph",
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f)
            ) { paletteBottom ->
                if (paletteBottom) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(242.dp)
                            .background(chassisBg),
                        contentAlignment = Alignment.Center
                    ) {
                        AppleLiquidGlassBottomDeck(
                            preset = ui.recipe.appleStylePreset,
                            tone = ui.recipe.appleTone,
                            color = ui.recipe.appleColor,
                            palette = ui.recipe.applePalette,
                            onUpdateToneColor = actions.onUpdateAppleToneColor,
                            onUpdatePalette = actions.onUpdateApplePalette,
                            onReset = actions.onResetApplePalette,
                            onClose = { onSetActiveBar(UnifiedControlBar.NONE) }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                // Subtle machined anodized titanium chassis trim directly beneath viewfinder in Retro Mode (0dp viewfinder shrink!)
                if (isRetro) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xFF1B1C21),
                                        Color(0xFF4C4F5A),
                                        Color(0xFF2A2C33),
                                        Color(0xFF4C4F5A),
                                        Color(0xFF1B1C21)
                                    )
                                )
                            )
                    )
                    Spacer(Modifier.height(5.dp))
                } else {
                    Spacer(Modifier.height(10.dp))
                }

                // 3a) Dedicated Quick-Adjust Capsule Bar (white balance / focal / exposure A / palette)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .onboardingTarget(ui.onboardingTargets, OnboardingTarget.QUICK_BAR),
                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val warmthActive = activeBar == UnifiedControlBar.WARMTH || abs(ui.recipe.warmth) > 0.03f || abs(ui.recipe.tint) > 0.03f
                        Row(
                            modifier = Modifier
                                .height(33.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (warmthActive) Color(0xFFF2F2F4) else capsuleIdleBg)
                                .border(0.6.dp, if (warmthActive) Color.White else capsuleIdleBorder, RoundedCornerShape(999.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetActiveBar(if (activeBar == UnifiedControlBar.WARMTH) UnifiedControlBar.NONE else UnifiedControlBar.WARMTH)
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Thermostat,
                                contentDescription = "White Balance",
                                tint = if (warmthActive) Color.Black else Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (abs(ui.recipe.warmth) > 0.04f) "${ui.recipe.approxKelvin()}K" else "White Balance",
                                color = if (warmthActive) Color.Black else Color.White.copy(alpha = 0.88f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        val focalOpen = activeBar == UnifiedControlBar.FOCAL_MM
                        Box(
                            modifier = Modifier
                                .height(33.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (focalOpen) Color(0xFFF2F2F4) else capsuleIdleBg)
                                .border(
                                    width = if (showFramelineInViewfinder && !focalOpen) 1.1.dp else 0.6.dp,
                                    color = if (focalOpen || showFramelineInViewfinder) Color.White else capsuleIdleBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    if (!ui.hw.isFrontCamera && ui.hw.availableLenses.isNotEmpty()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSetActiveBar(if (focalOpen) UnifiedControlBar.NONE else UnifiedControlBar.FOCAL_MM)
                                    }
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (ui.hw.isFrontCamera) "Front" else if (showFramelineInViewfinder) "${currentMm}mm frame" else "${currentMm}mm",
                                color = if (focalOpen) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        val evOpen = activeBar == UnifiedControlBar.EXPOSURE
                        Row(
                            modifier = Modifier
                                .height(33.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (evOpen) Color(0xFFF2F2F4) else capsuleIdleBg)
                                .border(
                                    width = 0.6.dp,
                                    color = if (evOpen) Color.White else if (ui.recipe.smartExposureEnabled) Color.White.copy(alpha = 0.30f) else capsuleIdleBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetActiveBar(if (evOpen) UnifiedControlBar.NONE else UnifiedControlBar.EXPOSURE)
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WbSunny,
                                contentDescription = "Exposure",
                                tint = if (evOpen) Color.Black else Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(14.dp)
                            )
                            if (ui.recipe.smartExposureEnabled) {
                                Text("A", color = if (evOpen) Color.Black else Color(0xFFD4A955), fontSize = 10.5.sp, fontWeight = FontWeight.Black)
                            }
                            val shownEv = if (abs(ui.hw.evCompensationStops) >= 0.05f) {
                                ui.hw.evCompensationStops
                            } else if (ui.recipe.smartExposureEnabled) {
                                ui.hw.autoHighlightBiasEv
                            } else 0f
                            Text(
                                text = if (abs(shownEv) < 0.05f) "0" else "%+.1f".format(shownEv),
                                color = if (evOpen) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        // 1:1 Apple Liquid Glass Photographic Styles ("Palette") Quick Capsule
                        val appleActive = ui.recipe.isApplePaletteActive
                        val appleYellow = Color(0xFFFFD60A)
                        Row(
                            modifier = Modifier
                                .height(33.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (appleActive) Color(0xFF24200F) else capsuleIdleBg)
                                .border(
                                    width = if (appleActive) 0.9.dp else 0.6.dp,
                                    color = if (appleActive) appleYellow.copy(alpha = 0.80f) else capsuleIdleBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetActiveBar(UnifiedControlBar.APPLE_PALETTE)
                                }
                                .padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            ApplePaletteGlyphIcon(
                                tint = if (appleActive) appleYellow else Color.White.copy(alpha = 0.85f),
                                size = 13.dp
                            )
                            Text(
                                text = if (appleActive && ui.recipe.appleStylePreset != AppleStylePreset.STANDARD) {
                                    ui.recipe.appleStylePreset.label
                                } else if (appleActive) {
                                    "Palette On"
                                } else {
                                    "Palette"
                                },
                                color = if (appleActive) appleYellow else Color.White.copy(alpha = 0.88f),
                                fontSize = 11.5.sp,
                                fontWeight = if (appleActive) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }

                        // Dynamic Live Photo Duration Quick Capsule (1s–6s)
                        AnimatedVisibility(
                            visible = ui.shootingMode == ShootingMode.LIVE_PHOTO,
                            enter = fadeIn(tween(180)) + expandHorizontally(spring(dampingRatio = 0.85f, stiffness = 420f)),
                            exit = fadeOut(tween(140)) + shrinkHorizontally(tween(160))
                        ) {
                            val liveDurOpen = activeBar == UnifiedControlBar.LIVE_DURATION
                            Row(
                                modifier = Modifier
                                    .height(33.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (liveDurOpen) Color(0xFFE8B84B) else Color(0xFF1A1812))
                                    .border(
                                        width = if (liveDurOpen) 1.dp else 0.7.dp,
                                        color = Color(0xFFE8B84B).copy(alpha = if (liveDurOpen) 1f else 0.65f),
                                        shape = RoundedCornerShape(999.dp)
                                    )
                                    .clickable(enabled = !ui.isCapturingLivePhoto) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSetActiveBar(if (liveDurOpen) UnifiedControlBar.NONE else UnifiedControlBar.LIVE_DURATION)
                                    }
                                    .padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .border(1.2.dp, if (liveDurOpen) Color.Black else Color(0xFFE8B84B), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(3.dp)
                                            .clip(CircleShape)
                                            .background(if (liveDurOpen) Color.Black else Color(0xFFE8B84B))
                                    )
                                }
                                Text(
                                    text = "${ui.livePhotoDurationSec}s",
                                    color = if (liveDurOpen) Color.Black else Color(0xFFE8B84B),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // 4) Smooth Fixed-Height Control Slot
                val slotKey = when {
                    activeBar == UnifiedControlBar.FOCAL_MM -> 1
                    activeBar == UnifiedControlBar.EXPOSURE -> 2
                    activeBar == UnifiedControlBar.WARMTH -> 3
                    activeBar == UnifiedControlBar.LIVE_DURATION && ui.shootingMode == ShootingMode.LIVE_PHOTO -> 5
                    activeBar == UnifiedControlBar.TILT_SHIFT -> 6
                    ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame -> 4
                    else -> 0
                }
                AnimatedContent(
                    targetState = slotKey,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically { it / 5 }) togetherWith (fadeOut(tween(140)) + slideOutVertically { -it / 5 })
                    },
                    label = "controlSlot",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                ) { slot ->
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        when (slot) {
                            1 -> MillimeterFocalBar(
                                lenses = ui.hw.availableLenses,
                                activeLensId = ui.hw.activeLensId,
                                activeFocalEqMm = ui.hw.activeFocalEqMm,
                                onSelectLens = { lens ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    actions.onSelectLens(lens)
                                },
                                onSelectContinuousMm = actions.onSelectContinuousFocalMm,
                                framelineEnabled = showFramelineInViewfinder,
                                framelineFocalMm = ui.framelineFocalMm,
                                baseWideMm = baseWideMm,
                                onToggleFrameline = actions.onToggleFrameline,
                                onSetFramelineFocalMm = actions.onSetFramelineFocalMm,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                            2 -> MinimalSingleSliderBar(
                                valueLabel = if (ui.recipe.smartExposureEnabled) {
                                    "Highlight Protect On · EV %+.1f".format(ui.hw.evCompensationStops)
                                } else {
                                    "Highlight Protect Off · EV %+.1f".format(ui.hw.evCompensationStops)
                                },
                                value = ui.hw.evCompensationStops,
                                range = -2.0f..2.0f,
                                showAutoButton = true,
                                autoEnabled = ui.recipe.smartExposureEnabled,
                                onToggleAuto = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    actions.onToggleSmartExposure()
                                },
                                onReset = { actions.onSetEv(0f) },
                                onValueChange = actions.onSetEv
                            )
                            3 -> KelvinColorTempBar(
                                warmth = ui.recipe.warmth,
                                tint = ui.recipe.tint,
                                onSetWarmth = actions.onSetWarmth,
                                onSetTint = actions.onSetTint,
                                onReset = actions.onResetWhiteBalance
                            )
                            4 -> DoubleExposureMixBar(
                                state = ui.doubleExposure,
                                onSelectMode = actions.onSetDoubleExposureMode,
                                onSetBalance = actions.onSetDoubleExposureBalance
                            )
                            5 -> LiveDurationDialBar(
                                selectedSec = ui.livePhotoDurationSec,
                                disabled = ui.isCapturingLivePhoto,
                                onSelectSec = actions.onSelectLiveDurationSec
                            )
                            6 -> TiltShiftControlBar(
                                mode = ui.recipe.tiltShiftMode,
                                center = ui.recipe.tiltShiftCenter,
                                bandWidth = ui.recipe.tiltShiftBandWidth,
                                blur = ui.recipe.tiltShiftBlur,
                                onSelectMode = { mode ->
                                    actions.onSetTiltShiftMode(mode)
                                    if (mode == TiltShiftMode.OFF) {
                                        onSetActiveBar(UnifiedControlBar.NONE)
                                    }
                                },
                                onSetCenter = actions.onSetTiltShiftCenter,
                                onSetBandWidth = actions.onSetTiltShiftBandWidth,
                                onSetBlur = actions.onSetTiltShiftBlur
                            )
                            else -> Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 30.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UnifiedIconBtn(Icons.Default.Tune, "Recipe", onClick = actions.onOpenRecipe)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFF161618))
                                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(7.dp))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val next = FilmGate.entries[(FilmGate.entries.indexOf(ui.recipe.gate) + 1) % FilmGate.entries.size]
                                            actions.onSetGate(next)
                                        }
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ui.recipe.gate.shortLabel,
                                        color = Color.White.copy(alpha = 0.90f),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(29.dp)
                                        .clip(CircleShape)
                                        .background(if (ui.recipe.smartExposureEnabled) Color(0xFFF2F2F4) else Color.Transparent)
                                        .border(
                                            1.1.dp,
                                            if (ui.recipe.smartExposureEnabled) Color(0xFFF2F2F4) else Color.White.copy(alpha = 0.45f),
                                            CircleShape
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            actions.onToggleSmartExposure()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "A",
                                        color = if (ui.recipe.smartExposureEnabled) Color.Black else Color.White.copy(alpha = 0.78f),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                UnifiedIconBtn(flashIcon, "Flash", tint = flashTint, onClick = actions.onCycleFlash)
                                UnifiedIconBtn(Icons.Default.Cameraswitch, "Flip Camera", onClick = actions.onSwitchCamera)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // 5) Ergonomic Raised Shutter Dock — true mathematical center alignment with mode dial & viewfinder!
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GalleryThumbButton(
                        jobs = ui.jobs,
                        onClick = actions.onOpenGallery,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(50.dp)
                            .onboardingTarget(ui.onboardingTargets, OnboardingTarget.GALLERY_ROLL)
                    )

                    if (isRetro) {
                        RetroMechanicalShutterButton(
                            shootingMode = ui.shootingMode,
                            isCapturing = ui.hw.isCapturing,
                            isRecordingVideo = ui.isRecordingVideo,
                            isCapturingLivePhoto = ui.isCapturingLivePhoto,
                            livePhotoProgress = ui.livePhotoProgress,
                            isDoubleExposureStep2 = ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame,
                            size = 76.dp,
                            onClick = actions.onCapture,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        DynamicShutterButton(
                            shootingMode = ui.shootingMode,
                            isCapturing = ui.hw.isCapturing,
                            isRecordingVideo = ui.isRecordingVideo,
                            isCapturingLivePhoto = ui.isCapturingLivePhoto,
                            livePhotoProgress = ui.livePhotoProgress,
                            isDoubleExposureStep2 = ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame,
                            isRetroStyle = false,
                            size = 74.dp,
                            onClick = actions.onCapture,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    if (isRetro) {
                        RetroFilmMemoWindowButton(
                            activeStock = ui.activeStock,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenRetroCanisterDrawer()
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .onboardingTarget(ui.onboardingTargets, OnboardingTarget.FILM_CATALOG)
                        )
                    } else {
                        BottomRightCameraFilmButton(
                            activeStock = ui.activeStock,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                actions.onOpenCatalog()
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .onboardingTarget(ui.onboardingTargets, OnboardingTarget.FILM_CATALOG)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // 6) Centered Fluid Sliding Mode Dial seated cleanly BELOW the shutter (Video · [Photo] · Live)
                ShootingModePillBar(
                    currentMode = ui.shootingMode,
                    disabled = ui.isRecordingVideo || ui.isCapturingLivePhoto,
                    onSelectMode = actions.onSelectShootingMode,
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .onboardingTarget(ui.onboardingTargets, OnboardingTarget.MODE_DIAL)
                )
                    }
                }
            }
        }
    }
}

private fun flashIconFor(mode: FlashMode): ImageVector = when (mode) {
    FlashMode.OFF -> Icons.Default.FlashOff
    FlashMode.AUTO -> Icons.Default.FlashAuto
    FlashMode.ON -> Icons.Default.FlashOn
    FlashMode.TORCH -> Icons.Default.FlashlightOn
}

private fun flashTintFor(mode: FlashMode): Color = when (mode) {
    FlashMode.OFF -> Color.White.copy(alpha = 0.82f)
    FlashMode.TORCH -> Color(0xFFFFB74D)
    else -> Color(0xFFE8B84B)
}

@Composable
private fun UnifiedIconBtn(
    icon: ImageVector,
    desc: String,
    tint: Color = Color.White.copy(alpha = 0.85f),
    size: androidx.compose.ui.unit.Dp = 38.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = 700f),
        label = "iconBtnPressScale"
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = desc, tint = tint, modifier = Modifier.size(iconSize))
    }
}
