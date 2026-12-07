package com.abyss.tools.core.update

/**
 * N-UPD-004 §5.10 · 更新链加速五闸门（全部默认关闭 = 旧链行为，FR-016）。
 *
 * 任何一层可单独关闭；关闭后行为与旧链逐字节一致（旧链代码保留至少两个
 * 发布版本，删除需 ADR + `landmark_check.py` 地标同步）：
 *  - [batch]   清单批量并发验签（R2：4–6 次串行 GET → ≤2 轮并发）
 *  - [race]    镜像竞速 + 健康分排序（R3/R4：吞吐 0.45 > TTFB 0.25）
 *  - [chunk]   条件式多段 Range 分片（R6：≥8 MiB ∧ 206 ∧ 限速三条件）
 *  - [delta]   聚合直达补丁优先（R8：aggregates 命中 → 单次下载/合成/安装）
 *  - [prefetch] WiFi 闲时预热（R7：默认关，仅 WiFi + 电量门槛，绝不自动安装）
 *
 * 纯 JVM 数据类（零 Android 依赖，ARC-008）；装配方注入 provider 闭包
 * 实时读取（设置页改动即刻生效，与 MirrorRouter.preferenceProvider 同构）。
 */
data class UpdateFastFlags(
    val batch: Boolean = false,
    val race: Boolean = false,
    val chunk: Boolean = false,
    val delta: Boolean = false,
    val prefetch: Boolean = false,
) {
    companion object {
        /** 全关哨兵（旧链；UpdateChecker/UpdateManager 缺省值）。 */
        val LEGACY: UpdateFastFlags = UpdateFastFlags()
    }
}
