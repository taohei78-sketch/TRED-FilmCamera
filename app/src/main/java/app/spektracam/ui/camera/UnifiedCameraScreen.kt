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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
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
import app.spektracam.ui.theme.CamColors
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
 * Unified Zero-Stutter Camera Screen (v2.3.0):
 * Keeps ONE SINGLE persistent GLSurfaceView & Camera2 pipeline alive when morphing seamlessly
 * between Minimalist (极简) and Classic Retro (复古) modes!
 * - Zero EGL/Camera2 teardown or black-frame flicker on style toggle!
 * - Smooth spring-animated Retro 35mm Canister Film Strip & LED Frame Counter slide-in/out!
 * - Smooth animated surface palette (#000000 <-> #0C0C0E) & shutter ring morph!
 * - Integrated Live RGB/Luma Histogram overlay inside the unobstructed viewfinder stage!
 */
@Composable
fun UnifiedCameraScreen(
    uiStyle: CameraUiStyle,
    stocks: List<FilmStock>,
    activeStock: FilmStock?,
    recipe: FilmRecipe,
    hw: CameraHardwareState,
    jobs: List<DevelopJob>,
    frameCounter: Int,
    shootingMode: ShootingMode,
    videoResolution: VideoResolution,
    videoFrameRate: VideoFrameRate,
    isRecordingVideo: Boolean,
    recordingElapsedMs: Long,
    isCapturingLivePhoto: Boolean,
    livePhotoProgress: Float,
    livePhotoDurationSec: Int,
    shutterSoundProfile: ShutterSoundProfile,
    landscapeEnabled: Boolean,
    histogramEnabled: Boolean,
    histogramData: LiveHistogramData?,
    horizonLevelEnabled: Boolean = false,
    horizonLevelState: HorizonLevelState = HorizonLevelState(),
    shutterTimer: ShutterTimerOption = ShutterTimerOption.OFF,
    timerCountdownRemaining: Int = 0,
    favoriteStockUids: Set<String> = emptySet(),
    onboardingTargets: OnboardingTargetsState? = null,
    updateCheckState: UpdateCheckState,
    framelineEnabled: Boolean,
    framelineFocalMm: Int,
    framelineCropFactor: Float,
    focalHudMm: Int? = null,
    doubleExposure: DoubleExposureState,
    shutterFlashTick: Long,
    focusPoint: Offset?,
    isBakingLut: Boolean,
    onRendererCreated: (FilmPreviewRenderer) -> Unit,
    onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    onHighlightMeterSample: (Float, Float, Float) -> Unit,
    onHistogramSample: (LiveHistogramData) -> Unit,
    onTapFocus: (Float, Float, Offset) -> Unit,
    onPinchZoom: (Float) -> Unit,
    onSelectShootingMode: (ShootingMode) -> Unit,
    onSelectLiveDurationSec: (Int) -> Unit,
    onSelectVideoResolution: (VideoResolution) -> Unit,
    onSelectVideoFrameRate: (VideoFrameRate) -> Unit,
    onCycleVideoResolution: () -> Unit,
    onCycleVideoFrameRate: () -> Unit,
    onToggleUiStyle: () -> Unit,
    onToggleCaptureMode: () -> Unit,
    onToggleSmartExposure: () -> Unit,
    onToggleWhiteBorder: () -> Unit,
    onToggleWhiteBorderExif: () -> Unit = {},
    onToggleFrameline: () -> Unit,
    onSetFramelineFocalMm: (Int) -> Unit,
    onToggleDoubleExposure: () -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleHorizonLevel: () -> Unit = {},
    onSelectShutterTimer: (ShutterTimerOption) -> Unit = {},
    onCycleShutterTimer: () -> Unit = {},
    onCancelTimerCountdown: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onCheckForUpdates: () -> Unit,
    onSetDoubleExposureMode: (DoubleExposureMode) -> Unit,
    onSetDoubleExposureBalance: (Float) -> Unit,
    onToggleDoubleExposureFlip: () -> Unit,
    onRetakeDoubleExposureFirst: () -> Unit,
    onPickSystemFirstForDe: () -> Unit,
    onOpenDoubleExposureStudio: () -> Unit,
    onSelectShutterSound: (ShutterSoundProfile) -> Unit,
    onToggleLandscape: () -> Unit,
    onSelectStock: (FilmStock) -> Unit,
    onSelectLens: (CameraLensOption) -> Unit,
    onSetGate: (FilmGate) -> Unit,
    onSetEv: (Float) -> Unit,
    onSetWarmth: (Float) -> Unit,
    onSetTint: (Float) -> Unit,
    onResetWhiteBalance: () -> Unit,
    onToggleRebate: () -> Unit,
    onSelectRebateStyle: (FilmRebateStyle) -> Unit,
    onCycleDateStamp: () -> Unit,
    onSetManual: (Boolean, Int?, Long?) -> Unit,
    onCycleFlash: () -> Unit,
    onSwitchCamera: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenRecipe: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenLicenses: () -> Unit,
    onCapture: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isRetro = uiStyle == CameraUiStyle.SKEUOMORPHIC

    var activeBar by remember { mutableStateOf(UnifiedControlBar.NONE) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showGrid by remember { mutableStateOf(false) }

    LaunchedEffect(shootingMode) {
        if (shootingMode != ShootingMode.LIVE_PHOTO && activeBar == UnifiedControlBar.LIVE_DURATION) {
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

    val baseWideMm = hw.availableLenses.firstOrNull { it.id == "main" }?.focalEqMm ?: 24
    val activeLens = hw.availableLenses.firstOrNull { it.id == hw.activeLensId }
        ?: hw.availableLenses.firstOrNull()
    val currentMm = if (framelineEnabled && !hw.isFrontCamera) framelineFocalMm else (activeLens?.focalEqMm ?: 24)
    val showFramelineInViewfinder = framelineEnabled && !hw.isFrontCamera

    val flashIcon = when (hw.flashMode) {
        FlashMode.OFF -> Icons.Default.FlashOff
        FlashMode.AUTO -> Icons.Default.FlashAuto
        FlashMode.ON -> Icons.Default.FlashOn
        FlashMode.TORCH -> Icons.Default.FlashlightOn
    }
    val flashTint = when (hw.flashMode) {
        FlashMode.OFF -> Color.White.copy(alpha = 0.82f)
        FlashMode.TORCH -> Color(0xFFFFB74D)
        else -> Color(0xFFE8B84B)
    }

    if (isLandscape) {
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
                        text = "%02d/36".format(frameCounter),
                        color = Color(0xFF9FE870),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                UnifiedIconBtn(Icons.Default.MoreHoriz, "设置") { showMoreSheet = true }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (recipe.smartExposureEnabled) Color.White else Color.Transparent)
                        .border(1.1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleSmartExposure()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("A", color = if (recipe.smartExposureEnabled) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                UnifiedIconBtn(
                    icon = Icons.Default.Thermostat,
                    desc = "色温",
                    tint = if (activeBar == UnifiedControlBar.WARMTH || abs(recipe.warmth) > 0.04f) Color(0xFF8CC8FF) else Color.White.copy(alpha = 0.85f),
                    onClick = {
                        activeBar = if (activeBar == UnifiedControlBar.WARMTH) UnifiedControlBar.NONE else UnifiedControlBar.WARMTH
                    }
                )
                UnifiedIconBtn(Icons.Default.Tune, "配方", onClick = onOpenRecipe)
                UnifiedIconBtn(flashIcon, "闪光灯", tint = flashTint, onClick = onCycleFlash)
                UnifiedIconBtn(Icons.Default.Cameraswitch, "翻转", onClick = onSwitchCamera)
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
                                    val next = FilmGate.entries[(FilmGate.entries.indexOf(recipe.gate) + 1) % FilmGate.entries.size]
                                    onSetGate(next)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(recipe.gate.shortLabel, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        if (shootingMode == ShootingMode.PHOTO) {
                            DoubleExposureHudPill(
                                state = doubleExposure,
                                onToggleMode = onToggleDoubleExposure,
                                onFlipFirst = onToggleDoubleExposureFlip,
                                onRetakeFirst = onRetakeDoubleExposureFirst,
                                onPickSystemFirst = onPickSystemFirstForDe,
                                onOpenTwoPhotoStudio = onOpenDoubleExposureStudio
                            )
                        } else if (shootingMode == ShootingMode.VIDEO) {
                            VideoSpecQuickPill(
                                resolution = videoResolution,
                                frameRate = videoFrameRate,
                                disabled = isRecordingVideo,
                                onCycleResolution = onCycleVideoResolution,
                                onCycleFrameRate = onCycleVideoFrameRate
                            )
                        } else if (shootingMode == ShootingMode.LIVE_PHOTO) {
                            LiveDurationTopPill(
                                durationSec = livePhotoDurationSec,
                                expanded = activeBar == UnifiedControlBar.LIVE_DURATION,
                                disabled = isCapturingLivePhoto,
                                onClick = {
                                    activeBar = if (activeBar == UnifiedControlBar.LIVE_DURATION) {
                                        UnifiedControlBar.NONE
                                    } else {
                                        UnifiedControlBar.LIVE_DURATION
                                    }
                                }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            isRecordingVideo -> VideoRecBadge(elapsedMs = recordingElapsedMs)
                            isCapturingLivePhoto -> LiveCaptureBadge(
                                progress = livePhotoProgress,
                                durationSec = livePhotoDurationSec
                            )
                            else -> ShootingModePillBar(
                                currentMode = shootingMode,
                                disabled = isRecordingVideo || isCapturingLivePhoto,
                                onSelectMode = onSelectShootingMode
                            )
                        }
                        UiStyleSwitchPill(currentStyle = uiStyle, onToggle = onToggleUiStyle)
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
                        gate = recipe.gate,
                        evStops = hw.evCompensationStops,
                        shutterFlashTick = shutterFlashTick,
                        focusPoint = focusPoint,
                        isBakingLut = isBakingLut,
                        showGridLines = showGrid,
                        framelineEnabled = showFramelineInViewfinder,
                        framelineFocalMm = framelineFocalMm,
                        framelineCropFactor = framelineCropFactor,
                        focalHudMm = focalHudMm,
                        histogramEnabled = histogramEnabled,
                        histogramData = histogramData,
                        horizonLevelEnabled = horizonLevelEnabled,
                        horizonLevelState = horizonLevelState,
                        timerCountdownRemaining = timerCountdownRemaining,
                        onCancelTimerCountdown = onCancelTimerCountdown,
                        maskColor = chassisBg,
                        onRendererCreated = onRendererCreated,
                        onSurfaceTextureReady = onSurfaceTextureReady,
                        onHighlightMeterSample = onHighlightMeterSample,
                        onHistogramSample = onHistogramSample,
                        onTapFocus = onTapFocus,
                        onDragEv = onSetEv,
                        onPinchZoom = onPinchZoom
                    )
                }

                Spacer(Modifier.height(6.dp))

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        activeBar == UnifiedControlBar.LIVE_DURATION && shootingMode == ShootingMode.LIVE_PHOTO -> {
                            LiveDurationDialBar(
                                selectedSec = livePhotoDurationSec,
                                disabled = isCapturingLivePhoto,
                                onSelectSec = onSelectLiveDurationSec
                            )
                        }
                        activeBar == UnifiedControlBar.WARMTH -> {
                            KelvinColorTempBar(
                                warmth = recipe.warmth,
                                tint = recipe.tint,
                                onSetWarmth = onSetWarmth,
                                onSetTint = onSetTint,
                                onReset = onResetWhiteBalance
                            )
                        }
                        doubleExposure.enabled && doubleExposure.hasFirstFrame -> {
                            DoubleExposureMixBar(
                                state = doubleExposure,
                                onSelectMode = onSetDoubleExposureMode,
                                onSetBalance = onSetDoubleExposureBalance
                            )
                        }
                        !hw.isFrontCamera && hw.availableLenses.isNotEmpty() -> {
                            MillimeterFocalBar(
                                lenses = hw.availableLenses,
                                activeLensId = hw.activeLensId,
                                onSelectLens = { lens ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectLens(lens)
                                },
                                framelineEnabled = showFramelineInViewfinder,
                                framelineFocalMm = framelineFocalMm,
                                baseWideMm = baseWideMm,
                                onToggleFrameline = onToggleFrameline,
                                onSetFramelineFocalMm = onSetFramelineFocalMm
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
                    activeStock = activeStock,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenCatalog()
                    }
                )

                DynamicShutterButton(
                    shootingMode = shootingMode,
                    isCapturing = hw.isCapturing,
                    isRecordingVideo = isRecordingVideo,
                    isCapturingLivePhoto = isCapturingLivePhoto,
                    livePhotoProgress = livePhotoProgress,
                    isDoubleExposureStep2 = doubleExposure.enabled && doubleExposure.hasFirstFrame,
                    isRetroStyle = isRetro,
                    size = 72.dp,
                    onClick = onCapture
                )

                GalleryThumbButton(
                    jobs = jobs,
                    onClick = onOpenGallery,
                    modifier = Modifier.size(50.dp)
                )
            }
        }
    } else {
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
                    .onboardingTarget(onboardingTargets, OnboardingTarget.TOP_UTILITY),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedVisibility(
                        visible = isRetro && !doubleExposure.enabled,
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
                                text = "%02d/36".format(frameCounter),
                                color = Color(0xFF9FE870),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    when {
                        shootingMode == ShootingMode.PHOTO -> {
                            DoubleExposureHudPill(
                                state = doubleExposure,
                                onToggleMode = onToggleDoubleExposure,
                                onFlipFirst = onToggleDoubleExposureFlip,
                                onRetakeFirst = onRetakeDoubleExposureFirst,
                                onPickSystemFirst = onPickSystemFirstForDe,
                                onOpenTwoPhotoStudio = onOpenDoubleExposureStudio
                            )
                        }
                        shootingMode == ShootingMode.VIDEO -> {
                            VideoSpecQuickPill(
                                resolution = videoResolution,
                                frameRate = videoFrameRate,
                                disabled = isRecordingVideo,
                                onCycleResolution = onCycleVideoResolution,
                                onCycleFrameRate = onCycleVideoFrameRate
                            )
                        }
                        else -> {
                            LiveDurationTopPill(
                                durationSec = livePhotoDurationSec,
                                expanded = activeBar == UnifiedControlBar.LIVE_DURATION,
                                disabled = isCapturingLivePhoto,
                                onClick = {
                                    activeBar = if (activeBar == UnifiedControlBar.LIVE_DURATION) {
                                        UnifiedControlBar.NONE
                                    } else {
                                        UnifiedControlBar.LIVE_DURATION
                                    }
                                }
                            )
                        }
                    }

                    if (isRecordingVideo) {
                        VideoRecBadge(elapsedMs = recordingElapsedMs)
                    } else if (isCapturingLivePhoto) {
                        LiveCaptureBadge(
                            progress = livePhotoProgress,
                            durationSec = livePhotoDurationSec
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (shutterTimer != ShutterTimerOption.OFF && !doubleExposure.enabled && shootingMode != ShootingMode.VIDEO) {
                        Row(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF1D1A12))
                                .border(0.75.dp, Color(0xFFE8B84B).copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCycleShutterTimer()
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Timer, contentDescription = "定时自拍", tint = Color(0xFFE8B84B), modifier = Modifier.size(12.dp))
                            Text(shutterTimer.label, color = Color(0xFFE8B84B), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }
                    }

                    if (recipe.whiteBorderEnabled && !doubleExposure.enabled) {
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFFF2F2F4))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleWhiteBorder()
                                }
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("白框", color = Color.Black, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (!doubleExposure.enabled) {
                        UiStyleSwitchPill(
                            currentStyle = uiStyle,
                            onToggle = onToggleUiStyle
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF161618))
                            .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable { showMoreSheet = true },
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
            val orderedRetroStocks = remember(stocks, favoriteStockUids) {
                if (favoriteStockUids.isEmpty()) stocks
                else stocks.filter { it.uid in favoriteStockUids } + stocks.filterNot { it.uid in favoriteStockUids }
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
                    gate = recipe.gate,
                    evStops = hw.evCompensationStops,
                    shutterFlashTick = shutterFlashTick,
                    focusPoint = focusPoint,
                    isBakingLut = isBakingLut,
                    showGridLines = showGrid,
                    framelineEnabled = showFramelineInViewfinder,
                    framelineFocalMm = framelineFocalMm,
                    framelineCropFactor = framelineCropFactor,
                    focalHudMm = focalHudMm,
                    histogramEnabled = histogramEnabled,
                    histogramData = histogramData,
                    horizonLevelEnabled = horizonLevelEnabled,
                    horizonLevelState = horizonLevelState,
                    timerCountdownRemaining = timerCountdownRemaining,
                    onCancelTimerCountdown = onCancelTimerCountdown,
                    onboardingTargets = onboardingTargets,
                    extraBottomInsetDp = if (isRetro) 100f else 0f,
                    maskColor = Color.Black,
                    maskColorProvider = { chassisBg },
                    onRendererCreated = onRendererCreated,
                    onSurfaceTextureReady = onSurfaceTextureReady,
                    onHighlightMeterSample = onHighlightMeterSample,
                    onHistogramSample = onHistogramSample,
                    onTapFocus = onTapFocus,
                    onDragEv = onSetEv,
                    onPinchZoom = onPinchZoom
                )

                // Pre-warmed Retro 35mm Canister Strip gliding purely on GPU RenderThread (0 layout pass, 0 jank!)
                // Starred favorite stocks automatically pin to the front for instant 1-thumb switching!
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
                                    selected = activeStock?.uid == stock.uid,
                                    onClick = {
                                        if (isRetro) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectStock(stock)
                                        }
                                    }
                                )
                                if (stock.uid in favoriteStockUids) {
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

            // 3) Dedicated Quick-Adjust Capsule Bar (色温 / 焦段 / 曝光 A) — tightly measured for pixel-exact spotlight!
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
            Row(
                modifier = Modifier.onboardingTarget(onboardingTargets, OnboardingTarget.QUICK_BAR),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val warmthActive = activeBar == UnifiedControlBar.WARMTH || abs(recipe.warmth) > 0.03f || abs(recipe.tint) > 0.03f
                Row(
                    modifier = Modifier
                        .height(33.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (warmthActive) Color(0xFFF2F2F4) else Color(0xFF161618))
                        .border(0.6.dp, if (warmthActive) Color.White else Color.White.copy(alpha = 0.13f), RoundedCornerShape(999.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeBar = if (activeBar == UnifiedControlBar.WARMTH) UnifiedControlBar.NONE else UnifiedControlBar.WARMTH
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
                        text = if (abs(recipe.warmth) > 0.04f) "${recipe.approxKelvin()}K" else "色温",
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
                            if (!hw.isFrontCamera && hw.availableLenses.isNotEmpty()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeBar = if (focalOpen) UnifiedControlBar.NONE else UnifiedControlBar.FOCAL_MM
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hw.isFrontCamera) "前置" else if (showFramelineInViewfinder) "${currentMm}mm框" else "${currentMm}mm",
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
                            color = if (evOpen) Color.White else if (recipe.smartExposureEnabled) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.13f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeBar = if (evOpen) UnifiedControlBar.NONE else UnifiedControlBar.EXPOSURE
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
                    if (recipe.smartExposureEnabled) {
                        Text("A", color = if (evOpen) Color.Black else Color(0xFFD4A955), fontSize = 10.5.sp, fontWeight = FontWeight.Black)
                    }
                    val shownEv = if (abs(hw.evCompensationStops) >= 0.05f) {
                        hw.evCompensationStops
                    } else if (recipe.smartExposureEnabled) {
                        hw.autoHighlightBiasEv
                    } else 0f
                    Text(
                        text = if (abs(shownEv) < 0.05f) "0" else "%+.1f".format(shownEv),
                        color = if (evOpen) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Dynamic Live Photo Duration Quick Capsule (1s–6s) — smoothly glides in ONLY in 实况 mode!
                AnimatedVisibility(
                    visible = shootingMode == ShootingMode.LIVE_PHOTO,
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
                            .clickable(enabled = !isCapturingLivePhoto) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeBar = if (liveDurOpen) UnifiedControlBar.NONE else UnifiedControlBar.LIVE_DURATION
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
                            text = "${livePhotoDurationSec}s",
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
                activeBar == UnifiedControlBar.LIVE_DURATION && shootingMode == ShootingMode.LIVE_PHOTO -> 5
                doubleExposure.enabled && doubleExposure.hasFirstFrame -> 4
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
            ) { state ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (state) {
                        1 -> MillimeterFocalBar(
                            lenses = hw.availableLenses,
                            activeLensId = hw.activeLensId,
                            onSelectLens = { lens ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectLens(lens)
                            },
                            framelineEnabled = showFramelineInViewfinder,
                            framelineFocalMm = framelineFocalMm,
                            baseWideMm = baseWideMm,
                            onToggleFrameline = onToggleFrameline,
                            onSetFramelineFocalMm = onSetFramelineFocalMm,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        2 -> MinimalSingleSliderBar(
                            valueLabel = if (recipe.smartExposureEnabled) {
                                "高光保护 开 · EV %+.1f".format(hw.evCompensationStops)
                            } else {
                                "高光保护 关 · EV %+.1f".format(hw.evCompensationStops)
                            },
                            value = hw.evCompensationStops,
                            range = -2.0f..2.0f,
                            showAutoButton = true,
                            autoEnabled = recipe.smartExposureEnabled,
                            onToggleAuto = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleSmartExposure()
                            },
                            onReset = { onSetEv(0f) },
                            onValueChange = onSetEv
                        )
                        3 -> KelvinColorTempBar(
                            warmth = recipe.warmth,
                            tint = recipe.tint,
                            onSetWarmth = onSetWarmth,
                            onSetTint = onSetTint,
                            onReset = onResetWhiteBalance
                        )
                        4 -> DoubleExposureMixBar(
                            state = doubleExposure,
                            onSelectMode = onSetDoubleExposureMode,
                            onSetBalance = onSetDoubleExposureBalance
                        )
                        5 -> LiveDurationDialBar(
                            selectedSec = livePhotoDurationSec,
                            disabled = isCapturingLivePhoto,
                            onSelectSec = onSelectLiveDurationSec
                        )
                        else -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 30.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UnifiedIconBtn(Icons.Default.Tune, "配方", onClick = onOpenRecipe)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF161618))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(7.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val next = FilmGate.entries[(FilmGate.entries.indexOf(recipe.gate) + 1) % FilmGate.entries.size]
                                        onSetGate(next)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = recipe.gate.shortLabel,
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
                                    .background(if (recipe.smartExposureEnabled) Color(0xFFF2F2F4) else Color.Transparent)
                                    .border(
                                        1.1.dp,
                                        if (recipe.smartExposureEnabled) Color(0xFFF2F2F4) else Color.White.copy(alpha = 0.45f),
                                        CircleShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleSmartExposure()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "A",
                                    color = if (recipe.smartExposureEnabled) Color.Black else Color.White.copy(alpha = 0.78f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            UnifiedIconBtn(flashIcon, "闪光灯", tint = flashTint, onClick = onCycleFlash)
                            UnifiedIconBtn(Icons.Default.Cameraswitch, "翻转镜头", onClick = onSwitchCamera)
                        }
                    }
                }
            }

            // 5) Centered Fluid Sliding Mode Dial (视频 · [照片] · 实况)
            ShootingModePillBar(
                currentMode = shootingMode,
                disabled = isRecordingVideo || isCapturingLivePhoto,
                onSelectMode = onSelectShootingMode,
                modifier = Modifier.onboardingTarget(onboardingTargets, OnboardingTarget.MODE_DIAL)
            )

            Spacer(Modifier.height(10.dp))

            // 7) Bottom Shutter Dock (smooth morph between Minimalist & Retro metallic shutter!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GalleryThumbButton(
                    jobs = jobs,
                    onClick = onOpenGallery,
                    modifier = Modifier
                        .size(50.dp)
                        .onboardingTarget(onboardingTargets, OnboardingTarget.GALLERY_ROLL)
                )

                DynamicShutterButton(
                    shootingMode = shootingMode,
                    isCapturing = hw.isCapturing,
                    isRecordingVideo = isRecordingVideo,
                    isCapturingLivePhoto = isCapturingLivePhoto,
                    livePhotoProgress = livePhotoProgress,
                    isDoubleExposureStep2 = doubleExposure.enabled && doubleExposure.hasFirstFrame,
                    isRetroStyle = isRetro,
                    size = 74.dp,
                    onClick = onCapture
                )

                BottomRightCameraFilmButton(
                    activeStock = activeStock,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenCatalog()
                    },
                    modifier = Modifier.onboardingTarget(onboardingTargets, OnboardingTarget.FILM_CATALOG)
                )
            }
        }
    }

    if (showMoreSheet) {
        QuickSettingsSheet(
            uiStyle = uiStyle,
            recipe = recipe,
            framelineEnabled = showFramelineInViewfinder,
            doubleExposureEnabled = doubleExposure.enabled,
            histogramEnabled = histogramEnabled,
            horizonLevelEnabled = horizonLevelEnabled,
            shutterTimer = shutterTimer,
            shutterSoundProfile = shutterSoundProfile,
            videoResolution = videoResolution,
            videoFrameRate = videoFrameRate,
            landscapeEnabled = landscapeEnabled,
            showGrid = showGrid,
            updateCheckState = updateCheckState,
            onCheckForUpdates = onCheckForUpdates,
            onToggleUiStyle = onToggleUiStyle,
            onToggleCaptureMode = onToggleCaptureMode,
            onToggleSmartExposure = onToggleSmartExposure,
            onToggleWhiteBorder = onToggleWhiteBorder,
            onToggleWhiteBorderExif = onToggleWhiteBorderExif,
            onToggleFrameline = onToggleFrameline,
            onToggleDoubleExposure = onToggleDoubleExposure,
            onToggleHistogram = onToggleHistogram,
            onToggleHorizonLevel = onToggleHorizonLevel,
            onSelectShutterTimer = onSelectShutterTimer,
            onReplayOnboarding = onReplayOnboarding,
            onOpenDoubleExposureStudio = onOpenDoubleExposureStudio,
            onSelectShutterSound = onSelectShutterSound,
            onSelectVideoResolution = onSelectVideoResolution,
            onSelectVideoFrameRate = onSelectVideoFrameRate,
            onToggleLandscape = onToggleLandscape,
            onToggleGrid = { showGrid = !showGrid },
            onToggleRebate = onToggleRebate,
            onSelectRebateStyle = onSelectRebateStyle,
            onCycleDateStamp = onCycleDateStamp,
            onOpenRecipe = onOpenRecipe,
            onOpenGuide = onOpenGuide,
            onOpenLogs = onOpenLogs,
            onOpenLicenses = onOpenLicenses,
            onDismiss = { showMoreSheet = false }
        )
    }
}

@Composable
private fun UnifiedIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
