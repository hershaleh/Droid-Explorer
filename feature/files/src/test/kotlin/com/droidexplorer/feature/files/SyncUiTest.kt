package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class SyncUiTest {
    private val compose = createComposeRule()
    val rule get() = compose
    @get:Rule val chain: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(RetryRule(3)).around(compose)
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-syncui").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun twoSelectedFoldersAreBackedUpAfterReviewingThePlan() {
        File(dir, "A").mkdirs(); File(dir, "B").mkdirs()
        File(dir, "A/doc.txt").writeText("hello")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("B").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("View").onFirst().performClick()
        rule.onNodeWithText("Item check boxes").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("row-check").fetchSemanticsNodes().size == 2 }
        rule.onAllNodesWithTag("row-check")[0].performClick()
        rule.onAllNodesWithTag("row-check")[1].performClick()
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Sync / backup…").performClick()
        try {
            rule.waitUntil(10000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.onAllNodesWithTag("sy-row").fetchSemanticsNodes().size == 1 }
        } catch (e: Throwable) {
            val n = { t: String -> rule.onAllNodesWithTag(t).fetchSemanticsNodes().size }
            val plan = rule.onAllNodesWithTag("sy-plan").fetchSemanticsNodes().firstOrNull()?.config?.toString()
            throw AssertionError("DIAG rows=${n("sy-row")} nothing=${n("sy-nothing")} plan=$plan", e)
        }
        rule.onNodeWithText("Run").performClick()
        rule.waitUntil(10000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.onAllNodesWithTag("sy-report").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("hello", File(dir, "B/doc.txt").readText())
    }
}
