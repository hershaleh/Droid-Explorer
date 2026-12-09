package com.droidexplorer.storage.network

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.PublicKey
import java.util.EnumSet
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.sftp.FileAttributes
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.Response
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.sftp.SFTPException
import net.schmizz.sshj.transport.verification.HostKeyVerifier

/** Where the fingerprints of servers the person has connected to before are kept (set once by the app). */
object SftpKnownHosts {
    @Volatile var file: File? = null
}

/**
 * Trust on first use: the first time a server is seen, its key fingerprint is remembered; later connections must show
 * the same key, otherwise the connection is refused (someone may be pretending to be the server).
 */
class TofuHostKeyVerifier(private val store: File?) : HostKeyVerifier {
    private val session = HashMap<String, String>()

    @Synchronized
    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
        val id = "$hostname:$port"
        val print = key.algorithm + " " + SecurityUtils.getFingerprint(key)
        val known = (session[id] ?: store?.takeIf { it.isFile }?.readLines()?.firstOrNull { it.startsWith("$id ") }?.removePrefix("$id "))
        if (known != null) return known == print
        session[id] = print
        runCatching { store?.let { it.parentFile?.mkdirs(); it.appendText("$id $print\n") } }
        return true
    }

    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> {
        val id = "$hostname:$port "
        val line = store?.takeIf { it.isFile }?.readLines()?.firstOrNull { it.startsWith(id) } ?: return emptyList()
        return listOf(line.removePrefix(id).substringBefore(' '))
    }
}

/** SFTP (file transfer over SSH) with a password. Paths are absolute on the server. */
class SftpRemoteClient(host: String, port: Int, user: String, password: String, knownHosts: File? = null) : RemoteClient {
    private val ssh = SSHClient()
    private val sftp: SFTPClient

    init {
        try {
            ssh.addHostKeyVerifier(TofuHostKeyVerifier(knownHosts))
            ssh.connectTimeout = 15_000
            ssh.timeout = 30_000
            ssh.connect(host, port)
            ssh.authPassword(user, password)
            sftp = ssh.newSFTPClient()
        } catch (e: Exception) {
            runCatching { ssh.close() }
            throw IOException(e.message ?: "SFTP connection failed", e)
        }
    }

    private fun <T> guard(block: () -> T): T = try { block() } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException(e.message ?: e.javaClass.simpleName, e) }

    private fun isMissing(e: SFTPException) = e.statusCode == Response.StatusCode.NO_SUCH_FILE || e.statusCode == Response.StatusCode.NO_SUCH_PATH

    private fun entry(name: String, a: FileAttributes) =
        RemoteEntry(name, a.type == FileMode.Type.DIRECTORY, if (a.type == FileMode.Type.DIRECTORY) 0 else a.size, a.mtime * 1000, a.type == FileMode.Type.SYMLINK)

    override fun list(path: String): List<RemoteEntry> = guard {
        sftp.ls(path).filter { it.name != "." && it.name != ".." }.map { info ->
            // A shortcut is shown as what it points to (folder or file), flagged so it is never recursed into.
            val a = if (info.attributes.type == FileMode.Type.SYMLINK) runCatching { sftp.stat(info.path) }.getOrNull() else null
            if (a != null) entry(info.name, a).copy(isLink = true) else entry(info.name, info.attributes)
        }
    }

    override fun stat(path: String): RemoteEntry? = guard {
        try { entry(path.trimEnd('/').substringAfterLast('/'), sftp.stat(path)) } catch (e: SFTPException) { if (isMissing(e)) null else throw e }
    }

    override fun mkdir(path: String) = guard { sftp.mkdir(path) }

    override fun rename(from: String, to: String) = guard {
        stat(to)?.let { if (it.isDirectory) sftp.rmdir(to) else sftp.rm(to) }
        sftp.rename(from, to)
    }

    override fun delete(path: String) = guard {
        val e = stat(path) ?: return@guard
        if (e.isDirectory) sftp.rmdir(path) else sftp.rm(path)
    }

    override fun openRead(path: String): InputStream = guard {
        val file = sftp.open(path)
        val input = file.RemoteFileInputStream()
        object : InputStream() {
            override fun read() = input.read()
            override fun read(b: ByteArray, off: Int, len: Int) = input.read(b, off, len)
            override fun close() { runCatching { input.close() }; runCatching { file.close() } }
        }
    }

    override fun openWrite(path: String): OutputStream = guard {
        val file = sftp.open(path, EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC))
        val out = file.RemoteFileOutputStream()
        object : OutputStream() {
            override fun write(b: Int) = out.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun flush() = out.flush()
            override fun close() { try { out.close() } finally { runCatching { file.close() } } }
        }
    }

    override fun setModified(path: String, millis: Long) {
        runCatching { sftp.setattr(path, FileAttributes.Builder().withAtimeMtime(millis / 1000, millis / 1000).build()) }
    }

    override fun close() { runCatching { sftp.close() }; runCatching { ssh.disconnect() } }
}
