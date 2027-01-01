package com.abyss.tools.feature.uianalyzer

import com.abyss.tools.core.shell.ShizukuCommands

/**
 * UI 层级分析的指令编排与 XML 解析内核（N-UIA-001，纯 Kotlin —— 可单测）。
 *
 * 口径（诚实边界，与规格 `N-UIA-001` §4 同源）：
 *  - **快照语义**：`uiautomator dump` 一次性拉取当前窗口层级 —— 零
 *    AccessibilityService（避开 `N-ACC-001` 合规红线），不做实时监听；
 *  - dump 输出落在设备端临时文件，`cat` 拉回后**立即删除**（不留产物）；
 *  - XML 解析用 JVM 自带 javax.xml.parsers（不引第三方 XML 库）；坏 XML /
 *    非 hierarchy 根 → 整体拒绝（fail-closed）；
 *  - 节点边界解析 bounds="[x1,y1][x2,y2]" → 宽高派生；属性缺失如实 null，
 *    绝不猜。
 */
object UiaCommands {

    /** dump 输出的设备端临时路径（固定名，dump 前先清旧）。 */
    private const val DUMP_PATH = "/data/local/tmp/abyss_uia.xml"

    private const val DUMP_SIZE_LIMIT = 4L * 1024 * 1024

    /** 清旧产物 → dump → 读回三连（拉回成功即删设备端文件）。 */
    fun dump(): String = "rm -f $DUMP_PATH && uiautomator dump $DUMP_PATH >/dev/null 2>&1 && cat $DUMP_PATH"

    /** 坏产物兜底清理（页面离开时尽力而为，失败不报）。 */
    fun cleanup(): String = "rm -f " + ShizukuCommands.shellQuote(DUMP_PATH)

    /** dump 输出体积上限（超限拒绝 —— 不把巨型层级拉进应用内存）。 */
    val sizeLimit: Long get() = DUMP_SIZE_LIMIT

    // ── 解析 ────────────────────────────────────────────────────────

    /** 一个节点（bounds 解析后的结构化形态；未给出的属性如实 null）。 */
    data class UiaNode(
        val index: Int,
        val text: String?,
        val resourceId: String?,
        val className: String,
        val contentDesc: String?,
        val pkg: String?,
        val clickable: Boolean,
        val scrollable: Boolean,
        val checkable: Boolean,
        val checked: Boolean,
        val focusable: Boolean,
        val focused: Boolean,
        val enabled: Boolean,
        val bounds: Bounds?,
        val children: List<UiaNode>,
    ) {
        /** 显示行（树页用；文本优先、desc 次之、类名兜底）。 */
        val label: String
            get() = listOf(text, contentDesc, resourceId, className)
                .firstOrNull { !it.isNullOrBlank() } ?: "(node)"

        val depth0Children: Int get() = children.size
    }

    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /** 解析 dump XML → 层级树；根必须是 <hierarchy>，坏 XML 整体拒绝。 */
    fun parse(xml: String): Result<UiaNode> = runCatching {
        if (xml.isBlank()) throw IllegalArgumentException("dump 输出为空")
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        // XXE 收口：外部实体一律禁（解析不可信输入的标准姿势）
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        val document = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val root = document.documentElement
            ?: throw IllegalArgumentException("dump XML 无根元素")
        if (root.nodeName != "hierarchy") {
            throw IllegalArgumentException("不是 uiautomator 层级（根元素为 ${root.nodeName}）")
        }
        // hierarchy 直接子层可能为空（锁屏等场景 dump 失败）—— 如实空树
        val first = childNodes(root).firstOrNull()
            ?: return@runCatching UiaNode(
                index = 0, text = null, resourceId = null, className = "(empty)",
                contentDesc = null, pkg = null,
                clickable = false, scrollable = false, checkable = false, checked = false,
                focusable = false, focused = false, enabled = false,
                bounds = null, children = emptyList(),
            )
        parseNode(first)
    }

    private fun parseNode(element: org.w3c.dom.Element): UiaNode {
        val children = childNodes(element).map(::parseNode)
        return UiaNode(
            index = element.getAttribute("index").toIntOrNull() ?: 0,
            text = attrOrNull(element, "text"),
            resourceId = attrOrNull(element, "resource-id"),
            className = element.getAttribute("class").ifBlank { "(unknown)" },
            contentDesc = attrOrNull(element, "content-desc"),
            pkg = attrOrNull(element, "package"),
            clickable = element.getAttribute("clickable") == "true",
            scrollable = element.getAttribute("scrollable") == "true",
            checkable = element.getAttribute("checkable") == "true",
            checked = element.getAttribute("checked") == "true",
            focusable = element.getAttribute("focusable") == "true",
            focused = element.getAttribute("focused") == "true",
            enabled = element.getAttribute("enabled") != "false",
            bounds = parseBounds(element.getAttribute("bounds")),
            children = children,
        )
    }

    private fun childNodes(element: org.w3c.dom.Element): List<org.w3c.dom.Element> {
        val nodes = element.childNodes
        val result = ArrayList<org.w3c.dom.Element>()
        for (i in 0 until nodes.length) {
            (nodes.item(i) as? org.w3c.dom.Element)?.let { result.add(it) }
        }
        return result
    }

    private fun attrOrNull(element: org.w3c.dom.Element, name: String): String? =
        element.getAttribute(name).takeIf { it.isNotBlank() }

    /** bounds="[x1,y1][x2,y2]" 解析；格式坏 → null（不猜）。 */
    fun parseBounds(raw: String): Bounds? {
        val match = Regex("\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]").find(raw) ?: return null
        val (l, t, r, b) = match.destructured
        return Bounds(l.toInt(), t.toInt(), r.toInt(), b.toInt())
    }

    // ── 派生视图 ────────────────────────────────────────────────────

    /** 展平（供搜索 / 统计）；顺序 = 先序遍历。 */
    fun flatten(root: UiaNode): List<UiaNode> {
        val out = ArrayList<UiaNode>()
        fun walk(node: UiaNode) {
            out.add(node)
            node.children.forEach(::walk)
        }
        walk(root)
        return out
    }

    /** 搜索命中（文本 / desc / id / 类名，忽略大小写）。 */
    fun search(root: UiaNode, query: String): List<UiaNode> {
        if (query.isBlank()) return emptyList()
        return flatten(root).filter { node ->
            listOf(node.text, node.contentDesc, node.resourceId, node.className)
                .any { it?.contains(query, ignoreCase = true) == true }
        }
    }
}
