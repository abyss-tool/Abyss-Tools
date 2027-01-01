// 登录编排：PKCE 主路径 → 回调换 token → 每次重新验证身份；token 落宿主
// 注入的 [GitHubTokenStore]（Android 侧为 Keystore 加密存储）。
package com.abyss.tools.core.github

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

interface GitHubTokenStore {
    fun save(token: String)
    fun load(): String?
    fun clear()
}

class GitHubAuthManager(
    private val client: OkHttpClient,
    private val store: GitHubTokenStore,
    private val clientId: String,
) {
    val api: GitHubApiClient = GitHubApiClient(client)

    private val _state = MutableStateFlow(GitHubAuthState(token = store.load(), user = null))
    val state: StateFlow<GitHubAuthState> = _state

    @Volatile
    private var pending: LoginRequest? = null

    val isConfigured: Boolean get() = clientId.isNotBlank()

    /** 第一步：生成 PKCE 请求，宿主用浏览器打开 [LoginRequest.authorizeUrl]。 */
    fun startLogin(): Result<LoginRequest> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("GitHub OAuth client_id 未配置（AbyssServiceChannels.GITHUB_OAUTH_CLIENT_ID）"))
        }
        pending = GitHubOAuth.startLogin(clientId)
        return Result.success(pending ?: GitHubOAuth.startLogin(clientId))
    }

    /** 回调：校验 state（CSRF）→ 交换 token → 验证身份。 */
    suspend fun completeLogin(code: String, state: String): Result<GitHubUser> {
        val request = pending
            ?: return Result.failure(GitHubAuthException("无进行中的登录请求", GitHubAuthException.Reason.STATE_MISMATCH))
        if (request.state != state) {
            return Result.failure(GitHubAuthException("登录 state 不匹配（可能被篡改），请重新登录", GitHubAuthException.Reason.STATE_MISMATCH))
        }
        val tokens = try {
            GitHubOAuth.exchangeCode(client, clientId, code, request.codeVerifier)
        } catch (e: GitHubAuthException) {
            return Result.failure(e)
        }
        return finalize(tokens.accessToken)
    }

    /** 无 secret 回退：Device Flow。 */
    suspend fun startDeviceLogin(): Result<DeviceCodeResponse> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("GitHub OAuth client_id 未配置（AbyssServiceChannels.GITHUB_OAUTH_CLIENT_ID）"))
        }
        return try {
            Result.success(GitHubOAuth.requestDeviceCode(client, clientId))
        } catch (e: GitHubAuthException) {
            Result.failure(e)
        }
    }

    suspend fun completeDeviceLogin(device: DeviceCodeResponse, onPending: (Int) -> Unit = {}): Result<GitHubUser> = try {
        val tokens = GitHubOAuth.pollDeviceToken(client, clientId, device, onPending)
        finalize(tokens.accessToken)
    } catch (e: GitHubAuthException) {
        Result.failure(e)
    }

    /** 启动恢复：有 token 则重新验证身份；任何失败按未登录展示（token 保留待下次重试）。 */
    suspend fun restore(): GitHubUser? {
        val token = store.load() ?: return null
        // 身份验证失败 = 未登录展示（token 保留，下次启动再试）
        val user = api.getAuthenticatedUser(token).getOrNull() ?: return null
        _state.value = GitHubAuthState(token = token, user = user)
        return user
    }

    fun logout() {
        store.clear()
        pending = null
        _state.value = GitHubAuthState(token = null, user = null)
    }

    private suspend fun finalize(token: String): Result<GitHubUser> {
        // 每次拿到 token 都重新验证身份（用户可能在浏览器切换了账号）
        val userResult = api.getAuthenticatedUser(token)
        val user = userResult.getOrElse { failure ->
            store.clear()
            _state.value = GitHubAuthState(token = null, user = null)
            return Result.failure(GitHubAuthException("身份验证失败：${failure.message}", GitHubAuthException.Reason.IDENTITY))
        }
        store.save(token)
        pending = null
        _state.value = GitHubAuthState(token = token, user = user)
        return Result.success(user)
    }
}
