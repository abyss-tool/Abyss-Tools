// OAuth 回调：`abyss://oauth/github?code=…&state=…` → 换 token → 验证身份 → **应用内确认** → 落盘。
// #502：ComponentActivity + 仓库既有透明主题（AppCompatActivity + 非 AppCompat 主题会崩）。
// #506：自定义 scheme 可被任何 App 触发 —— 无进行中的登录请求时静默结束（不弹文案、不拉起主界面）；
//       绑定前必须由用户确认账号，阻断「攻击者账号被绑定」的 CSRF。
package com.abyss.tools.github

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.abyss.tools.MainActivity
import com.abyss.tools.ServiceRegistry
import kotlinx.coroutines.launch

class GitHubOAuthCallbackActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        val code = uri?.getQueryParameter("code")
        val state = uri?.getQueryParameter("state")
        val error = uri?.getQueryParameter("error")
        when {
            error != null -> finishWithToast("GitHub 授权已取消")
            code.isNullOrBlank() || state.isNullOrBlank() -> finishSilently()
            else -> lifecycleScope.launch {
                val result = ServiceRegistry.githubAuth.verifyCallback(code, state)
                result.fold(
                    onSuccess = { user -> showConfirmDialog(user.login, user.name) },
                    onFailure = { e ->
                        val hint = if ((e as? com.abyss.tools.core.github.GitHubAuthException)?.reason ==
                            com.abyss.tools.core.github.GitHubAuthException.Reason.CLIENT_SECRET_REQUIRED
                        ) "；请在设置 → 账号 使用「设备码登录」" else ""
                        finishWithToast((e.message ?: "GitHub 登录失败") + hint)
                    },
                )
            }
        }
    }

    private fun showConfirmDialog(login: String, name: String?) {
        AlertDialog.Builder(this)
            .setTitle("绑定 GitHub 账号")
            .setMessage("即将绑定 @${login}${name?.let { "（$it）" } ?: ""}\n\n确认后，你的反馈将以该账号提交到 GitHub。请确认这是你本人刚刚授权的账号。")
            .setCancelable(false)
            .setPositiveButton("确认绑定") { _, _ ->
                ServiceRegistry.githubAuth.confirmLogin()
                finishWithToast("已绑定 GitHub：@$login")
            }
            .setNegativeButton("取消") { _, _ ->
                ServiceRegistry.githubAuth.cancelLogin()
                finishWithToast("已取消绑定")
            }
            .show()
    }

    private fun finishWithToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private fun finishSilently() = finish()
}
