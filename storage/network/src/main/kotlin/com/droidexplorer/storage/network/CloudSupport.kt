package com.droidexplorer.storage.network

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import okhttp3.Response

/** Ready-made sign-in settings for the cloud services that use the user's own app registration. */
object CloudAuth {
    const val DROPBOX_AUTH = "https://www.dropbox.com/oauth2/authorize"
    const val DROPBOX_TOKEN = "https://api.dropboxapi.com/oauth2/token"
    const val ONEDRIVE_AUTH = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
    const val ONEDRIVE_TOKEN = "https://login.microsoftonline.com/common/oauth2/v2.0/token"
    const val ONEDRIVE_SCOPE = "Files.ReadWrite.All offline_access"

    /** Dropbox: no secret needed (PKCE); "offline" asks for a long-lived refresh token. */
    fun dropbox(clientId: String) = GoogleOAuth(
        clientId, "", DROPBOX_AUTH, DROPBOX_TOKEN, scope = "", extraAuthParams = "&token_access_type=offline", provider = "Dropbox",
    )

    /** OneDrive (Microsoft account, personal or work): a public client with PKCE; Microsoft wants "localhost" as the return host. */
    fun oneDrive(clientId: String) = GoogleOAuth(
        clientId, "", ONEDRIVE_AUTH, ONEDRIVE_TOKEN, scope = ONEDRIVE_SCOPE, extraAuthParams = "&prompt=select_account", redirectHost = "localhost", provider = "OneDrive",
    )
}

/** A stream of bytes read from a response; closing it closes the response. */
internal fun Response.asInput(): InputStream {
    val body = body!!.byteStream()
    val r = this
    return object : InputStream() {
        override fun read() = body.read()
        override fun read(b: ByteArray, off: Int, len: Int) = body.read(b, off, len)
        override fun available() = body.available()
        override fun close() { body.close(); r.close() }
    }
}

/** Collects what is written into a temporary file and hands the finished file to [upload] when closed; the file is then deleted. */
internal class UploadStream(tmp: File, private val upload: (File) -> Unit) : FileOutputStream(tmp) {
    private val file = tmp
    private var closed = false
    override fun close() {
        if (closed) return
        closed = true
        super.close()
        try { upload(file) } finally { file.delete() }
    }
}

internal fun cleanPath(path: String): String = "/" + path.split('/').filter { it.isNotEmpty() }.joinToString("/")

internal fun failure(service: String, code: Int, what: String, detail: String?): IOException =
    IOException(if (code == 401 || code == 403) "Access denied ($what)${detail?.let { ": $it" } ?: ""}" else "$service error $code ($what)${detail?.let { ": $it" } ?: ""}")

