package com.abyss.tools.core.linuxruntime

import com.abyss.plugin.linux.runtime.DomainInfoData
import com.abyss.plugin.linux.runtime.RuntimeInfoData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 默认会话规格派生测试（N-ENG-012 补测试批次）。
 *
 * `LinuxRuntimeGateway.defaultSessionSpec` 是消费方未带规格时的会话契约
 * 默认值唯一派生点（纯函数）：执行域选择、特性裁剪、clientTag 净化、
 * 资源上限。其中 maxOutputBytes = 1MiB 与 maxConcurrentExec = 1 直接对应
 * ILinuxSession 契约注释的两条不变式（「输出单流上限 1MB」「exec 在会话内
 * 串行」）—— 契约漂移即红。
 */
class LinuxRuntimeGatewaySpecTest {

    private fun info(vararg domains: DomainInfoData) = RuntimeInfoData(
        pluginVersion = "1.0.0",
        hostApi = 1,
        capability = "linux-runtime-v1",
        domains = domains.toList(),
        assetsReady = true,
        shizukuState = "OK",
        probeSummary = "",
        engineVersions = emptyMap(),
    )

    private fun domain(id: String, vararg features: String) =
        DomainInfoData(id = id, kernel = "linux", coldStartMs = 100, features = features.toList(), assets = emptyList())

    @Test
    fun `无快照 —— 兜底域 PROOT_USERLAND + 全三特性`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec("internal:terminal")
        assertEquals("PROOT_USERLAND", spec.preferredDomain)
        assertTrue(spec.allowDomainFallback)
        assertEquals(listOf("EXEC", "PTY", "FILE_IO"), spec.requestedFeatures)
    }

    @Test
    fun `域选择优先 PROOT —— 命中含 PROOT 的域而非首个`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec(
            "internal:terminal",
            info(domain("ALPINE_VM", "EXEC"), domain("proot_debian", "EXEC", "PTY")),
        )
        assertEquals("proot_debian", spec.preferredDomain)
    }

    @Test
    fun `无 PROOT 域 —— 回退首个域`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec(
            "internal:terminal",
            info(domain("ALPINE_VM", "EXEC", "PTY", "VNC")),
        )
        assertEquals("ALPINE_VM", spec.preferredDomain)
    }

    @Test
    fun `特性裁剪 —— 域特性只保留 EXEC PTY FILE_IO 三件`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec(
            "internal:terminal",
            info(domain("PROOT_A", "EXEC", "PTY", "VNC", "FILE_IO", "X11")),
        )
        assertEquals(listOf("EXEC", "PTY", "FILE_IO"), spec.requestedFeatures)
    }

    @Test
    fun `域无可用特性 —— 回退全三特性（不空集）`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec(
            "internal:terminal",
            info(domain("PROOT_B", "VNC")),
        )
        assertEquals(listOf("EXEC", "PTY", "FILE_IO"), spec.requestedFeatures)
    }

    @Test
    fun `clientTag 净化 —— 非字母数字与横线下划线一律替换为横线`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec("internal:terminal/app 1")
        assertEquals("internal-terminal-app-1", spec.clientTag)
    }

    @Test
    fun `clientTag 截断 —— 超长按 64 字符封顶`() {
        val spec = defaultSpecTag("x".repeat(80))
        assertEquals(64, spec.length)
    }

    @Test
    fun `资源上限钉死 —— 输出单流 1MiB 与 exec 串行（契约不变式）`() {
        val spec = LinuxRuntimeGateway.defaultSessionSpec("internal:terminal")
        assertEquals(1_048_576L, spec.maxOutputBytes)
        assertEquals(1, spec.maxConcurrentExec)
        assertEquals(512, spec.workspaceSizeMb)
        assertEquals(80, spec.maxCpuPercent)
        assertEquals(2048, spec.maxMemoryMb)
        assertEquals(1800, spec.execTimeoutSec)
    }

    /** 直接驱动私有入口不便，经 public 伴生函数断言净化语义（同一路径）。 */
    private fun defaultSpecTag(tag: String): String =
        LinuxRuntimeGateway.defaultSessionSpec(tag).clientTag
}
