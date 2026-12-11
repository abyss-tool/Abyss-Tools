package com.abyss.tools.core.update

/**
 * N-UPD-004 v2（v0.12.17）· 更新加速内置化 —— 实验开关下线。
 *
 * 用户指令（2026-12-11）：「将更新加速等实验性功能内置到补丁更新里，
 * 每次更新自动检测最佳下载方案。」五个 `update.fast.*` 用户开关全部
 * 删除，加速链改为**装配侧常开**（[AUTO]），逐项自动检测：
 *
 *  - [batch]   清单批量并发验签常开 —— 传输层失败自动回退逐份拉取
 *              （UpdateChecker：回退路径同样走验签通道，fail-closed 不降）；
 *  - [race]    镜像竞速 + 健康分排序常开 —— 每次下载按「吞吐 0.45 >
 *              TTFB 0.25 + 成功率 + 地域」自动择优，失败逐镜回退；
 *  - [chunk]   条件式分片常开 —— 入口仅体积门槛（≥ 8 MiB），是否真分片
 *              由 ChunkedDownloader 64 KiB 探测片**实测吞吐**决定（快 →
 *              单连接；慢 → 2/4/8 段并发；无 206 → 单连接兜底）；
 *  - [delta]   聚合直达增量常开 —— aggregates 命中即单跳直达（下载量
 *              最小方案优先），未命中自动回退 BFS 多跳链 → 整包；
 *  - [prefetch] WiFi 闲时预热常开 —— WiFi + 电量 > 30% + 非省电模式
 *              全自动判定（PrefetchScheduler 四条件门保留为安全门槛），
 *              仅下载已校验资产，**绝不自动安装**；补丁链可用时预热
 *              补丁（下载量最小），否则预热整包。
 *
 * [LEGACY] 保留为测试与回滚锚点（旧链代码保留至少两个发布版本，删除需
 * ADR + `landmark_check.py` 地标同步，见 N-UPD-004 §5.10 原纪律）。
 *
 * 纯 JVM 数据类（零 Android 依赖，ARC-008）。
 */
data class UpdateFastFlags(
    val batch: Boolean = false,
    val race: Boolean = false,
    val chunk: Boolean = false,
    val delta: Boolean = false,
    val prefetch: Boolean = false,
) {
    companion object {
        /** 全关哨兵（旧链；UpdateChecker/UpdateManager 缺省值，测试锚点）。 */
        val LEGACY: UpdateFastFlags = UpdateFastFlags()

        /**
         * v2 内置自动策略（装配侧唯一注入值）：五链常开，逐项运行时
         * 自动检测最佳方案 —— 用户侧不再存在任何手动开关。
         */
        val AUTO: UpdateFastFlags = UpdateFastFlags(
            batch = true,
            race = true,
            chunk = true,
            delta = true,
            prefetch = true,
        )
    }
}
