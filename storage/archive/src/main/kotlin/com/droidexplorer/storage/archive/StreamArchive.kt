package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.NameConflict
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import com.droidexplorer.storage.api.TransferResult
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import com.github.junrar.Archive
import com.github.junrar.exception.RarException
import com.github.junrar.rarfile.FileHeader
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/** TAR (plain, gz, bz2, xz), 7z and RAR, read-only: browsing and extracting with the same safety checks as ZIP. */
object StreamArchive {
    private const val BUFFER = 64 * 1024

    private class Entry(val name: String, val isDirectory: Boolean, val size: Long, val time: Long, val mode: Int = 0)

    /** Walks the entries of an archive once; [input] reads the content of the entry returned last by [next]. */
    private abstract class Source : Closeable {
        abstract fun next(): Entry?
        abstract fun input(): InputStream
    }

    /** [strict]: links and devices are an error instead of being skipped (used when the archive is rewritten, so nothing is lost silently). */
    private class TarSource(file: File, private val strict: Boolean = false) : Source() {
        private val tar: TarArchiveInputStream
        init {
            val raw = file.inputStream().buffered(BUFFER)
            val n = file.name.lowercase()
            val stream: InputStream = try {
                when {
                    n.endsWith(".tar.gz") || n.endsWith(".tgz") -> GzipCompressorInputStream(raw)
                    n.endsWith(".tar.bz2") || n.endsWith(".tbz2") -> BZip2CompressorInputStream(raw)
                    n.endsWith(".tar.xz") || n.endsWith(".txz") -> XZCompressorInputStream(raw)
                    else -> raw
                }
            } catch (e: IOException) {
                raw.close(); throw e
            }
            tar = TarArchiveInputStream(stream)
        }
        override fun next(): Entry? {
            while (true) {
                val e = tar.nextEntry ?: return null
                // Links and devices are skipped: they could point outside the destination folder.
                if (e.isSymbolicLink || e.isLink || e.isCharacterDevice || e.isBlockDevice || e.isFIFO) {
                    if (strict) throw ArchiveException(ArchiveError.UNSUPPORTED, e.name)
                    continue
                }
                return Entry(e.name, e.isDirectory, e.size, e.lastModifiedDate?.time ?: 0L, e.mode)
            }
        }
        override fun input(): InputStream = tar
        override fun close() = tar.close()
    }

    private class SevenSource(file: File, password: String?) : Source() {
        private val z = try {
            val b = SevenZFile.builder().setFile(file)
            if (!password.isNullOrEmpty()) b.setPassword(password)
            b.get()
        } catch (e: org.apache.commons.compress.PasswordRequiredException) {
            throw ArchiveException(ArchiveError.ENCRYPTED, file.name, e)
        }
        override fun next(): Entry? {
            while (true) {
                val e = z.nextEntry ?: return null
                if (e.isAntiItem) continue
                return Entry(e.name, e.isDirectory, e.size, if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0L)
            }
        }
        override fun input(): InputStream = object : InputStream() {
            override fun read(): Int = try { z.read() } catch (e: org.apache.commons.compress.PasswordRequiredException) { throw ArchiveException(ArchiveError.ENCRYPTED, "7z", e) }
            override fun read(b: ByteArray, off: Int, len: Int): Int = try { z.read(b, off, len) } catch (e: org.apache.commons.compress.PasswordRequiredException) { throw ArchiveException(ArchiveError.ENCRYPTED, "7z", e) }
        }
        override fun close() = z.close()
    }

    /** RAR 2-4 (RAR 5 and password-protected files are refused with a clear message). */
    private class RarSource(file: File) : Source() {
        private val rar: Archive = try {
            Archive(file)
        } catch (e: RarException) {
            throw ArchiveException(if (e.message?.contains("encrypt", ignoreCase = true) == true || e.message?.contains("password", ignoreCase = true) == true) ArchiveError.ENCRYPTED else if (e.javaClass.simpleName.contains("V5")) ArchiveError.UNSUPPORTED else ArchiveError.CORRUPT, file.name, e)
        }
        private var current: FileHeader? = null
        init { if (rar.isEncrypted) { rar.close(); throw ArchiveException(ArchiveError.ENCRYPTED, file.name) } }
        override fun next(): Entry? {
            val h = rar.nextFileHeader() ?: return null
            if (h.isEncrypted) throw ArchiveException(ArchiveError.ENCRYPTED, h.fileName)
            current = h
            return Entry(h.fileName.replace('\\', '/'), h.isDirectory, h.fullUnpackSize, h.mTime?.time ?: 0L)
        }
        override fun input(): InputStream = rar.getInputStream(current ?: throw IOException("no entry"))
        override fun close() = rar.close()
    }

    /** ISO 9660 disc images (read-only). */
    private class IsoSource(file: File) : Source() {
        private val iso = IsoImage(file)
        private var i = 0
        private var current: IsoImage.Item? = null
        override fun next(): Entry? {
            val it = iso.items.getOrNull(i++) ?: return null
            current = it
            return Entry(it.path, it.isDirectory, it.size, it.time)
        }
        override fun input(): InputStream = iso.open(current ?: throw IOException("no entry"))
        override fun close() = iso.close()
    }

    private fun open(file: File, password: String? = null, strict: Boolean = false): Source = try {
        when {
            file.name.endsWith(".iso", ignoreCase = true) -> IsoSource(file)
            file.name.endsWith(".7z", ignoreCase = true) -> SevenSource(file, password)
            file.name.endsWith(".rar", ignoreCase = true) -> RarSource(file)
            else -> TarSource(file, strict)
        }
    } catch (e: ArchiveException) {
        throw e
    } catch (e: IOException) {
        throw ArchiveException(ArchiveError.UNREADABLE, file.name, e)
    } catch (e: RuntimeException) {
        throw ArchiveException(ArchiveError.CORRUPT, file.name, e)
    }

    /** True when a 7z archive needs a password (to see its names or to read its files). */
    fun isEncrypted7z(file: File): Boolean {
        if (!file.name.endsWith(".7z", ignoreCase = true)) return false
        return try {
            open(file).use { s ->
                val buf = ByteArray(4096)
                while (true) {
                    val e = s.next() ?: break
                    if (e.isDirectory || e.size == 0L) continue
                    s.input().read(buf); break
                }
            }
            false
        } catch (e: ArchiveException) { e.error == ArchiveError.ENCRYPTED } catch (e: Exception) { false }
    }

    /** True when [password] opens the 7z archive: its first non-empty file reads through without error. */
    fun passwordFits7z(file: File, password: String): Boolean = try {
        open(file, password).use { s ->
            val buf = ByteArray(64 * 1024)
            var left = 4L * 1024 * 1024
            while (true) {
                val e = s.next() ?: break
                if (e.isDirectory || e.size == 0L) continue
                val ins = s.input()
                while (left > 0) { val n = ins.read(buf); if (n < 0) break; left -= n }
                break
            }
        }
        true
    } catch (e: Exception) { false }

    private inline fun <T> guarded(file: File, block: () -> T): T = try {
        block()
    } catch (e: ArchiveException) {
        throw e
    } catch (e: IOException) {
        throw ArchiveException(ArchiveError.CORRUPT, file.name, e)
    } catch (e: RuntimeException) {
        throw ArchiveException(ArchiveError.CORRUPT, file.name, e)
    }

    /** Reads every entry to its end so damaged data shows up; nothing is written. Stops at the first unreadable entry (the data after it cannot be trusted). */
    internal fun verify(archive: File, isActive: () -> Boolean, progress: (Int) -> Unit, password: String? = null): ArchiveCheckResult {
        val source = open(archive, password)
        var count = 0; var bytes = 0L; val bad = ArrayList<String>()
        var last = ""
        try {
            source.use { s ->
                val buf = ByteArray(64 * 1024)
                while (isActive()) {
                    val e = s.next() ?: break
                    last = e.name
                    if (e.isDirectory) continue
                    val input = s.input()
                    while (true) { val n = input.read(buf); if (n < 0) break; bytes += n }
                    count++; progress(count)
                }
            }
        } catch (e: IOException) { bad += last.ifEmpty { archive.name } } catch (e: RuntimeException) { bad += last.ifEmpty { archive.name } }
        return ArchiveCheckResult(count, bytes, bad)
    }

    /** The items directly inside folder [inner] ("" is the top level), with implied folders included. */
    fun list(archive: File, inner: String, password: String? = null): List<ZipArchive.ArchiveChild> {
        val prefix = if (inner.trim('/').isEmpty()) "" else inner.trim('/') + "/"
        val found = LinkedHashMap<String, ZipArchive.ArchiveChild>()
        open(archive, password).use { src ->
            guarded(archive) {
                var count = 0
                while (true) {
                    val e = src.next() ?: break
                    if (++count > ArchiveLimits().maxEntries) throw ArchiveException(ArchiveError.TOO_MANY_ENTRIES, count.toString())
                    val n = e.name.replace('\\', '/').trimStart('/').removePrefix("./")
                    if (!n.startsWith(prefix) || n.length == prefix.length) continue
                    val rest = n.substring(prefix.length)
                    val first = rest.substringBefore('/')
                    if (first.isEmpty()) continue
                    val isDir = rest.trimEnd('/').contains('/') || e.isDirectory
                    val old = found[first]
                    if (isDir) {
                        if (old == null || !old.isDirectory) found[first] = ZipArchive.ArchiveChild(first, true, 0, e.time)
                    } else if (old == null) {
                        found[first] = ZipArchive.ArchiveChild(first, false, e.size.coerceAtLeast(0), e.time)
                    }
                }
            }
        }
        return found.values.toList()
    }

    /**
     * Extracts into [destDir] like [ZipArchive.extract]: all names are checked before anything is written, sizes are
     * checked against [limits] and the free space, name clashes ask [listener], and every file's size is verified.
     */
    fun extract(
        archive: File,
        destDir: File,
        listener: TransferListener = object : TransferListener {},
        limits: ArchiveLimits = ArchiveLimits(),
        select: List<String>? = null,
        password: String? = null,
    ): TransferResult {
        val picked = select?.map { it.trim('/') }
        fun mapName(raw: String): String? {
            val n = raw.replace('\\', '/').trimStart('/').removePrefix("./")
            if (picked == null) return n
            val hit = picked.firstOrNull { n.trimEnd('/') == it || n.startsWith("$it/") } ?: return null
            return hit.substringAfterLast('/') + n.removePrefix(hit)
        }

        // Pass 1: look at every entry without writing.
        class Plan(val index: Int, val entry: Entry, val target: File)
        val plans = HashMap<Int, Plan>()
        var total = 0L
        var fileCount = 0
        open(archive, password).use { src ->
            guarded(archive) {
                var i = 0
                while (true) {
                    val e = src.next() ?: break
                    if (i + 1 > limits.maxEntries) throw ArchiveException(ArchiveError.TOO_MANY_ENTRIES, (i + 1).toString())
                    val mapped = mapName(e.name)
                    if (mapped != null && mapped.isNotEmpty()) {
                        val target = ZipArchive.safeTarget(destDir, mapped) ?: throw ArchiveException(ArchiveError.UNSAFE_PATH, e.name)
                        plans[i] = Plan(i, e, target)
                        if (!e.isDirectory) { total += e.size.coerceAtLeast(0); fileCount++ }
                    }
                    i++
                }
            }
        }
        if (total > limits.maxTotalBytes) throw ArchiveException(ArchiveError.TOO_LARGE, total.toString())
        destDir.mkdirs()
        if (!destDir.isDirectory) throw ArchiveException(ArchiveError.UNREADABLE, destDir.name)
        if (total > destDir.usableSpace) throw ArchiveException(ArchiveError.NO_SPACE, total.toString())
        val tops = plans.values.sortedBy { it.index }.map { it.target.relativeTo(destDir.canonicalFile).invariantSeparatorsPath.substringBefore('/') }
            .filter { it.isNotEmpty() }.distinct().map { File(destDir, it).path }

        // Pass 2: write.
        val start = System.nanoTime()
        var lastReport = 0L
        var doneBytes = 0L
        var doneItems = 0
        var skipped = 0
        var decision: ConflictDecision? = null
        var skipIdentical = false
        fun tick(name: String, force: Boolean = false): Boolean {
            while (listener.isPaused() && !listener.isCancelled()) Thread.sleep(50)
            if (listener.isCancelled()) return false
            val now = System.nanoTime()
            if (force || now - lastReport > 100_000_000L) {
                lastReport = now
                val seconds = (now - start) / 1e9
                listener.onProgress(TransferProgress(name, doneBytes, total, doneItems, fileCount, if (seconds > 0.2) (doneBytes / seconds).toLong() else 0L))
            }
            return true
        }
        val buf = ByteArray(BUFFER)
        open(archive, password).use { src ->
            guarded(archive) {
                var i = 0
                while (true) {
                    val e = src.next() ?: break
                    val plan = plans[i++] ?: continue
                    var target = plan.target
                    if (e.isDirectory) { target.mkdirs(); continue }
                    target.parentFile?.mkdirs()
                    if (target.exists()) {
                        val identical = target.length() == e.size && target.lastModified() / 2000 == e.time / 2000
                        if (skipIdentical && identical) { skipped++; doneBytes += e.size; doneItems++; continue }
                        val d = decision ?: listener.onConflict(
                            Conflict(StorageItem(e.name, target.name, false, e.size.coerceAtLeast(0), e.time, false),
                                StorageItem(target.path, target.name, target.isDirectory, target.length(), target.lastModified(), target.isHidden), fileCount),
                        ) ?: return TransferResult(tops, skipped, true)
                        if (d.applyToAll) decision = d
                        if (d.skipIdentical) skipIdentical = true
                        when (d.choice) {
                            ConflictChoice.SKIP -> { skipped++; doneBytes += e.size; doneItems++; continue }
                            ConflictChoice.KEEP_BOTH -> {
                                val dir = target.parentFile
                                target = File(dir, NameConflict.keepBothName(target.name) { File(dir, it).exists() })
                            }
                            ConflictChoice.REPLACE -> Unit
                        }
                    }
                    val part = File(target.parentFile, target.name + ".part")
                    try {
                        var written = 0L
                        part.outputStream().buffered(BUFFER).use { out ->
                            val input = src.input()
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                written += n
                                doneBytes += n
                                if (doneBytes > limits.maxTotalBytes || written > e.size.coerceAtLeast(0) + 1L && written > limits.ratioCheckFrom && written / (e.size.coerceAtLeast(1)) > limits.maxRatio) {
                                    throw ArchiveException(ArchiveError.BOMB, e.name)
                                }
                                if (!tick(target.name)) { part.delete(); return TransferResult(tops, skipped, true) }
                            }
                        }
                        if (written != e.size) throw ArchiveException(ArchiveError.CORRUPT, e.name)
                        if (target.exists()) target.delete()
                        if (!part.renameTo(target)) throw ArchiveException(ArchiveError.UNREADABLE, e.name)
                        if (e.time > 0) target.setLastModified(e.time)
                    } catch (ex: Exception) {
                        part.delete(); throw ex
                    }
                    doneItems++
                    tick(target.name)
                }
            }
        }
        tick("", force = true)
        return TransferResult(tops, skipped, false)
    }

    /** Archives that can be rewritten: 7z and tar (plain, gz, bz2, xz). RAR and ISO cannot (RAR may not be written; ISO is a disc image). */
    fun canModify(name: String) = name.endsWith(".7z", true) || listOf(".tar", ".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz").any { name.endsWith(it, true) }

    private interface Sink : Closeable {
        fun begin(name: String, isDirectory: Boolean, size: Long, time: Long, mode: Int)
        fun write(b: ByteArray, n: Int)
        fun end()
    }

    private class TarSink(part: File, original: String) : Sink {
        private val tar: org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
        init {
            val raw = part.outputStream().buffered(BUFFER)
            val n = original.lowercase()
            val s: java.io.OutputStream = when {
                n.endsWith(".tar.gz") || n.endsWith(".tgz") -> org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream(raw)
                n.endsWith(".tar.bz2") || n.endsWith(".tbz2") -> org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream(raw)
                n.endsWith(".tar.xz") || n.endsWith(".txz") -> org.apache.commons.compress.compressors.xz.XZCompressorOutputStream(raw)
                else -> raw
            }
            tar = org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(s)
            tar.setLongFileMode(org.apache.commons.compress.archivers.tar.TarArchiveOutputStream.LONGFILE_POSIX)
            tar.setBigNumberMode(org.apache.commons.compress.archivers.tar.TarArchiveOutputStream.BIGNUMBER_POSIX)
        }
        override fun begin(name: String, isDirectory: Boolean, size: Long, time: Long, mode: Int) {
            val e = org.apache.commons.compress.archivers.tar.TarArchiveEntry(if (isDirectory && !name.endsWith("/")) "$name/" else name)
            if (!isDirectory) e.size = size
            e.modTime = java.util.Date(if (time > 0) time else System.currentTimeMillis())
            if (mode != 0) e.mode = mode
            tar.putArchiveEntry(e)
        }
        override fun write(b: ByteArray, n: Int) = tar.write(b, 0, n)
        override fun end() = tar.closeArchiveEntry()
        override fun close() = tar.close()
    }

    private class SevenSink(part: File, password: String?) : Sink {
        private val z = if (password.isNullOrEmpty()) org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(part) else org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(part, password.toCharArray())
        override fun begin(name: String, isDirectory: Boolean, size: Long, time: Long, mode: Int) {
            val e = org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry()
            e.name = name.trimEnd('/')
            e.isDirectory = isDirectory
            e.setHasStream(!isDirectory)
            e.size = if (isDirectory) 0 else size
            e.lastModifiedDate = java.util.Date(if (time > 0) time else System.currentTimeMillis())
            z.putArchiveEntry(e)
        }
        override fun write(b: ByteArray, n: Int) = z.write(b, 0, n)
        override fun end() = z.closeArchiveEntry()
        override fun close() = z.close()
    }

    private class Cancelled : RuntimeException()

    /**
     * Changes a 7z or tar archive the way [ZipArchive.modify] changes a zip: removes [remove], adds empty folders and
     * [add] under [into], renames one item. These formats cannot be changed in place, so the whole archive is rewritten
     * into a temporary file that is checked and then put in place of the original; a failed or cancelled run leaves the
     * archive as it was. A 7z with a password stays encrypted with the same [password]. Tar files holding links or devices are refused.
     */
    fun modify(
        archive: File,
        remove: List<String> = emptyList(),
        addFolders: List<String> = emptyList(),
        add: List<File> = emptyList(),
        into: String = "",
        rename: Pair<String, String>? = null,
        listener: TransferListener = object : TransferListener {},
        password: String? = null,
    ): TransferResult {
        if (!canModify(archive.name)) throw ArchiveException(ArchiveError.UNSUPPORTED, archive.name)
        add.firstOrNull { !it.exists() }?.let { throw ArchiveException(ArchiveError.MISSING_SOURCE, it.name) }
        val dir = into.trim('/')
        fun inner(rel: String) = if (dir.isEmpty()) rel else "$dir/$rel"
        val planned = ArrayList<Pair<String, File?>>()
        for (source in add) {
            for (f in source.walkTopDown().onEnter { it.canonicalPath != archive.canonicalPath }) {
                if (f.canonicalPath == archive.canonicalPath) continue
                val rel = if (f == source) source.name else source.name + "/" + f.relativeTo(source).invariantSeparatorsPath
                planned += (if (f.isDirectory) inner(rel) + "/" else inner(rel)) to (if (f.isDirectory) null else f)
            }
        }
        for (name in addFolders) planned += name.trim('/') + "/" to null
        val replaced = planned.map { it.first.trimEnd('/') }.toSet()
        val removed = remove.map { it.trim('/') }.filter { it.isNotEmpty() }
        val meter = ZipArchive.Meter(listener, planned.sumOf { it.second?.length() ?: 0L }, add.size.coerceAtLeast(1))
        val part = File(archive.parentFile, ".part-" + archive.name) // keeps the extension, so it can be read back
        val buf = ByteArray(BUFFER)
        try {
            open(archive, password, strict = true).use { src ->
                val sink: Sink = if (archive.name.endsWith(".7z", true)) SevenSink(part, password) else TarSink(part, archive.name)
                sink.use { out ->
                    while (true) {
                        val e = src.next() ?: break
                        val n = e.name.replace('\\', '/').trimStart('/')
                        val bare = n.trimEnd('/')
                        var target = bare
                        val moved = rename?.let { (from, to) ->
                            val f = from.trim('/')
                            if (bare == f || bare.startsWith("$f/")) to.trim('/') + bare.substring(f.length) else null
                        }
                        if (moved != null) target = moved
                        else if (bare in replaced || removed.any { bare == it || bare.startsWith("$it/") }) continue
                        out.begin(target, e.isDirectory, e.size, e.time, e.mode)
                        if (!e.isDirectory) {
                            val input = src.input()
                            while (true) { val c = input.read(buf); if (c < 0) break; out.write(buf, c) }
                        }
                        out.end()
                    }
                    for ((name, file) in planned) {
                        meter.name = name.trimEnd('/').substringAfterLast('/')
                        out.begin(name.trimEnd('/'), file == null, file?.length() ?: 0L, file?.lastModified() ?: System.currentTimeMillis(), 0)
                        if (file != null) file.inputStream().use { input ->
                            while (true) {
                                val c = input.read(buf); if (c < 0) break
                                out.write(buf, c); meter.doneBytes += c
                                if (!meter.tick()) throw Cancelled()
                            }
                        }
                        out.end()
                    }
                    meter.doneItems = add.size
                }
            }
            // The new file must read back completely before it replaces the old one.
            if (verify(part, { true }, {}, password).bad.isNotEmpty()) throw ArchiveException(ArchiveError.UNREADABLE, archive.name)
            meter.tick(force = true)
            java.nio.file.Files.move(part.toPath(), archive.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            return TransferResult(add.map { if (dir.isEmpty()) archive.path + "/" + it.name else archive.path + "/" + dir + "/" + it.name }, 0, false)
        } catch (e: Cancelled) {
            return TransferResult(emptyList(), 0, true)
        } catch (e: ArchiveException) {
            throw e
        } catch (e: IOException) {
            throw ArchiveException(ArchiveError.UNREADABLE, archive.name, e)
        } finally {
            part.delete()
        }
    }
}
