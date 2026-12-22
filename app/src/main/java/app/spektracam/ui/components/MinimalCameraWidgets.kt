// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.spektracam.BuildConfig
import app.spektracam.model.CameraLensOption
import app.spektracam.model.CameraUiStyle
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.DoubleExposureState
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.ShootingMode
import app.spektracam.model.ShutterSoundProfile
import app.spektracam.model.ShutterTimerOption
import app.spektracam.model.TiltShiftMode
import app.spektracam.model.VideoBitratePreset
import app.spektracam.model.VideoCodecFormat
import app.spektracam.model.VideoFrameRate
import app.spektracam.model.VideoResolution
import app.spektracam.ui.theme.CamColors
import app.spektracam.util.DownloadMirrorInfo
import app.spektracam.util.UpdateCheckState
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Custom twin-overlapping-circles emblem for Double Exposure.
 */
@Composable
fun DoubleExposureEmblem(
    tint: Color,
    modifier: Modifier = Modifier.size(18.dp)
) {
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.30f
        val cy = size.height * 0.5f
        val sw = 1.45.dp.toPx()
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.37f, cy), style = Stroke(width = sw))
        drawCircle(color = tint.copy(alpha = 0.85f), radius = r, center = Offset(size.width * 0.63f, cy), style = Stroke(width = sw))
    }
}

/**
 * Apple Camera / Leica-style Fluid Sliding Mode Dial:
 * - Centered order: [Video] · [Photo (center default)] · [Live]
 * - Smooth spring-physics glide when tapping OR swiping left/right across the dial!
 * - Neighboring modes gently recess in alpha & scale near the edges — clean & unobtrusive,
 *   while unmistakably signaling Live Photo & Video switching with tactile haptic clicks.
 */
@Composable
fun ShootingModePillBar(
    currentMode: ShootingMode,
    disabled: Boolean = false,
    onSelectMode: (ShootingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val orderedModes = remember { listOf(ShootingMode.VIDEO, ShootingMode.PHOTO, ShootingMode.LIVE_PHOTO) }
    val activeIdx = orderedModes.indexOf(currentMode).coerceIn(0, orderedModes.lastIndex)

    val slotWidthDp = 64.dp
    val slotWidthPx = with(density) { slotWidthDp.toPx() }
    // Shift strip so the active item glides smoothly into dead-center!
    val targetOffsetPx = (1 - activeIdx) * slotWidthPx
    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    val animOffsetPx by animateFloatAsState(
        targetValue = targetOffsetPx,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "modeDialSlide"
    )
    val dotColor by animateColorAsState(
        targetValue = when (currentMode) {
            ShootingMode.VIDEO -> Color(0xFFE53935)
            ShootingMode.LIVE_PHOTO -> Color(0xFFE8B84B)
            ShootingMode.PHOTO -> Color.White
        },
        animationSpec = tween(220),
        label = "modeDotCol"
    )

    Column(
        modifier = modifier
            .width(slotWidthDp * 3.1f)
            .pointerInput(currentMode, disabled) {
                if (disabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumulator = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragAccumulator += dragAmount
                    },
                    onDragEnd = {
                        val threshold = slotWidthPx * 0.32f
                        if (dragAccumulator > threshold && activeIdx > 0) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMode(orderedModes[activeIdx - 1])
                        } else if (dragAccumulator < -threshold && activeIdx < orderedModes.lastIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMode(orderedModes[activeIdx + 1])
                        }
                        dragAccumulator = 0f
                    }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.graphicsLayer {
                    translationX = animOffsetPx
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                orderedModes.forEachIndexed { idx, mode ->
                    val selected = idx == activeIdx
                    val itemAlpha by animateFloatAsState(
                        targetValue = if (selected) 1f else 0.44f,
                        animationSpec = tween(200),
                        label = "modeAlpha$idx"
                    )
                    val itemScale by animateFloatAsState(
                        targetValue = if (selected) 1.05f else 0.88f,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 480f),
                        label = "modeScale$idx"
                    )
                    val textColor by animateColorAsState(
                        targetValue = when {
                            selected && mode == ShootingMode.VIDEO -> Color(0xFFFF5252)
                            selected && mode == ShootingMode.LIVE_PHOTO -> Color(0xFFE8B84B)
                            selected -> Color.White
                            else -> Color.White.copy(alpha = 0.88f)
                        },
                        label = "modeTxt$idx"
                    )
                    Box(
                        modifier = Modifier
                            .width(slotWidthDp)
                            .height(28.dp)
                            .graphicsLayer {
                                alpha = itemAlpha
                                scaleX = itemScale
                                scaleY = itemScale
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = !disabled
                            ) {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectMode(mode)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            color = textColor,
                            fontSize = 12.sp,
                            letterSpacing = 0.8.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
        // Subtle Leica-style center indicator dot beneath active mode
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
    }
}

/**
 * Dynamic Spring-Morphing Shutter Button:
 * - Physical scale depression on press (0.91x spring)
 * - Photo: pure white / retro metallic silver
 * - Double Exposure 2/2: golden amber ring + pulse
 * - Live Photo: golden glowing sweep arc animating 0..360° during 1.8s motion capture!
 * - Video: red outer ring + inner core smoothly morphs between circle (idle) <-> rounded square (recording)!
 */
@Composable
fun DynamicShutterButton(
    shootingMode: ShootingMode,
    isCapturing: Boolean,
    isRecordingVideo: Boolean,
    isCapturingLivePhoto: Boolean,
    livePhotoProgress: Float,
    isDoubleExposureStep2: Boolean,
    isRetroStyle: Boolean = false,
    size: Dp = 74.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 550f),
        label = "shutterScale"
    )
    val innerSize by animateDpAsState(
        targetValue = when {
            shootingMode == ShootingMode.VIDEO && isRecordingVideo -> size * 0.38f
            else -> size * 0.82f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "innerSize"
    )
    val innerCorner by animateDpAsState(
        targetValue = when {
            shootingMode == ShootingMode.VIDEO && isRecordingVideo -> 8.dp
            else -> size * 0.5f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "innerCorner"
    )
    val ringColor by animateColorAsState(
        targetValue = when {
            shootingMode == ShootingMode.VIDEO -> Color(0xFFE53935)
            shootingMode == ShootingMode.LIVE_PHOTO -> CamColors.KodakAmber
            isDoubleExposureStep2 -> CamColors.KodakAmber
            isRetroStyle -> CamColors.LeicaRed
            else -> Color.White
        },
        label = "ringCol"
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isCapturing || isRecordingVideo
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        // Outer ring + Live Photo animated progress arc
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 2.6.dp.toPx()
            val inset = stroke * 0.5f
            drawCircle(
                color = ringColor.copy(alpha = if (isCapturingLivePhoto) 0.35f else 1f),
                radius = (this.size.minDimension - stroke) * 0.5f,
                style = Stroke(width = stroke)
            )
            if (isCapturingLivePhoto && livePhotoProgress > 0.01f) {
                drawArc(
                    color = CamColors.KodakAmber,
                    startAngle = -90f,
                    sweepAngle = 360f * livePhotoProgress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Morphing inner button core
        val innerModifier = Modifier
            .size(innerSize)
            .clip(RoundedCornerShape(innerCorner))

        when {
            shootingMode == ShootingMode.VIDEO -> {
                Box(modifier = innerModifier.background(Color(0xFFE53935)))
            }
            shootingMode == ShootingMode.LIVE_PHOTO -> {
                Box(
                    modifier = innerModifier.background(
                        if (isCapturingLivePhoto) CamColors.KodakAmber else Color.White
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(size * 0.24f)
                            .clip(CircleShape)
                            .border(1.6.dp, if (isCapturingLivePhoto) Color.Black else CamColors.KodakAmber, CircleShape)
                    )
                }
            }
            isDoubleExposureStep2 -> {
                Box(modifier = innerModifier.background(CamColors.KodakAmber))
            }
            isRetroStyle -> {
                Box(
                    modifier = innerModifier.background(
                        Brush.radialGradient(listOf(Color(0xFFF0EFEA), Color(0xFFC2C0B8)))
                    )
                )
            }
            else -> {
                Box(modifier = innerModifier.background(if (isCapturing) Color(0xFFD0D0D0) else Color.White))
            }
        }
    }
}

/**
 * Pulsing red REC 00:00 timer badge shown while recording film video.
 */
@Composable
fun VideoRecBadge(
    elapsedMs: Long,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "recPulse")
    val dotAlpha by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "recDot"
    )
    val sec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val mm = sec / 60L
    val ss = sec % 60L
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xCC121216))
            .border(1.dp, Color(0xFFE53935).copy(alpha = 0.8f), RoundedCornerShape(999.dp))
            .padding(horizontal = 11.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(0xFFE53935).copy(alpha = dotAlpha))
        )
        Text(
            text = "REC %02d:%02d".format(mm, ss),
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

/**
 * Pulsing golden LIVE badge with real-time ticking countdown shown during 1s–6s Motion Photo capture.
 */
@Composable
fun LiveCaptureBadge(
    progress: Float = 0f,
    durationSec: Int = 2,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "liveCapPulse")
    val dotScale by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "liveDotScale"
    )
    val elapsedSec = (progress.coerceIn(0f, 1f) * durationSec.coerceIn(1, 6)).coerceIn(0f, durationSec.toFloat())
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(CamColors.KodakAmber)
            .padding(horizontal = 11.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer { scaleX = dotScale; scaleY = dotScale }
                .clip(CircleShape)
                .border(1.5.dp, Color.Black, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(modifier = Modifier.size(3.dp).clip(CircleShape).background(Color.Black))
        }
        Text(
            text = "LIVE %.1f / %ds".format(elapsedSec, durationSec),
            color = Color.Black,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

/**
 * Interactive top-bar LIVE duration trigger pill (e.g. "● LIVE · 3s").
 * Tapping toggles the silky 1s–6s sliding duration scrubber bar!
 */
@Composable
fun LiveDurationTopPill(
    durationSec: Int,
    expanded: Boolean,
    disabled: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(
        targetValue = if (expanded) Color(0xFFE8B84B) else Color(0xFF1A1812),
        animationSpec = tween(180),
        label = "livePillBg"
    )
    val fg by animateColorAsState(
        targetValue = if (expanded) Color.Black else Color(0xFFE8B84B),
        animationSpec = tween(180),
        label = "livePillFg"
    )
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(
                width = if (expanded) 1.dp else 0.75.dp,
                color = Color(0xFFE8B84B).copy(alpha = if (expanded) 1f else 0.65f),
                shape = RoundedCornerShape(999.dp)
            )
            .clickable(enabled = !disabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Concentric Live Photo ring emblem
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .border(1.2.dp, fg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(modifier = Modifier.size(3.5.dp).clip(CircleShape).background(fg))
        }
        Text(
            text = "LIVE · ${durationSec}s",
            color = fg,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = "Choose Live Photo Duration",
            tint = fg.copy(alpha = 0.85f),
            modifier = Modifier.size(14.dp)
        )
    }
}

/**
 * Tactile 1s–6s Interactive Live Photo Duration Scrubber Dial:
 * - Supports BOTH instant tap on any second (1s..6s) AND fluid continuous horizontal finger scrubbing!
 * - Spring-driven golden indicator capsule glides smoothly across precision ruler ticks with mechanical haptics!
 */
@Composable
fun LiveDurationDialBar(
    selectedSec: Int,
    disabled: Boolean = false,
    onSelectSec: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val stops = remember { listOf(1, 2, 3, 4, 5, 6) }
    val currentSec = selectedSec.coerceIn(1, 6)
    val latestSecRef by rememberUpdatedState(currentSec)
    val onSelectRef by rememberUpdatedState(onSelectSec)

    val animIdx by animateFloatAsState(
        targetValue = (currentSec - 1).toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "liveSecThumb"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF141417))
                .border(0.7.dp, Color(0xFFE8B84B).copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                .pointerInput(disabled) {
                    if (disabled) return@pointerInput
                    detectTapGestures { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val idx = ((offset.x / w) * stops.size).toInt().coerceIn(0, stops.lastIndex)
                        val picked = stops[idx]
                        if (picked != latestSecRef) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectRef(picked)
                        }
                    }
                }
                .pointerInput(disabled) {
                    if (disabled) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val idx = ((change.position.x / w) * stops.size).toInt().coerceIn(0, stops.lastIndex)
                        val picked = stops[idx]
                        if (picked != latestSecRef) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectRef(picked)
                        }
                    }
                }
        ) {
            val totalW = maxWidth
            val slotW = totalW / stops.size.toFloat()
            val inset = 3.dp

            // Subtle precision shutter-dial ruler ticks etched along the lower rail
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tickCount = stops.size * 4
                val step = size.width / tickCount.toFloat()
                for (i in 1 until tickCount) {
                    val isMajor = i % 4 == 0
                    val x = i * step
                    val h = if (isMajor) 5.dp.toPx() else 2.5.dp.toPx()
                    drawLine(
                        color = Color.White.copy(alpha = if (isMajor) 0.14f else 0.06f),
                        start = Offset(x, size.height - 2.dp.toPx() - h),
                        end = Offset(x, size.height - 2.dp.toPx()),
                        strokeWidth = 0.9.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Spring-gliding golden active thumb pill
            Box(
                modifier = Modifier
                    .padding(vertical = inset)
                    .width(slotW - inset * 2)
                    .height(44.dp - inset * 2)
                    .graphicsLayer {
                        val slotPx = slotW.toPx()
                        val insetPx = inset.toPx()
                        translationX = animIdx * slotPx + insetPx
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFFF3C653), Color(0xFFE0A834))
                        )
                    )
            )

            // 6 crisp second stops (1s .. 6s)
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                stops.forEach { sec ->
                    val isSel = sec == currentSec
                    val txtColor by animateColorAsState(
                        targetValue = if (isSel) Color.Black else Color.White.copy(alpha = 0.72f),
                        animationSpec = tween(150),
                        label = "liveStopCol$sec"
                    )
                    val txtScale by animateFloatAsState(
                        targetValue = if (isSel) 1.08f else 0.95f,
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f),
                        label = "liveStopScale$sec"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${sec}s",
                            color = txtColor,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.graphicsLayer {
                                scaleX = txtScale
                                scaleY = txtScale
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive 0ms-latency Planckian Kelvin Color Temperature & Tint Dial (2500K..8500K)!
 * Features glowing Blue-White-Gold spectrum bar, quick Kelvin presets, tint toggle, and haptic detent at 5500K.
 */
@Composable
fun KelvinColorTempBar(
    warmth: Float,
    tint: Float,
    onSetWarmth: (Float) -> Unit,
    onSetTint: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var editingTint by remember { mutableStateOf(false) }
    var lastDetentZero by remember { mutableStateOf(abs(warmth) < 0.04f) }
    val kelvin = (5500f + warmth.coerceIn(-1f, 1f) * 3000f).roundToInt()
    val kelvinDesc = when {
        kelvin <= 3600 -> "Very Cool"
        kelvin <= 4700 -> "Cool White"
        kelvin <= 5900 -> "Standard"
        kelvin <= 7100 -> "Warm Sun"
        else -> "Sunset"
    }
    val kelvinBadgeColor by animateColorAsState(
        targetValue = when {
            warmth < -0.25f -> Color(0xFF7DD3FC)
            warmth > 0.25f -> Color(0xFFFBBF24)
            else -> Color.White
        },
        label = "kelvinColor"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Quick Kelvin preset pills + Tint toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val presets = listOf(
                Triple("Cool White 4200K", -0.43f, Color(0xFF7DD3FC)),
                Triple("Standard 5500K", 0.0f, Color.White),
                Triple("Warm Sun 6500K", 0.33f, Color(0xFFFDE68A)),
                Triple("Sunset 7800K", 0.77f, Color(0xFFFB923C))
            )
            presets.forEach { (label, wVal, accent) ->
                val sel = !editingTint && abs(warmth - wVal) < 0.08f
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (sel) accent.copy(alpha = 0.24f) else Color(0xFF1A1A20))
                        .border(0.8.dp, if (sel) accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .clickable {
                            editingTint = false
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetWarmth(wVal)
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(label, color = if (sel) accent else Color.White.copy(alpha = 0.78f), fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (editingTint) Color(0xFFEC4899) else Color(0xFF1A1A20))
                    .border(0.8.dp, if (editingTint) Color(0xFFEC4899) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        editingTint = !editingTint
                    }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (editingTint) "Tint Green/Magenta" else "Tone",
                    color = if (editingTint) Color.White else Color.White.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(Modifier.height(3.dp))

        // Spectrum Gradient Slider Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E24))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReset()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Reset White Balance", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(14.dp))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (editingTint) {
                                listOf(Color(0xFF10B981), Color(0xFF282830), Color(0xFFEC4899))
                            } else {
                                listOf(Color(0xFF2563EB), Color(0xFF60A5FA), Color(0xFF34363E), Color(0xFFF59E0B), Color(0xFFEA580C))
                            }
                        )
                    )
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Slider(
                    value = if (editingTint) tint else warmth,
                    onValueChange = { v ->
                        val nearZero = abs(v) < 0.04f
                        val snapped = if (nearZero) 0f else v
                        if (nearZero && !lastDetentZero) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastDetentZero = nearZero
                        if (editingTint) onSetTint(snapped) else onSetWarmth(snapped)
                    },
                    valueRange = -1f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent
                    )
                )
            }

            Text(
                text = if (editingTint) "T %+.0f".format(tint * 100f) else "${kelvin}K $kelvinDesc",
                color = if (editingTint) Color(0xFFF472B6) else kelvinBadgeColor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Compact translucent HUD pill at top-left of viewfinder for Double Exposure workflow:
 * - Off: discrete circular twin-circle toggle icon
 * - Step 1/2: "Double Exp 1/2" + "Pick ① from Gallery" (System Album Picker!) + "Merge Two Photos" (2-Photo Studio!) + exit
 * - Step 2/2: "Double Exp 2/2" + horizontal flip + retake 1st + exit
 */
@Composable
fun DoubleExposureHudPill(
    state: DoubleExposureState,
    onToggleMode: () -> Unit,
    onFlipFirst: () -> Unit,
    onRetakeFirst: () -> Unit,
    onPickSystemFirst: () -> Unit,
    onOpenTwoPhotoStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    if (!state.enabled) {
        Box(
            modifier = modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0xFF1A1B21))
                .border(0.8.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMode()
                },
            contentAlignment = Alignment.Center
        ) {
            DoubleExposureEmblem(tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(18.dp))
        }
    } else {
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xCC121216))
                .border(
                    width = 1.dp,
                    color = if (state.hasFirstFrame) CamColors.KodakAmber else Color.White.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(999.dp)
                )
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DoubleExposureEmblem(
                tint = if (state.hasFirstFrame) CamColors.KodakAmber else Color.White,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (state.hasFirstFrame) "Double Exp 2/2" else "Double Exp 1/2",
                color = if (state.hasFirstFrame) CamColors.KodakAmber else Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            if (!state.hasFirstFrame) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPickSystemFirst()
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Pick ① from Gallery", tint = Color.White, modifier = Modifier.size(11.dp))
                    Text("Gallery ①", color = Color.White, fontSize = 9.5.sp)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(CamColors.KodakAmber.copy(alpha = 0.24f))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenTwoPhotoStudio()
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "Merge Two Photos", tint = CamColors.KodakAmber, modifier = Modifier.size(11.dp))
                    Text("Two Photos", color = CamColors.KodakAmber, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (state.flipFirstHorizontal) CamColors.KodakAmber else Color.White.copy(alpha = 0.14f))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFlipFirst()
                        }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Flip,
                        contentDescription = "Mirror negative ①",
                        tint = if (state.flipFirstHorizontal) Color.Black else Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRetakeFirst()
                        }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Retake frame 1", tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleMode()
                    }
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = "Exit Double Exposure", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
            }
        }
    }
}

/**
 * Compact live 60fps Double Exposure Optical Mixer shown in the control slot during Step 2/2.
 */
@Composable
fun DoubleExposureMixBar(
    state: DoubleExposureState,
    onSelectMode: (DoubleExposureMode) -> Unit,
    onSetBalance: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xE6141418))
                .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DoubleExposureMode.entries.forEach { m ->
                val selected = state.mode == m
                val bg by animateColorAsState(if (selected) CamColors.KodakAmber else Color.Transparent, label = "deBg")
                val fg by animateColorAsState(if (selected) Color.Black else Color.White.copy(alpha = 0.82f), label = "deFg")
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bg)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMode(m)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = m.shortLabel,
                        color = fg,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "① ${((1f - state.balance) * 100).roundToInt()}%",
                color = CamColors.KodakAmber,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Slider(
                value = state.balance,
                onValueChange = onSetBalance,
                valueRange = 0.15f..0.85f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = CamColors.KodakAmber,
                    activeTrackColor = CamColors.KodakAmber.copy(alpha = 0.55f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                )
            )
            Text(
                text = "② ${(state.balance * 100).roundToInt()}%",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.clickable { onSetBalance(0.50f) }
            )
        }
    }
}

/**
 * Ultra-Clean Leica-Inspired Focal Length Bar + Silky Scroll-Wheel Millimeter Ruler (v2.9.0):
 * - Decluttered default capsule: ONLY crisp focal lengths (14mm..200mm) with generous breathing room
 *   and subtle Kodak-Gold optical dots beneath real physical lenses (frameline lives cleanly in Settings!).
 * - Separate right-hand dial icon button (or re-tapping/long-pressing a pill) smoothly switches into
 *   the true Leica/iOS Scroll-Wheel Ruler with centered golden needle, moving millimeter tape,
 *   magnetic snap on optical stops, and zero-stutter deferred sensor switching!
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MillimeterFocalBar(
    lenses: List<CameraLensOption>,
    activeLensId: String,
    onSelectLens: (CameraLensOption) -> Unit,
    activeFocalEqMm: Int = 24,
    onSelectContinuousMm: ((Int, Boolean) -> Unit)? = null,
    framelineEnabled: Boolean = false,
    framelineFocalMm: Int = 40,
    baseWideMm: Int = 24,
    onToggleFrameline: (() -> Unit)? = null,
    onSetFramelineFocalMm: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var rulerMode by remember { mutableStateOf(false) }

    if (framelineEnabled && onSetFramelineFocalMm != null) {
        val quickStops = remember(baseWideMm) {
            listOf(baseWideMm, 28, 35, 40, 50, 75).distinct().filter { it >= baseWideMm }
        }
        var lastTickMm by remember { mutableIntStateOf(framelineFocalMm) }
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xE6141416))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onToggleFrameline != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleFrameline()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Default.CropFree, contentDescription = "Hide Frameline", tint = Color.Black, modifier = Modifier.size(12.dp))
                        Text("Close Frameline", color = Color.Black, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                quickStops.forEach { mm ->
                    val selected = abs(framelineFocalMm - mm) <= 1
                    val bg by animateColorAsState(if (selected) Color.White else Color.Transparent, label = "flBg")
                    val fg by animateColorAsState(if (selected) Color.Black else Color.White.copy(alpha = 0.80f), label = "flFg")
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSetFramelineFocalMm(mm)
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mm}mm",
                            color = fg,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${framelineFocalMm}mm",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Slider(
                    value = framelineFocalMm.toFloat().coerceIn(baseWideMm.toFloat(), 85f),
                    onValueChange = { v ->
                        val nextMm = v.roundToInt().coerceIn(baseWideMm, 85)
                        if (nextMm != lastTickMm) {
                            if (nextMm in quickStops) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastTickMm = nextMm
                            onSetFramelineFocalMm(nextMm)
                        }
                    },
                    valueRange = baseWideMm.toFloat()..85f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White.copy(alpha = 0.65f),
                        inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                    )
                )
                val cropMag = (framelineFocalMm.toFloat() / baseWideMm.toFloat().coerceAtLeast(18f))
                Text(
                    text = "${"%.1f".format(cropMag)}×",
                    color = CamColors.SilverMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        return
    }

    if (lenses.isEmpty()) return

    val canUseRuler = onSelectContinuousMm != null && lenses.size >= 2

    if (rulerMode && canUseRuler) {
        ContinuousFocalRulerBar(
            lenses = lenses,
            currentMm = activeFocalEqMm,
            onSelectContinuousMm = onSelectContinuousMm!!,
            onExitRuler = { rulerMode = false },
            modifier = modifier
        )
        return
    }

    // Clean Airy Focal Row:
    // - Left/Center: uncluttered horizontally scrollable millimeter pills (long-press any focal pill to open Leica scroll-wheel ruler!)
    // - Right: dedicated Rangefinder Bright-Line Frameline ("[F]") toggle cleanly spaced outside the pill capsule!
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xE6141416))
                .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            lenses.forEach { lens ->
                val isSelected = lens.id == activeLensId && abs(lens.focalEqMm - activeFocalEqMm) <= 1
                FocalPill(
                    lens = lens,
                    selected = isSelected,
                    onClick = { onSelectLens(lens) },
                    onLongClick = if (canUseRuler) {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            rulerMode = true
                        }
                    } else null
                )
            }
        }

        if (onToggleFrameline != null) {
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xE6141416))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleFrameline()
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CropFree,
                    contentDescription = "Focal Frameline",
                    tint = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.size(13.5.dp)
                )
                Text(
                    text = "F",
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/**
 * True Leica / iPhone Pro Style Moving Scroll-Wheel Millimeter Focal Dial (v2.9.0):
 * - Fixed dead-center Kodak-Gold pointer needle; dragging the ruler tape LEFT rolls focal length UP
 *   (14mm -> 24mm -> 50mm -> 200mm), dragging RIGHT rolls DOWN (natural camera barrel muscle memory!).
 * - Engraved millimeter numbers travel smoothly across the tape with glowing Kodak-Gold tall ticks
 *   at every real physical optical lens and soft edge-vignette masking on left & right ends.
 * - Zero-stutter mid-drag zooming: never tears down CameraDevice/CaptureSession while moving;
 *   applies subtle magnetic snap (+/-1.6mm) on optical stops when finger lifts and commits ONCE!
 */
@Composable
private fun ContinuousFocalRulerBar(
    lenses: List<CameraLensOption>,
    currentMm: Int,
    onSelectContinuousMm: (Int, Boolean) -> Unit,
    onExitRuler: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val minMm = remember(lenses) { (lenses.minOfOrNull { it.focalEqMm } ?: 14).coerceAtLeast(12) }
    val maxMm = remember(lenses) { (lenses.maxOfOrNull { it.focalEqMm } ?: 200).coerceAtLeast(minMm + 12) }
    val opticalMms = remember(lenses) {
        lenses.filter { it.isOpticalNative }.map { it.focalEqMm }.distinct().sorted()
    }
    val labeledMms = remember(minMm, maxMm, opticalMms) {
        (listOf(14, 24, 28, 35, 50, 75, 85, 135, 200) + opticalMms)
            .distinct()
            .filter { it in minMm..maxMm }
            .sorted()
    }

    val lnMin = remember(minMm) { ln(minMm.toDouble()) }
    val lnMax = remember(maxMm) { ln(maxMm.toDouble()) }
    val pxPerLnUnit = with(density) { 210.dp.toPx() }

    var wheelFloatMm by remember { mutableFloatStateOf(currentMm.coerceIn(minMm, maxMm).toFloat()) }
    var lastEmittedMm by remember { mutableIntStateOf(currentMm.coerceIn(minMm, maxMm)) }
    var isDragging by remember { mutableStateOf(false) }
    val onSelectRef = rememberUpdatedState(onSelectContinuousMm)

    LaunchedEffect(currentMm, isDragging) {
        if (!isDragging) {
            val clamped = currentMm.coerceIn(minMm, maxMm)
            if (abs(clamped - lastEmittedMm) >= 2) {
                wheelFloatMm = clamped.toFloat()
                lastEmittedMm = clamped
            }
        }
    }

    val labelPaint = remember(density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = with(density) { 9.sp.toPx() }
        }
    }

    val shownMm = wheelFloatMm.roundToInt().coerceIn(minMm, maxMm)
    val onOpticalStop = opticalMms.any { abs(it - shownMm) <= 1 }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xEE111114))
            .border(0.7.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Left compact return-to-pills button
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF1F1F26))
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExitRuler()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Back to Tiers",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(15.dp)
            )
        }

        // Moving Leica Barrel Scroll-Wheel Track
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(minMm, maxMm, pxPerLnUnit) {
                    detectTapGestures { offset ->
                        val centerX = size.width * 0.5f
                        val curLn = ln(wheelFloatMm.toDouble().coerceAtLeast(1.0))
                        val nextLn = (curLn + ((offset.x - centerX) / pxPerLnUnit)).coerceIn(lnMin, lnMax)
                        val rawMm = exp(nextLn).toFloat()
                        val snapped = opticalMms.firstOrNull { abs(it - rawMm) <= 2.2f }
                            ?: labeledMms.firstOrNull { abs(it - rawMm) <= 1.6f }
                            ?: rawMm.roundToInt()
                        val target = snapped.coerceIn(minMm, maxMm)
                        wheelFloatMm = target.toFloat()
                        lastEmittedMm = target
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectRef.value(target, true)
                    }
                }
                .pointerInput(minMm, maxMm, pxPerLnUnit) {
                    detectHorizontalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = {
                            isDragging = false
                            val snapped = opticalMms.firstOrNull { abs(it - wheelFloatMm) <= 1.6f }
                                ?: wheelFloatMm.roundToInt()
                            val finalMm = snapped.coerceIn(minMm, maxMm)
                            wheelFloatMm = finalMm.toFloat()
                            lastEmittedMm = finalMm
                            if (opticalMms.contains(finalMm)) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelectRef.value(finalMm, true)
                        },
                        onDragCancel = {
                            isDragging = false
                            val finalMm = wheelFloatMm.roundToInt().coerceIn(minMm, maxMm)
                            lastEmittedMm = finalMm
                            onSelectRef.value(finalMm, true)
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val curLn = ln(wheelFloatMm.toDouble().coerceAtLeast(1.0))
                        val nextLn = (curLn - (dragAmount / pxPerLnUnit)).coerceIn(lnMin, lnMax)
                        val rawMm = exp(nextLn).toFloat().coerceIn(minMm.toFloat(), maxMm.toFloat())
                        wheelFloatMm = rawMm
                        val rounded = rawMm.roundToInt().coerceIn(minMm, maxMm)
                        if (rounded != lastEmittedMm) {
                            val hitOptical = opticalMms.any { it == rounded }
                            if (hitOptical || rounded % 10 == 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastEmittedMm = rounded
                            onSelectRef.value(rounded, false)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val bottomY = h - 6.dp.toPx()
                val curLn = ln(wheelFloatMm.toDouble().coerceAtLeast(1.0))

                val tickStepLn = ln(2.0) / 14.0
                val firstIdx = kotlin.math.floor(lnMin / tickStepLn).toInt()
                val lastIdx = kotlin.math.ceil(lnMax / tickStepLn).toInt()
                for (idx in firstIdx..lastIdx) {
                    val tLn = idx * tickStepLn
                    if (tLn < lnMin - 0.001 || tLn > lnMax + 0.001) continue
                    val x = cx + ((tLn - curLn) * pxPerLnUnit).toFloat()
                    if (x < -12f || x > w + 12f) continue
                    val distFrac = (abs(x - cx) / (w * 0.5f)).coerceIn(0f, 1f)
                    val fadeAlpha = (1f - distFrac * distFrac * 0.85f).coerceIn(0.10f, 1f)
                    val isMajor = idx % 7 == 0
                    val tickH = if (isMajor) 13.dp.toPx() else 7.dp.toPx()
                    drawLine(
                        color = Color.White.copy(alpha = (if (isMajor) 0.42f else 0.18f) * fadeAlpha),
                        start = Offset(x, bottomY - tickH),
                        end = Offset(x, bottomY),
                        strokeWidth = if (isMajor) 1.1.dp.toPx() else 0.85.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                for (markMm in labeledMms) {
                    val mLn = ln(markMm.toDouble())
                    val x = cx + ((mLn - curLn) * pxPerLnUnit).toFloat()
                    if (x < -24f || x > w + 24f) continue
                    val distFrac = (abs(x - cx) / (w * 0.5f)).coerceIn(0f, 1f)
                    val fadeAlpha = (1f - distFrac * distFrac * 0.90f).coerceIn(0.08f, 1f)
                    val isOpt = markMm in opticalMms

                    val tickH = if (isOpt) 19.dp.toPx() else 14.dp.toPx()
                    drawLine(
                        color = if (isOpt) Color(0xFFE8B84B).copy(alpha = fadeAlpha)
                        else Color.White.copy(alpha = 0.55f * fadeAlpha),
                        start = Offset(x, bottomY - tickH),
                        end = Offset(x, bottomY + 0.5.dp.toPx()),
                        strokeWidth = if (isOpt) 2.0.dp.toPx() else 1.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    labelPaint.color = if (isOpt) {
                        android.graphics.Color.argb((fadeAlpha * 245).toInt(), 232, 184, 75)
                    } else {
                        android.graphics.Color.argb((fadeAlpha * 185).toInt(), 230, 230, 236)
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        markMm.toString(),
                        x,
                        bottomY - tickH - 5.dp.toPx(),
                        labelPaint
                    )
                }

                val fadeW = (w * 0.14f).coerceAtLeast(18.dp.toPx())
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xEE111114), Color.Transparent),
                        startX = 0f,
                        endX = fadeW
                    ),
                    topLeft = Offset.Zero,
                    size = Size(fadeW, h)
                )
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color(0xEE111114)),
                        startX = w - fadeW,
                        endX = w
                    ),
                    topLeft = Offset(w - fadeW, 0f),
                    size = Size(fadeW, h)
                )

                val needleColor = if (onOpticalStop) Color(0xFFE8B84B) else Color.White
                drawLine(
                    color = needleColor,
                    start = Offset(cx, 5.dp.toPx()),
                    end = Offset(cx, h - 3.dp.toPx()),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = needleColor,
                    radius = 2.8.dp.toPx(),
                    center = Offset(cx, 5.dp.toPx())
                )
            }
        }

        // Crisp live focal badge (Kodak Gold when resting on native optical stop!)
        Box(
            modifier = Modifier
                .width(52.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (onOpticalStop) Color(0xFFE8B84B) else Color(0xFF1E1E24))
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${shownMm}mm",
                color = if (onOpticalStop) Color.Black else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FocalPill(
    lens: CameraLensOption,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val bg by animateColorAsState(if (selected) Color(0xFFF5F5F7) else Color.Transparent, label = "mmBg")
    val fg by animateColorAsState(
        targetValue = when {
            selected -> Color.Black
            lens.isOpticalNative -> Color(0xFFF6E3B0)
            else -> Color.White.copy(alpha = 0.78f)
        },
        label = "mmFg"
    )
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 11.dp, vertical = 4.5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "${lens.focalEqMm}mm",
            color = fg,
            fontSize = 11.5.sp,
            fontWeight = if (selected || lens.isOpticalNative) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        if (lens.isOpticalNative) {
            Box(
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(3.5.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color(0xFFB37A14) else Color(0xFFE8B84B))
            )
        }
    }
}

@Composable
fun MinimalSingleSliderBar(
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    showAutoButton: Boolean = false,
    autoEnabled: Boolean = false,
    onToggleAuto: (() -> Unit)? = null,
    onReset: () -> Unit,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = valueLabel,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E22))
                    .clickable(onClick = onReset),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Reset", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
            }

            if (showAutoButton && onToggleAuto != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (autoEnabled) Color.White else Color(0xFF1E1E22))
                        .border(1.dp, if (autoEnabled) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onToggleAuto),
                    contentAlignment = Alignment.Center
                ) {
                    Text("A", color = if (autoEnabled) Color.Black else Color.White.copy(alpha = 0.78f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E1E22))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Slider(
                    value = value.coerceIn(range.start, range.endInclusive),
                    onValueChange = onValueChange,
                    valueRange = range,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White.copy(alpha = 0.45f),
                        inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                    )
                )
            }
        }
    }
}

@Composable
fun BottomRightCameraFilmButton(
    activeStock: FilmStock?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = activeStock?.let { Color(it.accentColorHex) } ?: CamColors.KodakAmber
    val livery = activeStock?.let { FilmLiveryRegistry.liveryFor(it) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "filmBtnScale"
    )

    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = 62.dp, height = 50.dp),
            contentAlignment = Alignment.Center
        ) {
            if (livery != null) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center) {
                    MiniClassicCameraIcon(accentDot = CamColors.LeicaRed)
                    Spacer(Modifier.width(2.dp))
                    RealisticCanisterGraphic(
                        livery = livery,
                        selected = false,
                        engine = activeStock.engine,
                        width = 24.dp,
                        height = 34.dp
                    )
                }
            } else {
                MiniClassicCameraIcon(accentDot = CamColors.LeicaRed)
            }
        }
        if (activeStock != null) {
            Text(
                text = activeStock.name
                    .replace("Fujifilm ", "")
                    .replace("Kodak ", "")
                    .replace("Ilford ", ""),
                color = accent.copy(alpha = 0.92f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(68.dp)
            )
        }
    }
}

@Composable
private fun MiniClassicCameraIcon(accentDot: Color) {
    Canvas(modifier = Modifier.size(width = 36.dp, height = 34.dp)) {
        val w = size.width
        val h = size.height
        drawCircle(color = accentDot, radius = 3.2.dp.toPx(), center = Offset(w * 0.72f, h * 0.14f))
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFFEAEAE6), Color(0xFFB5B7BC))),
            topLeft = Offset(w * 0.04f, h * 0.24f),
            size = Size(w * 0.92f, h * 0.24f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )
        drawRoundRect(
            color = Color(0xFF1D1E22),
            topLeft = Offset(w * 0.04f, h * 0.42f),
            size = Size(w * 0.92f, h * 0.54f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )
        drawRoundRect(
            color = Color(0xFF2B2D33),
            topLeft = Offset(w * 0.16f, h * 0.29f),
            size = Size(w * 0.18f, h * 0.10f),
            cornerRadius = CornerRadius(1.5.dp.toPx())
        )
        val lensCenter = Offset(w * 0.54f, h * 0.67f)
        drawCircle(color = Color(0xFFD6D8DC), radius = w * 0.26f, center = lensCenter)
        drawCircle(color = Color(0xFF141518), radius = w * 0.21f, center = lensCenter)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFF3E5C76), Color(0xFF0E131A)),
                center = Offset(lensCenter.x - 2f, lensCenter.y - 2f),
                radius = w * 0.16f
            ),
            radius = w * 0.15f,
            center = lensCenter
        )
        drawCircle(color = Color.White.copy(alpha = 0.55f), radius = w * 0.04f, center = Offset(lensCenter.x - w * 0.06f, lensCenter.y - w * 0.06f))
        drawCircle(color = Color.White.copy(alpha = 0.22f), radius = w * 0.26f, center = lensCenter, style = Stroke(width = 0.8.dp.toPx()))
    }
}

/**
 * Understated Leica-inspired 1-tap style toggle pill surfaced cleanly on the top bar.
 */
@Composable
fun UiStyleSwitchPill(
    currentStyle: CameraUiStyle,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val nextLabel = if (currentStyle == CameraUiStyle.RANGEFINDER) "Retro" else "Minimal"
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "uiStylePillScale"
    )
    Row(
        modifier = modifier
            .height(32.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF161618))
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interaction,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle()
            }
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Minimal monochrome rangefinder body icon
        Canvas(modifier = Modifier.size(width = 14.dp, height = 10.dp)) {
            val stroke = 1.15.dp.toPx()
            drawRoundRect(
                color = Color(0xFFDCDAD2),
                topLeft = Offset(0f, size.height * 0.14f),
                size = Size(size.width, size.height * 0.86f),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                style = Stroke(width = stroke)
            )
            drawCircle(
                color = Color(0xFFDCDAD2),
                radius = size.height * 0.23f,
                center = Offset(size.width * 0.56f, size.height * 0.57f),
                style = Stroke(width = stroke)
            )
            drawCircle(
                color = Color(0xFFD4A955),
                radius = 1.2.dp.toPx(),
                center = Offset(size.width * 0.22f, size.height * 0.42f)
            )
        }
        Text(
            text = nextLabel,
            color = Color(0xFFEBEAE4),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Clean monochrome Video Resolution & Frame Rate pill shown on the top bar in Video Mode.
 */
@Composable
fun VideoSpecQuickPill(
    resolution: VideoResolution,
    frameRate: VideoFrameRate,
    disabled: Boolean,
    onCycleResolution: () -> Unit,
    onCycleFrameRate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF161618))
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .clickable(enabled = !disabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleResolution()
                }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = resolution.label,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = !disabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleFrameRate()
                }
                .padding(horizontal = 7.dp, vertical = 4.dp)
        ) {
            Text(
                text = "${frameRate.shortLabel}fps",
                color = Color(0xFFD4A955),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

private data class QqGroupInfo(val label: String, val number: String)

private val TRED_QQ_GROUPS = listOf(
    QqGroupInfo("QQ Group ①", "1138185619"),
    QqGroupInfo("QQ Group ②", "1127530631"),
    QqGroupInfo("QQ Group ③", "1130870372")
)

/**
 * Editorial Monochrome Camera Settings Sheet (v2.3.0 — Leica Fotos × Apple Settings aesthetic).
 * Zero neon/AI visual noise, razor-thin 0.5dp hairlines, smooth collapsible pickers,
 * Live Histogram toggle, 3 QQ Community Groups, and real-time Check for Updates.
 */
/**
 * Grouped video bitrate settings holder to keep QuickSettingsSheet DEX register count low.
 */
data class VideoBitrateSettings(
    val codecFormat: VideoCodecFormat = VideoCodecFormat.HEVC,
    val preset: VideoBitratePreset = VideoBitratePreset.MAX,
    val customMbps: Int = 60,
    val maxHardwareMbps: Int = 120,
    val onSelectCodec: (VideoCodecFormat) -> Unit = {},
    val onSelectPreset: (VideoBitratePreset) -> Unit = {},
    val onSetCustomMbps: (Int) -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSettingsSheet(
    uiStyle: CameraUiStyle,
    recipe: FilmRecipe,
    framelineEnabled: Boolean,
    doubleExposureEnabled: Boolean,
    histogramEnabled: Boolean,
    horizonLevelEnabled: Boolean = false,
    locationTagEnabled: Boolean = false,
    splitCompareEnabled: Boolean = false,
    shutterTimer: ShutterTimerOption = ShutterTimerOption.OFF,
    shutterSoundProfile: ShutterSoundProfile,
    videoResolution: VideoResolution,
    videoFrameRate: VideoFrameRate,
    videoBitrateSettings: VideoBitrateSettings = VideoBitrateSettings(),
    landscapeEnabled: Boolean,
    showGrid: Boolean,
    updateCheckState: UpdateCheckState,
    onCheckForUpdates: () -> Unit,
    onToggleUiStyle: () -> Unit,
    onToggleCaptureMode: () -> Unit,
    onToggleSmartExposure: () -> Unit,
    onToggleWhiteBorder: () -> Unit,
    onToggleWhiteBorderExif: () -> Unit = {},
    onSetWhiteBorderSignature: (String) -> Unit = {},
    onToggleWhiteBorderExifField: (Int) -> Unit = {},
    onToggleFrameline: () -> Unit,
    onToggleDoubleExposure: () -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleHorizonLevel: () -> Unit = {},
    onToggleLocationTag: () -> Unit = {},
    onToggleSplitCompare: () -> Unit = {},
    onSelectShutterTimer: (ShutterTimerOption) -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onOpenDoubleExposureStudio: () -> Unit,
    onSelectShutterSound: (ShutterSoundProfile) -> Unit,
    onSelectVideoResolution: (VideoResolution) -> Unit,
    onSelectVideoFrameRate: (VideoFrameRate) -> Unit,
    onToggleLandscape: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleRebate: () -> Unit,
    onSelectRebateStyle: (app.spektracam.model.FilmRebateStyle) -> Unit = {},
    onCycleDateStamp: () -> Unit,
    onOpenRecipe: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenChangelog: () -> Unit = {},
    onOpenLogs: () -> Unit,
    onOpenLicenses: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var expandRebate by remember { mutableStateOf(false) }
    var expandShutter by remember { mutableStateOf(false) }
    var expandVideo by remember { mutableStateOf(false) }
    var expandGroups by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var userRequestedUpdateCheck by remember { mutableStateOf(false) }

    LaunchedEffect(updateCheckState) {
        if (userRequestedUpdateCheck && updateCheckState !is UpdateCheckState.Checking && updateCheckState !is UpdateCheckState.Idle) {
            userRequestedUpdateCheck = false
            if (updateCheckState is UpdateCheckState.UpdateAvailable || updateCheckState is UpdateCheckState.OfflineOrNoRelease) {
                showUpdateDialog = true
            }
        }
    }

    // Native 120Hz/144Hz In-Activity Full-Height Sheet (ZERO Dialog Window 60Hz downgrade + LazyColumn!)
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .statusBarsPadding()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(0xFF0C0C0E))
                .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            // Drag handle + Sticky Editorial Header (also dismisses via top close button)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF333338))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Settings", color = Color(0xFFF5F5F7), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "TRED ${BuildConfig.VERSION_NAME}",
                        color = Color(0xFF707076),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1A1A1F))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Settings", tint = Color(0xFFD0D0D8), modifier = Modifier.size(16.dp))
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 1. Capture & Framing
                item(key = "sec_shoot") {
                    SettingsSection(title = "Capture & Framing") {
                SettingsSwitchRow(
                    title = "RAW Lossless Negative",
                    subtitle = if (recipe.captureMode == CapturePipelineMode.SPECTRAL_RAW) "Prefer RAW negative for film" else "Use lightweight JPEG output",
                    checked = recipe.captureMode == CapturePipelineMode.SPECTRAL_RAW,
                    onCheckedChange = { onToggleCaptureMode() }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Highlight Protect (A)",
                    subtitle = "Balances highlights and shadows in high-contrast scenes",
                    checked = recipe.smartExposureEnabled,
                    onCheckedChange = { onToggleSmartExposure() }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Photo Location",
                    subtitle = if (locationTagEnabled) "On · photos and videos record their location so the gallery can show the city" else "Off by default · when on, photos and videos get a location tag",
                    checked = locationTagEnabled,
                    onCheckedChange = { onToggleLocationTag() }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Live Histogram",
                    subtitle = "Shows luminance and RGB distribution at the bottom left of the viewfinder",
                    checked = histogramEnabled,
                    onCheckedChange = { onToggleHistogram() }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Electronic Level",
                    subtitle = "A hairline level in the centre of the viewfinder that turns gold and ticks when level",
                    checked = horizonLevelEnabled,
                    onCheckedChange = { onToggleHorizonLevel() }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Half-screen Live Split Compare",
                    subtitle = "Live preview with original left / film right; drag the centre handle to compare color",
                    checked = splitCompareEnabled,
                    onCheckedChange = { onToggleSplitCompare() }
                )
                SettingsHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 15.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Self-Timer", color = Color(0xFFF2F2F5), fontSize = 14.sp, fontWeight = FontWeight.Normal)
                        Text("Delayed shutter countdown — good for group shots and tripod long exposures", color = Color(0xFF7D7D86), fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        ShutterTimerOption.entries.forEach { opt ->
                            val sel = shutterTimer == opt
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (sel) Color(0xFFE8B84B) else Color(0xFF1C1C20))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectShutterTimer(opt)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = opt.label,
                                    color = if (sel) Color.Black else Color(0xFFD0D0D6),
                                    fontSize = 11.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Focal Frameline",
                    subtitle = "Shows a 28–85mm composition frameline in the wide view",
                    checked = framelineEnabled,
                    onCheckedChange = { onToggleFrameline() }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Double Exposure",
                    subtitle = "Shoot two overlapping frames, or tap below to open the Two-Photo Studio",
                    checked = doubleExposureEnabled,
                    onCheckedChange = {
                        onToggleDoubleExposure()
                        onDismiss()
                    }
                )
                SettingsHairline()
                SettingsNavRow(
                    title = "Double Exposure Studio",
                    trailingValue = "Pick two from Gallery",
                    onClick = {
                        onDismiss()
                        onOpenDoubleExposureStudio()
                    }
                )
                    }
                }

                // 2. Borders, watermark and tools
                item(key = "sec_border") {
                    SettingsSection(title = "Borders & Tools") {
                SettingsSwitchRow(
                    title = "Auto Gallery White Border",
                    subtitle = "Adds a margin automatically for the current aspect ratio",
                    checked = recipe.whiteBorderEnabled,
                    onCheckedChange = { onToggleWhiteBorder() }
                )
                AnimatedVisibility(
                    visible = recipe.whiteBorderEnabled,
                    enter = expandVertically(tween(180)) + fadeIn(),
                    exit = shrinkVertically(tween(150)) + fadeOut()
                ) {
                    Column {
                        SettingsHairline()
                        SettingsSwitchRow(
                            title = "White border bottom EXIF film plate",
                            subtitle = "Prints your credit, the film name and shooting settings at the bottom in a very fine face",
                            checked = recipe.whiteBorderExifEnabled,
                            onCheckedChange = { onToggleWhiteBorderExif() }
                        )
                        AnimatedVisibility(
                            visible = recipe.whiteBorderExifEnabled,
                            enter = expandVertically(tween(180)) + fadeIn(),
                            exit = shrinkVertically(tween(150)) + fadeOut()
                        ) {
                            WhiteBorderExifCustomizationPanel(
                                signature = recipe.whiteBorderSignature,
                                exifMask = recipe.whiteBorderExifMask,
                                onSignatureChange = onSetWhiteBorderSignature,
                                onToggleField = onToggleWhiteBorderExifField
                            )
                        }
                    }
                }
                SettingsHairline()
                SettingsExpandableRow(
                    title = "Film Borders (13 1:1 recreations)",
                    trailingValue = recipe.activeRebateStyle.shortLabel,
                    expanded = expandRebate,
                    onClick = { expandRebate = !expandRebate }
                )
                AnimatedVisibility(
                    visible = expandRebate,
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(),
                    exit = shrinkVertically(tween(180)) + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF101012))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        app.spektracam.model.FilmRebateStyle.entries.chunked(3).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowItems.forEach { st ->
                                    val sel = recipe.activeRebateStyle == st
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (sel) Color(0xFFF2F2F4) else Color(0xFF1A1A1E))
                                            .border(
                                                0.6.dp,
                                                if (sel) Color.White else Color(0xFF28282E),
                                                RoundedCornerShape(9.dp)
                                            )
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelectRebateStyle(st)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 7.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        RebateMiniThumbnail(style = st, selected = sel)
                                        Text(
                                            text = st.shortLabel,
                                            color = if (sel) Color.Black else Color(0xFFE4E4E8),
                                            fontSize = 10.5.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        Text(
                            text = recipe.activeRebateStyle.desc,
                            color = Color(0xFF82828A),
                            fontSize = 10.5.sp
                        )
                    }
                }
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Composition Grid",
                    subtitle = "Overlays rule-of-thirds guides on the viewfinder",
                    checked = showGrid,
                    onCheckedChange = { onToggleGrid() }
                )
                SettingsHairline()
                SettingsNavRow(
                    title = "Date Stamp",
                    trailingValue = recipe.dateStampStyle.label,
                    onClick = onCycleDateStamp
                )
                SettingsHairline()
                SettingsNavRow(
                    title = "Darkroom Recipe & Presets",
                    trailingValue = "Adjust Settings",
                    onClick = {
                        onDismiss()
                        onOpenRecipe()
                    }
                )
                    }
                }

                // 3. Sound, video and interface (smooth expand/collapse)
                item(key = "sec_pref") {
                    SettingsSection(title = "Camera Preferences") {
                // Collapsible Shutter Sound Selector
                SettingsExpandableRow(
                    title = "Shutter Sound",
                    trailingValue = shutterSoundProfile.label,
                    expanded = expandShutter,
                    onClick = { expandShutter = !expandShutter }
                )
                AnimatedVisibility(
                    visible = expandShutter,
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(),
                    exit = shrinkVertically(tween(180)) + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF101012))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ShutterSoundProfile.entries.chunked(3).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowItems.forEach { p ->
                                    val sel = shutterSoundProfile == p
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) Color(0xFFF2F2F4) else Color(0xFF1C1C20))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelectShutterSound(p)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = if (p.isSilent) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = null,
                                            tint = if (sel) Color.Black else Color(0xFF9A9AA2),
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = p.label,
                                            color = if (sel) Color.Black else Color(0xFFE4E4E8),
                                            fontSize = 11.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = "${shutterSoundProfile.subtitle} (tap to preview, volume-key shutter supported)",
                            color = Color(0xFF7A7A82),
                            fontSize = 10.5.sp
                        )
                    }
                }

                SettingsHairline()

                // Collapsible Video Spec & Bitrate Selector
                val effBitrateMbps = (videoResolution.bitrateFor(
                    fps = videoFrameRate,
                    preset = videoBitrateSettings.preset,
                    customMbps = videoBitrateSettings.customMbps
                ) / 1_000_000).coerceAtMost(videoBitrateSettings.maxHardwareMbps)
                SettingsExpandableRow(
                    title = "Video Specs & Bitrate",
                    trailingValue = "${videoBitrateSettings.codecFormat.shortLabel} · ${videoResolution.label} · ${videoFrameRate.shortLabel}fps · ${effBitrateMbps}M",
                    expanded = expandVideo,
                    onClick = { expandVideo = !expandVideo }
                )
                AnimatedVisibility(
                    visible = expandVideo,
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(),
                    exit = shrinkVertically(tween(180)) + fadeOut()
                ) {
                    VideoSpecSettingsSection(
                        videoResolution = videoResolution,
                        videoFrameRate = videoFrameRate,
                        bitrateSettings = videoBitrateSettings,
                        effectiveMbps = effBitrateMbps,
                        onSelectVideoResolution = onSelectVideoResolution,
                        onSelectVideoFrameRate = onSelectVideoFrameRate
                    )
                }

                SettingsHairline()

                SettingsNavRow(
                    title = "Body Interface Style",
                    trailingValue = uiStyle.label,
                    onClick = {
                        onToggleUiStyle()
                        onDismiss()
                    }
                )
                SettingsHairline()
                SettingsSwitchRow(
                    title = "Allow Landscape Capture",
                    subtitle = "Switches to the two-handed landscape interface when the phone is held sideways",
                    checked = landscapeEnabled,
                    onCheckedChange = { onToggleLandscape() }
                )
                    }
                }

                // 4. Community and updates (QQ groups + live update check)
                item(key = "sec_comm") {
                    SettingsSection(title = "Community & Updates") {
                SettingsExpandableRow(
                    title = "QQ Groups",
                    trailingValue = "3 official groups",
                    expanded = expandGroups,
                    onClick = { expandGroups = !expandGroups }
                )
                AnimatedVisibility(
                    visible = expandGroups,
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(),
                    exit = shrinkVertically(tween(180)) + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF101012))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TRED_QQ_GROUPS.forEach { grp ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF18181C))
                                    .clickable {
                                        copyAndOpenQqGroup(context, grp.number)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Forum, contentDescription = null, tint = Color(0xFFB4B4BC), modifier = Modifier.size(15.dp))
                                    Text(grp.label, color = Color(0xFFEAEAEF), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = grp.number,
                                        color = Color(0xFFD4A955),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Group Number", tint = Color(0xFF8A8A92), modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                        Text(
                            text = "Tap any group number to copy it and try opening QQ to join",
                            color = Color(0xFF76767E),
                            fontSize = 10.5.sp
                        )
                    }
                }

                SettingsHairline()

                SettingsNavRow(
                    title = "Changelog",
                    trailingValue = "What's new in v${BuildConfig.VERSION_NAME}",
                    onClick = {
                        onDismiss()
                        onOpenChangelog()
                    }
                )

                SettingsHairline()

                // Real-time Check for Updates Row + Dedicated 4-Channel Download Dialog!
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = updateCheckState !is UpdateCheckState.Checking) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                userRequestedUpdateCheck = true
                                onCheckForUpdates()
                            }
                            .padding(horizontal = 15.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Check for Updates", color = Color(0xFFF2F2F5), fontSize = 14.sp, fontWeight = FontWeight.Normal)
                            val sub = when (updateCheckState) {
                                is UpdateCheckState.Idle -> "Current version v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · tap to check for updates"
                                is UpdateCheckState.Checking -> "Checking the latest version..."
                                is UpdateCheckState.UpToDate -> "Up to date — v${updateCheckState.currentVersion} (${updateCheckState.checkedAt})"
                                is UpdateCheckState.UpdateAvailable -> "New version v${updateCheckState.latestVersion} available · see the download options below"
                                is UpdateCheckState.OfflineOrNoRelease -> updateCheckState.hint
                            }
                            Text(
                                text = sub,
                                color = if (updateCheckState is UpdateCheckState.UpdateAvailable) Color(0xFFE8B84B) else Color(0xFF7D7D86),
                                fontSize = 11.sp
                            )
                        }
                        if (updateCheckState is UpdateCheckState.Checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 1.8.dp, color = Color.White)
                        } else {
                            Icon(
                                Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = if (updateCheckState is UpdateCheckState.UpdateAvailable) Color(0xFFE8B84B) else Color(0xFF8E8E96),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    if (updateCheckState is UpdateCheckState.UpdateAvailable) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF101012))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showUpdateDialog = true
                                }
                                .padding(horizontal = 15.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "New version v${updateCheckState.latestVersion} is ready",
                                    color = Color(0xFFE8B84B),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "GitHub direct plus one-tap Quark / Baidu / Xunlei mirrors",
                                    color = Color(0xFF94949D),
                                    fontSize = 10.5.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFE8B84B))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Download Now", color = Color.Black, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else if (updateCheckState is UpdateCheckState.UpToDate || updateCheckState is UpdateCheckState.OfflineOrNoRelease) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF101012))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showUpdateDialog = true
                                }
                                .padding(horizontal = 15.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Open the download options for the installer (GitHub / Quark / Baidu / Xunlei)",
                                color = Color(0xFFA6A6B0),
                                fontSize = 11.5.sp
                            )
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF707078), modifier = Modifier.size(16.dp))
                        }
                    }
                }
                    }
                }

                // 5. Help & About
                item(key = "sec_help") {
                    SettingsSection(title = "Help & About") {
                SettingsNavRow(
                    title = "Replay the Onboarding Tour",
                    trailingValue = "6 steps",
                    onClick = {
                        onDismiss()
                        onReplayOnboarding()
                    }
                )
                SettingsHairline()
                SettingsNavRow(
                    title = "Beginner's Guide",
                    trailingValue = "",
                    onClick = {
                        onDismiss()
                        onOpenGuide()
                    }
                )
                SettingsHairline()
                SettingsNavRow(
                    title = "Diagnostic Log & Feedback",
                    trailingValue = "",
                    onClick = {
                        onDismiss()
                        onOpenLogs()
                    }
                )
                SettingsHairline()
                SettingsNavRow(
                    title = "Open Source Licenses & Engine Info",
                    trailingValue = "",
                        onClick = {
                            onDismiss()
                            onOpenLicenses()
                        }
                    )
                }
                }
                item(key = "nav_pad") {
                    Spacer(Modifier.navigationBarsPadding().height(8.dp))
                }
            }
        }
    }

    if (showUpdateDialog) {
        UpdateDownloadDialog(
            state = updateCheckState,
            onDismiss = { showUpdateDialog = false }
        )
    }
}

/**
 * Sleek Editorial Monochrome Update & Multi-Channel Download Dialog:
 * Pops up automatically when a new version is detected (or when user opens download channels), displaying:
 * - Current -> Latest version transition badge & release notes
 * - 4 one-tap download channels: GitHub Direct APK + Quark + Baidu (auto-copies code) + Xunlei (auto-copies code)
 */
@Composable
private fun UpdateDownloadDialog(
    state: UpdateCheckState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val mirrors = when (state) {
        is UpdateCheckState.UpdateAvailable -> state.mirrors
        is UpdateCheckState.UpToDate -> state.mirrors
        is UpdateCheckState.OfflineOrNoRelease -> state.mirrors
        else -> DownloadMirrorInfo()
    }
    val hasNew = state is UpdateCheckState.UpdateAvailable
    val latestVer = (state as? UpdateCheckState.UpdateAvailable)?.latestVersion ?: BuildConfig.VERSION_NAME
    val notesText = when (state) {
        is UpdateCheckState.UpdateAvailable -> state.releaseNotes
        is UpdateCheckState.OfflineOrNoRelease -> state.hint
        else -> "You are on the latest release; you can still grab or share the installer through any channel below."
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        app.spektracam.ui.util.UnlockHighRefreshRateForCurrentWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF111114))
                .border(0.75.dp, Color(0xFF28282F), RoundedCornerShape(22.dp))
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (hasNew) "New Version Found" else "Download Channels",
                            color = Color(0xFFF5F5F7),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (hasNew) Color(0xFFE8B84B) else Color(0xFF222228))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "v$latestVer",
                                color = if (hasNew) Color.Black else Color(0xFFD0D0D8),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    Text(
                        text = if (hasNew) "Current v${BuildConfig.VERSION_NAME}  →  Latest v$latestVer" else "Installed version v${BuildConfig.VERSION_NAME}",
                        color = Color(0xFF8A8A94),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1D1D22))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Off", tint = Color(0xFFB4B4BC), modifier = Modifier.size(16.dp))
                }
            }

            if (notesText.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF18181D))
                        .border(0.5.dp, Color(0xFF25252C), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = notesText,
                        color = Color(0xFFCBCBD4),
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose a download method (mirrors recommended in some regions)",
                    color = Color(0xFF7D7D86),
                    fontSize = 11.sp
                )

                UpdateChannelCard(
                    title = "GitHub Direct",
                    subtitle = if (mirrors.githubApkUrl.endsWith(".apk", true)) "Download the latest APK directly" else "Open the GitHub Releases page",
                    badgeText = "Direct",
                    highlight = true,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openDownloadUrl(context, mirrors.githubApkUrl, null, "Opening GitHub download...")
                    }
                )

                UpdateChannelCard(
                    title = "Quark Drive",
                    subtitle = "Fast download with no extra access code",
                    badgeText = "Recommended",
                    highlight = false,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openDownloadUrl(context, mirrors.quarkUrl, null, "Opening Quark Drive...")
                    }
                )

                UpdateChannelCard(
                    title = "Baidu Drive",
                    subtitle = "Access code ${mirrors.baiduCode} · tap to copy and open",
                    badgeText = mirrors.baiduCode,
                    highlight = false,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openDownloadUrl(context, mirrors.baiduUrl, mirrors.baiduCode, "Copied access code ${mirrors.baiduCode}, opening Baidu Drive")
                    }
                )

                UpdateChannelCard(
                    title = "Xunlei Drive",
                    subtitle = "Access code ${mirrors.xunleiCode} · tap to copy and open",
                    badgeText = mirrors.xunleiCode,
                    highlight = false,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openDownloadUrl(context, mirrors.xunleiUrl, mirrors.xunleiCode, "Copied access code ${mirrors.xunleiCode}, opening Xunlei Drive")
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "View GitHub Release Details",
                    color = Color(0xFF9A9AA6),
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            openDownloadUrl(context, mirrors.githubReleaseUrl, null, "Opening the GitHub Release page")
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF202026))
                        .clickable { onDismiss() }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text("Later", color = Color(0xFFE4E4EA), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun UpdateChannelCard(
    title: String,
    subtitle: String,
    badgeText: String,
    highlight: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlight) Color(0xFF1F1C14) else Color(0xFF18181D))
            .border(
                width = if (highlight) 0.85.dp else 0.6.dp,
                color = if (highlight) Color(0xFFE8B84B).copy(alpha = 0.65f) else Color(0xFF26262E),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (highlight) Icons.Default.CloudDownload else Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = if (highlight) Color(0xFFE8B84B) else Color(0xFFB4B4BE),
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = Color(0xFFF4F4F6),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    color = Color(0xFF8C8C96),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (highlight) Color(0xFFE8B84B) else Color(0xFF25252D))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = badgeText,
                color = if (highlight) Color.Black else Color(0xFFDCDCE2),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

private fun openDownloadUrl(context: Context, url: String, copyCode: String?, toastMsg: String) {
    if (!copyCode.isNullOrBlank()) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TRED Access Code", copyCode))
        }
    }
    val ok = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    Toast.makeText(
        context,
        if (ok) toastMsg else "Link copied — paste it into your browser",
        Toast.LENGTH_SHORT
    ).show()
    if (!ok) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TRED Download Link", url))
        }
    }
}

private fun copyAndOpenQqGroup(context: Context, groupNumber: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("TRED QQ Group", groupNumber))
    }
    val opened = runCatching {
        val uri = Uri.parse("mqqapi://card/show_pslcard?src_type=internal&version=1&uin=$groupNumber&card_type=group&source=qrcode")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    Toast.makeText(
        context,
        if (opened) "Copied group number $groupNumber and opening QQ" else "Copied QQ group number $groupNumber — open QQ and search to join",
        Toast.LENGTH_SHORT
    ).show()
}

@Composable
private fun WhiteBorderExifCustomizationPanel(
    signature: String,
    exifMask: Int,
    onSignatureChange: (String) -> Unit,
    onToggleField: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var draftSig by remember(signature) { mutableStateOf(signature) }
    val showStock = (exifMask and FilmRecipe.EXIF_PLATE_STOCK) != 0
    val previewLine1 = when {
        draftSig.trim().isNotEmpty() && showStock -> "${draftSig.trim()}  ·  PORTRA 400"
        draftSig.trim().isNotEmpty() -> draftSig.trim()
        showStock -> "TRED  ·  PORTRA 400"
        else -> "TRED"
    }
    val previewParts = buildList {
        if ((exifMask and FilmRecipe.EXIF_PLATE_FOCAL) != 0) add("35mm")
        if ((exifMask and FilmRecipe.EXIF_PLATE_EXPOSURE) != 0) {
            add("f/1.8")
            add("1/125s")
            add("ISO 400")
        }
        if ((exifMask and FilmRecipe.EXIF_PLATE_DATE) != 0) add("2026.11.29")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF101013))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live mini white-border nameplate preview card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFFF8F8FA))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = previewLine1,
                color = Color(0xFF18181C),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (previewParts.isNotEmpty()) {
                Text(
                    text = previewParts.joinToString("  ·  "),
                    color = Color(0xFF7A7A82),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Custom Photographer Signature input
        OutlinedTextField(
            value = draftSig,
            onValueChange = { raw ->
                val clean = raw.replace('\n', ' ').take(28)
                draftSig = clean
                onSignatureChange(clean)
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Custom photographer credit (defaults to TRED when empty)", fontSize = 11.sp) },
            placeholder = { Text("e.g. TRED · Your Name / Shot by ...", fontSize = 11.5.sp, color = Color(0xFF5A5A64)) },
            trailingIcon = {
                if (draftSig.isNotEmpty()) {
                    IconButton(onClick = {
                        draftSig = ""
                        onSignatureChange("")
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear Credit", tint = Color(0xFF8C8C96), modifier = Modifier.size(16.dp))
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color(0xFFF2F2F5),
                unfocusedTextColor = Color(0xFFE6E6EC),
                focusedBorderColor = Color(0xFFE8B84B),
                unfocusedBorderColor = Color(0xFF2B2B33),
                focusedLabelColor = Color(0xFFE8B84B),
                unfocusedLabelColor = Color(0xFF8C8C96),
                cursorColor = Color(0xFFE8B84B),
                focusedContainerColor = Color(0xFF16161B),
                unfocusedContainerColor = Color(0xFF16161B)
            ),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontSize = 12.5.sp,
                fontFamily = FontFamily.Monospace
            ),
            shape = RoundedCornerShape(10.dp)
        )

        // Selectable EXIF field chips
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = "Choose plate fields",
                color = Color(0xFF868690),
                fontSize = 10.5.sp
            )
            val fields = listOf(
                FilmRecipe.EXIF_PLATE_STOCK to "Film Name",
                FilmRecipe.EXIF_PLATE_FOCAL to "Focal Length",
                FilmRecipe.EXIF_PLATE_EXPOSURE to "Exposure",
                FilmRecipe.EXIF_PLATE_DATE to "Date"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                fields.forEach { (bit, label) ->
                    val on = (exifMask and bit) != 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) Color(0xFFE8B84B) else Color(0xFF1C1C22))
                            .border(
                                0.6.dp,
                                if (on) Color(0xFFE8B84B) else Color(0xFF2B2B33),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleField(bit)
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (on) Color.Black else Color(0xFFAEAEB8),
                            fontSize = 10.5.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = Color(0xFF7C7C84),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 7.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141417))
                .border(0.5.dp, Color(0xFF232328), RoundedCornerShape(14.dp))
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 15.dp)
            .height(0.5.dp)
            .background(Color(0xFF222227))
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color(0xFFF2F2F5), fontSize = 14.sp, fontWeight = FontWeight.Normal)
            Spacer(Modifier.height(1.5.dp))
            Text(subtitle, color = Color(0xFF7D7D86), fontSize = 11.sp, lineHeight = 14.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = Color(0xFFF2F2F5),
                uncheckedThumbColor = Color(0xFF9A9AA2),
                uncheckedTrackColor = Color(0xFF26262C),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    trailingValue: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Color(0xFFF2F2F5), fontSize = 14.sp, fontWeight = FontWeight.Normal)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (trailingValue.isNotBlank()) {
                Text(trailingValue, color = Color(0xFF86868F), fontSize = 12.5.sp)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF5A5A62), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SettingsExpandableRow(
    title: String,
    trailingValue: String,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Color(0xFFF2F2F5), fontSize = 14.sp, fontWeight = FontWeight.Normal)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(trailingValue, color = Color(0xFF9E9EA8), fontSize = 12.5.sp)
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = Color(0xFF707078),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun RebateMiniThumbnail(
    style: app.spektracam.model.FilmRebateStyle,
    selected: Boolean
) {
    Canvas(
        modifier = Modifier
            .width(34.dp)
            .height(24.dp)
    ) {
        val w = size.width
        val h = size.height
        val frameBg = Color(0xFF0A0A0B)
        val innerPhoto = if (selected) Color(0xFF52525C) else Color(0xFF6B6B76)
        val accent = when (style) {
            app.spektracam.model.FilmRebateStyle.FUJI_35MM -> Color(0xFF6BD16B)
            app.spektracam.model.FilmRebateStyle.CINESTILL_ECN2 -> Color(0xFFE8663C)
            app.spektracam.model.FilmRebateStyle.ILFORD_BW -> Color(0xFFE0E0DC)
            app.spektracam.model.FilmRebateStyle.CONTACT_SHEET -> Color(0xFFD93B32)
            else -> Color(0xFFE5A43B)
        }
        drawRoundRect(
            color = frameBg,
            size = Size(w, h),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
        when (style) {
            app.spektracam.model.FilmRebateStyle.OFF -> {
                drawRoundRect(
                    color = innerPhoto,
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
            app.spektracam.model.FilmRebateStyle.KODAK_35MM,
            app.spektracam.model.FilmRebateStyle.FUJI_35MM,
            app.spektracam.model.FilmRebateStyle.CINESTILL_ECN2,
            app.spektracam.model.FilmRebateStyle.ILFORD_BW,
            app.spektracam.model.FilmRebateStyle.XPAN_PANO -> {
                val topM = h * 0.24f
                drawRect(innerPhoto, Offset(w * 0.08f, topM), Size(w * 0.84f, h - topM * 2f))
                val holes = if (style == app.spektracam.model.FilmRebateStyle.XPAN_PANO) 7 else 5
                val step = w / holes
                for (i in 0 until holes) {
                    val hx = i * step + step * 0.28f
                    drawRect(Color(0xFFE6E4DC), Offset(hx, h * 0.06f), Size(step * 0.44f, h * 0.11f))
                    drawRect(Color(0xFFE6E4DC), Offset(hx, h * 0.83f), Size(step * 0.44f, h * 0.11f))
                }
                drawLine(accent, Offset(w * 0.25f, h * 0.96f), Offset(w * 0.75f, h * 0.96f), strokeWidth = 1.dp.toPx())
            }
            app.spektracam.model.FilmRebateStyle.HALF_FRAME_135 -> {
                val sideM = w * 0.22f
                drawRect(innerPhoto, Offset(sideM, h * 0.08f), Size(w - sideM * 2f, h * 0.84f))
                for (i in 0 until 4) {
                    val hy = h * 0.12f + i * (h * 0.22f)
                    drawRect(Color(0xFFE6E4DC), Offset(w * 0.05f, hy), Size(w * 0.10f, h * 0.11f))
                    drawRect(Color(0xFFE6E4DC), Offset(w * 0.85f, hy), Size(w * 0.10f, h * 0.11f))
                }
            }
            app.spektracam.model.FilmRebateStyle.HASSELBLAD_6X6 -> {
                val pad = h * 0.14f
                val side = h - pad * 2f
                val l = (w - side) * 0.5f
                drawRect(innerPhoto, Offset(l, pad), Size(side, side))
                // Iconic dual V-notches on left edge
                drawCircle(frameBg, radius = 1.6.dp.toPx(), center = Offset(l, pad + side * 0.22f))
                drawCircle(frameBg, radius = 1.6.dp.toPx(), center = Offset(l, pad + side * 0.38f))
            }
            app.spektracam.model.FilmRebateStyle.LARGE_FORMAT_4X5 -> {
                drawRect(innerPhoto, Offset(w * 0.14f, h * 0.18f), Size(w * 0.72f, h * 0.64f))
                // Top-right sheet-film tactile notch code
                drawCircle(Color(0xFFE6E4DC), radius = 1.2.dp.toPx(), center = Offset(w * 0.74f, 0f))
                drawCircle(Color(0xFFE6E4DC), radius = 1.2.dp.toPx(), center = Offset(w * 0.84f, 0f))
            }
            app.spektracam.model.FilmRebateStyle.POLAROID_BLACK -> {
                drawRect(innerPhoto, Offset(w * 0.18f, h * 0.10f), Size(w * 0.64f, h * 0.56f))
            }
            app.spektracam.model.FilmRebateStyle.CONTACT_SHEET -> {
                drawRect(innerPhoto, Offset(w * 0.14f, h * 0.18f), Size(w * 0.72f, h * 0.64f))
                drawLine(accent, Offset(w * 0.10f, h * 0.14f), Offset(w * 0.24f, h * 0.14f), strokeWidth = 1.2.dp.toPx())
                drawLine(accent, Offset(w * 0.10f, h * 0.14f), Offset(w * 0.10f, h * 0.32f), strokeWidth = 1.2.dp.toPx())
            }
            else -> {
                drawRect(innerPhoto, Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, h * 0.68f))
            }
        }
    }
}

@Composable
private fun VideoSpecSettingsSection(
    videoResolution: VideoResolution,
    videoFrameRate: VideoFrameRate,
    bitrateSettings: VideoBitrateSettings,
    effectiveMbps: Int,
    onSelectVideoResolution: (VideoResolution) -> Unit,
    onSelectVideoFrameRate: (VideoFrameRate) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF101012))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Resolution", color = Color(0xFFB4B4BC), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoResolution.entries.forEach { res ->
                    val sel = videoResolution == res
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (sel) Color(0xFFF2F2F4) else Color(0xFF1C1C20))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectVideoResolution(res)
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = res.label,
                            color = if (sel) Color.Black else Color(0xFFD0D0D6),
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Frame Rate", color = Color(0xFFB4B4BC), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoFrameRate.entries.forEach { fps ->
                    val sel = videoFrameRate == fps
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (sel) Color(0xFFF2F2F4) else Color(0xFF1C1C20))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectVideoFrameRate(fps)
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${fps.shortLabel}fps",
                            color = if (sel) Color.Black else Color(0xFFD0D0D6),
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Codec", color = Color(0xFFB4B4BC), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoCodecFormat.entries.forEach { codec ->
                    val sel = bitrateSettings.codecFormat == codec
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (sel) Color(0xFFF2F2F4) else Color(0xFF1C1C20))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                bitrateSettings.onSelectCodec(codec)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (codec == VideoCodecFormat.HEVC) "HEVC (H.265)" else "AVC (H.264)",
                            color = if (sel) Color.Black else Color(0xFFD0D0D6),
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bitrate", color = Color(0xFFB4B4BC), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                VideoBitratePreset.entries.forEach { preset ->
                    val sel = bitrateSettings.preset == preset
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (sel) Color(0xFFF2F2F4) else Color(0xFF1C1C20))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                bitrateSettings.onSelectPreset(preset)
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = preset.shortLabel,
                            color = if (sel) Color.Black else Color(0xFFD0D0D6),
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        if (bitrateSettings.preset == VideoBitratePreset.CUSTOM) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Custom target bitrate", color = Color(0xFF9C9CA6), fontSize = 11.sp)
                    Text(
                        text = "${bitrateSettings.customMbps} Mbps",
                        color = Color(0xFFE8B84B),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Slider(
                    value = bitrateSettings.customMbps.toFloat(),
                    onValueChange = { v ->
                        val stepped = ((v / 5f).roundToInt() * 5).coerceIn(10, 150)
                        if (stepped != bitrateSettings.customMbps) {
                            bitrateSettings.onSetCustomMbps(stepped)
                        }
                    },
                    valueRange = 10f..150f,
                    steps = 27,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFE8B84B),
                        activeTrackColor = Color(0xFFE8B84B),
                        inactiveTrackColor = Color(0xFF282830)
                    ),
                    modifier = Modifier.height(28.dp)
                )
            }
        }
        val codecDesc = if (bitrateSettings.codecFormat == VideoCodecFormat.HEVC) {
            "Hardware HEVC (H.265 Main · same as stock camera)"
        } else {
            "Hardware AVC (H.264 High · wide compatibility)"
        }
        val rcMode = if (effectiveMbps >= 24) "CBR true high bitrate" else "VBR"
        Text(
            text = "$codecDesc · $rcMode + 192kbps audio · target ${effectiveMbps} Mbps (device hardware limit ${bitrateSettings.maxHardwareMbps} Mbps)",
            color = Color(0xFF7A7A82),
            fontSize = 10.sp
        )
    }
}

/**
 * Compact 60dp Optical Tilt-Shift Miniature ("Tilt · Miniature") Control Strip.
 */
@Composable
fun TiltShiftControlBar(
    mode: TiltShiftMode,
    center: Float,
    bandWidth: Float,
    blur: Float,
    onSelectMode: (TiltShiftMode) -> Unit,
    onSetCenter: (Float) -> Unit,
    onSetBandWidth: (Float) -> Unit,
    onSetBlur: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var activeParam by remember { mutableIntStateOf(0) } // 0=position, 1=range, 2=blur

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                TiltShiftMode.entries.forEach { m ->
                    val sel = mode == m
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when {
                                    sel && m != TiltShiftMode.OFF -> Color(0xFFE8B84B)
                                    sel -> Color(0xFFF2F2F4)
                                    else -> Color(0xFF18181C)
                                }
                            )
                            .border(
                                0.6.dp,
                                if (sel) Color.Transparent else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectMode(m)
                            }
                            .padding(horizontal = 9.dp, vertical = 3.5.dp)
                    ) {
                        Text(
                            text = if (m == TiltShiftMode.OFF) "Off" else m.label.removeSuffix("Tilt").removeSuffix("Focus"),
                            color = if (sel) Color.Black else Color(0xFFD0D0D6),
                            fontSize = 10.5.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            if (mode != TiltShiftMode.OFF) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val labels = listOf("Position", "Range", "Blur")
                    labels.forEachIndexed { idx, lbl ->
                        val sel = activeParam == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (sel) Color(0xFF28241A) else Color(0xFF161619))
                                .border(
                                    0.6.dp,
                                    if (sel) Color(0xFFE8B84B).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.10f),
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    activeParam = idx
                                }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = lbl,
                                color = if (sel) Color(0xFFE8B84B) else Color(0xFF9C9CA6),
                                fontSize = 10.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Miniature Tilt-Shift · Live Depth of Field",
                    color = Color(0xFF7A7A82),
                    fontSize = 10.5.sp
                )
            }
        }

        if (mode != TiltShiftMode.OFF) {
            val (curVal, valRange, valText) = when (activeParam) {
                0 -> Triple(center, 0.15f..0.85f, "${(center * 100f).roundToInt()}%")
                1 -> Triple(bandWidth, 0.08f..0.42f, "${(bandWidth * 100f).roundToInt()}%")
                else -> Triple(blur, 0.25f..1.0f, "${(blur * 100f).roundToInt()}%")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Slider(
                    value = curVal,
                    onValueChange = { v ->
                        when (activeParam) {
                            0 -> onSetCenter(v)
                            1 -> onSetBandWidth(v)
                            else -> onSetBlur(v)
                        }
                    },
                    valueRange = valRange,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFE8B84B),
                        activeTrackColor = Color(0xFFE8B84B),
                        inactiveTrackColor = Color(0xFF282830)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                )
                Text(
                    text = valText,
                    color = Color(0xFFE8B84B),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
