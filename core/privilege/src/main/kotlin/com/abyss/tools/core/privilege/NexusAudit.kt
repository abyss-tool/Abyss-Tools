package com.abyss.tools.core.privilege

/** 归墟审计事件类型（N-NXS-002 §4.4，扩展既有 DiagnosticsLog/SessionLog 通道）。 */
enum class NexusAuditKind {
    GRANT_ISSUED,
    GRANT_DENIED,
    GRANT_REVOKED,
    START_FAILED,
    HOOK_DENIED,

    /** ADR-020 D-4：双读窗口内按旧授权点（提供方自授权）放行的会话 —— 仅记账，便于窗口收口前核对存量。 */
    SESSION_LEGACY_AUTH,

    /** ADR-020 D-4：授权点拒绝的会话签发 / 续签（归墟不可用、取权被拒、旧插件待升级）。 */
    SESSION_AUTH_DENIED,

    /** 归墟常驻服务 Binder 死亡后的自动重连安排（含重试用尽转 Failed）。 */
    RECONNECT,
}

/** 一次审计事件；不含命令明文、终端输入或任何用户数据（DC-021 §6）。 */
data class NexusAuditEvent(
    val kind: NexusAuditKind,
    val atEpochMs: Long,
    val grantId: String? = null,
    val uid: Int? = null,
    val packageName: String? = null,
    val capabilities: Set<NexusCapability> = emptySet(),
    val detail: String = "",
)

/** 审计出口；Android 侧桥接到 DiagnosticsLog + SessionLog，纯 JVM 测试用 lambda。 */
fun interface NexusAuditSink {
    fun record(event: NexusAuditEvent)
}

object NexusAuditSinkNone : NexusAuditSink {
    override fun record(event: NexusAuditEvent) = Unit
}
