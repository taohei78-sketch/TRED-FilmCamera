// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.util

import app.spektracam.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(val currentVersion: String, val checkedAt: String) : UpdateCheckState()
    data class UpdateAvailable(
        val latestVersion: String,
        val releaseNotes: String,
        val downloadUrl: String
    ) : UpdateCheckState()
    data class OfflineOrNoRelease(val currentVersion: String, val hint: String) : UpdateCheckState()
}

/**
 * Real-time in-app version update checker for TRED.
 * Queries GitHub Releases API cleanly over HTTPS with short timeouts and graceful fallback
 * to the official TRED QQ release groups when offline or before a public GitHub release is published.
 */
object AppUpdateChecker {

    private const val TAG = "AppUpdateChecker"
    // Primary GitHub Releases API endpoint for TRED releases
    private const val RELEASES_API_URL = "https://api.github.com/repos/taohei78-sketch/TRED/releases/latest"

    suspend fun checkLatestVersion(): UpdateCheckState = withContext(Dispatchers.IO) {
        val current = BuildConfig.VERSION_NAME
        val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        try {
            val conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5500
                readTimeout = 5500
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "TRED-Android/$current")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val json = JSONObject(body)
                val rawTag = json.optString("tag_name", "").trim()
                val latest = rawTag.removePrefix("v").removePrefix("V").ifBlank { current }
                val notes = json.optString("body", "包含画质优化与问题修复").trim().take(320)
                val htmlUrl = json.optString("html_url", "https://github.com/taohei78-sketch/TRED/releases")
                // Prefer direct APK asset URL if attached to release
                var apkUrl = htmlUrl
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", htmlUrl)
                            break
                        }
                    }
                }
                AppLogger.i(TAG, "Update check OK: current=$current latest=$latest")
                if (isNewerVersion(latest, current)) {
                    UpdateCheckState.UpdateAvailable(
                        latestVersion = latest,
                        releaseNotes = notes.ifBlank { "发现 TRED v$latest 新版本" },
                        downloadUrl = apkUrl
                    )
                } else {
                    UpdateCheckState.UpToDate(currentVersion = current, checkedAt = ts)
                }
            } else {
                conn.disconnect()
                AppLogger.i(TAG, "Update check HTTP $code (treating v$current as current build)")
                UpdateCheckState.UpToDate(
                    currentVersion = current,
                    checkedAt = "$ts · 交流群同步内测"
                )
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Update check network unavailable: ${t.message}")
            UpdateCheckState.OfflineOrNoRelease(
                currentVersion = current,
                hint = "暂无法连接更新服务器（网络受限），可在下方 QQ 交流群获取最新安装包"
            )
        }
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        val rParts = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val lParts = local.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }
}
