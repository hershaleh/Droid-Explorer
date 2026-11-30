package com.droidexplorer.storage.local

import com.droidexplorer.storage.api.StorageException
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalRecycleBinTest {
    private lateinit var root: File
    private lateinit var bin: LocalRecycleBin

    @Before fun setUp() {
        root = Files.createTempDirectory("de-bin").toFile()
        bin = LocalRecycleBin(listOf(root.path))
    }

    @After fun tearDown() { root.deleteRecursively() }

    @Test fun movedItemsLeaveAndCanBeListedAndRestored() {
        val f = File(root, "docs/a.txt").apply { parentFile.mkdirs(); writeText("hi") }
        assertTrue(bin.supports(f.path))
        val id = bin.moveToBin(f.path)
        assertFalse(f.exists())
        val listed = bin.list().single()
        assertEquals(id, listed.id)
        assertEquals(f.absolutePath, listed.originalPath)
        assertEquals("a.txt", listed.item.name)
        val restored = bin.restore(id)
        assertEquals(f.absolutePath, restored.path)
        assertEquals("hi", f.readText())
        assertTrue(bin.list().isEmpty())
    }

    @Test fun foldersMoveWholeAndRestoreWithANewNameWhenTheOldOneIsTaken() {
        val d = File(root, "d").apply { mkdirs(); File(this, "x.txt").writeText("x") }
        val id = bin.moveToBin(d.path)
        File(root, "d").mkdirs()
        val restored = bin.restore(id)
        assertEquals("d (2)", restored.name)
        assertEquals("x", File(restored.path, "x.txt").readText())
    }

    @Test fun deletePermanentlyAndEmptyRemoveEntries() {
        val a = File(root, "a").apply { writeText("1") }
        val b = File(root, "b").apply { writeText("2") }
        val ida = bin.moveToBin(a.path); bin.moveToBin(b.path)
        assertEquals(2, bin.list().size)
        bin.deletePermanently(ida)
        assertEquals(1, bin.list().size)
        bin.empty()
        assertTrue(bin.list().isEmpty())
    }

    @Test fun volumeRootsAndBinContentsAreNotSupportedAndForeignIdsRejected() {
        assertFalse(bin.supports(root.path))
        assertFalse(bin.supports("/somewhere/else.txt"))
        val f = File(root, "a").apply { writeText("1") }
        val id = bin.moveToBin(f.path)
        assertFalse(bin.supports(bin.list().single().item.path))
        val e = runCatching { bin.deletePermanently(File(root, "a").path) }.exceptionOrNull()
        assertTrue(e is StorageException)
        bin.restore(id)
    }
}
