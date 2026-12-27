package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class CompareUiTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-cmpui").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun twoSelectedFilesAreComparedFromTheMoreMenu() {
        File(dir, "a.txt").writeText("hello world")
        File(dir, "b.txt").writeText("hello there")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("b.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(10000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("a.txt").performTouchInput { longClick() }
        rule.waitUntil(10000) { rule.onAllNodesWithText("1 item selected", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("b.txt").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("2 items selected", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(10000) { rule.onAllNodesWithContentDescription("See more").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("Tools").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Tools").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("Compare…").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Compare…").performClick()
        rule.waitUntil(30000) { rule.onAllNodesWithTag("cmp-file-result").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("The files are different").assertExists()
    }
}
