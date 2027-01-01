// 服务端点常量（GitHub 登录 / 反馈仓 / 作者公告内容仓）。
// 与 AbyssChannels.kt 分文件：后者是 Apex Agent 红线冻结文件（appearance_scope_gate A1
// 哈希钉死，不得改动）；本文件仅承载新增的非更新通道端点，同样遵守
// 「渠道 URL 只认常量、运行时过 FetchHostPolicy」纪律。
package com.abyss.tools.core.common

object AbyssServiceChannels {
    /** GitHub OAuth App 的 Client ID（公开信息，可入 APK；client_secret 绝不入 APK）。 */
    const val GITHUB_OAUTH_CLIENT_ID: String = "Ov23liNjwiGM2pIzGtDh"

    /** 用户反馈落 Issue 的仓库（独立于开发仓，避免刷屏污染主仓 issue）。 */
    const val GITHUB_FEEDBACK_REPO: String = "abyss-tool/Abyss-Feedback"

    /** 作者公告内容仓。 */
    const val ANNOUNCEMENTS_REPO: String = "abyss-tool/Abyss-Announcements"

    /** 公告索引：更新后首启「作者公告 → 更新日志」序列与设置 → 更新 复看共用。 */
    const val ANNOUNCEMENTS_INDEX_JSON: String =
        "https://raw.githubusercontent.com/abyss-tool/Abyss-Announcements/main/index.json"

    /** 配图 / 附件 raw 基址（相对路径拼接）。 */
    const val ANNOUNCEMENTS_RAW_BASE: String =
        "https://raw.githubusercontent.com/abyss-tool/Abyss-Announcements/main"
}
