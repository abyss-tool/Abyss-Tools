package com.abyss.tools.core.device.compat

/**
 * U2 · 三层来源模型及 NONE（N-DCP-001 §4.1 · N9 / P2A-D-10；§5 聚合视图）。
 *
 * E1 资格门（P2A-G-1）：仅 RemoteCurrent（本会话验签接收）具资格；
 * allowsHighPrivilege = VERIFIED ∧ isEligible（FR-005）。无新契约字段（DC-027 不变）。
 */
sealed interface DataSource {
    val revision: Int?
    val isEligible: Boolean get() = this is RemoteCurrent

    data class RemoteCurrent(override val revision: Int) : DataSource
    data class RemoteCached(override val revision: Int) : DataSource
    data class LocalBuiltin(override val revision: Int) : DataSource
    data object None : DataSource {
        override val revision: Int? get() = null
    }
}
