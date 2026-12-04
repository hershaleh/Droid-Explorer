package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class PreviewPaneTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("de-prev").toFile().apply { File(this, "note.txt").writeText("hello preview") } }
    @After fun tearDown() { root.deleteRecursively() }

    private fun tagged(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun viewMenuOpensThePaneAndItShowsTheSelectedTextFile() {
        rule.setContent {
            DroidExplorerTheme {
                SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path)))
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("note.txt").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, tagged("preview-pane"))
        rule.onAllNodesWithText("View").onFirst().performClick()
        rule.onNodeWithText("Preview pane").performClick()
        rule.waitUntil(5000) { tagged("preview-pane") == 1 }
        rule.onAllNodesWithText("Select a file to preview it here").onFirst()
        // A plain tap opens the file, so select the row with its check box instead.
        rule.onAllNodesWithText("View").onFirst().performClick()
        rule.onNodeWithText("Item check boxes").performClick()
        rule.waitUntil(5000) { tagged("row-check") == 1 }
        rule.onNodeWithTag("row-check").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("1 item selected").fetchSemanticsNodes().isNotEmpty() }
        try {
            rule.waitUntil(5000) { tagged("preview-text") == 1 }
        } catch (e: Throwable) {
            throw AssertionError("preview tree: " + rule.onRoot().printToString(40), e)
        }
    }
}
