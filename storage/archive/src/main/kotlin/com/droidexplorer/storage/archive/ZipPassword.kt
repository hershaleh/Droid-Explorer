package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.NameConflict
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferResult
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod

/** ZIP files protected by a password (AES-256): reading and writing. The same safety limits as the normal ZIP code apply. */
object ZipPassword {
    private const val BUFFER = 64 * 1024

    fun isEncrypted(zip: File): Boolean = try { ZipFile(zip).isEncrypted } catch (e: Exception) { false }

    class Listed(val name: String, val isDirectory: Boolean, val size: Long, val time: Long)

    /** The entries of an encrypted ZIP (their names are readable without the password), or null when the ZIP is not encrypted. */
    fun entryList(zip: File): List<Listed>? = try {
        val z = ZipFile(zip)
        if (!z.isEncrypted) null else z.fileHeaders.map { Listed(it.fileName, it.isDirectory, it.uncompressedSize, it.lastModifiedTimeEpoch) }
    } catch (e: Exception) { null }

    /** True when [password] opens the first encrypted file of [zip] (an archive without encrypted files accepts any). */
    fun passwordFits(zip: File, password: String): Boolean = try {
        val z = ZipFile(zip, password.toCharArray())
        val h = z.fileHeaders.firstOrNull { !it.isDirectory && it.isEncrypted }
        if (h == null) true else { z.getInputStream(h).use { it.read() }; true }
    } catch (e: ZipException) { false } catch (e: IOException) { false }

    fun extract(
        zip: File,
        destDir: File,
        password: String,
        listener: TransferListener = object : TransferListener {},
        limits: ArchiveLimits = ArchiveLimits(),
        select: List<String>? = null,
    ): TransferResult {
        val z = try { ZipFile(zip, password.toCharArray()) } catch (e: Exception) { throw ArchiveException(ArchiveError.CORRUPT, zip.name, e) }
        val picked = select?.map { it.trim('/') }
        fun mapName(raw: String): String? {
            if (picked == null) return raw
            val n = raw.replace('\\', '/').trimStart('/')
            val hit = picked.firstOrNull { n.trimEnd('/') == it || n.startsWith("$it/") } ?: return null
            return hit.substringAfterLast('/') + n.removePrefix(hit)
        }
        val all: List<FileHeader> = try { z.fileHeaders } catch (e: ZipException) { throw ArchiveException(ArchiveError.CORRUPT, zip.name, e) }
        if (all.size > limits.maxEntries) throw ArchiveException(ArchiveError.TOO_MANY_ENTRIES, all.size.toString())
        val chosen = all.mapNotNull { h -> mapName(h.fileName)?.let { h to it } }
        val targets = chosen.associate { (h, mapped) -> h to (ZipArchive.safeTarget(destDir, mapped) ?: throw ArchiveException(ArchiveError.UNSAFE_PATH, h.fileName)) }
        val files = chosen.map { it.first }.filter { !it.isDirectory }
        val total = files.sumOf { it.uncompressedSize.coerceAtLeast(0) }
        if (total > limits.maxTotalBytes) throw ArchiveException(ArchiveError.TOO_LARGE, total.toString())
        destDir.mkdirs()
        if (!destDir.isDirectory) throw ArchiveException(ArchiveError.UNREADABLE, destDir.name)
        if (total > destDir.usableSpace) throw ArchiveException(ArchiveError.NO_SPACE, total.toString())
        // A wrong password is reported before anything is written.
        files.firstOrNull { it.isEncrypted }?.let { h ->
            try { z.getInputStream(h).use { it.read() } } catch (e: ZipException) { throw ArchiveException(ArchiveError.WRONG_PASSWORD, zip.name, e) }
        }

        val meter = ZipArchive.Meter(listener, total, files.size)
        var skipped = 0
        val buf = ByteArray(BUFFER)
        for ((h, _) in chosen) {
            var target = targets.getValue(h)
            if (h.isDirectory) { target.mkdirs(); continue }
            meter.name = target.name
            target.parentFile?.mkdirs()
            if (target.exists()) {
                val d = listener.onConflict(Conflict(target.toItemSimple(), target.toItemSimple(), files.size)) ?: return TransferResult(emptyList(), skipped, true)
                when (d.choice) {
                    ConflictChoice.SKIP -> { skipped++; meter.doneItems++; continue }
                    ConflictChoice.KEEP_BOTH -> target = File(target.parentFile, NameConflict.keepBothName(target.name) { File(target.parentFile, it).exists() })
                    ConflictChoice.REPLACE -> Unit
                }
            }
            val part = File(target.parentFile, target.name + ".part")
            try {
                val crc = CRC32()
                var written = 0L
                z.getInputStream(h).use { input ->
                    part.outputStream().buffered(BUFFER).use { out ->
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); crc.update(buf, 0, n); written += n; meter.doneBytes += n
                            if (meter.doneBytes > limits.maxTotalBytes) throw ArchiveException(ArchiveError.TOO_LARGE, h.fileName)
                            if (written > limits.ratioCheckFrom && h.compressedSize > 0 && written / h.compressedSize > limits.maxRatio) throw ArchiveException(ArchiveError.BOMB, h.fileName)
                            if (!meter.tick()) { part.delete(); return TransferResult(ZipArchive.topLevel(chosen.map { it.second }, destDir), skipped, true) }
                        }
                    }
                }
                if (h.crc != 0L && h.encryptionMethod != EncryptionMethod.AES && crc.value != h.crc) throw ArchiveException(ArchiveError.CORRUPT, h.fileName)
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) throw ArchiveException(ArchiveError.UNREADABLE, h.fileName)
                if (h.lastModifiedTimeEpoch > 0) target.setLastModified(h.lastModifiedTimeEpoch)
            } catch (e: ZipException) {
                part.delete(); throw ArchiveException(if (e.type == ZipException.Type.WRONG_PASSWORD) ArchiveError.WRONG_PASSWORD else ArchiveError.CORRUPT, h.fileName, e)
            } catch (e: IOException) {
                part.delete(); throw ArchiveException(ArchiveError.UNREADABLE, h.fileName, e)
            } catch (e: ArchiveException) { part.delete(); throw e }
            meter.doneItems++; meter.tick()
        }
        meter.tick(force = true)
        return TransferResult(ZipArchive.topLevel(chosen.map { it.second }, destDir), skipped, false)
    }

    private fun File.toItemSimple() = com.droidexplorer.storage.api.StorageItem(path, name, isDirectory, length(), lastModified(), false)

    /** Zips [sources] into [target] (which must not exist). With a [password] the files are encrypted with AES-256; [level] is 0 (store) to 9. */
    fun create(
        sources: List<File>,
        target: File,
        password: String?,
        level: Int = 5,
        listener: TransferListener = object : TransferListener {},
    ): TransferResult {
        if (target.exists()) throw ArchiveException(ArchiveError.TARGET_EXISTS, target.name)
        sources.firstOrNull { !it.exists() }?.let { throw ArchiveException(ArchiveError.MISSING_SOURCE, it.name) }
        val total = sources.sumOf { s -> s.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        val meter = ZipArchive.Meter(listener, total, sources.size)
        val part = File(target.parentFile, target.name + ".part")
        val skip = setOf(part.canonicalPath, target.canonicalPath)
        part.delete()
        try {
            val z = if (password.isNullOrEmpty()) ZipFile(part) else ZipFile(part, password.toCharArray())
            fun params(name: String, f: File) = ZipParameters().apply {
                fileNameInZip = name
                lastModifiedFileTime = f.lastModified()
                compressionLevel = when (level.coerceIn(0, 9)) { 0 -> CompressionLevel.NO_COMPRESSION; in 1..2 -> CompressionLevel.FASTEST; in 3..4 -> CompressionLevel.FAST; 5 -> CompressionLevel.NORMAL; in 6..7 -> CompressionLevel.MAXIMUM; else -> CompressionLevel.ULTRA }
                if (!password.isNullOrEmpty()) { isEncryptFiles = true; encryptionMethod = EncryptionMethod.AES; aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256 }
            }
            for (source in sources) {
                meter.name = source.name
                val files = source.walkTopDown().onEnter { it.canonicalPath !in skip }.toList()
                for (f in files) {
                    if (f.canonicalPath in skip) continue
                    val rel = if (f == source) source.name else source.name + "/" + f.relativeTo(source).invariantSeparatorsPath
                    if (f.isDirectory) continue // empty folders are not kept in password archives
                    z.addFile(f, params(rel, f))
                    meter.doneBytes += f.length()
                    if (!meter.tick()) { part.delete(); return TransferResult(emptyList(), 0, true) }
                }
                meter.doneItems++
            }
            meter.tick(force = true)
            if (!part.renameTo(target)) throw ArchiveException(ArchiveError.UNREADABLE, target.name)
            return TransferResult(listOf(target.path), 0, false)
        } catch (e: ZipException) {
            part.delete(); throw ArchiveException(ArchiveError.UNREADABLE, target.name, e)
        } catch (e: IOException) {
            part.delete(); throw ArchiveException(ArchiveError.UNREADABLE, target.name, e)
        } catch (e: RuntimeException) {
            part.delete(); throw e
        }
    }
}
