package com.abyss.tools.core.linuxruntime

import com.abyss.tools.core.plugin.LinuxErrors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · Binder 调用翻译层测试（N-ENG-012 补测试批次）。
 *
 * 守卫对象：`linuxCall` 把插件异常翻译成类型化错误的口径 ——
 * 「[E_XXX] 人话」按错误码表归并、表外码不猜语义、无码异常按未知处理。
 *
 * 边界说明：RemoteException 分支（→ E_RUNTIME_DEAD）不在纯 JVM 覆盖——
 * android stub 的异常构造器抛 Stub!（本仓未开 returnDefaultValues），该
 * 3 行翻译保持代码评审覆盖，不伪造测试。
 */
class LinuxRuntimeClientModelTest {

    @Test
    fun `成功路径 —— 值直通 Ok`() {
        val result = linuxCall { 42 }
        assertEquals(42, (result as LinuxCall.Ok).value)
    }

    @Test
    fun `带码异常 —— 按错误码表翻译（码与人话透传）`() {
        val result = linuxCall<Int> { throw IllegalStateException("[E_GRANT_EXPIRED] 令牌已过期") }
        val err = (result as LinuxCall.Err).error
        assertEquals("E_GRANT_EXPIRED", err.code)
        assertEquals("令牌已过期", err.humanHint)
        assertTrue(err.recoverable)
    }

    @Test
    fun `带码异常但表外码 —— 不猜语义按未知处理`() {
        val result = linuxCall<Int> { throw IllegalStateException("[E_NO_SUCH_THING] 谁都不认识") }
        val err = (result as LinuxCall.Err).error
        assertEquals("E_NO_SUCH_THING", err.code)
        assertEquals(LinuxErrors.UNKNOWN_HINT, err.humanHint)
        assertFalse(err.recoverable)
    }

    @Test
    fun `无码异常 —— 归并为 E_UNKNOWN，消息保留`() {
        val result = linuxCall<Int> { throw IllegalStateException("boom") }
        val err = (result as LinuxCall.Err).error
        assertEquals(LinuxErrors.UNKNOWN_CODE, err.code)
        assertEquals("boom", err.humanHint)
    }

    @Test
    fun `静态包名兜底表 —— Linux 底座与消费方映射（信任锚钉死）`() {
        // 静态表是旧插件（索引不带 packageName）的信任兜底 —— 包名 / 仓名
        // 变更属于信任面变更，必须显式过评审（本测试即红）。
        assertEquals("com.abyss.plugin.linux", LinuxPluginPackages.LINUX_PACKAGE)
        assertEquals(mapOf("com.abyss.plugin.appbuilder" to "abyss-plugin-app-builder"), LinuxPluginPackages.CONSUMER_PACKAGES)
    }
}
