package com.droidexplorer.storage.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A tiny OneDrive in memory: Graph paths like /me/drive/root:/a/b:/children, simple and session uploads, and the token endpoint. */
private class FakeOneDrive {
    val folders = linkedSetOf("")
    val files = linkedMapOf<String, ByteArray>()
    val upload = ByteArrayOutputStream()
    var uploadTarget = ""
    var sessions = 0
    var tokenCalls = 0
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val base get() = "http://127.0.0.1:${server.address.port}"

    private fun reply(ex: HttpExchange, code: Int, body: ByteArray) { ex.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong()); ex.responseBody.use { it.write(body) } }
    private fun reply(ex: HttpExchange, code: Int, body: String) = reply(ex, code, body.toByteArray())
    private fun parent(p: String) = p.substringBeforeLast('/', "")
    private fun meta(p: String): String {
        val dir = p in folders
        val m = mutableMapOf<String, Any?>("name" to p.substringAfterLast('/'), "size" to (files[p]?.size ?: 0), "lastModifiedDateTime" to "2024-01-02T03:04:05Z")
        if (dir) m["folder"] = mapOf("childCount" to 0)
        return MiniJson.write(m)
    }

    init {
        server.createContext("/token") { ex -> tokenCalls++; ex.requestBody.readBytes(); reply(ex, 200, """{"access_token":"AT$tokenCalls","refresh_token":"RT2","expires_in":3600}""") }
        server.createContext("/up") { ex ->
            val range = ex.requestHeaders.getFirst("Content-Range")
            upload.write(ex.requestBody.readBytes())
            val total = range.substringAfter('/').toInt()
            if (upload.size() >= total) files[uploadTarget] = upload.toByteArray()
            reply(ex, 200, "{}")
        }
        server.createContext("/me/drive/") { ex ->
            val raw = ex.requestURI.path.removePrefix("/me/drive/")
            val body = ex.requestBody.readBytes()
            val method = ex.requestMethod
            // forms: "root", "root/children", "root:/a/b:", "root:/a/b:/children", "root:/a/b:/content", "root:/a/b:/createUploadSession"
            val path: String; val tail: String
            if (raw.startsWith("root:")) { val rest = raw.removePrefix("root:"); path = rest.substringBeforeLast(':').trimEnd('/'); tail = rest.substringAfterLast(':').trimStart('/') }
            else { path = ""; tail = raw.removePrefix("root").trimStart('/') }
            if (path !in folders && path !in files && !(method == "PUT" && tail == "content") && !(method == "POST" && tail == "createUploadSession")) return@createContext reply(ex, 404, """{"error":{"message":"nope"}}""")
            when {
                method == "GET" && tail == "children" -> {
                    val kids = (folders + files.keys).filter { it.isNotEmpty() && parent(it) == path }
                    // two pages through @odata.nextLink
                    if (ex.requestURI.rawQuery?.contains("page2") == true) reply(ex, 200, """{"value":[${kids.drop(1).joinToString(",") { meta(it) }}]}""")
                    else reply(ex, 200, """{"value":[${kids.take(1).joinToString(",") { meta(it) }}]${if (kids.size > 1) ""","@odata.nextLink":"$base/me/drive/${raw.replace(" ", "%20")}?page2=1"""" else ""}}""")
                }
                method == "GET" && tail == "content" -> reply(ex, 200, files.getValue(path))
                method == "GET" -> reply(ex, 200, meta(path))
                method == "POST" && tail == "children" -> { val m = MiniJson.obj(MiniJson.parse(String(body))); folders += path + "/" + m["name"]; reply(ex, 201, "{}") }
                method == "PUT" && tail == "content" -> { files[path] = body; reply(ex, 201, "{}") }
                method == "POST" && tail == "createUploadSession" -> { sessions++; uploadTarget = path; upload.reset(); reply(ex, 200, """{"uploadUrl":"$base/up/1"}""") }
                method == "PATCH" -> {
                    val m = MiniJson.obj(MiniJson.parse(String(body)))
                    if (m["name"] != null) {
                        val ref = MiniJson.obj(m["parentReference"])["path"] as String
                        val dir = ref.removePrefix("/drive/root").removePrefix(":")
                        val to = (if (dir == "/") "" else dir) + "/" + m["name"]
                        files.remove(path)?.let { files[to] = it }
                        if (folders.remove(path)) folders += to
                    }
                    reply(ex, 200, "{}")
                }
                method == "DELETE" -> { files.remove(path); folders.remove(path); reply(ex, 204, "") }
                else -> reply(ex, 400, "{}")
            }
        }
        server.start()
    }
    fun stop() = server.stop(0)
}

class OneDriveRemoteClientTest {
    private lateinit var fake: FakeOneDrive
    private lateinit var client: OneDriveRemoteClient

    @Before fun setUp() {
        fake = FakeOneDrive()
        val auth = GoogleOAuth("cid", "", "x", fake.base + "/token", scope = "", provider = "OneDrive")
        client = OneDriveRemoteClient(auth, "RT", fake.base, simpleLimit = 10, chunkBytes = 12)
    }
    @After fun tearDown() { client.close(); fake.stop() }

    @Test fun foldersAreCreatedListedStatedRenamedAndDeleted() {
        client.mkdir("/docs")
        client.mkdir("/docs/sub")
        client.openWrite("/docs/a.txt").use { it.write("hello".toByteArray()) }
        assertEquals(setOf("sub", "a.txt"), client.list("/docs").map { it.name }.toSet())
        assertEquals(setOf("docs"), client.list("/").map { it.name }.toSet())
        assertTrue(client.stat("/docs/sub")!!.isDirectory)
        assertEquals(5L, client.stat("/docs/a.txt")!!.size)
        assertNull(client.stat("/docs/none"))
        client.rename("/docs/a.txt", "/docs/sub/b.txt")
        assertNotNull(client.stat("/docs/sub/b.txt")); assertNull(client.stat("/docs/a.txt"))
        client.delete("/docs/sub/b.txt")
        assertNull(client.stat("/docs/sub/b.txt"))
    }

    @Test fun smallFilesGoDirectAndBigFilesInPieces() {
        client.openWrite("/s.bin").use { it.write(ByteArray(7) { it.toByte() }) }
        assertEquals(0, fake.sessions)
        val big = ByteArray(40) { (it * 5).toByte() }
        client.openWrite("/big.bin").use { it.write(big) }
        assertEquals(1, fake.sessions)
        assertTrue(big.contentEquals(client.openRead("/big.bin").use { it.readBytes() }))
    }

    @Test fun spacesInNamesWork() {
        client.mkdir("/my docs")
        client.openWrite("/my docs/a b.txt").use { it.write("x".toByteArray()) }
        assertEquals(1L, client.stat("/my docs/a b.txt")!!.size)
    }

    @Test fun theTokenIsFetchedOnceAndReused() {
        client.mkdir("/a"); client.mkdir("/b")
        assertEquals(1, fake.tokenCalls)
    }
}
