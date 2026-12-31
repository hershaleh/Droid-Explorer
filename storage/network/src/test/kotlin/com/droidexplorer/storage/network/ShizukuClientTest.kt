package com.droidexplorer.storage.network

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** The Shizuku client is the shell client with another way to start commands; here the starter is a plain local shell. */
class ShizukuClientTest {
    private lateinit var dir: File
    private val started = ArrayList<String>()
    private val fs = RootRemoteClient { script -> started += script; ProcessBuilder("sh", "-c", script).start() }

    @Before fun setUp() { assumeTrue(File("/bin/sh").exists()); dir = Files.createTempDirectory("de-shz").toFile() }
    @After fun tearDown() { if (::dir.isInitialized) dir.deleteRecursively(); ShellBridge.shizuku = null }

    @Test fun commandsGoThroughTheGivenStarter() {
        File(dir, "a.txt").writeText("hello")
        File(dir, "d").mkdirs()
        assertEquals(setOf("a.txt", "d"), fs.list(dir.path).map { it.name }.toSet())
        assertTrue(started.isNotEmpty())
    }

    @Test fun filesCanBeWrittenReadRenamedAndDeleted() {
        val p = File(dir, "n.bin").path
        fs.openWrite(p).use { it.write(ByteArray(300_000) { i -> i.toByte() }) }
        assertEquals(300_000L, fs.stat(p)!!.size)
        assertEquals(300_000, fs.openRead(p).use { it.readBytes().size })
        fs.rename(p, File(dir, "m.bin").path)
        assertNull(fs.stat(p))
        fs.delete(File(dir, "m.bin").path)
        assertNull(fs.stat(File(dir, "m.bin").path))
    }

    @Test fun aStarterThatFailsBecomesAnIOException() {
        val broken = RootRemoteClient { throw IllegalStateException("no binder") }
        try { broken.list("/"); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("no binder")) }
    }

    @Test fun theShizukuProtocolNeedsTheStarterToBePluggedIn() {
        ShellBridge.shizuku = null
        try { createRemoteClient(NetworkConnection.shizuku("x")); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("Shizuku")) }
        ShellBridge.shizuku = { s -> ProcessBuilder("sh", "-c", s).start() }
        assertTrue(createRemoteClient(NetworkConnection.shizuku("x")) is RootRemoteClient)
    }
}
