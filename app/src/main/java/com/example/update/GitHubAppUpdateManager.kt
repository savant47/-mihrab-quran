package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.local.AppDiagnosticLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val remoteVersionCode: Int?,
    val remoteVersionName: String,
    val publishedAt: String
)

sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data object Checking : AppUpdateState()
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestTag: String
    ) : AppUpdateState()
    data class Available(
        val release: GitHubReleaseInfo,
        val currentVersionName: String,
        val currentVersionCode: Int
    ) : AppUpdateState()
    data class Downloading(
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateState() {
        val progressFraction: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

        val progressPercent: Int
            get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
    }
    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val apkFile: File
    ) : AppUpdateState()
    data class Error(
        val messageAr: String
    ) : AppUpdateState()
}

data class InstalledVersionSnapshot(
    val versionName: String,
    val versionCode: Int,
    val packageName: String,
    val signingSha256Short: String
)

object GitHubAppUpdateManager {
    private const val PREFS_NAME = "mihrabi_github_updater_prefs"
    private const val KEY_REPO_SLUG = "github_repo_slug"
    private const val KEY_AUTO_CHECK = "github_auto_check"
    private const val UPDATES_SUBDIR = "updates"
    private const val MIN_VALID_APK_BYTES = 1_000_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private suspend fun <T> executeWithRetry(
        maxAttempts: Int = 3,
        operationName: String,
        block: (attempt: Int) -> T
    ): T {
        var lastError: IOException? = null
        for (attempt in 1..maxAttempts) {
            try {
                return block(attempt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    AppDiagnosticLogger.logDownload(
                        "إعادة محاولة الاتصال ($operationName)",
                        "المحاولة $attempt/$maxAttempts • السبب: ${e.localizedMessage ?: e.javaClass.simpleName}"
                    )
                    delay(600L * attempt)
                }
            }
        }
        throw lastError ?: IOException("Network error during $operationName")
    }

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    fun normalizeRepoSlug(rawInput: String): String {
        var trimmed = rawInput.trim()
        if (trimmed.isBlank()) return BuildConfig.GITHUB_UPDATE_REPO
        trimmed = trimmed
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim('/')
        val segments = trimmed.split('/').filter { it.isNotBlank() }
        return if (segments.size >= 2) {
            "${segments[0]}/${segments[1]}"
        } else {
            BuildConfig.GITHUB_UPDATE_REPO
        }
    }

    fun getConfiguredRepo(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_REPO_SLUG, null)
        return if (saved.isNullOrBlank()) BuildConfig.GITHUB_UPDATE_REPO else normalizeRepoSlug(saved)
    }

    fun setConfiguredRepo(context: Context, rawInput: String): String {
        val normalized = normalizeRepoSlug(rawInput)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REPO_SLUG, normalized)
            .apply()
        return normalized
    }

    fun isAutoCheckEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_CHECK, true)
    }

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CHECK, enabled)
            .apply()
    }

    fun getReleasesWebUrl(context: Context): String {
        val slug = getConfiguredRepo(context)
        return "https://github.com/$slug/releases"
    }

    @Suppress("DEPRECATION")
    fun getInstalledVersionSnapshot(context: Context): InstalledVersionSnapshot {
        val pkgName = context.packageName
        var vName = BuildConfig.VERSION_NAME
        var vCode = BuildConfig.VERSION_CODE
        var shaShort = "غير متاح"
        try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val pInfo = context.packageManager.getPackageInfo(pkgName, flags)
            if (!pInfo.versionName.isNullOrBlank()) {
                vName = pInfo.versionName!!
            }
            vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                pInfo.versionCode
            }
            val sigBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                pInfo.signatures?.firstOrNull()?.toByteArray()
            }
            if (sigBytes != null) {
                val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
                val fullHex = digest.joinToString(":") { "%02X".format(it) }
                shaShort = fullHex.take(23) + "..."
            }
        } catch (_: Exception) {
        }
        return InstalledVersionSnapshot(
            versionName = vName,
            versionCode = vCode,
            packageName = pkgName,
            signingSha256Short = shaShort
        )
    }

    internal fun compareVersionNames(remote: String, local: String): Int {
        val rClean = remote.trim().removePrefix("v").removePrefix("V")
        val lClean = local.trim().removePrefix("v").removePrefix("V")
        val rParts = rClean.split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val lParts = lClean.split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }

    fun checkForUpdate(context: Context, repoOverride: String? = null) {
        val appCtx = context.applicationContext
        val repo = if (!repoOverride.isNullOrBlank()) {
            setConfiguredRepo(appCtx, repoOverride)
        } else {
            getConfiguredRepo(appCtx)
        }

        activeJob?.cancel()
        _updateState.value = AppUpdateState.Checking
        AppDiagnosticLogger.logClick("التحديث", "فحص تحديث GitHub", "المستودع: $repo")

        activeJob = scope.launch {
            try {
                val installed = getInstalledVersionSnapshot(appCtx)
                val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
                val request = Request.Builder()
                    .url(apiUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "MihrabiQuranAndroid/${installed.versionName}")
                    .get()
                    .build()

                val jsonStr = executeWithRetry(maxAttempts = 3, operationName = "GitHubReleaseCheck") {
                    httpClient.newCall(request).execute().use { resp ->
                        if (resp.code == 404) {
                            _updateState.value = AppUpdateState.Error(
                                "لم يتم العثور على إصدارات منشورة في ($repo). تأكد من اسم المستودع ووجود Release."
                            )
                            return@use null
                        }
                        if (!resp.isSuccessful) {
                            _updateState.value = AppUpdateState.Error(
                                "تعذر الاتصال بـ GitHub (رمز ${resp.code}). تحقق من اتصال الإنترنت."
                            )
                            return@use null
                        }
                        resp.body?.string().orEmpty()
                    }
                } ?: return@launch

                val root = JSONObject(jsonStr)
                val tagName = root.optString("tag_name", "").trim()
                val releaseTitle = root.optString("name", tagName).ifBlank { tagName }
                val releaseNotes = root.optString("body", "").trim()
                val htmlUrl = root.optString("html_url", getReleasesWebUrl(appCtx))
                val publishedAt = root.optString("published_at", "")
                val assets = root.optJSONArray("assets")

                var apkUrl = ""
                var apkName = ""
                var apkSize = 0L
                var versionJsonUrl = ""

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        val dlUrl = asset.optString("browser_download_url", "")
                        val size = asset.optLong("size", 0L)
                        if (name.equals("version.json", ignoreCase = true)) {
                            versionJsonUrl = dlUrl
                        } else if (name.endsWith(".apk", ignoreCase = true)) {
                            if (apkUrl.isBlank() || name.contains("latest", ignoreCase = true)) {
                                apkUrl = dlUrl
                                apkName = name
                                apkSize = size
                            }
                        }
                    }
                }

                var remoteCode: Int? = null
                var remoteVerName = tagName.removePrefix("v").removePrefix("V")
                if (versionJsonUrl.isNotBlank()) {
                    try {
                        val vReq = Request.Builder()
                            .url(versionJsonUrl)
                            .header("User-Agent", "MihrabiQuranAndroid/${installed.versionName}")
                            .get()
                            .build()
                        executeWithRetry(maxAttempts = 2, operationName = "VersionJsonFetch") {
                            httpClient.newCall(vReq).execute().use { vResp ->
                                if (vResp.isSuccessful) {
                                    val vBody = vResp.body?.string().orEmpty()
                                    if (vBody.isNotBlank()) {
                                        val vJson = JSONObject(vBody)
                                        val parsedCode = vJson.optInt("versionCode", -1)
                                        if (parsedCode > 0) remoteCode = parsedCode
                                        val parsedName = vJson.optString("versionName", "")
                                        if (parsedName.isNotBlank()) remoteVerName = parsedName
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }

                if (apkUrl.isBlank()) {
                    _updateState.value = AppUpdateState.Error(
                        "الإصدار الأخير ($tagName) لا يحتوي على ملف APK في الـ Assets."
                    )
                    return@launch
                }

                val hasNewerVersion = when {
                    remoteCode != null && remoteCode!! > installed.versionCode -> true
                    compareVersionNames(remoteVerName, installed.versionName) > 0 -> true
                    else -> false
                }

                val releaseInfo = GitHubReleaseInfo(
                    tagName = tagName,
                    releaseTitle = releaseTitle,
                    releaseNotes = releaseNotes,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = apkSize,
                    remoteVersionCode = remoteCode,
                    remoteVersionName = remoteVerName,
                    publishedAt = publishedAt
                )

                if (hasNewerVersion) {
                    AppDiagnosticLogger.logDownload("توفر تحديث جديد", "$tagName (versionCode=$remoteCode)")
                    _updateState.value = AppUpdateState.Available(
                        release = releaseInfo,
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode
                    )
                } else {
                    _updateState.value = AppUpdateState.UpToDate(
                        currentVersionName = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        latestTag = tagName
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppDiagnosticLogger.logError("GitHubUpdateCheck", e.localizedMessage ?: "Error", e)
                _updateState.value = AppUpdateState.Error(
                    "تعذر فحص التحديثات: ${e.localizedMessage ?: "تحقق من اتصال الإنترنت"}"
                )
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context, release: GitHubReleaseInfo) {
        val appCtx = context.applicationContext
        activeJob?.cancel()

        val updatesDir = File(appCtx.cacheDir, UPDATES_SUBDIR)
        if (!updatesDir.exists()) updatesDir.mkdirs()
        val finalApk = File(updatesDir, "Mihrabi-update.apk")
        val tmpApk = File(updatesDir, "Mihrabi-update.apk.tmp")

        val startTimestampMs = System.currentTimeMillis()
        val startTimeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(startTimestampMs))
        _updateState.value = AppUpdateState.Downloading(
            release = release,
            downloadedBytes = 0L,
            totalBytes = release.apkSizeBytes
        )
        AppDiagnosticLogger.logDownload(
            "بدء تحميل تحديث APK",
            "${release.tagName} • ${release.apkFileName} • البدء: $startTimeStr • الحجم المتوقع: ${release.apkSizeBytes / 1024} KB • المسار: ${finalApk.absolutePath}"
        )

        activeJob = scope.launch {
            try {
                var responseCode = 0
                var finalHost = ""
                var downloadedBytesFinal = 0L

                executeWithRetry(maxAttempts = 3, operationName = "ApkDownload") { attempt ->
                    ensureActive()
                    if (tmpApk.exists()) tmpApk.delete()
                    val req = Request.Builder()
                        .url(release.apkDownloadUrl)
                        .header("User-Agent", "MihrabiQuranAndroid")
                        .header("Accept-Encoding", "identity")
                        .get()
                        .build()

                    httpClient.newCall(req).execute().use { resp ->
                        responseCode = resp.code
                        finalHost = resp.request.url.host
                        if (!resp.isSuccessful) {
                            throw IOException("HTTP ${resp.code} from $finalHost")
                        }
                        val body = resp.body ?: throw IOException("Empty response body from $finalHost")
                        val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                        var downloaded = 0L
                        var lastReportTime = 0L
                        var lastReportedPercent = -1

                        body.byteStream().use { input ->
                            BufferedOutputStream(FileOutputStream(tmpApk), 128 * 1024).use { output ->
                                val buffer = ByteArray(128 * 1024)
                                var read: Int
                                while (input.read(buffer).also { read = it } != -1) {
                                    ensureActive()
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    val currentPercent = if (totalBytes > 0L) {
                                        ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    } else -1
                                    val shouldEmit = downloaded == totalBytes ||
                                        (now - lastReportTime >= 200L && currentPercent != lastReportedPercent) ||
                                        (now - lastReportTime >= 500L)
                                    if (shouldEmit) {
                                        lastReportTime = now
                                        lastReportedPercent = currentPercent
                                        _updateState.value = AppUpdateState.Downloading(
                                            release = release,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes
                                        )
                                    }
                                }
                                output.flush()
                            }
                        }
                        downloadedBytesFinal = downloaded
                        if (attempt > 1) {
                            AppDiagnosticLogger.logDownload(
                                "نجاح التحميل بعد إعادة المحاولة ($attempt)",
                                "HTTP $responseCode • المضيف: $finalHost"
                            )
                        }
                    }
                }

                // Verify APK integrity (size + ZIP/APK PK magic header)
                val header = ByteArray(2)
                val isZipHeader = tmpApk.exists() && tmpApk.length() >= MIN_VALID_APK_BYTES &&
                    tmpApk.inputStream().use { it.read(header) == 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() }

                if (!isZipHeader) {
                    tmpApk.delete()
                    _updateState.value = AppUpdateState.Error("ملف التحديث المحمل غير مكتمل أو تالف. أعد المحاولة.")
                    return@launch
                }

                if (finalApk.exists()) finalApk.delete()
                if (!tmpApk.renameTo(finalApk)) {
                    tmpApk.copyTo(finalApk, overwrite = true)
                    tmpApk.delete()
                }

                val elapsedMs = (System.currentTimeMillis() - startTimestampMs).coerceAtLeast(1L)
                val elapsedSec = elapsedMs / 1000.0
                val finalSize = finalApk.length().coerceAtLeast(downloadedBytesFinal)
                val speedKbps = (finalSize / 1024.0) / elapsedSec
                val speedText = if (speedKbps >= 1024.0) {
                    String.format(Locale.US, "%.2f MB/s", speedKbps / 1024.0)
                } else {
                    String.format(Locale.US, "%.1f KB/s", speedKbps)
                }
                val finishTimeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                AppDiagnosticLogger.logDownload(
                    "اكتمال تحميل APK التحديث",
                    "الحجم: ${String.format(Locale.US, "%.2f", finalSize / (1024.0 * 1024.0))} MB • المدة: ${String.format(Locale.US, "%.1f", elapsedSec)}s • السرعة: $speedText • HTTP $responseCode ($finalHost) • الانتهاء: $finishTimeStr • المسار: ${finalApk.absolutePath}"
                )
                _updateState.value = AppUpdateState.ReadyToInstall(release = release, apkFile = finalApk)
                launchApkInstaller(appCtx, finalApk)
            } catch (e: CancellationException) {
                tmpApk.delete()
                _updateState.value = AppUpdateState.Available(
                    release = release,
                    currentVersionName = getInstalledVersionSnapshot(appCtx).versionName,
                    currentVersionCode = getInstalledVersionSnapshot(appCtx).versionCode
                )
            } catch (e: Exception) {
                tmpApk.delete()
                AppDiagnosticLogger.logError("GitHubApkDownload", e.localizedMessage ?: "Download failed", e)
                _updateState.value = AppUpdateState.Error(
                    "تعذر تحميل التحديث: ${e.localizedMessage ?: "تحقق من الإنترنت"}"
                )
            }
        }
    }

    fun cancelActiveTask() {
        activeJob?.cancel()
        activeJob = null
    }

    fun canInstallUnknownApps(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return try {
            if (!apkFile.exists()) return false
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            AppDiagnosticLogger.logError("LaunchApkInstaller", e.localizedMessage ?: "Install intent error", e)
            false
        }
    }

    fun openUrlInBrowser(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
