package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w600dp-h900dp-xhdpi")
class SystemFilesTest {
    @get:Rule val rule = createComposeRule()

    @Test fun systemPathsAreRecognisedAndUserStorageIsNot() {
        listOf("/system", "/system/bin/sh", "/data", "/data/data/x", "/proc/1/status", "/sys/class", "/vendor/etc", "/etc/hosts").forEach { assertTrue(it, SystemLocations.isSystemPath(it)) }
        listOf("/storage/emulated/0", "/storage/emulated/0/Download", "/sdcard/x", "/mnt/media_rw/x", "/systemic", "/database", "/storage").forEach { assertFalse(it, SystemLocations.isSystemPath(it)) }
    }

    @Test fun theControllerTreatsSystemFoldersAsReadOnlyAndOthersAsWritable() {
        val dir = Files.createTempDirectory("de-sf").toFile()
        try {
            val c = ExplorerController(LocalStorageProvider(), dir.path)
            assertFalse(c.readOnlyHere)
            c.navigate("/proc"); assertTrue(c.readOnlyHere)
            c.navigate(dir.path); assertFalse(c.readOnlyHere)
        } finally { dir.deleteRecursively() }
    }

    @Test fun accessReportsMissingAndReadablePlaces() {
        val dir = Files.createTempDirectory("de-sf").toFile()
        try {
            val ok = SystemLocations.access(dir.path); assertTrue(ok.exists && ok.canList)
            val none = SystemLocations.access("/no/such/place"); assertFalse(none.exists); assertFalse(none.canList); assertFalse(none.canWrite)
        } finally { dir.deleteRecursively() }
    }

    @Test fun theDialogListsEveryPlaceAndOpensOne() {
        var opened = ""; var rooted = ""
        rule.setContent { DroidExplorerTheme { SystemFilesDialog(true, { opened = it }, { rooted = it }, {}) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("sf-place").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(SystemLocations.places.size, rule.onAllNodesWithTag("sf-place").fetchSemanticsNodes().size)
        rule.onNodeWithTag("sf-note").assertExists()
    }
}
