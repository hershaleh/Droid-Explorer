package com.droidexplorer.storage.network

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Runs against a real SSH/SFTP server (Apache MINA sshd) serving a temporary folder. */
class SftpRemoteClientTest {
    private lateinit var root: File
    private lateinit var work: File
    private lateinit var sshd: SshServer
    private var keyFile = "hostkey.ser"

    @Before fun setUp() {
        work = Files.createTempDirectory("de-sftp").toFile()
        root = File(work, "srv").also { it.mkdirs() }
        startServer()
    }

    private fun startServer() {
        sshd = SshServer.setUpDefaultServer().apply {
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider(File(work, keyFile).toPath())
            setPasswordAuthenticator { u, p, _ -> u == "ann" && p == "secret" }
            subsystemFactories = listOf(SftpSubsystemFactory())
            fileSystemFactory = VirtualFileSystemFactory(root.toPath())
            start()
        }
    }

    @After fun tearDown() { runCatching { sshd.stop(true) }; work.deleteRecursively() }

    private fun client(known: File? = null, pass: String = "secret") = SftpRemoteClient("127.0.0.1", sshd.port, "ann", pass, known)

    @Test fun listsStatsAndTellsFilesFromFolders() {
        File(root, "docs").mkdirs(); File(root, "a b.txt").writeText("hello")
        client().use { c ->
            val list = c.list("/").associateBy { it.name }
            assertEquals(setOf("docs", "a b.txt"), list.keys)
            assertTrue(list.getValue("docs").isDirectory); assertEquals(5L, list.getValue("a b.txt").size)
            assertEquals(5L, c.stat("/a b.txt")!!.size); assertNull(c.stat("/missing")); assertTrue(c.stat("/docs")!!.isDirectory)
        }
    }

    @Test fun writeReadRenameAndDeleteRoundTrip() {
        client().use { c ->
            val data = ByteArray(250_000) { (it * 13).toByte() }
            c.openWrite("/big.bin").use { it.write(data) }
            c.openRead("/big.bin").use { assertArrayEquals(data, it.readBytes()) }
            c.mkdir("/sub"); c.rename("/big.bin", "/sub/moved.bin")
            assertNull(c.stat("/big.bin")); assertEquals(250_000L, File(root, "sub/moved.bin").length())
            c.delete("/sub/moved.bin"); c.delete("/sub")
            assertTrue(root.listFiles()!!.isEmpty())
        }
    }

    @Test fun renamingOverAnExistingFileReplacesIt() {
        File(root, "a.txt").writeText("new"); File(root, "b.txt").writeText("old")
        client().use { it.rename("/a.txt", "/b.txt") }
        assertEquals("new", File(root, "b.txt").readText()); assertTrue(!File(root, "a.txt").exists())
    }

    @Test fun aWrongPasswordIsRefused() {
        try { client(pass = "nope").close(); fail() } catch (e: IOException) { /* ok */ }
    }

    @Test fun theServerKeyIsRememberedAndAChangedKeyIsRefused() {
        val known = File(work, "known_hosts")
        client(known).close()
        assertEquals(1, known.readLines().size)
        client(known).close() // same key: fine
        sshd.stop(true)
        File(work, keyFile).delete(); keyFile = "hostkey2.ser"
        startServer() // a different key, as if someone else answered
        val again = File(work, "known_hosts2")
        known.copyTo(again.also { it.delete() })
        // the saved line is for the old port; point it at the new one so it counts as the same server
        again.writeText(known.readText().replaceFirst(Regex(":\\d+ "), ":${sshd.port} "))
        try { client(again).close(); fail("changed key must be refused") } catch (e: IOException) { /* ok */ }
    }
}
