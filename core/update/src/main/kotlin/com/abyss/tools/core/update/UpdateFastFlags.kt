package com.abyss.tools.core.update

/**
 * N-UPD-006 · 更新链提速开关（逐项默认关）。
 *
 * 纪律（N-UPD-004 v3「无证据全量内置、再无证据全量下线」教训的制度化）：
 *  - 每个开关默认 **关**，全部关闭时检查 / 下载行为与 v0.11.49 基线逐字节
 *    一致（既有单测即基线回归）；
 *  - 开关只改变「怎么拿」「拿几次」，不改变信任锚：清单仍是同源成对原始
 *    字节验签（B-04），资产仍强制 SHA-256，域仍过白名单；
 *  - 开启前必须有同环境 A/B 前后对比报告，任一指标 P95 劣化 > 5% 即回关。
 *
 * | 开关 | 作用 | 关闭时 |
 * | --- | --- | --- |
 * | [batch] | 检查更新时 version.json 与 patches.json **并发**拉取并各自同源成对验签（一轮往返） | 逐份串行（基线） |
 * | [index304] | 清单协商缓存：带 `If-None-Match` 请求，清单与 `.minisig` **双 304** 即复用已验签字节（重新验签兜底） | 每次全量拉取（基线） |
 *
 * 装配：宿主以开关读取闭包注入实时读取口（设置存储 / 调试偏好），无需
 * 重启；未注入即恒 [OFF]。
 */
data class UpdateFastFlags(
    /** 清单批量并发验签（update.fast.batch）。 */
    val batch: Boolean = false,
    /** 清单协商缓存 / 304 复用（update.fast.index304）。 */
    val index304: Boolean = false,
) {
    val anyEnabled: Boolean get() = batch || index304

    companion object {
        /** 全关基线（默认值）。 */
        val OFF = UpdateFastFlags()

        /** 偏好键（宿主设置存储 / 调试偏好的字面量单点）。 */
        const val PREF_BATCH = "update.fast.batch"
        const val PREF_INDEX304 = "update.fast.index304"
    }
}
