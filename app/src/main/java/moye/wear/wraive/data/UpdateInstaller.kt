package moye.wear.wraive.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moye.wear.wraive.network.UpdateRelease
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads a published APK and hands it to the system installer.
 *
 * The archive is checked against the installed package and its signing
 * certificate before the installer is started, so a tampered or foreign APK
 * cannot be installed over Wraive.
 */
object UpdateInstaller {
    private const val MIME_APK = "application/vnd.android.package-archive"
    private const val MIN_APK_BYTES = 100_000L

    suspend fun downloadAndInstall(
        context: Context,
        client: OkHttpClient,
        release: UpdateRelease,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val url = release.apkUrl ?: error("该来源没有提供安装包")
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(directory, "wraive-${safeName(release.version)}.apk")
        directory.listFiles()?.filter { it != target }?.forEach { it.delete() }

        // The installer permission screen returns to the app. Reuse the already verified
        // archive instead of downloading the same release again.
        if (target.isFile && target.length() >= MIN_APK_BYTES) {
            val cached = runCatching { verify(context, target) }.isSuccess
            if (cached) {
                withContext(Dispatchers.Main) { launchInstaller(context, target) }
                return@withContext
            }
            target.delete()
        }

        val http = client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "WraivePlus-Updater")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("下载失败：HTTP ${response.code}")
            val body = response.body ?: error("下载失败：响应为空")
            val total = body.contentLength()
            var lastPercent = -1
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0) {
                            val percent = (copied * 100 / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
        }

        val length = target.length()
        if (length < MIN_APK_BYTES) {
            target.delete()
            error("下载的安装包不完整")
        }
        verify(context, target)
        withContext(Dispatchers.Main) { launchInstaller(context, target) }
    }

    private fun verify(context: Context, apk: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: error("安装包无法解析")
        if (archive.packageName != context.packageName) {
            error("安装包包名不一致")
        }
        val archiveCerts = certDigests(archive)
        val installedCerts = certDigests(
            pm.getPackageInfo(context.packageName, flags)
        )
        if (archiveCerts.isEmpty() || archiveCerts != installedCerts) {
            error("安装包签名校验失败")
        }
    }

    private fun certDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures.orEmpty().mapTo(mutableSetOf()) { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }
    }

    private fun launchInstaller(context: Context, apk: File) {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !pm.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            error("请在系统设置中允许安装未知应用后重试")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME_APK)
            clipData = ClipData.newRawUri("apk", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            error("系统没有可用的安装器")
        }
    }

    private fun safeName(version: String): String =
        version.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
}
