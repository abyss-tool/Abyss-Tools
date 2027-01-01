package com.abyss.tools

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abyss.tools.core.shell.BatteryCommands
import com.abyss.tools.core.shell.DeviceIdentityCommands
import com.abyss.tools.core.shell.MockLocationCommands
import com.abyss.tools.core.shell.OverlayCommands
import com.abyss.tools.core.shell.ShizukuCommands
import com.abyss.tools.core.shell.SignalCommands
import com.abyss.tools.core.shell.SignalThresholdCommands
import com.abyss.tools.core.shell.SignalThresholdPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P11 原路线图顺延项 · `ShellIdentityBaselineTest`——Shell 通道命令面的 **shell 身份基线**
 * （CI 模拟器无 Shizuku 时的替代自动化验证，路线图 §6.0 ①点名）。
 *
 * **身份语义如实标注：UiAutomation.executeShellCommand 以 shell（uid 2000）身份执行——与
 * Shizuku 通道执行命令时同一 uid / 同一 SELinux shell 域，但二者不是同一通道**：本测试不经
 * Shizuku binder、不验证 Shizuku 授权链 / UserService / binder 死亡重连；它验证的是
 * 「Shell 通道（SHELL_CHANNEL 轨）将执行的命令面在真实系统上以 shell 身份可用且输出可被
 * 生产解析器解析」。Shizuku 通道本身的真机验证见真机台账（UNTESTED）。
 *
 * 覆盖面（P9 的 [DeviceIdentificationEmulatorTest] 已覆盖设备识别链的 shell 身份读数；本测试的
 * 增量 = Shizuku 工具箱命令面）：
 *  - 身份：`id` 读回 uid=2000（shell 域）——与 [DeviceShellCommands.ID] 同源；
 *  - 电池：`dumpsys battery` → [BatteryCommands.parseSnapshot]（生产解析器）；
 *  - 信号开关：`settings get global …` → [SignalCommands.parseSettingFlag]；
 *  - 机型名：`settings get global/secure …`（未设置时系统返回字面 "null"——如实不猜）；
 *  - appops：`appops get …` → [MockLocationCommands.parseAllowed] / [OverlayCommands.parseGranted]
 *    （「No such app ops」= 未授权的合法形态，不视为失败）；
 *  - 信号阈值：`cmd phone cc get-value …`（CarrierConfig）→ [SignalThresholdCommands.parseThresholds]（未设置 → null 合法）。
 *
 * **只读纪律**：只执行各命令对象的 READ 命令——写入类命令（battery set / settings put /
 * appops set / svc / cmd connectivity）会改变设备状态，不在自动化基线执行（真机台账另行覆盖）。
 * 证据口径：模拟器通过（API 34 AOSP x86_64）≠ 真机通过。
 */
@RunWith(AndroidJUnit4::class)
class ShellIdentityBaselineTest {

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun shell(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd))
            .bufferedReader()
            .use { it.readText() }

    /**
     * 命令在真实系统上可执行的基础有效性：不是未知命令（shell 对未知命令回 not found / Unknown），
     * 且输出非空（该通道不经 sh——二进制缺失时 stdout 为空而非报错，空输出按不可执行处理）。
     */
    private fun assertExecutable(cmd: String, out: String) {
        assertTrue("命令应有非空输出（$cmd）——空输出按不可执行处理", out.isNotBlank())
        assertFalse("命令应以 shell 身份可执行（$cmd）：\n$out", out.contains("not found") || out.contains("Unknown command"))
    }

    // ── 身份基线 ─────────────────────────────────────────────────────────

    @Test fun shellIdentityIsUid2000InShellDomain() {
        // 与 Shizuku 执行命令时同一 uid / 同一 shell 域（但不是同一通道——见类 KDoc）
        val out = shell("id")
        Log.i(TAG, "id = ${out.trim()}")
        assertTrue("shell 身份应为 uid=2000：\n$out", out.contains("uid=2000"))
        assertTrue("shell 域 gid 应为 2000(shell)：\n$out", out.contains("2000(shell)"))
    }

    // ── Shizuku 工具箱命令面（READ 命令 + 生产解析器） ────────────────────

    @Test fun batteryReadParsesRealDumpsysOutputWithProductionParser() {
        val cmd = BatteryCommands.read()
        val out = shell(cmd)
        assertExecutable(cmd, out)
        val snap = BatteryCommands.parseSnapshot(out)
        assertNotNull("生产解析器应读到 level（真实 dumpsys battery 输出）：\n$out", snap.level)
        assertTrue("level 应在 0..100（实际 ${snap.level}）", snap.level in 0..100)
        assertNotNull("生产解析器应读到 status：\n$out", snap.status)
        Log.i(TAG, "battery = level=${snap.level} status=${snap.status} powered=${snap.powered}")
    }

    @Test fun signalFlagReadsParseWithProductionParser() {
        for (cmd in listOf(SignalCommands.readAirplaneMode(), SignalCommands.readMobileData(), SignalCommands.readWifi())) {
            val out = shell(cmd)
            assertExecutable(cmd, out)
            // settings get 的输出形态：0/1/true/false/字面 null；0/1 → 解析为布尔，null → 如实不可判定
            val parsed = SignalCommands.parseSettingFlag(out)
            Log.i(TAG, "$cmd = ${out.trim()} → $parsed")
            if (out.trim() == "null") continue // 键未设置 → 解析为 null 合法（不猜默认值）
            assertNotNull("0/1 输出应解析为布尔（$cmd → '${out.trim()}'）", parsed)
        }
    }

    @Test fun deviceNameReadsAreWellFormedWithProductionCommands() {
        for (cmd in listOf(DeviceIdentityCommands.readDeviceName(), DeviceIdentityCommands.readBluetoothName())) {
            val out = shell(cmd)
            assertExecutable(cmd, out)
            // 未设置时系统返回字面 "null"（单行）；已设置时为非空名——两种都是合法形态，如实记录
            Log.i(TAG, "$cmd = ${out.trim()}")
            assertTrue("输出应为单行（$cmd）：\n$out", out.lines().count { it.isNotBlank() } <= 1)
        }
    }

    @Test fun appOpsReadsParseWithProductionParsers() {
        val pkg = instrumentation.targetContext.packageName
        val mockCmd = MockLocationCommands.query(pkg)
        val mockOut = shell(mockCmd)
        assertExecutable(mockCmd, mockOut)
        // 「No such …」= 该 appop 从未设置——生产解析器按 null 处理（UI 引导走授权），不视为失败
        val mockAllowed = MockLocationCommands.parseAllowed(mockOut)
        Log.i(TAG, "mock_location = ${mockOut.trim()} → $mockAllowed")

        val overlayCmd = OverlayCommands.query(pkg)
        val overlayOut = shell(overlayCmd)
        assertExecutable(overlayCmd, overlayOut)
        val overlayGranted = OverlayCommands.parseGranted(overlayOut)
        Log.i(TAG, "overlay = ${overlayOut.trim()} → $overlayGranted")

        // 未授权形态（No such / default / deny）：解析器不得把「未授权」解析成「已授权」
        val mockUnset = mockOut.contains("No such", ignoreCase = true) || mockOut.contains("default", ignoreCase = true)
        if (mockUnset) assertFalse("未授权不得解析为已授权", mockAllowed == true)
        val overlayUnset = overlayOut.contains("No such", ignoreCase = true) || overlayOut.contains("default", ignoreCase = true)
        if (overlayUnset) assertFalse("未授权不得解析为已授权", overlayGranted == true)
    }

    @Test fun signalThresholdReadsParseWithProductionParsers() {
        // 载体是 CarrierConfig（`cmd phone cc get-value KEY`，AOSP TelephonyShellCommand）；
        // 模拟器镜像没有运营商配置或该镜像的 phone 命令不带 cc 子命令时，如实记为「通道不在」，
        // 不把它解析成任何值（生产解析器只认 `KEY TYPE value` 行）。
        val ssrsrpCmd = SignalThresholdCommands.readSsrsrpThresholds()
        val ssrsrpOut = shell(ssrsrpCmd)
        Log.i(TAG, "$ssrsrpCmd = ${ssrsrpOut.trim()}")
        if (!carrierConfigChannelAbsent(ssrsrpOut)) {
            assertExecutable(ssrsrpCmd, ssrsrpOut)
            val thresholds = SignalThresholdCommands.parseThresholds(ssrsrpOut)
            assertNotNull("门限输出应解析为四元数组（$ssrsrpCmd → '${ssrsrpOut.trim()}'）", thresholds)
            assertTrue("四元严格升序（3GPP 合法域——生产校验器同源）：$thresholds", SignalThresholdPolicy.validateThresholds(thresholds!!))
        }

        val inflateCmd = SignalThresholdCommands.readInflateSignalStrength()
        val inflateOut = shell(inflateCmd)
        Log.i(TAG, "$inflateCmd = ${inflateOut.trim()}")
        if (!carrierConfigChannelAbsent(inflateOut)) {
            assertExecutable(inflateCmd, inflateOut)
            assertNotNull("布尔输出应解析为 true / false", SignalThresholdCommands.parseFlag(inflateOut))
        }
    }

    /** `cmd phone cc` 在该镜像上不可用 / 没有运营商配置时的输出特征（只认 AOSP 的原话，不猜）。 */
    private fun carrierConfigChannelAbsent(out: String): Boolean {
        val text = out.trim()
        return text.isEmpty() ||
            text.contains("No carrier config values found", ignoreCase = true) ||
            text.contains("not found") ||
            text.contains("Unknown command") ||
            text.contains("is not a valid key") ||
            text.contains("Error", ignoreCase = true)
    }

    @Test fun safeTokenGuardRejectsHostileInputsBeforeTheyReachShell() {
        // 白名单注入防护（CI 侧钉）：命令面工厂的输入校验在 JVM 单测已全覆盖（:core:shell），
        // 这里在真实进程里复核代表性的拒绝——含元字符的包名在命令构造期即抛（不进 shell）
        for (h in listOf("x; rm", "a`b", "\$ev", "sp ace")) {
            var rejected = false
            try {
                MockLocationCommands.allow(h)
            } catch (e: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("含元字符的包名必须在命令构造期被拒绝：$h", rejected)
        }
        assertEquals("shellQuote 转义后单引号闭合", "'a'\\''b'", ShizukuCommands.shellQuote("a'b"))
    }

    private companion object {
        const val TAG = "P11_SHELL_BASELINE"
    }
}
