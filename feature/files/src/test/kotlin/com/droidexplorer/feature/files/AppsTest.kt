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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class AppsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-apps").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun app(label: String, apk: File, splits: List<File> = emptyList()) =
        AppEntry(label, "com.example.x", "1.2", apk.path, splits.map { it.path }, apk.length(), false, 0)

    @Test fun extractCopiesTheApkAndNeverOverwrites() {
        val apk = File(dir, "src.apk").also { it.writeText("apk-bytes") }
        val out = File(dir, "out").also { it.mkdirs() }
        val a = AppInventory.extract(app("My App", apk), out)!!
        assertEquals("My App 1.2.apk", a.name); assertEquals("apk-bytes", a.readText())
        assertEquals("My App 1.2 (2).apk", AppInventory.extract(app("My App", apk), out)!!.name)
        assertEquals("a_b 1.2.apk", AppInventory.extract(app("a/b", apk), out)!!.name)
        assertTrue(out.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun aBundleGoesIntoItsOwnFolder() {
        val base = File(dir, "base.apk").also { it.writeText("b") }
        val s1 = File(dir, "split_config.en.apk").also { it.writeText("s") }
        val out = File(dir, "out").also { it.mkdirs() }
        val f = AppInventory.extract(app("Big", base, listOf(s1)), out)!!
        assertTrue(f.isDirectory); assertEquals(listOf("base.apk", "split_config.en.apk"), f.list()!!.sorted())
    }

    @Test fun aMissingApkGivesNull() {
        assertNull(AppInventory.extract(app("Gone", File(dir, "none.apk")), dir))
    }

    @Test fun searchMatchesNameOrPackage() {
        val a = app("Camera Plus", File(dir, "x"))
        assertTrue(AppInventory.matches(a, "camera")); assertTrue(AppInventory.matches(a, "example")); assertFalse(AppInventory.matches(a, "zzz"))
        assertNotNull(AppInventory.list(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager, true))
    }

    @Test fun theDialogOpensFromMoreAndListsApps() {
        File(dir, "a.txt").writeText("x")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Tools").performClick()
        rule.onNodeWithText("Apps…").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("Installed apps").fetchSemanticsNodes().isNotEmpty() }
    }
}
