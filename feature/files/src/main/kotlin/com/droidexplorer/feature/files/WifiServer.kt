package com.droidexplorer.feature.files

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Shares one folder with a browser on the same Wi-Fi: a page listing the files, downloads, and (only if allowed) uploads.
 * Every address contains a random secret, nothing outside [root] is reachable, and uploads never overwrite.
 */
class WifiServer(root: File, private val allowUpload: Boolean, val token: String = newToken()) {
    private val root = root.canonicalFile
    private var socket: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(4) { r -> Thread(r, "wifi-share").apply { isDaemon = true } }

    val running get() = socket?.isClosed == false

    /** Starts listening; tries [preferred] and falls back to any free port. Returns the port. */
    fun start(preferred: Int = 8080): Int {
        val s = try { ServerSocket(preferred) } catch (_: java.io.IOException) { ServerSocket(0) }
        socket = s
        Thread({
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: java.io.IOException) { break }
                pool.execute { runCatching { serve(c) }; runCatching { c.close() } }
            }
        }, "wifi-accept").apply { isDaemon = true }.start()
        return s.localPort
    }

    fun stop() { runCatching { socket?.close() }; pool.shutdownNow() }

    private fun resolve(rel: String): File? {
        val f = File(root, rel).canonicalFile
        return if (f == root || f.path.startsWith(root.path + File.separator)) f else null
    }

    private fun serve(c: Socket) {
        c.soTimeout = 30_000
        val input = BufferedInputStream(c.getInputStream())
        val out = c.getOutputStream()
        val head = readHead(input) ?: return respond(out, 400, "Bad request")
        val lines = head.split("\r\n")
        val parts = lines[0].split(' ')
        if (parts.size < 3) return respond(out, 400, "Bad request")
        val method = parts[0]
        val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
        val path = parts[1].substringBefore('?')
        val segs = path.trimStart('/').split('/', limit = 3)
        if (segs.firstOrNull() != token) return respond(out, 404, "Not found")
        val action = segs.getOrElse(1) { "ls" }.ifEmpty { "ls" }
        val rel = URLDecoder.decode(segs.getOrElse(2) { "" }, "UTF-8").trim('/')
        when {
            method == "GET" && action == "ls" -> {
                val d = resolve(rel)?.takeIf { it.isDirectory } ?: return respond(out, 404, "Not found")
                respond(out, 200, page(d, rel), "text/html; charset=utf-8")
            }
            method == "GET" && action == "get" -> {
                val f = resolve(rel)?.takeIf { it.isFile } ?: return respond(out, 404, "Not found")
                val name = URLEncoder.encode(f.name, "UTF-8").replace("+", "%20")
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: ${f.length()}\r\nContent-Disposition: attachment; filename*=UTF-8''$name\r\nConnection: close\r\n\r\n").toByteArray())
                f.inputStream().use { it.copyTo(out) }
                out.flush()
            }
            method == "PUT" && action == "put" -> {
                if (!allowUpload) return respond(out, 403, "Uploads are off")
                val len = headers["content-length"]?.toLongOrNull() ?: return respond(out, 411, "Length required")
                val target = resolve(rel) ?: return respond(out, 400, "Bad path")
                val dir = target.parentFile
                if (dir == null || !dir.isDirectory || target.name.startsWith(".") || target == root) return respond(out, 400, "Bad path")
                if (target.exists()) return respond(out, 409, "A file with this name already exists")
                val part = File(dir, "." + target.name + ".part")
                try {
                    part.outputStream().use { o -> copyExactly(input, o, len) }
                    if (!part.renameTo(target)) return respond(out, 500, "Could not save")
                } finally { part.delete() }
                respond(out, 201, "Saved")
            }
            else -> respond(out, 405, "Not allowed")
        }
    }

    private fun copyExactly(i: InputStream, o: OutputStream, len: Long) {
        val buf = ByteArray(64 * 1024); var left = len
        while (left > 0) { val n = i.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) throw java.io.IOException("short body"); o.write(buf, 0, n); left -= n }
    }

    private fun readHead(i: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 16_384) {
            val b = try { i.read() } catch (_: SocketTimeoutException) { return null }
            if (b < 0) return null
            sb.append(b.toChar())
            if (sb.endsWith("\r\n\r\n")) return sb.substring(0, sb.length - 4)
        }
        return null
    }

    private fun respond(out: OutputStream, code: Int, body: String, type: String = "text/plain; charset=utf-8") {
        val bytes = body.toByteArray()
        val text = when (code) { 200 -> "OK"; 201 -> "Created"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; 409 -> "Conflict"; 411 -> "Length Required"; else -> "Error" }
        out.write("HTTP/1.1 $code $text\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes); out.flush()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun enc(rel: String) = rel.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun page(dir: File, rel: String): String {
        val kids = dir.listFiles()?.filter { !it.name.startsWith(".") }?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).orEmpty()
        val sb = StringBuilder("<!doctype html><html dir=\"auto\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>${esc(dir.name)}</title></head><body style=\"font-family:sans-serif\">")
        sb.append("<h2>/${esc(rel)}</h2><ul style=\"list-style:none;padding:0\">")
        if (rel.isNotEmpty()) sb.append("<li><a href=\"/$token/ls/${enc(rel.substringBeforeLast('/', ""))}\">⬆ ..</a></li>")
        for (k in kids) {
            val r = if (rel.isEmpty()) k.name else "$rel/${k.name}"
            if (k.isDirectory) sb.append("<li>📁 <a href=\"/$token/ls/${enc(r)}\">${esc(k.name)}</a></li>")
            else sb.append("<li>📄 <a href=\"/$token/get/${enc(r)}\">${esc(k.name)}</a> <small>${formatBytes(k.length())}</small></li>")
        }
        sb.append("</ul>")
        if (allowUpload) sb.append("<hr><input type=\"file\" id=\"f\" multiple><button onclick=\"up()\">Upload</button><div id=\"m\"></div><script>" +
            "async function up(){const fs=document.getElementById('f').files;const m=document.getElementById('m');m.textContent='';" +
            "for(const f of fs){const r=await fetch('/$token/put/${enc(rel)}'+'${if (rel.isEmpty()) "" else "/"}'+encodeURIComponent(f.name),{method:'PUT',body:f});m.textContent+=f.name+': '+(await r.text())+'\\n';}location.reload();}</script>")
        return sb.append("</body></html>").toString()
    }

    companion object {
        fun newToken(): String { val b = ByteArray(9); SecureRandom().nextBytes(b); return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b) }

        /** The phone's address on the local network, or null when it is not on one. */
        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
    }
}
