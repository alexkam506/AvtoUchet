package ru.autouchet.app.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** Информация о доступном обновлении из GitHub Releases. */
data class UpdateInfo(
    val version: String,
    val downloadUrl: String
)

sealed interface UpdateCheckResult {
    data class UpToDate(val latestVersion: String) : UpdateCheckResult
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface InstallResult {
    data object Started : InstallResult
    data object NeedsPermission : InstallResult
    data class Failed(val message: String) : InstallResult
}

class UpdateException(message: String) : Exception(message)

/**
 * Проверка и установка обновлений из публичных релизов GitHub.
 * APK скачивается в личную папку приложения и открывается системным установщиком.
 */
object AppUpdater {

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/alexkam506/AvtoUchet/releases/latest"
    private const val APK_ASSET_NAME = "AvtoUchet.apk"
    private const val USER_AGENT = "AvtoUchet-Android"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    /** Версия установленного приложения, например «1.2». */
    fun currentVersion(context: Context): String {
        val packageManager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(context.packageName, 0)
        }
        return info.versionName?.takeIf { it.isNotBlank() } ?: "—"
    }

    /** Проверяет последний релиз на GitHub. Сеть — только внутри Dispatchers.IO. */
    suspend fun checkForUpdates(currentVersion: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            try {
                val latest = fetchLatestRelease()
                if (compareVersions(latest.version, currentVersion) > 0) {
                    UpdateCheckResult.Available(latest)
                } else {
                    UpdateCheckResult.UpToDate(latest.version)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                UpdateCheckResult.Error(e.message ?: DEFAULT_CHECK_ERROR)
            } catch (e: Exception) {
                UpdateCheckResult.Error(DEFAULT_CHECK_ERROR)
            }
        }

    private fun fetchLatestRelease(): UpdateInfo {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException(
                    when (code) {
                        403, 429 -> "Сервер обновлений временно ограничил запросы. Попробуйте позже."
                        404 -> "Обновления пока не опубликованы."
                        else -> "Сервер обновлений ответил ошибкой ($code). Попробуйте позже."
                    }
                )
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(body)
            val version = normalizeVersion(root.optString("tag_name"))
            if (version.isBlank() || version.none { it.isDigit() }) {
                throw UpdateException("На сервере обновлений указан некорректный номер версии.")
            }
            val assets = root.optJSONArray("assets")
            val candidates = mutableListOf<Pair<String, String>>()
            if (assets != null) {
                for (index in 0 until assets.length()) {
                    val asset = assets.optJSONObject(index) ?: continue
                    val name = asset.optString("name")
                    val url = asset.optString("browser_download_url")
                    if (url.isNotBlank()) candidates += name to url
                }
            }
            val downloadUrl = candidates
                .firstOrNull { it.first.equals(APK_ASSET_NAME, ignoreCase = true) }
                ?.second
                ?: candidates.firstOrNull { it.first.endsWith(".apk", ignoreCase = true) }?.second
            if (downloadUrl.isNullOrBlank()) {
                throw UpdateException("В последнем релизе не найден APK для обновления.")
            }
            return UpdateInfo(version = version, downloadUrl = downloadUrl)
        } catch (e: UpdateException) {
            throw e
        } catch (e: UnknownHostException) {
            throw UpdateException("Нет подключения к интернету. Проверьте сеть и попробуйте снова.")
        } catch (e: SocketTimeoutException) {
            throw UpdateException("Сервер обновлений не отвечает. Попробуйте позже.")
        } catch (e: ConnectException) {
            throw UpdateException("Не удалось подключиться к серверу обновлений. Проверьте интернет.")
        } catch (e: IOException) {
            throw UpdateException("Не удалось связаться с сервером обновлений. Попробуйте позже.")
        } catch (e: Exception) {
            throw UpdateException(DEFAULT_CHECK_ERROR)
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Скачивает APK обновления в личную папку приложения.
     * [onProgress] вызывается с прогрессом 0..100 (0 — соединение установлено, размер ещё неизвестен).
     */
    suspend fun downloadApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = updatesDir(context)
        val safeVersion = info.version.replace(Regex("[^0-9A-Za-z._-]"), "_").ifBlank { "latest" }
        val target = File(dir, "AvtoUchet-$safeVersion.apk")
        val temp = File(dir, "AvtoUchet-$safeVersion.apk.part")
        if (temp.exists()) temp.delete()

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw UpdateException("Не удалось скачать обновление (код $code). Попробуйте позже.")
            }
            val totalBytes = connection.contentLengthLong
            var downloaded = 0L
            var lastPercent = -1
            onProgress(0)
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val percent = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (downloaded <= 0L) {
                throw UpdateException("Сервер вернул пустой файл обновления. Попробуйте позже.")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            onProgress(100)
            target
        } catch (e: CancellationException) {
            temp.delete()
            throw e
        } catch (e: UpdateException) {
            temp.delete()
            throw e
        } catch (e: UnknownHostException) {
            temp.delete()
            throw UpdateException("Нет подключения к интернету. Не удалось скачать обновление.")
        } catch (e: SocketTimeoutException) {
            temp.delete()
            throw UpdateException("Сервер не передал обновление вовремя. Попробуйте позже.")
        } catch (e: ConnectException) {
            temp.delete()
            throw UpdateException("Нет подключения к интернету. Не удалось скачать обновление.")
        } catch (e: IOException) {
            temp.delete()
            throw UpdateException("Не удалось скачать обновление. Проверьте интернет и попробуйте снова.")
        } catch (e: Exception) {
            temp.delete()
            throw UpdateException("Не удалось скачать обновление. Попробуйте позже.")
        } finally {
            connection?.disconnect()
        }
    }

    /** Разрешена ли установка приложений из этого приложения (Android 8+). */
    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /**
     * Открывает системный установщик для скачанного APK.
     * Если установка из этого источника ещё не разрешена — открывает нужный экран настроек.
     */
    fun installApk(context: Context, file: File): InstallResult {
        if (!file.exists() || file.length() <= 0L) {
            return InstallResult.Failed("Файл обновления не найден. Скачайте обновление ещё раз.")
        }
        if (!canInstallPackages(context)) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return if (runCatching { context.startActivity(settingsIntent) }.isSuccess) {
                InstallResult.NeedsPermission
            } else {
                InstallResult.Failed("Не удалось открыть разрешение на установку. Разрешите его в настройках телефона.")
            }
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("apk", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallResult.Started
        } catch (e: Exception) {
            InstallResult.Failed("Не удалось открыть установщик обновления. Попробуйте ещё раз.")
        }
    }

    /** Удаляет старые скачанные APK и недокачанные файлы. */
    fun cleanupOldUpdates(context: Context) {
        runCatching {
            updatesDir(context).listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    /** Сравнение версий по числовым частям: «1.1» и «1.1.0» считаются одинаковыми. */
    internal fun compareVersions(first: String, second: String): Int {
        val a = versionParts(first)
        val b = versionParts(second)
        val size = maxOf(a.size, b.size)
        for (index in 0 until size) {
            val left = a.getOrElse(index) { 0 }
            val right = b.getOrElse(index) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }

    private fun versionParts(version: String): List<Int> =
        Regex("\\d+").findAll(version).map { it.value.toIntOrNull() ?: 0 }.toList()

    private fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").trim()

    private fun updatesDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        return File(base, "updates").apply { if (!exists()) mkdirs() }
    }

    private const val DEFAULT_CHECK_ERROR =
        "Не удалось проверить обновления. Проверьте интернет и попробуйте снова."
}
