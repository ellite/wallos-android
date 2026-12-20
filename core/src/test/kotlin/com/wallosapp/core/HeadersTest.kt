package com.wallosapp.core

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HeadersTest {

    @Test
    fun headersGoWithEveryKindOfRequest() {
        val seen = mutableListOf<Pair<String?, String?>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            seen += exchange.requestHeaders.getFirst("Authorization") to exchange.requestHeaders.getFirst("CF-Access-Client-Id")
            val open = exchange.requestHeaders.getFirst("Authorization") != null
            val body = (if (open) """{"success":true}""" else "<html>Log in</html>").toByteArray()
            exchange.sendResponseHeaders(if (open) 200 else 401, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val headers = listOf(Header("Authorization", "Basic abc"), Header("CF-Access-Client-Id", "id.access"))
            val client = ServerClient(url, "key", headers)
            client.call("a.php")
            client.call("b.php", upload = Upload("file", "x", byteArrayOf(1)))
            client.callJson("c.php", JsonObject(emptyMap()))
            client.download("d.png")
            assertEquals(List(4) { "Basic abc" to "id.access" }, seen.toList())

            val refused = assertThrows(ServerException::class.java) { ServerClient(url, "key").call("a.php") }
            assertEquals(ServerException.Problem.BLOCKED, refused.problem)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun signingInSendsNoKeyAndReadsTheRefusalCode() {
        var keyHeader: String? = "unset"
        var sent = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/users/login.php") { exchange ->
            keyHeader = exchange.requestHeaders.getFirst("X-API-Key")
            sent = exchange.requestBody.readBytes().decodeToString()
            val body = (
                if ("totp_code" in sent) """{"success":true,"api_key":"abc"}"""
                else """{"success":false,"code":"totp_required","message":"Send the code"}"""
                ).toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val asked = assertThrows(ServerException::class.java) { signIn(url, emptyList(), "me", "p&ss") }
            assertEquals("totp_required", asked.code)
            assertEquals("abc", signIn(url, emptyList(), "me", "p&ss", " 123456 "))
            assertEquals(null, keyHeader)
            assertEquals("""{"username":"me","password":"p&ss","totp_code":"123456"}""", sent)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun theBrowserCarriesOnlyTheHashOfTheSecret() {
        // The hash was worked out apart from the app.
        val signIn = BrowserSignIn("a-secret-the-app-keeps-to-itself-0123456789", "state-1234")
        assertEquals("https://w.example/app_login.php?challenge=f52q0abm1GF0z-ttmRVE32KN5qpMvXhjnCnqzH6CG8I&state=state-1234&sso=1", signIn.url("https://w.example"))
        val own = BrowserSignIn.create()
        assertEquals(43, own.verifier.length)
        assertEquals(false, own.verifier in own.url("https://w.example"))
    }

    @Test
    fun aRefusedKeyIsToldApartFromOtherRefusals() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = when (exchange.requestURI.path) {
                "/old.php" -> """{"success":false,"title":"Invalid API key"}"""
                "/new.php" -> """{"success":false,"title":"Unauthorized","message":"Invalid API key."}"""
                "/none.php" -> """{"success":false,"title":"Missing API key","message":"API key is required."}"""
                "/admin.php" -> """{"success":false,"title":"Unauthorized","message":"Admin only."}"""
                else -> """{"success":false,"title":"Invalid Fixer API key"}"""
            }.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val client = ServerClient("http://127.0.0.1:${server.address.port}", "key")
            fun problem(path: String) = assertThrows(ServerException::class.java) { client.call(path) }.problem
            for (path in listOf("old.php", "new.php", "none.php")) assertEquals(ServerException.Problem.KEY_REJECTED, problem(path))
            for (path in listOf("admin.php", "fixer.php")) assertEquals(ServerException.Problem.REFUSED, problem(path))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun checksAndStoresHeaders() {
        val checked = checkHeaders(listOf(Header(" Authorization: ", " Basic a:b== "), Header("", " ")))
        assertEquals(listOf(Header("Authorization", "Basic a:b==")), checked)
        assertEquals(checked, decodeHeaders(encodeHeaders(checked)))
        for (bad in listOf(Header("Bad name", "x"), Header("X-API-Key", "x"), Header("host", "x"), Header("A", "x\r\nB: y"), Header("", "x"))) {
            assertEquals(ServerException.Problem.HEADER, assertThrows(ServerException::class.java) { checkHeaders(listOf(bad)) }.problem)
        }
    }
}
