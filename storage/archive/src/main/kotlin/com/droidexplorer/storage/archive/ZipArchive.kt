package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.NameConflict
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import com.droidexplorer.storage.api.TransferResult
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class ArchiveError { UNSAFE_PATH, TOO_MANY_ENTRIES, TOO_LARGE, BOMB, NO_SPACE, CORRUPT, UNREADABLE, MISSING_SOURCE, TARGET_EXISTS }

/** [error] says what went wrong (the UI shows a translated message); [detail] is a name or number for the log. */
class ArchiveException(val error: ArchiveError, val detail: String = "", cause: Throwable? = null) :
    Exception("$error $detail".trim(), cause)

/** Protection against archive bombs and runaway resource use (spec 6.6). */
data class ArchiveLimits(
    val maxEntries: Int = 200_000,
    val maxTotalBytes: Long = 64L * 1024 * 1024 * 1024,
    /** An entry bigger than [ratioCheckFrom] that expands more than this many times is treated as a bomb. */
    val maxRatio: Long = 1000,
    val ratioCheckFrom: Long = 100L * 1024 * 1024,
)

/** ZIP creation and extraction on the JDK's own java.util.zip. Blocking: call from a background thread. */
object ZipArchive {
    private const val BUFFER = 64 * 1024

    /**
     * Where an entry would be written inside [destDir], or null when its name would escape the folder
     * (absolute path, "..", drive letter): the "zip slip" attack.
     */
    fun safeTarget(destDir: File, entryName: String): File? {
        val name = entryName.replace('\\', '/')
        if (name.isEmpty() || name.startsWith("/") || name.contains('\u0000')) return null
        if (Regex("^[A-Za-z]:").containsMatchIn(name)) return null
        if (name.split('/').any { it == ".." }) return null
        val root = destDir.canonicalFile
        val target = File(root, name).canonicalFile
        return if (target.path == root.path || target.path.startsWith(root.path + File.separator)) target else null
    }

    private class Meter(val listener: TransferListener, val totalBytes: Long, val totalItems: Int) {
        private val start = System.nanoTime()
        private var last = 0L
        var doneBytes = 0L
        var doneItems = 0
        var name = ""

        /** Returns false when the person cancelled. Waits while paused. */
        fun tick(force: Boolean = false): Boolean {
            while (listener.isPaused() && !listener.isCancelled()) Thread.sleep(50)
            if (listener.isCancelled()) return false
            val now = System.nanoTime()
            if (force || now - last > 100_000_000L) {
                last = now
                val seconds = (now - start) / 1e9
                val speed = if (seconds > 0.2) (doneBytes / seconds).toLong() else 0L
                listener.onProgress(TransferProgress(name, doneBytes, totalBytes, doneItems, totalItems, speed))
            }
            return true
        }
    }

    // ---------------------------------------------------------------- create

    /**
     * Zips [sources] (files and folders, kept with their folder structure) into [target], which must not exist.
     * Written to a temporary file first, so a cancelled or failed run leaves nothing behind.
     * [level] is 0 (store) to 9 (smallest); -1 is the default.
     */
    fun create(
        sources: List<File>,
        target: File,
        level: Int = Deflater.DEFAULT_COMPRESSION,
        listener: TransferListener = object : TransferListener {},
    ): TransferResult {
        if (target.exists()) throw ArchiveException(ArchiveError.TARGET_EXISTS, target.name)
        sources.firstOrNull { !it.exists() }?.let { throw ArchiveException(ArchiveError.MISSING_SOURCE, it.name) }
        val total = sources.sumOf { s -> s.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        val meter = Meter(listener, total, sources.size)
        val part = File(target.parentFile, target.name + ".part")
        val skip = setOf(part.canonicalPath, target.canonicalPath)
        try {
            ZipOutputStream(part.outputStream().buffered(BUFFER)).use { zip ->
                zip.setLevel(level)
                val buf = ByteArray(BUFFER)
                for (source in sources) {
                    meter.name = source.name
                    val base = source.name
                    val files = source.walkTopDown().onEnter { it.canonicalPath !in skip }.toList()
                    for (f in files) {
                        if (f.canonicalPath in skip) continue
                        val rel = if (f == source) base else base + "/" + f.relativeTo(source).invariantSeparatorsPath
                        if (f.isDirectory) {
                            zip.putNextEntry(ZipEntry("$rel/").apply { time = f.lastModified() })
                            zip.closeEntry()
                        } else {
                            zip.putNextEntry(ZipEntry(rel).apply { time = f.lastModified() })
                            f.inputStream().use { input ->
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    zip.write(buf, 0, n)
                                    meter.doneBytes += n
                                    if (!meter.tick()) throw Cancelled()
                                }
                            }
                            zip.closeEntry()
                        }
                    }
                    meter.doneItems++
                }
            }
            meter.tick(force = true)
            if (!part.renameTo(target)) throw ArchiveException(ArchiveError.UNREADABLE, target.name)
            return TransferResult(listOf(target.path), 0, false)
        } catch (e: Cancelled) {
            part.delete()
            return TransferResult(emptyList(), 0, true)
        } catch (e: IOException) {
            part.delete()
            throw ArchiveException(ArchiveError.UNREADABLE, target.name, e)
        } catch (e: RuntimeException) {
            part.delete()
            throw e
        }
    }

    private class Cancelled : RuntimeException()

    // ---------------------------------------------------------------- extract

    /** Entry names and sizes, without extracting anything. */
    fun entries(zip: File): List<Pair<String, Long>> = openZip(zip).use { z ->
        z.entries().toList().map { it.name to it.size }
    }

    private fun openZip(zip: File): ZipFile = try {
        ZipFile(zip)
    } catch (e: ZipException) {
        throw ArchiveException(ArchiveError.CORRUPT, zip.name, e)
    } catch (e: IOException) {
        throw ArchiveException(ArchiveError.UNREADABLE, zip.name, e)
    } catch (e: IllegalArgumentException) {
        throw ArchiveException(ArchiveError.CORRUPT, zip.name, e)
    }

    /**
     * Extracts everything into [destDir] (created if needed), keeping the folder structure.
     * All names are checked before anything is written; sizes are checked against [limits] and the free space;
     * every file's CRC is verified. Name clashes ask [listener] like a copy does.
     */
    fun extract(
        zip: File,
        destDir: File,
        listener: TransferListener = object : TransferListener {},
        limits: ArchiveLimits = ArchiveLimits(),
    ): TransferResult {
        openZip(zip).use { z ->
            val entries = z.entries().toList()
            if (entries.size > limits.maxEntries) throw ArchiveException(ArchiveError.TOO_MANY_ENTRIES, entries.size.toString())
            val targets = entries.associateWith { e ->
                safeTarget(destDir, e.name) ?: throw ArchiveException(ArchiveError.UNSAFE_PATH, e.name)
            }
            val total = entries.filter { !it.isDirectory }.sumOf { it.size.coerceAtLeast(0) }
            if (total > limits.maxTotalBytes) throw ArchiveException(ArchiveError.TOO_LARGE, total.toString())
            destDir.mkdirs()
            if (!destDir.isDirectory) throw ArchiveException(ArchiveError.UNREADABLE, destDir.name)
            if (total > destDir.usableSpace) throw ArchiveException(ArchiveError.NO_SPACE, total.toString())

            val files = entries.filter { !it.isDirectory }
            val meter = Meter(listener, total, files.size)
            var decision: ConflictDecision? = null
            var skipIdentical = false
            var skipped = 0
            val buf = ByteArray(BUFFER)
            for (entry in entries) {
                var target = targets.getValue(entry)
                if (entry.isDirectory) { target.mkdirs(); continue }
                meter.name = target.name
                target.parentFile?.mkdirs()
                if (target.exists()) {
                    val identical = target.length() == entry.size && target.lastModified() / 2000 == entry.time / 2000
                    if (skipIdentical && identical) { skipped++; meter.doneBytes += entry.size; meter.doneItems++; continue }
                    val d = decision ?: listener.onConflict(
                        Conflict(entry.toItem(target), target.toItem(), files.size),
                    ) ?: return TransferResult(emptyList(), skipped, true)
                    if (d.applyToAll) decision = d
                    if (d.skipIdentical) skipIdentical = true
                    when (d.choice) {
                        ConflictChoice.SKIP -> { skipped++; meter.doneBytes += entry.size; meter.doneItems++; continue }
                        ConflictChoice.KEEP_BOTH -> target = File(target.parentFile, NameConflict.keepBothName(target.name) { File(target.parentFile, it).exists() })
                        ConflictChoice.REPLACE -> Unit
                    }
                }
                val part = File(target.parentFile, target.name + ".part")
                try {
                    val crc = CRC32()
                    var written = 0L
                    z.getInputStream(entry).use { input ->
                        part.outputStream().buffered(BUFFER).use { out ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                crc.update(buf, 0, n)
                                written += n
                                meter.doneBytes += n
                                if (meter.doneBytes > limits.maxTotalBytes) throw ArchiveException(ArchiveError.TOO_LARGE, entry.name)
                                if (written > limits.ratioCheckFrom && entry.compressedSize > 0 &&
                                    written / entry.compressedSize > limits.maxRatio
                                ) throw ArchiveException(ArchiveError.BOMB, entry.name)
                                if (!meter.tick()) { part.delete(); return TransferResult(topLevel(entries, destDir), skipped, true) }
                            }
                        }
                    }
                    if (entry.crc != -1L && crc.value != entry.crc) throw ArchiveException(ArchiveError.CORRUPT, entry.name)
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) throw ArchiveException(ArchiveError.UNREADABLE, entry.name)
                    if (entry.time > 0) target.setLastModified(entry.time)
                } catch (e: ZipException) {
                    part.delete(); throw ArchiveException(ArchiveError.CORRUPT, entry.name, e)
                } catch (e: IOException) {
                    part.delete(); throw ArchiveException(ArchiveError.UNREADABLE, entry.name, e)
                } catch (e: ArchiveException) {
                    part.delete(); throw e
                }
                meter.doneItems++
                meter.tick()
            }
            meter.tick(force = true)
            return TransferResult(topLevel(entries, destDir), skipped, false)
        }
    }

    private fun topLevel(entries: List<ZipEntry>, destDir: File): List<String> =
        entries.map { it.name.replace('\\', '/').trimStart('/').substringBefore('/') }
            .filter { it.isNotEmpty() }.distinct().map { File(destDir, it).path }

    private fun ZipEntry.toItem(target: File) =
        StorageItem(name, target.name, isDirectory, size.coerceAtLeast(0), time, false)

    private fun File.toItem() = StorageItem(path, name, isDirectory, length(), lastModified(), isHidden)
}
