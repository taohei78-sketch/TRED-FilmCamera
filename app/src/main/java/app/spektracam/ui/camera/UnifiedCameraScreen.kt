// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.camera

import android.content.res.Configuration
import android.graphics.SurfaceTexture
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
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
import app.spektracam.model.FlashMode
import app.spektracam.model.ShootingMode
import app.spektracam.model.ShutterSoundProfile
import app.spektracam.model.ShutterTimerOption
import app.spektracam.model.VideoFrameRate
import app.spektracam.model.VideoResolution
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
    LIVE_DURATION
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
    val gridEnabled: Boolean = false,
    val splitCompareEnabled: Boolean = false,
    val splitComparePosition: Float = 0.50f,
    val shutterTimer: ShutterTimerOption = ShutterTimerOption.OFF,
    val timerCountdownRemaining: Int = 0,
    val favoriteStockUids: Set<String> = emptySet(),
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
 * between Minimalist (极简) and Classic Retro (复古) modes!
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

    LaunchedEffect(ui.shootingMode) {
        if (ui.shootingMode != ShootingMode.LIVE_PHOTO && activeBar == UnifiedControlBar.LIVE_DURATION) {
            activeBar = UnifiedControlBar.NONE
        }
    }

    val chassisBg by animateColorAsState(
        targetValue = if (isRetro) Color(0xFF0D0D0F) else Color.Black,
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
            onOpenMoreSheet = { showMoreSheet = true }
        )
    }

    if (showMoreSheet) {
        QuickSettingsSheet(
            uiStyle = ui.uiStyle,
            recipe = ui.recipe,
            framelineEnabled = showFramelineInViewfinder,
            doubleExposureEnabled = ui.doubleExposure.enabled,
            histogramEnabled = ui.histogramEnabled,
            horizonLevelEnabled = ui.horizonLevelEnabled,
            splitCompareEnabled = ui.splitCompareEnabled,
            shutterTimer = ui.shutterTimer,
            shutterSoundProfile = ui.shutterSoundProfile,
            videoResolution = ui.videoResolution,
            videoFrameRate = ui.videoFrameRate,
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
    val flashIcon = flashIconFor(ui.hw.flashMode)
    val flashTint = flashTintFor(ui.hw.flashMode)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(chassisBg)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(50.dp)
                .zIndex(2f)
                .background(chassisBg),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(visible = isRetro) {
                Text(
                    text = "%02d/36".format(ui.frameCounter),
                    color = Color(0xFF9FE870),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            UnifiedIconBtn(Icons.Default.MoreHoriz, "设置", onClick = onOpenMoreSheet)
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (ui.recipe.smartExposureEnabled) Color.White else Color.Transparent)
                    .border(1.1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        actions.onToggleSmartExposure()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("A", color = if (ui.recipe.smartExposureEnabled) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            UnifiedIconBtn(
                icon = Icons.Default.Thermostat,
                desc = "色温",
                tint = if (activeBar == UnifiedControlBar.WARMTH || abs(ui.recipe.warmth) > 0.04f) Color(0xFF8CC8FF) else Color.White.copy(alpha = 0.85f),
                onClick = {
                    onSetActiveBar(if (activeBar == UnifiedControlBar.WARMTH) UnifiedControlBar.NONE else UnifiedControlBar.WARMTH)
                }
            )
            UnifiedIconBtn(
                icon = Icons.Default.Compare,
                desc = "分屏对比",
                tint = if (ui.splitCompareEnabled) Color(0xFFE8B84B) else Color.White.copy(alpha = 0.85f),
                onClick = actions.onToggleSplitCompare
            )
            UnifiedIconBtn(Icons.Default.Tune, "配方", onClick = actions.onOpenRecipe)
            UnifiedIconBtn(flashIcon, "闪光灯", tint = flashTint, onClick = actions.onCycleFlash)
            UnifiedIconBtn(Icons.Default.Cameraswitch, "翻转", onClick = actions.onSwitchCamera)
        }

        Spacer(Modifier.width(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f)
                    .background(chassisBg)
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF161618))
                            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                            .clickable {
                                val next = FilmGate.entries[(FilmGate.entries.indexOf(ui.recipe.gate) + 1) % FilmGate.entries.size]
                                actions.onSetGate(next)
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(ui.recipe.gate.shortLabel, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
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
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

            // Single persistent unobstructed viewfinder
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .zIndex(0f)
                    .clipToBounds()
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
                    splitCompareEnabled = ui.splitCompareEnabled && !ui.doubleExposure.enabled,
                    splitComparePosition = ui.splitComparePosition,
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
            }

            Spacer(Modifier.height(6.dp))

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    activeBar == UnifiedControlBar.LIVE_DURATION && ui.shootingMode == ShootingMode.LIVE_PHOTO -> {
                        LiveDurationDialBar(
                            selectedSec = ui.livePhotoDurationSec,
                            disabled = ui.isCapturingLivePhoto,
                            onSelectSec = actions.onSelectLiveDurationSec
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

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(84.dp),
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

            DynamicShutterButton(
                shootingMode = ui.shootingMode,
                isCapturing = ui.hw.isCapturing,
                isRecordingVideo = ui.isRecordingVideo,
                isCapturingLivePhoto = ui.isCapturingLivePhoto,
                livePhotoProgress = ui.livePhotoProgress,
                isDoubleExposureStep2 = ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame,
                isRetroStyle = isRetro,
                size = 72.dp,
                onClick = actions.onCapture
            )

            GalleryThumbButton(
                jobs = ui.jobs,
                onClick = actions.onOpenGallery,
                modifier = Modifier.size(50.dp)
            )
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

    // Portrait Seamless Unified Layout: ONE unbroken CameraViewfinder across Minimal <-> Retro!
    // Note: union(statusBars, displayCutout) guarantees waterdrop-notch clearance on Android 9-11
    // while remaining pixel-identical on modern Android 12+ punch-hole devices.
    // zIndex(2f) on Top Utility Bar guarantees Compose draws it AFTER GLSurfaceView so Android 8-11
    // SurfaceView hole-punching can NEVER clear or hide the top buttons!
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(chassisBg)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1) Top Utility Bar (smoothly adapts between Minimal & Retro with zero jank)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
                .background(chassisBg)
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
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF151614))
                            .border(0.6.dp, Color(0xFF2B2E28), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "%02d/36".format(ui.frameCounter),
                            color = Color(0xFF9FE870),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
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
                        Icon(Icons.Default.Timer, contentDescription = "定时自拍", tint = Color(0xFFE8B84B), modifier = Modifier.size(12.dp))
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
                        Text("白框", color = Color.Black, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (!ui.doubleExposure.enabled && ui.shootingMode != ShootingMode.VIDEO) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (ui.splitCompareEnabled) Color(0xFFE8B84B) else Color(0xFF161618))
                            .border(
                                width = if (ui.splitCompareEnabled) 0.9.dp else 0.6.dp,
                                color = if (ui.splitCompareEnabled) Color(0xFFE8B84B) else Color.White.copy(alpha = 0.14f),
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
                            contentDescription = "分屏对比",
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
                        contentDescription = "相机设置",
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 2) SINGLE PERSISTENT FIXED-SIZE VIEWFINDER STAGE (GLSurfaceView NEVER resizes on Minimal <-> Retro!)
        val orderedRetroStocks = remember(ui.stocks, ui.favoriteStockUids) {
            if (ui.favoriteStockUids.isEmpty()) ui.stocks
            else ui.stocks.filter { it.uid in ui.favoriteStockUids } + ui.stocks.filterNot { it.uid in ui.favoriteStockUids }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .zIndex(0f)
                .clipToBounds()
                .padding(horizontal = 14.dp)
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
                splitCompareEnabled = ui.splitCompareEnabled && !ui.doubleExposure.enabled,
                splitComparePosition = ui.splitComparePosition,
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
                extraBottomInsetDp = if (isRetro) 100f else 0f,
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

            // Pre-warmed Retro 35mm Canister Strip gliding purely on GPU RenderThread (0 layout pass, 0 jank!)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(96.dp)
                    .padding(bottom = 2.dp)
                    .graphicsLayer {
                        alpha = retroProgress
                        translationY = (1f - retroProgress) * 34.dp.toPx()
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                    userScrollEnabled = isRetro
                ) {
                    items(orderedRetroStocks, key = { it.uid }) { stock ->
                        Box {
                            RealisticFilmCanisterCard(
                                stock = stock,
                                selected = ui.activeStock?.uid == stock.uid,
                                onClick = {
                                    if (isRetro) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        actions.onSelectStock(stock)
                                    }
                                }
                            )
                            if (stock.uid in ui.favoriteStockUids) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "已收藏",
                                    tint = Color(0xFFE8B84B),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(start = 6.dp, top = 4.dp)
                                        .size(11.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 3) Dedicated Quick-Adjust Capsule Bar (色温 / 焦段 / 曝光 A)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.onboardingTarget(ui.onboardingTargets, OnboardingTarget.QUICK_BAR),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val warmthActive = activeBar == UnifiedControlBar.WARMTH || abs(ui.recipe.warmth) > 0.03f || abs(ui.recipe.tint) > 0.03f
                Row(
                    modifier = Modifier
                        .height(33.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (warmthActive) Color(0xFFF2F2F4) else Color(0xFF161618))
                        .border(0.6.dp, if (warmthActive) Color.White else Color.White.copy(alpha = 0.13f), RoundedCornerShape(999.dp))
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
                        contentDescription = "色温",
                        tint = if (warmthActive) Color.Black else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (abs(ui.recipe.warmth) > 0.04f) "${ui.recipe.approxKelvin()}K" else "色温",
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
                        .background(if (focalOpen) Color(0xFFF2F2F4) else Color(0xFF161618))
                        .border(
                            width = if (showFramelineInViewfinder && !focalOpen) 1.1.dp else 0.6.dp,
                            color = if (focalOpen || showFramelineInViewfinder) Color.White else Color.White.copy(alpha = 0.13f),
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
                        text = if (ui.hw.isFrontCamera) "前置" else if (showFramelineInViewfinder) "${currentMm}mm框" else "${currentMm}mm",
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
                        .background(if (evOpen) Color(0xFFF2F2F4) else Color(0xFF161618))
                        .border(
                            width = 0.6.dp,
                            color = if (evOpen) Color.White else if (ui.recipe.smartExposureEnabled) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.13f),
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
                        contentDescription = "曝光",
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

        // 4) Smooth Spring-Animated Control Slot
        val slotKey = when {
            activeBar == UnifiedControlBar.FOCAL_MM -> 1
            activeBar == UnifiedControlBar.EXPOSURE -> 2
            activeBar == UnifiedControlBar.WARMTH -> 3
            activeBar == UnifiedControlBar.LIVE_DURATION && ui.shootingMode == ShootingMode.LIVE_PHOTO -> 5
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
                            "高光保护 开 · EV %+.1f".format(ui.hw.evCompensationStops)
                        } else {
                            "高光保护 关 · EV %+.1f".format(ui.hw.evCompensationStops)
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
                    else -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 30.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UnifiedIconBtn(Icons.Default.Tune, "配方", onClick = actions.onOpenRecipe)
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
                        UnifiedIconBtn(flashIcon, "闪光灯", tint = flashTint, onClick = actions.onCycleFlash)
                        UnifiedIconBtn(Icons.Default.Cameraswitch, "翻转镜头", onClick = actions.onSwitchCamera)
                    }
                }
            }
        }

        // 5) Centered Fluid Sliding Mode Dial (视频 · [照片] · 实况)
        ShootingModePillBar(
            currentMode = ui.shootingMode,
            disabled = ui.isRecordingVideo || ui.isCapturingLivePhoto,
            onSelectMode = actions.onSelectShootingMode,
            modifier = Modifier.onboardingTarget(ui.onboardingTargets, OnboardingTarget.MODE_DIAL)
        )

        Spacer(Modifier.height(10.dp))

        // 6) Bottom Shutter Dock (smooth morph between Minimalist & Retro metallic shutter!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GalleryThumbButton(
                jobs = ui.jobs,
                onClick = actions.onOpenGallery,
                modifier = Modifier
                    .size(50.dp)
                    .onboardingTarget(ui.onboardingTargets, OnboardingTarget.GALLERY_ROLL)
            )

            DynamicShutterButton(
                shootingMode = ui.shootingMode,
                isCapturing = ui.hw.isCapturing,
                isRecordingVideo = ui.isRecordingVideo,
                isCapturingLivePhoto = ui.isCapturingLivePhoto,
                livePhotoProgress = ui.livePhotoProgress,
                isDoubleExposureStep2 = ui.doubleExposure.enabled && ui.doubleExposure.hasFirstFrame,
                isRetroStyle = isRetro,
                size = 74.dp,
                onClick = actions.onCapture
            )

            BottomRightCameraFilmButton(
                activeStock = ui.activeStock,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    actions.onOpenCatalog()
                },
                modifier = Modifier.onboardingTarget(ui.onboardingTargets, OnboardingTarget.FILM_CATALOG)
            )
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
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}
