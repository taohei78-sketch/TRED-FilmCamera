// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.camera

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.camera.CameraHardwareState
import app.spektracam.engine.DoubleExposureEngine
import app.spektracam.model.DevelopJob
import app.spektracam.model.DevelopStatus
import app.spektracam.ui.theme.CamColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

fun formatShutter(ns: Long): String {
    if (ns <= 0L) return "AUTO"
    val sec = ns / 1_000_000_000.0
    return if (sec < 0.5) "1/${(1.0 / sec).roundToInt().coerceAtLeast(1)}"
    else "%.1fs".format(sec)
}

@Composable
fun ManualExposurePanel(
    hw: CameraHardwareState,
    onSetEv: (Float) -> Unit,
    onSetManual: (Boolean, Int?, Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val shutterSteps = remember {
        longArrayOf(
            250_000L, 500_000L, 1_000_000L, 2_000_000L, 4_000_000L,
            8_000_000L, 16_666_666L, 33_333_333L, 66_666_666L, 125_000_000L, 250_000_000L
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xE6141418))
            .border(1.dp, CamColors.ChassisBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hw.manualExposure) "Manual Exposure M" else "Auto Metering AE",
                color = if (hw.manualExposure) CamColors.KodakAmber else CamColors.PaperIvory,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip("AUTO", !hw.manualExposure) { onSetManual(false, null, null) }
                ModeChip("MANUAL", hw.manualExposure) { onSetManual(true, hw.liveIso, hw.liveShutterNs) }
            }
        }

        if (!hw.manualExposure) {
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Exposure Comp EV", color = CamColors.SilverMuted, fontSize = 11.sp)
                Text(
                    "%+.1f EV".format(hw.evCompensationStops),
                    color = CamColors.KodakAmber,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = hw.evCompensationStops,
                onValueChange = onSetEv,
                valueRange = -2.0f..2.0f,
                colors = SliderDefaults.colors(
                    thumbColor = CamColors.KodakAmber,
                    activeTrackColor = CamColors.KodakAmber
                )
            )
        } else {
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sensitivity ISO", color = CamColors.SilverMuted, fontSize = 11.sp)
                Text(
                    "ISO ${hw.manualIso}",
                    color = CamColors.KodakAmber,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = hw.manualIso.toFloat(),
                onValueChange = { onSetManual(true, it.roundToInt(), hw.manualShutterNs) },
                valueRange = hw.isoRange.first.toFloat()..hw.isoRange.last.coerceAtMost(6400).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = CamColors.KodakAmber,
                    activeTrackColor = CamColors.KodakAmber
                )
            )
            val currentIdx = shutterSteps.indices.minByOrNull {
                kotlin.math.abs(shutterSteps[it] - hw.manualShutterNs)
            } ?: 5
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Shutter Speed SS", color = CamColors.SilverMuted, fontSize = 11.sp)
                Text(
                    formatShutter(hw.manualShutterNs),
                    color = CamColors.KodakAmber,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = currentIdx.toFloat(),
                onValueChange = { idx ->
                    val ns = shutterSteps[idx.roundToInt().coerceIn(0, shutterSteps.lastIndex)]
                    onSetManual(true, hw.manualIso, ns)
                },
                valueRange = 0f..shutterSteps.lastIndex.toFloat(),
                steps = shutterSteps.size - 2,
                colors = SliderDefaults.colors(
                    thumbColor = CamColors.LeicaRed,
                    activeTrackColor = CamColors.LeicaRed
                )
            )
        }
    }
}

@Composable
private fun ModeChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) CamColors.KodakAmber.copy(alpha = 0.22f) else CamColors.ChassisMetal)
            .border(1.dp, if (active) CamColors.KodakAmber else CamColors.ChassisBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = if (active) CamColors.KodakAmber else CamColors.SilverMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GalleryThumbButton(
    jobs: List<DevelopJob>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    circular: Boolean = false
) {
    val activeCount = jobs.count { it.status == DevelopStatus.QUEUED || it.status == DevelopStatus.DEVELOPING }
    val latestDone = jobs.firstOrNull { it.status == DevelopStatus.DONE && it.outputPath != null }
    var thumbBitmap by remember(latestDone?.outputPath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(latestDone?.outputPath, latestDone?.isVideo) {
        val path = latestDone?.outputPath
        thumbBitmap = if (path != null && File(path).isFile) {
            withContext(Dispatchers.IO) {
                if (latestDone.isVideo) {
                    val ret = android.media.MediaMetadataRetriever()
                    try {
                        ret.setDataSource(path)
                        ret.getFrameAtTime(100_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } catch (_: Throwable) {
                        null
                    } finally {
                        runCatching { ret.release() }
                    }
                } else {
                    DoubleExposureEngine.decodeBitmapUpright(File(path), sampleSize = 8)
                }
            }
        } else null
    }

    val shape = if (circular) CircleShape else RoundedCornerShape(10.dp)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "galleryThumbPressScale"
    )
    Box(
        modifier = modifier
            .size(if (circular) 44.dp else 50.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .clip(shape)
            .background(CamColors.ChassisMetal)
            .border(
                if (circular) 1.2.dp else 1.5.dp,
                if (activeCount > 0) CamColors.KodakAmber else if (circular) Color.White.copy(alpha = 0.45f) else CamColors.ChassisBorder,
                shape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumbBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Film Roll",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.PhotoLibrary,
                contentDescription = "Film Roll",
                tint = CamColors.SilverMuted,
                modifier = Modifier.size(22.dp)
            )
        }
        if (activeCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = CamColors.KodakAmber,
                    strokeWidth = 2.dp
                )
                Text(
                    text = "$activeCount",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
