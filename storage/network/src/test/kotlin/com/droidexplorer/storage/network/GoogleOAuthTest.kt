package com.droidexplorer.storage.network

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URL
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GoogleOAuthTest {
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(60)
    @Test fun pkceChallengeMatchesTheRfcExample() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", GoogleOAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test fun theRedirectLineGivesCodeAndState() {
        val p = GoogleOAuth.parseRedirect("GET /?code=4%2F0AbC&state=xyz&scope=drive HTTP/1.1")
        assertEquals("4/0AbC", p["code"]); assertEquals("xyz", p["state"])
        assertTrue(GoogleOAuth.parseRedirect("GET / HTTP/1.1").isEmpty())
    }

    @Test fun theSignInAddressAsksForOfflineDriveAccess() {
        val u = GoogleOAuth("my id", "s").authUrl("http://127.0.0.1:5", "ch", "st")
        assertTrue(u.contains("client_id=my+id") && u.contains("code_challenge_method=S256") && u.contains("access_type=offline") && u.contains("auth%2Fdrive"))
    }

    @Test fun signInWaitsForTheBrowserAndTradesTheCode() {
        var form = ""
        val token = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        token.createContext("/token") { ex ->
            form = String(ex.requestBody.readBytes())
            val b = """{"access_token":"A","refresh_token":"R","expires_in":3600}""".toByteArray()
            ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) }
        }
        token.start()
        try {
            val auth = GoogleOAuth("cid", "sec", tokenEndpoint = "http://127.0.0.1:${token.address.port}/token")
            val t = auth.signIn(timeoutSeconds = 20) { url ->
                val q = url.substringAfter('?').split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                val redirect = q.getValue("redirect_uri")
                Thread { URL("$redirect/?code=CODE1&state=${q.getValue("state")}").readText() }.start()
            }
            assertEquals("A", t.accessToken); assertEquals("R", t.refreshToken)
            assertTrue(form.contains("code=CODE1") && form.contains("code_verifier=") && form.contains("client_secret=sec"))
        } finally { token.stop(0) }
    }

    @Test fun aRefusedSignInIsReported() {
        val auth = GoogleOAuth("cid", "sec", tokenEndpoint = "http://127.0.0.1:1/token")
        try {
            auth.signIn(timeoutSeconds = 20) { url ->
                val redirect = URLDecoder.decode(url.substringAfter("redirect_uri=").substringBefore('&'), "UTF-8")
                Thread { URL("$redirect/?error=access_denied").readText() }.start()
            }
            fail()
        } catch (e: java.io.IOException) { assertTrue(e.message!!.contains("access_denied")) }
    }

    @Test fun miniJsonReadsNestedData() {
        val v = MiniJson.obj(MiniJson.parse("""{"a":[1,2.5,"x\n\u0041",true,null],"b":{"c":"d"}}"""))
        assertEquals(listOf(1L, 2.5, "x\nA", true, null), v["a"])
        assertEquals("d", MiniJson.obj(v["b"])["c"])
        assertEquals("""{"k":"a\"b"}""", MiniJson.write(mapOf("k" to "a\"b")))
    }
}
