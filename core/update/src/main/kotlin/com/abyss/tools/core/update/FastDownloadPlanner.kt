package com.abyss.tools.core.update

/**
 * N-UPD-004 §5.5 · 条件式分片规划器（纯 JVM，AC-005 的裁决核心）。
 *
 * 反例护栏（社区实测「单连接已跑满时 16 段反而 0.72×」）：分片仅在
 * **全部**条件满足时启用 ——
 *  - `sizeBytes ≥ 8 MiB`（小资产分片得不偿失）；
 *  - 服务端支持 Range（探测 206 / 清单 chunkSha256s 存在）；
 *  - 单连接实测吞吐低于阈值（初值 500 KB/s，P0 标定）；
 *  - 单连接未跑满链路可用带宽（R_eff ≈ 链路容量时不劣化）。
 * 任一不满足 → [Plan.Single]（含人话 reason，绝不「为了并发而并发」）。
 */
object FastDownloadPlanner {

    const val MIN_CHUNK_SIZE_BYTES: Long = 8L * 1024 * 1024
    const val DEFAULT_SPEED_THRESHOLD_KBPS: Long = 500
    const val MAX_CHUNKS = 8

    sealed interface Plan {
        /** 单连接（旧链路径；reason 供诊断与 UI 透明展示）。 */
        data class Single(val reason: String) : Plan

        /**
         * 分片下载：[chunks] 段（2/4/8 自适应，上限 [MAX_CHUNKS]）；
         * [chunkSize] 为分片大小；[chunkSha256s] 来自已验签清单
         * （空 = 通道未提供分片摘要 → 只做整包级 SHA-256 终局校验）。
         */
        data class Chunked(
            val chunks: Int,
            val chunkSize: Long,
            val chunkSha256s: List<String>,
        ) : Plan
    }

    fun plan(
        sizeBytes: Long,
        rangeSupported: Boolean,
        singleThroughputKbps: Long?,
        linkCapacityKbps: Long? = null,
        speedThresholdKbps: Long = DEFAULT_SPEED_THRESHOLD_KBPS,
        chunkSize: Long? = null,
        chunkSha256s: List<String> = emptyList(),
    ): Plan {
        if (sizeBytes < MIN_CHUNK_SIZE_BYTES) {
            return Plan.Single("资产 ${sizeBytes / 1024} KB < 8 MiB 分片门槛")
        }
        if (!rangeSupported) {
            return Plan.Single("服务端不支持 Range（无 206 / 无分片摘要）")
        }
        if (singleThroughputKbps == null) {
            return Plan.Single("单连接吞吐未实测 —— 不猜，宁可不分片")
        }
        if (linkCapacityKbps != null && linkCapacityKbps > 0 &&
            singleThroughputKbps >= linkCapacityKbps * 0.85
        ) {
            return Plan.Single("单连接已跑满链路（${singleThroughputKbps} KB/s ≈ ${linkCapacityKbps} KB/s）")
        }
        if (singleThroughputKbps >= speedThresholdKbps) {
            return Plan.Single("单连接吞吐 ${singleThroughputKbps} KB/s ≥ 阈值 ${speedThresholdKbps} KB/s")
        }
        val n = adaptChunks(sizeBytes)
        val size = chunkSize ?: DEFAULT_CHUNK_SIZE
        return Plan.Chunked(chunks = n, chunkSize = size, chunkSha256s = chunkSha256s)
    }

    /** 分片数自适应（2 → 4 → 8；上限 [MAX_CHUNKS]）。 */
    fun adaptChunks(sizeBytes: Long): Int = when {
        sizeBytes < 12L * 1024 * 1024 -> 2
        sizeBytes < 24L * 1024 * 1024 -> 4
        else -> MAX_CHUNKS
    }

    const val DEFAULT_CHUNK_SIZE: Long = 2L * 1024 * 1024
}
