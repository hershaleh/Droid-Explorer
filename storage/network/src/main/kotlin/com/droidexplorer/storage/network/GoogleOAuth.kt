package com.droidexplorer.storage.network

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** The tokens Google gives after sign-in. [refreshToken] is kept; [accessToken] lasts about an hour. */
data class GoogleTokens(val accessToken: String, val refreshToken: String?, val expiresInSeconds: Long)

/**
 * Sign-in to Google with the user's own OAuth client of type "Desktop app" (authorization code + PKCE, answered on a
 * temporary local address). Nothing here belongs to a shared app registration, so Google's limits for shared apps do not apply.
 */
class GoogleOAuth(
    private val clientId: String,
    private val clientSecret: String,
    private val authEndpoint: String = "https://accounts.google.com/o/oauth2/v2/auth",
    private val tokenEndpoint: String = "https://oauth2.googleapis.com/token",
    private val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build(),
    /** The scope asked for at sign-in. */
    private val scope: String = DRIVE_SCOPE,
    /** Extra query text for the sign-in address (starts with "&"); Google and Dropbox each need their own way to ask for a long-lived sign-in. */
    private val extraAuthParams: String = "&access_type=offline&prompt=consent",
    /** The host name used in the local return address. */
    private val redirectHost: String = "127.0.0.1",
    /** Shown in error messages. */
    private val provider: String = "Google",
) {
    companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private fun b64url(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

        fun newVerifier(): String = b64url(ByteArray(48).also { SecureRandom().nextBytes(it) })
        fun challenge(verifier: String): String = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        fun newState(): String = b64url(ByteArray(16).also { SecureRandom().nextBytes(it) })

        /** Reads the "code" and "state" from the request line of the browser's redirect ("GET /?code=..&state=.. HTTP/1.1"). */
        fun parseRedirect(requestLine: String): Map<String, String> {
            val target = requestLine.split(' ').getOrNull(1) ?: return emptyMap()
            val q = target.substringAfter('?', "")
            if (q.isEmpty()) return emptyMap()
            return q.split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        }
    }

    fun authUrl(redirectUri: String, challenge: String, state: String, scope: String = this.scope): String =
        authEndpoint + "?response_type=code&client_id=" + enc(clientId) + "&redirect_uri=" + enc(redirectUri) +
            "&scope=" + enc(scope) + "&code_challenge=" + enc(challenge) + "&code_challenge_method=S256&state=" + enc(state) +
            extraAuthParams

    fun exchange(code: String, verifier: String, redirectUri: String): GoogleTokens =
        token(FormBody.Builder().add("grant_type", "authorization_code").add("code", code).add("code_verifier", verifier).add("redirect_uri", redirectUri))

    fun refresh(refreshToken: String): GoogleTokens =
        token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refreshToken)).let { it.copy(refreshToken = it.refreshToken ?: refreshToken) }

    private fun token(form: FormBody.Builder): GoogleTokens {
        form.add("client_id", clientId)
        if (clientSecret.isNotEmpty()) form.add("client_secret", clientSecret)
        http.newCall(Request.Builder().url(tokenEndpoint).post(form.build()).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            val json = runCatching { MiniJson.obj(MiniJson.parse(body)) }.getOrDefault(emptyMap())
            if (!r.isSuccessful) {
                val why = json["error_description"] ?: json["error"] ?: "HTTP ${r.code}"
                throw IOException("$provider sign-in failed: $why")
            }
            val access = json["access_token"] as? String ?: throw IOException("$provider sign-in failed: no access token")
            return GoogleTokens(access, json["refresh_token"] as? String, (json["expires_in"] as? Number)?.toLong() ?: 3600)
        }
    }

    /**
     * A one-time listener on 127.0.0.1 that waits for the browser to come back with the code. [open] is called with the
     * sign-in address (the app opens the browser there). Blocks up to [timeoutSeconds]; returns the tokens.
     */
    fun signIn(timeoutSeconds: Int = 180, open: (String) -> Unit): GoogleTokens {
        val verifier = newVerifier()
        val state = newState()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = timeoutSeconds * 1000
            val redirect = "http://$redirectHost:${server.localPort}"
            open(authUrl(redirect, challenge(verifier), state))
            while (true) {
                val client = try { server.accept() } catch (e: java.net.SocketTimeoutException) { throw IOException("Sign-in timed out") }
                client.use { s ->
                    val line = s.getInputStream().bufferedReader().readLine().orEmpty()
                    val params = parseRedirect(line)
                    val ok = params["code"] != null && params["state"] == state
                    val page = if (ok) "Signed in. You can close this page and return to Droid Explorer." else "Sign-in was not completed."
                    val html = "<html><meta charset=utf-8><body style=\"font-family:sans-serif;padding:2em\">$page</body></html>"
                    s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\nContent-Length: ${html.toByteArray().size}\r\n\r\n$html").toByteArray())
                    s.getOutputStream().flush()
                    if (params["error"] != null) throw IOException("$provider sign-in refused: ${params["error"]}")
                    if (ok) return exchange(params.getValue("code"), verifier, redirect)
                }
            }
        }
    }
}
