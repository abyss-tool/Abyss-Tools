package com.abyss.tools.core.anur

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Tier 1 卡片 DSL（`ui.card`）：模块用 JSON 声明控件，宿主用原生控件渲染。
 *
 * 价值主张在这里 —— 卡片里的每个控件都是宿主自己的 Material 组件，深色模式、
 * 字体缩放、动态取色、折叠屏分屏全部自动继承，模块作者一行适配代码都不用写。
 * 代价是克制：控件只有 [TYPES] 这十种，不认识的一律拒装（而不是悄悄漏画）。
 *
 * 三类数据来源：
 *  - `param`：绑定清单里声明的参数（滑块 / 开关 / 下拉），改了就写回实例参数；
 *  - `bind`：绑定脚本通过 `anur.ui.state({...})` 发布的状态变量，模板形如
 *    `"剩余 {left} 秒"`，花括号里是变量名；
 *  - `action`：按钮触发脚本用 `anur.action(name, fn)` 注册的处理函数。
 */
sealed interface AnurCardItem {
    /** 单行状态头：醒目显示一个状态变量。 */
    data class Status(val bind: String, val label: String?) : AnurCardItem

    data class Slider(val param: String, val label: String?) : AnurCardItem

    data class Switch(val param: String, val label: String?) : AnurCardItem

    data class Select(val param: String, val label: String?) : AnurCardItem

    data class Button(val label: String, val action: String, val tone: String) : AnurCardItem

    /** 横向并排的一组控件（≤ 4 个，不允许再嵌套 row）。 */
    data class Row(val items: List<AnurCardItem>) : AnurCardItem

    data object Divider : AnurCardItem

    data class Note(val text: String?, val bind: String?, val tone: String) : AnurCardItem

    /** 进度条：绑定的状态变量取 0~1（小数）或 0~100（整数）都行。 */
    data class Progress(val bind: String, val label: String?) : AnurCardItem

    /** 多行正文：显示一个状态变量的完整文本。 */
    data class Text(val bind: String) : AnurCardItem
}

object AnurCard {

    const val MAX_ITEMS = 24
    const val MAX_ROW_ITEMS = 4
    const val MAX_BINDINGS = 8

    /** 组件白名单。就这十种，新增控件 = 改规范，必须所有宿主版本同时支持。 */
    val TYPES: List<String> = listOf(
        "status", "slider", "switch", "select", "button", "row", "divider", "note", "progress", "text",
    )

    val BUTTON_TONES: Set<String> = setOf("primary", "secondary", "danger")
    val NOTE_TONES: Set<String> = setOf("info", "warn")

    private val ITEM_KEYS = setOf("type", "bind", "text", "param", "label", "action", "tone", "items")
    /**
     * 绑定占位符 `{name}`。两端花括号都必须转义：Android 用的 ICU 正则会拒绝
     * 未转义的孤立 `}`（PatternSyntaxException），JVM 的 Pattern 却宽容当字面量 ——
     * 漏转义会让本类 `<clinit>` 在 Android 上直接失败（v0.12.98 启动闪退）。
     * internal 仅为单测能钉住 pattern 文本。
     */
    internal val BIND = Regex("\\{([a-z][A-Za-z0-9_]{0,31})\\}")
    private val PARAM = Regex("^[a-z][a-z0-9_]{0,31}$")
    private val ACTION = Regex("^[a-z][A-Za-z0-9_]{0,23}$")

    /** 结构校验：只看卡片自身（不需要清单上下文）。 */
    fun validate(element: JsonElement?, field: String): List<AnurIssue> {
        if (element == null) return emptyList()
        val root = element as? JsonArray
            ?: return listOf(AnurIssue(AnurSeverity.ERROR, field, "card 必须是数组（控件列表）"))
        val issues = mutableListOf<AnurIssue>()
        fun err(f: String, msg: String) {
            issues += AnurIssue(AnurSeverity.ERROR, f, msg)
        }
        if (root.isEmpty()) err(field, "card 至少要有 1 个控件")
        if (root.size > MAX_ITEMS) err(field, "card 最多 $MAX_ITEMS 个顶层控件（当前 ${root.size}）")
        val actions = HashSet<String>()
        root.forEachIndexed { index, item -> validateItem(item, "$field[$index]", issues, inRow = false, actions) }
        return issues
    }

    /** 依赖清单的校验：`param` 必须指向已声明的参数，且控件类型与参数类型要对得上。 */
    fun paramIssues(element: JsonElement?, m: AnurManifest, field: String): List<AnurIssue> {
        val root = element as? JsonArray ?: return emptyList()
        val issues = mutableListOf<AnurIssue>()
        fun visit(items: JsonArray, path: String) {
            items.forEachIndexed { index, item ->
                val obj = item as? JsonObject ?: return@forEachIndexed
                val where = "$path[$index]"
                val type = (obj["type"] as? JsonPrimitive)?.content
                if (type == "row") (obj["items"] as? JsonArray)?.let { visit(it, "$where.items") }
                val name = (obj["param"] as? JsonPrimitive)?.content ?: return@forEachIndexed
                val schema = m.params[name]
                if (schema == null) {
                    issues += AnurIssue(AnurSeverity.ERROR, "$where.param", "「$name」没有在 params 里声明")
                    return@forEachIndexed
                }
                val ok = when (type) {
                    "slider" -> schema.isInt
                    "switch" -> schema.isBool
                    "select" -> schema.isEnum
                    else -> true
                }
                if (!ok) {
                    val want = when (type) { "slider" -> "int"; "switch" -> "bool"; else -> "enum" }
                    issues += AnurIssue(AnurSeverity.ERROR, "$where.param", "「$name」是 ${schema.type} 类型，$type 控件需要 $want")
                }
            }
        }
        visit(root, field)
        return issues
    }

    /** 卡片引用的参数名（去重，保持出现顺序）。 */
    fun paramRefs(element: JsonElement?): List<String> {
        val root = element as? JsonArray ?: return emptyList()
        val out = LinkedHashSet<String>()
        fun visit(items: JsonArray) {
            items.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                if ((obj["type"] as? JsonPrimitive)?.content == "row") (obj["items"] as? JsonArray)?.let(::visit)
                (obj["param"] as? JsonPrimitive)?.content?.let(out::add)
            }
        }
        visit(root)
        return out.toList()
    }

    /**
     * 解析成控件模型。调用前必须已经通过 [validate] 与 [paramIssues]；遇到不合法的
     * 条目直接丢弃（防御），不抛异常 —— 渲染层不该因为清单问题崩溃。
     */
    fun parse(element: JsonElement?): List<AnurCardItem> {
        val root = element as? JsonArray ?: return emptyList()
        return root.mapNotNull { item -> parseItem(item, inRow = false) }
    }

    private fun parseItem(item: JsonElement?, inRow: Boolean): AnurCardItem? {
        val obj = item as? JsonObject ?: return null
        fun text(key: String): String? = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when (text("type")) {
            "status" -> text("bind")?.let { AnurCardItem.Status(it, text("label")) }
            "slider" -> text("param")?.let { AnurCardItem.Slider(it, text("label")) }
            "switch" -> text("param")?.let { AnurCardItem.Switch(it, text("label")) }
            "select" -> text("param")?.let { AnurCardItem.Select(it, text("label")) }
            "button" -> text("label")?.let { label ->
                text("action")?.let { AnurCardItem.Button(label, it, text("tone") ?: "primary") }
            }
            "row" -> if (inRow) null else (obj["items"] as? JsonArray)?.let { items ->
                AnurCardItem.Row(items.mapNotNull { parseItem(it, inRow = true) })
            }
            "divider" -> if (inRow) null else AnurCardItem.Divider
            "note" -> {
                val noteText = text("text")
                val bind = text("bind")
                if (noteText == null && bind == null) null else AnurCardItem.Note(noteText, bind, text("tone") ?: "info")
            }
            "progress" -> text("bind")?.let { AnurCardItem.Progress(it, text("label")) }
            "text" -> text("bind")?.let { AnurCardItem.Text(it) }
            else -> null
        }
    }

    /** 模板里的变量名（保持出现顺序，不去重）。 */
    fun bindingNames(template: String): List<String> = BIND.findAll(template).map { it.groupValues[1] }.toList()

    /** 渲染模板：变量缺失或为 null 显示「—」；整数值的 Double 不带小数点。 */
    fun render(template: String, state: Map<String, Any?>): String =
        BIND.replace(template) { m -> format(state[m.groupValues[1]]) }

    fun format(value: Any?): String = when (value) {
        null -> "—"
        is Double -> if (value.isFinite() && value == Math.rint(value)) value.toLong().toString() else value.toString()
        is Float -> format(value.toDouble())
        is Boolean -> if (value) "开" else "关"
        else -> value.toString()
    }

    // ── 校验辅助 ─────────────────────────────────────────────────────────

    private fun validateItem(
        item: JsonElement?,
        field: String,
        issues: MutableList<AnurIssue>,
        inRow: Boolean,
        actions: MutableSet<String>,
    ) {
        fun err(msg: String) {
            issues += AnurIssue(AnurSeverity.ERROR, field, msg)
        }
        val obj = item as? JsonObject ?: return err("控件必须是对象")
        obj.keys.filterNot { it in ITEM_KEYS || it.startsWith("x-") }.forEach { key ->
            err("未知键「$key」（扩展键必须以 x- 开头）")
        }
        val type = stringField(obj, "type", field, issues) ?: return
        if (type !in TYPES) return err("type 必须是 ${TYPES.joinToString(" / ")} 之一（收到「$type」）")
        if (inRow && type == "row") return err("row 里不能再嵌套 row")
        if (inRow && type == "divider") return err("row 里不放分隔线")

        // button 的文字是必填的 label（≤ 16），在它自己的分支里校验；其余控件的 label 是可选标题
        if (type != "button" && type != "row" && type != "divider" && type != "text") {
            optionalText(obj, "label", 24, field, issues, allowNewline = false)
        }
        when (type) {
            "status", "progress" -> {
                val bind = stringField(obj, "bind", field, issues) ?: return
                checkTemplate(bind, "$field.bind", issues)
            }
            "text" -> {
                val bind = stringField(obj, "bind", field, issues) ?: return
                checkTemplate(bind, "$field.bind", issues)
            }
            "slider", "switch", "select" -> {
                val param = stringField(obj, "param", field, issues) ?: return
                if (!PARAM.matches(param)) err("param「$param」不合法（^[a-z][a-z0-9_]{0,31}$）")
            }
            "button" -> {
                val text = stringField(obj, "label", field, issues) ?: return
                if (text.isBlank() || text.length > 16) err("按钮文字长度 1~16")
                val action = stringField(obj, "action", field, issues) ?: return
                if (!ACTION.matches(action)) err("action「$action」不合法（^[a-z][A-Za-z0-9_]{0,23}$）")
                if (!actions.add(action)) err("action「$action」在卡片里重复")
                obj["tone"]?.let { tone ->
                    val value = (tone as? JsonPrimitive)?.content ?: return@let err("tone 必须是字符串")
                    if (value !in BUTTON_TONES) err("tone 只能是 ${BUTTON_TONES.joinToString(" / ")}")
                }
            }
            "row" -> {
                val items = obj["items"]
                if (items !is JsonArray) return err("row 必须带 items 数组")
                if (items.size < 2 || items.size > MAX_ROW_ITEMS) err("row 里放 2~$MAX_ROW_ITEMS 个控件（当前 ${items.size}）")
                items.forEachIndexed { index, child -> validateItem(child, "$field.items[$index]", issues, inRow = true, actions) }
            }
            "divider" -> Unit
            "note" -> {
                val text = optionalText(obj, "text", 120, field, issues, allowNewline = true)
                val bind = optionalText(obj, "bind", 120, field, issues, allowNewline = false)
                if ((text == null) == (bind == null)) err("note 需要且只能有 text（静态文字）或 bind（状态变量模板）之一")
                bind?.let { checkTemplate(it, "$field.bind", issues) }
                obj["tone"]?.let { tone ->
                    val value = (tone as? JsonPrimitive)?.content ?: return@let err("note 的 tone 只能是 info / warn")
                    if (value !in NOTE_TONES) err("note 的 tone 只能是 ${NOTE_TONES.joinToString(" / ")}")
                }
            }
        }
    }

    /** 必填字符串键。 */
    private fun stringField(obj: JsonObject, key: String, field: String, issues: MutableList<AnurIssue>): String? {
        val raw = obj[key] ?: run {
            issues += AnurIssue(AnurSeverity.ERROR, "$field.$key", "缺少必填的 $key")
            return null
        }
        val value = (raw as? JsonPrimitive)?.takeIf { it.isString }?.content ?: run {
            issues += AnurIssue(AnurSeverity.ERROR, "$field.$key", "$key 必须是字符串")
            return null
        }
        return value
    }

    private fun optionalText(
        obj: JsonObject,
        key: String,
        max: Int,
        field: String,
        issues: MutableList<AnurIssue>,
        allowNewline: Boolean,
    ): String? {
        val raw = obj[key] ?: return null
        val value = (raw as? JsonPrimitive)?.takeIf { it.isString }?.content ?: run {
            issues += AnurIssue(AnurSeverity.ERROR, "$field.$key", "$key 必须是字符串")
            return null
        }
        if (value.isBlank()) issues += AnurIssue(AnurSeverity.ERROR, "$field.$key", "$key 不能是空白")
        if (value.length > max) issues += AnurIssue(AnurSeverity.ERROR, "$field.$key", "$key 不超过 $max 字")
        if (value.any { it.isISOControl() && !(allowNewline && it == '\n') }) {
            issues += AnurIssue(AnurSeverity.ERROR, "$field.$key", "$key 含控制字符")
        }
        return value
    }

    /** 绑定模板：至少一个变量，花括号必须全是合法变量名。 */
    private fun checkTemplate(template: String, field: String, issues: MutableList<AnurIssue>) {
        if (template.length > 120) issues += AnurIssue(AnurSeverity.ERROR, field, "模板不超过 120 字")
        val names = bindingNames(template)
        if (names.isEmpty()) issues += AnurIssue(AnurSeverity.ERROR, field, "绑定模板至少要有一个 {变量}，如 \"剩余 {left} 秒\"")
        if (names.toSet().size > MAX_BINDINGS) issues += AnurIssue(AnurSeverity.ERROR, field, "一个模板最多绑定 $MAX_BINDINGS 个变量")
        val leftover = BIND.replace(template, "")
        if ('{' in leftover || '}' in leftover) {
            issues += AnurIssue(AnurSeverity.ERROR, field, "模板里有不完整的花括号；变量名需 ^[a-z][A-Za-z0-9_]{0,31}$")
        }
    }
}
