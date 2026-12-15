package com.droidexplorer.storage.archive

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SevenZipPasswordTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("sz-pw").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun make(password: String?): File {
        val src = File(dir, "docs").apply { mkdirs(); File(this, "a.txt").writeText("secret ".repeat(300)) }
        val t = File(dir, if (password == null) "plain.7z" else "locked.7z")
        ArchiveWriter.create(listOf(src), t, ArchiveFormat.SEVEN_Z, 5, password = password)
        return t
    }

    @Test fun plainArchiveIsNotEncrypted() { assertFalse(Archives.isEncrypted(make(null))) }

    @Test fun lockedArchiveIsDetectedAndNeedsPassword() {
        val t = make("pw1")
        assertTrue(Archives.isEncrypted(t))
        try { Archives.extract(t, File(dir, "o1")); fail() } catch (e: ArchiveException) { assertEquals(ArchiveError.ENCRYPTED, e.error) }
    }

    @Test fun wrongPasswordIsRefusedAndNothingWritten() {
        val t = make("pw1")
        assertFalse(Archives.passwordFits(t, "nope"))
        try { Archives.extract(t, File(dir, "o2"), password = "nope"); fail() } catch (e: ArchiveException) { assertEquals(ArchiveError.WRONG_PASSWORD, e.error) }
        assertFalse(File(dir, "o2/docs/a.txt").exists())
    }

    @Test fun rightPasswordExtractsAndTests() {
        val t = make("pw1")
        assertTrue(Archives.passwordFits(t, "pw1"))
        Archives.extract(t, File(dir, "o3"), password = "pw1")
        assertEquals("secret ".repeat(300), File(dir, "o3/docs/a.txt").readText())
        assertTrue(ArchiveCheck.test(t, password = "pw1").ok)
    }
}
