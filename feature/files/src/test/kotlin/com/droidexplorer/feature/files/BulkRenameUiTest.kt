package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class BulkRenameUiTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() {
        root = Files.createTempDirectory("de-bulk").toFile()
        File(root, "IMG_1.jpg").writeText("1")
        File(root, "IMG_2.jpg").writeText("2")
        File(root, "other.txt").writeText("3")
    }
    @After fun tearDown() { root.deleteRecursively() }

    private fun openDialog() {
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("IMG_1.jpg").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Select all").performClick()
        // one long press opens the item menu; "Rename multiple items…" is there once two or more are selected
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Rename multiple items…").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(hasTestTag("bulk-find")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun previewShowsNewNamesAndOkRenamesThenUndoRestores() {
        openDialog()
        rule.onNodeWithTag("bulk-find").performTextInput("IMG")
        rule.onNodeWithTag("bulk-replace").performTextInput("Holiday")
        rule.waitUntil(5000) { rule.onAllNodesWithText("→ Holiday_1.jpg").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Preview: 2 items will change").assertExists()
        rule.onNodeWithText("Rename").performClick()
        rule.waitUntil(5000) { File(root, "Holiday_1.jpg").exists() && File(root, "Holiday_2.jpg").exists() }
        assertFalse(File(root, "IMG_1.jpg").exists())
        assertTrue(File(root, "other.txt").exists())
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Undo Rename").performClick()
        rule.waitUntil(5000) { File(root, "IMG_1.jpg").exists() && File(root, "IMG_2.jpg").exists() }
        assertEquals(setOf("IMG_1.jpg", "IMG_2.jpg", "other.txt"), root.list()!!.toSet())
    }

    @Test fun aClashBlocksTheButtonAndTouchesNothing() {
        openDialog()
        rule.onNodeWithTag("bulk-find").performTextInput("IMG_1")
        rule.onNodeWithTag("bulk-replace").performTextInput("IMG_2")
        rule.waitUntil(5000) { rule.onAllNodesWithText("(Name already exists)", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Rename").performClick() // disabled: does nothing
        rule.waitForIdle()
        assertEquals(setOf("IMG_1.jpg", "IMG_2.jpg", "other.txt"), root.list()!!.toSet())
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExists() { assertExists() }
