package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.TransferListener
import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ZipArchiveTest {
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("zip").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun file(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun expect(error: ArchiveError, block: () -> Unit) {
        try { block(); fail("expected $error") } catch (e: ArchiveException) { assertEquals(error, e.error) }
    }

    @Test fun roundTripKeepsStructureNamesAndEmptyFolders() {
        file("src/a.txt", "alpha")
        file("src/sub/דוח.txt", "hebrew")
        File(dir, "src/empty").mkdirs()
        val zip = File(dir, "out.zip")
        val r = ZipArchive.create(listOf(File(dir, "src")), zip)
        assertFalse(r.cancelled)
        assertTrue(zip.exists())
        assertFalse(File(dir, "out.zip.part").exists())

        val out = File(dir, "out")
        ZipArchive.extract(zip, out)
        assertEquals("alpha", File(out, "src/a.txt").readText())
        assertEquals("hebrew", File(out, "src/sub/דוח.txt").readText())
        assertTrue(File(out, "src/empty").isDirectory)
    }

    @Test fun createRefusesToOverwriteAndReportsMissingSources() {
        file("a.txt", "x")
        val zip = file("o.zip", "old")
        expect(ArchiveError.TARGET_EXISTS) { ZipArchive.create(listOf(File(dir, "a.txt")), zip) }
        expect(ArchiveError.MISSING_SOURCE) { ZipArchive.create(listOf(File(dir, "nope")), File(dir, "n.zip")) }
    }

    @Test fun zipThatContainsItselfIsNotRecursive() {
        file("src/a.txt", "x")
        val zip = File(dir, "src/inside.zip")
        ZipArchive.create(listOf(File(dir, "src")), zip)
        val names = ZipArchive.entries(zip).map { it.first }
        assertTrue(names.none { it.contains("inside.zip") })
    }

    private fun evilZip(name: String): File {
        val zip = File(dir, "evil.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("ok.txt")); z.write("fine".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry(name)); z.write("bad".toByteArray()); z.closeEntry()
        }
        return zip
    }

    @Test fun pathTraversalIsRejectedBeforeAnythingIsWritten() {
        for (bad in listOf("../evil.txt", "a/../../evil.txt", "/abs/evil.txt", "C:/evil.txt", "..\\evil.txt")) {
            val out = File(dir, "out-" + bad.hashCode())
            expect(ArchiveError.UNSAFE_PATH) { ZipArchive.extract(evilZip(bad), out) }
            assertFalse("nothing is extracted for $bad", File(out, "ok.txt").exists())
            assertFalse(File(dir, "evil.txt").exists())
            File(dir, "evil.zip").delete()
        }
    }

    @Test fun safeTargetAllowsNormalNames() {
        assertNotNull(ZipArchive.safeTarget(dir, "a/b/c.txt"))
        assertNotNull(ZipArchive.safeTarget(dir, "a/./b.txt"))
        assertNull(ZipArchive.safeTarget(dir, "../x"))
    }

    @Test fun limitsStopArchiveBombs() {
        file("a.txt", "1"); file("b.txt", "2")
        val zip = File(dir, "two.zip")
        ZipArchive.create(listOf(File(dir, "a.txt"), File(dir, "b.txt")), zip)
        expect(ArchiveError.TOO_MANY_ENTRIES) { ZipArchive.extract(zip, File(dir, "o1"), limits = ArchiveLimits(maxEntries = 1)) }
        expect(ArchiveError.TOO_LARGE) { ZipArchive.extract(zip, File(dir, "o2"), limits = ArchiveLimits(maxTotalBytes = 1)) }

        // A highly compressible file trips the ratio check.
        File(dir, "zeros.bin").outputStream().use { o -> val chunk = ByteArray(1 shl 20); repeat(8) { o.write(chunk) } }
        val bomb = File(dir, "bomb.zip")
        ZipArchive.create(listOf(File(dir, "zeros.bin")), bomb)
        expect(ArchiveError.BOMB) {
            ZipArchive.extract(bomb, File(dir, "o3"), limits = ArchiveLimits(maxRatio = 100, ratioCheckFrom = 1024 * 1024))
        }
        assertFalse(File(dir, "o3/zeros.bin").exists())
        assertFalse(File(dir, "o3/zeros.bin.part").exists())
    }

    @Test fun damagedContentIsDetectedByCrc() {
        // A stored (uncompressed) entry; one content byte is changed afterwards, so the checksum no longer matches.
        val zip = File(dir, "bad.zip")
        val data = "hello world".toByteArray()
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("f.txt").apply {
                method = ZipEntry.STORED; size = data.size.toLong(); compressedSize = data.size.toLong()
                crc = CRC32().apply { update(data) }.value
            })
            z.write(data); z.closeEntry()
        }
        val bytes = zip.readBytes()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("hello world")
        bytes[at] = 'J'.code.toByte()
        zip.writeBytes(bytes)
        expect(ArchiveError.CORRUPT) { ZipArchive.extract(zip, File(dir, "o")) }
        assertFalse(File(dir, "o/f.txt").exists())
        assertFalse(File(dir, "o/f.txt.part").exists())
    }

    @Test fun notAZipIsReportedAsCorrupt() {
        expect(ArchiveError.CORRUPT) { ZipArchive.extract(file("fake.zip", "not a zip"), File(dir, "o")) }
    }

    private fun conflictZip(): File {
        file("pack/x.txt", "new")
        val zip = File(dir, "p.zip")
        ZipArchive.create(listOf(File(dir, "pack")), zip)
        return zip
    }

    private fun answering(choice: ConflictChoice) = object : TransferListener {
        var asked = 0
        override fun onConflict(conflict: Conflict): ConflictDecision? { asked++; return ConflictDecision(choice) }
    }

    @Test fun conflictsAskAndHonourReplaceSkipAndKeepBoth() {
        val zip = conflictZip()
        for ((choice, expectOld, expectCopy) in listOf(
            Triple(ConflictChoice.REPLACE, false, false),
            Triple(ConflictChoice.SKIP, true, false),
            Triple(ConflictChoice.KEEP_BOTH, true, true),
        )) {
            val out = File(dir, "out-$choice")
            file("out-$choice/pack/x.txt", "old")
            val l = answering(choice)
            ZipArchive.extract(zip, out, l)
            assertEquals(1, l.asked)
            assertEquals(if (expectOld) "old" else "new", File(out, "pack/x.txt").readText())
            assertEquals(expectCopy, File(out, "pack").listFiles()!!.size == 2)
        }
    }

    @Test fun cancellingConflictQuestionStopsExtraction() {
        val zip = conflictZip()
        file("o/pack/x.txt", "old")
        val r = ZipArchive.extract(zip, File(dir, "o"), object : TransferListener {
            override fun onConflict(conflict: Conflict): ConflictDecision? = null
        })
        assertTrue(r.cancelled)
        assertEquals("old", File(dir, "o/pack/x.txt").readText())
    }

    @Test fun cancellingWhileCreatingLeavesNoFile() {
        file("big.bin", "x".repeat(1000))
        val zip = File(dir, "c.zip")
        val r = ZipArchive.create(listOf(File(dir, "big.bin")), zip, listener = object : TransferListener {
            override fun isCancelled() = true
        })
        assertTrue(r.cancelled)
        assertFalse(zip.exists())
        assertFalse(File(dir, "c.zip.part").exists())
    }
}
