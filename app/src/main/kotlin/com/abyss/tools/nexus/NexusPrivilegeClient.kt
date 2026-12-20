package com.abyss.tools.nexus

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.GrantAuthority
import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.NexusAuditSink
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant
import com.abyss.tools.core.privilege.NexusGrantIssuer
import com.abyss.tools.core.privilege.NexusPolicyClient
import com.abyss.tools.core.privilege.NexusSnapshot
import com.abyss.tools.core.privilege.PrivilegeClient
import kotlinx.coroutines.runBlocking

/**
 * Android 侧 `PrivilegeClient`（N-NXS-002 §4.2）。
 *
 * 快照由两路事实合成（都只是「先问谁」的输入，放行公式不变）：
 *  - 归墟常驻服务的实时运行态（[NexusRuntimeMonitor]）；
 *  - 宿主统一权限快照里由外部 Provider（Shizuku 兼容家族）授出的能力
 *    （[hostSnapshot]，即 `PrivilegeRepository` 的同一份事实）。
 * 归墟未激活但 Shizuku 兼容通道可用时取权照常成立；两路都没有时 fail-closed。
 *
 * Binder 死亡即让旧 grant 全部失效（N-NXS-003「旧 grant 被清理」）：常驻服务重启后
 * 其签发表是全新的，客户端不得继续持有死亡前的 grant。
 */
class NexusPrivilegeClient(
    private val monitor: NexusRuntimeMonitor,
    private val audit: NexusAuditSink,
    private val clock: () -> Long = System::currentTimeMillis,
    /** 宿主统一权限快照读取口径（null = 未并入，只认归墟常驻服务）。 */
    private val hostSnapshot: () -> PrivilegeSnapshot? = { null },
) : PrivilegeClient {

    private val issuer = NexusGrantIssuer(
        clock = clock,
        randomHex16 = { NexusGrantIssuer.defaultRandomHex16() },
    )

    private val delegate = NexusPolicyClient(
        snapshotProvider = { currentSnapshot() },
        issuer = issuer,
        audit = audit,
        clock = clock,
    )

    init {
        monitor.addOnBinderDead { issuer.invalidateAll() }
    }

    override suspend fun request(
        required: Set<NexusCapability>,
        caller: CallerIdentity,
    ): Result<NexusGrant> = delegate.request(required, caller)

    override suspend fun revoke(grantId: String): Result<Unit> = delegate.revoke(grantId)

    override suspend fun snapshot(): NexusSnapshot = delegate.snapshot()

    /**
     * 同步取权口径（ADR-020 D-4）：会话令牌签发链运行在 Binder 池线程，经本口径取权。
     * 唯一取权入口仍是 [request] / [revoke] —— 本方法只是调用形态的桥接。
     */
    fun grantAuthority(): GrantAuthority = object : GrantAuthority {
        override fun authorize(caller: CallerIdentity, required: Set<NexusCapability>): Result<NexusGrant> =
            runBlocking { this@NexusPrivilegeClient.request(required, caller) }

        override fun revoke(grantId: String) {
            // 联动吊销（会话回收 / 续签替换）：只对仍有效且未吊销的 grant 记账。
            // Binder 死亡全量失效之后、或同一枚 grant 被重复回收时 grantId 已不存在，
            // 这是会话回收的常态而不是安全事件，不记拒绝告警。
            if (issuer.revoke(grantId)) {
                audit.record(
                    NexusAuditEvent(
                        kind = NexusAuditKind.GRANT_REVOKED,
                        atEpochMs = clock(),
                        grantId = grantId,
                        detail = "revoked (session reclaim)",
                    ),
                )
            }
        }
    }

    private fun currentSnapshot(): NexusSnapshot {
        val runtime = monitor.state.value.toSnapshot()
        val host = hostSnapshot() ?: return runtime
        return runtime.withProviderCapabilities(
            caps = if (host.has(Capability.SHIZUKU_SHELL)) EXTERNAL_PROVIDER_CAPS else emptySet(),
            probedAtEpochMs = host.probedAtEpochMs,
        )
    }

    companion object {
        /**
         * 外部 Provider（Shizuku 兼容家族）经统一权限快照授出的归墟能力。
         * 与 `ProviderRegistry` 的基线能力面一一对应（binder / user service / newProcess），
         * 不含 follow-startup、常驻会话与沙箱 Hook —— 那些能力没有任何外部来源提供。
         */
        val EXTERNAL_PROVIDER_CAPS: Set<NexusCapability> = setOf(
            NexusCapability.REMOTE_BINDER,
            NexusCapability.USER_SERVICE,
            NexusCapability.NEW_PROCESS,
        )
    }
}
