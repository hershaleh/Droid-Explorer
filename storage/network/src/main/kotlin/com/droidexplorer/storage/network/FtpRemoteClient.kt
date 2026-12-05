package com.droidexplorer.storage.network

import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient

/** FTP and explicit FTPS through Apache Commons Net. Passive mode, binary, UTF-8 names. */
class FtpRemoteClient(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val password: String,
    private val secure: Boolean = false,
) : RemoteClient {
    private var control: FTPClient? = null

    private fun connect(): FTPClient {
        val c = if (secure) FTPSClient("TLS", false) else FTPClient()
        c.connectTimeout = 15_000
        c.controlEncoding = "UTF-8"
        c.connect(host, port)
        try {
            if (!FTPReply.isPositiveCompletion(c.replyCode)) throw IOException("Server refused: ${c.replyString.trim()}")
            if (c is FTPSClient) { c.execPBSZ(0); c.execPROT("P") }
            if (!c.login(user, password)) throw IOException("Login failed")
            c.enterLocalPassiveMode()
            c.setFileType(FTP.BINARY_FILE_TYPE)
            c.soTimeout = 30_000
            c.setDataTimeout(java.time.Duration.ofSeconds(30))
        } catch (e: Exception) {
            runCatching { c.disconnect() }
            throw if (e is IOException) e else IOException(e.message, e)
        }
        return c
    }

    @Synchronized
    private fun <T> withControl(block: (FTPClient) -> T): T {
        var c = control
        if (c == null || !c.isConnected) c = connect().also { control = it }
        try {
            return block(c)
        } catch (e: IOException) {
            runCatching { c.disconnect() }
            control = null
            throw e
        }
    }

    private fun toEntry(f: org.apache.commons.net.ftp.FTPFile) =
        RemoteEntry(f.name, f.isDirectory, if (f.isDirectory) 0L else f.size, f.timestamp?.timeInMillis ?: 0L)

    override fun list(path: String): List<RemoteEntry> = withControl { c ->
        if (!c.changeWorkingDirectory(path)) throw IOException("Not found: $path")
        c.listFiles().filter { it.name != "." && it.name != ".." && it.name.isNotEmpty() }.map { toEntry(it) }
    }

    override fun stat(path: String): RemoteEntry? {
        if (path == "/") return RemoteEntry("/", true, 0L, 0L)
        val name = NetPath.name(path)
        return try {
            list(NetPath.parent(path)).firstOrNull { it.name == name }
        } catch (_: IOException) {
            null
        }
    }

    override fun mkdir(path: String) = withControl { c -> if (!c.makeDirectory(path)) throw IOException("Cannot create: $path") }

    override fun rename(from: String, to: String) = withControl { c -> if (!c.rename(from, to)) throw IOException("Cannot rename: $from") }

    override fun delete(path: String) = withControl { c ->
        if (!c.deleteFile(path) && !c.removeDirectory(path)) throw IOException("Cannot delete: $path")
    }

    override fun setModified(path: String, millis: Long) {
        runCatching {
            withControl { c ->
                val t = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(millis))
                c.sendCommand("MFMT", "$t $path")
            }
        }
    }

    // A stream gets its own connection, so a copy between two places on the same server does not block itself.
    override fun openRead(path: String): InputStream {
        val c = connect()
        val s = c.retrieveFileStream(path)
        if (s == null) { runCatching { c.disconnect() }; throw IOException("Cannot read: $path") }
        return object : FilterInputStream(s) {
            override fun close() {
                try { super.close(); c.completePendingCommand() } finally { runCatching { c.logout() }; runCatching { c.disconnect() } }
            }
        }
    }

    override fun openWrite(path: String): OutputStream {
        val c = connect()
        val s = c.storeFileStream(path)
        if (s == null) { runCatching { c.disconnect() }; throw IOException("Cannot write: $path") }
        return object : FilterOutputStream(s) {
            override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len) }
            override fun close() {
                try {
                    super.close()
                    if (!c.completePendingCommand()) throw IOException("Upload failed: $path")
                } finally { runCatching { c.logout() }; runCatching { c.disconnect() } }
            }
        }
    }

    override fun close() {
        synchronized(this) { runCatching { control?.logout() }; runCatching { control?.disconnect() }; control = null }
    }
}
