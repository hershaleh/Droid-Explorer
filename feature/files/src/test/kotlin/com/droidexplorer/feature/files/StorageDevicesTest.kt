package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class StorageDevicesTest {
    @get:Rule val rule = createComposeRule()
    private val mounts = """
        /dev/block/dm-5 / ext4 ro 0 0
        /data/media /storage/emulated fuse rw 0 0
        /dev/fuse /storage/1A2B-3C4D exfat rw 0 0
        /dev/fuse /storage/1A2B-3C4D/My\040Disk vfat rw 0 0
    """.trimIndent()

    @Test fun theLongestMatchingMountDecidesTheFileSystem() {
        assertEquals("fuse", MountInfo.fileSystem("/storage/emulated/0/DCIM", mounts))
        assertEquals("exfat", MountInfo.fileSystem("/storage/1A2B-3C4D/Music", mounts))
        assertEquals("vfat", MountInfo.fileSystem("/storage/1A2B-3C4D/My Disk/x", mounts))
        assertEquals("ext4", MountInfo.fileSystem("/other", mounts))
        assertNull(MountInfo.fileSystem("/x", ""))
        assertEquals("FAT32", MountInfo.friendly("vfat"))
    }

    @Test fun everyVolumeIsListedAndOpenNavigates() {
        var opened: String? = null
        rule.setContent {
            DroidExplorerTheme { StorageDevicesDialog(listOf(VolumeInfo("Internal", "/tmp"), VolumeInfo("SD card", "/tmp/sd", removable = true)), { opened = it }, {}) }
        }
        assertEquals(2, rule.onAllNodesWithTag("sd-row").fetchSemanticsNodes().size)
        rule.onNodeWithText("Eject safely").assertExists()
        rule.onAllNodesWithTag("sd-open")[1].performClick()
        assertEquals("/tmp/sd", opened)
    }
}
