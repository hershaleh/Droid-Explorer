package com.droidexplorer.feature.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class SyncMode { BACKUP, MIRROR, TWO_WAY }
enum class SyncOp { MKDIR_RIGHT, MKDIR_LEFT, COPY_TO_RIGHT, COPY_TO_LEFT, ARCHIVE_RIGHT, SKIP_CONFLICT }

data class SyncAction(val op: SyncOp, val relPath: String, val bytes: Long)

data class SyncPlan(val actions: List<SyncAction>, val unreadable: Int) {
    fun count(op: SyncOp) = actions.count { it.op == op }
    val isEmpty get() = actions.none { it.op != SyncOp.SKIP_CONFLICT }
}

data class SyncReport(val done: Int, val failed: List<String>, val bytes: Long)

/**
 * Folder sync in the style of SyncBack and FreeFileSync: first a plan that can be reviewed, then a run.
 *  - BACKUP: copies new and changed files left to right, never deletes.
 *  - MIRROR: makes the right side equal to the left; extra and replaced files on the right are kept in a versions folder.
 *  - TWO_WAY: copies what is missing on either side; a changed file is replaced by the newer one (same age = conflict, skipped).
 * Nothing is overwritten without first keeping the old copy in [VERSIONS] inside the side that changes.
 */
object FolderSync {
    const val VERSIONS = ".droid-sync-versions"

    fun plan(left: File, right: File, mode: SyncMode, isActive: () -> Boolean = { true }): SyncPlan? {
        val diff = Compare.folders(left, right, isActive) ?: return null
        val out = ArrayList<SyncAction>()
        for (e in diff.entries) {
            if (e.relPath.split('/').any { it == VERSIONS }) continue
            when (e.kind) {
                DiffKind.SAME -> {}
                DiffKind.ONLY_LEFT -> out += SyncAction(if (e.isDirectory) SyncOp.MKDIR_RIGHT else SyncOp.COPY_TO_RIGHT, e.relPath, e.leftSize)
                DiffKind.ONLY_RIGHT -> when (mode) {
                    SyncMode.BACKUP -> {}
                    SyncMode.MIRROR -> out += SyncAction(SyncOp.ARCHIVE_RIGHT, e.relPath, e.rightSize)
                    SyncMode.TWO_WAY -> out += SyncAction(if (e.isDirectory) SyncOp.MKDIR_LEFT else SyncOp.COPY_TO_LEFT, e.relPath, e.rightSize)
                }
                DiffKind.DIFFERENT -> {
                    val l = File(left, e.relPath); val r = File(right, e.relPath)
                    if (l.isDirectory || r.isDirectory) { out += SyncAction(SyncOp.SKIP_CONFLICT, e.relPath, 0); continue }
                    when (mode) {
                        SyncMode.BACKUP, SyncMode.MIRROR -> out += SyncAction(SyncOp.COPY_TO_RIGHT, e.relPath, e.leftSize)
                        SyncMode.TWO_WAY -> when {
                            l.lastModified() > r.lastModified() -> out += SyncAction(SyncOp.COPY_TO_RIGHT, e.relPath, e.leftSize)
                            l.lastModified() < r.lastModified() -> out += SyncAction(SyncOp.COPY_TO_LEFT, e.relPath, e.rightSize)
                            else -> out += SyncAction(SyncOp.SKIP_CONFLICT, e.relPath, 0)
                        }
                    }
                }
            }
        }
        // Folders first (shallow to deep), then files, then removals deepest first.
        val sorted = out.sortedWith(compareBy({ rank(it.op) }, { if (it.op == SyncOp.ARCHIVE_RIGHT) -it.relPath.length else it.relPath.length }))
        return SyncPlan(sorted, diff.unreadable)
    }

    private fun rank(op: SyncOp) = when (op) { SyncOp.MKDIR_RIGHT, SyncOp.MKDIR_LEFT -> 0; SyncOp.COPY_TO_RIGHT, SyncOp.COPY_TO_LEFT -> 1; SyncOp.ARCHIVE_RIGHT -> 2; SyncOp.SKIP_CONFLICT -> 3 }

    /** Runs the plan. A failure on one item is recorded and the rest carries on. [stamp] names this run's versions folder. */
    fun run(left: File, right: File, plan: SyncPlan, stamp: String, isActive: () -> Boolean = { true }, onProgress: (Int, Int) -> Unit = { _, _ -> }): SyncReport {
        var done = 0; var bytes = 0L
        val failed = ArrayList<String>()
        val todo = plan.actions.filter { it.op != SyncOp.SKIP_CONFLICT }
        for ((i, a) in todo.withIndex()) {
            if (!isActive()) break
            try {
                when (a.op) {
                    SyncOp.MKDIR_RIGHT -> File(right, a.relPath).mkdirs()
                    SyncOp.MKDIR_LEFT -> File(left, a.relPath).mkdirs()
                    SyncOp.COPY_TO_RIGHT -> copy(File(left, a.relPath), File(right, a.relPath), right, a.relPath, stamp)
                    SyncOp.COPY_TO_LEFT -> copy(File(right, a.relPath), File(left, a.relPath), left, a.relPath, stamp)
                    SyncOp.ARCHIVE_RIGHT -> keepOld(File(right, a.relPath), right, a.relPath, stamp)
                    SyncOp.SKIP_CONFLICT -> {}
                }
                done++; bytes += a.bytes
            } catch (e: IOException) {
                failed += a.relPath
            }
            onProgress(i + 1, todo.size)
        }
        return SyncReport(done, failed, bytes)
    }

    /** Moves [target] (file or folder) into the versions folder of [root], keeping its relative path. */
    private fun keepOld(target: File, root: File, rel: String, stamp: String) {
        if (!target.exists()) return
        val dest = File(root, "$VERSIONS/$stamp/$rel")
        if (target.isDirectory) {
            // Its files were moved one by one before; keep the (now empty) folder name and remove the original.
            dest.mkdirs()
            if (!target.delete() && target.exists()) throw IOException("not empty")
            return
        }
        dest.parentFile?.mkdirs()
        Files.move(target.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun copy(src: File, dst: File, dstRoot: File, rel: String, stamp: String) {
        dst.parentFile?.mkdirs()
        val tmp = File(dst.parentFile, ".${dst.name}.syncpart")
        try {
            src.copyTo(tmp, overwrite = true)
            tmp.setLastModified(src.lastModified())
            if (dst.exists()) keepOld(dst, dstRoot, rel, stamp)
            if (!tmp.renameTo(dst)) throw IOException("rename")
        } finally {
            tmp.delete()
        }
    }
}
