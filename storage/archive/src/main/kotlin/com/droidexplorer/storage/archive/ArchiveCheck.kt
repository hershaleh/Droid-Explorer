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
    fun test(archive: File, isActive: () -> Boolean = { true }, progress: (Int) -> Unit = {}, password: String? = null): ArchiveCheckResult {
        if (!archive.isFile) throw ArchiveException(ArchiveError.UNREADABLE, archive.name)
        if (Archives.isZip(archive.name) && ZipPassword.isEncrypted(archive)) {
            if (password.isNullOrEmpty()) throw ArchiveException(ArchiveError.ENCRYPTED, archive.name)
            if (!ZipPassword.passwordFits(archive, password)) throw ArchiveException(ArchiveError.WRONG_PASSWORD, archive.name)
            return encryptedZip(archive, password, isActive, progress)
        }
        if (!Archives.isZip(archive.name) && StreamArchive.isEncrypted7z(archive)) {
            if (password.isNullOrEmpty()) throw ArchiveException(ArchiveError.ENCRYPTED, archive.name)
            if (!StreamArchive.passwordFits7z(archive, password)) throw ArchiveException(ArchiveError.WRONG_PASSWORD, archive.name)
            return StreamArchive.verify(archive, isActive, progress, password)
        }
        return if (Archives.isZip(archive.name)) zip(archive, isActive, progress) else StreamArchive.verify(archive, isActive, progress)
    }

    private fun encryptedZip(archive: File, password: String, isActive: () -> Boolean, progress: (Int) -> Unit): ArchiveCheckResult {
        var count = 0; var bytes = 0L; val bad = ArrayList<String>()
        val z = try { net.lingala.zip4j.ZipFile(archive, password.toCharArray()) } catch (e: Exception) { throw ArchiveException(ArchiveError.CORRUPT, archive.name, e) }
        val buf = ByteArray(64 * 1024)
        for (h in z.fileHeaders) {
            if (!isActive()) break
            if (h.isDirectory) continue
            try { z.getInputStream(h).use { s -> while (true) { val n = s.read(buf); if (n < 0) break; bytes += n } } }
            catch (e: IOException) { bad += h.fileName } catch (e: RuntimeException) { bad += h.fileName }
            count++; progress(count)
        }
        return ArchiveCheckResult(count, bytes, bad)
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
                    val crc = java.util.zip.CRC32()
                    var size = 0L
                    it.getInputStream(e).use { s -> while (true) { val n = s.read(buf); if (n < 0) break; bytes += n; size += n; crc.update(buf, 0, n) } }
                    // The JDK does not check the stored checksum itself, so it is compared here.
                    if ((e.crc != -1L && crc.value != e.crc) || (e.size >= 0 && size != e.size)) bad += e.name
                } catch (x: IOException) { bad += e.name } catch (x: RuntimeException) { bad += e.name }
                count++; progress(count)
            }
        }
        return ArchiveCheckResult(count, bytes, bad)
    }
}
