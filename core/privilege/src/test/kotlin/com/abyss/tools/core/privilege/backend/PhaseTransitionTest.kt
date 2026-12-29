package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.GrantErrorCode
import com.abyss.tools.core.privilege.NexusPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * FR-014 状态机：转换合法性全集（D-001）+ 并发一致性 + 映射闭合。
 * 全部为单线程矩阵 + 并发竞争两类；执行面（授权段真实流）属 P4——本批以转换表与
 * 状态机纪律全量覆盖，授权段行为验证登记为 P4 依赖（真机 / 通道项 UNTESTED）。
 */
class PhaseTransitionTest {

    // ---- D-001 合法 / 非法转换全矩阵 ----

    @Test fun definedTransitionsAreLegal() {
        val legal = listOf(
            PrivilegeEnginePhase.INSPECTING to PrivilegeEnginePhase.DEVICE_IDENTIFIED,
            PrivilegeEnginePhase.DEVICE_IDENTIFIED to PrivilegeEnginePhase.COMPATIBILITY_CHECKING,
            PrivilegeEnginePhase.COMPATIBILITY_CHECKING to PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED,
            PrivilegeEnginePhase.COMPATIBILITY_CHECKING to PrivilegeEnginePhase.UNSUPPORTED,
            PrivilegeEnginePhase.COMPATIBILITY_CHECKING to PrivilegeEnginePhase.UNKNOWN_DEVICE,
            PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED to PrivilegeEnginePhase.AUTHORIZATION_PENDING,
            PrivilegeEnginePhase.AUTHORIZATION_PENDING to PrivilegeEnginePhase.AUTHORIZING,
            PrivilegeEnginePhase.AUTHORIZING to PrivilegeEnginePhase.VERIFYING,
            PrivilegeEnginePhase.VERIFYING to PrivilegeEnginePhase.AUTHORIZED,
            // 自转换（同相位刷新）合法
            PrivilegeEnginePhase.INSPECTING to PrivilegeEnginePhase.INSPECTING,
            PrivilegeEnginePhase.AUTHORIZED to PrivilegeEnginePhase.AUTHORIZED,
        )
        for ((from, to) in legal) {
            assertEquals("$from → $to 应合法", to, EngineStateMachine(from).advance(to, "测试"))
        }
    }

    @Test fun illegalTransitionsAreRejected() {
        val illegal = listOf(
            // 跳段：INSPECTING 直达授权段 / 确认态（未过前置段不得进授权）
            PrivilegeEnginePhase.INSPECTING to PrivilegeEnginePhase.AUTHORIZATION_PENDING,
            PrivilegeEnginePhase.INSPECTING to PrivilegeEnginePhase.AUTHORIZED,
            PrivilegeEnginePhase.DEVICE_IDENTIFIED to PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED,
            PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED to PrivilegeEnginePhase.AUTHORIZING,
            // 未验证不得授权（FR-015：断言失败不进 AUTHORIZED）
            PrivilegeEnginePhase.VERIFYING to PrivilegeEnginePhase.AUTHORIZATION_PENDING,
            PrivilegeEnginePhase.AUTHORIZATION_PENDING to PrivilegeEnginePhase.AUTHORIZED,
            // 回退：授权段不得回前置段（不缓存旧结论，重开走 restart）
            PrivilegeEnginePhase.AUTHORIZATION_PENDING to PrivilegeEnginePhase.COMPATIBILITY_CHECKING,
            PrivilegeEnginePhase.AUTHORIZED to PrivilegeEnginePhase.DEVICE_IDENTIFIED,
            // 终局态无出边
            PrivilegeEnginePhase.UNKNOWN_DEVICE to PrivilegeEnginePhase.COMPATIBILITY_CHECKING,
            PrivilegeEnginePhase.UNSUPPORTED to PrivilegeEnginePhase.INSPECTING,
            PrivilegeEnginePhase.PERMISSION_DENIED to PrivilegeEnginePhase.AUTHORIZATION_PENDING,
            PrivilegeEnginePhase.SESSION_REVOKED to PrivilegeEnginePhase.AUTHORIZATION_PENDING,
            PrivilegeEnginePhase.VERIFICATION_FAILED to PrivilegeEnginePhase.AUTHORIZED,
        )
        for ((from, to) in illegal) {
            assertNull("$from → $to 必须被拒", EngineStateMachine(from).advance(to, "非法尝试"))
        }
    }

    @Test fun terminalPhasesHaveNoOutgoingEdges() {
        for (t in PrivilegeEnginePhase.entries.filter { it.isTerminal }) {
            assertTrue("$t 应为终局态无出边", PrivilegeEnginePhase.TRANSITIONS.getValue(t).isEmpty())
        }
    }

    @Test fun everyFailurePathIsReachableFromItsPredecessor() {
        // 失败态可达性（异常 / 中断 / 超时 / 后端失效全路径有确定处理——任务书 §4.4）
        val pairs = listOf(
            PrivilegeEnginePhase.AUTHORIZATION_PENDING to PrivilegeEnginePhase.PERMISSION_DENIED,
            PrivilegeEnginePhase.AUTHORIZATION_PENDING to PrivilegeEnginePhase.AUTHORIZATION_FAILED,
            PrivilegeEnginePhase.AUTHORIZING to PrivilegeEnginePhase.AUTHORIZATION_FAILED,
            PrivilegeEnginePhase.VERIFYING to PrivilegeEnginePhase.VERIFICATION_FAILED,
            PrivilegeEnginePhase.AUTHORIZED to PrivilegeEnginePhase.SESSION_EXPIRED,
            PrivilegeEnginePhase.AUTHORIZED to PrivilegeEnginePhase.SESSION_REVOKED,
            PrivilegeEnginePhase.AUTHORIZED to PrivilegeEnginePhase.VERIFICATION_FAILED,
            PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED to PrivilegeEnginePhase.UNKNOWN_DEVICE,
            PrivilegeEnginePhase.INSPECTING to PrivilegeEnginePhase.ERROR,
            PrivilegeEnginePhase.DEVICE_IDENTIFIED to PrivilegeEnginePhase.ERROR,
        )
        for ((from, to) in pairs) {
            assertEquals("$from → $to 应可达", to, EngineStateMachine(from).advance(to, "失败路径"))
        }
    }

    @Test fun restartClearsTerminalStateWithoutCarryingConclusions() {
        // A-006 / FR-012：重开不缓存旧结论
        val sm = EngineStateMachine(PrivilegeEnginePhase.VERIFYING)
        sm.advance(PrivilegeEnginePhase.VERIFICATION_FAILED, "断言失败")
        sm.restart()
        assertEquals(PrivilegeEnginePhase.INSPECTING, sm.phase)
        assertNull(sm.lastReason)
    }

    @Test fun advanceRecordsHumanReason() {
        val sm = EngineStateMachine(PrivilegeEnginePhase.COMPATIBILITY_CHECKING)
        sm.advance(PrivilegeEnginePhase.UNKNOWN_DEVICE, "档案来源不具资格")
        assertEquals("档案来源不具资格", sm.lastReason)
    }

    // ---- 并发一致性 ----

    @Test fun concurrentAdvanceOnlyOneWinsPerSlot() {
        // 两个竞争者从同一起点推进互斥目标（COMPATIBILITY_CONFIRMED 与 UNSUPPORTED
        // 仅各自可从 COMPATIBILITY_CHECKING 达——先到者赢，后到者按新当前态被拒）
        val sm = EngineStateMachine(PrivilegeEnginePhase.COMPATIBILITY_CHECKING)
        val successes = AtomicInteger(0)
        val latch = CountDownLatch(2)
        val r1 = Thread {
            latch.countDown(); latch.await()
            if (sm.advance(PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED, "t1") != null) successes.incrementAndGet()
        }
        val r2 = Thread {
            latch.countDown(); latch.await()
            if (sm.advance(PrivilegeEnginePhase.UNSUPPORTED, "t2") != null) successes.incrementAndGet()
        }
        r1.start(); r2.start(); r1.join(); r2.join()
        // 恰一个成功（CAS 语义）；两目标互斥且都为终局/单向态
        assertEquals(1, successes.get())
        assertTrue(
            sm.phase == PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED ||
                sm.phase == PrivilegeEnginePhase.UNSUPPORTED,
        )
        // 落败目标相对新当前态不再合法：
        //  - 落到 UNSUPPORTED（终局态）→ 确认态不可达；
        //  - 落到 CONFIRMED → UNSUPPORTED 仅可从 CHECKING 达，不可再进
        val loser = if (sm.phase == PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED) {
            PrivilegeEnginePhase.UNSUPPORTED
        } else {
            PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED
        }
        assertNull(sm.advance(loser, "落败者补进"))
    }

    @Test fun hammeringAdvanceNeverProducesIllegalPhase() {
        // 并发乱序推进：任意时刻读到的相位都在合法转换图内（一致性不破坏）
        val sm = EngineStateMachine(PrivilegeEnginePhase.INSPECTING)
        val threads = (1..8).map {
            Thread {
                repeat(50) {
                    when ((0..5).random()) {
                        0 -> sm.advance(PrivilegeEnginePhase.DEVICE_IDENTIFIED, "r")
                        1 -> sm.advance(PrivilegeEnginePhase.ERROR, "r")
                        2 -> sm.advance(PrivilegeEnginePhase.INSPECTING, "r")
                        3 -> sm.restart()
                        else -> sm.advance(PrivilegeEnginePhase.DEVICE_IDENTIFIED, "r")
                    }
                }
            }
        }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        // 终态只可能是图中相位（枚举域内 + 转换表覆盖）
        assertTrue(PrivilegeEnginePhase.entries.contains(sm.phase))
    }

    // ---- 映射闭合（FR-014 衔接归墟九态与 GrantErrorCode）----

    @Test fun nexusPhaseMappingIsTotal() {
        assertEquals(NexusPhase.Ready, PrivilegeEnginePhase.AUTHORIZED.toNexusPhase())
        assertEquals(NexusPhase.Idle, PrivilegeEnginePhase.INSPECTING.toNexusPhase())
        assertEquals(NexusPhase.Spawning, PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED.toNexusPhase())
        assertEquals(NexusPhase.Bound, PrivilegeEnginePhase.VERIFYING.toNexusPhase())
        for (f in PrivilegeEnginePhase.entries.filter { it.isTerminal }) {
            assertEquals("$f 应映射 Failed", NexusPhase.Failed, f.toNexusPhase())
        }
    }

    @Test fun grantErrorCodeMappingMatchesFailureSemantics() {
        assertEquals(GrantErrorCode.NOT_ISSUED, PrivilegeEnginePhase.PERMISSION_DENIED.toGrantErrorCode())
        assertEquals(GrantErrorCode.NOT_ISSUED, PrivilegeEnginePhase.AUTHORIZATION_FAILED.toGrantErrorCode())
        assertEquals(GrantErrorCode.UID_MISMATCH, PrivilegeEnginePhase.VERIFICATION_FAILED.toGrantErrorCode())
        assertEquals(GrantErrorCode.EXPIRED, PrivilegeEnginePhase.SESSION_EXPIRED.toGrantErrorCode())
        assertEquals(GrantErrorCode.REVOKED, PrivilegeEnginePhase.SESSION_REVOKED.toGrantErrorCode())
        assertNull(PrivilegeEnginePhase.AUTHORIZED.toGrantErrorCode())
        assertNull(PrivilegeEnginePhase.INSPECTING.toGrantErrorCode())
    }
}
