package com.droidexplorer.storage.archive

import com.droidexplorer.storage.api.TransferListener
import java.io.File
import java.nio.file.Files
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** The RAR file is a tiny hand-built RAR 4 archive (stored, not compressed) holding b.txt and docs/a.txt. */
class RarArchiveTest {
    private lateinit var dir: File
    private lateinit var rar: File
    private val quiet = object : TransferListener {}

    @Before fun setUp() {
        dir = Files.createTempDirectory("rar-arc").toFile()
        rar = File(dir, "x.rar").apply { writeBytes(Base64.getDecoder().decode(RAR_B64)) }
    }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun rarIsRecognised() {
        assertTrue(Archives.isArchive("X.RAR"))
        assertEquals("x", Archives.baseName("x.rar"))
        assertTrue(Archives.isInside(rar.path + "/docs"))
    }

    @Test fun topLevelAndFoldersAreListed() {
        assertEquals(listOf("docs", "b.txt"), Archives.list(rar, "").map { it.name }.sortedBy { !it.startsWith("d") })
        assertEquals(listOf("a.txt"), Archives.list(rar, "docs").map { it.name })
    }

    @Test fun everythingExtractsWithTheRightContent() {
        val out = File(dir, "out")
        val r = Archives.extract(rar, out, quiet)
        assertTrue(!r.cancelled)
        assertEquals("bravo", File(out, "b.txt").readText())
        assertEquals("alpha", File(out, "docs/a.txt").readText())
    }

    @Test fun oneFolderCanBeExtracted() {
        val out = File(dir, "out")
        Archives.extract(rar, out, quiet, select = listOf("docs"))
        assertTrue(File(out, "docs/a.txt").exists())
        assertTrue(!File(out, "b.txt").exists())
    }

    @Test fun aBrokenFileGivesAClearError() {
        val bad = File(dir, "bad.rar").apply { writeText("this is not a rar file") }
        try { Archives.list(bad, ""); fail("expected error") } catch (e: ArchiveException) {
            assertTrue(e.error == ArchiveError.CORRUPT || e.error == ArchiveError.UNREADABLE || e.error == ArchiveError.UNSUPPORTED)
        }
    }

    private companion object {
        const val RAR_B64 = "UmFyIRoHAM+QcwAADQAAAAAAAACnR3QAgCUABQAAAAUAAAADibibCSEgjFoUMAUApIEAAGIudHh0YnJhdm/VQnQAgCoABQAAAAUAAAADajng0CEgjFoUMAoApIEAAGRvY3MvYS50eHRhbHBoYcQ9ewBABwA="
    }
}
