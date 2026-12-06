package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TransferJournalTest {
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("journal").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun aNoteSurvivesUntilTakenAndIsTakenOnce() {
        val settings = InMemorySettings()
        TransferJournal(settings).begin(JournalEntry(listOf("/a/x", "/a/y"), "/b", move = true))
        val again = TransferJournal(settings)
        assertEquals(JournalEntry(listOf("/a/x", "/a/y"), "/b", true), again.take())
        assertNull(again.take())
    }

    @Test fun anEmptyOrDamagedNoteGivesNothing() {
        val settings = InMemorySettings().apply { putList("transferJournal", listOf("copy", "/b")) }
        assertNull(TransferJournal(settings).take())
    }

    @Test fun aNormalPasteLeavesNoNote() {
        val src = File(dir, "src").apply { mkdirs(); File(this, "a.txt").writeText("abc") }
        val dst = File(dir, "dst").apply { mkdirs() }
        val settings = InMemorySettings()
        val c = ExplorerController(ArchiveAwareProvider(LocalStorageProvider()), dir.path, startPath = dst.path, settings = settings)
        c.toggleSelect(File(src, "a.txt").path)
        c.copySelection()
        c.pasteWith(object : TransferListener {}).getOrThrow()
        assertNull(c.journal.take())
        assertEquals("abc", File(dst, "a.txt").readText())
    }

    @Test fun continuingSkipsWhatAlreadyArrivedAndCopiesTheRest() {
        val src = File(dir, "src").apply { mkdirs(); File(this, "a.txt").writeText("abc"); File(this, "b.txt").writeText("bcd"); File(this, "gone.txt").also { } }
        File(src, "gone.txt").delete()
        val dst = File(dir, "dst").apply { mkdirs(); File(this, "a.txt").writeText("abc") }
        val c = ExplorerController(ArchiveAwareProvider(LocalStorageProvider()), dir.path, startPath = dst.path, settings = InMemorySettings())
        var asked = 0
        val l = object : TransferListener {
            override fun onConflict(conflict: Conflict) = null.also { asked++ }
        }
        val entry = JournalEntry(listOf(File(src, "a.txt").path, File(src, "b.txt").path, File(src, "gone.txt").path), dst.path, move = false)
        val r = c.resumeWith(entry, l).getOrThrow()
        assertEquals(0, asked)
        assertTrue(File(dst, "b.txt").exists())
        assertEquals(1, r.skipped)
        assertNull(c.journal.take())
    }
}
