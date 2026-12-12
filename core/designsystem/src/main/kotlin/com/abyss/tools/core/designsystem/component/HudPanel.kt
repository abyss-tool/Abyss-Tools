package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme
import com.abyss.tools.core.designsystem.theme.NightCityDecor
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * FEAT-046 §8 · 夜之城 HUD 词汇组件（v0.12.29 M1；v0.12.33 合并批次
 * 整档生效 + 四角 L 角标 chrome → v0.12.37 M4 无框色块批次）。
 *
 * 「档内分支 + 内容恒组合」裁决：HUD 铬框（切角 / 实色块底座 / 编号徽标 /
 * DANGER 标签）仅在赛博档渲染；其余两态（默认 / Mono）回落为与既有卡片
 * 一致的普通面板 —— 内容 lambda 恒组合，档外零内容丢失、零状态丢失
 *（关闭态零差异 T01 / T03 的结构性保证）。业务页把 HudPanel 作为
 * GlassSurface 的档内替身消费。
 *
 * FEAT-046 M4（v0.12.37 · 无框色块批次）：用户指令「取消所有边框，原边
 * 框内用符合整体风格的色块填充」—— 面板族描边（1dp / 2dp）与四角 L 角
 * 标整体退役，HudPanel 改 surfaceContainerHighest 实色块底座、HudButton /
 * HudHexButton 改 primaryContainer 强调色块（色块随强调色族整档换装）；
 * 切角形状保留，其余两态零改动。
 *
 * 工程红线：
 *  - 色彩一律消费 `colorScheme` 语义 role（赛博档下由
 *    nightCityColorScheme(accent) 供给三强调色族），本层零 hex（ARC-006
 *    FR-002 纪律）；
 *  - 编号徽标 / DANGER 标签为**纯装饰**（无语义、无点击），
 *    文案恒短于 UI 文案预算红线（UI-001）；
 *  - 形状消费 [NightCityDecor.panelShape]（左上 + 右下斜切）；大字号
 *    退化白名单（fontScale ≥1.3 退化为 2dp 圆角）由 M2 批次的 SkinScope
 *    提供，本层不自行读 fontScale。
 */
@Composable
fun HudPanel(
    modifier: Modifier = Modifier,
    index: String? = null,
    danger: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hud = LocalCyberpunkTheme.current
    val shape = if (hud) nightCityPanelShape() else MaterialTheme.shapes.large
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (hud) {
                    // M4 无框色块：实色块底座取代描边 + 角标（关闭态分支零差异不变）。
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    // 非 HUD 态与既有卡片（MonoThemeCard / CyberpunkThemeCard）同款底
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .padding(16.dp),
    ) {
        if (hud && index != null) {
            Text(
                text = index,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
        }
        if (hud && danger) {
            Text(
                text = "ZONE : DANGER",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.height(6.dp))
        }
        content()
    }
}

/**
 * HUD 斜切按钮：HUD 态 = **primaryContainer 强调色块** + onPrimaryContainer
 * 亮色文案（FEAT-046 M4 无框色块批次：1dp 描边退役，按钮改实色块 —— 参
 * 考图「红块按钮」语汇，色块随强调色族整档换装，对比度 ≥5.42:1 AA）；
 * 非 HUD 态 = 既有 M3 Button 原样（零差异）。触控目标与布局尺寸不变
 * （形状只裁几何，AGENTS.md「勿单独升降」同源纪律）。
 */
@Composable
fun HudButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val hud = LocalCyberpunkTheme.current
    if (!hud) {
        Button(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
        return
    }
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        content = content,
    )
}

/**
 * HUD 六边形按钮（参考图 1 媒体控制簇语汇）：HUD 态 = **primaryContainer
 * 强调色块**的正六边形 [IconButton]（FEAT-046 M4 无框色块批次：1dp 描边
 * 退役改实色块，色块随强调色族整档换装）；非 HUD 态 = 既有圆形 IconButton
 * 原样。图标仍由调用方注入（单一职责，不做图标库绑定）。
 */
@Composable
fun HudHexButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val hud = LocalCyberpunkTheme.current
    if (!hud) {
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled, content = icon)
        return
    }
    val hex = HudHexagonShape
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size((NightCityDecor.HexRadius.value * 2).dp)
            .clip(hex)
            .background(MaterialTheme.colorScheme.primaryContainer),
        enabled = enabled,
    ) {
        icon()
    }
}

/** HudPanel 切角形状：共享工厂（v0.12.32 起 Glass.kt HUD 卡面分支同源消费）。 */
private fun nightCityPanelShape() = NightCityDecor.panelShape()

/**
 * 正六边形（尖顶朝上，外接圆 = 控件内切圆）：确定性几何 —— 无运行期
 * 随机，真机逐帧与截图测试可复现（与 CyberpunkBarcodeSegments 同款纪律）。
 */
private object HudHexagonShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radius = min(size.width, size.height) / 2f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val path = Path()
        for (i in 0..5) {
            val angle = Math.PI / 6.0 + i * Math.PI / 3.0
            val x = (cx + radius * cos(angle)).toFloat()
            val y = (cy + radius * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}
