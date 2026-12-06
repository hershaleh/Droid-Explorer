package com.droidexplorer.storage.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * Windows shares (SMB 2/3) through smbj. Paths are inside one [share]; "/" is the share's root.
 * "DOMAIN\\user" in [user] signs in to that domain; an empty user signs in as guest.
 */
class SmbRemoteClient(
    private val host: String,
    private val port: Int,
    user: String,
    private val password: String,
    private val share: String,
) : RemoteClient {
    private val domain: String
    private val account: String
    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var disk: DiskShare? = null

    init {
        val u = user.trim().ifEmpty { "guest" }
        domain = if (u.contains('\\')) u.substringBefore('\\') else ""
        account = u.substringAfter('\\')
    }

    private fun smbPath(path: String) = path.trim('/').replace('/', '\\')

    @Synchronized
    private fun share(): DiskShare {
        disk?.takeIf { it.isConnected }?.let { return it }
        closeQuietly()
        try {
            val c = SMBClient(SmbConfig.builder().withTimeout(30, TimeUnit.SECONDS).withSoTimeout(30, TimeUnit.SECONDS).build())
            val conn = c.connect(host, port)
            val s = conn.authenticate(AuthenticationContext(account, password.toCharArray(), domain))
            val d = s.connectShare(share) as? DiskShare ?: throw IOException("Not a file share: $share")
            client = c; connection = conn; session = s; disk = d
            return d
        } catch (e: IOException) {
            closeQuietly(); throw e
        } catch (e: Exception) {
            closeQuietly(); throw IOException(e.message ?: "SMB error", e)
        }
    }

    private fun <T> op(block: (DiskShare) -> T): T = try {
        block(share())
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException(e.message ?: "SMB error", e)
    }

    override fun list(path: String): List<RemoteEntry> = op { d ->
        d.list(smbPath(path)).filter { it.fileName != "." && it.fileName != ".." }.map {
            val dir = (it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
            RemoteEntry(it.fileName, dir, if (dir) 0L else it.endOfFile, it.lastWriteTime?.toEpochMillis() ?: 0L)
        }
    }

    override fun stat(path: String): RemoteEntry? {
        if (path == "/") return RemoteEntry("/", true, 0L, 0L)
        return try {
            op { d ->
                val p = smbPath(path)
                when {
                    d.folderExists(p) -> RemoteEntry(NetPath.name(path), true, 0L, d.getFileInformation(p).basicInformation.lastWriteTime?.toEpochMillis() ?: 0L)
                    d.fileExists(p) -> d.getFileInformation(p).let {
                        RemoteEntry(NetPath.name(path), false, it.standardInformation.endOfFile, it.basicInformation.lastWriteTime?.toEpochMillis() ?: 0L)
                    }
                    else -> null
                }
            }
        } catch (_: IOException) {
            null
        }
    }

    override fun mkdir(path: String) = op { d -> d.mkdir(smbPath(path)) }

    override fun rename(from: String, to: String) = op { d ->
        val isDir = d.folderExists(smbPath(from))
        val access = EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE)
        val options = if (isDir) EnumSet.of(com.hierynomus.mssmb2.SMB2CreateOptions.FILE_DIRECTORY_FILE) else EnumSet.noneOf(com.hierynomus.mssmb2.SMB2CreateOptions::class.java)
        val handle = d.open(smbPath(from), access, EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL), EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE, SMB2ShareAccess.FILE_SHARE_DELETE), SMB2CreateDisposition.FILE_OPEN, options)
        handle.use { it.rename(smbPath(to), true) }
    }

    override fun delete(path: String) = op { d ->
        val p = smbPath(path)
        if (d.folderExists(p)) d.rmdir(p, false) else d.rm(p)
    }

    override fun openRead(path: String): InputStream = op { d ->
        val f = d.openFile(
            smbPath(path), EnumSet.of(AccessMask.GENERIC_READ), null,
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE), SMB2CreateDisposition.FILE_OPEN, null,
        )
        val s = f.inputStream
        object : FilterInputStream(s) {
            override fun close() { try { super.close() } finally { runCatching { f.close() } } }
        }
    }

    override fun openWrite(path: String): OutputStream = op { d ->
        val f = d.openFile(
            smbPath(path), EnumSet.of(AccessMask.GENERIC_WRITE), EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ), SMB2CreateDisposition.FILE_OVERWRITE_IF, null,
        )
        val s = f.outputStream
        object : FilterOutputStream(s) {
            override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len) }
            override fun close() { try { super.close() } finally { runCatching { f.close() } } }
        }
    }

    @Synchronized
    private fun closeQuietly() {
        runCatching { disk?.close() }; runCatching { session?.close() }; runCatching { connection?.close() }; runCatching { client?.close() }
        disk = null; session = null; connection = null; client = null
    }

    override fun close() = closeQuietly()
}
