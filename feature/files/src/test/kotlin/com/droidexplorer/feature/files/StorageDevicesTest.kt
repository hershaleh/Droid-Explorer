package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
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

    @Test fun partitionsAreClassifiedAndVirtualMountsHidden() {
        val text = """
            /dev/block/dm-5 / ext4 ro,seclabel 0 0
            proc /proc proc rw 0 0
            tmpfs /dev tmpfs rw 0 0
            /dev/block/dm-6 /vendor ext4 ro 0 0
            /dev/block/dm-9 /data f2fs rw,lazytime 0 0
            /dev/block/dm-9 /data/user/0 f2fs rw 0 0
            /dev/fuse /storage/emulated fuse rw 0 0
            /dev/block/vold/public:179,1 /storage/1A2B-3C4D exfat rw 0 0
            /dev/block/x /oem ext4 rw 0 0
        """.trimIndent()
        val r = Partitions.parse(text)
        assertEquals(listOf("/", "/vendor", "/data", "/data/user/0", "/storage/1A2B-3C4D", "/storage/emulated", "/oem"), r.map { it.point })
        assertEquals(MountEntry.Kind.SYSTEM, r[0].kind); assertTrue(r[0].readOnly)
        assertEquals(MountEntry.Kind.DATA, r[2].kind); assertTrue(!r[2].readOnly)
        assertEquals(MountEntry.Kind.USER_STORAGE, r[4].kind)
        assertEquals(MountEntry.Kind.OTHER, r[6].kind)
    }

    @Test fun theAdvancedViewIsHiddenUntilAsked() {
        rule.setContent { DroidExplorerTheme { StorageDevicesDialog(listOf(VolumeInfo("Internal", "/tmp")), {}, {}) } }
        assertEquals(0, rule.onAllNodesWithTag("sd-part").fetchSemanticsNodes().size)
        rule.onNodeWithTag("sd-advanced").performClick()
        rule.onNodeWithText("Information only", substring = true).assertExists()
    }
}
