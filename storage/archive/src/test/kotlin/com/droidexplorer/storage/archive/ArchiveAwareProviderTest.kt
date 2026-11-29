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
        assertTrue(provider.isReadOnly(zip.path))
        assertTrue(provider.isReadOnly(zip.path + "/pack/docs"))
        assertFalse(provider.isReadOnly(dir.path))
        assertFalse(provider.isReadOnly(File(dir, "out").path))
    }

    @Test fun theArchiveFileItselfStaysAnOrdinaryFile() {
        val renamed = provider.rename(zip.path, "renamed.zip")
        assertTrue(File(renamed.path).isFile)
        assertEquals(listOf("pack"), names(renamed.path))
    }

    private fun readOnlyError(block: () -> Unit) {
        try { block(); fail("expected read-only error") } catch (e: StorageException) { assertEquals(ARCHIVE_READ_ONLY, e.message) }
    }

    @Test fun changingTheInsideOfAnArchiveIsRefused() {
        readOnlyError { provider.createFolder(zip.path + "/pack", "new") }
        readOnlyError { provider.rename(zip.path + "/pack/top.txt", "x.txt") }
        readOnlyError { provider.delete(zip.path + "/pack/top.txt") }
        readOnlyError { provider.copy(File(dir, "stage/pack/top.txt").path, zip.path + "/pack") }
        readOnlyError { provider.transfer(listOf(File(dir, "stage/pack/top.txt").path), zip.path + "/pack", false, object : com.droidexplorer.storage.api.TransferListener {}) }
        // Cutting out of an archive would delete from it.
        readOnlyError { provider.transfer(listOf(zip.path + "/pack/top.txt"), File(dir, "out").path, true, object : com.droidexplorer.storage.api.TransferListener {}) }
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
