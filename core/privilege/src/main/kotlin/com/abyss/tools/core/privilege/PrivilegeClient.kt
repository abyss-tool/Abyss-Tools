package com.abyss.tools.core.privilege

/**
 * 全 App 唯一取权入口（N-NXS-002 §4.2 / ADR-020 D-1）。
 *
 * 纪律：
 *  - 任何 feature 的取权动作都必须且只能经本接口（V-007 静态门禁）；
 *  - 失败一律 `Result.failure` + 人话 message，绝不返回「假成功」；
 *  - Android 侧实现（`:app/.../nexus`）把快照源换成 PrivilegeRepository 与
 *    NexusRuntimeMonitor，本接口保持纯 JVM 可测。
 */
interface PrivilegeClient {
    /** 取权：caller 校验 → 快照查询 → grant 签发 → 审计落证。 */
    suspend fun request(
        required: Set<NexusCapability>,
        caller: CallerIdentity,
    ): Result<NexusGrant>

    /** 吊销（即时失效；未知 grantId 返回失败并如实提示）。 */
    suspend fun revoke(grantId: String): Result<Unit>

    /** 最近一份归墟快照（fail-closed：未就绪即空能力集）。 */
    suspend fun snapshot(): NexusSnapshot
}

/**
 * 纯 JVM 策略实现：用快照源 + 签发器组合，便于单测与 Android 复用。
 *
 * 放行公式不变：快照不就绪或能力不足 → 拒绝；就绪 → 签发。
 * 这里不做「活跃 Provider」判定，也不绕过 `NexusSnapshot.allows`。
 */
class NexusPolicyClient(
    private val snapshotProvider: () -> NexusSnapshot,
    private val issuer: NexusGrantIssuer,
    private val audit: NexusAuditSink,
    private val clock: () -> Long,
) : PrivilegeClient {

    override suspend fun request(
        required: Set<NexusCapability>,
        caller: CallerIdentity,
    ): Result<NexusGrant> {
        val now = clock()
        val snapshot = snapshotProvider()

        if (required.isEmpty()) {
            return denied(now, null, caller, required, GrantErrorCode.EMPTY_REQUIRED, "所需能力不能为空")
        }
        // 放行口径（N-NXS-002 FR-005 / ADR-020 D-2）：只看快照是否可用 —— 归墟常驻服务
        // 就绪，或外部 Provider 已在统一权限快照里授出能力。相位本身不是硬门槛：
        // 归墟未激活而 Shizuku 兼容通道可用时，取权照常成立（不做「活跃 Provider」判定）。
        if (!snapshot.usable) {
            return denied(
                now,
                null,
                caller,
                required,
                GrantErrorCode.PHASE_NOT_READY,
                "归墟未就绪（${snapshot.phase}${snapshot.note?.let { "：$it" } ?: ""}）",
            )
        }
        if (!snapshot.allows(required)) {
            val missing = snapshot.missing(required)
            return denied(
                now,
                null,
                caller,
                required,
                GrantErrorCode.INSUFFICIENT_CAPS,
                "快照缺少能力：$missing",
            )
        }

        return runCatching { issuer.issue(caller, required) }
            .onSuccess { grant ->
                audit.record(
                    NexusAuditEvent(
                        kind = NexusAuditKind.GRANT_ISSUED,
                        atEpochMs = now,
                        grantId = grant.grantId,
                        uid = caller.uid,
                        packageName = caller.packageName,
                        capabilities = required,
                        detail = "issued ttl=${grant.ttlMs}ms",
                    ),
                )
            }
            .onFailure { e ->
                denied(
                    now,
                    null,
                    caller,
                    required,
                    (e as? NexusGrantException)?.code ?: GrantErrorCode.BAD_CAP,
                    e.message ?: "签发失败",
                )
            }
    }

    override suspend fun revoke(grantId: String): Result<Unit> {
        val now = clock()
        val revoked = issuer.revoke(grantId)
        if (!revoked) {
            audit.record(
                NexusAuditEvent(
                    kind = NexusAuditKind.GRANT_DENIED,
                    atEpochMs = now,
                    grantId = grantId,
                    detail = "${GrantErrorCode.NOT_ISSUED}: 未知或已吊销的 grantId",
                ),
            )
            return Result.failure(
                NexusGrantException(GrantErrorCode.NOT_ISSUED, "未知或已吊销的 grantId"),
            )
        }
        audit.record(
            NexusAuditEvent(
                kind = NexusAuditKind.GRANT_REVOKED,
                atEpochMs = now,
                grantId = grantId,
                detail = "revoked",
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun snapshot(): NexusSnapshot = snapshotProvider()

    private fun denied(
        now: Long,
        grantId: String?,
        caller: CallerIdentity?,
        caps: Set<NexusCapability>,
        code: GrantErrorCode,
        message: String,
    ): Result<NexusGrant> {
        audit.record(
            NexusAuditEvent(
                kind = NexusAuditKind.GRANT_DENIED,
                atEpochMs = now,
                grantId = grantId,
                uid = caller?.uid,
                packageName = caller?.packageName,
                capabilities = caps,
                detail = "$code: $message",
            ),
        )
        return Result.failure(NexusGrantException(code, message))
    }
}
