// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.sheets

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.engine.DoubleExposureEngine
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.ui.theme.CamColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Interactive Two-Photo Album Double Exposure Studio (v2.1.0):
 * Lets the user pick ANY 2 photos directly from the Android System Photo Gallery (single or multi-pick),
 * preview all 5 optical blend modes + balance + flip + swap + gate in real time, choose any of the 104
 * film/camera looks + automatic gallery white border, and develop through the full physical engine!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoubleExposureStudioSheet(
    stocks: List<FilmStock>,
    initialRecipe: FilmRecipe,
    onImportUri: (Uri, (File?) -> Unit) -> Unit,
    onComposeAndDevelop: (
        file1: File,
        file2: File,
        mode: DoubleExposureMode,
        balance: Float,
        flipFirstH: Boolean,
        flipSecondH: Boolean,
        recipe: FilmRecipe
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var file1 by remember { mutableStateOf<File?>(null) }
    var file2 by remember { mutableStateOf<File?>(null) }
    var bmp1 by remember { mutableStateOf<Bitmap?>(null) }
    var bmp2 by remember { mutableStateOf<Bitmap?>(null) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var isImporting by remember { mutableStateOf(false) }

    var mode by remember { mutableStateOf(DoubleExposureMode.SCREEN) }
    var balance by remember { mutableFloatStateOf(0.50f) }
    var flip1H by remember { mutableStateOf(false) }
    var flip2H by remember { mutableStateOf(false) }
    var studioRecipe by remember { mutableStateOf(initialRecipe) }
    var showStockPicker by remember { mutableStateOf(false) }

    val activeStock = stocks.firstOrNull { it.uid == studioRecipe.stockUid } ?: stocks.firstOrNull()

    val pickPhoto1 = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            isImporting = true
            onImportUri(uri) { imported ->
                isImporting = false
                if (imported != null) file1 = imported
            }
        }
    }
    val pickPhoto2 = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            isImporting = true
            onImportUri(uri) { imported ->
                isImporting = false
                if (imported != null) file2 = imported
            }
        }
    }
    val pickTwoPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(2)) { uris ->
        if (uris.isNotEmpty()) {
            isImporting = true
            onImportUri(uris[0]) { f1 ->
                if (f1 != null) file1 = f1
                if (uris.size >= 2) {
                    onImportUri(uris[1]) { f2 ->
                        isImporting = false
                        if (f2 != null) file2 = f2
                    }
                } else {
                    isImporting = false
                }
            }
        }
    }

    LaunchedEffect(file1) {
        bmp1 = file1?.let { f ->
            withContext(Dispatchers.IO) { DoubleExposureEngine.loadGhostPreviewBitmap(f, maxEdge = 760) }
        }
    }
    LaunchedEffect(file2) {
        bmp2 = file2?.let { f ->
            withContext(Dispatchers.IO) { DoubleExposureEngine.loadGhostPreviewBitmap(f, maxEdge = 760) }
        }
    }
    LaunchedEffect(bmp1, bmp2, mode, balance, flip1H, flip2H, studioRecipe.gate) {
        val b1 = bmp1
        val b2 = bmp2
        previewBmp = if (b1 != null && b2 != null) {
            withContext(Dispatchers.Default) {
                DoubleExposureEngine.composePreviewBitmap(
                    bmp1 = b1,
                    bmp2 = b2,
                    gate = studioRecipe.gate,
                    mode = mode,
                    balance = balance,
                    flipFirstHorizontal = flip1H,
                    flipSecondHorizontal = flip2H,
                    maxEdge = 720
                )
            }
        } else null
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF111115)
    ) {
        app.spektracam.ui.util.UnlockHighRefreshRateForCurrentWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Double Exposure Studio", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pick any 2 photos from the gallery to preview and merge in real time", color = CamColors.SilverMuted, fontSize = 11.sp)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(CamColors.KodakAmber)
                        .clickable {
                            pickTwoPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Collections, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                    Text("Pick 2 Photos", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Live Composite Preview Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                val p = previewBmp
                if (p != null) {
                    Image(
                        bitmap = p.asImageBitmap(),
                        contentDescription = "Live Double Exposure Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isImporting) {
                    CircularProgressIndicator(color = CamColors.KodakAmber, modifier = Modifier.size(28.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = CamColors.KodakAmber, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("Pick the 1st and 2nd photo from the gallery", color = Color.White.copy(alpha = 0.8f), fontSize = 12.5.sp)
                        Text("Works for portrait silhouettes + sunsets, lights, flowers and any creative overlap", color = CamColors.SilverMuted, fontSize = 10.5.sp)
                    }
                }
            }

            // Photo 1 & Photo 2 Slot Pickers + Swap / Flip Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumPhotoSlot(
                    label = "Negative ①",
                    bmp = bmp1,
                    flipped = flip1H,
                    onPick = { pickPhoto1.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onToggleFlip = { flip1H = !flip1H },
                    modifier = Modifier.weight(1f)
                )

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1F1F26))
                        .border(1.dp, CamColors.ChassisBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            val tf = file1; file1 = file2; file2 = tf
                            val tfh = flip1H; flip1H = flip2H; flip2H = tfh
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = "Swap the two negatives", tint = Color.White, modifier = Modifier.size(18.dp))
                }

                AlbumPhotoSlot(
                    label = "Negative ②",
                    bmp = bmp2,
                    flipped = flip2H,
                    onPick = { pickPhoto2.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onToggleFlip = { flip2H = !flip2H },
                    modifier = Modifier.weight(1f)
                )
            }

            // 5 Optical Blend Modes
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DoubleExposureMode.entries.forEach { m ->
                    val selected = mode == m
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) CamColors.KodakAmber else Color(0xFF1D1D23))
                            .border(1.dp, if (selected) CamColors.KodakAmber else CamColors.ChassisBorder, RoundedCornerShape(999.dp))
                            .clickable { mode = m }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = m.label,
                            color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            Text(mode.desc, color = CamColors.SilverMuted, fontSize = 10.5.sp)

            // Exposure Balance Slider
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Layer Exposure Weight", color = Color.White, fontSize = 12.sp)
                    Text(
                        text = "① ${((1f - balance) * 100).roundToInt()}% · ② ${(balance * 100).roundToInt()}%",
                        color = CamColors.KodakAmber,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Slider(
                    value = balance,
                    onValueChange = { balance = it },
                    valueRange = 0.15f..0.85f,
                    colors = SliderDefaults.colors(
                        thumbColor = CamColors.KodakAmber,
                        activeTrackColor = CamColors.KodakAmber
                    )
                )
            }

            // Film Look + Gate + White Border row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A1A20))
                    .clickable { showStockPicker = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Develop Style / Film", color = CamColors.SilverMuted, fontSize = 10.5.sp)
                    Text(
                        text = activeStock?.name ?: "Choose Film Style",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text("Change (${stocks.size})", color = CamColors.KodakAmber, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilmGate.entries.forEach { g ->
                    val sel = studioRecipe.gate == g
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color.White else Color(0xFF1D1D23))
                            .clickable { studioRecipe = studioRecipe.copy(gate = g) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(g.shortLabel, color = if (sel) Color.Black else Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A1A20))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Also add the gallery-ready white border", color = Color.White, fontSize = 12.5.sp)
                Switch(
                    checked = studioRecipe.whiteBorderEnabled,
                    onCheckedChange = { on ->
                        studioRecipe = studioRecipe.copy(
                            whiteBorderEnabled = on,
                            rebateEnabled = if (on) false else studioRecipe.rebateEnabled
                        )
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White)
                )
            }

            val ready = file1 != null && file2 != null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (ready) CamColors.KodakAmber else Color(0xFF2A2A32))
                    .clickable(enabled = ready) {
                        val f1 = file1 ?: return@clickable
                        val f2 = file2 ?: return@clickable
                        onComposeAndDevelop(f1, f2, mode, balance, flip1H, flip2H, studioRecipe)
                        onDismiss()
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (ready) "Merge and Develop" else "Pick 2 photos first",
                    color = if (ready) Color.Black else CamColors.SilverMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showStockPicker) {
        FilmCatalogSheet(
            stocks = stocks,
            selectedUid = studioRecipe.stockUid,
            onSelect = { chosen ->
                studioRecipe = studioRecipe.copy(stockUid = chosen.uid, paperId = chosen.defaultPaperId)
            },
            onDismiss = { showStockPicker = false }
        )
    }
}

@Composable
private fun AlbumPhotoSlot(
    label: String,
    bmp: Bitmap?,
    flipped: Boolean,
    onPick: () -> Unit,
    onToggleFlip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1A20))
            .border(1.dp, if (bmp != null) CamColors.KodakAmber.copy(alpha = 0.55f) else CamColors.ChassisBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onPick)
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = label, tint = CamColors.SilverMuted, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text(if (bmp != null) "Tap to replace" else "Pick from Gallery", color = CamColors.SilverMuted, fontSize = 9.5.sp)
        }
        if (bmp != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (flipped) CamColors.KodakAmber else Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onToggleFlip)
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Flip, contentDescription = "Flip", tint = if (flipped) Color.Black else Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}
