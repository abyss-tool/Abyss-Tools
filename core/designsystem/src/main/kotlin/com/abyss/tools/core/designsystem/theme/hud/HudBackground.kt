package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkAccent

/**
 * N-UI-008 §6 · HUD 背景层（页面根底色位）。
 *
 * 性能预算（§6）：
 *  - 单个 [Modifier.drawBehind] Canvas 承载全部背景层（栅格 + 扫描线），
 *    不 per-item 绘制；线条用 `drawLine` 直画（无 Path 重建）；
 *  - [HudMotion.STATIC] / [HudMotion.HIGH_CONTRAST] 档**零持续
 *    invalidation**（无 infiniteTransition 组合 —— AC-4）；
 *  - [HudMotion.FULL] 档仅一条 2000ms 线性扫掠带（≤1 invalidation/帧）。
 *
 * 装配点：AbyssRoot 根 Box 底色位（与原赛博档背景修饰符同位，§2.5
 * 「应用内页顶装饰条 + 全屏栅格」）—— 由 abyss 主题档之外的独立分支
 * 消费，既有 mono / 默认底色分支逐字不变。
 */
@Composable
fun Modifier.hudBackdrop(): Modifier {
    val hud = LocalHudTheme.current ?: return this
    val profile = hud.resolvedMotionProfile()
    val tokens = hud.tokens
    // 合并批次：结构线色 = 强调色线族（HUD 作用域内 colorScheme.primary，
    // 随义眼红 / 霓虹青 / 荧光黄整档换装 + 420ms 过渡）；骨架色
    //（近黑底 / 正文）继续消费冻结令牌。
    val line = MaterialTheme.colorScheme.primary
    val gridLine = line.copy(alpha = HudChrome.GridLineAlpha)
    val scanLine = line.copy(alpha = HudChrome.ScanLineAlpha)
    // FULL 扫掠带：2000ms 线性，单条 2dp 亮带（REDUCED/STATIC/HIGH_CONTRAST
    // 不组合 infiniteTransition —— 结构性零重绘，AC-4）。
    val sweep: Float = if (profile.scanline == HudScanline.SWEEP) {
        val transition = rememberInfiniteTransition(label = "hud-scan")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = HudBackdropChrome.SweepDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hud-scan-phase",
        )
        phase
    } else {
        HudBackdropChrome.SweepParked
    }
    return drawBehind {
        // 1. 全屏底色（hud.bg —— 近黑基底）
        drawRect(tokens.Bg)
        // 2. 结构线栅格（强调色线族 @20%（§27 方格回归可感）；
        //    HIGH_CONTRAST 档结构性不画）
        if (profile.grid) {
            val step = HudBackdropChrome.GridStep.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(gridLine, Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridLine, Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
        }
        // 3. 静态扫描线（强调色线族 @7%，每 3dp 一条 —— CRT 纹理；
        //    §30：4% 不可感 → 7% 可见档 + 步距 4dp → 3dp 加密；
        //    STATIC / HIGH_CONTRAST 档结构性不画）
        if (profile.scanline != HudScanline.OFF) {
            val step = HudBackdropChrome.ScanStep.toPx()
            var y = 0f
            while (y < size.height) {
                drawLine(scanLine, Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
        }
        // 4. FULL 扫掠亮带（2dp @ 线族色 30% —— 单条扫掠，非整屏呼吸；
        //    §30 实色批次 24% → 30%）
        if (profile.scanline == HudScanline.SWEEP) {
            val bandY = sweep * size.height
            drawLine(
                line.copy(alpha = HudBackdropChrome.SweepBandAlpha),
                Offset(0f, bandY),
                Offset(size.width, bandY),
                HudBackdropChrome.SweepBandWidth.toPx(),
            )
        }
        // 5. 全屏辉光（单笔 drawBehind 内完成 —— 每屏只画一次，§8）
        drawHudGlobalChrome(line)
    }
}

/**
 * 背景层 chrome 常量（单一事实源，避免散落字面量）。
 *
 * §30 高对比霓虹重构（2026-12-24）：扫描线步距 4dp → **3dp**（CRT 纹理
 * 加密）、扫掠亮带 24% → **30%**（实色批次同口径提浓）；栅格 32dp 维持
 * （基座压暗后同一 20% 栅格线读感自然变硬）。其余常量零改动。
 */
object HudBackdropChrome {
    val GridStep = 32.dp
    /** §30：4dp → 3dp —— 扫描线加密一档（7% alpha 同批，HudChrome.ScanLineAlpha）。 */
    val ScanStep = 3.dp
    val SweepBandWidth = 2.dp
    const val SweepDurationMs = 2000
    /** §30：0.24 → 0.30 —— 扫掠亮带随实色批次提浓。 */
    const val SweepBandAlpha = 0.30f
    const val SweepParked = 0f

    /** 警示三角闪烁：3 次 × 900ms 后停（§3.4 FULL 档；半程 450ms）。 */
    const val WarnFlashTimes = 3
    const val WarnFlashHalfMs = 450
    const val WarnFlashLow = 0.25f
    val WarnTriangle = 12.dp
    val WarnTriangleStroke = 1.dp
}

/**
 * §28 页顶装饰条布局常量（单一事实源）：[Height] 即 [HudChrome.ContentTopClearance]
 * 的来源 —— 内容舱顶部净空与装饰条实际占位恒等（源出同表，杜绝「装饰与
 * 页面标题互相遮挡」）。
 */
internal object HudOverlayChrome {
    /** 页顶装饰条水平内距。 */
    val HorizontalInset = 12.dp

    /** 页顶装饰条上下内距。 */
    val VerticalInset = 4.dp

    /** 读数条排高度（括号标签 + 分段数据条同排居中）。 */
    val StripHeight = 20.dp

    /** 读数条排与启动文本块的间距。 */
    val StripGap = 3.dp

    /** 启动文本块高度（两行微码 + 区域牌两行取高者）。 */
    val BootHeight = 26.dp

    /** 微码行高（9sp 字号取 11sp 行高 —— 等宽微码的紧凑排布）。 */
    val MicroLineHeight = 11.sp

    /** 区域牌行高（11sp 字号取 14sp 行高）。 */
    val TagLineHeight = 14.sp

    /** 雷达盘直径（跨读数条 + 启动文本块两排）。 */
    val RadarSize = 40.dp

    /** 雷达盘与左簇间距。 */
    val RadarGap = 8.dp

    /** 启动文本块与阶梯分隔线间距。 */
    val RuleGap = 3.dp

    /** 阶梯分隔线与点阵带间距。 */
    val DotGap = 2.dp

    /** 装饰读数满槽占比（装饰 —— 明示非真实遥测，§8；§29 起驱动 RAM
     *  插槽排满槽支数）。 */
    const val DecorativeLevel = 0.84f

    /** 页顶装饰条总高（= HudChrome.ContentTopClearance）。 */
    val Height: Dp = VerticalInset * 2 +
        (StripHeight + StripGap + BootHeight).coerceAtLeast(RadarSize) +
        RuleGap + HudChrome.RuleHeight + DotGap + HudChrome.DotSize
}

/**
 * N-UI-008 §2.5 · HUD 页顶装饰条覆盖层（应用内，纯装饰）→ §28 视频贴近重构。
 *
 * 结构（参考视频页顶 HUD 语汇，自上而下）：
 *  1. **读数条排**：括号标签「【LINK】」+ RAM 插槽排（§29 海报贴近：
 *     [HudRamSlotRow] 满槽青、空槽暗红，装饰读数 84% 满槽）+ 大号读数
 *     `84`（副色调）+ 微码 `40`；
 *  2. **启动文本块**：两行等宽微码（冻结串 MICROCODE / HANDSHAKE // LINK）
 *     + 右侧**区域牌**（`ZONE : DANGER` / `PUBLIC` / `RESTRICTED`，随强调色
 *     档换装；下方为其 ASCII 十六进制转储行 —— 参考视频 `64 61 6E 67 65 72`
 *     式微码）；
 *  3. **雷达盘**（右舷，跨前两排）；
 *  4. **阶梯分隔线**（[drawHudSteppedRule]）+ **点阵数据流带**。
 *
 * 工程红线（与既有 HUD 装饰层同源纪律，FEAT-046 §8 对齐）：
 *  - **纯装饰、禁承载信息**：微码 / 读数全部为固定文案，不冒充系统状态；
 *    装饰读数（84 40）明示非真实遥测（§8）；
 *  - **不进无障碍树**：整条 `clearAndSetSemantics { }`（T07 / AC-5）；
 *  - **穿透点击**：无 pointerInput，命中测试结构性不拦截触摸；
 *  - **零组合成本**：非 HUD 态整层 if 早退不组合 —— 关闭态与基线
 *    零差异（AC-1）；警示三角闪烁仅 FULL 档（3 次 × 900ms 后停，
 *    §3.4 —— 静置后 0 invalidation，AC-4）；
 *  - 装配点：AbyssRoot 内容之上、底栏之下（与既有 HUD 覆盖层同 z 序）。
 *
 * §18 去遮挡（用户指令「有些装饰互相遮挡，修复问题」）：
 *  - [contentInsetEnd] —— 右舷舰轨在位时传舰轨宽度（App 壳
 *    `hudRailWidth(...)`），页顶装饰簇收缩到内容舱内绘制，不再越过舰轨分界
 *    与舰轨顶部装饰互相遮挡；默认 0（详情页 / mpkg / 分页桥壳 / 紧凑舰坞态
 *    整宽原样）。
 */
@Composable
fun HudOverlay(modifier: Modifier = Modifier, contentInsetEnd: Dp = 0.dp) {
    val hud = LocalHudTheme.current ?: return
    val tokens = hud.tokens
    val profile = hud.resolvedMotionProfile()
    val density = hud.decoration.density
    // 结构线色组合期捕获（drawBehind 内不可调用组合性取色）。
    val line = MaterialTheme.colorScheme.primary
    val accent = LocalCyberpunkAccent.current
    Box(
        modifier = modifier
            .fillMaxSize()
            // 装饰层红线：整条清空语义 —— 不进无障碍树（T07 / AC-5）。
            .clearAndSetSemantics { },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                // 右舷舰轨在位时收缩到内容舱内绘制（§18）。
                .padding(end = contentInsetEnd)
                .padding(
                    horizontal = HudOverlayChrome.HorizontalInset,
                    vertical = HudOverlayChrome.VerticalInset,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    HudReadoutStrip(line, tokens)
                    Spacer(Modifier.height(HudOverlayChrome.StripGap))
                    if (density > 0f) {
                        HudBootBlock(tokens, line, accent, profile)
                    } else {
                        // density = 0：启动文本块不组合，以等高占位保持装饰条
                        // 总高恒定（内容舱净空不随装饰密度跳变）。
                        Spacer(Modifier.height(HudOverlayChrome.BootHeight))
                    }
                }
                Spacer(Modifier.width(HudOverlayChrome.RadarGap))
                HudHexRadar(Modifier.size(HudOverlayChrome.RadarSize))
            }
            Spacer(Modifier.height(HudOverlayChrome.RuleGap))
            // 阶梯分隔线（结构线色 @ BandAlpha，随强调色换装）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.RuleHeight)
                    .drawBehind {
                        drawHudSteppedRule(
                            line.copy(alpha = HudChrome.BandAlpha),
                            HudChrome.BandHeight,
                        )
                    },
            )
            // 点阵数据流带（页顶装饰条为唯一装配点，§18）
            Spacer(Modifier.height(HudOverlayChrome.DotGap))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.DotSize)
                    .hudDotStrip(line.copy(alpha = HudChrome.DotAlpha)),
            )
        }
    }
}

/**
 * §28 读数条排 → §29 海报贴近修订：括号标签 + RAM 插槽排 + 读数。
 *
 * 纯装饰（外层 [HudOverlay] 已整层 `clearAndSetSemantics`）：中段由
 * [HudSegmentBar] 分段条换装 [HudRamSlotRow] 内存条插槽排（海报顶区
 * 「CYBERDECK RAM」语汇 —— 满槽 = 数据线色实心 / 空槽 = 结构线族细描边；
 * 装饰读数 84% 满槽，明示非真实遥测）；读数 = 冻结串 `READOUT`
 * （"84 40"）拆为大号主读数 + 微码副读数。
 */
@Composable
private fun HudReadoutStrip(line: Color, tokens: HudTokens) {
    val (major, minor) = hudReadoutParts()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HudOverlayChrome.StripHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudDecorText(
            text = HudDecor.TAG_OPEN + HudDecor.LINK + HudDecor.TAG_CLOSE,
            color = line,
            style = hudMonoStyle(HudMono.Micro).copy(lineHeight = HudOverlayChrome.MicroLineHeight),
        )
        Spacer(Modifier.width(HudOverlayChrome.StripGap))
        // §29 海报贴近：中段装饰由「分段数据条」升级为「RAM 插槽排」
        //（海报顶区 CYBERDECK RAM 内存条行语汇；满槽读数仍为装饰档位，
        // 明示非真实遥测）。[HudSegmentBar] 保留给进度族消费面，此处不再占用。
        HudRamSlotRow(
            progress = { HudOverlayChrome.DecorativeLevel },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(HudOverlayChrome.RadarGap))
        Row(verticalAlignment = Alignment.Bottom) {
            HudDecorText(
                text = major,
                color = hudDataLine(),
                style = hudMonoStyle(HudMono.Readout).copy(lineHeight = HudOverlayChrome.StripHeight.value.sp),
            )
            if (minor.isNotEmpty()) {
                Spacer(Modifier.width(HudOverlayChrome.StripGap))
                HudDecorText(
                    text = minor,
                    color = tokens.TextDim,
                    style = hudMonoStyle(HudMono.Micro).copy(lineHeight = HudOverlayChrome.TagLineHeight),
                )
            }
        }
    }
}

/**
 * 读数拆分（纯函数，JVM 单测锚点）：`"84 40"` → `("84", "40")`。
 * fail-closed：无空白分隔 → 整串为主读数、副读数空（不猜、不吞字）。
 */
internal fun hudReadoutParts(readout: String = HudDecor.READOUT): Pair<String, String> {
    val idx = readout.lastIndexOf(' ')
    return if (idx <= 0) readout to "" else readout.substring(0, idx) to readout.substring(idx + 1)
}

/**
 * §28 启动文本块：左 = 两行等宽微码（冻结串）；右 = 区域牌 + 十六进制转储。
 */
@Composable
private fun HudBootBlock(
    tokens: HudTokens,
    line: Color,
    accent: CyberpunkAccent,
    profile: HudMotionProfile,
) {
    val micro = hudMonoStyle(HudMono.Micro).copy(lineHeight = HudOverlayChrome.MicroLineHeight)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HudOverlayChrome.BootHeight),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            HudDecorText(text = HudDecor.MICROCODE, color = tokens.TextDim, style = micro)
            HudDecorText(
                text = "${HudDecor.HANDSHAKE} ${HudDecor.BOOT_LINK} ${HudDecor.LINK}",
                color = tokens.TextDim,
                style = micro,
            )
        }
        Spacer(Modifier.width(HudOverlayChrome.StripGap))
        Column(horizontalAlignment = Alignment.End) {
            HudZoneTag(tokens, line, accent, profile)
            HudDecorText(
                text = hudHexDump(accent.zoneEn),
                color = tokens.TextDim,
                style = micro,
            )
        }
    }
}

/**
 * §17 ZONE 警示牌 → §28 区域牌：警示三角 + `"ZONE : <区域名>"`（随强调色
 * 档换装；警示三角恒琥珀语义色，区域名取结构线色）。
 *
 * 纯装饰（外层 [HudOverlay] 已整层 `clearAndSetSemantics`）；闪烁档位
 * 接既有 [HudWarnTriangle]。
 */
@Composable
private fun HudZoneTag(
    tokens: HudTokens,
    line: Color,
    accent: CyberpunkAccent,
    profile: HudMotionProfile,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudWarnTriangle(tokens.Amber, profile)
        Spacer(Modifier.width(HudOverlayChrome.StripGap))
        HudDecorText(
            text = hudZoneTag(accent),
            color = line,
            style = hudMonoStyle(HudMono.Label).copy(lineHeight = HudOverlayChrome.TagLineHeight),
        )
    }
}

/** 等宽装饰微码（不进 strings.xml、不参与朗读；单行不换行 —— 装饰条内
 *  宽度不足时截断而非把装饰条撑高）。 */
@Composable
private fun HudDecorText(text: String, color: Color, style: TextStyle) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        // 单行硬排：宽度不足时裁切而非折行（装饰条内折行会把装饰条撑高，
        // 且窄屏测量中间帧的折行会残留到最终帧）
        softWrap = false,
    )
}

/**
 * N-UI-008 §3.3 · HUD 等宽字阶组装器（公开单点，M3 `labelSmall` 基座）。
 *
 * - 基座取 `MaterialTheme.typography.labelSmall`（行高 / 字距跟 M3 基线走，
 *   只覆写字号与字族）；
 * - 字族为 [HudJetBrainsMono]（N-UI-009 §4.3 修订：HUD 等宽层专用字族，
 *   系统 [FontFamily.Monospace] 不再出现在 HUD 作用域）；
 * - 冻结档位见 [HudMono]（micro 9sp / label 11sp / readout 14sp）；
 * - 仅供 HUD 作用域内的装饰 / 读数消费面取用 —— 语义文案继续走
 *   `MaterialTheme.typography` 正常字阶（§2.3 文案治理红线不动）。
 */
@Composable
fun hudMonoStyle(size: TextUnit): TextStyle =
    MaterialTheme.typography.labelSmall.copy(
        fontSize = size,
        fontFamily = HudJetBrainsMono,
    )

/** 警示三角（HUD 战术语汇；FULL 档 3 次 × 900ms 闪烁后常亮）。 */
@Composable
private fun HudWarnTriangle(color: Color, profile: HudMotionProfile) {
    if (!profile.warnFlash) {
        HudTriangleShape(color)
        return
    }
    // 一次性 3 闪（LaunchedEffect 一次性动画，停驻后 0 invalidation）
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        repeat(HudBackdropChrome.WarnFlashTimes) {
            alpha.snapTo(HudBackdropChrome.WarnFlashLow)
            alpha.animateTo(1f, tween(HudBackdropChrome.WarnFlashHalfMs))
            alpha.animateTo(HudBackdropChrome.WarnFlashLow, tween(HudBackdropChrome.WarnFlashHalfMs))
        }
        alpha.snapTo(1f)
    }
    Box(
        modifier = Modifier
            .size(HudBackdropChrome.WarnTriangle)
            .drawBehind {
                // 等边三角（确定性顶点，无运行期随机）
                val stroke = HudBackdropChrome.WarnTriangleStroke.toPx()
                val c = color.copy(alpha = alpha.value)
                drawLine(c, Offset(size.width / 2f, 0f), Offset(size.width, size.height), stroke)
                drawLine(c, Offset(size.width, size.height), Offset(0f, size.height), stroke)
                drawLine(c, Offset(0f, size.height), Offset(size.width / 2f, 0f), stroke)
            },
    )
}

@Composable
private fun HudTriangleShape(color: Color) {
    Box(
        modifier = Modifier
            .size(HudBackdropChrome.WarnTriangle)
            .drawBehind {
                val stroke = HudBackdropChrome.WarnTriangleStroke.toPx()
                drawLine(color, Offset(size.width / 2f, 0f), Offset(size.width, size.height), stroke)
                drawLine(color, Offset(size.width, size.height), Offset(0f, size.height), stroke)
                drawLine(color, Offset(0f, size.height), Offset(size.width / 2f, 0f), stroke)
            },
    )
}
