package com.droidexplorer.feature.files

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WifiServerTest {
    private lateinit var root: File
    private var server: WifiServer? = null

    @Before fun setUp() {
        root = Files.createTempDirectory("de-wifi").toFile()
        File(root, "docs").mkdirs()
        File(root, "docs/note.txt").writeText("hello")
        File(root, "a b.txt").writeText("space")
        File(root.parentFile, "outside-secret.txt").writeText("secret")
    }
    @After fun tearDown() { server?.stop(); root.deleteRecursively(); File(root.parentFile, "outside-secret.txt").delete() }

    private fun start(upload: Boolean): Int = WifiServer(root, upload).also { server = it }.start(0)
    private fun url(port: Int, path: String) = URL("http://127.0.0.1:$port/${server!!.token}$path")
    private fun get(port: Int, path: String): Pair<Int, String> {
        val c = url(port, path).openConnection() as HttpURLConnection
        val code = c.responseCode
        return code to (if (code < 400) c.inputStream else c.errorStream).readBytes().decodeToString()
    }
    private fun put(port: Int, path: String, body: String): Int {
        val c = url(port, path).openConnection() as HttpURLConnection
        c.requestMethod = "PUT"; c.doOutput = true
        c.outputStream.use { it.write(body.toByteArray()) }
        return c.responseCode
    }

    @Test fun listingAndDownloadWork() {
        val p = start(false)
        val (code, html) = get(p, "/")
        assertEquals(200, code)
        assertTrue(html.contains("docs") && html.contains("a b.txt") && html.contains("a%20b.txt"))
        assertEquals("hello", get(p, "/get/docs/note.txt").second)
        assertEquals("space", get(p, "/get/a%20b.txt").second)
        assertFalse(html.contains("Upload"))
    }

    @Test fun aWrongSecretIsRefused() {
        val p = start(false)
        val c = URL("http://127.0.0.1:$p/wrong/").openConnection() as HttpURLConnection
        assertEquals(404, c.responseCode)
    }

    @Test fun nothingOutsideTheFolderIsReachable() {
        val p = start(false)
        assertEquals(404, get(p, "/get/..%2Foutside-secret.txt").first)
        assertEquals(404, get(p, "/get/../outside-secret.txt").first)
    }

    @Test fun uploadsAreOffByDefault() {
        val p = start(false)
        assertEquals(403, put(p, "/put/new.txt", "x"))
        assertFalse(File(root, "new.txt").exists())
    }

    @Test fun uploadsSaveButNeverOverwrite() {
        val p = start(true)
        assertEquals(201, put(p, "/put/new.txt", "data"))
        assertEquals("data", File(root, "new.txt").readText())
        assertEquals(409, put(p, "/put/new.txt", "other"))
        assertEquals("data", File(root, "new.txt").readText())
        assertEquals(201, put(p, "/put/docs/in-folder.txt", "f"))
        assertTrue(File(root, "docs/in-folder.txt").exists())
        assertEquals(400, put(p, "/put/..%2Fescape.txt", "x"))
        assertTrue(root.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun tokensAreRandom() {
        assertTrue(WifiServer.newToken() != WifiServer.newToken())
    }
}
