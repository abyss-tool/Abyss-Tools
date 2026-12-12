package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-NXS-003 / V-010、V-017：BOOTCLASSPATH 继承与 CLASSPATH 唯一移除。 */
class NexusBootEnvTest {

    @Test
    fun `双 classpath 齐全 - 保留 BOOT 与 DEX2OAT - 只移除 CLASSPATH`() {
        val result = BootEnvResolver.resolve(
            bootClasspath = "/apex/com.android.art/javalib/core-oj.jar",
            classpath = "/data/app/base.apk",
            dex2oatBootClasspath = "/apex/com.android.art/javalib/core-oj.jar",
            protobufFallback = { null },
        )
        val env = (result as BootEnvResult.Resolved).env
        assertTrue(env.preserved.contains(BootEnv.BOOTCLASSPATH))
        assertTrue(env.preserved.contains(BootEnv.DEX2OAT_BOOTCLASSPATH))
        assertEquals(setOf(BootEnv.CLASSPATH), env.removed)
        assertEquals(BootEnvSource.INHERITED, env.source)
        assertTrue(env.isCompliant)
    }

    @Test
    fun `BOOTCLASSPATH 缺失 - pb 回退成功`() {
        val result = BootEnvResolver.resolve(
            bootClasspath = null,
            classpath = "/data/app/base.apk",
            dex2oatBootClasspath = null,
            protobufFallback = { "/system/etc/classpaths/bootclasspath.pb" },
        )
        val env = (result as BootEnvResult.Resolved).env
        assertEquals(BootEnvSource.PROTOBUF_FALLBACK, env.source)
        assertTrue(env.dex2oatSynced)
        assertTrue(env.isCompliant)
    }

    @Test
    fun `BOOTCLASSPATH 缺失且回退失败 - EnvMissing（不硬启）`() {
        val result = BootEnvResolver.resolve(
            bootClasspath = "",
            classpath = "/data/app/base.apk",
            dex2oatBootClasspath = null,
            protobufFallback = { null },
        )
        assertTrue(result is BootEnvResult.EnvMissing)
        assertTrue((result as BootEnvResult.EnvMissing).reason.contains("BOOTCLASSPATH"))
    }

    @Test
    fun `pb 回退抛异常 - 同样 EnvMissing`() {
        val result = BootEnvResolver.resolve(
            bootClasspath = null,
            classpath = null,
            dex2oatBootClasspath = null,
            protobufFallback = { throw IllegalStateException("pb 解析失败") },
        )
        assertTrue(result is BootEnvResult.EnvMissing)
    }

    @Test
    fun `CLASSPATH 未设置 - removed 为空集且仍合规`() {
        val result = BootEnvResolver.resolve(
            bootClasspath = "/apex/core-oj.jar",
            classpath = null,
            dex2oatBootClasspath = null,
            protobufFallback = { null },
        )
        val env = (result as BootEnvResult.Resolved).env
        assertTrue(env.removed.isEmpty())
        assertTrue(env.removed.all { it in BootEnv.EXPECTED_REMOVED })
        assertTrue(env.isCompliant)
    }

    @Test
    fun `CLASSPATH 为空串 - 仍计入 removed（已设置即移除）`() {
        val result = BootEnvResolver.resolve(
            bootClasspath = "/apex/core-oj.jar",
            classpath = "",
            dex2oatBootClasspath = null,
            protobufFallback = { null },
        )
        val env = (result as BootEnvResult.Resolved).env
        assertEquals(setOf(BootEnv.CLASSPATH), env.removed)
    }

    @Test
    fun `不合规输入的差集必须被门禁拒绝`() {
        val env = BootEnv(
            preserved = emptySet(),
            removed = setOf(BootEnv.CLASSPATH),
            source = BootEnvSource.INHERITED,
        )
        assertFalse(env.isCompliant)
        val overRemoved = BootEnv(
            preserved = setOf(BootEnv.BOOTCLASSPATH),
            removed = setOf("BOOTCLASSPATH", "CLASSPATH"),
            source = BootEnvSource.INHERITED,
        )
        assertFalse(overRemoved.isCompliant)
    }
}
