package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 归墟 grant 的生命周期收口：过期清扫的有界性（NB：长驻进程不得无界增长）与
 * Binder 死亡后的全量失效（N-NXS-003「旧 grant 被清理」/ V-019）。
 */
class NexusGrantIssuerLifecycleTest {

    private val cert = "9f".repeat(32)
    private val caller = CallerIdentity(uid = 10234, packageName = "com.abyss.tools", certDigest = cert)
    private val caps = setOf(NexusCapability.REMOTE_BINDER)

    /** 可推进的时钟 + 每次不同的随机段（保证 grantId 两两不同）。 */
    private class Tick(var now: Long) {
        var seq = 0
        fun nextHex(): String = "%016x".format(++seq)
    }

    @Test
    fun `刚过期的 grant 仍按 EXPIRED 拒绝而不是 NOT_ISSUED`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        val grant = issuer.issue(caller, caps)
        repeat(NexusGrantIssuer.SWEEP_THRESHOLD) { issuer.issue(caller, caps) }
        tick.now += 1_000L
        // 过期后再签一笔，逼出一次清扫（表已过门槛）；宽限期内旧条目必须还在
        issuer.issue(caller, caps)
        val result = issuer.consume(grant, caller, caps, tick.now)
        assertEquals(GrantErrorCode.EXPIRED, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `过期超过一个 TTL 的 grant 被清扫 - 签发表保持有界`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        repeat(200) { issuer.issue(caller, caps) }
        tick.now += 10_000L // 过期满 10 个 TTL
        issuer.issue(caller, caps) // 触发机会性清扫
        assertEquals("只剩刚签发的这一笔仍有效", 1, issuer.activeCount)
    }

    @Test
    fun `未吊销的过期 grant 被清扫后按 NOT_ISSUED 拒绝`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        val old = issuer.issue(caller, caps)
        repeat(NexusGrantIssuer.SWEEP_THRESHOLD) { issuer.issue(caller, caps) }
        tick.now += 5_000L
        issuer.issue(caller, caps)
        val result = issuer.consume(old, caller, caps, tick.now)
        assertEquals(GrantErrorCode.NOT_ISSUED, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `刚吊销的 grant 在宽限期内仍按 REVOKED 拒绝`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        val revokedGrant = issuer.issue(caller, caps)
        assertTrue(issuer.revoke(revokedGrant.grantId))
        repeat(NexusGrantIssuer.SWEEP_THRESHOLD) { issuer.issue(caller, caps) }
        tick.now += 1_500L // 已过期，但过期未满一个 TTL（宽限期内）
        issuer.issue(caller, caps) // 触发清扫
        assertTrue(issuer.isRevoked(revokedGrant.grantId))
        assertEquals(
            GrantErrorCode.REVOKED,
            (issuer.consume(revokedGrant, caller, caps, tick.now).exceptionOrNull() as NexusGrantException).code,
        )
        assertFalse("重复吊销返回 false", issuer.revoke(revokedGrant.grantId))
    }

    @Test
    fun `过期已久的已吊销 grant 连同吊销记录一并清扫 - 表保持有界`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        val revokedGrant = issuer.issue(caller, caps)
        assertTrue(issuer.revoke(revokedGrant.grantId))
        repeat(NexusGrantIssuer.SWEEP_THRESHOLD) { issuer.issue(caller, caps) }
        tick.now += 100_000L // 过期远超一个 TTL
        issuer.issue(caller, caps) // 触发清扫
        // 宿主授权模式下每次会话回收都会吊销一枚 grant：这些记录不能永久留存
        assertFalse(issuer.isRevoked(revokedGrant.grantId))
        assertEquals(
            "早已过期的 grant 无论是否被吊销都会被拒绝，此时按未签发处理",
            GrantErrorCode.NOT_ISSUED,
            (issuer.consume(revokedGrant, caller, caps, tick.now).exceptionOrNull() as NexusGrantException).code,
        )
    }

    @Test
    fun `小表不触发清扫 - 行为与此前完全一致`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        val grant = issuer.issue(caller, caps)
        tick.now += 100_000L
        issuer.issue(caller, caps)
        // 表未达门槛：过期条目仍在，错误码仍是 EXPIRED
        assertEquals(GrantErrorCode.EXPIRED, (issuer.consume(grant, caller, caps, tick.now).exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `Binder 死亡全量失效 - 旧 grant 一律 NOT_ISSUED 且吊销表清空`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 60_000L, randomHex16 = tick::nextHex)
        val live = issuer.issue(caller, caps)
        val revokedGrant = issuer.issue(caller, caps)
        issuer.revoke(revokedGrant.grantId)
        assertEquals(1, issuer.invalidateAll())
        assertEquals(0, issuer.activeCount)
        assertFalse(issuer.isRevoked(revokedGrant.grantId))
        val stale = issuer.consume(live, caller, caps, tick.now)
        assertEquals(GrantErrorCode.NOT_ISSUED, (stale.exceptionOrNull() as NexusGrantException).code)
        // 常驻服务重启后重新取权照常成立
        val fresh = issuer.issue(caller, caps)
        assertTrue(issuer.consume(fresh, caller, caps, tick.now).isSuccess)
    }

    @Test
    fun `全量失效时只统计仍有效的 grant`() {
        val tick = Tick(1_000_000L)
        val issuer = NexusGrantIssuer(clock = { tick.now }, ttlMs = 1_000L, randomHex16 = tick::nextHex)
        issuer.issue(caller, caps)
        issuer.issue(caller, caps)
        tick.now += 5_000L
        issuer.issue(caller, caps)
        assertEquals("两笔已过期不计入", 1, issuer.invalidateAll())
        assertEquals(0, issuer.invalidateAll())
    }
}
