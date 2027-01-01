package com.abyss.tools.auth

import android.net.Uri
import com.abyss.tools.core.common.AbyssServiceChannels
import com.abyss.tools.core.github.DeviceFlowSession
import com.abyss.tools.core.github.DevicePollResult
import com.abyss.tools.core.github.GitHubAccount
import com.abyss.tools.core.github.GitHubAuthController
import com.abyss.tools.core.github.GitHubAccountState
import com.abyss.tools.core.github.GitHubOAuthClient
import com.abyss.tools.core.github.OAuthPending
import com.abyss.tools.core.github.Pkce
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * GitHub 账号绑定仓库（手动 DI 装配于 AbyssApplication）。
 *
 * - 主路径 OAuth 授权码 + PKCE(S256) 经浏览器完成，回调 abyss://oauth/github；
 * - GitHub 要求 client_secret 时可用设备码流程回退；
 * - token 经 [GitHubTokenStore]（Android Keystore AES/GCM）加密落盘；
 * - **每次拿到 token（包括冷启动恢复）都重新向 GitHub /user 复核身份**，
 *   失败即解除绑定，绝不把明文 token 当信任根。
 *
 * 未登录不影响任何既有功能：所有失败只落在「账号」分区状态里。
 */
class GitHubAuthRepository(
    private val client: GitHubOAuthClient,
    private val store: GitHubTokenStore,
) : GitHubAuthController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(GitHubAccountState())
    private var pending: OAuthPending? = null
    private var deviceSession: DeviceFlowSession? = null
    private var devicePollJob: Job? = null

    init {
        restore()
    }

    override fun accountState(): StateFlow<GitHubAccountState> = _state.asStateFlow()

    override fun isConfigured(): Boolean = client.isConfigured()

    /** 冷启动恢复已加密 token，并重新做一次身份复核。 */
    private fun restore() {
        val token = store.load() ?: return
        scope.launch {
            val restoreTokens = com.abyss.tools.core.github.OAuthTokens(accessToken = token)
            val account = runCatching { client.verifyAndBind(restoreTokens) } // 可选登录能力：复核失败即解绑，不阻断主功能
                .getOrNull() // 可选登录能力：坏 token 当未绑定处理
            if (account != null) {
                _state.update { it.copy(user = account.user) }
            } else {
                // token 失效 / 密钥损坏 / 网络不可达：清除本地绑定，诚实回未登录
                store.clear()
                _state.update { it.copy(user = null) }
            }
        }
    }

    override fun beginOAuth(): String? {
        if (!client.isConfigured()) {
            _state.update { it.copy(error = "尚未配置 GITHUB_OAUTH_CLIENT_ID") }
            return null
        }
        val ctx = Pkce.create()
        pending = ctx
        _state.update { it.copy(error = null, message = null) }
        return client.authorizationUrl(ctx.state, ctx.codeChallenge, AbyssServiceChannels.GITHUB_OAUTH_SCOPES)
    }

    override fun handleCallbackUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false // 畸形外部回调安全忽略
        if (uri.scheme != "abyss" || uri.host != "oauth" || uri.path != "/github") return false
        val code = uri.getQueryParameter("code") ?: return false
        val state = uri.getQueryParameter("state")
        val ctx = pending ?: return false
        pending = null
        if (state != ctx.state || System.currentTimeMillis() - ctx.createdAtMs > PENDING_TTL_MS) {
            _state.update { it.copy(error = "授权状态校验失败，请重新发起绑定") }
            return true
        }
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            val result = runCatching { // 授权码换 token / 身份复核失败如实报错，不影响主功能
                client.verifyAndBind(client.exchangeCode(code, ctx.codeVerifier))
            }
            applyAccountResult(result.getOrNull(), result.exceptionOrNull()?.message) // 登录失败如实回错误态
        }
        return true
    }

    override suspend fun startDeviceFlow(): DeviceFlowSession? {
        if (!client.isConfigured()) {
            _state.update { it.copy(error = "尚未配置 GITHUB_OAUTH_CLIENT_ID") }
            return null
        }
        return withContext(Dispatchers.IO) {
            val session = runCatching { // 可选设备流：申请失败如实回错误态，不中断主链
                client.requestDeviceCode(AbyssServiceChannels.GITHUB_OAUTH_SCOPES)
            }.getOrNull() // 可选设备流：失败当未启动处理
            if (session == null) {
                _state.update { it.copy(error = "设备码申请失败，请检查网络或 Client ID") }
                return@withContext null
            }
            deviceSession = session
            _state.update { it.copy(deviceFlow = session, error = null, message = null) }
            startPolling(session)
            session
        }
    }

    override suspend fun pollDeviceFlowOnce() {
        val session = deviceSession ?: return
        val result = withContext(Dispatchers.IO) {
            runCatching { client.pollDeviceToken(session.deviceCode) }.getOrNull() // 轮询失败如实回错误态
        }
        when (result) {
            null -> _state.update { it.copy(error = "设备码轮询失败，请检查网络") }
            DevicePollResult.Pending -> Unit
            is DevicePollResult.SlowDown -> {
                deviceSession = session.copy(intervalSeconds = result.intervalSeconds)
                _state.update { it.copy(deviceFlow = deviceSession) }
            }
            is DevicePollResult.Success -> applyAccountResult(result.account, null)
            DevicePollResult.Denied -> {
                cancelDeviceFlow()
                _state.update { it.copy(error = "设备授权已拒绝") }
            }
            DevicePollResult.Expired -> {
                cancelDeviceFlow()
                _state.update { it.copy(error = "设备码已过期，请重新获取") }
            }
            is DevicePollResult.Failed -> {
                cancelDeviceFlow()
                _state.update { it.copy(error = result.message) }
            }
        }
    }

    private fun startPolling(session: DeviceFlowSession) {
        devicePollJob?.cancel()
        devicePollJob = scope.launch {
            var interval = session.intervalSeconds
            while (deviceSession != null && System.currentTimeMillis() < session.expiresAtMs) {
                kotlinx.coroutines.delay(interval * 1_000L)
                val current = deviceSession ?: break
                when (val result = runCatching { // 轮询失败如实回错误态并终止本轮设备流
                    client.pollDeviceToken(current.deviceCode)
                }.getOrNull()) { // 可选登录失败不中断主功能
                    is DevicePollResult.Success -> {
                        applyAccountResult(result.account, null)
                        break
                    }
                    is DevicePollResult.SlowDown -> interval = result.intervalSeconds
                    DevicePollResult.Denied -> {
                        cancelDeviceFlow()
                        _state.update { it.copy(error = "设备授权已拒绝") }
                        break
                    }
                    DevicePollResult.Expired -> {
                        cancelDeviceFlow()
                        _state.update { it.copy(error = "设备码已过期，请重新获取") }
                        break
                    }
                    is DevicePollResult.Failed -> {
                        cancelDeviceFlow()
                        _state.update { it.copy(error = result.message) }
                        break
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun applyAccountResult(account: GitHubAccount?, error: String?) {
        devicePollJob?.cancel()
        devicePollJob = null
        deviceSession = null
        if (account != null) {
            store.save(account.accessToken)
            _state.update {
                it.copy(user = account.user, busy = false, deviceFlow = null, error = null, message = "已绑定 @${account.user.login}")
            }
        } else {
            _state.update {
                it.copy(busy = false, deviceFlow = null, error = error ?: "GitHub 登录或身份复核失败")
            }
        }
    }

    override fun cancelDeviceFlow() {
        devicePollJob?.cancel()
        devicePollJob = null
        deviceSession = null
        _state.update { it.copy(deviceFlow = null) }
    }

    override fun unbind() {
        cancelDeviceFlow()
        pending = null
        store.clear()
        _state.update { GitHubAccountState(message = "已解除绑定") }
    }

    private companion object {
        const val PENDING_TTL_MS = 10 * 60 * 1_000L
    }
}
