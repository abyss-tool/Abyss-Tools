package com.abyss.tools.feature.settings

import com.abyss.tools.core.common.background.PkgmContract
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * U10 · 包管理浏览器 UI 值模型测试（N-ENG-012 补测试批次）。
 *
 * 守卫对象：条目类型九分支人话标签穷尽映射 + 字节数人话格式化边界
 * （B/KB/MB 阈值两侧）—— 用户可见文案的映射漂移直接红灯。
 */
class PkgmBrowserUiModelTest {

    @Test
    fun `条目类型标签 —— 九分支穷尽`() {
        assertEquals(
            listOf("JSON", "着色器", "图片", "视频", "纹理", "模型", "字体", "文本", "二进制"),
            PkgmContract.EntryKind.entries.map { kindLabel(it) },
        )
    }

    @Test
    fun `字节数格式化 —— 三档边界`() {
        assertEquals("0B", humanBytes(0))
        assertEquals("999B", humanBytes(999))
        assertEquals("1.0KB", humanBytes(1024))
        assertEquals("1023.5KB", humanBytes(1024L * 1024 - 512))
        assertEquals("1.0MB", humanBytes(1024L * 1024))
        assertEquals("1.5MB", humanBytes(1024L * 1024 + 512L * 1024))
    }
}
