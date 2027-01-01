// 反馈 Issue 正文组装：固定标记 + 分区 + 自动整理的诊断 / 崩溃日志（脱敏 + 体积预算）。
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
    /** GitHub Issue 正文上限 65,536；留出余量（#505）。 */
    const val MAX_BODY_TOTAL_CHARS: Int = 60_000
    private const val MAX_LOG_LINES = 120
    private const val MAX_LINE_CHARS = 400

    /** 脱敏规则（#505 扩充）：令牌 / JSON 键值 / Basic / PEM / 邮箱 / 私有路径。 */
    private val SECRET_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("gh[pousr]_[A-Za-z0-9]{16,}") to "[已脱敏]",
        Regex("github_pat_[A-Za-z0-9_]{16,}") to "[已脱敏]",
        Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+") to "Bearer [已脱敏]",
        Regex("(?i)basic\\s+[A-Za-z0-9+/=]{8,}") to "Basic [已脱敏]",
        // JSON / YAML 键值形态："access_token":"…"、client_secret: '…'、password=…
        Regex("(?i)(access_token|refresh_token|id_token|client_secret|token|secret|password|passwd|api[_-]?key)\"?\\s*[\"':=]+\\s*\"?[^\"\\s,;}]+") to "$1=[已脱敏]",
        Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----") to "[PEM 已脱敏]",
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}") to "[邮箱已脱敏]",
        Regex("/data/(data|user/\\d+)/[A-Za-z0-9_.]+") to "[应用私有路径]",
        Regex("/storage/emulated/\\d+/[^\\s\"']+") to "[存储路径]",
    )

    fun sanitize(line: String): String {
        var out = line
        for ((pattern, replacement) in SECRET_PATTERNS) out = out.replace(pattern, replacement)
        return if (out.length > MAX_LINE_CHARS) out.take(MAX_LINE_CHARS) + "…" else out
    }

    fun buildTitle(draft: FeedbackDraft): String = "[${draft.kind.label}] ${draft.title.trim().take(80)}"

    fun buildBody(draft: FeedbackDraft): String {
        val head = buildString {
            appendLine(MARKER)
            appendLine("## ${draft.kind.label}")
            appendLine()
            // 用户描述同样逐行脱敏（用户可能粘贴含令牌的日志）
            draft.description.trim().take(FeedbackThrottle.MAX_BODY_CHARS).lines().forEach { appendLine(sanitize(it)) }
            appendLine()
            appendLine("## 环境")
            appendLine("- 应用版本：${draft.appVersion}")
            appendLine("- 设备：${draft.deviceModel}（Android ${draft.androidVersion} / API ${draft.sdkInt}）")
            appendLine("- 类型：${draft.kind.labelTag}")
        }
        if (!draft.attachLogs) return head
        val sanitizedDiag = draft.diagnostics.takeLast(MAX_LOG_LINES).map(::sanitize)
        val sanitizedCrash = draft.crashReport?.lines()?.take(MAX_LOG_LINES)?.map(::sanitize) ?: emptyList()
        // 体积预算：先逐条丢弃最旧的诊断，再截断崩溃块，保证正文 ≤ 上限
        var diag = sanitizedDiag
        var crash = sanitizedCrash
        while (diag.isNotEmpty() && (head + renderLogs(diag, crash, draft.crashReport != null)).length > MAX_BODY_TOTAL_CHARS) {
            diag = diag.drop(1)
        }
        while (crash.isNotEmpty() && (head + renderLogs(diag, crash, draft.crashReport != null)).length > MAX_BODY_TOTAL_CHARS) {
            crash = crash.dropLast(1)
        }
        return head + renderLogs(diag, crash, draft.crashReport != null)
    }

    private fun renderLogs(diag: List<String>, crash: List<String>, hasCrash: Boolean): String = buildString {
        appendLine()
        appendLine("## 诊断日志（自动整理 · 最近 ${diag.size} 条）")
        appendLine()
        appendLine("```")
        if (diag.isEmpty()) appendLine("（无）") else diag.forEach(::appendLine)
        appendLine("```")
        if (hasCrash) {
            appendLine()
            appendLine("## 最近一次崩溃（自动附带）")
            appendLine()
            appendLine("```")
            crash.forEach(::appendLine)
            appendLine("```")
        }
    }

    fun labels(draft: FeedbackDraft): List<String> = listOf(LABEL_SOURCE, draft.kind.labelTag, "$LABEL_APP:${draft.appVersion}")
}
