package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.network.DriveCredentials
import com.droidexplorer.storage.network.GoogleTokens
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class GoogleDriveDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun signingInReturnsTheRefreshTokenAndOpensTheBrowserAddress() {
        var opened: String? = null
        var result: List<String>? = null
        rule.setContent {
            DroidExplorerTheme {
                GoogleDriveDialog(
                    openUrl = { opened = it },
                    onConnected = { l, id, s, r -> result = listOf(l, id, s, r) },
                    onClose = {},
                    signIn = { id, secret, open -> open("https://example/auth?c=$id"); GoogleTokens("A", "REFRESH", 3600) },
                )
            }
        }
        rule.onNodeWithTag("gd-client-id").performTextInput("my-id")
        rule.onNodeWithTag("gd-client-secret").performTextInput("my-secret")
        rule.onNodeWithText("Connect").performClick()
        rule.waitUntil(10_000) { result != null }
        assertEquals(listOf("Google Drive", "my-id", "my-secret", "REFRESH"), result)
        assertEquals("https://example/auth?c=my-id", opened)
    }

    @Test fun aFailedSignInShowsTheReason() {
        rule.setContent {
            DroidExplorerTheme {
                GoogleDriveDialog({}, { _, _, _, _ -> }, {}, signIn = { _, _, _ -> throw java.io.IOException("Google sign-in failed: invalid_client") })
            }
        }
        rule.onNodeWithTag("gd-client-id").performTextInput("x")
        rule.onNodeWithText("Connect").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagCount("gd-error") > 0 }
    }

    @Test fun credentialsSurviveTheRoundTrip() {
        val p = DriveCredentials.encode("sec", "ref/1")
        assertEquals("sec", DriveCredentials.clientSecret(p)); assertEquals("ref/1", DriveCredentials.refreshToken(p))
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
    onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
