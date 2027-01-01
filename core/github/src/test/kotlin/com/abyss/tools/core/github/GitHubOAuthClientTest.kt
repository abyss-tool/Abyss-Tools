package com.abyss.tools.core.github

import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本机 HttpServer 实测 OAuth 授权码 + PKCE / 设备流 / 身份复核链路。 */
class GitHubOAuthClientTest {

    private fun withServer(
        handler: (String, String, Map<String, String>, Map<String, List<String>>) -> Pair<Int, String>,
        block: (GitHubOAuthClient.Endpoints) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val body = exchange.requestBody.bufferedReader().use { it.readText() }
            val form = body.split("&").filter { it.contains("=") }.associate {
                val (k, v) = it.split("=", limit = 2)
                k to java.net.URLDecoder.decode(v, "UTF-8")
            }
            val (code, resp) = handler(path, exchange.requestMethod, form, exchange.requestHeaders)
            val bytes = resp.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block(
                GitHubOAuthClient.Endpoints(
                    authorize = "$base/authorize",
                    token = "$base/token",
                    deviceCode = "$base/device/code",
                    user = "$base/user",
                ),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `授权 URL 含 PKCE S256 与 state 且不含 client_secret`() {
        val client = GitHubOAuthClient(
            clientId = "Iv1.test-client",
            clientSecret = "secret-should-not-appear",
            endpoints = GitHubOAuthClient.Endpoints(),
        )
        val url = client.authorizationUrl("state123", "challenge123", "read:user")
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("state=state123"))
        assertTrue(url.contains("redirect_uri=abyss%3A%2F%2Foauth%2Fgithub"))
        assertFalse(url.contains("secret-should-not-appear"))
    }

    @Test
    fun `授权码换 token 后每次都重新向用户端点验身份`() {
        var userCalls = 0
        withServer({ path, _, form, headers ->
            when (path) {
                "/token" -> {
                    assertEquals("authorization_code", form["grant_type"])
                    assertFalse(form.containsKey("client_secret")) // 主路径不发送密钥
                    200 to """{"access_token":"gho_test","token_type":"bearer","scope":"read:user"}"""
                }
                "/user" -> {
                    userCalls++
                    assertEquals(listOf("Bearer gho_test"), headers["Authorization"])
                    200 to """{"id":42,"login":"meng411722","name":"Meng","avatar_url":"https://example.com/a.png"}"""
                }
                else -> 404 to "{}"
            }
        }) { endpoints ->
            val client = GitHubOAuthClient(clientId = "Iv1.test", clientSecret = "", endpoints = endpoints)
            val tokens = client.exchangeCode("code123", Pkce.codeVerifier())
            val account = client.verifyAndBind(tokens)
            assertEquals("meng411722", account.user.login)
            assertEquals(42L, account.user.id)
            assertEquals(1, userCalls)
            // 再次验证同样发起独立请求（每次拿 token 都重新验身份）
            client.verifyAndBind(tokens)
            assertEquals(2, userCalls)
        }
    }

    @Test
    fun `设备流处理 pending slow_down denied 与成功`() {
        var calls = 0
        withServer({ path, _, form, _ ->
            when (path) {
                "/device/code" -> 200 to """{"device_code":"dc1","user_code":"ABCD-1234","verification_uri":"https://github.com/login/device","interval":5,"expires_in":900}"""
                "/token" -> {
                    calls++
                    assertEquals("urn:ietf:params:oauth:grant-type:device_code", form["grant_type"])
                    when (calls) {
                        1 -> 200 to """{"error":"authorization_pending"}"""
                        2 -> 200 to """{"error":"slow_down","interval":10}"""
                        3 -> 200 to """{"error":"access_denied"}"""
                        else -> 200 to """{"access_token":"ghu_device"}"""
                    }
                }
                "/user" -> 200 to """{"id":7,"login":"device-user"}"""
                else -> 404 to "{}"
            }
        }) { endpoints ->
            val client = GitHubOAuthClient(clientId = "Iv1.test", clientSecret = "secret", endpoints = endpoints)
            val session = client.requestDeviceCode("read:user")
            assertEquals("ABCD-1234", session.userCode)
            assertEquals(5, session.intervalSeconds)
            assertEquals(DevicePollResult.Pending, client.pollDeviceToken(session.deviceCode))
            val slow = client.pollDeviceToken(session.deviceCode)
            assertTrue(slow is DevicePollResult.SlowDown && slow.intervalSeconds == 10)
            assertEquals(DevicePollResult.Denied, client.pollDeviceToken(session.deviceCode))
            val ok = client.pollDeviceToken(session.deviceCode)
            assertTrue(ok is DevicePollResult.Success && ok.account.user.login == "device-user")
        }
    }

    @Test
    fun `身份复核失败 fail-closed 不产生账号`() {
        withServer({ path, _, _, _ ->
            when (path) {
                "/token" -> 200 to """{"access_token":"bad"}"""
                "/user" -> 401 to """{"message":"Bad credentials"}"""
                else -> 404 to "{}"
            }
        }) { endpoints ->
            val client = GitHubOAuthClient(clientId = "Iv1.test", endpoints = endpoints)
            val tokens = client.exchangeCode("code", Pkce.codeVerifier())
            assertThrows(IOException::class.java) { client.verifyAndBind(tokens) }
        }
    }
}
