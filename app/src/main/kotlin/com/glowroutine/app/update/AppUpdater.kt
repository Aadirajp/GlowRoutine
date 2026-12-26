package com.glowroutine.app.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val versionTag: String,
    val title: String,
    val notes: String,
    val apkName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class AppUpdateUiState(
    val currentVersionName: String = "1.0",
    val currentVersionCode: Long = 1L,
    val githubRepo: String = "",
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableRelease: ReleaseInfo? = null,
    val downloadedApkPath: String? = null,
    val bannerDismissed: Boolean = false,
    val needsInstallPermission: Boolean = false,
    val statusMessage: String = "Add your GitHub repo (owner/repo) to enable 1-tap updates.",
)

object AppUpdatePolicy {

    private val repoRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    /** Accepts "owner/repo" or a full github.com URL and normalizes to "owner/repo". */
    fun normalizeRepo(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim('/')
            .removeSuffix(".git")
            .trim('/')
        return cleaned.takeIf { repoRegex.matches(it) }
    }

    /** Extracts numeric version parts (e.g. "v1.2.3-beta" -> [1, 2, 3]). */
    fun parseVersionParts(version: String): List<Int> {
        val stripped = version.trim().removePrefix("v").removePrefix("V")
        val matches = Regex("\\d+").findAll(stripped).mapNotNull { it.value.toIntOrNull() }.toList()
        return matches
    }

    /** Returns true when remoteVersion is strictly newer than currentVersion. */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseVersionParts(remoteVersion)
        val current = parseVersionParts(currentVersion)
        if (remote.isEmpty()) return false
        val maxLen = maxOf(remote.size, current.size)
        for (i in 0 until maxLen) {
            val r = remote.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    /** Chooses the best APK asset from a GitHub Release assets list (prefers Gloxy*.apk). */
    fun selectBestApkAsset(assets: List<Triple<String, String, Long>>): Triple<String, String, Long>? {
        val apks = assets.filter { it.first.endsWith(".apk", ignoreCase = true) }
        return apks.firstOrNull { it.first.contains("gloxy", ignoreCase = true) }
            ?: apks.firstOrNull()
    }
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val latestTag: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

class AppUpdater(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCurrentVersion(): Pair<String, Long> {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val name = info.versionName ?: "1.0"
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            name to code
        }.getOrDefault("1.0" to 1L)
    }

    fun canRequestPackageInstalls(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun buildInstallPermissionIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }

    fun buildInstallApkIntent(apkPath: String): Intent {
        val file = File(apkPath)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun checkLatestRelease(rawRepo: String, currentVersion: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val repo = AppUpdatePolicy.normalizeRepo(rawRepo)
                ?: return@withContext UpdateCheckResult.Error("Enter a valid GitHub repo like username/GlowRoutine.")

            val request = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Gloxy-Android-Updater")
                .get()
                .build()

            runCatching {
                client.newCall(request).execute().use { resp ->
                    when (resp.code) {
                        404 -> return@withContext UpdateCheckResult.Error("No published release found for $repo yet.")
                        403 -> return@withContext UpdateCheckResult.Error("GitHub rate limit reached or repo is private.")
                    }
                    if (!resp.isSuccessful) {
                        return@withContext UpdateCheckResult.Error("Update check failed (HTTP ${resp.code}).")
                    }
                    val body = resp.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(body).jsonObject
                    val tag = obj["tag_name"]?.jsonPrimitive?.content.orEmpty()
                    val title = obj["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: tag
                    val notes = obj["body"]?.jsonPrimitive?.content.orEmpty()
                    val rawAssets = obj["assets"]?.jsonArray?.mapNotNull { elem ->
                        val a = elem.jsonObject
                        val name = a["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val url = a["browser_download_url"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val size = a["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                        Triple(name, url, size)
                    }.orEmpty()

                    val bestApk = AppUpdatePolicy.selectBestApkAsset(rawAssets)
                        ?: return@withContext UpdateCheckResult.Error("Latest release ($tag) has no .apk asset attached.")

                    if (AppUpdatePolicy.isNewerVersion(tag, currentVersion)) {
                        UpdateCheckResult.UpdateAvailable(
                            ReleaseInfo(
                                versionTag = tag,
                                title = title,
                                notes = notes,
                                apkName = bestApk.first,
                                downloadUrl = bestApk.second,
                                sizeBytes = bestApk.third,
                            )
                        )
                    } else {
                        UpdateCheckResult.UpToDate(tag)
                    }
                }
            }.getOrElse { err ->
                UpdateCheckResult.Error(err.message ?: "Network error while checking updates.")
            }
        }

    suspend fun downloadApk(
        release: ReleaseInfo,
        onProgress: (Float) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Keep only the latest downloaded APK.
            updatesDir.listFiles()?.forEach { it.delete() }
            val dest = File(updatesDir, "Gloxy-update.apk")

            val request = Request.Builder()
                .url(release.downloadUrl)
                .header("User-Agent", "Gloxy-Android-Updater")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code}).")
                val body = resp.body ?: error("Empty download response.")
                val total = body.contentLength().takeIf { it > 0L } ?: release.sizeBytes.takeIf { it > 0L } ?: -1L
                body.byteStream().use { input ->
                    dest.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0L) {
                                onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            if (!dest.exists() || dest.length() == 0L) error("Downloaded APK is empty.")
            onProgress(1f)
            dest.absolutePath
        }
    }
}
