package com.abyss.tools.core.common.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DSG-001 会话编排与有界降级（纯 JVM）。
 *
 * 重点钉死五处：
 *  - 有序：严格按 chain 顺序尝试，首次成功即停并写账本；
 *  - 有界：链长由 RoutePlanner.MAX_CHAIN 约束，本内核不扩张；
 *  - 可解释：每步都有结构化原因码（含判定兜底推导）；
 *  - 需当次确认的路由不进自动降级链（显式锁定才可执行）；
 *  - Overlay 一族失败即停止降级并转手动引导。
 */
class RouteSessionTest {

    private fun plan(vararg chain: DisguiseRoute): RoutePlan =
        RoutePlan(
            suite = chain.firstOrNull()?.suite ?: DisguiseSuite.BATTERY,
            primary = chain.firstOrNull(),
            chain = chain.toList(),
            reason = "测试固定链",
        )

    /** 便捷执行器：按给定证据表逐路由取证，未登记的路由抛错（测试暴露漏配）。 */
    private fun executorOf(
        vararg outcomes: Pair<DisguiseRoute, RouteExecution>,
    ): RouteExecutor {
        val table = outcomes.toMap()
        return RouteExecutor { route ->
            table[route] ?: error("测试未为 ${route.name} 配置执行结果")
        }
    }

    /**
     * 全证据齐的成功取证：覆盖 R / C / P 三层各自的决定性通道。
     * 只给 appReadOk 仅够 R 层 —— P 层路由（BATTERY_DEMO / SIGNAL_DEMO_NETWORK）
     * 只认 pixelOk，按层取证纪律缺像素证据不得判 APPLIED。
     */
    private fun applied() = RouteExecution(
        EffectEvidence(commandOk = true, configOk = true, pixelOk = true, appReadOk = true),
    )

    @Test
    fun `首次成功即停并写账本`() {
        val outcome = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS),
            executor = executorOf(DisguiseRoute.BATTERY_DUMPSYS to applied()),
            startSeq = 5,
            clock = { 1000L },
        )
        assertEquals(DisguiseRoute.BATTERY_DUMPSYS, outcome.applied)
        assertEquals(1, outcome.steps.size)
        assertEquals(EffectVerdict.APPLIED, outcome.steps.single().verdict)
        assertNull("成功步无失败码", outcome.steps.single().failure)
        assertEquals(5, outcome.ledger.single().seq)
        assertEquals(1000L, outcome.ledger.single().startedAtEpochMs)
        assertFalse(outcome.handedOff)
        assertFalse(outcome.exhausted)
    }

    @Test
    fun `主路失败按链有序降级到次路`() {
        val outcome = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS, DisguiseRoute.BATTERY_DEMO),
            executor = executorOf(
                DisguiseRoute.BATTERY_DUMPSYS to RouteExecution(
                    EffectEvidence(commandOk = true, configOk = true),
                    failure = RouteFailure.APP_READ_UNCHANGED,
                ),
                DisguiseRoute.BATTERY_DEMO to applied(),
            ),
        )
        assertEquals(
            listOf(DisguiseRoute.BATTERY_DUMPSYS, DisguiseRoute.BATTERY_DEMO),
            outcome.steps.map { it.route },
        )
        assertEquals(RouteFailure.APP_READ_UNCHANGED, outcome.steps.first().failure)
        assertEquals(DisguiseRoute.BATTERY_DEMO, outcome.applied)
        assertEquals(1, outcome.ledger.size)
    }

    @Test
    fun `需当次确认的路由不进自动降级链`() {
        // SIGNAL_REAL_CONNECTIVITY 是元数据标记的 needsConfirm 路由。
        val confirmRoute = DisguiseRoute.SIGNAL_REAL_CONNECTIVITY
        assertTrue("真断网路由应被标记为需确认", confirmRoute.needsConfirm)

        val outcome = RouteSession.run(
            plan = plan(confirmRoute, DisguiseRoute.SIGNAL_DEMO_NETWORK),
            executor = executorOf(DisguiseRoute.SIGNAL_DEMO_NETWORK to applied()),
        )
        val skipped = outcome.steps.first()
        assertEquals(confirmRoute, skipped.route)
        assertEquals(EffectVerdict.BLOCKED, skipped.verdict)
        assertEquals(RouteFailure.CONFIRM_REQUIRED, skipped.failure)
        assertEquals("确认路由被跳过后应落到次路", DisguiseRoute.SIGNAL_DEMO_NETWORK, outcome.applied)
    }

    @Test
    fun `显式锁定后需确认的路由可执行`() {
        val confirmRoute = DisguiseRoute.SIGNAL_REAL_CONNECTIVITY
        val outcome = RouteSession.run(
            plan = plan(confirmRoute),
            executor = executorOf(confirmRoute to applied()),
            locked = confirmRoute,
        )
        assertEquals(confirmRoute, outcome.applied)
        assertEquals(EffectVerdict.APPLIED, outcome.steps.single().verdict)
        assertNull(outcome.steps.single().failure)
    }

    @Test
    fun `叠加视图失败即停止降级并转手动引导`() {
        val outcome = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_OVERLAY, DisguiseRoute.BATTERY_DEMO),
            executor = executorOf(
                DisguiseRoute.BATTERY_OVERLAY to RouteExecution(
                    EffectEvidence(commandOk = true, pixelOk = false),
                    failure = RouteFailure.CAPABILITY_MISSING,
                ),
                // 次路本不该被尝试；若被执行器访问即 error，测试即失败。
            ),
        )
        assertTrue("Overlay 失败应转手动引导", outcome.handedOff)
        assertNull(outcome.applied)
        assertEquals("Overlay 失败后不再尝试后续路由", 1, outcome.steps.size)
        assertFalse(outcome.exhausted)
    }

    @Test
    fun `全部失败则不落点且标记耗尽`() {
        val outcome = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS, DisguiseRoute.BATTERY_DEMO),
            executor = executorOf(
                DisguiseRoute.BATTERY_DUMPSYS to RouteExecution(EffectEvidence(commandOk = false)),
                DisguiseRoute.BATTERY_DEMO to RouteExecution(EffectEvidence(commandOk = true, pixelOk = false)),
            ),
        )
        assertNull(outcome.applied)
        assertTrue(outcome.exhausted)
        assertFalse(outcome.handedOff)
        assertTrue(outcome.ledger.isEmpty())
        assertEquals(2, outcome.steps.size)
    }

    @Test
    fun `失败码按判定兜底推导`() {
        // 层 R：命令成功 + 配置回读 → 仅配置写入 → App 读数未变。
        val rConfig = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS),
            executor = executorOf(
                DisguiseRoute.BATTERY_DUMPSYS to RouteExecution(EffectEvidence(commandOk = true, configOk = true)),
            ),
        )
        assertEquals(EffectVerdict.CONFIG_WRITTEN_ONLY, rConfig.steps.single().verdict)
        assertEquals(RouteFailure.APP_READ_UNCHANGED, rConfig.steps.single().failure)

        // 层 R：命令成功但无回读 → 未验证 → App 读数未变。
        val rBare = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS),
            executor = executorOf(
                DisguiseRoute.BATTERY_DUMPSYS to RouteExecution(EffectEvidence(commandOk = true)),
            ),
        )
        assertEquals(EffectVerdict.UNVERIFIED, rBare.steps.single().verdict)
        assertEquals(RouteFailure.APP_READ_UNCHANGED, rBare.steps.single().failure)

        // 命令被拦截 → 被拦截 → 能力不足。
        val blocked = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS),
            executor = executorOf(
                DisguiseRoute.BATTERY_DUMPSYS to RouteExecution(EffectEvidence(commandOk = false)),
            ),
        )
        assertEquals(EffectVerdict.BLOCKED, blocked.steps.single().verdict)
        assertEquals(RouteFailure.CAPABILITY_MISSING, blocked.steps.single().failure)

        // 已回滚 → 回读不一致。
        val reverted = RouteSession.run(
            plan = plan(DisguiseRoute.BATTERY_DUMPSYS),
            executor = executorOf(
                DisguiseRoute.BATTERY_DUMPSYS to RouteExecution(
                    EffectEvidence(commandOk = true, configOk = false),
                    rolledBack = true,
                ),
            ),
        )
        assertEquals(EffectVerdict.REVERTED, reverted.steps.single().verdict)
        assertEquals(RouteFailure.READBACK_MISMATCH, reverted.steps.single().failure)
    }

    @Test
    fun `空计划返回空轨迹`() {
        val outcome = RouteSession.run(
            plan = RoutePlan(DisguiseSuite.LOCATION, primary = null, chain = emptyList(), reason = "无可用路由"),
            executor = executorOf(),
        )
        assertNull(outcome.applied)
        assertTrue(outcome.steps.isEmpty())
        assertTrue(outcome.timeline.isEmpty())
        assertTrue(outcome.exhausted)
    }
}
