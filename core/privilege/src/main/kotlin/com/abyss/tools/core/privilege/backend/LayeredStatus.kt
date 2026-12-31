package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix

/**
 * P11-B · 五层状态模型（N-RTB-001 FR-024 / 死锁② §2.2）——「通道在 ≠ 操作
 * 可用」，任何单层不得越级宣称。
 *
 *  S1 通道存在（ChannelPresence）  管理器已装 / su 二进制存在 / DO 提供端在位
 *  S2 通道就绪（ChannelReady）     binder 在线 / su 可调用 / Dhizuku 可连
 *  S3 通道已授权（ChannelAuthorized) checkSelfPermission=granted / 委托已授 /（su 授权属 S4 执行时）
 *  S4 执行已断言（ExecAsserted）   首命令 id 读回 = 期望身份——唯一可信源
 *  S5 操作真实可用（OperationReady) S4 ∧ 六轴判定该操作全过
 *
 * 关键原则：S1~S3 是通道事实，S4 是身份事实，S5 是操作事实——上层「具体操作
 * 真实可用」只信 S5。归墟 daemon 视图另区分「登记存在 / 通道存在 / 初始化 /
 * 已连接 / 已授权 / 操作已确认」（授权书第四步第 4 节），映射到五层时登记态
 * 由注册表事实承载、初始化由装配事实承载，五层行如实分列。
 */

/** 单层事实（null = 无法判定 / 不适用——如实展示，不猜）。 */
data class LayerFact(
    val value: Boolean?,
    val note: String,
) {
    companion object {
        fun yes(note: String) = LayerFact(true, note)
        fun no(note: String) = LayerFact(false, note)
        fun unknown(note: String) = LayerFact(null, note)
    }
}

/** 通道层事实三元组（S1~S3——:app 装配桥按通道类型采集，后端视图零推断）。 */
data class ChannelLayerFacts(
    val s1Presence: LayerFact,
    val s2Readiness: LayerFact,
    val s3Authorization: LayerFact,
)

/** 后端只读总览（权限中心后端总览分区数据源——授权书第三步第 6 节）。 */
data class BackendOverview(
    val backendId: String,
    val displayName: String,
    val track: BackendTrack,
    /** 注册事实（「后端已登记」——daemon 视图第一态）。 */
    val registered: Boolean,
    /** 装配事实（「后端已初始化」——daemon 视图区分登记与初始化）。 */
    val initialized: Boolean,
    val s1: LayerFact,
    val s2: LayerFact,
    val s3: LayerFact,
    val s4: LayerFact,
    /** S5 操作可用结论（六轴逐操作——P11-B 全部后端均为「执行面未接线」如实标注）。 */
    val s5: List<OpReadiness>,
    /** 粗粒度运行时状态（status() 实查）。 */
    val status: BackendStatus,
    /** 当前不可用原因（人话——「一个 false 覆盖全部」的替代）。 */
    val unavailableReason: String?,
    /** 兼容性判定状态（组合层 verdict 摘要——UNKNOWN 如实）。 */
    val compatibilityNote: String,
    /** 已确认能力（来自可追溯断言 / 实查——不含未验证声明）。 */
    val confirmedCapabilities: List<String>,
    /** 未实现 / 未验证标注（诚实分层：Mock ≠ 真实通道）。 */
    val honestyNote: String?,
)

/** S5 单操作结论（矩阵 CellVerdict 的展示镜像）。 */
data class OpReadiness(
    val operationId: String,
    val state: BackendCapabilityMatrix.CellVerdict.State,
    val note: String,
)

/** 五层总览装配器（纯函数——:app 控制器消费，零放行面）。 */
object BackendOverviewAssembler {

    fun assemble(
        backend: PrivilegeBackend,
        facts: ChannelLayerFacts,
        s4Asserted: LayerFact,
        s5: List<OpReadiness>,
        initialized: Boolean = true,
        compatibilityNote: String = "未知（无作用域档案——如实 UNKNOWN）",
        confirmedCapabilities: List<String> = emptyList(),
        honestyNote: String? = null,
    ): BackendOverview {
        val meta = backend.metadata()
        val status = runCatching { backend.status() }.getOrElse { BackendStatus.ERROR }
        return BackendOverview(
            backendId = meta.id,
            displayName = meta.displayName,
            track = meta.track,
            registered = true, // 装配入参即注册表成员；未注册后端不进总览
            initialized = initialized,
            s1 = facts.s1Presence,
            s2 = facts.s2Readiness,
            s3 = facts.s3Authorization,
            s4 = s4Asserted,
            s5 = s5,
            status = status,
            unavailableReason = when (status) {
                BackendStatus.AVAILABLE -> null
                BackendStatus.REGISTERED -> "仅占位登记（不可执行）"
                BackendStatus.UNAVAILABLE -> firstFailingLayerNote(facts, s4Asserted)
                BackendStatus.ERROR -> "后端状态实查异常（须人工重探）"
            },
            compatibilityNote = compatibilityNote,
            confirmedCapabilities = confirmedCapabilities,
            honestyNote = honestyNote,
        )
    }

    /** 不可用原因 = 首个失败层的逐层人话（不再「一个 false 覆盖全部」）。 */
    private fun firstFailingLayerNote(facts: ChannelLayerFacts, s4: LayerFact): String {
        if (facts.s1Presence.value == false) return "S1 通道不存在：${facts.s1Presence.note}"
        if (facts.s2Readiness.value == false) return "S2 通道未就绪：${facts.s2Readiness.note}"
        if (facts.s3Authorization.value == false) return "S3 未授权：${facts.s3Authorization.note}"
        if (s4.value == false) return "S4 未断言：${s4.note}"
        // 四层全为不可判（探测在途形态）：如实「尚不可判」，绝不预判失败
        if (facts.s1Presence.value == null && facts.s2Readiness.value == null && facts.s3Authorization.value == null && s4.value == null) {
            return "探测在途（通道事实尚不可判——稍候重试）"
        }
        return "通道事实在，但运行时实查不可用（重探后再试）"
    }
}
