package com.abyss.tools.core.designsystem.component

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.designsystem.theme.AbyssTabularNum
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

/** D-2：主按钮文案动态绑定 —— 仅当首缺项 = 无障碍时用草案原文，否则「去授权 · {能力}」。 */
private fun heroPrimaryLabel(target: Capability): String =
    if (target == Capability.ACCESSIBILITY) "立即开启无障碍" else "去授权 · ${target.label}"

/**
 * §7.1 下一档提示（真实语义出口，替代假进度）：「开启{X}后可升级{档位}」；
 * 已到顶显示「已是最高档」。
 */
internal fun nextTierHint(snapshot: PrivilegeSnapshot): String {
    val next = snapshot.toNextTier
    return when {
        next == null -> "已是最高档"
        next.second.isEmpty() -> "「${next.first.label}」条件已满足"
        else -> "开启${capabilityLabels(next.second)}后可升级${next.first.label}"
    }
}

/**
 * 权限中心 · 总览头卡（ARC-012 §7.1 重排）。
 *
 * 眉标 / 大标题「当前可用：{档位}」/ 已获得 n / 8 项能力 + 8 段能力条 /
 * 下一档提示 / 单屏唯一主操作按钮（白底黑字，Mono 档）。点卡面看档位说明 ——
 * 「距下一档」明细与「探测时间」保留在 [TierExplanationDialog] 内，首屏
 * 不堆叠（草案「降低信息密度」）。
 */
@Composable
fun PrivilegeHeroCard(
    snapshot: PrivilegeSnapshot,
    onExplain: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCapability: (Capability) -> Unit = {},
) {
    val tier = snapshot.tier
    val acquired = snapshot.capabilities.size
    val total = Capability.entries.size
    // D-2：主按钮动态绑定 guideTarget（缺失能力里引导优先级最高者）；
    // 已到顶（无缺失能力）→ MAXED 态，主按钮位降级为灰字「权限已就绪」。
    val target = snapshot.guideTarget()
    val colors = privilegeCardTextColors()
    Surface(
        onClick = onExplain,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = colors.primary,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "当前档位",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )
            Text(
                text = "当前可用：${tier.label}",
                // U1（M3E 改版 §4.2 Hero 标题行）：hero 档位名换 emphasized 档
                // （material3 1.5.0 内置 15 档 emphasized，官方 token 派生；
                // 显式 Bold 保留，覆盖派生值以防回退）。
                style = MaterialTheme.typography.headlineSmallEmphasized,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "已获得 $acquired / $total 项能力",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$acquired/$total",
                    style = AbyssTabularNum,
                    color = colors.primary,
                )
            }
            MonoCapabilityProgress(acquired = acquired, total = total)
            Text(
                text = nextTierHint(snapshot),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
            )
            if (target != null) {
                // 单屏唯一高对比主操作（§7.1）：48dp 全宽实心按钮。
                // 生效态断言由 onResume 重探承担（verify）+ 未生效仍回到本态
                // （rollback = 引导仍在），按钮统一走 onOpenCapability →
                // CapabilityGuideIntents.open()，Composable 零 Shizuku 直调。
                Button(
                    onClick = { onOpenCapability(target) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = heroPrimaryLabel(target),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                // MAXED（§7.1 状态机）：主按钮替换为灰字「权限已就绪」
                Text(
                    text = "权限已就绪",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.secondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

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

/**
 * 权限中心 · 五类系统授权卡片（ARC-012 §7.2 重排）。
 *
 * 行结构：「[状态图标 24dp] [名称] [说明 单行省略] [操作区]」；整行与右侧
 * 按钮共用同一 [onOpenCapability]，行合并为一个可聚焦节点（TalkBack 播报
 * 「名称，状态，说明，双击去开启」），触控区 ≥ 48dp。
 *
 * 按 D-3：未开启 = 1dp 灰描边「去开启」；异常 = 白描边「重新授权」；
 * 已开启 = 无按钮，右侧灰字「已开启」—— 白底实心块仅 Hero 主按钮一处。
 * 不做刷新按钮：快照由外壳在回到前台时重探，卡面只如实呈现当前快照。
 */
@Composable
fun PermissionCenterCard(
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = privilegeCardTextColors()
    var showSystemFacts by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "权限中心",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${CENTER_CAPABILITIES.size} 项",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )
        }
        Spacer(Modifier.size(4.dp))
        // §7.2：状态权重二次排序（未开启 > 异常 > 已开启，引导优先），
        // 同权重时保持 CENTER_CAPABILITIES 既有顺序（授权频率从高到低）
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
        // ── 系统信息折叠区（§7.2）：系统事实 / 交叉验证项，只读无按钮 ──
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
        if (showSystemFacts) {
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
        }
    }
}

/** §7.2 行结构：状态图标 + 名称 + 单行说明 + 操作区（整行一个可聚焦节点）。 */
@Composable
private fun CenterCapabilityRow(
    cap: Capability,
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    colors: PrivilegeCardTextColors,
) {
    // Dhizuku 设备所有者与设备管理员在档位模型里同属「设备管理」组（ARC-011）：
    // 只列 DEVICE_ADMIN_ACTIVE 时，Dhizuku 用户不该被显示成「未开启」。
    val viaDhizuku = cap == Capability.DEVICE_ADMIN_ACTIVE &&
        !snapshot.has(cap) && snapshot.has(Capability.DHIZUKU_ACTIVE)
    val granted = snapshot.has(cap) || viaDhizuku
    val reason = snapshot.reasons[cap]
    val settingsName = systemSettingsName(cap)
    val detail = reason ?: when {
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
        // 状态图标通道（§7.2 / §4.3）：已开启 = 白色对勾，未开启 = 空心圆
        Icon(
            imageVector = if (granted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (granted) colors.primary else colors.secondary,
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
            val error = reason != null
            OutlinedButton(
                onClick = { onOpenCapability(cap) },
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (error) colors.primary else colors.secondary,
                ),
                border = BorderStroke(
                    1.dp,
                    if (error) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Text(
                    text = if (error) "重新授权" else "去开启",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else {
            Text(
                text = "已开启",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )
        }
    }
}

/**
 * 功能页 / 门禁页的**一行中性提示**（替代各页私有棕色大卡）。
 *
 * 位置纪律：置于页面内容顶部、`SectionHeader` 之前，未授权才渲染；已授权
 * **什么都不渲染**（不打扰）。不做跳转按钮 —— 修复动作统一由「权限中心」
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
                "需要 Shizuku 的操作已停用 · 到「仪表盘 · 权限中心」授权即可恢复"
            } else {
                "需要 Shizuku 的操作已停用 · 先启动 Shizuku，再到「仪表盘 · 权限中心」授权"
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
