package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * N-UI-008 §3.2 · 深渊 HUD 形状令牌（独立令牌表 —— 切角令牌值本身
 * **不注册进** M3 `MaterialTheme.shapes`；关闭态既有 M3 圆角阶梯一个值
 * 都不改）。
 *
 * 分工规则（§3.2 裁决 → §15 修订 → §28 视频贴近重构）：
 *  - **切角**（本表）：仪表 / 控制 / 卡片 / 舰坞 —— HUD 结构语汇；
 *  - **M3 阶梯**：HUD 关闭态保持既有圆角阶梯不变；**开启态由
 *    [HudNoRoundShapes] 在 HudTheme wrapper 内整档替换为切角阶梯**
 *    （§15 用户裁决「赛博朋克2077开启时不允许有圆角」延续 —— 阶梯内
 *    任何一个值都不是 RoundedCornerShape；§28 起阶梯由全零直角升级为
 *    切角：小件四角切角 / 大容器右上 + 左下双角切角，与视频面板轮廓
 *    同构）。仅 CornerFull 硬编码家族【Button / IconButton / Badge /
 *    Switch / Slider / SegmentedButton 端帽】在 material3 1.5.0 旁路
 *    主题阶梯【fromToken(CornerFull) → CircleShape】，无法经 Shapes
 *    构造器直角化 —— 详见规格 §15.2 平台约束台账；升级 material3 ≥ 1.6
 *    （full/none 可主题化）后收口）；
 *  - 六边形仅用于少量高频控件（图标井 / 雷达 / 舰坞装饰），不铺满全屏。
 *
 * §28 面板轮廓语汇（参考视频）：面板 = 右上 / 左下两角 45° 切角的矩形
 * （[panelShape]），页签 / 舰坞槽 = 同构小切角括号框（[bracketShape]），
 * 标题签 = 两端斜切的平行四边形（[tabShape]），图标井 = 左右尖、上下平
 * 的宽六边形（[hexagonShape]）。
 */
object HudShapes {
    /** `cutSmall` 6dp —— 小控件 / 芯片级切角。 */
    val CutSmall: Dp = 6.dp

    /** `cutMedium` 12dp —— 卡面 / 底栏切角。 */
    val CutMedium: Dp = 12.dp

    /** `cutLarge` 20dp —— hero 面板切角。 */
    val CutLarge: Dp = 20.dp

    /** §28 `cutMini` 3dp —— M3 阶梯最小档（extraSmall）四角微切角。 */
    val CutMini: Dp = 3.dp

    /** §28 `cutPanel` 10dp —— HUD 面板右上 / 左下双角切角。 */
    val CutPanel: Dp = 10.dp

    /** §28 `cutTab` 8dp —— 标题签两端斜切（平行四边形）。 */
    val CutTab: Dp = 8.dp

    /** 小控件切角形状工厂（flat-top 45° 切角族）。 */
    fun cutSmallShape(): CutCornerShape = CutCornerShape(CutSmall)

    /** 卡面 / 底栏切角形状工厂。 */
    fun cutMediumShape(): CutCornerShape = CutCornerShape(CutMedium)

    /** hero 面板切角形状工厂。 */
    fun cutLargeShape(): CutCornerShape = CutCornerShape(CutLarge)

    /**
     * §28 面板轮廓：仅右上（topEnd）+ 左下（bottomStart）两角 45° 切角
     *（参考视频面板 / 括号框的标志性轮廓）；左上 / 右下保持直角 ——
     * 顶缘色签（[hudPanelChrome]）落在不切的左上角内缘。
     *
     * @param cut 切角边长，缺省 [CutPanel]。
     */
    fun panelShape(cut: Dp = CutPanel): CutCornerShape =
        CutCornerShape(topEnd = cut, bottomStart = cut)

    /** §28 括号框：舰坞页签 / 舰轨槽 / 小框的窄切角轮廓（[CutSmall]）。 */
    fun bracketShape(): CutCornerShape = panelShape(CutSmall)

    /** §28 标题签：两端同向斜切的平行四边形（[CutTab]）。 */
    fun tabShape(): CutCornerShape = CutCornerShape(topEnd = CutTab, bottomStart = CutTab)

    /**
     * §28 六边形形状（左右尖、上下平 —— 视频图标井语汇；顶点角度
     * 0° / 60° / …，复用 [hexagonVertices] 纯函数）。
     *
     * [GenericShape] 的布局方向参数对正多边形无意义，忽略。
     */
    fun hexagonShape(): Shape = GenericShape { size, _ ->
        val vertices = hexagonVertices(
            center = Offset(size.width / 2f, size.height / 2f),
            radius = size.minDimension / 2f,
            startAngleDeg = 0f,
        )
        moveTo(vertices[0].x, vertices[0].y)
        for (i in 1 until vertices.size) {
            lineTo(vertices[i].x, vertices[i].y)
        }
        close()
    }

    /**
     * 六边形顶点（纯函数，JVM 单测锚点；雷达 / 六边形图标井等绘制层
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
 * §15 赛博直角批次 · HUD 作用域 M3 形状阶梯 → §28 切角阶梯。
 *
 * 用户裁决（2026-12-13）：「赛博朋克2077主题开启时不允许有圆角」——
 * [com.abyss.tools.core.designsystem.theme.hud.HudTheme] wrapper 在 HUD
 * 作用域内以本阶梯整档替换 `MaterialTheme.shapes`。§28（2026-12-21
 * 用户指令「让其更加贴近这段视频，允许完全重构结构，UI，风格」）：阶梯
 * 由「全零直角」升级为**切角**（直角禁圆角裁决原样延续 —— 阶梯八档全部
 * 是 [CutCornerShape]，零 RoundedCornerShape）：
 *  - **extraSmall**（芯片 / 小控件）= [HudShapes.CutMini] 四角微切角；
 *  - **small** = [HudShapes.CutSmall] 四角切角（八边形，视频六边形按钮
 *    的宽高比语汇）；
 *  - **medium 及以上**（卡面 / 菜单 / 文本框 / 对话框 / 弹层）= 右上 +
 *    左下双角切角（[HudShapes.panelShape]，12 / 20dp）—— 与 HUD 自有
 *    面板（[HudShapes.CutPanel]）同一轮廓语汇；
 *  - **覆盖面**（阶梯驱动件）：卡面 / 对话框 / 菜单 / 文本框 / Snackbar /
 *    M3 chip / FAB / 底部弹层 / ListItem 容器 / 按压态按钮等全部随阶梯
 *    切角化；
 *  - **平台约束**（CornerFull 硬编码家族）：Button / IconButton / Badge /
 *    Switch / Slider / SegmentedButton 端帽在 1.5.0 经
 *    `fromToken(CornerFull) -> CircleShape` 旁路主题阶梯，无法经 Shapes
 *    构造器直角化（1.6 起 full/none 可主题化）—— 归口件
 *    （SegmentedButton / SearchBar）已在 HudM3 显式传直角 shape 收口，
 *    其余登记为后续批次（规格 §15.2 台账）；
 *  - **控件本体几何**（开关胶囊 / 单选圆 / 时钟表盘 / 进度圆环 / 状态
 *    圆点）为几何原语而非「圆角」，不在本裁决射程内；
 *  - 关闭态零漂移：本阶梯只在 HUD 作用域内下发，AbyssShapes 基线
 *    逐字不变（AC-1）。
 */
val HudNoRoundShapes: Shapes = Shapes(
    extraSmall = CutCornerShape(HudShapes.CutMini),
    small = HudShapes.cutSmallShape(),
    medium = HudShapes.panelShape(HudShapes.CutSmall),
    large = HudShapes.panelShape(HudShapes.CutMedium),
    largeIncreased = HudShapes.panelShape(HudShapes.CutMedium),
    extraLarge = HudShapes.panelShape(HudShapes.CutLarge),
    extraLargeIncreased = HudShapes.panelShape(HudShapes.CutLarge),
    extraExtraLarge = HudShapes.panelShape(HudShapes.CutLarge),
)
