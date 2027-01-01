// OAuth 回调：`abyss://oauth/github?code=…&state=…` → 换 token → 验证身份 → 回到主界面。
// 透明无 UI；任何失败只提示（绝不把登录失败放大成崩溃），主功能零影响。
package com.abyss.tools.github

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.abyss.tools.MainActivity
import com.abyss.tools.ServiceRegistry
import kotlinx.coroutines.launch

class GitHubOAuthCallbackActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        val code = uri?.getQueryParameter("code")
        val state = uri?.getQueryParameter("state")
        val error = uri?.getQueryParameter("error")
        when {
            error != null -> finishWithToast("GitHub 授权已取消（$error）")
            code.isNullOrBlank() || state.isNullOrBlank() -> finishWithToast("GitHub 回调参数缺失")
            else -> lifecycleScope.launch {
                val result = ServiceRegistry.githubAuth.completeLogin(code, state)
                finishWithToast(
                    result.fold(
                        onSuccess = { "已绑定 GitHub：@${it.login}" },
                        onFailure = { it.message ?: "GitHub 登录失败" },
                    ),
                )
            }
        }
    }

    private fun finishWithToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
