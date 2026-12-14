package com.droidexplorer.storage.archive

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ZipPasswordTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("zip-pw").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun source(): File = File(dir, "docs").apply { mkdirs(); File(this, "a.txt").writeText("secret one"); File(this, "sub").mkdirs(); File(this, "sub/b.txt").writeText("secret two") }

    private fun expectError(error: ArchiveError, block: () -> Unit) {
        try { block(); throw AssertionError("expected $error") } catch (e: ArchiveException) { assertEquals(error, e.error) }
    }

    @Test fun createdWithPasswordIsEncryptedAndRoundTrips() {
        val zip = File(dir, "p.zip")
        ZipPassword.create(listOf(source()), zip, "hunter2", level = 5)
        assertTrue(ZipPassword.isEncrypted(zip))
        assertTrue(ZipPassword.passwordFits(zip, "hunter2")); assertFalse(ZipPassword.passwordFits(zip, "wrong"))
        val out = File(dir, "out")
        Archives.extract(zip, out, password = "hunter2")
        assertEquals("secret one", File(out, "docs/a.txt").readText()); assertEquals("secret two", File(out, "docs/sub/b.txt").readText())
    }

    @Test fun encryptedZipNeedsAPasswordAndWrongOneWritesNothing() {
        val zip = File(dir, "p.zip"); ZipPassword.create(listOf(source()), zip, "pw")
        val out = File(dir, "out")
        expectError(ArchiveError.ENCRYPTED) { Archives.extract(zip, out) }
        expectError(ArchiveError.WRONG_PASSWORD) { Archives.extract(zip, out, password = "nope") }
        assertTrue(out.listFiles().isNullOrEmpty())
    }

    @Test fun createWithoutPasswordIsAnOrdinaryZip() {
        val zip = File(dir, "plain.zip"); ZipPassword.create(listOf(source()), zip, null, level = 0)
        assertFalse(ZipPassword.isEncrypted(zip))
        val out = File(dir, "out2"); Archives.extract(zip, out)
        assertEquals("secret one", File(out, "docs/a.txt").readText())
    }

    @Test fun refusesToOverwriteAndKeepsNoPartFile() {
        val zip = File(dir, "p.zip").apply { writeText("x") }
        expectError(ArchiveError.TARGET_EXISTS) { ZipPassword.create(listOf(source()), zip, "pw") }
        assertFalse(File(dir, "p.zip.part").exists())
    }

    @Test fun archiveTestAsksForThePasswordThenPasses() {
        val zip = File(dir, "p.zip"); ZipPassword.create(listOf(source()), zip, "pw")
        expectError(ArchiveError.ENCRYPTED) { ArchiveCheck.test(zip) }
        expectError(ArchiveError.WRONG_PASSWORD) { ArchiveCheck.test(zip, password = "bad") }
        val r = ArchiveCheck.test(zip, password = "pw")
        assertTrue(r.ok); assertEquals(2, r.entries)
    }

    @Test fun passwordArchiveCanBeBrowsedWithoutPassword() {
        val zip = File(dir, "p.zip"); ZipPassword.create(listOf(source()), zip, "pw")
        assertTrue(ZipArchive.list(zip, "").any { it.name == "docs" })
    }
}
