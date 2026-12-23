package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class WifiShareDialogTest {
    @get:Rule val rule = createComposeRule()
    @After fun tearDown() { WifiShareDialogHooks.allowLoopback = false }

    @Test fun noFolderShowsAMessage() {
        rule.setContent { DroidExplorerTheme { WifiShareDialog(null) {} } }
        rule.onNodeWithTag("wifi-no-folder").assertExists()
    }

    @Test fun startingShowsTheAddressAndStoppingHidesIt() {
        WifiShareDialogHooks.allowLoopback = true
        val dir = Files.createTempDirectory("de-wifid").toFile()
        try {
            rule.setContent { DroidExplorerTheme { WifiShareDialog(dir.path) {} } }
            rule.onNodeWithTag("wifi-start").performClick()
            rule.onNodeWithTag("wifi-url").assertExists()
            rule.onNodeWithTag("wifi-qr").assertExists()
            rule.onNodeWithTag("wifi-stop").performClick()
            rule.onNodeWithTag("wifi-start").assertExists()
        } finally { dir.deleteRecursively() }
    }

    @Test fun theAddressCanBeCopied() {
        WifiShareDialogHooks.allowLoopback = true
        val dir = Files.createTempDirectory("de-wific").toFile()
        try {
            rule.setContent { DroidExplorerTheme { WifiShareDialog(dir.path) {} } }
            rule.onNodeWithTag("wifi-start").performClick()
            rule.onNodeWithTag("wifi-copy").performClick()
            val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            org.junit.Assert.assertTrue(cm.primaryClip!!.getItemAt(0).text.toString().startsWith("http://"))
            rule.onNodeWithTag("wifi-stop").performClick()
        } finally { dir.deleteRecursively() }
    }
}
