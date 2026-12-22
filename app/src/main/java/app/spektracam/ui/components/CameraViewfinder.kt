// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.components

import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.spektracam.camera.HorizonLevelState
import app.spektracam.gl.FilmPreviewRenderer
import app.spektracam.gl.LiveHistogramData
import app.spektracam.model.FilmGate
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Buttery-smooth 60/120fps OpenGL ES 3.0 live viewfinder:
 * - Fixed-size GLSurfaceView (zero EGL/SurfaceFlinger reallocation jank during gate morphs).
 * - Draw-phase-only GPU EvenOdd rounded-cutout matte driven by critically-damped pixel springs.
 * - Leica/Fujifilm OVF Bright-Line Focal Frameline overlay: spring-animated white rounded frame box
 *   with darkened outer surround, floating focal length badge (e.g. "46mm"), and live 2-finger pinch!
 * - Conflict-free unified gesture recognizer: Tap-to-Focus + 1-finger vertical EV sun rail + 2-finger pinch.
 */
@Composable
fun CameraViewfinder(
    modifier: Modifier = Modifier,
    gate: FilmGate,
    evStops: Float,
    shutterFlashTick: Long,
    focusPoint: Offset?,
    isBakingLut: Boolean,
    showGridLines: Boolean = false,
    framelineEnabled: Boolean = false,
    framelineFocalMm: Int = 35,
    framelineCropFactor: Float = 1.0f,
    focalHudMm: Int? = null,
    histogramEnabled: Boolean = false,
    histogramData: LiveHistogramData? = null,
    horizonLevelEnabled: Boolean = false,
    horizonLevelState: HorizonLevelState = HorizonLevelState(),
    aeAfLocked: Boolean = false,
    splitCompareEnabled: Boolean = false,
    splitComparePosition: Float = 0.50f,
    tiltShiftMode: app.spektracam.model.TiltShiftMode = app.spektracam.model.TiltShiftMode.OFF,
    tiltShiftCenter: Float = 0.50f,
    tiltShiftBandWidth: Float = 0.22f,
    showTiltShiftGuide: Boolean = false,
    timerCountdownRemaining: Int = 0,
    onCancelTimerCountdown: () -> Unit = {},
    onboardingTargets: OnboardingTargetsState? = null,
    extraBottomInsetDp: Float = 0f,
    maskColor: Color = Color.Black,
    maskColorProvider: (() -> Color)? = null,
    onRendererCreated: (FilmPreviewRenderer) -> Unit,
    onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    onHighlightMeterSample: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onHistogramSample: (LiveHistogramData) -> Unit = {},
    onTapFocus: (normX: Float, normY: Float, pixelOffset: Offset) -> Unit,
    onLongPressAeAfLock: (normX: Float, normY: Float, pixelOffset: Offset) -> Unit = { _, _, _ -> },
    onUnlockAeAf: () -> Unit = {},
    onSplitComparePositionChange: (gateFraction: Float, stageFraction: Float) -> Unit = { _, _ -> },
    onDragEv: (Float) -> Unit,
    onPinchZoom: (Float) -> Unit = {}
) {
    val fallbackMaskColor by animateColorAsState(
        targetValue = maskColor,
        animationSpec = tween(durationMillis = 280),
        label = "vfMaskColor"
    )
    val resolveMaskColor: () -> Color = maskColorProvider ?: { fallbackMaskColor }
    val density = LocalDensity.current
    val targetBottomInsetPx = with(density) { extraBottomInsetDp.coerceAtLeast(0f).dp.toPx() }
    val animBottomInsetPx = remember { Animatable(targetBottomInsetPx) }
    LaunchedEffect(targetBottomInsetPx) {
        animBottomInsetPx.animateTo(
            targetValue = targetBottomInsetPx,
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f)
        )
    }
    val shutterAlpha = remember { Animatable(0f) }
    val framelineFlashPulse = remember { Animatable(0f) }
    var isDraggingEv by remember { mutableStateOf(false) }
    var isPinching by remember { mutableStateOf(false) }
    var dragAnchorPoint by remember { mutableStateOf<Offset?>(null) }
    var latestEv by remember { mutableFloatStateOf(evStops) }
    latestEv = evStops
    var lastFocalHudMm by remember { mutableIntStateOf(24) }
    if (focalHudMm != null) {
        lastFocalHudMm = focalHudMm
    }

    val onTapFocusRef by rememberUpdatedState(onTapFocus)
    val onLongPressAeAfLockRef by rememberUpdatedState(onLongPressAeAfLock)
    val onSplitComparePositionChangeRef by rememberUpdatedState(onSplitComparePositionChange)
    val splitCompareEnabledRef = rememberUpdatedState(splitCompareEnabled)
    val splitComparePositionRef = rememberUpdatedState(splitComparePosition)
    val onDragEvRef by rememberUpdatedState(onDragEv)
    val onPinchZoomRef by rememberUpdatedState(onPinchZoom)
    val framelineActive = framelineEnabled && framelineCropFactor > 1.02f
    val haptic = LocalHapticFeedback.current
    val splitGrabPx = with(density) { 28.dp.toPx() }

    var prevHorizonLevel by remember { mutableStateOf(false) }
    LaunchedEffect(horizonLevelEnabled, horizonLevelState.isLevel, horizonLevelState.isActive) {
        val nowLevel = horizonLevelEnabled && horizonLevelState.isActive && horizonLevelState.isLevel
        if (nowLevel && !prevHorizonLevel) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        prevHorizonLevel = nowLevel
    }

    LaunchedEffect(shutterFlashTick) {
        if (shutterFlashTick > 0L) {
            launch {
                shutterAlpha.snapTo(0.82f)
                shutterAlpha.animateTo(0f, animationSpec = tween(durationMillis = 175))
            }
            if (framelineActive) {
                launch {
                    framelineFlashPulse.snapTo(1f)
                    framelineFlashPulse.animateTo(0f, animationSpec = tween(durationMillis = 240))
                }
            }
        }
    }

    val activeReticle = if (isDraggingEv) (focusPoint ?: dragAnchorPoint) else focusPoint

    BoxWithConstraints(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val stageW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val stageH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val availH = (stageH - targetBottomInsetPx).coerceAtLeast(120f)
        val isLandscapeView = stageW > stageH
        val availRatio = stageW / availH

        val targetRatio = when {
            gate == FilmGate.FULL -> if (isLandscapeView) 4f / 3f else 3f / 4f
            gate.isPanoramic -> gate.aspectW / gate.aspectH
            isLandscapeView -> maxOf(gate.aspectW, gate.aspectH) / minOf(gate.aspectW, gate.aspectH)
            else -> minOf(gate.aspectW, gate.aspectH) / maxOf(gate.aspectW, gate.aspectH)
        }

        val targetFrameW = (if (availRatio > targetRatio) availH * targetRatio else stageW).coerceIn(1f, stageW)
        val targetFrameH = (if (availRatio > targetRatio) availH else stageW / targetRatio).coerceIn(1f, availH)

        // Keep OpenGL split-compare pixel position aligned with active gate bounds on gate/orientation change
        LaunchedEffect(splitCompareEnabled, splitComparePosition, targetFrameW, stageW) {
            if (splitCompareEnabled && stageW > 1f) {
                val gateLeft = (stageW - targetFrameW) * 0.5f
                val stageFrac = ((gateLeft + targetFrameW * splitComparePosition.coerceIn(0.10f, 0.90f)) / stageW).coerceIn(0.05f, 0.95f)
                onSplitComparePositionChangeRef(splitComparePosition, stageFrac)
            }
        }

        // Publish exact visible rounded-gate Rect to BOTH Onboarding AND OpenGL Tilt-Shift uGateRect
        // so Tilt-Shift top & bottom blur are 100% symmetric and aligned with dashed guide lines!
        var localRenderer by remember { mutableStateOf<FilmPreviewRenderer?>(null) }
        var stageRootOffset by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(localRenderer, stageW, availH, targetFrameW, targetFrameH) {
            val r = localRenderer
            if (r != null && targetFrameW > 10f && targetFrameH > 10f) {
                val left = (stageW - targetFrameW) * 0.5f
                val top = (availH - targetFrameH) * 0.5f
                r.updateViewfinderGateRect(left, top, targetFrameW, targetFrameH)
            }
        }
        LaunchedEffect(stageRootOffset, stageW, availH, targetFrameW, targetFrameH, onboardingTargets) {
            if (onboardingTargets != null && stageW > 10f && targetFrameW > 10f && targetFrameH > 10f) {
                val l = stageRootOffset.x + (stageW - targetFrameW) * 0.5f
                val t = stageRootOffset.y + (availH - targetFrameH) * 0.5f
                onboardingTargets.update(
                    OnboardingTarget.VIEWFINDER,
                    Rect(l, t, l + targetFrameW, t + targetFrameH)
                )
            }
        }

        // Independent width & height pixel springs (read ONLY in draw/graphicsLayer/pointer phases!)
        val animFrameW = remember { Animatable(0f) }
        val animFrameH = remember { Animatable(0f) }
        val animFramelineCrop = remember { Animatable(1f) }
        val animFramelineAlpha = remember { Animatable(0f) }
        var lastStageW by remember { mutableFloatStateOf(0f) }
        var lastStageH by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(targetFrameW, targetFrameH, stageW, stageH) {
            val stageChanged = animFrameW.value <= 1f ||
                animFrameH.value <= 1f ||
                abs(stageW - lastStageW) > 2f ||
                abs(stageH - lastStageH) > 2f
            lastStageW = stageW
            lastStageH = stageH

            if (stageChanged) {
                animFrameW.snapTo(targetFrameW)
                animFrameH.snapTo(targetFrameH)
            } else {
                val spec = spring<Float>(dampingRatio = 0.90f, stiffness = 340f)
                launch { animFrameW.animateTo(targetFrameW, animationSpec = spec) }
                launch { animFrameH.animateTo(targetFrameH, animationSpec = spec) }
            }
        }

        LaunchedEffect(framelineEnabled, framelineCropFactor) {
            val targetCrop = if (framelineEnabled) framelineCropFactor.coerceIn(1f, 3.8f) else 1f
            val targetAlpha = if (framelineEnabled && framelineCropFactor > 1.02f) 1f else 0f
            launch {
                animFramelineCrop.animateTo(
                    targetValue = targetCrop,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 430f)
                )
            }
            launch {
                animFramelineAlpha.animateTo(
                    targetValue = targetAlpha,
                    animationSpec = tween(durationMillis = 175)
                )
            }
        }

        val mattePath = remember { Path() }
        val innerPath = remember { Path() }
        val framelineMattePath = remember { Path() }
        val framelineBoxPath = remember { Path() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached && onboardingTargets != null) {
                        val b = coords.boundsInRoot()
                        stageRootOffset = Offset(b.left, b.top)
                    }
                }
        ) {
            // Fixed full-stage GLSurfaceView with EGL_RECORDABLE_ANDROID config for GPU filtered Video & Live Photo!
            // clipToBounds() + explicit Z-order keeps SurfaceView's legacy hole-punch strictly inside its bounds
            // on Android 8-11 (API 26-30, e.g. MIUI 12/12.5) so top bars never vanish!
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(3)
                        setEGLConfigChooser(RecordableEglConfigChooser())
                        setZOrderOnTop(false)
                        setZOrderMediaOverlay(false)
                        // Android 11+ (API 30+): tell SurfaceFlinger this 30fps camera preview layer has
                        // NO frame-rate preference (0f) so it NEVER down-votes the 120Hz Compose UI to 60Hz!
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            holder.addCallback(object : android.view.SurfaceHolder.Callback {
                                private fun clearVote(s: android.view.Surface?) {
                                    if (s == null || !s.isValid) return
                                    runCatching {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                            s.setFrameRate(
                                                0f,
                                                android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                                                android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                                            )
                                        } else {
                                            s.setFrameRate(
                                                0f,
                                                android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                                            )
                                        }
                                    }
                                }
                                override fun surfaceCreated(h: android.view.SurfaceHolder) = clearVote(h.surface)
                                override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, ht: Int) = clearVote(h.surface)
                                override fun surfaceDestroyed(h: android.view.SurfaceHolder) = Unit
                            })
                        }
                        val renderer = FilmPreviewRenderer(
                            onSurfaceTextureReady = onSurfaceTextureReady,
                            requestRenderCallback = { runCatching { requestRender() } },
                            onHighlightMeterSample = onHighlightMeterSample,
                            onHistogramSample = onHistogramSample
                        )
                        setRenderer(renderer)
                        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                        localRenderer = renderer
                        onRendererCreated(renderer)
                    }
                }
            )

            // Dedicated viewfinder gesture layer positioned BELOW interactive HUD pills (AE/AF unlock / Cancel timer)
            // so tapping top HUD pills never leaks a stray tap-focus event to Camera2!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val startPos = firstDown.position
                            val downMonoMs = SystemClock.uptimeMillis()
                            var prevPos = startPos
                            var mode = 0 // 0=undecided, 1=evDrag, 2=pinch, 3=aeAfLocked, 4=splitDrag
                            var movedPastSlop = false

                            val swInit = size.width.toFloat().coerceAtLeast(1f)
                            val shInit = size.height.toFloat().coerceAtLeast(1f)
                            val usableHInit = (shInit - animBottomInsetPx.value).coerceAtLeast(120f)
                            val fwInit = (if (animFrameW.value > 1f) animFrameW.value else swInit).coerceIn(1f, swInit)
                            val fhInit = (if (animFrameH.value > 1f) animFrameH.value else usableHInit).coerceIn(1f, usableHInit)
                            val leftInit = (swInit - fwInit) * 0.5f
                            val topInit = (usableHInit - fhInit) * 0.5f

                            if (splitCompareEnabledRef.value) {
                                val splitLineX = leftInit + fwInit * splitComparePositionRef.value.coerceIn(0.10f, 0.90f)
                                if (abs(startPos.x - splitLineX) <= splitGrabPx && startPos.y in topInit..(topInit + fhInit)) {
                                    mode = 4
                                    movedPastSlop = true
                                    firstDown.consume()
                                }
                            }

                            while (true) {
                                val event = if (mode == 0 && !movedPastSlop) {
                                    val remMs = (460L - (SystemClock.uptimeMillis() - downMonoMs)).coerceAtLeast(1L)
                                    val timed = withTimeoutOrNull(remMs) { awaitPointerEvent() }
                                    if (timed == null) {
                                        // Long press reached (460ms stationary) -> lock AE/AF on exact touched point!
                                        mode = 3
                                        movedPastSlop = true
                                        dragAnchorPoint = startPos
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onLongPressAeAfLockRef(
                                            ((startPos.x - leftInit) / fwInit).coerceIn(0f, 1f),
                                            ((startPos.y - topInit) / fhInit).coerceIn(0f, 1f),
                                            startPos
                                        )
                                        continue
                                    }
                                    timed
                                } else {
                                    awaitPointerEvent()
                                }
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount == 0) break

                                if (mode == 4) {
                                    val change = event.changes.firstOrNull { it.pressed } ?: break
                                    val gateFrac = ((change.position.x - leftInit) / fwInit).coerceIn(0.10f, 0.90f)
                                    val stageFrac = ((leftInit + fwInit * gateFrac) / swInit).coerceIn(0.05f, 0.95f)
                                    onSplitComparePositionChangeRef(gateFrac, stageFrac)
                                    change.consume()
                                } else if (pressedCount >= 2 && mode != 3) {
                                    if (mode == 1) isDraggingEv = false
                                    mode = 2
                                    isPinching = true
                                    movedPastSlop = true
                                    val zoomChange = event.calculateZoom()
                                    if (abs(zoomChange - 1f) > 0.002f) {
                                        onPinchZoomRef(zoomChange)
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (mode != 2 && mode != 3) {
                                    val change = event.changes.firstOrNull { it.pressed } ?: break
                                    val totalDx = change.position.x - startPos.x
                                    val totalDy = change.position.y - startPos.y
                                    val dist = hypot(totalDx.toDouble(), totalDy.toDouble()).toFloat()
                                    if (!movedPastSlop && dist > touchSlop) {
                                        movedPastSlop = true
                                        if (abs(totalDy) > abs(totalDx) * 1.15f) {
                                            mode = 1
                                            isDraggingEv = true
                                            if (dragAnchorPoint == null) dragAnchorPoint = startPos
                                        }
                                    }
                                    if (mode == 1) {
                                        val dy = change.position.y - prevPos.y
                                        if (abs(dy) > 0.2f) {
                                            val deltaEv = (-dy / 180f)
                                            val nextEv = (latestEv + deltaEv).coerceIn(-2.0f, 2.0f)
                                            latestEv = nextEv
                                            onDragEvRef(nextEv)
                                        }
                                        change.consume()
                                    }
                                    prevPos = change.position
                                } else if (mode == 3) {
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }

                            if (mode == 0 && !movedPastSlop) {
                                dragAnchorPoint = startPos
                                onTapFocusRef(
                                    ((startPos.x - leftInit) / fwInit).coerceIn(0f, 1f),
                                    ((startPos.y - topInit) / fhInit).coerceIn(0f, 1f),
                                    startPos
                                )
                            }
                            if (isDraggingEv) isDraggingEv = false
                            if (isPinching) isPinching = false
                        }
                    }
            )

            // Draw-phase-only GPU overlay: grid, bright-line frameline box, focus reticle, shutter blackout, EvenOdd matte
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sw = size.width
                val sh = size.height
                if (sw <= 1f || sh <= 1f) return@Canvas

                val usableH = (sh - animBottomInsetPx.value).coerceAtLeast(120f)
                val fw = (if (animFrameW.value > 1f) animFrameW.value else targetFrameW).coerceIn(1f, sw)
                val fh = (if (animFrameH.value > 1f) animFrameH.value else targetFrameH).coerceIn(1f, usableH)
                val left = (sw - fw) * 0.5f
                val top = (usableH - fh) * 0.5f
                val right = left + fw
                val bottom = top + fh
                val cornerPx = 24.dp.toPx().coerceAtMost(minOf(fw, fh) * 0.28f)
                val cornerRadius = CornerRadius(cornerPx, cornerPx)
                val innerRoundRect = RoundRect(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    cornerRadius = cornerRadius
                )

                val flAlpha = animFramelineAlpha.value.coerceIn(0f, 1f)
                val flCrop = animFramelineCrop.value.coerceIn(1f, 3.8f)
                val drawFrameline = flAlpha > 0.01f && flCrop > 1.015f

                val boxW = if (drawFrameline) (fw / flCrop).coerceIn(48f, fw) else fw
                val boxH = if (drawFrameline) (fh / flCrop).coerceIn(48f, fh) else fh
                val boxLeft = left + (fw - boxW) * 0.5f
                val boxTop = top + (fh - boxH) * 0.5f
                val boxRight = boxLeft + boxW
                val boxBottom = boxTop + boxH
                val boxCornerPx = 8.dp.toPx().coerceAtMost(minOf(boxW, boxH) * 0.14f)
                val boxCorner = CornerRadius(boxCornerPx, boxCornerPx)
                val boxRoundRect = RoundRect(boxLeft, boxTop, boxRight, boxBottom, boxCorner)

                innerPath.reset()
                innerPath.addRoundRect(innerRoundRect)

                clipPath(innerPath) {
                    // Leica / Fujifilm OVF Bright-Line Frameline Surround & Crisp Box
                    if (drawFrameline) {
                        framelineMattePath.reset()
                        framelineMattePath.fillType = PathFillType.EvenOdd
                        framelineMattePath.addRect(Rect(left - 2f, top - 2f, right + 2f, bottom + 2f))
                        framelineMattePath.addRoundRect(boxRoundRect)
                        drawPath(
                            path = framelineMattePath,
                            color = Color.Black.copy(alpha = 0.56f * flAlpha)
                        )
                    }

                    // Rule-of-thirds grid adapts neatly inside the bright-line frameline when active
                    if (showGridLines) {
                        val gLeft = if (drawFrameline && flAlpha > 0.35f) boxLeft else left
                        val gTop = if (drawFrameline && flAlpha > 0.35f) boxTop else top
                        val gW = if (drawFrameline && flAlpha > 0.35f) boxW else fw
                        val gH = if (drawFrameline && flAlpha > 0.35f) boxH else fh
                        val gColor = Color.White.copy(alpha = 0.24f)
                        val swLine = 0.65.dp.toPx()
                        drawLine(gColor, Offset(gLeft + gW / 3f, gTop), Offset(gLeft + gW / 3f, gTop + gH), swLine)
                        drawLine(gColor, Offset(gLeft + gW * 2f / 3f, gTop), Offset(gLeft + gW * 2f / 3f, gTop + gH), swLine)
                        drawLine(gColor, Offset(gLeft, gTop + gH / 3f), Offset(gLeft + gW, gTop + gH / 3f), swLine)
                        drawLine(gColor, Offset(gLeft, gTop + gH * 2f / 3f), Offset(gLeft + gW, gTop + gH * 2f / 3f), swLine)
                    }

                    // Leica/Ricoh-Style Razor-Thin Electronic Horizon Level (turns warm gold when perfectly level!)
                    if (horizonLevelEnabled && horizonLevelState.isActive) {
                        val hCx = left + fw * 0.5f
                        val hCy = top + fh * 0.5f
                        val levelColor = if (horizonLevelState.isLevel) Color(0xFFE8B84B) else Color.White.copy(alpha = 0.80f)
                        val refColor = if (horizonLevelState.isLevel) Color(0xFFE8B84B).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.36f)
                        val strokePx = if (horizonLevelState.isLevel) 1.55.dp.toPx() else 1.05.dp.toPx()
                        val innerGap = 24.dp.toPx()
                        val outerTick = 12.dp.toPx()

                        // Fixed horizontal reference wing ticks on left & right
                        drawLine(refColor, Offset(hCx - innerGap - outerTick, hCy), Offset(hCx - innerGap, hCy), strokePx, cap = StrokeCap.Round)
                        drawLine(refColor, Offset(hCx + innerGap, hCy), Offset(hCx + innerGap + outerTick, hCy), strokePx, cap = StrokeCap.Round)

                        // Rotating true-horizon center reticle bar
                        rotate(degrees = -horizonLevelState.rollDegrees, pivot = Offset(hCx, hCy)) {
                            val halfBar = 20.dp.toPx()
                            drawLine(levelColor, Offset(hCx - halfBar, hCy), Offset(hCx + halfBar, hCy), strokePx, cap = StrokeCap.Round)
                            if (horizonLevelState.isLevel) {
                                drawCircle(levelColor, radius = 2.dp.toPx(), center = Offset(hCx, hCy))
                            }
                        }
                    }

                    // Crisp white bright-line frame border + subtle shutter flash confirmation
                    if (drawFrameline) {
                        val pulse = framelineFlashPulse.value
                        val borderStroke = (1.45.dp + (pulse * 1.4f).dp).toPx()
                        drawRoundRect(
                            color = Color.White.copy(alpha = (0.94f * flAlpha).coerceIn(0f, 1f)),
                            topLeft = Offset(boxLeft, boxTop),
                            size = Size(boxW, boxH),
                            cornerRadius = boxCorner,
                            style = Stroke(width = borderStroke)
                        )
                        // Subtle rangefinder center cross-tick while pinching
                        if (isPinching) {
                            val cx = boxLeft + boxW * 0.5f
                            val cy = boxTop + boxH * 0.5f
                            val arm = 6.dp.toPx()
                            val crossColor = Color.White.copy(alpha = 0.52f * flAlpha)
                            drawLine(crossColor, Offset(cx - arm, cy), Offset(cx + arm, cy), 1.dp.toPx())
                            drawLine(crossColor, Offset(cx, cy - arm), Offset(cx, cy + arm), 1.dp.toPx())
                        }
                    }

                    // Live 60fps Half-Screen Split Compare Divider Line & Tactile Circular Handle
                    if (splitCompareEnabled) {
                        val splitX = left + fw * splitComparePosition.coerceIn(0.10f, 0.90f)
                        val midY = top + fh * 0.5f
                        val handleR = 14.dp.toPx()
                        // Subtle shadow under white hairline for bright scenes
                        drawLine(Color.Black.copy(alpha = 0.42f), Offset(splitX, top), Offset(splitX, bottom), 3.dp.toPx())
                        drawLine(Color.White.copy(alpha = 0.94f), Offset(splitX, top), Offset(splitX, bottom), 1.3.dp.toPx())
                        // Draggable circular split handle
                        drawCircle(Color(0xD8141418), radius = handleR, center = Offset(splitX, midY))
                        drawCircle(Color.White.copy(alpha = 0.92f), radius = handleR, center = Offset(splitX, midY), style = Stroke(width = 1.25.dp.toPx()))
                        // Left & right chevron ticks inside handle
                        val arrowOff = 3.5.dp.toPx()
                        val arrowW = 3.8.dp.toPx()
                        val arrowH = 3.6.dp.toPx()
                        drawLine(Color.White, Offset(splitX - arrowOff, midY - arrowH), Offset(splitX - arrowOff - arrowW, midY), 1.4.dp.toPx(), StrokeCap.Round)
                        drawLine(Color.White, Offset(splitX - arrowOff - arrowW, midY), Offset(splitX - arrowOff, midY + arrowH), 1.4.dp.toPx(), StrokeCap.Round)
                        drawLine(Color.White, Offset(splitX + arrowOff, midY - arrowH), Offset(splitX + arrowOff + arrowW, midY), 1.4.dp.toPx(), StrokeCap.Round)
                        drawLine(Color.White, Offset(splitX + arrowOff + arrowW, midY), Offset(splitX + arrowOff, midY + arrowH), 1.4.dp.toPx(), StrokeCap.Round)
                    }

                    // Focus reticle + Vertical Sun Exposure Rail clamped cleanly inside the active gate frame
                    if (activeReticle != null) {
                        val r = 28.dp.toPx().coerceAtMost(minOf(fw, fh) * 0.22f)
                        val arm = 10.dp.toPx().coerceAtMost(r * 0.45f)
                        val strokeW = if (aeAfLocked) 2.0.dp.toPx() else 1.6.dp.toPx()
                        val c = when {
                            aeAfLocked -> Color(0xFFE8B84B)
                            isDraggingEv -> Color(0xFFF6C21A)
                            else -> Color.White.copy(alpha = 0.92f)
                        }
                        val minCx = left + r + 12f
                        val maxCx = (right - r - 36f).coerceAtLeast(minCx)
                        val minCy = top + r + 14f
                        val maxCy = (bottom - r - 14f).coerceAtLeast(minCy)
                        val cx = activeReticle.x.coerceIn(minCx, maxCx)
                        val cy = activeReticle.y.coerceIn(minCy, maxCy)
                        val x0 = cx - r
                        val y0 = cy - r
                        val x1 = cx + r
                        val y1 = cy + r

                        drawLine(c, Offset(x0, y0), Offset(x0 + arm, y0), strokeW)
                        drawLine(c, Offset(x0, y0), Offset(x0, y0 + arm), strokeW)
                        drawLine(c, Offset(x1, y0), Offset(x1 - arm, y0), strokeW)
                        drawLine(c, Offset(x1, y0), Offset(x1, y0 + arm), strokeW)
                        drawLine(c, Offset(x0, y1), Offset(x0 + arm, y1), strokeW)
                        drawLine(c, Offset(x0, y1), Offset(x0, y1 - arm), strokeW)
                        drawLine(c, Offset(x1, y1), Offset(x1 - arm, y1), strokeW)
                        drawLine(c, Offset(x1, y1), Offset(x1, y1 - arm), strokeW)
                        if (aeAfLocked) {
                            // Inner crisp gold lock square & center dot
                            val ir = r * 0.62f
                            drawRect(
                                color = c.copy(alpha = 0.72f),
                                topLeft = Offset(cx - ir, cy - ir),
                                size = Size(ir * 2f, ir * 2f),
                                style = Stroke(width = 1.1.dp.toPx())
                            )
                            drawCircle(color = c, radius = 2.2.dp.toPx(), center = Offset(cx, cy))
                        }

                        val railX = if (x1 + 22.dp.toPx() < right - 10f) x1 + 16.dp.toPx() else x0 - 16.dp.toPx()
                        val railHalf = 38.dp.toPx().coerceAtMost(fh * 0.34f)
                        val railTop = (cy - railHalf).coerceAtLeast(top + 12f)
                        val railBot = (cy + railHalf).coerceAtMost(bottom - 12f)
                        val norm = ((evStops + 2.0f) / 4.0f).coerceIn(0f, 1f)
                        val sunY = railBot - norm * (railBot - railTop)

                        drawLine(
                            color = c.copy(alpha = 0.45f),
                            start = Offset(railX, railTop),
                            end = Offset(railX, (sunY - 9.dp.toPx()).coerceAtLeast(railTop)),
                            strokeWidth = 1.2.dp.toPx()
                        )
                        drawLine(
                            color = c.copy(alpha = 0.45f),
                            start = Offset(railX, (sunY + 9.dp.toPx()).coerceAtMost(railBot)),
                            end = Offset(railX, railBot),
                            strokeWidth = 1.2.dp.toPx()
                        )

                        val sunR = 4.2.dp.toPx()
                        drawCircle(color = c, radius = sunR, center = Offset(railX, sunY), style = Stroke(width = 1.3.dp.toPx()))
                        val rayIn = 6.dp.toPx()
                        val rayOut = 8.2.dp.toPx()
                        for (i in 0 until 8) {
                            val ang = i * Math.PI / 4.0
                            val ca = cos(ang).toFloat()
                            val sa = sin(ang).toFloat()
                            drawLine(
                                color = c,
                                start = Offset(railX + ca * rayIn, sunY + sa * rayIn),
                                end = Offset(railX + ca * rayOut, sunY + sa * rayOut),
                                strokeWidth = 1.1.dp.toPx()
                            )
                        }
                    }

                    // Shutter blackout inside active capture box (gives tactile confirmation of frameline crop!)
                    // Subtle Optical Tilt-Shift Focus-Plane Guide Lines (shown while adjusting Tilt-Shift)
                    if (showTiltShiftGuide && tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF) {
                        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                        val guideColor = Color(0xFFE8B84B).copy(alpha = 0.85f)
                        val centerColor = Color(0xFFE8B84B).copy(alpha = 0.30f)
                        val halfB = tiltShiftBandWidth.coerceIn(0.08f, 0.42f) * 0.5f
                        when (tiltShiftMode) {
                            app.spektracam.model.TiltShiftMode.HORIZONTAL -> {
                                val cy = top + fh * tiltShiftCenter.coerceIn(0.15f, 0.85f)
                                val y1 = (cy - fh * halfB).coerceIn(top + 4f, top + fh - 4f)
                                val y2 = (cy + fh * halfB).coerceIn(top + 4f, top + fh - 4f)
                                drawLine(guideColor, Offset(left, y1), Offset(left + fw, y1), 1.25.dp.toPx(), pathEffect = dash)
                                drawLine(guideColor, Offset(left, y2), Offset(left + fw, y2), 1.25.dp.toPx(), pathEffect = dash)
                                drawLine(centerColor, Offset(left + 12.dp.toPx(), cy), Offset(left + fw - 12.dp.toPx(), cy), 0.75.dp.toPx())
                            }
                            app.spektracam.model.TiltShiftMode.VERTICAL -> {
                                val cx = left + fw * tiltShiftCenter.coerceIn(0.15f, 0.85f)
                                val x1 = (cx - fw * halfB).coerceIn(left + 4f, left + fw - 4f)
                                val x2 = (cx + fw * halfB).coerceIn(left + 4f, left + fw - 4f)
                                drawLine(guideColor, Offset(x1, top), Offset(x1, top + fh), 1.25.dp.toPx(), pathEffect = dash)
                                drawLine(guideColor, Offset(x2, top), Offset(x2, top + fh), 1.25.dp.toPx(), pathEffect = dash)
                                drawLine(centerColor, Offset(cx, top + 12.dp.toPx()), Offset(cx, top + fh - 12.dp.toPx()), 0.75.dp.toPx())
                            }
                            app.spektracam.model.TiltShiftMode.RADIAL -> {
                                val cx = left + fw * 0.5f
                                val cy = top + fh * tiltShiftCenter.coerceIn(0.15f, 0.85f)
                                val rad = (minOf(fw, fh) * halfB * 1.15f).coerceAtLeast(24.dp.toPx())
                                drawCircle(
                                    color = guideColor,
                                    radius = rad,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.25.dp.toPx(), pathEffect = dash)
                                )
                            }
                            else -> Unit
                        }
                    }

                    if (shutterAlpha.value > 0.01f) {
                        if (drawFrameline) {
                            framelineBoxPath.reset()
                            framelineBoxPath.addRoundRect(boxRoundRect)
                            clipPath(framelineBoxPath) {
                                drawRect(Color.Black.copy(alpha = shutterAlpha.value))
                            }
                        } else {
                            drawRect(Color.Black.copy(alpha = shutterAlpha.value))
                        }
                    }
                }

                // Opaque hardware-curtain EvenOdd matte seamlessly matching outer screen backdrop (pure draw phase!)
                mattePath.reset()
                mattePath.fillType = PathFillType.EvenOdd
                mattePath.addRect(Rect(-2f, -2f, sw + 2f, sh + 2f))
                mattePath.addRoundRect(innerRoundRect)
                drawPath(path = mattePath, color = resolveMaskColor())

                // Subtle rounded hairline border tracing the fluidly morphing gate window
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.14f),
                    topLeft = Offset(left, top),
                    size = Size(fw, fh),
                    cornerRadius = cornerRadius,
                    style = Stroke(width = 0.75.dp.toPx())
                )
            }

            // Floating bright-line focal length label right above the top edge of the white frame box (e.g. "46mm")
            if (framelineEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            val usableH = (stageH - animBottomInsetPx.value).coerceAtLeast(120f)
                            val fh = (if (animFrameH.value > 1f) animFrameH.value else usableH).coerceIn(1f, usableH)
                            val crop = animFramelineCrop.value.coerceIn(1f, 3.8f)
                            val gateTop = (usableH - fh) * 0.5f
                            val boxH = (fh / crop).coerceIn(48f, fh)
                            val boxTop = gateTop + (fh - boxH) * 0.5f
                            alpha = animFramelineAlpha.value.coerceIn(0f, 1f)
                            translationY = (boxTop - size.height - 6.dp.toPx()).coerceAtLeast(gateTop + 8.dp.toPx())
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isPinching) "${framelineFocalMm}mm · ${"%.1f".format(framelineCropFactor)}×" else "${framelineFocalMm}mm",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Sleek transient floating focal-length pill during 14mm–200mm seamless optical transitions
            AnimatedVisibility(
                visible = focalHudMm != null && !isDraggingEv && !framelineEnabled,
                enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.90f, animationSpec = tween(160)),
                exit = fadeOut(tween(240)) + scaleOut(targetScale = 0.94f, animationSpec = tween(240)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val usableH = (stageH - animBottomInsetPx.value).coerceAtLeast(120f)
                        val fh = (if (animFrameH.value > 1f) animFrameH.value else usableH).coerceIn(1f, usableH)
                        translationY = ((usableH - fh) * 0.5f).coerceAtLeast(0f) + 12.dp.toPx()
                    }
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xBD0D0D10))
                        .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${lastFocalHudMm}mm",
                        color = Color(0xFFF5F5F7),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Golden AE/AF LOCK badge at top-center of active gate (tap pill to unlock cleanly!)
            AnimatedVisibility(
                visible = aeAfLocked && !isDraggingEv && focalHudMm == null,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.90f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val usableH = (stageH - animBottomInsetPx.value).coerceAtLeast(120f)
                        val fh = (if (animFrameH.value > 1f) animFrameH.value else usableH).coerceIn(1f, usableH)
                        translationY = ((usableH - fh) * 0.5f).coerceAtLeast(0f) + 12.dp.toPx()
                    }
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xE6E8B84B))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUnlockAeAf()
                        }
                        .padding(horizontal = 11.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "AE/AF LOCK",
                        tint = Color.Black,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = "AE/AF LOCK · tap to unlock",
                        color = Color.Black,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Whisper-quiet "Original" / "Film" corner badges when Live Half-Screen Split Compare is active
            if (splitCompareEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .graphicsLayer {
                            val usableH = (stageH - animBottomInsetPx.value).coerceAtLeast(120f)
                            val fw = (if (animFrameW.value > 1f) animFrameW.value else stageW).coerceIn(1f, stageW)
                            val fh = (if (animFrameH.value > 1f) animFrameH.value else usableH).coerceIn(1f, usableH)
                            translationX = ((stageW - fw) * 0.5f).coerceAtLeast(0f) + 10.dp.toPx()
                            translationY = ((usableH - fh) * 0.5f).coerceAtLeast(0f) + 10.dp.toPx()
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x8808080A))
                        .padding(horizontal = 7.dp, vertical = 2.5.dp)
                ) {
                    Text("Original", color = Color.White.copy(alpha = 0.88f), fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .graphicsLayer {
                            val usableH = (stageH - animBottomInsetPx.value).coerceAtLeast(120f)
                            val fw = (if (animFrameW.value > 1f) animFrameW.value else stageW).coerceIn(1f, stageW)
                            val fh = (if (animFrameH.value > 1f) animFrameH.value else usableH).coerceIn(1f, usableH)
                            translationX = -((stageW - fw) * 0.5f).coerceAtLeast(0f) - 10.dp.toPx()
                            translationY = ((usableH - fh) * 0.5f).coerceAtLeast(0f) + 10.dp.toPx()
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x99161410))
                        .border(0.5.dp, Color(0xFFE8B84B).copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.5.dp)
                ) {
                    Text("Film", color = Color(0xFFE8B84B), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (isDraggingEv) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            val fh = (if (animFrameH.value > 1f) animFrameH.value else stageH).coerceIn(1f, stageH)
                            translationY = ((stageH - fh) * 0.5f).coerceAtLeast(0f)
                        }
                        .padding(top = 12.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Exposure %+.1f EV".format(evStops),
                        color = Color(0xFFF6C21A),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else if (isBakingLut) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .graphicsLayer {
                            val fw = (if (animFrameW.value > 1f) animFrameW.value else stageW).coerceIn(1f, stageW)
                            val fh = (if (animFrameH.value > 1f) animFrameH.value else stageH).coerceIn(1f, stageH)
                            translationX = ((stageW - fw) * 0.5f).coerceAtLeast(0f)
                            translationY = ((stageH - fh) * 0.5f).coerceAtLeast(0f)
                        }
                        .padding(12.dp)
                        .background(Color(0x99000000), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Switching film and developing...",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            // Optional Real-Time RGB + Luminance Live Histogram tucked neatly inside bottom-left of active gate
            AnimatedVisibility(
                visible = histogramEnabled && histogramData != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .graphicsLayer {
                        val usableH = (stageH - animBottomInsetPx.value).coerceAtLeast(120f)
                        val fw = (if (animFrameW.value > 1f) animFrameW.value else stageW).coerceIn(1f, stageW)
                        val fh = (if (animFrameH.value > 1f) animFrameH.value else usableH).coerceIn(1f, usableH)
                        val gateBottom = (usableH + fh) * 0.5f
                        translationX = ((stageW - fw) * 0.5f).coerceAtLeast(0f) + 10.dp.toPx()
                        translationY = -(stageH - gateBottom).coerceAtLeast(0f) - 10.dp.toPx()
                    }
            ) {
                histogramData?.let { hist ->
                    LiveHistogramOverlay(data = hist)
                }
            }

            // Self-Timer Countdown Overlay (3s / 5s / 10s) centered inside unobstructed gate with 1-tap cancel!
            AnimatedVisibility(
                visible = timerCountdownRemaining > 0,
                enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.82f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        translationY = -(animBottomInsetPx.value * 0.5f)
                    }
            ) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(92.dp)
                            .height(92.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Color(0x9908080A))
                            .border(1.5.dp, Color(0xFFE8B84B).copy(alpha = 0.85f), androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = timerCountdownRemaining.toString(),
                            color = Color(0xFFF7F4EC),
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xBB141418))
                            .border(0.7.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                            .clickable(onClick = onCancelTimerCountdown)
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text("Cancel Countdown", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveHistogramOverlay(data: LiveHistogramData) {
    Box(
        modifier = Modifier
            .width(96.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x990A0A0D))
            .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 5.dp, vertical = 4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val n = data.luma.size
            if (n < 2) return@Canvas

            // Quarter guide lines (Leica / Sony Alpha style)
            val guideColor = Color.White.copy(alpha = 0.10f)
            for (g in 1..3) {
                val gx = w * (g / 4f)
                drawLine(guideColor, Offset(gx, 0f), Offset(gx, h), 0.6.dp.toPx())
            }

            fun drawChannel(values: FloatArray, fill: Color, stroke: Color) {
                val fillPath = Path()
                val linePath = Path()
                val stepX = w / (n - 1).toFloat()
                fillPath.moveTo(0f, h)
                for (i in 0 until n) {
                    val x = i * stepX
                    val y = (h - values[i].coerceIn(0f, 1f) * (h * 0.92f)).coerceIn(0f, h)
                    fillPath.lineTo(x, y)
                    if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                }
                fillPath.lineTo(w, h)
                fillPath.close()
                drawPath(fillPath, color = fill)
                drawPath(linePath, color = stroke, style = Stroke(width = 0.9.dp.toPx()))
            }

            drawChannel(data.red, Color(0x38EF5350), Color(0x88EF5350))
            drawChannel(data.green, Color(0x3866BB6A), Color(0x8866BB6A))
            drawChannel(data.blue, Color(0x3842A5F5), Color(0x8842A5F5))
            drawChannel(data.luma, Color(0x36FFFFFF), Color(0xCCFFFFFF))

            // Subtle shadow / highlight clip warning dots
            if (data.shadowClip) {
                drawCircle(Color(0xFF42A5F5), radius = 2.dp.toPx(), center = Offset(3.dp.toPx(), 3.dp.toPx()))
            }
            if (data.highlightClip) {
                drawCircle(Color(0xFFEF5350), radius = 2.dp.toPx(), center = Offset(w - 3.dp.toPx(), 3.dp.toPx()))
            }
        }
    }
}

/**
 * EGLConfigChooser that prefers EGL_RECORDABLE_ANDROID (0x3142) + RGBA8888 + ES3 so MediaCodec
 * hardware video surfaces can share the live viewfinder's EGL context with zero stutter,
 * falling back cleanly to standard RGBA8888 on any exotic GPU.
 */
private class RecordableEglConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(
        egl: javax.microedition.khronos.egl.EGL10,
        display: javax.microedition.khronos.egl.EGLDisplay
    ): javax.microedition.khronos.egl.EGLConfig {
        val eglOpenglEs3Bit = 0x0040
        val eglRecordableAndroid = 0x3142
        val preferred = intArrayOf(
            javax.microedition.khronos.egl.EGL10.EGL_RED_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_GREEN_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_BLUE_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_ALPHA_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_RENDERABLE_TYPE, eglOpenglEs3Bit,
            eglRecordableAndroid, 1,
            javax.microedition.khronos.egl.EGL10.EGL_NONE
        )
        val fallback = intArrayOf(
            javax.microedition.khronos.egl.EGL10.EGL_RED_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_GREEN_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_BLUE_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_ALPHA_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_RENDERABLE_TYPE, eglOpenglEs3Bit,
            javax.microedition.khronos.egl.EGL10.EGL_NONE
        )
        val safeFallback = intArrayOf(
            javax.microedition.khronos.egl.EGL10.EGL_RED_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_GREEN_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_BLUE_SIZE, 8,
            javax.microedition.khronos.egl.EGL10.EGL_NONE
        )
        val configs = arrayOfNulls<javax.microedition.khronos.egl.EGLConfig>(1)
        val num = IntArray(1)
        if (egl.eglChooseConfig(display, preferred, configs, 1, num) && num[0] > 0 && configs[0] != null) {
            return configs[0]!!
        }
        if (egl.eglChooseConfig(display, fallback, configs, 1, num) && num[0] > 0 && configs[0] != null) {
            return configs[0]!!
        }
        egl.eglChooseConfig(display, safeFallback, configs, 1, num)
        return configs[0]!!
    }
}
