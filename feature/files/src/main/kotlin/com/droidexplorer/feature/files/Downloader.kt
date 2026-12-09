package com.droidexplorer.feature.files

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder

/** Lets the caller pause or cancel a running download from another thread. */
class DownloadControl {
    @Volatile var cancelled = false
    @Volatile var paused = false
}

/**
 * Downloads one URL into a folder. The bytes go to a hidden ".part" file first, so an interrupted download can be
 * continued where it stopped (when the server supports ranges) and a half file never looks like a finished one.
 */
object Downloader {
    class Outcome(val file: File?, val error: String?) {
        val ok get() = file != null
    }

    const val CANCELLED = "CANCELLED"
    const val PAUSED = "PAUSED"

    /** The hidden file that collects the bytes of [url] until it is complete. Stable, so a later run can resume it. */
    fun partFile(dir: File, url: String): File = File(dir, ".dl-%08x.part".format(url.hashCode()))

    fun fileNameFor(url: String, contentDisposition: String?): String {
        val fromHeader = contentDisposition?.let { cd ->
            Regex("filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)", RegexOption.IGNORE_CASE).find(cd)?.groupValues?.get(1)?.let { runCatching { URLDecoder.decode(it.trim(), "UTF-8") }.getOrNull() }
                ?: Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(cd)?.groupValues?.get(1)?.trim()
        }
        val fromUrl = runCatching { URI(url).path.substringAfterLast('/').let { URLDecoder.decode(it, "UTF-8") } }.getOrNull()
        return sanitize(fromHeader?.takeIf { it.isNotBlank() } ?: fromUrl?.takeIf { it.isNotBlank() } ?: "download")
    }

    private fun sanitize(n: String) = n.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[:*?\"<>|]"), "_").trim().trim('.').ifEmpty { "download" }

    /** Picks a free name and claims it at once (an empty placeholder), so two downloads with the same name cannot pick the same one. */
    private fun freeFile(dir: File, name: String): File {
        var t = File(dir, name); var n = 2
        val stem = name.substringBeforeLast('.', name); val ext = name.substringAfterLast('.', "")
        while (!t.createNewFile()) { t = File(dir, if (ext.isEmpty() || stem == name) "$name ($n)" else "$stem ($n).$ext"); n++ }
        return t
    }

    private fun retryable(code: Int) = code == 408 || code == 429 || code >= 500

    /**
     * Blocks until done, paused, cancelled or out of retries. [limit] is bytes per second (0 = unlimited).
     * [onProgress] gets the bytes done and the total (-1 when the server does not say).
     */
    fun download(
        url: String, dir: File, control: DownloadControl, limit: Long = 0, retries: Int = 3, backoffMs: Long = 1000,
        onName: (String) -> Unit = {}, onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Outcome {
        if (!(url.startsWith("http://", true) || url.startsWith("https://", true))) return Outcome(null, "BAD_URL")
        if (!dir.isDirectory && !dir.mkdirs()) return Outcome(null, "NO_FOLDER")
        val part = partFile(dir, url)
        var attempt = 0
        var lastError = "IO"
        while (attempt <= retries) {
            if (control.cancelled) { part.delete(); return Outcome(null, CANCELLED) }
            if (control.paused) return Outcome(null, PAUSED)
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000; readTimeout = 20_000; instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "DroidExplorer")
                    if (part.length() > 0) setRequestProperty("Range", "bytes=${part.length()}-")
                }
                val code = conn.responseCode
                if (code == 416) { part.delete(); attempt++; continue }
                if (code != 200 && code != 206) {
                    lastError = "HTTP $code"
                    if (!retryable(code)) return Outcome(null, lastError)
                    throw IOException(lastError)
                }
                val resumed = code == 206 && part.length() > 0
                if (!resumed) part.delete()
                val already = if (resumed) part.length() else 0L
                val len = conn.contentLengthLong
                val total = if (len >= 0) already + len else -1L
                onName(fileNameFor(conn.url.toString(), conn.getHeaderField("Content-Disposition")))
                var done = already
                onProgress(done, total)
                conn.inputStream.use { input ->
                    java.io.FileOutputStream(part, resumed).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var windowStart = System.nanoTime(); var windowBytes = 0L
                        while (true) {
                            if (control.cancelled) { out.close(); part.delete(); return Outcome(null, CANCELLED) }
                            if (control.paused) return Outcome(null, PAUSED)
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); done += n; windowBytes += n
                            onProgress(done, total)
                            if (limit > 0 && windowBytes >= limit) {
                                val elapsed = (System.nanoTime() - windowStart) / 1_000_000
                                if (elapsed < 1000) Thread.sleep(1000 - elapsed)
                                windowStart = System.nanoTime(); windowBytes = 0
                            }
                        }
                    }
                }
                if (total >= 0 && part.length() != total) throw IOException("short")
                val target = freeFile(dir, fileNameFor(conn.url.toString(), conn.getHeaderField("Content-Disposition")))
                if (!part.renameTo(target)) { target.delete(); throw IOException("rename") }
                return Outcome(target, null)
            } catch (e: IOException) {
                lastError = e.message?.takeIf { it.startsWith("HTTP") } ?: "IO"
                attempt++
                if (attempt <= retries && !control.cancelled && !control.paused) {
                    try { Thread.sleep(backoffMs * attempt) } catch (_: InterruptedException) { }
                }
            } finally {
                conn?.disconnect()
            }
        }
        return Outcome(null, lastError)
    }
}
