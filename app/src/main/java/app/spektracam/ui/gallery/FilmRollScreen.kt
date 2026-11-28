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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.DeleteOutline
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
    onDelete: (String) -> Unit
) {
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }
    var editingJob by remember { mutableStateOf<DevelopJob?>(null) }
    var contactSelectMode by remember { mutableStateOf(false) }
    var selectedForContact by remember { mutableStateOf<List<String>>(emptyList()) }

    // If all photos were deleted while viewing, close viewer cleanly
    LaunchedEffect(jobs.size) {
        if (jobs.isEmpty()) {
            viewerStartIndex = null
            editingJob = null
            contactSelectMode = false
            selectedForContact = emptyList()
        } else if (viewerStartIndex != null && viewerStartIndex!! >= jobs.size) {
            viewerStartIndex = jobs.lastIndex
        }
    }

    BackHandler(enabled = editingJob != null || viewerStartIndex != null || contactSelectMode) {
        when {
            editingJob != null -> editingJob = null
            viewerStartIndex != null -> viewerStartIndex = null
            contactSelectMode -> {
                contactSelectMode = false
                selectedForContact = emptyList()
            }
        }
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
            // Minimalist Editorial Header (zero bulky toolbar chrome)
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
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回相机",
                        tint = Color(0xFFF2F2F4),
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "相册",
                        color = Color(0xFFF5F5F7),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp
                    )
                    val active = jobs.count { it.status == DevelopStatus.QUEUED || it.status == DevelopStatus.DEVELOPING }
                    Text(
                        text = if (active > 0) "正在冲洗 $active 张 · 共 ${jobs.size} 项" else "${jobs.size} 项",
                        color = if (active > 0) Color(0xFFD4A955) else Color(0xFF7D7D87),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Single-photo Album Import -> Darkroom Develop
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF151518))
                            .border(0.6.dp, Color(0xFF282830), RoundedCornerShape(999.dp))
                            .clickable(onClick = onImportAlbumPhoto)
                            .padding(horizontal = 10.dp, vertical = 6.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "导入冲洗", tint = Color(0xFFE8B84B), modifier = Modifier.size(14.dp))
                        Text("导入", color = Color(0xFFEAEAEF), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }

                    // 35mm Darkroom Contact Sheet multi-select toggle
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (contactSelectMode) Color(0xFFE8B84B) else Color(0xFF151518))
                            .border(0.6.dp, if (contactSelectMode) Color(0xFFE8B84B) else Color(0xFF282830), RoundedCornerShape(999.dp))
                            .clickable {
                                contactSelectMode = !contactSelectMode
                                if (!contactSelectMode) selectedForContact = emptyList()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Outlined.GridView,
                            contentDescription = "暗房印样",
                            tint = if (contactSelectMode) Color.Black else Color(0xFFEAEAEF),
                            modifier = Modifier.size(13.5.dp)
                        )
                        Text(
                            text = if (contactSelectMode) "取消" else "印样",
                            color = if (contactSelectMode) Color.Black else Color(0xFFEAEAEF),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Two-Photo Double Exposure Studio
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF151518))
                            .border(0.6.dp, Color(0xFF282830), RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenDoubleExposureStudio)
                            .padding(horizontal = 10.dp, vertical = 6.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.Layers, contentDescription = "双图重曝", tint = Color(0xFFEAEAEF), modifier = Modifier.size(13.5.dp))
                        Text("重曝", color = Color(0xFFEAEAEF), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (jobs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("还没有照片", color = Color(0xFFDCDCE2), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text("返回拍摄，或点击右上角「导入」将相册旧图冲成胶片", color = Color(0xFF72727C), fontSize = 12.sp)
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(top = 2.dp, bottom = if (contactSelectMode) 96.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(jobs, key = { _, job -> job.id }) { index, job ->
                        val selOrder = if (contactSelectMode) selectedForContact.indexOf(job.id) + 1 else 0
                        MinimalGalleryTile(
                            job = job,
                            selectionIndex = selOrder,
                            selectionMode = contactSelectMode,
                            onClick = {
                                if (contactSelectMode) {
                                    if (!job.isVideo && job.status == DevelopStatus.DONE) {
                                        selectedForContact = if (job.id in selectedForContact) {
                                            selectedForContact - job.id
                                        } else if (selectedForContact.size < 9) {
                                            selectedForContact + job.id
                                        } else selectedForContact
                                    }
                                } else {
                                    viewerStartIndex = index
                                }
                            }
                        )
                    }
                }
            }
        }

        // Contact Sheet Multi-Select Bottom Action Dock
        AnimatedVisibility(
            visible = contactSelectMode && viewerStartIndex == null && editingJob == null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEE141418))
                    .border(0.75.dp, Color(0xFFE8B84B).copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "35mm 暗房接触印样",
                        color = Color(0xFFF5F3EE),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "已选 ${selectedForContact.size} / 9 张（选择 2–9 张拼接齿孔底片页）",
                        color = Color(0xFF9C9CA6),
                        fontSize = 10.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selectedForContact.size >= 2) Color(0xFFE8B84B) else Color(0xFF2A2A32))
                        .clickable(enabled = selectedForContact.size >= 2) {
                            val picked = selectedForContact
                            contactSelectMode = false
                            selectedForContact = emptyList()
                            onGenerateContactSheet(picked)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.5.dp)
                ) {
                    Text(
                        text = "生成印样",
                        color = if (selectedForContact.size >= 2) Color.Black else Color(0xFF70707A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2) Smooth Animated Full-Screen Swipeable Pager Viewer
        AnimatedVisibility(
            visible = viewerStartIndex != null && jobs.isNotEmpty(),
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(170)) + scaleOut(targetScale = 0.96f, animationSpec = tween(170))
        ) {
            val startIdx = (viewerStartIndex ?: 0).coerceIn(0, (jobs.size - 1).coerceAtLeast(0))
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
private fun MinimalGalleryTile(
    job: DevelopJob,
    selectionIndex: Int = 0,
    selectionMode: Boolean = false,
    onClick: () -> Unit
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
            .clickable(onClick = onClick)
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
            val isSelectable = !job.isVideo && job.status == DevelopStatus.DONE
            if (!isSelectable) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0x99000000)))
            } else {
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
                        contentDescription = "实况",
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
                        contentDescription = "重曝",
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
                Text("失败", color = Color.White, fontSize = 8.5.sp)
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

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (jobs.size - 1).coerceAtLeast(0)),
        pageCount = { jobs.size }
    )

    var immersiveMode by remember { mutableStateOf(false) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var showingOriginal by remember { mutableStateOf(false) }
    var playingLivePhoto by remember { mutableStateOf(false) }

    var showStockPicker by remember { mutableStateOf(false) }
    var showRecipeEditor by remember { mutableStateOf(false) }
    var showDoubleExpRemix by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val currentIdx = pagerState.currentPage.coerceIn(0, (jobs.size - 1).coerceAtLeast(0))
    val currentJob = jobs[currentIdx]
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
            userScrollEnabled = !currentPageZoomed,
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxSize()
        ) { pageIdx ->
            val job = jobs[pageIdx]
            val isActivePage = pageIdx == pagerState.currentPage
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
                        contentDescription = "返回相册",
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
                                contentDescription = "实况",
                                tint = if (playingLivePhoto) Color.Black else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "实况",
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
                                contentDescription = "按住对比原图",
                                tint = if (showingOriginal) Color.Black else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (showingOriginal) "原图" else "对比",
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
                            label = "编辑",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenEditor(currentJob)
                            }
                        )
                        FloatingDockAction(
                            icon = Icons.Outlined.Filter,
                            label = "换卷",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStockPicker = true
                            }
                        )
                        if (currentJob.isDoubleExposure) {
                            FloatingDockAction(
                                icon = Icons.Outlined.Layers,
                                label = "重混",
                                onClick = { showDoubleExpRemix = true }
                            )
                        } else {
                            FloatingDockAction(
                                icon = Icons.Outlined.AutoFixHigh,
                                label = "配方",
                                onClick = { showRecipeEditor = true }
                            )
                            FloatingDockAction(
                                icon = Icons.Outlined.Layers,
                                label = "叠曝①",
                                onClick = { onUseAsDoubleExposureFirst(currentJob) }
                            )
                        }
                    }

                    FloatingDockAction(
                        icon = Icons.Outlined.Share,
                        label = "分享",
                        onClick = {
                            val out = currentJob.outputPath?.let { File(it) }
                            if (out != null && out.isFile) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = if (currentJob.isVideo) "video/mp4" else "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, if (currentJob.isVideo) "分享视频" else "分享照片"))
                            }
                        }
                    )

                    FloatingDockAction(
                        icon = Icons.Outlined.DeleteOutline,
                        label = "删除",
                        tint = Color(0xFFE06666),
                        onClick = { showDeleteConfirm = true }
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

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = Color(0xFF141418),
            title = {
                Text(
                    text = if (currentJob.isVideo) "删除这段视频？" else "删除这张照片？",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "将移除应用内保存的底片和记录（不影响已存入系统相册的文件）。",
                    color = Color(0xFF9C9CA6),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(currentJob.id)
                    }
                ) {
                    Text("删除", color = Color(0xFFE05C5C), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消", color = Color(0xFFD0D0D8))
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
            .padding(horizontal = 11.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        Text(text = label, color = tint.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Medium)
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
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(32.dp))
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
            Text(job.errorMessage ?: "无可用预览", color = Color(0xFFE06666), fontSize = 13.sp)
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("双重曝光重混", color = Color(0xFFF5F5F7), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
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
                    Text("底片曝光权重", color = Color(0xFFE0E0E6), fontSize = 12.5.sp)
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
                    Text("水平翻转第 1 张底片", color = Color(0xFFF0F0F4), fontSize = 13.sp)
                    Text("对称或反向构图重曝", color = Color(0xFF84848E), fontSize = 11.sp)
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
                Text("应用并重新冲洗", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
