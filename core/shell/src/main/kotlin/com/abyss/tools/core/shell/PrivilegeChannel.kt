package com.abyss.tools.core.shell

/**
 * 统一特权通道：把「Shizuku 状态」与「归墟常驻服务能否执行命令」折成一份界面可用的
 * 有效状态（ADR-025）。
 *
 * 为什么要有它：界面门禁（各功能页的 `ShizukuInlineWarn`、仪表盘徽章、引导页）只认
 * `ShizukuStatus.Running.authorized`。归墟常驻服务已经能执行命令时，这些页面仍按
 * Shizuku 自己的状态显示「Shizuku 未运行」—— 内置特权明明就绪，用户却被告知不可用。
 * 与其逐页改判定，不如在唯一桥接点（app 的 `rememberShizukuStatus`）折一次：归墟能执行
 * 命令 → 有效状态即「已授权」，再用 [ShizukuStatus.Running.provider] 说明是谁提供的，
 * 文案按实际通道说话。
 *
 * 纪律：
 *  - 「归墟就绪」的口径与取权门面一致（相位 Ready + Binder 存活 + 自报 NEW_PROCESS），
 *    由调用方算好传入，这里不碰 Binder；
 *  - 归墟未就绪时原样返回 Shizuku 状态（版本、变体等展示性事实不丢）；
 *  - 两者都可用时以归墟为准 —— 执行通道内置优先（`NexusShellAdapter`），文案跟实际
 *    走的通道。
 */
object PrivilegeChannel {

    /** 折成界面可用的有效状态。 */
    fun effective(shizuku: ShizukuStatus, nexusReady: Boolean, nexusUid: Int?): ShizukuStatus {
        if (!nexusReady) return shizuku
        return ShizukuStatus.Running(
            version = null,
            authorized = true,
            serverUid = nexusUid,
            provider = ChannelProvider.NEXUS,
        )
    }

    /** 通道是否可用（门禁放行只看这一条）。 */
    fun ready(status: ShizukuStatus): Boolean = status is ShizukuStatus.Running && status.authorized

    /** 通道的一句话标签（徽章 / 状态行用），按实际通道说话。 */
    fun label(status: ShizukuStatus): String = when (status) {
        ShizukuStatus.NotRunning -> "特权通道 · 未就绪"
        is ShizukuStatus.Running -> when (status.provider) {
            ChannelProvider.NEXUS -> "内置特权 · 已就绪"
            ChannelProvider.SHIZUKU -> if (status.authorized) "Shizuku · 已授权" else "Shizuku · 未授权"
        }
    }

    /** 门禁未通过时的标题。已放行时为空字符串（调用方不应再渲染提示）。 */
    fun gateTitle(status: ShizukuStatus): String = when (status) {
        ShizukuStatus.NotRunning -> "特权通道未就绪"
        is ShizukuStatus.Running -> if (status.authorized) "" else "Shizuku 未授权"
    }

    /** 门禁未通过时的指引：两条路都指出来（内置特权为主，Shizuku 照样可用）。 */
    fun gateHint(status: ShizukuStatus): String = when (status) {
        ShizukuStatus.NotRunning ->
            "到归墟引擎页启用内置特权，或在仪表盘 / 系统控制中心授权 Shizuku，完成后回本页点刷新"
        is ShizukuStatus.Running ->
            if (status.authorized) {
                ""
            } else {
                "在仪表盘 / 系统控制中心授权 Shizuku，或到归墟引擎页启用内置特权，完成后回本页点刷新"
            }
    }
}
