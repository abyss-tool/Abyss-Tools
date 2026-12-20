package com.abyss.tools.nexus

import com.abyss.tools.core.common.NexusFacet

/**
 * 归墟运行态 → 统一权限快照展示面（N-NXS-001 FR-003）。
 *
 * 只做值映射：相位与能力按名字落到 `core:common` 的值类型上，供仪表盘 / 控制台 /
 * 诊断文本读取。是否就绪由 [NexusFacet.ready] 判定（fail-closed），不在这里放宽。
 */
fun NexusRuntimeState.toFacet(): NexusFacet = NexusFacet(
    phase = phase.name,
    serverUid = uid,
    pid = pid,
    niceName = niceName,
    capabilities = capabilities.map { it.name }.toSet(),
    note = note,
    reconnectAttempt = reconnectAttempt,
    probedAtEpochMs = probedAtEpochMs,
)
