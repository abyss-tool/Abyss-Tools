package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-PRW-001 提权工作台派生态（纯 JVM）。
 *
 * 断言三件事：
 *  - 档位 / 下一档 / 缺失项全部来自 ARC-011 既有模型（零第二套判定）；
 *  - 解锁工具计数沿能力增长单调不减、恒 ≤ totalTools、满能力时 = totalTools
 *    （F4：计数运行时计算，不写死数字 —— total 以 tools.size 为唯一口径）；
 *  - Shizuku 四态派生：能力位优先，T0/T1 靠变体安装态区分（NotRunning
 *    刻意不区分，见 ShizukuStatus 注释）。
 */
class WorkbenchStateTest {

    private fun snapshot(vararg caps: Capability) = PrivilegeSnapshot(capabilities = caps.toSet())

    private fun syntheticTools(): List<ToolDef> = listOf(
        ToolDef("a", "零权限", ToolCategory.SYSTEM, ToolStatus.BUILT_IN, iconKey = "info"),
        ToolDef("b", "需 Shizuku", ToolCategory.SYSTEM, ToolStatus.BUILT_IN, iconKey = "info",
            access = ToolAccess(required = setOf(Capability.SHIZUKU_SHELL))),
        ToolDef("c", "需 Shizuku 加无障碍", ToolCategory.SYSTEM, ToolStatus.BUILT_IN, iconKey = "info",
            access = ToolAccess(required = setOf(Capability.SHIZUKU_SHELL, Capability.ACCESSIBILITY))),
    )

    @Test
    fun `空快照为 BASIC 下一档 ADVANCED 且缺无障碍`() {
        val s = WorkbenchState.compute(
            snapshot = snapshot(),
            tools = syntheticTools(),
            shizukuRunning = false,
            shizukuInstalled = false,
        )
        assertEquals(PrivilegeTier.BASIC, s.tier)
        assertEquals(PrivilegeTier.ADVANCED, s.nextTier)
        assertEquals(listOf(Capability.ACCESSIBILITY), s.nextTierMissing)
        assertEquals(WorkbenchShizukuStep.NOT_INSTALLED, s.shizukuStep)
        // 零权限工具照常解锁：提权台不改变放行公式
        assertEquals(1, s.unlockedTools)
        assertEquals(3, s.totalTools)
    }

    @Test
    fun `五档沿阶梯派生且最高档无下一档`() {
        TierCalculator.ladder.forEachIndexed { index, tier ->
            val caps = TierCalculator.requirements.getValue(tier)
            val s = WorkbenchState.compute(snapshot(*caps.toTypedArray()), emptyList(), false, false)
            assertEquals("requirements[$tier] 应派生该档", tier, s.tier)
            assertEquals(
                TierCalculator.ladder.getOrNull(index + 1),
                s.nextTier,
            )
        }
        val ultra = WorkbenchState.compute(
            snapshot(*TierCalculator.requirements.getValue(PrivilegeTier.ABYSS_ULTRA).toTypedArray()),
            emptyList(), false, false,
        )
        assertNull(ultra.nextTier)
        assertTrue(ultra.nextTierMissing.isEmpty())
    }

    @Test
    fun `max 到 ultra 的缺失项按引导优先级排序`() {
        val s = WorkbenchState.compute(
            snapshot(Capability.SHIZUKU_SHELL, Capability.ACCESSIBILITY),
            emptyList(), false, false,
        )
        assertEquals(PrivilegeTier.ABYSS_MAX, s.tier)
        assertEquals(PrivilegeTier.ABYSS_ULTRA, s.nextTier)
        assertEquals(listOf(Capability.DHIZUKU_ACTIVE, Capability.DEVICE_ADMIN_ACTIVE), s.nextTierMissing)
    }

    @Test
    fun `解锁计数沿能力增长单调不减且满能力解锁全部`() {
        // 阶梯逐级累加能力（含不升档的特殊授权），计数只增不减
        val growingSets = listOf(
            emptySet<Capability>(),
            setOf(Capability.ACCESSIBILITY),
            setOf(Capability.ACCESSIBILITY, Capability.SHIZUKU_SHELL),
            setOf(Capability.ACCESSIBILITY, Capability.SHIZUKU_SHELL, Capability.INSTALL_UNKNOWN),
            setOf(
                Capability.ACCESSIBILITY, Capability.SHIZUKU_SHELL, Capability.INSTALL_UNKNOWN,
                Capability.DHIZUKU_ACTIVE, Capability.DEVICE_ADMIN_ACTIVE,
            ),
            Capability.entries.toSet(),
        )
        val tools = ToolCatalog.tools
        var previous = -1
        growingSets.forEach { caps ->
            val s = WorkbenchState.compute(PrivilegeSnapshot(capabilities = caps), tools, false, false)
            assertTrue("计数恒 ≤ totalTools", s.unlockedTools <= s.totalTools)
            assertTrue("计数单调不减（$previous → ${s.unlockedTools}）", s.unlockedTools >= previous)
            previous = s.unlockedTools
        }
        // 满能力 = 每条工具的 required 都是超集判定通过 → 全解锁
        val full = WorkbenchState.compute(
            PrivilegeSnapshot(capabilities = Capability.entries.toSet()), tools, false, false,
        )
        assertEquals("满能力解锁全部工具", tools.size, full.unlockedTools)
        assertEquals(tools.size, full.totalTools)
    }

    @Test
    fun `合成工具链解锁数逐级递进`() {
        val tools = syntheticTools()
        assertEquals(1, WorkbenchState.compute(snapshot(), tools, false, false).unlockedTools)
        assertEquals(
            2,
            WorkbenchState.compute(snapshot(Capability.SHIZUKU_SHELL), tools, true, true).unlockedTools,
        )
        assertEquals(
            3,
            WorkbenchState.compute(
                snapshot(Capability.SHIZUKU_SHELL, Capability.ACCESSIBILITY), tools, true, true,
            ).unlockedTools,
        )
    }

    @Test
    fun `五项可操作行与权限中心同序且三态如实`() {
        val reason = "无障碍服务未开启"
        val s = WorkbenchState.compute(
            PrivilegeSnapshot(
                capabilities = setOf(Capability.OVERLAY),
                reasons = mapOf(Capability.ACCESSIBILITY to reason),
            ),
            emptyList(), false, false,
        )
        assertEquals(WorkbenchState.ACTION_CAPABILITIES, s.rows.map { it.capability })
        assertEquals(
            listOf(
                WorkbenchCapabilityRow(Capability.SHIZUKU_SHELL, false, null),
                WorkbenchCapabilityRow(Capability.ACCESSIBILITY, false, reason),
                WorkbenchCapabilityRow(Capability.DEVICE_ADMIN_ACTIVE, false, null),
                WorkbenchCapabilityRow(Capability.INSTALL_UNKNOWN, false, null),
                WorkbenchCapabilityRow(Capability.OVERLAY, true, null),
            ),
            s.rows,
        )
        assertEquals(WorkbenchState.FACT_CAPABILITIES, s.systemFacts.map { it.capability })
        assertEquals(3, s.systemFacts.size)
    }

    @Test
    fun `shizuku 四态派生且能力位优先`() {
        // T2：binder 在、未授权
        assertEquals(
            WorkbenchShizukuStep.RUNNING_NOT_AUTHORIZED,
            WorkbenchState.compute(snapshot(), emptyList(), shizukuRunning = true, shizukuInstalled = true).shizukuStep,
        )
        // T1：已装变体、未运行（NotRunning 不区分未装/未启动，靠安装态）
        assertEquals(
            WorkbenchShizukuStep.INSTALLED_NOT_RUNNING,
            WorkbenchState.compute(snapshot(), emptyList(), shizukuRunning = false, shizukuInstalled = true).shizukuStep,
        )
        // T0：未装任何变体
        assertEquals(
            WorkbenchShizukuStep.NOT_INSTALLED,
            WorkbenchState.compute(snapshot(), emptyList(), shizukuRunning = false, shizukuInstalled = false).shizukuStep,
        )
        // T3：能力位优先于通道输入（已授权蕴含运行）
        assertEquals(
            WorkbenchShizukuStep.AUTHORIZED,
            WorkbenchState.compute(
                snapshot(Capability.SHIZUKU_SHELL), emptyList(), shizukuRunning = false, shizukuInstalled = true,
            ).shizukuStep,
        )
    }

    @Test
    fun `探测时间原样透传`() {
        val s = WorkbenchState.compute(
            PrivilegeSnapshot(probedAtEpochMs = 1_234_567L), emptyList(), false, false,
        )
        assertEquals(1_234_567L, s.probedAtEpochMs)
    }
}
