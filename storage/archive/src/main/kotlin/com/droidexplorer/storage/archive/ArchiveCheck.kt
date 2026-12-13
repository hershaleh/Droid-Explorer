package com.droidexplorer.storage.archive

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** [entries] files read completely, [bytes] of data, and the names of entries that could not be read correctly. */
data class ArchiveCheckResult(val entries: Int, val bytes: Long, val bad: List<String>) {
    val ok get() = bad.isEmpty()
}

/** Integrity test of an archive (like "Test" in 7-Zip): every file is read to its end and its checksum verified; nothing is written to disk. */
object ArchiveCheck {
    fun test(archive: File, isActive: () -> Boolean = { true }, progress: (Int) -> Unit = {}): ArchiveCheckResult {
        if (!archive.isFile) throw ArchiveException(ArchiveError.UNREADABLE, archive.name)
        return if (Archives.isZip(archive.name)) zip(archive, isActive, progress) else StreamArchive.verify(archive, isActive, progress)
    }

    private fun zip(archive: File, isActive: () -> Boolean, progress: (Int) -> Unit): ArchiveCheckResult {
        val z = try { ZipFile(archive) } catch (e: IOException) { throw ArchiveException(ArchiveError.CORRUPT, archive.name, e) } catch (e: IllegalArgumentException) { throw ArchiveException(ArchiveError.CORRUPT, archive.name, e) }
        var count = 0; var bytes = 0L; val bad = ArrayList<String>()
        z.use {
            val buf = ByteArray(64 * 1024)
            val all = it.entries()
            while (all.hasMoreElements() && isActive()) {
                val e = all.nextElement()
                if (e.isDirectory) continue
                try {
                    it.getInputStream(e).use { s -> while (true) { val n = s.read(buf); if (n < 0) break; bytes += n } }
                } catch (x: IOException) { bad += e.name } catch (x: RuntimeException) { bad += e.name }
                count++; progress(count)
            }
        }
        return ArchiveCheckResult(count, bytes, bad)
    }
}
