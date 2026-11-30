package com.droidexplorer.feature.files

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalRecycleBin
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config

/** With a recycle bin, Delete moves the item there at once and Restore brings it back. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class LiveBinInteractionTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() {
        root = Files.createTempDirectory("de-bin-ui").toFile()
        File(root, "note.txt").writeText("hello")
        rule.setContent {
            DroidExplorerTheme {
                LiveExplorerScreen(
                    provider = ArchiveAwareProvider(LocalStorageProvider()),
                    rootPath = root.path,
                    volumes = listOf(VolumeInfo("Internal", root.path)),
                    onOpenFile = {},
                    bin = LocalRecycleBin(listOf(root.path)),
                )
            }
        }
    }

    @After fun tearDown() { root.deleteRecursively() }

    @Test fun deleteMovesToTheBinWithoutAskingAndRestoreBringsItBack() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.waitUntil(5000) { !File(root, "note.txt").exists() }
        rule.onNodeWithText("Recycle Bin").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithText("Restore").performClick()
        rule.waitUntil(5000) { File(root, "note.txt").exists() }
        assertTrue(File(root, "note.txt").readText() == "hello")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(t: String) =
        onAllNodes(androidx.compose.ui.test.hasText(t)).fetchSemanticsNodes().size
}
