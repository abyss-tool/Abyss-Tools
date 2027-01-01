package com.abyss.tools.feature.downloader.engine

/**
 * N-DL-007 —— 下载目录容量配额与 LRU 清理的**纯策略**（引擎只负责读真值 / 删文件 / 发快照）。
 *
 * 口径：
 *  - 配额 `quotaBytes <= 0` = 不限（直接不清理，零开销）；
 *  - 占用 = 全部可清理项（已完成成品文件）+ `fixedBytes`（在途 `.part` 等**不可清理**占用）；
 *  - 可清理项按「最久未使用」升序（`lastUsedAt` 相同按 `taskId` 升序，结果确定性）逐条清，
 *    直到总占用 `<= quotaBytes`；
 *  - `protectedIds`（活跃任务 / 刚完成的那一个）计入总量但**永不被清**；
 *  - 若受保护占用单独就超配额 → 返回全部可清理项，剩余超额如实保留（不删在途文件）。
 *
 * 「最近使用」= `max(控制文件 updatedAt（完成 / 最后一次持久化时刻）, 进程内访问时刻)` ——
 * 不新增 `abyssdl-v1` 字段（控制文件格式零改动，旧版仍可读）。
 */
object QuotaPolicy {

    /** 默认配额 2 GiB（`EngineConfig.storageQuotaBytes` 的默认值）。 */
    const val DEFAULT_QUOTA_BYTES: Long = 2L * 1024 * 1024 * 1024

    /** 一个可清理候选（已完成产物）。 */
    data class QuotaEntry(
        val taskId: String,
        val bytes: Long,
        val lastUsedAt: Long,
    )

    /**
     * 计算为回到配额内必须清理的 taskId（按清理顺序返回；可能为空）。
     *
     * @param entries 可清理候选（已完成成品）
     * @param fixedBytes 不可清理的占用（在途 `.part` 等），计入总量
     * @param quotaBytes 配额；`<= 0` 表示不限
     * @param protectedIds 受保护 id（计入总量，不可清）
     */
    fun evictions(
        entries: List<QuotaEntry>,
        fixedBytes: Long,
        quotaBytes: Long,
        protectedIds: Set<String>,
    ): List<String> {
        if (quotaBytes <= 0L) return emptyList()
        var total = fixedBytes.coerceAtLeast(0L) + entries.sumOf { it.bytes.coerceAtLeast(0L) }
        if (total <= quotaBytes) return emptyList()
        val victims = entries
            .filter { it.taskId !in protectedIds }
            .sortedWith(compareBy({ it.lastUsedAt }, { it.taskId }))
        val out = ArrayList<String>()
        for (v in victims) {
            if (total <= quotaBytes) break
            out.add(v.taskId)
            total -= v.bytes.coerceAtLeast(0L)
        }
        return out
    }
}