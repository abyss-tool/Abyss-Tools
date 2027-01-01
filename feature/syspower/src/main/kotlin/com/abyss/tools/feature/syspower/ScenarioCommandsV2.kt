package com.abyss.tools.feature.syspower

import com.abyss.tools.core.shell.NetTuneActions
import com.abyss.tools.core.shell.ShizukuCommands

/**
 * 场景引擎 v2 的命令单一事实源（N-SCN-002 §3.1 / §4）：字段 ↔ 命令 ↔ 读回 ↔
 * 解析只在这里显式声明，预览与执行共用同一份命令串。
 *
 * 纪律：
 *  - 裸参数（包名 / appop 名 / 模式名）一律经 `ShizukuCommands.requireSafeToken`
 *    门禁，选项形态（`-` 开头）的包名在构造期即拒；
 *  - 既有的显示 / device_config / 刷新率 / appops / netpolicy / Doze 命令全部
 *    复用 [SysControlCommands] 既有对象，不重造；待机桶 / 收编 / 游戏模式 /
 *    pidof 是本引擎新增的命令面，集中声明在本文件（`tools/scenario_v2_gate.py`
 *    S3 白名单只放行本文件持有这些写命令字面量）；
 *  - **旧态 token**：每个字段把「下发前的真值」压成一个稳定字符串（如
 *    `fixed:120` / `partial:-:60`），撤销与还原只认 token，不猜；
 *  - 不可解析的读回一律返回 null，由引擎判 `Blocked`（绝不把「命令成功」
 *    当成「已生效」）。
 */
object ScenarioCommandsV2 {

    // ── 参数门禁 ─────────────────────────────────────────────────────────

    private fun pkgToken(pkg: String): String {
        val token = pkg.trim()
        require(token.isNotEmpty()) { "包名不能为空" }
        require(!token.startsWith("-")) { "包名不能以 - 开头（选项形态，fail-closed）" }
        return ShizukuCommands.requireSafeToken(token, "包名")
    }

    private fun hzOf(raw: String): Int {
        val value = raw.trim().toIntOrNull()
        require(value != null && value in ScenarioContractV2.REFRESH_MIN_HZ..ScenarioContractV2.REFRESH_MAX_HZ) {
            "刷新率须在 ${ScenarioContractV2.REFRESH_MIN_HZ}-${ScenarioContractV2.REFRESH_MAX_HZ}：$raw"
        }
        return value
    }

    // ── 刷新率（peak / min 两键）────────────────────────────────────────

    const val REFRESH_AUTO = "auto"
    private const val FIXED_PREFIX = "fixed:"
    private const val RANGE_PREFIX = "range:"
    private const val PARTIAL_PREFIX = "partial:"
    private const val SETTINGS_NULL = "null"
    private val NUMERIC_LITERAL = Regex("""^\d+(\.\d+)?$""")

    /** 契约对象 → 目标 token：`auto` / `fixed:<hz>` / `range:<min>-<peak>`。 */
    fun refreshTarget(rate: ScenarioRefreshRateV2): String = when (rate.mode) {
        ScenarioRefreshRateV2.MODE_AUTO -> REFRESH_AUTO
        ScenarioRefreshRateV2.MODE_FIXED -> "$FIXED_PREFIX${rate.peakHz}"
        else -> "$RANGE_PREFIX${rate.minHz}-${rate.peakHz}"
    }

    fun setRefreshRate(token: String): String = when {
        token == REFRESH_AUTO -> PerformanceCommands.resetRefreshRates()
        token.startsWith(FIXED_PREFIX) -> PerformanceCommands.setRefreshRates(hzOf(token.removePrefix(FIXED_PREFIX)))
        token.startsWith(RANGE_PREFIX) -> {
            val parts = token.removePrefix(RANGE_PREFIX).split("-")
            require(parts.size == 2) { "刷新率区间目标非法：$token" }
            PerformanceCommands.setPeakRefreshRate(hzOf(parts[1])) +
                " && " + PerformanceCommands.setMinRefreshRate(hzOf(parts[0]))
        }
        else -> throw IllegalArgumentException("刷新率目标非法：$token")
    }

    fun readPeakRefreshRate(): String = PerformanceCommands.readPeakRefreshRate()

    fun readMinRefreshRate(): String = PerformanceCommands.readMinRefreshRate()

    /** 单键读回 → 规范化字面量（`120.0` → `120`）；键缺省 → null；怪值 → 抛出。 */
    private fun refreshLiteral(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text == SETTINGS_NULL) return null
        val value = text.toFloatOrNull() ?: throw IllegalArgumentException("刷新率读回不可解析：$text")
        return if (value == value.toInt().toFloat()) value.toInt().toString() else text
    }

    /** 两键读回 → 旧态 token；任一键怪值 → null（读当前值失败，不下发）。 */
    fun refreshPriorToken(outputs: List<String>): String? = runCatching {
        val peak = refreshLiteral(outputs[0])
        val min = refreshLiteral(outputs[1])
        when {
            peak == null && min == null -> REFRESH_AUTO
            peak != null && min != null && peak == min -> "$FIXED_PREFIX$peak"
            else -> "$PARTIAL_PREFIX${peak ?: "-"}:${min ?: "-"}"
        }
    }.getOrNull()

    fun refreshMatches(target: String, outputs: List<String>): Boolean = runCatching {
        val peak = refreshLiteral(outputs[0])
        val min = refreshLiteral(outputs[1])
        when {
            target == REFRESH_AUTO -> peak == null && min == null
            target.startsWith(FIXED_PREFIX) -> {
                val hz = target.removePrefix(FIXED_PREFIX)
                peak == hz && min == hz
            }
            target.startsWith(RANGE_PREFIX) -> {
                val parts = target.removePrefix(RANGE_PREFIX).split("-")
                parts.size == 2 && peak == parts[1] && min == parts[0]
            }
            target.startsWith(PARTIAL_PREFIX) -> {
                val parts = target.removePrefix(PARTIAL_PREFIX).split(":")
                parts.size == 2 && matchesRefreshLiteral(peak, parts[0]) && matchesRefreshLiteral(min, parts[1])
            }
            else -> false
        }
    }.getOrDefault(false)

    private fun matchesRefreshLiteral(actual: String?, expected: String): Boolean =
        if (expected == "-") actual == null else actual == expected

    /** 旧态 token → 还原命令（含「一键缺省一键有值」的 partial 形态逐键还原）。 */
    fun refreshRestoreCommand(prior: String): String = when {
        prior == REFRESH_AUTO -> PerformanceCommands.resetRefreshRates()
        prior.startsWith(FIXED_PREFIX) -> PerformanceCommands.setRefreshRates(hzOf(prior.removePrefix(FIXED_PREFIX)))
        prior.startsWith(RANGE_PREFIX) -> setRefreshRate(prior)
        prior.startsWith(PARTIAL_PREFIX) -> {
            val parts = prior.removePrefix(PARTIAL_PREFIX).split(":")
            require(parts.size == 2) { "刷新率旧态非法：$prior" }
            listOf(
                putRefreshKey("peak_refresh_rate", parts[0]),
                putRefreshKey("min_refresh_rate", parts[1]),
            ).joinToString(" && ")
        }
        else -> throw IllegalArgumentException("刷新率旧态非法：$prior")
    }

    private fun putRefreshKey(key: String, literal: String): String {
        if (literal == "-") return "settings delete system $key"
        require(NUMERIC_LITERAL.matches(literal)) { "刷新率字面量非法：$literal" }
        val value = if (literal.contains('.')) literal else "$literal.0"
        return "settings put system $key $value"
    }

    // ── 分辨率（wm size）────────────────────────────────────────────────

    private val PHYSICAL_SIZE = Regex("(?i)^Physical size:\\s*(\\d+)x(\\d+)$")
    private val OVERRIDE_SIZE = Regex("(?i)^Override size:\\s*(\\d+)x(\\d+)$")

    fun setResolution(token: String): String {
        if (token == ScenarioContractV2.RESOLUTION_RESET) return DisplayCommands.resetSize()
        val (w, h) = ScenarioContractV2.parseResolutionToken(token)
            ?: throw IllegalArgumentException("分辨率目标非法：$token")
        return DisplayCommands.setSize(w, h)
    }

    fun readResolution(): String = DisplayCommands.readSize()

    fun physicalSize(output: String): Pair<Int, Int>? =
        output.lineSequence().mapNotNull { line ->
            val match = PHYSICAL_SIZE.matchEntire(line.trim()) ?: return@mapNotNull null
            match.groupValues[1].toInt() to match.groupValues[2].toInt()
        }.firstOrNull()

    /** 无 Override 行 → null（即当前为物理分辨率）。 */
    fun overrideSize(output: String): Pair<Int, Int>? =
        output.lineSequence().mapNotNull { line ->
            val match = OVERRIDE_SIZE.matchEntire(line.trim()) ?: return@mapNotNull null
            match.groupValues[1].toInt() to match.groupValues[2].toInt()
        }.firstOrNull()

    // ── 屏幕密度（wm density）───────────────────────────────────────────

    fun readDensity(): String = DisplayCommands.readDensity()

    // ── 动画速度（三表同步）──────────────────────────────────────────────

    /** 契约浮点 → settings 字面量：0 → `0`；1 → `1.0`（官方 CLI 同形态）。 */
    fun animationTarget(scale: Float): String = when {
        scale == 0f -> "0"
        scale == scale.toInt().toFloat() -> "${scale.toInt()}.0"
        else -> scale.toString()
    }

    fun setAnimationScale(token: String): String = DisplayCommands.setAnimationScale(token.toFloat())

    fun readAnimationScale(): String = DisplayCommands.readAnimationScale()

    /** `settings get` 缺省（"null"）= 系统默认 1.0；怪值 → null。 */
    fun animationPriorToken(outputs: List<String>): String? {
        val text = outputs[0].trim()
        val value = if (text.isEmpty() || text == SETTINGS_NULL) 1f else text.toFloatOrNull() ?: return null
        return animationTarget(value)
    }

    fun animationMatches(target: String, outputs: List<String>): Boolean {
        val value = DisplayCommands.parseAnimationScale(outputs[0]) ?: return false
        return kotlin.math.abs(value - target.toFloat()) < 0.001f
    }

    // ── 亮度（手动档同时关闭自动亮度）────────────────────────────────────

    const val BRIGHTNESS_AUTO = "auto"
    private const val MANUAL_PREFIX = "manual:"

    fun brightnessTarget(brightness: ScenarioBrightness): String = when (brightness) {
        ScenarioBrightness.Auto -> BRIGHTNESS_AUTO
        is ScenarioBrightness.Manual -> "$MANUAL_PREFIX${brightness.value}"
    }

    fun setBrightness(token: String): String = when {
        token == BRIGHTNESS_AUTO -> DisplayCommands.setAutoBrightness(true)
        token.startsWith(MANUAL_PREFIX) -> {
            val value = token.removePrefix(MANUAL_PREFIX).toIntOrNull()
            require(value != null && value in ScenarioContractV2.BRIGHTNESS_MIN..ScenarioContractV2.BRIGHTNESS_MAX) {
                "亮度须在 ${ScenarioContractV2.BRIGHTNESS_MIN}-${ScenarioContractV2.BRIGHTNESS_MAX}：$token"
            }
            DisplayCommands.setAutoBrightness(false) + " && " + DisplayCommands.setBrightness(value)
        }
        else -> throw IllegalArgumentException("亮度目标非法：$token")
    }

    /** 读回序 = [亮度值, 自动亮度开关]；`screen_brightness_mode` 缺省即手动（AOSP 默认）。 */
    fun brightnessPriorToken(outputs: List<String>): String? {
        val mode = brightnessMode(outputs[1]) ?: return null
        val value = DisplayCommands.parseBrightness(outputs[0]) ?: return null
        return if (mode) BRIGHTNESS_AUTO else "$MANUAL_PREFIX${value.coerceIn(1, 255)}"
    }

    fun brightnessMatches(target: String, outputs: List<String>): Boolean {
        val mode = brightnessMode(outputs[1]) ?: return false
        return when {
            target == BRIGHTNESS_AUTO -> mode
            target.startsWith(MANUAL_PREFIX) -> {
                val expected = target.removePrefix(MANUAL_PREFIX).toIntOrNull() ?: return false
                !mode && DisplayCommands.parseBrightness(outputs[0]) == expected
            }
            else -> false
        }
    }

    private fun brightnessMode(raw: String): Boolean? {
        val text = raw.trim()
        if (text == SETTINGS_NULL || text.isEmpty()) return false
        return DisplayCommands.parseAutoBrightness(text)
    }

    // ── 后台缓存进程上限（device_config）────────────────────────────────

    fun setCacheProcesses(token: String): String =
        if (token == "default") {
            DeviceConfigCommands.resetMaxCachedProcesses()
        } else {
            DeviceConfigCommands.setMaxCachedProcesses(token.toInt())
        }

    fun readCacheProcesses(): String = DeviceConfigCommands.readMaxCachedProcesses()

    fun cachePriorToken(outputs: List<String>): String? {
        val text = outputs[0].trim()
        if (text.isEmpty() || text == SETTINGS_NULL) return "default"
        val value = text.toIntOrNull() ?: return null
        return value.toString()
    }

    fun cacheMatches(target: String, outputs: List<String>): Boolean {
        val text = outputs[0].trim()
        return if (target == "default") {
            text.isEmpty() || text == SETTINGS_NULL
        } else {
            text.toIntOrNull() == target.toIntOrNull()
        }
    }

    // ── 游戏模式（cmd game，Android 12+）────────────────────────────────

    val GAME_MODE_CODES: Map<String, Int> = linkedMapOf(
        "standard" to 1,
        "performance" to 2,
        "battery" to 3,
        "custom" to 4,
    )
    const val GAME_MODE_UNSUPPORTED = "unsupported"

    /**
     * 设置游戏模式：AOSP `cmd game mode [--user <USER_ID>] [1|2|3|4|standard|performance|battery|custom] <PACKAGE>`
     * （GameManagerShellCommand；此前写的 `set-game-mode` 子命令并不存在——真实输出审计修正）。
     */
    fun setGameMode(pkg: String, mode: String): String =
        "cmd game mode ${ShizukuCommands.requireSafeToken(mode, "游戏模式")} ${pkgToken(pkg)}"

    /** 读取游戏模式：AOSP `cmd game list-modes <PACKAGE>`（只对游戏应用有效，非游戏返回「is not a game」）。 */
    fun getGameMode(pkg: String): String = "cmd game list-modes ${pkgToken(pkg)}"

    /**
     * 回显解析：AOSP 输出为 `<pkg> current mode: <mode>, available game modes: [...]`；
     * `Unknown command` / `Error` / `is not a game` / 空输出 → null（通道不存在或不可读）。
     */
    fun parseGameMode(output: String): String? {
        val text = output.trim().lowercase()
        if (text.isEmpty() || text.contains("unknown command") || text.contains("error") ||
            text.contains("exception") || text.contains("not found") || text.contains("is not a game")
        ) {
            return null
        }
        Regex("current mode:\\s*([a-z0-9]+)").find(text)?.let { match ->
            val current = match.groupValues[1]
            GAME_MODE_CODES.entries.firstOrNull { (name, code) -> name == current || code.toString() == current }
                ?.let { return it.key }
            if (current == GAME_MODE_UNSUPPORTED) return GAME_MODE_UNSUPPORTED
            return null
        }
        return null
    }

    // ── 后台运行（appops RUN_IN_BACKGROUND）─────────────────────────────

    const val OP_RUN_IN_BACKGROUND = "RUN_IN_BACKGROUND"

    fun setAppOps(pkg: String, mode: String): String {
        val resolved = AppOpsMode.entries.firstOrNull { it.cli == mode }
            ?: throw IllegalArgumentException("appops 模式非法：$mode")
        return AppOpsCommands.state(pkg, OP_RUN_IN_BACKGROUND, resolved)
    }

    fun getAppOps(pkg: String): String = AppOpsCommands.query(pkg, OP_RUN_IN_BACKGROUND)

    /** 只读态（foreground / deny）CLI 不可直设，仅用于旧态逐值还原。 */
    fun appOpsRestoreCommand(pkg: String, prior: String): String? = when (prior) {
        "allow", "ignore", "default" -> setAppOps(pkg, prior)
        "foreground", "deny" -> "appops set ${pkgToken(pkg)} $OP_RUN_IN_BACKGROUND $prior"
        else -> null
    }

    // ── 后台流量（cmd netpolicy uid-policy）──────────────────────────────

    const val NET_POLICY_DEFAULT = "default"
    const val NET_POLICY_REJECT = "reject"
    /** 仅旧态还原可用（4 = 显式允许），契约禁止主动新写。 */
    const val NET_POLICY_EXPLICIT_ALLOW = "explicitAllow"

    fun setNetPolicy(uid: Int, token: String): String = when (token) {
        NET_POLICY_DEFAULT -> NetPolicyCommands.setUidPolicy(uid, reject = false)
        NET_POLICY_REJECT -> NetPolicyCommands.setUidPolicy(uid, reject = true)
        else -> throw IllegalArgumentException("后台流量目标非法：$token")
    }

    fun getNetPolicy(uid: Int): String = NetPolicyCommands.getUidPolicy(uid)

    /** 目标 token → 策略值；旧态 token（纯整数字符串）原样透传，供逐值还原的读回判定。 */
    fun netPolicyCode(token: String): Int? = when (token) {
        NET_POLICY_DEFAULT -> NetTuneActions.UID_POLICY_NONE
        NET_POLICY_REJECT -> NetTuneActions.UID_POLICY_REJECT_BACKGROUND
        NET_POLICY_EXPLICIT_ALLOW -> NetTuneActions.UID_POLICY_ALLOW_BACKGROUND
        else -> token.toIntOrNull()
    }

    fun netPolicyMatches(target: String, outputs: List<String>): Boolean {
        val value = NetPolicyCommands.parseUidPolicy(outputs[0]) ?: return false
        val expected = netPolicyCode(target) ?: return false
        return value == expected
    }

    /** 旧态逐值还原（含 4）；旧态不在 0 / 1 / 4 或 uid 非应用 uid → null（不乱写）。 */
    fun netPolicyRestoreCommand(uid: Int, prior: String): String? = runCatching {
        val value = prior.toIntOrNull() ?: return null
        if (value !in setOf(
                NetTuneActions.UID_POLICY_NONE,
                NetTuneActions.UID_POLICY_REJECT_BACKGROUND,
                NetTuneActions.UID_POLICY_ALLOW_BACKGROUND,
            )
        ) {
            return null
        }
        NetTuneActions.setUidPolicy(uid, value)
    }.getOrNull()

    // ── Doze 白名单（dumpsys deviceidle whitelist）──────────────────────

    fun setDozeWhitelist(pkg: String, token: String): String = when (token) {
        "add" -> DeviceIdleCommands.add(pkg)
        "remove" -> DeviceIdleCommands.remove(pkg)
        else -> throw IllegalArgumentException("Doze 白名单目标非法：$token")
    }

    fun readDozeWhitelist(): String = DeviceIdleCommands.whitelist()

    fun dozeMatches(pkg: String, target: String, outputs: List<String>): Boolean {
        val listed = pkg in DeviceIdleCommands.parseWhitelist(outputs[0])
        return listed == (target == "add")
    }

    // ── 后台驻留档（am standby bucket）──────────────────────────────────

    /** AOSP 桶值：10 / 20 / 30 / 40 / 45 / 50。 */
    val RESIDENCY_VALUES: Map<String, Int> = linkedMapOf(
        "active" to 10,
        "working_set" to 20,
        "frequent" to 30,
        "rare" to 40,
        "restricted" to 45,
        "never" to 50,
    )

    fun setResidency(pkg: String, residency: String): String =
        "am set-standby-bucket ${pkgToken(pkg)} " +
            ShizukuCommands.requireSafeToken(residency, "待机桶")

    fun getResidency(pkg: String): String = "am get-standby-bucket ${pkgToken(pkg)}"

    /** 回显桶值（`30`）或档位名（`frequent`）；报错 / 空输出 → null。 */
    fun parseResidency(output: String): String? {
        val text = output.trim()
        if (text.isEmpty() || text.contains("Exception", ignoreCase = true) ||
            text.contains("Error", ignoreCase = true)
        ) {
            return null
        }
        Regex("""\b(\d{1,2})\b""").find(text)?.let { match ->
            val value = match.groupValues[1].toIntOrNull()
            RESIDENCY_VALUES.entries.firstOrNull { it.value == value }?.let { return it.key }
        }
        return RESIDENCY_VALUES.keys.firstOrNull { residency ->
            Regex("(?i)\\b${Regex.escape(residency)}\\b").containsMatchIn(text)
        }
    }

    // ── 一次性收编（am force-stop + 系统应用守卫）────────────────────────

    const val RECLAIM_TARGET = "reclaim"
    const val PROCESS_RUNNING = "running"
    const val PROCESS_STOPPED = "stopped"

    fun pmPath(pkg: String): String = "pm path ${pkgToken(pkg)}"

    /** 系统分区路径 → 系统应用；输出为空 / 不可解析同样按不可收编处理。 */
    fun isSystemApp(pmPathOutput: String): Boolean {
        val paths = pmPathOutput.lines()
            .map { it.substringAfter("package:", "").trim() }
            .filter { it.isNotEmpty() }
        if (paths.isEmpty()) return true
        val systemPrefixes = listOf("/system/", "/system_ext/", "/product/", "/vendor/", "/odm/", "/apex/")
        return paths.any { path -> systemPrefixes.any { path.startsWith(it) } }
    }

    fun forceStop(pkg: String): String = "am force-stop ${pkgToken(pkg)}"

    fun pidOf(pkg: String): String = "pidof ${pkgToken(pkg)}"

    /**
     * `pidof` 判定：exit 0 且有 PID → 运行中；exit 1 且零输出 → 已停止；
     * 其余（命令缺失 exit 127 / 报错 / 超时）→ null（未知，绝不当作已停止）。
     */
    fun classifyProcessState(exitCode: Int, stdout: String, stderr: String): String? = when {
        exitCode == 0 && stdout.isNotBlank() -> PROCESS_RUNNING
        exitCode == 1 && stdout.isBlank() && stderr.isBlank() -> PROCESS_STOPPED
        else -> null
    }

    // ── 读回命令清单（预览展示与引擎执行同源）────────────────────────────

    fun verifyCommands(field: ScenarioFieldV2, pkg: String?, uid: Int?): List<String> = when (field) {
        ScenarioFieldV2.REFRESH_RATE -> listOf(readPeakRefreshRate(), readMinRefreshRate())
        ScenarioFieldV2.RESOLUTION -> listOf(readResolution())
        ScenarioFieldV2.DENSITY -> listOf(readDensity())
        ScenarioFieldV2.ANIMATION_SCALE -> listOf(readAnimationScale())
        ScenarioFieldV2.BRIGHTNESS -> listOf(DisplayCommands.readBrightness(), DisplayCommands.readAutoBrightness())
        ScenarioFieldV2.CACHE_PROCESSES -> listOf(readCacheProcesses())
        ScenarioFieldV2.GAME_MODE -> listOf(getGameMode(requirePkg(field, pkg)))
        ScenarioFieldV2.BACKGROUND_APP_OPS -> listOf(getAppOps(requirePkg(field, pkg)))
        ScenarioFieldV2.BACKGROUND_NET_POLICY -> listOf(getNetPolicy(requireUid(field, uid)))
        ScenarioFieldV2.BACKGROUND_DOZE -> listOf(readDozeWhitelist())
        ScenarioFieldV2.RESIDENCY -> listOf(getResidency(requirePkg(field, pkg)))
        ScenarioFieldV2.RECLAIM -> listOf(pidOf(requirePkg(field, pkg)))
        ScenarioFieldV2.PRESET, ScenarioFieldV2.OVERLAY -> emptyList()
    }

    private fun requirePkg(field: ScenarioFieldV2, pkg: String?): String =
        pkg ?: throw IllegalStateException("${field.key} 需要目标包名")

    private fun requireUid(field: ScenarioFieldV2, uid: Int?): Int =
        uid ?: throw IllegalStateException("${field.key} 需要应用 UID")

    // ── 读回判定 / 旧态 token / 还原命令（引擎逐字段调用）────────────────

    /** 下发前的安全预检：返回人话拒收理由（null = 可下发）。 */
    fun precheck(field: ScenarioFieldV2, target: String, outputs: List<String>): String? = when (field) {
        ScenarioFieldV2.RESOLUTION -> {
            val wanted = ScenarioContractV2.parseResolutionToken(target)
            if (wanted == null) {
                null
            } else {
                ScenarioContractV2.resolutionViolation(wanted, physicalSize(outputs[0]))
            }
        }
        ScenarioFieldV2.CACHE_PROCESSES -> {
            val text = outputs[0].trim()
            val current = text.toIntOrNull()
            if (current != null && current !in ScenarioContractV2.CACHE_MIN..ScenarioContractV2.CACHE_MAX) {
                "当前缓存进程上限 $current 超出安全域 ${ScenarioContractV2.CACHE_MIN}-${ScenarioContractV2.CACHE_MAX}，无法保证可还原，本档不触碰该字段"
            } else {
                null
            }
        }
        else -> null
    }

    fun matches(field: ScenarioFieldV2, target: String, outputs: List<String>, pkg: String? = null): Boolean = when (field) {
        ScenarioFieldV2.REFRESH_RATE -> refreshMatches(target, outputs)
        ScenarioFieldV2.RESOLUTION -> {
            val override = overrideSize(outputs[0])
            if (target == ScenarioContractV2.RESOLUTION_RESET) {
                override == null
            } else {
                override == ScenarioContractV2.parseResolutionToken(target)
            }
        }
        ScenarioFieldV2.DENSITY -> DisplayCommands.parseDensity(outputs[0]) == target.toIntOrNull()
        ScenarioFieldV2.ANIMATION_SCALE -> animationMatches(target, outputs)
        ScenarioFieldV2.BRIGHTNESS -> brightnessMatches(target, outputs)
        ScenarioFieldV2.CACHE_PROCESSES -> cacheMatches(target, outputs)
        ScenarioFieldV2.GAME_MODE -> parseGameMode(outputs[0]) == target
        ScenarioFieldV2.BACKGROUND_APP_OPS -> AppOpsCommands.parseMode(outputs[0]) == target
        ScenarioFieldV2.BACKGROUND_NET_POLICY -> netPolicyMatches(target, outputs)
        ScenarioFieldV2.BACKGROUND_DOZE -> dozeMatches(requirePkg(field, pkg), target, outputs)
        ScenarioFieldV2.RESIDENCY -> parseResidency(outputs[0]) == target
        ScenarioFieldV2.RECLAIM -> outputs[0] == PROCESS_STOPPED
        ScenarioFieldV2.PRESET, ScenarioFieldV2.OVERLAY -> false
    }

    /** 当前真值 → 旧态 token；不可解析 → null（读当前值失败，该字段不下发）。 */
    fun priorToken(field: ScenarioFieldV2, outputs: List<String>, pkg: String? = null): String? = when (field) {
        ScenarioFieldV2.REFRESH_RATE -> refreshPriorToken(outputs)
        ScenarioFieldV2.RESOLUTION -> overrideSize(outputs[0])?.let { (w, h) -> "${w}x${h}" } ?: ScenarioContractV2.RESOLUTION_RESET
        ScenarioFieldV2.DENSITY -> DisplayCommands.parseDensity(outputs[0])?.toString()
        ScenarioFieldV2.ANIMATION_SCALE -> animationPriorToken(outputs)
        ScenarioFieldV2.BRIGHTNESS -> brightnessPriorToken(outputs)
        ScenarioFieldV2.CACHE_PROCESSES -> cachePriorToken(outputs)
        ScenarioFieldV2.GAME_MODE -> parseGameMode(outputs[0])
        ScenarioFieldV2.BACKGROUND_APP_OPS -> AppOpsCommands.parseMode(outputs[0])
        ScenarioFieldV2.BACKGROUND_NET_POLICY -> NetPolicyCommands.parseUidPolicy(outputs[0])?.toString()
        ScenarioFieldV2.BACKGROUND_DOZE ->
            if (requirePkg(field, pkg) in DeviceIdleCommands.parseWhitelist(outputs[0])) "add" else "remove"
        ScenarioFieldV2.RESIDENCY -> parseResidency(outputs[0])
        ScenarioFieldV2.RECLAIM -> RECLAIM_TARGET
        ScenarioFieldV2.PRESET, ScenarioFieldV2.OVERLAY -> null
    }

    /** 旧态 token → 还原命令；null = 无可还原动作（如一次性收编）。 */
    fun restoreCommand(field: ScenarioFieldV2, pkg: String?, uid: Int?, prior: String): String? = when (field) {
        ScenarioFieldV2.REFRESH_RATE -> refreshRestoreCommand(prior)
        ScenarioFieldV2.RESOLUTION -> setResolution(prior)
        ScenarioFieldV2.DENSITY -> DisplayCommands.setDensity(prior.toIntOrNull() ?: return null)
        ScenarioFieldV2.ANIMATION_SCALE -> setAnimationScale(prior)
        ScenarioFieldV2.BRIGHTNESS -> setBrightness(prior)
        ScenarioFieldV2.CACHE_PROCESSES -> setCacheProcesses(prior)
        ScenarioFieldV2.GAME_MODE -> setGameMode(requirePkg(field, pkg), prior)
        ScenarioFieldV2.BACKGROUND_APP_OPS -> appOpsRestoreCommand(requirePkg(field, pkg), prior)
        ScenarioFieldV2.BACKGROUND_NET_POLICY -> netPolicyRestoreCommand(requireUid(field, uid), prior)
        ScenarioFieldV2.BACKGROUND_DOZE -> setDozeWhitelist(requirePkg(field, pkg), prior)
        ScenarioFieldV2.RESIDENCY -> setResidency(requirePkg(field, pkg), prior)
        ScenarioFieldV2.RECLAIM -> null
        ScenarioFieldV2.PRESET, ScenarioFieldV2.OVERLAY -> null
    }
}
