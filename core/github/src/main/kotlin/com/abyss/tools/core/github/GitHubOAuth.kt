// GitHub OAuth（Authorization Code + PKCE S256 主路径；Device Flow 无 secret 回退）。
// client_secret 绝不入 APK：交换失败且 GitHub 要求凭据时，抛出
// CLIENT_SECRET_REQUIRED 让宿主切换到 Device Flow（官方无 secret 的合规路径）。
package com.abyss.tools.core.github

import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

object GitHubOAuth {
    const val AUTHORIZE_URL = "https://github.com/login/oauth/authorize"
    const val TOKEN_URL = "https://github.com/login/oauth/access_token"
    const val DEVICE_CODE_URL = "https://github.com/login/device/code"

    /** 反向域名回调 scheme（AndroidManifest 的 intent-filter 同源）。 */
    const val REDIRECT_URI = "abyss://oauth/github"

    /** 最小 scope：身份只读 + 公开仓 issue（反馈提交）；不申请 repo / admin。 */
    const val DEFAULT_SCOPES = "read:user public_repo"

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    // ── PKCE（RFC 7636）────────────────────────────────────────────────────

    /** 生成 43–128 字符的 code_verifier（URL-safe 随机）。 */
    fun generateVerifier(): String {
        val bytes = ByteArray(64)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** S256：BASE64URL(SHA-256(verifier))，无填充。 */
    fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun generateState(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** 授权 URL：state 防 CSRF，code_challenge_method=S256（GitHub 唯一接受的方法）。 */
    fun buildAuthorizeUrl(clientId: String, redirectUri: String, scopes: String, state: String, challenge: String): String {
        require(clientId.isNotBlank()) { "GitHub OAuth client_id 未配置" }
        return AUTHORIZE_URL +
            "?client_id=" + urlEncode(clientId) +
            "&redirect_uri=" + urlEncode(redirectUri) +
            "&scope=" + urlEncode(scopes) +
            "&state=" + urlEncode(state) +
            "&code_challenge=" + urlEncode(challenge) +
            "&code_challenge_method=S256" +
            "&allow_signup=false"
    }

    fun startLogin(clientId: String, redirectUri: String = REDIRECT_URI, scopes: String = DEFAULT_SCOPES): LoginRequest {
        val verifier = generateVerifier()
        val state = generateState()
        return LoginRequest(
            authorizeUrl = buildAuthorizeUrl(clientId, redirectUri, scopes, state, codeChallenge(verifier)),
            state = state,
            codeVerifier = verifier,
        )
    }

    // ── 令牌交换 ───────────────────────────────────────────────────────────

    /**
     * 用授权码换 token（PKCE）。[clientSecret] 为 null / 空时按公开客户端处理；
     * GitHub 若仍要求凭据，抛 [GitHubAuthException]（CLIENT_SECRET_REQUIRED）。
     */
    suspend fun exchangeCode(
        client: OkHttpClient,
        clientId: String,
        code: String,
        codeVerifier: String,
        clientSecret: String? = null,
    ): OAuthTokens = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", codeVerifier)
            .add("redirect_uri", REDIRECT_URI)
        if (!clientSecret.isNullOrBlank()) form.add("client_secret", clientSecret)
        val body = executeForm(client, TOKEN_URL, form.build())
        val obj = parseObject(body)
        val token = obj["access_token"]?.jsonPrimitive?.content
        if (!token.isNullOrBlank()) {
            OAuthTokens(
                accessToken = token,
                tokenType = obj["token_type"]?.jsonPrimitive?.content ?: "bearer",
                scope = obj["scope"]?.jsonPrimitive?.content ?: "",
            )
        } else {
            val error = obj["error"]?.jsonPrimitive?.content ?: "unknown"
            val desc = obj["error_description"]?.jsonPrimitive?.content ?: error
            val reason = if (error.contains("client", ignoreCase = true) || error == "incorrect_client_credentials") {
                GitHubAuthException.Reason.CLIENT_SECRET_REQUIRED
            } else {
                GitHubAuthException.Reason.EXCHANGE_FAILED
            }
            throw GitHubAuthException("GitHub 令牌交换失败：$desc", reason)
        }
    }

    // ── Device Flow（无 secret 回退）───────────────────────────────────────

    suspend fun requestDeviceCode(
        client: OkHttpClient,
        clientId: String,
        scopes: String = DEFAULT_SCOPES,
    ): DeviceCodeResponse = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().add("client_id", clientId).add("scope", scopes).build()
        val obj = parseObject(executeForm(client, DEVICE_CODE_URL, form))
        val deviceCode = obj["device_code"]?.jsonPrimitive?.content
        if (deviceCode.isNullOrBlank()) {
            throw GitHubAuthException("GitHub 未返回设备码（OAuth App 需在设置中启用 Device Flow）", GitHubAuthException.Reason.DEVICE_DENIED)
        }
        DeviceCodeResponse(
            deviceCode = deviceCode,
            userCode = obj["user_code"]?.jsonPrimitive?.content ?: "",
            verificationUri = obj["verification_uri"]?.jsonPrimitive?.content ?: "https://github.com/login/device",
            intervalSeconds = obj["interval"]?.jsonPrimitive?.content?.toIntOrNull() ?: 5,
            expiresInSeconds = obj["expires_in"]?.jsonPrimitive?.content?.toIntOrNull() ?: 900,
        )
    }

    /**
     * 轮询设备令牌：authorization_pending 继续、slow_down 加 5s、expired / denied 抛错。
     * [onPending] 每次轮询回调（UI 可展示「等待授权…」）。
     */
    suspend fun pollDeviceToken(
        client: OkHttpClient,
        clientId: String,
        device: DeviceCodeResponse,
        onPending: (Int) -> Unit = {},
    ): OAuthTokens = withContext(Dispatchers.IO) {
        var interval = device.intervalSeconds.coerceAtLeast(1)
        val deadline = System.currentTimeMillis() + device.expiresInSeconds * 1000L
        var attempt = 0
        while (System.currentTimeMillis() < deadline) {
            delay(interval * 1000L)
            attempt++
            onPending(attempt)
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("device_code", device.deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .build()
            val obj = parseObject(executeForm(client, TOKEN_URL, form))
            val token = obj["access_token"]?.jsonPrimitive?.content
            if (!token.isNullOrBlank()) {
                return@withContext OAuthTokens(
                    accessToken = token,
                    tokenType = obj["token_type"]?.jsonPrimitive?.content ?: "bearer",
                    scope = obj["scope"]?.jsonPrimitive?.content ?: "",
                )
            }
            when (obj["error"]?.jsonPrimitive?.content) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                "expired_token" -> throw GitHubAuthException("设备码已过期，请重新开始登录", GitHubAuthException.Reason.DEVICE_EXPIRED)
                "access_denied" -> throw GitHubAuthException("已取消授权", GitHubAuthException.Reason.DEVICE_DENIED)
            }
        }
        throw GitHubAuthException("设备码已过期，请重新开始登录", GitHubAuthException.Reason.DEVICE_EXPIRED)
    }

    // ── 内部 ───────────────────────────────────────────────────────────────

    /** #503：强制门户 / 代理返回 HTML 等非 JSON 体 → 统一按网络错误处理，绝不崩溃。 */
    private fun parseObject(raw: String): kotlinx.serialization.json.JsonObject = try {
        json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject
            ?: throw IllegalArgumentException("响应不是 JSON 对象")
    } catch (e: Exception) {
        throw GitHubAuthException("GitHub 返回了无法解析的响应（网络被劫持或服务异常）", GitHubAuthException.Reason.NETWORK)
    }

    private fun executeForm(client: OkHttpClient, url: String, body: FormBody): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Abyss-Tools")
            .post(body)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful && text.isBlank()) {
                    throw IOException("GitHub HTTP ${response.code}")
                }
                return text
            }
        } catch (e: Exception) {
            throw GitHubAuthException("网络错误：${e.message ?: e.javaClass.simpleName}", GitHubAuthException.Reason.NETWORK)
        }
    }

    private fun urlEncode(raw: String): String =
        java.net.URLEncoder.encode(raw, Charsets.US_ASCII.name())
}
