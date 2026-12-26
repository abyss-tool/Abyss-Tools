package com.abyss.tools.core.designsystem.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.GlassProbe
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudPanelChrome
import com.abyss.tools.core.designsystem.theme.hud.hudPanelTint
import com.abyss.tools.core.designsystem.theme.hud.resolvedMotionProfile
import com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDimens
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxHardShadow
import com.abyss.tools.core.designsystem.theme.posylaurel.LocalPosyLaurelTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelNightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.posyCardShadow
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDayColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDimens
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideNightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDimens
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampNightColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelDimens
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.tufttally.LocalTuftTallyTheme
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDimens
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.tuftDropEdge
/**
 * ═══════════════════════════════════════════════════════════════════
 *  液态玻璃系统（Kyant0/AndroidLiquidGlass vendored 底座）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 业务 UI 禁止直接散落玻璃 API —— 一律经由本包。底层库替换时只改
 * glass 包，业务组件零感知（对齐 Android-Guru-Agent 的 GlassSurface 纪律）。
 *
 * 真实能力分层（诚实声明，禁止冒充）：
 *  - Backdrop 档（backdrop != null 且 API 31+）：真实采样源内容 →
 *    GPU RenderEffect blur →（API 33+）AGSL lens 折射/色散 → 霜面
 *    135°对角渐变 tint（浅色白膜/深色黑膜）→ 三段式边缘 rim →
 *    InnerShadow 厚度定界 + 冷灰外投影。
 *  - M3 卡面档（无源 或 API < 31）：标准 Material 3 卡面
 *    （surfaceContainerHigh 色阶 + 形状阶梯 + 标准阴影）+ Canvas chrome
 *    受光层（N-UI-014 F4 兑现 ARC-005 §4「边缘光」契约：顶 rim + sweep
 *    光带，恒 6% alpha，不读 FEAT-042 三参），仍零 GPU 管线。
 *
 * 明暗双档（v0.9.6）：色板由 Theme 注入 [LocalAbyssGlassPalette]，不再
 * 文件级常量硬编码深色值，修 v0.9.5 白天模式底部导航栏近黑 Bug。
 *
 * 采样收敛（v0.8.0）：真实液态玻璃当前仅底栏一处（闸门在 AbyssRoot），
 * 页内玻璃件一律 M3 卡面档。
 *
 * 自嵌套防线（v0.7.2）：vendored 库内建 isRecordingSelf 重入守卫。
 * 成环断路器（v0.7.4）：GlassRecordingGuard 判环拒绝跨源循环。
 * 嵌套深度预算（v0.7.4）：超 MAX_GLASS_NESTING_DEPTH 内层自动降级。
 *
 * 可读性守恒（N-UI-014 F1）：不利背景自动抬升膜中心下限 —— 调用侧 max
 *   合入（AGSL centerAlpha / 降级渐变终点），纯函数与注入通道见
 *   GlassReadability.kt；默认背景 0f 零干预，不钳位用户滑杆。
 * 分层投影（N-UI-014 F5）：shadowLayers 默认单层 12dp（存量零回归），
 *   仅整栏调用点可选 DUAL 双层；液滴与全部结构性主题档恒单层。
 */

/** 玻璃强度（0.4f 弱 ~ 1.6f 强）：设置页滑杆实时驱动 blur/lens 参数。 */
val LocalGlassIntensity = compositionLocalOf { 1f }

/**
 * 折射色散总开关（FEAT-042 精调面板）：false = 关闭 lens 的彩虹边缘
 * （lens 本体与模糊不受影响）。与逐件 [AbyssGlassStyle.chromaticAberration]
 * 取与（AND）—— 件级关闭 + 全局关闭任一命中即无色散。
 */
val LocalGlassChromatic = compositionLocalOf { true }

/**
 * 透镜凸起开关（N-UI-006 光学升级）：传给 vendored lens 的 depthEffect ——
 * 折射梯度上叠加径向分量，中心内容被微微放大，是「水滴透镜」的核心
 * 光学特征（对齐技术调研截图结论：真折射需 AGSL API 33+，仅液滴等
 * 小胶囊启用；整栏大平面不启用，避免背后整层内容畸变）。默认 false
 * 零回归 —— 只有液滴档显式开启。
 */
val LocalGlassLensDepth = compositionLocalOf { true }

/**
 * 边缘光泽系数（0f 无光泽 ~ 1f 默认，FEAT-042 精调面板）：乘进
 * [AbyssGlassStyle.edgeAlpha] —— 0 时玻璃件只剩采样与膜色，适合
 * 低光环境或 OLED 纯黑背景上压发光。
 */
val LocalGlassEdgeGlow = compositionLocalOf { 1f }

/**
 * 玻璃膜浓度（0.1f 极透 ~ 1f 默认，FEAT-042 精调面板）：缩放整栏
 * 135° 对角渐变 tint（白膜/黑膜）的 alpha —— 影响玻璃底色存在感，
 * 不影响模糊/折射/描边。液滴等 solidTint 件不受此系数影响。
 */
val LocalGlassTintOpacity = compositionLocalOf { 1f }

/**
 * 模糊强度系数（v0.11.22 液态玻璃精调）：乘进 [AbyssGlassStyle.blurRadius]，
 * 0.4 = 极简磨砂，1.6 = 浓雾面。与 [LocalGlassIntensity] 相乘后统一夹取。
 */
val LocalGlassBlurScale = compositionLocalOf { 1f }

/**
 * 折射强度系数（v0.11.22 液态玻璃精调）：乘进 lens 的 refractionHeight /
 * refractionAmount，0.4 = 轻微折射，1.6 = 强透镜。只影响边缘带折射，不影响模糊。
 */
val LocalGlassLensScale = compositionLocalOf { 1f }

/**
 * 液滴放大图标开关（v0.11.22）：false 时选中字形不再绘制 1.18× 的
 * 放大图标，只保留玻璃透镜与选中色薄膜（更接近纯 iOS 液滴的观感）。
 * 零位移档（默认开）由静态图标层就地放大选中字形；交接档由透镜取景窗
 * 放大 —— 两条路径同一 1.18 系数（开关名副其实，详见底栏 ③ 注释）。
 */
val LocalGlassDropletMagnify = compositionLocalOf { true }

/** 边缘光色温档位（v0.11.22）：冷白 / 暖金 / 极光。 */
val LocalGlassEdgeTint = compositionLocalOf { AbyssEdgeTint.COLD }

/**
 * 液态玻璃弹动效果开关（设置页「液态玻璃弹动」）：false = 平稳吸附
 *（前缘 spring 阻尼 0.9 / stiffness 420，N-UI-003 R05 手感；尾缘阻尼
 * 0.8 / 刚度 120 —— 透镜照常「先拉伸后收拢」只是不过冲）；true = 弹性
 * 回弹（前缘阻尼 0.62 / stiffness 380，尾缘阻尼 0.5 / 刚度 150 —— 收拢后
 * 向对侧鼓一下再回位，参考视频里的果冻回弹，N-UI-013）。
 *
 * 只改弹簧参数，不进 [rememberAbyssLiquidMotion] 的 remember key ——
 * 开关切换不得重建 motion、不得清空拖动状态（FEAT-033 已登记教训）。
 * 默认 false = 存量用户零回归，设置页可随时互切、重启保持。
 */
val LocalGlassLiquidBounce = compositionLocalOf { false }

// ── FR-TOUCH-001 / FR-TOUCH-002 触感反馈批次（液态玻璃指示器）─────────

/**
 * 图标零位移开关（设置页「图标零位移」，FR-TOUCH-001，默认 true）：
 * true = 图标层 `zIndex` 恒在液态透镜之上、恒定可见（只换 tint / 选中
 * 放大），透镜只折射真实背景 —— 触碰反馈只在玻璃材质绘制层（透镜形变 /
 * 触碰弧光）发生，图标节点零位移。
 * false = 交接观感（N-UI-013 取景窗形态）：基础层在透镜覆盖到的槽位按
 * 覆盖度互补淡出，透镜作为取景窗绘制该槽字形。旧「透镜折射字形副本」
 * 层已随 N-UI-013 整层下线（字形折射是「图标偏上 / 重影 / 消失」系列
 * 反馈的根因）。
 */
val LocalGlassZeroDisplacement = compositionLocalOf { true }

/**
 * 触碰弧光强度（0 无 ~ 1 满，设置页「触碰弧光强度」，FR-TOUCH-001，
 * 默认 0.75）：乘进 [abyssTouchRim] 的输出 alpha；与
 * [LocalGlassEdgeGlow] 总闸相乘 —— 整条边缘光链关闭时弧光一并下线。
 */
val LocalGlassTouchRim = compositionLocalOf { 0.75f }

/**
 * 长按形变幅度（0 关闭 ~ 0.25，设置页「长按形变幅度」，FR-TOUCH-002，
 * 默认 0.10）：液滴沿水平拉伸 / 纵向收窄的比例上限。0 = 功能关闭
 *（[AbyssLiquidMotion.beginLongPressDeform] 幂等直接返回）。Apple 未公布数值，
 * 工程起始值。
 */
val LocalGlassPressDeform = compositionLocalOf { DEFAULT_PRESS_DEFORM }

/**
 * 回弹 spring 阻尼比（0.3 果冻 ~ 1 无过冲，设置页「回弹阻尼」，
 * FR-TOUCH-002，默认 0.5）：长按形变松手回弹的弹簧阻尼 —— <1 允许
 * 果冻式过冲，静止后不留残影。只换弹簧参数，不重建 motion。
 */
val LocalGlassReboundDamping = compositionLocalOf { DEFAULT_REBOUND_DAMPING }

/**
 * 玻璃采样链是否在位（用户反馈「玻璃与液滴面板选项无法生效」）：
 * false = 底栏整条玻璃链已回落 M3 卡面（透传态壁纸镜像不可得 / 系统
 * 低于 Android 12 / 无活源），本页全部玻璃调校暂不生效。设置页
 * 「玻璃与液滴」据此如实告知原因（CORE-006 v2 同款纪律 —— 断路器
 * 降级必须可见可解释，不让人对著失效滑杆盲调）。由宿主壳在玻璃
 * locals 装配处单点提供；默认 true（未接线处不误报）。
 */
val LocalGlassSamplingLive = compositionLocalOf { true }

/**
 * 玻璃嵌套深度（v0.7.4）：玻璃件组合树内的层级，根为 0。
 * 供 [AbyssGlassSurface] 计算深度预算 —— 超深内层自动 Frosted。
 */
val LocalGlassNestingDepth = compositionLocalOf { 0 }

/** 玻璃最大嵌套深度（第 0 层 = 顶层玻璃件，可再嵌 2 层）。 */
const val MAX_GLASS_NESTING_DEPTH = 2

/**
 * lens（AGSL RuntimeShader 折射/色散）是否可用：由调用方注入；
 * 单项能力降级使用 runCatching 守卫，v0.9.6 移除跨会话断路器后
 * 默认 true，失败即跳过该项效果不影响进程存活。
 */
val LocalGlassLensEnabled = compositionLocalOf { true }

@Composable
fun rememberAbyssBackdrop(): LayerBackdrop = rememberLayerBackdrop()

fun Modifier.abyssBackdropSource(backdrop: LayerBackdrop): Modifier =
    layerBackdrop(backdrop)

/**
 * 玻璃样式参数集（真实采样档的单一调节面 —— 模糊 / 折射 / 受光）。
 * v0.9.6：移除硬编码 `tint`/`edgeColor`/`innerShadowColor`/`elevation`
 * 默认值，改为从 [AbyssGlassPalette] 读；留 blur/lens 等强度参数。
 */
data class AbyssGlassStyle(
    val blurRadius: Dp = 14.dp,
    /**
     * 模糊开关（FEAT-033）：false = Clear 档 —— effects 链整段跳过
     * vibrancy() + blur()（0 半径仍可能产生一次 GPU pass，故用布尔契约
     * 而非 blurRadius = 0 「隐式关模糊」），背景像素不被模糊、不被饱和度
     * 增强；lens / highlight / innerShadow / shadow 不受影响。
     */
    val blurEnabled: Boolean = true,
    val lensHeight: Dp = 2.dp,
    val lensAmount: Dp = 10.dp,
    val chromaticAberration: Boolean = true,
    /**
     * 透镜凸起（N-UI-006）：true = lens 的 depthEffect 分量开启 —— 折射
     * 梯度叠加径向凸起，中心内容微放大（水滴透镜光学特征）。AGSL
     * API 33+ 独占；低版本 lens() 整体跳过，本字段无副作用。
     */
    val lensDepth: Boolean = false,
    val edgeAlpha: Float = 0.9f,
    /** 覆写 tint（null 则用 palette 默认渐变；液滴等小胶囊传单色） */
    val solidTint: Color? = null,
)

/**
 * 统一玻璃容器。用法：
 * ```
 * val backdrop = rememberAbyssBackdrop()
 * Box(Modifier.fillMaxSize()) {
 *     Content(Modifier.abyssBackdropSource(backdrop))
 *     AbyssGlassSurface(backdrop, Modifier.align(Alignment.BottomCenter)) { ... }
 * }
 * ```
 */
@Composable
fun AbyssGlassSurface(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    style: AbyssGlassStyle = AbyssGlassStyle(),
    /** M3 卡面档容器色覆写（缺省 surfaceContainerHigh） */
    m3Container: Color? = null,
    /**
     * N-UI-014 F5 · 投影分层：SINGLE（默认，单层 12dp —— 存量调用点零回归）/
     * DUAL（近层 6dp·y+2dp + 远层 16dp·y+6dp·alpha×0.6，仅整栏 ① 调用点
     * 启用；液滴 4a 与全部结构性主题档恒默认 —— FEAT-033 冻结面零触碰，
     * 裁决 D）。DUAL 依赖外层约束定尺寸（matchParentSize / fillMaxSize
     * 型调用点），内容自撑尺寸的玻璃件勿启用。
     */
    shadowLayers: GlassShadowLayers = GlassShadowLayers.SINGLE,
    content: @Composable () -> Unit,
) {
    val intensity = LocalGlassIntensity.current
    val blurScale = LocalGlassBlurScale.current
    val lensScale = LocalGlassLensScale.current
    val nestingDepth = LocalGlassNestingDepth.current
    val lensEnabled = LocalGlassLensEnabled.current
    val lensDepthGlobal = LocalGlassLensDepth.current
    val chromatic = LocalGlassChromatic.current
    val edgeGlow = LocalGlassEdgeGlow.current
    val tintOpacity = LocalGlassTintOpacity.current
    val edgeTint = LocalGlassEdgeTint.current
    val palette = LocalAbyssGlassPalette.current
    val edgeColor = resolveEdgeColor(palette, edgeTint)
    // ARC-012 §4.5：主题档结构性关闭真实采样 —— Mono 档下液态玻璃整档
    // 失效（底栏另有实底绘制）：即便未来某调用方传入活源 backdrop，也在此
    // 归口层被拦下、结构性落 M3 卡面档，绝不出现「档内残留玻璃」。合并
    // 批次后赛博档（HUD 主线）不再结构性关玻璃 —— HUD 是旁路观感变体
    //（HudGlassSpec，AC-11），有活源时仍走真实玻璃管线。
    val mono = LocalMonoTheme.current
    // ARC-015 §4.1：演出海报档 —— 结构性关闭真实采样（即便未来调用方传入
    // 活源 backdrop 也在此归口层被拦下）：实底白卡 + 墨描边 + 硬投影，
    // 绝不出现「档内残留玻璃」（与 Mono §4.5 同构裁决）。
    val stompbox = LocalStompboxTheme.current
    // ARC-016 §4.1：毛线计数档 —— 同构结构性关闭真实采样（即便未来调用方
    // 传入活源 backdrop 也在此归口层被拦下）：实底贴纸卡 + 1.5dp 深红描边 +
    // 4dp 实心投影边，绝不出现「档内残留玻璃」（风格卡 §7 禁玻璃语汇）。
    val tuft = LocalTuftTallyTheme.current
    // ARC-017 §4.1：花环月桂档 —— 同构结构性关闭真实采样（即便未来调用方
    // 传入活源 backdrop 也在此归口层被拦下）：实底白卡 + 淡紫柔影，零描边
    //（风格卡 §4/§7 —— 表面靠填充分离，无玻璃语汇）。
    val posy = LocalPosyLaurelTheme.current
    // ARC-018 §4.1：余烬缎带档 —— 同构结构性关闭真实采样（即便未来调用方
    // 传入活源 backdrop 也在此归口层被拦下）：实底暖黑卡面 + 发丝线，
    // 零投影零折射（风格卡 §2「玻璃」= 白 12% 平涂 + 14% 描边，非液态
    // 玻璃管线）。
    val ember = LocalEmberRibbonTheme.current
    // ARC-019 §4.1：象牙潮汐档 —— 同构结构性关闭真实采样（即便未来调用方
    // 传入活源 backdrop 也在此归口层被拦下）：纸面实底 + 1dp 发丝线，
    // 零 blur / 零折射 / 零液滴（风格卡「无卡片无盒」的 Android 化让步：
    // 表面靠发丝线分离，唯一投影留给胶囊壳 —— ivoryCapsuleShadow）。
    val ivory = LocalIvoryTideTheme.current
    // ARC-020 §4.1：潮灯档 —— 同构结构性关闭真实采样（即便未来调用方
    // 传入活源 backdrop 也在此归口层被拦下）：奶油实底 + 1.2dp 海玻璃
    // 描边，零 blur / 零折射 / 零液滴（风格卡 §1「drawn with a 1.2pt
    // sea-glass outline instead of shadow」—— 描边而非高度分离器物）。
    val tideLamp = LocalTideLampTheme.current
    // ARC-021 §4.1：糖果转盘档 —— 同构结构性关闭真实采样（即便未来调用方
    // 传入活源 backdrop 也在此归口层被拦下）：近黑窗实底 + 1dp 发丝线，
    // 零 blur / 零折射 / 零液滴（风格卡 §7「Never use frosted blur」——
    // 直接封禁毛玻璃，窗内分层靠发丝线与色阶）。
    val candyWheel = LocalCandyWheelTheme.current
    // N-BG-002 §3.4：背景自适应乘性系数（仅缩放 tint alpha，用户 FEAT-042
    // 精调值 tintOpacity 仍优先生效 —— 二者相乘，自适应只 0.6–1.2 内微调）。
    val bgAdjust = LocalBackgroundGlassAdjustment.current
    val canRender = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val canSampleLive = canRender && nestingDepth < MAX_GLASS_NESTING_DEPTH && !mono && !stompbox && !tuft && !posy && !ember && !ivory && !tideLamp && !candyWheel
    val hasLiveSource = backdrop != null && canSampleLive

    // ── ARC-015 §4.1 海报面板档：白实底 + 3dp 墨描边 + 5dp 硬投影
    //（深色档投影翻奶油色 —— StompboxNightColors.HardShadow，剪影在墨墙
    // 上保持可见；描边永远画在卡面自身轮廓上，不受画布色影响）。
    if (stompbox) {
        val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val shadowColor = if (darkCanvas) StompboxNightColors.HardShadow else StompboxColors.Ink
        Surface(
            modifier = modifier.stompboxHardShadow(
                shape = shape,
                offset = StompboxDimens.ShadowOffset,
                color = shadowColor,
            ),
            shape = shape,
            color = m3Container ?: MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(StompboxDimens.Border, StompboxColors.Ink),
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── ARC-016 §4.1 毛线计数档：贴纸实底 + 1.5dp 深红描边 + 4dp 实心投影边
    //（深色档描边 / 投影边翻奶白剪影 —— 风格卡 dark.ink；卡面随画布走深档
    // Surface，与 stompbox「恒白卡」不同源：风格卡 dark.surface 原生给定）。
    if (tuft) {
        val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val tuftEdge = if (darkCanvas) TuftTallyNightColors.Edge else TuftTallyColors.Ink
        val tuftFill = m3Container
            ?: if (darkCanvas) TuftTallyNightColors.Surface else TuftTallyColors.Surface
        Surface(
            modifier = modifier.tuftDropEdge(
                shape = shape,
                offset = TuftTallyDimens.DropEdge,
                color = tuftEdge,
            ),
            shape = shape,
            color = tuftFill,
            border = BorderStroke(TuftTallyDimens.Outline, tuftEdge),
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── ARC-017 §4.1 花环月桂档：无描边白卡实底 + plum 5% / r16 / y6
    // 淡紫柔影（深色档卡面随画布走深档 Surface —— 风格卡 dark.surface
    // 原生给定；零描边零边框，风格卡 §7「surfaces separate by fill
    // alone」）。
    if (posy) {
        val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val posyFill = m3Container
            ?: if (darkCanvas) PosyLaurelNightColors.Surface else PosyLaurelColors.Surface
        Surface(
            modifier = modifier.posyCardShadow(shape = shape),
            shape = shape,
            color = posyFill,
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── ARC-018 §4.1 余烬缎带档：暖黑卡面实底 + 1dp 发丝线（胶囊档白 8%；
    // hero 10% / tile 6% 由 AbyssCard / 装饰件分档持有）；零投影 —— 除琥珀
    // 主操作与播放盘（emberAmberShadow 橙辉光）外全系统零投影，表面靠
    // 填充 + 发丝线分离（风格卡 §2 Hairline / §4）。
    if (ember) {
        val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val emberFill = m3Container
            ?: if (darkCanvas) EmberRibbonColors.Surface else EmberRibbonDayColors.Surface
        val emberRim = if (darkCanvas) EmberRibbonColors.Hairline else EmberRibbonDayColors.Hairline
        Surface(
            modifier = modifier,
            shape = shape,
            color = emberFill,
            border = BorderStroke(EmberRibbonDimens.Hairline, emberRim),
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── ARC-019 §4.1 象牙潮汐档：纸面实底 + 1dp 发丝线；零投影（唯一
    // 投影预算在胶囊壳 —— ivoryCapsuleShadow #3A4250@10% r18 y8；
    // 深档卡面随画布走夜纸暖阶）。玻璃结构性失效，绝不出现「档内残留
    // 玻璃」（与 Mono / Stompbox / Tuft / Posy / Ember 同构裁决）。
    if (ivory) {
        val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val ivoryFill = m3Container
            ?: if (darkCanvas) IvoryTideNightColors.Card else IvoryTideColors.Card
        val ivoryRim = if (darkCanvas) IvoryTideNightColors.Hairline else IvoryTideColors.Hairline
        Surface(
            modifier = modifier,
            shape = shape,
            color = ivoryFill,
            border = BorderStroke(IvoryTideDimens.Hairline, ivoryRim),
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── ARC-020 §4.1 潮灯档：奶油实底 + 1.2dp 海玻璃描边；零投影（全
    // 系统唯一投影在浮动底栏 —— tideLampTabBarShadow ink10%/r16/y8；
    // 深档卡面随画布走深青面）。玻璃结构性失效，绝不出现「档内残留
    // 玻璃」（与前六档同构裁决）。
    if (tideLamp) {
        val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val lampFill = m3Container
            ?: if (darkCanvas) TideLampNightColors.Surface else TideLampColors.Surface
        val lampRim = if (darkCanvas) TideLampNightColors.Outline else TideLampColors.Outline
        Surface(
            modifier = modifier,
            shape = shape,
            color = lampFill,
            border = BorderStroke(TideLampDimens.OutlineWidth, lampRim),
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── ARC-021 §4.1 糖果转盘档：近黑窗实底 + 1dp 发丝线；零投影（全
    // 系统唯一投影在控制环语汇 —— candyWheelRingShadow black25%/r12/
    // y6；单模设备脸明暗同值，窗面不随画布换档）。玻璃结构性失效
    //（风格卡 §7「Never use frosted blur」直接封禁毛玻璃 —— 与前七
    // 档同构裁决，绝不出现「档内残留玻璃」）。
    if (candyWheel) {
        val windowFill = m3Container ?: CandyWheelColors.Window
        Surface(
            modifier = modifier,
            shape = shape,
            color = windowFill,
            border = BorderStroke(CandyWheelDimens.BevelWidth, CandyWheelColors.WindowHairline),
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    // ── M3 卡面档
    if (!hasLiveSource) {
        // N-UI-008 M5（全局覆盖）→ 合并批次：HUD 切角深红卡面分支 ——
        // 仅在深渊 HUD 开启且 mono 未接管时生效；**不触碰**
        // canSampleLive 判定（有活源仍走原玻璃管线，AC-11）；结构线随
        // 强调色 colorScheme.primary 换装。
        val hud = LocalHudTheme.current
        if (hud != null && !mono) {
            // §28：卡面轮廓 = 面板切角（右上 / 左下）。
            val hudShape = HudShapes.panelShape()
            val hudThick = hud.resolvedMotionProfile().strokeThick
            Surface(
                modifier = modifier.hudPanelChrome(
                    shape = hudShape,
                    thick = hudThick,
                    line = MaterialTheme.colorScheme.primary,
                ),
                shape = hudShape,
                // §28：面板底随强调色预混（HIGH_CONTRAST 档收平为冻结近黑）。
                color = if (hudThick) HudTokens.Surface else hudPanelTint(),
            ) {
                CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                    content()
                }
            }
            return
        }
        // N-UI-014 F4 · M3 卡面 chrome（兑现 ARC-005 §4 Frosted 档「边缘光
        //（零 GPU 管线）」契约）：共享 drawGlassChrome 的顶 rim + sweep 光带，
        // 恒 6% alpha —— FEAT-042 FR-005「降级路径观感与三参无关」：chrome
        // 不读任何 LocalGlass* 精调参（edgeColor 只经色温档，非三参）；
        // Mono 档（ARC-012 §4.5 零玻璃语汇）结构性豁免 —— helper 只挂通用
        // M3 分支，其余结构性早退档零改动（F4 裁决）。
        val m3Chrome = if (mono) {
            Modifier
        } else {
            Modifier.drawWithContent {
                drawContent()
                drawGlassChrome(
                    shape = shape,
                    edgeColor = edgeColor,
                    glow = M3_CARD_CHROME_GLOW,
                )
            }
        }
        Surface(
            modifier = modifier.then(m3Chrome),
            shape = shape,
            color = m3Container ?: MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 1.dp,
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
        return
    }

    val effectiveBackdrop: Backdrop = backdrop ?: emptyBackdrop()

    // N-UI-014 F1 · 可读性守恒：不利背景的自动层膜中心下限（默认 0f 零
    // 干预；输入 = LocalBackgroundGlassAdjustment 同源背景统计量，零新增
    // 探针 / 零 GPU 回读，节流与 ±0.05 滞回由宿主壳侧承担 —— 裁决 A/R1）。
    // 只在下方调用侧取 max 合入：resolveEdgeMembraneAlpha 乘积语义与
    // GlassOpticsTest 逐字不动（E-05）。
    val bgStats = LocalGlassBackgroundStats.current
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val readabilityFloor = resolveReadabilityFloor(
        backgroundLuminance = bgStats.luma,
        variance = bgStats.variance,
        effectiveBlurRadius = style.blurRadius * intensity * blurScale,
        darkTheme = darkCanvas,
    )

    // N-UI-010：边缘聚集膜 shader（API 33+；null = OEM 编译失败或低版本，
    // 降级走旧对角渐变 —— 单项守卫纪律与 lens 同源）。
    val edgeMembraneShader = rememberEdgeMembraneShader()

    val shapeBlock = remember(shape) { { shape } }

    val effectsBlock: BackdropEffectScope.() -> Unit = remember(
        style, intensity, blurScale, lensScale, lensEnabled, lensDepthGlobal, chromatic,
        palette, darkCanvas,
    ) {
        {
            // OEM RenderEffect/AGSL 差异防御：单项失败降级为无该效果，
            // 组合树与进程存活优先（runCatching 单项守卫）。
            // FEAT-033（Clear 档）：blurEnabled = false 时整段跳过 vibrancy
            // + blur —— 背景像素不被模糊、不被饱和度增强；lens 保留供边缘
            // 带折射（仅边缘带，中心区域清晰）。
            // FEAT-042：色散与件级开关取与（件级 CLEAR/FROSTED 自定义优先保留）。
            // N-UI-006：depthEffect = 件级 lensDepth 且全局 LocalGlassLensDepth ——
            // 双闸取与，液滴透镜凸起可在设置层整体关断。
            // N-UI-005 取证（GlassProbe）：在每个咽喉处落「本进程首次到达」
            // 里程碑 —— 崩溃后下一次启动读取上一会话最后到达的阶段，区分
            // 死在 blur-applied 还是 lens-applied（AGSL 是 OEM 驱动最脆弱
            // 一环，NO_LENS 中间档到底该砍哪层由此取证决定，不靠猜）。
            // markOnce：effects 块位于 draw 路径，逐帧重复调用只记一次。
            if (style.blurEnabled) {
                if (runCatching { vibrancy() }.isSuccess) {
                    GlassProbe.markOnce(GlassProbe.STAGE_VIBRANCY)
                }
                if (runCatching { blur((style.blurRadius * intensity * blurScale).toPx()) }.isSuccess) {
                    GlassProbe.markOnce(GlassProbe.STAGE_BLUR)
                }
                // N-GLASS-NIGHT · 夜间亮度抬升（palette 驱动，仅深色画布）：
                // Apple HIG Materials —— regular 变体「blurs and adjusts the
                // luminosity of background content」。近黑背景的模糊输出近似
                // 纯黑，折射 / 色散层次被黑场吞掉、只剩平黑膜 + 白边（「塑料
                // 感」根因）。加法抬亮（ColorMatrix brightness 偏移）让
                // blur / lens 输出在夜间可见 —— 玻璃「被内里照亮」。
                if (darkCanvas && palette.backdropLuminosityLift > 0f) {
                    runCatching {
                        colorControls(
                            brightness = palette.backdropLuminosityLift,
                            contrast = palette.backdropContrastBoost,
                        )
                    }
                }
            }
            if (style.lensHeight > 0.dp && lensEnabled) {
                val lensApplied = runCatching {
                    val lensHeightPx = (style.lensHeight * intensity * lensScale).toPx()
                    val lensAmountPx = (style.lensAmount * intensity * lensScale).toPx()
                    // 边缘拖影根治（液态玻璃显示异常修复）：vendored lens() 的
                    // 采样外扩语义 = 保留 blur 垫的 padding 再减 refractionHeight
                    // —— 无模糊档（CLEAR 液滴）padding 恒 0、FROSTED 液滴
                    // blur(4dp) 也只垫出 2.5dp，而边缘带折射最远要外采
                    // refractionAmount（CLEAR 10dp / FROSTED 7dp）—— 越界段
                    // 全部落在录制层外，RuntimeShader 对 content 越界采样按
                    // Clamp 取边缘像素，视觉即液滴边缘整圈「拖影脏环」。
                    // 补齐预算到 refractionHeight + refractionAmount（lens()
                    // 内部再减回 refractionHeight，净剩 refractionAmount 的
                    // 真实采样余量）—— 边缘带读到的是真实背景内容的折射
                    //（iOS 原生液态玻璃透镜边缘观感），不再是 Clamp 条纹。
                    padding = resolveLensPadding(padding, lensHeightPx, lensAmountPx)
                    lens(
                        refractionHeight = lensHeightPx,
                        refractionAmount = lensAmountPx,
                        depthEffect = style.lensDepth && lensDepthGlobal,
                        chromaticAberration = style.chromaticAberration && chromatic,
                    )
                }.isSuccess
                if (lensApplied) GlassProbe.markOnce(GlassProbe.STAGE_LENS)
            } else if (style.lensHeight > 0.dp) {
                // NO_LENS 档（RenderSafeMode 断路器中档）：如实记录「跳过了
                // lens」—— 若本会话仍崩，最后阶段停在 blur-applied，即证伪
                //「lens 是唯一元凶」、指向 vibrancy/blur 层。
                GlassProbe.markOnce(GlassProbe.STAGE_LENS_SKIPPED)
            }
        }
    }

    val highlightBlock = remember(style, palette, edgeGlow, edgeColor) {
        {
            Highlight(
                // N-UI-010 去塑料感：0.8dp 发丝线 → 2dp 镜面反射带 —— 玻璃的
                // 「活」感来自宽而亮的方向性镜面高光（225° 样式与 alpha 总闸
                // 语义不动，只加宽光带）。
                width = EDGE_HIGHLIGHT_WIDTH,
                blurRadius = EDGE_HIGHLIGHT_BLUR,
                alpha = (style.edgeAlpha * edgeGlow).coerceIn(0f, 1f),
                style = resolveHighlightStyle(edgeColor, palette),
            )
        }
    }

    val innerShadowBlock = remember(palette) {
        {
            InnerShadow(
                radius = 6.dp,
                offset = DpOffset(0.dp, 3.dp),
                color = palette.innerShadowColor,
                alpha = 1f,
            )
        }
    }

    val surfaceBlock: DrawScope.() -> Unit = remember(
        style, palette, tintOpacity, edgeGlow, edgeColor, bgAdjust, shape, readabilityFloor,
    ) {
        {
            // N-UI-007：shape 进 remember key —— 下方 sweep 描边 createOutline
            // 捕获了 shape，动态形状调用方（当前无，但 API 面允许）换形状时若
            // key 缺位会画旧轮廓（其余效果块 shapeBlock 已有 shape key，此处
            // 补齐后三块一致）。
            val tint = style.solidTint
            if (tint != null) {
                // 液滴等小胶囊：单色填充（FEAT-042 膜浓度只管整栏渐变，
                // 液滴膜白纱/黑纱已是极低 alpha，再缩就没了）
                drawRect(tint)
            } else {
                // 整栏膜色（N-UI-010 去塑料感）：边缘聚集膜优先 —— 密度从
                // 边缘峰值向中心平滑衰减（AGSL SDF，API 33+），中心近乎
                // 清透、边缘带既折射又更「实」，透镜质感取代亚克力平铺。
                // 降级链：API 31/32 / 非 CornerBasedShape / OEM shader 编译
                // 失败 → 旧 135° 对角渐变（观感 = 升级前，与 Highlight
                // Default 的降级纪律同构）。
                val membraneShader = edgeMembraneShader
                val membraneRadii =
                    if (membraneShader != null) resolveMembraneCornerRadii(shape) else null
                if (membraneShader != null && membraneRadii != null) {
                    val membrane = resolveEdgeMembraneAlpha(
                        palette = palette,
                        tintOpacity = tintOpacity,
                        tintScale = bgAdjust.tintScale,
                    )
                    membraneShader.setFloatUniform("size", size.width, size.height)
                    membraneShader.setFloatUniform("cornerRadii", membraneRadii)
                    membraneShader.setFloatUniform("edgeWidth", EDGE_MEMBRANE_WIDTH.toPx())
                    membraneShader.setColorUniform(
                        "color",
                        palette.barTintStart.copy(alpha = 1f).toArgb(),
                    )
                    membraneShader.setFloatUniform("edgeAlpha", membrane.edgePeak)
                    // N-UI-014 F1：下限只在调用侧合入（max），edgePeak 与乘积
                    // 语义逐字不动 —— 不利背景时中心不 1:1 透穿（修 D1/D2）。
                    membraneShader.setFloatUniform(
                        "centerAlpha",
                        maxOf(membrane.centerFloor, readabilityFloor),
                    )
                    drawRect(brush = ShaderBrush(membraneShader))
                } else {
                    // 旧对角渐变（降级档零回归）：FEAT-042 膜浓度 + N-BG-002
                    // 背景自适应 tintScale 乘性叠加语义原样。
                    // 整栏：135°对角渐变填充（iOS 26 液态玻璃白膜/黑膜）；
                    // FEAT-042：膜浓度系数缩放渐变两端 alpha（0.1 = 极透玻璃）
                    // N-BG-002：背景自适应 tintScale 乘性叠加（0.6–1.2 微调）。
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                palette.barTintStart.copy(
                                    alpha = palette.barTintStart.alpha * tintOpacity * bgAdjust.tintScale,
                                ),
                                palette.barTintEnd.copy(
                                    // N-UI-014 F1：降级档（旧对角渐变 / API
                                    // 31/32 / 非 CornerBasedShape / OEM shader
                                    // 编译失败）终点同样取下限 —— D1/D2 不留死角。
                                    alpha = maxOf(
                                        palette.barTintEnd.alpha * tintOpacity * bgAdjust.tintScale,
                                        readabilityFloor,
                                    ),
                                ),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                    )
                }
                // 顶部 rim + 轮廓 sweep 光带：N-UI-014 F4 抽为共享
                // [drawGlassChrome]（真实采样档与 M3 卡面档同一 Canvas 受光
                // 层，兑现 ARC-005 §4 契约）；API 31/32（有 blur 无 AGSL）在
                // helper 内扩为「外亮 / 内暗」双段透镜边 —— 合并层序，不新增
                // 第二套光源。edgeGlow 总闸语义原样（0 时整条不绘制，FR-005）。
                drawGlassChrome(
                    shape = shape,
                    edgeColor = edgeColor,
                    glow = edgeGlow,
                    lensEdge = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU,
                    lensEdgeInnerColor = palette.innerShadowColor,
                )
            }
        }
    }

    if (shadowLayers == GlassShadowLayers.DUAL) {
        // N-UI-014 F5 · 双层投影（裁决 D：显式参数隔离，仅整栏 ① 调用点
        // 启用）：近层 6dp / y+2dp 承接接触阴影，远层 16dp / y+6dp /
        // alpha×0.6 撑环境分离度 —— 弱背景上不再只靠压暗分离（修视频反面
        // 样本 D6）。投影色由 palette 阴影单一事实源派生
        //（copy(alpha = ×0.6f)），不写死新色值；Modifier.shadow 无 y 偏移
        // 与 alpha 参数 —— 用只含投影的 Spacer 节点 + graphicsLayer
        // translationY 实现几何拆分。玻璃面本层不再叠 12dp 单层投影；
        // 液滴 4a / 卡面档 / 结构性档不进本分支（FEAT-033 冻结面零触碰）。
        val farAmbient = palette.ambientShadowColor.copy(
            alpha = palette.ambientShadowColor.alpha * GLASS_SHADOW_FAR_ALPHA_SCALE,
        )
        val farSpot = palette.spotShadowColor.copy(
            alpha = palette.spotShadowColor.alpha * GLASS_SHADOW_FAR_ALPHA_SCALE,
        )
        Box(modifier) {
            Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { translationY = GLASS_SHADOW_FAR_OFFSET_Y.toPx() }
                    .shadow(
                        elevation = GLASS_SHADOW_FAR_ELEVATION,
                        shape = shape,
                        clip = false,
                        ambientColor = farAmbient,
                        spotColor = farSpot,
                    ),
            )
            Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { translationY = GLASS_SHADOW_NEAR_OFFSET_Y.toPx() }
                    .shadow(
                        elevation = GLASS_SHADOW_NEAR_ELEVATION,
                        shape = shape,
                        clip = false,
                        ambientColor = palette.ambientShadowColor,
                        spotColor = palette.spotShadowColor,
                    ),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        this.shape = shape
                        this.clip = true
                    }
                    .drawBackdrop(
                        backdrop = effectiveBackdrop,
                        shape = shapeBlock,
                        effects = effectsBlock,
                        highlight = highlightBlock,
                        shadow = { null },
                        innerShadow = innerShadowBlock,
                        onDrawSurface = surfaceBlock,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                    content()
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .shadow(
                    elevation = 12.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = palette.ambientShadowColor,
                    spotColor = palette.spotShadowColor,
                )
                .graphicsLayer {
                    this.shape = shape
                    this.clip = true
                }
                .drawBackdrop(
                    backdrop = effectiveBackdrop,
                    shape = shapeBlock,
                    effects = effectsBlock,
                    highlight = highlightBlock,
                    shadow = { null },
                    innerShadow = innerShadowBlock,
                    onDrawSurface = surfaceBlock,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
                content()
            }
        }
    }
}

/**
 * 边缘光颜色解析（v0.11.22）：按色温档位覆写 palette 的 rim 色，alpha 沿用
 * palette（明暗双档的受光强度不变，只换色相）。
 */
internal fun resolveEdgeColor(palette: AbyssGlassPalette, tint: AbyssEdgeTint): Color = when (tint) {
    AbyssEdgeTint.COLD -> palette.rimColor
    AbyssEdgeTint.WARM -> Color(0xFFFFC98A).copy(alpha = palette.rimColor.alpha)
    AbyssEdgeTint.AURORA -> Color(0xFF7DD8FF).copy(alpha = palette.rimColor.alpha)
}

// ── 边缘拖影根治 · lens 折射采样外扩预算 ────────────────────────────────
//
// 背景（液态玻璃显示异常修复）：vendored `Lens.kt` 的采样外扩语义是
// 「保留 blur 垫的 padding，再减去 refractionHeight」—— 它假设调用链
// 永远 blur→lens（blur 垫的 padding ≥ refractionHeight + refractionAmount）。
// 本仓 FEAT-033 的 CLEAR 液滴（blurEnabled = false，padding 恒 0）与
// FROSTED 液滴（blur 4dp 只垫出 2.5dp，refractionAmount 却有 7dp）都
// 违反该假设 —— 边缘带折射越界采样录制层外的 Clamp 像素，视觉即液滴
// 边缘整圈「拖影脏环」（iOS 原生透镜边缘是真实背景内容的折射）。
//
// 本函数把外扩预算补齐到 refractionHeight + refractionAmount：lens()
// 内部减回 refractionHeight 后净剩 refractionAmount，恰好覆盖边缘带
// 最远外采距离 —— 折射全带宽读到真实内容，零 Clamp 条纹。

/**
 * lens 折射采样外扩预算（纯函数，[GlassOpticsTest] 单测锚点）：
 * `max(currentPadding, refractionHeight + refractionAmount)` ——
 * 已有外扩（如 blur 垫的）更大时保持不动（整栏既有行为零回归），
 * 不足时补齐到边缘带最远外采距离。
 */
internal fun resolveLensPadding(
    currentPadding: Float,
    refractionHeight: Float,
    refractionAmount: Float,
): Float = maxOf(currentPadding, refractionHeight + refractionAmount)

// ── N-UI-007 · 光向统一：Canvas 轮廓光带的 225° 受光模型 ──────────────────
//
// 背景：N-UI-006 已把 AGSL 高光升级为 225° 方向性受光（左上主光 + 右下
// 环境补光），但 Canvas 绘制的两处轮廓光带（整栏 sweep 描边 / 液滴 4e
// 描边）仍是旧「右缘受光」模型（亮带在 0.06/0.94 两段）—— 同一块玻璃
// 上叠加两个互相打架的光源。本批把 Canvas 光带全部改为从同一受光角推导，
// 与 AGSL 高光同向；API 31/32（无 AGSL 高光档）由此免费获得方向性受光
// （技术调研截图结论：低版本降级为磨砂模糊时，受光感无需 AGSL）。

/** 受光法线角（N-UI-007）：AGSL DefaultHighlight 与 Canvas 光带共用的光源方向。 */
internal const val GLASS_LIGHT_ANGLE_DEG = 225f

/**
 * 光向角 → sweep 停靠位置。sweep 渐变 0f = 3 点钟起顺时针（0.25 = 6 点 /
 * 0.5 = 9 点 / 0.75 = 12 点），与屏幕坐标（y 向下）下数学角同向 ——
 * 225° 受光边缘（左上角）恰落在 t = 225 / 360 = 0.625。
 */
internal fun lightAngleToSweepT(angleDeg: Float): Float =
    (((angleDeg % 360f) + 360f) % 360f) / 360f

/** sweep 光带停靠点：t 位置 × 边缘光 alpha 系数（单测锚点，EdgeLightModelTest）。 */
internal data class RimSweepStop(val t: Float, val alphaScale: Float)

/** 左上主光峰值 / 相邻边次级亮带 / 对角环境补光的 alpha 权重。 */
internal const val RIM_SWEEP_PEAK_ALPHA = 0.90f
internal const val RIM_SWEEP_SECONDARY_ALPHA = 0.55f
internal const val RIM_SWEEP_AMBIENT_ALPHA = 0.38f

/**
 * 225° 受光模型的 sweep 停笛推导（N-UI-007）:
 *  - 主光峰位 = [GLASS_LIGHT_ANGLE_DEG] 映射（0.625，左上角）；
 *  - 次级亮带 = 峰位 ± 45°（相邻的左 / 顶两边中点）；
 *  - 环境补光 = 对角（右下角，AGSL DefaultHighlight 的 abs(dot) 对角亮线同源）；
 *  - 右上 / 底边两段无光（abs(dot) 模型下恒暗的两条边）；
 *  - 0f 与 1f 双端点归零，保证环回处（3 点钟）渐变连续。
 */
internal fun resolveEdgeSweepStops(): List<RimSweepStop> {
    val peak = lightAngleToSweepT(GLASS_LIGHT_ANGLE_DEG)
    val ambient = (peak + 0.5f) % 1f
    val secondaryLow = (peak + 0.875f) % 1f
    val secondaryHigh = (peak + 0.125f) % 1f
    val darkClock = (peak + 0.25f) % 1f
    val darkCounter = (peak + 0.625f) % 1f
    return listOf(
        RimSweepStop(0f, 0f),
        RimSweepStop(ambient, RIM_SWEEP_AMBIENT_ALPHA),
        RimSweepStop(darkCounter, 0f),
        RimSweepStop(secondaryLow, RIM_SWEEP_SECONDARY_ALPHA),
        RimSweepStop(peak, RIM_SWEEP_PEAK_ALPHA),
        RimSweepStop(secondaryHigh, RIM_SWEEP_SECONDARY_ALPHA),
        RimSweepStop(darkClock, 0f),
        RimSweepStop(1f, 0f),
    ).sortedBy { it.t }
}

/**
 * Canvas 轮廓光带刷（N-UI-007）：整栏 sweep 描边与液滴 4e 描边共用同一
 * 225° 受光模型 —— 光向单一事实源，两处先同步同调。center 缺省
 * （[androidx.compose.ui.geometry.Offset.Unspecified]），绘制期取绘制区域
 * 中心（旧实现两处都传矩形中心，语义等价）。
 */
internal fun resolveRimSweepBrush(edgeColor: Color): Brush = Brush.sweepGradient(
    *resolveEdgeSweepStops()
        .map { it.t to edgeColor.copy(alpha = edgeColor.alpha * it.alphaScale) }
        .toTypedArray(),
)

/** 顶部 1px rim 主光带峰位（N-UI-007：225° 左上主光的顶边投影，偏左不居中）。 */
internal const val TOP_RIM_PEAK_T = 0.30f

/** 顶 rim 渐变跨度（0.04 ~ 0.92，旧 0.1 ~ 0.9 收窄两端暗边）。 */
internal const val TOP_RIM_SPAN_START_T = 0.04f
internal const val TOP_RIM_SPAN_END_T = 0.92f

/**
 * 高光样式解析（N-UI-006 光学升级）：方向性镜面高光替代均匀描边光。
 *
 *  - [HighlightStyle.Default]（AGSL，API 33+）：受光法线 225°（左上主光 +
 *    右下环境补光，falloff 1.5 聚焦对角亮带）—— 对齐截图调研里 iOS 级
 *    液态玻璃库（Glasmio / AndroidLiquidGlassView）的「真实受光」卖点；
 *  - API 31/32：Default.createShader 返回 null → 纯色描边（即旧 Plain
 *    观感），降级链零额外代码；
 *  - BlendMode 沿用 palette 明暗分档（浅色 SrcOver 防过曝 / 深色 Plus），
 *    与旧 Plain 实现同源。
 */
internal fun resolveHighlightStyle(
    edgeColor: Color,
    palette: AbyssGlassPalette,
): HighlightStyle = HighlightStyle.Default(
    color = edgeColor,
    blendMode = palette.highlightBlendMode,
    // N-UI-007：受光角升格为共享常量 —— Canvas 轮廓光带（resolveEdgeSweepStops）
    // 从同一角度推导，AGSL 高光与 Canvas 光带永不再各自为政。
    angle = GLASS_LIGHT_ANGLE_DEG,
    falloff = 1.5f,
)

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-010 · 液态玻璃去塑料感：边缘聚集膜（EdgeMembrane）
// ═══════════════════════════════════════════════════════════════════════
//
// 诊断（用户反馈「液态玻璃效果太塑料了」）：旧膜色是 135° 对角平铺渐变
//（浅色白膜 38%→8%），整条栏被一层均匀乳白薄膜罩住 —— 磨砂亚克力的视觉
// 特征。真实液态玻璃（iOS 26 材质语言）密度向边缘聚集：边缘带既折射又
// 更「实」，中心是透镜的清透 —— 这是「玻璃质感」与「塑料质感」的分水岭。
//
// SDF 助手（radiusAt / sdRoundedRect）与 vendor/backdrop Shaders.kt 逐行
// 同源（Apache-2.0，作者 Kyant）—— glass 包内联一份，vendor 底座零改动，
// 上游升级路径不受影响（R4 归口：改动只在 glass 包，业务零感知）。

/**
 * 边缘聚集膜 shader（N-UI-010）：按「距边缘 SDF 距离」把膜 alpha 从
 * 边缘峰值 [EdgeMembraneAlpha.edgePeak] 线性衰减到中心地面
 * [EdgeMembraneAlpha.centerFloor]，带宽 [EDGE_MEMBRANE_WIDTH]。输出为
 * 预乘 half4（与 vendor DefaultHighlight 的输出约定同源）。
 */
private const val EdgeMembraneShaderString = """
uniform float2 size;
uniform float4 cornerRadii;
uniform float edgeWidth;
layout(color) uniform half4 color;
uniform float edgeAlpha;
uniform float centerAlpha;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(coord, cornerRadii);
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    float inside = max(-sd, 0.0);
    float t = clamp(inside / max(edgeWidth, 1.0), 0.0, 1.0);
    float a = mix(edgeAlpha, centerAlpha, t);
    return half4(color.rgb * a, a);
}
"""

/**
 * 边缘聚集带宽（N-UI-010 工程起始值）：膜密度从边缘峰值衰减到中心地面
 * 的距离。Apple 未公布数值，同 [LocalGlassPressDeform] 起始值纪律 ——
 * 真机回归（QA-003）可调。
 */
internal val EDGE_MEMBRANE_WIDTH = 10.dp

/** 宽镜面高光带（N-UI-010 去塑料感）：0.8dp 发丝线 → 2dp 镜面反射带。 */
internal val EDGE_HIGHLIGHT_WIDTH = 2.dp

/** 镜面高光柔边（N-UI-010）：旧 1.2dp 收敛到与新宽度同源的 2dp。 */
internal val EDGE_HIGHLIGHT_BLUR = 2.dp

/**
 * 边缘聚集膜 alpha 对（N-UI-010 纯函数，GlassOpticsTest 单测锚点）。
 * N-UI-014 起随 [resolveEdgeMembraneAlpha] 一同 public（设置页提示态
 * 同口径计算 edgePeak）—— 字段与断言语义逐字不动。
 */
data class EdgeMembraneAlpha(
    /** 边缘峰值（= palette.barTintStart.alpha 经用户与自适应缩放）。 */
    val edgePeak: Float,
    /** 中心地面（= palette.barTintEnd.alpha 经同一缩放）。 */
    val centerFloor: Float,
)

/**
 * 膜密度边缘聚集解析（N-UI-010 纯函数）：峰值 / 地面分别沿用 palette
 * 渐变两端既有 alpha（单一事实源零改动，只改「分布」—— 对角平铺 →
 * 边缘聚集），FEAT-042 膜浓度与 N-BG-002 背景自适应乘性系数同乘 ——
 * 滑杆语义原样。
 *
 * N-UI-014 起 public：设置页玻璃卡提示态与本效果链同口径计算 edgePeak
 *（F2 tintAlpha 固定口径）—— 乘积语义与 GlassOpticsTest 断言逐字不动，
 * 仅可见性放开。
 */
fun resolveEdgeMembraneAlpha(
    palette: AbyssGlassPalette,
    tintOpacity: Float,
    tintScale: Float,
): EdgeMembraneAlpha = EdgeMembraneAlpha(
    edgePeak = palette.barTintStart.alpha * tintOpacity * tintScale,
    centerFloor = palette.barTintEnd.alpha * tintOpacity * tintScale,
)

/**
 * 边缘聚集膜 shader（API 33+ 独占；`runCatching` OEM 防御 —— 单项失败
 * 返回 null 回落旧对角渐变，进程存活优先，与 lens / AGSL 单项守卫纪律
 * 同源）。组合期单次编译，绘制期仅设 uniform。
 */
@Composable
private fun rememberEdgeMembraneShader(): RuntimeShader? =
    remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(EdgeMembraneShaderString) }.getOrNull()
        } else {
            null
        }
    }

/**
 * 膜 shader 的四角半径换算（与 vendor HighlightStyle / Lens 的
 * getCornerRadii 同一公式；非 [CornerBasedShape] 返回 null 走降级路径）。
 */
private fun DrawScope.resolveMembraneCornerRadii(shape: Shape): FloatArray? {
    val cornerShape = shape as? CornerBasedShape ?: return null
    val maxRadius = size.minDimension / 2f
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val topStart = cornerShape.topStart.toPx(size, this)
    val topEnd = cornerShape.topEnd.toPx(size, this)
    val bottomEnd = cornerShape.bottomEnd.toPx(size, this)
    val bottomStart = cornerShape.bottomStart.toPx(size, this)
    val topLeft = (if (isLtr) topStart else topEnd).coerceAtMost(maxRadius)
    val topRight = (if (isLtr) topEnd else topStart).coerceAtMost(maxRadius)
    val bottomRight = (if (isLtr) bottomEnd else bottomStart).coerceAtMost(maxRadius)
    val bottomLeft = (if (isLtr) bottomStart else bottomEnd).coerceAtMost(maxRadius)
    return floatArrayOf(topLeft, topRight, bottomRight, bottomLeft)
}

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-014 · 液态玻璃观感修复：共享 chrome / 双层投影 / M3 卡面受光
// ═══════════════════════════════════════════════════════════════════════
//
// F4（降级档玻璃感补齐）+ F5（分离度增强）的 glass 包内联实现位。
// 纯函数与注入通道见 GlassReadability.kt（F1）/ GlassTuningGuard.kt（F2）。

/** M3 卡面档 chrome 受光强度（F4 工程起始值：6% —— 恒定，不读 FEAT-042 三参）。 */
internal const val M3_CARD_CHROME_GLOW = 0.06f

/**
 * 玻璃件投影分层（F5）：SINGLE = 存量单层 12dp（默认，零回归）；
 * DUAL = 近层 6dp·y+2dp + 远层 16dp·y+6dp·alpha×0.6 —— 仅整栏 ① 调用点
 * 显式启用（液滴 4a / M3 卡面档 / 结构性主题档恒默认，FEAT-033 冻结面
 * 零触碰，裁决 D）。public：进 [AbyssGlassSurface] 公开签名。
 */
enum class GlassShadowLayers { SINGLE, DUAL }

/** 双层投影几何（F5 工程起始值，QA-003 真机回归可调）。 */
internal val GLASS_SHADOW_NEAR_ELEVATION = 6.dp
internal val GLASS_SHADOW_NEAR_OFFSET_Y = 2.dp
internal val GLASS_SHADOW_FAR_ELEVATION = 16.dp
internal val GLASS_SHADOW_FAR_OFFSET_Y = 6.dp
internal const val GLASS_SHADOW_FAR_ALPHA_SCALE = 0.6f

/** F4 透镜边几何（工程起始值：外亮 2dp / 内暗 1dp / 内缩 1dp，QA-003 可调）。 */
internal val LENS_EDGE_OUTER_WIDTH = 2.dp
internal val LENS_EDGE_INNER_WIDTH = 1.dp
internal val LENS_EDGE_INNER_INSET = 1.dp

/**
 * 共享玻璃 chrome（N-UI-014 F4）：顶 rim + 轮廓 sweep 光带 —— 真实采样档
 * 与 M3 卡面档共用同一 Canvas 受光层，兑现 ARC-005 §4 Frosted 档「边缘光
 *（零 GPU 管线）」契约（文档-代码漂移收口，仍零 RenderEffect / 零 shader）。
 *
 * 参数化、不读任何 LocalGlass* 三参（FEAT-042 FR-005）：真实采样档传
 * edgeGlow（总闸语义原样，0 时整条不绘制），M3 卡面档传常量
 * [M3_CARD_CHROME_GLOW]（结构层，与用户精调正交）。
 *
 * [lensEdge] = true（API 31/32 有 blur 无 AGSL 档）时，旧 1.4dp 单描边
 * 扩为「外亮 / 内暗」双段透镜边：外层 [LENS_EDGE_OUTER_WIDTH] 受光描边 +
 * 内缩 [LENS_EDGE_INNER_INSET] 后的 [LENS_EDGE_INNER_WIDTH] 厚度描边 ——
 * 内暗色取 palette.innerShadowColor（厚度单色单一事实源），角向权重仍走
 * [resolveRimSweepBrush]（225° 单一事实源）：合并层序替代旧描边、无双
 * 描边、不新增第二套光源（AC-06③）。
 */
internal fun DrawScope.drawGlassChrome(
    shape: Shape,
    edgeColor: Color,
    glow: Float,
    lensEdge: Boolean = false,
    lensEdgeInnerColor: Color = Color.Black,
) {
    // 顶部 1px 三段式 rim：左暗-峰亮-右暗（N-UI-007 峰位 0.30 —— 顶边受光
    // 最强处在左上主光（225°）的投影侧，与 AGSL DefaultHighlight 同一光源）。
    val rimHeightPx = 1.dp.toPx()
    val rimWidth = size.width
    if (rimWidth > 0f && glow > 0f) {
        drawRect(
            brush = Brush.horizontalGradient(
                *arrayOf(
                    0f to edgeColor.copy(alpha = 0f),
                    TOP_RIM_PEAK_T to edgeColor.copy(
                        alpha = edgeColor.alpha * glow,
                    ),
                    1f to edgeColor.copy(alpha = 0f),
                ),
                startX = rimWidth * TOP_RIM_SPAN_START_T,
                endX = rimWidth * TOP_RIM_SPAN_END_T,
            ),
            size = Size(rimWidth, rimHeightPx),
        )
        // 轮廓光带（v0.11.22 起与 1px 顶 rim 同一总闸；N-UI-007 起停靠位置与
        // 权重由 225° 受光角推导）。API 33+ 逐字保留 1.4dp 观感零回归。
        val outline = shape.createOutline(size, layoutDirection, this)
        if (lensEdge) {
            // N-UI-014 F4 · Canvas 透镜边：外亮（受光）→ 内暗（厚度），
            // 一起模拟边缘折射厚度感 —— 内圈经 translate 内缩一次再描边。
            drawOutline(
                outline = outline,
                brush = resolveRimSweepBrush(edgeColor),
                style = Stroke(width = LENS_EDGE_OUTER_WIDTH.toPx()),
                alpha = glow,
            )
            val insetPx = LENS_EDGE_INNER_INSET.toPx()
            val innerSize = Size(size.width - insetPx * 2f, size.height - insetPx * 2f)
            if (innerSize.width > 0f && innerSize.height > 0f) {
                translate(left = insetPx, top = insetPx) {
                    val innerOutline = shape.createOutline(innerSize, layoutDirection, this)
                    drawOutline(
                        outline = innerOutline,
                        brush = resolveRimSweepBrush(lensEdgeInnerColor),
                        style = Stroke(width = LENS_EDGE_INNER_WIDTH.toPx()),
                        alpha = glow,
                    )
                }
            }
        } else {
            drawOutline(
                outline = outline,
                brush = resolveRimSweepBrush(edgeColor),
                style = Stroke(width = 1.4.dp.toPx()),
                alpha = glow,
            )
        }
    }
}
