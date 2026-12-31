package com.abyss.tools

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abyss.tools.core.device.archive.ArchiveProvenance
import com.abyss.tools.core.device.archive.ArchiveWriteResult
import com.abyss.tools.core.device.archive.ChangeKind
import com.abyss.tools.core.device.archive.IdentityStrength
import com.abyss.tools.core.device.archive.StoreStatus
import com.abyss.tools.core.device.archive.VerificationLevel
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.device.AndroidDeviceProbe
import com.abyss.tools.device.AndroidLocalReaders
import com.abyss.tools.device.DeviceArchiveAssembly
import com.abyss.tools.device.FileDeviceArchiveStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * P10-C · CI 模拟器设备档案证据行（DC-028 §7；P10 技术方案 §8）。
 *
 * 在真实 Android 系统进程里跑生产探测器 + 生产磁盘存储 + 注册表：登记 → 落盘 → 新注册表回读 →
 * 跨进程语义（再次观测 → 观测追加 → REPEATED_OBSERVATION）。来源标 EMULATOR_CI（注册表强制要求
 * 模拟器线索为真）。证据口径：本用例通过 = **模拟器通过（API 34 x86_64）**，不代表任何真机结果。
 */
@RunWith(AndroidJUnit4::class)
class DeviceArchiveEmulatorTest {

    private class UiAutomationShellGateway : ShellGateway {
        override suspend fun exec(command: String): Result<ShellResult> = runCatching {
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            val stdout = ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
            ShellResult(exitCode = 0, stdout = stdout, stderr = "")
        }
    }

    @Test fun realProbePersistsToDiskAndReloads() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "device-archive-test")
        dir.deleteRecursively()
        val store = FileDeviceArchiveStore(dir)
        try {
            val profile = runBlocking {
                AndroidDeviceProbe(gateway = UiAutomationShellGateway(), local = AndroidLocalReaders(context), clockMs = { 0L })
                    .probe(shellAvailable = true)
            }
            val first = com.abyss.tools.core.device.archive.DeviceArchiveRegistry(store, appVersion = { "emulator-test" })
            first.load()
            assertEquals(StoreStatus.OK, first.state.value.storeStatus)
            val result = first.recordObservation(profile, ArchiveProvenance.EMULATOR_CI)
            Log.i(TAG, "P10 emulator archive row: $result identityKey=${profile.identity.identityKey.value} soc=${profile.identity.soc.family.value}")
            assertTrue("模拟器上应可归档：$result", result is ArchiveWriteResult.Recorded)
            result as ArchiveWriteResult.Recorded
            assertEquals(ChangeKind.CREATED, result.change)
            val entry = first.find(result.entryId)!!.entry
            assertEquals(IdentityStrength.FULL, entry.strength)
            assertEquals(VerificationLevel.SINGLE_OBSERVATION, entry.verification)
            assertEquals(ArchiveProvenance.EMULATOR_CI, entry.provenance)
            assertTrue(first.validate().ok)
            assertTrue(File(dir, DeviceArchiveAssembly.ARCHIVE_FILE).isFile)

            // 「重启」：新注册表从磁盘回读同一档案；再次观测 → 追加 → REPEATED_OBSERVATION
            val second = com.abyss.tools.core.device.archive.DeviceArchiveRegistry(store, appVersion = { "emulator-test" })
            val reloaded = second.find(result.entryId) // find 触发装载
            assertEquals(StoreStatus.OK, second.state.value.storeStatus)
            assertNotNull("档案应已持久化并可回读", reloaded)
            assertEquals(1, reloaded!!.observations.size)
            val again = second.recordObservation(profile, ArchiveProvenance.EMULATOR_CI)
            assertTrue(again.toString(), again is ArchiveWriteResult.Recorded)
            assertEquals(ChangeKind.OBSERVATION_APPENDED, (again as ArchiveWriteResult.Recorded).change)
            assertEquals(VerificationLevel.REPEATED_OBSERVATION, second.find(result.entryId)!!.entry.verification)
            assertEquals(2, second.observations(result.entryId).size)
            // LOCAL_OBSERVED 在模拟器上同样合法（普通进程口径）
            assertTrue(second.recordObservation(profile) is ArchiveWriteResult.Recorded)
        } finally {
            dir.deleteRecursively()
        }
    }

    private companion object {
        const val TAG = "DeviceArchiveEmulatorTest"
    }
}
