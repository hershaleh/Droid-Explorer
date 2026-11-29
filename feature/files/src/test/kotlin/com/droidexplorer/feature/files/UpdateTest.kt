package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val sha = "a".repeat(64)

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class UpdateTest {
    @get:Rule val rule = createComposeRule()

    @Test fun manifestIsParsed() {
        val json = """{"versionCode": 42, "versionName": "0.1.42", "apkUrl": "https://x.test/a.apk", "sha256": "$sha", "notes": "Fix \"tabs\""}"""
        val info = UpdateManifest.parse(json)!!
        assertEquals(42L, info.versionCode)
        assertEquals("0.1.42", info.versionName)
        assertEquals("https://x.test/a.apk", info.apkUrl)
        assertEquals("Fix \"tabs\"", info.notes)
        assertTrue(UpdateManifest.isNewer(info, 41))
        assertFalse(UpdateManifest.isNewer(info, 42))
    }

    @Test fun incompleteOrInsecureManifestsAreRejected() {
        assertNull(UpdateManifest.parse("not json"))
        assertNull(UpdateManifest.parse("""{"versionCode": 1, "versionName": "1", "apkUrl": "http://x.test/a.apk", "sha256": "$sha"}"""))
        assertNull(UpdateManifest.parse("""{"versionCode": 1, "versionName": "1", "apkUrl": "https://x.test/a.apk", "sha256": "short"}"""))
        assertNotNull(UpdateManifest.parse("""{"versionCode": 1, "versionName": "1", "apkUrl": "https://x.test/a.apk", "sha256": "$sha"}"""))
    }

    private class Fake(var result: UpdateCheck) : AppUpdater {
        var installed: UpdateInfo? = null
        override val currentVersionName = "0.1.1"
        override suspend fun check() = result
        override suspend fun downloadAndInstall(info: UpdateInfo, onProgress: (Float) -> Unit): InstallResult {
            installed = info
            return InstallResult.Started
        }
    }

    @Test fun dialogChecksThenInstalls() {
        val info = UpdateInfo(2, "0.1.2", "https://x.test/a.apk", sha, "Notes")
        val fake = Fake(UpdateCheck.Available(info))
        rule.setContent { DroidExplorerTheme { UpdateDialog(fake, null) {} } }
        rule.onNodeWithText("Version 0.1.1").assertExists()
        rule.onNodeWithText("Check for updates").performClick()
        rule.waitUntil(3000) { fake.result is UpdateCheck.Available && rule.onAllNodesWithTextSafe("Download and install") }
        rule.onNodeWithText("A new version is available: 0.1.2").assertExists()
        rule.onNodeWithText("Download and install").performClick()
        rule.waitUntil(3000) { fake.installed == info }
        rule.onNodeWithText("The installer was opened. Confirm it on the screen that appears.").assertExists()
    }

    @Test fun upToDateIsReported() {
        val fake = Fake(UpdateCheck.UpToDate)
        rule.setContent { DroidExplorerTheme { UpdateDialog(fake, null) {} } }
        rule.onNodeWithText("Check for updates").performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTextSafe("The app is up to date.") }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextSafe(t: String) =
        onAllNodes(androidx.compose.ui.test.hasText(t)).fetchSemanticsNodes().isNotEmpty()
}
