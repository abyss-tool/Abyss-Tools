package com.abyss.tools.core.designsystem.glass

/*
 * LG-NAV-002 · 液态玻璃导航栏实验版 —— 设计令牌 / 采样链接 / 调优入口。
 * 材质 = Haze 2.3.0 `haze-glass`；光学取值见 LiquidOptics.kt（算法计算），
 * 液滴动效见 LiquidDropMotion.kt（从零设计，不沿用原版 AbyssLiquidMotion）。
 *
 * 2027-01-02 负责人反馈后的重设计（相对 LG-NAV-001）：
 *  - 「边缘像描边」→ 删除白色 edgeOutline 与磨砂厚玻璃：边缘改为光学表达
 *    （边缘折射环带 + 1dp 细亮边 + 极淡色散），容器 = 主流清玻璃控制条；
 *  - 「液滴滑动不要沿用原版」→ 前缘 / 尾缘双质点弹簧（LiquidDropMotion）；
 *  - 「液滴碰到图标没变化」→ 图标透镜（HazeInput.Content 折射字形副本 + 细亮边 +
 *    触碰冲量），液滴经过的图标被放大 / 折弯 / 打亮；
 *  - 外层容器与液滴外观各 3 档可切换；调优参数与原版玻璃设置分离（独立设置页）。
 */

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssIcons
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.hazeSource
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.LocalPosyLaurelTheme
import com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tufttally.LocalTuftTallyTheme
import dev.chrisbanes.haze.rememberHazeState

/** 公开默认值（设置页与宿主共用，不另造第二套数字）。 */
object LiquidNavDefaults {
    /** 容器外观：主流悬浮控制条。 */
    val CONTAINER: LiquidContainerStyle = LiquidContainerStyle.FLOATING
    /** 液滴外观：主流清透透镜。 */
    val DROP: LiquidDropStyle = LiquidDropStyle.LENS
    /** 容器清晰度（0 最磨砂 → 1 全清）：2/3 ≈ 悬浮胶囊 4dp 微模糊。 */
    const val CLARITY = 2f / 3f
    /** 图标透镜强度。 */
    const val ICON_LENS_STRENGTH = 0.6f
    /** 液感（0 紧致 → 1 最液态）。 */
    const val FLUIDITY = 0.4f
    /** 边缘高光倍率。 */
    const val RIM_GAIN = 1f
    /** 图标透镜默认开启。 */
    const val ICON_LENS = true

    // ── LG-NAV-003 · 更多调优与新特性（滑杆值 0..1，默认居中 = 档位基准）──
    /** 染色强度滑杆值：0.5 → 材质层增益 ×1（最左 → ×0.25，最右 → ×2；规格内钳位 0.25..2）。 */
    const val TINT = 0.5f
    /** 液滴大小滑杆值：0.5 → ×1（0 → ×0.85，1 → ×1.15；钳位 0.8..1.2）。 */
    const val DROP_SIZE = 0.5f
    /** 图标放大加成滑杆值：0 → 不加成，1 → +25%。 */
    const val MAGNIFY = 0f
    /** 触碰弹性滑杆值：0.5 → 冲量 ×1（0 → 不压扁，1 → ×2；钳位 0..2）。 */
    const val IMPACT = 0.5f
    /** 标签模式默认：图标 + 文字。 */
    val LABELS: LiquidNavLabelMode = LiquidNavLabelMode.ICON_LABEL
    /** 换页触感反馈默认关闭（新特性，用户自开）。 */
    const val HAPTICS = false
}

/** 液态玻璃导航栏标签模式。 */
enum class LiquidNavLabelMode { ICON_LABEL, ICON }

/** 偏好 id → 标签模式（未知 / 空 id fail-closed 回默认）。 */
fun resolveLiquidNavLabelMode(id: String?): LiquidNavLabelMode =
    LiquidNavLabelMode.entries.firstOrNull { it.name == id } ?: LiquidNavDefaults.LABELS

/** 染色倍率（档位基准 × 本倍率）；NaN → 1。 */
internal fun resolveLiquidTintGain(slider: Float): Float =
    (if (slider.isFinite()) slider else LiquidNavDefaults.TINT).coerceIn(0f, 1f) * 2f

/** 液滴尺寸倍率；NaN → 1。 */
internal fun resolveLiquidDropScale(slider: Float): Float =
    0.85f + 0.3f * (if (slider.isFinite()) slider else LiquidNavDefaults.DROP_SIZE).coerceIn(0f, 1f)

/** 图标放大加成（叠加在档位基准之上）；NaN → 0。 */
internal fun resolveLiquidMagnifyGain(slider: Float): Float =
    0.25f * (if (slider.isFinite()) slider else LiquidNavDefaults.MAGNIFY).coerceIn(0f, 1f)

/** 触碰冲量倍率；NaN → 1。 */
internal fun resolveLiquidImpactGain(slider: Float): Float =
    (if (slider.isFinite()) slider else LiquidNavDefaults.IMPACT).coerceIn(0f, 1f) * 2f

/** 偏好 id → 外观档（未知 / 空 id fail-closed 回默认档；设置持久化用 name）。 */
fun resolveLiquidContainerStyle(id: String?): LiquidContainerStyle =
    LiquidContainerStyle.entries.firstOrNull { it.name == id } ?: LiquidNavDefaults.CONTAINER

fun resolveLiquidDropStyle(id: String?): LiquidDropStyle =
    LiquidDropStyle.entries.firstOrNull { it.name == id } ?: LiquidNavDefaults.DROP

/** 实验栏调优（设置页 → 宿主 → 链接）：全部为档位值，裁决时钳位。 */
data class LiquidNavTuning(
    val clarity: Float = LiquidNavDefaults.CLARITY,
    val iconLensStrength: Float = LiquidNavDefaults.ICON_LENS_STRENGTH,
    val fluidity: Float = LiquidNavDefaults.FLUIDITY,
    val rimGain: Float = LiquidNavDefaults.RIM_GAIN,
    /** LG-NAV-003：染色强度 / 液滴大小 / 图标放大加成 / 触碰弹性（滑杆值 0..1）。 */
    val tint: Float = LiquidNavDefaults.TINT,
    val dropSize: Float = LiquidNavDefaults.DROP_SIZE,
    val magnify: Float = LiquidNavDefaults.MAGNIFY,
    val impact: Float = LiquidNavDefaults.IMPACT,
) {
    companion object {
        val Default = LiquidNavTuning()
    }
}

/** LG-NAV-002 设计令牌：几何 / 回退色的单一事实源（光学在 LiquidOptics）。 */
internal object LiquidGlassTokens {
    /** 栏盒高度：沿用既有内容净空 token（页面底部留白口径不变）。 */
    val BoxHeight: Dp = AbyssBottomBarHeight
    /** 栏内水平内距与槽间距：与旧栏同值，保证 1 槽 = 1 页的画布同步基准一致。 */
    val BarHorizontalPadding: Dp = 12.dp
    val SlotSpacing: Dp = 4.dp
    val IconSize: Dp = 24.dp
    /** 槽位字形行的垂直内距（容器内留边）。 */
    val GlyphRowVerticalPadding: Dp = 6.dp

    /** 无折射能力平台的回退底色不透明度。 */
    const val ShellFallbackAlpha = 0.92f
    const val LensFallbackAlpha = 0.84f
    /** 实底档液滴色不透明度（实底面上仍读得出选中）。 */
    const val SolidLensAlpha = 0.9f
    /** 槽位按下时字形块的缩放。 */
    const val GlyphPressScale = 0.9f
}

/** 渲染档：玻璃材质 / 实底（渲染安全模式或玻璃总闸关闭时）。 */
internal enum class LiquidNavRenderMode { GLASS, SOLID }

/** 渲染档裁决：玻璃总闸（启动期安全模式快照）关闭即实底 —— 用户的逃生口。 */
internal fun resolveLiquidNavRenderMode(glassEnabled: Boolean): LiquidNavRenderMode =
    if (glassEnabled) LiquidNavRenderMode.GLASS else LiquidNavRenderMode.SOLID

/** 能力口径（设置页如实告知用）：折射需 RuntimeShader（Android 13 起）。 */
fun resolveLiquidRefractionAvailable(sdkInt: Int): Boolean = sdkInt >= 33

/** 实底档外壳色。 */
internal fun resolveLiquidSolidSurface(surface: Color): Color =
    surface.copy(alpha = LiquidGlassTokens.ShellFallbackAlpha)

/**
 * 实底档液滴色 = secondaryContainer（选中字形是 primary：BASE 上对比度 5.46 / 6.26；
 * onSecondaryContainer 作底时只有 1.86 / 1.14 —— 审查 MAJOR-1）。不透明度仍走令牌。
 */
internal fun resolveLiquidSolidLens(secondaryContainer: Color): Color =
    secondaryContainer.copy(alpha = LiquidGlassTokens.SolidLensAlpha)

/**
 * 实验栏与采样源的链接（Haze 类型不出本模块）：[input] 交给栏的 hazeGlass，
 * [source] 挂在内容根 Box 上（= 折射源）。外观档与调优在这里一次性裁决成规格，
 * 栏本体只消费规格（换档 = 换链接 = 重建栏的材质，交互链不变）。
 */
@Stable
class LiquidGlassNavLink internal constructor(
    /** 玻璃材质的采样输入（Haze 类型，仅本模块消费）。 */
    internal val input: HazeInput,
    /** 内容根 Box 的采样源修饰符（宿主挂载；玻璃总闸关闭时为空修饰符）。 */
    val source: Modifier,
    /** 玻璃总闸快照：false = 实底档。 */
    val glassEnabled: Boolean,
    val container: LiquidContainerStyle,
    val drop: LiquidDropStyle,
    val iconLens: Boolean,
    /** LG-NAV-003：标签模式 / 换页触感反馈。 */
    val labelMode: LiquidNavLabelMode = LiquidNavDefaults.LABELS,
    val haptics: Boolean = LiquidNavDefaults.HAPTICS,
    internal val containerSpec: LiquidContainerSpec,
    internal val dropSpec: LiquidDropSpec,
) {
    /** 宿主水平外边距（容器外观决定）。 */
    val horizontalInset: Dp get() = containerSpec.horizontalInset

    /** 宿主底部外边距（容器外观决定）。 */
    val bottomInset: Dp get() = containerSpec.bottomInset
}

/** 非空 = 实验栏接管默认玻璃档底栏（主题变体底栏不受影响）。 */
val LocalLiquidGlassNav: ProvidableCompositionLocal<LiquidGlassNavLink?> =
    compositionLocalOf { null }

/**
 * 底栏实际接管方里，是否有优先于实验栏的档位：Mono 实底栏与七档主题专属底栏在
 * [AbyssGlassBottomBar] 内早退接管，实验栏不出现。纯函数（单测钉死）。
 */
internal fun isBottomBarOwnedBeforeLiquidNav(
    mono: Boolean,
    stompbox: Boolean,
    tuft: Boolean,
    posy: Boolean,
    ember: Boolean,
    ivory: Boolean,
    tideLamp: Boolean,
    candyWheel: Boolean,
): Boolean = mono || stompbox || tuft || posy || ember || ivory || tideLamp || candyWheel

/**
 * 宿主边距应依据的实验栏链接：有更早接管的底栏档位时返回 null —— 宿主回落到
 * 实际渲染者的边距（默认玻璃胶囊 16/10dp、Mono 贴边），不随实验栏容器外观变
 * （审查 MINOR-3：否则贴底坞 / 紧凑岛的边距会漏进主题专属底栏）。
 */
@Composable
fun activeLiquidNavHost(): LiquidGlassNavLink? {
    val owned = isBottomBarOwnedBeforeLiquidNav(
        mono = LocalMonoTheme.current,
        stompbox = LocalStompboxTheme.current,
        tuft = LocalTuftTallyTheme.current,
        posy = LocalPosyLaurelTheme.current,
        ember = LocalEmberRibbonTheme.current,
        ivory = LocalIvoryTideTheme.current,
        tideLamp = LocalTideLampTheme.current,
        candyWheel = LocalCandyWheelTheme.current,
    )
    return if (owned) null else LocalLiquidGlassNav.current
}

/**
 * 采样源侧入口：[enabled] = 设置开关。关闭返回 null —— 不建 HazeState、
 * 不挂采样节点、零成本；开启时 Haze 源只在有消费方时才录制图层。
 */
@Composable
fun rememberLiquidGlassNavLink(
    enabled: Boolean,
    glassEnabled: Boolean,
    container: LiquidContainerStyle = LiquidNavDefaults.CONTAINER,
    drop: LiquidDropStyle = LiquidNavDefaults.DROP,
    iconLens: Boolean = LiquidNavDefaults.ICON_LENS,
    tuning: LiquidNavTuning = LiquidNavTuning.Default,
    labels: LiquidNavLabelMode = LiquidNavDefaults.LABELS,
    haptics: Boolean = LiquidNavDefaults.HAPTICS,
): LiquidGlassNavLink? {
    if (!enabled) return null
    val state = rememberHazeState()
    return remember(state, glassEnabled, container, drop, iconLens, tuning, labels, haptics) {
        // 玻璃总闸关闭 = 实底档：不挂采样节点（无消费方即无录制）。
        val source = if (glassEnabled) Modifier.hazeSource(state) else Modifier
        LiquidGlassNavLink(
            input = HazeInput.Sources(state),
            source = source,
            glassEnabled = glassEnabled,
            container = container,
            drop = drop,
            iconLens = iconLens,
            labelMode = labels,
            haptics = haptics,
            containerSpec = resolveContainerSpec(container, tuning.clarity, tuning.rimGain, resolveLiquidTintGain(tuning.tint)),
            dropSpec = resolveDropSpec(
                drop,
                tuning.iconLensStrength,
                tuning.fluidity,
                resolveLiquidDropScale(tuning.dropSize),
                resolveLiquidMagnifyGain(tuning.magnify),
                resolveLiquidImpactGain(tuning.impact),
            ),
        )
    }
}

/**
 * 设置页实时预览：以同一链接规格渲染实验栏（独立管线——未挂画布，点按 / 拖动只改预览选中）。
 * 调用方负责给它一块带采样源（[LiquidGlassNavLink.source]）的背景。
 */
@Composable
fun LiquidNavPreviewBar(
    link: LiquidGlassNavLink,
    modifier: Modifier = Modifier,
    items: List<AbyssNavItem> = rememberLiquidNavPreviewItems(),
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    AbyssLiquidGlassBar(
        link = link,
        items = items,
        selectedIndex = selected.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        onSelect = { selected = it },
        modifier = modifier,
        pagerSync = null,
    )
}

/** 预览用的四个导航项（与底栏同图标语汇：仪表盘 / 功能 / 插件 / 设置）。 */
@Composable
internal fun rememberLiquidNavPreviewItems(): List<AbyssNavItem> =
    remember {
        listOf(
            AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
            AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
            AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
            AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
        )
    }
