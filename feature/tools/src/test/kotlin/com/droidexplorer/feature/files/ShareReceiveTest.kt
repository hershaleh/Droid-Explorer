package com.droidexplorer.feature.files

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareReceiveTest {
    private fun tmp(): File = java.nio.file.Files.createTempDirectory("shr").toFile()

    @Test fun savesWithoutOverwriting() {
        val d = tmp()
        val r1 = ShareReceive.save(listOf(Incoming("a.txt") { "one".byteInputStream() }), d)
        val r2 = ShareReceive.save(listOf(Incoming("a.txt") { "two".byteInputStream() }), d)
        assertEquals(1, r1.saved.size); assertEquals(1, r2.saved.size)
        assertEquals("one", File(d, "a.txt").readText()); assertEquals("two", File(d, "a (1).txt").readText())
    }

    @Test fun badNamesAreCleaned() {
        assertEquals("x_y.txt", ShareReceive.cleanName("dir/x:y.txt"))
        assertEquals("shared", ShareReceive.cleanName("..."))
        assertEquals("hidden", ShareReceive.cleanName(".hidden"))
    }

    @Test fun failedStreamIsReportedAndLeavesNothing() {
        val d = tmp()
        val r = ShareReceive.save(listOf(Incoming("n.bin") { null }), d)
        assertEquals(listOf("n.bin"), r.failed); assertTrue(d.listFiles().isNullOrEmpty())
    }

    @Test fun textBecomesTxtFile() {
        val d = tmp()
        val r = ShareReceive.save(listOf(ShareReceive.textItem("hello", 0)), d)
        assertTrue(r.saved.single().endsWith(".txt")); assertEquals("hello", File(r.saved.single()).readText())
    }

    @Test fun refusals() {
        assertNull(ShareReceive.refusal(tmp()))
        assertEquals("no-target", ShareReceive.refusal(File("")))
    }
}
