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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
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
import app.spektracam.model.FilmCategory
import app.spektracam.model.FilmStock
import app.spektracam.model.RecommendedLookCatalog
import app.spektracam.ui.components.FilmLiveryRegistry
import app.spektracam.ui.components.RealisticCanisterGraphic
import app.spektracam.ui.theme.CamColors

/**
 * Redesigned Film & Style Library Sheet (v2.2.0):
 * - Curated "精选推荐" tab & priority ordering putting CineStill 800T (#1) and Fujifilm C200 (#2) at the front!
 * - Spacious vertical darkroom cards (maxLines = 2 full width) so long film names NEVER get cut off!
 * - Pure natural Chinese engine labels (数码直出 / 暗房胶片 / 银盐胶卷), zero competitor branding.
 * - Full-span scrollable header inside LazyVerticalGrid so Landscape & Portrait scroll seamlessly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmCatalogSheet(
    stocks: List<FilmStock>,
    selectedUid: String,
    customPresets: List<CustomPreset> = emptyList(),
    favoriteStockUids: Set<String> = emptySet(),
    onToggleFavorite: ((String) -> Unit)? = null,
    onApplyPreset: ((CustomPreset) -> Unit)? = null,
    onSelect: (FilmStock) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val haptic = LocalHapticFeedback.current
    var query by remember { mutableStateOf("") }
    var engineFilter by remember { mutableStateOf<EngineType?>(null) }
    var categoryFilter by remember { mutableStateOf(FilmCategory.RECOMMENDED) }
    var favoritesOnly by remember { mutableStateOf(false) }

    val recommendedRank = remember {
        RecommendedLookCatalog.ORDERED_UIDS.withIndex().associate { it.value to it.index }
    }

    val filtered = remember(stocks, query, engineFilter, categoryFilter, favoritesOnly, favoriteStockUids, recommendedRank) {
        val trimmed = query.trim()
        val base = if (trimmed.isNotBlank()) {
            // Search always searches across ALL 104 looks regardless of active tab
            stocks.filter { st ->
                (engineFilter == null || st.engine == engineFilter) &&
                    (st.name.contains(trimmed, true) ||
                        st.brand.contains(trimmed, true) ||
                        st.subtitle.contains(trimmed, true) ||
                        st.category.label.contains(trimmed, true) ||
                        st.engine.displayName.contains(trimmed, true))
            }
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
                    .thenBy { recommendedRank[it.uid] ?: 9999 }
            )
        }
        base
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101115)
    ) {
        LazyVerticalGrid(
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
                                text = "风格与胶卷库",
                                color = Color.White,
                                fontSize = if (isLandscape) 16.sp else 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "共 ${stocks.size} 款 · 数码直出 / 暗房胶片 / 银盐胶卷",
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
                                text = "共 ${filtered.size} 款",
                                color = CamColors.KodakAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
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

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("搜索胶卷或风格（如 800T / C200 / 海盐 / NC / CCD）", fontSize = 12.sp) },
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

                    // Engine source filter row (100% clean Chinese labels!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CatalogFilterPill(
                            label = "全部 (${stocks.size})",
                            selected = engineFilter == null,
                            accent = Color.White,
                            onClick = { engineFilter = null }
                        )
                        CatalogFilterPill(
                            label = "数码直出 (${stocks.count { it.engine == EngineType.OPEN_CAMERA }})",
                            selected = engineFilter == EngineType.OPEN_CAMERA,
                            accent = Color(0xFF56CCF2),
                            onClick = {
                                engineFilter = EngineType.OPEN_CAMERA
                                if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                            }
                        )
                        CatalogFilterPill(
                            label = "暗房胶片 (${stocks.count { it.engine == EngineType.SPEKTRALAB }})",
                            selected = engineFilter == EngineType.SPEKTRALAB,
                            accent = CamColors.KodakAmber,
                            onClick = {
                                engineFilter = EngineType.SPEKTRALAB
                                if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                            }
                        )
                        CatalogFilterPill(
                            label = "银盐胶卷 (${stocks.count { it.engine == EngineType.FOTUFILM }})",
                            selected = engineFilter == EngineType.FOTUFILM,
                            accent = CamColors.FujiGreen,
                            onClick = {
                                engineFilter = EngineType.FOTUFILM
                                if (categoryFilter == FilmCategory.RECOMMENDED) categoryFilter = FilmCategory.ALL
                            }
                        )
                    }

                    Spacer(Modifier.height(7.dp))

                    // Category filter pills (leading with "我的收藏" & "精选推荐"!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onToggleFavorite != null) {
                            CatalogFilterPill(
                                label = if (favoriteStockUids.isEmpty()) "★ 收藏" else "★ 收藏 (${favoriteStockUids.size})",
                                selected = favoritesOnly,
                                accent = CamColors.KodakAmber,
                                onClick = {
                                    favoritesOnly = !favoritesOnly
                                    if (favoritesOnly) engineFilter = null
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
                                selected = !favoritesOnly && categoryFilter == cat,
                                accent = pillAccent,
                                onClick = {
                                    favoritesOnly = false
                                    categoryFilter = cat
                                    if (cat == FilmCategory.RECOMMENDED) engineFilter = null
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
                                        contentDescription = "已选中",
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
                                            text = if (recRank < 2) "主打" else "推荐",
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
                                            contentDescription = if (isFav) "取消收藏" else "收藏胶卷",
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
                        text = if (stock.engine == EngineType.OPEN_CAMERA) stock.subtitle else "${stock.category.label} · ${stock.engine.displayName}",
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
