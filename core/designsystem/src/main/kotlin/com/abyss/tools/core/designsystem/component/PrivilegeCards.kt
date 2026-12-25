package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.NexusFacet
import com.abyss.tools.core.common.NexusProviderSummary
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.PrivilegeTier
import com.abyss.tools.core.common.SHIZUKU_ADB_START_COMMAND
import com.abyss.tools.core.common.TierCalculator
import com.abyss.tools.core.common.WorkbenchShizukuStep
import com.abyss.tools.core.common.WorkbenchState
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudPanelChrome
import com.abyss.tools.core.designsystem.theme.hud.resolvedMotionProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * N-UI-008 §18 · HUD 旁路分支是否接管本文件卡族（与 Components.kt
 * `hudBranchActive` 同构判定）：mono 档整档替换优先早退；赛博
 * （HUD）作用域内权限卡 / 门禁工具卡切鲜艳化分支（用户指令「权限
 * 管理那个颜色很难看，要更鲜艳一点，其他模块也改一下」），关闭态
 * 逐字原样（AC-1 零漂移）。
 */
private val hudPrivilegeBranchActive: Boolean
    @Composable get() = LocalHudTheme.current != null &&
        !LocalMonoTheme.current

/**
 * 权限中心卡片族（v0.11.17 仪表盘权限中心改造 · 新增件；
 * ARC-012 单色化 + 8 段能力条 + 动态主按钮重排）。
 *
 * 改造动机（用户反馈）：授权入口散落在 18 个功能页的置顶「棕色引导卡」，
 * 进页面先被警告色拦一道 —— 权限是**装备**，不是**报错**。本文件提供：
 *
 *  1. [PrivilegeHeroCard] —— 仪表盘首屏档位可见（ARC-012 §7.1：眉标 /
 *     大标题 / 8 段能力条 / 下一档提示 / 单屏唯一主操作按钮）；
 *  2. [PermissionCenterCard] —— 五类系统授权集中一处（ARC-012 §7.2：
 *     行内 图标 + 名称 + 单行说明 + 描边按钮，整行一个可聚焦节点）；
 *  3. [ShizukuGateNotice] —— 功能页/门禁页的**一行中性提示**，替掉棕色大卡。
 *
 * 配色纪律（与 `深渊工具_仪表盘权限中心改造方案.md` §5.1 一致）：档位用暖色，
 * 权限用品牌主色 —— 棕色 WARN 容器只保留「操作失败 / 高危确认」，不再承担
 * 「你还没装权限」这种**正常路径**。
 *
 * 文字色（U1，M3E 改版 D-1）：全部走 `colorScheme` 的 onSurface /
 * onSurfaceVariant role（[privilegeCardTextColors]），玻璃只承担装饰层 ——
 * 对比度与动态取色由主题保证，不再手写 hex 分档。
 *
 * ARC-012 落点：
 *  - D-1：8 段离散能力条 —— 能力是偏序集合，连续进度条会被读成
 *    「升级到 50%」；标签固定「已获得 n / 8 项能力」，禁「升级进度」措辞；
 *  - D-2：主按钮动态绑定 guideTarget（首缺项）—— 仅当首缺项为无障碍时
 *    用「立即开启无障碍」，否则「去授权 · {能力}」；
 *  - D-3：权限行按钮统一降级为 1dp 描边（h=32dp），与 Hero 白底黑字
 *    主按钮拉开层级，单屏白底实心块仅 Hero 一处。
 */

/**
 * 卡片文字两档色：主档（标题 / 状态）与次档（说明 / 数值标签）。
 *
 * U1（M3E 改版 D-1）：从硬编码 `Color(0xFF…)` + isSystemInDarkTheme 分档
 * 收敛回 `colorScheme` 的 onSurface / onSurfaceVariant role —— 原注
 * 「玻璃卡上不看 colorScheme.onSurface」的设计债在于绕过了动态取色与
 * 算法化对比度保证；收敛后对比度由主题保证，玻璃只承担装饰层职责
 * （D-1：M3 是语义层，液态玻璃只做装饰层）。
 */
data class PrivilegeCardTextColors(
    val primary: Color,
    val secondary: Color,
)

@Composable
fun privilegeCardTextColors(): PrivilegeCardTextColors = PrivilegeCardTextColors(
    primary = MaterialTheme.colorScheme.onSurface,
    secondary = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * 卡片内的状态徽记：8dp 圆点 + 文字。
 *
 * 为什么不用 [LabeledStatusChip]：它的容器色带 alpha 需要独立底色语境。
 * 本卡圆点统一取 `tone.content`：U1 语义化后 onContainer 系 role 在
 * 深 / 浅主题下恒为高对比内容色（对比度由 colorScheme 保证），不再需要
 * 「深色取 content、浅色取 container」的手动分档 —— 原分档是硬编码色
 * 时代的补偿逻辑，语义 role 下冗余。
 */
@Composable
private fun PrivilegeStateBadge(
    text: String,
    tone: ChipTone,
    colors: PrivilegeCardTextColors,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(tone.content),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
        )
    }
}

/**
 * ARC-012 D-1 · 8 段式离散能力进度条。
 *
 * 裁决依据：能力集合是**正交集合**、档位是**偏序派生**（ARC-011 第 1 节），
 * `toNextTier` 不是线性累计 —— 连续进度条会被读成「升级到 50%」。本条
 * 只陈述「已获得 n 项能力」，不承诺「还差几项就升级」。
 *
 *  - 段数 = [total]（`Capability.entries.size` = 8）；段高 6dp、间距 4dp、
 *    圆角 3dp；已获得段 primary（Mono 档 #FFFFFF），未获得段 outlineVariant
 *    （Mono 档 #2A2A2A 轨道）；
 *  - 段变化 200ms 交叉淡入（§10），禁「扫光填满」动画；reduced motion
 *    时 motionScheme.standard 自动直切（主题总闸）；
 *  - contentDescription 只播报「已获得 n / 8 项能力」，**不播报百分比**（§11）。
 */
@Composable
fun MonoCapabilityProgress(
    acquired: Int,
    total: Int = Capability.entries.size,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .semantics {
                contentDescription = "进度指示，已获得 $acquired 项能力，共 $total 项"
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(total.coerceAtLeast(0)) { index ->
            val filled = index < acquired
            val fill by animateColorAsState(
                targetValue = if (filled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>(),
                label = "capability_segment_$index",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(fill),
            )
        }
    }
}

// ── N-UI-003 R06（2026-12）：PrivilegeHeroCard / heroPrimaryLabel /
// nextTierHint 已删除 —— 首屏不再呈现「当前档位 / n/8 能力条 / 升级
// 话术」（文案黑名单见 N-UI-003 §R06）。裁决 D3：档位模型
// PrivilegeTier / TierCalculator / PrivilegeSnapshot.allows() 全保留
//（ARC-011 单一事实源不变）；MonoCapabilityProgress 组件保留
//（公开件，非首屏消费）。──

/** 权限中心列的是「用户要去系统里点的」五项，顺序 = 授权频率从高到低。 */
private val CENTER_CAPABILITIES = listOf(
    Capability.SHIZUKU_SHELL,
    Capability.ACCESSIBILITY,
    Capability.DEVICE_ADMIN_ACTIVE,
    Capability.INSTALL_UNKNOWN,
    Capability.OVERLAY,
)

/**
 * 其余三项能力为系统事实或交叉验证项（ARC-011），收入「系统信息」折叠区，
 * 不提供操作按钮（§7.2）。
 */
private val SYSTEM_FACT_CAPABILITIES = listOf(
    Capability.SELF_BRANDING,
    Capability.APP_OBSERVE,
    Capability.DHIZUKU_ACTIVE,
)

/** §7.2 引导优先排序：未开启 > 异常 > 已开启（锁定态不进权限中心行）。 */
private fun centerRowWeight(granted: Boolean, hasReason: Boolean): Int = when {
    !granted && !hasReason -> 0
    !granted -> 1
    else -> 2
}

/** 系统设置里那一项叫什么 —— 文案对齐 Android 原文，避免「找不到在哪」。 */
private fun systemSettingsName(cap: Capability): String = when (cap) {
    Capability.SHIZUKU_SHELL -> "Shizuku"
    Capability.ACCESSIBILITY -> "无障碍服务"
    Capability.DEVICE_ADMIN_ACTIVE -> "设备管理应用"
    Capability.DHIZUKU_ACTIVE -> "Dhizuku 设备所有者"
    Capability.INSTALL_UNKNOWN -> "安装未知应用"
    Capability.OVERLAY -> "显示在其他应用上层"
    else -> cap.label
}

// ── N-UI-003 R06（2026-12）：PermissionCenterCard 已删除 —— 与档位头卡
// 合并为 PermissionManagementCard（首屏档位展示下线 = 显式删除；N-NXS-001
// M4 再升格为 NexusEngineCard：首屏语义改为归墟引擎 + 系统授权，
// 地标同步见 tools/landmarks.txt；行结构 / 排序 / Dhizuku 归并逻辑
// 由新卡原样沿用）。──

/**
 * §7.2 行结构：状态图标 + 名称 + 单行说明 + 操作区（整行一个可聚焦节点）。
 *
 * N-PRW-001：新增两个**带默认值的覆盖参数**供提权工作台复用本行 ——
 * Shizuku 行按四态（T0 去安装 / T1 去启动 / T2 一键授权 / T3 已开启）
 * 覆盖说明与按钮文案；默认 null = 既有派生逻辑逐字保留，首屏
 * [NexusEngineCard]（原首屏权限管理卡）调用零改动零漂移。
 */
@Composable
private fun CenterCapabilityRow(
    cap: Capability,
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    colors: PrivilegeCardTextColors,
    detailOverride: String? = null,
    actionLabelOverride: String? = null,
) {
    // §18 鲜艳化（HUD 分支）：状态图标 / 状态文字 / 行内按钮切 HUD 冻结
    // 语义色（与 ChipTone HUD 映射同源：成功绿 / 待办琥珀 / 危险洋红 /
    // 交互青）—— 关闭态逐字原样（AC-1）。
    val hud = hudPrivilegeBranchActive
    // Dhizuku 设备所有者与设备管理员在档位模型里同属「设备管理」组（ARC-011）：
    // 只列 DEVICE_ADMIN_ACTIVE 时，Dhizuku 用户不该被显示成「未开启」。
    val viaDhizuku = cap == Capability.DEVICE_ADMIN_ACTIVE &&
        !snapshot.has(cap) && snapshot.has(Capability.DHIZUKU_ACTIVE)
    val granted = snapshot.has(cap) || viaDhizuku
    val reason = snapshot.reasons[cap]
    val settingsName = systemSettingsName(cap)
    val detail = detailOverride ?: reason ?: when {
        viaDhizuku -> "Dhizuku 设备所有者已就绪"
        granted -> "已开启 · $settingsName"
        else -> "未开启 · $settingsName"
    }
    val a11y = buildString {
        append(cap.label)
        append("，")
        append(if (granted) "已开启" else "未开启")
        append("，")
        append(detail)
        append("，双击")
        append(if (granted) "打开$settingsName" else "去开启")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                onClickLabel = if (granted) "打开$settingsName" else "去开启",
                role = Role.Button,
            ) { onOpenCapability(cap) }
            // §7.2：整行合并为一个可聚焦节点（TalkBack 播报完整语义）
            .semantics(mergeDescendants = true) { contentDescription = a11y }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 状态图标通道（§7.2 / §4.3）：已开启 = 对勾，未开启 = 空心圆；
        // HUD 档（§18 鲜艳化）= 冻结语义色全亮（成功绿 / 待办琥珀），
        // 关闭态 = 原 role 取色。
        Icon(
            imageVector = if (granted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (hud) {
                if (granted) HudTokens.Green else HudTokens.Amber
            } else {
                if (granted) colors.primary else colors.secondary
            },
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = cap.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Shizuku 行的展示性事实（ARC-011 ShizukuFacet）：单行截断（§7.2）
            (snapshot.shizuku.takeIf { cap == Capability.SHIZUKU_SHELL })?.let { facet ->
                val facetSummary = buildString {
                    facet.version?.let { append("v$it") }
                    facet.serverIdentity?.let {
                        if (isNotEmpty()) append(" · ")
                        append("服务端 $it")
                    }
                    if (facet.installedVariants.isEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("未装变体")
                    } else {
                        if (isNotEmpty()) append(" · ")
                        append("已装 ")
                        append(facet.installedVariants.joinToString("/"))
                    }
                }
                Text(
                    text = facetSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        if (!granted) {
            // D-3：描边按钮统一 h=32dp。未开启 = 灰描边「去开启」；
            // 异常（探测到人话原因）= 白描边「重新授权」。
            // §18 鲜艳化（HUD 分支）：行内动作按钮切 HUD 冻结语义色
            //（去开启 = 交互青 / 重新授权 = 危险洋红，与 ChipTone HUD
            //  映射同源 —— 消除「粉色警报色承担常规动作」的语义错位）；
            // §20 无边框批次（2026-12-14 用户指令「取消掉所有边框但保留
            //  原本布局」「仅限于赛博朋克2077主题开启时」）：HUD 档按钮
            //  描边透明化（几何 / 触控目标零变动，文字色承载语义）；
            // 关闭态原 role 取色逐字保留。
            val error = reason != null
            val actionColor: Color
            val actionBorder: Color
            if (hud) {
                // HUD 档：文字全亮语义色（洋红 / 青）；§20 描边透明。
                actionColor = if (error) HudTokens.Magenta else HudTokens.Cyan
                actionBorder = Color.Transparent
            } else {
                actionColor = if (error) colors.primary else colors.secondary
                actionBorder = if (error) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            }
            OutlinedButton(
                onClick = { onOpenCapability(cap) },
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = actionColor,
                ),
                border = BorderStroke(
                    1.dp,
                    actionBorder,
                ),
            ) {
                Text(
                    text = actionLabelOverride ?: if (error) "重新授权" else "去开启",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else {
            Text(
                text = "已开启",
                style = MaterialTheme.typography.labelSmall,
                // §18 鲜艳化（HUD 分支）：已开启状态字 = 成功绿（信息层
                // 对比度 14.9:1 ≥4.5:1，HudThemeTest 数据强调色红线同源）。
                color = if (hud) HudTokens.Green else colors.secondary,
            )
        }
    }
}

/**
 * 归墟引擎 · 仪表盘首屏单卡（N-NXS-001 M4：归墟功能前置到仪表盘，替换原
 * 「权限管理」卡 `PermissionManagementCard` —— 首屏语义从「权限清单」升格为
 * 「统一特权引擎」；五项系统授权原样收在本卡下半部，授权入口零丢失）。
 *
 * 结构：标题「归墟引擎」+ 相位徽章 → 一行引擎事实（Binder / 服务端身份 /
 * Provider 可用数）→ 未就绪时一行人话说明 → 操作行（进入控制台 · 重新探测）→
 * 分隔 →「系统授权」五项（行结构 / Dhizuku 归并 / 排序权重与原权限管理卡
 * 完全同源，授权动作仍统一 [onOpenCapability]）→「系统信息」折叠区。
 *
 * 裁决 D3 延续（UI 去档位化 ≠ 删档位模型）：`PrivilegeTier` / `TierCalculator` /
 * `PrivilegeSnapshot.allows()` 全保留 —— 本卡只消费快照事实，不做档位派生展示。
 *
 * 数据纪律：引擎事实只读 [PrivilegeSnapshot.nexus]（归墟运行态已并入同一份
 * 快照，不另起 Flow）；[providers] 只是**展示 hint**（SHL-006：不参与放行，
 * 放行仍唯一走 `PrivilegeSnapshot.allows`）。本卡零 Shizuku 直调（SHL-009 /
 * verified_action_guard 红线），引擎动作只经宿主回调（[onOpenNexus] /
 * [onRefreshNexus]）。
 */
@Composable
fun NexusEngineCard(
    snapshot: PrivilegeSnapshot,
    providers: NexusProviderSummary,
    onOpenNexus: () -> Unit,
    onRefreshNexus: () -> Unit,
    onOpenCapability: (Capability) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = privilegeCardTextColors()
    val nexus = snapshot.nexus
    // §18 鲜艳化（HUD 分支）：卡面沿用权限卡族的 HUD 切角锁定框语汇
    // （hudPanelChrome + 面板切角 + primaryContainer 底），关闭态逐字原样。
    val hud = hudPrivilegeBranchActive
    val hudShape = HudShapes.panelShape()
    val hudThick = LocalHudTheme.current?.resolvedMotionProfile()?.strokeThick == true
    Column(
        modifier = modifier
            .fillMaxWidth()
            .let { m ->
                if (hud) {
                    m.hudPanelChrome(
                        shape = hudShape,
                        thick = hudThick,
                        line = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    m
                }
            }
            .clip(if (hud) hudShape else MaterialTheme.shapes.large)
            .background(
                if (hud) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // ── 引擎头：标题 + 相位徽章 ──
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "归墟引擎",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.weight(1f),
            )
            PrivilegeStateBadge(text = nexus.phaseLabel, tone = nexusPhaseTone(nexus), colors = colors)
        }
        Spacer(Modifier.size(4.dp))
        Text(
            text = nexusFactLine(nexus, providers, snapshot),
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
        )
        nexusHint(nexus)?.let { hint ->
            Spacer(Modifier.size(2.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onOpenNexus, modifier = Modifier.weight(1f)) {
                Text(
                    text = "进入控制台",
                    color = colors.primary,
                )
            }
            OutlinedButton(onClick = onRefreshNexus, modifier = Modifier.weight(1f)) {
                Text(
                    text = "重新探测",
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.size(8.dp))
        CapabilityAuthorizationList(
            snapshot = snapshot,
            onOpenCapability = onOpenCapability,
            colors = colors,
        )
    }
}

/** 相位徽章色：就绪 = OK；启动 / 重连中 = INFO；失败 / 断开 / 环境缺失 = ERROR；其余中性。 */
private fun nexusPhaseTone(nexus: NexusFacet): ChipTone = when {
    nexus.ready -> ChipTone.OK
    nexus.reconnectAttempt > 0 -> ChipTone.INFO
    !nexus.probed || nexus.phase == NexusFacet.PHASE_IDLE -> ChipTone.NEUTRAL
    nexus.phase == "Preserved" || nexus.phase == "Spawning" || nexus.phase == "Bound" -> ChipTone.INFO
    else -> ChipTone.ERROR
}

/**
 * 引擎事实行：「Binder 在线 · 身份 shell · 通道 2/7 可用」。
 * 未探测时如实写「未探测」，不冒充离线也不冒充可用；未就绪而 Shizuku 已授权时
 * 说明功能页仍可取权（归墟未激活 ≠ 特权不可用）。
 */
private fun nexusFactLine(
    nexus: NexusFacet,
    providers: NexusProviderSummary,
    snapshot: PrivilegeSnapshot,
): String = buildString {
    if (!nexus.probed) {
        append("引擎未探测")
    } else if (nexus.ready) {
        append("Binder 在线")
        nexus.serverIdentity?.let { append(" · 身份 $it") }
    } else {
        append("Binder 离线")
        if (snapshot.has(Capability.SHIZUKU_SHELL)) append(" · 经 Shizuku 通道取权")
    }
    when {
        providers.total <= 0 -> Unit
        providers.safeAvailable == 0 -> append(" · 暂无可用通道")
        else -> append(" · 通道 ${providers.safeAvailable}/${providers.total} 可用")
    }
}

/**
 * 未就绪时的一行提示：未激活 = 指路控制台的激活引导（内部原因句不上首屏）；
 * 其余相位（环境缺失 / 启动失败 / 断开 / 重连中）如实展示运行态人话原因。
 */
private fun nexusHint(nexus: NexusFacet): String? = when {
    nexus.ready || !nexus.probed -> null
    nexus.phase == NexusFacet.PHASE_IDLE -> "未激活：激活引导见控制台"
    else -> nexus.note
}

/**
 * 系统授权清单（原「权限管理」卡下半部，N-UI-003 R06 行结构原样沿用）：
 * 小标题 + 中性计数 → 五行系统授权（未开启 > 异常 > 已开启，同权重保持授权
 * 频率序，Dhizuku 归并在行内裁决）→「系统信息」折叠区（3 项只读事实 +
 * 探测时间，展开 / 收起走 motionScheme fast 档，reduced motion 直切）。
 */
@Composable
private fun CapabilityAuthorizationList(
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    colors: PrivilegeCardTextColors,
) {
    var showSystemFacts by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "系统授权",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        // 中性计数：只陈述行数，不写成「n/8 项能力」（档位话术黑名单）
        Text(
            text = "${CENTER_CAPABILITIES.size} 项",
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
        )
    }
    Text(
        text = "状态随回到前台自动刷新",
        style = MaterialTheme.typography.labelSmall,
        color = colors.secondary,
    )
    Spacer(Modifier.size(8.dp))
    val orderedRows = CENTER_CAPABILITIES
        .mapIndexed { order, cap ->
            val viaDhizuku = cap == Capability.DEVICE_ADMIN_ACTIVE &&
                !snapshot.has(cap) && snapshot.has(Capability.DHIZUKU_ACTIVE)
            Triple(
                cap,
                centerRowWeight(
                    granted = snapshot.has(cap) || viaDhizuku,
                    hasReason = snapshot.reasons[cap] != null,
                ),
                order,
            )
        }
        .sortedWith(compareBy({ it.second }, { it.third }))
    orderedRows.forEachIndexed { rowIndex, (cap, _, _) ->
        if (rowIndex > 0) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = 32.dp, top = 2.dp, bottom = 2.dp),
            )
        }
        CenterCapabilityRow(
            cap = cap,
            snapshot = snapshot,
            onOpenCapability = onOpenCapability,
            colors = colors,
        )
    }
    // ── 系统信息折叠区（§7.2）：只读事实 + 探测时间，无操作按钮 ──
    Spacer(Modifier.size(8.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = "系统信息") { showSystemFacts = !showSystemFacts }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "系统信息",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (showSystemFacts) "收起" else "展开",
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
        )
    }
    // R09：展开 / 收起小幅快速过渡（AnimatedVisibility + motionScheme fast 档，
    // 零自写 tween）；reduced motion 直切（Enter/Exit None）。
    val factsEnter = if (rememberReducedMotion()) {
        EnterTransition.None
    } else {
        fadeIn(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
            expandVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>())
    }
    val factsExit = if (rememberReducedMotion()) {
        ExitTransition.None
    } else {
        fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
            shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>())
    }
    AnimatedVisibility(
        visible = showSystemFacts,
        enter = factsEnter,
        exit = factsExit,
    ) {
        Column {
            SYSTEM_FACT_CAPABILITIES.forEach { cap ->
                val active = snapshot.has(cap)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (active) colors.primary else colors.secondary),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = cap.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (active) "已就绪" else "未就绪",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondary,
                    )
                }
            }
            // 探测时间（N-UI-003 R06）：快照新鲜度语义不能丢。
            Text(
                text = "探测于 ${formatProbeTime(snapshot.probedAtEpochMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )
        }
    }
}

/**
 * 五档阶梯圆点（N-PRW-001）：离散档位不画连续进度 —— 与 [MonoCapabilityProgress]
 * 的 8 段能力条同理（档位是偏序派生，连续条会被读成「升级到 50%」）。
 * 已达档 primary、未达档 outlineVariant；contentDescription 只播报当前档，
 * 不播报百分比（§11 同源纪律）。
 */
@Composable
private fun TierLadderDots(tier: PrivilegeTier, modifier: Modifier = Modifier) {
    val currentIndex = TierCalculator.ladder.indexOf(tier)
    Row(
        modifier = modifier.semantics {
            contentDescription = "五档阶梯，当前 ${tier.label}"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TierCalculator.ladder.forEachIndexed { index, _ ->
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (index <= currentIndex) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

/**
 * 提权工作台卡（N-PRW-001）：设置 → 权限分区的爬升引导台，挂在归墟卡之后。
 *
 * 与首屏 [NexusEngineCard]（原权限管理卡）的分工（N-UI-003 R06 边界不动）：首屏
 * 只陈述五项系统授权现状（档位话术黑名单），档位阶梯 / 下一档缺失 / 已解锁
 * 工具计数这些「爬升可见」的展示**全部收在本卡**，不回流首屏 —— 首屏权限
 * 卡零改动，行组件 [CenterCapabilityRow] 复用（Shizuku 行按四态覆盖文案，
 * 覆盖参数带默认值，首屏调用零漂移）。
 *
 * 数据纪律：只消费 [WorkbenchState]（core:common 纯 JVM 派生态）与
 * [PrivilegeSnapshot]（ARC-011 单一事实源）；本卡零 Shizuku 直调（V3 红线），
 * 授权动作统一 [onOpenCapability]（app 壳 CapabilityGuideIntents 单点派发）；
 * 激活命令（T1）仅展示、用户自行执行（NexusStarter.adbCommand 同语义）。
 */
@Composable
fun PrivilegeWorkbenchCard(
    state: WorkbenchState,
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = privilegeCardTextColors()
    var expanded by remember { mutableStateOf(true) }
    var showSystemFacts by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // 头行：标题 + 展开 / 收起（默认展开 —— 工作台是目的页，不是路过页）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = if (expanded) "收起提权工作台" else "展开提权工作台") {
                    expanded = !expanded
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "提权工作台",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )
        }
        // 展开动效与 showSystemFacts 折叠区同款（abyssQuickTransition 同族：
        // fast 档显隐 + 布局展开，reduced motion 直切，零自写 tween）
        val revealEnter = if (rememberReducedMotion()) {
            EnterTransition.None
        } else {
            fadeIn(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
                expandVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>())
        }
        val revealExit = if (rememberReducedMotion()) {
            ExitTransition.None
        } else {
            fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
                shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>())
        }
        AnimatedVisibility(visible = expanded, enter = revealEnter, exit = revealExit) {
            Column {
                Spacer(Modifier.size(10.dp))
                // 当前档（档位语义只出现在设置分区工作台，N-UI-003 R06 首屏黑名单不破）
                Text(
                    text = "当前 ${state.tier.name} · ${state.tier.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
                val next = state.nextTier
                if (next == null) {
                    Text(
                        text = "已到最高档 · 设备策略动作见「设备管理器」页",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondary,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "下一档 ${next.name} · 还差 " +
                                state.nextTierMissing.joinToString("、") { it.label },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { state.nextTierMissing.firstOrNull()?.let(onOpenCapability) },
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = "去授权",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                // 阶梯 + 解锁计数（计数运行时计算，total 以 tools.size 为准，不采信 README 数字）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TierLadderDots(tier = state.tier)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = "已解锁 ${state.unlockedTools} / ${state.totalTools} 工具",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondary,
                    )
                }
                Spacer(Modifier.size(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.size(4.dp))
                // 能力明细：五项行与权限中心同序（固定序不重排，爬升视图稳定）
                val shizukuDetailOverride: String? = when (state.shizukuStep) {
                    WorkbenchShizukuStep.NOT_INSTALLED -> "未安装 · 先装官方或兼容变体"
                    WorkbenchShizukuStep.INSTALLED_NOT_RUNNING ->
                        snapshot.shizuku.installedVariants
                            .joinToString("/")
                            .takeIf { it.isNotEmpty() }
                            ?.let { "已装 $it · 服务未启动" }
                            ?: "已装变体 · 服务未启动"
                    WorkbenchShizukuStep.RUNNING_NOT_AUTHORIZED -> "服务已运行 · 待授权"
                    // T3 已授权：走既有派生（已开启 + ShizukuFacet 摘要行）
                    WorkbenchShizukuStep.AUTHORIZED -> null
                }
                val shizukuActionOverride: String? = when (state.shizukuStep) {
                    WorkbenchShizukuStep.NOT_INSTALLED -> "去安装"
                    WorkbenchShizukuStep.INSTALLED_NOT_RUNNING -> "去启动"
                    WorkbenchShizukuStep.RUNNING_NOT_AUTHORIZED -> "一键授权"
                    WorkbenchShizukuStep.AUTHORIZED -> null
                }
                CENTER_CAPABILITIES.forEachIndexed { index, cap ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(start = 32.dp, top = 2.dp, bottom = 2.dp),
                        )
                    }
                    if (cap == Capability.SHIZUKU_SHELL) {
                        CenterCapabilityRow(
                            cap = cap,
                            snapshot = snapshot,
                            onOpenCapability = onOpenCapability,
                            colors = colors,
                            detailOverride = shizukuDetailOverride,
                            actionLabelOverride = shizukuActionOverride,
                        )
                    } else {
                        CenterCapabilityRow(
                            cap = cap,
                            snapshot = snapshot,
                            onOpenCapability = onOpenCapability,
                            colors = colors,
                        )
                    }
                }
                // T1 激活命令（仅展示 · 用户自行执行；本 App 无 shell 身份，绝不代执行）
                if (state.shizukuStep == WorkbenchShizukuStep.INSTALLED_NOT_RUNNING) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "电脑 ADB 启动命令 · 仅展示自行执行",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondary,
                    )
                    Text(
                        text = SHIZUKU_ADB_START_COMMAND,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.size(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                // 系统事实折叠区（showSystemFacts 同款范式：只读事实，零操作按钮）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(onClickLabel = "系统事实") { showSystemFacts = !showSystemFacts }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "系统事实",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (showSystemFacts) "收起" else "展开",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondary,
                    )
                }
                AnimatedVisibility(visible = showSystemFacts, enter = revealEnter, exit = revealExit) {
                    Column {
                        SYSTEM_FACT_CAPABILITIES.forEach { cap ->
                            val active = snapshot.has(cap)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (active) colors.primary else colors.secondary),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = cap.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (active) "已就绪" else "未就绪",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.secondary,
                                )
                            }
                        }
                        // ShizukuFacet 只读事实（ARC-011 FR-005：禁止本地 id -u 推断身份）
                        val facet = snapshot.shizuku
                        Text(
                            text = "Sui Root 通道 " + if (facet.suiAvailable) "在位" else "不在位",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondary,
                        )
                        facet.variantHint?.let {
                            Text(
                                text = "变体 $it",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.secondary,
                            )
                        }
                        Text(
                            text = "探测于 ${formatProbeTime(snapshot.probedAtEpochMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondary,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                // 授权与回滚（诚实边界：未达 ULTRA 如实灰显说明，不摆点了没用的按钮）
                Text(
                    text = "授权与回滚 · 逐次确认 · 回滚票 · 撤销停用",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Text(
                    text = if (state.tier == PrivilegeTier.ABYSS_ULTRA) {
                        "设备策略动作已开放 · 见「设备管理器」页"
                    } else {
                        "设备策略动作 · 达 abyss-ultra 后开放"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                )
            }
        }
    }
}

/**
 * 功能页 / 门禁页的**一行中性提示**（替代各页私有棕色大卡）。
 *
 * 位置纪律：置于页面内容顶部、`SectionHeader` 之前，未授权才渲染；已授权
 * **什么都不渲染**（不打扰）。不做跳转按钮 —— 修复动作统一由「权限管理」
 * 承担，功能页只负责说明「这个页面的哪些动作被停用了」。
 */
@Composable
fun ShizukuGateNotice(
    running: Boolean,
    authorized: Boolean,
    modifier: Modifier = Modifier,
) {
    if (authorized) return
    val colors = privilegeCardTextColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PrivilegeStateBadge(
            text = if (running) "未授权" else "未运行",
            tone = ChipTone.NEUTRAL,
            colors = colors,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = if (running) {
                "需要 Shizuku 的操作已停用 · 到「仪表盘 · 归墟引擎」授权即可恢复"
            } else {
                "需要 Shizuku 的操作已停用 · 先启动 Shizuku，再到「仪表盘 · 归墟引擎」授权"
            },
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
        )
    }
}

/**
 * 探测时间格式化。`probedAtEpochMs == 0`（还没探测 / 老快照）显示「—」，
 * 不编造当前时间 —— 空态与「刚探测过」必须可区分。
 */
internal fun formatProbeTime(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(epochMs))
}
