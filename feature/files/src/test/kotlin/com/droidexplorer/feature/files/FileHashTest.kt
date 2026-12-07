package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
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
class FileHashTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-hash").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private val abc get() = File(dir, "abc.txt").apply { writeText("abc") }

    @Test fun knownValuesForAbc() {
        val s = FileHash.compute(abc)!!
        assertEquals("900150983cd24fb0d6963f7d28e17f72", s.md5)
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", s.sha1)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", s.sha256)
        assertEquals("352441c2", s.crc32)
        assertEquals(s.sha256, FileHash.sha256(abc))
    }

    @Test fun anEmptyFileAndAMissingFile() {
        val empty = File(dir, "e").apply { createNewFile() }
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", FileHash.compute(empty)!!.sha256)
        assertNull(FileHash.compute(File(dir, "missing")))
        assertNull(FileHash.sha256(File(dir, "missing")))
    }

    @Test fun cancellingStopsTheReadAndTheLimitHashesOnlyTheStart() {
        val big = File(dir, "big").apply { writeBytes(ByteArray(1_000_000) { 7 }) }
        assertNull(FileHash.compute(big, isActive = { false }))
        val head = File(dir, "head").apply { writeBytes(ByteArray(10) { 7 }) }
        assertEquals(FileHash.sha256(head), FileHash.sha256(big, limit = 10))
        var last = 0L
        FileHash.compute(big, onProgress = { last = it })
        assertEquals(1_000_000L, last)
    }

    @Test fun comparisonIgnoresCaseSpacesAndColonsButNotShortText() {
        val s = FileHash.compute(abc)!!
        assertTrue(FileHash.matches(" A9:99:3E:36:47:06:81:6A:BA:3E:25:71:78:50:C2:6C:9C:D0:D8:9D ", s))
        assertTrue(FileHash.matches("352441C2", s))
        assertFalse(FileHash.matches("3524", s))
        assertFalse(FileHash.matches("", s))
        assertFalse(FileHash.matches("0".repeat(64), s))
    }

    @Test fun theChecksumsTabCalculatesAndComparesInTheProperties() {
        abc
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("abc.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("abc.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Properties").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Properties").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Checksums").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Checksums").performClick()
        rule.onNodeWithText("Calculate").performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithText("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("sums-compare").performTextInput("BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD")
        rule.waitUntil(5000) { rule.onAllNodesWithText("The checksum matches").fetchSemanticsNodes().isNotEmpty() }
    }
}
