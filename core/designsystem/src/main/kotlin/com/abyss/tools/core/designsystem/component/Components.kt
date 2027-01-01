package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.AbyssDimens
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.hud.HudChrome
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.HudEmptyState
import com.abyss.tools.core.designsystem.theme.hud.HudErrorState
import com.abyss.tools.core.designsystem.theme.hud.HudLoadingState
import com.abyss.tools.core.designsystem.theme.hud.HudThemeResolver
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudPanelChrome
import com.abyss.tools.core.designsystem.theme.hud.hudPanelTint
import com.abyss.tools.core.designsystem.theme.hud.hudMonoStyle
import com.abyss.tools.core.designsystem.theme.hud.HudDecor
import com.abyss.tools.core.designsystem.theme.hud.HudMono
import com.abyss.tools.core.designsystem.theme.hud.drawHudSteppedRule
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import com.abyss.tools.core.designsystem.theme.hud.resolvedMotionProfile
import com.abyss.tools.core.designsystem.theme.hud.sectionEn
import com.abyss.tools.core.designsystem.theme.posylaurel.LocalPosyLaurelTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelNightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.posyCardShadow
import com.abyss.tools.core.designsystem.theme.posylaurel.posyPressIntoShadow
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDayColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDimens
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonStrand
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideNightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryPressDim
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDimens
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampNightColors
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampPressScale
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelDimens
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelPressScale
import com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDimens
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxHardShadow
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxPressIntoShadow
import com.abyss.tools.core.designsystem.theme.tufttally.LocalTuftTallyTheme
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDimens
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.tuftDropEdge
import com.abyss.tools.core.designsystem.theme.tufttally.tuftPressIntoEdge

/**
 * 通用组件库：章节头 / 状态圆点 / 三态占位（Loading/Error/Empty）/
 * 信息行。全部从 AbyssTheme 派生颜色，业务页不手写色彩。
 *
 * UI-001（功能文案精简）：章节头副标题、行卡摘要、状态徽章文字
 * 全部退位 —— 功能卡 = 图标 + 单行标题 + 状态圆点；被删文字语义
 * 经 contentDescription 保留给无障碍朗读。
 */

/**
 * N-UI-008 M5 → 合并批次：HUD 旁路分支是否接管本组件。mono 档为整档
 * 替换，早退优先；合并批次后「赛博朋克2077」即本主题（HUD 主线），
 * 原 cyber 早退分支随夜之城整档替换路线退役删除（§3.1 渲染共存裁决
 * 延续：mono 优先，HUD 接管其余档位）。
 */
private val hudBranchActive: Boolean
    @Composable get() = LocalHudTheme.current != null &&
        !LocalMonoTheme.current

/** ARC-015 §4.3：海报档分支是否接管（与 [hudBranchActive] 同构 —— mono / hud / stompbox 三档互斥，早退分支各自独立判定）。 */
private val stompboxBranchActive: Boolean
    @Composable get() = LocalStompboxTheme.current

/** ARC-016 §4.3：毛线计数档分支是否接管（四档互斥，早退分支各自独立判定）。 */
private val tuftBranchActive: Boolean
    @Composable get() = LocalTuftTallyTheme.current

/** ARC-017 §4.3：花环月桂档分支是否接管（五档互斥，早退分支各自独立判定）。 */
private val posyBranchActive: Boolean
    @Composable get() = LocalPosyLaurelTheme.current

/** ARC-018 §4.3：余烬缎带档分支是否接管（六档互斥，早退分支各自独立判定）。 */
private val emberBranchActive: Boolean
    @Composable get() = LocalEmberRibbonTheme.current

/** ARC-019 §4.3：象牙潮汐档分支是否接管（七档互斥，早退分支各自独立判定）。 */
private val ivoryBranchActive: Boolean
    @Composable get() = LocalIvoryTideTheme.current

/** ARC-020 §4.3：潮灯档分支是否接管（八档互斥，早退分支各自独立判定）。 */
private val tideLampBranchActive: Boolean
    @Composable get() = LocalTideLampTheme.current

/** ARC-021 §4.3：糖果转盘档分支是否接管（九档互斥，早退分支各自独立判定）。 */
private val candyWheelBranchActive: Boolean
    @Composable get() = LocalCandyWheelTheme.current

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    // ARC-015 §4.3：海报档章节头 —— 墨色 9dp 方点 + 黑重宽字距标签
    //（labelLarge 在海报档字阶下已为 Black + 1.5sp 字距 —— 风格卡 §3
    //「section labels are Expanded Black」的字重/字距表达）；三档互斥，
    // hud 分支不接管。
    if (stompboxBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(StompboxDimens.LedSize).background(StompboxColors.Ink))
            Spacer(Modifier.size(AbyssSpacing.S))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    // ARC-016 §4.3：毛线计数档章节头 —— 火焰橙 8dp 圆点（风格卡 §2「the
    // in-progress section marker = Flame」）+ Rounded 粗字标签（titleMedium
    // 在本档字阶下已为 ExtraBold 17sp —— 风格卡 §3「section heads」的
    // row-title 位）；四档互斥，hud 分支不接管。
    if (tuftBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(TuftTallyDimens.SectionDot)
                    .clip(CircleShape)
                    .background(TuftTallyColors.Flame),
            )
            Spacer(Modifier.size(AbyssSpacing.S))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    // ARC-017 §4.3：花环月桂档章节头 —— 珊瑚 6dp 圆点（coral = 动作与
    // 成就色，§2 role 化）+ 圆重字标签（titleMedium 在本档字阶下已为
    // 16/600 —— 风格卡 §3 row-title 位；「Everything else is calm」
    // 章节头不加额外装饰）；五档互斥，hud 分支不接管。
    if (posyBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(PosyLaurelColors.Coral),
            )
            Spacer(Modifier.size(AbyssSpacing.S))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    // ARC-018 §4.3：余烬缎带档章节头 —— 标题 + 12pt 细缎带右向渐隐 + 排序
    // /「See all」尾标签（风格卡 §4「title, a 12pt strand fading out to
    // the right, then the sort or See all label」—— 细缎带是系统唯一装饰
    // 线）；六档互斥，hud 分支不接管。
    if (emberBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(AbyssSpacing.S))
            EmberRibbonStrand(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 2.dp),
                fadeRight = true,
            )
            trailing?.invoke()
        }
        return
    }
    // ARC-019 §4.3：象牙潮汐档章节头 —— 純衬线标题，零装饰（风格卡 §3
    //「The serif is the voice」+ §5 留白哲学：章节头不加任何标记、点、
    // 线 —— 纸上只有句子；titleMedium 在本档字阶下已为衬线 19sp Medium
    // 的 list-line 位）；七档互斥，hud 分支不接管。
    if (ivoryBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    // ARC-020 §4.3：潮灯档章节头 —— 圆几何无衬线粗体标题，零装饰
    //（风格卡 §3「one family, weight does the hierarchy」+ §5：区块头
    // 19pt/700 与内容 12pt 间距；titleMedium 在本档字阶下已为 section
    // 19/700 位）；八档互斥，hud 分支不接管。
    if (tideLampBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    // ARC-021 §4.3：糖果转盘档章节头 —— 环标签语汇（风格卡 §3
    //「Ring label: caps 11pt/600/+0.8」全大写硬件小字；§4「caps
    // label on top」—— 环标签是本档区块头正位；titleMedium 在本档
    // 字阶下已为 ring-label 11/600/+0.8 位）；机身塑料上白字（青柠
    // 机身改墨 —— LocalCandyWheelBody）；九档互斥，hud 分支不接管。
    if (candyWheelBranchActive) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = LocalCandyWheelBody.current.onBody,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    // N-UI-008 M5（全局覆盖）→ 合并批次：深渊 HUD 章节头「//」微码前缀 +
    // 3dp 粗横带（§5.1 锚点 2）；结构线色 = colorScheme.primary（HUD 作用
    // 域内随强调色整档换装，随机翻转时与全树同步 420ms 过渡）；mono 档
    // 早退不接管，其余档位逐字原样。
    // §17 视觉精化：双语微标签 —— 已登记标题的英文全大写微标并入
    // 「//」前缀（fail-closed：未登记保持纯「//」，装饰层不进无障碍树）。
    // §18 去遮挡：§17 增设的粗横带下点阵带退役（双分隔线堆叠病灶），
    // 章节头仅保留 3dp 粗横带。
    // §28 视频贴近重构（用户指令「让其更加贴近这段视频，允许完全重构结构，
    // UI，风格，主题，文字」）：章节头 = **面板标题签**（实色平行四边形底座
    // + 反色字）+ 右侧「//」双语微码 + 阶梯分隔线（参考视频「《联系方式》
    // 标题签 + ACCESS IDENTIFIED 微码 + 粗分隔线」语汇）。§17 双语微标签
    // 与 §18 单分隔线裁决延续；点阵带仍只在页顶装饰条装配。
    if (hudBranchActive) {
        val microcode = "//" + (sectionEn(title)?.let { " $it" } ?: "")
        val line = MaterialTheme.colorScheme.primary
        Column(modifier = modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AbyssSpacing.S, bottom = HudChrome.RuleTopGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 标题签：结构线色实底（onPrimary = 近黑，三档全绿 ≥5:1）
                Box(
                    modifier = Modifier
                        .clip(HudShapes.tabShape())
                        .background(line)
                        .padding(
                            horizontal = HudChrome.TabInsetHorizontal,
                            vertical = HudChrome.TabInsetVertical,
                        ),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        // §26 三色制：反色字 = onPrimary（HUD 派生近黑）。
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.size(AbyssSpacing.S))
                Text(
                    text = microcode,
                    style = hudMonoStyle(HudMono.Label),
                    color = line,
                    modifier = Modifier.clearAndSetSemantics { },
                )
                Spacer(Modifier.weight(1f))
                trailing?.invoke()
            }
            // 阶梯分隔线（结构线色 @ BandAlpha）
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
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            // N-UI-002 FR-002：栅格 token 化（8dp 基线，值不变）
            .padding(vertical = AbyssSpacing.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            // N-UI-001 D-03：章节标题显式取色（深色 / Mono 档可见性双保险）
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/**
 * 页头分隔线修饰符。
 *
 * 二级 / 三级界面页头（返回键 + 标题行）统一挂载的「模块收口」：HUD 档在
 * 页头底缘叠**阶梯分隔线**（§28：[drawHudSteppedRule]，左段高位 3dp 粗线
 * [HudChrome.BandHeight] → 中段 45° 跌落 → 右段低位粗线；结构线色 =
 * `colorScheme.primary` 随强调色换装；装饰层不承载信息）；非 HUD 档原样
 * 返回（关闭态零差异）。与各 feature 模块的页头自持件（GuardHeader /
 * AppManagerHeader 等 25 处 internal 同构拷贝）组成「页头 = 悬浮模块顶盖」
 * 布局语汇。
 */
@Composable
fun Modifier.hudHeaderDivider(): Modifier {
    if (!hudBranchActive) return this
    // 颜色读取必须在 drawWithContent 的 DrawScope 之外（组合期读取主题）。
    val band = MaterialTheme.colorScheme.primary.copy(alpha = HudChrome.BandAlpha)
    return drawWithContent {
        drawContent()
        // 页头底缘阶梯分隔线（占 RuleHeight 高，叠在页头内距之上不占布局）
        val ruleHeight = HudChrome.RuleHeight.toPx()
        drawHudSteppedRule(
            band,
            HudChrome.BandHeight,
            top = (size.height - ruleHeight).coerceAtLeast(0f),
            height = minOf(ruleHeight, size.height),
        )
    }
}

/**
 * 语气化状态色（U1 语义化改造，M3E 改版 D-1/§5）：M3 颜色系统的 26+
 * color role 表示「用途」而非「色相」—— 原六组硬编码 `Color(0xFF…)`
 * 收敛为语义映射，动态取色 / 三档对比度 / 深色算法化对比度不再被旁路：
 *  - 有对应 role 的语气（INFO/OK/NEUTRAL/ERROR/ULTRA）→ colorScheme role；
 *  - 无对应 role 的语气（WARN/MAX）→ 官方「静态语义色」做法的本仓
 *    简化：集中在调色板层成对定义（dark/light 两档，不随壁纸漂移），
 *    与 AbyssDarkColors/AbyssLightColors 同构 —— 业务页零 hex
 *    （ui_token_lint 的扫描面只豁免 core:designsystem 调色板定义层）。
 * 属性从构造期 val 改为 @Composable getter：调用点语法零改动，但取值
 * 始终来自当前主题（动态取色切换后新旧调用点都拿到正确色）。
 */
enum class ChipTone {
    INFO,
    OK,
    NEUTRAL,
    WARN,
    ERROR,
    /** ARC-011 五档徽章：abyss-max（橙，静态语义色对）。 */
    MAX,
    /** ARC-011 五档徽章：abyss-ultra（紫 → tertiaryContainer 同源）。 */
    ULTRA,
    ;

    /**
     * 容器底色：全部从当前主题取（role 优先 / 静态语义色兑底）。
     * ARC-012 D-6：Mono 档降级为明度 role（零色相）—— 档位与状态
     * 改由 明度 + 形状 + 图标 + 文案 四通道表达，颜色通道不再承担语义。
     */
    val container: Color
        @Composable get() = when {
            LocalMonoTheme.current -> monoContainer()
            LocalHudTheme.current != null -> hudContainer()
            else -> when (this) {
                INFO -> MaterialTheme.colorScheme.secondaryContainer
                OK -> MaterialTheme.colorScheme.primaryContainer
                NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh
                WARN -> warnStatic().container
                ERROR -> MaterialTheme.colorScheme.errorContainer
                MAX -> maxStatic().container
                ULTRA -> MaterialTheme.colorScheme.tertiaryContainer
            }
        }

    /**
     * 容器上的内容色（文字 / 圆点 / 图标）。
     * ARC-012 D-6：Mono 档同降明度 —— 成功 / 高档位用最高明度（白），
     * 警告 / 中性降为 #999999，错误不用色（§4.3），明度只分层不表意。
     */
    val content: Color
        @Composable get() = when {
            LocalMonoTheme.current -> monoContent()
            LocalHudTheme.current != null -> hudContent()
            else -> when (this) {
                INFO -> MaterialTheme.colorScheme.onSecondaryContainer
                OK -> MaterialTheme.colorScheme.onPrimaryContainer
                NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                WARN -> warnStatic().content
                ERROR -> MaterialTheme.colorScheme.onErrorContainer
                MAX -> maxStatic().content
                ULTRA -> MaterialTheme.colorScheme.onTertiaryContainer
            }
        }

    /**
     * HUD 状态语义独立映射：不与当前强调色线族混用。
     * - 成功绿 / 信息青 / 警告琥珀 / 危险洋红 / 超高档紫；
     * - MAX 走数据青，NEUTRAL 走面板灰；
     * - 容器统一 16% 预混（NEUTRAL 实底），内容为全亮语义色。
     */
    @Composable
    private fun hudContainer(): Color = when (this) {
        INFO, MAX -> HudTokens.Cyan.copy(alpha = HUD_CHIP_FILL_ALPHA)
        OK -> HudTokens.Green.copy(alpha = HUD_CHIP_FILL_ALPHA)
        NEUTRAL -> HudTokens.Surface
        WARN -> HudTokens.Amber.copy(alpha = HUD_CHIP_FILL_ALPHA)
        ERROR -> HudTokens.Magenta.copy(alpha = HUD_CHIP_FILL_ALPHA)
        ULTRA -> HudTokens.Violet.copy(alpha = HUD_CHIP_FILL_ALPHA)
    }

    @Composable
    private fun hudContent(): Color = when (this) {
        INFO, MAX -> HudTokens.Cyan
        OK -> HudTokens.Green
        NEUTRAL -> HudTokens.TextDim
        WARN -> HudTokens.Amber
        ERROR -> HudTokens.Magenta
        ULTRA -> HudTokens.Violet
    }

    /**
     * Mono 档明度映射（ARC-012 §4.3 / D-6）：容器三档明度 ——
     * Track（最高强调）→ Surface → SurfaceLow；内容两档 —— 白 / #999999。
     * 状态可辨性由文案（徽章可见文字）与图标通道承担，不靠色相。
     */
    private fun monoContainer(): Color = when (this) {
        OK, MAX, ULTRA -> MonoColors.Track
        INFO, WARN, ERROR -> MonoColors.Surface
        NEUTRAL -> MonoColors.SurfaceLow
    }

    /** Mono 档内容明度：成功 / 高档 / 提示 = 白；警告 / 中性 / 错误 = #999999。 */
    private fun monoContent(): Color = when (this) {
        OK, MAX, ULTRA, INFO -> MonoColors.On
        WARN, NEUTRAL, ERROR -> MonoColors.OnVariant
    }
}

/** HUD 状态容器预混透明度（与桌面端 HUD 低透明同色底座口径一致）。 */
private const val HUD_CHIP_FILL_ALPHA = 0.16f

/** 静态语义色对（dark/light 成对，色相互换对称，调色板定义层合法持有）。 */
private data class StaticTonePair(val container: Color, val content: Color)
@Composable
private fun warnStatic(): StaticTonePair =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
    StaticTonePair(container = Color(0xFF4A2B00), content = Color(0xFFFFDDB0))
} else {
    StaticTonePair(container = Color(0xFFFFDDB0), content = Color(0xFF4A2B00))
}

@Composable
private fun maxStatic(): StaticTonePair =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
    StaticTonePair(container = Color(0xFF5A3A00), content = Color(0xFFFFCF8A))
} else {
    StaticTonePair(container = Color(0xFFFFCF8A), content = Color(0xFF5A3A00))
}

/**
 * 状态圆点（UI-001）：不再渲染徽章文字，仅画 8dp 圆点 —— [text] 保留
 * 在签名里作为无障碍 contentDescription（TalkBack 仍可朗读状态语义），
 * 全部既有调用点零改动编译。
 */
@Composable
fun StatusChip(text: String, tone: ChipTone = ChipTone.NEUTRAL, modifier: Modifier = Modifier) {
    // 状态翻面：色调以 effects spec 交叉淡入（不过冲、禁扫光，N-UI-002 §4.4
    // 徽章色变同款）；reduced motion / Mono 档直切（[abyssCrossfadeColor]）。
    val dot = abyssCrossfadeColor(tone.content, "status_chip")
    // 错误态圆点呼吸：提醒「有需要处理的失败」。HUD（自有动效档位，STATIC /
    // HIGH_CONTRAST 必须静止）与 Mono 档不呼吸；reduced motion 直落 [rememberBreathAlpha] 静止分支。
    val breathe = LocalHudTheme.current == null && !LocalMonoTheme.current && tone == ChipTone.ERROR
    val breath = rememberBreathAlpha(enabled = breathe, min = 0.45f)
    Box(
        modifier = modifier
            .semantics { contentDescription = text }
            .size(8.dp)
            .clip(CircleShape)
            .background(dot.copy(alpha = dot.alpha * breath)),
    )
}

/**
 * 三态占位件入场（reduced motion 由 [entranceStagger] 自行直切）：淡入上浮
 * 取 motionScheme effects spec；Mono 档（ARC-012「不引入新动效」）原样。
 */
@Composable
private fun Modifier.stateEntrance(): Modifier =
    if (LocalMonoTheme.current) this else this.entranceStagger(0)

/**
 * 骨架屏占位（ARC-012 §9 MonoSkeleton）：`#202020` 圆角块，1Hz 明度呼吸
 * （±4）；`rememberReducedMotion()` 命中时静态 —— 加载中禁止显示缓存值
 * 或「—」（ARC-007 / D-5），骨架是唯一诚实的 Loading 态视觉。
 */
@Composable
fun MonoSkeleton(modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val base = if (LocalMonoTheme.current) MonoColors.Skeleton else MaterialTheme.colorScheme.surfaceContainerHighest
    val color by if (reduced) {
        remember(base) { mutableStateOf(base) }
    } else {
        rememberInfiniteTransition(label = "mono_skeleton").animateColor(
            initialValue = base,
            targetValue = base.copy(alpha = 0.85f),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 500),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "mono_skeleton_breath",
        )
    }
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(color),
    )
}

@Composable
fun LoadingState(message: String = "加载中…", modifier: Modifier = Modifier) {
    // N-UI-008 M2：HUD 态整体委托切角卡版本（feature 侧 16 处消费方零改动）
    if (HudThemeResolver.hudActive) {
        HudLoadingState(message, modifier)
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .stateEntrance()
            .padding(AbyssSpacing.XXXL),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // U2（M3E 改版 §5 LoadingState 行）：短等待 → shape-morphing
        // LoadingIndicator（reduced motion 自动降级静态确定态）
        AbyssLoadingIndicator(modifier = Modifier.size(32.dp))
        Spacer(Modifier.size(AbyssSpacing.M))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    if (HudThemeResolver.hudActive) {
        HudErrorState(message, modifier, onRetry)
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .stateEntrance()
            .padding(AbyssSpacing.XXXL),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // 文本字形「⚠」换深渊图标集线稿：各字体回退下不再大小 / 基线漂移
        Icon(
            imageVector = AbyssIcons.icon("warning"),
            contentDescription = null, // 失败语义由下方 message 承载
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.size(AbyssSpacing.M))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onRetry != null) {
            Spacer(Modifier.size(AbyssSpacing.M))
            Button(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier) {
    if (HudThemeResolver.hudActive) {
        HudEmptyState(title, message, modifier)
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .stateEntrance()
            .padding(AbyssSpacing.XXXL),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 空态图形语汇：空收件托盘（深渊图标集），与 ErrorState 的线稿同款
        Icon(
            imageVector = AbyssIcons.icon("inbox"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
        )
        Spacer(Modifier.size(AbyssSpacing.M))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(AbyssSpacing.XS))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 键值信息行（插件详情 / 设置页通用）。 */
@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    // N-UI-008 M5：深渊 HUD 行首 2dp 结构竖条（§5.1 锚点 2）→ 合并批次：
    // 竖条色改随强调色线族（colorScheme.primary），与页头 / 章节头同源；
    // 装饰层禁承载信息；非 HUD 档原样。
    val hud = hudBranchActive
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hud) {
            Box(
                modifier = Modifier
                    .width(HudChrome.SideRailWidth)
                    .height(HudChrome.InfoRowTickHeight)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.size(AbyssSpacing.S))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (hud) HudTokens.TextDim else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.34f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            // N-UI-001 D-03：键值信息行取值侧显式取色（与 label 同等可见性）
            // §15 去白：HUD 取值侧 = onSurface（随机字色，白字退役）。
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** 图标 + 单行标题 + 徽章 的行卡（导航页工具行 / 插件行通用骨架）。 */
@Composable
fun ListRowCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    // 按压反馈（v0.7.6）：interactionSource 自持并同步喂给 clickable +
    // pressScale —— 按下整卡「按进液体」缩放，spring 回弹。
    // UI-001：summary 摘要行删除；可点击卡片挂 contentDescription = title，
    // 摘要语义由 badge 内 StatusChip 圆点的 contentDescription 承接。
    // N-UI-008 M5 → 合并批次：HUD 行卡切角色块底座 + hudPanelChrome
    //（描边 / 角标在 clip 之外绘制，切角处角标仍可见；结构线随强调色
    // colorScheme.primary 换装）；非 HUD 档逐字原样（关闭态零差异）。
    // ARC-015 §4.3：海报档行卡 —— 白实底 + 墨描边 + 硬投影 + 钴蓝图标方格；
    // 按压语义 = 位移 5dp 压进硬投影（替代果冻缩放，§6 直切位移）。
    val hud = hudBranchActive
    val stompbox = stompboxBranchActive
    // ARC-016 §4.3：毛线计数档行卡 —— 贴纸实底 + 1.5dp 深红描边 + 3dp
    // 实心投影边（行卡小件用 RowDropEdge）+ 腮红图标圆角芯片；按压语义
    // = 位移 4dp 压进投影边（替代果冻缩放，风格卡 §6 直切位移）。
    val tuft = tuftBranchActive
    val tuftDarkCanvas = tuft && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tuftEdge = if (tuftDarkCanvas) TuftTallyNightColors.Edge else TuftTallyColors.Ink
    val tuftFill = if (tuftDarkCanvas) TuftTallyNightColors.Surface else TuftTallyColors.Surface
    // ARC-017 §4.3：花环月桂档行卡 —— 无描边白卡实底 + 淡紫柔影 + 珊瑚软底
    // 图标芯片（coral-deep 图标）；按压语义 = 下沉 2dp 沉进柔影（替代果冻
    // 缩放，风格卡 §1「celebratory」克制气质）。
    val posy = posyBranchActive
    val posyDarkCanvas = posy && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val posyFill = if (posyDarkCanvas) PosyLaurelNightColors.Surface else PosyLaurelColors.Surface
    // ARC-018 §4.3：余烬缎带档行卡 —— 暖黑实底 + 1dp 发丝线弱档（tile 6%）
    // + SurfaceHi 图标芯片（金图标）；按压语义 = 缩放 0.97（风格卡 §6
    //「Pressed scales to 0.97」—— 与既有 pressScale 参数逐字一致，走 else
    // 分支即得）；零投影零描边外装饰。
    val ember = emberBranchActive
    val emberDarkCanvas = ember && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val emberFill = if (emberDarkCanvas) EmberRibbonColors.Surface else EmberRibbonDayColors.Surface
    val emberRim = if (emberDarkCanvas) EmberRibbonColors.HairlineSoft else EmberRibbonDayColors.HairlineSoft
    // ARC-019 §4.3：象牙潮汐档行卡 —— 纸面暖阶实底 + 1dp 发丝线 + Glyph
    // 图标芯片（发丝线描边圆，裸线图标语汇 §4 Top Bar「bare line
    // glyphs」）；按压语义 = 0.6 不透明度暗化（§6「0.6 opacity on press,
    // no scale bounce」—— 无缩放无回弹）；行距走 18pt 令牌（§4
    // Conversation Row）；零投影零描边外装饰。
    val ivory = ivoryBranchActive
    val ivoryDarkCanvas = ivory && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ivoryFill = if (ivoryDarkCanvas) IvoryTideNightColors.Card else IvoryTideColors.Card
    val ivoryRim = if (ivoryDarkCanvas) IvoryTideNightColors.Hairline else IvoryTideColors.Hairline
    val ivoryGlyph = if (ivoryDarkCanvas) IvoryTideNightColors.Glyph else IvoryTideColors.Glyph
    // ARC-020 §4.3：潮灯档行卡 —— 奶油实底 + 1.2dp 海玻璃描边 + 井位
    // 图标片（Well #D3F0F2 + 10dp 圆角 + 15pt 青蓝字形，§4 Session row
    //「38pt well tile with a 15pt teal glyph」）；按压语义 = 0.98 缩放
    // 无变色（§6「scale 0.98, no colour change」）；零投影（描边分离）。
    val tideLamp = tideLampBranchActive
    val tideLampDarkCanvas = tideLamp && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tideLampFill = if (tideLampDarkCanvas) TideLampNightColors.Surface else TideLampColors.Surface
    val tideLampRim = if (tideLampDarkCanvas) TideLampNightColors.Outline else TideLampColors.Outline
    val tideLampTile = if (tideLampDarkCanvas) TideLampNightColors.Well else TideLampColors.Well
    val tideLampGlyph = if (tideLampDarkCanvas) TideLampNightColors.Primary else TideLampColors.Primary
    // ARC-021 §4.3：糖果转盘档行卡 —— 近黑窗实底 + 1dp 发丝线 + 窗内
    // 井位图标片（Hairline #2E2E34 井 + 环色字形，风格卡 §2「Window
    // accent = ring tint; never a new hue」）；按压语义 = 0.97 缩放
    //（§6「keys scale 0.97」）；零投影（窗内发丝线分层，§4 List）。
    val candyWheel = candyWheelBranchActive
    val candyWheelBody = LocalCandyWheelBody.current
    val interaction = remember { MutableInteractionSource() }
    // §28：HUD 行卡轮廓 = 面板切角（右上 / 左下，与 AbyssCard 同语汇）。
    val rowShape = if (hud) HudShapes.panelShape() else MaterialTheme.shapes.large
    val hudThick = LocalHudTheme.current?.resolvedMotionProfile()?.strokeThick == true
    // 结构线色组合期捕获（drawBehind 内不可调用组合性取色）
    val hudLine = MaterialTheme.colorScheme.primary
    val stompboxShadow = if (stompbox) {
        if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
            StompboxNightColors.HardShadow
        } else {
            StompboxColors.Ink
        }
    } else {
        Color.Transparent
    }
    val rowBase = modifier
        .fillMaxWidth()
        .then(
            when {
                stompbox -> Modifier.stompboxPressIntoShadow(interaction)
                tuft -> Modifier.tuftPressIntoEdge(interaction, TuftTallyDimens.RowDropEdge)
                posy -> Modifier.posyPressIntoShadow(interaction)
                ivory -> Modifier.ivoryPressDim(interaction)
                tideLamp -> Modifier.tideLampPressScale(interaction)
                candyWheel -> Modifier.candyWheelPressScale(interaction)
                else -> Modifier.pressScale(interaction)
            },
        )
        .then(
            when {
                stompbox -> Modifier.stompboxHardShadow(
                    shape = rowShape,
                    offset = StompboxDimens.ShadowOffset,
                    color = stompboxShadow,
                )
                tuft -> Modifier.tuftDropEdge(
                    shape = rowShape,
                    offset = TuftTallyDimens.RowDropEdge,
                    color = tuftEdge,
                )
                posy -> Modifier.posyCardShadow(shape = rowShape)
                hud -> Modifier.hudPanelChrome(
                    shape = rowShape,
                    thick = hudThick,
                    line = MaterialTheme.colorScheme.primary,
                )
                else -> Modifier
            },
        )
        .clip(rowShape)
        .background(
            when {
                stompbox -> StompboxColors.Surface
                tuft -> tuftFill
                posy -> posyFill
                ember -> emberFill
                ivory -> ivoryFill
                tideLamp -> tideLampFill
                candyWheel -> CandyWheelColors.Window
                // §28：面板底随强调色预混（HIGH_CONTRAST 档收平为冻结近黑，
                // 对比交给 2dp 线族描边）
                hud -> if (hudThick) HudTokens.Surface else hudPanelTint()
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            },
        )
        // §28 行首粗竖条（结构线色 3dp，参考视频动作按钮左舷强调条；HUD 档
        // 专属 —— 位于 clip 之后，随切角轮廓收边）
        .then(
            if (hud) {
                Modifier.drawBehind {
                    drawRect(
                        hudLine,
                        size = Size(HudChrome.RowBarWidth.toPx(), size.height),
                    )
                }
            } else {
                Modifier
            },
        )
        .then(
            when {
                stompbox -> Modifier.border(StompboxDimens.Border, StompboxColors.Ink, rowShape)
                tuft -> Modifier.border(TuftTallyDimens.Outline, tuftEdge, rowShape)
                ember -> Modifier.border(EmberRibbonDimens.Hairline, emberRim, rowShape)
                ivory -> Modifier.border(IvoryTideDimens.Hairline, ivoryRim, rowShape)
                tideLamp -> Modifier.border(TideLampDimens.OutlineWidth, tideLampRim, rowShape)
                candyWheel -> Modifier.border(CandyWheelDimens.BevelWidth, CandyWheelColors.WindowHairline, rowShape)
                else -> Modifier
            },
        )
    Row(
        modifier = rowBase
            .then(
                if (onClick != null) {
                    Modifier
                        .semantics { contentDescription = title }
                        .clickable(
                            interactionSource = interaction,
                            indication = null, // 涟漪让位给果冻缩放（与底栏同款纪律）
                            onClick = onClick,
                        )
                } else {
                    Modifier
                }
            )
            .padding(
                when {
                    // 海报 / 毛线档行距走各自令牌（风格卡：列表行 12pt）；
                    // 其余档维持原 14/12 语义（AbyssSpacing 体系内取近似档）。
                    stompbox -> PaddingValues(
                        horizontal = StompboxDimens.BoxPadding,
                        vertical = StompboxDimens.BoxPadding,
                    )
                    tuft -> PaddingValues(
                        horizontal = TuftTallyDimens.RowPadding,
                        vertical = TuftTallyDimens.RowPadding,
                    )
                    ivory -> PaddingValues(
                        horizontal = 16.dp,
                        vertical = IvoryTideDimens.RowPadding,
                    )
                    tideLamp -> PaddingValues(
                        horizontal = TideLampDimens.RowPadding,
                        vertical = TideLampDimens.RowPadding,
                    )
                    candyWheel -> PaddingValues(
                        horizontal = CandyWheelDimens.WindowPadding,
                        vertical = CandyWheelDimens.WindowPadding / 2,
                    )
                    else -> PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = when {
                stompbox -> StompboxColors.Cobalt
                tuft -> if (tuftDarkCanvas) TuftTallyNightColors.Blush else TuftTallyColors.Blush
                posy -> if (posyDarkCanvas) PosyLaurelNightColors.CoralSoft else PosyLaurelColors.CoralSoft
                ember -> if (emberDarkCanvas) EmberRibbonColors.SurfaceHi else EmberRibbonDayColors.SurfaceHi
                ivory -> Color.Transparent
                tideLamp -> tideLampTile
                candyWheel -> CandyWheelColors.WindowHairline
                // §28：六边形图标井（透明底，强调由下方线族描边承担）
                hud -> Color.Transparent
                else -> MaterialTheme.colorScheme.primaryContainer
            },
            shape = when {
                stompbox -> MaterialTheme.shapes.extraSmall
                tuft -> MaterialTheme.shapes.extraSmall
                posy -> MaterialTheme.shapes.extraSmall
                ember -> MaterialTheme.shapes.extraSmall
                ivory -> androidx.compose.foundation.shape.CircleShape
                tideLamp -> RoundedCornerShape(TideLampDimens.IconTileRadius)
                candyWheel -> MaterialTheme.shapes.extraSmall
                // §28：左右尖 / 上下平的宽六边形（参考视频图标井语汇）
                hud -> HudShapes.hexagonShape()
                else -> MaterialTheme.shapes.medium
            },
            border = when {
                ivory -> androidx.compose.foundation.BorderStroke(IvoryTideDimens.Hairline, ivoryRim)
                // §28：六边形井 1dp 线族描边
                // Surface 以自身 shape 画描边 —— 井 = 六边形描边 + 透明底
                hud -> androidx.compose.foundation.BorderStroke(
                    HudChrome.StrokeWidth,
                    MaterialTheme.colorScheme.primary.copy(alpha = HudChrome.StrokeAlpha),
                )
                else -> null
            },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    stompbox -> StompboxColors.OnCobalt
                    tuft -> tuftEdge
                    posy -> if (posyDarkCanvas) PosyLaurelNightColors.CoralDeep else PosyLaurelColors.CoralDeep
                    ember -> if (emberDarkCanvas) EmberRibbonColors.Gold else EmberRibbonDayColors.GoldInk
                    ivory -> ivoryGlyph
                    tideLamp -> tideLampGlyph
                    candyWheel -> candyWheelBody.tint
                    // §26 三色制：图标 = 白色过渡（线族描边承担强调）。
                    hud -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier
                    .padding(
                        when {
                            stompbox -> StompboxDimens.RowIconInset
                            tuft -> TuftTallyDimens.RowIconInset
                            else -> AbyssSpacing.S
                        },
                    )
                    .size(
                        when {
                            stompbox -> StompboxDimens.RowIconSize
                            tuft -> TuftTallyDimens.RowIconSize
                            else -> AbyssDimens.ListRowIconSize
                        },
                    ),
            )
        }
        Spacer(
            Modifier.size(
                when {
                    stompbox -> StompboxDimens.RowGap
                    tuft -> TuftTallyDimens.RowGap
                    else -> AbyssSpacing.M
                },
            ),
        )
        // §28：HUD 档动作为「《标题》」—— 括号为战术装饰（语义清空，朗读
        // 仍是原标题），参考视频「《数据搜索器》 SEARCH DATABASE」语汇。
        if (hud) {
            HudRowBracket(HudDecor.BRACKET_OPEN, MaterialTheme.colorScheme.onSurface)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            // §15 去白：HUD 标题 = onSurface（随机字色）；关闭态
            // Unspecified（回落 contentColor 语义不变）。
            color = when {
                stompbox -> StompboxColors.Ink
                // tuft：contentColor 已是 ink（贴纸卡上文字即深红）。
                tuft -> Color.Unspecified
                hud -> MaterialTheme.colorScheme.onSurface
                else -> Color.Unspecified
            },
            // §28：HUD 档标题只占本征宽（括号紧贴标题），余宽由其后的 weight
            // 占位承接 —— 徽标仍落行尾右舷；关闭态 weight 语义逐字不变。
            modifier = if (hud) Modifier.weight(1f, fill = false) else Modifier.weight(1f),
        )
        if (hud) {
            HudRowBracket(HudDecor.BRACKET_CLOSE, MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.weight(1f))
        }
        badge?.invoke()
    }
}

/** §28 行卡动作括号（《 / 》全角书名号，战术装饰 —— 不进无障碍树）。 */
@Composable
private fun HudRowBracket(glyph: String, color: Color) {
    Text(
        text = glyph,
        style = MaterialTheme.typography.titleSmall,
        color = color,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics { },
    )
}
