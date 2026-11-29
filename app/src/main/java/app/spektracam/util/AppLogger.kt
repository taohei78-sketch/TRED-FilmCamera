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
        i("App", "========== TRED 启动 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ==========")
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
            appendLine("=== TRED 崩溃报告 ===")
            appendLine("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine(buildDeviceHeader(context))
            if (runtimeSnapshot.isNotBlank()) {
                appendLine("崩溃前状态: $runtimeSnapshot")
            }
            appendLine("崩溃线程: $threadName")
            appendLine("异常摘要: ${throwable.javaClass.name}: ${throwable.message}")
            appendLine("--- 堆栈详情 ---")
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
            ramText = if (totalMb > 0) "可用 ${availMb}MB / ${totalMb}MB" else "未知",
            isLowRam = lowMem,
            storageFreeGb = freeGb,
            videoCapability = FilmVideoRecorder.probeMaxVideoCapabilitySummary(),
            cameraSummary = cameraSummary.ifBlank { "等待相机初始化" },
            engineSummary = engineSummary.ifBlank { "等待引擎初始化" },
            runtimeSnapshot = runtimeSnapshot.ifBlank { "默认待机" },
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
            val summaryLine = txt.lineSequence().firstOrNull { it.startsWith("异常摘要:") }
                ?: txt.lineSequence().firstOrNull { it.contains("Exception") || it.contains("Error") }
                ?: "检测到未捕获异常"
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.ERROR,
                    title = "检测到历史闪退记录",
                    detail = summaryLine.take(140),
                    suggestion = "点击下方「导出反馈包」发送给开发者，堆栈已自动附带"
                )
            )
        }

        val nativeCrashFile = File(context.filesDir, "native-crash.txt")
        if (nativeCrashFile.isFile && nativeCrashFile.length() > 0L) {
            val head = runCatching { nativeCrashFile.readText().lines().take(3).joinToString(" | ") }.getOrDefault("")
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.ERROR,
                    title = "底层暗房引擎异常中断",
                    detail = head.ifBlank { "检测到原生渲染库崩溃转储" },
                    suggestion = "建议暂时在设置中切换为「JPEG 快速直出」或使用「数码直出」风格，并导出日志排查"
                )
            )
        }

        if (allText.contains("OutOfMemoryError", true) || health.isLowRam) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "可用运行内存偏紧 (${health.ramText})",
                    detail = "后台占用内存较多时，连续拍摄 RAW 底片或高分辨率视频可能变慢",
                    suggestion = "建议清理后台应用，或在设置中关闭「RAW 无损底片」以降低内存压力"
                )
            )
        }

        if (health.storageFreeGb in 0.01f..1.5f) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "存储空间不足 (剩余 ${"%.1f".format(health.storageFreeGb)}GB)",
                    detail = "剩余空间过低可能导致照片、实况或 4K 视频写入失败",
                    suggestion = "建议先清理手机相册或缓存释放空间"
                )
            )
        }

        val camErr = entries.lastOrNull { it.tag == "Camera2Controller" && (it.level == "E" || it.message.contains("Session configure failed")) }
        if (camErr != null) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.WARN,
                    title = "检测到相机镜头会话回落或报错",
                    detail = camErr.message.lines().first().take(130),
                    suggestion = "部分机型副摄限制第三方相机直连物理镜头，软件已自动尝试回退兼容方案"
                )
            )
        }

        val videoErr = entries.lastOrNull { it.tag == "FilmVideoRecorder" && (it.level == "E" || it.message.contains("clamped=true")) }
        if (videoErr != null) {
            findings.add(
                DiagnosticFinding(
                    severity = if (videoErr.level == "E") FindingSeverity.ERROR else FindingSeverity.WARN,
                    title = if (videoErr.level == "E") "视频编码器启动异常" else "视频规格已自动适配硬件上限",
                    detail = videoErr.message.lines().first().take(130),
                    suggestion = "当前设备能力：${health.videoCapability}；推荐选用 1080P 30帧"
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
                    title = "实况封装或相册保存出现警告",
                    detail = liveErr.message.lines().first().take(130),
                    suggestion = "请检查相册存储权限，并将日志导出给开发者进一步核对机型相册兼容"
                )
            )
        }

        if (findings.isEmpty()) {
            findings.add(
                DiagnosticFinding(
                    severity = FindingSeverity.OK,
                    title = "运行状态健康",
                    detail = "未检测到崩溃、相机报错或编码异常 · ${health.videoCapability}",
                    suggestion = "若遇到体验或色彩问题，可选择下方标签并填写说明后导出日志反馈"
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
            "RAM 可用 ${mi.availMem / (1024 * 1024)}MB / 总计 ${mi.totalMem / (1024 * 1024)}MB (lowMem=${mi.lowMemory})"
        }.getOrDefault("RAM 未知")
        val freeGb = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            "%.2fGB".format((stat.availableBlocksLong * stat.blockSizeLong).toDouble() / (1024.0 * 1024.0 * 1024.0))
        }.getOrDefault("未知")
        return buildString {
            append("版本: TRED v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            append("机型: ${Build.BRAND} ${Build.MODEL} (${Build.MANUFACTURER} / ${Build.DEVICE})\n")
            append("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ABI=${Build.SUPPORTED_ABIS.joinToString(",")}\n")
            append("硬件: ${Runtime.getRuntime().availableProcessors()}核 · $memStr · 可用存储 $freeGb")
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
        return if (text.length > maxChars) "...(较早日志已截断)\n" + text.takeLast(maxChars) else text
    }

    fun buildFullDiagnosticReport(
        context: Context,
        issueCategory: String = "",
        userNote: String = ""
    ): String {
        val findings = analyzeKnownIssues(context)
        val sb = StringBuilder()
        sb.appendLine("========================================")
        sb.appendLine("TRED 诊断与问题反馈报告")
        sb.appendLine("导出时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        sb.appendLine("========================================")

        if (issueCategory.isNotBlank() || userNote.isNotBlank()) {
            sb.appendLine("--- 用户反馈摘要 ---")
            if (issueCategory.isNotBlank()) sb.appendLine("问题分类: $issueCategory")
            if (userNote.isNotBlank()) sb.appendLine("现象描述: ${userNote.trim()}")
            sb.appendLine()
        }

        sb.appendLine("--- 自动排查结论 ---")
        findings.forEach { f ->
            sb.appendLine("[${f.severity.name}] ${f.title}: ${f.detail}")
        }
        sb.appendLine()

        sb.appendLine("--- 设备与视频能力 ---")
        sb.appendLine(buildDeviceHeader(context))
        sb.appendLine("视频编码能力: ${FilmVideoRecorder.probeMaxVideoCapabilitySummary()}")
        if (runtimeSnapshot.isNotBlank()) {
            sb.appendLine("当前拍摄状态: $runtimeSnapshot")
        }
        sb.appendLine()

        if (cameraSummary.isNotBlank()) {
            sb.appendLine("--- 相机硬件与镜头拓扑 ---")
            sb.appendLine(cameraSummary.trim())
            sb.appendLine()
        }

        if (engineSummary.isNotBlank()) {
            sb.appendLine("--- 引擎底层自检 ---")
            sb.appendLine(engineSummary.trim())
            sb.appendLine()
        }

        val lastCrash = File(context.filesDir, "logs/last_crash.txt")
        if (lastCrash.isFile) {
            sb.appendLine("--- 最近一次 Java 崩溃记录 ---")
            runCatching { sb.appendLine(lastCrash.readText().take(8000)) }
            sb.appendLine()
        }

        val nativeCrash = File(context.filesDir, "native-crash.txt")
        if (nativeCrash.isFile) {
            sb.appendLine("--- 最近一次 Native 底层崩溃记录 ---")
            runCatching { sb.appendLine(nativeCrash.readText().take(8000)) }
            sb.appendLine()
        }

        val vkLog = File(context.cacheDir, "spk-vk.log")
        if (vkLog.isFile && vkLog.length() > 0) {
            sb.appendLine("--- GPU 渲染运行日志（尾部） ---")
            runCatching { sb.appendLine(vkLog.readText().takeLast(4000)) }
            sb.appendLine()
        }

        sb.appendLine("--- 运行日志记录 ---")
        sb.appendLine(readRecentLogs(context, maxChars = 48000).ifBlank { "(暂无运行日志)" })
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
                append("TRED 诊断反馈")
                if (issueCategory.isNotBlank()) append(" [$issueCategory]")
                append(" (${Build.BRAND} ${Build.MODEL})")
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, "TRED 诊断反馈日志文件，含设备信息、自动排查结论与完整运行记录。")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "分享诊断反馈包给开发者").apply {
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
            cm.setPrimaryClip(ClipData.newPlainText("TRED 诊断日志", buildFullDiagnosticReport(context, issueCategory, userNote)))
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
        i("App", "用户已清空历史诊断日志")
    }
}
