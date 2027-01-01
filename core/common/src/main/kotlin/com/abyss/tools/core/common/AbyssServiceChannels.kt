package com.abyss.tools.core.common

/**
 * 第三方服务接入常量（GitHub OAuth 登录，AGENTS.md 模块纪律 4：
 * 渠道 URL 只认本文件，业务代码零硬编码）。
 *
 * 配置流程（Owner 操作）：
 *  1. GitHub → Settings → Developer settings → OAuth Apps → New OAuth App；
 *  2. Authorization callback URL 填 [GITHUB_OAUTH_REDIRECT_URI]；
 *  3. 将生成的 Client ID 填入 [GITHUB_OAUTH_CLIENT_ID]；
 *  4. 若 OAuth App 要求 client_secret（或需要 Device Flow 回退），
 *     在 App 里启用 Device Flow 并填入 [GITHUB_OAUTH_CLIENT_SECRET]。
 *
 * 安全口径：主路径为 OAuth 授权码 + PKCE(S256)，不依赖 client_secret；
 * client_secret 仅作为 Device Flow 回退的兼容材料随 APK 分发，不得用于
 * 扩大 scope 或作为身份信任根 —— 每次拿到 token 都必须重新向 GitHub
 * 验证身份（GET /user），验证不过即拒绝绑定。
 */
object AbyssServiceChannels {

    /** GitHub OAuth App Client ID（空 = 未配置，登录入口如实提示）。 */
    const val GITHUB_OAUTH_CLIENT_ID: String = "Ov23liNjwiGM2pIzGtDh"

    /** 仅 Device Flow 回退需要；主路径 PKCE 不发送此值。 */
    const val GITHUB_OAUTH_CLIENT_SECRET: String = "cb399209696c0a7ed96fce619d523f2a49d45fd4"

    /** 自定义 scheme 回调（AndroidManifest 中 OAuthCallbackActivity 注册）。 */
    const val GITHUB_OAUTH_REDIRECT_URI: String = "abyss://oauth/github"

    const val GITHUB_OAUTH_AUTHORIZE_URL: String = "https://github.com/login/oauth/authorize"
    const val GITHUB_OAUTH_TOKEN_URL: String = "https://github.com/login/oauth/access_token"
    const val GITHUB_OAUTH_DEVICE_CODE_URL: String = "https://github.com/login/device/code"
    const val GITHUB_API_USER_URL: String = "https://api.github.com/user"

    /** 最小权限：仅读取用户身份，不申请仓库 / 写权限。 */
    const val GITHUB_OAUTH_SCOPES: String = "read:user"
}
