// 登录编排：PKCE 主路径 → 回调换 token → 验证身份 → **应用内确认**后才落盘
//（#506：自定义 scheme 可被劫持，确认步骤阻断「攻击者账号被绑定」）。
// PKCE 请求持久化（#503）：浏览器授权期间进程被回收也能完成回调。
package com.abyss.tools.core.github

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

interface GitHubTokenStore {
    fun save(token: String)
    fun load(): String?
    fun clear()
}

/** 登录中间态持久化（state + verifier + 时间戳），10 分钟 TTL。 */
interface GitHubLoginStateStore {
    fun savePending(state: String, codeVerifier: String, createdAtMillis: Long)
    fun loadPending(): PendingLogin?
    fun clearPending()
}

data class PendingLogin(val state: String, val codeVerifier: String, val createdAtMillis: Long)

class GitHubAuthManager(
    private val client: OkHttpClient,
    private val store: GitHubTokenStore,
    private val loginStateStore: GitHubLoginStateStore,
    private val clientId: String,
) {
    val api: GitHubApiClient = GitHubApiClient(client)

    private val _state = MutableStateFlow(GitHubAuthState(token = null, user = null))
    val state: StateFlow<GitHubAuthState> = _state

    /** 上一次 code 交换因「需要 client_secret」失败 → UI 自动切设备码登录。 */
    private val _recommendDeviceFlow = MutableStateFlow(false)
    val recommendDeviceFlow: StateFlow<Boolean> = _recommendDeviceFlow

    /** 回调已验证身份、等待用户确认的 token（确认前不落盘）。 */
    @Volatile
    private var unconfirmedToken: String? = null
    @Volatile
    private var unconfirmedUser: GitHubUser? = null

    val isConfigured: Boolean get() = clientId.isNotBlank()

    /** 第一步：生成 PKCE 请求并持久化，宿主用浏览器打开 [LoginRequest.authorizeUrl]。 */
    fun startLogin(): Result<LoginRequest> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("GitHub OAuth client_id 未配置（请联系作者在仓库 Secret 配置 GITHUB_OAUTH_CLIENT_ID）"))
        }
        val request = GitHubOAuth.startLogin(clientId)
        loginStateStore.savePending(request.state, request.codeVerifier, System.currentTimeMillis())
        return Result.success(request)
    }

    /**
     * 回调：校验 state + TTL（CSRF / 过期）→ 交换 token → 验证身份。
     * 成功后 token 只留在内存 [unconfirmedToken]，须再调用 [confirmLogin] 才落盘。
     */
    suspend fun verifyCallback(code: String, state: String): Result<GitHubUser> {
        val pending = loginStateStore.loadPending()
            ?: return Result.failure(GitHubAuthException("登录请求已过期或不存在，请重新开始登录", GitHubAuthException.Reason.STATE_MISMATCH))
        // 任何一次回调都消费掉持久化请求（失败也清，杜绝重放）
        loginStateStore.clearPending()
        if (pending.state != state) {
            return Result.failure(GitHubAuthException("登录 state 不匹配（可能被篡改），请重新登录", GitHubAuthException.Reason.STATE_MISMATCH))
        }
        if (System.currentTimeMillis() - pending.createdAtMillis > PENDING_TTL_MS) {
            return Result.failure(GitHubAuthException("登录请求已过期（超过 10 分钟），请重新登录", GitHubAuthException.Reason.STATE_MISMATCH))
        }
        val tokens = try {
            GitHubOAuth.exchangeCode(client, clientId, code, pending.codeVerifier)
        } catch (e: GitHubAuthException) {
            if (e.reason == GitHubAuthException.Reason.CLIENT_SECRET_REQUIRED) _recommendDeviceFlow.value = true
            return Result.failure(e)
        }
        // 每次拿到 token 都重新验证身份（用户可能在浏览器切换了账号）
        val user = api.getAuthenticatedUser(tokens.accessToken).getOrElse { failure ->
            return Result.failure(GitHubAuthException("身份验证失败：${failure.message}", GitHubAuthException.Reason.IDENTITY))
        }
        unconfirmedToken = tokens.accessToken
        unconfirmedUser = user
        return Result.success(user)
    }

    /** 用户确认绑定：落盘 token（Keystore）并更新状态。 */
    fun confirmLogin() {
        val token = unconfirmedToken ?: return
        val user = unconfirmedUser ?: return
        store.save(token)
        _state.value = GitHubAuthState(token = token, user = user)
        unconfirmedToken = null
        unconfirmedUser = null
    }

    fun cancelLogin() {
        unconfirmedToken = null
        unconfirmedUser = null
    }

    /** 无 secret 回退：Device Flow（用户在本机输入设备码，无需确认步骤）。 */
    suspend fun startDeviceLogin(): Result<DeviceCodeResponse> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("GitHub OAuth client_id 未配置（请联系作者在仓库 Secret 配置 GITHUB_OAUTH_CLIENT_ID）"))
        }
        return try {
            Result.success(GitHubOAuth.requestDeviceCode(client, clientId))
        } catch (e: GitHubAuthException) {
            Result.failure(e)
        }
    }

    suspend fun completeDeviceLogin(device: DeviceCodeResponse, onPending: (Int) -> Unit = {}): Result<GitHubUser> = try {
        val tokens = GitHubOAuth.pollDeviceToken(client, clientId, device, onPending)
        val user = api.getAuthenticatedUser(tokens.accessToken).getOrElse { failure ->
            return Result.failure(GitHubAuthException("身份验证失败：${failure.message}", GitHubAuthException.Reason.IDENTITY))
        }
        store.save(tokens.accessToken)
        _recommendDeviceFlow.value = false
        _state.value = GitHubAuthState(token = tokens.accessToken, user = user)
        Result.success(user)
    } catch (e: GitHubAuthException) {
        Result.failure(e)
    }

    /** 启动恢复（IO 线程调用）：有 token 则重新验证身份；401 的死 token 就地清理。 */
    suspend fun restore(): GitHubUser? {
        val token = store.load() ?: return null
        val userResult = api.getAuthenticatedUser(token)
        val user = userResult.getOrElse { failure ->
            if (api.isUnauthorized(failure)) store.clear()
            return null
        }
        _state.value = GitHubAuthState(token = token, user = user)
        return user
    }

    fun logout() {
        store.clear()
        cancelLogin()
        loginStateStore.clearPending()
        _state.value = GitHubAuthState(token = null, user = null)
    }

    private companion object {
        const val PENDING_TTL_MS: Long = 10 * 60 * 1000L
    }
}
