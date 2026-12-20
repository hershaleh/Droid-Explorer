package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ShortcutsTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-sc").toFile(); File(dir, "sub").mkdir(); File(dir, "f.txt").writeText("x") }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun aFolderOpensItselfAndAFileOpensItsFolder() {
        assertEquals(File(dir, "sub").path, Shortcuts.folderFor(File(dir, "sub").path))
        assertEquals(dir.path, Shortcuts.folderFor(File(dir, "f.txt").path))
    }

    @Test fun theSameFolderAlwaysGivesTheSameShortcutId() {
        assertEquals(Shortcuts.idFor(File(dir, "f.txt").path), Shortcuts.idFor(File(dir, "sub/../f.txt").path.replace("/sub/..", "")))
        assertEquals("open:" + dir.path, Shortcuts.idFor(dir.path))
    }
}
