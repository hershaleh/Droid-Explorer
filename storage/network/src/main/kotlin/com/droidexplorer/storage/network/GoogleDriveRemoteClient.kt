package com.droidexplorer.storage.network

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Google Drive through its REST API. Drive has ids, not paths, so each path is looked up folder by folder (and
 * remembered). "/" is "My Drive". Deleting moves to Drive's own trash. Google Docs/Sheets have no file content and
 * show as empty files. Uploads go to a temporary file first and are sent when the stream is closed.
 */
class GoogleDriveRemoteClient(
    private val auth: GoogleOAuth,
    private val refreshToken: String,
    private val apiBase: String = "https://www.googleapis.com",
    private val tempDir: File = File(System.getProperty("java.io.tmpdir") ?: "."),
) : RemoteClient {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
    private var accessToken = ""
    private var tokenExpires = 0L
    private val ids = HashMap<String, String>().apply { put("/", "root") }

    companion object { const val FOLDER = "application/vnd.google-apps.folder" }

    @Synchronized
    private fun token(): String {
        if (accessToken.isEmpty() || System.currentTimeMillis() > tokenExpires) {
            val t = auth.refresh(refreshToken)
            accessToken = t.accessToken
            tokenExpires = System.currentTimeMillis() + (t.expiresInSeconds - 60).coerceAtLeast(30) * 1000
        }
        return accessToken
    }

    private fun builder(url: String) = Request.Builder().url(url).header("Authorization", "Bearer " + token()).header("User-Agent", "DroidExplorer")

    private fun send(req: Request, what: String): Response {
        val r = http.newCall(req).execute()
        if (r.isSuccessful) return r
        val code = r.code
        val text = r.body?.string().orEmpty()
        r.close()
        val msg = runCatching { MiniJson.obj(MiniJson.obj(MiniJson.parse(text))["error"])["message"] as? String }.getOrNull()
        throw IOException(if (code == 401 || code == 403) "Access denied ($what)${msg?.let { ": $it" } ?: ""}" else "Google Drive error $code ($what)${msg?.let { ": $it" } ?: ""}")
    }

    private fun json(req: Request, what: String): Map<String, Any?> =
        send(req, what).use { MiniJson.obj(MiniJson.parse(it.body!!.string())) }

    private fun q(s: String) = s.replace("\\", "\\\\").replace("'", "\\'")

    private fun entry(f: Map<String, Any?>): RemoteEntry {
        val dir = f["mimeType"] == FOLDER
        return RemoteEntry(
            name = f["name"] as? String ?: "",
            isDirectory = dir,
            size = if (dir) 0 else (f["size"] as? String)?.toLongOrNull() ?: (f["size"] as? Number)?.toLong() ?: 0L,
            modifiedMillis = (f["modifiedTime"] as? String)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
        )
    }

    private val fields = "id,name,mimeType,size,modifiedTime"

    private fun children(parentId: String, extra: String = ""): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        var page: String? = null
        do {
            val url = "$apiBase/drive/v3/files".toHttpUrl().newBuilder()
                .addQueryParameter("q", "'${q(parentId)}' in parents and trashed = false$extra")
                .addQueryParameter("fields", "nextPageToken,files($fields)")
                .addQueryParameter("pageSize", "1000")
                .apply { page?.let { addQueryParameter("pageToken", it) } }
                .build().toString()
            val r = json(builder(url).get().build(), "list")
            out += MiniJson.list(r["files"]).map { MiniJson.obj(it) }
            page = r["nextPageToken"] as? String
        } while (page != null)
        return out
    }

    private fun idOf(path: String): String? {
        val clean = "/" + path.split('/').filter { it.isNotEmpty() }.joinToString("/")
        ids[clean]?.let { return it }
        val parent = idOf(NetPath.parent(clean)) ?: return null
        val found = children(parent, " and name = '${q(NetPath.name(clean))}'").firstOrNull() ?: return null
        val id = found["id"] as String
        ids[clean] = id
        return id
    }

    private fun need(path: String) = idOf(path) ?: throw IOException("Not found: $path")

    private fun forget(path: String) {
        val clean = "/" + path.split('/').filter { it.isNotEmpty() }.joinToString("/")
        ids.keys.removeAll { it == clean || it.startsWith("$clean/") }
    }

    override fun list(path: String): List<RemoteEntry> {
        val id = need(path)
        return children(id).map { f -> entry(f).also { e -> ids[NetPath.child(if (path.trim('/').isEmpty()) "/" else "/" + path.trim('/'), e.name)] = f["id"] as String } }
    }

    override fun stat(path: String): RemoteEntry? {
        if (path.trim('/').isEmpty()) return RemoteEntry("", true, 0, 0)
        val id = idOf(path) ?: return null
        return entry(json(builder("$apiBase/drive/v3/files/$id?fields=$fields").get().build(), "stat"))
    }

    override fun mkdir(path: String) {
        val parent = need(NetPath.parent("/" + path.trim('/')))
        val body = MiniJson.write(mapOf("name" to NetPath.name(path), "mimeType" to FOLDER, "parents" to listOf(parent)))
        val r = json(builder("$apiBase/drive/v3/files?fields=id").post(body.toRequestBody("application/json".toMediaType())).build(), "mkdir")
        ids["/" + path.trim('/')] = r["id"] as String
    }

    override fun rename(from: String, to: String) {
        val clean = "/" + from.trim('/')
        val id = need(clean)
        val oldParent = need(NetPath.parent(clean))
        val newParent = need(NetPath.parent("/" + to.trim('/')))
        val url = "$apiBase/drive/v3/files/$id".toHttpUrl().newBuilder().addQueryParameter("fields", "id")
            .apply { if (oldParent != newParent) { addQueryParameter("addParents", newParent); addQueryParameter("removeParents", oldParent) } }.build().toString()
        json(builder(url).patch(MiniJson.write(mapOf("name" to NetPath.name(to))).toRequestBody("application/json".toMediaType())).build(), "rename")
        forget(clean)
    }

    /** Moves to the Drive trash (it can be restored there for 30 days). */
    override fun delete(path: String) {
        val id = need(path)
        json(builder("$apiBase/drive/v3/files/$id?fields=id").patch(MiniJson.write(mapOf("trashed" to true)).toRequestBody("application/json".toMediaType())).build(), "delete")
        forget(path)
    }

    override fun openRead(path: String): InputStream {
        val id = need(path)
        val r = send(builder("$apiBase/drive/v3/files/$id?alt=media").get().build(), "read")
        val body = r.body!!.byteStream()
        return object : InputStream() {
            override fun read() = body.read()
            override fun read(b: ByteArray, off: Int, len: Int) = body.read(b, off, len)
            override fun available() = body.available()
            override fun close() { body.close(); r.close() }
        }
    }

    override fun openWrite(path: String): OutputStream {
        val clean = "/" + path.trim('/')
        val tmp = File.createTempFile("gdrive-", ".upload", tempDir)
        return object : FileOutputStream(tmp) {
            private var closed = false
            override fun close() {
                if (closed) return
                closed = true
                super.close()
                try {
                    var id = idOf(clean)
                    if (id == null) {
                        val parent = need(NetPath.parent(clean))
                        val body = MiniJson.write(mapOf("name" to NetPath.name(clean), "parents" to listOf(parent)))
                        id = json(builder("$apiBase/drive/v3/files?fields=id").post(body.toRequestBody("application/json".toMediaType())).build(), "create")["id"] as String
                        ids[clean] = id
                    }
                    json(builder("$apiBase/upload/drive/v3/files/$id?uploadType=media&fields=id")
                        .patch(tmp.asRequestBody("application/octet-stream".toMediaType())).build(), "write")
                } finally { tmp.delete() }
            }
        }
    }

    override fun setModified(path: String, millis: Long) {
        val id = idOf(path) ?: return
        runCatching {
            json(builder("$apiBase/drive/v3/files/$id?fields=id").patch(MiniJson.write(mapOf("modifiedTime" to Instant.ofEpochMilli(millis).toString())).toRequestBody("application/json".toMediaType())).build(), "time")
        }
    }

    override fun close() { http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
}
