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

/**
 * 无线调试配对向导的纯逻辑（N-NXS-003 §7「无线调试」通道的细化）。
 *
 * 诚实边界：应用内直接完成配对需要 TLS 导出密钥材料（AOSP pairing_connection.cpp
 * 把 64 字节 EKM 拼进配对密码再喂给 SPAKE2），Java 公开接口拿不到它，必须带
 * 原生库。本仓不捆绑二进制，所以向导产出的是电脑或其它设备上的配对与连接命令，
 * 以及自动发现到的地址；不在应用内假装完成了配对。
 */
object WirelessDebugGuide {

    /** 无线调试自 Android 11（API 30）起提供。 */
    const val MIN_SDK: Int = 30

    /** 配对码固定 6 位数字。 */
    const val CODE_LENGTH: Int = 6

    const val PAIRING_SERVICE_TYPE: String = "_adb-tls-pairing._tcp."

    const val CONNECT_SERVICE_TYPE: String = "_adb-tls-connect._tcp."

    /** 应用内直接配对暂不可用的原因（界面如实展示）。 */
    const val IN_APP_PAIRING_NOTE: String =
        "应用内直接配对需要 TLS 导出密钥材料，Java 公开接口拿不到，必须带原生库，" +
            "本仓不捆绑二进制，这里提供的是电脑或其它设备上的配对命令"

    fun supported(sdkInt: Int): Boolean = sdkInt >= MIN_SDK

    /** 配对码合法：恰好 6 位数字。 */
    fun validCode(code: String): Boolean = code.length == CODE_LENGTH && code.all { it in '0'..'9' }

    /** 配对码的人话校验结论；合法返回 null。 */
    fun codeError(code: String): String? = when {
        code.isEmpty() -> "请输入配对码"
        !validCode(code) -> "配对码是 6 位数字"
        else -> null
    }

    /**
     * 解析「IP:端口」（IPv6 写成 `[地址]:端口`）。不合法返回 null：
     * 没有端口、端口越界、主机为空、含空白。
     */
    fun parseAddress(raw: String): Pair<String, Int>? {
        val text = raw.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val host: String
        val portText: String
        if (text.startsWith("[")) {
            val end = text.indexOf(']')
            if (end <= 1 || end + 1 >= text.length || text[end + 1] != ':') return null
            host = text.substring(1, end)
            portText = text.substring(end + 2)
        } else {
            val colon = text.lastIndexOf(':')
            if (colon <= 0 || colon != text.indexOf(':')) return null
            host = text.substring(0, colon)
            portText = text.substring(colon + 1)
        }
        if (host.isEmpty() || portText.isEmpty() || portText.any { it !in '0'..'9' }) return null
        val port = portText.toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return host to port
    }

    /** 地址的人话校验结论；合法返回 null。 */
    fun addressError(raw: String): String? = when {
        raw.isBlank() -> "请输入地址"
        parseAddress(raw) == null -> "地址格式应为 IP:端口"
        else -> null
    }

    /** 电脑端配对命令（配对码随命令给出，避免交互输入）。 */
    fun pairCommand(address: String, code: String): String {
        val parsed = parseAddress(address) ?: return ""
        val host = if (parsed.first.contains(':')) "[${parsed.first}]" else parsed.first
        return "adb pair $host:${parsed.second} $code"
    }

    /** 电脑端连接命令（配对后连接的是无线调试主页显示的连接端口，不是配对端口）。 */
    fun connectCommand(address: String): String {
        val parsed = parseAddress(address) ?: return ""
        val host = if (parsed.first.contains(':')) "[${parsed.first}]" else parsed.first
        return "adb connect $host:${parsed.second}"
    }

    /**
     * 在同一台手机的无线调试主页上，连接端口与配对端口不同：向导分别展示。
     * 自动发现到连接服务时用它补全连接命令，否则提示用户手动输入。
     */
    fun connectAddressHint(discovered: String?, manual: String): String = discovered ?: manual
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
