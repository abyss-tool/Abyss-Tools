package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-NXS-003 / V-010、V-017：app_process 启动命令与环境红线。 */
class NexusStartSpecTest {

    private val env = mapOf(
        BootEnv.BOOTCLASSPATH to "/apex/com.android.art/javalib/core-oj.jar",
        BootEnv.CLASSPATH to "/data/app/base.apk",
        BootEnv.DEX2OAT_BOOTCLASSPATH to "/apex/com.android.art/javalib/core-oj.jar",
    )

    @Test
    fun `完整环境 - 生成只 unset CLASSPATH 的 app_process 命令`() {
        val spec = NexusStartSpec.fromEnv("/data/app/abyss/base.apk", env).getOrThrow()
        val shell = spec.shellCommand()
        assertTrue(shell.startsWith("env -u CLASSPATH "))
        assertTrue(shell.contains("-Djava.class.path=/data/app/abyss/base.apk"))
        assertTrue(shell.contains("--nice-name=abyss_nexusd"))
        assertTrue(shell.endsWith("'com.abyss.tools.nexus.NexusMain'"))
        assertFalse("不得清空 BOOTCLASSPATH", shell.contains("BOOTCLASSPATH="))
        assertFalse("不得用 -Xbootclasspath 覆盖", shell.contains("-Xbootclasspath"))
        assertEquals(
            listOf(
                NexusStartSpec.APP_PROCESS,
                "-Djava.class.path=/data/app/abyss/base.apk",
                "/system/bin",
                "--nice-name=abyss_nexusd",
                NexusStartSpec.DEFAULT_MAIN_CLASS,
            ),
            spec.appProcessTokens(),
        )
    }

    @Test
    fun `BOOTCLASSPATH 缺失 - 拒绝生成规格`() {
        val bad = env - BootEnv.BOOTCLASSPATH
        val result = NexusStartSpec.fromEnv("/data/app/abyss/base.apk", bad)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("BOOTCLASSPATH"))
    }

    @Test
    fun `adb 包装形态与 su 渲染面销除`() {
        val spec = NexusStartSpec.fromEnv("/data/app/abyss/base.apk", env).getOrThrow()
        assertTrue(spec.adbCommand().startsWith("adb shell 'env -u CLASSPATH "))
        // P11-D（F-4 NOTE-3）：suCommand() 已删除——本类零 su 命令渲染面
        val methods = NexusStartSpec::class.java.methods.map { it.name }
        assertFalse(methods.contains("suCommand"))
        assertFalse(spec.shellCommand().startsWith("su "))
        assertFalse(spec.adbCommand().startsWith("su "))
    }

    @Test
    fun `空 APK 路径 - 构造即拒`() {
        try {
            NexusStartSpec(
                apkPath = " ",
                bootEnv = BootEnv(setOf(BootEnv.BOOTCLASSPATH), emptySet(), BootEnvSource.INHERITED),
            )
            throw AssertionError("空 apkPath 应当被拒")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("apkPath"))
        }
    }
}
