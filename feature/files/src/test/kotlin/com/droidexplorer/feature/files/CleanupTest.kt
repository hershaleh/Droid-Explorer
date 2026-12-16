package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
class CleanupTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-clean").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }
    private fun file(rel: String, text: String = "x") = File(dir, rel).also { it.parentFile.mkdirs(); it.writeText(text) }

    @Test fun findsEmptyFoldersOnceAtTheTopEmptyFilesAndLeftovers() {
        File(dir, "empty/inner/deeper").mkdirs()
        file("keep/real.txt"); File(dir, "keep/hollow").mkdirs()
        file("keep/zero.txt", ""); file("keep/draft.tmp", "abc"); file("Thumbs.db", "t")
        file(".thumbnails/a.jpg", "12345")
        val r = Cleanup.scan(dir)!!
        fun of(k: CleanKind) = r.items.filter { it.kind == k }.map { it.path.removePrefix(dir.path + "/") }.sorted()
        assertEquals(listOf("empty", "keep/hollow"), of(CleanKind.EMPTY_FOLDER))
        assertEquals(listOf("keep/zero.txt"), of(CleanKind.EMPTY_FILE))
        assertEquals(listOf(".thumbnails", "Thumbs.db", "keep/draft.tmp"), of(CleanKind.TEMP))
        assertEquals(5L, r.items.first { it.path.endsWith(".thumbnails") }.bytes)
    }

    @Test fun theRootItselfAndRealFilesAreNeverReported() {
        file("a.txt")
        val r = Cleanup.scan(dir)!!
        assertTrue(r.items.isEmpty())
        assertFalse(Cleanup.isTempFile("report.pdf")); assertTrue(Cleanup.isTempFile("x.TMP")); assertTrue(Cleanup.isTempFile("notes.txt~"))
    }

    @Test fun cancelReturnsNull() { File(dir, "e").mkdirs(); assertNull(Cleanup.scan(dir) { false }) }

    @Test fun theDialogDeletesTheTickedItems() {
        File(dir, "gone").mkdirs(); file("keep.txt"); file("x.tmp", "t")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("keep.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Tools").performClick()
        rule.onNodeWithText("Clean up…").performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithTag("cl-summary").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, rule.onAllNodesWithTag("cl-item").fetchSemanticsNodes().size)
        rule.onNodeWithText("Delete 2", substring = true).performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Yes").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Yes").performClick()
        rule.waitUntil(8000) { !File(dir, "gone").exists() && !File(dir, "x.tmp").exists() }
        assertTrue(File(dir, "keep.txt").exists())
    }

    @Test fun ignoreHidesItemsAndClearingTheListBringsThemBack() {
        File(dir, "keepme").mkdirs(); File(dir, "other").mkdirs()
        val ignoredNow = mutableListOf<String>(); var cleared = false
        rule.setContent {
            DroidExplorerTheme {
                CleanupDialog(
                    root = dir.path, toBin = true, onDelete = { null }, onClose = {},
                    ignored = setOf(File(dir, "keepme").path), onIgnore = { ignoredNow += it }, onClearIgnored = { cleared = true },
                )
            }
        }
        rule.waitUntil(8000) { rule.onAllNodesWithTag("cl-summary").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, rule.onAllNodesWithTag("cl-item").fetchSemanticsNodes().size)
        rule.onNodeWithText("Clear ignore list", substring = true).performClick()
        assertTrue(cleared)
        rule.waitUntil(8000) { rule.onAllNodesWithTag("cl-item").fetchSemanticsNodes().size == 2 }
        assertTrue(rule.onAllNodesWithTag("cl-clear-ignored").fetchSemanticsNodes().isEmpty())
    }
}
