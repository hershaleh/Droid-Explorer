package com.droidexplorer.feature.files

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupSummary(val appsListed: Int, val apkCount: Int, val folders: List<Pair<String, Int>>, val lastRun: Long)
data class BackupResult(val appsListed: Int, val apksSaved: Int, val apksKept: Int, val filesCopied: Int, val failed: List<String>)

/**
 * A backup of what Android lets an app reach: the list of installed apps, the APK files of user apps, and chosen personal folders.
 * It is incremental (only new or changed files are copied) and never deletes anything. App data is not included.
 */
object DeviceBackup {
    const val FOLDER = "DroidExplorer Backup"
    private const val LIST = "apps.txt"
    private const val STAMP = ".last-backup"

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "x" }

    /** Why a backup into [target] of these [folders] must not start, or null. */
    fun refusal(target: File, folders: List<File>): String? {
        if (!target.exists() && target.parentFile?.exists() != true) return "no-target"
        val t = runCatching { target.canonicalFile }.getOrNull() ?: return "no-target"
        val dest = File(t, FOLDER).path
        for (f in folders) {
            val src = runCatching { f.canonicalFile }.getOrNull() ?: continue
            if (dest == src.path || dest.startsWith(src.path + File.separator)) return "inside-source"
        }
        if (SystemLocations.isSystemPath(t.path)) return "system"
        return null
    }

    fun backup(target: File, apps: List<AppEntry>, folders: List<File>, includeList: Boolean, includeApks: Boolean, now: Long = System.currentTimeMillis(), isActive: () -> Boolean = { true }, progress: (String) -> Unit = {}): BackupResult {
        val root = File(target, FOLDER); root.mkdirs()
        val failed = ArrayList<String>(); var saved = 0; var kept = 0; var copied = 0
        if (includeList) {
            progress("apps")
            runCatching { File(root, LIST).writeText(apps.joinToString("\n") { "${it.label.replace('\t', ' ')}\t${it.packageName}\t${it.version}" } + "\n") }.onFailure { failed += LIST }
        }
        if (includeApks) {
            for (a in apps.filter { !it.isSystem }) {
                if (!isActive()) break
                progress(a.label)
                try {
                    val dir = File(root, "Apps/${safe(a.packageName)}"); dir.mkdirs()
                    val stem = safe("${a.label} ${a.version}")
                    val files = listOf(a.apkPath) + a.splits
                    if (a.splits.isEmpty()) {
                        val dst = File(dir, "$stem.apk")
                        if (dst.isFile && dst.length() == File(a.apkPath).length()) kept++ else { copyAtomic(File(a.apkPath), dst); saved++ }
                    } else {
                        val folder = File(dir, stem); folder.mkdirs()
                        var same = true
                        files.forEachIndexed { i, p -> val dst = File(folder, if (i == 0) "base.apk" else File(p).name); if (!(dst.isFile && dst.length() == File(p).length())) { same = false; copyAtomic(File(p), dst) } }
                        if (same) kept++ else saved++
                    }
                } catch (e: Exception) { failed += a.packageName }
            }
        }
        for (f in folders) {
            if (!isActive()) break
            progress(f.name)
            val dst = File(root, "Files/${safe(f.name)}")
            dst.mkdirs()
            val plan = FolderSync.plan(f, dst, SyncMode.BACKUP)
            if (plan == null) { failed += f.name; continue }
            val r = FolderSync.run(f, dst, plan, SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date(now)))
            copied += r.done; failed += r.failed
        }
        runCatching { File(root, STAMP).writeText(now.toString()) }
        return BackupResult(if (includeList) apps.size else 0, saved, kept, copied, failed)
    }

    private fun copyAtomic(src: File, dst: File) {
        val tmp = File(dst.parentFile, ".${dst.name}.part")
        try { src.copyTo(tmp, overwrite = true); check(tmp.renameTo(dst) || run { dst.delete(); tmp.renameTo(dst) }) { "rename" } } finally { tmp.delete() }
    }

    /** What is in the backup under [target] (null when there is none). */
    fun summary(target: File): BackupSummary? {
        val root = File(target, FOLDER); if (!root.isDirectory) return null
        val listed = File(root, LIST).takeIf { it.isFile }?.readLines()?.count { it.isNotBlank() } ?: 0
        val apks = savedApks(target).size
        val folders = File(root, "Files").listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name.lowercase() }.map { it.name to it.walkTopDown().count { f -> f.isFile && !f.path.contains(FolderSync.VERSIONS) } }
        return BackupSummary(listed, apks, folders, File(root, STAMP).takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() ?: 0)
    }

    /** The APK files (or bundle folders' base.apk) saved in the backup, for installing again. */
    fun savedApks(target: File): List<File> = File(File(target, FOLDER), "Apps").walkTopDown().filter { it.isFile && it.extension == "apk" && !it.name.startsWith(".") }.sortedBy { it.path.lowercase() }.toList()

    /** Restore of one backed-up folder into [original]: only files that are missing or different come back; nothing is deleted. */
    fun restorePlan(target: File, name: String, original: File): SyncPlan? {
        val src = File(File(target, FOLDER), "Files/${safe(name)}"); if (!src.isDirectory) return null
        return FolderSync.plan(src, original, SyncMode.BACKUP)
    }

    fun restore(target: File, name: String, original: File, now: Long = System.currentTimeMillis()): SyncReport? {
        val src = File(File(target, FOLDER), "Files/${safe(name)}")
        val plan = restorePlan(target, name, original) ?: return null
        original.mkdirs()
        return FolderSync.run(src, original, plan, SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date(now)))
    }
}
