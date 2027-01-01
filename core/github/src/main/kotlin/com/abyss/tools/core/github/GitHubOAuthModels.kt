package com.abyss.tools.core.github

import java.io.IOException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GitHub 身份（GET /user 实测，不缓存为信任根）。 */
@Serializable
data class GitHubUser(
    val id: Long,
    val login: String,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

/** OAuth token 响应（主路径与设备流共用）。 */
@Serializable
data class OAuthTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "bearer",
    val scope: String? = null,
)

/** 已通过身份复核的账号（token 仅内存态，落盘必须由宿主的 Keystore 加密）。 */
data class GitHubAccount(
    val user: GitHubUser,
    val accessToken: String,
)

/** 授权码 + PKCE 待回调上下文（state 绑定防 CSRF）。 */
data class OAuthPending(
    val state: String,
    val codeVerifier: String,
    val codeChallenge: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/** 设备码流程会话（UI 展示 user_code 与 verification_uri）。 */
data class DeviceFlowSession(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val intervalSeconds: Int,
    val expiresAtMs: Long,
)

/** 设备码轮询结果（纯状态，不含异常栈）。 */
sealed interface DevicePollResult {
    data class Success(val account: GitHubAccount) : DevicePollResult
    data object Pending : DevicePollResult
    data class SlowDown(val intervalSeconds: Int) : DevicePollResult
    data object Denied : DevicePollResult
    data object Expired : DevicePollResult
    data class Failed(val message: String) : DevicePollResult
}

/** 设置页「账号」分区消费的状态模型。 */
data class GitHubAccountState(
    val user: GitHubUser? = null,
    val busy: Boolean = false,
    val deviceFlow: DeviceFlowSession? = null,
    val error: String? = null,
    val message: String? = null,
)

/** 宿主装配层实现的账号控制器（feature:settings 不反向依赖 app）。 */
interface GitHubAuthController {
    fun accountState(): StateFlow<GitHubAccountState>
    fun isConfigured(): Boolean
    /** 返回供浏览器打开的授权 URL；未配置 Client ID 返回 null。 */
    fun beginOAuth(): String?
    /** 处理 abyss://oauth/github?code=...&state=...；返回是否由本回调消费。 */
    fun handleCallbackUrl(url: String): Boolean
    suspend fun startDeviceFlow(): DeviceFlowSession?
    suspend fun pollDeviceFlowOnce()
    fun cancelDeviceFlow()
    fun unbind()
}

/** OAuth 协议错误（GitHub 返回 error + error_description）。 */
class GitHubOAuthException(
    val errorCode: String,
    override val message: String,
) : IOException(message)
