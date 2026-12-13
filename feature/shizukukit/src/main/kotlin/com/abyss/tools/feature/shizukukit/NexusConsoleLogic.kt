package com.abyss.tools.feature.shizukukit

/**
 * 归墟控制台纯逻辑（N-NXS-001 §2.1 / N-NXS-003 §7）。
 *
 * 纪律：
 *  - 激活矩阵**只展示、不代执行**（N-NXS-003 FR-007 / §7）：这里产出的是
 *    步骤文案与可复制命令，真正执行仍由用户在对应通道完成，结果以
 *    `NexusRuntimeMonitor` 的 Binder 探测为准；
 *  - 诊断文本**不含命令明文**（N-NXS-002 FR-010 / V-020）：供 bug 报告与
 *    截图旁证，绝不把 `adb shell` / `app_process` 命令带出去；
 *  - 未实测通道一律 `verified = false`，UI 必须显示「未验证」，不得暗示可用
 *    （Q-25 与 §7「未实测标未验证」）。
 */
object NexusConsoleLogic {

    /**
     * 六通道激活矩阵（N-NXS-003 §7 表的展示镜像）。
     *
     * @param adbCommand `NexusStarter.adbCommand()` 的产物，供 shell 身份通道
     *   （无线调试 / 电脑 ADB / 浏览器 / OTG）最后一步复制。
     */
    fun activationChannels(adbCommand: String): List<NexusActivationChannel> = listOf(
        NexusActivationChannel(
            channel = "Root",
            identity = "root",
            detail = "su -c 启动",
            steps = listOf(
                NexusGuideStep("点下方 Root 启动按钮"),
                NexusGuideStep("等待 Binder 发布"),
            ),
        ),
        NexusActivationChannel(
            channel = "无线调试",
            identity = "shell",
            detail = "无线配对后执行命令",
            steps = listOf(
                NexusGuideStep("打开开发者选项"),
                NexusGuideStep("开启无线调试"),
                NexusGuideStep("执行激活命令", adbCommand),
            ),
        ),
        NexusActivationChannel(
            channel = "电脑 ADB",
            identity = "shell",
            detail = "数据线连接电脑执行",
            steps = listOf(
                NexusGuideStep("数据线连接电脑"),
                NexusGuideStep("授权 USB 调试"),
                NexusGuideStep("执行激活命令", adbCommand),
            ),
        ),
        NexusActivationChannel(
            channel = "浏览器",
            identity = "shell",
            detail = "同机回环 adb",
            steps = listOf(
                NexusGuideStep("浏览器打开回环页"),
                NexusGuideStep("点页面启动按钮"),
                NexusGuideStep("执行激活命令", adbCommand),
            ),
        ),
        NexusActivationChannel(
            channel = "OTG",
            identity = "shell",
            detail = "OTG 线外设执行",
            steps = listOf(
                NexusGuideStep("OTG 线连接外设"),
                NexusGuideStep("终端执行激活命令", adbCommand),
            ),
        ),
        NexusActivationChannel(
            channel = "开机自启",
            identity = "—",
            detail = "待验证（Q-25 未实测不声明）",
            steps = listOf(
                NexusGuideStep("需 Root 或无线调试持久化"),
                NexusGuideStep("Q-25 未实测不声明"),
            ),
        ),
    )

    /** 诊断文本（单行 KV，便于粘贴进 bug 报告；不含任何命令明文）。 */
    fun diagnosticsText(state: NexusConsoleState): String = buildString {
        appendLine("phase=${state.phase}")
        appendLine("binder=${if (state.binderAlive) "alive" else "down"}")
        appendLine("uid=${state.uid ?: "unknown"}")
        appendLine("caps=${state.capabilities.ifEmpty { listOf("none") }.joinToString("|")}")
        appendLine(
            "providers=" + state.providers.joinToString(",") { "${it.id.name}:${it.status.name}" },
        )
        appendLine("audit=${state.audit.size}")
        appendLine("note=${state.note ?: "-"}")
    }

    /** 命令复制按钮的瞬态文案（1600ms 回落，不做动画）。 */
    fun commandCopyLabel(copied: Boolean): String = if (copied) "已复制" else "复制命令"

    /** 诊断复制按钮的瞬态文案。 */
    fun diagnosticsCopyLabel(copied: Boolean): String =
        if (copied) "已复制诊断" else "复制诊断信息"
}

/** 激活引导步骤（只展示；`command` 非空时可一键复制）。 */
data class NexusGuideStep(
    val text: String,
    val command: String? = null,
)

/** 激活矩阵通道行（N-NXS-003 §7：只做展示，不承诺可用）。 */
data class NexusActivationChannel(
    val channel: String,
    val identity: String,
    val detail: String,
    val steps: List<NexusGuideStep> = emptyList(),
    /** 未实测一律 false；UI 显示「未验证」，不得暗示通道可用。 */
    val verified: Boolean = false,
) {
    /** 展示行：身份 + 说明合并为一列。 */
    val displayDetail: String get() = "$identity · $detail"

    /** 验证状态标签（UI 唯一取值点，禁止页面自行编造）。 */
    val statusLabel: String get() = if (verified) "已验证" else "未验证"
}
