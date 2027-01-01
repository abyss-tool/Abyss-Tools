package com.abyss.tools.feature.shizukukit

/**
 * P11-E · 调度结果 / 钉选状态的人话装配（纯函数——可单测；零推断：全部文案由 [DispatchTraceInfo] /
 * [OperationPinInfo] 的字段直译，不替核心层做任何判断）。
 *
 * 展示纪律（P11-0 调度与回退规则）：
 *  - 回退发生时明示「本次由 X 通道执行（自动回退自 Y，原因 Z）」——自动行为对用户可见，不隐藏；
 *  - 已发出但结果未知 / 部分执行：如实展示，并提示须手动核验；
 *  - 不可重试的结果如实标注；终态审计未落账必须可见；
 *  - 钉选不可用的通道如实标注原因（不静默改用其它通道）。
 */
object DispatchTraceTexts {

    /** 结果类别人话（核心层 kindName 直译表；未知类别原样展示，不猜测）。 */
    fun outcomeLabel(kind: String): String = when (kind) {
        "Success" -> "成功"
        "UserDenied" -> "用户拒绝"
        "NotAuthorized" -> "未授权"
        "EligibilityInsufficient" -> "资格不足"
        "NotSupported" -> "不支持"
        "CapabilityInsufficient" -> "能力不足"
        "CompatibilityIndeterminate" -> "兼容性无法判定"
        "BackendNotInitialized" -> "后端未初始化"
        "ChannelDisconnected" -> "通道断开"
        "TimedOut" -> "执行超时"
        "Cancelled" -> "已取消"
        "ExecutionFailed" -> "执行失败"
        "PartialExecution" -> "部分执行"
        "ExecutionStateUnknown" -> "执行状态未知"
        "FallbackRejected" -> "回退被拒绝"
        "Busy" -> "同操作在途（重复请求被拒）"
        "AuditUnavailable" -> "审计不可写（已拒绝执行）"
        else -> kind
    }

    /** 结果卡标题（标明操作）：成功 = 「<操作>：本次由 X 通道执行」；其余 = 「<操作>：本次未完成——<类别>」。 */
    fun headline(t: DispatchTraceInfo): String = when {
        // keep-text: 结果反馈——结果卡标题须标明操作与执行通道（P11-0 回退可见性）
        t.outcome == "Success" && t.selectedBackendId != null -> "${t.operationTitle}：本次由 ${t.selectedBackendId} 通道执行"
        t.outcome == "Success" -> "${t.operationTitle}：本次执行成功"
        // keep-text: 结果反馈——结果卡标题须标明操作与未完成类别
        else -> "${t.operationTitle}：本次未完成——${outcomeLabel(t.outcome)}"
    }

    /** 回退说明（仅在实际发生回退时非空）：逐条「自动回退：…」。 */
    fun fallbackNotes(t: DispatchTraceInfo): List<String> = t.fallbacks.map { "自动回退：${fallbackText(it)}" }

    /**
     * P11-F：回退说明由**结构化字段**直译——来源 / 去向后端标识原样呈现，只有失败类型枚举名译为人话。
     * 此前是对核心层拼好的字符串做正则替换（与核心层字符串格式耦合：后端标识里若恰好含「（TIMEOUT）」也会被误译）。
     */
    fun fallbackText(f: FallbackInfo): String {
        val action = if (f.toBackendId == null) "在 ${f.fromBackendId} 重试" else "由 ${f.fromBackendId} 切换到 ${f.toBackendId}"
        return "$action（${failureLabel(f.cause)}）"
    }

    /** 结果卡正文行（是否发出 / 副作用 / 可否重试 / 审计落账 / 淘汰原因 / 人话）。 */
    fun detailLines(t: DispatchTraceInfo): List<String> = buildList {
        add(if (t.executionRequestSent) "执行请求：已发出" else "执行请求：未发出")
        add("副作用：${sideEffectLabel(t.sideEffects)}")
        add(if (t.retryAllowed) "可重试：是" else "可重试：否（请按提示手动核验后再操作）")
        if (!t.auditDurable) add("审计：本次终态审计未落账（结果已如实返回，记录缺失）")
        t.selectionReason?.let { add("选择理由：$it") }
        t.rejectedCandidates.forEach { (backend, reason) -> add("其它通道 $backend 不可用：$reason") }
        t.failureKind?.let { add("失败类型：${failureLabel(it)}") }
        // 说明文字原样呈现：「审计未落账」由 auditDurable 单独承载，同义后缀已在应用层按唯一事实源常量剥离
        val detail = t.humanDetail
        if (detail.isNotBlank() && detail != "成功") add("说明：$detail")
    }

    /** 失败类型人话（核心层 FailureClass 枚举名直译表；未知原样展示）。 */
    fun failureLabel(kind: String): String = when (kind) {
        "NOT_AUTHORIZED" -> "未授权"
        "USER_DENIED" -> "用户拒绝"
        "BUSY" -> "同操作在途"
        "NOT_SUPPORTED" -> "不支持"
        "DEVICE_INCOMPATIBLE" -> "设备不兼容"
        "UNAVAILABLE" -> "通道不可用"
        "TIMEOUT" -> "超时"
        "IDENTITY_MISMATCH" -> "身份不匹配"
        "PAYLOAD_INVALID" -> "载荷不合法"
        "EXECUTION_FAILED" -> "执行失败"
        "CHANNEL_ERROR" -> "通道错误"
        "CANCELLED" -> "已取消"
        "PARTIAL" -> "部分执行"
        "UNKNOWN_STATE" -> "结果未知"
        else -> kind
    }

    /** 调度记录单行（最新在前列表）。[timeText] 为宿主已格式化的时间。 */
    fun historyLine(t: DispatchTraceInfo, timeText: String): String =
        "$timeText · ${t.operationTitle} · ${outcomeLabel(t.outcome)}" +
            (t.selectedBackendId?.let { " · $it" } ?: "")

    /** 钉选状态摘要：「已钉选 root-su（本操作单独设置）」/「自动选择（跟随全局默认）」。 */
    fun pinSummary(p: OperationPinInfo): String =
        "${p.effectiveChoiceText}" + if (p.operationOverride) "（本操作单独设置）" else "（跟随全局默认）"

    /** 可选通道按钮文案：合格的直接展示；不合格的如实附首个失败原因。 */
    fun optionLabel(o: PinOptionInfo): String =
        if (o.eligible) "${o.displayName} · 当前可用" else "${o.displayName} · 当前不可用：${o.rejectionReason ?: "原因未知"}"

    /** 副作用三态人话。 */
    fun sideEffectLabel(sideEffects: String): String = when (sideEffects) {
        "NONE" -> "无"
        "POSSIBLE" -> "可能产生"
        "UNKNOWN" -> "未知（执行请求已发出但结果未取得）"
        else -> sideEffects
    }
}

/** P11-E：钉选管理里的用户显式动作（只能由用户点击触发；宿主映射到控制器调用）。 */
sealed interface PinAction {
    /** 钉选某通道（即使它当前不可用——调度器会如实失败并提示换选，不静默切换）。 */
    data class PinBackend(val operationId: String, val backendId: String) : PinAction

    /** 该操作改为自动选择。 */
    data class UseAuto(val operationId: String) : PinAction

    /** 清除本操作的单独设置，回落全局默认。 */
    data class ResetToDefault(val operationId: String) : PinAction
}
