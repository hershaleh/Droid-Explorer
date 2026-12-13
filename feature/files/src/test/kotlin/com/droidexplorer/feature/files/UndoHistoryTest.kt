package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UndoHistoryTest {
    private lateinit var root: File
    @Before fun setUp() { root = Files.createTempDirectory("de-uh").toFile(); File(root, "a.txt").writeText("1"); File(root, "b.txt").writeText("2") }
    @After fun tearDown() { root.deleteRecursively() }

    private fun controller() = ExplorerController(com.droidexplorer.storage.local.LocalStorageProvider(), root.path, settings = InMemorySettings())

    @Test fun historyIsNewestFirstAndUndoManyReversesInOrder() {
        val c = controller(); c.load()
        assertEquals(null, c.renameTo(File(root, "a.txt").path, "a2.txt"))
        assertEquals(null, c.renameTo(File(root, "b.txt").path, "b2.txt"))
        assertEquals(2, c.undoHistory.size)
        assertEquals("b2.txt", UndoDescribe.subject(c.undoHistory[0]).first)
        assertEquals(null, c.undoMany(2))
        assertTrue(File(root, "a.txt").exists() && File(root, "b.txt").exists())
        assertFalse(File(root, "a2.txt").exists())
        assertTrue(c.undoHistory.isEmpty())
    }

    @Test fun undoOneKeepsOlderActions() {
        val c = controller(); c.load()
        c.renameTo(File(root, "a.txt").path, "a2.txt"); c.renameTo(File(root, "b.txt").path, "b2.txt")
        c.undoMany(1)
        assertTrue(File(root, "b.txt").exists()); assertTrue(File(root, "a2.txt").exists())
        assertEquals(1, c.undoHistory.size)
    }

    @Test fun subjectCountsItems() {
        val s = UndoDescribe.subject(UndoOp.Moved(listOf("/x/a" to "/y/a", "/x/b" to "/y/b")))
        assertEquals("a" to 2, s)
    }
}
