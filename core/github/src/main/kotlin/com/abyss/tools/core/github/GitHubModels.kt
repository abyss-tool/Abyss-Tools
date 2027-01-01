// GitHub 身份与协作客户端（纯 JVM · 可单测 · CI 零 Android 依赖）。
// 登录定位为「按需授权的能力开关」：不登录 = 现有功能一个不少；登录失败 /
// token 过期 / 限流一律按未登录处理，绝不静默降级成校验通过。
package com.abyss.tools.core.github

import kotlinx.serialization.Serializable

/** GitHub 用户身份（`GET /user`，scope `read:user`）。 */
@Serializable
data class GitHubUser(
    val id: Long,
    val login: String,
    val name: String? = null,
    val avatarUrl: String? = null,
    val htmlUrl: String? = null,
)

/** OAuth 令牌交换结果。 */
@Serializable
data class OAuthTokens(
    val accessToken: String,
    val tokenType: String = "bearer",
    val scope: String = "",
)

/** 登录态快照（null user = 有 token 但未验证身份，UI 按「未登录」展示）。 */
data class GitHubAuthState(
    val token: String?,
    val user: GitHubUser?,
) {
    val isLoggedIn: Boolean get() = !token.isNullOrBlank() && user != null

    /** #506：公开 StateFlow 的 toString 不得泄露 token（日志 / 调试转储）。 */
    override fun toString(): String = "GitHubAuthState(token=${if (token.isNullOrBlank()) "null" else "***"}, user=${user?.login})"
}

/** 登录过程错误（人话 message，fail-closed 不猜测）。 */
class GitHubAuthException(message: String, val reason: Reason) : Exception(message) {
    enum class Reason { STATE_MISMATCH, EXCHANGE_FAILED, CLIENT_SECRET_REQUIRED, DEVICE_DENIED, DEVICE_EXPIRED, NETWORK, IDENTITY }
}

/** Device Flow 首步响应。 */
data class DeviceCodeResponse(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val intervalSeconds: Int,
    val expiresInSeconds: Int,
)

/** 一次登录请求：授权 URL + 待回传的 PKCE verifier / state。 */
data class LoginRequest(
    val authorizeUrl: String,
    val state: String,
    val codeVerifier: String,
)
