package com.droidexplorer.storage.network

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element

/**
 * WebDAV (web folders: Nextcloud, ownCloud, many routers and NAS boxes). [basePath] is where the DAV area starts on
 * the server; remote "/" is that folder. A user name turns on basic sign-in. Uploads are written to a temporary file
 * first and sent when the stream is closed, so nothing big is held in memory.
 */
class WebDavRemoteClient(
    secure: Boolean, private val host: String, port: Int, private val user: String, private val password: String,
    basePath: String = "/",
    private val tempDir: File = File(System.getProperty("java.io.tmpdir") ?: "."),
) : RemoteClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true).build()
    private val origin = (if (secure) "https" else "http") + "://" + host + ":" + port
    private val base = "/" + basePath.trim('/').let { if (it.isEmpty()) "" else "$it/" }.trimEnd('/')

    private fun encodeSegment(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** Full URL for a remote path ("/a b/c" → origin + base + "/a%20b/c"). */
    private fun url(path: String, folder: Boolean = false): String {
        val enc = path.split('/').filter { it.isNotEmpty() }.joinToString("/") { encodeSegment(it) }
        val core = if (base == "/") "/$enc" else if (enc.isEmpty()) base else "$base/$enc"
        return origin + core.ifEmpty { "/" }.let { if (folder && !it.endsWith("/")) "$it/" else it }
    }

    private fun builder(url: String) = Request.Builder().url(url).header("User-Agent", "DroidExplorer").apply {
        if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, password, Charsets.UTF_8))
    }

    private fun check(r: Response, what: String, vararg ok: Int) {
        if (r.code in ok) return
        val code = r.code
        r.close()
        throw IOException(if (code == 401 || code == 403) "Access denied ($what)" else "HTTP $code ($what)")
    }

    private val propBody = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        .toRequestBody("application/xml".toMediaType())

    private fun propfind(path: String, depth: Int): Response =
        http.newCall(builder(url(path, folder = true)).header("Depth", depth.toString()).method("PROPFIND", propBody).build()).execute()

    private fun parse(xml: InputStream): List<Pair<String, RemoteEntry>> {
        val f = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = f.newDocumentBuilder().parse(xml)
        val out = ArrayList<Pair<String, RemoteEntry>>()
        val responses = doc.getElementsByTagNameNS("*", "response")
        for (i in 0 until responses.length) {
            val r = responses.item(i) as Element
            fun text(name: String) = r.getElementsByTagNameNS("*", name).item(0)?.textContent?.trim()
            val href = text("href") ?: continue
            val isDir = r.getElementsByTagNameNS("*", "collection").length > 0
            val size = text("getcontentlength")?.toLongOrNull() ?: 0L
            val modified = text("getlastmodified")?.let(::parseDate) ?: 0L
            val path = runCatching { URLDecoder.decode(URI(href).rawPath, "UTF-8") }.getOrDefault(href)
            out += path to RemoteEntry(path.trimEnd('/').substringAfterLast('/'), isDir, if (isDir) 0 else size, modified)
        }
        return out
    }

    private fun parseDate(s: String): Long {
        for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEEE, dd-MMM-yy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ss'Z'")) {
            try {
                return SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }.parse(s)!!.time
            } catch (_: Exception) { }
        }
        return 0L
    }

    /** The server's own path for [remote], used to tell the folder itself apart from its children in a listing. */
    private fun serverPath(remote: String) = URI(url(remote)).rawPath.let { URLDecoder.decode(it, "UTF-8") }.trimEnd('/')

    override fun list(path: String): List<RemoteEntry> {
        propfind(path, 1).use { r ->
            check(r, "list", 207)
            val self = serverPath(path)
            return parse(r.body!!.byteStream()).filter { (p, _) -> p.trimEnd('/') != self }.map { it.second }
        }
    }

    override fun stat(path: String): RemoteEntry? {
        if (path.trim('/').isEmpty()) return RemoteEntry("", true, 0, 0)
        propfind(path, 0).use { r ->
            if (r.code == 404) return null
            check(r, "stat", 207)
            return parse(r.body!!.byteStream()).firstOrNull()?.second
        }
    }

    override fun mkdir(path: String) {
        http.newCall(builder(url(path, folder = true)).method("MKCOL", null).build()).execute().use { check(it, "mkdir", 201) }
    }

    override fun rename(from: String, to: String) {
        http.newCall(builder(url(from)).header("Destination", url(to)).header("Overwrite", "T").method("MOVE", null).build())
            .execute().use { check(it, "rename", 201, 204) }
    }

    override fun delete(path: String) {
        http.newCall(builder(url(path)).delete().build()).execute().use { check(it, "delete", 200, 204) }
    }

    override fun openRead(path: String): InputStream {
        val r = http.newCall(builder(url(path)).get().build()).execute()
        check(r, "read", 200)
        val body = r.body!!.byteStream()
        return object : InputStream() {
            override fun read() = body.read()
            override fun read(b: ByteArray, off: Int, len: Int) = body.read(b, off, len)
            override fun available() = body.available()
            override fun close() { body.close(); r.close() }
        }
    }

    override fun openWrite(path: String): OutputStream {
        val tmp = File.createTempFile("dav-", ".upload", tempDir)
        return object : FileOutputStream(tmp) {
            private var closed = false
            override fun close() {
                if (closed) return
                closed = true
                super.close()
                try {
                    http.newCall(builder(url(path)).put(tmp.asRequestBody("application/octet-stream".toMediaType())).build()).execute()
                        .use { check(it, "write", 200, 201, 204) }
                } finally { tmp.delete() }
            }
        }
    }

    override fun close() { http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
}
