package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileSecurityTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-sec").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun file(name: String, bytes: ByteArray) = File(dir, name).also { it.writeBytes(bytes) }
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0, 0, 0, 0)
    private val exe = byteArrayOf(0x4D, 0x5A, 0, 0, 0, 0)

    private fun kinds(f: File) = FileSecurity.inspect(f).findings.map { it.kind }

    @Test fun aPlainPictureHasNoFindings() {
        val r = FileSecurity.inspect(file("a.png", png))
        assertEquals("png", r.type)
        assertTrue(r.findings.isEmpty())
    }

    @Test fun doubleExtensionAndHiddenDirectionAreWarnings() {
        assertTrue(FileSecurity.Kind.DOUBLE_EXTENSION in kinds(file("invoice.pdf.exe", exe)))
        assertEquals(FileSecurity.Level.WARNING, FileSecurity.inspect(file("invoice.pdf.exe", exe)).findings.first { it.kind == FileSecurity.Kind.DOUBLE_EXTENSION }.level)
        assertTrue(FileSecurity.Kind.HIDDEN_DIRECTION in kinds(file("photo\u202Egpj.exe", exe)))
    }

    @Test fun contentThatDoesNotMatchTheExtensionIsReported() {
        val r = FileSecurity.inspect(file("holiday.jpg", exe))
        assertEquals("exe", r.type)
        val m = r.findings.first { it.kind == FileSecurity.Kind.TYPE_MISMATCH }
        assertEquals(FileSecurity.Level.WARNING, m.level)
        assertTrue(r.warnings >= 1)
    }

    @Test fun installersAndScriptsAreMarked() {
        assertTrue(FileSecurity.Kind.INSTALLER in kinds(file("app.apk", byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0, 0))))
        assertTrue(FileSecurity.Kind.SCRIPT in kinds(file("run.sh", "#!/bin/sh\necho hi\n".toByteArray())))
    }

    @Test fun archivesWithTraversalPathsOrProgramsAreFlagged() {
        val z = File(dir, "x.zip")
        ZipOutputStream(z.outputStream()).use { o ->
            o.putNextEntry(ZipEntry("../evil.txt")); o.write(1); o.closeEntry()
            o.putNextEntry(ZipEntry("tool.exe")); o.write(2); o.closeEntry()
        }
        val k = kinds(z)
        assertTrue(FileSecurity.Kind.ARCHIVE_TRAVERSAL in k)
        assertTrue(FileSecurity.Kind.ARCHIVE_EXECUTABLE in k)
    }

    @Test fun aCleanZipHasNoFindingsAndNothingIsEverCalledSafe() {
        val z = File(dir, "ok.zip")
        ZipOutputStream(z.outputStream()).use { o -> o.putNextEntry(ZipEntry("a/b.txt")); o.write(1); o.closeEntry() }
        assertFalse(FileSecurity.inspect(z).findings.any { it.level == FileSecurity.Level.WARNING })
        assertTrue(FileSecurity.virusTotalUrl("abc").endsWith("/abc"))
    }
}
