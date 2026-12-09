package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
class DeviceInfoTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-devinfo").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun collectsTheMainSectionsAndNeverReturnsEmptyOnes() {
        val s = DeviceInfo.collect(ApplicationProvider.getApplicationContext())
        val ids = s.map { it.id }
        assertTrue("device" in ids && "processor" in ids && "display" in ids)
        assertTrue(s.all { it.rows.isNotEmpty() })
        assertTrue(s.first { it.id == "device" }.rows.any { it.key == "android" && it.value.contains("API 34") })
        assertTrue(s.first { it.id == "processor" }.rows.first { it.key == "cores" }.value.toInt() >= 1)
    }

    @Test fun theReportHasOnlyTheChosenSectionsInReadableWords() {
        val s = listOf(InfoSection("device", listOf(InfoRow("model", "Pixel"))), InfoSection("battery", listOf(InfoRow("level", "80%"))))
        val text = DeviceInfo.report(s.take(1), { k -> "L:$k" })
        assertEquals("== L:section_device ==\nL:model: Pixel\n", text)
        assertFalse(text.contains("battery"))
    }

    @Test fun theDialogShowsFactsAndSavesAReportIntoTheFolder() {
        File(dir, "a.txt").writeText("x")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Device information…").performClick()
        rule.waitUntil(15000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.onAllNodesWithTag("di-row").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Save report to this folder").performClick()
        rule.waitUntil(5000) { File(dir, "Device info.txt").exists() }
        assertTrue(File(dir, "Device info.txt").readText().contains("API 34"))
    }
}
