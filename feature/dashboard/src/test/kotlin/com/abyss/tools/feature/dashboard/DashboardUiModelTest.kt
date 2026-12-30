package com.abyss.tools.feature.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 仪表盘值模型测试（N-ENG-012 补测试批次 —— 登记台账指引「状态机 /
 * 存储卡数据流单测」的纯值面）。
 *
 * 守卫对象：存储卡的**边界钳制**（avail > total 时不得出负已用量）与**除零
 * 守卫**（total ≤ 0 时占比归 0 不抛 NaN）；生效态概览的合计口径（全 0 =
 * 空态不渲染）。StatFs 采集本身是 Android 面，读数构造后的一切派生都在
 * 这两个值模型上钉死。
 */
class DashboardUiModelTest {

    // ── StorageCardUi ──────────────────────────────────────────────

    @Test
    fun `存储卡已用量 —— 正常读数 total 减 avail`() {
        val card = StorageCardUi(totalBytes = 100, availBytes = 30)
        assertEquals(70L, card.usedBytes)
        assertEquals(0.7f, card.usedRatio, 1e-6f)
    }

    @Test
    fun `存储卡已用量 —— avail 大于 total 时钳 0（坏读数不出负值）`() {
        val card = StorageCardUi(totalBytes = 100, availBytes = 150)
        assertEquals(0L, card.usedBytes)
        assertEquals(0f, card.usedRatio, 0f)
    }

    @Test
    fun `存储卡占比 —— total 为 0 或负时归 0（除零守卫）`() {
        assertEquals(0f, StorageCardUi(totalBytes = 0, availBytes = 0).usedRatio, 0f)
        assertEquals(0f, StorageCardUi(totalBytes = -1, availBytes = 0).usedRatio, 0f)
    }

    @Test
    fun `存储卡占比 —— 满盘读数趋近 1`() {
        val card = StorageCardUi(totalBytes = 1_000_000, availBytes = 1)
        assertEquals(0.999999f, card.usedRatio, 1e-4f)
    }

    // ── EffectOverview（生效态四分类计数）──────────────────────────

    @Test
    fun `生效态概览合计 —— 四分类求和`() {
        val overview = EffectOverview(applied = 3, reverted = 1, blocked = 2, profileOnly = 4)
        assertEquals(10, overview.total)
    }

    @Test
    fun `生效态概览空态 —— 全 0 合计 0（概览行不渲染）`() {
        assertEquals(0, EffectOverview(applied = 0, reverted = 0, blocked = 0, profileOnly = 0).total)
    }

    // ── 更新卡 / Shizuku 徽章状态代数（类型面完整性）───────────────

    @Test
    fun `更新卡五态 —— 数据完备可区分`() {
        val states = listOf(
            UpdateUi.Idle,
            UpdateUi.Checking,
            UpdateUi.UpToDate,
            UpdateUi.Available(version = "1.2.3", notes = "修复", patchApplicable = true),
            UpdateUi.Failed(message = "网络异常"),
        )
        assertEquals(5, states.toSet().size)
        val available = states.filterIsInstance<UpdateUi.Available>().single()
        assertEquals("1.2.3", available.version)
        assertTrue(available.patchApplicable)
    }

    @Test
    fun `Shizuku 徽章三态互异`() {
        assertEquals(3, setOf(ShizukuUi.NotRunning, ShizukuUi.RunningUnauthorized, ShizukuUi.Authorized).size)
    }
}
