package com.abyss.tools.nexus

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusPhase

/**
 * grant 缓存的放行事实指纹（[NexusShellAdapter] 的 policyVersion）。
 *
 * 只取参与放行裁决的事实：归墟运行态的相位 / Binder 存活 / 自报能力，与统一
 * 权限快照授出的能力集及其新鲜度。任一字段变化 = 新事实，缓存作废、重新取权
 * （Binder 死亡 / 授权丢失 / 新能力并入都落在这些字段上，仍是 fail-closed）。
 *
 * 不取 probedAt / reconnectAttempt / pid 这类只描述「何时探测、重连第几次」
 * 的字段 —— 它们不改变放行结果，取了只会让缓存随每次探测白白失效。
 */
data class NexusGrantPolicy(
    val phase: NexusPhase,
    val binderAlive: Boolean,
    val daemonCapabilities: Set<NexusCapability>,
    val hostCapabilities: Set<Capability>,
    val hostProbed: Boolean,
) {
    companion object {
        fun of(runtime: NexusRuntimeState, host: PrivilegeSnapshot): NexusGrantPolicy = NexusGrantPolicy(
            phase = runtime.phase,
            binderAlive = runtime.binderAlive,
            daemonCapabilities = runtime.capabilities,
            hostCapabilities = host.capabilities,
            hostProbed = host.probedAtEpochMs > 0L,
        )
    }
}
