package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusStartSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M7 审查修复项的回归钉：无线路线的启动命令在设备端**直接执行 app_process**。
 *
 * 历史缺陷：无线路线误用 [NexusStarter.adbCommand]（`adb shell 'env -u …'` 前缀）——
 * 那是给**电脑上的 adb 客户端**执行的形态；设备端 shell 里执行它会去找并不存在的
 * 本机 adb 客户端（/system/bin/adb 及本地 adb server），启动必然失败。
 */
class NexusStarterWirelessCommandTest {

    private fun spec(apkPath: String = "/data/app/~~com.abyss.tools-abc/base.apk") = NexusStartSpec(
        apkPath = apkPath,
        bootEnv = BootEnv(
            preserved = setOf(BootEnv.BOOTCLASSPATH),
            removed = setOf(BootEnv.CLASSPATH),
            source = BootEnvSource.INHERITED,
        ),
    )

    @Test
    fun wirelessCommandRunsAppProcessDirectlyWithoutAdbPrefix() {
        val command = NexusStarter.wirelessStartShell(spec())
        // 修复的裁决性断言：命令里没有 adb（电脑路线的前缀），只有设备端直跑的 app_process
        assertFalse(command.contains("adb"))
        assertTrue(command.contains("app_process"))
        assertTrue(command.contains("-Djava.class.path="))
        assertTrue(command.contains("--nice-name="))
    }

    @Test
    fun wirelessCommandKeepsDetachedSessionShape() {
        val command = NexusStarter.wirelessStartShell(spec())
        // 独立会话 + 断连后继续运行 + 后台：setsid / nohup / 重定向 / 尾部 &
        assertTrue(command.startsWith("(setsid sh -c '"))
        assertTrue(command.contains("nohup sh -c '"))
        assertTrue(command.contains("</dev/null >/dev/null 2>&1"))
        assertTrue(command.endsWith(") </dev/null >/dev/null 2>&1 &"))
    }

    @Test
    fun innerCommandIsTheShellCommandWithQuotesEscapedForEmbedding() {
        val s = spec()
        val inner = s.shellCommand()
        val start = inner.replace("'", "'\\''")
        // 外层子括号同样重定向：不持有 adb shell 会话的管道，shell 立即返回（否则客户端等到超时）
        assertEquals("(setsid sh -c '$start' </dev/null >/dev/null 2>&1 || nohup sh -c '$start' </dev/null >/dev/null 2>&1) </dev/null >/dev/null 2>&1 &", NexusStarter.wirelessStartShell(s))
        // 内层命令语义不变：仅 unset CLASSPATH，保留 BOOTCLASSPATH（ADR-020 D-5 红线）
        assertTrue(inner.startsWith("env -u CLASSPATH "))
        assertFalse(inner.contains("-Xbootclasspath"))
        assertFalse(inner.contains("unset BOOTCLASSPATH"))
    }

    @Test
    fun computerRouteStillUsesAdbPrefix() {
        // 对照：电脑路线保持 `adb shell 'env -u CLASSPATH …'`（给电脑 adb 客户端执行）
        val adbCommand = NexusStarter.adbCommand("/data/app/~~com.abyss.tools-abc/base.apk")
        assertTrue(adbCommand.startsWith("adb shell "))
        assertTrue(adbCommand.contains("app_process"))
    }
}
