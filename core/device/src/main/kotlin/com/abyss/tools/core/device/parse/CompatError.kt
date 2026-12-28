package com.abyss.tools.core.device.parse

/**
 * U5 · abyss-compat-v1 fail-closed 错误码（DC-027 §4 矩阵 · C4 矩阵闭合原则）。
 * 矩阵约束 parseAndValidate 层；装配层拒收事件码（minApp 超标的 E_COMPAT_HOST_TOO_OLD）
 * 不在本枚举内（P5 装配层定义，DC-027 §2 / N-DCP-001 FR-007）。
 */
enum class CompatErrorCode {
    E_COMPAT_SCHEMA,
    E_COMPAT_DOWNGRADE,
    E_COMPAT_PROFILE_ID,
    E_COMPAT_ENUM,
    E_COMPAT_DATE,
    E_COMPAT_VERSION,
    E_COMPAT_VALUE,
}

/** fail-closed 异常：坏档案一律拒整档 + 人话错误（AGENTS.md 数据契约纪律）。 */
class CompatValidationException(
    val code: CompatErrorCode,
    val reason: String,
) : Exception("[$code] $reason")
