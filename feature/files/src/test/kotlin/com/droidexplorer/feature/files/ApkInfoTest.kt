package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ApkInfoTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-apk").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun zip(name: String, vararg entries: String) = File(dir, name).also { f ->
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { z.putNextEntry(ZipEntry(it)); z.write(1); z.closeEntry() } }
    }

    @Test fun installStateComparesVersionCodes() {
        assertEquals(InstallState.NOT_INSTALLED, ApkInfo.stateOf(null, 5)); assertEquals(InstallState.UPDATE, ApkInfo.stateOf(4, 5))
        assertEquals(InstallState.SAME, ApkInfo.stateOf(5, 5)); assertEquals(InstallState.DOWNGRADE, ApkInfo.stateOf(6, 5))
    }

    @Test fun cpuTypesComeFromTheLibFolders() {
        val apk = zip("a.apk", "AndroidManifest.xml", "lib/arm64-v8a/libx.so", "lib/armeabi-v7a/liby.so", "lib/arm64-v8a/libz.so", "classes.dex")
        assertEquals(listOf("arm64-v8a", "armeabi-v7a"), ApkInfo.abisOf(apk))
        assertTrue(ApkInfo.abisOf(zip("b.apk", "classes.dex")).isEmpty())
    }

    @Test fun bundlesListTheirApksAndFormatsAreRecognised() {
        val x = zip("app.xapk", "manifest.json", "base.apk", "config.arm64.apk", "icon.png")
        assertEquals(listOf("base.apk", "config.arm64.apk"), ApkInfo.bundleApks(x))
        assertTrue(ApkInfo.supports(x)); assertTrue(ApkInfo.supports(File(dir, "a.apk").also { it.writeText("x") }))
        assertFalse(ApkInfo.supports(File(dir, "n.txt").also { it.writeText("x") }))
    }

    @Test fun anUnreadableFileGivesNothing() {
        assertNull(ApkInfo.read(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager, File(dir, "junk.apk").also { it.writeText("not an apk") }))
    }

    @Test fun theDialogOpensForAnApkFromMore() {
        File(dir, "junk.apk").writeText("not an apk")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("junk.apk").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("junk.apk").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Tools").performClick()
        rule.onNodeWithText("Package info / install…").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("Package info").fetchSemanticsNodes().isNotEmpty() }
    }
}
