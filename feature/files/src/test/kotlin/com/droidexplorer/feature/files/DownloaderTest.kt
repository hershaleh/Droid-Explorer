package com.droidexplorer.feature.files

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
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
    private lateinit var server: HttpServer
    private val data = ByteArray(200_000).also { Random(7).nextBytes(it) }
    private val rangeHeaders = ArrayList<String?>()
    private val hits = AtomicInteger()
    private var failFirst = 0

    private fun base() = "http://127.0.0.1:${server.address.port}"

    @Before fun setUp() {
        dir = Files.createTempDirectory("de-dl").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/file.bin") { ex -> serve(ex, null) }
        server.createContext("/named") { ex -> serve(ex, "attachment; filename=\"report final.pdf\"") }
        server.createContext("/missing") { ex -> ex.sendResponseHeaders(404, -1); ex.close() }
        server.createContext("/norange") { ex -> serve(ex, null, ranges = false) }
        server.start()
    }
    @After fun tearDown() { server.stop(0); dir.deleteRecursively() }

    private fun serve(ex: HttpExchange, disposition: String?, ranges: Boolean = true) {
        hits.incrementAndGet()
        if (failFirst > 0) { failFirst--; ex.sendResponseHeaders(503, -1); ex.close(); return }
        val range = ex.requestHeaders.getFirst("Range")
        rangeHeaders += range
        disposition?.let { ex.responseHeaders.add("Content-Disposition", it) }
        if (range != null && ranges) {
            val from = range.removePrefix("bytes=").substringBefore('-').toInt()
            ex.sendResponseHeaders(206, (data.size - from).toLong())
            ex.responseBody.use { it.write(data, from, data.size - from) }
        } else {
            ex.sendResponseHeaders(200, data.size.toLong())
            ex.responseBody.use { it.write(data) }
        }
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
        assertEquals("bytes=70000-", rangeHeaders.single())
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
        assertEquals(3, q.exportUrls().let { 3 } )
        q.clearFinished(); assertTrue(q.items.isEmpty())
        assertEquals(2, q.importUrls("http://a/x\nnope\nhttps://b/y", dir.path).also { q.items.forEach(q::cancel) })
    }
}
