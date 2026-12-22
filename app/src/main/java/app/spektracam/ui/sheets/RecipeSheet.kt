// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.sheets

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.spektracam.engine.RecipeShareCodec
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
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
    onImportRecipeCode: ((String) -> Boolean)? = null,
    onSelectPaper: (String) -> Unit,
    onUpdateRecipe: ((FilmRecipe) -> FilmRecipe, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSaveField by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }
    var importCodeInput by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CamColors.ChassisDark
    ) {
        app.spektracam.ui.util.UnlockHighRefreshRateForCurrentWindow()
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
                        text = "Darkroom Recipe · ${stock?.name ?: "No Film Selected"}",
                        color = CamColors.PaperIvory,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Engine: ${stock?.engine?.displayName ?: "-"}",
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
                        Text("Save as Preset", color = CamColors.KodakAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
                        placeholder = { Text("Enter a preset name (e.g. Sunset Portrait)", fontSize = 12.sp) },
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
                        Text("Save", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Shareable Film Recipe Codes & 4:5 Darkroom Recipe Poster Card Bar (v2.8.0)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(CamColors.ChassisMetal)
                        .border(0.7.dp, CamColors.ChassisBorder, RoundedCornerShape(9.dp))
                        .clickable {
                            val snippet = RecipeShareCodec.buildShareSnippet(recipe, stock?.name ?: "TRED Film")
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("TRED Recipe Code", snippet))
                            Toast.makeText(context, "Recipe code copied — send it to friends", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = CamColors.KodakAmber, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Code", color = CamColors.PaperIvory, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(CamColors.ChassisMetal)
                        .border(0.7.dp, CamColors.ChassisBorder, RoundedCornerShape(9.dp))
                        .clickable {
                            val activePaperName = papers.firstOrNull { it.id == recipe.paperId }?.name ?: recipe.paperId
                            scope.launch {
                                val cardFile = withContext(Dispatchers.IO) {
                                    val bmp = RecipeShareCodec.renderRecipeCardBitmap(recipe, stock, activePaperName)
                                    val out = File(context.cacheDir, "TRED_RecipeCard_${System.currentTimeMillis()}.jpg")
                                    try {
                                        FileOutputStream(out).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 95, fos) }
                                        if (out.isFile && out.length() > 512L) out else null
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                if (cardFile != null) {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cardFile)
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/jpeg"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_TEXT, RecipeShareCodec.buildShareSnippet(recipe, stock?.name ?: "TRED Film"))
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share TRED Film Recipe Card"))
                                } else {
                                    Toast.makeText(context, "Failed to build the recipe card", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = Color(0xFFD8D6CE), modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share Recipe Card", color = CamColors.PaperIvory, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }

                if (onImportRecipeCode != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(CamColors.ChassisMetal)
                            .border(0.7.dp, CamColors.KodakAmber.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                importCodeInput = if (clipText.contains("TRED1:")) clipText else ""
                                importError = null
                                showImportDialog = true
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.ContentPasteGo, contentDescription = null, tint = CamColors.KodakAmber, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import Code", color = CamColors.KodakAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Custom Presets quick list
            if (customPresets.isNotEmpty() && onApplyPreset != null) {
                Spacer(Modifier.height(12.dp))
                SectionTitle("Saved custom film presets (${customPresets.size})")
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
                                    contentDescription = "Delete Preset",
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
                        Text("Highlight Protect & Dynamic Range", color = CamColors.PaperIvory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (recipe.smartExposureEnabled) "Balances highlight and shadow detail automatically in high-contrast light"
                            else "Off: keeps the film's own high-contrast look",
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
                                text = "Dynamic range · ${lvl.label}",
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
                if (stock?.engine?.isDirectDigital == true) {
                    "Output Texture / Lens Style (${papers.size})"
                } else {
                    "Photo Paper (${papers.size})"
                }
            )
            Text(
                text = if (stock?.engine?.isDirectDigital == true) {
                    "Controls the surface feel of the photo: natural clarity, black-mist glow, micro-contrast or soft warm paper."
                } else {
                    "Like the paper used in a traditional darkroom enlarger — each paper changes contrast, shadow cast and paper-base warmth."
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

            SectionTitle("Aspect Ratio")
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

            SectionTitle("Negative Format")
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
                label = "Film Strength",
                valueText = "${(recipe.filmStrength * 100).roundToInt()}%",
                value = recipe.filmStrength,
                range = 0f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(filmStrength = v) }, false) }
            )
            RecipeSlider(
                label = "Darkroom Exposure (EV)",
                valueText = "%+.1f EV".format(recipe.exposureEv),
                value = recipe.exposureEv,
                range = -2f..2f,
                onChange = { v -> onUpdateRecipe({ it.copy(exposureEv = v) }, true) }
            )
            RecipeSlider(
                label = "White Balance (cool ↔ warm)",
                valueText = "${recipe.approxKelvin()}K",
                value = recipe.warmth,
                range = -1f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(warmth = v) }, false) }
            )
            RecipeSlider(
                label = "Color Shift (green ↔ magenta)",
                valueText = "%+.2f".format(recipe.tint),
                value = recipe.tint,
                range = -1f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(tint = v) }, false) }
            )
            RecipeSlider(
                label = "Silver Grain",
                valueText = "${(recipe.grainAmount * 100).roundToInt()}%",
                value = recipe.grainAmount,
                range = 0f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(grainAmount = v) }, false) }
            )
            RecipeSlider(
                label = "Film Halation (Halation)",
                valueText = "${(recipe.halationAmount * 100).roundToInt()}%",
                value = recipe.halationAmount,
                range = 0f..1f,
                onChange = { v -> onUpdateRecipe({ it.copy(halationAmount = v) }, false) }
            )

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CamColors.ChassisMetal)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto Gallery White Border", color = CamColors.PaperIvory, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Automatically adds a pure white border for the current aspect ratio", color = CamColors.SilverMuted, fontSize = 11.sp)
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

                if (recipe.whiteBorderEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("White border bottom EXIF film plate", color = CamColors.PaperIvory, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Text("Prints TRED · film name with focal length / shutter / ISO centred at the bottom", color = CamColors.SilverMuted, fontSize = 10.5.sp)
                        }
                        Switch(
                            checked = recipe.whiteBorderExifEnabled,
                            onCheckedChange = { checked ->
                                onUpdateRecipe({ it.copy(whiteBorderExifEnabled = checked) }, false)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = CamColors.KodakAmber)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            RecipeApplePaletteSection(recipe = recipe, onUpdateRecipe = onUpdateRecipe)

            Spacer(Modifier.height(12.dp))

            SectionTitle("Film border style · 1:1 recreation (${recipe.activeRebateStyle.label})")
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

            SectionTitle("Quartz Date Stamp")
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

    if (showImportDialog && onImportRecipeCode != null) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = Color(0xFF141418),
            title = {
                Text("Paste TRED Recipe Code", color = CamColors.PaperIvory, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste the whole shared text containing TRED1: and it is detected automatically (no need to trim the surrounding text).",
                        color = CamColors.SilverMuted,
                        fontSize = 11.5.sp
                    )
                    OutlinedTextField(
                        value = importCodeInput,
                        onValueChange = {
                            importCodeInput = it
                            importError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 5,
                        placeholder = { Text("Paste TRED1:... recipe code", fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CamColors.KodakAmber,
                            unfocusedBorderColor = CamColors.ChassisBorder,
                            focusedTextColor = CamColors.PaperIvory,
                            unfocusedTextColor = CamColors.PaperIvory
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                    if (importError != null) {
                        Text(importError!!, color = Color(0xFFFF6B6B), fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (onImportRecipeCode(importCodeInput)) {
                            showImportDialog = false
                            onDismiss()
                        } else {
                            importError = "No valid TRED1 recipe code found — check that the copy was complete"
                        }
                    }
                ) {
                    Text("Apply", color = CamColors.KodakAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel", color = CamColors.SilverMuted)
                }
            }
        )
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

@Composable
private fun RecipeApplePaletteSection(
    recipe: FilmRecipe,
    onUpdateRecipe: ((FilmRecipe) -> FilmRecipe, Boolean) -> Unit
) {
    var expanded by remember { mutableStateOf(recipe.isApplePaletteActive) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CamColors.ChassisMetal)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                app.spektracam.ui.components.ApplePaletteGlyphIcon(
                    tint = if (recipe.isApplePaletteActive) Color(0xFFFFD60A) else CamColors.SilverMuted,
                    size = 15.dp
                )
                Column {
                    Text(
                        text = "Apple Photographic Style Palette",
                        color = CamColors.PaperIvory,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    val summary = if (recipe.isApplePaletteActive) {
                        "${recipe.appleStylePreset.label} · Tone ${(recipe.appleTone * 100).roundToInt()} · Color ${(recipe.appleColor * 100).roundToInt()} · Palette ${(recipe.applePalette * 100).roundToInt()}"
                    } else {
                        "Off · tap to open the lossless 2D palette fine-tuning"
                    }
                    Text(text = summary, color = CamColors.SilverMuted, fontSize = 10.5.sp)
                }
            }
            Text(
                text = if (expanded) "Collapse" else "Expand",
                color = if (recipe.isApplePaletteActive) Color(0xFFFFD60A) else CamColors.SilverMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (expanded) {
            app.spektracam.ui.components.ApplePaletteControlPad(
                preset = recipe.appleStylePreset,
                tone = recipe.appleTone,
                color = recipe.appleColor,
                palette = recipe.applePalette,
                onSelectPreset = { p ->
                    onUpdateRecipe(
                        {
                            it.copy(
                                appleStylePreset = p,
                                appleTone = p.defaultTone,
                                appleColor = p.defaultColor,
                                applePalette = p.defaultPalette
                            )
                        },
                        false
                    )
                },
                onUpdateToneColor = { t, c ->
                    onUpdateRecipe({ it.copy(appleTone = t, appleColor = c) }, false)
                },
                onUpdatePalette = { pal ->
                    onUpdateRecipe({ it.copy(applePalette = pal) }, false)
                },
                onReset = {
                    onUpdateRecipe(
                        {
                            it.copy(
                                appleStylePreset = app.spektracam.model.AppleStylePreset.STANDARD,
                                appleTone = 0f,
                                appleColor = 0f,
                                applePalette = 0f
                            )
                        },
                        false
                    )
                },
                onClose = { expanded = false },
                compact = true
            )
        }
    }
}
