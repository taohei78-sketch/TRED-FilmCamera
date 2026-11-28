// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.CustomPreset
import app.spektracam.model.DateStampStyle
import app.spektracam.model.DynamicRangeLevel
import app.spektracam.model.EngineType
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRebateStyle
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import app.spektracam.ui.theme.CamColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeSheet(
    stock: FilmStock?,
    papers: List<PaperMedium>,
    recipe: FilmRecipe,
    customPresets: List<CustomPreset> = emptyList(),
    onSavePreset: ((String) -> Unit)? = null,
    onApplyPreset: ((CustomPreset) -> Unit)? = null,
    onDeletePreset: ((String) -> Unit)? = null,
    onSelectPaper: (String) -> Unit,
    onUpdateRecipe: ((FilmRecipe) -> FilmRecipe, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSaveField by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CamColors.ChassisDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "暗房配方 · ${stock?.name ?: "未选胶片"}",
                        color = CamColors.PaperIvory,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "引擎：${stock?.engine?.displayName ?: "-"}",
                        color = CamColors.SilverMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                if (onSavePreset != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CamColors.KodakAmber.copy(alpha = 0.2f))
                            .border(1.dp, CamColors.KodakAmber, RoundedCornerShape(8.dp))
                            .clickable { showSaveField = !showSaveField }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, tint = CamColors.KodakAmber, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("存为预设", color = CamColors.KodakAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (showSaveField && onSavePreset != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = presetNameInput,
                        onValueChange = { presetNameInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("输入预设名称（如：落日人像）", fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CamColors.KodakAmber,
                            unfocusedBorderColor = CamColors.ChassisBorder,
                            focusedTextColor = CamColors.PaperIvory,
                            unfocusedTextColor = CamColors.PaperIvory
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CamColors.KodakAmber)
                            .clickable {
                                onSavePreset(presetNameInput)
                                presetNameInput = ""
                                showSaveField = false
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text("保存", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Custom Presets quick list
            if (customPresets.isNotEmpty() && onApplyPreset != null) {
                Spacer(Modifier.height(12.dp))
                SectionTitle("已保存的自定义胶片预设 (${customPresets.size})")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    customPresets.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CamColors.ChassisMetal)
                                .border(1.dp, CamColors.ChassisBorder, RoundedCornerShape(8.dp))
                                .clickable { onApplyPreset(preset) }
                                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(preset.name, color = CamColors.PaperIvory, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(preset.stockName, color = CamColors.KodakAmber, fontSize = 9.5.sp)
                            }
                            if (onDeletePreset != null) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "删除预设",
                                    tint = CamColors.SilverMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeletePreset(preset.id) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Smart Auto Exposure / Contrast Mask Dynamic Range Control
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CamColors.ChassisMetal)
                    .border(
                        1.dp,
                        if (recipe.smartExposureEnabled) CamColors.FujiGreen.copy(alpha = 0.6f) else CamColors.ChassisBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("高光保护与宽容度", color = CamColors.PaperIvory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (recipe.smartExposureEnabled) "高反差光线下自动兼顾亮部与暗部细节"
                            else "已关闭：保留胶片原本的高反差影调",
                            color = CamColors.SilverMuted,
                            fontSize = 10.5.sp
                        )
                    }
                    Switch(
                        checked = recipe.smartExposureEnabled,
                        onCheckedChange = { on -> onUpdateRecipe({ it.copy(smartExposureEnabled = on) }, false) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CamColors.FujiGreen,
                            checkedTrackColor = CamColors.FujiGreen.copy(alpha = 0.35f)
                        )
                    )
                }
                if (recipe.smartExposureEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DynamicRangeLevel.entries.forEach { lvl ->
                            ChipItem(
                                text = "宽容度 · ${lvl.label}",
                                selected = recipe.dynamicRangeLevel == lvl,
                                accent = CamColors.FujiGreen,
                                onClick = { onUpdateRecipe({ it.copy(dynamicRangeLevel = lvl) }, false) }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Output Paper / Optical Finish with plain-Chinese explanation
            SectionTitle(
                if (stock?.engine == EngineType.OPEN_CAMERA) {
                    "成片质感 / 镜片风格 (${papers.size})"
                } else {
                    "成片相纸 (${papers.size})"
                }
            )
            Text(
                text = if (stock?.engine == EngineType.OPEN_CAMERA) {
                    "控制照片的表面光感，如自然通透、黑柔光晕、微反差或柔暖纸感。"
                } else {
                    "相当于传统暗房扩印所用的相纸，不同相纸会改变成片的反差、暗部色偏与纸基冷暖。"
                },
                color = CamColors.SilverMuted,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                papers.forEach { p ->
                    ChipItem(
                        text = p.name,
                        selected = recipe.paperId == p.id,
                        accent = CamColors.KodakAmber,
                        onClick = { onSelectPaper(p.id) }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            SectionTitle("画面比例")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilmGate.entries.forEach { g ->
                    ChipItem(
                        text = g.label,
                        selected = recipe.gate == g,
                        accent = CamColors.PaperIvory,
                        onClick = { onUpdateRecipe({ it.copy(gate = g) }, false) }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            SectionTitle("底片格式")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CapturePipelineMode.entries.forEach { mode ->
                    ChipItem(
                        text = mode.label,
                        selected = recipe.captureMode == mode,
                        accent = CamColors.LeicaRed,
                        onClick = { onUpdateRecipe({ it.copy(captureMode = mode) }, false) }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            RecipeSlider(
                label = "胶片强度",
                valueText = "${(recipe.filmStrength * 100).roundToInt()}%",
                value = recipe.filmStrength,
                range = 0f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(filmStrength = v) }, false) }
            )
            RecipeSlider(
                label = "暗房曝光 (EV)",
                valueText = "%+.1f EV".format(recipe.exposureEv),
                value = recipe.exposureEv,
                range = -2f..2f,
                onChange = { v -> onUpdateRecipe({ it.copy(exposureEv = v) }, true) }
            )
            RecipeSlider(
                label = "色温白平衡 (冷 ↔ 暖)",
                valueText = "${recipe.approxKelvin()}K",
                value = recipe.warmth,
                range = -1f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(warmth = v) }, false) }
            )
            RecipeSlider(
                label = "色彩偏移 (绿 ↔ 品红)",
                valueText = "%+.2f".format(recipe.tint),
                value = recipe.tint,
                range = -1f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(tint = v) }, false) }
            )
            RecipeSlider(
                label = "银盐颗粒",
                valueText = "${(recipe.grainAmount * 100).roundToInt()}%",
                value = recipe.grainAmount,
                range = 0f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(grainAmount = v) }, false) }
            )
            RecipeSlider(
                label = "胶片光晕 (Halation)",
                valueText = "${(recipe.halationAmount * 100).roundToInt()}%",
                value = recipe.halationAmount,
                range = 0f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(halationAmount = v) }, false) }
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CamColors.ChassisMetal)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("自动画廊白框", color = CamColors.PaperIvory, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("按当前画面比例自动留出纯白画框", color = CamColors.SilverMuted, fontSize = 11.sp)
                }
                Switch(
                    checked = recipe.whiteBorderEnabled,
                    onCheckedChange = { checked ->
                        onUpdateRecipe(
                            {
                                it.copy(
                                    whiteBorderEnabled = checked,
                                    rebateEnabled = if (checked) false else it.rebateEnabled,
                                    rebateStyle = if (checked) FilmRebateStyle.OFF else it.rebateStyle
                                )
                            },
                            false
                        )
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White)
                )
            }

            Spacer(Modifier.height(12.dp))

            SectionTitle("胶片黑边样式 · 1:1 复原 (${recipe.activeRebateStyle.label})")
            Text(
                text = recipe.activeRebateStyle.desc,
                color = CamColors.SilverMuted,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilmRebateStyle.entries.forEach { style ->
                    val selected = recipe.activeRebateStyle == style
                    ChipItem(
                        text = style.shortLabel,
                        selected = selected,
                        accent = CamColors.KodakAmber,
                        onClick = {
                            onUpdateRecipe(
                                {
                                    it.copy(
                                        rebateStyle = style,
                                        rebateEnabled = style != FilmRebateStyle.OFF,
                                        whiteBorderEnabled = if (style != FilmRebateStyle.OFF) false else it.whiteBorderEnabled
                                    )
                                },
                                false
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            SectionTitle("石英日期水印")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateStampStyle.entries.forEach { ds ->
                    ChipItem(
                        text = ds.label,
                        selected = recipe.dateStampStyle == ds,
                        accent = CamColors.LcdOrange,
                        onClick = { onUpdateRecipe({ it.copy(dateStampStyle = ds) }, false) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = CamColors.SilverMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun ChipItem(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.2f) else CamColors.ChassisMetal)
            .border(1.dp, if (selected) accent else CamColors.ChassisBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = if (selected) accent else CamColors.PaperIvory,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun RecipeSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = CamColors.PaperIvory, fontSize = 12.sp)
            Text(valueText, color = CamColors.KodakAmber, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = CamColors.KodakAmber,
                activeTrackColor = CamColors.KodakAmber,
                inactiveTrackColor = CamColors.ChassisBorder
            )
        )
    }
}
