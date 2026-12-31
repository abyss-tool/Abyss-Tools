package com.abyss.tools.core.device.compat

/**
 * U4 · 兼容性六状态（N-DCP-001 §3 表，语义一字不扩 · FR-001）。
 *
 * - 档案可声明：VERIFIED / THEORETICAL / UNSUPPORTED（DC-027 §3 禁携其余三值）。
 * - UNTESTED 仅由组合层（P3）产出（N1：裁决器输出域不含 UNTESTED；档案禁携）。
 * - PATCHED 由客户端按本机补丁级实时判定（覆盖基准，N7）。
 * - UNKNOWN 默认态；高权限操作一律拒绝。
 */
enum class CompatibilityStatus { VERIFIED, THEORETICAL, UNTESTED, PATCHED, UNSUPPORTED, UNKNOWN }
