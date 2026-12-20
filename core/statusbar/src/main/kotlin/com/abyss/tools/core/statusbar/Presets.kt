package com.abyss.tools.core.statusbar

/**
 * 四套皮肤的 token 表（N-SBAR-001 §5.7）。只取各系统公开可见的**视觉语言**
 * （排布 / 几何 / 字重），不使用厂商私有资源、不修改 SystemUI、不打包厂商素材
 * （FR-THM-006 合规边界）。每套皮肤 = 一份完整 [ThemeTokens]，逐项可被用户覆盖。
 */
object StatusBarPresets {

    private val IOS = ThemeTokens(
        cutout = CutoutTokens(avoid = true, sidePaddingDp = 12),
        clock = ClockTokens(align = HorizAlign.CENTER, weight = TextWeight.SEMI_BOLD, sizeSp = 13),
        netSpeed = NetSpeedTokens(sizeSp = 11, unit = NetUnit.AUTO, decimals = 1, arrow = NetArrow.UP_DOWN),
        battery = BatteryTokens(style = BatteryStyle.IOS_PILL, percentInside = true, chargingBolt = true),
        signal = SignalTokens(style = SignalStyle.IOS_DOTS, bars = 4),
        wifi = WifiTokens(style = WifiStyle.IOS_ARC),
        icons = IconTokens(gapDp = 5),
        motion = MotionTokens(lyricScroll = LyricScroll.FADE, themeSwitch = ThemeSwitchMotion.CROSSFADE),
    )

    private val VIVO = ThemeTokens(
        cutout = CutoutTokens(avoid = true, sidePaddingDp = 12),
        clock = ClockTokens(align = HorizAlign.LEFT, weight = TextWeight.MEDIUM, sizeSp = 13),
        netSpeed = NetSpeedTokens(sizeSp = 11, unit = NetUnit.AUTO, decimals = 1, arrow = NetArrow.CHEVRON),
        battery = BatteryTokens(style = BatteryStyle.CAPSULE, percentInside = false, chargingBolt = true),
        signal = SignalTokens(style = SignalStyle.VIVO_BARS, bars = 4),
        wifi = WifiTokens(style = WifiStyle.ROUNDED),
        icons = IconTokens(gapDp = 4),
        motion = MotionTokens(lyricScroll = LyricScroll.MARQUEE),
    )

    private val OPPO = ThemeTokens(
        cutout = CutoutTokens(avoid = true, sidePaddingDp = 10),
        clock = ClockTokens(align = HorizAlign.LEFT, weight = TextWeight.MEDIUM, sizeSp = 13),
        netSpeed = NetSpeedTokens(sizeSp = 11, unit = NetUnit.AUTO, decimals = 1, arrow = NetArrow.CHEVRON),
        battery = BatteryTokens(style = BatteryStyle.CAPSULE, percentInside = false, chargingBolt = true),
        signal = SignalTokens(style = SignalStyle.OPPO_BARS, bars = 4),
        wifi = WifiTokens(style = WifiStyle.ROUNDED),
        icons = IconTokens(gapDp = 3),
        motion = MotionTokens(lyricScroll = LyricScroll.MARQUEE),
    )

    private val ABYSS = ThemeTokens(
        cutout = CutoutTokens(avoid = true, sidePaddingDp = 12),
        clock = ClockTokens(align = HorizAlign.LEFT, weight = TextWeight.MEDIUM, sizeSp = 13),
        netSpeed = NetSpeedTokens(sizeSp = 11, unit = NetUnit.AUTO, decimals = 1, arrow = NetArrow.UP_DOWN),
        battery = BatteryTokens(style = BatteryStyle.RING, percentInside = false, chargingBolt = true),
        signal = SignalTokens(style = SignalStyle.ANDROID, bars = 4),
        wifi = WifiTokens(style = WifiStyle.ANDROID),
        icons = IconTokens(gapDp = 4),
        motion = MotionTokens(lyricScroll = LyricScroll.MARQUEE),
    )

    fun tokens(preset: BarPreset): ThemeTokens = when (preset) {
        BarPreset.ABYSS_NATIVE -> ABYSS
        BarPreset.IOS -> IOS
        BarPreset.VIVO -> VIVO
        BarPreset.OPPO -> OPPO
    }

    /** 一句话描述（皮肤选择器文案，UI-001 短句）。 */
    fun summary(preset: BarPreset): String = when (preset) {
        BarPreset.ABYSS_NATIVE -> "左置时钟 · 环形电量 · 原生信号"
        BarPreset.IOS -> "居中时钟 · 圆点信号 · 胶囊电量"
        BarPreset.VIVO -> "左置时钟 · 阶梯信号 · 单箭头网速"
        BarPreset.OPPO -> "左置时钟 · 紧凑排布 · 圆角信号"
    }

    /** 默认契约（指定皮肤，其余全部取默认值）。 */
    fun contract(preset: BarPreset): StatusBarContract =
        StatusBarContract(preset = preset, tokens = tokens(preset))

    /**
     * 切换皮肤：保留用户的功能开关 / 歌词 / 图标 / 自定义文字 / 启动策略，
     * 仅整体替换视觉 token（回滚 = 恢复切换前的整份契约快照）。
     */
    fun applyPreset(current: StatusBarContract, preset: BarPreset): StatusBarContract =
        current.copy(preset = preset, tokens = tokens(preset))
}
