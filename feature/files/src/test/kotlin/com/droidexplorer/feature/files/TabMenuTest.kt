package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
class TabMenuTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("de-tabs").toFile().apply { File(this, "a.txt").writeText("x") } }
    @After fun tearDown() { root.deleteRecursively() }

    private fun tabs() = rule.onAllNodes(hasTestTag("tab-0").or(hasTestTag("tab-1")).or(hasTestTag("tab-2"))).fetchSemanticsNodes().size

    @Test fun duplicateThenCloseOthersLeavesOneTab() {
        rule.setContent {
            DroidExplorerTheme {
                SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path)))
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, tabs())
        rule.onNodeWithTag("tab-0").performTouchInput { longClick(center) }
        rule.onNodeWithText("Duplicate tab").performClick()
        rule.waitUntil(5000) { tabs() == 2 }
        rule.onNodeWithTag("tab-1").performTouchInput { longClick(center) }
        rule.onNodeWithText("Close other tabs").performClick()
        rule.waitUntil(5000) { tabs() == 1 }
    }
}
