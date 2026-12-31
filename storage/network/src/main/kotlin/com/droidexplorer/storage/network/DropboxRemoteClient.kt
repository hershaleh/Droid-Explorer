package com.droidexplorer.storage.network

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Dropbox through its HTTP API, which works with plain paths ("" is the root). Deleting goes to Dropbox's own
 * deleted-files list. Uploads go to a temporary file first; big files are sent in pieces in an upload session.
 */
class DropboxRemoteClient(
    private val auth: GoogleOAuth,
    private val refreshToken: String,
    private val apiBase: String = "https://api.dropboxapi.com",
    private val contentBase: String = "https://content.dropboxapi.com",
    private val tempDir: File = File(System.getProperty("java.io.tmpdir") ?: "."),
    private val chunkBytes: Int = 8 * 1024 * 1024,
) : RemoteClient {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
    private var accessToken = ""
    private var tokenExpires = 0L
    private val jsonType = "application/json".toMediaType()

    @Synchronized
    private fun token(): String {
        if (accessToken.isEmpty() || System.currentTimeMillis() > tokenExpires) {
            val t = auth.refresh(refreshToken)
            accessToken = t.accessToken
            tokenExpires = System.currentTimeMillis() + (t.expiresInSeconds - 60).coerceAtLeast(30) * 1000
        }
        return accessToken
    }

    private fun p(path: String): String = cleanPath(path).let { if (it == "/") "" else it }

    /** Dropbox wants non-ASCII characters in the "Dropbox-API-Arg" header written as \uXXXX. */
    private fun headerJson(m: Map<String, Any?>): String = buildString {
        for (ch in MiniJson.write(m)) if (ch.code > 126) append("\\u%04x".format(ch.code)) else append(ch)
    }

    private fun send(req: Request, what: String): Response {
        val r = http.newCall(req).execute()
        if (r.isSuccessful) return r
        val code = r.code
        val text = r.body?.string().orEmpty()
        r.close()
        val msg = runCatching { MiniJson.obj(MiniJson.parse(text))["error_summary"] as? String }.getOrNull()
        throw failure("Dropbox", code, what, msg)
    }

    private fun rpc(endpoint: String, body: Map<String, Any?>, what: String): Map<String, Any?> =
        send(Request.Builder().url("$apiBase/2/$endpoint").header("Authorization", "Bearer " + token()).header("User-Agent", "DroidExplorer")
            .post(MiniJson.write(body).toRequestBody(jsonType)).build(), what).use { MiniJson.obj(MiniJson.parse(it.body!!.string())) }

    private fun entry(m: Map<String, Any?>): RemoteEntry {
        val dir = m[".tag"] == "folder"
        return RemoteEntry(
            name = m["name"] as? String ?: "",
            isDirectory = dir,
            size = if (dir) 0 else (m["size"] as? Number)?.toLong() ?: 0L,
            modifiedMillis = (m["server_modified"] as? String)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
        )
    }

    override fun list(path: String): List<RemoteEntry> {
        val out = ArrayList<RemoteEntry>()
        var r = rpc("files/list_folder", mapOf("path" to p(path), "limit" to 2000), "list")
        while (true) {
            out += MiniJson.list(r["entries"]).map { entry(MiniJson.obj(it)) }
            if (r["has_more"] != true) break
            r = rpc("files/list_folder/continue", mapOf("cursor" to r["cursor"]), "list")
        }
        return out
    }

    override fun stat(path: String): RemoteEntry? {
        if (p(path).isEmpty()) return RemoteEntry("", true, 0, 0)
        return try { entry(rpc("files/get_metadata", mapOf("path" to p(path)), "stat")) }
        catch (e: IOException) { if (e.message?.contains("not_found") == true) null else throw e }
    }

    override fun mkdir(path: String) { rpc("files/create_folder_v2", mapOf("path" to p(path)), "mkdir") }
    override fun rename(from: String, to: String) { rpc("files/move_v2", mapOf("from_path" to p(from), "to_path" to p(to)), "rename") }
    override fun delete(path: String) { rpc("files/delete_v2", mapOf("path" to p(path)), "delete") }

    override fun openRead(path: String): InputStream =
        send(Request.Builder().url("$contentBase/2/files/download").header("Authorization", "Bearer " + token()).header("User-Agent", "DroidExplorer")
            .header("Dropbox-API-Arg", headerJson(mapOf("path" to p(path)))).post("".toRequestBody()).build(), "read").asInput()

    private fun content(endpoint: String, arg: Map<String, Any?>, bytes: ByteArray, what: String): Map<String, Any?> =
        send(Request.Builder().url("$contentBase/2/$endpoint").header("Authorization", "Bearer " + token()).header("User-Agent", "DroidExplorer")
            .header("Dropbox-API-Arg", headerJson(arg)).post(bytes.toRequestBody("application/octet-stream".toMediaType())).build(), what)
            .use { r -> r.body!!.string().takeIf { it.isNotBlank() }?.let { MiniJson.obj(MiniJson.parse(it)) } ?: emptyMap() }

    override fun openWrite(path: String): OutputStream {
        val target = p(path)
        return UploadStream(File.createTempFile("dropbox-", ".upload", tempDir)) { f ->
            val commit = mapOf("path" to target, "mode" to "overwrite", "mute" to true)
            if (f.length() <= chunkBytes) {
                content("files/upload", commit, f.readBytes(), "write")
            } else {
                f.inputStream().use { input ->
                    val buf = ByteArray(chunkBytes)
                    var n = input.readNBytes(buf, 0, buf.size)
                    val session = content("files/upload_session/start", mapOf("close" to false), buf.copyOf(n), "write")["session_id"] as? String
                        ?: throw IOException("Dropbox error (write): no session")
                    var sent = n.toLong()
                    while (true) {
                        n = input.readNBytes(buf, 0, buf.size)
                        val cursor = mapOf("session_id" to session, "offset" to sent)
                        if (sent + n >= f.length()) {
                            content("files/upload_session/finish", mapOf("cursor" to cursor, "commit" to commit), buf.copyOf(n), "write")
                            break
                        }
                        content("files/upload_session/append_v2", mapOf("cursor" to cursor, "close" to false), buf.copyOf(n), "write")
                        sent += n
                    }
                }
            }
        }
    }

    override fun close() { http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
}
