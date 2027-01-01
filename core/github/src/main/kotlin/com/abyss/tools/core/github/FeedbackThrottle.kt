// 反馈防刷（纯逻辑 · 可单测）：本地冷却 + 同文去重 + 长度上限，配合服务端
//（反馈仓 Actions 校验标记 / 同作者同题自动关闭）构成两道闸。
package com.abyss.tools.core.github

/** 限流裁决。 */
sealed class FeedbackDecision {
    data object Allowed : FeedbackDecision()
    data class Cooldown(val remainingMillis: Long) : FeedbackDecision()
    data object Duplicate : FeedbackDecision()
    data class TooLong(val maxChars: Int) : FeedbackDecision()
    data object TooShort : FeedbackDecision()
}

class FeedbackThrottle(
    private val cooldownMillis: Long = COOLDOWN_MS,
    private val duplicateWindowMillis: Long = DUPLICATE_WINDOW_MS,
    private val maxChars: Int = MAX_BODY_CHARS,
    private val minChars: Int = MIN_BODY_CHARS,
) {
    /** 近期提交记录：时间戳 + 规范化正文哈希。 */
    data class Record(val submittedAtMillis: Long, val normalizedHash: String)

    /**
     * @param records 本地近期提交记录（含本次之前的全部）
     */
    fun evaluate(nowMillis: Long, records: List<Record>, title: String, body: String): FeedbackDecision {
        val normalized = normalize(title, body)
        if (normalized.length < minChars) return FeedbackDecision.TooShort
        if (normalized.length > maxChars) return FeedbackDecision.TooLong(maxChars)
        val hash = normalizedHash(normalized)
        val window = records.filter { nowMillis - it.submittedAtMillis <= duplicateWindowMillis }
        if (window.any { it.normalizedHash == hash }) return FeedbackDecision.Duplicate
        val last = records.maxOfOrNull { it.submittedAtMillis }
        if (last != null) {
            val remaining = cooldownMillis - (nowMillis - last)
            if (remaining > 0) return FeedbackDecision.Cooldown(remaining)
        }
        return FeedbackDecision.Allowed
    }

    companion object {
        const val COOLDOWN_MS: Long = 60_000L
        const val DUPLICATE_WINDOW_MS: Long = 24 * 60 * 60 * 1000L
        const val MAX_BODY_CHARS: Int = 6_000
        const val MIN_BODY_CHARS: Int = 8

        fun normalize(title: String, body: String): String =
            (title.trim() + "\n" + body.trim()).lowercase().replace(Regex("\\s+"), " ")

        /** 稳定哈希（SHA-256 前 32 位十六进制）—— 跨进程重启后去重仍有效。 */
        fun normalizedHash(normalized: String): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.substring(0, 32)
        }
    }
}
