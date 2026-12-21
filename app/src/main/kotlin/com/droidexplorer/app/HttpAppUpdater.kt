package com.droidexplorer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.droidexplorer.feature.files.AppUpdater
import com.droidexplorer.feature.files.InstallResult
import com.droidexplorer.feature.files.UpdateGuard
import com.droidexplorer.feature.files.UpdateCheck
import com.droidexplorer.feature.files.UpdateInfo
import com.droidexplorer.feature.files.UpdateManifest
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Looks for a newer build at [manifestUrl] (a small version.json) and installs it through the system installer.
 * Android only accepts the update if it is signed with the same key as the installed app, so a wrong file cannot replace it;
 * the SHA-256 from the manifest additionally catches a damaged download.
 */
class HttpAppUpdater(context: Context, private val manifestUrl: String) : AppUpdater {
    private val app = context.applicationContext
    private val packageInfo = app.packageManager.getPackageInfo(app.packageName, 0)
    private val installedCode = PackageInfoCompat.getLongVersionCode(packageInfo)

    override val currentVersionName: String = packageInfo.versionName ?: "?"

    override suspend fun check(): UpdateCheck = withContext(Dispatchers.IO) {
        try {
            val text = open(manifestUrl).inputStream.use { it.readBytes().take(65_536).toByteArray().decodeToString() }
            val info = UpdateManifest.parse(text) ?: return@withContext UpdateCheck.Failed
            if (UpdateManifest.isNewer(info, installedCode)) UpdateCheck.Available(info) else UpdateCheck.UpToDate
        } catch (e: java.io.IOException) {
            UpdateCheck.Failed
        }
    }

    override suspend fun downloadAndInstall(info: UpdateInfo, onProgress: (Float) -> Unit): InstallResult =
        withContext(Dispatchers.IO) {
            val dir = File(app.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
            val apk = File(dir, "droid-explorer.apk")
            try {
                val conn = open(info.apkUrl)
                val total = conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                conn.inputStream.use { input ->
                    apk.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            done += n
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                if (sha != info.sha256) { apk.delete(); return@withContext InstallResult.Corrupt }
            } catch (e: java.io.IOException) {
                apk.delete()
                return@withContext InstallResult.DownloadFailed
            }
            onProgress(1f)
            @Suppress("DEPRECATION")
            val installedCode = app.packageManager.getPackageInfo(app.packageName, 0).let { if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() }
            UpdateGuard.check(com.droidexplorer.feature.files.ApkInfo.read(app.packageManager, apk), app.packageName, installedCode)?.let { apk.delete(); return@withContext it }
            if (!app.packageManager.canRequestPackageInstalls()) {
                app.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                return@withContext InstallResult.NeedsPermission
            }
            val uri = FileProvider.getUriForFile(app, app.packageName + ".fileprovider", apk)
            app.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            InstallResult.Started
        }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "DroidExplorer")
        if (responseCode !in 200..299) throw java.io.IOException("HTTP $responseCode")
    }
}
