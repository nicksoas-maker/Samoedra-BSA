package com.samoedra.bisa.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.samoedra.bisa.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AvailableUpdate(
    val versionName: String,
    val notes: String,
    val downloadUrl: String,
    val sha256: String?
)

sealed interface UpdateCheckResult {
    data class Available(val update: AvailableUpdate) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
}

class AppUpdateManager(private val context: Context) {
    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Samoedra-BiSA-Android")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Pemeriksaan versi gagal (HTTP ${connection.responseCode}).")
            }
            val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val tag = release.optString("tag_name").removePrefix("v").trim()
            require(tag.isNotBlank()) { "Tag versi rilis tidak tersedia." }
            val assets = release.optJSONArray("assets") ?: throw IllegalStateException("APK belum tersedia pada GitHub Releases.")
            var apkUrl: String? = null
            var digest: String? = null
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    digest = asset.optString("digest").removePrefix("sha256:").takeIf { it.isNotBlank() }
                    break
                }
            }
            val url = apkUrl ?: throw IllegalStateException("APK belum diunggah pada rilis terbaru.")
            require(isTrustedAssetUrl(url)) { "Alamat unduhan APK tidak dikenal." }
            if (compareVersions(tag, BuildConfig.VERSION_NAME) > 0) {
                UpdateCheckResult.Available(
                    AvailableUpdate(tag, release.optString("body"), url, digest)
                )
            } else UpdateCheckResult.UpToDate
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadAndInstall(update: AvailableUpdate): Unit = withContext(Dispatchers.IO) {
        require(isTrustedAssetUrl(update.downloadUrl)) { "Alamat unduhan APK tidak dikenal." }
        val connection = (URL(update.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Samoedra-BiSA-Android")
        }
        val apk = File(context.cacheDir, "updates/samoedra-bisa-${update.versionName}.apk")
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Unduhan gagal (HTTP ${connection.responseCode}).")
            }
            apk.parentFile?.mkdirs()
            connection.inputStream.use { input -> apk.outputStream().use { output -> input.copyTo(output) } }
            if (apk.length() <= 0L) throw IllegalStateException("File APK kosong.")
            update.sha256?.let { expected ->
                val actual = MessageDigest.getInstance("SHA-256").digest(apk.readBytes())
                    .joinToString("") { "%02x".format(it) }
                if (!actual.equals(expected, ignoreCase = true)) {
                    apk.delete()
                    throw IllegalStateException("Pemeriksaan integritas APK gagal.")
                }
            }
        } finally {
            connection.disconnect()
        }
        withContext(Dispatchers.Main) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settingsIntent)
                throw IllegalStateException("Izinkan pemasangan aplikasi dari SAMOEDRA, lalu tekan Unduh dan Pasang lagi.")
            }
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apk
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }
    }

    private fun isTrustedAssetUrl(value: String): Boolean = try {
        val uri = Uri.parse(value)
        uri.scheme == "https" && uri.host in setOf(
            "github.com",
            "release-assets.githubusercontent.com",
            "objects.githubusercontent.com"
        )
    } catch (_: Exception) { false }

    private fun compareVersions(first: String, second: String): Int {
        val a = first.split(Regex("[^0-9]+")).filter { it.isNotBlank() }.map { it.toLongOrNull() ?: 0L }
        val b = second.split(Regex("[^0-9]+")).filter { it.isNotBlank() }.map { it.toLongOrNull() ?: 0L }
        for (index in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(index) { 0L }
            val right = b.getOrElse(index) { 0L }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }

    private companion object {
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/nicksoas-maker/Samoedra-BSA/releases/latest"
    }
}
