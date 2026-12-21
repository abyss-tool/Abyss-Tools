package com.abyss.tools.core.plugin

import com.abyss.tools.plugin.api.PluginContract

/**
 * 能力协商策略（N-SUB-001 FR-005 —— 取代 `minHost` 的 fail-closed 硬拒）。
 *
 * 宿主 API 低于插件要求时：
 *  - [STRICT]：拒绝（等价 v2 时代行为；**缺省值**，旧插件行为不变）；
 *  - [DEGRADE]：提供稳定档能力，UI 标注「当前为兼容模式」（诊断码 `X_NEG_HOST_API_DEGRADED`）；
 *  - [PROVISIONAL]：仅注册描述符，入口可见但不可用并给出原因（`X_NEG_PROVISIONAL`）。
 */
enum class NegotiationPolicy {
    STRICT,
    DEGRADE,
    PROVISIONAL,
    ;

    companion object {
        /** 缺省 / 非法值一律按 STRICT（不把坏数据猜成「可降级」）。 */
        fun parse(raw: String?): NegotiationPolicy = entries.firstOrNull { it.name == raw?.trim() } ?: STRICT

        /** 宿主 API 是否满足插件门槛；满足时无需协商。 */
        fun hostSatisfied(minHost: Int, hostApi: Int = PluginContract.HOST_API_VERSION): Boolean = minHost <= hostApi

        /** 协商结论码（供诊断导出；满足门槛时为 null）。 */
        fun diagnosticCode(policy: NegotiationPolicy, minHost: Int, hostApi: Int = PluginContract.HOST_API_VERSION): String? {
            if (hostSatisfied(minHost, hostApi)) return null
            return when (policy) {
                STRICT -> "E_HOST_API_TOO_LOW"
                DEGRADE -> "X_NEG_HOST_API_DEGRADED"
                PROVISIONAL -> "X_NEG_PROVISIONAL"
            }
        }
    }
}
