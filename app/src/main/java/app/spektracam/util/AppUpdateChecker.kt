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

data class DownloadMirrorInfo(
    val githubReleaseUrl: String = AppUpdateChecker.DEFAULT_GITHUB_RELEASES_URL,
    val githubApkUrl: String = AppUpdateChecker.DEFAULT_GITHUB_RELEASES_URL,
    val quarkUrl: String = AppUpdateChecker.DEFAULT_QUARK_URL,
    val baiduUrl: String = AppUpdateChecker.DEFAULT_BAIDU_URL,
    val baiduCode: String = AppUpdateChecker.DEFAULT_BAIDU_CODE,
    val xunleiUrl: String = AppUpdateChecker.DEFAULT_XUNLEI_URL,
    val xunleiCode: String = AppUpdateChecker.DEFAULT_XUNLEI_CODE
)

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(
        val currentVersion: String,
        val checkedAt: String,
        val sourceLabel: String = "",
        val mirrors: DownloadMirrorInfo = DownloadMirrorInfo()
    ) : UpdateCheckState()

    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseNotes: String,
        val downloadUrl: String,
        val sourceLabel: String = "",
        val mirrors: DownloadMirrorInfo = DownloadMirrorInfo()
    ) : UpdateCheckState()

    data class OfflineOrNoRelease(
        val currentVersion: String,
        val hint: String,
        val mirrors: DownloadMirrorInfo = DownloadMirrorInfo()
    ) : UpdateCheckState()
}

/**
 * Resilient Multi-Source In-App Update Checker for TRED (v2.7.2+):
 * Queries 4 independent sources so updates work reliably BOTH inside Mainland China (without VPN)
 * AND globally (even if GitHub REST API hits the 60 req/hr unauthenticated rate limit!):
 *
 * 1) GitHub Releases REST API (`api.github.com/repos/taohei78-sketch/TRED/releases/latest`)
 * 2) China-fast jsDelivr Fastly CDN (`fastly.jsdelivr.net/gh/taohei78-sketch/TRED@main/version.json`)
 * 3) Backup jsDelivr CDN (`cdn.jsdelivr.net/gh/taohei78-sketch/TRED@main/version.json`)
 * 4) Zero-rate-limit GitHub Releases HTTP 302 redirect (`github.com/taohei78-sketch/TRED/releases/latest`)
 *    + `raw.githubusercontent.com/taohei78-sketch/TRED/main/version.json`
 *
 * Whenever multiple sources succeed, picks the highest version number and merges all 4 download
 * channels (GitHub direct APK + Quark + Baidu + Xunlei cloud drives)!
 */
object AppUpdateChecker {

    private const val TAG = "AppUpdateChecker"
    private const val REPO_OWNER = "taohei78-sketch"
    private const val REPO_NAME = "TRED-FilmCamera"

    const val DEFAULT_GITHUB_RELEASES_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val DEFAULT_QUARK_URL = "https://pan.quark.cn/s/a8e7d3a99c0d"
    const val DEFAULT_BAIDU_URL = "https://pan.baidu.com/s/1l9oqalVzudltzAp-PXvTTg?pwd=TRED"
    const val DEFAULT_BAIDU_CODE = "TRED"
    const val DEFAULT_XUNLEI_URL = "https://pan.xunlei.com/s/VP7YYbcSBL7s6ZdEhH6ZaLehA1?pwd=uc4g"
    const val DEFAULT_XUNLEI_CODE = "uc4g"

    private const val RELEASES_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val CDN_FASTLY_VERSION_URL = "https://fastly.jsdelivr.net/gh/$REPO_OWNER/$REPO_NAME@main/version.json"
    private const val CDN_JSDELIVR_VERSION_URL = "https://cdn.jsdelivr.net/gh/$REPO_OWNER/$REPO_NAME@main/version.json"
    private const val RAW_GITHUB_VERSION_URL = "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/version.json"

    private data class RemoteReleaseInfo(
        val version: String,
        val notes: String,
        val sourceLabel: String,
        val mirrors: DownloadMirrorInfo
    )

    suspend fun checkLatestVersion(): UpdateCheckState = withContext(Dispatchers.IO) {
        val current = BuildConfig.VERSION_NAME
        val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())

        // Try China-fast CDN manifest & GitHub Releases API cleanly; pick highest detected version!
        val candidates = mutableListOf<RemoteReleaseInfo>()

        // 1) Fastly jsDelivr CDN (blazingly fast across Mainland China without VPN, includes cloud drive URLs!)
        fetchVersionManifest(CDN_FASTLY_VERSION_URL, "Mirror node")?.let { candidates.add(it) }

        // 2) GitHub Releases official REST API (auto-tracks any newly published GitHub Release immediately!)
        fetchGithubReleasesApi()?.let { candidates.add(it) }

        // 3) Fallbacks if both primary sources failed (rate limit / network block)
        if (candidates.isEmpty()) {
            fetchVersionManifest(CDN_JSDELIVR_VERSION_URL, "Backup mirror")?.let { candidates.add(it) }
        }
        if (candidates.isEmpty()) {
            fetchVersionManifest(RAW_GITHUB_VERSION_URL, "GitHub source")?.let { candidates.add(it) }
        }
        if (candidates.isEmpty()) {
            fetchGithubLatestRedirect()?.let { candidates.add(it) }
        }

        if (candidates.isEmpty()) {
            AppLogger.w(TAG, "All update check endpoints unreachable")
            return@withContext UpdateCheckState.OfflineOrNoRelease(
                currentVersion = current,
                hint = "Could not reach the update server — use the mirrors or QQ group below to get the latest build",
                mirrors = DownloadMirrorInfo()
            )
        }

        // Pick the newest version among all reachable sources
        var best = candidates.first()
        for (c in candidates.drop(1)) {
            if (isNewerVersion(c.version, best.version)) {
                best = c
            }
        }
        // Merge best cloud-drive mirror URLs (from version.json) with best GitHub APK URL (from Releases API)
        val mergedMirrors = DownloadMirrorInfo(
            githubReleaseUrl = candidates.firstOrNull { it.mirrors.githubReleaseUrl.contains("/releases/tag/") }?.mirrors?.githubReleaseUrl
                ?: best.mirrors.githubReleaseUrl,
            githubApkUrl = candidates.firstOrNull { it.mirrors.githubApkUrl.endsWith(".apk", true) }?.mirrors?.githubApkUrl
                ?: best.mirrors.githubApkUrl,
            quarkUrl = candidates.firstOrNull { it.mirrors.quarkUrl.isNotBlank() }?.mirrors?.quarkUrl ?: DEFAULT_QUARK_URL,
            baiduUrl = candidates.firstOrNull { it.mirrors.baiduUrl.isNotBlank() }?.mirrors?.baiduUrl ?: DEFAULT_BAIDU_URL,
            baiduCode = candidates.firstOrNull { it.mirrors.baiduCode.isNotBlank() }?.mirrors?.baiduCode ?: DEFAULT_BAIDU_CODE,
            xunleiUrl = candidates.firstOrNull { it.mirrors.xunleiUrl.isNotBlank() }?.mirrors?.xunleiUrl ?: DEFAULT_XUNLEI_URL,
            xunleiCode = candidates.firstOrNull { it.mirrors.xunleiCode.isNotBlank() }?.mirrors?.xunleiCode ?: DEFAULT_XUNLEI_CODE
        )

        AppLogger.i(TAG, "Update check OK: current=$current latest=${best.version} via=${best.sourceLabel}")
        if (isNewerVersion(best.version, current)) {
            UpdateCheckState.UpdateAvailable(
                currentVersion = current,
                latestVersion = best.version,
                releaseNotes = best.notes.ifBlank { "Includes image quality tuning, feature upgrades and stability fixes" },
                downloadUrl = mergedMirrors.githubApkUrl,
                sourceLabel = best.sourceLabel,
                mirrors = mergedMirrors
            )
        } else {
            UpdateCheckState.UpToDate(
                currentVersion = current,
                checkedAt = ts,
                sourceLabel = best.sourceLabel,
                mirrors = mergedMirrors
            )
        }
    }

    private fun fetchGithubReleasesApi(): RemoteReleaseInfo? {
        return runCatching {
            val conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "TRED-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                AppLogger.i(TAG, "GitHub API HTTP $code (falling back to CDN/redirect)")
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val rawTag = json.optString("tag_name", "").trim()
            val latest = rawTag.removePrefix("v").removePrefix("V").trim()
            if (latest.isBlank()) return null

            val notes = cleanMarkdownNotes(json.optString("body", ""))
            val htmlUrl = json.optString("html_url", DEFAULT_GITHUB_RELEASES_URL)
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
            RemoteReleaseInfo(
                version = latest,
                notes = notes,
                sourceLabel = "GitHub",
                mirrors = DownloadMirrorInfo(
                    githubReleaseUrl = htmlUrl,
                    githubApkUrl = apkUrl
                )
            )
        }.onFailure {
            AppLogger.i(TAG, "GitHub API skipped: ${it.message}")
        }.getOrNull()
    }

    private fun fetchVersionManifest(urlStr: String, label: String): RemoteReleaseInfo? {
        return runCatching {
            // Append cache-busting minute bucket so CDN serves fresh version.json promptly
            val cacheKey = System.currentTimeMillis() / 60_000L
            val fullUrl = "$urlStr?t=$cacheKey"
            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "TRED-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val ver = json.optString("versionName", "").trim().removePrefix("v").removePrefix("V")
            if (ver.isBlank()) return null

            val notes = json.optString("releaseNotes", "").trim().take(500)
            val mirrors = DownloadMirrorInfo(
                githubReleaseUrl = json.optString("githubReleaseUrl", DEFAULT_GITHUB_RELEASES_URL).ifBlank { DEFAULT_GITHUB_RELEASES_URL },
                githubApkUrl = json.optString("githubApkUrl", DEFAULT_GITHUB_RELEASES_URL).ifBlank { DEFAULT_GITHUB_RELEASES_URL },
                quarkUrl = json.optString("quarkUrl", DEFAULT_QUARK_URL).ifBlank { DEFAULT_QUARK_URL },
                baiduUrl = json.optString("baiduUrl", DEFAULT_BAIDU_URL).ifBlank { DEFAULT_BAIDU_URL },
                baiduCode = json.optString("baiduCode", DEFAULT_BAIDU_CODE).ifBlank { DEFAULT_BAIDU_CODE },
                xunleiUrl = json.optString("xunleiUrl", DEFAULT_XUNLEI_URL).ifBlank { DEFAULT_XUNLEI_URL },
                xunleiCode = json.optString("xunleiCode", DEFAULT_XUNLEI_CODE).ifBlank { DEFAULT_XUNLEI_CODE }
            )
            RemoteReleaseInfo(version = ver, notes = notes, sourceLabel = label, mirrors = mirrors)
        }.onFailure {
            AppLogger.i(TAG, "Manifest $label skipped: ${it.message}")
        }.getOrNull()
    }

    /**
     * Zero-rate-limit GitHub Releases HTTP 302 Location probe:
     * Works even when `api.github.com` returns 403 rate limit!
     */
    private fun fetchGithubLatestRedirect(): RemoteReleaseInfo? {
        return runCatching {
            val conn = (URL(DEFAULT_GITHUB_RELEASES_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "TRED-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location") ?: ""
            conn.disconnect()
            if (code in 300..399 && loc.contains("/releases/tag/")) {
                val tag = loc.substringAfter("/releases/tag/").substringBefore("?").trim()
                val ver = tag.removePrefix("v").removePrefix("V").trim()
                if (ver.isNotBlank()) {
                    return RemoteReleaseInfo(
                        version = ver,
                        notes = "TRED v$ver is available — download and install from GitHub directly or a fast mirror.",
                        sourceLabel = "GitHub",
                        mirrors = DownloadMirrorInfo(
                            githubReleaseUrl = loc,
                            githubApkUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/TRED-$tag-arm64.apk"
                        )
                    )
                }
            }
            null
        }.getOrNull()
    }

    private fun cleanMarkdownNotes(raw: String): String {
        return raw
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace("**", "")
            .replace("`", "")
            .trim()
            .take(420)
    }

    fun isNewerVersion(remote: String, local: String): Boolean {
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
