package com.abyss.tools.core.common

/**
 * P5 · 设备兼容性档案渠道常量（abyss-compat-v1，DC-027 §5）。
 *
> 冻结期挂载点说明（A1 / N-APR-001）：`AbyssChannels.kt` 处 Apex Agent
> **整文件哈希冻结**（附录 C，本门禁批次零改动——改冻结清单须走 ADR），
 * 档案域渠道常量因此落本文件。R2 渠道纪律（AGENTS.md 模块纪律 4）形态
 * 合规：常量在 `core/common`（渠道事实源层），业务代码一律引用常量、
 * 零硬编码。A1 解冻（走 ADR）后可整段并回 `AbyssChannels`。
 */
object CompatArchiveChannels {

    /**
     * 设备兼容性档案（abyss-compat-v1）固定拉取点（DC-027 §5 服务端落点
     * 裁决：挂发布仓 main 分支——同 version.json 家族的约定路径）。
     * `.minisig` 按同名后缀约定（compat/compat-v1.json.minisig）。
     *
     * **诚实边界**：该路径为契约约定落点，当前尚无生产档案资产——客户端
     * 拉取失败如实降级（本地兜底 / UNKNOWN），绝不伪造「已接收」。
     */
    const val COMPAT_ARCHIVE_JSON: String =
        "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/compat/compat-v1.json"
}
