package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.GrantErrorCode
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant
import com.abyss.tools.core.privilege.NexusGrantException
import com.abyss.tools.core.privilege.NexusSnapshot
import com.abyss.tools.core.privilege.PrivilegeClient
import com.abyss.tools.core.shell.ShellExecOptions
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.ShizukuUnavailableException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 归墟兼容门面（NexusShellAdapter）的纯 JVM 验收（N-NXS-002 §4 / I-10 接线配套）。
 *
 *  - fail-closed：取权失败不触达执行通道，并以人话 `ShizukuUnavailableException` 返回；
 *  - 放行后原样委托 delegate；
 *  - grant 复用只发生在「同一放行事实 + 有效期余量之内」，指纹变化 / 到期 /
 *    Binder 死亡 / 未装配指纹 / 取权失败 一律重新取权。
 */
class NexusShellAdapterTest {

    private val caller = CallerIdentity(
        uid = 10042,
        packageName = "com.abyss.tools",
        certDigest = "0123456789abcdef".repeat(4),
    )

    private class FakeClient(private val decision: () -> Result<NexusGrant>) : PrivilegeClient {
        var requests = 0

        override suspend fun request(
            required: Set<NexusCapability>,
            caller: CallerIdentity,
        ): Result<NexusGrant> {
            requests += 1
            return decision()
        }

        override suspend fun revoke(grantId: String): Result<Unit> = Result.success(Unit)

        override suspend fun snapshot(): NexusSnapshot = NexusSnapshot()
    }

    private class FakeGateway : ShellGateway {
        var execs = 0

        override suspend fun exec(command: String): Result<ShellResult> = exec(command, ShellExecOptions.DEFAULT)

        override suspend fun exec(command: String, options: ShellExecOptions): Result<ShellResult> {
            execs += 1
            return Result.success(ShellResult(exitCode = 0, stdout = command, stderr = ""))
        }
    }

    private fun grant(issuedAt: Long): NexusGrant = NexusGrant(
        grantId = "nx-0123456789abcdef",
        certDigest = caller.certDigest,
        uid = caller.uid,
        packageName = caller.packageName,
        capabilities = setOf(NexusCapability.REMOTE_BINDER),
        issuedAtEpochMs = issuedAt,
        ttlMs = 60_000L,
    )

    @Test
    fun `未就绪时 fail-closed 且不触达执行通道`() = runBlocking {
        val notReady = NexusGrantException(GrantErrorCode.PHASE_NOT_READY, "归墟未就绪（Idle）")
        val client = FakeClient { Result.failure(notReady) }
        val delegate = FakeGateway()
        val facade = NexusShellAdapter(delegate = delegate, client = client, caller = caller)

        val result = facade.exec("id")

        val error = result.exceptionOrNull()
        assertTrue("应为人话的 ShizukuUnavailableException，实际 $error", error is ShizukuUnavailableException)
        assertTrue((error as ShizukuUnavailableException).message!!.contains("特权通道未就绪"))
        assertEquals("取权失败不得执行命令", 0, delegate.execs)
    }

    @Test
    fun `非就绪类错误保留原因明细`() = runBlocking {
        val denied = NexusGrantException(GrantErrorCode.INSUFFICIENT_CAPS, "快照缺少能力：[HOOK_SANDBOX]")
        val facade = NexusShellAdapter(
            delegate = FakeGateway(),
            client = FakeClient { Result.failure(denied) },
            caller = caller,
        )

        val error = facade.exec("id").exceptionOrNull()

        assertTrue(error is ShizukuUnavailableException)
        assertTrue(error!!.message!!.contains("快照缺少能力"))
    }

    @Test
    fun `放行后原样委托执行通道`() = runBlocking {
        val client = FakeClient { Result.success(grant(issuedAt = 0L)) }
        val delegate = FakeGateway()
        val facade = NexusShellAdapter(delegate = delegate, client = client, caller = caller)

        val result = facade.exec("echo ok")

        assertEquals("echo ok", result.getOrThrow().stdout)
        assertEquals(1, delegate.execs)
        assertEquals(1, client.requests)
    }

    @Test
    fun `同一放行事实内复用 grant`() = runBlocking {
        val client = FakeClient { Result.success(grant(issuedAt = 0L)) }
        val delegate = FakeGateway()
        val facade = NexusShellAdapter(
            delegate = delegate,
            client = client,
            caller = caller,
            policyVersion = { "policy-a" },
            clock = { 1_000L },
        )

        repeat(5) { facade.exec("cmd") }

        assertEquals("高频 exec 不得逐条签发 grant", 1, client.requests)
        assertEquals(5, delegate.execs)
    }

    @Test
    fun `放行事实变化即重新取权`() = runBlocking {
        val client = FakeClient { Result.success(grant(issuedAt = 0L)) }
        var policy = "policy-a"
        val facade = NexusShellAdapter(
            delegate = FakeGateway(),
            client = client,
            caller = caller,
            policyVersion = { policy },
            clock = { 1_000L },
        )

        facade.exec("1")
        policy = "policy-b"
        facade.exec("2")

        assertEquals(2, client.requests)
    }

    @Test
    fun `grant 进入到期余量即不再复用`() = runBlocking {
        val client = FakeClient { Result.success(grant(issuedAt = 0L)) }
        var now = 0L
        val facade = NexusShellAdapter(
            delegate = FakeGateway(),
            client = client,
            caller = caller,
            policyVersion = { "policy-a" },
            clock = { now },
        )
        val margin = NexusShellAdapter.REFRESH_MARGIN_MS

        facade.exec("1")
        now = 60_000L - margin - 1L
        facade.exec("2")
        assertEquals("余量之外仍复用", 1, client.requests)

        now = 60_000L - margin
        facade.exec("3")
        assertEquals("进入余量必须重新取权", 2, client.requests)
    }

    @Test
    fun `Binder 死亡作废缓存`() = runBlocking {
        val client = FakeClient { Result.success(grant(issuedAt = 0L)) }
        val facade = NexusShellAdapter(
            delegate = FakeGateway(),
            client = client,
            caller = caller,
            policyVersion = { "policy-a" },
            clock = { 1_000L },
        )

        facade.exec("1")
        facade.invalidate()
        facade.exec("2")

        assertEquals(2, client.requests)
    }

    @Test
    fun `未装配指纹时每条命令都取权`() = runBlocking {
        val client = FakeClient { Result.success(grant(issuedAt = 0L)) }
        val facade = NexusShellAdapter(delegate = FakeGateway(), client = client, caller = caller)

        facade.exec("1")
        facade.exec("2")

        assertEquals("默认不缓存（迁移前语义）", 2, client.requests)
    }

    @Test
    fun `取权失败不缓存`() = runBlocking {
        var decision: Result<NexusGrant> = Result.failure(
            NexusGrantException(GrantErrorCode.PHASE_NOT_READY, "归墟未就绪（Idle）"),
        )
        val client = FakeClient { decision }
        val facade = NexusShellAdapter(
            delegate = FakeGateway(),
            client = client,
            caller = caller,
            policyVersion = { "policy-a" },
        )

        assertTrue(facade.exec("1").isFailure)
        assertTrue(facade.exec("2").isFailure)
        assertEquals("失败不得被缓存成后续的假拒绝", 2, client.requests)

        decision = Result.success(grant(issuedAt = 0L))
        assertTrue("通道恢复后同一指纹下必须放行", facade.exec("3").isSuccess)
        assertEquals(3, client.requests)
    }

    @Test
    fun `缓存凭证与调用方不符时不复用`() = runBlocking {
        val other = NexusGrant(
            grantId = "nx-ffffffffffffffff",
            certDigest = caller.certDigest,
            uid = caller.uid + 1,
            packageName = caller.packageName,
            capabilities = setOf(NexusCapability.REMOTE_BINDER),
            issuedAtEpochMs = 0L,
            ttlMs = 60_000L,
        )
        val client = FakeClient { Result.success(other) }
        val facade = NexusShellAdapter(
            delegate = FakeGateway(),
            client = client,
            caller = caller,
            policyVersion = { "policy-a" },
            clock = { 1_000L },
        )

        facade.exec("1")
        facade.exec("2")

        assertEquals("uid 不符的 grant 不得复用", 2, client.requests)
    }
}
