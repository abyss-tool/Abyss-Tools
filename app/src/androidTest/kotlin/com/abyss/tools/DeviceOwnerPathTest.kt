package com.abyss.tools

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abyss.tools.privilege.AbyssDeviceAdminReceiver
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P11 原路线图顺延项 · DO（Device Owner）路径模拟器可行性验证 + `DeviceOwnerPathTest`
 * （路线图 §6.0 ③：AOSP `dpm set-device-owner` → 可行则 DeviceOwnerPathTest）。
 *
 * **验证目标**：策略委托轨（POLICY_DELEGATION）的 DO 前置——AOSP 官方 shell 通道
 * （`dpm set-device-owner`，须 shell/root 调用方）能把本 App 的**零策略**设备管理员接收器
 * （[AbyssDeviceAdminReceiver]，ARC-011/N-DO-001 探测底座——无任何设备策略动作）设为
 * Device Owner，且 `DevicePolicyManager.isDeviceOwnerApp` / `isAdminActive` 检测链在真实
 * DO 状态下如可查询。这是 Dhizuku 委托视图（M4）与策略委托轨的前提事实，此前零自动化证据。
 *
 * **范围与诚实边界**：
 *  - 只验证「DO 状态可被设置且可被检测」——**不执行任何 DO 级策略操作**（P11 操作目录仅收
 *    只读查询；OPEN-5 高危 DPM 操作明确排除）；
 *  - Dhizuku 的**委托链路**（跨 App binder 委托、三方交叉断言）不经本用例——真机台账 UNTESTED；
 *  - 仅在模拟器上执行（[assumeTrue] 守卫）：真机上设置 device owner 会改变用户设备的管理状态，
 *    自动化测试不得做此事——真机 DO 行为属真机验证台账。
 *
 * **环境事实（AOSP userdebug 模拟器）**：`dpm` 由 shell 调用；要求无账户、无既有 DO——
 * CI 模拟器每次任务全新启动，满足前提。设备级状态在作业生命周期内保留（无清理——`dpm`
 * 无可靠的 DO 卸除命令；CI 模拟器一次性，不影响其它用例的断言面）。
 * 证据口径：模拟器通过（API 34 AOSP x86_64）≠ 真机通过。
 */
@RunWith(AndroidJUnit4::class)
class DeviceOwnerPathTest {

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val target get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun shell(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd))
            .bufferedReader()
            .use { it.readText() }

    @Test fun deviceOwnerPathIsFeasibleAndDetectableOnAospEmulator() {
        // 真机守卫：仅模拟器执行（真机上设置 device owner = 改变用户设备管理状态，自动化测试不得做）
        assumeTrue("DO 路径用例仅在模拟器执行（当前设备非模拟器——跳过；真机 DO 行为见真机台账）", isEmulator())

        val receiver = ComponentName(target, AbyssDeviceAdminReceiver::class.java)
        val dpm = target.getSystemService(DevicePolicyManager::class.java)
        val component = target.packageName + "/" + receiver.className

        // ① 幂等前提：DO 已在位（本地重跑场景）= 本用例要证明的事实已成立，直接走检测链；
        //    否则经 AOSP 官方 shell 通道设置（失败输出含原因，如已存在账户）
        if (!dpm.isDeviceOwnerApp(target.packageName)) {
            val out = shell("dpm set-device-owner $component")
            assertTrue(
                "dpm set-device-owner 应在 AOSP 模拟器上可行（组件 $component，输出：${out.trim()}）",
                out.contains("Success") || out.contains("set the device owner"),
            )
        }

        // ② 检测链：真实 DO 状态下两个官方查询都成立（零策略接收器 + DO 身份——
        //    本 App 不设任何设备策略，策略面永远走用户显式动作，见 N-DO-001）
        assertTrue("isDeviceOwnerApp 应为 true（包 ${target.packageName}）", dpm.isDeviceOwnerApp(target.packageName))
        assertTrue("isAdminActive 应为 true（组件 $component）", dpm.isAdminActive(receiver))
    }

    /** 模拟器判定：与 Build.isEmulator 同源事实（ro.kernel.qemu / generic 指纹）。 */
    private fun isEmulator(): Boolean = Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("Emulator", ignoreCase = true) ||
        Build.PRODUCT.contains("sdk_gphone") || Build.HARDWARE.contains("goldfish") || Build.HARDWARE.contains("ranchu")
}
