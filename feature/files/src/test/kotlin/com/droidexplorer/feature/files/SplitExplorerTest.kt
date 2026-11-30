package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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
class SplitExplorerTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("de-split").toFile().apply { File(this, "a.txt").writeText("x") } }
    @After fun tearDown() { root.deleteRecursively() }

    private fun content() = rule.setContent {
        DroidExplorerTheme {
            SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path)))
        }
    }

    private fun panes(id: String) = rule.onAllNodes(hasTestTag("pane-$id")).fetchSemanticsNodes().size

    @Test fun startsWithOnePaneAndViewMenuSplitsIt() {
        content()
        assertEquals(1, panes("a")); assertEquals(0, panes("b"))
        rule.onAllNodesWithText("View").onFirst().performClick()
        rule.onNodeWithText("Split view").performClick()
        rule.waitUntil(5000) { panes("b") == 1 }
        assertEquals(1, panes("a"))
    }

    @Test fun aRememberedSplitComesBackWithTwoPanes() {
        PrefsSettings(ApplicationProvider.getApplicationContext()).putBool("split", true)
        content()
        assertEquals(1, panes("a")); assertEquals(1, panes("b"))
    }
}
