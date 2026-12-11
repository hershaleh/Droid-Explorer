package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class DuplicatesTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-dup").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun file(rel: String, text: String, modified: Long = 1_000_000L): File =
        File(dir, rel).apply { parentFile.mkdirs(); writeText(text); setLastModified(modified) }

    private fun scan(vararg roots: File = arrayOf(dir), includeHidden: Boolean = false, minSize: Long = 1) =
        DuplicateFinder.scan(roots.toList(), minSize, includeHidden)!!

    @Test fun identicalFilesAreGroupedAndDifferentOnesAreNot() {
        file("a.txt", "same content"); file("sub/b.txt", "same content"); file("c.txt", "other content!")
        file("d.txt", "same size!!!") // same size as "same content" (12 chars), different text
        val groups = scan()
        assertEquals(1, groups.size)
        assertEquals(setOf("a.txt", "b.txt"), groups.single().files.map { File(it.path).name }.toSet())
        assertEquals(12L, groups.single().wasted)
    }

    @Test fun filesThatOnlyDifferAfterTheFirstBlockAreNotGrouped() {
        val head = "x".repeat(70_000)
        file("a.bin", head + "AAA"); file("b.bin", head + "BBB"); file("c.bin", head + "AAA")
        val groups = scan()
        assertEquals(1, groups.size)
        assertEquals(setOf("a.bin", "c.bin"), groups.single().files.map { File(it.path).name }.toSet())
    }

    @Test fun emptyFilesHiddenFilesShortcutsAndTheBinAreSkipped() {
        file("e1", ""); file("e2", "")
        file(".h1", "hidden same"); file(".h2", "hidden same")
        file(".droid-trash/x/data/t", "trash same"); file("t", "trash same")
        file("real.txt", "link target"); file("real2.txt", "link target")
        Files.createSymbolicLink(File(dir, "link.txt").toPath(), File(dir, "real.txt").toPath())
        val groups = scan()
        assertEquals(1, groups.size)
        assertEquals(setOf("real.txt", "real2.txt"), groups.single().files.map { File(it.path).name }.toSet())
        assertEquals(2, scan(includeHidden = true).size) // the hidden pair joins when asked; empty files stay below the minimum
    }

    @Test fun overlappingFoldersCountEachFileOnce() {
        file("a/x.txt", "dup"); file("a/y.txt", "dup")
        val groups = scan(File(dir, "a"), dir)
        assertEquals(1, groups.size)
        assertEquals(2, groups.single().files.size)
    }

    @Test fun cancellingGivesNull() {
        file("a", "dup"); file("b", "dup")
        assertNull(DuplicateFinder.scan(listOf(dir), isActive = { false }))
    }

    @Test fun keepNewestAndOldestPickAllButOne() {
        file("old.txt", "dup", 1_000_000L); file("mid.txt", "dup", 2_000_000L); file("new.txt", "dup", 3_000_000L)
        val g = scan()
        assertEquals(setOf("old.txt", "mid.txt"), DuplicateFinder.allButOne(g, keepNewest = true).map { File(it).name }.toSet())
        assertEquals(setOf("mid.txt", "new.txt"), DuplicateFinder.allButOne(g, keepNewest = false).map { File(it).name }.toSet())
    }

    @Test fun theDialogFindsTicksAndDeletesButKeepsOneCopy() {
        file("a.txt", "twin", 1_000_000L); file("b.txt", "twin", 2_000_000L); file("c.txt", "alone")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Tools").performClick()
        rule.onNodeWithText("Find duplicate files…").performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithTag("dup-summary").fetchSemanticsNodes().isNotEmpty() }
        // tick both copies by hand: the second tick is refused, one copy always stays
        rule.onNodeWithText("Clear selection").performClick()
        val boxes = rule.onAllNodesWithTag("dup-file")
        assertEquals(2, boxes.fetchSemanticsNodes().size)
        boxes[0].performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Delete 1", substring = true).fetchSemanticsNodes().isNotEmpty() }
        boxes[1].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete 1", substring = true).assertExists()
        rule.onNodeWithText("Delete 1", substring = true).performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Delete duplicate files").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Yes").performClick()
        rule.waitUntil(5000) { !File(dir, "a.txt").exists() }
        assertTrue(File(dir, "b.txt").exists())
        assertTrue(File(dir, "c.txt").exists())
        assertFalse(File(dir, "a.txt").exists())
    }
}
