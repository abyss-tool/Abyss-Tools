package com.abyss.tools.core.statusbar

/**
 * 系统图标黑名单的纯函数计划（`settings put secure icon_blacklist`）。
 *
 * Shizuku 执行层（feature 侧）只负责「下发 → 读回 → 比对 → 回滚」，
 * 比对与恢复值由这里产出 —— 读回值必须与期望**完全相等**才判生效，
 * 少一个 / 多一个都不算（SHL-009：读回不一致绝不当作成功）。
 *
 * 诚实边界：`icon_blacklist` 是 SystemUI 已有的配置开关，各 ROM 支持度不一
 * （有的会回写、有的重启失效），实验性方式，默认不进自动兜底。
 */
object IconBlacklistPlan {

    /** 期望值：`icon_blacklist` 的 CSV（按键名排序，稳定可比对）。 */
    fun csv(icons: Collection<SystemIconId>): String =
        icons.map { it.key }.distinct().sorted().joinToString(",")

    /** 解析读回值：`settings get` 的输出（"null" = 未设置；未知键保留原样以便比对失败）。 */
    fun parse(raw: String?): Set<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "null") return emptySet()
        return text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /** 读回是否与期望完全一致（集合相等，与顺序无关）。 */
    fun matches(raw: String?, expected: Collection<SystemIconId>): Boolean =
        parse(raw) == expected.map { it.key }.toSet()

    /** 差异人话（空 = 一致）。 */
    fun difference(raw: String?, expected: Collection<SystemIconId>): String? {
        val actual = parse(raw)
        val want = expected.map { it.key }.toSet()
        if (actual == want) return null
        val missing = (want - actual).map { key -> labelOf(key) }
        val extra = (actual - want).map(::labelOf)
        return listOfNotNull(
            missing.takeIf { it.isNotEmpty() }?.let { "未生效：${it.joinToString("、")}" },
            extra.takeIf { it.isNotEmpty() }?.let { "多出：${it.joinToString("、")}" },
        ).joinToString("；")
    }

    /** 恢复到写入前的原始值：null / "null" = 删除该键，否则原样写回。 */
    fun restoreValue(originalRaw: String?): String? {
        val text = originalRaw?.trim().orEmpty()
        return if (text.isEmpty() || text == "null") null else text
    }

    // ── N-SBAR-002 R3：复刻项 ↔ 系统图标（`covers` 依据）─────────────────

    /** 某功能要自绘，须先确认已隐藏的系统图标；非复刻项返回 null。 */
    fun requiredIconFor(feature: FeatureId): SystemIconId? = when (feature) {
        FeatureId.CLOCK -> SystemIconId.CLOCK
        FeatureId.BATTERY -> SystemIconId.BATTERY
        else -> null
    }

    /** 条目级映射：装饰信号格 / Wi-Fi 是整体皮肤下的复刻项，对应 mobile / wifi。 */
    fun requiredIconForKey(key: BarItemKey): SystemIconId? = when (key) {
        BarItemKey.CLOCK -> SystemIconId.CLOCK
        BarItemKey.BATTERY -> SystemIconId.BATTERY
        BarItemKey.SIGNAL -> SystemIconId.MOBILE
        BarItemKey.WIFI -> SystemIconId.WIFI
        else -> null
    }

    /**
     * [feature] 的复刻项是否被可信隐藏。[hidden] 须是**读回集合**（调用方已确认与期望
     * 完全相等），拿契约里「想隐藏」的集合来问等于自证 —— 调用方不得这样做。
     */
    fun covers(feature: FeatureId, hidden: Collection<SystemIconId>): Boolean =
        requiredIconFor(feature)?.let { it in hidden } == true

    /** 条目级：[key] 对应的系统图标是否在 [hidden]（非复刻项恒 false）。 */
    fun coversKey(key: BarItemKey, hidden: Collection<SystemIconId>): Boolean =
        requiredIconForKey(key)?.let { it in hidden } == true

    private fun labelOf(key: String): String =
        SystemIconId.entries.firstOrNull { it.key == key }?.label ?: key
}
