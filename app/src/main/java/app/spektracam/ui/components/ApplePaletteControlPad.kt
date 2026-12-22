// SpektraCam - 1:1 Apple iPhone 16/17 Photographic Styles Control Pad ("Apple Palette")
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.model.AppleStylePreset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Iconic iPhone 16/17 3x3 Dotted-Square Photographic Styles icon for camera quick-bar.
 */
@Composable
fun ApplePaletteGlyphIcon(
    tint: Color,
    size: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val pad = this.size.minDimension * 0.14f
        val span = this.size.minDimension - pad * 2f
        val r = this.size.minDimension * 0.088f
        for (row in 0..2) {
            for (col in 0..2) {
                val cx = pad + span * (col / 2f)
                val cy = pad + span * (row / 2f)
                val alpha = if (row == 1 && col == 1) 1.0f else 0.82f
                drawCircle(
                    color = tint.copy(alpha = alpha),
                    radius = if (row == 1 && col == 1) r * 1.18f else r,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

/**
 * 1:1 Faithful Recreation of Apple iPhone 16/17 Photographic Styles Control Pad ("Apple Palette"):
 * - Horizontal swipeable Undertones (Cool Rose / Neutral / Rose Gold / Gold / Amber) & Moods (Vivid / Natural / Bright / Dramatic / Quiet / Cozy / Ethereal / Soft B&W / Punchy B&W)
 * - Dynamic proximity 2D Dotted-Matrix Touch Pad: X = Color (-100..+100), Y = Tone (-100..+100)
 * - Bottom horizontal Apple Palette intensity scrubber (Palette 0..100)
 * - Live numeric readout + 1-tap Reset button + magnetic center-axis haptic detent!
 */
@Composable
fun ApplePaletteControlPad(
    preset: AppleStylePreset,
    tone: Float,       // -1..+1 (Y-axis)
    color: Float,      // -1..+1 (X-axis)
    palette: Float,    // 0..1 (bottom bar)
    onSelectPreset: (AppleStylePreset) -> Unit,
    onUpdateToneColor: (tone: Float, color: Float) -> Unit,
    onUpdatePalette: (Float) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val appleYellow = Color(0xFFFFD60A)
    val isModified = preset != AppleStylePreset.STANDARD || abs(tone) > 0.01f || abs(color) > 0.01f

    val toneInt = (tone.coerceIn(-1f, 1f) * 100f).roundToInt()
    val colorInt = (color.coerceIn(-1f, 1f) * 100f).roundToInt()
    val paletteInt = (palette.coerceIn(0f, 1f) * 100f).roundToInt()

    val presets = remember { AppleStylePreset.entries }
    val rowState = rememberLazyListState()
    LaunchedEffect(preset) {
        val idx = presets.indexOf(preset)
        if (idx >= 0) {
            runCatching { rowState.animateScrollToItem((idx - 1).coerceAtLeast(0)) }
        }
    }

    val onUpdateToneColorRef by rememberUpdatedState(onUpdateToneColor)
    val onUpdatePaletteRef by rememberUpdatedState(onUpdatePalette)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xEB0E0E11))
            .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        // 1) Top Header: Active Style Name + Live Apple Coordinate Readout + Reset & Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(preset.swatchHex))
                )
                Text(
                    text = preset.label,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = "Tone ${if (toneInt > 0)"+$toneInt" else "$toneInt"}  Color ${if (colorInt > 0)"+$colorInt" else "$colorInt"}  Palette $paletteInt",
                    color = if (isModified) appleYellow.copy(alpha = 0.92f) else Color(0xFF8E8E93),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isModified) Color(0xFF26262A) else Color(0xFF17171A))
                        .border(
                            0.6.dp,
                            if (isModified) appleYellow.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f),
                            CircleShape
                        )
                        .clickable(enabled = isModified) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReset()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Palette",
                        tint = if (isModified) appleYellow else Color(0xFF5A5A60),
                        modifier = Modifier.size(14.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF222226))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClose()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Collapse Palette",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // 2) Horizontal Apple Undertones & Moods Preset Strip
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(presets, key = { it.name }) { item ->
                val selected = item == preset
                Row(
                    modifier = Modifier
                        .height(27.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) appleYellow.copy(alpha = 0.18f) else Color(0xFF19191D)
                        )
                        .border(
                            width = if (selected) 1.dp else 0.5.dp,
                            color = if (selected) appleYellow else Color.White.copy(alpha = 0.11f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectPreset(item)
                        }
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(item.swatchHex))
                            .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    )
                    Text(
                        text = item.label,
                        color = if (selected) appleYellow else Color.White.copy(alpha = 0.84f),
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        // 3) 1:1 Apple 2D Dynamic Proximity Dotted-Matrix Control Pad (X = Color, Y = Tone)
        var lastSnapToneZero by remember { mutableFloatStateOf(tone) }
        var lastSnapColorZero by remember { mutableFloatStateOf(color) }
        val padHeight = if (compact) 118.dp else 138.dp
        val swatchColor = Color(preset.swatchHex)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(padHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131317))
                .border(0.7.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun emitAt(pos: Offset) {
                            val padPx = 18f
                            val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            var nx = (((pos.x - padPx) / usableW) * 2f - 1f).coerceIn(-1f, 1f)
                            var ny = (1f - ((pos.y - padPx) / usableH) * 2f).coerceIn(-1f, 1f)
                            // Gentle magnetic snap to exact 0 center crosshair like iPhone 16!
                            if (abs(nx) < 0.045f) {
                                nx = 0f
                                if (abs(lastSnapColorZero) >= 0.045f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (abs(ny) < 0.045f) {
                                ny = 0f
                                if (abs(lastSnapToneZero) >= 0.045f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            lastSnapColorZero = nx
                            lastSnapToneZero = ny
                            onUpdateToneColorRef(ny, nx)
                        }
                        down.consume()
                        emitAt(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            emitAt(change.position)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padPx = 18.dp.toPx()
                val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)

                val thumbX = padPx + ((color.coerceIn(-1f, 1f) + 1f) * 0.5f) * usableW
                val thumbY = padPx + ((1f - tone.coerceIn(-1f, 1f)) * 0.5f) * usableH
                val thumbCenter = Offset(thumbX, thumbY)

                // Ambient Apple radial glow tracking the thumb color/tone position
                val glowTint = if (preset == AppleStylePreset.STANDARD) appleYellow else swatchColor
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowTint.copy(alpha = 0.24f),
                            glowTint.copy(alpha = 0.07f),
                            Color.Transparent
                        ),
                        center = thumbCenter,
                        radius = size.minDimension * 0.62f
                    ),
                    radius = size.minDimension * 0.62f,
                    center = thumbCenter
                )

                // 11 x 9 Dynamic Proximity Dot Matrix (exact iPhone 16 Control Pad look!)
                val cols = 11
                val rows = 9
                val proxRadius = 48.dp.toPx()
                val baseDotR = 1.45.dp.toPx()
                for (rIdx in 0 until rows) {
                    val py = padPx + (rIdx / (rows - 1f)) * usableH
                    val isMidRow = rIdx == rows / 2
                    for (cIdx in 0 until cols) {
                        val px = padPx + (cIdx / (cols - 1f)) * usableW
                        val isMidCol = cIdx == cols / 2
                        val dist = hypot(px - thumbX, py - thumbY)
                        val prox = (1f - (dist / proxRadius)).coerceIn(0f, 1f)
                        val proxEase = prox * prox
                        val dotR = baseDotR * (1f + proxEase * 0.85f + if (isMidRow && isMidCol) 0.45f else 0f)
                        val dotAlpha = when {
                            isMidRow && isMidCol -> (0.68f + proxEase * 0.32f).coerceAtMost(1f)
                            isMidRow || isMidCol -> (0.34f + proxEase * 0.55f).coerceAtMost(0.95f)
                            else -> (0.20f + proxEase * 0.68f).coerceAtMost(0.92f)
                        }
                        val dotColor = if (proxEase > 0.35f && isModified) {
                            Color(
                                red = 1f,
                                green = 1f - proxEase * 0.12f,
                                blue = 1f - proxEase * 0.45f,
                                alpha = dotAlpha
                            )
                        } else {
                            Color.White.copy(alpha = dotAlpha)
                        }
                        drawCircle(
                            color = dotColor,
                            radius = dotR,
                            center = Offset(px, py)
                        )
                    }
                }

                // Subtle center origin ring at (0, 0)
                val origin = Offset(padPx + usableW * 0.5f, padPx + usableH * 0.5f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.28f),
                    radius = 5.dp.toPx(),
                    center = origin,
                    style = Stroke(width = 0.9.dp.toPx())
                )

                // Apple Control Pad Reticle (crisp white ring + frosted center lens)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = 12.dp.toPx(),
                    center = thumbCenter
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f),
                    radius = 10.dp.toPx(),
                    center = thumbCenter
                )
                drawCircle(
                    color = if (isModified) Color.White else Color.White.copy(alpha = 0.90f),
                    radius = 10.dp.toPx(),
                    center = thumbCenter,
                    style = Stroke(width = 2.3.dp.toPx())
                )
                drawCircle(
                    color = if (isModified) appleYellow else Color.White,
                    radius = 2.4.dp.toPx(),
                    center = thumbCenter
                )
            }

            // Minimal Apple Axis Micro-Labels
            Text(
                text = "Tone +",
                color = Color.White.copy(alpha = 0.36f),
                fontSize = 8.5.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 3.dp)
            )
            Text(
                text = "Tone -",
                color = Color.White.copy(alpha = 0.36f),
                fontSize = 8.5.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
            )
            Text(
                text = "Color -",
                color = Color.White.copy(alpha = 0.36f),
                fontSize = 8.5.sp,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp)
            )
            Text(
                text = "Color +",
                color = Color.White.copy(alpha = 0.36f),
                fontSize = 8.5.sp,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)
            )
        }

        // 4) Bottom Apple Horizontal Palette Scrubber Bar (Palette 0..100)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Palette",
                color = Color(0xFFB5B5BC),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1A1A1F))
                    .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun emitSlider(x: Float) {
                                val frac = (x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                onUpdatePaletteRef(frac)
                            }
                            down.consume()
                            emitSlider(down.position.x)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                emitSlider(change.position.x)
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pVal = palette.coerceIn(0f, 1f)
                    val fillW = size.width * pVal
                    if (fillW > 2f) {
                        drawRoundRect(
                            color = if (preset != AppleStylePreset.STANDARD) appleYellow.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.22f),
                            topLeft = Offset.Zero,
                            size = Size(fillW, size.height),
                            cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                        )
                    }
                    // Engraved iOS tick marks
                    val ticks = 21
                    val pad = 10.dp.toPx()
                    val span = (size.width - pad * 2f).coerceAtLeast(1f)
                    for (t in 0 until ticks) {
                        val x = pad + (t / (ticks - 1f)) * span
                        val major = (t % 5 == 0)
                        val tickH = if (major) size.height * 0.44f else size.height * 0.26f
                        val activeTick = x <= fillW
                        drawLine(
                            color = if (activeTick) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.22f),
                            start = Offset(x, (size.height - tickH) * 0.5f),
                            end = Offset(x, (size.height + tickH) * 0.5f),
                            strokeWidth = if (major) 1.3.dp.toPx() else 0.9.dp.toPx()
                        )
                    }
                    // Crisp thumb bar
                    val handleX = fillW.coerceIn(8.dp.toPx(), (size.width - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
                    drawRoundRect(
                        color = if (preset != AppleStylePreset.STANDARD) appleYellow else Color.White,
                        topLeft = Offset(handleX - 2.dp.toPx(), 4.dp.toPx()),
                        size = Size(4.dp.toPx(), size.height - 8.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }
            }
            Text(
                text = "$paletteInt",
                color = if (preset != AppleStylePreset.STANDARD) appleYellow else Color(0xFF8E8E93),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(26.dp)
            )
        }
    }
}

/**
 * 1:1 Apple iOS 26 Dedicated Liquid Glass Photographic Styles Components ("Apple-exclusive Liquid Glass Palette"):
 *
 * - Replaces normal camera chrome cleanly with silky spring transitions (ZERO background button bleed!)
 * - Automatically adapts layout to EVERY FilmGate (4:3, 3:2, 6x7, HALF, 1:1, and 65:24 XPan) so
 *   panoramic / square frames NEVER crowd or overlap pills!
 * - Spring-animated orb & slider gliding on preset switch / reset + tactile press bounce!
 */
@Composable
private fun rememberLiquidGlassRimBrush(): Brush = remember {
    Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.44f),
            Color.White.copy(alpha = 0.12f),
            Color.White.copy(alpha = 0.28f)
        )
    )
}

@Composable
fun AppleLiquidGlassReadoutCapsule(
    preset: AppleStylePreset,
    tone: Float,
    color: Float,
    palette: Float,
    modifier: Modifier = Modifier
) {
    val glassRimBrush = rememberLiquidGlassRimBrush()
    val toneInt = (tone.coerceIn(-1f, 1f) * 100f).roundToInt()
    val colorInt = (color.coerceIn(-1f, 1f) * 100f).roundToInt()
    val paletteInt = (palette.coerceIn(0f, 1f) * 100f).roundToInt()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xC820222A), Color(0xDC101116))
                )
            )
            .border(0.85.dp, glassRimBrush, RoundedCornerShape(999.dp))
            .padding(horizontal = 15.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LiquidReadoutPair("Tone", toneInt, active = abs(toneInt) > 0)
        LiquidReadoutPair("Color", colorInt, active = abs(colorInt) > 0)
        LiquidReadoutPair("Palette", paletteInt, active = paletteInt > 0, signed = false)
    }
}

/**
 * Dedicated Portrait Top Bar ABOVE viewfinder (symmetric: [Gate] — [Tone Color Palette] — [:::]).
 * Lets users also switch aspect ratios directly inside Palette Mode with fluid spring morphing!
 */
@Composable
fun AppleLiquidGlassTopHeader(
    preset: AppleStylePreset,
    tone: Float,
    color: Float,
    palette: Float,
    gateLabel: String = "",
    onCycleGate: (() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val glassRimBrush = rememberLiquidGlassRimBrush()
    val closeInteraction = remember { MutableInteractionSource() }
    val closePressed by closeInteraction.collectIsPressedAsState()
    val closeScale by animateFloatAsState(
        targetValue = if (closePressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "paletteTopCloseScale"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (gateLabel.isNotBlank() && onCycleGate != null) {
            val gateInteraction = remember { MutableInteractionSource() }
            val gatePressed by gateInteraction.collectIsPressedAsState()
            val gateScale by animateFloatAsState(
                targetValue = if (gatePressed) 0.88f else 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
                label = "paletteGateScale"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .height(30.dp)
                    .graphicsLayer { scaleX = gateScale; scaleY = gateScale }
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1A1B22))
                    .border(0.7.dp, glassRimBrush, RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = gateInteraction,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCycleGate()
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = gateLabel,
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        AppleLiquidGlassReadoutCapsule(
            preset = preset,
            tone = tone,
            color = color,
            palette = palette,
            modifier = Modifier.align(Alignment.Center)
        )

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(32.dp)
                .graphicsLayer { scaleX = closeScale; scaleY = closeScale }
                .clip(CircleShape)
                .background(Color(0xFF1A1B22))
                .border(0.75.dp, glassRimBrush, CircleShape)
                .clickable(
                    interactionSource = closeInteraction,
                    indication = null
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClose()
                },
            contentAlignment = Alignment.Center
        ) {
            ApplePaletteGlyphIcon(tint = Color.White, size = 15.dp)
        }
    }
}

@Composable
private fun AppleLiquidGlassPresetRow(
    preset: AppleStylePreset,
    onSelectPreset: (AppleStylePreset) -> Unit,
    horizontalPadding: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val presets = remember { AppleStylePreset.entries }
    val rowState = rememberLazyListState()
    LaunchedEffect(preset) {
        val idx = presets.indexOf(preset)
        if (idx >= 0) {
            runCatching { rowState.animateScrollToItem((idx - 1).coerceAtLeast(0)) }
        }
    }
    LazyRow(
        state = rowState,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        contentPadding = PaddingValues(horizontal = horizontalPadding),
        modifier = modifier.fillMaxWidth()
    ) {
        items(presets, key = { it.name }) { item ->
            val sel = item == preset
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = when {
                    pressed -> 0.91f
                    sel -> 1.03f
                    else -> 1.0f
                },
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 620f),
                label = "presetPillScale"
            )
            val borderCol by animateColorAsState(
                targetValue = if (sel) Color.White.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.18f),
                animationSpec = tween(180),
                label = "presetPillBorder"
            )
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (sel) {
                            Brush.verticalGradient(listOf(Color(0xE62E303A), Color(0xF0181A20)))
                        } else {
                            Brush.verticalGradient(listOf(Color(0x9C181A20), Color(0xB2101116)))
                        }
                    )
                    .border(
                        width = if (sel) 1.dp else 0.6.dp,
                        color = borderCol,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectPreset(item)
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(item.swatchHex))
                        .border(0.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                )
                Text(
                    text = item.label,
                    color = if (sel) Color.White else Color.White.copy(alpha = 0.78f),
                    fontSize = 11.5.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

/**
 * Fully Gate-Adaptive Portrait Palette Viewfinder HUD:
 * - Tall gates (3:4 FULL, 2:3 135, 6x7, HALF): exact Apple iPhone layout neatly INSIDE the rounded frame.
 * - Square gate (1:1): group pill glides ABOVE frame; presets sit at bottom edge; gallery+shutter rest in lower matte.
 * - Panoramic / short wide gate (65:24 XPan): group pill glides ABOVE frame; presets + gallery + shutter glide BELOW
 *   frame in the spacious dark matte so the cinematic XPan strip stays 100% unobstructed with ZERO overlapping!
 */
@Composable
fun AppleLiquidGlassViewfinderHud(
    preset: AppleStylePreset,
    stageHeightDp: Dp,
    frameWidthDp: Dp,
    frameHeightDp: Dp,
    onSelectPreset: (AppleStylePreset) -> Unit,
    onCapture: () -> Unit,
    galleryThumbContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val marginDp = ((stageHeightDp - frameHeightDp) * 0.5f).coerceAtLeast(0.dp)
    val placeGroupAboveFrame = frameHeightDp < 395.dp && marginDp >= 40.dp
    val placeAllBottomOutside = frameHeightDp < 305.dp && marginDp >= 104.dp
    val placeSplitSquare = !placeAllBottomOutside && frameHeightDp < 395.dp && marginDp >= 64.dp

    val targetTopGroupY = if (placeGroupAboveFrame) {
        (marginDp - 34.dp).coerceAtLeast(6.dp)
    } else {
        marginDp + 12.dp
    }
    val animTopGroupY by animateDpAsState(
        targetValue = targetTopGroupY,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "hudTopGroupY"
    )

    val targetBottomBlockPad = when {
        placeAllBottomOutside -> ((marginDp - 116.dp) * 0.5f).coerceAtLeast(10.dp)
        placeSplitSquare -> ((marginDp - 56.dp) * 0.5f).coerceAtLeast(6.dp)
        else -> marginDp // Flush with the exact bottom edge of the rounded viewfinder — zero bright gap strip!
    }
    val animBottomBlockPad by animateDpAsState(
        targetValue = targetBottomBlockPad,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "hudBottomBlockPad"
    )

    val targetPresetStripBottom = if (placeSplitSquare) {
        marginDp + 10.dp
    } else {
        0.dp
    }
    val animSplitPresetBottom by animateDpAsState(
        targetValue = targetPresetStripBottom,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "hudSplitPresetBottom"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 1) Floating group pill ("Base Tone" / "Mood" / "Standard") — glides smoothly above frame on 1:1 & 65:24 XPan!
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = animTopGroupY)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xA4121318))
                .border(0.6.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                .padding(horizontal = 11.dp, vertical = 3.dp)
        ) {
            Text(
                text = if (preset == AppleStylePreset.STANDARD) "Standard Style" else "${preset.group} · ${preset.label}",
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // 2) Gate-Adaptive Bottom Preset Strip + Circular Gallery Thumb + Live White Shutter
        if (placeSplitSquare) {
            // 1:1 Square Mode: presets cleanly at bottom inside of square; shutter & gallery cleanly in lower black matte!
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(frameWidthDp)
                    .padding(bottom = animSplitPresetBottom)
            ) {
                AppleLiquidGlassPresetRow(
                    preset = preset,
                    onSelectPreset = onSelectPreset,
                    horizontalPadding = 10.dp
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(frameWidthDp)
                    .padding(bottom = animBottomBlockPad, start = 18.dp, end = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.align(Alignment.CenterStart)) {
                    galleryThumbContent()
                }
                AppleLiquidWhiteShutterButton(
                    size = 54.dp,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCapture()
                    },
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        } else {
            val useOverlayScrim = !placeAllBottomOutside
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(frameWidthDp)
                    .padding(bottom = animBottomBlockPad)
                    .then(
                        if (useOverlayScrim) {
                            Modifier
                                .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.34f),
                                            Color.Black.copy(alpha = 0.68f)
                                        )
                                    )
                                )
                                .padding(top = 18.dp, bottom = 14.dp)
                        } else {
                            Modifier
                        }
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (placeAllBottomOutside) 14.dp else 11.dp)
            ) {
                AppleLiquidGlassPresetRow(
                    preset = preset,
                    onSelectPreset = onSelectPreset,
                    horizontalPadding = 10.dp
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.align(Alignment.CenterStart)) {
                        galleryThumbContent()
                    }
                    AppleLiquidWhiteShutterButton(
                        size = if (placeAllBottomOutside) 58.dp else 60.dp,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCapture()
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

/**
 * Fully Gate-Adaptive Landscape Palette Viewfinder HUD:
 * - On tall landscape frames (4:3, 3:2, 6x7, 1:1): readout + gate chip inside top, presets inside bottom.
 * - On panoramic 65:24 XPan frames: readout floats cleanly ABOVE frame and presets float cleanly BELOW frame!
 */
@Composable
fun AppleLiquidGlassLandscapeViewfinderHud(
    preset: AppleStylePreset,
    tone: Float,
    color: Float,
    palette: Float,
    gateLabel: String,
    stageHeightDp: Dp,
    frameWidthDp: Dp,
    frameHeightDp: Dp,
    onCycleGate: () -> Unit,
    onSelectPreset: (AppleStylePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val marginDp = ((stageHeightDp - frameHeightDp) * 0.5f).coerceAtLeast(0.dp)
    val placeOutside = frameHeightDp < 235.dp && marginDp >= 42.dp

    val topPad by animateDpAsState(
        targetValue = if (placeOutside) ((marginDp - 34.dp) * 0.5f).coerceAtLeast(4.dp) else (marginDp + 8.dp),
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "landHudTopPad"
    )
    val bottomPad by animateDpAsState(
        targetValue = if (placeOutside) ((marginDp - 32.dp) * 0.5f).coerceAtLeast(4.dp) else marginDp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "landHudBotPad"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xB2121318))
                    .border(0.6.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(999.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCycleGate()
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = gateLabel,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            AppleLiquidGlassReadoutCapsule(
                preset = preset,
                tone = tone,
                color = color,
                palette = palette
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xA4121318))
                    .border(0.6.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (preset == AppleStylePreset.STANDARD) "Standard" else preset.group,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(frameWidthDp)
                .padding(bottom = bottomPad)
                .then(
                    if (!placeOutside) {
                        Modifier
                            .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                                )
                            )
                            .padding(top = 12.dp, bottom = 9.dp)
                    } else Modifier
                )
        ) {
            AppleLiquidGlassPresetRow(
                preset = preset,
                onSelectPreset = onSelectPreset,
                horizontalPadding = 10.dp
            )
        }
    }
}

@Composable
private fun AppleLiquidWhiteShutterButton(
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 700f),
        label = "paletteShutterScale"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.28f))
            .border(2.5.dp, Color.White.copy(alpha = 0.94f), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(4.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
private fun AppleLiquidCircleActionBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    size: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val glassRimBrush = rememberLiquidGlassRimBrush()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = 700f),
        label = "paletteCircleBtnScale"
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = if (enabled) {
                        listOf(Color(0xC02A2C34), Color(0xD416171E))
                    } else {
                        listOf(Color(0x781B1C22), Color(0x88101116))
                    }
                )
            )
            .border(
                0.9.dp,
                if (enabled) glassRimBrush else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.08f))),
                CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (enabled) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.34f),
            modifier = Modifier.size(size * 0.44f)
        )
    }
}

@Composable
private fun AppleLiquidGlassSquarePad(
    preset: AppleStylePreset,
    tone: Float,
    color: Float,
    padSize: Dp,
    onUpdateToneColor: (tone: Float, color: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val appleYellow = Color(0xFFFFD60A)
    val swatchColor by animateColorAsState(
        targetValue = Color(preset.swatchHex),
        animationSpec = tween(260),
        label = "padSwatchCol"
    )
    val glassRimBrush = rememberLiquidGlassRimBrush()
    val onUpdateToneColorRef by rememberUpdatedState(onUpdateToneColor)
    var lastSnapToneZero by remember { mutableFloatStateOf(tone) }
    var lastSnapColorZero by remember { mutableFloatStateOf(color) }
    var isTouching by remember { mutableStateOf(false) }

    // Silky spring glide when switching presets or resetting; 0ms direct tracking while dragging!
    val springTone by animateFloatAsState(
        targetValue = tone.coerceIn(-1f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "padToneGlide"
    )
    val springColor by animateFloatAsState(
        targetValue = color.coerceIn(-1f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "padColorGlide"
    )
    val touchBoost by animateFloatAsState(
        targetValue = if (isTouching) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
        label = "padTouchBoost"
    )
    val dispTone = if (isTouching) tone.coerceIn(-1f, 1f) else springTone
    val dispColor = if (isTouching) color.coerceIn(-1f, 1f) else springColor

    Box(
        modifier = modifier
            .size(padSize)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        swatchColor.copy(alpha = if (preset == AppleStylePreset.STANDARD) 0.24f else 0.40f),
                        Color(0xC2181920),
                        Color(0xD8111217)
                    )
                )
            )
            .border(1.1.dp, glassRimBrush, RoundedCornerShape(24.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isTouching = true
                    fun emitAt(pos: Offset) {
                        val padPx = 15f
                        val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                        var nx = (((pos.x - padPx) / usableW) * 2f - 1f).coerceIn(-1f, 1f)
                        var ny = (1f - ((pos.y - padPx) / usableH) * 2f).coerceIn(-1f, 1f)
                        if (abs(nx) < 0.055f) {
                            nx = 0f
                            if (abs(lastSnapColorZero) >= 0.055f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        if (abs(ny) < 0.055f) {
                            ny = 0f
                            if (abs(lastSnapToneZero) >= 0.055f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        lastSnapColorZero = nx
                        lastSnapToneZero = ny
                        onUpdateToneColorRef(ny, nx)
                    }
                    down.consume()
                    emitAt(down.position)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            emitAt(change.position)
                        }
                    } finally {
                        isTouching = false
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 14.dp.toPx()
            val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)

            val thumbX = padPx + ((dispColor + 1f) * 0.5f) * usableW
            val thumbY = padPx + ((1f - dispTone) * 0.5f) * usableH
            val thumbCenter = Offset(thumbX, thumbY)

            // Upper specular reflection wash
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color.White.copy(alpha = 0.03f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = size.height * 0.45f
                ),
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
            )

            // Ambient luminous color glow following thumb (expands gently on finger touch!)
            val glowTint = if (preset == AppleStylePreset.STANDARD) appleYellow else swatchColor
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowTint.copy(alpha = 0.34f + touchBoost * 0.14f),
                        glowTint.copy(alpha = 0.10f + touchBoost * 0.05f),
                        Color.Transparent
                    ),
                    center = thumbCenter,
                    radius = size.minDimension * (0.62f + touchBoost * 0.10f)
                ),
                radius = size.minDimension * (0.62f + touchBoost * 0.10f),
                center = thumbCenter
            )

            // 9 x 9 Liquid Glass Dot Matrix with iPhone 16 illuminated crosshair projection lines
            val gridN = 9
            val baseDotR = 1.35.dp.toPx()
            val proxRadius = 36.dp.toPx()
            val stepPx = usableW / (gridN - 1f)
            for (rIdx in 0 until gridN) {
                val py = padPx + (rIdx / (gridN - 1f)) * usableH
                val isCenterR = rIdx == gridN / 2
                val onThumbRow = abs(py - thumbY) < stepPx * 0.55f
                for (cIdx in 0 until gridN) {
                    val px = padPx + (cIdx / (gridN - 1f)) * usableW
                    val isCenterC = cIdx == gridN / 2
                    val onThumbCol = abs(px - thumbX) < stepPx * 0.55f
                    val dist = hypot(px - thumbX, py - thumbY)
                    val prox = (1f - (dist / proxRadius)).coerceIn(0f, 1f)
                    val proxEase = prox * prox
                    val dotR = baseDotR * (1f + proxEase * 0.55f + (if (onThumbRow || onThumbCol) 0.22f else 0f))
                    val dotAlpha = when {
                        isCenterR && isCenterC -> 0.85f
                        onThumbRow || onThumbCol -> (0.56f + proxEase * 0.42f).coerceAtMost(0.98f)
                        else -> (0.28f + proxEase * 0.55f).coerceAtMost(0.90f)
                    }
                    drawCircle(
                        color = Color.White.copy(alpha = dotAlpha),
                        radius = dotR,
                        center = Offset(px, py)
                    )
                }
            }

            // Center origin micro-ring
            val origin = Offset(padPx + usableW * 0.5f, padPx + usableH * 0.5f)
            drawCircle(
                color = Color.White.copy(alpha = 0.42f),
                radius = 3.2.dp.toPx(),
                center = origin,
                style = Stroke(width = 0.85.dp.toPx())
            )

            // Pure White Apple Floating Thumb Orb (expands crisply on active drag)
            val orbR = (6.5f + touchBoost * 1.7f).dp.toPx()
            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = orbR + 2.dp.toPx(),
                center = thumbCenter
            )
            drawCircle(
                color = Color.White,
                radius = orbR,
                center = thumbCenter
            )
        }
    }
}

@Composable
private fun AppleLiquidGlassPaletteSlider(
    preset: AppleStylePreset,
    palette: Float,
    width: Dp,
    height: Dp = 24.dp,
    onUpdatePalette: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchColor by animateColorAsState(
        targetValue = Color(preset.swatchHex),
        animationSpec = tween(260),
        label = "sliderSwatchCol"
    )
    val glassRimBrush = rememberLiquidGlassRimBrush()
    val onUpdatePaletteRef by rememberUpdatedState(onUpdatePalette)
    var isTouching by remember { mutableStateOf(false) }

    val springPalette by animateFloatAsState(
        targetValue = palette.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "sliderPaletteGlide"
    )
    val touchScale by animateFloatAsState(
        targetValue = if (isTouching) 1.15f else 1.0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 620f),
        label = "sliderKnobTouch"
    )
    val dispPalette = if (isTouching) palette.coerceIn(0f, 1f) else springPalette

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(Color(0xA4363C4A), swatchColor.copy(alpha = 0.68f))
                )
            )
            .border(0.95.dp, glassRimBrush, RoundedCornerShape(999.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isTouching = true
                    fun emitSlider(x: Float) {
                        val pad = 11f
                        val span = (size.width - pad * 2f).coerceAtLeast(1f)
                        val frac = ((x - pad) / span).coerceIn(0f, 1f)
                        onUpdatePaletteRef(frac)
                    }
                    down.consume()
                    emitSlider(down.position.x)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            emitSlider(change.position.x)
                        }
                    } finally {
                        isTouching = false
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseKnobR = (size.height * 0.355f).coerceAtLeast(6f)
            val knobR = baseKnobR * touchScale
            val margin = baseKnobR + 2.5.dp.toPx()
            val cx = margin + dispPalette * (size.width - margin * 2f).coerceAtLeast(1f)
            val cy = size.height * 0.5f
            // Active luminous fill trailing the thumb
            if (dispPalette > 0.02f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset.Zero,
                    size = Size(cx + knobR * 0.4f, size.height),
                    cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                )
            }
            drawCircle(
                color = Color.Black.copy(alpha = 0.32f),
                radius = knobR + 1.2.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White,
                radius = knobR,
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Dedicated SOLID Dark Portrait Bottom Deck for Apple Palette Mode:
 * Replaces Quick Bar + Control Slot + Shutter Dock + Mode Bar completely so ZERO background buttons bleed through!
 */
@Composable
fun AppleLiquidGlassBottomDeck(
    preset: AppleStylePreset,
    tone: Float,
    color: Float,
    palette: Float,
    onUpdateToneColor: (tone: Float, color: Float) -> Unit,
    onUpdatePalette: (Float) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isModified = preset != AppleStylePreset.STANDARD || abs(tone) > 0.01f || abs(color) > 0.01f || palette > 0.01f
    val paletteInt = (palette.coerceIn(0f, 1f) * 100f).roundToInt()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppleLiquidCircleActionBtn(
                icon = Icons.Default.Close,
                desc = "Close Palette",
                size = 48.dp,
                enabled = true,
                onClick = onClose
            )

            AppleLiquidGlassSquarePad(
                preset = preset,
                tone = tone,
                color = color,
                padSize = 138.dp,
                onUpdateToneColor = onUpdateToneColor
            )

            AppleLiquidCircleActionBtn(
                icon = Icons.Default.Refresh,
                desc = "Reset Palette",
                size = 48.dp,
                enabled = isModified,
                onClick = onReset
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppleLiquidGlassPaletteSlider(
                preset = preset,
                palette = palette,
                width = 144.dp,
                height = 24.dp,
                onUpdatePalette = onUpdatePalette
            )
            Text(
                text = if (preset == AppleStylePreset.STANDARD) {
                    if (paletteInt > 0) "Palette · look intensity $paletteInt%" else "Palette · drag to adjust style and texture intensity"
                } else {
                    "Palette · ${preset.label} intensity $paletteInt%"
                },
                color = Color.White.copy(alpha = 0.52f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal
            )
        }
    }
}

/**
 * Dedicated SOLID Dark Landscape Right-Side Deck for Apple Palette Mode:
 * Keeps the viewfinder huge & full-height on the left while giving full tactile control on the right!
 */
@Composable
fun AppleLiquidGlassLandscapeDeck(
    preset: AppleStylePreset,
    tone: Float,
    color: Float,
    palette: Float,
    onUpdateToneColor: (tone: Float, color: Float) -> Unit,
    onUpdatePalette: (Float) -> Unit,
    onReset: () -> Unit,
    onCapture: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isModified = preset != AppleStylePreset.STANDARD || abs(tone) > 0.01f || abs(color) > 0.01f || palette > 0.01f
    val paletteInt = (palette.coerceIn(0f, 1f) * 100f).roundToInt()

    Column(
        modifier = modifier
            .width(204.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        AppleLiquidGlassSquarePad(
            preset = preset,
            tone = tone,
            color = color,
            padSize = 124.dp,
            onUpdateToneColor = onUpdateToneColor
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            AppleLiquidGlassPaletteSlider(
                preset = preset,
                palette = palette,
                width = 128.dp,
                height = 22.dp,
                onUpdatePalette = onUpdatePalette
            )
            Text(
                text = if (preset == AppleStylePreset.STANDARD) "Texture intensity $paletteInt%" else "${preset.label} intensity $paletteInt%",
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 9.5.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppleLiquidCircleActionBtn(
                icon = Icons.Default.Close,
                desc = "Close Palette",
                size = 40.dp,
                enabled = true,
                onClick = onClose
            )

            AppleLiquidWhiteShutterButton(
                size = 52.dp,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCapture()
                }
            )

            AppleLiquidCircleActionBtn(
                icon = Icons.Default.Refresh,
                desc = "Reset Palette",
                size = 40.dp,
                enabled = isModified,
                onClick = onReset
            )
        }
    }
}

@Composable
private fun LiquidReadoutPair(
    label: String,
    value: Int,
    active: Boolean,
    signed: Boolean = true
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.62f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = if (signed && value > 0) "+$value" else "$value",
            color = if (active) Color.White else Color.White.copy(alpha = 0.78f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}
