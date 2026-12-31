package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.StorageException
import com.droidexplorer.storage.local.LocalStorageProvider
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ArchiveAwareProviderTest {
    private lateinit var dir: File
    private val provider = ArchiveAwareProvider(LocalStorageProvider())
    private lateinit var zip: File

    @Before fun setUp() {
        dir = Files.createTempDirectory("aap").toFile()
        File(dir, "stage/pack/docs").mkdirs()
        File(dir, "stage/pack/docs/readme.txt").writeText("read me")
        File(dir, "stage/pack/docs/דוח.txt").writeText("hebrew")
        File(dir, "stage/pack/top.txt").writeText("top")
        File(dir, "stage/pack/.secret").writeText("s")
        zip = File(dir, "pack.zip")
        ZipArchive.create(listOf(File(dir, "stage/pack")), zip)
        File(dir, "out").mkdirs()
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun names(path: String, hidden: Boolean = false) = provider.list(path, hidden).map { it.name }.sorted()

    @Test fun anArchiveListsLikeAFolderAtEveryLevel() {
        assertEquals(listOf("pack"), names(zip.path))
        assertEquals(listOf("docs", "top.txt"), names(zip.path + "/pack"))
        assertEquals(listOf(".secret", "docs", "top.txt"), names(zip.path + "/pack", hidden = true))
        assertEquals(listOf("readme.txt", "דוח.txt"), names(zip.path + "/pack/docs"))
        val file = provider.list(zip.path + "/pack/docs").first { it.name == "readme.txt" }
        assertEquals(zip.path + "/pack/docs/readme.txt", file.path)
        assertEquals(7L, file.sizeBytes)
        assertFalse(file.isDirectory)
        assertTrue(provider.list(zip.path + "/pack").first { it.name == "docs" }.isDirectory)
    }

    @Test fun readOnlyOnlyInsideAnArchive() {
        assertFalse(provider.isReadOnly(zip.path)) // a zip can be changed from the inside
        assertFalse(provider.isReadOnly(zip.path + "/pack/docs"))
        val tar = File(dir, "x.rar").apply { writeText("t") }
        assertTrue(provider.isReadOnly(tar.path))
        assertFalse(provider.isReadOnly(File(dir, "y.7z").path + "/inside"))
        assertFalse(provider.isReadOnly(File(dir, "y.tar.gz").path + "/inside"))
        assertTrue(provider.isReadOnly(tar.path + "/inside"))
        assertFalse(provider.isReadOnly(dir.path))
        assertFalse(provider.isReadOnly(File(dir, "out").path))
    }

    @Test fun isInsideTellsPlacesInsideAnArchiveFromTheArchiveItself() {
        assertFalse(Archives.isInside(zip.path))
        assertTrue(Archives.isInside(zip.path + "/pack"))
        assertTrue(Archives.isInside(zip.path + "/pack/docs/readme.txt"))
        assertFalse(Archives.isInside(File(dir, "out").path))
    }

    @Test fun theArchiveFileItselfStaysAnOrdinaryFile() {
        val renamed = provider.rename(zip.path, "renamed.zip")
        assertTrue(File(renamed.path).isFile)
        assertEquals(listOf("pack"), names(renamed.path))
    }

    private fun readOnlyError(block: () -> Unit) {
        try { block(); fail("expected read-only error") } catch (e: StorageException) { assertEquals(ARCHIVE_READ_ONLY, e.message) }
    }

    private val quiet = object : com.droidexplorer.storage.api.TransferListener {}

    @Test fun renamingInsideAnArchiveAndArchiveToArchiveAreRefused() {
        readOnlyError { provider.copy(File(dir, "stage/pack/top.txt").path, zip.path + "/pack") }
        // Cutting out of an archive would delete from it.
        readOnlyError { provider.transfer(listOf(zip.path + "/pack/top.txt"), File(dir, "out").path, true, quiet) }
    }

    @Test fun renamingInsideAZipKeepsTheContent() {
        provider.rename(zip.path + "/pack/top.txt", "renamed.txt")
        provider.rename(zip.path + "/pack/docs", "papers")
        assertEquals(listOf("papers", "renamed.txt"), names(zip.path + "/pack"))
        assertEquals(listOf("readme.txt", "דוח.txt"), names(zip.path + "/pack/papers"))
        val out = File(dir, "out")
        provider.transfer(listOf(zip.path + "/pack/papers/readme.txt", zip.path + "/pack/renamed.txt"), out.path, false, quiet)
        assertEquals("read me", File(out, "readme.txt").readText())
        assertEquals("top", File(out, "renamed.txt").readText())
        try { provider.rename(zip.path + "/pack/papers", "RENAMED.TXT"); fail("expected error") } catch (e: StorageException) { /* exists */ }
        try { provider.rename(zip.path + "/pack/papers", "a/b"); fail("expected error") } catch (e: StorageException) { /* invalid */ }
    }

    @Test fun otherArchiveTypesStayReadOnlyInside() {
        val tar = File(dir, "x.rar").apply { writeText("t") }
        readOnlyError { provider.rename(tar.path + "/a.txt", "b.txt") }
        readOnlyError { provider.createFolder(tar.path, "new") }
        readOnlyError { provider.delete(tar.path + "/a.txt") }
        readOnlyError { provider.transfer(listOf(File(dir, "stage/pack/top.txt").path), tar.path, false, quiet) }
    }

    @Test fun filesCanBeAddedToAnExistingZip() {
        val extra = File(dir, "extra").apply { mkdirs() }
        File(extra, "a.txt").writeText("aaa")
        val single = File(dir, "single.txt").apply { writeText("one") }
        val r = provider.transfer(listOf(extra.path, single.path), zip.path + "/pack/docs", false, quiet)
        assertFalse(r.cancelled)
        assertEquals(listOf("extra", "readme.txt", "single.txt", "דוח.txt"), names(zip.path + "/pack/docs"))
        assertEquals(listOf("a.txt"), names(zip.path + "/pack/docs/extra"))
        assertTrue(single.exists() && extra.exists()) // a copy keeps the sources
        // The old content is intact.
        val out = File(dir, "out")
        provider.transfer(listOf(zip.path + "/pack/docs/readme.txt"), out.path, false, quiet)
        assertEquals("read me", File(out, "readme.txt").readText())
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun addingAFileWithTheSameNameReplacesIt() {
        val newer = File(dir, "readme.txt").apply { writeText("new text") }
        provider.transfer(listOf(newer.path), zip.path + "/pack/docs", false, quiet)
        assertEquals(listOf("readme.txt", "דוח.txt"), names(zip.path + "/pack/docs"))
        val out = File(dir, "out")
        provider.transfer(listOf(zip.path + "/pack/docs/readme.txt"), out.path, false, quiet)
        assertEquals("new text", File(out, "readme.txt").readText())
    }

    @Test fun movingIntoAZipRemovesTheSourceAfterwards() {
        val single = File(dir, "move-me.txt").apply { writeText("m") }
        provider.transfer(listOf(single.path), zip.path, true, quiet)
        assertFalse(single.exists())
        assertTrue("move-me.txt" in names(zip.path))
    }

    @Test fun anArchiveCannotBeAddedToItself() {
        try { provider.transfer(listOf(zip.path), zip.path, false, quiet); fail("expected error") } catch (e: StorageException) { /* ok */ }
        assertEquals(listOf("pack"), names(zip.path))
    }

    @Test fun newFolderAndDeleteInsideAZip() {
        provider.createFolder(zip.path + "/pack", "fresh")
        assertTrue(provider.list(zip.path + "/pack").first { it.name == "fresh" }.isDirectory)
        try { provider.createFolder(zip.path + "/pack", "FRESH"); fail("expected error") } catch (e: StorageException) { /* exists */ }
        provider.delete(zip.path + "/pack/docs") // a folder goes with everything in it
        provider.delete(zip.path + "/pack/top.txt")
        assertEquals(listOf("fresh"), names(zip.path + "/pack"))
        assertEquals(listOf("pack"), names(zip.path))
    }

    @Test fun filesAndFoldersCopyOutOfAnArchive() {
        val out = File(dir, "out")
        val r = provider.transfer(
            listOf(zip.path + "/pack/docs", zip.path + "/pack/top.txt"), out.path, false,
            object : com.droidexplorer.storage.api.TransferListener {},
        )
        assertFalse(r.cancelled)
        assertEquals("read me", File(out, "docs/readme.txt").readText())
        assertEquals("hebrew", File(out, "docs/דוח.txt").readText())
        assertEquals("top", File(out, "top.txt").readText())
        assertFalse("only the chosen items come out", File(out, ".secret").exists())
        assertEquals(setOf("docs", "top.txt"), r.created.map { File(it).name }.toSet())
    }

    @Test fun extractingASingleFileDoesNotExtractItsSiblings() {
        val out = File(dir, "out")
        provider.transfer(listOf(zip.path + "/pack/docs/readme.txt"), out.path, false, object : com.droidexplorer.storage.api.TransferListener {})
        assertEquals(listOf("readme.txt"), out.list()!!.toList())
    }
}
