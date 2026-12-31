package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.local.LocalStorageProvider
import java.io.File
import java.nio.file.Files
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StreamArchiveTest {
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("stream-arc").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private val files = mapOf("a.txt" to "alpha", "docs/b.txt" to "bravo", "docs/deep/c.txt" to "charlie")

    private fun tarGz(name: String = "t.tar.gz", extra: Map<String, String> = emptyMap()): File {
        val f = File(dir, name)
        TarArchiveOutputStream(GzipCompressorOutputStream(f.outputStream())).use { tar ->
            (files + extra).forEach { (n, text) ->
                val bytes = text.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(n).apply { size = bytes.size.toLong() })
                tar.write(bytes); tar.closeArchiveEntry()
            }
        }
        return f
    }

    private fun sevenZ(): File {
        val f = File(dir, "s.7z")
        SevenZOutputFile(f).use { z ->
            files.forEach { (n, text) ->
                val src = File(dir, "src-" + n.replace('/', '_')).apply { writeText(text) }
                z.putArchiveEntry(z.createArchiveEntry(src, n))
                z.write(text.toByteArray()); z.closeArchiveEntry()
            }
        }
        return f
    }

    @Test fun listsFoldersAndFilesOfATarGz() {
        val top = StreamArchive.list(tarGz(), "").associate { it.name to it.isDirectory }
        assertEquals(mapOf("a.txt" to false, "docs" to true), top)
        assertEquals(setOf("b.txt", "deep"), StreamArchive.list(tarGz(), "docs").map { it.name }.toSet())
    }

    @Test fun extractsEverythingFromTarGzAnd7z() {
        for ((name, archive) in listOf("tar" to tarGz(), "7z" to sevenZ())) {
            val out = File(dir, "out-$name")
            val r = StreamArchive.extract(archive, out)
            assertEquals(name, "alpha", File(out, "a.txt").readText())
            assertEquals(name, "charlie", File(out, "docs/deep/c.txt").readText())
            assertTrue(r.created.isNotEmpty())
            assertTrue(out.walk().none { it.name.endsWith(".part") })
        }
    }

    @Test fun sevenZIsBrowsable() {
        assertEquals(setOf("a.txt", "docs"), StreamArchive.list(sevenZ(), "").map { it.name }.toSet())
    }

    @Test fun extractsOnlyTheSelectedItems() {
        val out = File(dir, "picked")
        StreamArchive.extract(tarGz(), out, select = listOf("docs/deep"))
        assertEquals("charlie", File(out, "deep/c.txt").readText())
        assertTrue(!File(out, "a.txt").exists())
    }

    @Test fun anEntryThatEscapesTheFolderIsRefusedBeforeAnythingIsWritten() {
        val bad = tarGz("bad.tar.gz", mapOf("../evil.txt" to "x"))
        val out = File(dir, "safe")
        val e = runCatching { StreamArchive.extract(bad, out) }.exceptionOrNull() as? ArchiveException
        assertEquals(ArchiveError.UNSAFE_PATH, e?.error)
        assertTrue(!File(dir, "evil.txt").exists())
        assertTrue(out.listFiles().isNullOrEmpty())
    }

    @Test fun nameClashAsksAndKeepBothNumbersTheName() {
        val out = File(dir, "clash").apply { mkdirs(); File(this, "a.txt").writeText("old") }
        val l = object : TransferListener {
            override fun onConflict(conflict: Conflict) = ConflictDecision(ConflictChoice.KEEP_BOTH, applyToAll = true)
        }
        StreamArchive.extract(tarGz(), out, l)
        assertEquals("old", File(out, "a.txt").readText())
        assertEquals("alpha", File(out, "a (1).txt").readText())
    }

    @Test fun aBrokenFileGivesAClearError() {
        val bogus = File(dir, "x.tar.gz").apply { writeText("this is not gzip") }
        val e = runCatching { StreamArchive.list(bogus, "") }.exceptionOrNull() as? ArchiveException
        assertTrue(e != null)
    }

    @Test fun theProviderBrowsesAndCopiesOutOfATarGz() {
        val archive = tarGz()
        val provider = ArchiveAwareProvider(LocalStorageProvider())
        assertEquals(setOf("a.txt", "docs"), provider.list(archive.path, true).map { it.name }.toSet())
        assertFalse(provider.isReadOnly(archive.path + "/docs")) // tar can be changed from the inside now
        val out = File(dir, "copied").apply { mkdirs() }
        provider.transfer(listOf(archive.path + "/docs/b.txt"), out.path, false, object : TransferListener {})
        assertEquals("bravo", File(out, "b.txt").readText())
    }

    @Test fun namesAreRecognised() {
        assertTrue(Archives.isArchive("A.TAR.GZ"))
        assertTrue(Archives.isArchive("x.7z"))
        assertTrue(!Archives.isArchive("x.arj"))
        assertEquals("backup", Archives.baseName("backup.tar.gz"))
        assertEquals("pics", Archives.baseName("pics.zip"))
    }
}
