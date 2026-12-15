package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferResult
import java.io.File
import java.io.IOException
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipParameters
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream

/** The archive kinds that can be created. ZIP is made by [ZipArchive] / [ZipPassword]; the others here. RAR cannot be created (its licence forbids it). */
enum class ArchiveFormat(val extension: String) {
    ZIP(".zip"), SEVEN_Z(".7z"), TAR_GZ(".tar.gz"), TAR_XZ(".tar.xz");

    /** [name] with this format's extension: any archive extension it already has is replaced. */
    fun nameFor(name: String): String {
        val n = name.trim()
        return (if (Archives.isArchive(n)) Archives.baseName(n) else n) + extension
    }
}

object ArchiveWriter {
    private const val BUFFER = 64 * 1024

    /** Creates a 7z, tar.gz or tar.xz of [sources] (folders keep their structure) at [target], which must not exist. [level] is 0 to 9. A [password] (7z only) encrypts the archive with AES-256. */
    fun create(sources: List<File>, target: File, format: ArchiveFormat, level: Int = 5, listener: TransferListener = object : TransferListener {}, password: String? = null): TransferResult {
        require(format != ArchiveFormat.ZIP) { "ZIP is created by ZipArchive" }
        if (target.exists()) throw ArchiveException(ArchiveError.TARGET_EXISTS, target.name)
        sources.firstOrNull { !it.exists() }?.let { throw ArchiveException(ArchiveError.MISSING_SOURCE, it.name) }
        val total = sources.sumOf { s -> s.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        val meter = ZipArchive.Meter(listener, total, sources.size)
        val part = File(target.parentFile, target.name + ".part")
        val skip = setOf(part.canonicalPath, target.canonicalPath)
        part.delete()
        val lvl = level.coerceIn(0, 9)
        val buf = ByteArray(BUFFER)

        /** Walks the sources, calling [entry] for every file or folder with its archive name; returns false when cancelled. */
        fun walk(entry: (File, String, Boolean) -> Unit, data: (ByteArray, Int) -> Unit, end: () -> Unit): Boolean {
            for (source in sources) {
                meter.name = source.name
                for (f in source.walkTopDown().onEnter { it.canonicalPath !in skip }) {
                    if (f.canonicalPath in skip) continue
                    val rel = if (f == source) source.name else source.name + "/" + f.relativeTo(source).invariantSeparatorsPath
                    if (f.isDirectory) { entry(f, "$rel/", true); end(); continue }
                    entry(f, rel, false)
                    f.inputStream().use { input ->
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            data(buf, n); meter.doneBytes += n
                            if (!meter.tick()) return false
                        }
                    }
                    end()
                }
                meter.doneItems++
            }
            return true
        }

        try {
            val finished = if (format == ArchiveFormat.SEVEN_Z) {
                (if (password.isNullOrEmpty()) SevenZOutputFile(part) else SevenZOutputFile(part, password.toCharArray())).use { z ->
                    z.setContentCompression(if (lvl == 0) org.apache.commons.compress.archivers.sevenz.SevenZMethod.COPY else org.apache.commons.compress.archivers.sevenz.SevenZMethod.LZMA2)
                    if (lvl > 0) z.setContentMethods(listOf(org.apache.commons.compress.archivers.sevenz.SevenZMethodConfiguration(org.apache.commons.compress.archivers.sevenz.SevenZMethod.LZMA2, org.tukaani.xz.LZMA2Options(lvl))))
                    walk({ f, name, _ -> z.putArchiveEntry(z.createArchiveEntry(f, name)) }, { b, n -> z.write(b, 0, n) }, { z.closeArchiveEntry() })
                }
            } else {
                val raw = part.outputStream().buffered(BUFFER)
                val compressed: java.io.OutputStream = if (format == ArchiveFormat.TAR_GZ)
                    GzipCompressorOutputStream(raw, GzipParameters().apply { compressionLevel = lvl.coerceAtLeast(1) })
                else XZCompressorOutputStream(raw, lvl)
                TarArchiveOutputStream(compressed).use { tar ->
                    tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                    walk({ f, name, _ -> tar.putArchiveEntry(TarArchiveEntry(f, name)) }, { b, n -> tar.write(b, 0, n) }, { tar.closeArchiveEntry() })
                }
            }
            if (!finished) { part.delete(); return TransferResult(emptyList(), 0, true) }
            meter.tick(force = true)
            if (!part.renameTo(target)) throw ArchiveException(ArchiveError.UNREADABLE, target.name)
            return TransferResult(listOf(target.path), 0, false)
        } catch (e: IOException) {
            part.delete(); throw ArchiveException(ArchiveError.UNREADABLE, target.name, e)
        } catch (e: RuntimeException) {
            part.delete(); throw e
        }
    }
}
