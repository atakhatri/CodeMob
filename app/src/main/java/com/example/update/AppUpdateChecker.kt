package com.example.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class ReleaseUpdateInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long
)

object AppUpdateChecker {

    private val allowedHosts = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun normalizeToLatestReleaseApiUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trim('"', '\'').removeSuffix("/")
        if (trimmed.isEmpty()) return null
        return try {
            val uri = URI(trimmed)
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            val host = uri.host?.lowercase() ?: return null
            if (host == "api.github.com") {
                val path = uri.path.trimEnd('/')
                when {
                    path.endsWith("/releases/latest") -> "https://api.github.com$path"
                    path.endsWith("/releases") -> "https://api.github.com$path/latest"
                    path.contains("/releases/") -> trimmed
                    else -> null
                }
            } else if (host == "github.com") {
                val segs = uri.path.trim('/').split('/').filter { it.isNotEmpty() }
                if (segs.size < 2) return null
                val owner = segs[0]
                val repo = segs[1].removeSuffix(".git")
                "https://api.github.com/repos/$owner/$repo/releases/latest"
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun checkForUpdate(
        configuredReleaseUrl: String,
        currentVersionName: String
    ): Result<ReleaseUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val apiUrl = normalizeToLatestReleaseApiUrl(configuredReleaseUrl)
                ?: return@runCatching null

            val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CodeMob-Android-IDE")
            }
            val body = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Release check failed (HTTP $code)")
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            if (tag.isEmpty()) return@runCatching null

            if (!isNewerVersion(tag, currentVersionName)) {
                return@runCatching null
            }

            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize = 0L
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val dl = asset.optString("browser_download_url", "")
                        if (isAllowedHttpsUrl(dl)) {
                            apkUrl = dl
                            apkName = name
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }
            }

            val htmlUrl = json.optString("html_url", configuredReleaseUrl)
                .takeIf { isAllowedHttpsUrl(it) } ?: configuredReleaseUrl

            ReleaseUpdateInfo(
                tagName = tag,
                title = json.optString("name", tag).ifBlank { tag },
                notes = json.optString("body", "New CodeMob release available on GitHub."),
                htmlUrl = htmlUrl,
                apkDownloadUrl = apkUrl,
                apkFileName = apkName,
                apkSizeBytes = apkSize
            )
        }
    }

    suspend fun downloadReleaseAssetToCache(
        context: Context,
        downloadUrl: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAllowedHttpsUrl(downloadUrl)) { "Blocked download URL outside GitHub hosts" }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "codemob-update.apk" }
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, safeName)

            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "CodeMob-Android-IDE")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("Download failed (HTTP $code)")
                val total = conn.contentLengthLong.coerceAtLeast(1L)
                var copied = 0L
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            copied += read
                            onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            onProgress(1f)
            outFile
        }
    }

    fun isAllowedHttpsUrl(url: String): Boolean {
        return try {
            val uri = URI(url.trim())
            val host = uri.host?.lowercase() ?: return false
            uri.scheme.equals("https", ignoreCase = true) &&
                (host in allowedHosts || host.endsWith(".githubusercontent.com"))
        } catch (_: Exception) {
            false
        }
    }

    fun isNewerVersion(remoteTag: String, localVersion: String): Boolean {
        val rParts = remoteTag.trimStart('v', 'V').substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val lParts = localVersion.trimStart('v', 'V').substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
