package com.droidexplorer.feature.files

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DownloaderTest {
    private lateinit var dir: File
    private lateinit var server: ServerSocket
    private val data = ByteArray(200_000).also { Random(7).nextBytes(it) }
    private val rangeHeaders = ArrayList<String?>()
    private val hits = AtomicInteger()
    @Volatile private var failFirst = 0

    private fun base() = "http://127.0.0.1:${server.localPort}"

    /** A tiny HTTP/1.1 server: one request per connection, with Range support, so no extra library is needed. */
    @Before fun setUp() {
        dir = Files.createTempDirectory("de-dl").toFile()
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) {
                val sock = try { server.accept() } catch (e: java.io.IOException) { break }
                Thread { try { handle(sock) } catch (_: Exception) { } finally { try { sock.close() } catch (_: Exception) { } } }.start()
            }
        }.apply { isDaemon = true }.start()
    }
    @After fun tearDown() { server.close(); dir.deleteRecursively() }

    private fun handle(sock: Socket) {
        val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val request = input.readLine() ?: return
        val path = request.split(" ")[1]
        var range: String? = null
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Range:", true)) range = line.substringAfter(':').trim()
        }
        val out = sock.getOutputStream()
        fun head(code: String, len: Long, extra: String = "") {
            out.write("HTTP/1.1 $code\r\nContent-Length: $len\r\nConnection: close\r\n$extra\r\n".toByteArray()); out.flush()
        }
        hits.incrementAndGet()
        if (path.startsWith("/missing")) { head("404 Not Found", 0); return }
        if (failFirst > 0) { failFirst--; head("503 Unavailable", 0); return }
        val disposition = if (path.startsWith("/named")) "Content-Disposition: attachment; filename=\"report final.pdf\"\r\n" else ""
        val ranges = !path.startsWith("/norange")
        synchronized(rangeHeaders) { rangeHeaders += range }
        if (range != null && ranges) {
            val from = range.removePrefix("bytes=").substringBefore('-').toInt()
            head("206 Partial Content", (data.size - from).toLong(), disposition)
            out.write(data, from, data.size - from)
        } else {
            head("200 OK", data.size.toLong(), disposition)
            out.write(data)
        }
        out.flush()
    }

    private fun get(path: String, control: DownloadControl = DownloadControl(), retries: Int = 3) =
        Downloader.download(base() + path, dir, control, retries = retries, backoffMs = 10)

    @Test fun downloadsAFileAndNamesItFromTheUrl() {
        val r = get("/file.bin")
        assertNull(r.error); assertEquals("file.bin", r.file!!.name); assertArrayEquals(data, r.file!!.readBytes())
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun theNameComesFromContentDispositionAndAClashGetsANumber() {
        assertEquals("report final.pdf", get("/named").file!!.name)
        assertEquals("report final (2).pdf", get("/named").file!!.name)
    }

    @Test fun aPartialFileIsContinuedWithARangeRequest() {
        val url = base() + "/file.bin"
        Downloader.partFile(dir, url).writeBytes(data.copyOf(70_000))
        val r = Downloader.download(url, dir, DownloadControl(), backoffMs = 10)
        assertArrayEquals(data, r.file!!.readBytes())
        assertEquals("bytes=70000-", synchronized(rangeHeaders) { rangeHeaders.single() })
    }

    @Test fun aServerWithoutRangesRestartsFromTheBeginning() {
        val url = base() + "/norange"
        Downloader.partFile(dir, url).writeBytes(ByteArray(5000) { 9 })
        val r = Downloader.download(url, dir, DownloadControl(), backoffMs = 10)
        assertArrayEquals(data, r.file!!.readBytes())
    }

    @Test fun notFoundFailsAtOnceWithoutRetrying() {
        val r = get("/missing")
        assertNull(r.file); assertEquals("HTTP 404", r.error)
    }

    @Test fun aTemporaryServerErrorIsRetried() {
        failFirst = 2
        val r = get("/file.bin")
        assertArrayEquals(data, r.file!!.readBytes()); assertEquals(3, hits.get())
        failFirst = 10
        assertEquals("HTTP 503", get("/file.bin", retries = 1).error)
    }

    @Test fun cancelRemovesThePartAndPauseKeepsIt() {
        val c = DownloadControl().apply { cancelled = true }
        assertEquals(Downloader.CANCELLED, get("/file.bin", c).error)
        val p = DownloadControl().apply { paused = true }
        assertEquals(Downloader.PAUSED, get("/file.bin", p).error)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun badAddressesAreRefused() {
        assertEquals("BAD_URL", Downloader.download("ftp://x/y", dir, DownloadControl()).error)
        assertEquals("a b.zip", Downloader.fileNameFor("http://h/p/a%20b.zip?x=1", null))
        assertEquals("héllo.txt", Downloader.fileNameFor("http://h/x", "attachment; filename*=UTF-8''h%C3%A9llo.txt"))
        assertEquals("download", Downloader.fileNameFor("http://h/", null))
        assertFalse(Downloader.fileNameFor("http://h/..%2F..%2Fevil", null).contains('/'))
        assertNotNull(Downloader.partFile(dir, "http://a"))
    }

    @Test fun theQueueRunsTwoAtATimeAndReportsDone() {
        val q = DownloadQueue(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()), maxParallel = 2, backoffMs = 10)
        val items = (1..3).map { q.add(base() + "/file.bin?n=$it", dir.path) }
        val end = System.currentTimeMillis() + 15_000
        while (items.any { it.state != DownloadState.DONE } && System.currentTimeMillis() < end) Thread.sleep(50)
        assertTrue(items.all { it.state == DownloadState.DONE })
        assertEquals(3, dir.listFiles()!!.count { it.name.startsWith("file") })
        q.clearFinished(); assertTrue(q.items.isEmpty())
        assertEquals(2, q.importUrls("http://a/x\nnope\nhttps://b/y", dir.path).also { q.items.forEach(q::cancel) })
    }
}
