package com.droidexplorer.storage.archive

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArchiveCheckTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("arc-check").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun ZipOutputStream.stored(name: String, text: String) {
        val b = text.toByteArray()
        putNextEntry(ZipEntry(name).apply { method = ZipEntry.STORED; size = b.size.toLong(); compressedSize = b.size.toLong(); crc = java.util.zip.CRC32().also { it.update(b) }.value })
        write(b); closeEntry()
    }

    private fun zip(): File {
        val f = File(dir, "a.zip")
        ZipOutputStream(f.outputStream()).use { z ->
            z.stored("one.txt", "hello world hello world")
            z.putNextEntry(ZipEntry("d/")); z.closeEntry()
            z.stored("d/two.txt", "second file")
        }
        return f
    }

    @Test fun healthyZipPasses() {
        val r = ArchiveCheck.test(zip())
        assertTrue(r.ok); assertEquals(2, r.entries); assertEquals(34L, r.bytes)
    }

    @Test fun damagedZipDataIsReported() {
        val f = zip()
        val bytes = f.readBytes()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("second file")
        bytes[at + 2] = (bytes[at + 2] + 1).toByte()
        f.writeBytes(bytes)
        val r = ArchiveCheck.test(f)
        assertFalse(r.ok); assertEquals(listOf("d/two.txt"), r.bad)
    }

    @Test fun notAnArchiveIsCorrupt() {
        val f = File(dir, "x.zip").apply { writeText("this is not a zip") }
        try { ArchiveCheck.test(f); throw AssertionError("expected failure") } catch (e: ArchiveException) { assertEquals(ArchiveError.CORRUPT, e.error) }
    }

    @Test fun healthyTarGzPassesAndTruncatedOneFails() {
        val f = File(dir, "t.tar.gz")
        TarArchiveOutputStream(GzipCompressorOutputStream(f.outputStream())).use { tar ->
            val bytes = ByteArray(200_000) { (it % 251).toByte() }
            tar.putArchiveEntry(TarArchiveEntry("big.bin").apply { size = bytes.size.toLong() }); tar.write(bytes); tar.closeArchiveEntry()
        }
        val ok = ArchiveCheck.test(f)
        assertTrue(ok.ok); assertEquals(1, ok.entries); assertEquals(200_000L, ok.bytes)
        val cut = File(dir, "cut.tar.gz"); cut.writeBytes(f.readBytes().copyOf((f.length() / 2).toInt()))
        assertFalse(ArchiveCheck.test(cut).ok)
    }

    @Test fun cancelStopsEarly() {
        var calls = 0
        val r = ArchiveCheck.test(zip(), isActive = { calls++ < 1 })
        assertEquals(1, r.entries)
    }
}
