package com.lookup.dictionary.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.lookup.dictionary.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

@Immutable
data class ReleaseUpdateInfo(
    val versionTag: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Checks GitHub Releases for `Sulaiman-Dawood/lookup`, downloads newer signed APKs,
 * and launches Android's package installer via FileProvider.
 */
class AppUpdateService(private val context: Context) {

    suspend fun checkForUpdate(
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "LookUpDictionaryApp/$currentVersionName")
            }
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult.UpToDate
            }
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext UpdateCheckResult.Error("Could not check for updates (HTTP $code)")
            }
            val body = BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
            val release = parseLatestReleaseJson(body)
                ?: return@withContext UpdateCheckResult.UpToDate

            if (isNewerVersion(remote = release.versionName, current = currentVersionName)) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t.message ?: "Unable to reach GitHub releases")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun downloadApk(
        release: ReleaseUpdateInfo,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean up older downloaded APKs
            updatesDir.listFiles()?.forEach { old ->
                if (old.name != release.apkFileName) old.delete()
            }

            val targetFile = File(updatesDir, release.apkFileName)
            val tempFile = File(updatesDir, "${release.apkFileName}.part")

            connection = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LookUpDictionaryApp/${BuildConfig.VERSION_NAME}")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext Result.failure(IllegalStateException("Download failed (HTTP ${connection.responseCode})"))
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
            var downloaded = 0L
            val buffer = ByteArray(16 * 1024)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            check(tempFile.renameTo(targetFile)) { "Failed to finalize downloaded APK" }
            onProgress(1f)
            Result.success(targetFile)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Opens the system package installer for the downloaded APK.
     * Returns false if the user first needs to grant "Install unknown apps" permission.
     */
    fun launchApkInstaller(apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
            return false
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        return true
    }

    internal fun parseLatestReleaseJson(json: String): ReleaseUpdateInfo? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optBoolean("draft", false)) return null

        val tagName = root.optString("tag_name").trim()
        if (tagName.isBlank()) return null

        val assets = root.optJSONArray("assets") ?: return null
        var apkUrl: String? = null
        var apkName = "LookUp-$tagName.apk"
        var apkSize = 0L

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name").trim()
            val url = asset.optString("browser_download_url").trim()
            if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                apkUrl = url
                apkName = name
                apkSize = asset.optLong("size", 0L)
                break
            }
        }
        if (apkUrl.isNullOrBlank()) return null

        return ReleaseUpdateInfo(
            versionTag = tagName,
            versionName = normalizeVersion(tagName),
            releaseNotes = root.optString("body").trim(),
            apkDownloadUrl = apkUrl,
            apkFileName = apkName,
            apkSizeBytes = apkSize,
            htmlUrl = root.optString("html_url").trim()
        )
    }

    internal fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val remoteParts = normalizeVersion(remote).split('.').map { it.toIntOrNull() ?: 0 }
        val currentParts = normalizeVersion(current).split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    companion object {
        const val REPO_OWNER = "Sulaiman-Dawood"
        const val REPO_NAME = "lookup"
        const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    }
}
