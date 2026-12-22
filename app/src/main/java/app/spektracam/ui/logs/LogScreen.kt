// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.logs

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.ui.theme.CamColors
import app.spektracam.util.AppLogger
import app.spektracam.util.FindingSeverity

private enum class LogFilterTab(val label: String) {
    ALL("All"),
    ERRORS("Errors"),
    WARNINGS("Warnings"),
    CAMERA("Camera"),
    ENGINE("Develop Engine"),
    MEDIA("Live Video")
}

private val FEEDBACK_TAGS = listOf(
    "Live Photo",
    "Crashes & Lag",
    "Video Recording",
    "Color & Quality",
    "Lens & Focus",
    "Flash",
    "Double Exposure",
    "Suggestions"
)

/**
 * Flagship Diagnostics, Auto Root-Cause Analyzer & Structured Issue Feedback Center (v2.2.0).
 */
@Composable
fun LogScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    var selectedIssueTag by remember { mutableStateOf(FEEDBACK_TAGS.first()) }
    var userNote by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(LogFilterTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val health = remember(refreshKey) { AppLogger.runHealthCheck(context) }
    val findings = remember(refreshKey) { AppLogger.analyzeKnownIssues(context) }
    val entries = remember(refreshKey) { AppLogger.getStructuredLogs(context).asReversed() }

    val filteredEntries = remember(entries, filterTab, searchQuery) {
        val q = searchQuery.trim()
        entries.filter { e ->
            val tabOk = when (filterTab) {
                LogFilterTab.ALL -> true
                LogFilterTab.ERRORS -> e.level == "E" || e.level == "CRASH"
                LogFilterTab.WARNINGS -> e.level == "W"
                LogFilterTab.CAMERA -> e.tag.contains("Camera", true)
                LogFilterTab.ENGINE -> e.tag.contains("Engine", true) || e.tag.contains("Develop", true) || e.tag.contains("Lut", true)
                LogFilterTab.MEDIA -> e.tag.contains("Video", true) || e.tag.contains("Motion", true)
            }
            val queryOk = q.isBlank() || e.tag.contains(q, true) || e.message.contains(q, true)
            tabOk && queryOk
        }.take(180)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF101116))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Diagnostic Log & Feedback Center", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Auto check-up · issue triage · one-tap feedback bundle", color = CamColors.SilverMuted, fontSize = 11.sp)
            }
            IconButton(onClick = { refreshKey++ }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
            }
            IconButton(onClick = {
                AppLogger.clearLogs(context)
                refreshKey++
                Toast.makeText(context, "Log history cleared", Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Clear", tint = CamColors.SilverMuted)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1) Live Device & Engine Health Dashboard
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF14151C))
                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(health.appVersion, color = CamColors.KodakAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Text("${health.deviceModel} · ${health.androidVersion}", color = CamColors.SilverMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HealthMetricTile(
                        label = "RAM",
                        value = health.ramText,
                        accent = if (health.isLowRam) Color(0xFFFFB74D) else Color(0xFF34D399),
                        modifier = Modifier.weight(1f)
                    )
                    HealthMetricTile(
                        label = "Free Storage",
                        value = "${"%.1f".format(health.storageFreeGb)} GB",
                        accent = if (health.storageFreeGb < 1.5f) Color(0xFFFFB74D) else Color(0xFF38BDF8),
                        modifier = Modifier.weight(0.7f)
                    )
                    HealthMetricTile(
                        label = "Issue Count",
                        value = "${health.errorCount} errors / ${health.warnCount} warnings",
                        accent = if (health.errorCount > 0 || health.hasJavaCrash || health.hasNativeCrash) Color(0xFFEF5350) else Color(0xFF34D399),
                        modifier = Modifier.weight(0.85f)
                    )
                }

                Text(
                    text = "Video encoding capability: ${health.videoCapability}",
                    color = Color(0xFFD2D6DE),
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp
                )
                Text(
                    text = "Current capture config: ${health.runtimeSnapshot}",
                    color = CamColors.SilverMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp
                )
            }

            // 2) Automatic Root-Cause Findings
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Automatic Findings", color = CamColors.SilverMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                findings.forEach { f ->
                    val (bg, borderCol, iconVec, tint) = when (f.severity) {
                        FindingSeverity.ERROR -> Quad(Color(0xFF261416), Color(0xFFEF5350), Icons.Default.Error, Color(0xFFEF5350))
                        FindingSeverity.WARN -> Quad(Color(0xFF241E12), Color(0xFFF59E0B), Icons.Default.Warning, Color(0xFFF59E0B))
                        FindingSeverity.OK -> Quad(Color(0xFF112119), Color(0xFF34D399), Icons.Default.CheckCircle, Color(0xFF34D399))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .border(0.8.dp, borderCol.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(iconVec, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp).padding(top = 1.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(f.detail, color = Color(0xFFD5D8E0), fontSize = 11.sp, lineHeight = 15.5.sp)
                            Spacer(Modifier.height(3.dp))
                            Text("Suggestion: ${f.suggestion}", color = tint.copy(alpha = 0.92f), fontSize = 10.5.sp, lineHeight = 14.5.sp)
                        }
                    }
                }
            }

            // 3) Structured Feedback Form & 1-Tap Export
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF14151C))
                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("Choose an issue type and add a note (attached to the top of the report)", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FEEDBACK_TAGS.forEach { tag ->
                        val sel = selectedIssueTag == tag
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) CamColors.KodakAmber else Color(0xFF21232C))
                                .clickable { selectedIssueTag = tag }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = tag,
                                color = if (sel) Color.Black else Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = userNote,
                    onValueChange = { userNote = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    placeholder = { Text("Optional: briefly describe how it happened (e.g. Live Photo shot with 800T won't open in the gallery)", fontSize = 11.5.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CamColors.KodakAmber,
                        unfocusedBorderColor = Color(0xFF2B2D36),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF101116),
                        unfocusedContainerColor = Color(0xFF101116)
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1.3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .clickable {
                                val ok = AppLogger.shareLogReport(context, selectedIssueTag, userNote)
                                if (!ok) {
                                    AppLogger.copyLogReportToClipboard(context, selectedIssueTag, userNote)
                                    Toast.makeText(context, "Full feedback report copied to clipboard", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(vertical = 12.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Feedback Report (.txt)", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier
                            .weight(0.95f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF22242D))
                            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable {
                                val ok = AppLogger.copyLogReportToClipboard(context, selectedIssueTag, userNote)
                                Toast.makeText(
                                    context,
                                    if (ok) "Diagnostic feedback copied — paste it into WeChat/QQ" else "Copy failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .padding(vertical = 12.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Copy All", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // 4) Interactive Structured Log Console with Filters & Search
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live runtime log (newest first · ${filteredEntries.size} entries shown)", color = CamColors.SilverMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LogFilterTab.entries.forEach { tab ->
                        val sel = filterTab == tab
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) Color.White else Color(0xFF1A1B22))
                                .border(0.7.dp, if (sel) Color.White else Color(0xFF2B2D36), RoundedCornerShape(999.dp))
                                .clickable { filterTab = tab }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = tab.label,
                                color = if (sel) Color.Black else CamColors.SilverMuted,
                                fontSize = 10.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Filter the log by keyword (e.g. MotionPhoto / flash / RAW)", fontSize = 11.5.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CamColors.SilverMuted, modifier = Modifier.size(17.dp)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.White.copy(alpha = 0.45f),
                        unfocusedBorderColor = Color(0xFF262832),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF111218),
                        unfocusedContainerColor = Color(0xFF111218)
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0E0F14))
                            .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (filteredEntries.isEmpty()) {
                            Text("No log entries match the current filter", color = CamColors.SilverMuted, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
                        } else {
                            filteredEntries.forEach { entry ->
                                val lvlColor = when (entry.level) {
                                    "CRASH", "E" -> Color(0xFFEF5350)
                                    "W" -> Color(0xFFF59E0B)
                                    else -> Color(0xFF60A5FA)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 5.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(lvlColor)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${entry.timestamp}  [${entry.level}/${entry.tag}]",
                                            color = lvlColor,
                                            fontSize = 9.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = entry.message,
                                            color = Color(0xFFD5D8E0),
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HealthMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1C1D25))
            .padding(horizontal = 9.dp, vertical = 7.dp)
    ) {
        Text(label, color = CamColors.SilverMuted, fontSize = 9.5.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
