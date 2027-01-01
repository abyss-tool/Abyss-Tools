// 反馈 Issue 正文组装：固定标记 + 分区 + 自动整理的诊断 / 崩溃日志（脱敏）。
// 标记供反馈仓 Actions 校验（非 App 提交 / 缺标记的 Issue 自动关闭）。
package com.abyss.tools.core.github

data class FeedbackDraft(
    val kind: Kind,
    val title: String,
    val description: String,
    val appVersion: String,
    val androidVersion: String,
    val deviceModel: String,
    val sdkInt: Int,
    val diagnostics: List<String> = emptyList(),
    val crashReport: String? = null,
    val attachLogs: Boolean = true,
) {
    enum class Kind(val label: String, val labelTag: String) {
        BUG("问题反馈", "bug"),
        SUGGESTION("功能建议", "enhancement"),
    }
}

object FeedbackIssueBuilder {
    const val MARKER = "<!-- abyss-feedback:v1 -->"
    const val LABEL_APP = "app"
    const val LABEL_SOURCE = "user-feedback"
    private const val MAX_LOG_LINES = 120
    private const val MAX_LINE_CHARS = 400

    /** 脱敏：GitHub / Bearer 令牌、Bearer 头、常见 key=value 密钥片段。 */
    private val SECRET_PATTERNS = listOf(
        Regex("gh[pousr]_[A-Za-z0-9]{16,}"),
        Regex("github_pat_[A-Za-z0-9_]{16,}"),
        Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+"),
        Regex("(?i)(token|secret|password|passwd|api[_-]?key)\\s*[=:]\\s*\\S+"),
    )

    fun sanitize(line: String): String {
        var out = line
        for (p in SECRET_PATTERNS) out = out.replace(p, "[已脱敏]")
        return if (out.length > MAX_LINE_CHARS) out.take(MAX_LINE_CHARS) + "…" else out
    }

    fun buildTitle(draft: FeedbackDraft): String = "[${draft.kind.label}] ${draft.title.trim().take(80)}"

    fun buildBody(draft: FeedbackDraft): String = buildString {
        appendLine(MARKER)
        appendLine("## ${draft.kind.label}")
        appendLine()
        // 用户描述同样逐行脱敏（用户可能粘贴含令牌的日志）
        draft.description.trim().take(FeedbackThrottle.MAX_BODY_CHARS / 2).lines().forEach { appendLine(sanitize(it)) }
        appendLine()
        appendLine("## 环境")
        appendLine("- 应用版本：${draft.appVersion}")
        appendLine("- 设备：${draft.deviceModel}（Android ${draft.androidVersion} / API ${draft.sdkInt}）")
        appendLine("- 类型：${draft.kind.labelTag}")
        if (draft.attachLogs) {
            appendLine()
            appendLine("## 诊断日志（自动整理 · 最近 ${draft.diagnostics.size.coerceAtMost(MAX_LOG_LINES)} 条）")
            appendLine()
            appendLine("```")
            if (draft.diagnostics.isEmpty()) {
                appendLine("（无）")
            } else {
                draft.diagnostics.takeLast(MAX_LOG_LINES).forEach { appendLine(sanitize(it)) }
            }
            appendLine("```")
            if (!draft.crashReport.isNullOrBlank()) {
                appendLine()
                appendLine("## 最近一次崩溃（自动附带）")
                appendLine()
                appendLine("```")
                draft.crashReport.lines().take(MAX_LOG_LINES).forEach { appendLine(sanitize(it)) }
                appendLine("```")
            }
        }
    }

    fun labels(draft: FeedbackDraft): List<String> = listOf(LABEL_SOURCE, draft.kind.labelTag, "$LABEL_APP:${draft.appVersion}")
}
