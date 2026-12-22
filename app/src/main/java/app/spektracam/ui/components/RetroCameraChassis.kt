// SpektraCam - Classic Mechanical Rangefinder / SLR Retro Camera Chassis UI
// Inspired by Leica M6 / Fujifilm X100VI / Contax T2 — ZERO Viewfinder Shrinking!
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.model.FilmStock
import app.spektracam.model.ShootingMode

/**
 * Tactile Leica M6 / Contax T2 Vulcanite Leatherette & Brushed Titanium Chassis Backdrop.
 * Drawn purely in GPU Canvas behind the controls so Retro Mode looks unmistakably like a
 * real mechanical film camera WITHOUT shrinking the viewfinder by a single pixel!
 */
@Composable
fun RetroCameraChassisBackdrop(
    alpha: Float,
    modifier: Modifier = Modifier
) {
    if (alpha <= 0.01f) return
    Canvas(modifier = modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        val w = size.width
        val h = size.height
        val topPlateH = 108.dp.toPx()

        // 1) Brushed dark anodized titanium top plate (status bar + top deck)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF1E1F24),
                    Color(0xFF15161A),
                    Color(0xFF0E0E11)
                ),
                startY = 0f,
                endY = topPlateH
            ),
            size = Size(w, topPlateH)
        )
        // Subtle horizontal brushed-metal micro-grain across top plate
        var yLine = 4f
        while (yLine < topPlateH * 0.72f) {
            drawLine(
                color = Color.White.copy(alpha = 0.018f),
                start = Offset(0f, yLine),
                end = Offset(w, yLine),
                strokeWidth = 1f
            )
            yLine += 5f
        }

        // 2) Lower body vulcanite camera leatherette (bottom deck seamlessly under viewfinder)
        val deckTop = h * 0.62f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0E0E11),
                    Color(0xFF131317),
                    Color(0xFF0F0F12),
                    Color(0xFF0B0B0D)
                ),
                startY = deckTop,
                endY = h
            ),
            topLeft = Offset(0f, deckTop),
            size = Size(w, h - deckTop)
        )

        // Micro-pebbled camera leatherette grain (lightweight sparse procedural dots)
        val step = 11.dp.toPx()
        var gy = h * 0.69f
        var rowIdx = 0
        while (gy < h) {
            var gx = if (rowIdx % 2 == 0) 6f else 6f + step * 0.5f
            while (gx < w) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.022f),
                    radius = 1.35f,
                    center = Offset(gx, gy)
                )
                gx += step
            }
            gy += step * 0.85f
            rowIdx++
        }
    }
}

/**
 * Recessed Mechanical Film Frame Counter Window (Leica / Nikon FM2 orange-amber drum display).
 */
@Composable
fun RetroMechanicalFrameCounter(
    frameCounter: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFF070709))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(Color(0xFF3E4048), Color(0xFF1E1F24))),
                shape = RoundedCornerShape(7.dp)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(Color(0xFFD94032))
        )
        Text(
            text = "%02d".format(frameCounter),
            color = Color(0xFFF2A640),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = "/36",
            color = Color(0xFF74747C),
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

/**
 * Leica M6 / Contax T2 Recessed Back-Door Film Cassette Memo Window!
 * Shows the loaded 35mm roll's authentic film-box label peeking through a machined metal frame
 * right next to the Shutter Button — tap to pop out the Floating 35mm Canister Quick-Swap Tray
 * WITHOUT ever shrinking the camera viewfinder!
 */
@Composable
fun RetroFilmMemoWindowButton(
    activeStock: FilmStock?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val livery = remember(activeStock?.uid) {
        activeStock?.let { FilmLiveryRegistry.liveryFor(it) }
    }
    val bandColor = livery?.bandColor ?: Color(0xFFC84336)
    val accentStripe = livery?.accentStripe ?: Color(0xFFE6C88A)
    val shortCode = livery?.shortTitle?.ifBlank { livery.brandCode } ?: "35MM"
    val isoLabel = livery?.isoCode?.takeIf { it.isNotBlank() }?.let { "ISO $it" } ?: "35MM"
    val stockName = activeStock?.name ?: "Choose Film"
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "retroMemoScale"
    )

    Column(
        modifier = modifier
            .width(86.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Machined recessed aluminum memo-window frame
        Box(
            modifier = Modifier
                .width(74.dp)
                .height(42.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0A0A0D))
                .border(
                    width = 1.2.dp,
                    brush = Brush.verticalGradient(listOf(Color(0xFF4A4D56), Color(0xFF22232A))),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(3.dp)
        ) {
            // Film cassette label peeking behind dark sapphire window glass
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF19191E))
            ) {
                Box(
                    modifier = Modifier
                        .width(12.dp)
                        .fillMaxSize()
                        .background(bandColor)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = shortCode,
                        color = Color(0xFFF4F1E8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = isoLabel,
                            color = Color(0xFF9A9AA2),
                            fontSize = 7.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(accentStripe)
                        )
                    }
                }
            }
            // Subtle glass sheen reflection diagonal across the memo window
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent,
                            Color.Transparent
                        )
                    ),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                )
            }
        }
        Text(
            text = stockName,
            color = Color(0xFFE6C88A),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Tactile Machined Mechanical Shutter Release Button for Retro Mode:
 * - Brushed titanium knurled outer collar + recessed anodized bezel
 * - Leica-style crimson / brass soft-release concave metal plunger with concentric lathe rings
 * - Morphs cleanly for Video recording (glowing red stop square) & Live Photo (amber sweep ring)
 */
@Composable
fun RetroMechanicalShutterButton(
    shootingMode: ShootingMode,
    isCapturing: Boolean,
    isRecordingVideo: Boolean,
    isCapturingLivePhoto: Boolean,
    livePhotoProgress: Float,
    isDoubleExposureStep2: Boolean,
    size: Dp = 76.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 580f),
        label = "retroShutterScale"
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = !isCapturing && !isCapturingLivePhoto,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension * 0.5f
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)

            // Outer brushed metallic titanium collar
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFF565963),
                        Color(0xFF2B2D34),
                        Color(0xFF707480),
                        Color(0xFF2E3038),
                        Color(0xFF565963)
                    ),
                    center = center
                ),
                radius = r,
                center = center
            )

            // Recessed matte black anodized shutter barrel wall
            drawCircle(
                color = Color(0xFF121216),
                radius = r * 0.86f,
                center = center
            )

            // Live Photo golden sweep progress ring
            if (isCapturingLivePhoto) {
                drawArc(
                    color = Color(0xFFE8B84B),
                    startAngle = -90f,
                    sweepAngle = 360f * livePhotoProgress.coerceIn(0.05f, 1f),
                    useCenter = false,
                    topLeft = Offset(center.x - r * 0.90f, center.y - r * 0.90f),
                    size = Size(r * 1.80f, r * 1.80f),
                    style = Stroke(width = 3.dp.toPx())
                )
            }

            // Inner concave metallic soft-release plunger
            val innerR = r * 0.72f
            if (shootingMode == ShootingMode.VIDEO && isRecordingVideo) {
                val sq = r * 0.66f
                drawRoundRect(
                    color = Color(0xFFE53935),
                    topLeft = Offset(center.x - sq * 0.5f, center.y - sq * 0.5f),
                    size = Size(sq, sq),
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                )
            } else {
                val plungerColors = when {
                    shootingMode == ShootingMode.VIDEO -> listOf(Color(0xFFE8483E), Color(0xFFA62018))
                    shootingMode == ShootingMode.LIVE_PHOTO -> listOf(Color(0xFFF0C665), Color(0xFFB38328))
                    isDoubleExposureStep2 -> listOf(Color(0xFFE6A248), Color(0xFFA8621E))
                    // Iconic Leica M crimson-anodized concave soft-release button!
                    else -> listOf(Color(0xFFD93E30), Color(0xFF9C221A))
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = plungerColors,
                        center = Offset(center.x - innerR * 0.22f, center.y - innerR * 0.22f),
                        radius = innerR * 1.25f
                    ),
                    radius = innerR,
                    center = center
                )
                // Fine machined concentric lathe rings on metal plunger
                drawCircle(
                    color = Color.White.copy(alpha = 0.24f),
                    radius = innerR * 0.82f,
                    center = center,
                    style = Stroke(width = 0.8.dp.toPx())
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.22f),
                    radius = innerR * 0.45f,
                    center = center,
                    style = Stroke(width = 0.7.dp.toPx())
                )
            }
        }
    }
}

/**
 * Floating 35mm Film Canister Quick-Swap Drawer for Retro Mode!
 * Pops smoothly over the bottom deck when tapping the Film Memo Window — ZERO viewfinder shrinking!
 */
@Composable
fun RetroCanisterFloatingDrawer(
    stocks: List<FilmStock>,
    activeStockUid: String?,
    favoriteStockUids: Set<String>,
    onSelectStock: (FilmStock) -> Unit,
    onOpenFullCatalog: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.46f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0xF518191E), Color(0xFA0E0E11)))
                )
                .border(
                    width = 0.8.dp,
                    brush = Brush.verticalGradient(listOf(Color(0xFF4A4D56), Color(0xFF1D1E24))),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                )
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 14.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "35MM Film Canister",
                        color = Color(0xFFE6C88A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "Quick Switch Films",
                        color = Color(0xFF888892),
                        fontSize = 10.5.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    val directStock = remember(stocks) {
                        stocks.firstOrNull { app.spektracam.engine.OpenDrtCameraEngine.isOriginalDirect(it) }
                    }
                    if (directStock != null) {
                        val directSel = activeStockUid == directStock.uid
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (directSel) Color(0xFFE5E7EB) else Color(0xFF22232A))
                                .border(
                                    0.6.dp,
                                    if (directSel) Color.White else Color.White.copy(alpha = 0.20f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectStock(directStock)
                                    onClose()
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Unfiltered Original",
                                color = if (directSel) Color.Black else Color.White.copy(alpha = 0.90f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF25262E))
                            .border(0.6.dp, Color(0xFFE6C88A).copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClose()
                                onOpenFullCatalog()
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "All ${stocks.size} styles →",
                            color = Color(0xFFE6C88A),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22232A))
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Off", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(98.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                items(stocks, key = { it.uid }) { stock ->
                    Box {
                        RealisticFilmCanisterCard(
                            stock = stock,
                            selected = activeStockUid == stock.uid,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectStock(stock)
                                onClose()
                            }
                        )
                        if (stock.uid in favoriteStockUids) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Favorited",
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
}
