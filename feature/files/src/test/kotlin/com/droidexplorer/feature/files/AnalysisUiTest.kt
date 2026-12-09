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
class AnalysisUiTest {
    private val compose = createComposeRule()
    val rule get() = compose
    @get:Rule val chain: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(RetryRule(3)).around(compose)
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-an").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun theDialogShowsTotalsTypesAndBiggestFiles() {
        File(dir, "pics").mkdirs()
        File(dir, "pics/a.jpg").writeBytes(ByteArray(5000))
        File(dir, "b.txt").writeBytes(ByteArray(1000))
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("b.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Analyze storage…").performClick()
        try {
            rule.waitUntil(20000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.onAllNodesWithTag("an-summary").fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            val n = { t: String -> rule.onAllNodesWithTag(t).fetchSemanticsNodes().size }
            val title = rule.onAllNodesWithText("Storage analysis").fetchSemanticsNodes().size
            val partial = rule.onAllNodesWithText("Scanning", substring = true).fetchSemanticsNodes().size
            throw AssertionError("DIAG progress=${n("an-progress")} partial=${n("an-partial")} title=$title scanningText=$partial treemap=${n("an-treemap")}", e)
        }
        assertTrue(rule.onAllNodesWithTag("an-kind").fetchSemanticsNodes().size >= 2)
        assertTrue(rule.onAllNodesWithTag("an-file").fetchSemanticsNodes().size == 2)
        assertTrue(rule.onAllNodesWithTag("an-cell").fetchSemanticsNodes().isNotEmpty())
    }
}
