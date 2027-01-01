package com.abyss.tools.core.github

import com.abyss.tools.core.common.AbyssServiceChannels
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * GitHub OAuth 协议客户端（纯 JVM，零 Android 依赖）。
 *
 * 主路径：Authorization Code + PKCE(S256)，不发送 client_secret；
 * 回退路径：GitHub OAuth App 要求 client_secret 时启用 Device Flow，
 * client_secret 由 [AbyssServiceChannels.GITHUB_OAUTH_CLIENT_SECRET] 提供。
 *
 * 身份纪律：**每次拿到 token 都重新调用 [verifyIdentity]**（GET /user），
 * 验证失败即抛错，绝不把「拿到 token」直接当成绑定成功。
 *
 * @param endpoints 可注入的端点，便于 JVM 单测用本机 HttpServer 实测全流程
 */
class GitHubOAuthClient(
    private val clientId: String = AbyssServiceChannels.GITHUB_OAUTH_CLIENT_ID,
    private val clientSecret: String = AbyssServiceChannels.GITHUB_OAUTH_CLIENT_SECRET,
    private val redirectUri: String = AbyssServiceChannels.GITHUB_OAUTH_REDIRECT_URI,
    private val endpoints: Endpoints = Endpoints(),
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {

    data class Endpoints(
        val authorize: String = AbyssServiceChannels.GITHUB_OAUTH_AUTHORIZE_URL,
        val token: String = AbyssServiceChannels.GITHUB_OAUTH_TOKEN_URL,
        val deviceCode: String = AbyssServiceChannels.GITHUB_OAUTH_DEVICE_CODE_URL,
        val user: String = AbyssServiceChannels.GITHUB_API_USER_URL,
    )

    fun isConfigured(): Boolean = clientId.isNotBlank()

    /** 授权码 + PKCE(S256) 授权 URL（state 绑定防 CSRF）。 */
    fun authorizationUrl(state: String, codeChallenge: String, scopes: String): String {
        require(isConfigured()) { "未配置 GITHUB_OAUTH_CLIENT_ID" }
        val url = endpoints.authorize.toHttpUrlOrNull()
            ?: throw IOException("非法授权端点：${endpoints.authorize}")
        return url.newBuilder()
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("scope", scopes)
            .addQueryParameter("state", state)
            .addQueryParameter("code_challenge", codeChallenge)
            .addQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
    }

    /** 用授权码 + code_verifier 换 token（主路径，PKCE 无 client_secret）。 */
    fun exchangeCode(code: String, codeVerifier: String): OAuthTokens {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("redirect_uri", redirectUri)
            .add("code_verifier", codeVerifier)
            .add("grant_type", "authorization_code")
            .apply { if (clientSecret.isNotBlank()) add("client_secret", clientSecret) }
            .build()
        return postForm(endpoints.token, body) { parseTokens(it) }
    }

    /** 申请设备码（GitHub Device Flow 回退）。 */
    fun requestDeviceCode(scopes: String): DeviceFlowSession {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("scope", scopes)
            .apply { if (clientSecret.isNotBlank()) add("client_secret", clientSecret) }
            .build()
        return postForm(endpoints.deviceCode, body) { text ->
            val resp = json.decodeFromString<DeviceCodeResponse>(text)
            DeviceFlowSession(
                deviceCode = resp.deviceCode,
                userCode = resp.userCode,
                verificationUri = resp.verificationUri,
                intervalSeconds = resp.interval.coerceAtLeast(1),
                expiresAtMs = System.currentTimeMillis() + resp.expiresIn * 1_000L,
            )
        }
    }

    /** 设备码轮询一次：pending / slow_down / success / denied / expired。 */
    fun pollDeviceToken(deviceCode: String): DevicePollResult {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("device_code", deviceCode)
            .add("grant_type", DEVICE_GRANT_TYPE)
            .apply { if (clientSecret.isNotBlank()) add("client_secret", clientSecret) }
            .build()
        val request = Request.Builder()
            .url(endpoints.token)
            .header("Accept", "application/json")
            .post(body)
            .build()
        return http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val errorObj = runCatching { json.decodeFromString<OAuthErrorResponse>(text) }.getOrNull() // 非错误 JSON 按成功响应继续解析
            if (errorObj != null && !errorObj.error.isNullOrBlank()) {
                return@use when (errorObj.error) {
                    "authorization_pending" -> DevicePollResult.Pending
                    "slow_down" -> DevicePollResult.SlowDown(errorObj.interval?.coerceAtLeast(5) ?: 5)
                    "access_denied" -> DevicePollResult.Denied
                    "expired_token" -> DevicePollResult.Expired
                    else -> DevicePollResult.Failed(errorObj.errorDescription ?: errorObj.error)
                }
            }
            if (!response.isSuccessful) {
                return@use DevicePollResult.Failed("HTTP ${response.code}")
            }
            DevicePollResult.Success(verifyAndBind(parseTokens(text)))
        }
    }

    /**
     * 身份复核：每次拿到 token 都调 GET /user，验证通过才构成可绑定账号。
     * 任何非 2xx / 解析异常都 fail-closed 抛 [IOException]。
     */
    fun verifyIdentity(accessToken: String): GitHubUser {
        val request = Request.Builder()
            .url(endpoints.user)
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer $accessToken")
            .header("User-Agent", "abyss-tools")
            .get()
            .build()
        return http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("GitHub 身份复核失败（HTTP ${response.code}）")
            }
            val user = json.decodeFromString<GitHubUser>(text)
            if (user.id <= 0 || user.login.isBlank()) {
                throw IOException("GitHub 身份响应缺少有效 id / login")
            }
            user
        }
    }

    /** 拿到 token 后立刻复核身份（唯一产出可绑定账号的入口）。 */
    fun verifyAndBind(tokens: OAuthTokens): GitHubAccount =
        GitHubAccount(user = verifyIdentity(tokens.accessToken), accessToken = tokens.accessToken)

    private fun <T> postForm(url: String, body: FormBody, parse: (String) -> T): T {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "abyss-tools")
            .post(body)
            .build()
        return http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val error = runCatching { json.decodeFromString<OAuthErrorResponse>(text) }.getOrNull() // 非错误 JSON 按成功响应继续解析
            if (error != null && !error.error.isNullOrBlank()) {
                throw GitHubOAuthException(error.error, error.errorDescription ?: error.error)
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} <- $url")
            parse(text)
        }
    }

    private fun parseTokens(text: String): OAuthTokens {
        val tokens = json.decodeFromString<OAuthTokens>(text)
        if (tokens.accessToken.isBlank()) throw IOException("GitHub 未返回 access_token")
        return tokens
    }

    @Serializable
    private data class DeviceCodeResponse(
        @SerialName("device_code") val deviceCode: String,
        @SerialName("user_code") val userCode: String,
        @SerialName("verification_uri") val verificationUri: String,
        val interval: Int,
        @SerialName("expires_in") val expiresIn: Long,
    )

    @Serializable
    private data class OAuthErrorResponse(
        val error: String? = null,
        @SerialName("error_description") val errorDescription: String? = null,
        val interval: Int? = null,
    )

    private companion object {
        const val DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
        val json = Json { ignoreUnknownKeys = true }
    }
}
