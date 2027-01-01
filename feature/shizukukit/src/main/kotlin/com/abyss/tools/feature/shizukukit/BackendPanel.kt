package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip

/**
 * U10 · 权限中心后端分区（N-RTB-001 FR-016/017 P4 部分）。
 *
 * 展示纪律（任务书 §九）：
 *  - 后端类型 / 存在性 / 可用性 / 身份验证状态 / 六级裁决 / 会话记录——
 *    **全部消费核心层正式裁决结果**（宿主传入值类型 state，本组件零推断、
 *    零直连后端——I-12 门禁守卫）；
 *  - UNKNOWN / UNSUPPORTED / DENIED / UNTESTED 如实展示，不为显示更高
 *    权限而隐藏；
 *  - 用户授权确认对话框：展示操作内容 + 风险说明（引擎不代答）；
 *  - 双轨分离：ROOT_SU 不展示为「临时 Root」；研究分区只读无执行按钮。
 */
@Composable
fun BackendPanel(
    state: BackendPanelState,
    onRunIdentityProbe: () -> Unit,
    onAnswerConfirmation: (Boolean) -> Unit,
    /** P11-E：钉选管理的用户显式动作（「切换到 X」只能是用户点击——宿主映射到控制器）。 */
    onPinAction: (PinAction) -> Unit = {},
) {
    KitCard {
        KitCardTitle("权限后端")
        Spacer(Modifier.size(8.dp))

        // ── Track A · 既有 Root 接入 ─────────────────────────────────
        Text(
            text = "Track A · 既有 Root 接入（ROOT_SU）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp))
        val root = state.rootBackend
        if (root == null) {
            Text(
                text = "后端未装配（启动中）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "su 环境",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = root.suSummary,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (root.families.isNotEmpty()) {
                Text(
                    text = "管理器：${root.families.joinToString(" / ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "可用性",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LabeledStatusChip(
                    text = root.statusText,
                    tone = if (root.available) ChipTone.OK else ChipTone.NEUTRAL,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "最近身份等级",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = state.lastElevation ?: "未验证",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "执行相位：${state.enginePhase}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(6.dp))
            OutlinedButton(onClick = onRunIdentityProbe, enabled = root.available) {
                Text("验证 Root 身份（只读）")
            }
            state.identityHint?.let {
                Spacer(Modifier.size(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.size(10.dp))

        // ── P11-B · 后端总览（五层状态 · 只读——D2-1）───────────────────
        // 展示纪律：S1~S3 通道事实 / S4 身份事实 / S5 操作事实逐行真值；
        // 「该操作可用」只信 S5（六轴矩阵）——任何单层不越级宣称；
        // 无单布尔宣称执行能力的残留；不可用原因 = 首个失败层人话。
        // OPEN-1 说明：本分区为只读数据展示（P11-A 架构规格 §3.7「后端总览」
        // 分区的五层状态部分）；钉选管理与结果卡在下方 P11-E 分区（交互形态经 DL-024 授权）。
        Text(
            text = "后端总览（五层状态 · 只读）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(BackendPanelTags.SECTION_OVERVIEW),
        )
        Spacer(Modifier.size(4.dp))
        if (state.overviews.isEmpty()) {
            Text(
                text = "（总览装配中）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            for (o in state.overviews) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${o.displayName}（${o.trackLabel}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(BackendPanelTags.overviewRow(o.backendId)),
                    )
                    LabeledStatusChip(
                        text = o.statusText,
                        tone = if (o.backendId == "root-su" && o.statusText == "可用") ChipTone.OK else ChipTone.NEUTRAL,
                        modifier = Modifier.testTag(BackendPanelTags.overviewStatus(o.backendId)),
                    )
                }
                for (line in o.layerLines) {
                    Text(
                        text = "· $line",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for (line in o.s5Lines) {
                    Text(
                        text = "· S5 $line",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                o.unavailableReason?.let {
                    Text(
                        text = "· 不可用原因：$it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                o.honestyNote?.let {
                    // keep-text: 诚实边界声明（登记/视图/未接线状态——安全边界信息）
                    Text(
                        text = "· 边界：$it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(4.dp))
            }
        }
        // P11-F 后续（F-POST-01）：审计存储健康——轮转失败时如实呈现（行不丢、不删数据、自动重试）
        state.auditStorageNote?.let {
            Spacer(Modifier.size(2.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(BackendPanelTags.AUDIT_STORAGE_NOTE),
            )
        }

        Spacer(Modifier.size(10.dp))

        // ── P11-E · 通道钉选（钉选管理——本地持久化；不静默切换）──────────
        // 展示纪律：每操作给出当前生效选择 + 全部已注册通道的资格真值；点击通道 = 用户显式动作；
        // 钉选一个当前不可用的通道是允许的，但如实标注原因（调度时如实失败并提示换选）。
        Text(
            text = "通道钉选（按操作）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(BackendPanelTags.SECTION_PINS),
        )
        Spacer(Modifier.size(4.dp))
        if (state.pins.isEmpty()) {
            Text(
                text = "（钉选状态装配中）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (pin in state.pins) {
            Text(
                text = "${pin.operationTitle}：${DispatchTraceTexts.pinSummary(pin)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(BackendPanelTags.pinSummary(pin.operationId)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (option in pin.options) {
                    val label = DispatchTraceTexts.optionLabel(option)
                    TextButton(
                        onClick = { onPinAction(PinAction.PinBackend(pin.operationId, option.backendId)) },
                        modifier = Modifier.testTag(BackendPanelTags.pinOption(pin.operationId, option.backendId)),
                    ) { Text(label) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = { onPinAction(PinAction.UseAuto(pin.operationId)) },
                    modifier = Modifier.testTag(BackendPanelTags.pinAuto(pin.operationId)),
                ) { Text("改为自动选择") }
                if (pin.operationOverride) {
                    TextButton(
                        onClick = { onPinAction(PinAction.ResetToDefault(pin.operationId)) },
                        modifier = Modifier.testTag(BackendPanelTags.pinReset(pin.operationId)),
                    ) { Text("恢复默认") }
                }
            }
            Spacer(Modifier.size(4.dp))
        }

        Spacer(Modifier.size(10.dp))

        // ── P11-E · 本次调度结果 + 调度记录（回退可见性 / 诚实结果）──────────
        // 展示纪律：「本次由 X 通道执行（自动回退自 Y，原因 Z）」——自动行为不隐藏；
        // 已发出·结果未知 / 部分执行如实展示并提示手动核验；终态审计未落账必须可见。
        Text(
            text = "调度结果",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(BackendPanelTags.SECTION_DISPATCH),
        )
        Spacer(Modifier.size(4.dp))
        val last = state.lastDispatch
        if (last == null) {
            Text(
                text = "（尚未经调度器执行过操作）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(BackendPanelTags.DISPATCH_EMPTY),
            )
        } else {
            Text(
                text = DispatchTraceTexts.headline(last),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(BackendPanelTags.DISPATCH_HEADLINE),
            )
            DispatchTraceTexts.fallbackNotes(last).forEachIndexed { index, note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag(BackendPanelTags.dispatchFallback(index)),
                )
            }
            DispatchTraceTexts.detailLines(last).forEachIndexed { index, line ->
                Text(
                    text = "· $line",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(BackendPanelTags.dispatchDetail(index)),
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        if (state.dispatchHistory.isNotEmpty()) {
            Text(
                text = "近期调度记录",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(BackendPanelTags.SECTION_HISTORY),
            )
            state.dispatchHistory.forEachIndexed { index, h ->
                Text(
                    text = "· ${DispatchTraceTexts.historyLine(h, formatDispatchTime(h.endedAtEpochMs))}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(BackendPanelTags.dispatchHistory(index)),
                )
            }
        }

        // ── Track B · 研究登记（只读，无执行入口——A-003）──────────────
        Text(
            text = "Track B · 临时提权研究（登记态 · 只读）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(BackendPanelTags.SECTION_RESEARCH),
        )
        Spacer(Modifier.size(4.dp))
        if (state.researchBackends.isEmpty()) {
            Text(
                text = "（无登记路线）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.researchBackends.forEachIndexed { index, r ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = r.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(BackendPanelTags.researchRow(index)),
                    )
                    LabeledStatusChip(text = r.verificationText, tone = ChipTone.NEUTRAL)
                }
            }
            // keep-text: 免责声明（研究轨道不可执行的边界声明——安全边界信息）
            Text(
                text = "四关准入（公开来源/许可证/安全审查/真机验证）全部未过——不可执行、不可集成。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.size(10.dp))

        // ── 执行会话记录 ─────────────────────────────────────────────
        Text(
            text = "执行会话",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp))
        if (state.sessions.isEmpty()) {
            Text(
                text = "（暂无会话记录）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            for (s in state.sessions) {
                Text(
                    text = "· ${s.summary}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    // ── 用户授权确认对话框（引擎不代答——确认后才开始执行）────────────────
    state.pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { onAnswerConfirmation(false) },
            title = { Text(pending.operationTitle) },
            text = {
                Column {
                    Text(pending.riskNote)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "后端：${pending.backendName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // keep-text: 高危确认（su 授权弹窗前的执行内容边界声明）
                    Text(
                        text = "确认后将以 su 请求授权；执行内容仅为上列只读命令。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onAnswerConfirmation(true) }) { Text("确认执行") }
            },
            dismissButton = {
                TextButton(onClick = { onAnswerConfirmation(false) }) { Text("取消") }
            },
        )
    }
}

/**
 * P11-F：权限后端分区的稳定资源 ID（UI 自动化测试按 ID 定位节点——不依赖展示文案，文案随产品调整时测试不碎）。
 * 按操作 / 后端 / 序号派生，保证同一节点在全树内唯一。
 */
object BackendPanelTags {
    const val SECTION_PINS = "backend-section-pins"
    const val SECTION_DISPATCH = "backend-section-dispatch"
    const val SECTION_HISTORY = "backend-section-history"
    const val SECTION_OVERVIEW = "backend-section-overview"
    const val SECTION_RESEARCH = "backend-section-research"
    const val AUDIT_STORAGE_NOTE = "backend-audit-storage-note"
    const val DISPATCH_EMPTY = "backend-dispatch-empty"
    const val DISPATCH_HEADLINE = "backend-dispatch-headline"
    fun dispatchFallback(index: Int) = "backend-dispatch-fallback-$index"
    fun dispatchDetail(index: Int) = "backend-dispatch-detail-$index"
    fun dispatchHistory(index: Int) = "backend-dispatch-history-$index"
    fun pinSummary(operationId: String) = "backend-pin-summary-$operationId"
    fun pinOption(operationId: String, backendId: String) = "backend-pin-option-$operationId-$backendId"
    fun pinAuto(operationId: String) = "backend-pin-auto-$operationId"
    fun pinReset(operationId: String) = "backend-pin-reset-$operationId"
    /** P11-F 后续（F-POST-04）：后端总览逐后端行（名称文本节点，值为「显示名（轨道）」）。 */
    fun overviewRow(backendId: String) = "backend-overview-$backendId"
    /** 后端总览逐后端行的状态徽章。 */
    fun overviewStatus(backendId: String) = "backend-overview-status-$backendId"
    /** Track B 研究分区逐行（注册序索引——研究登记无稳定后端标识，以序号定位）。 */
    fun researchRow(index: Int) = "backend-research-$index"
}

/** 后端分区值类型 state（宿主构造——feature 零后端直连，I-12）。 */
data class BackendPanelState(
    val rootBackend: RootBackendInfo?,
    val researchBackends: List<ResearchBackendInfo>,
    val enginePhase: String,
    val lastElevation: String?,
    val identityHint: String?,
    val sessions: List<SessionRow>,
    val pendingConfirmation: PendingConfirmation?,
    /** P11-B：全后端五层总览（只读——S1~S4 逐行 + S5 逐操作；一屏可见全部后端真实状态）。 */
    val overviews: List<BackendOverviewInfo> = emptyList(),
    /** P11-F 后续（F-POST-01）：审计存储健康提示（轮转失败时非空——行不丢、不删数据、自动重试）。 */
    val auditStorageNote: String? = null,
    /** P11-E：按操作的钉选状态与可选通道（钉选管理——值类型镜像）。 */
    val pins: List<OperationPinInfo> = emptyList(),
    /** P11-E：最近一次调度的轨迹（结果卡：本次由谁执行 / 是否回退 / 原因 / 可否重试 / 审计是否落账）。 */
    val lastDispatch: DispatchTraceInfo? = null,
    /** P11-E：近期调度记录（最新在前；含未知 / 部分状态——诚实结果可见）。 */
    val dispatchHistory: List<DispatchTraceInfo> = emptyList(),
)

/** P11-E：某操作的一个可选通道及其当前资格（零推断——资格来自六轴矩阵）。 */
data class PinOptionInfo(
    val backendId: String,
    val displayName: String,
    /** 当前对该操作六轴是否全过。 */
    val eligible: Boolean,
    /** 不合格时的首个失败轴人话（合格为 null）。 */
    val rejectionReason: String?,
)

/** P11-E：某操作的钉选状态。 */
data class OperationPinInfo(
    val operationId: String,
    val operationTitle: String,
    /** 生效选择的人话：「已钉选 X」/「自动选择」。 */
    val effectiveChoiceText: String,
    /** true = 该操作单独钉选；false = 跟随全局默认。 */
    val operationOverride: Boolean,
    val options: List<PinOptionInfo>,
)

/** P11-F：一条回退记录的值类型（来源 / 去向后端标识原样；cause = 核心层失败类型枚举名；decision = 回退决策类型名）。 */
data class FallbackInfo(
    val fromBackendId: String?,
    val toBackendId: String?,
    val cause: String,
    val decision: String,
)

/** P11-E：一次调度的轨迹镜像（全部字段直译自核心层，零推断）。 */
data class DispatchTraceInfo(
    val operationId: String,
    /** 操作人话（来自目录 displayName——结果卡标明是哪次操作）。 */
    val operationTitle: String,
    val outcome: String,
    val selectedBackendId: String?,
    val selectionReason: String?,
    /** 被淘汰候选：(backendId, 人话原因)。 */
    val rejectedCandidates: List<Pair<String, String>>,
    /** 实际发生的回退记录（结构化字段，按发生顺序；文案由 [DispatchTraceTexts] 直译——不解析字符串）。 */
    val fallbacks: List<FallbackInfo>,
    val executionRequestSent: Boolean,
    val sideEffects: String,
    val retryAllowed: Boolean,
    val failureKind: String?,
    val humanDetail: String,
    val auditDurable: Boolean,
    val endedAtEpochMs: Long,
)

data class RootBackendInfo(
    val suSummary: String,
    val families: List<String>,
    val statusText: String,
    val available: Boolean,
)

data class ResearchBackendInfo(
    val displayName: String,
    val verificationText: String,
)

/** P11-B 后端总览行（值类型镜像——五层状态直译，零推断）。 */
data class BackendOverviewInfo(
    val backendId: String,
    val displayName: String,
    val trackLabel: String,
    val statusText: String,
    /** S1~S4 逐行人话（通道存在 / 就绪 / 已授权 / 已断言）。 */
    val layerLines: List<String>,
    /** S5 逐操作行（六轴矩阵判定——「该操作可用」唯一可信来源）。 */
    val s5Lines: List<String>,
    val unavailableReason: String?,
    val honestyNote: String?,
)

data class SessionRow(val summary: String)

data class PendingConfirmation(
    val operationTitle: String,
    val riskNote: String,
    val backendName: String,
)

/** P11-E：调度记录时间（本地时区，分钟精度；纯展示）。 */
internal fun formatDispatchTime(epochMs: Long): String {
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(java.util.Date(epochMs))
}
