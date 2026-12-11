package com.droidexplorer.feature.files

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.util.zip.ZipFile

/** What this phone needs from a split-APK bundle (.apks / .xapk / .apkm). */
data class DeviceProfile(val abis: List<String>, val densityDpi: Int, val languages: List<String>)

/** Installing bundles of split APKs through Android's own installer, choosing only the parts that fit this phone. */
object BundleInstall {
    private val ABI = setOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86_64", "x86", "mips", "mips64")
    private val DENSITY = mapOf("ldpi" to 120, "mdpi" to 160, "tvdpi" to 213, "hdpi" to 240, "xhdpi" to 320, "xxhdpi" to 480, "xxxhdpi" to 640)

    fun profile(context: Context): DeviceProfile {
        val langs = buildList {
            val l = context.resources.configuration.locales
            for (i in 0 until l.size()) add(l[i].language)
            add("en")
        }.map { if (it == "iw") "he" else it }.distinct()
        return DeviceProfile(Build.SUPPORTED_ABIS.toList(), context.resources.displayMetrics.densityDpi, langs)
    }

    /** The files to install: the main package and feature parts always, and of the "config" parts only this phone's CPU, screen density and languages. */
    fun select(names: List<String>, device: DeviceProfile): List<String> {
        val apks = names.filter { it.endsWith(".apk", true) && !it.contains("..") }
        val primaryAbi = device.abis.map { it.replace('-', '_') }.firstOrNull { abi -> apks.any { token(it) == abi } }
        val bestDensity = DENSITY.entries.filter { e -> apks.any { token(it) == e.key } }.minByOrNull { Math.abs(it.value - device.densityDpi) }?.key
        return apks.filter { name ->
            val t = token(name) ?: return@filter true
            when {
                t in ABI -> t == primaryAbi
                t in DENSITY -> t == bestDensity
                else -> t.substringBefore('-').lowercase().let { lang -> lang in device.languages || t.lowercase() in device.languages }
            }
        }.sorted()
    }

    /** The part after "config." of a split such as "config.arm64_v8a.apk" or "split_config.xxhdpi.apk"; null for other files. */
    private fun token(path: String): String? {
        val n = path.substringAfterLast('/').removeSuffix(".apk").removeSuffix(".APK")
        val i = n.indexOf("config.")
        return if (i >= 0) n.substring(i + "config.".length) else null
    }

    /** Result of [install]: "started" (Android takes over), "needs-permission" (settings opened), or an error text. */
    fun install(context: Context, bundle: File, device: DeviceProfile = profile(context), onResult: (String) -> Unit = {}): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "needs-permission"
        }
        val installer = context.packageManager.packageInstaller
        var session: PackageInstaller.Session? = null
        var id = -1
        try {
            ZipFile(bundle).use { zip ->
                val wanted = select(zip.entries().asSequence().map { it.name }.toList(), device)
                if (wanted.isEmpty()) return "empty"
                id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
                session = installer.openSession(id)
                for (name in wanted) {
                    val entry = zip.getEntry(name) ?: continue
                    zip.getInputStream(entry).use { input ->
                        session!!.openWrite(name.substringAfterLast('/'), 0, entry.size).use { out -> input.copyTo(out); session!!.fsync(out) }
                    }
                }
                val action = "${context.packageName}.BUNDLE_INSTALL_$id"
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        when (val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { c.startActivity(it) }
                            }
                            else -> {
                                runCatching { c.unregisterReceiver(this) }
                                onResult(if (status == PackageInstaller.STATUS_SUCCESS) "done" else i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "failed")
                            }
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
                else context.registerReceiver(receiver, IntentFilter(action))
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(context, id, Intent(action).setPackage(context.packageName), flags)
                session!!.commit(pi.intentSender)
            }
            return "started"
        } catch (e: Exception) {
            runCatching { session?.abandon() }
            return e.message ?: e.javaClass.simpleName
        } finally { runCatching { session?.close() } }
    }
}
