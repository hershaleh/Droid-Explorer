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

enum class ArchiveError { WRONG_PASSWORD, UNSAFE_PATH, TOO_MANY_ENTRIES, TOO_LARGE, BOMB, NO_SPACE, CORRUPT, UNREADABLE, MISSING_SOURCE, TARGET_EXISTS, ENCRYPTED, UNSUPPORTED }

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

    internal class Meter(val listener: TransferListener, val totalBytes: Long, val totalItems: Int) {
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

    // ---------------------------------------------------------------- change

    /**
     * Changes an existing zip: removes [remove] (files or folders, by path inside the zip), adds empty folders
     * [addFolders], and adds [add] (each file or folder under the folder [into], "" is the top). An existing entry with
     * the same name as an added one is replaced. The result is built in a temporary file, checked, and only then put in
     * place of the original, so a cancelled or failed run leaves the zip as it was.
     */
    fun modify(
        zip: File,
        remove: List<String> = emptyList(),
        addFolders: List<String> = emptyList(),
        add: List<File> = emptyList(),
        into: String = "",
        rename: Pair<String, String>? = null,
        listener: TransferListener = object : TransferListener {},
    ): TransferResult {
        add.firstOrNull { !it.exists() }?.let { throw ArchiveException(ArchiveError.MISSING_SOURCE, it.name) }
        val dir = into.trim('/')
        fun inner(rel: String) = if (dir.isEmpty()) rel else "$dir/$rel"
        val skipSelf = setOf(zip.canonicalPath)
        // Everything to write, as (entry name, file or null for a folder).
        val planned = ArrayList<Pair<String, File?>>()
        for (source in add) {
            for (f in source.walkTopDown().onEnter { it.canonicalPath !in skipSelf }) {
                if (f.canonicalPath in skipSelf) continue
                val rel = if (f == source) source.name else source.name + "/" + f.relativeTo(source).invariantSeparatorsPath
                planned += (if (f.isDirectory) inner(rel) + "/" else inner(rel)) to (if (f.isDirectory) null else f)
            }
        }
        for (name in addFolders) planned += name.trim('/') + "/" to null
        val replaced = planned.map { it.first }.toSet()
        val removed = remove.map { it.trim('/') }.filter { it.isNotEmpty() }
        val total = planned.sumOf { it.second?.length() ?: 0L }
        val meter = Meter(listener, total, add.size.coerceAtLeast(1))
        val part = File(zip.parentFile, "." + zip.name + ".part")
        try {
            openZip(zip).use { old ->
                ZipOutputStream(part.outputStream().buffered(BUFFER)).use { out ->
                    val buf = ByteArray(BUFFER)
                    for (e in old.entries()) {
                        val n = e.name.replace('\\', '/').trimStart('/')
                        val bare = n.trimEnd('/')
                        // A renamed file or folder keeps everything inside it, under the new name.
                        val renamedName = rename?.let { (from, to) ->
                            val f = from.trim('/')
                            if (bare == f || bare.startsWith("$f/")) to.trim('/') + n.substring(f.length) else null
                        }
                        if (renamedName != null) {
                            out.putNextEntry(ZipEntry(renamedName).apply { time = e.time })
                            if (!e.isDirectory) old.getInputStream(e).use { input -> input.copyTo(out, BUFFER) }
                            out.closeEntry()
                            continue
                        }
                        if (n in replaced || removed.any { bare == it || bare.startsWith("$it/") }) continue
                        out.putNextEntry(ZipEntry(e.name).apply { time = e.time })
                        if (!e.isDirectory) old.getInputStream(e).use { input ->
                            while (true) {
                                val c = input.read(buf)
                                if (c < 0) break
                                out.write(buf, 0, c)
                            }
                        }
                        out.closeEntry()
                    }
                    for ((name, file) in planned) {
                        meter.name = name.substringAfterLast('/').ifEmpty { name.trimEnd('/').substringAfterLast('/') }
                        out.putNextEntry(ZipEntry(name).apply { time = file?.lastModified() ?: System.currentTimeMillis() })
                        if (file != null) file.inputStream().use { input ->
                            while (true) {
                                val c = input.read(buf)
                                if (c < 0) break
                                out.write(buf, 0, c)
                                meter.doneBytes += c
                                if (!meter.tick()) throw Cancelled()
                            }
                        }
                        out.closeEntry()
                    }
                    meter.doneItems = add.size
                }
            }
            openZip(part).close() // the new file must read back before it replaces the old one
            meter.tick(force = true)
            try {
                java.nio.file.Files.move(part.toPath(), zip.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                throw ArchiveException(ArchiveError.UNREADABLE, zip.name, e)
            }
            return TransferResult(add.map { dir.let { d -> if (d.isEmpty()) zip.path + "/" + it.name else zip.path + "/" + d + "/" + it.name } }, 0, false)
        } catch (e: Cancelled) {
            part.delete()
            return TransferResult(emptyList(), 0, true)
        } catch (e: IOException) {
            part.delete()
            throw ArchiveException(ArchiveError.UNREADABLE, zip.name, e)
        } catch (e: RuntimeException) {
            part.delete()
            throw e
        } finally {
            part.delete()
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

    /** One item directly inside an archive folder. */
    data class ArchiveChild(val name: String, val isDirectory: Boolean, val size: Long, val time: Long)

    /** The items directly inside folder [inner] of the archive ("" is the top level), with implied folders included. */
    fun list(zip: File, inner: String): List<ArchiveChild> {
        val prefix = if (inner.trim('/').isEmpty()) "" else inner.trim('/') + "/"
        val found = LinkedHashMap<String, ArchiveChild>()
        fun add(name: String, directory: Boolean, size: Long, time: Long) {
            val n = name.replace('\\', '/').trimStart('/')
            if (!n.startsWith(prefix) || n.length == prefix.length) return
            val rest = n.substring(prefix.length)
            val first = rest.substringBefore('/')
            if (first.isEmpty()) return
            val isDir = rest.contains('/') || directory
            val old = found[first]
            if (isDir) {
                if (old == null || !old.isDirectory) found[first] = ArchiveChild(first, true, 0, time)
            } else if (old == null) {
                found[first] = ArchiveChild(first, false, size.coerceAtLeast(0), time)
            }
        }
        // java.util.zip cannot read the AES-encrypted kind, so those are listed (names only, no password needed) by ZipPassword.
        val encrypted = ZipPassword.entryList(zip)
        if (encrypted != null) encrypted.forEach { add(it.name, it.isDirectory, it.size, it.time) }
        else openZip(zip).use { z -> for (e in z.entries()) add(e.name, e.isDirectory, e.size, e.time) }
        return found.values.toList()
    }

    /**
     * Extracts into [destDir] (created if needed), keeping the folder structure. With [select] (paths inside the
     * archive) only those files and folders are extracted, each under its own name.
     * All names are checked before anything is written; sizes are checked against [limits] and the free space;
     * every file's CRC is verified. Name clashes ask [listener] like a copy does.
     */
    fun extract(
        zip: File,
        destDir: File,
        listener: TransferListener = object : TransferListener {},
        limits: ArchiveLimits = ArchiveLimits(),
        select: List<String>? = null,
    ): TransferResult {
        val picked = select?.map { it.trim('/') }
        fun mapName(raw: String): String? {
            if (picked == null) return raw
            val n = raw.replace('\\', '/').trimStart('/')
            val hit = picked.firstOrNull { n.trimEnd('/') == it || n.startsWith("$it/") } ?: return null
            return hit.substringAfterLast('/') + n.removePrefix(hit)
        }
        openZip(zip).use { z ->
            val all = z.entries().toList()
            if (all.size > limits.maxEntries) throw ArchiveException(ArchiveError.TOO_MANY_ENTRIES, all.size.toString())
            val chosen = all.mapNotNull { e -> mapName(e.name)?.let { e to it } }
            val entries = chosen.map { it.first }
            val targets = chosen.associate { (e, mapped) ->
                e to (safeTarget(destDir, mapped) ?: throw ArchiveException(ArchiveError.UNSAFE_PATH, e.name))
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
            val topNames = chosen.map { it.second }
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
                                if (!meter.tick()) { part.delete(); return TransferResult(topLevel(topNames, destDir), skipped, true) }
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
            return TransferResult(topLevel(topNames, destDir), skipped, false)
        }
    }

    internal fun topLevel(names: List<String>, destDir: File): List<String> =
        names.map { it.replace('\\', '/').trimStart('/').substringBefore('/') }
            .filter { it.isNotEmpty() }.distinct().map { File(destDir, it).path }

    private fun ZipEntry.toItem(target: File) =
        StorageItem(name, target.name, isDirectory, size.coerceAtLeast(0), time, false)

    private fun File.toItem() = StorageItem(path, name, isDirectory, length(), lastModified(), isHidden)
}
