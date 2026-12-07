package com.example.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

data class ReleaseUpdateInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long
)

data class InstalledAppVersion(
    val versionName: String,
    val versionCode: Long
)

object AppUpdateChecker {

    private val allowedHosts = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getInstalledVersion(context: Context): InstalledAppVersion {
        return try {
            val pm = context.packageManager
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val name = info.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
            InstalledAppVersion(versionName = name, versionCode = code)
        } catch (_: Exception) {
            InstalledAppVersion(
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE.toLong()
            )
        }
    }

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

            val req = Request.Builder()
                .url(apiUrl)
                .get()
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "CodeMob-Android-IDE")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .build()

            val body = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Release check failed (HTTP ${resp.code})")
                }
                resp.body?.string().orEmpty()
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
        expectedSizeBytes: Long = 0L,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAllowedHttpsUrl(downloadUrl)) { "Blocked download URL outside GitHub hosts" }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "codemob-update.apk" }
                .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Remove older cached APK files so storage stays clean
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile) old.delete()
            }

            val tempFile = File(updatesDir, "$safeName.tmp")
            val outFile = File(updatesDir, safeName)

            val req = Request.Builder()
                .url(downloadUrl)
                .get()
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "CodeMob-Android-IDE")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("APK download failed (HTTP ${resp.code})")
                }
                val finalUrl = resp.request.url.toString()
                require(isAllowedHttpsUrl(finalUrl)) { "Blocked redirect outside GitHub hosts" }

                val body = resp.body ?: error("Empty download response body")
                val total = when {
                    body.contentLength() > 0L -> body.contentLength()
                    expectedSizeBytes > 0L -> expectedSizeBytes
                    else -> -1L
                }

                var copied = 0L
                body.byteStream().use { input ->
                    tempFile.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            copied += read
                            if (total > 0L) {
                                onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 0.99f))
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (outFile.exists()) outFile.delete()
            if (!tempFile.renameTo(outFile)) {
                tempFile.copyTo(outFile, overwrite = true)
                tempFile.delete()
            }

            validateDownloadedApk(context, outFile).getOrThrow()
            onProgress(1f)
            outFile
        }
    }

    fun validateDownloadedApk(context: Context, apkFile: File): Result<PackageInfo> = runCatching {
        require(apkFile.exists() && apkFile.length() > 10_000L) {
            "Downloaded APK is missing or incomplete (${apkFile.length()} bytes)."
        }
        val header = ByteArray(4)
        apkFile.inputStream().use { it.read(header) }
        val isZip = header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
        require(isZip) { "Downloaded file is not a valid APK package." }

        val pm = context.packageManager
        val archiveInfo: PackageInfo = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        }) ?: error("Android could not parse the downloaded APK package.")

        require(archiveInfo.packageName == context.packageName) {
            "APK package ID mismatch (${archiveInfo.packageName} != ${context.packageName})."
        }
        archiveInfo
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun buildDirectInstallIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val contentUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("CodeMob APK Update", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchDirectInstall(context: Context, apkFile: File): Result<Unit> = runCatching {
        require(apkFile.exists()) { "Downloaded APK file was cleared from cache. Please tap Update Now again." }
        val intent = buildDirectInstallIntent(context, apkFile)
        context.startActivity(intent)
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
