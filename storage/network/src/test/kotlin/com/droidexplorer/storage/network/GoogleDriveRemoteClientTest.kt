package com.droidexplorer.storage.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** A very small Google Drive in memory: folders and files with ids, the query forms the client uses, and the token endpoint. */
private class FakeDrive {
    class Node(val id: String, var name: String, var parent: String?, val folder: Boolean, var data: ByteArray = ByteArray(0), var trashed: Boolean = false)
    val nodes = linkedMapOf("root" to Node("root", "", null, true))
    var next = 1
    var tokenCalls = 0
    var lastAuth = ""
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val base get() = "http://127.0.0.1:${server.address.port}"

    private fun query(ex: HttpExchange): Map<String, String> =
        (ex.requestURI.rawQuery ?: "").split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    private fun reply(ex: HttpExchange, code: Int, body: String) {
        val b = body.toByteArray(); ex.sendResponseHeaders(code, b.size.toLong()); ex.responseBody.use { it.write(b) }
    }

    private fun json(n: Node) = MiniJson.write(mapOf("id" to n.id, "name" to n.name,
        "mimeType" to if (n.folder) GoogleDriveRemoteClient.FOLDER else "text/plain", "size" to n.data.size.toString(), "modifiedTime" to "2024-01-02T03:04:05.000Z"))

    init {
        server.createContext("/token") { ex ->
            tokenCalls++
            ex.requestBody.readBytes()
            reply(ex, 200, """{"access_token":"AT$tokenCalls","expires_in":3600}""")
        }
        server.createContext("/") { ex ->
            lastAuth = ex.requestHeaders.getFirst("Authorization").orEmpty()
            val path = ex.requestURI.path
            val q = query(ex)
            val method = ex.requestMethod
            val body = ex.requestBody.readBytes()
            val id = path.substringAfterLast('/')
            when {
                path == "/drive/v3/files" && method == "GET" -> {
                    val parent = Regex("'(.*?)' in parents").find(q["q"]!!)!!.groupValues[1]
                    val name = Regex("name = '(.*)'").find(q["q"]!!)?.groupValues?.get(1)?.replace("\\'", "'")
                    val files = nodes.values.filter { it.parent == parent && !it.trashed && (name == null || it.name == name) }
                    reply(ex, 200, """{"files":[${files.joinToString(",") { json(it) }}]}""")
                }
                path == "/drive/v3/files" && method == "POST" -> {
                    val m = MiniJson.obj(MiniJson.parse(String(body)))
                    val n = Node("id${next++}", m["name"] as String, MiniJson.list(m["parents"]).first() as String, m["mimeType"] == GoogleDriveRemoteClient.FOLDER)
                    nodes[n.id] = n
                    reply(ex, 200, json(n))
                }
                path.startsWith("/upload/drive/v3/files/") && method == "PATCH" -> { nodes[id]!!.data = body; reply(ex, 200, json(nodes[id]!!)) }
                path.startsWith("/drive/v3/files/") && method == "GET" ->
                    if (q["alt"] == "media") { val n = nodes[id]!!; ex.sendResponseHeaders(200, n.data.size.toLong()); ex.responseBody.use { it.write(n.data) } }
                    else reply(ex, 200, json(nodes[id]!!))
                path.startsWith("/drive/v3/files/") && method == "PATCH" -> {
                    val n = nodes[id]!!
                    val m = MiniJson.obj(MiniJson.parse(String(body)))
                    (m["name"] as? String)?.let { n.name = it }
                    if (m["trashed"] == true) n.trashed = true
                    q["addParents"]?.let { n.parent = it }
                    reply(ex, 200, json(n))
                }
                else -> reply(ex, 404, """{"error":{"message":"nope"}}""")
            }
        }
        server.start()
    }
}

class GoogleDriveRemoteClientTest {
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(60)
    private lateinit var fake: FakeDrive
    private lateinit var client: GoogleDriveRemoteClient

    @Before fun setUp() {
        fake = FakeDrive()
        val auth = GoogleOAuth("cid", "secret", tokenEndpoint = fake.base + "/token")
        client = GoogleDriveRemoteClient(auth, "refresh", apiBase = fake.base)
    }

    @After fun tearDown() { client.close(); fake.server.stop(0) }

    private fun write(path: String, text: String) = client.openWrite(path).use { it.write(text.toByteArray()) }
    private fun read(path: String) = client.openRead(path).use { String(it.readBytes()) }

    @Test fun filesAndFoldersRoundTrip() {
        client.mkdir("/Docs")
        write("/Docs/a.txt", "hello drive")
        assertEquals(listOf("Docs"), client.list("/").map { it.name })
        val e = client.list("/Docs").single()
        assertEquals("a.txt", e.name); assertEquals(11L, e.size); assertTrue(e.modifiedMillis > 0)
        assertEquals("hello drive", read("/Docs/a.txt"))
        write("/Docs/a.txt", "changed")
        assertEquals("changed", read("/Docs/a.txt"))
        assertEquals(1, client.list("/Docs").size)
    }

    @Test fun statTellsFilesFoldersAndMissingApart() {
        client.mkdir("/F"); write("/F/x.bin", "123")
        assertTrue(client.stat("/F")!!.isDirectory)
        assertEquals(3L, client.stat("/F/x.bin")!!.size)
        assertNull(client.stat("/F/none"))
        assertNotNull(client.stat("/"))
    }

    @Test fun renameMoveAndTrash() {
        client.mkdir("/A"); client.mkdir("/B"); write("/A/f.txt", "x")
        client.rename("/A/f.txt", "/A/g.txt")
        assertEquals("g.txt", client.list("/A").single().name)
        client.rename("/A/g.txt", "/B/g.txt")
        assertTrue(client.list("/A").isEmpty())
        assertEquals("x", read("/B/g.txt"))
        client.delete("/B/g.txt")
        assertNull(client.stat("/B/g.txt"))
        assertTrue(fake.nodes.values.any { it.name == "g.txt" && it.trashed })
    }

    @Test fun namesWithQuotesWork() {
        write("/it's.txt", "q")
        assertEquals("q", read("/it's.txt"))
    }

    @Test fun theTokenIsRefreshedOnceAndSentAsBearer() {
        write("/a", "1"); read("/a"); client.list("/")
        assertEquals(1, fake.tokenCalls)
        assertEquals("Bearer AT1", fake.lastAuth)
    }

    @Test fun readingAMissingFileFails() {
        try { client.openRead("/nope").close(); fail() } catch (e: java.io.IOException) { assertTrue(e.message!!.contains("Not found")) }
    }
}
