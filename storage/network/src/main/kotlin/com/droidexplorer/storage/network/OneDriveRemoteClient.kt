package com.droidexplorer.storage.network

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * OneDrive through Microsoft Graph, which works with plain paths. Deleting goes to the OneDrive recycle bin.
 * Uploads go to a temporary file first; files over 4 MB are sent in pieces in an upload session.
 */
class OneDriveRemoteClient(
    private val auth: GoogleOAuth,
    private val refreshToken: String,
    private val graph: String = "https://graph.microsoft.com/v1.0",
    private val tempDir: File = File(System.getProperty("java.io.tmpdir") ?: "."),
    private val simpleLimit: Long = 4L * 1024 * 1024,
    private val chunkBytes: Int = 10 * 320 * 1024,
) : RemoteClient {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
    private var accessToken = ""
    private var tokenExpires = 0L
    private var refresh = refreshToken
    private val jsonType = "application/json".toMediaType()

    @Synchronized
    private fun token(): String {
        if (accessToken.isEmpty() || System.currentTimeMillis() > tokenExpires) {
            val t = auth.refresh(refresh)
            accessToken = t.accessToken
            refresh = t.refreshToken ?: refresh
            tokenExpires = System.currentTimeMillis() + (t.expiresInSeconds - 60).coerceAtLeast(30) * 1000
        }
        return accessToken
    }

    private fun seg(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** The address of the item at [path] ("/" is the drive root). */
    private fun item(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() }
        return if (parts.isEmpty()) "$graph/me/drive/root" else "$graph/me/drive/root:/" + parts.joinToString("/") { seg(it) } + ":"
    }

    private fun builder(url: String) = Request.Builder().url(url).header("Authorization", "Bearer " + token()).header("User-Agent", "DroidExplorer")

    private fun send(req: Request, what: String, allowNotFound: Boolean = false): Response? {
        val r = http.newCall(req).execute()
        if (r.isSuccessful) return r
        val code = r.code
        val text = r.body?.string().orEmpty()
        r.close()
        if (allowNotFound && code == 404) return null
        val msg = runCatching { MiniJson.obj(MiniJson.obj(MiniJson.parse(text))["error"])["message"] as? String }.getOrNull()
        throw failure("OneDrive", code, what, msg)
    }

    private fun json(req: Request, what: String): Map<String, Any?> =
        send(req, what)!!.use { r -> r.body!!.string().takeIf { it.isNotBlank() }?.let { MiniJson.obj(MiniJson.parse(it)) } ?: emptyMap() }

    private fun entry(m: Map<String, Any?>): RemoteEntry {
        val dir = m["folder"] != null
        return RemoteEntry(
            name = m["name"] as? String ?: "",
            isDirectory = dir,
            size = if (dir) 0 else (m["size"] as? Number)?.toLong() ?: 0L,
            modifiedMillis = (m["lastModifiedDateTime"] as? String)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
        )
    }

    override fun list(path: String): List<RemoteEntry> {
        val out = ArrayList<RemoteEntry>()
        var url: String? = item(path)+ "/children?\$top=200"
        while (url != null) {
            val r = json(builder(url).get().build(), "list")
            out += MiniJson.list(r["value"]).map { entry(MiniJson.obj(it)) }
            url = r["@odata.nextLink"] as? String
        }
        return out
    }

    override fun stat(path: String): RemoteEntry? {
        if (cleanPath(path) == "/") return RemoteEntry("", true, 0, 0)
        val r = send(builder(item(path)).get().build(), "stat", allowNotFound = true) ?: return null
        return r.use { entry(MiniJson.obj(MiniJson.parse(it.body!!.string()))) }
    }

    override fun mkdir(path: String) {
        val clean = cleanPath(path)
        val body = MiniJson.write(mapOf("name" to NetPath.name(clean), "folder" to emptyMap<String, Any?>(), "@microsoft.graph.conflictBehavior" to "fail"))
        json(builder(item(NetPath.parent(clean)) + "/children").post(body.toRequestBody(jsonType)).build(), "mkdir")
    }

    override fun rename(from: String, to: String) {
        val dest = cleanPath(to)
        val parent = NetPath.parent(dest)
        val parentRef = if (parent == "/") "/drive/root" else "/drive/root:" + parent
        val body = MiniJson.write(mapOf("name" to NetPath.name(dest), "parentReference" to mapOf("path" to parentRef)))
        json(builder(item(from)).patch(body.toRequestBody(jsonType)).build(), "rename")
    }

    override fun delete(path: String) { send(builder(item(path)).delete().build(), "delete")!!.close() }

    override fun openRead(path: String): InputStream = send(builder(item(path) + "/content").get().build(), "read")!!.asInput()

    override fun openWrite(path: String): OutputStream {
        val clean = cleanPath(path)
        return UploadStream(File.createTempFile("onedrive-", ".upload", tempDir)) { f ->
            if (f.length() <= simpleLimit) {
                json(builder(item(clean) + "/content").put(f.asRequestBody("application/octet-stream".toMediaType())).build(), "write")
            } else {
                val session = json(builder(item(clean) + "/createUploadSession").post("{}".toRequestBody(jsonType)).build(), "write")["uploadUrl"] as? String
                    ?: throw IOException("OneDrive error (write): no upload session")
                val total = f.length()
                f.inputStream().use { input ->
                    val buf = ByteArray(chunkBytes)
                    var offset = 0L
                    while (offset < total) {
                        val n = input.readNBytes(buf, 0, buf.size)
                        // The upload address carries its own permission, so no Authorization header is sent to it.
                        val req = Request.Builder().url(session).header("Content-Range", "bytes $offset-${offset + n - 1}/$total")
                            .put(buf.copyOf(n).toRequestBody("application/octet-stream".toMediaType())).build()
                        send(req, "write")!!.close()
                        offset += n
                    }
                }
            }
        }
    }

    override fun setModified(path: String, millis: Long) {
        runCatching {
            val body = MiniJson.write(mapOf("fileSystemInfo" to mapOf("lastModifiedDateTime" to Instant.ofEpochMilli(millis).toString())))
            json(builder(item(path)).patch(body.toRequestBody(jsonType)).build(), "time")
        }
    }

    override fun close() { http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
}
