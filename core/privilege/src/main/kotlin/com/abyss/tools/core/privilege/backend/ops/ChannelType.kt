package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.backend.PrivilegeBackend

/**
 * P11-B · 操作通道类型（架构规格 §3.3：SHELL / ROOT_SU / DPM / NEXUS / POLICY）。
 *
 * 通道轴数据源 = 后端 ↔ 通道**映射表**（矩阵正式版 §1 轴④）——封闭表，
 * 新后端必须扩表并过双源一致单测；未登记映射的后端通道轴如实不可判定
 * （fail-closed，不猜测）。
 */
enum class ChannelType {
    /** shell 域命令通道（uid 2000 白名单命令工厂——Shizuku / 无线 ADB / shell 归墟）。 */
    SHELL,

    /** root su 命令通道（su -c 固定命令——仅 root-su 后端）。 */
    ROOT_SU,

    /** DevicePolicyManager 通道（策略委托调用面）。 */
    DPM,

    /** 归墟 daemon 自有 binder 通道（P11-B 仅视图登记）。 */
    NEXUS,

    /** 策略委托通道（Dhizuku / 本 App 管理员的 DPM 调用形态）。 */
    POLICY,
}

/** 后端 ↔ 通道映射表（封闭；矩阵通道轴唯一数据源）。 */
object ChannelTypeMap {

    private val BY_ID: Map<String, ChannelType> = mapOf(
        "root-su" to ChannelType.ROOT_SU,
        "shizuku-shell" to ChannelType.SHELL,
        "adb-wireless-local" to ChannelType.SHELL,
        "dhizuku" to ChannelType.POLICY,
        "device-admin" to ChannelType.POLICY,
        "nexus-daemon" to ChannelType.NEXUS,
    )

    /** 按后端 id 查通道（未登记映射 → null：通道轴不可判定，不猜测）。 */
    fun channelTypeOf(backend: PrivilegeBackend): ChannelType? = BY_ID[backend.metadata().id]

    /** 已登记映射的后端 id 全集（单测与矩阵双源一致断言消费）。 */
    val knownBackendIds: Set<String> get() = BY_ID.keys
}
