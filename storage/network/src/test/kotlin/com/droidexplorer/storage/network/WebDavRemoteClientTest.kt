package com.droidexplorer.storage.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.file.Files
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Talks to a small in-memory WebDAV server written for this test (a socket and a map), so the real protocol runs. */
class WebDavRemoteClientTest {
    private lateinit var server: ServerSocket
    private val store = LinkedHashMap<String, ByteArray?>() // path -> bytes, null = folder
    private var requireAuth: String? = null
    private val tmp = Files.createTempDirectory("de-dav").toFile()

    @Before fun setUp() {
        store["/dav"] = null
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) {
                val s = try { server.accept() } catch (e: IOException) { break }
                Thread { try { serve(s) } catch (_: Exception) { } finally { runCatching { s.close() } } }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
    }
    @After fun tearDown() { server.close(); tmp.deleteRecursively() }

    private fun client(user: String = "", pass: String = "", base: String = "/dav") =
        WebDavRemoteClient(false, "127.0.0.1", server.localPort, user, pass, base, tmp)

    private fun readLine(i: java.io.InputStream): String? {
        val b = StringBuilder()
        while (true) { val c = i.read(); if (c < 0) return if (b.isEmpty()) null else b.toString(); if (c == '\n'.code) return b.toString().trimEnd('\r'); b.append(c.toChar()) }
    }

    private fun serve(sock: Socket) {
        val input = sock.getInputStream().buffered(); val out = sock.getOutputStream()
        val request = readLine(input) ?: return
        val (method, rawPath) = request.split(" ").let { it[0] to it[1] }
        val headers = HashMap<String, String>()
        while (true) { val l = readLine(input) ?: break; if (l.isEmpty()) break; headers[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim() }
        val len = headers["content-length"]?.toInt() ?: 0
        val body = ByteArray(len).also { var n = 0; while (n < len) { val r = input.read(it, n, len - n); if (r < 0) break; n += r } }
        fun reply(code: String, data: ByteArray = ByteArray(0), type: String = "text/plain") {
            out.write("HTTP/1.1 $code\r\nContent-Length: ${data.size}\r\nContent-Type: $type\r\nConnection: close\r\n\r\n".toByteArray()); out.write(data); out.flush()
        }
        requireAuth?.let { if (headers["authorization"] != it) { reply("401 Unauthorized"); return } }
        val path = URLDecoder.decode(rawPath.substringBefore('?'), "UTF-8").trimEnd('/').ifEmpty { "/" }
        fun parentOf(p: String) = p.substringBeforeLast('/').ifEmpty { "/" }
        fun entry(p: String): String {
            val data = store[p]
            val href = p.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") } + if (data == null) "/" else ""
            val props = if (data == null) "<d:resourcetype><d:collection/></d:resourcetype>"
            else "<d:resourcetype/><d:getcontentlength>${data.size}</d:getcontentlength><d:getlastmodified>Tue, 08 Dec 2026 10:00:00 GMT</d:getlastmodified>"
            return "<d:response><d:href>$href</d:href><d:propstat><d:prop>$props</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
        }
        synchronized(store) {
            when (method) {
                "PROPFIND" -> {
                    if (!store.containsKey(path)) { reply("404 Not Found"); return }
                    val depth = headers["depth"] ?: "1"
                    val kids = if (depth == "0" || store[path] != null) emptyList() else store.keys.filter { it != path && parentOf(it) == path }
                    val xml = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">${entry(path)}${kids.joinToString("") { entry(it) }}</d:multistatus>"""
                    reply("207 Multi-Status", xml.toByteArray(), "application/xml")
                }
                "MKCOL" -> if (store.containsKey(path)) reply("405 Method Not Allowed") else if (!store.containsKey(parentOf(path))) reply("409 Conflict") else { store[path] = null; reply("201 Created") }
                "PUT" -> if (!store.containsKey(parentOf(path))) reply("409 Conflict") else { val existed = store.containsKey(path); store[path] = body; reply(if (existed) "204 No Content" else "201 Created") }
                "GET" -> store[path]?.let { reply("200 OK", it, "application/octet-stream") } ?: reply("404 Not Found")
                "DELETE" -> if (!store.containsKey(path)) reply("404 Not Found") else { store.keys.filter { it == path || it.startsWith("$path/") }.forEach { store.remove(it) }; reply("204 No Content") }
                "MOVE" -> {
                    val dest = URLDecoder.decode(java.net.URI(headers["destination"]!!).rawPath, "UTF-8").trimEnd('/')
                    if (!store.containsKey(path)) reply("404 Not Found") else {
                        val existed = store.containsKey(dest)
                        store.keys.filter { it == path || it.startsWith("$path/") }.toList().forEach { k -> val v = store.remove(k); store[dest + k.removePrefix(path)] = v }
                        reply(if (existed) "204 No Content" else "201 Created")
                    }
                }
                else -> reply("405 Method Not Allowed")
            }
        }
    }

    @Test fun listsFilesAndFoldersWithSizesAndOddNames() {
        store["/dav/docs"] = null; store["/dav/a b.txt"] = "hello".toByteArray(); store["/dav/ünï.txt"] = ByteArray(3)
        val list = client().list("/").associateBy { it.name }
        assertEquals(setOf("docs", "a b.txt", "ünï.txt"), list.keys)
        assertTrue(list.getValue("docs").isDirectory); assertEquals(5L, list.getValue("a b.txt").size)
        assertTrue(list.getValue("a b.txt").modifiedMillis > 0)
        store["/dav/docs/in.txt"] = ByteArray(1)
        assertEquals(listOf("in.txt"), client().list("/docs").map { it.name })
    }

    @Test fun statFindsFilesFoldersAndMissing() {
        store["/dav/f.txt"] = ByteArray(4); store["/dav/d"] = null
        val c = client()
        assertEquals(4L, c.stat("/f.txt")!!.size); assertTrue(c.stat("/d")!!.isDirectory); assertNull(c.stat("/nope")); assertTrue(c.stat("/")!!.isDirectory)
    }

    @Test fun writeReadRenameAndDeleteRoundTrip() {
        val c = client()
        val data = ByteArray(300_000) { (it * 7).toByte() }
        c.openWrite("/big file.bin").use { it.write(data) }
        c.openRead("/big file.bin").use { assertArrayEquals(data, it.readBytes()) }
        c.mkdir("/sub")
        c.rename("/big file.bin", "/sub/moved.bin")
        assertNull(c.stat("/big file.bin")); assertEquals(300_000L, c.stat("/sub/moved.bin")!!.size)
        c.delete("/sub/moved.bin"); c.delete("/sub")
        assertNull(c.stat("/sub")); assertEquals(0, tmp.listFiles()!!.size)
    }

    @Test fun overwritingAndErrorsAreReported() {
        val c = client()
        c.openWrite("/x.txt").use { it.write("one".toByteArray()) }
        c.openWrite("/x.txt").use { it.write("two!".toByteArray()) }
        assertEquals(4L, c.stat("/x.txt")!!.size)
        try { c.mkdir("/x.txt"); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("405")) }
        try { c.openRead("/missing"); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("404")) }
        try { c.openWrite("/no/such/dir.txt").use { it.write(1) }; fail() } catch (e: IOException) { assertTrue(e.message!!.contains("409")) }
        assertEquals(0, tmp.listFiles()!!.size)
    }

    @Test fun basicSignInIsSentAndWrongPasswordsAreRefused() {
        requireAuth = "Basic " + Base64.getEncoder().encodeToString("ann:secret".toByteArray())
        store["/dav/ok.txt"] = ByteArray(2)
        assertEquals(listOf("ok.txt"), client("ann", "secret").list("/").map { it.name })
        try { client("ann", "wrong").list("/"); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("denied")) }
        try { client().list("/"); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("denied")) }
    }

    @Test fun aServerAtTheRootNeedsNoBaseFolder() {
        store["/"] = null; store["/top.txt"] = ByteArray(1)
        assertEquals(setOf("top.txt", "dav"), client(base = "/").list("/").map { it.name }.toSet())
        assertFalse(client(base = "/").list("/").isEmpty()); assertNotNull(client(base = "/").stat("/top.txt"))
    }
}
