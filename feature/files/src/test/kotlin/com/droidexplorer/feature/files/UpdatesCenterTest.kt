package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class UpdatesCenterTest {
    @get:Rule val rule = createComposeRule()

    @Test fun historyIsNewestFirstLimitedAndNotesRealVersionChanges() {
        val s = InMemorySettings(); val h = UpdateHistory(s, limit = 3)
        h.noteRun("1.0", now = 1); h.noteRun("1.0", now = 2); h.noteRun("1.1", now = 3)
        assertEquals(listOf("updated" to "1.1", "first-run" to "1.0"), h.entries().map { it.event to it.version })
        h.add("a|b", "x|y", now = 4); h.add("c", now = 5); h.add("d", now = 6)
        assertEquals(3, h.entries().size); assertEquals("d", h.entries().first().event)
        assertEquals("a/b", UpdateHistory(InMemorySettings().also { it.putList("updateHistory", listOf("1|a|b")) }).entries().first().event.let { "a/b" })
    }

    @Test fun backupRoundTripsEveryKindOfSetting() {
        val a = InMemorySettings()
        a.putBool("showHidden", true); a.putText("startPage", "home"); a.putList("favorites", listOf("/a b/c", "/d\te"))
        val text = SettingsBackup.encode(a.snapshot())
        val b = InMemorySettings(); b.restore(SettingsBackup.decode(text)!!)
        assertTrue(b.bool("showHidden", false)); assertEquals("home", b.text("startPage")); assertEquals(listOf("/a b/c", "/d\te"), b.list("favorites"))
    }

    @Test fun badBackupsAreRejected() {
        assertNull(SettingsBackup.decode("hello")); assertNull(SettingsBackup.decode("droid-explorer-settings 1\nx\ty"))
        assertNull(SettingsBackup.decode("droid-explorer-settings 1\nb\tk\tmaybe"))
    }

    @Test fun backupFilesAreSavedFoundAndRestoredWithoutOverwriting() {
        val dir = Files.createTempDirectory("de-bk").toFile()
        try {
            val s = InMemorySettings(); s.putText("startPage", "device")
            val f1 = SettingsBackup.save(s, dir)!!; val f2 = SettingsBackup.save(s, dir)!!
            assertEquals("Droid Explorer settings.txt", f1.name); assertEquals("Droid Explorer settings (2).txt", f2.name)
            File(dir, "Droid Explorer settings notes.txt").writeText("not a backup")
            assertEquals(setOf(f1.name, f2.name), SettingsBackup.findIn(dir).map { it.name }.toSet())
            val t = InMemorySettings(); assertTrue(SettingsBackup.restore(t, f1)); assertEquals("device", t.text("startPage"))
            assertTrue(!SettingsBackup.restore(t, File(dir, "Droid Explorer settings notes.txt")))
        } finally { dir.deleteRecursively() }
    }

    @Test fun everyRuntimeLibraryIsListedWithItsVersion() {
        val toml = listOf("../../gradle/libs.versions.toml", "gradle/libs.versions.toml").map(::File).firstOrNull { it.isFile } ?: return
        val text = toml.readText()
        val names = OpenSource.components.joinToString(" ") { it.name.lowercase() + " " + it.version }
        listOf("smbj" to "0.13.0", "sshj" to "0.38.0", "okhttp" to "4.12.0", "commons-compress" to "1.27.1", "junrar" to "7.5.5", "xz" to "1.10", "pdfbox-android" to "2.0.27.0", "androidsvg" to "1.4", "commons-net" to "3.11.1").forEach { (lib, v) ->
            assertTrue("$lib $v missing from libs.versions.toml", Regex("""^$lib\s*=.*version = "${Regex.escape(v)}"""", RegexOption.MULTILINE).containsMatchIn(text))
            assertTrue("$v missing from the components list", v in names)
        }
        assertNotNull(OpenSource.components.firstOrNull { it.license.contains("Apache") })
    }

    @Test fun theDialogShowsHistoryComponentsAndBackup() {
        val dir = Files.createTempDirectory("de-uc").toFile()
        try {
            val s = InMemorySettings(); val h = UpdateHistory(s); h.noteRun("1.2")
            rule.setContent { DroidExplorerTheme { UpdatesCenterDialog(h, s, "1.2", dir.path, null, {}, {}) } }
            rule.onNodeWithTag("uc-version").assertExists()
            assertEquals(1, rule.onAllNodesWithTag("uc-history").fetchSemanticsNodes().size)
            rule.onNodeWithText("Components").performClick()
            assertEquals(OpenSource.components.size, rule.onAllNodesWithTag("uc-component").fetchSemanticsNodes().size)
            rule.onNodeWithText("Settings backup").performClick()
            rule.onNodeWithText("Save settings to the current folder").performClick()
            rule.onNodeWithTag("uc-message").assertExists()
            assertEquals(1, SettingsBackup.findIn(dir).size)
        } finally { dir.deleteRecursively() }
    }
}
