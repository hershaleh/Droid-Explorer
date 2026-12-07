package com.droidexplorer.storage.network

import com.droidexplorer.storage.api.TransferListener
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Runs the real shell commands with "sh -c" in place of "su -c", on a folder on disk. */
class RootRemoteClientTest {
    private lateinit var dir: File
    private val fs = RootRemoteClient(listOf("sh", "-c"))

    @Before fun setUp() {
        assumeTrue(File("/bin/sh").exists())
        dir = Files.createTempDirectory("de-root").toFile()
    }
    @After fun tearDown() { if (::dir.isInitialized) dir.deleteRecursively() }

    @Test fun listsFilesAndFoldersIncludingHiddenAndOddNames() {
        File(dir, "docs").mkdirs()
        File(dir, "a b.txt").writeText("hello")
        File(dir, ".hidden").writeText("h")
        File(dir, "it's \"quoted\" \$x.txt").writeText("q")
        val list = fs.list(dir.path).associateBy { it.name }
        assertEquals(setOf("docs", "a b.txt", ".hidden", "it's \"quoted\" \$x.txt"), list.keys)
        assertTrue(list.getValue("docs").isDirectory)
        assertEquals(5L, list.getValue("a b.txt").size)
        assertFalse(list.getValue("a b.txt").isDirectory)
    }

    @Test fun anEmptyFolderListsNothingAndAFileIsNotAFolder() {
        assertTrue(fs.list(dir.path).isEmpty())
        val f = File(dir, "f.txt").apply { writeText("x") }
        try { fs.list(f.path); fail("expected error") } catch (e: java.io.IOException) { /* ok */ }
    }

    @Test fun statTellsFilesFoldersAndMissing() {
        File(dir, "d").mkdirs()
        File(dir, "f.txt").writeText("abc")
        assertTrue(fs.stat(File(dir, "d").path)!!.isDirectory)
        assertEquals(3L, fs.stat(File(dir, "f.txt").path)!!.size)
        assertEquals("f.txt", fs.stat(File(dir, "f.txt").path)!!.name)
        assertNull(fs.stat(File(dir, "nope").path))
    }

    @Test fun makeRenameAndDelete() {
        val d = File(dir, "new dir").path
        fs.mkdir(d)
        assertTrue(File(d).isDirectory)
        fs.rename(d, File(dir, "renamed").path)
        assertTrue(File(dir, "renamed").isDirectory)
        fs.delete(File(dir, "renamed").path)
        assertFalse(File(dir, "renamed").exists())
        File(dir, "full").apply { mkdirs() }.let { File(it, "x").writeText("x") }
        try { fs.delete(File(dir, "full").path); fail("a full folder must not be removed in one step") } catch (e: java.io.IOException) { /* ok */ }
        assertTrue(File(dir, "full/x").exists())
    }

    @Test fun contentStreamsBothWays() {
        val target = File(dir, "big.bin")
        val data = ByteArray(300_000) { (it % 251).toByte() }
        fs.openWrite(target.path).use { it.write(data) }
        assertTrue(data.contentEquals(target.readBytes()))
        assertTrue(data.contentEquals(fs.openRead(target.path).use { it.readBytes() }))
    }

    @Test fun readingAMissingFileFails() {
        try { fs.openRead(File(dir, "missing").path).use { it.readBytes() }; fail("expected error") } catch (e: java.io.IOException) { /* ok */ }
    }

    @Test fun aShortcutToAFolderIsFlaggedAndOnlyTheShortcutIsDeleted() {
        val real = File(dir, "real").apply { mkdirs() }
        File(real, "keep.txt").writeText("keep")
        Files.createSymbolicLink(File(dir, "link").toPath(), real.toPath())
        val link = fs.list(dir.path).first { it.name == "link" }
        assertTrue(link.isDirectory && link.isLink)
        assertFalse(fs.list(dir.path).first { it.name == "real" }.isLink)
        // The provider deletes recursively, but must not walk through the shortcut.
        val provider = NetworkAwareProvider(com.droidexplorer.storage.local.LocalStorageProvider(), { listOf(NetworkConnection.root("Root")) }, { fs })
        provider.delete("net://root" + File(dir, "link").path)
        assertFalse(File(dir, "link").exists())
        assertEquals("keep", File(real, "keep.txt").readText())
    }

    @Test fun copyingFromAndToTheRootPlaceWorksAndSkipsShortcutFolders() {
        val src = File(dir, "src").apply { mkdirs() }
        File(src, "a.txt").writeText("alpha")
        File(src, "sub").mkdirs(); File(src, "sub/b.txt").writeText("bravo")
        Files.createSymbolicLink(File(src, "loop").toPath(), src.toPath())
        val out = File(dir, "out").apply { mkdirs() }
        val provider = NetworkAwareProvider(com.droidexplorer.storage.local.LocalStorageProvider(), { listOf(NetworkConnection.root("Root")) }, { fs })
        val r = provider.transfer(listOf("net://root" + src.path), out.path, false, object : TransferListener {})
        assertFalse(r.cancelled)
        assertEquals("alpha", File(out, "src/a.txt").readText())
        assertEquals("bravo", File(out, "src/sub/b.txt").readText())
        assertFalse(File(out, "src/loop").exists())
        assertNotNull(r)
    }

    @Test fun modifiedTimeCanBeSet() {
        val f = File(dir, "t.txt").apply { writeText("x") }
        fs.setModified(f.path, 1_600_000_000_000L)
        assertEquals(1_600_000_000_000L, f.lastModified())
    }

    @Test fun availabilityIsFalseWithoutASuperuserCommand() {
        assertFalse(RootRemoteClient.isAvailable(listOf("/nonexistent/su", "-c"), 2))
        assertFalse(RootRemoteClient.isAvailable(listOf("false"), 2))
    }
}
