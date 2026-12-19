package com.abyss.tools.core.anur

import com.abyss.tools.core.common.SemVer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** 作者身份 = 签名公钥（`ed25519:<Base64 32 字节>`），没有账号体系。 */
@Serializable
data class AnurAuthor(val name: String, val key: String)

/**
 * 参数（「可调旋钮」）。`type` 目前三种：`int`（min/max/step）、`enum`（values）、
 * `bool`；类型集是 OPEN 的 —— 宿主遇到不认识的类型按 ERROR 拒装，而不是悄悄
 * 生成一个错的控件。
 */
@Serializable
data class AnurParam(
    val type: String,
    val label: String? = null,
    val default: JsonElement? = null,
    val min: JsonElement? = null,
    val max: JsonElement? = null,
    val step: JsonElement? = null,
    val values: List<String>? = null,
    val unit: String? = null,
    val hint: String? = null,
) {
    val isInt: Boolean get() = type == "int"
    val isEnum: Boolean get() = type == "enum"
    val isBool: Boolean get() = type == "bool"

    private fun number(raw: JsonElement?): Int? = (raw as? JsonPrimitive)?.intOrNull

    fun intMin(): Int? = number(min)
    fun intMax(): Int? = number(max)
    fun intStep(): Int? = number(step) ?: 1

    /** schema 自身的默认值（非法即 null，由清单校验报错）。 */
    fun defaultText(): String? = default?.let { coerce(it) }

    /**
     * 参数值统一按「呈现文本」存取：int → 十进制，bool → true/false，enum → 原值。
     * null（含 JSON null）表示未设置；超出 min/max 或不在 values 里返回 null。
     */
    fun coerce(raw: JsonElement?): String? {
        if (raw == null || raw is JsonNull) return null
        val p = raw as? JsonPrimitive ?: return null
        return when {
            isInt -> p.intOrNull?.takeIf { v ->
                (intMin()?.let { v >= it } ?: true) && (intMax()?.let { v <= it } ?: true)
            }?.toString()
            isBool -> p.booleanOrNull?.toString()
            isEnum -> p.content.takeIf { p.isString && (values == null || it in values) }
            else -> null
        }
    }

    /** 呈现文本 → 清单值（写回实例参数时用）：int 给数字、bool 给布尔，脚本侧拿到的不是字符串。 */
    fun toElement(text: String): JsonElement? = coerce(JsonPrimitive(text))?.let { v ->
        when {
            isInt -> v.toIntOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(v)
            isBool -> v.toBooleanStrictOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(v)
            else -> JsonPrimitive(v)
        }
    }
}

/**
 * 入口（face）：一个包多张脸。`session` = 模块库里打开的页面；`action` = 一个
 * 点了就生效的按钮；`tile` / `share` / `widget` 在 SPEC-1 里是 OPEN 形态，
 * 宿主解析并展示但 v1 不注册系统入口。
 */
@Serializable
data class AnurFace(
    val id: String,
    val mode: String,
    val label: String? = null,
    val entry: String? = null,
    val params: Map<String, JsonElement>? = null,
    val icon: String? = null,
    val mime: List<String>? = null,
    val ui: AnurUi? = null,
)

/** 实例（「预设档位」）：同一模块的多个参数预设，各自独立存储、各自出现在模块库。 */
@Serializable
data class AnurInstance(
    val id: String,
    val name: String,
    val params: Map<String, JsonElement> = emptyMap(),
    val autoRevert: Int? = null,
)

/**
 * 降级链：当 [on]（一个已声明的能力标签）在当前权限源下不可用时的 B 计划。
 * `degrade` 继续运行但 UI 显示「降级模式」；`switch` 换一个入口；`abort` 明确失败。
 */
@Serializable
data class AnurFallback(
    val on: String,
    @SerialName("do") val action: String,
    val params: Map<String, JsonElement>? = null,
)

/** UI 声明：Tier 0（仅参数）/ Tier 1（`card` 卡片 DSL）/ Tier 2（`panel` webui）。 */
@Serializable
data class AnurUi(
    val panel: String? = null,
    val icon: String? = null,
    val card: JsonElement? = null,
    val fullscreen: Boolean = false,
) {
    val tier: Int
        get() = when {
            panel != null -> 2
            card != null -> 1
            else -> 0
        }
}

/**
 * `manifest.json`：能力声明，唯一可信入口。
 *
 * FROZEN：[spec] [id] [name] [version] [kind] [entry] [capabilities] [triggers]
 * [author] [autoRevert]（写系统状态时必填）；OPEN：[runtime]、[params] 的类型集、
 * [faces] [instances] [ephemeral] [selftest] [fallback] [ui]；其余顶层键必须
 * `x-` 前缀且不承诺兼容。
 *
 * `capabilities` 是唯一的权限来源：不存在 `"*"`，不存在运行时申请。
 */
@Serializable
data class AnurManifest(
    val spec: Int,
    val id: String,
    val name: String,
    val version: String,
    val kind: String,
    val runtime: String = "rhino",
    val entry: String,
    val capabilities: List<String> = emptyList(),
    val triggers: List<String> = emptyList(),
    val author: AnurAuthor,
    val params: Map<String, AnurParam> = emptyMap(),
    val autoRevert: Int? = null,
    val faces: List<AnurFace>? = null,
    val instances: List<AnurInstance>? = null,
    val ephemeral: Boolean = false,
    val selftest: String? = null,
    val fallback: AnurFallback? = null,
    val ui: AnurUi = AnurUi(),
) {
    val kindLabel: String
        get() = when (kind) {
            "toy" -> "玩具"
            "game" -> "游戏"
            else -> "工具"
        }

    val isEphemeral: Boolean get() = ephemeral

    /** session 入口：faces 声明时取 mode=session 那一张，否则由 entry 推导一张默认脸。 */
    fun sessionFace(): AnurFace? =
        faces?.firstOrNull { it.mode == "session" }
            ?: if (faces == null) AnurFace(id = "default", mode = "session", entry = entry) else null

    fun actionFaces(): List<AnurFace> = faces?.filter { it.mode == "action" } ?: emptyList()

    fun tileFace(): AnurFace? = faces?.firstOrNull { it.mode == "tile" }

    fun faceById(id: String): AnurFace? = faces?.firstOrNull { it.id == id }

    /** 哪张脸生效就用哪张脸的 UI；该脸没声明时回落到顶层 ui。 */
    fun uiFor(face: AnurFace?): AnurUi = face?.ui ?: ui

    /** 公钥原始 32 字节的 Base64（去掉 `ed25519:` 前缀）。 */
    fun authorKeyBase64(): String = author.key.removePrefix(AnurSpec.AUTHOR_KEY_PREFIX)

    /** 该次运行实际生效的回滚时限：实例预设优先，其次模块级。 */
    fun autoRevertSecondsFor(instance: AnurInstance?): Int? = instance?.autoRevert ?: autoRevert
}

/** 清单问题：ERROR 拒装；WARNING 只提示。 */
enum class AnurSeverity { ERROR, WARNING }

data class AnurIssue(
    val severity: AnurSeverity,
    val field: String,
    val message: String,
) {
    val isError: Boolean get() = severity == AnurSeverity.ERROR
    override fun toString(): String = "$field：$message"
}

sealed interface AnurManifestParseResult {
    data class Ok(val manifest: AnurManifest, val warnings: List<AnurIssue>) : AnurManifestParseResult
    data class Invalid(val issues: List<AnurIssue>) : AnurManifestParseResult
}

/**
 * 清单解析：先做顶层键与嵌套键的「白名单 + x- 前缀」检查（未知键是结构错误，
 * 而不是被静默忽略 —— 被忽略的键往往是作者以为生效了的配置），再解码、再结构校验。
 */
object AnurManifestParser {

    private val DECODER = Json { ignoreUnknownKeys = true; isLenient = false }

    fun parse(bytes: ByteArray): AnurManifestParseResult {
        if (bytes.isEmpty()) return invalid("manifest.json", "清单为空")
        if (bytes.size > AnurSpec.MAX_MANIFEST_BYTES) {
            return invalid("manifest.json", "清单超过 ${AnurSpec.MAX_MANIFEST_BYTES} 字节")
        }
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            return invalid("manifest.json", "不是合法的 UTF-8")
        }
        if ('\u0000' in text) return invalid("manifest.json", "含 NUL 字符")
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            return invalid("manifest.json", "不是合法 JSON：${e.message?.take(120) ?: e::class.simpleName}")
        }
        if (root !is JsonObject) return invalid("manifest.json", "顶层必须是对象")

        val issues = mutableListOf<AnurIssue>()
        checkKeys(root, AnurSpec.MANIFEST_KEYS, "manifest", issues)
        (root["author"] as? JsonObject)?.let { checkKeys(it, AUTHOR_KEYS, "author", issues) }
        (root["ui"] as? JsonObject)?.let { checkKeys(it, UI_KEYS, "ui", issues) }
        (root["fallback"] as? JsonObject)?.let { checkKeys(it, FALLBACK_KEYS, "fallback", issues) }
        (root["params"] as? JsonObject)?.forEach { (name, schema) ->
            (schema as? JsonObject)?.let { checkKeys(it, PARAM_KEYS, "params.$name", issues) }
        }
        (root["faces"] as? JsonArray)?.forEach { face ->
            (face as? JsonObject)?.let { checkKeys(it, FACE_KEYS, "faces[]", issues) }
        }
        (root["instances"] as? JsonArray)?.forEach { inst ->
            (inst as? JsonObject)?.let { checkKeys(it, INSTANCE_KEYS, "instances[]", issues) }
        }
        if (issues.isNotEmpty()) return AnurManifestParseResult.Invalid(issues)

        val manifest = try {
            DECODER.decodeFromJsonElement(AnurManifest.serializer(), root)
        } catch (e: kotlinx.serialization.MissingFieldException) {
            return invalid(e.missingFields.joinToString(","), "缺少必填字段")
        } catch (e: Exception) {
            return invalid("manifest", "字段类型不符 ANUR-1：${e.message?.take(160) ?: e::class.simpleName}")
        }
        val problems = AnurManifestValidator.structure(manifest)
        return if (problems.any { it.isError }) {
            AnurManifestParseResult.Invalid(problems)
        } else {
            AnurManifestParseResult.Ok(manifest, problems)
        }
    }

    private val AUTHOR_KEYS = setOf("name", "key")
    private val UI_KEYS = setOf("panel", "icon", "card", "fullscreen")
    private val FALLBACK_KEYS = setOf("on", "do", "params")
    private val PARAM_KEYS = setOf("type", "label", "default", "min", "max", "step", "values", "unit", "hint")
    private val FACE_KEYS = setOf("id", "mode", "label", "entry", "params", "icon", "mime", "ui")
    private val INSTANCE_KEYS = setOf("id", "name", "params", "autoRevert")

    private fun checkKeys(obj: JsonObject, allowed: Set<String>, field: String, out: MutableList<AnurIssue>) {
        obj.keys.filterNot { it in allowed || it.startsWith("x-") }.forEach { key ->
            out += AnurIssue(AnurSeverity.ERROR, field, "未知键「$key」（扩展键必须以 x- 开头）")
        }
    }

    private fun invalid(field: String, message: String) =
        AnurManifestParseResult.Invalid(listOf(AnurIssue(AnurSeverity.ERROR, field, message)))
}

/**
 * 清单校验（FROZEN 字段的全部词法与结构规则）。纯函数、无 IO：
 *  - [structure] 只看清单自身；
 *  - [references] 还要看包内文件与能力标签注册表。
 */
object AnurManifestValidator {

    private val RESERVED_PARAM_NAMES = setOf(
        "self", "id", "name", "version", "kind", "entry", "faces", "instances",
        "then", "constructor", "prototype", "tostring", "valueof",
    )

    fun structure(m: AnurManifest): List<AnurIssue> {
        val issues = mutableListOf<AnurIssue>()
        fun err(field: String, msg: String) {
            issues += AnurIssue(AnurSeverity.ERROR, field, msg)
        }
        val jsEntries = m.runtime != "blueprint"

        if (m.spec != AnurSpec.SPEC) err("spec", "只支持 spec = ${AnurSpec.SPEC}（当前 ${m.spec}）")
        if (!AnurSpec.ID_PATTERN.matches(m.id) || m.id.startsWith('.') || m.id.endsWith('.') || ".." in m.id) {
            err("id", "必须是 3~255 位小写字母 / 数字 / _ / .，反向域名写法，且以字母或数字开头结尾")
        }
        if (m.name.isBlank() || m.name.length > 40 || m.name.any { it.isISOControl() }) {
            err("name", "长度 1~40，不含控制字符")
        }
        if (SemVer.parse(m.version) == null) err("version", "不是语义化版本（如 1.0.0 / 2.3.1-beta.1）")
        if (m.kind !in AnurSpec.KINDS) err("kind", "只能是 tool / toy / game")
        if (m.runtime !in AnurSpec.RUNTIMES) {
            err("runtime", "宿主不认识的运行时「${m.runtime}」（支持 ${AnurSpec.RUNTIMES}）")
        }
        if (!isSafeEntry(m.entry, mustBeJs = jsEntries)) {
            err("entry", "必须是包内相对路径（不含 .. 与绝对路径" + if (jsEntries) "，rhino 模块必须是 .js）" else "）")
        }

        // capabilities：唯一权限来源
        if ("*" in m.capabilities) err("capabilities", "不存在 capabilities: \"*\" —— 逃生门不存在")
        m.capabilities
            .filterNot { AnurSpec.TAG_PATTERN.matches(it) && it.length <= 32 }
            .forEach { err("capabilities", "「$it」不是合法标签（点分小写、2–4 段，长度 ≤ 32）") }
        m.capabilities.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach {
            err("capabilities", "「$it」重复声明")
        }

        // triggers
        val parsed = m.triggers.map(AnurTriggerParser::parse)
        if (AnurTrigger.Manual !in parsed) err("triggers", "必须包含 manual（用户手动触发是最低要求）")
        m.triggers.zip(parsed).filter { (_, t) -> t == null }.forEach { (raw, _) ->
            err("triggers", "无法识别「$raw」（支持 manual / interval:30m / broadcast:ACTION / boot）")
        }
        if (m.isEphemeral && parsed.any { it is AnurTrigger.Interval || it is AnurTrigger.Broadcast || it is AnurTrigger.Boot }) {
            err("triggers", "瞬态模块不允许 daemon 触发器（interval / broadcast / boot）")
        }

        // author
        if (m.author.name.isBlank() || m.author.name.length > 64 || m.author.name.any { it.isISOControl() }) {
            err("author.name", "长度 1~64，不含控制字符")
        }
        if (!AnurSpec.AUTHOR_KEY_PATTERN.matches(m.author.key)) {
            err("author.key", "必须是 ed25519: 前缀的 32 字节 Base64 公钥")
        }

        // params
        m.params.forEach { (name, p) ->
            val f = "params.$name"
            if (!AnurSpec.PARAM_NAME_PATTERN.matches(name) || name in RESERVED_PARAM_NAMES) {
                err(f, "参数名必须 ^[a-z][a-z0-9_]{0,31}$ 且不是保留字")
            }
            if (p.type !in AnurSpec.PARAM_TYPES) {
                err("$f.type", "只支持 int / enum / bool")
                return@forEach
            }
            if ((p.label?.length ?: 0) > 24) err("$f.label", "标题不超过 24 字")
            if (p.default != null && p.defaultText() == null) err("$f.default", "默认值不在 schema 允许范围内")
            when (p.type) {
                "int" -> {
                    if (p.min != null && p.intMin() == null) err("$f.min", "int 的 min 必须是整数")
                    if (p.max != null && p.intMax() == null) err("$f.max", "int 的 max 必须是整数")
                    if (p.step != null && (p.intStep() == null || p.intStep()!! <= 0)) err("$f.step", "int 的 step 必须是正整数")
                    val min = p.intMin()
                    val max = p.intMax()
                    if (min != null && max != null && min >= max) err(f, "min 必须小于 max")
                }
                "enum" -> {
                    val values = p.values.orEmpty()
                    if (values.isEmpty() || values.size > 32) err("$f.values", "enum 需要 1~32 个候选项")
                    values.filter { it.isBlank() || it.length > 40 }.forEach { err("$f.values", "候选项长度 1~40") }
                    values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { err("$f.values", "候选项「$it」重复") }
                }
                "bool" -> Unit
            }
        }

        // autoRevert
        if (m.autoRevert != null && (m.autoRevert <= 0 || m.autoRevert > MAX_AUTO_REVERT_SECONDS)) {
            err("autoRevert", "取值 1~$MAX_AUTO_REVERT_SECONDS 秒（写系统状态时必填）")
        }
        m.instances.orEmpty().forEach { inst ->
            if (inst.autoRevert != null && (inst.autoRevert <= 0 || inst.autoRevert > MAX_AUTO_REVERT_SECONDS)) {
                err("instances.${inst.id}.autoRevert", "取值 1~$MAX_AUTO_REVERT_SECONDS 秒")
            }
        }

        // faces
        m.faces?.let { faces ->
            val sessionCount = faces.count { it.mode == "session" }
            if (sessionCount != 1) err("faces", "必须且只能有一个 session 入口（当前 $sessionCount 个）")
            if (faces.count { it.mode == "action" } > 4) err("faces", "action 入口最多 4 个")
            faces.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys.forEach { err("faces", "id「$it」重复") }
            faces.forEach { face ->
                val f = "faces.${face.id}"
                if (!AnurSpec.FACE_ID_PATTERN.matches(face.id)) err("$f.id", "入口 id 必须 ^[a-z0-9][a-z0-9_-]{0,31}$")
                if (face.mode !in AnurSpec.FACE_MODES) err("$f.mode", "只支持 ${AnurSpec.FACE_MODES}")
                if (face.mode == "action" && face.label.isNullOrBlank()) err("$f.label", "action 入口必须有 label（按钮文字）")
                face.entry?.let { if (!isSafeEntry(it, mustBeJs = jsEntries)) err("$f.entry", "不是包内安全的相对路径") }
                face.params?.forEach { (k, v) -> paramRefIssue(m, k, v, "$f.params")?.let(issues::add) }
                face.ui?.let { ui ->
                    ui.panel?.let { if (!isSafeEntry(it, mustBeJs = false)) err("$f.ui.panel", "不是包内安全的相对路径") }
                    ui.card?.let {
                        issues += AnurCard.validate(it, "$f.ui.card")
                        issues += AnurCard.paramIssues(it, m, "$f.ui.card")
                    }
                }
            }
            if (m.isEphemeral && faces.any { it.mode != "session" && it.mode != "action" }) {
                err("faces", "瞬态模块不允许 tile / share / widget 入口")
            }
        }

        // instances
        m.instances?.let { instances ->
            if (instances.size > 8) err("instances", "最多 8 个实例")
            instances.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys.forEach { err("instances", "id「$it」重复") }
            instances.forEach { inst ->
                val f = "instances.${inst.id}"
                if (!AnurSpec.FACE_ID_PATTERN.matches(inst.id)) err("$f.id", "实例 id 必须 ^[a-z0-9][a-z0-9_-]{0,31}$")
                if (inst.name.isBlank() || inst.name.length > 24) err("$f.name", "长度 1~24")
                inst.params.forEach { (k, v) -> paramRefIssue(m, k, v, "$f.params")?.let(issues::add) }
            }
        }

        // ui / selftest / fallback
        m.ui.panel?.let { if (!isSafeEntry(it, mustBeJs = false)) err("ui.panel", "不是包内安全的相对路径") }
        m.ui.card?.let {
            issues += AnurCard.validate(it, "ui.card")
            issues += AnurCard.paramIssues(it, m, "ui.card")
        }
        m.ui.icon?.let { if (!isSafeEntry(it, mustBeJs = false)) err("ui.icon", "不是包内安全的相对路径") }
        if (m.ui.fullscreen && m.kind != "game") err("ui.fullscreen", "只有 kind: game 才允许隐藏容器 chrome")
        m.faces.orEmpty().forEach { face -> if (face.ui?.fullscreen == true && m.kind != "game") err("faces.${face.id}.ui.fullscreen", "只有 kind: game 才允许隐藏容器 chrome") }
        m.selftest?.let { if (!isSafeEntry(it, mustBeJs = true)) err("selftest", "必须是包内的 .js 相对路径") }
        m.fallback?.let { fb ->
            if (!AnurSpec.TAG_PATTERN.matches(fb.on)) err("fallback.on", "必须是一个能力标签")
            if (fb.on !in m.capabilities) err("fallback.on", "「${fb.on}」没有在 capabilities 里声明")
            if (fb.action !in AnurSpec.FALLBACK_ACTIONS) err("fallback.do", "只支持 degrade / switch / abort")
            fb.params?.forEach { (k, v) -> paramRefIssue(m, k, v, "fallback.params")?.let(issues::add) }
        }
        return issues
    }

    private const val MAX_AUTO_REVERT_SECONDS = 3600

    /** faces / instances / fallback 里引用的参数必须已声明且取值在 schema 内。 */
    private fun paramRefIssue(m: AnurManifest, key: String, raw: JsonElement?, field: String): AnurIssue? {
        val schema = m.params[key]
            ?: return AnurIssue(AnurSeverity.ERROR, field, "「$key」没有在 params 里声明")
        return if (schema.coerce(raw) == null) AnurIssue(AnurSeverity.ERROR, field, "「$key」的取值不在 schema 允许范围内") else null
    }

    /** 依赖包内文件与能力标签注册表的校验（清单过了 structure 之后调用）。 */
    fun references(
        m: AnurManifest,
        hasFile: (String) -> Boolean,
        capabilities: AnurCapabilityLookup,
    ): List<AnurIssue> {
        val issues = mutableListOf<AnurIssue>()
        fun missing(path: String?, field: String) {
            if (path != null && !hasFile(path)) issues += AnurIssue(AnurSeverity.ERROR, field, "包内没有 $path")
        }
        missing(m.entry, "entry")
        missing(m.selftest, "selftest")
        missing(m.ui.panel, "ui.panel")
        missing(m.ui.icon, "ui.icon")
        m.faces.orEmpty().forEach { face ->
            missing(face.entry, "faces.${face.id}.entry")
            missing(face.icon, "faces.${face.id}.icon")
            missing(face.ui?.panel, "faces.${face.id}.ui.panel")
        }
        m.capabilities.filterNot(capabilities::knows).forEach { tag ->
            issues += AnurIssue(AnurSeverity.ERROR, "capabilities", "「$tag」宿主不认识 —— 需要更新宿主，或该能力尚未实现")
        }
        if (m.capabilities.any(capabilities::writesState) && m.autoRevert == null) {
            issues += AnurIssue(AnurSeverity.ERROR, "autoRevert", "声明了会写系统状态的能力，必须给出自动回滚时限（秒）")
        }
        if (m.isEphemeral) {
            m.capabilities.filter { capabilities.writesState(it) || it == "bus.subscribe" }.forEach {
                issues += AnurIssue(AnurSeverity.ERROR, "capabilities", "瞬态模块不允许「$it」（不允许写系统状态、不允许总线订阅）")
            }
        }
        m.fallback?.let { fb ->
            if (capabilities.knows(fb.on) && capabilities.risk(fb.on) == AnurRisk.L0) {
                issues += AnurIssue(
                    AnurSeverity.WARNING,
                    "fallback.on",
                    "「${fb.on}」是 L0 能力，在任何权限源下都由宿主直接实现，降级链不会触发",
                )
            }
        }
        // 后台触发只放行 L0：定时 / 开机就写系统状态的模块，后台跑到一半必然被拒，提前告诉作者
        if (parsedDaemon(m)) {
            m.capabilities.filter(capabilities::writesState).forEach { tag ->
                issues += AnurIssue(
                    AnurSeverity.WARNING,
                    "triggers",
                    "声明了 interval / boot 触发器：后台运行只放行 L0 能力，「$tag」在后台会被拒绝；需要它请改为手动触发",
                )
            }
        }
        return issues
    }

    private fun parsedDaemon(m: AnurManifest): Boolean = m.triggers.any { raw ->
        AnurTriggerParser.parse(raw).let { it is AnurTrigger.Interval || it is AnurTrigger.Boot }
    }

    /**
     * 入口路径词法：相对、正斜杠、无 `..`、无反斜杠、无控制字符、每段非空且不以点开头；
     * rhino 运行时的入口必须是 .js。
     */
    fun isSafeEntry(path: String, mustBeJs: Boolean): Boolean {
        if (path.isEmpty() || path.length > AnurSpec.MAX_PATH_LENGTH) return false
        if (path.startsWith('/') || path.contains('\\') || path.contains("//") || path.endsWith('/')) return false
        if (path.any { it.isISOControl() }) return false
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." || it.startsWith('.') }) return false
        if (path.endsWith(".anur")) return false
        return !mustBeJs || path.endsWith(".js")
    }
}

/**
 * 参数取值的归一化。运行时拿到的参数是一张「呈现文本」表：int → 十进制、
 * bool → true/false、enum → 原值。取值顺序：靠前的覆盖层优先 → 基准值 → schema 默认值；
 * 任何一层里不合法的值都当没给（而不是悄悄夹到边界上，让作者以为生效了）。
 */
object AnurParamValues {

    /** 把某一层的值按 schema 归一成文本；不合法的丢弃。 */
    fun normalize(m: AnurManifest, raw: Map<String, JsonElement?>): Map<String, String> =
        raw.mapNotNull { (k, v) -> m.params[k]?.coerce(v)?.let { k to it } }.toMap()

    fun resolve(
        m: AnurManifest,
        base: Map<String, String> = emptyMap(),
        vararg overrides: Map<String, JsonElement?>,
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        m.params.forEach { (name, schema) ->
            var merged = base[name]?.let { schema.coerce(JsonPrimitive(it)) }
            overrides.forEach { layer -> merged = layer[name]?.let(schema::coerce) ?: merged }
            val value = merged ?: schema.defaultText()
            if (value != null) out[name] = value
        }
        return out
    }
}
