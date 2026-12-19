package com.abyss.tools

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * FEAT-048 外部打开入口的清单契约（AnurOpenActivity + AnurBootReceiver）。
 *
 * 清单是 intent 路由的唯一事实源：过滤器一旦写错（scheme / host / MIME /
 * 扩展名），外部链接与卡带文件就静默打不开，单测里没有任何征兆 —— 所以在这里钉住。
 */
class AnurOpenManifestTest {

    private fun elements(parent: Element, tag: String): List<Element> {
        val nodes = parent.getElementsByTagName(tag)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun android(element: Element, name: String): String =
        element.getAttributeNS("http://schemas.android.com/apk/res/android", name)

    private fun component(tag: String, name: String): Element {
        // 单测的工作目录随 Gradle 配置而异：模块目录与仓库根目录两种都认
        val file = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
            .firstOrNull { it.isFile } ?: File("src/main/AndroidManifest.xml")
        assertTrue("找不到应用清单：${file.absolutePath}", file.isFile)
        // 带 android: 前缀的属性要按命名空间取，解析器必须开命名空间感知
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val root = factory.newDocumentBuilder().parse(file).documentElement
        return elements(root, tag).single { android(it, "name") == name }
    }

    private fun strings(parent: Element, tag: String, attribute: String): List<String> =
        elements(parent, tag).mapNotNull { element ->
            // android:name 这类带前缀的属性按命名空间取，普通属性按原名取
            element.getAttributeNS("http://schemas.android.com/apk/res/android", attribute)
                .ifEmpty { element.getAttribute(attribute) }
                .takeIf(String::isNotEmpty)
        }

    @Test
    fun `AnurOpenActivity 导出、不留在返回栈，并接管 anur 链接`() {
        val activity = component("activity", ".AnurOpenActivity")
        assertEquals("外部入口必须导出", "true", android(activity, "exported"))
        assertEquals("外部入口不进最近任务", "true", android(activity, "excludeFromRecents"))
        assertEquals("外部入口不留在返回栈", "true", android(activity, "noHistory"))

        val filters = elements(activity, "intent-filter")
        assertEquals("链接 + 卡带 MIME + 卡带扩展名 + 模块包 MIME + 模块包扩展名，共五组过滤器", 5, filters.size)
        val link = filters[0]
        assertEquals(listOf("android.intent.action.VIEW"), strings(link, "action", "name"))
        assertEquals(
            setOf("android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"),
            strings(link, "category", "name").toSet(),
        )
        val data = elements(link, "data").single()
        assertEquals("anur", android(data, "scheme"))
        assertEquals("s", android(data, "host"))
    }

    @Test
    fun `卡带过滤器按专用 MIME 与扩展名两头认`() {
        val filters = elements(component("activity", ".AnurOpenActivity"), "intent-filter")

        val byMime = filters[1]
        assertEquals(listOf("android.intent.action.VIEW"), strings(byMime, "action", "name"))
        assertEquals(setOf("content", "file"), strings(byMime, "data", "scheme").toSet())
        assertEquals(listOf("application/vnd.anur.card+json"), strings(byMime, "data", "mimeType"))

        val byExtension = filters[2]
        assertEquals(listOf("android.intent.action.VIEW"), strings(byExtension, "action", "name"))
        assertEquals(setOf("content", "file"), strings(byExtension, "data", "scheme").toSet())
        assertEquals(listOf("*/*"), strings(byExtension, "data", "mimeType"))
        assertEquals(
            listOf(".*\\.anurcard", ".*\\.ANURCARD"),
            strings(byExtension, "data", "pathPattern"),
        )
    }

    @Test
    fun `模块包过滤器同样按专用 MIME 与扩展名两头认`() {
        val filters = elements(component("activity", ".AnurOpenActivity"), "intent-filter")

        val byMime = filters[3]
        assertEquals(listOf("android.intent.action.VIEW"), strings(byMime, "action", "name"))
        assertEquals(setOf("content", "file"), strings(byMime, "data", "scheme").toSet())
        assertEquals(listOf("application/vnd.anur.module+zip"), strings(byMime, "data", "mimeType"))

        val byExtension = filters[4]
        assertEquals(listOf("android.intent.action.VIEW"), strings(byExtension, "action", "name"))
        assertEquals(setOf("content", "file"), strings(byExtension, "data", "scheme").toSet())
        assertEquals(listOf("*/*"), strings(byExtension, "data", "mimeType"))
        assertEquals(
            listOf(".*\\.anur", ".*\\.ANUR"),
            strings(byExtension, "data", "pathPattern"),
        )
    }

    @Test
    fun `开机接收器不导出，只监听 BOOT_COMPLETED`() {
        val receiver = component("receiver", "com.abyss.tools.feature.anur.AnurBootReceiver")
        assertEquals("系统受保护广播可送达非导出接收器", "false", android(receiver, "exported"))
        assertEquals(
            listOf("android.intent.action.BOOT_COMPLETED"),
            strings(elements(receiver, "intent-filter").single(), "action", "name"),
        )
    }
}
