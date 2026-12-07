package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.network.NetworkConnection
import com.droidexplorer.storage.network.NetworkProtocol
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Not real encryption: it only proves the password goes through the cipher and is not stored as written. */
private object ReverseCipher : SecretCipher {
    override fun encrypt(plain: String) = "x" + plain.reversed()
    override fun decrypt(token: String) = token.removePrefix("x").reversed()
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class NetworkLocationsTest {
    @get:Rule val rule = createComposeRule()

    private val sample = NetworkConnection("n1", "Home NAS", NetworkProtocol.FTPS, "192.168.1.5", 2121, "dan", "secret", "/media")

    @Test fun storeKeepsConnectionsAndHidesThePassword() {
        val settings = InMemorySettings()
        val store = ConnectionStore(settings, ReverseCipher)
        store.save(sample)
        assertEquals(false, settings.list("netConns").joinToString().contains("secret"))
        val again = ConnectionStore(settings, ReverseCipher)
        assertEquals(listOf(sample), again.all())
        again.save(sample.copy(label = "NAS 2"))
        assertEquals(1, again.all().size)
        assertEquals("NAS 2", again.get("n1")?.label)
        again.remove("n1")
        assertNull(again.get("n1"))
        assertEquals(emptyList<NetworkConnection>(), ConnectionStore(settings, ReverseCipher).all())
    }

    @Test fun theRootPlaceSurvivesSavingAndLoading() {
        val settings = InMemorySettings()
        ConnectionStore(settings, ReverseCipher).save(NetworkConnection.root("Root"))
        val back = ConnectionStore(settings, ReverseCipher).get(NetworkConnection.ROOT_ID)!!
        assertEquals(NetworkProtocol.ROOT, back.protocol)
        assertEquals("net://root/", back.rootPath)
    }

    @Test fun brokenLinesAreIgnoredAndIdsAreUnique() {
        val settings = InMemorySettings().apply { putList("netConns", listOf("garbage", "a\tb\tNOPE\th\t21\tu\t\t/")) }
        val store = ConnectionStore(settings, ReverseCipher)
        assertEquals(emptyList<NetworkConnection>(), store.all())
        assertEquals(false, store.newId() == store.newId())
    }

    @Test fun dialogBuildsAConnectionFromTheFields() {
        var saved: NetworkConnection? = null
        rule.setContent {
            DroidExplorerTheme { NetworkDialog(initial = null, newId = { "n9" }, onSave = { saved = it }, onClose = {}) }
        }
        rule.onNodeWithTag("net-host").performTextInput("ftp.example.com")
        rule.onNodeWithTag("net-user").performTextInput("dan")
        rule.onNodeWithTag("net-password").performTextInput("pw")
        rule.onNodeWithText("Save").performClick()
        val s = saved!!
        assertEquals("n9", s.id)
        assertEquals("ftp.example.com", s.label)
        assertEquals(21, s.port)
        assertEquals(NetworkProtocol.FTP, s.protocol)
        assertEquals("pw", s.password)
        assertEquals("/", s.startPath)
    }

    @Test fun saveStaysDisabledWithoutAHost() {
        var saved = false
        rule.setContent {
            DroidExplorerTheme { NetworkDialog(initial = null, newId = { "n9" }, onSave = { saved = true }, onClose = {}) }
        }
        rule.onNodeWithText("Save").performClick()
        assertEquals(false, saved)
    }

    @Test fun smbShareIsSavedAndNeedsAName() {
        val settings = InMemorySettings()
        val smb = NetworkConnection("n2", "NAS", NetworkProtocol.SMB, "nas", 445, "DOM\\dan", "pw", "/", share = "Photos")
        ConnectionStore(settings, ReverseCipher).save(smb)
        assertEquals(listOf(smb), ConnectionStore(settings, ReverseCipher).all())
        var saved: NetworkConnection? = null
        rule.setContent {
            DroidExplorerTheme { NetworkDialog(initial = null, newId = { "n3" }, onSave = { saved = it }, onClose = {}) }
        }
        rule.onNodeWithTag("net-host").performTextInput("nas")
        rule.onNodeWithTag("net-smb").performClick()
        rule.onNodeWithText("Save").performClick()
        assertNull(saved)
        rule.onNodeWithTag("net-share").performTextInput("Photos")
        rule.onNodeWithText("Save").performClick()
        assertEquals(NetworkProtocol.SMB, saved!!.protocol)
        assertEquals(445, saved!!.port)
        assertEquals("Photos", saved!!.share)
        assertEquals("guest", saved!!.user)
    }
}
