package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class ItemCheckboxesTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("de-chk").toFile().apply { File(this, "a.txt").writeText("x") } }
    @After fun tearDown() { root.deleteRecursively() }

    private fun checks() = rule.onAllNodes(hasTestTag("row-check")).fetchSemanticsNodes().size

    @Test fun viewMenuShowsBoxesAndTappingOneSelectsTheRow() {
        rule.setContent {
            DroidExplorerTheme {
                SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path)))
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, checks())
        rule.onAllNodesWithText("View").onFirst().performClick()
        rule.onNodeWithText("Item check boxes").performClick()
        rule.waitUntil(5000) { checks() == 1 }
        rule.onNodeWithTag("row-check").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("1 item selected").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun boxesAlsoShowInTilesAndLargeIconsViews() {
        rule.setContent {
            DroidExplorerTheme {
                SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path)))
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("View").onFirst().performClick()
        rule.onNodeWithText("Item check boxes").performClick()
        for (mode in listOf("Tiles", "Large icons")) {
            rule.onAllNodesWithText("View").onFirst().performClick()
            rule.onNodeWithText(mode).performClick()
            rule.waitUntil(5000) { checks() == 1 }
        }
        rule.onNodeWithTag("row-check").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("1 item selected").fetchSemanticsNodes().isNotEmpty() }
    }
}
