package com.abyss.tools.core.device.model

/**
 * U5 · getprop 输出解析结果（N-DPR-001 0.3 FR-007 / §4，P2 裁决）。
 *
 * 重复键纪律（P2A-D-8 同源 fail-closed 精神）：同键同值 → 保留首见值并计数；
 * 同键异值 → 该键不可判（不进 [values]，进 [conflictingKeys]）并计数——
 * 绝不静默后者覆盖。坏行 / 空行跳过计数如实上报。
 *
 * 注：[conflictingKeys] 为 §4 聚合视图三字段之外的补充面——FR-007 要求消费方能
 * 为冲突键落 fieldNotes「重复键值冲突」，聚合视图未显式列出该集合，本字段即其载体。
 */
data class PropReadings(
    val values: Map<String, String>,
    val skippedBadLines: Int,
    val duplicateKeys: Int,
    val conflictingKeys: Set<String> = emptySet(),
)
