package com.abyss.tools.core.privilege

/** 归墟审计事件类型（N-NXS-002 §4.4，扩展既有 DiagnosticsLog/SessionLog 通道）。 */
enum class NexusAuditKind {
    GRANT_ISSUED,
    GRANT_DENIED,
    GRANT_REVOKED,
    START_FAILED,
    HOOK_DENIED,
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
