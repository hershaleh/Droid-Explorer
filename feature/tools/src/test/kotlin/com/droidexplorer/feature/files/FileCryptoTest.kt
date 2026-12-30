package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileCryptoTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(name: String, text: String) = File(tmp.root, name).also { it.writeText(text) }

    @Test fun encryptedFileHidesTheContentAndDecryptsBack() {
        val src = file("a.txt", "secret text ".repeat(1000))
        val enc = FileCrypto.encrypt(src, "pw", iterations = 1000)
        assertEquals("a.txt.dxenc", enc.name)
        assertTrue(src.exists())
        assertFalse(enc.readText(Charsets.ISO_8859_1).contains("secret"))
        src.delete()
        val back = FileCrypto.decrypt(enc, "pw")
        assertEquals("a.txt", back.name)
        assertEquals("secret text ".repeat(1000), back.readText())
    }

    @Test fun aWrongPasswordFailsAndLeavesNothing() {
        val enc = FileCrypto.encrypt(file("b.txt", "hello"), "right", iterations = 1000)
        try { FileCrypto.decrypt(enc, "wrong"); fail() } catch (_: WrongPasswordException) {}
        assertEquals(setOf("b.txt", "b.txt.dxenc"), tmp.root.list()!!.toSet())
    }

    @Test fun aDamagedFileIsRejected() {
        val enc = FileCrypto.encrypt(file("c.txt", "hello world"), "pw", iterations = 1000)
        val bytes = enc.readBytes(); bytes[bytes.size - 3] = (bytes[bytes.size - 3] + 1).toByte(); enc.writeBytes(bytes)
        try { FileCrypto.decrypt(enc, "pw"); fail() } catch (_: java.io.IOException) {}
        assertFalse(File(tmp.root, "c.txt (2)").exists())
        val notEnc = file("d.dxenc", "plain")
        try { FileCrypto.decrypt(notEnc, "pw"); fail() } catch (_: java.io.IOException) {}
    }

    @Test fun existingNamesAreNeverOverwritten() {
        val src = file("e.txt", "one")
        val a = FileCrypto.encrypt(src, "pw", iterations = 1000)
        val b = FileCrypto.encrypt(src, "pw", iterations = 1000)
        assertEquals("e.txt.dxenc", a.name)
        assertEquals("e.txt (2).dxenc", b.name)
        assertTrue(a.exists() && b.exists() && a != b)
        val plain = FileCrypto.decrypt(a, "pw")
        assertEquals("e (2).txt", plain.name)
        assertEquals("one", plain.readText())
    }

    @Test fun emptyFilesWork() {
        val enc = FileCrypto.encrypt(file("f.bin", ""), "pw", iterations = 1000)
        assertEquals("", FileCrypto.decrypt(enc, "pw").readText())
    }
}
