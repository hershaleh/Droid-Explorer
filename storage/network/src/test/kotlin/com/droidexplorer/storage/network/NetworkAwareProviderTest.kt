package com.droidexplorer.storage.network

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.ItemState
import com.droidexplorer.storage.api.TransferListener
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The "server" here is a folder on disk behind [LocalFs], so the whole copy engine is tested without a network. */
class NetworkAwareProviderTest {
    private lateinit var dir: File
    private lateinit var device: File
    private lateinit var server: File
    private lateinit var provider: NetworkAwareProvider
    private val conn = NetworkConnection("s1", "Server", NetworkProtocol.FTP, "h", 21, "u", "p")

    @Before fun setUp() {
        dir = Files.createTempDirectory("de-net").toFile()
        device = File(dir, "device").apply { mkdirs() }
        server = File(dir, "server").apply { mkdirs() }
        provider = NetworkAwareProvider(com.droidexplorer.storage.local.LocalStorageProvider(), { listOf(conn) }, { LocalFs(server) })
    }

    @After fun tearDown() { provider.closeAll(); dir.deleteRecursively() }

    private val quiet = object : TransferListener {}

    @Test fun listsAServerFolderWithNetPaths() {
        File(server, "docs").mkdirs()
        File(server, "a.txt").writeText("x")
        File(server, ".hidden").writeText("x")
        val items = provider.list("net://s1/")
        assertEquals(setOf("docs", "a.txt"), items.map { it.name }.toSet())
        assertTrue(items.all { it.path.startsWith("net://s1/") })
        assertEquals(3, provider.list("net://s1/", includeHidden = true).size)
    }

    @Test fun uploadsAFolderTreeAndChecksSizes() {
        File(device, "proj/sub").mkdirs()
        File(device, "proj/a.txt").writeText("alpha")
        File(device, "proj/sub/b.bin").writeBytes(ByteArray(200_000) { it.toByte() })
        val r = provider.transfer(listOf(File(device, "proj").path), "net://s1/", move = false, quiet)
        assertFalse(r.cancelled)
        assertEquals(listOf("net://s1/proj"), r.created)
        assertEquals("alpha", File(server, "proj/a.txt").readText())
        assertEquals(200_000L, File(server, "proj/sub/b.bin").length())
        assertTrue(r.outcomes.all { it.state == ItemState.VERIFIED })
        assertTrue(File(device, "proj/a.txt").exists())
        assertTrue(server.walk().none { it.name.endsWith(".part") })
    }

    @Test fun downloadingAndMovingRemovesTheServerCopy() {
        File(server, "f.txt").writeText("data")
        val r = provider.transfer(listOf("net://s1/f.txt"), device.path, move = true, quiet)
        assertEquals(listOf(File(device, "f.txt").path), r.created)
        assertEquals("data", File(device, "f.txt").readText())
        assertFalse(File(server, "f.txt").exists())
    }

    @Test fun conflictAsksAndKeepBothNumbersTheName() {
        File(server, "f.txt").writeText("old")
        File(device, "f.txt").writeText("new")
        var asked = 0
        val l = object : TransferListener {
            override fun onConflict(conflict: Conflict): ConflictDecision? { asked++; return ConflictDecision(ConflictChoice.KEEP_BOTH) }
        }
        provider.transfer(listOf(File(device, "f.txt").path), "net://s1/", false, l)
        assertEquals(1, asked)
        assertEquals("old", File(server, "f.txt").readText())
        assertEquals("new", File(server, "f (1).txt").readText())
    }

    @Test fun replaceOverwritesAndSkipKeeps() {
        File(server, "f.txt").writeText("old")
        File(device, "f.txt").writeText("new")
        val replace = object : TransferListener { override fun onConflict(conflict: Conflict) = ConflictDecision(ConflictChoice.REPLACE) }
        provider.transfer(listOf(File(device, "f.txt").path), "net://s1/", false, replace)
        assertEquals("new", File(server, "f.txt").readText())
        File(device, "f.txt").writeText("newer")
        val skip = object : TransferListener { override fun onConflict(conflict: Conflict) = ConflictDecision(ConflictChoice.SKIP) }
        val r = provider.transfer(listOf(File(device, "f.txt").path), "net://s1/", false, skip)
        assertEquals(1, r.skipped)
        assertEquals("new", File(server, "f.txt").readText())
    }

    @Test fun copyingInsideTheServerMakesACopyName() {
        File(server, "a.txt").writeText("x")
        provider.transfer(listOf("net://s1/a.txt"), "net://s1/", false, quiet)
        assertTrue(File(server, "a - עותק.txt").exists())
    }

    @Test fun cancelLeavesNoPartialFile() {
        File(device, "big.bin").writeBytes(ByteArray(2_000_000))
        var reads = 0
        val l = object : TransferListener {
            override fun onProgress(progress: com.droidexplorer.storage.api.TransferProgress) { reads++ }
            override fun isCancelled() = reads > 2
        }
        val r = provider.transfer(listOf(File(device, "big.bin").path), "net://s1/", false, l)
        assertTrue(r.cancelled)
        assertTrue(server.listFiles()!!.isEmpty())
    }

    @Test fun folderOperationsWorkOnTheServer() {
        val made = provider.createFolder("net://s1/", "new")
        assertEquals("net://s1/new", made.path)
        provider.rename("net://s1/new", "renamed")
        assertTrue(File(server, "renamed").isDirectory)
        File(server, "renamed/x.txt").writeText("x")
        provider.delete("net://s1/renamed")
        assertFalse(File(server, "renamed").exists())
    }

    @Test fun copyingIntoAFileIsRefused() {
        File(device, "a.txt").writeText("a")
        File(server, "blocker").writeText("file, not folder")
        val e = runCatching { provider.transfer(listOf(File(device, "a.txt").path), "net://s1/blocker", false, quiet) }.exceptionOrNull()
        assertTrue(e is com.droidexplorer.storage.api.StorageException)
    }
}
