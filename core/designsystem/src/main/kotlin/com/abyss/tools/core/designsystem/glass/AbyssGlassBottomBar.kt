package com.abyss.tools.core.designsystem.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.designsystem.theme.AbyssDimens
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.hud.HudGlassBottomBar
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDimens
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxPreviewConsts
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxHardShadow
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxPressIntoShadow
import com.abyss.tools.core.designsystem.theme.posylaurel.LocalPosyLaurelTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelDimens
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelNightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.posyPressIntoShadow
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDayColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDimens
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonPillShape
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHue
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideNightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTidePillShape
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryCapsuleShadow
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryPressDim
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDimens
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampNightColors
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampPressScale
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampTabBarShadow
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelDimens
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelPressScale
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelRingShadow
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryTide
import com.abyss.tools.core.designsystem.theme.tufttally.LocalTuftTallyTheme
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDimens
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyPillShape
import com.abyss.tools.core.designsystem.theme.tufttally.tuftDropEdge
import com.abyss.tools.core.designsystem.theme.tufttally.tuftPressIntoEdge
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.pressScale
import androidx.compose.ui.tooling.preview.Preview
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 主界面底部导航 —— 悬浮椭圆胶囊玻璃栏 + 会滑动的液滴小椭圆选中指示器。
 *
 * v0.9.6：移除 BarTint/BarStyle/DropletStyle 文件级硬编码常量，改为
 * 在 Composable 体内从 [LocalAbyssGlassPalette] 读取当前明暗档色板 ——
 * 修 v0.9.5 白天模式硬编码近黑 0xD90A0E13 的 Bug。整栏 blur 从 26dp 收敛
 * 到 14dp，浅色模式白膜已足够塑形，过度模糊会让底色透不出来发灰。
 *
 * N-UI-003（图标偏上 / 图标重复根治）：
 *  - R02 单一几何基准：[navGlyphBaseline] —— 以 [BarBodyHeight] 为唯一
 *    测量高度；液滴路径（② / 4c）图标几何中心 = 槽位几何中心（= 底栏
 *    几何中心），删除旧 `-8dp` 跨高度 offset 补偿；放大对整列统一缩放
 *    并固定 [TransformOrigin.Center]（缩放后几何中心不漂移）。
 *  - R03 单一图标源（裁决 D4）：[NavGlyphSource] 由 magnify 与
 *    indicatorStyle 一次性裁决当前唯一图标提供方 —— 任意开关组合下
 *    同一 tab 只有一个可见图标，杜绝「透镜折射 + 4c 副本」重影。
 *  - R05 拖动上抛已随 N-ANIM-003 换页动效整体下线（2026-12-11 用户指令
 *    「删掉换页动效」）：NavDragState / onDragStateChange 接线删除，
 *    拖动反馈只剩液滴自身的位移动画（本文件内闭环）。
 *
 * FR-TOUCH-001 / FR-TOUCH-002（图标零位移 + 边缘高光 / 长按形变）：
 *  - 零位移模式（[LocalGlassZeroDisplacement] 默认开）：③ 图标层
 *    `zIndex(1f)` 恒在液滴之上、恒定可见（只换 tint）；② 字形副本与
 *    4c 液滴内图标整层下线，透镜改采真实背景 —— 旧「③ 淡出 + 4c 淡入」
 *    交接期间两层同字形同时可见的错位 / 重影根因整体移除；关闭开关
 *    逐字还原旧交接观感。
 *  - 触碰反馈只发生在玻璃材质绘制层：4d-2 触碰弧光（[abyssTouchRim]）
 *    + 长按形变（[AbyssLiquidMotion.deform] 独立通道，回弹 spring 阻尼
 *    可调）；③ 的 PressInteraction 收集只驱动 motion（按下膨胀 / 松手
 *    回弹），图标节点本身零位移、零缩放、零 alpha 变化。
 */
data class AbyssNavItem(
    val icon: ImageVector,
    val label: String,
    val badge: String? = null,
)

/**
 * R03 裁决 D4「单一图标源」：当前唯一可见图标的提供方。
 *
 *  - [LENS]：`magnify = false && FROSTED`（默认档）—— 选中图标由 ② 的
 *    `layerBackdrop` 经液滴透镜折射提供（既有路径，字形改为居中绘制）；
 *  - [SINGLE_FRONT]：`magnify = true || CLEAR` —— 图标由液滴 4c 唯一
 *    前景层提供；② 不再登记字形副本（透镜改采真实背景），③ 选中项
 *    alpha 恒 0 —— 三层绝不重复绘制同一字形。
 */
private enum class NavGlyphSource { LENS, SINGLE_FRONT }

/** R03：一次性裁决当前唯一图标提供方（设置项字段与存储值零改动）。 */
private fun resolveGlyphSource(
    magnify: Boolean,
    style: AbyssIndicatorStyle,
): NavGlyphSource = when {
    magnify || style == AbyssIndicatorStyle.CLEAR -> NavGlyphSource.SINGLE_FRONT
    else -> NavGlyphSource.LENS
}

/** 玻璃底栏基准高度（N-UI-002 FR-002：语义尺寸 token 化，值不变）。 */
val AbyssBottomBarHeight = AbyssDimens.GlassBottomBarHeight

/** ARC-012 §7.5：Mono 档底栏高度（64dp + 安全区由调用方注入，N-UI-002 token 化，值不变）。 */
private val MonoBarHeight = AbyssDimens.MonoBottomBarHeight

private val BarBodyHeight = 72.dp
private val DropletHeight = 56.dp
private val BarHorizontalPadding = 12.dp
private val SlotSpacing = 4.dp

/**
 * R02 单一垂直基准：② / ③ 图标行共用的垂直 padding（Base 列布局的
 * 图标 + 标签与液滴路径的居中图标都以 [BarBodyHeight] 为唯一测量高度，
 * 由 [NavGlyph] 的 `centerIcon` 形态保证几何中心 = 槽位几何中心 ——
 * 三套 y 口径收敛为一条公式，不再各自推导）。
 */
private val NavGlyphRowVerticalPadding = 6.dp

@Composable
private fun rememberBarStyle(): AbyssGlassStyle {
    // 整栏玻璃：blur 14dp（v0.9.6 从26dp收敛，浅色白膜不需要重模糊）；
    // N-UI-006：整栏不启用 lensDepth —— 大平面径向凸起会让背后整层内容
    // 畸变，透镜凸起只留给液滴小胶囊。
    return remember { resolveBarGlassStyle() }
}

/** N-UI-006：整栏样式纯函数（单测锚点 —— 光学参数冻结面）。 */
internal fun resolveBarGlassStyle(): AbyssGlassStyle = AbyssGlassStyle(
    blurRadius = 14.dp,
    lensHeight = 2.5.dp,
    lensAmount = 12.dp,
    chromaticAberration = true,
    lensDepth = false,
    // solidTint = null → 走 palette 默认 135° 对角渐变
)

@Composable
private fun rememberDropletStyle(indicatorStyle: AbyssIndicatorStyle): AbyssGlassStyle {
    val palette = LocalAbyssGlassPalette.current
    // FEAT-033：dropletStyle 的 remember(key) 只换参数对象 —— 指示器档位
    // 严禁进 rememberAbyssLiquidMotion 的 key（重建 motion 会清空拖动状态、
    // 弹簧从头起跳，见 AbyssLiquidMotion 已登记教训）。
    return remember(indicatorStyle, palette) { resolveDropletGlassStyle(indicatorStyle, palette) }
}

/**
 * N-UI-006：液滴样式纯函数（单测锚点）。
 *
 * 光学升级（依据技术调研截图结论 —— 真折射/色散/透镜凸起需 AGSL API 33+，
 * 低版本 lens() 整体跳过自动降级为纯模糊）：
 *  - 两档均启用 lensDepth（depthEffect）：折射梯度叠加径向凸起，中心
 *    内容微放大 —— 「水滴透镜」核心光学特征；
 *  - FROSTED 档色散解冻（FEAT-033 冻结范围收窄，见 N-UI-006 §3 修订
 *    记录）：玻璃珠边缘彩虹色散，受全局 LocalGlassChromatic 总闸；
 *  - 其余幅度参数（blur 4dp / lens 1.5dp·7dp / solidTint / edgeAlpha）
 *    仍逐字冻结 = v0.9.10 现状。
 */
internal fun resolveDropletGlassStyle(
    indicatorStyle: AbyssIndicatorStyle,
    palette: AbyssGlassPalette,
): AbyssGlassStyle = when (indicatorStyle) {
    // FROSTED 档：幅度参数逐字冻结 = v0.9.10 现状；N-UI-006 只解冻
    // 色散与透镜凸起两个光学开关。
    AbyssIndicatorStyle.FROSTED -> AbyssGlassStyle(
        blurRadius = 4.dp,
        blurEnabled = true,
        lensHeight = 1.5.dp,
        lensAmount = 7.dp,
        chromaticAberration = true,
        lensDepth = true,
        solidTint = palette.dropletTint,
        edgeAlpha = 1f,
    )
    // CLEAR 档（§4.2）：blurEnabled = false 跳过 vibrancy + blur（零
    // 模糊，背景 100% 清晰透出）；lens 只走边缘带（2.0/10dp）+ 色散；
    // 液滴膜 tint 用 clearDropletTint 极薄白/黑纱（≤0.08 alpha）；
    // N-UI-006：叠加透镜凸起（lensDepth）。
    AbyssIndicatorStyle.CLEAR -> AbyssGlassStyle(
        blurRadius = 0.dp,
        blurEnabled = false,
        lensHeight = 2.0.dp,
        lensAmount = 10.dp,
        chromaticAberration = true,
        lensDepth = true,
        solidTint = palette.clearDropletTint,
        edgeAlpha = 1f,
    )
}

@Composable
fun AbyssGlassBottomBar(
    backdrop: Backdrop?,
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    indicatorStyle: AbyssIndicatorStyle = AbyssIndicatorStyle.FROSTED,
    modifier: Modifier = Modifier,
) {
    // ARC-012 D-7：Mono 档换实底单样式底栏 —— 组件签名与
    // LocalAbyssGlassPalette 注入通道保持不变（模块纪律 1：业务零感知），
    // 指示器双样式在 Mono 档收敛为单样式（§附录 B Q4）。
    if (LocalMonoTheme.current) {
        MonoBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-015 §4.4：演出海报档底栏早退 —— 与 Mono 同构委托（组件签名与
    // 注入通道零改动）；玻璃胶囊 / 液滴 / 拖动手势全部让位，海报墙无玻璃
    // 语汇；四 tab 结构与路由行为不变。
    if (LocalStompboxTheme.current) {
        StompboxBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-016 §4.4：毛线计数档底栏早退 —— 同构委托（组件签名与注入通道
    // 零改动）；玻璃胶囊 / 液滴让位，悬浮贴纸胶囊 + 火焰橙选中药丸接管
    //（风格卡 §4「floating outlined tab bar」）；四 tab 结构与路由不变。
    if (LocalTuftTallyTheme.current) {
        TuftTallyBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-017 §4.4：花环月桂档底栏早退 —— 同构委托（组件签名与注入通道
    // 零改动）；玻璃胶囊 / 液滴让位，贴底白色顶圆角条接管（风格卡 §4
    //「Tab bar: white, 30pt top corners」）；四 tab 结构与路由不变。
    if (LocalPosyLaurelTheme.current) {
        PosyLaurelBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-018 §4.4：余烬缎带档底栏早退 —— 同构委托（组件签名与注入通道
    // 零改动）；玻璃胶囊 / 液滴让位，画布地板 + 平涂玻璃胶囊接管（风格卡
    // §4「glass tab capsule…on a solid canvas floor with a 26pt fade」）；
    // 四 tab 结构与路由不变。
    if (LocalEmberRibbonTheme.current) {
        EmberRibbonBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-019 §4.4：象牙潮汐档底栏早退 —— 同构委托（组件签名与注入通道
    // 零改动）；玻璃胶囊 / 液滴让位，沙潮地板 + 半透白胶囊壳接管（风格卡
    // §4 The Capsule：白 42% 壳 + 1pt 白 70% 描边 + #3A4250@10% r18 y8
    // 投影 —— 底栏即胶囊，浮在潮上）；四 tab 结构与路由不变。
    if (LocalIvoryTideTheme.current) {
        IvoryTideBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-020 §4.4：潮灯档底栏早退 —— 同构委托（组件签名与注入通道
    // 零改动）；玻璃胶囊 / 液滴让位，浮动奶油圆角条接管（风格卡 §4 Tab
    // bar：奶油面 + 1.2pt 海玻璃描边 + 6pt 内距 + 全系统唯一软投影
    // ink 10% / r16 / y8；选中 tab = 青蓝 14pt 圆角瓷片 + 白字）；四 tab
    // 结构与路由不变。
    if (LocalTideLampTheme.current) {
        TideLampBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // ARC-021 §4.4：糖果转盘档底栏早退 —— 同构委托（组件签名与注入通道
    // 零改动）；玻璃胶囊 / 液滴让位，控制环语汇浮动条接管（风格卡 §2
    //「200pt ring … lighter tint」+ §4「84pt centre key in a 100pt
    // recessed well (tint −15%)」+ 唯一投影 black 25%/r12/y6；选中
    // tab = 珍珠中心键 #F2F1EE 瓷片 + 墨字形）；四 tab 结构与路由不变。
    if (LocalCandyWheelTheme.current) {
        CandyWheelBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    // 合并批次：夜之城编号 dock 底栏早退分支随整档替换路线退役删除 ——
    // 赛博档（HUD 主线）走下方深渊 HUD 底栏外观变体（HudGlassBottomBar）。
    // N-UI-008 M1 · 深渊 HUD 独立主题底栏外观变体（旁路分支）：仅在 HUD
    // 作用域内生效（LocalHudTheme != null）；玻璃开关为开（backdrop 活源）
    // 时取 HudGlassSpec 外观变体（低透深红 + 更硬 blur + ×0.4 折射 + 红切角
    // 描边），无活源走实底 —— 不激活任何玻璃渲染（AC-11）；指示器选项值
    // 照常消费不覆写；四 tab 结构不变。与 mono 分支同构的早退委托
    //（组件签名与注入通道零改动；合并批次后即赛博档唯一底栏观感）。
    LocalHudTheme.current?.let { hud ->
        HudGlassBottomBar(
            hud = hud,
            backdrop = backdrop,
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            indicatorStyle = indicatorStyle,
            modifier = modifier,
        )
        return
    }
    val motion = rememberAbyssLiquidMotion(
        selectedIndex = selectedIndex,
        itemCount = items.size,
        bounce = LocalGlassLiquidBounce.current,
        // FR-TOUCH-002：长按形变 / 回弹参数组合期同步到既有 motion
        // （同步纪律同 bounce —— 不进 remember key，不重建 motion）。
        pressDeform = LocalGlassPressDeform.current,
        reboundDamping = LocalGlassReboundDamping.current,
    )
    val iconsBackdrop = rememberLayerBackdrop()
    val magnify = LocalGlassDropletMagnify.current
    // FR-TOUCH-001 零位移模式（默认开）：③ 图标层 zIndex 恒在液滴之上、
    // 恒定可见（只换 tint）；② 字形副本与 4c 液滴内图标整层下线，透镜改采
    // 真实背景 —— 触碰反馈只在玻璃材质绘制层（液滴形变 / 触碰弧光）发生。
    // false = 逐字还原旧交接观感（③ 淡出 + 4c 淡入的跨层字形交接）。
    val zeroDisplacement = LocalGlassZeroDisplacement.current
    // R03 D4：一次性裁决当前唯一图标提供方。
    // N-WP-008 补丁二轮：无采样源（T0 透传让位 / FROSTED 断路 / 一切
    // backdrop == null 场景）时 ② 字形副本层不登记、LENS 档透镜折射
    // 无从提供选中图标 —— 此时统一裁决 SINGLE_FRONT，由 4c 前景层兜底
    // 绘制，杜绝「无源时选中图标整格消失」（安全模式存量缺陷一并收口）。
    // FR-TOUCH-001 零位移模式同样裁决 SINGLE_FRONT —— 但 4c 不上线
    //（图标恒定可见于 ③，zIndex 在液滴之上），透镜直接采真实背景
    //（纯背景采样，图标让位 ③）。
    val glyphSource = if (backdrop == null) {
        NavGlyphSource.SINGLE_FRONT
    } else if (zeroDisplacement) {
        NavGlyphSource.SINGLE_FRONT
    } else {
        resolveGlyphSource(magnify, indicatorStyle)
    }
    // LENS 档透镜采 ②（字形副本层）；SINGLE_FRONT 档 ② 不登记字形，
    // 透镜改采真实背景（纯背景采样 —— 折射内容而非图标，图标让位 4c）。
    // 零位移模式 ② 不登记（字形副本整层下线），透镜同样采真实背景。
    val lensBackdrop: Backdrop? = when {
        backdrop == null -> null
        glyphSource == NavGlyphSource.LENS -> iconsBackdrop
        else -> backdrop
    }
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val density = LocalDensity.current
    val palette = LocalAbyssGlassPalette.current
    // v0.11.12：边缘光总闸（0 = 设置页「边缘渐变光」已关）—— 液滴 4d 与
    // 整栏 top rim（Glass.kt surfaceBlock）共用同一系数，开关才名副其实。
    val edgeGlow = LocalGlassEdgeGlow.current
    val edgeTint = LocalGlassEdgeTint.current
    val edgeColor = resolveEdgeColor(palette, edgeTint)
    // FR-TOUCH-001：触碰弧光强度（0 = 整层下线）。
    val touchRim = LocalGlassTouchRim.current
    val barStyle = rememberBarStyle()
    val dropletStyle = rememberDropletStyle(indicatorStyle)

    // FEAT-033：4b 薄膜 alpha 与 4d 边缘光模式按档位分支；FROSTED 档数值
    // 与 v0.9.10 逐字一致（dropletIndicatorAlpha / press*0.08 / FLOW）。
    val indicatorAlpha = when (indicatorStyle) {
        AbyssIndicatorStyle.FROSTED -> palette.dropletIndicatorAlpha
        AbyssIndicatorStyle.CLEAR -> palette.clearIndicatorAlpha
    }
    val indicatorPressGain = if (indicatorStyle == AbyssIndicatorStyle.FROSTED) 0.08f else 0.04f
    val rimMode = if (indicatorStyle == AbyssIndicatorStyle.CLEAR) AbyssRimMode.CLEAR else AbyssRimMode.FLOW
    // 色温档位与明暗双档同时对流光生效：FROSTED + 冷白旧实现强制
    // Color.White(alpha=1)，绕过 palette.rimColor 的深/浅档 alpha
    //（深色 0.42 / 浅色 0.55）—— 黑夜模式下 Pure White 叠加
    // BlendMode.Plus 高光即用户反馈的「指示器发白过曝」。统一取
    // resolveEdgeColor(palette, edgeTint)，与整栏描边 / AGSL 高光同色同强度。
    val rimColor = edgeColor

    var barWidthPx by remember { mutableIntStateOf(0) }
    val count = items.size.coerceAtLeast(1)
    val padPx = with(density) { BarHorizontalPadding.toPx() }
    val spacingPx = with(density) { SlotSpacing.toPx() }
    val slotWidthPx = if (barWidthPx > 0) {
        ((barWidthPx - 2f * padPx - spacingPx * (count - 1)) / count).coerceAtLeast(1f)
    } else {
        0f
    }
    val stridePx = slotWidthPx + spacingPx
    val slotWidthDp = with(density) { slotWidthPx.toDp() }
    val dropletX: () -> Float = { padPx + motion.visualIndex.value * stridePx }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BarBodyHeight)
            .onGloballyPositioned { barWidthPx = it.size.width }
            .pointerInput(items.size, motion, stridePx) {
                var lastUptime = 0L
                detectHorizontalDragGestures(
                    onDragStart = { lastUptime = 0L; motion.beginDrag() },
                    onDragEnd = {
                        // 拖动吸附收尾才提交路由（液滴先收敛再切页）；
                        // target 与当前 tab 相同 → 不触发二次切页。
                        motion.endDrag { target ->
                            if (target != currentSelectedIndex) currentOnSelect(target)
                        }
                    },
                    onDragCancel = { motion.cancelDrag() },
                ) { change, dragAmount ->
                    change.consume()
                    val now = change.uptimeMillis
                    val dtMs = if (lastUptime == 0L) 16L else (now - lastUptime).coerceAtLeast(1L)
                    lastUptime = now
                    val velocityPxPerSec = dragAmount / (dtMs / 1000f)
                    if (stridePx > 0f) {
                        motion.onDrag(dragAmount / stridePx, velocityPxPerSec, stridePx)
                    }
                }
            },
    ) {
        // ① 整栏玻璃
        AbyssGlassSurface(
            backdrop = backdrop,
            shape = CircleShape,
            style = barStyle,
            modifier = Modifier.matchParentSize(),
        ) {}

        // ② 背景采样源（R03 D4）：LENS 档登记「居中字形副本」供液滴透镜
        // 折射（图标几何中心 = 槽位几何中心，R02）；SINGLE_FRONT 档不登记
        // 字形（空层）—— 透镜改采真实背景，杜绝「折射 + 4c 副本」双重图标。
        // FR-TOUCH-001 零位移模式：字形副本整层下线（无 glyph 登记 → 本层
        // 不注册采样源，透镜改采真实背景，图标让位 ③）。
        Row(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = 0f }
                .then(
                    if (backdrop != null && glyphSource == NavGlyphSource.LENS) {
                        Modifier.layerBackdrop(iconsBackdrop)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = BarHorizontalPadding, vertical = NavGlyphRowVerticalPadding),
            horizontalArrangement = Arrangement.spacedBy(SlotSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyphSource == NavGlyphSource.LENS) {
                items.forEachIndexed { index, item ->
                    NavGlyph(
                        item = item,
                        tint = if (index == selectedIndex) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        // 满高约束：图标几何中心 = 槽位几何中心（= 底栏几何中心）
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        showLabel = false,
                        centerIcon = true,
                    )
                }
            }
        }

        // ③ 可见 Base 层：零位移模式（默认）zIndex 恒在液滴之上、恒定可见
        //（只换 tint，无 offset / scale / alpha —— FR-TOUCH-001 的硬条件：
        // 任意滑动 / 长按前后图标节点 getBoundsInRoot() 完全相等）；旧交接
        // 观感（zero_displacement = false）保留逐字淡出公式。
        Row(
            modifier = Modifier
                .matchParentSize()
                .then(if (zeroDisplacement) Modifier.zIndex(1f) else Modifier)
                .padding(horizontal = BarHorizontalPadding, vertical = NavGlyphRowVerticalPadding),
            horizontalArrangement = Arrangement.spacedBy(SlotSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val interaction = remember { MutableInteractionSource() }
                // FR-TOUCH-002：按下即起效（不等长按阈值，90ms tween 膨胀）；
                // Release / Cancel 一律回弹（膨胀归零 + 形变回弹，幂等）。
                // 拖动中 releasePress 不收口 —— 膨胀由 beginDrag / endDrag 链接管。
                LaunchedEffect(interaction, motion) {
                    interaction.interactions.collect { event ->
                        when (event) {
                            is PressInteraction.Press -> motion.onPress()
                            is PressInteraction.Release,
                            is PressInteraction.Cancel,
                            -> motion.releasePress()
                        }
                    }
                }
                val tint = if (index == selectedIndex) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                NavGlyph(
                    item = item,
                    tint = tint,
                    showLabel = true,
                    // 「液滴放大图标」名副其实修复（用户反馈「玻璃与液滴面板
                    // 选项无法生效」）：零位移档（默认开）下 4c 整层下线，
                    // magnify 旧实现结构性无消费方 —— 开关形同虚设。现零
                    // 位移档由 ③ 就地放大选中字形（1.18×，静态选中态变换，
                    // 与 tint 同拍切换、不参与滑动 / 长按交接，图标零位移
                    // 硬条件不受影响）；旧交接模式（!zeroDisplacement）仍
                    // 走 4c 液滴内放大，两条路径同一 1.18 系数。
                    iconScale = if (zeroDisplacement && magnify && index == selectedIndex) {
                        1.18f
                    } else {
                        1f
                    },
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (zeroDisplacement) {
                                Modifier
                            } else {
                                Modifier.graphicsLayer {
                                    val d = abs(motion.visualIndex.value - index)
                                    alpha = ((d - 0.5f) / 0.25f).coerceIn(0f, 1f)
                                }
                            }
                        )
                        .clip(CircleShape)
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            // FR-TOUCH-002：长按超过系统阈值触发形变起跳
                            //（onClick / 无障碍语义与旧 clickable 完全一致）。
                            onLongClick = { motion.beginLongPressDeform() },
                            onClick = { currentOnSelect(index) },
                        ),
                )
            }
        }

        // ④ 液滴小椭圆
        if (barWidthPx > 0) {
            Box(Modifier.matchParentSize()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(dropletX().roundToInt(), 0) }
                        .width(slotWidthDp)
                        .height(DropletHeight)
                        .graphicsLayer {
                            // N-UI-003 变更（2026-12-11 用户反馈「拖动会拉长」）：
                            // 速度驱动的横向拉伸形变（旧 scaleX = 1 + stretch*0.34、
                            // scaleY = 1 - stretch*0.10）全量下线 —— 拖动中液滴
                            // 横向最长被拉到 1.34×（叠按压 1.42×），观感即「拉长」。
                            // 现在只保留等轴按压膨胀（press，两轴同比例 +6%），
                            // 「液态感」由 4d 流光（stretch/velocity 甩光带）继续
                            // 承担 —— 速度通道永不参与形变。
                            // FR-TOUCH-002：长按形变走独立 deform 通道 ——
                            // 沿水平拉伸 / 纵向收窄（果冻形变只发生在玻璃材质
                            // 绘制层，与 indexAnim / pressAnim 互不抢属性，
                            // 松手回弹 spring 阻尼可调）。
                            val bulb = 1f + motion.press.value * 0.06f
                            val stretch = 1f + motion.deform.value * motion.deformAmplitude
                            val thin = 1f - motion.deform.value * motion.deformAmplitude * 0.35f
                            scaleX = bulb * stretch
                            scaleY = bulb * thin
                        }
                        .clip(CircleShape),
                ) {
                    // 4a 玻璃透镜
                    AbyssGlassSurface(
                        backdrop = lensBackdrop,
                        shape = CircleShape,
                        style = dropletStyle,
                        m3Container = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.matchParentSize(),
                    ) {}

                    // 4b 选中色薄膜（FEAT-033：FROSTED palette.dropletIndicatorAlpha
                    // + press*0.08；CLEAR clearIndicatorAlpha + press*0.04，压低
                    // 保证背景文字/图标清晰可读）
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                alpha = indicatorAlpha + motion.press.value * indicatorPressGain
                            }
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )

                    // 4c 唯一图标层（SINGLE GLYPH · R03）：SINGLE_FRONT 档
                    // 绘制唯一一份选中图标 —— 逐项绝对定位（「自身槽位 - 液滴
                    // 位置」，v0.11.22 公式不变）。
                    // 修复（用户反馈「先消失后进入液滴再下移」）：4c 复刻 ③
                    // Base 列布局（showLabel + labelAlpha=0 保留标签占位），容器
                    // 高取 BarBodyHeight 并上移 (72-56)/2 —— 图标中心与 ③ 的
                    // 27dp 基准重合（旧 centerIcon 居中于液滴 = 36dp，差 9dp，
                    // 即 FEAT-033 修订 0.5 登记过的「跳到偏下位置」）。
                    // alpha 区间与 ③ 的 ((d-0.5)/0.25) 交叉衔接：d=0.5 时 4c
                    // 全显、③ 全隐，中间无「两层都隐」的图标消失空档。
                    // FR-TOUCH-001：零位移模式本层整层下线 —— 图标恒定在 ③
                    //（zIndex 在液滴之上），液滴只留玻璃材质与光效。
                    if (glyphSource == NavGlyphSource.SINGLE_FRONT && !zeroDisplacement) {
                        val dropletToBarOffsetPx = with(density) {
                            ((BarBodyHeight - DropletHeight) / 2f).toPx()
                        }
                        Box(Modifier.matchParentSize()) {
                            items.forEachIndexed { index, item ->
                                Box(
                                    modifier = Modifier
                                        .offset {
                                            IntOffset(
                                                (padPx + index * stridePx - dropletX()).roundToInt(),
                                                -dropletToBarOffsetPx.roundToInt(),
                                            )
                                        }
                                        .requiredWidth(slotWidthDp)
                                        .requiredHeight(BarBodyHeight)
                                        .graphicsLayer {
                                            val distance = abs(motion.visualIndex.value - index)
                                            alpha = ((0.78f - distance) / 0.28f).coerceIn(0f, 1f)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NavGlyph(
                                        item = item,
                                        tint = MaterialTheme.colorScheme.primary,
                                        showLabel = true,
                                        labelAlpha = 0f,
                                        iconScale = if (magnify) 1.18f else 1f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }

                    // 4d 边缘渐变光（FEAT-033：FROSTED = FLOW 速度甩光带（现状）；
                    // CLEAR = 静态玻璃高光，光带冻结中心、rim 增益、四角点光）
                    Box(
                        Modifier
                            .matchParentSize()
                            .abyssLiquidRim(
                                motion,
                                mode = rimMode,
                                rimColor = rimColor,
                                glow = edgeGlow,
                            ),
                    )

                    // 4d-2 触碰弧光（FR-TOUCH-001）：滑近图标时液滴边缘触碰
                    // 高光 —— 径向光晕 + 近侧上下渐隐短弧，Plus 加光；与整栏
                    // 边缘光同一色温（resolveEdgeColor）与同一总闸
                    //（LocalGlassEdgeGlow），强度取「触碰弧光强度」滑杆；
                    // 全版本普通 paint，零常驻 invalidate。
                    Box(
                        Modifier
                            .matchParentSize()
                            .abyssTouchRim(
                                motion,
                                rimColor = edgeColor,
                                strength = touchRim,
                                glow = edgeGlow,
                            ),
                    )

                    // 4e 液滴轮廓渐变描边（v0.11.22）：与整栏 ① 的边缘渐变高光
                    // 同一色温、同一总闸；关闭时整条不绘制。
                    // N-UI-007：停靠位置改由 [resolveRimSweepBrush] 从 225°
                    // 受光角推导 —— 与整栏描边、AGSL 高光同一光源（旧实现
                    // 亮带在右缘 0.08/0.92，与左上主光打架）。
                    if (edgeGlow > 0f) {
                        val dropletBorder = remember(edgeColor) {
                            resolveRimSweepBrush(edgeColor)
                        }
                        Box(
                            Modifier
                                .matchParentSize()
                                .clip(CircleShape)
                                .border(1.dp, dropletBorder, CircleShape)
                                .graphicsLayer { alpha = edgeGlow },
                        )
                    }
                }
            }
        }
    }
}

/**
 * ARC-012 §7.5 单色档底栏：实底 `#1C1C1C` + 顶部 1dp 分割线，选中项
 * 顶部 2dp 白色指示条（32dp 宽，2dp 圆角）；无 blur / lens / 液滴 / 彩色。
 *
 *  - 选中 = 白色线框图标 + `#FFFFFF` 11sp 文字；未选中 = `#888888`
 *    （实测 4.81:1，AA）；
 *  - badge 收敛为 4dp 白点且不带数字（不用红色 badge —— 零色相）；
 *  - 不用白色填充块区分选中（会与 Hero 主按钮白块竞争，D-3 同源裁决）。
 */
@Composable
private fun MonoBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MonoColors.Surface),
    ) {
        // 顶部 1dp 分割线（§7.5：实底 + 分割线替代玻璃 rim）
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MonoColors.Track),
        )
        Row(Modifier.fillMaxWidth().height(MonoBarHeight)) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val tint = if (selected) MonoColors.On else MonoColors.NavUnselected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 项顶部 2dp 白色指示条（选中）；未选中保持同槽位，文字基线不跳
                    Box(
                        Modifier
                            .width(32.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) MonoColors.On else Color.Transparent),
                    )
                    Spacer(Modifier.size(6.dp))
                    if (item.badge != null) {
                        // §7.5：badge 用 4dp 白点且不带数字
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(MonoColors.On),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                    )
                }
            }
        }
    }
}

/**
 * ARC-015 §4.4：演出海报档底栏 —— 50dp 高度条排（10pt 间隔，风格卡
 * §4「Bottom bar」）：选中项 = 墨色 slab（图标 + 荧光黄标签），未选中 =
 * 白底 3dp 墨描边方格；每格自带 5dp 硬投影，按压态 = 元素位移 5dp
 * 「压进自己的硬投影」（§6 直切位移，无透明度变化、无涟漪 —— 涟漪让位
 * 给位移语义，与 Mono 底栏同款纪律）。
 *
 * 与 [MonoBottomBar] 同构的早退委托：badge 在海报档收敛为格右上 4dp
 * 墨点（零色相纪律不适用本档 —— 墨点即海报语汇）；文字色 / 图标色 /
 * 底色全部取 [StompboxColors] 平涂令牌，不随玻璃色板漂移。
 */
@Composable
private fun StompboxBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 深色档投影翻奶油色（剪影在墨墙上可见，ARC-015 §2 Android 化）。
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadowColor = if (darkCanvas) StompboxNightColors.HardShadow else StompboxColors.Ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = StompboxDimens.Margin,
                vertical = StompboxDimens.BarOuterPaddingV,
            ),
        horizontalArrangement = Arrangement.spacedBy(StompboxDimens.BarItemGap),
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val slot = RoundedCornerShape(StompboxDimens.BoxRadius)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(StompboxDimens.BarHeight)
                    .stompboxPressIntoShadow(interaction)
                    .stompboxHardShadow(
                        shape = slot,
                        offset = StompboxDimens.ShadowOffset,
                        color = shadowColor,
                    )
                    .clip(slot)
                    .background(if (selected) StompboxColors.Ink else StompboxColors.Surface)
                    .border(StompboxDimens.Border, StompboxColors.Ink, slot)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = "切换到${item.label}",
                        role = Role.Button,
                    ) { onSelect(index) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.badge != null) {
                    BadgedBox(
                        badge = {
                            Box(
                                Modifier
                                    .size(StompboxDimens.BadgeDot)
                                    .clip(CircleShape)
                                    .background(StompboxColors.Ink),
                            )
                        },
                    ) {
                        BarGlyph(item, selected)
                    }
                } else {
                    BarGlyph(item, selected)
                }
                Spacer(Modifier.size(StompboxDimens.BarGlyphGap))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) StompboxColors.Yellow else StompboxColors.Ink,
                )
            }
        }
    }
}

/** 海报档底栏字形：选中 = 荧光黄（墨 slab 上），未选中 = 墨（白底上）。 */
@Composable
private fun BarGlyph(item: AbyssNavItem, selected: Boolean) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = if (selected) StompboxColors.Yellow else StompboxColors.Ink,
        modifier = Modifier.size(StompboxDimens.BarGlyphSize),
    )
}

@Preview(name = "ARC-015 · Stompbox 底栏", showBackground = true, backgroundColor = StompboxPreviewConsts.CANVAS_BG)
@Composable
private fun StompboxBottomBarPreview() {
    AbyssTheme(stompbox = true, darkTheme = false) {
        var selected by remember { mutableIntStateOf(0) }
        StompboxBottomBar(
            items = listOf(
                AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
                AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
                AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
                AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
            ),
            selectedIndex = selected,
            onSelect = { selected = it },
        )
    }
}


/**
 * 槽位字形（② 采样副本 / ③ Base 层 / 4c 唯一图标层共用，R02 单一基准）：
 *
 *  - `centerIcon = false`（③ Base 列布局）：图标 + 标签两段列
 *    （[NavGlyphRowVerticalPadding] 统一垂直 padding）—— 未选中项可读标签；
 *  - `centerIcon = true`（② / 4c 液滴路径）：容器填满槽位高、图标几何
 *    中心 = 槽位几何中心（= 底栏几何中心）；[iconScale] 对整个图标块
 *    `graphicsLayer` 缩放并固定 [TransformOrigin.Center] —— 放大后几何
 *    中心不漂移（旧实现只缩 Icon 且用 -8dp 跨高度补偿，视觉重心上移）。
 */
@Composable
private fun NavGlyph(
    item: AbyssNavItem,
    tint: Color,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    iconScale: Float = 1f,
    /**
     * 标签透明度。0 = 保留排版占位但不可见 —— 列布局里需要与可见层完全
     * 同构的列高才能让图标落在同一 y（隐藏标签会少掉 label 行高）。
     */
    labelAlpha: Float = 1f,
    /** R02：图标几何中心对齐槽位几何中心（液滴路径）。 */
    centerIcon: Boolean = false,
) {
    if (centerIcon) {
        Box(
            modifier = modifier.graphicsLayer {
                scaleX = iconScale
                scaleY = iconScale
                transformOrigin = TransformOrigin.Center
            },
            contentAlignment = Alignment.Center,
        ) {
            if (item.badge != null) {
                BadgedBox(
                    badge = {
                        Text(
                            text = item.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onError,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.error)
                                .padding(horizontal = 4.dp),
                        )
                    },
                ) {
                    GlyphIcon(item, tint)
                }
            } else {
                GlyphIcon(item, tint)
            }
        }
        return
    }
    Column(
        modifier = modifier
            // 4c 复刻 ③ 列布局后仍需「液滴放大图标」：整列统一缩放并固定
            // TransformOrigin.Center，放大后图标几何中心不漂移（与
            // centerIcon 分支同款语义，③ 的 iconScale=1f 不加图层）。
            .then(
                if (iconScale != 1f) Modifier.graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    transformOrigin = TransformOrigin.Center
                } else Modifier,
            )
            .padding(vertical = NavGlyphRowVerticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (item.badge != null) {
            BadgedBox(
                badge = {
                    Text(
                        text = item.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 4.dp),
                    )
                },
            ) {
                GlyphIcon(item, tint)
            }
        } else {
            GlyphIcon(item, tint)
        }
        if (showLabel) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                color = tint.copy(alpha = tint.alpha * labelAlpha),
            )
        }
    }
}

@Composable
private fun GlyphIcon(item: AbyssNavItem, tint: Color) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}

/**
 * ARC-016 §4.4：毛线计数档底栏 —— 悬浮贴纸胶囊（风格卡 §4「floating
 * outlined tab bar」）：22dp 左右留边 + 7dp 内距 + 30dp 胶囊圆角 +
 * 1.5dp 深红描边 + 4dp 实心投影边；选中项展开为描边火焰橙药丸（图标 +
 * 白标签），未选中 = 裸 ink 图标；60dp 高；按压态 = 下沉压进投影边
 *（§6 直切位移，涟漪让位 —— 与 Mono / Stompbox 底栏同款纪律）。
 *
 * 与 [StompboxBottomBar] 同构的早退委托：badge 在本档收敛为图标右上
 * 4dp 火焰点（底栏选中态即每屏唯一火焰语义）；文字 / 图标 / 底色全部
 * 取 [TuftTallyColors] 平涂令牌，不随玻璃色板漂移。
 */
@Composable
private fun TuftTallyBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 深色档：描边 / 投影翻奶白剪影、卡面走深档 Surface（风格卡 dark 原生）。
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val edge = if (darkCanvas) TuftTallyNightColors.Edge else TuftTallyColors.Ink
    val barFill = if (darkCanvas) TuftTallyNightColors.Surface else TuftTallyColors.Surface
    val flame = if (darkCanvas) TuftTallyNightColors.Flame else TuftTallyColors.Flame
    val barShape = RoundedCornerShape(TuftTallyDimens.TabBarRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TuftTallyDimens.TabSideMargin),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TuftTallyDimens.TabHeight)
                .tuftDropEdge(
                    shape = barShape,
                    offset = TuftTallyDimens.DropEdge,
                    color = edge,
                )
                .clip(barShape)
                .background(barFill)
                .border(TuftTallyDimens.Outline, edge, barShape)
                .padding(TuftTallyDimens.TabInnerPadding),
            horizontalArrangement = Arrangement.spacedBy(TuftTallyDimens.TabItemGap),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                if (selected) {
                    // 选中项：展开为描边火焰橙药丸（图标 + 白标签）。
                    val pillShape = TuftTallyPillShape
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .tuftPressIntoEdge(interaction, TuftTallyDimens.RowDropEdge)
                            .clip(pillShape)
                            .background(flame)
                            .border(TuftTallyDimens.Outline, edge, pillShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClickLabel = "切换到${item.label}",
                                role = Role.Button,
                            ) { onSelect(index) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = TuftTallyColors.OnFlame,
                            modifier = Modifier.size(TuftTallyDimens.PillGlyphSize),
                        )
                        Spacer(Modifier.size(TuftTallyDimens.BarGlyphGap))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TuftTallyColors.OnFlame,
                        )
                    }
                } else {
                    // 未选中项：裸 ink 图标（无标签 —— 风格卡「the rest are
                    // Ink icons only」）。
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .tuftPressIntoEdge(interaction, TuftTallyDimens.RowDropEdge)
                            .clip(barShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClickLabel = "切换到${item.label}",
                                role = Role.Button,
                            ) { onSelect(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.badge != null) {
                            BadgedBox(
                                badge = {
                                    Box(
                                        Modifier
                                            .size(TuftTallyDimens.BadgeDot)
                                            .clip(CircleShape)
                                            .background(flame),
                                    )
                                },
                            ) {
                                TuftBarGlyph(item, edge)
                            }
                        } else {
                            TuftBarGlyph(item, edge)
                        }
                    }
                }
            }
        }
    }
}

/** 毛线计数档底栏字形：未选中 = ink 图标（选中药丸内直接 Icon 白）。 */
@Composable
private fun TuftBarGlyph(item: AbyssNavItem, tint: Color) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = tint,
        modifier = Modifier.size(TuftTallyDimens.BarGlyphSize),
    )
}

/**
 * ARC-017 §4.4 · 花环月桂档底栏：贴底白色顶圆角条（30pt top corners）。
 *
 * 风格卡 §4 Tab bar：「white, 30pt top corners, four items; selected
 * is coral-deep, others tertiary. Icons sit in a fixed 24pt-high slot so
 * all four labels share one baseline.」角标收敛为 ribbon 红 11pt 通知点
 *（§2「the 11pt notification dot」—— 唯一饱和红的第二用途）；字阶走
 * labelSmall（tab 11/600 的字重位）。深色档：卡面 / 文字色随 NightColors。
 */
@Composable
private fun PosyLaurelBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val barFill = if (darkCanvas) PosyLaurelNightColors.Surface else PosyLaurelColors.Surface
    val selectedTint = if (darkCanvas) PosyLaurelNightColors.CoralDeep else PosyLaurelColors.CoralDeep
    val unselectedTint = if (darkCanvas) PosyLaurelNightColors.Tertiary else PosyLaurelColors.Tertiary
    val barShape = RoundedCornerShape(
        topStart = PosyLaurelDimens.TabBarRadius,
        topEnd = PosyLaurelDimens.TabBarRadius,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(PosyLaurelDimens.TabBarContentHeight)
            .clip(barShape)
            .background(barFill),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val tint = if (selected) selectedTint else unselectedTint
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .posyPressIntoShadow(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = "切换到${item.label}",
                        role = Role.Button,
                    ) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // 图标固定 24pt 槽（四 tab 标签共享同一基线，§4）+ ribbon
                // 11pt 通知点（唯一饱和红的第二用途）。
                if (item.badge != null) {
                    BadgedBox(
                        badge = {
                            Box(
                                Modifier
                                    .size(PosyLaurelDimens.Dot)
                                    .clip(CircleShape)
                                    .background(PosyLaurelColors.Ribbon),
                            )
                        },
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(PosyLaurelDimens.TabGlyphSlot),
                        )
                    }
                } else {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(PosyLaurelDimens.TabGlyphSlot),
                    )
                }
                Spacer(Modifier.size(2.dp))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                )
            }
        }
    }
}

/**
 * ARC-018 §4.4 · 余烬缎带档底栏：画布地板 + 平涂玻璃胶囊 tab。
 *
 * 风格卡 §4 Tab capsule + §1 底部栈：「ultraThinMaterial 胶囊（Android
 * 化 = 白 12% 平涂 + 14% 描边）四 tab，选中 = 金；胶囊坐在实底画布
 * 地板上，地板顶缘 26pt 渐隐 —— 内容永不透底」。字面 tab 10.5/600 由
 * labelSmall（11sp）+ SemiBold 字重位承担；选中色 = 金（状态色，深档
 * Gold on 画布 12.77:1 / 浅档 GoldInk on 画布 4.63:1），未选 =
 * Secondary；角标 = 橙通知点（能量色，§2）。
 */
@Composable
private fun EmberRibbonBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val floor = if (darkCanvas) EmberRibbonColors.Canvas else EmberRibbonDayColors.Canvas
    val capsuleFill = if (darkCanvas) EmberRibbonColors.Glass else EmberRibbonDayColors.Glass
    val capsuleRim = if (darkCanvas) EmberRibbonColors.GlassStroke else EmberRibbonDayColors.GlassStroke
    val selectedTint = if (darkCanvas) EmberRibbonColors.Gold else EmberRibbonDayColors.GoldInk
    val unselectedTint = if (darkCanvas) EmberRibbonColors.Secondary else EmberRibbonDayColors.Secondary
    val badgeColor = if (darkCanvas) EmberRibbonColors.Orange else EmberRibbonDayColors.OrangeInk
    // 地板 = 顶缘 26pt 从透明画布渐入实底画布（内容不透底，风格卡 §4）
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(EmberRibbonDimens.BottomFadeHeight)
                .background(
                    Brush.verticalGradient(
                        listOf(floor.copy(alpha = 0f), floor),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .padding(horizontal = EmberRibbonDimens.Margin)
                .fillMaxWidth()
                .padding(bottom = 4.dp)
                .height(EmberRibbonDimens.TabBarContentHeight)
                .clip(EmberRibbonPillShape)
                .background(floor)
                .background(capsuleFill, EmberRibbonPillShape)
                .border(EmberRibbonDimens.Hairline, capsuleRim, EmberRibbonPillShape),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val tint = if (selected) selectedTint else unselectedTint
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 图标固定 24pt 槽（四 tab 标签共享同一基线，§4）+ 橙
                    // 通知点（能量色 —— §2「notification dot」）。
                    if (item.badge != null) {
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(EmberRibbonDimens.ActiveDot + 3.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(EmberRibbonDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(EmberRibbonDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = tint,
                    )
                }
            }
        }
    }
}

/**
 * ARC-019 §4.4 · Ivory Tide 底栏 —— 沙潮地板 + 半透白胶囊壳。
 *
 * 结构（风格卡 §1/§4 浏览面位语汇，与 EmberRibbonBottomBar 同构镜像）：
 *  - 潮汐地板 = 自底缘升起的沙金潮（IDLE 静息态 —— 工具箱是浏览面；
 *    顶缘从透明纸渐入，内容不透底）；
 *  - 胶囊壳 = 白 42% 填充 + 1pt 白 70% 描边 + #3A4250@10% r18 y8 投影
 *    + 5pt 内缩（§4 The Capsule 原值 —— 底栏即胶囊，浮在潮上）；
 *  - tab：选中 = Ink（墨字 / 墨形 —— 「每屏恰一枚墨心圆」的底栏表达：
 *    底栏不画墨心圆，选中态取墨色），未选 = Secondary；角标 = 腮红
 *    deep 通知点（潮汐回声位 —— 状态色只出现在潮与回声）；字面
 *    labelSmall 无衬线（§3「SF Pro ≤16pt」）；
 *  - 按压 = 0.6 不透明度暗化（§6 原值，[ivoryPressDim]）。
 */
@Composable
private fun IvoryTideBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shell = if (darkCanvas) IvoryTideNightColors.CapsuleShell else IvoryTideColors.CapsuleShell
    val rim = if (darkCanvas) IvoryTideNightColors.CapsuleShellStroke else IvoryTideColors.CapsuleShellStroke
    val selectedTint = if (darkCanvas) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    val unselectedTint = if (darkCanvas) IvoryTideNightColors.Secondary else IvoryTideColors.Secondary
    val badgeColor = if (darkCanvas) IvoryTideNightColors.TideSpeakingDeep else IvoryTideColors.TideSpeakingDeep
    // 地板 = 沙潮（顶缘自透明纸渐入 —— 内容不透底；潮区 = 胶囊 + 下方
    // 18pt 潮汐带，胶囊浮在潮上）
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IvoryTideDimens.TabBarContentHeight + IvoryTideDimens.CapsuleBottom + 8.dp)
                .ivoryTide(
                    hue = IvoryTideHue.IDLE,
                    heightFraction = 1f,
                    dark = darkCanvas,
                ),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = IvoryTideDimens.PageMargin)
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .height(IvoryTideDimens.TabBarContentHeight)
                    .clip(IvoryTidePillShape)
                    .ivoryCapsuleShadow(IvoryTidePillShape)
                    .background(shell)
                    .border(IvoryTideDimens.Hairline, rim, IvoryTidePillShape),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val interaction = remember { MutableInteractionSource() }
                    val tint = if (selected) selectedTint else unselectedTint
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .ivoryPressDim(interaction)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClickLabel = "切换到${item.label}",
                                role = Role.Button,
                            ) { onSelect(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        // 图标固定 24dp 槽（四 tab 标签共享同一基线）+ 腮红
                        // 通知点（潮汐回声 —— 状态色只住在潮与回声）。
                        if (item.badge != null) {
                            BadgedBox(
                                badge = {
                                    Box(
                                        Modifier
                                            .size(IvoryTideDimens.ThreadDot)
                                            .clip(CircleShape)
                                            .background(badgeColor),
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = tint,
                                    modifier = Modifier.size(IvoryTideDimens.TabGlyphSlot),
                                )
                            }
                        } else {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(IvoryTideDimens.TabGlyphSlot),
                            )
                        }
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}

/**
 * ARC-020 §4.4 · Tide Lamp 底栏 —— 浮动奶油圆角条。
 *
 * 结构（风格卡 §4 Tab bar 原值，与 IvoryTideBottomBar 同构镜像）：
 *  - 奶油 #FBFBF0 浮条 + 20pt 圆角 + 1.2pt 海玻璃描边 #7CC5D2 + 6pt
 *    内距 + **全系统唯一软投影**（ink 10% / r16 / y8，风格卡 §4「the
 *    only soft shadow in the system」）；
 *  - 渐变画布从条后穿过（§7 Do「Keep the gradient running behind
 *    everything, including the tab bar」—— 条悬浮于画布之上，四周留
 *    画布呼吸位）；
 *  - 选中 tab = 青蓝 14pt 圆角瓷片（白字形 + 白字面）；未选 = Secondary
 *    字形；字面 labelSmall（tab 11/500）；角标 = 黄油深「今晚」标记点
 *   （暖音回声位 —— butter 只用于待办/今晚语义）；
 *  - 按压 = 0.98 缩放无变色（§6 原值，[tideLampPressScale]）。
 */
@Composable
private fun TideLampBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surface = if (darkCanvas) TideLampNightColors.Surface else TideLampColors.Surface
    val rim = if (darkCanvas) TideLampNightColors.Outline else TideLampColors.Outline
    val selectedTile = if (darkCanvas) TideLampNightColors.Primary else TideLampColors.Primary
    val onTile = if (darkCanvas) TideLampNightColors.OnPrimary else TideLampColors.OnPrimary
    val unselectedTint = if (darkCanvas) TideLampNightColors.Secondary else TideLampColors.Secondary
    val badgeColor = if (darkCanvas) TideLampNightColors.ButterDeep else TideLampColors.ButterDeep
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(horizontal = TideLampDimens.PageMargin)
                .padding(bottom = TideLampDimens.ButtonBottomGap)
                .fillMaxWidth()
                .height(TideLampDimens.TabBarContentHeight + TideLampDimens.TabBarInnerPadding * 2)
                .clip(RoundedCornerShape(TideLampDimens.HeroRadius))
                .tideLampTabBarShadow(RoundedCornerShape(TideLampDimens.HeroRadius))
                .background(surface)
                .border(TideLampDimens.OutlineWidth, rim, RoundedCornerShape(TideLampDimens.HeroRadius))
                .padding(TideLampDimens.TabBarInnerPadding),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                // 选中 = 青蓝 14pt 圆角瓷片 + 白字形白字面；未选 = 透明底
                // Secondary 字（选中态反转，§1「Selected state inverts」）。
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tideLampPressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) }
                        .then(
                            if (selected) {
                                Modifier
                                    .clip(RoundedCornerShape(TideLampDimens.SelectedTileRadius))
                                    .background(selectedTile)
                            } else {
                                Modifier
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 图标固定 24dp 槽（四 tab 标签共享同一基线）+ 黄油深
                    // 「今晚」标记点（暖音回声位）。
                    if (item.badge != null) {
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (selected) onTile else unselectedTint,
                                modifier = Modifier.size(TideLampDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (selected) onTile else unselectedTint,
                            modifier = Modifier.size(TideLampDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) onTile else unselectedTint,
                    )
                }
            }
        }
    }
}

/**
 * ARC-021 §4.4 · Candy Wheel 底栏 —— 控制环语汇浮动条。
 *
 * 结构（风格卡 §2/§4 环语汇的底栏化承载，与 TideLampBottomBar 同构）：
 *  - 环色沉井条（tint −15% recessed well 语义）+ r44 设备圆角 +
 *    6dp 内距 + **全系统唯一投影**（black 25% / r12 / y6，风格卡 §2
 *    「Drop black 25% / r12 / y6」）；
 *  - 机身画布从条后穿过（机身塑料连续 —— 环浮在机身上）；
 *  - 选中 tab = 珍珠中心键 #F2F1EE 圆角瓷片（r44/2 + 墨字形全大写
 *    labelSmall；风格卡 §4「84pt centre key」+ §2「key-button
 *    #F2F1EE」）；未选 = 环上字形色（浅环墨 / 深环白，onTint 纪律）；
 *  - 角标 = 6pt 黄点（状态纪律 —— 黄唯二用途之一，§1 status chip）；
 *  - 按压 = 0.97 缩放（§6 原值，[candyWheelPressScale]）。
 */
@Composable
private fun CandyWheelBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val body = LocalCandyWheelBody.current
    val ringWell = body.ringWell
    val keyTile = CandyWheelColors.KeyButton
    val onKey = CandyWheelColors.OnBodyInk
    val unselectedTint = body.onTint
    val badgeColor = CandyWheelColors.Accent
    val barShape = RoundedCornerShape(CandyWheelDimens.DeviceRadius)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(horizontal = CandyWheelDimens.PageMargin)
                .padding(bottom = CandyWheelDimens.StatusGap)
                .fillMaxWidth()
                .height(CandyWheelDimens.TabBarContentHeight + CandyWheelDimens.TabBarInnerPadding * 2)
                .clip(barShape)
                .candyWheelRingShadow(barShape)
                .background(ringWell)
                .padding(CandyWheelDimens.TabBarInnerPadding),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                // 选中 = 珍珠中心键瓷片 + 墨字形；未选 = 环上字形色
                //（浅环墨 / 深环白 —— onTint 纪律）。
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .candyWheelPressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) }
                        .then(
                            if (selected) {
                                Modifier
                                    .clip(RoundedCornerShape(CandyWheelDimens.DeviceRadius / 2f))
                                    .background(keyTile)
                            } else {
                                Modifier
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 图标固定 24dp 槽（四 tab 标签共享同一基线）+ 6pt
                    // 黄点状态角标（黄唯二用途之一）。
                    if (item.badge != null) {
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(CandyWheelDimens.StatusDot)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (selected) onKey else unselectedTint,
                                modifier = Modifier.size(CandyWheelDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (selected) onKey else unselectedTint,
                            modifier = Modifier.size(CandyWheelDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) onKey else unselectedTint,
                    )
                }
            }
        }
    }
}
