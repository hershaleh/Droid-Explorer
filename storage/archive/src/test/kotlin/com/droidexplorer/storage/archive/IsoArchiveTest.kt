package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.TransferListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The disc image is built here byte by byte: a root with A.TXT and a folder DOCS holding B.TXT. */
class IsoArchiveTest {
    private lateinit var dir: File
    private lateinit var iso: File
    private val quiet = object : TransferListener {}
    private val a = "hello iso".toByteArray()
    private val b = "second file in a folder".toByteArray()

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
    private fun both32(v: Int) = le32(v) + le32(v).reversedArray()

    private fun record(name: ByteArray, lba: Int, size: Int, dirFlag: Boolean): ByteArray {
        val len = 33 + name.size + (if (name.size % 2 == 0) 1 else 0)
        val r = ByteArray(len)
        r[0] = len.toByte()
        both32(lba).copyInto(r, 2); both32(size).copyInto(r, 10)
        r[18] = 124; r[19] = 1; r[20] = 2; r[21] = 3; r[22] = 4; r[23] = 5
        r[25] = if (dirFlag) 2 else 0
        r[32] = name.size.toByte(); name.copyInto(r, 33)
        return r
    }
    private fun sector(vararg parts: ByteArray): ByteArray = ByteArray(2048).also { s -> var p = 0; for (x in parts) { x.copyInto(s, p); p += x.size } }

    @Before fun setUp() {
        dir = Files.createTempDirectory("iso-arc").toFile()
        val out = ByteArrayOutputStream()
        out.write(ByteArray(16 * 2048))
        val pvd = ByteArray(2048)
        pvd[0] = 1; "CD001".toByteArray().copyInto(pvd, 1); pvd[6] = 1
        record(byteArrayOf(0), 18, 2048, true).copyInto(pvd, 156)
        out.write(pvd)
        out.write(ByteArray(2048).also { it[0] = 255.toByte(); "CD001".toByteArray().copyInto(it, 1) })
        val dot = record(byteArrayOf(0), 18, 2048, true); val dotdot = record(byteArrayOf(1), 18, 2048, true)
        out.write(sector(dot, dotdot, record("A.TXT;1".toByteArray(), 20, a.size, false), record("DOCS".toByteArray(), 19, 2048, true)))
        out.write(sector(record(byteArrayOf(0), 19, 2048, true), record(byteArrayOf(1), 18, 2048, true), record("B.TXT;1".toByteArray(), 21, b.size, false)))
        out.write(sector(a)); out.write(sector(b))
        iso = File(dir, "disc.iso").apply { writeBytes(out.toByteArray()) }
    }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun isoIsRecognised() {
        assertTrue(Archives.isArchive("Disc.ISO"))
        assertEquals("disc", Archives.baseName("disc.iso"))
    }

    @Test fun foldersAndFilesAreListedWithoutVersionSuffix() {
        assertEquals(setOf("A.TXT", "DOCS"), Archives.list(iso, "").map { it.name }.toSet())
        assertEquals(listOf("B.TXT"), Archives.list(iso, "DOCS").map { it.name })
        assertEquals(a.size.toLong(), Archives.list(iso, "").first { it.name == "A.TXT" }.size)
    }

    @Test fun everythingExtractsWithTheRightContent() {
        val out = File(dir, "out")
        assertTrue(!Archives.extract(iso, out, quiet).cancelled)
        assertArrayEquals(a, File(out, "A.TXT").readBytes())
        assertArrayEquals(b, File(out, "DOCS/B.TXT").readBytes())
    }

    @Test fun aFileThatIsNotAnIsoIsRefused() {
        val junk = File(dir, "junk.iso").apply { writeBytes(ByteArray(100_000)) }
        try { Archives.list(junk, ""); org.junit.Assert.fail() } catch (e: ArchiveException) { assertTrue(e.error == ArchiveError.UNREADABLE || e.error == ArchiveError.CORRUPT) }
    }
}
