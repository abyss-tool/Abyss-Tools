package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.NexusAuditSink
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant
import com.abyss.tools.core.privilege.NexusGrantIssuer
import com.abyss.tools.core.privilege.NexusPolicyClient
import com.abyss.tools.core.privilege.NexusSnapshot
import com.abyss.tools.core.privilege.PrivilegeClient

/**
 * Android 侧 `PrivilegeClient`（N-NXS-002 §4.2）。
 *
 * 快照源换成 `NexusRuntimeMonitor` 的实时状态；签发器与审计复用纯 JVM 实现。
 * 全 App 取权只能经本类（V-007），feature 不直连 Shizuku 授权。
 */
class NexusPrivilegeClient(
    monitor: NexusRuntimeMonitor,
    audit: NexusAuditSink,
    clock: () -> Long = System::currentTimeMillis,
) : PrivilegeClient {

    private val issuer = NexusGrantIssuer(
        clock = clock,
        randomHex16 = { NexusGrantIssuer.defaultRandomHex16() },
    )

    private val delegate = NexusPolicyClient(
        snapshotProvider = { monitor.state.value.toSnapshot() },
        issuer = issuer,
        audit = audit,
        clock = clock,
    )

    override suspend fun request(
        required: Set<NexusCapability>,
        caller: CallerIdentity,
    ): Result<NexusGrant> = delegate.request(required, caller)

    override suspend fun revoke(grantId: String): Result<Unit> = delegate.revoke(grantId)

    override suspend fun snapshot(): NexusSnapshot = delegate.snapshot()
}
