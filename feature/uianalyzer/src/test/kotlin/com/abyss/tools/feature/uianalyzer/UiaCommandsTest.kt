package com.abyss.tools.feature.uianalyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI 层级解析契约测试（N-UIA-001，纯 JVM）。
 *
 * 夹具 = uiautomator dump 真实形态的手写样本（单行 XML / 属性形态 / bounds
 * 格式），行为契约由断言钉死：坏 XML 整体拒绝、属性缺失如实 null、
 * bounds 派生宽高、先序展平与搜索。
 */
class UiaCommandsTest {

    private val sample = """
        <?xml version='1.0' encoding='UTF-8'?>
        <hierarchy rotation="0">
          <node index="0" text="" resource-id="" class="android.widget.FrameLayout"
                package="com.example.app" content-desc="" checkable="false" checked="false"
                clickable="false" enabled="true" focusable="false" focused="false"
                scrollable="false" bounds="[0,0][1080,2400]">
            <node index="0" text="登录" resource-id="com.example.app:id/btn_login"
                  class="android.widget.Button" package="com.example.app" content-desc="登录按钮"
                  checkable="false" checked="false" clickable="true" enabled="true"
                  focusable="true" focused="false" scrollable="false" bounds="[100,1800][400,1900]"/>
            <node index="1" text="" resource-id="com.example.app:id/recycler"
                  class="androidx.recyclerview.widget.RecyclerView" package="com.example.app"
                  content-desc="" clickable="false" enabled="true" focusable="true"
                  focused="false" scrollable="true" checkable="false" checked="false"
                  bounds="[0,200][1080,1700]">
              <node index="0" text="条目一" resource-id="" class="android.widget.TextView"
                    package="com.example.app" bounds="[20,300][800,360]" clickable="false"
                    enabled="true" focusable="false" focused="false" scrollable="false"
                    checkable="false" checked="false"/>
            </node>
          </node>
        </hierarchy>
    """.trimIndent()

    // ── 解析 ──────────────────────────────────────────────────────

    @Test
    fun `解析真实形态样本逐字段断言`() {
        val root = UiaCommands.parse(sample).getOrThrow()
        assertEquals("android.widget.FrameLayout", root.className)
        assertEquals("com.example.app", root.pkg)
        assertEquals(2, root.children.size)
        val login = root.children[0]
        assertEquals("登录", login.text)
        assertEquals("com.example.app:id/btn_login", login.resourceId)
        assertEquals("android.widget.Button", login.className)
        assertTrue(login.clickable)
        assertTrue(!login.checked)
        val recycler = root.children[1]
        assertTrue(recycler.scrollable)
        assertEquals(1, recycler.children.size)
        assertEquals("条目一", recycler.children[0].text)
    }

    @Test
    fun `bounds 解析与宽高派生`() {
        val bounds = UiaCommands.parseBounds("[100,1800][400,1900]")
        assertEquals(UiaCommands.Bounds(100, 1800, 400, 1900), bounds)
        assertEquals(300, bounds!!.width)
        assertEquals(100, bounds.height)
        assertNull(UiaCommands.parseBounds("not-bounds"))
        assertNull(UiaCommands.parseBounds(""))
    }

    @Test
    fun `坏 XML 与非 hierarchy 根整体拒绝`() {
        assertTrue(UiaCommands.parse("<unclosed").isFailure)
        assertTrue(UiaCommands.parse("").isFailure)
        assertTrue(UiaCommands.parse("<other><node/></other>").isFailure)
    }

    @Test
    fun `属性缺失如实 null 不猜`() {
        val root = UiaCommands.parse(
            """<hierarchy><node class="android.view.View" index="x" bounds="bad"/></hierarchy>""",
        ).getOrThrow()
        assertNull(root.text)
        assertNull(root.resourceId)
        assertNull(root.pkg)
        assertNull(root.bounds)
        assertEquals(0, root.index) // 坏 index 数字如实回 0（无语义）
        assertEquals("android.view.View", root.className)
    }

    @Test
    fun `空 hierarchy 如实空树`() {
        val root = UiaCommands.parse("<hierarchy rotation=\"0\"/>").getOrThrow()
        assertEquals("(empty)", root.className)
        assertEquals(0, root.children.size)
    }

    // ── 展平与搜索 ────────────────────────────────────────────────

    @Test
    fun `先序展平与搜索命中四通道`() {
        val root = UiaCommands.parse(sample).getOrThrow()
        val all = UiaCommands.flatten(root)
        assertEquals(4, all.size) // root + 2 + 1
        assertEquals(1, UiaCommands.search(root, "登录").size) // Button 节点（text 与 desc 双通道命中但节点去重）
        assertTrue(UiaCommands.search(root, "btn_login").isNotEmpty())
        assertTrue(UiaCommands.search(root, "RecyclerView").isNotEmpty())
        assertTrue(UiaCommands.search(root, "不存在的词").isEmpty())
    }

    // ── 命令形态（钉死）────────────────────────────────────────────

    @Test
    fun `dump 命令三连形态与清理命令`() {
        assertEquals(
            "rm -f /data/local/tmp/abyss_uia.xml && uiautomator dump /data/local/tmp/abyss_uia.xml >/dev/null 2>&1 && cat /data/local/tmp/abyss_uia.xml",
            UiaCommands.dump(),
        )
        assertEquals(
            "rm -f '/data/local/tmp/abyss_uia.xml'",
            UiaCommands.cleanup(),
        )
    }
}
