package com.abyss.tools.core.designsystem.component.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 深渊图标集 —— 全 App 单一图标画稿源（`AbyssIcons.icon(key)` 的底层）。
 *
 * 几何：24 网格 · 1.75 圆头描边 · 圆角半径 1~2.5 · 双色点缀只用 18% 的 alpha，
 * 所以同一枚画稿经 `Icon(tint = …)` 染色后在任一主题档都成立（强调色 / 单色 / HUD
 * 语义色 / 反向浅底）。路径在生成期已把圆弧展平为三次贝塞尔，只剩 M / L / C / Z，
 * 不依赖解析器对 A 命令的实现；每枚向量首次取用时才解析（lazy）。
 *
 * 本目录由 scripts/icon_tool.py 从同一份路径数据生成：改画稿请改数据源再重生成，
 * 不要手改（与 SVG 预览、休眠分页壳的 vector drawable 同源）。
 */
internal object AbyssIconArt {
    /** key → lazy 向量；由各族画稿文件登记，`AbyssIcons.icon(key)` 读取。 */
    val icons: Map<String, Lazy<ImageVector>> =
        (AbyssNavIconArt.icons + AbyssSystemIconArt.icons + AbyssToolIconArt.icons +
            AbyssDesktopIconArt.icons + AbyssGenericIconArt.icons).toMap()
}

// 画稿三种笔法：线稿描边 / 双色点缀（只带 alpha，随 tint 继承主题色）/ 实心。
internal const val LINE = 'S'
internal const val ACCENT = 'A'
internal const val FILL = 'F'

private val Ink = SolidColor(Color.Black)
private val AccentInk = SolidColor(Color.Black.copy(alpha = AccentAlpha))
private const val AccentAlpha = 0.18f
private const val StrokeWidth = 1.75f
private const val Viewport = 24f

private fun buildIcon(name: String, autoMirror: Boolean, parts: Array<out Pair<Char, String>>): ImageVector =
    ImageVector.Builder(
        name = name,
        // 方向性画稿（返回 / 前进箭头）在 RTL 布局下整枚水平镜像。
        autoMirror = autoMirror,
        defaultWidth = Viewport.dp,
        defaultHeight = Viewport.dp,
        viewportWidth = Viewport,
        viewportHeight = Viewport,
    ).apply {
        parts.forEach { (mode, data) ->
            addPath(
                fill = when (mode) {
                    ACCENT -> AccentInk
                    FILL -> Ink
                    else -> null
                },
                stroke = if (mode == LINE) Ink else null,
                strokeLineWidth = if (mode == LINE) StrokeWidth else 0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathData = addPathNodes(data),
            )
        }
    }.build()

/** 登记一枚画稿：返回 key → lazy(ImageVector)，路径解析推迟到首次取用。 */
internal fun icon(name: String, vararg parts: Pair<Char, String>): Pair<String, Lazy<ImageVector>> =
    name to lazy { buildIcon(name, autoMirror = false, parts) }

/** 登记方向性画稿（autoMirror）：语义与 [icon] 相同，仅 RTL 下自动镜像。 */
internal fun directionalIcon(name: String, vararg parts: Pair<Char, String>): Pair<String, Lazy<ImageVector>> =
    name to lazy { buildIcon(name, autoMirror = true, parts) }
