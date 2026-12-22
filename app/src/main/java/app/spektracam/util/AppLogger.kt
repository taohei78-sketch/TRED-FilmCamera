// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.util

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.Log
import androidx.core.content.FileProvider
import app.spektracam.BuildConfig
import app.spektracam.gl.FilmVideoRecorder
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val timestamp: String,
    val level: String,
    val tag: String,
    val message: String
)

enum class FindingSeverity {
    OK,
    WARN,
    ERROR
}

data class DiagnosticFinding(
    val severity: FindingSeverity,
    val title: String,
    val detail: String,
    val suggestion: String
)

data class DeviceHealthSnapshot(
    val appVersion: String,
    val deviceModel: String,
    val androidVersion: String,
    val ramText: String,
    val isLowRam: Boolean,
    val storageFreeGb: Float,
    val videoCapability: String,
    val cameraSummary: String,
    val engineSummary: String,
    val runtimeSnapshot: String,
    val errorCount: Int,
    val warnCount: Int,
    val hasJavaCrash: Boolean,
    val hasNativeCrash: Boolean
)

/**
 * Industry-Leading Diagnostic, Health-Check & Issue-Feedback Logger for TRED (v2.2.0).
 * - Persistent 512KB rotating ring buffer + in-memory structured entries for instant filtering/search.
 * - Real-time hardware & codec self-check (RAM, Storage, Camera2 topology, AVC video caps, engines).
 * - Automatic root-cause analysis scanning Java/Native crashes & runtime logs into plain-Chinese cards.
 * - Feedback report generator embedding user-selected category, issue notes, live camera config,
 *   root-cause summary, crash stacks, and full logs for 1-tap Share (.txt) or Clipboard Copy.
 */
object AppLogger {

    private const val MAX_LOG_BYTES = 512 * 1024L
    private const val MAX_MEM_ENTRIES = 600
    private val lock = Any()
    private val tsFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val fileTsFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val memEntries = ArrayDeque<LogEntry>(MAX_MEM_ENTRIES + 16)

    @Volatile private var logDir: File? = null
    @Volatile private var engineSummary: String = ""
    @Volatile private var cameraSummary: String = ""
    @Volatile private var runtimeSnapshot: String = ""

    fun init(context: Context) {
        val dir = File(context.filesDir, "logs").apply { mkdirs() }
        logDir = dir
        i("App", "========== TRED start v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ==========")
        i("Device", buildDeviceHeader(context))
    }

    fun setEngineSummary(summary: String) {
        engineSummary = summary
    }

    fun setCameraSummary(summary: String) {
        cameraSummary = summary
    }

    fun setRuntimeSnapshot(snapshot: String) {
        runtimeSnapshot = snapshot
    }

    fun i(tag: String, msg: String) {
        Log.i(tag, msg)
        append("I", tag, msg)
    }

    fun w(tag: String, msg: String, t: Throwable? = null) {
        if (t != null) Log.w(tag, msg, t) else Log.w(tag, msg)
        append("W", tag, if (t != null) "$msg | ${t.javaClass.simpleName}: ${t.message}" else msg)
    }

    fun e(tag: String, msg: String, t: Throwable? = null) {
        if (t != null) Log.e(tag, msg, t) else Log.e(tag, msg)
        val full = if (t != null) "$msg\n${Log.getStackTraceString(t)}" else msg
        append("E", tag, full)
    }

    fun recordCrash(context: Context, threadName: String, throwable: Throwable): File {
        val dir = File(context.filesDir, "logs").apply { mkdirs() }
        logDir = dir
        val stack = Log.getStackTraceString(throwable)
        val crashHeader = buildString {
            appendLine("=== TRED Crash Report ===")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine(buildDeviceHeader(context))
            if (runtimeSnapshot.isNotBlank()) {
                appendLine("State before crash: $runtimeSnapshot")
            }
            appendLine("Crashing thread: $threadName")
            appendLine("Exception summary: ${throwable.javaClass.name}: ${throwable.message}")
            appendLine("--- Stack trace ---")
            appendLine(stack)
        }
        append("CRASH", "Uncaught", "Thread=$threadName ${throwable.javaClass.simpleName}: ${throwable.message}\n$stack")
        val crashFile = File(dir, "last_crash.txt")
        runCatching { crashFile.writeText(crashHeader) }
        runCatching { File(context.filesDir, "last-crash.txt").writeText(crashHeader) }
        return crashFile
    }

    private fun append(level: String, tag: String, msg: String) {
        val ts = synchronized(tsFormat) { tsFormat.format(Date()) }
        synchronized(lock) {
            if (memEntries.size >= MAX_MEM_ENTRIES) {
                memEntries.removeFirst()
            }
            memEntries.addLast(LogEntry(ts, level, tag, msg))

            val dir = logDir ?: return
            try {
                val cur = File(dir, "runtime.log")
                if (cur.exists() && cur.length() > MAX_LOG_BYTES) {
                    val prev = File(dir, "runtime.prev.log")
                    if (prev.exists()) prev.delete()
                    cur.renameTo(prev)
                }
                FileWriter(cur, true).use { fw ->
                    fw.append(ts).append(" [").append(level).append('/').append(tag).append("] ")
                        .append(msg).append('\n')
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun getStructuredLogs(context: Context): List<LogEntry> {
        synchronized(lock) {
            if (memEntries.isNotEmpty()) return memEntries.toList()
        }
        // Parse persisted log lines if app restarted cleanly and memory buffer is small
        val raw = readRecentLogs(context, maxChars = 48000)
        val parsed = mutableListOf<LogEntry>()
        val regex = Regex("""^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+\[([A-Z]+)/([^\]]+)]\s?(.*)$""")
        raw.lineSequence().forEach { line ->
            val m = regex.matchEntire(line)
            if (m != null) {
                parsed.add(LogEntry(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]))
            } else if (parsed.isNotEmpty() && line.isNotBlank()) {
                val last = parsed.removeAt(parsed.lastIndex)
                parsed.add(last.copy(message = "${last.message}\n$line"))
            }
        }
        return parsed.takeLast(MAX_MEM_ENTRIES)
    }

    fun runHealthCheck(context: Context): DeviceHealthSnapshot {
        var availMb = 0L
        var totalMb = 0L
        var lowMem = false
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            availMb = mi.availMem / (1024 * 1024)
            totalMb = mi.totalMem / (1024 * 1024)
            lowMem = mi.lowMemory || availMb < 1200L
        }
        val freeGb = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            (stat.availableBlocksLong * stat.blockSizeLong).toFloat() / (1024f * 1024f * 1024f)
        }.getOrDefault(0f)

        val entries = getStructuredLogs(context)
        val errCnt = entries.count { it.level == "E" || it.level == "CRASH" }
        val warnCnt = entries.count { it.level == "W" }
        val hasJavaCrash = File(context.filesDir, "logs/last_crash.txt").isFile
        val hasNativeCrash = File(context.filesDir, "native-crash.txt").isFile

        return DeviceHealthSnapshot(
            appVersion = "TRED v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            deviceModel = "${Build.BRAND} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            ramText = if (totalMb > 0) "Available ${availMb}MB / ${totalMb}MB" else "Unknown",
            isLowRam = lowMem,
            storageFreeGb = freeGb,
            videoCapability = FilmVideoRecorder.probeMaxVideoCapabilitySummary(),
            cameraSummary = cameraSummary.ifBlank { "Waiting for camera init" },
            engineSummary = engineSummary.ifBlank { "Waiting for engine init" },
            runtimeSnapshot = runtimeSnapshot.ifBlank { "Idle" },
            errorCount = errCnt,
            warnCount = warnCnt,
            hasJavaCrash = hasJavaCrash,
            hasNativeCrash = hasNativeCrash
        )
    }

    /**
     * Automatic root-cause analysis scanning crashes, hardware telemetry, and runtime logs
     * so developers and users immediately see WHAT went wrong and WHY.
     */
    fun analyzeKnownIssues(context: Context): List<DiagnosticFinding> {
        val findings = mutableListOf<DiagnosticFinding>()
        val health = runHealthCheck(context)
        val entries = getStructuredLogs(context)
        val allText = entries.joinToString("\n") { "[${it.level}/${it.tag}] ${it.message}" }

        val javaCrashFile = File(context.filesDir, "logs/last_crash.txt")
        if (javaCrashFile.isFile) {
            val txt = runCatching { javaCrashFile.readText() }.getOrDefault("")
            val summaryLine = txt.lineSequence().firstOrNull { it.startsWith("Exception summary:") || it.startsWith("异常摘要:") }
                ?: txt.lineSequence().firstOrNull { it.contains("Exception") || it.contains("Error") }
                ?: "Uncaught exception detected"
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.ERROR,
                    title = "Previous crash records detected",
                    detail = summaryLine.take(140),
                    suggestion = "Tap “Export Feedback Bundle” below to send it to the developer; the stack trace is attached automatically"
                )
            )
        }

        val nativeCrashFile = File(context.filesDir, "native-crash.txt")
        if (nativeCrashFile.isFile && nativeCrashFile.length() > 0L) {
            val head = runCatching { nativeCrashFile.readText().lines().take(3).joinToString(" | ") }.getOrDefault("")
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.ERROR,
                    title = "Native darkroom engine aborted",
                    detail = head.ifBlank { "Native render library crash dump detected" },
                    suggestion = "Try switching to “Fast JPEG Output” in Settings or using a “Digital Direct” style for now, then export the logs"
                )
            )
        }

        if (allText.contains("OutOfMemoryError", true) || health.isLowRam) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "Available RAM is tight (${health.ramText})",
                    detail = "With heavy background memory use, continuous RAW negative capture or high-resolution video may slow down",
                    suggestion = "Close background apps or turn off “RAW Lossless Negative” in Settings to reduce memory pressure"
                )
            )
        }

        if (health.storageFreeGb in 0.01f..1.5f) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "Low storage (remaining ${"%.1f".format(health.storageFreeGb)}GB)",
                    detail = "Very low free space can make photo, Live Photo or 4K video writes fail",
                    suggestion = "Clean up the gallery or cache to free space"
                )
            )
        }

        val camErr = entries.lastOrNull { it.tag == "Camera2Controller" && (it.level == "E" || it.message.contains("Session configure failed")) }
        if (camErr != null) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "Camera lens session fallback or error detected",
                    detail = camErr.message.lines().first().take(130),
                    suggestion = "On some devices the secondary cameras block third-party access to physical lenses, so the app fell back to a compatibility path"
                )
            )
        }

        val videoErr = entries.lastOrNull { it.tag == "FilmVideoRecorder" && (it.level == "E" || it.message.contains("clamped=true")) }
        if (videoErr != null) {
            findings.add(
                DiagnosticFinding(
                    severity = if (videoErr.level == "E") FindingSeverity.ERROR else FindingSeverity.WARN,
                    title = if (videoErr.level == "E") "Video encoder failed to start" else "Video specs were adapted to the hardware limit",
                    detail = videoErr.message.lines().first().take(130),
                    suggestion = "Device capability: ${health.videoCapability}; 1080P 30fps is recommended"
                )
            )
        }

        val liveErr = entries.lastOrNull {
            (it.tag == "MotionPhotoMuxer" || it.tag == "DevelopQueue") &&
                (it.level == "E" || it.level == "W") &&
                (it.message.contains("Motion", true) || it.message.contains("MediaStore", true))
        }
        if (liveErr != null) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "Warning while packaging the Live Photo or saving to the gallery",
                    detail = liveErr.message.lines().first().take(130),
                    suggestion = "Check gallery storage permission and export the logs so the developer can verify device gallery compatibility"
                )
            )
        }

        if (findings.isEmpty()) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.OK,
                    title = "Runtime health OK",
                    detail = "No crashes, camera errors or encoder issues detected · ${health.videoCapability}",
                    suggestion = "If you hit a UX or color issue, pick a tag below, add a note and export the log"
                )
            )
        }
        return findings
    }

    fun buildDeviceHeader(context: Context): String {
        val memStr = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            "RAM available ${mi.availMem / (1024 * 1024)}MB / total ${mi.totalMem / (1024 * 1024)}MB (lowMem=${mi.lowMemory})"
        }.getOrDefault("RAM unknown")
        val freeGb = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            "%.2fGB".format((stat.availableBlocksLong * stat.blockSizeLong).toDouble() / (1024.0 * 1024.0 * 1024.0))
        }.getOrDefault("Unknown")
        return buildString {
            append("Version: TRED v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            append("Device: ${Build.BRAND} ${Build.MODEL} (${Build.MANUFACTURER} / ${Build.DEVICE})\n")
            append("OS: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ABI=${Build.SUPPORTED_ABIS.joinToString(",")}\n")
            append("Hardware: ${Runtime.getRuntime().availableProcessors()} cores · $memStr · free storage $freeGb")
        }
    }

    fun readRecentLogs(context: Context, maxChars: Int = 24000): String {
        val dir = File(context.filesDir, "logs")
        val cur = File(dir, "runtime.log")
        val prev = File(dir, "runtime.prev.log")
        val sb = StringBuilder()
        if (prev.isFile) {
            runCatching { sb.append(prev.readText()) }
        }
        if (cur.isFile) {
            runCatching { sb.append(cur.readText()) }
        }
        val text = sb.toString()
        return if (text.length > maxChars) "...(earlier log entries truncated)\n" + text.takeLast(maxChars) else text
    }

    fun buildFullDiagnosticReport(
        context: Context,
        issueCategory: String = "",
        userNote: String = ""
    ): String {
        val findings = analyzeKnownIssues(context)
        val sb = StringBuilder()
        sb.appendLine("========================================")
        sb.appendLine("TRED Diagnostics & Feedback Report")
        sb.appendLine("Exported: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        sb.appendLine("========================================")

        if (issueCategory.isNotBlank() || userNote.isNotBlank()) {
            sb.appendLine("--- User feedback summary ---")
            if (issueCategory.isNotBlank()) sb.appendLine("Category: $issueCategory")
            if (userNote.isNotBlank()) sb.appendLine("Description: ${userNote.trim()}")
            sb.appendLine()
        }

        sb.appendLine("--- Automatic findings ---")
        findings.forEach { f ->
            sb.appendLine("[${f.severity.name}] ${f.title}: ${f.detail}")
        }
        sb.appendLine()

        sb.appendLine("--- Device & video capability ---")
        sb.appendLine(buildDeviceHeader(context))
        sb.appendLine("Video encoding capability: ${FilmVideoRecorder.probeMaxVideoCapabilitySummary()}")
        if (runtimeSnapshot.isNotBlank()) {
            sb.appendLine("Current capture state: $runtimeSnapshot")
        }
        sb.appendLine()

        if (cameraSummary.isNotBlank()) {
            sb.appendLine("--- Camera hardware & lens topology ---")
            sb.appendLine(cameraSummary.trim())
            sb.appendLine()
        }

        if (engineSummary.isNotBlank()) {
            sb.appendLine("--- Native engine self-check ---")
            sb.appendLine(engineSummary.trim())
            sb.appendLine()
        }

        val lastCrash = File(context.filesDir, "logs/last_crash.txt")
        if (lastCrash.isFile) {
            sb.appendLine("--- Last Java crash record ---")
            runCatching { sb.appendLine(lastCrash.readText().take(8000)) }
            sb.appendLine()
        }

        val nativeCrash = File(context.filesDir, "native-crash.txt")
        if (nativeCrash.isFile) {
            sb.appendLine("--- Last native crash record ---")
            runCatching { sb.appendLine(nativeCrash.readText().take(8000)) }
            sb.appendLine()
        }

        val vkLog = File(context.cacheDir, "spk-vk.log")
        if (vkLog.isFile && vkLog.length() > 0) {
            sb.appendLine("--- GPU render log (tail) ---")
            runCatching { sb.appendLine(vkLog.readText().takeLast(4000)) }
            sb.appendLine()
        }

        sb.appendLine("--- Runtime log ---")
        sb.appendLine(readRecentLogs(context, maxChars = 48000).ifBlank { "(no runtime log yet)" })
        return sb.toString()
    }

    fun exportReportFile(
        context: Context,
        issueCategory: String = "",
        userNote: String = ""
    ): File {
        val safeModel = Build.MODEL.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
        val ts = synchronized(fileTsFormat) { fileTsFormat.format(Date()) }
        val exportDir = File(context.cacheDir, "log_exports").apply { mkdirs() }
        exportDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        val file = File(exportDir, "TRED_Diag_${safeModel}_${ts}.txt")
        file.writeText(buildFullDiagnosticReport(context, issueCategory, userNote))
        return file
    }

    fun shareLogReport(
        context: Context,
        issueCategory: String = "",
        userNote: String = ""
    ): Boolean {
        return try {
            val file = exportReportFile(context, issueCategory, userNote)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val subject = buildString {
                append("TRED Diagnostic Feedback")
                if (issueCategory.isNotBlank()) append(" [$issueCategory]")
                append(" (${Build.BRAND} ${Build.MODEL})")
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, "TRED diagnostic feedback log with device info, automatic findings and the full runtime log.")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Share the diagnostic bundle with the developer").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (t: Throwable) {
            e("AppLogger", "shareLogReport failed", t)
            false
        }
    }

    fun copyLogReportToClipboard(
        context: Context,
        issueCategory: String = "",
        userNote: String = ""
    ): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TRED Diagnostic Log", buildFullDiagnosticReport(context, issueCategory, userNote)))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun clearLogs(context: Context) {
        synchronized(lock) {
            memEntries.clear()
            runCatching { File(context.filesDir, "logs/runtime.log").delete() }
            runCatching { File(context.filesDir, "logs/runtime.prev.log").delete() }
            runCatching { File(context.filesDir, "logs/last_crash.txt").delete() }
            runCatching { File(context.filesDir, "last-crash.txt").delete() }
            runCatching { File(context.filesDir, "native-crash.txt").delete() }
        }
        i("App", "User cleared the diagnostic log history")
    }
}
