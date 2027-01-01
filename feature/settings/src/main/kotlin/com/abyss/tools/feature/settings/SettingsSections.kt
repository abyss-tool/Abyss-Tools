// 设置分区注册表（sectionId = 返回栈序列化 token；深链 fail-closed）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings


/**
 * 设置分区注册表（FEAT-035，设计语言参考 Ultra-Guru/Android-Guru-Agent
 * 设置中心 —— 用户自有项目授权借鉴；实现贴合深渊工具手动 DI 轻壳）。
 *
 * sectionId 是返回栈序列化 token 的一部分（`settings:<sectionId>`），
 * 未知 id 在 AbyssRoot restore 处 fail-closed 丢弃。
 */
object SettingsSections {
    const val PERMISSION = "permission"
    const val APPEARANCE = "appearance"
    const val UPDATE = "update"
    const val SESSION = "session"
    const val DIAGNOSTICS = "diagnostics"
    const val ABOUT = "about"
    const val ACCOUNT = "account"
    const val FEEDBACK = "feedback"

    data class Entry(
        val id: String,
        val iconKey: String,
        val title: String,
    )

    // UI-001：Entry.summary 装饰字段删除 —— 分区入口卡只留图标 + 标题。
    val ALL: List<Entry> = listOf(
        Entry(PERMISSION, "security", "权限"),
        Entry(APPEARANCE, "wallpaper", "界面"),
        Entry(UPDATE, "update", "更新"),
        // GitHub 绑定（按需授权）与反馈（需登录，自动开 Issue 并附带诊断日志）
        Entry(ACCOUNT, "account_tree", "账号"),
        Entry(FEEDBACK, "edit", "反馈"),
        Entry(SESSION, "history", "会话"),
        // U3 收口（M3E 改版 §5 诊断中心行）：DiagnosticsLog 首个真实渲染页
        Entry(DIAGNOSTICS, "bug_report", "诊断"),
        Entry(ABOUT, "info", "关于"),
    )

    fun byId(id: String): Entry? = ALL.firstOrNull { it.id == id }
}
