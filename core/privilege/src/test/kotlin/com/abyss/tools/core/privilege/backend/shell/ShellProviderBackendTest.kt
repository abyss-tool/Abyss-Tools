package com.abyss.tools.core.privilege.backend.shell

import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · ShellProviderBackend 契约（FR-023 / 死锁②：S1~S4 分立 + 断言纪律）。
 * 覆盖：状态映射（S2∧S3）/ 授权路径四态 / 身份断言读回矩阵（2000 / 0 / 非预期 /
 * 超时 / 非零 / 不可解析）/ 断言缓存失效（通道事实翻转——D2-3 进程生命周期口径）。
 */
class ShellProviderBackendTest {

    /** 可拨动通道（快照 + 断言执行均可注入）。 */
    private class FakeAccess(
        var snapshotValue: ShellProviderBackend.ShellChannelSnapshot =
            ShellProviderBackend.ShellChannelSnapshot(managerInstalled = true, binderAlive = true, authorized = true, serverUidHint = 2000),
        var assertionResult: Result<ChannelOutcome> =
            Result.success(ChannelOutcome(0, "uid=2000(shell) gid=2000(shell)", "", timedOut = false, truncated = false)),
    ) : ShellProviderBackend.ShellChannelAccess {
        val assertionCommands = mutableListOf<String>()
        override fun snapshot(): ShellProviderBackend.ShellChannelSnapshot = snapshotValue
        override suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> {
            assertionCommands += command
            return assertionResult
        }
    }

    private fun backend(access: FakeAccess = FakeAccess()) = ShellProviderBackend(access) { 0L }

    // ---- status = S2 ∧ S3（死锁② §2.3 P11-B 定稿）----

    @Test fun statusMapsS2AndS3() {
        val access = FakeAccess()
        val b = backend(access)
        assertEquals(BackendStatus.AVAILABLE, b.status()) // S2 ✓ ∧ S3 ✓

        access.snapshotValue = access.snapshotValue.copy(binderAlive = false)
        assertEquals(BackendStatus.UNAVAILABLE, b.status()) // S2 ✗（授权在也不可用——binder 优先）

        access.snapshotValue = access.snapshotValue.copy(binderAlive = true, authorized = false)
        assertEquals(BackendStatus.UNAVAILABLE, b.status()) // S3 ✗——**授权成功 ≠ 宣称一切可用**
    }

    // ---- 授权路径四态（fail-closed，不假装成功）----

    @Test fun requestAuthorizationPaths() = runBlocking {
        val access = FakeAccess()
        val b = backend(access)

        // 已授权 → 事实句柄
        assertTrue(b.requestAuthorization().isSuccess)

        // 未装 → 人话失败
        access.snapshotValue = access.snapshotValue.copy(managerInstalled = false, binderAlive = false, authorized = false)
        assertTrue(b.requestAuthorization().isFailure)

        // 装了未启动 → 失败
        access.snapshotValue = access.snapshotValue.copy(managerInstalled = true, binderAlive = false, authorized = false)
        assertTrue(b.requestAuthorization().isFailure)

        // 就绪未授权 → P11-B 视图不发起授权（BackendNotExecutable——诚实）
        access.snapshotValue = access.snapshotValue.copy(binderAlive = true, authorized = false)
        val denied = b.requestAuthorization()
        assertTrue(denied.isFailure)
        assertTrue(denied.exceptionOrNull() is BackendNotExecutable)
    }

    // ---- 身份断言读回矩阵（唯一可信源）----

    @Test fun assertionMapsShellUidToAdbShell() = runBlocking {
        val b = backend()
        assertEquals(PrivilegeElevation.ADB_SHELL, b.verifyGrantedCapabilities().getOrNull())
    }

    @Test fun assertionMapsRootServerUidToRootTier() = runBlocking {
        // root 服务端：按断言升判（四红线 3——Shizuku 不自动等于固定等级）
        val access = FakeAccess(
            assertionResult = Result.success(ChannelOutcome(0, "uid=0(root) gid=0(root)", "", false, false)),
        )
        assertEquals(PrivilegeElevation.ROOT_UID, backend(access).verifyGrantedCapabilities().getOrNull())
    }

    @Test fun assertionMapsUnexpectedUidToLowerstTier() = runBlocking {
        // 非预期身份（uid=10000）：就低就实——绝不猜
        val access = FakeAccess(
            assertionResult = Result.success(ChannelOutcome(0, "uid=10000(u0_a0)", "", false, false)),
        )
        assertEquals(PrivilegeElevation.NORMAL_APP, backend(access).verifyGrantedCapabilities().getOrNull())
    }

    @Test fun assertionTimeoutFailsClosed() = runBlocking {
        val access = FakeAccess(
            assertionResult = Result.success(ChannelOutcome(-9, "", "", timedOut = true, truncated = false)),
        )
        val b = backend(access)
        assertTrue(b.verifyGrantedCapabilities().isFailure)
        assertNull(b.asserted) // 断言失败不留缓存
    }

    @Test fun assertionNonZeroExitFailsClosed() = runBlocking {
        val access = FakeAccess(
            assertionResult = Result.success(ChannelOutcome(1, "", "denied", timedOut = false, truncated = false)),
        )
        assertTrue(backend(access).verifyGrantedCapabilities().isFailure)
    }

    @Test fun assertionUnparseableOutputFailsClosed() = runBlocking {
        val access = FakeAccess(
            assertionResult = Result.success(ChannelOutcome(0, "gibberish", "", false, false)),
        )
        assertTrue(backend(access).verifyGrantedCapabilities().isFailure)
    }

    @Test fun assertionChannelExceptionFailsClosed() = runBlocking {
        val access = FakeAccess(assertionResult = Result.failure(IllegalStateException("binder died")))
        assertTrue(backend(access).verifyGrantedCapabilities().isFailure)
    }

    // ---- 断言缓存 = 进程生命周期；通道事实翻转即失效（A-006 / D2-3）----

    @Test fun assertionCacheInvalidatedOnChannelFactFlip() = runBlocking {
        val access = FakeAccess()
        val b = backend(access)
        assertNull(b.asserted) // 未断言

        b.verifyGrantedCapabilities()
        assertEquals(PrivilegeElevation.ADB_SHELL, b.asserted) // 断言后缓存

        // binder 死亡 → 缓存即时失效（binderDead→全作废——矩阵 §2 断连语义）
        access.snapshotValue = access.snapshotValue.copy(binderAlive = false)
        assertNull(b.asserted)

        // 通道恢复但未重断言 → 仍 null（重启恢复扫描同款：无残留断言）
        access.snapshotValue = access.snapshotValue.copy(binderAlive = true)
        assertNull(b.asserted)
    }

    @Test fun revokeAndCloseClearAssertion() = runBlocking {
        val b = backend()
        b.verifyGrantedCapabilities()
        assertNotNull(b.asserted)
        b.revokeAuthorization()
        assertNull(b.asserted)
        b.closeSession()
        assertNull(b.asserted)
    }

    // ---- 断言命令面封闭（零任意命令——只许固定常量 id）----

    @Test fun assertionUsesOnlyFixedConstant() = runBlocking {
        val access = FakeAccess()
        backend(access).verifyGrantedCapabilities()
        assertEquals(listOf(ShellProviderBackend.ASSERTION_COMMAND), access.assertionCommands)
        assertEquals("id", ShellProviderBackend.ASSERTION_COMMAND)
    }

    // ---- 元数据登记面 ----

    @Test fun metadataFields() {
        val m = backend().metadata()
        assertEquals("shizuku-shell", m.id)
        assertEquals(com.abyss.tools.core.privilege.backend.BackendTrack.SHELL_CHANNEL, m.track)
        assertTrue(backend().requiredCapabilities().isEmpty())
    }
}
