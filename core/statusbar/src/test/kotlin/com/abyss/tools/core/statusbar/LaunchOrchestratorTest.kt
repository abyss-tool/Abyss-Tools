package com.abyss.tools.core.statusbar

import com.abyss.tools.core.common.Capability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 启动策略决策表（FR-LCH-003 / AC-LCH-001）：五类能力快照下 `planLaunch` 的输出顺序确定；
 * 并发闸门 / 冷却 / 重试预算（FR-LCH-004）与台账汇总（FR-LCH-005/006）纯 JVM 可测。
 */
class LaunchOrchestratorTest {

    private val OV = Capability.OVERLAY
    private val SH = Capability.SHIZUKU_SHELL

    private val allOk: Map<MethodId, MethodProbe> =
        MethodId.entries.associateWith { MethodProbe(it, ok = true) }

    private fun reasons(plan: LaunchPlan, feature: FeatureId): Map<MethodId?, String> =
        plan.features.filter { it.feature == feature }.flatMap { it.reasons }.associate { it.method to it.message }

    private fun display(plan: LaunchPlan, feature: FeatureId): List<MethodId> =
        plan.features.single { it.feature == feature }.display

    @Test
    fun `零权限快照：回落到零权限显示面并逐条记录原因`() {
        val plan = planLaunch(setOf(FeatureId.NET_SPEED, FeatureId.CLOCK), emptySet(), LaunchPolicy(), allOk, OverlayGateProbe.READY)
        assertEquals(listOf(MethodId.NOTIFICATION_ROW), display(plan, FeatureId.NET_SPEED))
        assertEquals(listOf(MethodId.IN_APP_BAR), display(plan, FeatureId.CLOCK))
        val why = reasons(plan, FeatureId.NET_SPEED)
        assertEquals("缺少：悬浮窗", why[MethodId.OVERLAY_BAR])
        assertEquals(ProbeReasons.NOT_WIRED, why[MethodId.WORKMANAGER_REFRESH])
        assertEquals(MethodId.TRAFFIC_STATS, plan.features.single { it.feature == FeatureId.NET_SPEED }.dataSources["依赖0"])
    }

    @Test
    fun `仅悬浮窗快照：覆盖层优先`() {
        val plan = planLaunch(
            setOf(FeatureId.NET_SPEED, FeatureId.BATTERY, FeatureId.LYRICS, FeatureId.ICON_HIDING),
            setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe.READY,
        )
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(plan, FeatureId.NET_SPEED))
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(plan, FeatureId.BATTERY))
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(plan, FeatureId.LYRICS))
        // 实验性的系统图标黑名单不进自动兜底；设备所有者通道未接线 → 回落覆盖层遮罩
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(plan, FeatureId.ICON_HIDING))
        assertEquals("实验性方式不进自动兜底，需手动指定", reasons(plan, FeatureId.ICON_HIDING)[MethodId.SHIZUKU_ICON_BLACKLIST])
    }

    @Test
    fun `仅 Shizuku 快照：实验性方式不自动启用，图标隐藏被如实拦截`() {
        val plan = planLaunch(setOf(FeatureId.NET_SPEED, FeatureId.ICON_HIDING), setOf(SH), LaunchPolicy(), allOk, OverlayGateProbe.READY)
        assertEquals(listOf(MethodId.NOTIFICATION_ROW), display(plan, FeatureId.NET_SPEED))
        assertTrue(display(plan, FeatureId.ICON_HIDING).isEmpty())
        val why = reasons(plan, FeatureId.ICON_HIDING)
        assertEquals(ProbeReasons.NOT_WIRED, why[MethodId.DEVICE_OWNER_HIDE_BAR])
        assertEquals("缺少：悬浮窗", why[MethodId.OVERLAY_BAR])
    }

    @Test
    fun `全权限快照 + 仅指定策略：多显示面同开，实验性方式须显式进白名单`() {
        val everything = setOf(OV, SH, Capability.DHIZUKU_ACTIVE, Capability.DEVICE_ADMIN_ACTIVE)
        val auto = planLaunch(setOf(FeatureId.ICON_HIDING), everything, LaunchPolicy(), allOk, OverlayGateProbe.READY)
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(auto, FeatureId.ICON_HIDING))

        val multi = LaunchPolicy(
            strategy = LaunchStrategy.ONLY_SPECIFIED,
            allowlist = mapOf(
                FeatureId.NET_SPEED to listOf(MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR, MethodId.LAUNCHER_WIDGET),
                FeatureId.ICON_HIDING to listOf(MethodId.SHIZUKU_ICON_BLACKLIST),
            ),
        )
        val plan = planLaunch(setOf(FeatureId.NET_SPEED, FeatureId.ICON_HIDING), setOf(OV, SH), multi, allOk, OverlayGateProbe.READY)
        assertEquals(
            listOf(MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR, MethodId.LAUNCHER_WIDGET),
            display(plan, FeatureId.NET_SPEED),
        )
        assertEquals(listOf(MethodId.SHIZUKU_ICON_BLACKLIST), display(plan, FeatureId.ICON_HIDING))
    }

    @Test
    fun `悬浮窗被撤销（探测不过）：不进尝试序列并回落`() {
        val probes = allOk + (MethodId.OVERLAY_BAR to MethodProbe(MethodId.OVERLAY_BAR, ok = false, reason = "悬浮窗授权已被系统收回"))
        val plan = planLaunch(setOf(FeatureId.BATTERY), setOf(OV), LaunchPolicy(), probes, OverlayGateProbe.READY)
        assertEquals(listOf(MethodId.NOTIFICATION_ROW), display(plan, FeatureId.BATTERY))
        assertEquals("悬浮窗授权已被系统收回", reasons(plan, FeatureId.BATTERY)[MethodId.OVERLAY_BAR])
    }

    @Test
    fun `手动指定策略：只试指定的一种，不兜底`() {
        val policy = LaunchPolicy(
            strategy = LaunchStrategy.MANUAL,
            manualChoice = mapOf(FeatureId.CLOCK to MethodId.LAUNCHER_WIDGET),
        )
        val plan = planLaunch(setOf(FeatureId.CLOCK), emptySet(), policy, allOk)
        assertEquals(listOf(MethodId.LAUNCHER_WIDGET), display(plan, FeatureId.CLOCK))

        // 指定了未接线方式 → 如实拦截，不静默换别的方式
        val unwired = LaunchPolicy(strategy = LaunchStrategy.MANUAL, manualChoice = mapOf(FeatureId.CLOCK to MethodId.QS_TILE))
        val blocked = planLaunch(setOf(FeatureId.CLOCK), emptySet(), unwired, allOk - MethodId.QS_TILE)
        assertTrue(display(blocked, FeatureId.CLOCK).isEmpty())
        assertEquals(ProbeReasons.text(ProbeKind.TILE_ADDED), reasons(blocked, FeatureId.CLOCK)[MethodId.QS_TILE])
    }

    @Test
    fun `用户排序覆盖默认序`() {
        val policy = LaunchPolicy(
            order = mapOf(FeatureId.BATTERY to listOf(MethodId.LAUNCHER_WIDGET, MethodId.OVERLAY_BAR)),
        )
        val plan = planLaunch(setOf(FeatureId.BATTERY), setOf(OV), policy, allOk)
        assertEquals(listOf(MethodId.LAUNCHER_WIDGET), display(plan, FeatureId.BATTERY))
    }

    @Test
    fun `无可用数据源的功能不进尝试序列并给人话原因`() {
        val probes = allOk + (MethodId.TRAFFIC_STATS to MethodProbe(MethodId.TRAFFIC_STATS, ok = false))
        val plan = planLaunch(setOf(FeatureId.NET_SPEED, FeatureId.METRICS), setOf(OV), LaunchPolicy(), probes, OverlayGateProbe.READY)
        assertTrue(display(plan, FeatureId.NET_SPEED).isEmpty())
        val why = reasons(plan, FeatureId.NET_SPEED)
        assertEquals(
            "无可用数据源：流量计数（本机不支持流量计数） / Shizuku 流量增强（${ProbeReasons.NOT_WIRED}）",
            why[null],
        )
        // 监控有两列依赖：电池广播可用、流量计数不可用 → 整功能仍被拦截（不半生效）
        assertTrue(display(plan, FeatureId.METRICS).isEmpty())
    }

    @Test
    fun `未探测一律按不可用处理（fail-closed）`() {
        val plan = planLaunch(setOf(FeatureId.NET_SPEED, FeatureId.CLOCK), setOf(OV), LaunchPolicy(), emptyMap(), OverlayGateProbe.READY)
        assertTrue(display(plan, FeatureId.NET_SPEED).isEmpty())
        assertEquals(listOf(MethodId.IN_APP_BAR), display(plan, FeatureId.CLOCK))
        assertEquals(ProbeReasons.text(ProbeKind.OVERLAY_GRANTED), reasons(plan, FeatureId.CLOCK)[MethodId.OVERLAY_BAR])
    }

    @Test
    fun `未开启的功能不进计划；空开关集得空计划`() {
        val plan = planLaunch(emptySet(), setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe.READY)
        assertTrue(plan.isEmpty)
        assertEquals(LaunchPlan.EMPTY.isEmpty, plan.isEmpty)
        val some = planLaunch(setOf(FeatureId.CLOCK), setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe.READY)
        assertEquals(listOf(FeatureId.CLOCK), some.features.map { it.feature })
    }

    // ── N-SBAR-002：覆盖层闸门 ⓪（单活所有权 / 几何可用性）────────────────

    @Test
    fun `覆盖层闸门未探测即不可用（fail-closed），自动兜底到下一显示面`() {
        val plan = planLaunch(setOf(FeatureId.NET_SPEED), setOf(OV), LaunchPolicy(), allOk)
        assertEquals(listOf(MethodId.NOTIFICATION_ROW), display(plan, FeatureId.NET_SPEED))
        assertEquals("状态栏覆盖层所有权未探测", reasons(plan, FeatureId.NET_SPEED)[MethodId.OVERLAY_BAR])
    }

    @Test
    fun `所有权被信号伪装占用：覆盖层跳过并记人话，自动兜底到下一显示面`() {
        val plan = planLaunch(setOf(FeatureId.NET_SPEED), setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe(ownerFree = false, geometryReady = true))
        assertEquals(listOf(MethodId.NOTIFICATION_ROW), display(plan, FeatureId.NET_SPEED))
        assertEquals(ProbeReasons.OVERLAY_OWNER_BUSY, reasons(plan, FeatureId.NET_SPEED)[MethodId.OVERLAY_BAR])
        assertEquals(ProbeReasons.text(ProbeKind.OVERLAY_OWNER_FREE), "信号显示伪装已占用状态栏覆盖层")
    }

    @Test
    fun `几何不可用：覆盖层跳过并给出几何人话，所有权原因优先`() {
        val plan = planLaunch(setOf(FeatureId.BATTERY), setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe(ownerFree = true, geometryReady = false))
        assertEquals(listOf(MethodId.NOTIFICATION_ROW), display(plan, FeatureId.BATTERY))
        assertEquals(ProbeReasons.text(ProbeKind.OVERLAY_GEOMETRY), reasons(plan, FeatureId.BATTERY)[MethodId.OVERLAY_BAR])
        val both = planLaunch(setOf(FeatureId.BATTERY), setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe(ownerFree = false, geometryReady = false))
        assertEquals("R0 所有权先于 R1 几何", ProbeReasons.OVERLAY_OWNER_BUSY, reasons(both, FeatureId.BATTERY)[MethodId.OVERLAY_BAR])
    }

    @Test
    fun `闸门就绪时覆盖层照常优先`() {
        val plan = planLaunch(setOf(FeatureId.NET_SPEED, FeatureId.CLOCK), setOf(OV), LaunchPolicy(), allOk, OverlayGateProbe.READY)
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(plan, FeatureId.NET_SPEED))
        assertEquals(listOf(MethodId.OVERLAY_BAR), display(plan, FeatureId.CLOCK))
        assertEquals(OverlayGateProbe(true, true), OverlayGateProbe.READY)
    }

    @Test
    fun `闸门只约束覆盖层：非覆盖面在未探测时仍可用`() {
        val plan = planLaunch(setOf(FeatureId.CLOCK), emptySet(), LaunchPolicy(), allOk)
        assertEquals(listOf(MethodId.IN_APP_BAR), display(plan, FeatureId.CLOCK))
        assertEquals("状态栏覆盖层所有权未探测", reasons(plan, FeatureId.CLOCK)[MethodId.OVERLAY_BAR])
    }

    @Test
    fun `台账：重叠裁决人话独立成列且去重，clear 一并清空`() {
        val ledger = LaunchLedger()
        ledger.recordOverlap(listOf(OverlapReason("系统状态栏右侧已有信号图标，已不画自绘信号格", "R3 SIGNAL")))
        ledger.recordOverlap(listOf(OverlapReason("系统状态栏右侧已有信号图标，已不画自绘信号格", "dup"), OverlapReason("按平台挖孔真值与保守估算避让原状态栏")))
        val summary = ledger.summary()
        assertEquals(listOf("系统状态栏右侧已有信号图标，已不画自绘信号格", "按平台挖孔真值与保守估算避让原状态栏"), summary.overlap)
        assertTrue(summary.blocked.isEmpty())
        ledger.clear()
        assertTrue(ledger.summary().overlap.isEmpty())
    }

    @Test
    fun `生效范围登记了几何与所有权失效条件（声称永不失效即撒谎）`() {
        val scope = LaunchRegistry.method(MethodId.OVERLAY_BAR).scope
        assertTrue(scope.invalidatedBy.containsAll(listOf("几何与重叠裁决失效", "覆盖层所有权被占用")))
    }

    @Test
    fun `并发闸门：单活、冷却、重试上限（时钟注入）`() {
        var now = 10_000L
        val gate = LaunchGate(cooldownMs = 800, maxRetries = 1, now = { now })
        assertTrue(gate.tryEnter())
        assertFalse("第二个请求不得叠加", gate.tryEnter())
        gate.leave()
        assertTrue(gate.tryEnter())

        assertTrue(gate.beginAttempt(MethodId.OVERLAY_BAR))
        now += 300
        assertFalse("冷却中不得再次尝试", gate.beginAttempt(MethodId.OVERLAY_BAR))
        assertEquals(500L, gate.cooldownRemainingMs())
        now += 500
        assertTrue(gate.beginAttempt(MethodId.OVERLAY_BAR))

        assertTrue(gate.mayTry(MethodId.OVERLAY_BAR))
        assertTrue(gate.noteFailure(MethodId.OVERLAY_BAR))
        assertFalse("重试预算耗尽", gate.noteFailure(MethodId.OVERLAY_BAR))
        assertFalse(gate.mayTry(MethodId.OVERLAY_BAR))
        gate.resetRetries()
        assertTrue(gate.mayTry(MethodId.OVERLAY_BAR))
    }

    @Test
    fun `台账：生效之外全部不算成功，全失败须整体回滚`() {
        val ledger = LaunchLedger()
        assertTrue("无任何生效面 → 整体回滚", ledger.summary().shouldRollbackAll)
        ledger.record(MethodAttempt(FeatureId.CLOCK, MethodId.OVERLAY_BAR, AttemptState.REVERTED, "系统未接受本次变更"))
        ledger.record(MethodAttempt(FeatureId.CLOCK, MethodId.IN_APP_BAR, AttemptState.BLOCKED, "页面不可见"))
        ledger.record(MethodAttempt(FeatureId.CLOCK, MethodId.IN_APP_BAR, AttemptState.APPLIED, ""))
        ledger.record(MethodAttempt(FeatureId.BATTERY, MethodId.IN_APP_BAR, AttemptState.APPLIED, ""))
        val summary = ledger.summary()
        assertTrue(summary.success)
        assertFalse(summary.shouldRollbackAll)
        assertEquals(listOf(MethodId.IN_APP_BAR), summary.appliedSurfaces)
        assertEquals(listOf("自绘覆盖层：系统未接受本次变更", "应用内实时条：页面不可见"), summary.blocked[FeatureId.CLOCK])
        assertTrue(ledger.surfaceApplied(MethodId.IN_APP_BAR))
        assertFalse(ledger.surfaceApplied(MethodId.OVERLAY_BAR))
        ledger.clear()
        assertEquals(0, ledger.snapshot().size)
    }

    @Test
    fun `台账：功能级拦截排在显示面原因之前，clear 一并清空`() {
        val ledger = LaunchLedger()
        ledger.recordBlocked(FeatureId.LYRICS, "无可用数据源：媒体会话（未授予通知访问）")
        ledger.record(MethodAttempt(FeatureId.LYRICS, MethodId.OVERLAY_BAR, AttemptState.BLOCKED, "缺少悬浮窗授权"))
        val summary = ledger.summary()
        assertFalse(summary.success)
        assertEquals(
            listOf("无可用数据源：媒体会话（未授予通知访问）", "自绘覆盖层：缺少悬浮窗授权"),
            summary.blocked[FeatureId.LYRICS],
        )
        assertTrue(summary.applied.isEmpty())
        ledger.clear()
        assertTrue(ledger.summary().blocked.isEmpty())
    }

    @Test
    fun `策略从契约还原`() {
        val contract = StatusBarContract(
            launch = LaunchConfig(
                strategy = LaunchStrategy.ONLY_SPECIFIED,
                allowlist = listOf(FeatureMethodOrder(FeatureId.CLOCK, listOf(MethodId.IN_APP_BAR, MethodId.QS_TILE))),
                cooldownMs = 1200,
                maxRetries = 1,
            ),
        )
        val policy = LaunchPolicy.from(contract)
        assertEquals(LaunchStrategy.ONLY_SPECIFIED, policy.strategy)
        assertEquals(1200L, policy.cooldownMs)
        assertEquals(listOf(MethodId.IN_APP_BAR, MethodId.QS_TILE), policy.candidatesOf(FeatureId.CLOCK))
        assertTrue(policy.multiSurface)
        assertEquals(LaunchRegistry.defaultOrder(FeatureId.CLOCK), LaunchPolicy().candidatesOf(FeatureId.CLOCK))
    }

    @Test
    fun `注册表自洽：任何显示面登记都能解析到方式`() {
        FeatureId.entries.forEach { feature ->
            LaunchRegistry.displaysOf(feature).forEach { id ->
                assertEquals(id, LaunchRegistry.method(id).id)
            }
            LaunchRegistry.triggersOf(feature).forEach { id ->
                assertEquals(MethodKind.TRIGGER, LaunchRegistry.method(id).kind)
            }
        }
        assertTrue(LaunchRegistry.supportsTileSubtitle(FeatureId.CLOCK))
        assertFalse(LaunchRegistry.supportsTileSubtitle(FeatureId.CALENDAR))
        assertTrue(LaunchRegistry.method(MethodId.QS_TILE).scope.honestLabel.isNotBlank())
    }
}
