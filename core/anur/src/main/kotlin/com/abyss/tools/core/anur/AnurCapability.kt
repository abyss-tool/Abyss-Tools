package com.abyss.tools.core.anur

import java.net.URI

/**
 * 风险分级（决定要不要弹窗）：
 *  - [L0] 无害：只读或只影响本应用界面，安装时告知；
 *  - [L1] 可逆：写系统状态、自带回滚，安装时告知，运行不拦；
 *  - [L2] 敏感：每次执行弹窗确认；
 *  - [L3] 不可逆：默认禁用，需显式开启（v1 不实现任何 L3 标签）。
 */
enum class AnurRisk(val label: String, val summary: String) {
    L0("L0 · 无害", "只读或只影响本应用界面，安装时告知"),
    L1("L1 · 可逆", "写系统状态，到点自动恢复，安装时告知"),
    L2("L2 · 敏感", "改动明显或影响其他应用，每次执行都要确认"),
    L3("L3 · 不可逆", "默认禁用，需要显式开启"),
}

/** 能力由谁实现：宿主进程直接做（不碰 shell），或经权限源（Shizuku / Root）跑命令。 */
enum class AnurExec { HOST, SHELL }

/** 权限源。`ROOT` = Shizuku 服务端以 uid 0 运行。 */
enum class AnurProvider(val label: String) {
    SHIZUKU("Shizuku"),
    ROOT("Root"),
}

/** 一条能力调用此刻可用的权限源（由 Android 层按 PrivilegeSnapshot 给出）。 */
data class AnurAvailability(
    val shizuku: Boolean = false,
    val root: Boolean = false,
    val sdkInt: Int = 0,
) {
    fun supports(provider: AnurProvider): Boolean = when (provider) {
        AnurProvider.ROOT -> root
        AnurProvider.SHIZUKU -> shizuku
    }

    /** 首选的可用权限源（注册表里的顺序即偏好）。 */
    fun firstAvailable(providers: List<AnurProvider>): AnurProvider? = providers.firstOrNull(::supports)

    fun supportsSdk(minSdk: Int): Boolean = sdkInt <= 0 || minSdk <= sdkInt

    /** 缺失时的人话（给 UI / 自检用）。 */
    fun missingFor(providers: List<AnurProvider>): String =
        if (providers.isEmpty()) "" else "需要 " + providers.joinToString(" 或 ") { it.label }
}

enum class AnurArgType { TEXT, INT, ENUM, BOOL, PACKAGE, KEY, VALUE, URL, EVENT }

/** 参数 schema 与标签绑定，写在规范里而不是模块代码里。 */
data class AnurArg(
    val name: String,
    val type: AnurArgType,
    val required: Boolean = true,
    val default: String? = null,
    val min: Long? = null,
    val max: Long? = null,
    val options: List<String>? = null,
    /** ENUM 专有：展示值 → 命令里实际使用的值（如 media → 3）。 */
    val commandValues: Map<String, String>? = null,
    val maxLength: Int = 256,
) {
    init {
        require(name.matches(Regex("^[a-z][A-Za-z0-9]{0,23}$"))) { "参数名不合法：$name" }
        if (type == AnurArgType.ENUM) require(!options.isNullOrEmpty()) { "ENUM 参数必须有候选项：$name" }
    }

    /** 命令里使用的值：ENUM 查 [commandValues]，其余就是呈现值。 */
    fun commandValue(canonical: String): String = commandValues?.get(canonical) ?: canonical

    fun rangeText(): String = when {
        min != null && max != null -> "$min~$max"
        min != null -> "≥ $min"
        max != null -> "≤ $max"
        else -> ""
    }

    fun helpText(): String {
        val body = when (type) {
            AnurArgType.INT -> "整数 ${rangeText()}"
            AnurArgType.ENUM -> (options.orEmpty().joinToString("/"))
            AnurArgType.BOOL -> "true/false"
            AnurArgType.URL -> "https 地址"
            AnurArgType.PACKAGE -> "包名"
            AnurArgType.KEY -> "settings 键名"
            AnurArgType.VALUE -> "setting 值（不含空格与引号）"
            AnurArgType.EVENT -> "事件名"
            AnurArgType.TEXT -> "文本，≤ $maxLength 字"
        }
        return "$name（$body${default?.let { "，默认 $it" }.orEmpty()}）"
    }
}

/**
 * 命令路由：一组「模板里没有 shell 元字符」的单条命令。模板里只允许 `{参数名}`
 * 占位符，填进去的值都经过强校验 —— 模块永远拿不到 shell 字符串。
 */
data class AnurCommandRoute(
    /** 命中条件：这些参数必须等于给定值（缺省 = 任意）。 */
    val whenArgs: Map<String, String> = emptyMap(),
    val commands: List<String>,
) {
    fun matches(args: Map<String, String>): Boolean = whenArgs.all { (k, v) -> args[k] == v }
}

/** 回滚规格：写之前读旧值（[read]），到点按 [restore]（`{value}` = 旧值）或 [restoreIfUnset] 还原。 */
data class AnurRevertSpec(
    val kind: AnurRevertKind,
    val restore: String,
    val read: String? = null,
    /** 旧值读出来是 `null`（从未设置）时改走这条（通常是 settings delete）。 */
    val restoreIfUnset: String? = null,
    /**
     * 决定「是不是同一个回滚目标」的参数名（如 settings 的 key、音量的 stream）。同一目标
     * 反复写只留一张票、保留最早读到的旧值；没列出的参数（新值本身）不参与身份。
     */
    val targetArgs: List<String> = emptyList(),
) {
    init {
        // 没有读旧值的规格不可能填出 {value}：这种回滚票到点只会执行一条错命令
        require(read != null || "{value}" !in restore && (restoreIfUnset == null || "{value}" !in restoreIfUnset)) {
            "回滚模板用了 {value} 却没有 read：$restore"
        }
    }
}

enum class AnurRevertKind(val label: String) {
    SETTINGS("系统设置"),
    BATTERY("电量伪装"),
    DENSITY("显示密度"),
    SIZE("显示分辨率"),
    SUSPEND("应用冻结"),
    HIDE("应用隐藏"),
    VOLUME("音量"),
}

fun interface AnurOutputParser {
    /** 把命令 stdout 解析成给脚本的结构（对象 / 数组 / 字符串 / 数字）。 */
    fun parse(stdout: String): Any?
}

/** 能力标签的完整规格。 */
class AnurCapabilitySpec(
    val tag: String,
    val risk: AnurRisk,
    val summary: String,
    val args: Map<String, AnurArg> = emptyMap(),
    val exec: AnurExec,
    val hostHandler: String? = null,
    val routes: List<AnurCommandRoute> = emptyList(),
    val providers: List<AnurProvider> = emptyList(),
    val revert: AnurRevertSpec? = null,
    val minSdk: Int = 1,
    /** 真机适配备注：详情页 / 自检用的人话。 */
    val deviceNote: String? = null,
    val parse: AnurOutputParser? = null,
) {
    init {
        require(tag.length <= 32) { "标签过长：$tag" }
        require(exec == AnurExec.SHELL || hostHandler != null) { "宿主能力必须有通道名：$tag" }
        require(exec == AnurExec.HOST || (routes.isNotEmpty() && providers.isNotEmpty())) { "shell 能力必须有路由与权限源：$tag" }
    }

    /** 写系统状态的能力带 [revert]（清单据此要求 autoRevert）；其余不带。 */
    val writesState: Boolean get() = revert != null

    val riskBadge: String get() = risk.label.substringBefore(" ·")

    fun routeFor(args: Map<String, String>): AnurCommandRoute? = routes.firstOrNull { it.matches(args) }

    fun arg(name: String): AnurArg? = args[name]
}

/** 能力标签注册表的只读视图（清单校验、详情页都用它）。 */
interface AnurCapabilityLookup {
    fun knows(tag: String): Boolean
    fun risk(tag: String): AnurRisk
    fun writesState(tag: String): Boolean
    fun find(tag: String): AnurCapabilitySpec?
}

sealed interface AnurArgsResult {
    data class Ok(val args: Map<String, String>, val summary: String) : AnurArgsResult
    data class Bad(val reason: String) : AnurArgsResult
}

/** 参数强校验：JS 值 → 规范字符串。校验不过直接拒，不做猜测性修正。 */
object AnurArgs {

    private val PACKAGE = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$")
    private val KEY = Regex("^[a-z][a-z0-9_]{0,95}$")
    private val VALUE = Regex("^[A-Za-z0-9._:/=+@-]{1,256}$")
    /** 事件名：短名，或订阅别人时的全名 `<模块 id>:<短名>`（模块 id 最长 255，所以总长放宽）。 */
    private val EVENT = Regex("^[a-z0-9][a-z0-9_.:-]{0,319}$")

    /** settings.*.write 禁止触碰的键：动了会让设备更「裸奔」，模块没有资格。 */
    val PROTECTED_SETTING_KEYS: Set<String> = setOf(
        "adb_enabled", "adb_wifi_enabled", "development_settings_enabled", "verifier_verify_adb_installs",
        "package_verifier_enable", "package_verifier_user_consent", "install_non_market_apps",
        "accessibility_enabled", "enabled_accessibility_services", "touch_exploration_enabled",
        "always_on_vpn_app", "always_on_vpn_lockdown", "device_provisioned", "trusted_sound_output",
        "low_power", "hide_error_dialogs",
    )

    /** 系统核心应用的包前缀：模块无权冻结 / 隐藏。 */
    val PROTECTED_PACKAGE_PREFIXES: List<String> = listOf("com.android.", "com.google.android.")

    fun validate(
        spec: AnurCapabilitySpec,
        raw: Map<String, Any?>,
        extraProtected: Set<String> = emptySet(),
        selfPackageName: String? = null,
    ): AnurArgsResult {
        raw.keys.forEach { key ->
            if (key !in spec.args) return AnurArgsResult.Bad("未知参数「$key」（只接受 ${spec.args.keys.joinToString(" ")}）")
        }
        val canonical = LinkedHashMap<String, String>()
        spec.args.values.forEach { arg ->
            val supplied = raw[arg.name]
            if (supplied == null) {
                arg.default?.let { canonical[arg.name] = it }
                return@forEach
            }
            val value = coerce(arg, supplied) ?: return AnurArgsResult.Bad("参数 ${arg.name} 取值不合法：期望 ${arg.helpText()}")
            policyProblem(spec, arg, value, extraProtected, selfPackageName)?.let { return AnurArgsResult.Bad(it) }
            canonical[arg.name] = value
        }
        spec.args.values.filter { it.required && it.name !in canonical }.forEach {
            return AnurArgsResult.Bad("缺少必填参数 ${it.name}")
        }
        return AnurArgsResult.Ok(canonical, summarize(spec, canonical))
    }

    private fun coerce(arg: AnurArg, supplied: Any?): String? = when (arg.type) {
        AnurArgType.INT -> {
            val n = when (supplied) {
                is Number -> supplied.toDouble().takeIf { it.isFinite() && it == Math.rint(it) }?.toLong()
                is String -> supplied.trim().toLongOrNull() ?: supplied.trim().toDoubleOrNull()?.takeIf { it == Math.rint(it) }?.toLong()
                else -> null
            }
            n?.takeIf { v -> (arg.min?.let { v >= it } ?: true) && (arg.max?.let { v <= it } ?: true) }?.toString()
        }
        AnurArgType.BOOL -> when (supplied) {
            is Boolean -> supplied.toString()
            is String -> supplied.takeIf { it == "true" || it == "false" }
            else -> null
        }
        AnurArgType.ENUM -> (supplied as? String)?.takeIf { it in arg.options.orEmpty() }
        AnurArgType.TEXT -> (supplied as? String)?.takeIf {
            it.isNotEmpty() && it.length <= arg.maxLength && it.none { ch -> ch.isISOControl() && ch != '\n' && ch != '\t' }
        }
        AnurArgType.PACKAGE -> (supplied as? String)?.takeIf { it.length in 3..255 && PACKAGE.matches(it) }
        AnurArgType.KEY -> (supplied as? String)?.takeIf { KEY.matches(it) }
        AnurArgType.VALUE -> (supplied as? String)?.takeIf { VALUE.matches(it) }
            ?: (supplied as? Number)?.toLong()?.toString()?.takeIf { VALUE.matches(it) }
        AnurArgType.URL -> (supplied as? String)?.takeIf(::isHttpsUrl)
        AnurArgType.EVENT -> (supplied as? String)?.takeIf { EVENT.matches(it) }
    }

    /** 只放行 https、无用户信息、无片段、无控制字符与引号的地址。 */
    fun isHttpsUrl(raw: String): Boolean {
        if (raw.length > 2048 || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' || it == '"' || it == '\'' }) return false
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return false
        }
        val queryClean = uri.rawQuery?.none { it == '\\' || it == '"' || it == '\'' } ?: true
        return uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            uri.rawFragment == null && queryClean
    }

    fun isProtectedPackage(pkg: String, extraProtected: Set<String>, selfPackageName: String?): Boolean =
        pkg == selfPackageName || pkg in extraProtected || PROTECTED_PACKAGE_PREFIXES.any(pkg::startsWith)

    /**
     * 设防策略只拦「写」的能力：查一个系统应用装没装、读一眼 adb 开关，都不会改变
     * 设备状态，没有拦的理由；冻结 / 隐藏 / 改设置则连碰都不让碰。
     */
    private fun policyProblem(
        spec: AnurCapabilitySpec,
        arg: AnurArg,
        value: String,
        extraProtected: Set<String>,
        selfPackageName: String?,
    ): String? {
        if (!spec.writesState) return null
        return when (arg.type) {
            AnurArgType.KEY -> if (value in PROTECTED_SETTING_KEYS) "「$value」是受保护的系统设置，模块没有资格修改" else null
            AnurArgType.PACKAGE -> if (isProtectedPackage(value, extraProtected, selfPackageName)) {
                "不允许对「$value」执行该操作（系统核心应用、桌面或宿主自身受保护）"
            } else null
            else -> null
        }
    }

    private fun summarize(spec: AnurCapabilitySpec, args: Map<String, String>): String =
        args.entries.joinToString(" ") { (k, v) ->
            val shown = when (spec.arg(k)?.type) {
                AnurArgType.TEXT, AnurArgType.URL -> "（${v.length} 字）"
                else -> v
            }
            "$k=$shown"
        }

    /** POSIX 单引号包裹；值里的单引号按 `'\''` 拆开（旧值来自设备，不能假设它干净）。 */
    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /**
     * 填模板：只替换已声明的占位符，VALUE 与回滚用的 [VALUE_PLACEHOLDER] 一律单引号包裹。
     * 填完还留有 `{…}` 即模板用了没给的参数 —— 返回 null，绝不把占位符原样交给 shell。
     */
    fun render(template: String, spec: AnurCapabilitySpec, args: Map<String, String>): String? {
        var out = template
        args.forEach { (k, v) ->
            val arg = spec.arg(k)
            val replacement = if (arg?.type == AnurArgType.VALUE || k == VALUE_PLACEHOLDER) shellQuote(v) else arg?.commandValue(v) ?: v
            out = out.replace("{$k}", replacement)
        }
        return if ('{' in out || '}' in out) null else out
    }

    /** 回滚模板里代表旧值的占位符名；它不属于任何能力的参数表，只由网关在回滚时填入。 */
    const val VALUE_PLACEHOLDER = "value"

    /**
     * 从设备读回的旧值能不能安全地写回去：有界、不含控制字符。单引号包裹已经能挡住
     * 元字符，但含换行的值写回去多半不是用户要的，这种情况宁可拒绝修改。
     */
    fun isRestorable(text: String): Boolean = text.length in 1..256 && text.none { it.isISOControl() }
}

/**
 * 能力标签注册表（v1）。标签语法 FROZEN：点分小写、2–4 段（`<domain>[.<sub>.]<verb>`），长度 ≤ 32；
 * 新增标签走 GOVERNANCE，不在这里随手加。
 *
 * 域：ui / net / media / bus / settings / display / pkg / device。每个标签都标明风险、
 * 参数 schema、命令路由、回滚规格 —— 模块作者写代码前就知道自己的模块能在什么
 * 设备上跑，而不是靠试。没有任何标签等价于「任意 shell」。
 */
object AnurCapabilities : AnurCapabilityLookup {

    private val SHELL_PROVIDERS = listOf(AnurProvider.ROOT, AnurProvider.SHIZUKU)

    private val VOLUME_STREAMS = mapOf("ring" to "2", "media" to "3", "alarm" to "4")
    private const val VOLUME_CMD = "cmd media_session volume --stream {stream}"

    private val TONES = listOf(
        "beep", "ack", "nack", "prompt",
        "dtmf0", "dtmf1", "dtmf2", "dtmf3", "dtmf4", "dtmf5", "dtmf6", "dtmf7", "dtmf8", "dtmf9", "dtmfstar", "dtmfpound",
    )

    // ── 输出解析 ─────────────────────────────────────────────────────────
    // 这些解析器必须声明在 ALL 之前：ALL 构建时会用到它们，而对象属性在自己
    // 初始化之前读到的是 null —— 顺序摆错，所有 read 标签的 parse 会悄悄变 null。

    /** `settings get`：`null` 表示未设置。 */
    private val SETTING = AnurOutputParser { out ->
        out.trim().lines().lastOrNull()?.trim().orEmpty().takeUnless { it.isEmpty() || it == "null" }
    }

    private val BATTERY_FIELDS = mapOf(
        "level" to "level", "scale" to "scale", "status" to "status", "health" to "health",
        "voltage" to "voltage", "temperature" to "temperature", "plugged" to "plugged",
    )

    private val BATTERY_STATUS = AnurOutputParser { out ->
        val map = LinkedHashMap<String, Any?>()
        out.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) return@forEach
            val key = line.substring(0, idx).trim()
            val raw = line.substring(idx + 1).trim()
            when {
                key in BATTERY_FIELDS -> (BATTERY_FIELDS.getValue(key) to (raw.toIntOrNull() ?: raw)).let { (k, v) -> map[k] = v }
                key == "AC powered" -> map["acPowered"] = raw == "true"
                key == "USB powered" -> map["usbPowered"] = raw == "true"
                key == "Wireless powered" -> map["wirelessPowered"] = raw == "true"
                key == "technology" -> map["technology"] = raw
                else -> Unit
            }
        }
        val level = map["level"] as? Int
        val scale = map["scale"] as? Int
        if (level != null && scale != null && scale > 0) map["levelPercent"] = level * 100 / scale
        (map["temperature"] as? Int)?.let { map["temperatureC"] = it / 10.0 }
        map
    }

    private val PACKAGE_INFO = AnurOutputParser { out ->
        if (out.contains("Unable to find package")) {
            mapOf("installed" to false)
        } else {
            mapOf(
                "installed" to true,
                "versionName" to Regex("versionName=([^\\s]+)").find(out)?.groupValues?.get(1),
                "versionCode" to Regex("versionCode=(\\d+)").find(out)?.groupValues?.get(1)?.toLongOrNull(),
                "targetSdk" to Regex("targetSdk=(\\d+)").find(out)?.groupValues?.get(1)?.toLongOrNull(),
            )
        }
    }

    private val PACKAGE_LIST = AnurOutputParser { out ->
        out.lineSequence().mapNotNull { line ->
            line.trim().takeIf { it.startsWith("package:") }?.removePrefix("package:")?.trim()
        }.toList()
    }

    val ALL: Map<String, AnurCapabilitySpec> = listOf(
        // ── L0 · 宿主实现 ──────────────────────────────────────────────────
        host("ui.toast", "弹一条短提示", "toast", AnurArg("text", AnurArgType.TEXT, maxLength = 120)),
        host(
            "ui.haptic", "让设备震一下", "haptic",
            AnurArg("pattern", AnurArgType.ENUM, options = listOf("light", "medium", "heavy", "tick", "double"), default = "medium"),
        ),
        host(
            "ui.notify", "发一条通知", "notify",
            AnurArg("title", AnurArgType.TEXT, maxLength = 40),
            AnurArg("text", AnurArgType.TEXT, maxLength = 160),
        ),
        host(
            "ui.open", "打开链接或应用", "open",
            AnurArg("url", AnurArgType.URL, required = false),
            AnurArg("package", AnurArgType.PACKAGE, required = false),
        ),
        host(
            "net.fetch", "发起一次 HTTPS GET 请求", "fetch",
            AnurArg("url", AnurArgType.URL),
            AnurArg("maxBytes", AnurArgType.INT, required = false, default = "65536", min = 256, max = 262_144),
        ),
        host(
            "media.tone", "播放一个提示音", "tone",
            AnurArg("tone", AnurArgType.ENUM, options = TONES, default = "beep"),
            AnurArg("durationMs", AnurArgType.INT, required = false, default = "300", min = 50, max = 2000),
        ),
        host(
            "bus.emit", "向总线发一条消息", "bus.emit",
            AnurArg("event", AnurArgType.EVENT),
            AnurArg("payload", AnurArgType.TEXT, required = false, default = "{}", maxLength = 4096),
        ),
        host("bus.subscribe", "订阅总线事件", "bus.subscribe", AnurArg("event", AnurArgType.EVENT)),
        // ── L0 · 只读命令 ──────────────────────────────────────────────────
        read("settings.global.read", "读 global 设置", "settings get global {key}", AnurArgType.KEY),
        read("settings.secure.read", "读 secure 设置", "settings get secure {key}", AnurArgType.KEY),
        read("settings.system.read", "读 system 设置", "settings get system {key}", AnurArgType.KEY),
        read("display.brightness.read", "读屏幕亮度", "settings get system screen_brightness"),
        read("pkg.info", "查应用是否安装与版本", "dumpsys package {package}", AnurArgType.PACKAGE, deviceNote = "输出较大，宿主只截取前 256 KB 解析"),
        read(
            "pkg.list", "列出已安装应用", null,
            routes = listOf(
                AnurCommandRoute(mapOf("thirdParty" to "true"), listOf("cmd package list packages -3")),
                AnurCommandRoute(mapOf("thirdParty" to "false"), listOf("cmd package list packages")),
            ),
            extraArgs = listOf(AnurArg("thirdParty", AnurArgType.BOOL, required = false, default = "true")),
        ),
        read("device.status", "读电量与供电状态", "dumpsys battery"),
        // ── L1 · 写系统状态（自带回滚） ─────────────────────────────────────
        settingsWrite("settings.global.write", "写 global 设置", "global"),
        settingsWrite("settings.secure.write", "写 secure 设置", "secure"),
        settingsWrite("settings.system.write", "写 system 设置", "system"),
        AnurCapabilitySpec(
            tag = "device.battery", risk = AnurRisk.L1, summary = "伪装电量状态",
            args = mapOf("mode" to AnurArg("mode", AnurArgType.ENUM, options = listOf("empty", "low", "unplug", "full", "charging"))),
            exec = AnurExec.SHELL,
            routes = listOf(
                AnurCommandRoute(mapOf("mode" to "empty"), listOf("dumpsys battery unplug", "dumpsys battery set level 5", "dumpsys battery set status 3")),
                AnurCommandRoute(mapOf("mode" to "low"), listOf("dumpsys battery unplug", "dumpsys battery set level 15", "dumpsys battery set status 3")),
                AnurCommandRoute(mapOf("mode" to "unplug"), listOf("dumpsys battery unplug")),
                AnurCommandRoute(mapOf("mode" to "full"), listOf("dumpsys battery set ac 1", "dumpsys battery set level 100", "dumpsys battery set status 5")),
                AnurCommandRoute(mapOf("mode" to "charging"), listOf("dumpsys battery set ac 1", "dumpsys battery set status 2")),
            ),
            providers = SHELL_PROVIDERS,
            revert = AnurRevertSpec(AnurRevertKind.BATTERY, restore = "dumpsys battery reset"),
            deviceNote = "部分 ROM 会自行重置 dumpsys battery，恢复时会再读一次确认",
        ),
        AnurCapabilitySpec(
            tag = "display.density", risk = AnurRisk.L1, summary = "改显示密度（DPI）",
            args = mapOf("dpi" to AnurArg("dpi", AnurArgType.INT, min = 120, max = 640)),
            exec = AnurExec.SHELL,
            routes = listOf(AnurCommandRoute(commands = listOf("wm density {dpi}"))),
            providers = SHELL_PROVIDERS,
            revert = AnurRevertSpec(AnurRevertKind.DENSITY, restore = "wm density reset"),
        ),
        AnurCapabilitySpec(
            tag = "media.volume", risk = AnurRisk.L1, summary = "设一路音量",
            args = mapOf(
                "stream" to AnurArg("stream", AnurArgType.ENUM, options = VOLUME_STREAMS.keys.toList(), commandValues = VOLUME_STREAMS),
                "level" to AnurArg("level", AnurArgType.INT, min = 0, max = 25),
            ),
            exec = AnurExec.SHELL,
            routes = listOf(AnurCommandRoute(commands = listOf("$VOLUME_CMD --set {level}"))),
            providers = SHELL_PROVIDERS,
            revert = AnurRevertSpec(
                AnurRevertKind.VOLUME, restore = "$VOLUME_CMD --set {value}", read = "$VOLUME_CMD --get",
                targetArgs = listOf("stream"),
            ),
            minSdk = 28,
            deviceNote = "依赖 Android 9 起的 cmd media_session，更老的系统上不可用",
        ),
        AnurCapabilitySpec(
            tag = "pkg.freeze", risk = AnurRisk.L1, summary = "冻结一个应用（挂起）",
            args = mapOf("package" to AnurArg("package", AnurArgType.PACKAGE)),
            exec = AnurExec.SHELL,
            routes = listOf(AnurCommandRoute(commands = listOf("pm suspend --user 0 {package}"))),
            providers = SHELL_PROVIDERS,
            revert = AnurRevertSpec(AnurRevertKind.SUSPEND, restore = "pm unsuspend --user 0 {package}", targetArgs = listOf("package")),
            deviceNote = "pm suspend 比 disable-user 温和、可逆；桌面与系统核心应用受保护",
        ),
        // ── L2 · 敏感（每次确认） ─────────────────────────────────────────
        AnurCapabilitySpec(
            tag = "pkg.hide", risk = AnurRisk.L2, summary = "隐藏一个应用",
            args = mapOf("package" to AnurArg("package", AnurArgType.PACKAGE)),
            exec = AnurExec.SHELL,
            routes = listOf(AnurCommandRoute(commands = listOf("pm hide --user 0 {package}"))),
            providers = SHELL_PROVIDERS,
            revert = AnurRevertSpec(AnurRevertKind.HIDE, restore = "pm unhide --user 0 {package}", targetArgs = listOf("package")),
        ),
        AnurCapabilitySpec(
            tag = "display.size", risk = AnurRisk.L2, summary = "改显示分辨率",
            args = mapOf(
                "width" to AnurArg("width", AnurArgType.INT, min = 320, max = 4096),
                "height" to AnurArg("height", AnurArgType.INT, min = 320, max = 4096),
            ),
            exec = AnurExec.SHELL,
            routes = listOf(AnurCommandRoute(commands = listOf("wm size {width}x{height}"))),
            providers = SHELL_PROVIDERS,
            revert = AnurRevertSpec(AnurRevertKind.SIZE, restore = "wm size reset"),
            deviceNote = "改分辨率会让部分应用重排；恢复走 reset 而不是旧值",
        ),
    ).associateBy { it.tag }

    val tags: List<AnurCapabilitySpec> get() = ALL.values.toList()

    fun byRisk(risk: AnurRisk): List<AnurCapabilitySpec> = ALL.values.filter { it.risk == risk }

    override fun knows(tag: String): Boolean = ALL.containsKey(tag)

    override fun find(tag: String): AnurCapabilitySpec? = ALL[tag]

    /** 不认识的标签按最保守的风险处理。 */
    override fun risk(tag: String): AnurRisk = ALL[tag]?.risk ?: AnurRisk.L3

    override fun writesState(tag: String): Boolean = ALL[tag]?.writesState ?: false

    // ── 构造辅助 ─────────────────────────────────────────────────────────

    private fun host(tag: String, summary: String, handler: String, vararg args: AnurArg) = AnurCapabilitySpec(
        tag = tag,
        risk = AnurRisk.L0,
        summary = summary,
        args = args.associateBy { it.name },
        exec = AnurExec.HOST,
        hostHandler = handler,
    )

    private fun read(
        tag: String,
        summary: String,
        command: String?,
        argType: AnurArgType? = null,
        routes: List<AnurCommandRoute> = emptyList(),
        extraArgs: List<AnurArg> = emptyList(),
        deviceNote: String? = null,
    ): AnurCapabilitySpec {
        val args = buildList {
            if (argType != null) add(AnurArg(if (argType == AnurArgType.PACKAGE) "package" else "key", argType))
            addAll(extraArgs)
        }
        return AnurCapabilitySpec(
            tag = tag,
            risk = AnurRisk.L0,
            summary = summary,
            args = args.associateBy { it.name },
            // routes 非空时绝不能去碰 command（调用方给的是 null）
            exec = AnurExec.SHELL,
            routes = if (routes.isEmpty()) listOf(AnurCommandRoute(commands = listOf(requireNotNull(command) { "$tag 没有命令" }))) else routes,
            providers = SHELL_PROVIDERS,
            deviceNote = deviceNote,
            parse = when (tag) {
                "device.status" -> BATTERY_STATUS
                "pkg.info" -> PACKAGE_INFO
                "pkg.list" -> PACKAGE_LIST
                else -> SETTING
            },
        )
    }

    private fun settingsWrite(tag: String, summary: String, namespace: String) = AnurCapabilitySpec(
        tag = tag,
        risk = AnurRisk.L1,
        summary = summary,
        args = mapOf(
            "key" to AnurArg("key", AnurArgType.KEY),
            "value" to AnurArg("value", AnurArgType.VALUE),
        ),
        exec = AnurExec.SHELL,
        routes = listOf(AnurCommandRoute(commands = listOf("settings put $namespace {key} {value}"))),
        providers = SHELL_PROVIDERS,
        revert = AnurRevertSpec(
            AnurRevertKind.SETTINGS,
            restore = "settings put $namespace {key} {value}",
            read = "settings get $namespace {key}",
            restoreIfUnset = "settings delete $namespace {key}",
            targetArgs = listOf("key"),
        ),
        deviceNote = "各 ROM 对 secure / system 可写键的范围不同，装后自检会给出实测结果",
    )
}
