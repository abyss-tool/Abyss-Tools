package com.abyss.tools.core.plugin

import com.abyss.tools.core.common.SemVer

/**
 * 归墟授权点迁移（ADR-020 D-4 / 第 7 步）的双读窗口判定。
 *
 * 背景：授权点收回宿主是对 `N-APP-003` 的破坏性变更。迁移前能力提供方插件
 * 自己持有授权（`shizuku.ownAuth=true`）；迁移后授权动作只在宿主（`NexusGrantIssuer`）。
 * 两边不能一刀切 —— 旧插件读不到宿主 grant，直接停用会让已装用户的运行环境失效。
 *
 * 双读窗口（Q-26 未确认时的默认口径：「1 个大版本；读不到 grant 即 fail-closed」）：
 *  - 归墟 M1 落库于 v0.12（PR #258 → v0.12.44）；
 *  - 窗口覆盖其后完整的一条 minor 版本线，自 [DUAL_READ_WINDOW_ENDS_AT] 起关闭；
 *  - 窗口内：旧授权点放行、宿主授权点同时可用（两种授权来源都读得懂）；
 *  - 窗口外：旧授权点一律拒绝并提示升级插件（`E_PLUGIN_UPGRADE_REQUIRED`）。
 *
 * fail-closed：宿主版本解析不出来按「窗口已关闭」处理 —— 判不出窗口状态就不放行旧授权点。
 * 窗口终点是待维护者确认的默认值（Q-26），调整只改常量，判定逻辑不变。
 */
object NexusMigration {

    /** 双读窗口终点（不含）：宿主版本达到该版本起，旧授权点一律 fail-closed。 */
    const val DUAL_READ_WINDOW_ENDS_AT: String = "0.14.0"

    /** 双读窗口是否开启（按宿主版本判定）。 */
    fun dualReadWindowOpen(hostVersion: SemVer?): Boolean {
        val current = hostVersion ?: return false
        val endsAt = SemVer.parse(DUAL_READ_WINDOW_ENDS_AT) ?: return false
        return current < endsAt
    }
}
