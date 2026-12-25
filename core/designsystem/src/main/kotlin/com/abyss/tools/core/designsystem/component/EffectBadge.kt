package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CropDin
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TripOrigin
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme

/**
 * 生效态徽章（SHL-009 落地，U2 升级为四通道冗余 —— M3E 改版 D-2 / §4.1；
 * N-DSG-002 扩六态，对齐 core:common 的 EffectVerdict 五类判定 + 既有
 * EffectState.ProfileOnly）：
 *  - [EffectBadgeTone.APPLIED]              决定性证据齐全（唯一主色态）
 *  - [EffectBadgeTone.REVERTED]             系统未接受，已自动回滚
 *  - [EffectBadgeTone.BLOCKED]              下发层失败（Shizuku 未就绪 / 被拒）
 *  - [EffectBadgeTone.PROFILE_ONLY]         仅产出档案，无消费方（非成功非失败）
 *  - [EffectBadgeTone.UNVERIFIED]           命令成功但缺决定性证据
 *  - [EffectBadgeTone.CONFIG_WRITTEN_ONLY]  仅配置读回自洽，消费方未验证
 *
 * D-2 四通道冗余（无障碍硬要求：色觉 / 灰度 / TalkBack 下均能区分）：
 *  1. **颜色 role**：APPLIED→primaryContainer / REVERTED→errorContainer /
 *     BLOCKED→surfaceContainerHigh / PROFILE_ONLY→surfaceContainerLow /
 *     UNVERIFIED→secondaryContainer / CONFIG_WRITTEN_ONLY→surfaceContainerHighest；
 *  2. **图标**：check_circle / undo / trip_origin / crop_din / info / save；
 *  3. **形状**：APPLIED→corner-full（胶囊）/ REVERTED→corner-small（偏方，
 *     制造 shape tension）/ 其余按阶梯分层；
 *  4. **文案**：状态词 + 诚实标注 + contentDescription 完整语义。
 *
 * PROFILE_ONLY / UNVERIFIED / CONFIG_WRITTEN_ONLY 永不使用主色或绿色 ——
 * 三者都不是「成功」；UNVERIFIED 用 secondaryContainer 承担中性提示，
 * 避免「命令成功」被读成「系统接受」。
 *
 * 纯展示组件（非交互）：状态语义来自 core:shell 的 EffectState，由功能层
 * 映射为本枚举 —— designsystem 不依赖 core:shell（分层纪律），签名只收
 * 纯字符串，任何模块可直接复用。容器色在 tone 切换时以 defaultEffectsSpec
 * 渐变过渡（reduced motion 时直切；§4.1 动效列的轻过冲属页面级编排 §7，
 * 本组件不内嵌 scale 动画以保持纯展示语义）。
 */
enum class EffectBadgeTone(val label: String) {
    APPLIED("读回一致"),
    REVERTED("已回滚"),
    BLOCKED("被拦截"),
    PROFILE_ONLY("仅档案"),
    UNVERIFIED("未验证"),
    CONFIG_WRITTEN_ONLY("仅配置"),
}

/** 六态 → 容器色（颜色 role 通道，§4.1 表 + N-DSG-002 两态扩展）。 */
@Composable
private fun EffectBadgeTone.containerColor(): Color = when (this) {
    EffectBadgeTone.APPLIED -> MaterialTheme.colorScheme.primaryContainer
    EffectBadgeTone.REVERTED -> MaterialTheme.colorScheme.errorContainer
    EffectBadgeTone.BLOCKED -> MaterialTheme.colorScheme.surfaceContainerHigh
    EffectBadgeTone.PROFILE_ONLY -> MaterialTheme.colorScheme.surfaceContainerLow
    EffectBadgeTone.UNVERIFIED -> MaterialTheme.colorScheme.secondaryContainer
    EffectBadgeTone.CONFIG_WRITTEN_ONLY -> MaterialTheme.colorScheme.surfaceContainerHighest
}

/** 六态 → 内容色（图标与状态词共用）。 */
@Composable
private fun EffectBadgeTone.contentColor(): Color = when (this) {
    EffectBadgeTone.APPLIED -> MaterialTheme.colorScheme.onPrimaryContainer
    EffectBadgeTone.REVERTED -> MaterialTheme.colorScheme.onErrorContainer
    EffectBadgeTone.BLOCKED -> MaterialTheme.colorScheme.onSurface
    EffectBadgeTone.PROFILE_ONLY -> MaterialTheme.colorScheme.onSurfaceVariant
    EffectBadgeTone.UNVERIFIED -> MaterialTheme.colorScheme.onSecondaryContainer
    EffectBadgeTone.CONFIG_WRITTEN_ONLY -> MaterialTheme.colorScheme.onSurface
}

/**
 * 六态 → 图标（图标通道，灰度下仍可区分；N-DSG-002 两态取轮廓差异
 * 明显的 info / save，不用对勾类图标）。
 *
 * ARC-012 §4.5：Mono 四态收敛为「对勾 / 回退箭头 / 空心圆 / 虚线框」
 * —— BLOCKED 从锁改空心圆（与权限中心未开启图标同语义），
 * PROFILE_ONLY 改空框（仅档案 ≠ 成功 ≠ 失败，中性容器 + 空框）。
 *
 * public 单一事实源：概览行等聚合视图经此消费同一套图标语义，
 * feature 模块不必为四态图标引 material-icons-extended（仓库图标
 * 纪律：业务模块只用 icons-core，extended 集中在 designsystem）。
 */
fun EffectBadgeTone.badgeIcon(): ImageVector = when (this) {
    EffectBadgeTone.APPLIED -> Icons.Rounded.CheckCircle
    EffectBadgeTone.REVERTED -> Icons.Rounded.Undo
    EffectBadgeTone.BLOCKED -> Icons.Rounded.TripOrigin
    EffectBadgeTone.PROFILE_ONLY -> Icons.Rounded.CropDin
    EffectBadgeTone.UNVERIFIED -> Icons.Rounded.Info
    EffectBadgeTone.CONFIG_WRITTEN_ONLY -> Icons.Rounded.Save
}

/** 四态 → 形状（形状通道：Reverted 偏方制造 M3E shape tension；APPLIED
 *  胶囊 = corner-full 语义 —— shapes.full 属性在 1.5.0 带实验性注解，
 *  直接取其语义实现 CircleShape（FR-004 不为标准形状引 OptIn）；
 *  §15 赛博直角：HUD 作用域内四态一律切角（cutSmall 6dp）—— APPLIED
 *  胶囊与直角化后的兄弟档位统一为切角语汇，圆角在开启态零残留）。 */
@Composable
private fun EffectBadgeTone.badgeShape(): Shape =
    if (LocalHudTheme.current != null) HudShapes.cutSmallShape() else when (this) {
        EffectBadgeTone.APPLIED -> CircleShape
        EffectBadgeTone.REVERTED -> MaterialTheme.shapes.small
        EffectBadgeTone.BLOCKED -> MaterialTheme.shapes.medium
        EffectBadgeTone.PROFILE_ONLY -> MaterialTheme.shapes.medium
        EffectBadgeTone.UNVERIFIED -> MaterialTheme.shapes.largeIncreased
        EffectBadgeTone.CONFIG_WRITTEN_ONLY -> MaterialTheme.shapes.large
    }

/**
 * 生效态徽章：状态词 + 诚实标注一行（如「读回一致 · 全局真实生效 · 怕 ROM
 * 回写」）。[verifiedAtText] 传入时附读回时刻（「读回一致 · 16:20:05」）。
 */
@Composable
fun EffectBadge(
    tone: EffectBadgeTone,
    honestLabel: String,
    modifier: Modifier = Modifier,
    verifiedAtText: String? = null,
) {
    val stateText = if (verifiedAtText != null) "${tone.label} · $verifiedAtText" else tone.label
    // 颜色通道走 role；tone 切换以 effects spec 渐变（不过冲），reduced
    // motion 时 animateColorAsState 自动直切（motionScheme.standard 供给）
    val container by animateColorAsState(
        targetValue = tone.containerColor(),
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>(),
        label = "effect_badge_container",
    )
    val content by animateColorAsState(
        targetValue = tone.contentColor(),
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>(),
        label = "effect_badge_content",
    )
    Surface(
        color = container,
        contentColor = content,
        shape = tone.badgeShape(),
        modifier = modifier
            .semantics(mergeDescendants = true) { contentDescription = "$stateText，$honestLabel" },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = tone.badgeIcon(),
                contentDescription = null, // 语义已由外层 contentDescription 整体朗读
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = stateText,
                // U1（M3E 改版 §4.2 状态徽章行）：状态词换 emphasized 档 ——
                // material3 1.5.0 Typography 内置 15 档 emphasized（官方 token
                // 派生）；显式 SemiBold 保留以稳定覆盖派生值（回退安全）。
                style = MaterialTheme.typography.labelSmallEmphasized,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = honestLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
