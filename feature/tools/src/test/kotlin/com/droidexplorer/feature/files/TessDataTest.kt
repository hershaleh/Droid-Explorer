package com.droidexplorer.feature.files

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TessDataTest {
    private lateinit var server: HttpServer
    private lateinit var dir: File
    private var hits = 0
    private val oldBase = TessData.baseUrl

    @Before fun setUp() {
        dir = File.createTempFile("tess", "").also { it.delete(); it.mkdirs() }
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            hits++
            val name = ex.requestURI.path.removePrefix("/")
            if (name == "xxx.traineddata") { ex.sendResponseHeaders(404, -1); ex.close(); return@createContext }
            val body = ByteArray(150_000) { 7 }
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        server.start()
        TessData.baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After fun tearDown() { server.stop(0); TessData.baseUrl = oldBase; dir.deleteRecursively() }

    @Test fun missingFilesAreDownloadedOnceAndKept() {
        assertEquals(listOf("heb", "eng"), TessData.missing(dir, listOf("heb", "eng")))
        TessData.ensure(dir, listOf("heb", "eng"))
        assertTrue(TessData.file(dir, "heb").isFile)
        assertEquals(emptyList<String>(), TessData.missing(dir, listOf("heb", "eng")))
        val before = hits
        TessData.ensure(dir, listOf("heb", "eng"))
        assertEquals(before, hits)
    }

    @Test fun aFailedDownloadLeavesNothingBehind() {
        val r = runCatching { TessData.ensure(dir, listOf("xxx")) }
        assertTrue(r.isFailure)
        assertFalse(TessData.file(dir, "xxx").exists())
        assertFalse(File(TessData.file(dir, "xxx").path + ".part").exists())
    }
}
