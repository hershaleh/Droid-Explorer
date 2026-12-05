package com.droidexplorer.storage.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockftpserver.fake.FakeFtpServer
import org.mockftpserver.fake.UserAccount
import org.mockftpserver.fake.filesystem.DirectoryEntry
import org.mockftpserver.fake.filesystem.FileEntry
import org.mockftpserver.fake.filesystem.UnixFakeFileSystem

class FtpRemoteClientTest {
    private lateinit var server: FakeFtpServer
    private lateinit var client: FtpRemoteClient

    @Before fun setUp() {
        val fs = UnixFakeFileSystem().apply {
            add(DirectoryEntry("/data"))
            add(DirectoryEntry("/data/docs"))
            add(FileEntry("/data/hello.txt", "hello ftp"))
            add(FileEntry("/data/docs/a.txt", "a"))
        }
        server = FakeFtpServer().apply {
            addUserAccount(UserAccount("u", "p", "/data"))
            fileSystem = fs
            serverControlPort = 0
            start()
        }
        client = FtpRemoteClient("localhost", server.serverControlPort, "u", "p")
    }

    @After fun tearDown() { client.close(); server.stop() }

    @Test fun listsFilesAndFolders() {
        val names = client.list("/data").associate { it.name to it.isDirectory }
        assertEquals(mapOf("docs" to true, "hello.txt" to false), names)
        assertEquals(9L, client.list("/data").first { it.name == "hello.txt" }.size)
    }

    @Test fun statFindsOneEntryOrNull() {
        assertNotNull(client.stat("/data/hello.txt"))
        assertTrue(client.stat("/data/docs")!!.isDirectory)
        assertNull(client.stat("/data/nope"))
    }

    @Test fun readsAndWritesFiles() {
        assertEquals("hello ftp", client.openRead("/data/hello.txt").use { String(it.readBytes()) })
        client.openWrite("/data/new.bin").use { it.write(ByteArray(300_000) { i -> (i % 251).toByte() }) }
        assertEquals(300_000L, client.stat("/data/new.bin")!!.size)
        assertEquals(300_000, client.openRead("/data/new.bin").use { it.readBytes().size })
    }

    @Test fun makesRenamesAndDeletes() {
        client.mkdir("/data/new folder")
        assertTrue(client.stat("/data/new folder")!!.isDirectory)
        client.rename("/data/hello.txt", "/data/hi.txt")
        assertNull(client.stat("/data/hello.txt"))
        assertNotNull(client.stat("/data/hi.txt"))
        client.delete("/data/hi.txt")
        client.delete("/data/new folder")
        assertNull(client.stat("/data/hi.txt"))
        assertNull(client.stat("/data/new folder"))
    }

    @Test(expected = java.io.IOException::class) fun wrongPasswordFails() {
        FtpRemoteClient("localhost", server.serverControlPort, "u", "wrong").list("/data")
    }
}
