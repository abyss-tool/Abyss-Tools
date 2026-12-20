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

/**
 * 归墟运行态快照（并入 PrivilegeRepository 的同一份 StateFlow，不另起 Flow）。
 *
 * 能力有两个来源，缺一不可混淆：
 *  - [capabilities]：归墟常驻服务（`abyss_nexusd`）自报的能力，只在 [phase] 为
 *    Ready 且 Binder 在线时有效；
 *  - [providerCapabilities]：外部 Provider（Shizuku 兼容家族）经宿主统一权限
 *    快照（`PrivilegeSnapshot`）授出的能力 —— 归墟未激活时它是唯一的取权来源。
 *
 * 放行公式不变：两个来源只是「先问谁」的排序输入，功能放行仍只看
 * [allows]（超集判定），不做「活跃 Provider」硬判定。
 */
data class NexusSnapshot(
    val phase: NexusPhase = NexusPhase.Idle,
    val capabilities: Set<NexusCapability> = emptySet(),
    val note: String? = null,
    val serverUid: Int? = null,
    val probedAtEpochMs: Long = 0L,
    /** 外部 Provider 授出的能力（来自统一权限快照；默认空 = 没有任何外部权限源）。 */
    val providerCapabilities: Set<NexusCapability> = emptySet(),
    /** 外部 Provider 能力的探测时刻（0 = 统一快照尚未探测，按无权限源处理）。 */
    val providerProbedAtEpochMs: Long = 0L,
) {
    /** 归墟常驻服务就绪（相位 Ready 且自报能力非空）。 */
    val daemonReady: Boolean get() = phase.usable && capabilities.isNotEmpty()

    /** 外部权限源可用（统一快照已探测且授出了能力）。 */
    val providerReady: Boolean get() = providerProbedAtEpochMs > 0L && providerCapabilities.isNotEmpty()

    /** 快照可被取权消费：归墟就绪，或外部 Provider 已授出能力。 */
    val usable: Boolean get() = daemonReady || providerReady

    /** 当前生效的能力面（归墟未就绪时其自报能力一律不计入，fail-closed）。 */
    val effectiveCapabilities: Set<NexusCapability>
        get() = if (daemonReady) capabilities + providerCapabilities else providerCapabilities

    fun allows(required: Set<NexusCapability>): Boolean =
        usable && effectiveCapabilities.containsAll(required)

    fun missing(required: Set<NexusCapability>): Set<NexusCapability> = required - effectiveCapabilities

    /**
     * 并入外部 Provider 能力（宿主统一权限快照 → 归墟快照的唯一入口）。
     *
     * @param caps 外部 Provider 授出的归墟能力；空表示没有权限源。
     * @param probedAtEpochMs 统一快照的探测时刻；≤0 视为「尚未探测」，能力按空处理
     *        （首帧空窗 fail-closed，不把「还没探测」当成「有权限」）。
     */
    fun withProviderCapabilities(caps: Set<NexusCapability>, probedAtEpochMs: Long): NexusSnapshot =
        copy(
            providerCapabilities = if (probedAtEpochMs > 0L) caps else emptySet(),
            providerProbedAtEpochMs = probedAtEpochMs,
        )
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
