package com.droidexplorer.storage.network

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ErrorChoice
import com.droidexplorer.storage.api.ItemOutcome
import com.droidexplorer.storage.api.ItemState
import com.droidexplorer.storage.api.NameConflict
import com.droidexplorer.storage.api.StorageException
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import com.droidexplorer.storage.api.TransferResult
import java.io.IOException

private class Cancelled : Exception()

/**
 * Copy or move between any two places (device or server) by streaming. A file is written under a temporary name
 * (".name.part"), its size is checked, and only then renamed into place; a move deletes the source after that check.
 * Same Windows-style questions as the local engine: conflicts and Try again / Skip / Cancel.
 */
internal class StreamTransfer(
    private val sources: List<Place>,
    private val target: Place,
    private val move: Boolean,
    private val listener: TransferListener,
) {
    private var totalBytes = 0L
    private var totalItems = 0
    private var doneBytes = 0L
    private var doneItems = 0
    private var skipped = 0
    private var sticky: ConflictChoice? = null
    private var skipIdentical = false
    private var lastReport = 0L
    private val started = System.nanoTime()
    private val created = mutableListOf<String>()
    private val outcomes = mutableListOf<ItemOutcome>()

    fun run(): TransferResult {
        target.fs.stat(target.path)?.takeIf { it.isDirectory } ?: throw StorageException("Not a folder: ${target.full}")
        sources.forEach { src ->
            val e = src.fs.stat(src.path) ?: throw StorageException("Missing: ${src.full}")
            if (e.isDirectory && src.fs === target.fs && (target.path == src.path || target.path.startsWith(src.path.trimEnd('/') + "/"))) {
                throw StorageException("Cannot copy or move a folder into itself")
            }
            measure(src, e)
        }
        try {
            sources.forEach { top(it) }
        } catch (_: Cancelled) {
            report("", force = true)
            return TransferResult(created.toList(), skipped, cancelled = true, outcomes.toList())
        }
        report("", force = true)
        return TransferResult(created.toList(), skipped, cancelled = false, outcomes.toList())
    }

    private fun measure(p: Place, e: RemoteEntry) {
        totalItems++
        if (e.isDirectory && !e.isLink) p.fs.list(p.path).forEach { measure(p.child(it.name), it) } else totalBytes += e.size
    }

    private fun top(src: Place) {
        val entry = src.fs.stat(src.path) ?: throw StorageException("Missing: ${src.full}")
        val sameFolder = src.fs === target.fs && NetPath.parent(src.path) == target.path
        if (sameFolder && move) { count(src, entry); return }
        val name = if (sameFolder) NameConflict.sameFolderCopyName(src.name) { target.fs.stat(NetPath.child(target.path, it)) != null } else src.name
        val made = node(src, entry, target.child(name))
        if (made != null) created += made.full
    }

    private fun node(src: Place, entry: RemoteEntry, wanted: Place): Place? {
        check()
        var dst = wanted
        if (entry.isLink && entry.isDirectory) { skipped++; doneItems++; return null } // never follow a shortcut into another folder
        val existing = dst.fs.stat(dst.path)
        if (entry.isDirectory) {
            if (existing != null && !existing.isDirectory) {
                dst = dst.parent().child(NameConflict.keepBothName(dst.name) { dst.fs.stat(NetPath.child(NetPath.parent(dst.path), it)) != null })
            }
            if (dst.fs.stat(dst.path) == null) dst.fs.mkdir(dst.path)
            doneItems++
            src.fs.list(src.path).forEach { child -> node(src.child(child.name), child, dst.child(child.name)) }
            if (move) runCatching { src.fs.delete(src.path) } // only succeeds when everything inside was moved
            return dst
        }
        if (existing != null) {
            when (decide(src, entry, dst, existing)) {
                ConflictChoice.SKIP -> { skipped++; doneBytes += entry.size; doneItems++; report(src.name); return null }
                ConflictChoice.KEEP_BOTH -> {
                    val parent = NetPath.parent(dst.path)
                    dst = dst.parent().child(NameConflict.keepBothName(dst.name) { dst.fs.stat(NetPath.child(parent, it)) != null })
                }
                ConflictChoice.REPLACE -> Unit
            }
        }
        while (true) {
            val before = doneBytes
            try {
                copyFile(src, entry, dst)
                return dst
            } catch (e: Cancelled) {
                throw e
            } catch (e: Exception) {
                doneBytes = before
                when (listener.onError(src.item(entry), e.message ?: "error")) {
                    ErrorChoice.TRY_AGAIN -> continue
                    ErrorChoice.SKIP -> { skipped++; doneBytes += entry.size; doneItems++; report(src.name, force = true); return null }
                    ErrorChoice.CANCEL -> throw Cancelled()
                    null -> throw e
                }
            }
        }
    }

    private fun decide(src: Place, se: RemoteEntry, dst: Place, de: RemoteEntry): ConflictChoice {
        sticky?.let { return it }
        if (skipIdentical && !de.isDirectory && se.size == de.size && Math.abs(se.modifiedMillis - de.modifiedMillis) < 2000) return ConflictChoice.SKIP
        val decision = listener.onConflict(Conflict(src.item(se), dst.item(de), totalItems)) ?: throw Cancelled()
        if (decision.skipIdentical) skipIdentical = true
        if (decision.applyToAll) sticky = decision.choice
        return decision.choice
    }

    private fun copyFile(src: Place, entry: RemoteEntry, dst: Place) {
        val tmp = dst.parent().child(".${dst.name}.part")
        var written = 0L
        try {
            src.fs.openRead(src.path).use { input ->
                tmp.fs.openWrite(tmp.path).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        check()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        written += n
                        doneBytes += n
                        report(src.name)
                    }
                    output.flush()
                }
            }
            if (written != entry.size) throw StorageException("Copy incomplete: ${src.name}")
            val onServer = tmp.fs.stat(tmp.path)
            if (onServer == null || onServer.size != entry.size) throw StorageException("Copy not verified: ${src.name}")
            if (dst.fs.stat(dst.path) != null) dst.fs.delete(dst.path)
            dst.fs.rename(tmp.path, dst.path)
            if (entry.modifiedMillis > 0) dst.fs.setModified(dst.path, entry.modifiedMillis)
            if (dst.fs.stat(dst.path)?.size != entry.size) throw StorageException("Copy not verified: ${src.name}")
            outcomes += ItemOutcome(dst.full, ItemState.VERIFIED)
            if (move) {
                try { src.fs.delete(src.path) } catch (e: IOException) { throw StorageException("Copied but could not remove the source: ${src.full}", e) }
            }
        } catch (e: Cancelled) {
            runCatching { tmp.fs.delete(tmp.path) }
            throw e
        } catch (e: Exception) {
            runCatching { tmp.fs.delete(tmp.path) }
            outcomes += ItemOutcome(dst.full, ItemState.FAILED)
            if (e is StorageException) throw e
            throw StorageException("Copy failed: ${src.name}: ${e.message}", e)
        }
        doneItems++
        report(src.name, force = true)
    }

    private fun count(p: Place, e: RemoteEntry) {
        doneItems++
        if (e.isDirectory && !e.isLink) p.fs.list(p.path).forEach { count(p.child(it.name), it) } else doneBytes += e.size
    }

    private fun check() {
        while (listener.isPaused() && !listener.isCancelled()) Thread.sleep(80)
        if (listener.isCancelled()) throw Cancelled()
    }

    private fun report(name: String, force: Boolean = false) {
        val now = System.nanoTime()
        if (!force && now - lastReport < 100_000_000L) return
        lastReport = now
        val seconds = (now - started) / 1e9
        val speed = if (seconds > 0.2) (doneBytes / seconds).toLong() else 0L
        listener.onProgress(TransferProgress(name, doneBytes, totalBytes, doneItems, totalItems, speed))
    }
}
