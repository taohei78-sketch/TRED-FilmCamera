// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.gallery

import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import app.spektracam.engine.DoubleExposureEngine
import app.spektracam.engine.FilmBorderRenderer
import app.spektracam.model.DevelopJob
import app.spektracam.model.DevelopStatus
import app.spektracam.model.DoubleExposureMode
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import app.spektracam.ui.sheets.FilmCatalogSheet
import app.spektracam.ui.sheets.RecipeSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Modern Minimalist Film Gallery & Swipeable Immersive Viewer (v2.3.0):
 * Inspired by Aves, Immich, and Leica Fotos — pure monochrome darkroom UI, zero visual clutter.
 * - Edge-to-edge 3-column photo wall with crisp 2dp gutters and silent corner badges.
 * - HorizontalPager full-screen review: swipe left/right seamlessly through all shots.
 * - Top centered position counter ("1 / 12") + subtle stock metadata.
 * - Single tap = Pure Immersive Appreciation (smoothly hides all top & bottom chrome).
 * - Floating frosted bottom action dock launching the full Pro Photo & Crop Editor.
 */
@Composable
fun FilmRollScreen(
    jobs: List<DevelopJob>,
    stocks: List<FilmStock>,
    papersForStock: (FilmStock) -> List<PaperMedium>,
    onBack: () -> Unit,
    onImportAlbumPhoto: () -> Unit = {},
    onGenerateContactSheet: (List<String>) -> Unit = {},
    onOpenDoubleExposureStudio: () -> Unit,
    onRedevelop: (String, FilmRecipe) -> Unit,
    onRedevelopDoubleExposure: (String, FilmRecipe, DoubleExposureMode, Float, Boolean) -> Unit,
    onUseAsDoubleExposureFirst: (DevelopJob) -> Unit,
    onSaveEditedPhoto: (String, File) -> Unit,
    onDelete: (String) -> Unit,
    onBatchDelete: (List<String>) -> Unit = { ids -> ids.forEach(onDelete) },
    onBatchRedevelop: (List<String>, FilmStock) -> Unit = { _, _ -> },
    onBatchExport: (List<String>) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }
    var editingJob by remember { mutableStateOf<DevelopJob?>(null) }
    var batchSelectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showBatchStockPicker by remember { mutableStateOf(false) }

    // Keep viewer & batch selection safely synced when jobs change or become empty
    LaunchedEffect(jobs) {
        if (jobs.isEmpty()) {
            viewerStartIndex = null
            editingJob = null
            batchSelectMode = false
            selectedIds = emptyList()
            showBatchDeleteConfirm = false
            showBatchStockPicker = false
        } else {
            if (viewerStartIndex != null && viewerStartIndex!! >= jobs.size) {
                viewerStartIndex = jobs.lastIndex
            }
            if (selectedIds.isNotEmpty()) {
                val valid = jobs.mapTo(HashSet()) { it.id }
                val pruned = selectedIds.filter { it in valid }
                if (pruned.size != selectedIds.size) {
                    selectedIds = pruned
                }
            }
        }
    }

    BackHandler(enabled = editingJob != null || viewerStartIndex != null || batchSelectMode) {
        when {
            editingJob != null -> editingJob = null
            viewerStartIndex != null -> viewerStartIndex = null
            batchSelectMode -> {
                batchSelectMode = false
                selectedIds = emptyList()
            }
        }
    }

    val selectedJobObjects = remember(jobs, selectedIds) {
        if (selectedIds.isEmpty()) emptyList()
        else {
            val map = jobs.associateBy { it.id }
            selectedIds.mapNotNull { map[it] }
        }
    }
    val selectedPhotoIds = remember(selectedJobObjects) {
        selectedJobObjects.filter { !it.isVideo }.map { it.id }
    }
    val selectedDonePhotoIds = remember(selectedJobObjects) {
        selectedJobObjects.filter { !it.isVideo && it.status == DevelopStatus.DONE }.map { it.id }
    }
    val selectedDoneAnyIds = remember(selectedJobObjects) {
        selectedJobObjects.filter { it.status == DevelopStatus.DONE }.map { it.id }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1) Base Edge-to-Edge Gallery Photo Wall
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Minimalist Editorial Header (switches smoothly into Batch Multi-Select Header)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (batchSelectMode) {
                                batchSelectMode = false
                                selectedIds = emptyList()
                            } else {
                                onBack()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (batchSelectMode) "Exit Select" else "Back to Camera",
                        tint = Color(0xFFF2F2F4),
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (batchSelectMode) "${selectedIds.size} selected" else "Gallery",
                        color = if (batchSelectMode) Color(0xFFE8B84B) else Color(0xFFF5F5F7),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (batchSelectMode) {
                    val allSelected = jobs.isNotEmpty() && selectedIds.size == jobs.size
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF1A1A20))
                                .border(0.6.dp, Color(0xFF32323C), RoundedCornerShape(999.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedIds = if (allSelected) emptyList() else jobs.map { it.id }
                                }
                                .padding(horizontal = 11.dp, vertical = 6.5.dp)
                        ) {
                            Text(
                                text = if (allSelected) "Deselect All" else "Select All",
                                color = Color(0xFFEAEAEF),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFFE8B84B))
                                .clickable {
                                    batchSelectMode = false
                                    selectedIds = emptyList()
                                }
                                .padding(horizontal = 12.dp, vertical = 6.5.dp)
                        ) {
                            Text(
                                text = "Done",
                                color = Color.Black,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Batch Album Import (1–9 photos -> Darkroom Develop)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF151518))
                                .border(0.6.dp, Color(0xFF282830), RoundedCornerShape(999.dp))
                                .clickable(onClick = onImportAlbumPhoto)
                                .padding(horizontal = 8.dp, vertical = 6.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Batch Import", tint = Color(0xFFE8B84B), modifier = Modifier.size(14.dp))
                            Text("Import", color = Color(0xFFEAEAEF), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }

                        // Multi-select Batch Management (Batch Delete / Redevelop / Export / Contact Sheet)
                        if (jobs.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFF151518))
                                    .border(0.6.dp, Color(0xFF282830), RoundedCornerShape(999.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        batchSelectMode = true
                                        selectedIds = emptyList()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Checklist, contentDescription = "Batch", tint = Color(0xFFEAEAEF), modifier = Modifier.size(14.dp))
                                Text("Select", color = Color(0xFFEAEAEF), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        // Two-Photo Double Exposure Studio
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF151518))
                                .border(0.6.dp, Color(0xFF282830), RoundedCornerShape(999.dp))
                                .clickable(onClick = onOpenDoubleExposureStudio)
                                .padding(horizontal = 8.dp, vertical = 6.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Outlined.Layers, contentDescription = "Double Exposure", tint = Color(0xFFEAEAEF), modifier = Modifier.size(13.5.dp))
                            Text("Double Exp", color = Color(0xFFEAEAEF), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            val active = jobs.count { it.status == DevelopStatus.QUEUED || it.status == DevelopStatus.DEVELOPING }
            Text(
                text = when {
                    batchSelectMode -> "Supports batch re-develop, export, contact sheet (2–9) and delete"
                    active > 0 -> "Developing $active · ${jobs.size} items total"
                    else -> "${jobs.size} items · long-press to select"
                },
                color = if (active > 0 && !batchSelectMode) Color(0xFFD4A955) else Color(0xFF7D7D87),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp)
                    .padding(bottom = 6.dp)
            )

            if (jobs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No photos yet", color = Color(0xFFDCDCE2), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text("Go back to shooting, or tap “Import” at the top right to develop 1–9 old photos as film", color = Color(0xFF72727C), fontSize = 12.sp)
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(top = 2.dp, bottom = if (batchSelectMode) 104.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(jobs, key = { _, job -> job.id }) { index, job ->
                        val selOrder = if (batchSelectMode) selectedIds.indexOf(job.id) + 1 else 0
                        MinimalGalleryTile(
                            job = job,
                            selectionIndex = selOrder,
                            selectionMode = batchSelectMode,
                            onClick = {
                                if (batchSelectMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedIds = if (job.id in selectedIds) {
                                        selectedIds - job.id
                                    } else {
                                        selectedIds + job.id
                                    }
                                } else {
                                    viewerStartIndex = index
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!batchSelectMode) {
                                    batchSelectMode = true
                                    selectedIds = listOf(job.id)
                                } else if (job.id !in selectedIds) {
                                    selectedIds = selectedIds + job.id
                                }
                            }
                        )
                    }
                }
            }
        }

        // Batch Multi-Select Bottom Action Dock (Redevelop / Contact Sheet / Export / Delete)
        AnimatedVisibility(
            visible = batchSelectMode && viewerStartIndex == null && editingJob == null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            GalleryBatchActionDock(
                selectedCount = selectedIds.size,
                redevelopableCount = selectedPhotoIds.size,
                contactSheetReadyCount = selectedDonePhotoIds.size,
                exportableCount = selectedDoneAnyIds.size,
                onRedevelopClick = { showBatchStockPicker = true },
                onContactSheetClick = {
                    val picked = selectedDonePhotoIds.take(9)
                    batchSelectMode = false
                    selectedIds = emptyList()
                    onGenerateContactSheet(picked)
                },
                onExportClick = {
                    val picked = selectedDoneAnyIds
                    batchSelectMode = false
                    selectedIds = emptyList()
                    onBatchExport(picked)
                },
                onDeleteClick = { showBatchDeleteConfirm = true }
            )
        }

        // Batch Delete Confirmation Dialog
        if (showBatchDeleteConfirm && selectedIds.isNotEmpty()) {
            val count = selectedIds.size
            AlertDialog(
                onDismissRequest = { showBatchDeleteConfirm = false },
                containerColor = Color(0xFF16161A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFB4B4BE),
                title = { Text("Delete $count items?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                text = { Text("Permanently removes the $count selected items from the TRED gallery and negative cache; copies already saved in the system gallery are untouched.", fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = {
                        val toRemove = selectedIds
                        showBatchDeleteConfirm = false
                        batchSelectMode = false
                        selectedIds = emptyList()
                        onBatchDelete(toRemove)
                    }) {
                        Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBatchDeleteConfirm = false }) {
                        Text("Cancel", color = Color(0xFFA0A0AA))
                    }
                }
            )
        }

        // Batch Change Film Stock / Redevelop Picker
        if (showBatchStockPicker && selectedPhotoIds.isNotEmpty()) {
            val firstSelectedStockUid = selectedJobObjects.firstOrNull { !it.isVideo }?.recipe?.stockUid
                ?: stocks.firstOrNull()?.uid.orEmpty()
            FilmCatalogSheet(
                stocks = stocks,
                selectedUid = firstSelectedStockUid,
                onSelect = { stock ->
                    val targets = selectedPhotoIds
                    showBatchStockPicker = false
                    batchSelectMode = false
                    selectedIds = emptyList()
                    onBatchRedevelop(targets, stock)
                },
                onDismiss = { showBatchStockPicker = false }
            )
        }

        // 2) Smooth Animated Full-Screen Swipeable Pager Viewer
        AnimatedVisibility(
            visible = viewerStartIndex != null && jobs.isNotEmpty(),
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(170)) + scaleOut(targetScale = 0.96f, animationSpec = tween(170))
        ) {
            // AnimatedVisibility continues composing its content during exit animation even after
            // jobs becomes empty (e.g. deleting the last remaining photo) — guard strictly!
            if (jobs.isNotEmpty()) {
                val startIdx = (viewerStartIndex ?: 0).coerceIn(0, jobs.lastIndex)
                SwipeablePhotoViewer(
                    jobs = jobs,
                    initialIndex = startIdx,
                    stocks = stocks,
                    papersForStock = papersForStock,
                    onClose = { viewerStartIndex = null },
                    onOpenEditor = { job -> editingJob = job },
                    onRedevelop = onRedevelop,
                    onRedevelopDoubleExposure = onRedevelopDoubleExposure,
                    onUseAsDoubleExposureFirst = { job ->
                        viewerStartIndex = null
                        onUseAsDoubleExposureFirst(job)
                    },
                    onDelete = onDelete
                )
            }
        }

        // 3) Smooth Animated Pro Photo Editor Overlay
        AnimatedVisibility(
            visible = editingJob != null,
            enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 18 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 18 }
        ) {
            val target = editingJob
            val srcPath = target?.outputPath ?: target?.sourcePath
            if (target != null && !srcPath.isNullOrBlank() && File(srcPath).isFile) {
                PhotoEditorScreen(
                    sourceFile = File(srcPath),
                    onCancel = { editingJob = null },
                    onSaved = { editedFile ->
                        onSaveEditedPhoto(target.id, editedFile)
                        editingJob = null
                    }
                )
            }
        }
    }
}

@Composable
private fun GalleryBatchActionDock(
    selectedCount: Int,
    redevelopableCount: Int,
    contactSheetReadyCount: Int,
    exportableCount: Int,
    onRedevelopClick: () -> Unit,
    onContactSheetClick: () -> Unit,
    onExportClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val contactReady = contactSheetReadyCount in 2..9
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xEE141418))
            .border(0.75.dp, Color(0xFFE8B84B).copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BatchDockButton(
            icon = Icons.Outlined.Filter,
            label = "Change Film",
            enabled = redevelopableCount > 0,
            accent = Color(0xFFE8B84B),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRedevelopClick()
            }
        )
        BatchDockButton(
            icon = Icons.Outlined.GridView,
            label = if (contactReady) "Sheet (${contactSheetReadyCount})" else "Sheet (2-9)",
            enabled = contactReady,
            accent = Color(0xFFE8B84B),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onContactSheetClick()
            }
        )
        BatchDockButton(
            icon = Icons.Outlined.FileDownload,
            label = "Export",
            enabled = exportableCount > 0,
            accent = Color(0xFFF2F2F5),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onExportClick()
            }
        )
        BatchDockButton(
            icon = Icons.Outlined.DeleteOutline,
            label = if (selectedCount > 0) "Delete ($selectedCount)" else "Delete",
            enabled = selectedCount > 0,
            accent = Color(0xFFFF6B6B),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDeleteClick()
            }
        )
    }
}

@Composable
private fun BatchDockButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val tint = if (enabled) accent else Color(0xFF54545E)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 10.5.sp,
            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinimalGalleryTile(
    job: DevelopJob,
    selectionIndex: Int = 0,
    selectionMode: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    var bmp by remember(job.outputPath, job.status, job.isVideo) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(job.outputPath, job.status, job.isVideo) {
        bmp = withContext(Dispatchers.IO) {
            if (job.isVideo) {
                val p = job.outputPath ?: job.sourcePath
                if (File(p).isFile) extractVideoThumbnail(p) else null
            } else {
                val path = job.outputPath ?: job.originalPreviewPath ?: if (!job.isRaw) job.sourcePath else null
                if (path != null && File(path).isFile) {
                    DoubleExposureEngine.decodeBitmapUpright(File(path), sampleSize = 4)
                } else null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.86f)
            .clip(RoundedCornerShape(2.dp))
            .background(Color(0xFF111114))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        val image = bmp
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = job.stockName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (selectionMode) {
            if (selectionIndex > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(2.dp, Color(0xFFE8B84B), RoundedCornerShape(2.dp))
                        .background(Color(0x28E8B84B))
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selectionIndex > 0) Color(0xFFE8B84B) else Color(0x88141418))
                    .border(1.2.dp, if (selectionIndex > 0) Color(0xFFE8B84B) else Color.White.copy(alpha = 0.72f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selectionIndex > 0) {
                    Text(
                        text = selectionIndex.toString(),
                        color = Color.Black,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Whisper-quiet corner indicators ONLY when special media type
        when {
            job.isVideo -> {
                val sec = (job.videoDurationMs / 1000L).coerceAtLeast(1L)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    Text("%02d:%02d".format(sec / 60L, sec % 60L), color = Color.White, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                }
            }
            job.isLivePhoto -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                        .padding(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MotionPhotosOn,
                        contentDescription = "Live",
                        tint = Color(0xFFF2F2F4),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            job.isDoubleExposure -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                        .padding(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = "Double Exp",
                        tint = Color(0xFFF2F2F4),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        if (job.status == DevelopStatus.QUEUED || job.status == DevelopStatus.DEVELOPING) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFFF2F2F4), strokeWidth = 1.6.dp)
            }
        } else if (job.status == DevelopStatus.FAILED) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xCC8A2626))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text("Failed", color = Color.White, fontSize = 8.5.sp)
            }
        }
    }
}

/**
 * Full-Screen HorizontalPager Viewer:
 * - Left/right swipe across all items with centered top position counter ("1 / N").
 * - Single tap toggles pure immersive viewing (hides all chrome smoothly).
 * - Double tap zooms 1x <-> 2.4x; pinch zooms 1x..4x; panning works seamlessly when zoomed without fighting pager at 1x!
 */
@Composable
private fun SwipeablePhotoViewer(
    jobs: List<DevelopJob>,
    initialIndex: Int,
    stocks: List<FilmStock>,
    papersForStock: (FilmStock) -> List<PaperMedium>,
    onClose: () -> Unit,
    onOpenEditor: (DevelopJob) -> Unit,
    onRedevelop: (String, FilmRecipe) -> Unit,
    onRedevelopDoubleExposure: (String, FilmRecipe, DoubleExposureMode, Float, Boolean) -> Unit,
    onUseAsDoubleExposureFirst: (DevelopJob) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    if (jobs.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, jobs.lastIndex),
        pageCount = { jobs.size }
    )

    // Keep pager page clamped whenever items are deleted (especially deleting the last page N/N)
    LaunchedEffect(jobs.size) {
        if (jobs.isEmpty()) {
            onClose()
        } else if (pagerState.currentPage >= jobs.size) {
            pagerState.scrollToPage(jobs.lastIndex)
        }
    }

    var immersiveMode by remember { mutableStateOf(false) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var showingOriginal by remember { mutableStateOf(false) }
    var playingLivePhoto by remember { mutableStateOf(false) }

    var showStockPicker by remember { mutableStateOf(false) }
    var showRecipeEditor by remember { mutableStateOf(false) }
    var showDoubleExpRemix by remember { mutableStateOf(false) }
    var pendingDeleteJob by remember { mutableStateOf<DevelopJob?>(null) }

    val currentIdx = pagerState.currentPage.coerceIn(0, jobs.lastIndex)
    val currentJob = jobs.getOrNull(currentIdx) ?: return
    var draftRecipe by remember(currentJob.id, currentJob.recipe) { mutableStateOf(currentJob.recipe) }

    // Reset transient compare/live flags whenever user swipes to another photo
    LaunchedEffect(currentJob.id) {
        showingOriginal = false
        playingLivePhoto = false
        currentPageZoomed = false
    }

    val hasOriginalAvailable = !currentJob.isDoubleExposure && !currentJob.isVideo && (
        (!currentJob.isRaw && File(currentJob.sourcePath).isFile) ||
            (currentJob.isRaw && (!currentJob.originalPreviewPath.isNullOrBlank() && File(currentJob.originalPreviewPath).isFile || File(currentJob.sourcePath).isFile))
        )
    val hasLiveClip = currentJob.isLivePhoto && !currentJob.motionVideoPath.isNullOrBlank() && File(currentJob.motionVideoPath).isFile

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1) Seamless HorizontalPager
        HorizontalPager(
            state = pagerState,
            key = { idx -> jobs.getOrNull(idx)?.id ?: "slot_$idx" },
            userScrollEnabled = !currentPageZoomed,
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxSize()
        ) { pageIdx ->
            val job = jobs.getOrNull(pageIdx) ?: return@HorizontalPager
            val isActivePage = pageIdx == currentIdx
            ViewerMediaPage(
                job = job,
                isActivePage = isActivePage,
                showingOriginal = isActivePage && showingOriginal,
                playingLivePhoto = isActivePage && playingLivePhoto,
                onLivePhotoFinished = { playingLivePhoto = false },
                onZoomStateChanged = { zoomed ->
                    if (isActivePage) currentPageZoomed = zoomed
                },
                onSingleTap = { immersiveMode = !immersiveMode }
            )
        }

        // 2) Top Minimalist Counter & Controls Overlay (smooth fade + gentle slide away in immersiveMode)
        AnimatedVisibility(
            visible = !immersiveMode,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 3 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(2f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xCC000000), Color(0x66000000), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // Back button (Left)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x55141418))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Gallery",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Centered Position Counter ("1 / 12") + subtle stock metadata
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${currentIdx + 1} / ${jobs.size}",
                        color = Color(0xFFF5F5F7),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = currentJob.stockName,
                        color = Color(0xFFA0A0AA),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Right subtle interactive pills (LIVE / Compare Original)
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasLiveClip) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (playingLivePhoto) Color(0xFFF2F2F4) else Color(0x88141418))
                                .border(0.6.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                .clickable { playingLivePhoto = !playingLivePhoto }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (playingLivePhoto) Icons.Outlined.Pause else Icons.Outlined.MotionPhotosOn,
                                contentDescription = "Live",
                                tint = if (playingLivePhoto) Color.Black else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Live",
                                color = if (playingLivePhoto) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (hasOriginalAvailable && currentJob.status == DevelopStatus.DONE) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (showingOriginal) Color(0xFFF2F2F4) else Color(0x88141418))
                                .border(0.6.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                .pointerInput(currentJob.id) {
                                    detectTapGestures(
                                        onPress = {
                                            playingLivePhoto = false
                                            showingOriginal = true
                                            tryAwaitRelease()
                                            showingOriginal = false
                                        }
                                    )
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Compare,
                                contentDescription = "Hold to compare with original",
                                tint = if (showingOriginal) Color.Black else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (showingOriginal) "Original" else "Compare",
                                color = if (showingOriginal) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // 3) Modern Floating Frosted Bottom Dock (Leica / Aves / Immich minimalism)
        AnimatedVisibility(
            visible = !immersiveMode,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 3 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 3 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (currentJob.exifSummary.isNotBlank()) {
                    Text(
                        text = currentJob.exifSummary,
                        color = Color(0xFF9C9CA8),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xDC141418))
                        .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!currentJob.isVideo && currentJob.status == DevelopStatus.DONE) {
                        FloatingDockAction(
                            icon = Icons.Outlined.Tune,
                            label = "Edit",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenEditor(currentJob)
                            }
                        )
                        FloatingDockAction(
                            icon = Icons.Outlined.Filter,
                            label = "Change Film",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStockPicker = true
                            }
                        )
                        if (currentJob.isDoubleExposure) {
                            FloatingDockAction(
                                icon = Icons.Outlined.Layers,
                                label = "Remix",
                                onClick = { showDoubleExpRemix = true }
                            )
                        } else {
                            FloatingDockAction(
                                icon = Icons.Outlined.AutoFixHigh,
                                label = "Recipe",
                                onClick = { showRecipeEditor = true }
                            )
                            FloatingDockAction(
                                icon = Icons.Outlined.Layers,
                                label = "Double Exp ①",
                                onClick = { onUseAsDoubleExposureFirst(currentJob) }
                            )
                        }
                    }

                    FloatingDockAction(
                        icon = Icons.Outlined.Share,
                        label = "Share",
                        onClick = {
                            val out = currentJob.outputPath?.let { File(it) }
                            if (out != null && out.isFile) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = if (currentJob.isVideo) "video/mp4" else "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, if (currentJob.isVideo) "Share Video" else "Share Photo"))
                            }
                        }
                    )

                    FloatingDockAction(
                        icon = Icons.Outlined.DeleteOutline,
                        label = "Delete",
                        tint = Color(0xFFE06666),
                        onClick = { pendingDeleteJob = currentJob }
                    )
                }
            }
        }
    }

    val draftStock = stocks.firstOrNull { it.uid == draftRecipe.stockUid } ?: stocks.firstOrNull()

    if (showStockPicker) {
        FilmCatalogSheet(
            stocks = stocks,
            selectedUid = draftRecipe.stockUid,
            onSelect = { chosen ->
                val papers = papersForStock(chosen)
                val paperId = papers.firstOrNull { it.id == chosen.defaultPaperId }?.id
                    ?: papers.firstOrNull()?.id ?: chosen.defaultPaperId
                draftRecipe = draftRecipe.copy(stockUid = chosen.uid, paperId = paperId)
                onRedevelop(currentJob.id, draftRecipe)
            },
            onDismiss = { showStockPicker = false }
        )
    }

    if (showDoubleExpRemix && currentJob.isDoubleExposure) {
        DoubleExposureRemixSheet(
            initialMode = currentJob.doubleExposureMode ?: DoubleExposureMode.ADDITIVE,
            initialBalance = currentJob.doubleExposureBalance,
            initialFlipFirstH = currentJob.doubleExposureFlipFirstH,
            onApply = { mode, balance, flipH ->
                showDoubleExpRemix = false
                onRedevelopDoubleExposure(currentJob.id, draftRecipe, mode, balance, flipH)
            },
            onDismiss = { showDoubleExpRemix = false }
        )
    }

    if (showRecipeEditor && draftStock != null) {
        RecipeSheet(
            stock = draftStock,
            papers = papersForStock(draftStock),
            recipe = draftRecipe,
            onSelectPaper = { pid -> draftRecipe = draftRecipe.copy(paperId = pid) },
            onUpdateRecipe = { fn, _ -> draftRecipe = fn(draftRecipe) },
            onDismiss = {
                showRecipeEditor = false
                if (draftRecipe != currentJob.recipe) {
                    onRedevelop(currentJob.id, draftRecipe)
                }
            }
        )
    }

    val deleteTarget = pendingDeleteJob
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteJob = null },
            containerColor = Color(0xFF141418),
            title = {
                Text(
                    text = if (deleteTarget.isVideo) "Delete this video?" else "Delete this photo?",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Removes the negative and record saved in the app (files already in the system gallery are unaffected).",
                    color = Color(0xFF9C9CA6),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteJob = null
                        if (jobs.size <= 1) {
                            onClose()
                        }
                        onDelete(deleteTarget.id)
                    }
                ) {
                    Text("Delete", color = Color(0xFFE05C5C), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteJob = null }) {
                    Text("Cancel", color = Color(0xFFD0D0D8))
                }
            }
        )
    }
}

@Composable
private fun FloatingDockAction(
    icon: ImageVector,
    label: String,
    tint: Color = Color(0xFFEFEFF4),
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            color = tint.copy(alpha = 0.85f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ViewerMediaPage(
    job: DevelopJob,
    isActivePage: Boolean,
    showingOriginal: Boolean,
    playingLivePhoto: Boolean,
    onLivePhotoFinished: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit,
    onSingleTap: () -> Unit
) {
    var zoomScale by remember(job.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(job.id) { mutableStateOf(Offset.Zero) }
    var videoPlaying by remember(job.id) { mutableStateOf(true) }

    // Reset zoom when scrolling away to another page
    LaunchedEffect(isActivePage) {
        if (!isActivePage && zoomScale != 1f) {
            zoomScale = 1f
            panOffset = Offset.Zero
        }
    }

    LaunchedEffect(zoomScale) {
        onZoomStateChanged(zoomScale > 1.04f)
    }

    var developedBmp by remember(job.outputPath, job.isVideo) { mutableStateOf<Bitmap?>(null) }
    var originalBmp by remember(
        job.sourcePath, job.originalPreviewPath, job.isRaw,
        job.recipe.gate, job.digitalZoomCrop, job.isDoubleExposure, job.isVideo
    ) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(job.outputPath, job.isVideo) {
        developedBmp = if (!job.isVideo) {
            job.outputPath?.let { p ->
                val f = File(p)
                if (f.isFile) withContext(Dispatchers.IO) {
                    DoubleExposureEngine.decodeBitmapUpright(f, sampleSize = 2)
                } else null
            }
        } else null
    }

    // Load upright gate-aligned original negative lazily only when needed or active
    LaunchedEffect(isActivePage, job.sourcePath, job.originalPreviewPath, job.isRaw, job.recipe.gate, job.digitalZoomCrop) {
        if (isActivePage && originalBmp == null && !job.isDoubleExposure && !job.isVideo) {
            originalBmp = withContext(Dispatchers.IO) {
                val rawOrig: Bitmap? = when {
                    !job.isRaw && File(job.sourcePath).isFile ->
                        DoubleExposureEngine.decodeBitmapUpright(File(job.sourcePath), sampleSize = 2)
                    job.isRaw && !job.originalPreviewPath.isNullOrBlank() && File(job.originalPreviewPath).isFile ->
                        DoubleExposureEngine.decodeBitmapUpright(File(job.originalPreviewPath), sampleSize = 1)
                    job.isRaw && File(job.sourcePath).isFile ->
                        DoubleExposureEngine.decodeRawOriginalUpright(File(job.sourcePath), maxEdge = 1600)
                    else -> null
                }
                if (rawOrig != null) {
                    val aligned = FilmBorderRenderer.cropToGate(rawOrig, job.recipe.gate, job.digitalZoomCrop)
                    if (aligned !== rawOrig) rawOrig.recycle()
                    aligned
                } else null
            }
        }
    }

    val liveScale by animateFloatAsState(
        targetValue = if (playingLivePhoto) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
        label = "liveScale"
    )

    if (job.isVideo && !job.outputPath.isNullOrBlank() && File(job.outputPath).isFile) {
        var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
        LaunchedEffect(isActivePage) {
            val vv = videoViewRef
            if (vv != null) {
                if (isActivePage) {
                    vv.start(); videoPlaying = true
                } else if (vv.isPlaying) {
                    vv.pause(); videoPlaying = false
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(job.id) {
                    detectTapGestures(
                        onTap = { onSingleTap() },
                        onDoubleTap = {
                            val vv = videoViewRef
                            if (vv != null) {
                                if (vv.isPlaying) {
                                    vv.pause(); videoPlaying = false
                                } else {
                                    vv.start(); videoPlaying = true
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setZOrderOnTop(false)
                        setVideoURI(Uri.fromFile(File(job.outputPath)))
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            if (isActivePage) {
                                start(); videoPlaying = true
                            }
                        }
                        videoViewRef = this
                    }
                }
            )
            if (!videoPlaying) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .clickable {
                            videoViewRef?.start()
                            videoPlaying = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
        }
        return
    }

    // Photo Stage:
    // - Single tap toggles pure immersive viewing (hides all controls).
    // - Double tap smoothly toggles 1x <-> 2.4x zoom.
    // - 2-finger pinch zooms smoothly; single-finger drag passes through untouched to HorizontalPager when at 1x!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(job.id) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (zoomScale > 1.15f) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        } else {
                            zoomScale = 2.4f
                        }
                    }
                )
            }
            .pointerInput(job.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                            zoomScale = nextScale
                            if (nextScale <= 1.02f) {
                                panOffset = Offset.Zero
                            } else {
                                val maxPanX = (size.width * (nextScale - 1f)) * 0.5f
                                val maxPanY = (size.height * (nextScale - 1f)) * 0.5f
                                panOffset = Offset(
                                    (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                    (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                )
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pressedCount == 1 && zoomScale > 1.04f) {
                            val panChange = event.calculatePan()
                            val maxPanX = (size.width * (zoomScale - 1f)) * 0.5f
                            val maxPanY = (size.height * (zoomScale - 1f)) * 0.5f
                            panOffset = Offset(
                                (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                            )
                            event.changes.forEach { it.consume() }
                        }
                        // When pressedCount == 1 && zoomScale <= 1.04f -> DO NOT consume!
                        // HorizontalPager receives the horizontal swipe seamlessly!
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val shown = if (showingOriginal && originalBmp != null) originalBmp else developedBmp
        if (shown != null) {
            Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale * liveScale
                        scaleY = zoomScale * liveScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            )
        } else if (job.status == DevelopStatus.DEVELOPING || job.status == DevelopStatus.QUEUED) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color(0xFFF2F2F4), strokeWidth = 1.8.dp)
                Spacer(Modifier.height(10.dp))
                Text(job.progressMessage, color = Color(0xFFB5B5BE), fontSize = 12.5.sp)
            }
        } else {
            Text(job.errorMessage ?: "No preview available", color = Color(0xFFE06666), fontSize = 13.sp)
        }

        val mvPath = job.motionVideoPath
        if (playingLivePhoto && !mvPath.isNullOrBlank() && File(mvPath).isFile) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        scaleX = liveScale
                        scaleY = liveScale
                    },
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setZOrderOnTop(false)
                        setVideoURI(Uri.fromFile(File(mvPath)))
                        setOnPreparedListener { mp ->
                            mp.isLooping = false
                            start()
                        }
                        setOnCompletionListener { onLivePhotoFinished() }
                    }
                }
            )
        }
    }
}

private fun extractVideoThumbnail(path: String): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        retriever.getFrameAtTime(100_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DoubleExposureRemixSheet(
    initialMode: DoubleExposureMode,
    initialBalance: Float,
    initialFlipFirstH: Boolean,
    onApply: (DoubleExposureMode, Float, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableStateOf(initialMode) }
    var balance by remember { mutableFloatStateOf(initialBalance) }
    var flipH by remember { mutableStateOf(initialFlipFirstH) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0E0E10),
        dragHandle = null
    ) {
        app.spektracam.ui.util.UnlockHighRefreshRateForCurrentWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Double Exposure Remix", color = Color(0xFFF5F5F7), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(mode.desc, color = Color(0xFF8E8E98), fontSize = 12.sp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DoubleExposureMode.entries.forEach { m ->
                    val selected = m == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) Color(0xFFF2F2F4) else Color(0xFF17171B))
                            .border(0.6.dp, if (selected) Color.White else Color(0xFF282830), RoundedCornerShape(999.dp))
                            .clickable { mode = m }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = m.label,
                            color = if (selected) Color.Black else Color(0xFFD0D0D8),
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Negative Exposure Weight", color = Color(0xFFE0E0E6), fontSize = 12.5.sp)
                    Text(
                        text = "① ${((1f - balance) * 100).roundToInt()}% · ② ${(balance * 100).roundToInt()}%",
                        color = Color(0xFFB5B5BE),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Slider(
                    value = balance,
                    onValueChange = { balance = it },
                    valueRange = 0.15f..0.85f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFF2F2F4),
                        activeTrackColor = Color(0xFFF2F2F4),
                        inactiveTrackColor = Color(0xFF28282E)
                    )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF161619))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Flip negative 1 horizontally", color = Color(0xFFF0F0F4), fontSize = 13.sp)
                    Text("Symmetric or reversed double exposure", color = Color(0xFF84848E), fontSize = 11.sp)
                }
                Switch(
                    checked = flipH,
                    onCheckedChange = { flipH = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = Color(0xFFF2F2F4)
                    )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF2F2F4))
                    .clickable { onApply(mode, balance, flipH) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Apply and Re-develop", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
