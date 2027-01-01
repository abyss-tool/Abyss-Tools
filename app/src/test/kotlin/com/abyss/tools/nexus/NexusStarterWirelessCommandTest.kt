package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusStartSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M7 审查修复项的回归钉：无线路线的启动命令在设备端**直接执行** app_process。
 *
 * 历史缺陷：无线路线误用 [NexusStarter.adbCommand]（`adb shell 'env -u …'` 前缀）——
 * 那是给**电脑上的 adb 客户端**执行的形态；设备端 shell 里执行它会去找并不存在的
 * 本机 adb 客户端（/system/bin/adb 及本地 adb server），启动必然失败。
 *
 * 会话形态回归钉（模拟器矩阵实证）：启动脚本必须让 adb shell 会话立即结束——
 * 任何「等待常驻服务退出」的 shell 都不能是带重定向的子壳（mksh 另存的描述符会一直
 * 持有会话管道），只能由顶层 shell 直接派生后台作业。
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
    fun wirelessCommandStartsDetachedBackgroundJobWithoutWaitingSubshell() {
        val command = NexusStarter.wirelessStartShell(spec())
        // 独立会话（setsid，缺失时回落 nohup）+ 后台作业 + 输入输出全部离开会话管道
        assertTrue(command, command.contains("setsid sh -c '"))
        assertTrue(command, command.contains("nohup sh -c '"))
        assertTrue(command, command.contains("</dev/null >/dev/null 2>&1 &"))
        // 裁决性断言：没有「带重定向的子壳」——它会等常驻服务退出并一直持有会话管道
        assertFalse("不得出现子壳等待形态", command.contains("("))
        // 顶层 shell 直接派生后台作业，不等待：脚本以 fi 结束，没有尾部 `wait`
        assertTrue(command, command.endsWith("\nfi"))
        assertFalse(command.contains("wait"))
        // `&` 后不得紧跟 `;`（语法错误）
        assertFalse(command.contains("&;"))
    }

    @Test
    fun innerCommandIsTheShellCommandWithQuotesEscapedForEmbedding() {
        val s = spec()
        val inner = s.shellCommand()
        val start = inner.replace("'", "'\\''")
        val job = "sh -c '$start' </dev/null >/dev/null 2>&1 &"
        assertEquals(
            "if command -v setsid >/dev/null 2>&1; then\n  setsid $job\nelse\n  nohup $job\nfi",
            NexusStarter.wirelessStartShell(s),
        )
        // 内层命令语义不变：仅 unset CLASSPATH，保留 BOOTCLASSPATH（ADR-020 D-5 红线）
        assertTrue(inner.startsWith("env -u CLASSPATH "))
        assertFalse(inner.contains("-Xbootclasspath"))
        assertFalse(inner.contains("unset BOOTCLASSPATH"))
    }

    @Test
    fun computerRouteWrapsTheSameDeviceScriptInAdbShell() {
        // 电脑路线：`adb shell` 包住同一份设备端脚本——终端执行后立即返回，常驻服务留在设备上运行
        val adbCommand = NexusStarter.adbCommand("/data/app/~~com.abyss.tools-abc/base.apk")
        assertTrue(adbCommand.startsWith("adb shell '"))
        assertTrue(adbCommand.endsWith("'"))
        assertTrue(adbCommand.contains("app_process"))
        assertTrue(adbCommand.contains("</dev/null >/dev/null 2>&1 &"))
        // 单引号按 shell 规则转义，内嵌的脚本去掉转义后与无线路线逐字一致
        val unwrapped = adbCommand.removePrefix("adb shell '").removeSuffix("'").replace("'\\''", "'")
        assertEquals(NexusStarter.wirelessStartShell(spec()), unwrapped)
    }
}
