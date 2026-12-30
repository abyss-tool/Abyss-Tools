package com.abyss.tools

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.device.AndroidDeviceProbe
import com.abyss.tools.device.AndroidLocalReaders
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P9 · CI 模拟器设备识别矩阵行（N-DPR-001 0.5 FR-016 / AC-007）。
 *
 * 在真实 Android 系统进程里跑生产探测器 [AndroidDeviceProbe]：本地通道用真实实现
 * （/proc、EGL、Settings），特权 shell 通道用 `UiAutomation.executeShellCommand`
 * （身份等价于 shell uid 2000；与 Shizuku 通道的差异：拿不到退出码 / stderr、不经 `sh -c`——
 * 对六条固定只读命令足够，但 `which su` 的退出码路径不在此覆盖）。
 *
 * 证据口径：本用例通过 = **模拟器通过（API 34 AOSP x86_64）**，不代表任何真机结果。
 * 断言只取结构不变量 + 模拟器稳定事实（厂商 / API / ABI / 核心数 / SELinux / shell uid），
 * 不对 `Build.TYPE` 等随镜像变化的取值做假设。识别摘要写入 logcat 随 CI artifact 留档。
 */
@RunWith(AndroidJUnit4::class)
class DeviceIdentificationEmulatorTest {

    /** 测试专用网关：UiAutomation shell 身份执行只读命令（拿不到退出码，按成功处理）。 */
    private class UiAutomationShellGateway : ShellGateway {
        override suspend fun exec(command: String): Result<ShellResult> = runCatching {
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            val stdout = ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
            ShellResult(exitCode = 0, stdout = stdout, stderr = "")
        }
    }

    @Test
    fun realProbeOnEmulatorProducesStructuredIdentity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        suspend fun probeOnce() = AndroidDeviceProbe(
            gateway = UiAutomationShellGateway(),
            local = AndroidLocalReaders(context),
            clockMs = { 0L },
        ).probe(shellAvailable = true)
        var profile = runBlocking { probeOnce() }
        // GL 读取在软件 GPU 的 2 vCPU runner 上偶发超时：只在超时 / 忙碌时重探一次（不给失败放水）
        val gpuNote = profile.identity.gpu.renderer.note.orEmpty()
        if (profile.identity.gpu.renderer.source == EvidenceSource.UNKNOWN && (gpuNote.contains("超时") || gpuNote.contains("进行"))) {
            Log.i(TAG, "GL read timed out on first attempt; retrying once")
            profile = runBlocking { probeOnce() }
        }
        val id = profile.identity
        Log.i(TAG, "P9 emulator matrix row: " + describe(profile))

        // ── 模拟器稳定事实（API 34 AOSP default x86_64 镜像）──
        // 厂商为系统声明值：AOSP default 镜像实测为 "unknown"（非 Google 品牌镜像），只断言非空并记录
        assertNotNull(profile.manufacturer)
        assertEquals(34, profile.apiLevel)
        assertEquals("14", profile.releaseVersion)
        assertEquals("x86_64", profile.abis.first())
        assertEquals("x86_64", id.cpu.architecture.value)
        assertTrue("cpuinfo 核心数应 ≥ 2，实际 ${id.cpu.coreCount.value}", (id.cpu.coreCount.value ?: 0) >= 2)
        assertEquals(EvidenceSource.MEASURED, id.cpu.coreCount.source)
        assertEquals(SelinuxState.ENFORCING, profile.selinux)
        assertEquals(EvidenceSource.MEASURED, id.selinux.source)
        assertEquals(2000, id.privilege.shellIdentity.value?.uid)
        assertEquals(EvidenceSource.MEASURED, id.privilege.shellIdentity.source)
        assertEquals(SocFamily.VIRTUAL, id.soc.family.value)
        assertEquals(EvidenceSource.INFERRED, id.soc.family.source)
        assertEquals(true, id.boot.emulator.value)
        assertTrue("模拟器线索应 ≥ 2 条", id.boot.emulator.evidence.orEmpty().contains("；"))

        // ── 结构检查（FieldReading 不变量由构造期 require 守住，这里做运行期复核）──
        assertEquals(EvidenceSource.MEASURED, id.kernel.source)
        assertTrue("内核主版本应 ≥ 4，实际 ${id.kernel.value?.raw}", (id.kernel.value?.major ?: 0) >= 4)
        assertEquals(ReadingChannel.SHELL, id.kernel.channel)
        assertEquals("GPU 渲染器应可实测：${id.gpu.renderer.note}", EvidenceSource.MEASURED, id.gpu.renderer.source)
        assertNotNull(id.gpu.renderer.value)
        assertEquals(EvidenceSource.INFERRED, id.gpu.family.source)
        assertEquals(EvidenceSource.DECLARED, id.androidBuild.type.source)
        assertNotNull(id.androidBuild.type.value)
        assertNotNull(id.androidBuild.tags.value)
        assertEquals(EvidenceSource.MEASURED, id.privilege.adbEnabled.source)
        assertEquals(true, id.privilege.adbEnabled.value)
        assertEquals(EvidenceSource.DECLARED, id.boot.debuggable.source)
        assertNotNull(id.identityKey.value)
        assertEquals(16, id.identityKey.value!!.length)
        assertTrue("bootloaderLocked 取值域 {true, null}", profile.bootloaderLocked == null || profile.bootloaderLocked == true)
        assertInvariant(id.soc.family); assertInvariant(id.cpu.coreCount); assertInvariant(id.cpu.clusterSummary)
        assertInvariant(id.cpu.coreNames); assertInvariant(id.gpu.family); assertInvariant(id.boot.verifiedBootState)
        assertInvariant(id.boot.bootloaderLocked); assertInvariant(id.boot.emulator); assertInvariant(id.privilege.suPath)
        assertInvariant(id.privilege.rootManagerFamilies); assertInvariant(id.identityKey); assertInvariant(id.kernel)

        // ── 模拟器上随镜像而定的项只记录不断言（su 是否存在、verifiedbootstate、Build.TYPE 等）──
        Log.i(TAG, "image-dependent: type=${id.androidBuild.type.value} su=${id.privilege.suPath.value}" +
            " vbs=${id.boot.verifiedBootState.value} bootloaderLocked=${profile.bootloaderLocked}")
    }

    private fun assertInvariant(f: FieldReading<*>) {
        assertEquals("source/value 不变量：$f", f.source == EvidenceSource.UNKNOWN, f.value == null)
    }

    private fun describe(profile: DeviceProfile): String {
        val id = profile.identity
        return listOf(
        "soc=${id.soc.family.value}(${id.soc.family.evidence})",
        "cpu=${id.cpu.coreCount.value}c/${id.cpu.vendorId.value}/${id.cpu.description.value}",
        "gpu=${id.gpu.vendor.value} | ${id.gpu.renderer.value} | ${id.gpu.family.value}",
        "build=${id.androidBuild.type.value}/${id.androidBuild.tags.value}/${id.androidBuild.buildId.value}",
        "boot=${id.boot.verifiedBootState.value}/${id.boot.vbmetaDeviceState.value}/${id.boot.verityMode.value}" +
            "/debuggable=${id.boot.debuggable.value}/secure=${id.boot.secure.value}/emulator=${id.boot.emulator.evidence}",
        "mfr=${profile.manufacturer}/model=${profile.model}" +
            " || priv=adb=${id.privilege.adbEnabled.value}/dev=${id.privilege.developerSettingsEnabled.value}(${id.privilege.developerSettingsEnabled.note})" +
            "/su=${id.privilege.suPath.value}/mgr=${id.privilege.rootManagerFamilies.value}/shell=${id.privilege.shellIdentity.value?.summary}",
        "kernel=${id.kernel.value?.raw}/${id.kernel.channel}",
        "key=${id.identityKey.value}",
        ).joinToString(" || ")
    }

    private companion object {
        const val TAG = "P9_DEVICE_IDENTITY"
    }
}
