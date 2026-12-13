package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.runtime.compositionLocalOf

/**
 * N-UI-008 · 「深渊 HUD」独立主题 —— 契约与旁路 CompositionLocal。
 *
 * v3 隔离版核心裁决（§0 决策摘要）：
 *  - **不回写**：[LocalHudTheme] 是新增的旁路 Local，与既有
 *    `LocalAbyssGlassPalette` / `MaterialTheme` 的 Typography / Shapes 并存；
 *    本包内**禁止**对任何既有 Local 做 `provides` 覆盖或对全局单例赋值
 *    （AC-10 隔离核心）。M5.1 起 HUD 作用域内以 [hudColorScheme] 派生
 *    一层**新的** `MaterialTheme` 色板（修复一级 / 二级 / 三级页面不适配），
 *    派生实例不回写 AbyssTheme 原色板。
 *  - **不联动**：开关与动效档是独立设置项，与「图标 / 指示器 / 玻璃 /
 *    动态取色 / 既有主题档」互不读写、互不重置。
 *  - **旁路可选**：`enabled = false` 时 Local 提供 `null`，所有消费方
 *    走原路径 —— 默认路径与落地前逐字节一致（AC-1 零回归）。
 *  - **只读解析**：消费方经 [HudThemeResolver] 决定「读 HUD 令牌还是读
 *    原令牌」，解析器只读、不回写（§2.1 硬约束 2）。
 *
 * 合并批次（赛博朋克2077 = 深渊HUD主线）：本通道即「赛博朋克2077」
 * 唯一主题的渲染主线 —— 原 FEAT-046 夜之城整档替换路线（整档色板
 * 分发 / 赛博拉丁排版 / 切角形状阶梯 / dock 与顶条 chrome）
 * 随合并退役，强调色（义眼红 / 霓虹青 / 荧光黄）改经 [hudColorScheme]
 * 线族换装 + 随机界面随机触发（CyberpunkAccentRandomizer）。渲染共存
 * 裁决延续：mono 档优先接管（早退分支在前），本主题仅在默认 M3 玻璃
 * 档上生效 —— 档位值本身零读写。
 *
 * 本文件为纯契约（无 Android / Compose 绘制依赖，可 JVM 单测）。
 */
interface HudThemeContract {
    /** 全部 `hud.*` 前缀的冻结色板令牌（§3.1）。 */
    val tokens: HudTokens

    /** 「玻璃长什么样」的外观变体参数（§2.2）—— 不是玻璃开关。 */
    val glassAppearance: HudGlassSpec

    /** 装饰文案绘制规格（§2.3：不进 strings.xml、不参与朗读）。 */
    val decoration: HudDecorationSpec

    /** 动效档位（四档，独立 pref，§3.4）。 */
    val motion: HudMotion
}

/**
 * 深渊 HUD 旁路 Local。缺省 `null` = 未启用（所有消费方走原路径）。
 *
 * 动态（[compositionLocalOf]）：设置页翻转独立开关时整树即时重组，无残留；
 * 装配点（MainActivity / 过渡壳背景宿主 / 分页 tab 宿主 / mpkg 打开页）
 * 经 `HudTheme { }` wrapper 外包注入，与既有 Local 同树并存。
 */
val LocalHudTheme = compositionLocalOf<HudThemeContract?> { null }

/**
 * 动效档位（§3.4，独立 pref `theme_hud_motion`）。
 *
 * - [FULL]：扫描线 2000ms 线性扫掠 + 警示闪 3 次 × 900ms 后停；系统
 *   「减少动态效果」开启时自动落 [REDUCED_MOTION]（只读系统设置，
 *   不改系统、不改既有 pref）；
 * - [REDUCED_MOTION]：扫描线为静态纹理；
 * - [STATIC]：0 持续重绘（扫描线 / 警示闪 / 栅格动画全关）；
 * - [HIGH_CONTRAST]：0 重绘 + 描边加粗至 2dp + 栅格关；
 * - [FUSION]：融合档（2026-12-14 用户指令「把四个动效融合为一个，随机
 *   触发切换」）—— 四档不再作为用户可选档暴露，设置页收敛为唯一
 *   「融合动效」入口；四档成为随机池，App 壳在界面导航时随机触发换档
 *   （见 [HudMotionFusion]）。四档投影矩阵零改动。
 */
enum class HudMotion(val key: String, val label: String) {
    FULL("full", "全量动效"),
    REDUCED_MOTION("reduced", "减弱动效"),
    STATIC("static", "静态"),
    HIGH_CONTRAST("high_contrast", "高对比"),

    /** 融合档：四档随机池的唯一用户面入口（运行时经 fusionMotion 下发）。 */
    FUSION("fusion", "融合动效"),
    ;

    companion object {
        /**
         * fail-closed 解析：未知 / 损坏持久化值回落缺省 [FULL]（与
         * `CyberpunkAccent.parse` 同构 —— 绝不猜测、绝不静默降级成第三态）。
         * 已知键（含 [FUSION]）逐键还原；[FUSION] 只用于设置态，不得进入
         * 四装配点的动效投影（装配点一律下发 effectiveMotion 的四档之一）。
         */
        fun parse(raw: String?): HudMotion =
            entries.firstOrNull { it.key == raw } ?: FULL
    }
}

/** 扫描线形态（§3.4 表的运行时投影）。 */
enum class HudScanline {
    /** 2000ms 线性扫掠（仅 FULL 且系统未开减弱动效）。 */
    SWEEP,

    /** 静态纹理（REDUCED_MOTION，及系统减弱动效兜底）。 */
    STATIC,

    /** 关（STATIC / HIGH_CONTRAST）。 */
    OFF,
}

/**
 * 动效档位的运行时投影（§3.4 表）—— 纯函数，JVM 单测锚点。
 *
 * @param motion 用户所选动效档（独立 pref 值）
 * @param systemReducedMotion 系统「减少动态效果」是否开启（只读探测）
 */
data class HudMotionProfile(
    val scanline: HudScanline,
    val warnFlash: Boolean,
    val refraction: Boolean,
    val strokeThick: Boolean,
    val grid: Boolean,
)

fun resolveHudMotion(motion: HudMotion, systemReducedMotion: Boolean): HudMotionProfile =
    when (motion) {
        // FULL：系统减弱动效开启 → 自动落 REDUCED_MOTION（§3.4 末段）
        HudMotion.FULL ->
            if (systemReducedMotion) {
                HudMotionProfile(HudScanline.STATIC, warnFlash = false, refraction = true, strokeThick = false, grid = true)
            } else {
                HudMotionProfile(HudScanline.SWEEP, warnFlash = true, refraction = true, strokeThick = false, grid = true)
            }
        HudMotion.REDUCED_MOTION ->
            HudMotionProfile(HudScanline.STATIC, warnFlash = false, refraction = true, strokeThick = false, grid = true)
        HudMotion.STATIC ->
            HudMotionProfile(HudScanline.OFF, warnFlash = false, refraction = false, strokeThick = false, grid = true)
        HudMotion.HIGH_CONTRAST ->
            HudMotionProfile(HudScanline.OFF, warnFlash = false, refraction = false, strokeThick = true, grid = false)
        // FUSION 是设置态，不直接进入投影：防御性回落 FULL 投影（绝不悬空、
        // 绝不第三态）；实际装配点经 HudThemeController.effectiveMotion 下发
        // 四档之一，本分支仅在直调 / 单测防御路径可达。
        HudMotion.FUSION ->
            resolveHudMotion(HudMotion.FULL, systemReducedMotion)
    }

/** 缺省契约实现（令牌 / 玻璃外观 / 装饰规格全部冻结缺省值）。 */
internal data class DefaultHudTheme(override val motion: HudMotion) : HudThemeContract {
    override val tokens: HudTokens = HudTokens
    override val glassAppearance: HudGlassSpec = HudGlassSpec()
    override val decoration: HudDecorationSpec = HudDecorationSpec()
}
