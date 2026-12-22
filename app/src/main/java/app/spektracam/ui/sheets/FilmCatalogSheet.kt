// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.sheets

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.model.CustomPreset
import app.spektracam.model.EngineType
import app.spektracam.model.FilmCatalogMemory
import app.spektracam.model.FilmCategory
import app.spektracam.model.FilmStock
import app.spektracam.model.RecommendedLookCatalog
import app.spektracam.ui.components.FilmLiveryRegistry
import app.spektracam.ui.components.RealisticCanisterGraphic
import app.spektracam.ui.theme.CamColors

/**
 * Redesigned Film & Style Library Sheet (v2.2.0):
 * - Curated "Featured" tab & priority ordering putting CineStill 800T (#1) and Fujifilm C200 (#2) at the front!
 * - Spacious vertical darkroom cards (maxLines = 2 full width) so long film names NEVER get cut off!
 * - Pure natural engine labels (Digital Direct / Darkroom Film / Silver-Halide Film), zero competitor branding.
 * - Full-span scrollable header inside LazyVerticalGrid so Landscape & Portrait scroll seamlessly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmCatalogSheet(
    stocks: List<FilmStock>,
    selectedUid: String,
    customPresets: List<CustomPreset> = emptyList(),
    favoriteStockUids: Set<String> = emptySet(),
    recentStockUids: List<String> = emptyList(),
    catalogMemory: FilmCatalogMemory? = null,
    onCatalogMemoryChanged: ((FilmCatalogMemory) -> Unit)? = null,
    onToggleFavorite: ((String) -> Unit)? = null,
    onApplyPreset: ((CustomPreset) -> Unit)? = null,
    onSelect: (FilmStock) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val gridState = rememberLazyGridState()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val haptic = LocalHapticFeedback.current
    var query by remember { mutableStateOf("") }

    val recommendedRank = remember {
        RecommendedLookCatalog.ORDERED_UIDS.withIndex().associate { it.value to it.index }
    }

    // Smart Initial Tab Memory:
    // 1) Restores user's last remembered catalog tab across restarts (never forced back to Featured!).
    // 2) If the currently active stock isn't visible inside the restored filter (e.g. switched via Retro strip
    //    or picked a Custom LUT / Fotufilm roll), automatically locates that stock's engine tab so it is
    //    immediately visible and scrolled right into view!
    val initialMem = remember(selectedUid) {
        val mem = catalogMemory ?: FilmCatalogMemory()
        val active = stocks.firstOrNull { it.uid == selectedUid }
        if (active == null) {
            mem
        } else {
            val activeVisibleInMem = when {
                mem.favoritesOnly -> active.uid in favoriteStockUids
                mem.recentsOnly -> active.uid in recentStockUids
                mem.categoryFilter == FilmCategory.RECOMMENDED && mem.engineFilter == null -> active.uid in recommendedRank
                else -> {
                    val engOk = mem.engineFilter == null || active.engine == mem.engineFilter
                    val catOk = when (mem.categoryFilter) {
                        FilmCategory.ALL -> true
                        FilmCategory.RECOMMENDED -> active.uid in recommendedRank
                        else -> active.category == mem.categoryFilter
                    }
                    engOk && catOk
                }
            }
            if (mem.hasUserVisited && activeVisibleInMem) {
                mem
            } else if (!mem.hasUserVisited && active.uid in recommendedRank) {
                mem
            } else {
                FilmCatalogMemory(
                    engineFilter = active.engine,
                    categoryFilter = FilmCategory.ALL,
                    favoritesOnly = false,
                    recentsOnly = false,
                    hasUserVisited = true
                )
            }
        }
    }

    var engineFilter by remember { mutableStateOf(initialMem.engineFilter) }
    var categoryFilter by remember { mutableStateOf(initialMem.categoryFilter) }
    var favoritesOnly by remember { mutableStateOf(initialMem.favoritesOnly) }
    var recentsOnly by remember { mutableStateOf(initialMem.recentsOnly) }

    fun saveMemory(
        eng: EngineType? = engineFilter,
        cat: FilmCategory = categoryFilter,
        fav: Boolean = favoritesOnly,
        rec: Boolean = recentsOnly
    ) {
        onCatalogMemoryChanged?.invoke(
            FilmCatalogMemory(
                engineFilter = eng,
                categoryFilter = cat,
                favoritesOnly = fav,
                recentsOnly = rec,
                hasUserVisited = true
            )
        )
    }

    val recentStocks = remember(stocks, recentStockUids) {
        if (recentStockUids.isEmpty()) emptyList()
        else {
            val byUid = stocks.associateBy { it.uid }
            recentStockUids.mapNotNull { byUid[it] }
        }
    }

    val filtered = remember(stocks, query, engineFilter, categoryFilter, favoritesOnly, recentsOnly, favoriteStockUids, recentStockUids, recommendedRank) {
        val trimmed = query.trim()
        val base = if (trimmed.isNotBlank()) {
            // Search always searches across ALL looks regardless of active tab
            stocks.filter { st ->
                (engineFilter == null || st.engine == engineFilter) &&
                    (st.name.contains(trimmed, true) ||
                        st.brand.contains(trimmed, true) ||
                        st.subtitle.contains(trimmed, true) ||
                        st.category.label.contains(trimmed, true) ||
                        st.engine.displayName.contains(trimmed, true))
            }
        } else if (recentsOnly) {
            val rankMap = recentStockUids.withIndex().associate { it.value to it.index }
            stocks.filter { it.uid in rankMap }
                .sortedBy { rankMap[it.uid] ?: 9999 }
        } else if (favoritesOnly) {
            stocks.filter { it.uid in favoriteStockUids }
                .sortedBy { recommendedRank[it.uid] ?: 9999 }
        } else if (categoryFilter == FilmCategory.RECOMMENDED && engineFilter == null) {
            stocks
                .filter { it.uid in recommendedRank }
                .sortedBy { recommendedRank[it.uid] ?: Int.MAX_VALUE }
        } else {
            stocks.filter { st ->
                val engineOk = engineFilter == null || st.engine == engineFilter
                val catOk = when (categoryFilter) {
                    FilmCategory.ALL -> true
                    FilmCategory.RECOMMENDED -> st.uid in recommendedRank
                    else -> st.category == categoryFilter
                }
                engineOk && catOk
            }.sortedWith(
                compareBy<FilmStock> { if (it.uid in favoriteStockUids) 0 else 1 }
                    .thenBy { if (it.engine == EngineType.CUSTOM_LUT) 0 else 1 }
                    .thenBy { recommendedRank[it.uid] ?: 9999 }
            )
        }
        base
    }

    // Automatically scroll straight to the currently loaded film roll on open!
    LaunchedEffect(Unit) {
        val targetIdx = filtered.indexOfFirst { it.uid == selectedUid }
        if (targetIdx >= 2) {
            // +1 skips the full-span catalog_header item at index 0
            gridState.scrollToItem(index = targetIdx + 1, scrollOffset = -100)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101115)
    ) {
        app.spektracam.ui.util.UnlockHighRefreshRateForCurrentWindow()
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(if (isLandscape) 4 else 2),
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(if (isLandscape) 0.94f else 0.90f)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            item(key = "catalog_header", span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Style & Film Library",
                                color = Color.White,
                                fontSize = if (isLandscape) 16.sp else 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val customLutTotal = stocks.count { it.engine == EngineType.CUSTOM_LUT }
                            Text(
                                text = if (customLutTotal > 0) {
                                    "${stocks.size} styles · Custom LUT / Darkroom Film / Silver-Halide Film / Digital Direct"
                                } else {
                                    "${stocks.size} styles · Darkroom Film / Silver-Halide Film / Digital Direct"
                                },
                                color = CamColors.SilverMuted,
                                fontSize = 11.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF1D1F26))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${filtered.size} styles",
                                color = CamColors.KodakAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    // Dedicated 1-Tap Pure Camera Mode ("Plain Capture · Unfiltered Original / No Filter")
                    val directStock = remember(stocks) {
                        stocks.firstOrNull { app.spektracam.engine.OpenDrtCameraEngine.isOriginalDirect(it) }
                    }
                    if (directStock != null) {
                        val isDirectActive = selectedUid == directStock.uid
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDirectActive) Color(0xFF23262F) else Color(0xFF15161C))
                                .border(
                                    width = if (isDirectActive) 1.2.dp else 0.7.dp,
                                    color = if (isDirectActive) Color(0xFFE5E7EB) else Color(0xFF2A2C36),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(directStock)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(if (isDirectActive) Color(0xFFE5E7EB) else Color(0xFF23252E)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "ORIG",
                                        color = if (isDirectActive) Color.Black else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Plain Capture · Unfiltered Original (No Filter)",
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "No film grading, no grain, no softness — the camera's pure original output",
                                        color = CamColors.SilverMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isDirectActive) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Unfiltered original enabled",
                                    tint = Color(0xFFE5E7EB),
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    text = "Enable",
                                    color = Color(0xFFD5D7DF),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Saved custom presets strip
                    if (customPresets.isNotEmpty() && onApplyPreset != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            customPresets.forEach { preset ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1F1D17))
                                        .border(0.8.dp, CamColors.KodakAmber.copy(alpha = 0.50f), RoundedCornerShape(10.dp))
                                        .clickable {
                                            onApplyPreset(preset)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Bookmark, contentDescription = null, tint = CamColors.KodakAmber, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Column {
                                        Text(preset.name, color = CamColors.KodakAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text(preset.stockName, color = CamColors.SilverMuted, fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Quick-pick strip of recently / frequently used rolls
                    if (recentStocks.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = CamColors.SilverMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Frequent",
                                    color = CamColors.SilverMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            recentStocks.take(8).forEach { recent ->
                                val isCur = recent.uid == selectedUid
                                val acc = Color(recent.accentColorHex)
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isCur) acc.copy(alpha = 0.22f) else Color(0xFF181920))
                                        .border(
                                            width = if (isCur) 1.dp else 0.6.dp,
                                            color = if (isCur) acc else Color(0xFF2B2D36),
                                            shape = RoundedCornerShape(999.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            saveMemory()
                                            onSelect(recent)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(acc)
                                    )
                                    Text(
                                        text = recent.name,
                                        color = if (isCur) Color.White else Color(0xFFD5D7DF),
                                        fontSize = 11.sp,
                                        fontWeight = if (isCur) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Search film or style (e.g. Warm Sun Pine / GR / 800T / Portra / Natura)", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CamColors.SilverMuted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CamColors.KodakAmber,
                            unfocusedBorderColor = Color(0xFF2A2C34),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = Color(0xFF17181E),
                            unfocusedContainerColor = Color(0xFF17181E)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(Modifier.height(10.dp))

                    // Engine source filter row — Custom LUT placed FIRST at the front!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val customLutCount = stocks.count { it.engine == EngineType.CUSTOM_LUT }
                        if (customLutCount > 0) {
                            CatalogFilterPill(
                                label = "Custom LUT ($customLutCount)",
                                selected = engineFilter == EngineType.CUSTOM_LUT && !recentsOnly && !favoritesOnly,
                                accent = Color(0xFFE5C185),
                                onClick = {
                                    engineFilter = EngineType.CUSTOM_LUT
                                    favoritesOnly = false
                                    recentsOnly = false
                                    if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                                    saveMemory(eng = EngineType.CUSTOM_LUT, cat = categoryFilter, fav = false, rec = false)
                                }
                            )
                        }
                        CatalogFilterPill(
                            label = "All (${stocks.size})",
                            selected = engineFilter == null && !recentsOnly && !favoritesOnly,
                            accent = Color.White,
                            onClick = {
                                engineFilter = null
                                favoritesOnly = false
                                recentsOnly = false
                                saveMemory(eng = null, fav = false, rec = false)
                            }
                        )
                        CatalogFilterPill(
                            label = "Darkroom Film (${stocks.count { it.engine == EngineType.SPEKTRALAB }})",
                            selected = engineFilter == EngineType.SPEKTRALAB && !recentsOnly && !favoritesOnly,
                            accent = CamColors.KodakAmber,
                            onClick = {
                                engineFilter = EngineType.SPEKTRALAB
                                favoritesOnly = false
                                recentsOnly = false
                                if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                                saveMemory(eng = EngineType.SPEKTRALAB, cat = categoryFilter, fav = false, rec = false)
                            }
                        )
                        CatalogFilterPill(
                            label = "Silver-Halide Film (${stocks.count { it.engine == EngineType.FOTUFILM }})",
                            selected = engineFilter == EngineType.FOTUFILM && !recentsOnly && !favoritesOnly,
                            accent = CamColors.FujiGreen,
                            onClick = {
                                engineFilter = EngineType.FOTUFILM
                                favoritesOnly = false
                                recentsOnly = false
                                if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                                saveMemory(eng = EngineType.FOTUFILM, cat = categoryFilter, fav = false, rec = false)
                            }
                        )
                        CatalogFilterPill(
                            label = "Digital Direct (${stocks.count { it.engine == EngineType.OPEN_CAMERA }})",
                            selected = engineFilter == EngineType.OPEN_CAMERA && !recentsOnly && !favoritesOnly,
                            accent = Color(0xFF56CCF2),
                            onClick = {
                                engineFilter = EngineType.OPEN_CAMERA
                                favoritesOnly = false
                                recentsOnly = false
                                if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                                saveMemory(eng = EngineType.OPEN_CAMERA, cat = categoryFilter, fav = false, rec = false)
                            }
                        )
                    }

                    Spacer(Modifier.height(7.dp))

                    // Category filter pills (leading with "Recently Used", "My Favorites" & "Featured"!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (recentStocks.isNotEmpty()) {
                            CatalogFilterPill(
                                label = "Frequent (${recentStocks.size})",
                                selected = recentsOnly,
                                accent = Color(0xFFE5C185),
                                onClick = {
                                    val next = !recentsOnly
                                    recentsOnly = next
                                    if (next) {
                                        favoritesOnly = false
                                        engineFilter = null
                                    }
                                    saveMemory(eng = engineFilter, fav = favoritesOnly, rec = next)
                                }
                            )
                        }
                        if (onToggleFavorite != null) {
                            CatalogFilterPill(
                                label = if (favoriteStockUids.isEmpty()) "★ Favorites" else "★ Favorites (${favoriteStockUids.size})",
                                selected = favoritesOnly,
                                accent = CamColors.KodakAmber,
                                onClick = {
                                    val next = !favoritesOnly
                                    favoritesOnly = next
                                    if (next) {
                                        recentsOnly = false
                                        engineFilter = null
                                    }
                                    saveMemory(eng = engineFilter, fav = next, rec = recentsOnly)
                                }
                            )
                        }
                        FilmCategory.entries.forEach { cat ->
                            val pillAccent = when (cat) {
                                FilmCategory.RECOMMENDED -> CamColors.KodakAmber
                                FilmCategory.CLEAR_AIRY, FilmCategory.RETRO_CAM, FilmCategory.FUJI_SIM -> Color(0xFF56CCF2)
                                else -> Color(0xFFFF6B57)
                            }
                            CatalogFilterPill(
                                label = if (cat == FilmCategory.RECOMMENDED) "★ ${cat.label}" else cat.label,
                                selected = !favoritesOnly && !recentsOnly && categoryFilter == cat,
                                accent = pillAccent,
                                onClick = {
                                    favoritesOnly = false
                                    recentsOnly = false
                                    categoryFilter = cat
                                    if (cat == FilmCategory.RECOMMENDED) engineFilter = null
                                    saveMemory(eng = engineFilter, cat = cat, fav = false, rec = false)
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                }
            }

            items(filtered, key = { it.uid }) { stock ->
                val isSelected = stock.uid == selectedUid
                val accent = Color(stock.accentColorHex)
                val livery = remember(stock.uid) { FilmLiveryRegistry.liveryFor(stock) }
                val recRank = recommendedRank[stock.uid]

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) Color(0xFF232018) else Color(0xFF17181E))
                        .border(
                            width = if (isSelected) 1.5.dp else 0.8.dp,
                            color = if (isSelected) accent else Color(0xFF272932),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            saveMemory()
                            onSelect(stock)
                            onDismiss()
                        }
                        .padding(10.dp)
                ) {
                    // Top Row: Canister / Optical Lens graphic + Brand / Rank / Selected Check
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        RealisticCanisterGraphic(
                            livery = livery,
                            selected = isSelected,
                            engine = stock.engine,
                            width = if (isLandscape) 46.dp else 52.dp,
                            height = if (isLandscape) 44.dp else 50.dp
                        )

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else if (recRank != null && recRank < 4) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(CamColors.KodakAmber.copy(alpha = 0.18f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(Icons.Default.Star, contentDescription = null, tint = CamColors.KodakAmber, modifier = Modifier.size(9.dp))
                                        Text(
                                            text = if (recRank < 2) "Featured" else "Recommended",
                                            color = CamColors.KodakAmber,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (onToggleFavorite != null) {
                                    val isFav = stock.uid in favoriteStockUids
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (isFav) CamColors.KodakAmber.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onToggleFavorite(stock.uid)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = if (isFav) "Remove from favorites" else "Add to favorites",
                                            tint = if (isFav) CamColors.KodakAmber else CamColors.SilverMuted.copy(alpha = 0.72f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stock.brand,
                                    color = accent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Full-width Title (maxLines = 2 -> NEVER truncates film or style names!)
                    Text(
                        text = stock.name,
                        color = Color.White,
                        fontSize = if (isLandscape) 12.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 16.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(3.dp))

                    // Clean subtitle / category line
                    Text(
                        text = if (stock.engine.isDirectDigital) stock.subtitle else "${stock.category.label} · ${stock.engine.displayName}",
                        color = CamColors.SilverMuted,
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogFilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else Color(0xFF1A1B22))
            .border(
                width = 0.9.dp,
                color = if (selected) accent else Color(0xFF2B2D36),
                shape = RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) accent else CamColors.SilverMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}
