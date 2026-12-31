package com.droidexplorer.storage.network

/** [GDRIVE] is Google Drive with the user own OAuth client: [NetworkConnection.host] holds the client id and the password field holds [DriveCredentials]. [DROPBOX] and [ONEDRIVE] work the same way (the client id in host, the refresh token in the password field). [SFTP] is file transfer over SSH. [WEBDAV] and [WEBDAVS] (https) are web folders such as Nextcloud or a router share. [SHIZUKU] is the same kind of access through the Shizuku app (shell permissions, no root needed). [ROOT] is the device's whole file system through the superuser (su) command; it needs a rooted phone. */
enum class NetworkProtocol { FTP, FTPS, SMB, ROOT, WEBDAV, WEBDAVS, SFTP, GDRIVE, DROPBOX, ONEDRIVE, SHIZUKU }

/** A saved network location. [id] is short and URL-safe; it appears in paths as "net://id/folder/file". */
data class NetworkConnection(
    val id: String,
    val label: String,
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int,
    val user: String,
    val password: String,
    /** Folder to open first (FTP) or share name (SMB). */
    val startPath: String = "/",
    /** SMB only: the share name ("Photos" in \\\\nas\\Photos). Paths of this connection start inside the share. */
    val share: String = "",
) {
    val rootPath: String get() = NetPath.make(id, "/")

    companion object {
        const val ROOT_ID = "root"
        const val SHIZUKU_ID = "shizuku"
        fun shizuku(label: String) = NetworkConnection(SHIZUKU_ID, label, NetworkProtocol.SHIZUKU, "", 0, "", "")
        fun root(label: String) = NetworkConnection(ROOT_ID, label, NetworkProtocol.ROOT, "", 0, "", "")
    }
}

/** Paths of network places: "net://<connection id>/<path on the server>". */
object NetPath {
    const val PREFIX = "net://"

    fun isNet(path: String) = path.startsWith(PREFIX)

    fun make(id: String, remote: String): String = PREFIX + id + if (remote.startsWith("/")) remote else "/$remote"

    /** Connection id and absolute remote path ("/" for the root), or null for a path that is not a network path. */
    fun parse(path: String): Pair<String, String>? {
        if (!isNet(path)) return null
        val rest = path.removePrefix(PREFIX)
        val slash = rest.indexOf('/')
        val id = if (slash < 0) rest else rest.substring(0, slash)
        if (id.isEmpty()) return null
        val remote = if (slash < 0) "/" else rest.substring(slash).let { r -> r.trimEnd('/').ifEmpty { "/" } }
        return id to remote
    }

    fun parent(remote: String): String = remote.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }

    fun child(remote: String, name: String): String = if (remote == "/") "/$name" else "${remote.trimEnd('/')}/$name"

    fun name(remote: String): String = remote.trimEnd('/').substringAfterLast('/')
}

/** What a Google Drive connection keeps in its (encrypted) password field: the OAuth client secret and the refresh token. */
object DriveCredentials {
    fun encode(clientSecret: String, refreshToken: String) = clientSecret + "\u0000" + refreshToken
    fun clientSecret(password: String) = password.substringBefore('\u0000')
    fun refreshToken(password: String) = password.substringAfter('\u0000', "")
}
