package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A published GitHub Release that carries an installable APK asset. */
data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
)

/** Outcome of comparing the latest public release with the installed version. */
sealed interface UpdateCheckResult {
    data class NewerAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val latestVersion: String) : UpdateCheckResult
    /** No release yet, or the latest release has no .apk asset attached. */
    data object NoReleasePublished : UpdateCheckResult
}

/**
 * Token-free self-updater backed by the public GitHub Releases API.
 *
 * Only unauthenticated requests are made (no Authorization header), so this works for
 * anyone who installed the app, as long as the releases repository is public.
 */
class AppUpdateRepository(context: Context) {

    private val appContext = context.applicationContext

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    private val updatesDir: File get() = File(appContext.cacheDir, UPDATES_DIR_NAME)

    /** Queries `releases/latest` (no token) and compares it with the installed build. */
    suspend fun checkForUpdate(): UpdateCheckResult {
        val latest = fetchLatestRelease() ?: return UpdateCheckResult.NoReleasePublished
        return if (isNewerVersion(latest.versionName, currentVersionName)) {
            UpdateCheckResult.NewerAvailable(latest)
        } else {
            UpdateCheckResult.UpToDate(latest.versionName)
        }
    }

    /** Latest published release with an APK asset, or null when none is published yet. */
    suspend fun fetchLatestRelease(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "DailyPrayerAlarm-Updater/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            when {
                // 404: no release published yet (or the repository is not public)
                response.code == 404 -> return@withContext null
                response.code == 403 || response.code == 429 ->
                    throw UpdateServerException("GitHub rate limit (HTTP ${response.code})")
                !response.isSuccessful -> throw UpdateServerException("GitHub API HTTP ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            if (json.optBoolean("draft") || json.optBoolean("prerelease")) return@withContext null

            val assets = json.optJSONArray("assets") ?: return@withContext null
            var apk: JSONObject? = null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apk = asset
                    break
                }
            }
            apk ?: return@withContext null

            val tag = json.optString("tag_name")
            ReleaseInfo(
                tagName = tag,
                versionName = tag.trim().removePrefix("v").removePrefix("V"),
                title = json.optString("name").ifBlank { tag },
                notes = json.optString("body"),
                apkUrl = apk.getString("browser_download_url"),
                apkName = apk.optString("name"),
                apkSizeBytes = apk.optLong("size", -1L),
            )
        }
    }

    /**
     * Downloads the release APK into `cacheDir/updates/`, reporting progress in 0f..1f
     * (or -1f when the total size is unknown).
     */
    suspend fun downloadApk(
        release: ReleaseInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = updatesDir.apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // drop older downloads
        val target = File(dir, "update-${release.versionName.sanitizeForFileName()}.apk")
        val partial = File(dir, target.name + ".part")

        val request = Request.Builder()
            .url(release.apkUrl)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "DailyPrayerAlarm-Updater/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Download HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty download body")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastReported = -1
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                            }
                        } else {
                            onProgress(-1f)
                        }
                    }
                }
            }
        }
        if (!partial.renameTo(target)) throw IOException("Could not finalize downloaded APK")
        onProgress(1f)
        target
    }

    /** Android 8+: the user must allow this app to install unknown apps. */
    fun canInstallPackages(): Boolean = appContext.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${appContext.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun String.sanitizeForFileName(): String = replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** The server answered, but with an error (as opposed to a network/IO failure). */
    class UpdateServerException(message: String) : Exception(message)

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val UPDATES_DIR_NAME = "updates"

        /** Numeric, segment-by-segment comparison: "1.0.12" > "1.0.9", "1.1" > "1.0.40". */
        fun isNewerVersion(candidate: String, current: String): Boolean {
            val a = candidate.toVersionParts()
            val b = current.toVersionParts()
            if (a.isEmpty()) return false
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        private fun String.toVersionParts(): List<Long> =
            trim().removePrefix("v").removePrefix("V")
                .substringBefore('-')
                .split('.')
                .mapNotNull { part -> part.takeWhile { it.isDigit() }.toLongOrNull() }
    }
}
