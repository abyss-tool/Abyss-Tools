package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * N-UI-008 §3.2 · 深渊 HUD 形状令牌（独立令牌表，**不注册进** M3
 * `MaterialTheme.shapes` —— 既有 M3 圆角阶梯一个值都不改）。
 *
 * 分工规则（§3.2 裁决 → §15 修订）：
 *  - **切角**（本表）：仪表 / 控制 / 卡片 / 底栏 —— HUD 结构语汇；
 *  - **M3 阶梯**：HUD 关闭态保持既有圆角阶梯不变；**开启态由
 *    [HudNoRoundShapes] 在 HudTheme wrapper 内整档替换为全零阶梯**
 *    （§15 用户裁决「赛博朋克2077开启时不允许有圆角」—— 输入 / 表单 /
 *    弹窗 / 卡面 / 菜单 / FAB 等全部 M3 组件随阶梯直角化；仅
 *    CornerFull 硬编码家族【Button / IconButton / Badge / Switch /
 *    Slider / SegmentedButton 端帽】在 material3 1.5.0 旁路主题阶梯
 *    【fromToken(CornerFull) → CircleShape】，无法经 Shapes 构造器
 *    直角化 —— 详见规格 §15.2 平台约束台账；升级 material3 ≥ 1.6
 *    （full/none 可主题化）后收口）；
 *  - 六边形仅用于少量高频控件，不铺满全屏（M2 组件批次消费）。
 */
object HudShapes {
    /** `cutSmall` 6dp —— 小控件 / 芯片级切角。 */
    val CutSmall: Dp = 6.dp

    /** `cutMedium` 12dp —— 卡面 / 底栏切角。 */
    val CutMedium: Dp = 12.dp

    /** `cutLarge` 20dp —— hero 面板切角。 */
    val CutLarge: Dp = 20.dp

    /** 小控件切角形状工厂（flat-top 45° 切角族）。 */
    fun cutSmallShape(): CutCornerShape = CutCornerShape(CutSmall)

    /** 卡面 / 底栏切角形状工厂。 */
    fun cutMediumShape(): CutCornerShape = CutCornerShape(CutMedium)

    /** hero 面板切角形状工厂。 */
    fun cutLargeShape(): CutCornerShape = CutCornerShape(CutLarge)

    /**
     * 六边形顶点（纯函数，JVM 单测锚点；`HudGlassBottomBar` 等绘制层
     * 自行把顶点喂给 `Path`，本层不持有 android.graphics 依赖）。
     *
     * @param center 六边形外接圆心
     * @param radius 外接圆半径（顶点距圆心距离）
     * @param startAngleDeg 首顶点角度（0° = 正右，逆时针）
     */
    fun hexagonVertices(
        center: Offset,
        radius: Float,
        startAngleDeg: Float = 0f,
    ): List<Offset> = (0 until 6).map { i ->
        val angle = Math.toRadians((startAngleDeg + i * 60f).toDouble())
        Offset(
            x = center.x + radius * cos(angle).toFloat(),
            y = center.y + radius * sin(angle).toFloat(),
        )
    }
}

/**
 * §15 赛博直角批次 · HUD 作用域 M3 形状阶梯（全零）。
 *
 * 用户裁决（2026-12-13）：「赛博朋克2077主题开启时不允许有圆角」——
 * [com.abyss.tools.core.designsystem.theme.hud.HudTheme] wrapper 在 HUD
 * 作用域内以本阶梯整档替换 `MaterialTheme.shapes`（八档全部 0dp）：
 *  - **覆盖面**（阶梯驱动件）：卡面 / 对话框 / 菜单 / 文本框 / Snackbar /
 *    M3 chip / FAB / 底部弹层 / ListItem 容器 / 按压态按钮等全部随阶梯
 *    直角化（material3 1.5.0 `Shapes.fromToken` 阶梯档位 →
 *    `MaterialTheme.shapes.*`）；
 *  - **平台约束**（CornerFull 硬编码家族）：Button / IconButton / Badge /
 *    Switch / Slider / SegmentedButton 端帽在 1.5.0 经
 *    `fromToken(CornerFull) -> CircleShape` 旁路主题阶梯，无法经
 *    Shapes 构造器直角化（1.6 起 full/none 可主题化）—— 归口件
 *    （SegmentedButton / SearchBar）已在 HudM3 显式传直角 shape 收口，
 *    其余登记为后续批次（规格 §15.2 台账）；
 *  - **控件本体几何**（开关胶囊 / 单选圆 / 时钟表盘 / 进度圆环 / 状态
 *    圆点）为几何原语而非「圆角」，不在本裁决射程内；
 *  - 关闭态零漂移：本阶梯只在 HUD 作用域内下发，AbyssShapes 基线
 *    逐字不变（AC-1）。
 */
val HudNoRoundShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    largeIncreased = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
    extraLargeIncreased = RoundedCornerShape(0.dp),
    extraExtraLarge = RoundedCornerShape(0.dp),
)
