package com.droidexplorer.storage.network

import com.droidexplorer.core.capabilities.CapabilitySet
import com.droidexplorer.storage.api.NameConflict
import com.droidexplorer.storage.api.StorageException
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.StorageProvider
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferResult
import java.io.File
import java.io.IOException

/**
 * Adds network places ("net://id/path") to any provider. Everything else goes to [base] unchanged, and a copy
 * that touches no server is also done by [base]. Connections are opened when first used and reused; a failed
 * connection is dropped so the next try starts fresh.
 */
class NetworkAwareProvider(
    private val base: StorageProvider,
    private val connections: () -> List<NetworkConnection>,
    private val factory: (NetworkConnection) -> RemoteClient = ::createRemoteClient,
) : StorageProvider {
    override val capabilities: CapabilitySet get() = base.capabilities

    private val pool = HashMap<String, RemoteClient>()
    private val local = LocalFs()

    @Synchronized
    private fun client(id: String): RemoteClient {
        pool[id]?.let { return it }
        val conn = connections().firstOrNull { it.id == id } ?: throw StorageException("Unknown network location: $id")
        return factory(conn).also { pool[id] = it }
    }

    @Synchronized
    private fun drop(id: String) { pool.remove(id)?.let { runCatching { it.close() } } }

    /** Forget the open connection of [id] (after its settings changed or it was removed). */
    fun disconnect(id: String) = drop(id)

    private fun <T> guarded(id: String, block: (RemoteClient) -> T): T = try {
        block(client(id))
    } catch (e: StorageException) {
        throw e
    } catch (e: IOException) {
        drop(id)
        throw StorageException(e.message ?: "Network error", e)
    }

    private fun place(path: String): Place {
        val (id, remote) = NetPath.parse(path) ?: return Place(local, path, "")
        return Place(client(id), remote, NetPath.PREFIX + id)
    }

    private fun itemOf(id: String, remote: String, e: RemoteEntry) =
        StorageItem(NetPath.make(id, remote), e.name, e.isDirectory, e.size, e.modifiedMillis, e.name.startsWith("."))

    override fun list(path: String, includeHidden: Boolean): List<StorageItem> {
        val (id, remote) = NetPath.parse(path) ?: return base.list(path, includeHidden)
        return guarded(id) { c ->
            c.list(remote).filter { includeHidden || !it.name.startsWith(".") }
                .map { itemOf(id, NetPath.child(remote, it.name), it) }
        }
    }

    override fun createFolder(parent: String, name: String): StorageItem {
        val (id, remote) = NetPath.parse(parent) ?: return base.createFolder(parent, name)
        val path = NetPath.child(remote, name)
        return guarded(id) { c ->
            if (c.stat(path) != null) throw StorageException("Already exists: $name")
            c.mkdir(path)
            itemOf(id, path, c.stat(path) ?: RemoteEntry(name, true, 0, 0))
        }
    }

    override fun rename(path: String, newName: String): StorageItem {
        val (id, remote) = NetPath.parse(path) ?: return base.rename(path, newName)
        val to = NetPath.child(NetPath.parent(remote), newName)
        return guarded(id) { c ->
            if (c.stat(to) != null) throw StorageException("Already exists: $newName")
            c.rename(remote, to)
            itemOf(id, to, c.stat(to) ?: RemoteEntry(newName, false, 0, 0))
        }
    }

    override fun delete(path: String) {
        val (id, remote) = NetPath.parse(path) ?: return base.delete(path)
        guarded(id) { c -> deleteTree(c, remote) }
    }

    private fun deleteTree(c: RemoteClient, path: String) {
        val e = c.stat(path) ?: return
        if (e.isDirectory && !e.isLink) c.list(path).forEach { deleteTree(c, NetPath.child(path, it.name)) }
        c.delete(path)
    }

    override fun copy(path: String, targetFolder: String): StorageItem = single(path, targetFolder, move = false)

    override fun move(path: String, targetFolder: String): StorageItem = single(path, targetFolder, move = true)

    private fun single(path: String, targetFolder: String, move: Boolean): StorageItem {
        if (!NetPath.isNet(path) && !NetPath.isNet(targetFolder)) {
            return if (move) base.move(path, targetFolder) else base.copy(path, targetFolder)
        }
        val result = transfer(listOf(path), targetFolder, move, object : TransferListener {})
        val made = result.created.firstOrNull() ?: throw StorageException("Nothing was copied")
        return list(made.substringBeforeLast('/').ifEmpty { "/" }, true).firstOrNull { it.path == made }
            ?: StorageItem(made, made.substringAfterLast('/'), false, 0, 0, false)
    }

    override fun isReadOnly(path: String): Boolean = if (NetPath.isNet(path)) false else base.isReadOnly(path)

    override fun transfer(sources: List<String>, targetFolder: String, move: Boolean, listener: TransferListener): TransferResult {
        if (!NetPath.isNet(targetFolder) && sources.none { NetPath.isNet(it) }) return base.transfer(sources, targetFolder, move, listener)
        val ids = (sources + targetFolder).mapNotNull { NetPath.parse(it)?.first }.distinct()
        return try {
            StreamTransfer(sources.map { place(it) }, place(targetFolder), move, listener).run()
        } catch (e: StorageException) {
            throw e
        } catch (e: IOException) {
            ids.forEach { drop(it) }
            throw StorageException(e.message ?: "Network error", e)
        }
    }

    /** Free the connections (app shutdown or settings change). */
    @Synchronized
    fun closeAll() { pool.values.forEach { runCatching { it.close() } }; pool.clear() }
}

/** The real clients. */
fun createRemoteClient(c: NetworkConnection): RemoteClient = when (c.protocol) {
    NetworkProtocol.FTP -> FtpRemoteClient(c.host, c.port, c.user, c.password, secure = false)
    NetworkProtocol.FTPS -> FtpRemoteClient(c.host, c.port, c.user, c.password, secure = true)
    NetworkProtocol.SMB -> SmbRemoteClient(c.host, c.port, c.user, c.password, c.share)
    NetworkProtocol.ROOT -> RootRemoteClient()
    NetworkProtocol.SHIZUKU -> RootRemoteClient(ShellBridge.shizuku ?: throw java.io.IOException("Shizuku is not ready"))
    NetworkProtocol.SFTP -> SftpRemoteClient(c.host, c.port, c.user, c.password, SftpKnownHosts.file)
    NetworkProtocol.WEBDAV -> WebDavRemoteClient(false, c.host, c.port, c.user, c.password, c.startPath)
    NetworkProtocol.WEBDAVS -> WebDavRemoteClient(true, c.host, c.port, c.user, c.password, c.startPath)
    NetworkProtocol.GDRIVE -> GoogleDriveRemoteClient(GoogleOAuth(c.host, DriveCredentials.clientSecret(c.password)), DriveCredentials.refreshToken(c.password))
    NetworkProtocol.DROPBOX -> DropboxRemoteClient(CloudAuth.dropbox(c.host), DriveCredentials.refreshToken(c.password))
    NetworkProtocol.ONEDRIVE -> OneDriveRemoteClient(CloudAuth.oneDrive(c.host), DriveCredentials.refreshToken(c.password))
}
