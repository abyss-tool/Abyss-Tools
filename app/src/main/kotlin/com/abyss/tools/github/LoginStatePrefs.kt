// PKCE 登录中间态持久化（#503：浏览器授权期间进程被回收后回调仍可完成；10 分钟 TTL 由管理器校验）。
package com.abyss.tools.github

import android.content.Context
import com.abyss.tools.core.github.GitHubLoginStateStore
import com.abyss.tools.core.github.PendingLogin

class LoginStatePrefs(context: Context) : GitHubLoginStateStore {
    private val prefs = context.getSharedPreferences("abyss_github_login", Context.MODE_PRIVATE)

    override fun savePending(state: String, codeVerifier: String, createdAtMillis: Long) {
        prefs.edit().putString(KEY_STATE, state).putString(KEY_VERIFIER, codeVerifier).putLong(KEY_AT, createdAtMillis).apply()
    }

    override fun loadPending(): PendingLogin? {
        val state = prefs.getString(KEY_STATE, null) ?: return null
        val verifier = prefs.getString(KEY_VERIFIER, null) ?: return null
        return PendingLogin(state = state, codeVerifier = verifier, createdAtMillis = prefs.getLong(KEY_AT, 0L))
    }

    override fun clearPending() = prefs.edit().clear().apply()

    private companion object {
        const val KEY_STATE = "state"
        const val KEY_VERIFIER = "verifier"
        const val KEY_AT = "created_at"
    }
}
