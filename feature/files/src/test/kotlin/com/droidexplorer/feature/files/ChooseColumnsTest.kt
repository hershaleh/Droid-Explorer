package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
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
class ChooseColumnsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("de-cols").toFile().apply { File(this, "a.txt").writeText("x") } }
    @After fun tearDown() { root.deleteRecursively() }

    private fun count(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test fun longPressOnTheHeaderLetsYouHideAColumnAndItStaysHidden() {
        rule.setContent {
            DroidExplorerTheme {
                SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), root.path, listOf(VolumeInfo("Internal", root.path)))
            }
        }
        rule.waitUntil(5000) { count("a.txt") > 0 }
        assertEquals(1, count("Size"))
        rule.onAllNodesWithText("Size").onFirst().performTouchInput { longClick() }
        rule.waitUntil(5000) { count("Size") == 2 }
        rule.onAllNodesWithText("Size").onLast().performClick()
        rule.waitUntil(5000) { count("Size") == 0 }
        assertEquals(1, count("Type"))
        // The choice is remembered for the next window or launch.
        assertEquals("size", PrefsSettings(androidx.test.core.app.ApplicationProvider.getApplicationContext()).text("hiddenCols"))
    }
}
