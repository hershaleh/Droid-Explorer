package com.droidexplorer.feature.files

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.io.File
import java.io.IOException

/** One installed app. [splits] are extra APK parts of a bundle (empty for an ordinary app). */
data class AppEntry(
    val label: String,
    val packageName: String,
    val version: String,
    val apkPath: String,
    val splits: List<String>,
    val bytes: Long,
    val isSystem: Boolean,
    val installedAt: Long,
)

object AppInventory {
    /** All apps, sorted by name. System apps only when [includeSystem]. */
    fun list(pm: PackageManager, includeSystem: Boolean): List<AppEntry> {
        val out = ArrayList<AppEntry>()
        @Suppress("DEPRECATION")
        val packages = try { pm.getInstalledPackages(0) } catch (_: RuntimeException) { emptyList() }
        for (p in packages) {
            val ai = p.applicationInfo ?: continue
            val system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            if (system && !includeSystem) continue
            val base = ai.sourceDir ?: continue
            val splits = ai.splitSourceDirs?.toList().orEmpty()
            val bytes = (listOf(base) + splits).sumOf { File(it).length() }
            out += AppEntry(
                label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(p.packageName),
                packageName = p.packageName,
                version = p.versionName ?: "",
                apkPath = base, splits = splits, bytes = bytes, isSystem = system, installedAt = p.firstInstallTime,
            )
        }
        return out.sortedBy { it.label.lowercase() }
    }

    /** A folder left behind by an app that is no longer installed. */
    data class Leftover(val dir: File, val packageName: String, val bytes: Long)

    private val packageShape = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

    /** Folders in Android/data and Android/obb under [storageRoot] named like a package that is not in [installed]. */
    fun leftovers(storageRoot: File, installed: Set<String>): List<Leftover> {
        val out = ArrayList<Leftover>()
        for (sub in listOf("data", "obb")) {
            val kids = File(storageRoot, "Android/$sub").listFiles() ?: continue
            for (d in kids) {
                if (!d.isDirectory || !packageShape.matches(d.name) || d.name in installed) continue
                out += Leftover(d, d.name, d.walkTopDown().filter { it.isFile }.sumOf { it.length() })
            }
        }
        return out.sortedByDescending { it.bytes }
    }

    fun matches(app: AppEntry, query: String): Boolean =
        query.isBlank() || app.label.contains(query.trim(), ignoreCase = true) || app.packageName.contains(query.trim(), ignoreCase = true)

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "app" }

    /**
     * Copies the APK into [dir]: "Name 1.2.apk", or for a bundle a folder "Name 1.2" holding base.apk and the splits.
     * Never overwrites; a taken name gets " (2)". Returns the new file or folder, null if it could not be written.
     */
    fun extract(app: AppEntry, dir: File): File? {
        val stem = safe("${app.label} ${app.version}")
        fun free(name: String, ext: String): File {
            var t = File(dir, name + ext); var n = 2
            while (t.exists()) { t = File(dir, "$name ($n)$ext"); n++ }
            return t
        }
        try {
            if (app.splits.isEmpty()) {
                val target = free(stem, ".apk")
                val tmp = File(dir, ".${target.name}.part")
                try {
                    File(app.apkPath).copyTo(tmp, overwrite = true)
                    return if (tmp.renameTo(target)) target else null
                } finally { tmp.delete() }
            }
            val folder = free(stem, "")
            if (!folder.mkdirs()) return null
            try {
                File(app.apkPath).copyTo(File(folder, "base.apk"))
                app.splits.forEach { File(it).copyTo(File(folder, File(it).name)) }
                return folder
            } catch (e: IOException) { folder.deleteRecursively(); return null }
        } catch (_: IOException) {
            return null
        }
    }
}
