// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class OnboardingTarget {
    FILM_CATALOG,
    VIEWFINDER,
    QUICK_BAR,
    MODE_DIAL,
    TOP_UTILITY,
    GALLERY_ROLL
}

@Stable
class OnboardingTargetsState {
    private val map = mutableStateMapOf<OnboardingTarget, Rect>()

    fun update(target: OnboardingTarget, rect: Rect) {
        if (rect.width > 2f && rect.height > 2f) {
            val prev = map[target]
            if (prev == null ||
                kotlin.math.abs(prev.left - rect.left) > 1f ||
                kotlin.math.abs(prev.top - rect.top) > 1f ||
                kotlin.math.abs(prev.right - rect.right) > 1f ||
                kotlin.math.abs(prev.bottom - rect.bottom) > 1f
            ) {
                map[target] = rect
            }
        }
    }

    fun rectOf(target: OnboardingTarget): Rect? = map[target]
}

@Composable
fun rememberOnboardingTargetsState(): OnboardingTargetsState = remember { OnboardingTargetsState() }

/**
 * Registers the exact real-time root-space bounding rectangle of any camera control
 * so the Spotlight Onboarding Overlay locks onto every button with 0px drift and zero clipping.
 */
fun Modifier.onboardingTarget(
    state: OnboardingTargetsState?,
    target: OnboardingTarget
): Modifier {
    if (state == null) return this
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            state.update(target, coords.boundsInRoot())
        }
    }
}

private data class CoachStepSpec(
    val target: OnboardingTarget,
    val code: String,
    val title: String,
    val body: String,
    val chips: List<String>,
    val padHorizontalDp: Float,
    val padVerticalDp: Float,
    val cornerRadiusDp: Float,
    val isViewfinderHero: Boolean = false
)

private val COACH_STEPS = listOf(
    CoachStepSpec(
        target = OnboardingTarget.FILM_CATALOG,
        code = "01 · FILM ARCHIVE",
        title = "104 dual-spectral films and direct styles",
        body = "Tap the film canister at the bottom right to switch style across Digital Direct, Darkroom Film and Silver-Halide Film; star to favorite and your usual films float to the top.",
        chips = listOf("CineStill 800T", "Fuji NC / C200", "Pinned with a star"),
        padHorizontalDp = 10f,
        padVerticalDp = 8f,
        cornerRadiusDp = 18f
    ),
    CoachStepSpec(
        target = OnboardingTarget.VIEWFINDER,
        code = "02 · OPTICAL VIEWFINDER",
        title = "Tap to focus · swipe to control light · pinch to zoom",
        body = "Tap anywhere in the frame to focus precisely, swipe up or down with one finger to adjust exposure smoothly; turn on the Electronic Level and Live Histogram to compose more steadily.",
        chips = listOf("Tap to focus", "Swipe for EV", "Pinch with two fingers"),
        padHorizontalDp = 2f,
        padVerticalDp = 2f,
        cornerRadiusDp = 24f,
        isViewfinderHero = true
    ),
    CoachStepSpec(
        target = OnboardingTarget.QUICK_BAR,
        code = "03 · QUICK OPTICS",
        title = "0ms white balance · focal frameline · Highlight Protect A",
        body = "The white balance scale adjusts warmth and green/magenta tint instantly; open the focal bar to enable the rangefinder frameline (24–85mm); “A” Highlight Protect balances sky and shadows automatically.",
        chips = listOf("2500K–8500K", "Rangefinder Frameline", "Anti-clip A"),
        padHorizontalDp = 10f,
        padVerticalDp = 8f,
        cornerRadiusDp = 22f
    ),
    CoachStepSpec(
        target = OnboardingTarget.MODE_DIAL,
        code = "04 · SHUTTER MODES",
        title = "Swipe to switch Video · Photo · Live",
        body = "Swipe or tap the dial to switch instantly: Live mode has a 1s–6s spring scale for any duration, and Live Photos play directly in mainstream brands' galleries.",
        chips = listOf("1s–6s Live", "4K Filtered Video", "Volume-Key Shutter"),
        padHorizontalDp = 12f,
        padVerticalDp = 6f,
        cornerRadiusDp = 18f
    ),
    CoachStepSpec(
        target = OnboardingTarget.TOP_UTILITY,
        code = "05 · BODY & DARKROOM",
        title = "Double exposure · Minimal/Retro body · professional settings",
        body = "The double circle at the top left turns on double exposure; the top right switches to the 3D retro body with no black screen; “···” sets the self-timer, level, 13 film borders and the white-border plate.",
        chips = listOf("Double Exposure", "3D Retro Body", "Timer / Level"),
        padHorizontalDp = 6f,
        padVerticalDp = 4f,
        cornerRadiusDp = 18f
    ),
    CoachStepSpec(
        target = OnboardingTarget.GALLERY_ROLL,
        code = "06 · DARKROOM ROLL",
        title = "Darkroom gallery: import · change film · edit · contact sheet",
        body = "The film roll at the bottom left opens the gallery: import old photos for one-tap developing, re-develop with another film losslessly, edit at 120fps on the GPU, and multi-select to build 35mm darkroom contact sheets.",
        chips = listOf("Import & Develop", "120fps Editing", "35mm Sheet"),
        padHorizontalDp = 10f,
        padVerticalDp = 10f,
        cornerRadiusDp = 16f
    )
)

/**
 * Museum-Grade Precision Optical Spotlight Onboarding Walkthrough (v2.8.0):
 * - Measures EVERY real button's live root-space Rect via `onGloballyPositioned` (0px drift across any screen/notch/nav bar).
 * - Spring-morphs an EvenOdd optical spotlight cutout seamlessly from control to control across a velvet darkroom veil.
 * - Dynamically measures tooltip card height & clamps safely inside [statusBar/cutout .. navBar] with zero clipping or overlap.
 * - Includes Leica rangefinder breathing corner brackets, optical leader line, and live in-viewfinder gesture demo animation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingCoachOverlay(
    targets: OnboardingTargetsState,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var stepIndex by remember { mutableIntStateOf(0) }
    val step = COACH_STEPS[stepIndex.coerceIn(0, COACH_STEPS.lastIndex)]

    val inf = rememberInfiniteTransition(label = "coachPulse")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bracketBreath"
    )
    val gesturePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gestureAnim"
    )

    val animLeft = remember { Animatable(0f) }
    val animTop = remember { Animatable(0f) }
    val animRight = remember { Animatable(0f) }
    val animBottom = remember { Animatable(0f) }
    val animRadius = remember { Animatable(48f) }
    var initializedSpotlight by remember { mutableIntStateOf(0) }
    var cardHeightPx by remember { mutableFloatStateOf(with(density) { 210.dp.toPx() }) }

    val statusTopPx = WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(density).toFloat()
    val navBotPx = WindowInsets.navigationBars.getBottom(density).toFloat()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(stepIndex) {
                detectTapGestures { tapOffset ->
                    // Tapping inside the highlighted target advances naturally!
                    val inSpot = tapOffset.x in animLeft.value..animRight.value &&
                        tapOffset.y in animTop.value..animBottom.value
                    if (inSpot) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (stepIndex < COACH_STEPS.lastIndex) stepIndex++ else onFinish()
                    }
                }
            }
    ) {
        val rootW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val rootH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val edgeMarginPx = with(density) { 6.dp.toPx() }
        val topHeaderHeightPx = with(density) { 52.dp.toPx() }

        val rawRect = targets.rectOf(step.target)
        val padH = with(density) { step.padHorizontalDp.dp.toPx() }
        val padV = with(density) { step.padVerticalDp.dp.toPx() }
        val targetCorner = with(density) { step.cornerRadiusDp.dp.toPx() }

        // Compute guaranteed in-bounds spotlight rect (fallback to centered safe box only before first layout frame)
        val targetRect = if (rawRect != null && rawRect.width > 4f && rawRect.height > 4f) {
            if (step.isViewfinderHero) {
                // Pixel-exact match to the live rounded viewfinder aperture published by CameraViewfinder
                val l = rawRect.left.coerceIn(edgeMarginPx, rootW - edgeMarginPx - 40f)
                val r = rawRect.right.coerceIn(l + 40f, rootW - edgeMarginPx)
                val t = rawRect.top.coerceIn(statusTopPx + 4f, rootH - navBotPx - 60f)
                val b = rawRect.bottom.coerceIn(t + 60f, rootH - navBotPx - 8f)
                Rect(l, t, r, b)
            } else {
                val l = (rawRect.left - padH).coerceIn(edgeMarginPx, rootW - edgeMarginPx - 36f)
                val t = (rawRect.top - padV).coerceIn(edgeMarginPx, rootH - edgeMarginPx - 36f)
                val r = (rawRect.right + padH).coerceIn(l + 36f, rootW - edgeMarginPx)
                val b = (rawRect.bottom + padV).coerceIn(t + 36f, rootH - edgeMarginPx)
                Rect(l, t, r, b)
            }
        } else {
            Rect(rootW * 0.25f, rootH * 0.38f, rootW * 0.75f, rootH * 0.52f)
        }

        LaunchedEffect(
            stepIndex,
            targetRect.left,
            targetRect.top,
            targetRect.right,
            targetRect.bottom,
            targetCorner
        ) {
            if (initializedSpotlight == 0) {
                animLeft.snapTo(targetRect.left)
                animTop.snapTo(targetRect.top)
                animRight.snapTo(targetRect.right)
                animBottom.snapTo(targetRect.bottom)
                animRadius.snapTo(targetCorner)
                initializedSpotlight = 1
            } else {
                val spec = spring<Float>(dampingRatio = 0.84f, stiffness = 250f)
                launch { animLeft.animateTo(targetRect.left, spec) }
                launch { animTop.animateTo(targetRect.top, spec) }
                launch { animRight.animateTo(targetRect.right, spec) }
                launch { animBottom.animateTo(targetRect.bottom, spec) }
                launch { animRadius.animateTo(targetCorner, spec) }
            }
        }

        // Collision-free vertical placement of the floating darkroom guide card
        val gapPx = with(density) { 20.dp.toPx() }
        val minCardTop = statusTopPx + topHeaderHeightPx + with(density) { 10.dp.toPx() }
        val maxCardTop = (rootH - navBotPx - cardHeightPx - with(density) { 14.dp.toPx() }).coerceAtLeast(minCardTop)

        val spaceAbove = targetRect.top - minCardTop - gapPx
        val spaceBelow = (rootH - navBotPx - with(density) { 14.dp.toPx() }) - (targetRect.bottom + gapPx)

        val vfHasInternalHeadroom = step.isViewfinderHero &&
            targetRect.height >= (cardHeightPx + with(density) { 155.dp.toPx() })

        val placeBelow = when {
            vfHasInternalHeadroom -> false
            step.isViewfinderHero -> spaceBelow >= spaceAbove
            targetRect.center.y < rootH * 0.44f && spaceBelow >= cardHeightPx * 0.85f -> true
            spaceAbove >= cardHeightPx -> false
            spaceBelow >= spaceAbove -> true
            else -> false
        }

        val desiredCardTop = when {
            vfHasInternalHeadroom -> {
                // Tall viewfinder: rest cleanly in lower band while keeping upper gesture space 100% open
                (targetRect.bottom - cardHeightPx - with(density) { 12.dp.toPx() }).coerceIn(minCardTop, maxCardTop)
            }
            placeBelow -> (targetRect.bottom + gapPx).coerceIn(minCardTop, maxCardTop)
            else -> (targetRect.top - gapPx - cardHeightPx).coerceIn(minCardTop, maxCardTop)
        }

        val animCardY = remember { Animatable(desiredCardTop) }
        LaunchedEffect(desiredCardTop) {
            if (initializedSpotlight <= 1) {
                animCardY.snapTo(desiredCardTop)
            } else {
                animCardY.animateTo(
                    targetValue = desiredCardTop,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 260f)
                )
            }
        }

        val veilPath = remember { Path() }

        // 1) Precision Optical Veil + EvenOdd Cutout + Breathing Rangefinder Brackets + Leader Line + Live Gesture Demo
        Canvas(modifier = Modifier.fillMaxSize()) {
            val l = animLeft.value
            val t = animTop.value
            val r = animRight.value
            val b = animBottom.value
            val w = (r - l).coerceAtLeast(1f)
            val h = (b - t).coerceAtLeast(1f)
            val rad = animRadius.value.coerceAtMost(minOf(w, h) * 0.48f)

            // Smooth darkroom matte veil punching out the live button cleanly
            veilPath.reset()
            veilPath.fillType = PathFillType.EvenOdd
            veilPath.addRect(Rect(0f, 0f, size.width, size.height))
            veilPath.addRoundRect(RoundRect(l, t, r, b, CornerRadius(rad, rad)))
            drawPath(veilPath, color = Color(0xC9060609))

            // Subtle warm optical glow ring + razor-crisp hairline around spotlight
            val glowExpand = (2.dp.toPx() + pulse * 3.5.dp.toPx())
            drawRoundRect(
                color = Color(0xFFE8B84B).copy(alpha = 0.16f + pulse * 0.12f),
                topLeft = Offset(l - glowExpand, t - glowExpand),
                size = Size(w + glowExpand * 2f, h + glowExpand * 2f),
                cornerRadius = CornerRadius(rad + glowExpand, rad + glowExpand),
                style = Stroke(width = 2.5.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFFF5EFE2).copy(alpha = 0.85f),
                topLeft = Offset(l, t),
                size = Size(w, h),
                cornerRadius = CornerRadius(rad, rad),
                style = Stroke(width = 1.15.dp.toPx())
            )

            // Precision Leica Rangefinder Corner L-Brackets outside spotlight
            val bOff = 4.dp.toPx() + pulse * 2.dp.toPx()
            val arm = 11.dp.toPx().coerceAtMost(minOf(w, h) * 0.34f)
            val bStroke = 1.7.dp.toPx()
            val bColor = Color(0xFFE8B84B).copy(alpha = 0.88f + pulse * 0.12f)
            val bl = (l - bOff).coerceAtLeast(2f)
            val bt = (t - bOff).coerceAtLeast(2f)
            val br = (r + bOff).coerceAtMost(size.width - 2f)
            val bb = (b + bOff).coerceAtMost(size.height - 2f)

            // Top-Left
            drawLine(bColor, Offset(bl, bt), Offset(bl + arm, bt), bStroke, cap = StrokeCap.Round)
            drawLine(bColor, Offset(bl, bt), Offset(bl, bt + arm), bStroke, cap = StrokeCap.Round)
            // Top-Right
            drawLine(bColor, Offset(br, bt), Offset(br - arm, bt), bStroke, cap = StrokeCap.Round)
            drawLine(bColor, Offset(br, bt), Offset(br, bt + arm), bStroke, cap = StrokeCap.Round)
            // Bottom-Left
            drawLine(bColor, Offset(bl, bb), Offset(bl + arm, bb), bStroke, cap = StrokeCap.Round)
            drawLine(bColor, Offset(bl, bb), Offset(bl, bb - arm), bStroke, cap = StrokeCap.Round)
            // Bottom-Right
            drawLine(bColor, Offset(br, bb), Offset(br - arm, bb), bStroke, cap = StrokeCap.Round)
            drawLine(bColor, Offset(br, bb), Offset(br, bb - arm), bStroke, cap = StrokeCap.Round)

            // Precision optical leader line linking card to spotlighted button (skip for hero viewfinder)
            if (!step.isViewfinderHero) {
                val cardTopNow = animCardY.value
                val cardBotNow = cardTopNow + cardHeightPx
                val anchorX = ((l + r) * 0.5f).coerceIn(size.width * 0.14f, size.width * 0.86f)
                val spotIsAboveCard = b < cardTopNow
                val spotIsBelowCard = t > cardBotNow
                if (spotIsAboveCard || spotIsBelowCard) {
                    val startY = if (spotIsAboveCard) bb + 3.dp.toPx() else bt - 3.dp.toPx()
                    val endY = if (spotIsAboveCard) cardTopNow - 2.dp.toPx() else cardBotNow + 2.dp.toPx()
                    if (kotlin.math.abs(endY - startY) > 6.dp.toPx()) {
                        drawLine(
                            color = Color(0xFFE8B84B).copy(alpha = 0.72f),
                            start = Offset(anchorX, startY),
                            end = Offset(anchorX, endY),
                            strokeWidth = 1.15.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                        )
                        drawCircle(
                            color = Color(0xFFE8B84B),
                            radius = 3.2.dp.toPx(),
                            center = Offset(anchorX, startY)
                        )
                    }
                }
            }

            // Live In-Viewfinder Optical Gesture Animation (Step 2: Focus Reticle + Vertical Sun EV Slide)
            // Always centered inside the unobstructed clear region (ZERO overlap with card even on XPan / 6x6 / Retro!)
            if (step.target == OnboardingTarget.VIEWFINDER && h > 90.dp.toPx()) {
                val clearBottom = if (vfHasInternalHeadroom) (animCardY.value - 12.dp.toPx()).coerceIn(t + 72.dp.toPx(), b) else b
                val clearH = (clearBottom - t).coerceAtLeast(60.dp.toPx())
                val cx = l + w * 0.45f
                val cy = t + clearH * 0.50f
                val retR = 24.dp.toPx().coerceAtMost(minOf(w, clearH) * 0.24f)
                val retArm = (retR * 0.36f).coerceAtLeast(5.dp.toPx())
                val retC = Color(0xFFF6C21A).copy(alpha = 0.92f)
                val sw = 1.6.dp.toPx()
                // Reticle brackets
                drawLine(retC, Offset(cx - retR, cy - retR), Offset(cx - retR + retArm, cy - retR), sw)
                drawLine(retC, Offset(cx - retR, cy - retR), Offset(cx - retR, cy - retR + retArm), sw)
                drawLine(retC, Offset(cx + retR, cy - retR), Offset(cx + retR - retArm, cy - retR), sw)
                drawLine(retC, Offset(cx + retR, cy - retR), Offset(cx + retR, cy - retR + retArm), sw)
                drawLine(retC, Offset(cx - retR, cy + retR), Offset(cx - retR + retArm, cy + retR), sw)
                drawLine(retC, Offset(cx - retR, cy + retR), Offset(cx - retR, cy + retR - retArm), sw)
                drawLine(retC, Offset(cx + retR, cy + retR), Offset(cx + retR - retArm, cy + retR), sw)
                drawLine(retC, Offset(cx + retR, cy + retR), Offset(cx + retR, cy + retR - retArm), sw)

                // Animated sun rail beside reticle showing vertical EV glide!
                val railX = (cx + retR + 18.dp.toPx()).coerceAtMost(r - 24.dp.toPx())
                val railHalf = 32.dp.toPx().coerceAtMost(clearH * 0.34f)
                val railTop = cy - railHalf
                val railBot = cy + railHalf
                val sunY = railBot - gesturePhase * (railBot - railTop)
                drawLine(retC.copy(alpha = 0.45f), Offset(railX, railTop), Offset(railX, (sunY - 9.dp.toPx()).coerceAtLeast(railTop)), 1.2.dp.toPx())
                drawLine(retC.copy(alpha = 0.45f), Offset(railX, (sunY + 9.dp.toPx()).coerceAtMost(railBot)), Offset(railX, railBot), 1.2.dp.toPx())
                drawCircle(retC, radius = 4.2.dp.toPx(), center = Offset(railX, sunY), style = Stroke(width = 1.4.dp.toPx()))
                for (i in 0 until 8) {
                    val ang = i * PI / 4.0
                    drawLine(
                        retC,
                        Offset(railX + cos(ang).toFloat() * 6.dp.toPx(), sunY + sin(ang).toFloat() * 6.dp.toPx()),
                        Offset(railX + cos(ang).toFloat() * 8.4.dp.toPx(), sunY + sin(ang).toFloat() * 8.4.dp.toPx()),
                        1.1.dp.toPx()
                    )
                }
                // Soft luminous finger-touch indicator gliding beside rail
                val fingerX = (railX + 18.dp.toPx()).coerceAtMost(r - 12.dp.toPx())
                drawCircle(Color.White.copy(alpha = 0.16f), radius = 11.dp.toPx(), center = Offset(fingerX, sunY))
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 4.2.dp.toPx(), center = Offset(fingerX, sunY))
            }

            // Animated horizontal swipe hint beside Mode Dial (Step 4)
            if (step.target == OnboardingTarget.MODE_DIAL) {
                val swipeSpan = 26.dp.toPx()
                val fx = (l + r) * 0.5f + (gesturePhase - 0.5f) * 2f * swipeSpan
                val belowY = b + 11.dp.toPx()
                val fy = if (belowY < size.height - navBotPx - 8.dp.toPx()) belowY else (t - 11.dp.toPx()).coerceAtLeast(16.dp.toPx())
                drawLine(
                    Color(0xFFE8B84B).copy(alpha = 0.40f),
                    Offset((l + r) * 0.5f - swipeSpan, fy),
                    Offset((l + r) * 0.5f + swipeSpan, fy),
                    1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(Color(0xFFE8B84B), radius = 4.dp.toPx(), center = Offset(fx, fy))
            }
        }

        // 2) Top Minimalist Floating Bar (TRED Guide badge + Step counter + Skip)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xCC121216))
                    .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE8B84B))
                )
                Text(
                    text = "TRED Tour  %02d / %02d".format(stepIndex + 1, COACH_STEPS.size),
                    color = Color(0xFFF3EFE6),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xCC18181D))
                    .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFinish()
                    }
                    .padding(horizontal = 13.dp, vertical = 5.5.dp)
            ) {
                Text(
                    text = "Skip",
                    color = Color(0xFFD6D6DE),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 3) Floating Museum-Darkroom Tooltip Card (strictly measured & collision-free!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .graphicsLayer {
                    translationY = animCardY.value
                }
                .onSizeChanged { sz ->
                    if (sz.height > 40) cardHeightPx = sz.height.toFloat()
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xF517171D), Color(0xF5101014))
                        )
                    )
                    .border(
                        width = 0.85.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFE8B84B).copy(alpha = 0.58f),
                                Color.White.copy(alpha = 0.14f),
                                Color(0xFFE8B84B).copy(alpha = 0.28f)
                            )
                        ),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 17.dp, vertical = 15.dp)
            ) {
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        (fadeIn(tween(210)) + slideInVertically(tween(230)) { it / 8 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(150)) { -it / 10 })
                    },
                    label = "coachCardBody"
                ) { cur ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = cur.code,
                            color = Color(0xFFE8B84B),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.1.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = cur.title,
                            color = Color(0xFFF7F5F0),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 21.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = cur.body,
                            color = Color(0xFFB5B5BF),
                            fontSize = 12.5.sp,
                            lineHeight = 18.5.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            cur.chips.forEach { chip ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = chip,
                                        color = Color(0xFFE5DFD3),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Footer: Previous · Spring Progress Dots · Next / Start
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stepIndex > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    stepIndex--
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text("Back", color = Color(0xFFC8C8D2), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    } else {
                        Spacer(Modifier.width(56.dp))
                    }

                    // Animated expanding film-sprocket progress dots
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        COACH_STEPS.indices.forEach { idx ->
                            val isActive = idx == stepIndex
                            val dotW by animateDpAsState(
                                targetValue = if (isActive) 18.dp else 5.dp,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                                label = "coachDotW$idx"
                            )
                            Box(
                                modifier = Modifier
                                    .width(dotW)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (isActive) Color(0xFFE8B84B)
                                        else if (idx < stepIndex) Color(0xFFE8B84B).copy(alpha = 0.42f)
                                        else Color.White.copy(alpha = 0.18f)
                                    )
                            )
                        }
                    }

                    val isLast = stepIndex == COACH_STEPS.lastIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isLast) Color(0xFFE8B84B) else Color(0xFFF3F2EE))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (isLast) onFinish() else stepIndex++
                            }
                            .padding(horizontal = 16.dp, vertical = 7.5.dp)
                    ) {
                        Text(
                            text = if (isLast) "Start Shooting" else "Next",
                            color = Color.Black,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
