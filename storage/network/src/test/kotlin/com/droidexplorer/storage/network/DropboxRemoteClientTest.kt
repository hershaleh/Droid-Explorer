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

/** A tiny Dropbox in memory: path-based folders and files, the calls the client makes, upload sessions and the token endpoint. */
private class FakeDropbox {
    val folders = linkedSetOf("")
    val files = linkedMapOf<String, ByteArray>()
    val sessions = HashMap<String, ByteArrayOutputStream>()
    var tokenCalls = 0
    var sessionStarts = 0
    var lastArg = ""
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val base get() = "http://127.0.0.1:${server.address.port}"

    private fun reply(ex: HttpExchange, code: Int, body: ByteArray) { ex.sendResponseHeaders(code, body.size.toLong()); ex.responseBody.use { it.write(body) } }
    private fun reply(ex: HttpExchange, code: Int, body: String) = reply(ex, code, body.toByteArray())
    private fun parent(p: String) = p.substringBeforeLast('/', "")
    private fun meta(p: String): String {
        val dir = p in folders
        return MiniJson.write(mapOf(".tag" to if (dir) "folder" else "file", "name" to p.substringAfterLast('/'), "size" to (files[p]?.size ?: 0), "server_modified" to "2024-01-02T03:04:05Z"))
    }
    private fun notFound(ex: HttpExchange) = reply(ex, 409, """{"error_summary":"path/not_found/.."}""")

    init {
        server.createContext("/token") { ex -> tokenCalls++; ex.requestBody.readBytes(); reply(ex, 200, """{"access_token":"AT$tokenCalls","expires_in":3600}""") }
        server.createContext("/2/") { ex ->
            val ep = ex.requestURI.path.removePrefix("/2/")
            val body = ex.requestBody.readBytes()
            lastArg = ex.requestHeaders.getFirst("Dropbox-API-Arg").orEmpty()
            val arg = if (lastArg.isNotEmpty()) MiniJson.obj(MiniJson.parse(lastArg)) else emptyMap()
            val m = if (body.isNotEmpty() && lastArg.isEmpty()) MiniJson.obj(MiniJson.parse(String(body))) else emptyMap()
            when (ep) {
                "files/list_folder" -> {
                    val p = m["path"] as String
                    if (p !in folders) return@createContext notFound(ex)
                    val kids = (folders + files.keys).filter { it.isNotEmpty() && parent(it) == p }
                    // two pages, to prove "continue" is followed
                    reply(ex, 200, """{"entries":[${kids.take(1).joinToString(",") { meta(it) }}],"has_more":${kids.size > 1},"cursor":"c:${p}"}""")
                }
                "files/list_folder/continue" -> {
                    val p = (m["cursor"] as String).removePrefix("c:")
                    val kids = (folders + files.keys).filter { it.isNotEmpty() && parent(it) == p }
                    reply(ex, 200, """{"entries":[${kids.drop(1).joinToString(",") { meta(it) }}],"has_more":false}""")
                }
                "files/get_metadata" -> { val p = m["path"] as String; if (p in folders || p in files) reply(ex, 200, meta(p)) else notFound(ex) }
                "files/create_folder_v2" -> { folders += m["path"] as String; reply(ex, 200, "{}") }
                "files/move_v2" -> {
                    val f = m["from_path"] as String; val t = m["to_path"] as String
                    files.remove(f)?.let { files[t] = it }
                    if (folders.remove(f)) folders += t
                    reply(ex, 200, "{}")
                }
                "files/delete_v2" -> { val p = m["path"] as String; files.remove(p); folders.remove(p); reply(ex, 200, "{}") }
                "files/download" -> { val d = files[arg["path"] as String]; if (d == null) notFound(ex) else reply(ex, 200, d) }
                "files/upload" -> { files[arg["path"] as String] = body; reply(ex, 200, "{}") }
                "files/upload_session/start" -> { sessionStarts++; sessions["s1"] = ByteArrayOutputStream().also { it.write(body) }; reply(ex, 200, """{"session_id":"s1"}""") }
                "files/upload_session/append_v2" -> { sessions.getValue("s1").write(body); reply(ex, 200, "{}") }
                "files/upload_session/finish" -> {
                    val commit = MiniJson.obj(arg["commit"]); sessions.getValue("s1").write(body)
                    files[commit["path"] as String] = sessions.getValue("s1").toByteArray(); reply(ex, 200, "{}")
                }
                else -> reply(ex, 404, "{}")
            }
        }
        server.start()
    }
    fun stop() = server.stop(0)
}

class DropboxRemoteClientTest {
    private lateinit var fake: FakeDropbox
    private lateinit var client: DropboxRemoteClient

    @Before fun setUp() {
        fake = FakeDropbox()
        val auth = GoogleOAuth("cid", "", "x", fake.base + "/token", scope = "", provider = "Dropbox")
        client = DropboxRemoteClient(auth, "RT", fake.base, fake.base, chunkBytes = 10)
    }
    @After fun tearDown() { client.close(); fake.stop() }

    @Test fun foldersAreCreatedListedStatedRenamedAndDeleted() {
        client.mkdir("/docs")
        client.mkdir("/docs/sub")
        client.openWrite("/docs/a.txt").use { it.write("hello".toByteArray()) }
        val names = client.list("/docs").map { it.name }.toSet()
        assertEquals(setOf("sub", "a.txt"), names)
        assertTrue(client.stat("/docs/sub")!!.isDirectory)
        assertEquals(5L, client.stat("/docs/a.txt")!!.size)
        assertNull(client.stat("/docs/none"))
        assertEquals(true, client.stat("/")!!.isDirectory)
        client.rename("/docs/a.txt", "/docs/b.txt")
        assertNotNull(client.stat("/docs/b.txt")); assertNull(client.stat("/docs/a.txt"))
        client.delete("/docs/b.txt")
        assertNull(client.stat("/docs/b.txt"))
    }

    @Test fun smallAndBigFilesRoundTrip() {
        client.openWrite("/s.bin").use { it.write(ByteArray(7) { it.toByte() }) }
        assertEquals(0, fake.sessionStarts)
        val big = ByteArray(35) { (it * 3).toByte() }
        client.openWrite("/big.bin").use { it.write(big) }
        assertEquals(1, fake.sessionStarts)
        assertTrue(big.contentEquals(client.openRead("/big.bin").use { it.readBytes() }))
        assertTrue(ByteArray(7) { it.toByte() }.contentEquals(client.openRead("/s.bin").use { it.readBytes() }))
    }

    @Test fun namesWithHebrewAreSentSafelyInTheHeader() {
        client.openWrite("/שלום.txt").use { it.write("x".toByteArray()) }
        assertTrue(fake.lastArg.all { it.code < 127 })
        assertTrue(fake.files.containsKey("/שלום.txt"))
    }

    @Test fun theTokenIsFetchedOnceAndReused() {
        client.mkdir("/a"); client.mkdir("/b")
        assertEquals(1, fake.tokenCalls)
    }
}
