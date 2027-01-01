package com.abyss.tools

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * GitHub OAuth 回调入口（abyss://oauth/github?code=...&state=...）。
 *
 * 独立 Activity 而非 MainActivity 的 intent-filter，避免干扰桌面图标
 * activity-alias 互斥启停（PackageLauncherIconGateway）。只做 state 校验
 * 与 token 交换的派发，不承载 UI；完成后回到主界面。
 */
class OAuthCallbackActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dispatch(intent?.data)
        finish()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        dispatch(intent?.data)
        finish()
    }

    private fun dispatch(uri: Uri?) {
        if (uri == null || uri.scheme != "abyss" || uri.host != "oauth" || uri.path != "/github") return
        (application as? AbyssApplication)?.let {
            ServiceRegistry.gitHubAuthRepository.handleCallbackUrl(uri.toString())
        }
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
        )
    }
}
