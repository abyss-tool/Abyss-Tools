package com.abyss.tools.core.privilege

/**
 * 归墟引擎的状态机（N-NXS-001 §6 / N-NXS-003 §5）。
 *
 * 状态只增不减；任何失败态都必须带人话原因（[NexusSnapshot.note]），
 * 绝不以「假成功」覆盖。
 */
enum class NexusPhase {
    Idle,
    EnvMissing,
    Preserved,
    Spawning,
    Bound,
    Ready,
    Dead,
    Reconnecting,
    Failed,
    ;

    /** 快照可被取权消费的状态：只有 Ready。 */
    val usable: Boolean get() = this == Ready
}

/** 调用方身份（uid + 包名 + 签名证书摘要，ADR-020 D-3 证书级绑定）。 */
data class CallerIdentity(
    val uid: Int,
    val packageName: String,
    val certDigest: String,
)

/**
 * 取权凭证（DC-021）。字段与 AIDL `NexusSessionGrantData` 一一对应；
 * `scope` 只存在于签发侧策略，不进入跨进程 Parcelable（防篡改）。
 */
data class NexusGrant(
    val grantId: String,
    val certDigest: String,
    val uid: Int,
    val packageName: String,
    val capabilities: Set<NexusCapability>,
    val issuedAtEpochMs: Long,
    val ttlMs: Long,
) {
    fun isExpired(nowEpochMs: Long): Boolean = nowEpochMs - issuedAtEpochMs >= ttlMs

    fun allows(required: Set<NexusCapability>): Boolean = capabilities.containsAll(required)
}

/** 归墟运行态快照（并入 PrivilegeRepository 的同一份 StateFlow，不另起 Flow）。 */
data class NexusSnapshot(
    val phase: NexusPhase = NexusPhase.Idle,
    val capabilities: Set<NexusCapability> = emptySet(),
    val note: String? = null,
    val serverUid: Int? = null,
    val probedAtEpochMs: Long = 0L,
) {
    val usable: Boolean get() = phase.usable && capabilities.isNotEmpty()

    fun allows(required: Set<NexusCapability>): Boolean =
        usable && capabilities.containsAll(required)

    fun missing(required: Set<NexusCapability>): Set<NexusCapability> = required - capabilities
}

/** 取权失败的统一异常（DC-021 错误码 + 人话 message，UI 可直接展示）。 */
class NexusGrantException(
    val code: GrantErrorCode,
    message: String,
) : IllegalStateException(message)

/** DC-021 错误码（与契约表一致，只增不改）。 */
enum class GrantErrorCode {
    BAD_SCHEMA,
    BAD_GRANT_ID,
    BAD_CERT,
    BAD_CAP,
    BAD_PACKAGE,
    BAD_UID,
    EXPIRED,
    CERT_MISMATCH,
    UID_MISMATCH,
    REVOKED,
    NOT_ISSUED,
    PHASE_NOT_READY,
    EMPTY_REQUIRED,
    INSUFFICIENT_CAPS,
}

/** grantId 形态：`nx-` + 16 位十六进制。 */
object GrantId {
    private val PATTERN = Regex("^nx-[0-9a-f]{16}$")

    fun isValid(id: String): Boolean = PATTERN.matches(id)

    fun new(hex16: String): String {
        require(hex16.length == 16 && hex16.all { it in "0123456789abcdef" }) {
            "grantId 随机段必须是 16 位小写十六进制：$hex16"
        }
        return "nx-$hex16"
    }
}

/** 证书摘要形态：64 位小写十六进制（SHA-256）。 */
object CertDigest {
    private val PATTERN = Regex("^[0-9a-f]{64}$")

    fun isValid(digest: String): Boolean = PATTERN.matches(digest)
}
