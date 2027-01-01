package com.abyss.tools.core.designsystem.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 输出小窗的状态归并（纯 JVM：Compose 快照态不需要 Android）。
 *
 * 断言的是「用户在小窗里会看到什么」：同一命令不刷屏、失败才自动展开、
 * 迟到的旧结果不覆盖新一轮、容量有上限。
 */
class ExecConsoleStateTest {

    private fun finish(state: ExecConsoleState, runId: Long, exitCode: Int = 0) {
        state.onFinished(runId, exitCode, null, null, truncated = false, linesDropped = false, elapsedMs = 7)
    }

    @Test
    fun `开始与成功 - 可见且不自动展开`() {
        val state = ExecConsoleState()
        assertFalse("没有执行时不出现在屏幕上", state.visible)
        state.onStarted(1, "echo hi", atEpochMs = 10)
        assertTrue(state.visible)
        assertEquals(ExecConsoleStatus.RUNNING, state.selected!!.status)
        state.onLine(1, stderr = false, text = "hi")
        finish(state, 1)
        val entry = state.selected!!
        assertEquals(ExecConsoleStatus.SUCCESS, entry.status)
        assertEquals(0, entry.exitCode)
        assertNull(entry.reason)
        assertEquals("hi", entry.headline)
        assertEquals(7, entry.elapsedMs)
        assertFalse("成功不打扰：保持最小化", state.expanded)
    }

    @Test
    fun `同一条命令重跑只更新一条并累加次数`() {
        val state = ExecConsoleState()
        state.onStarted(1, "probe", atEpochMs = 1)
        state.onLine(1, stderr = false, text = "first")
        finish(state, 1)
        state.onStarted(2, "probe", atEpochMs = 2)
        val entry = state.entries.single()
        assertEquals(1, state.entries.size)
        assertEquals(2, entry.runCount)
        assertEquals(ExecConsoleStatus.RUNNING, entry.status)
        assertTrue("新一轮开始就清掉上一轮的输出", entry.lines.isEmpty())
    }

    @Test
    fun `失败自动展开，同样的失败不重复打扰`() {
        val state = ExecConsoleState()
        state.onStarted(1, "cmd", atEpochMs = 1)
        state.onFinished(1, 1, "退出码 1", null, truncated = false, linesDropped = false, elapsedMs = 3)
        assertTrue(state.expanded)
        assertEquals("cmd", state.selectedCommand)
        assertEquals("退出码 1", state.selected!!.reason)

        state.minimize()
        state.onStarted(2, "cmd", atEpochMs = 2)
        state.onFinished(2, 1, "退出码 1", null, truncated = false, linesDropped = false, elapsedMs = 3)
        assertFalse("同样的失败不再次弹出", state.expanded)

        state.onStarted(3, "cmd", atEpochMs = 3)
        state.onFinished(3, 2, "退出码 2", null, truncated = false, linesDropped = false, elapsedMs = 3)
        assertTrue("新的失败原因才重新展开", state.expanded)
    }

    @Test
    fun `通道失败 - 归类、原因与修复动作依据`() {
        val state = ExecConsoleState()
        state.onStarted(1, "appops get com.example", atEpochMs = 1)
        state.onFinished(
            1,
            exitCode = null,
            reason = "Shizuku 未运行",
            issue = ExecConsoleIssue.NOT_RUNNING,
            truncated = false,
            linesDropped = false,
            elapsedMs = 0,
        )
        val entry = state.selected!!
        assertEquals(ExecConsoleStatus.CHANNEL_ERROR, entry.status)
        assertEquals(ExecConsoleIssue.NOT_RUNNING, entry.issue)
        assertNull(entry.exitCode)
        assertEquals("Shizuku 未运行", entry.headline)
    }

    @Test
    fun `迟到的旧结果不覆盖新一轮`() {
        val state = ExecConsoleState()
        state.onStarted(1, "cmd", atEpochMs = 1)
        state.onStarted(2, "cmd", atEpochMs = 2)
        finish(state, 1)
        assertEquals(ExecConsoleStatus.RUNNING, state.entries.single().status)
        state.onLine(1, stderr = false, text = "late")
        assertTrue("旧一轮迟到的行也不进小窗", state.entries.single().lines.isEmpty())

        finish(state, 2)
        assertEquals(ExecConsoleStatus.SUCCESS, state.entries.single().status)
    }

    @Test
    fun `关闭后新的执行让它重新出现，清空后隐藏`() {
        val state = ExecConsoleState()
        state.onStarted(1, "cmd", atEpochMs = 1)
        finish(state, 1)
        assertTrue(state.visible)
        state.dismiss()
        assertFalse(state.visible)

        state.onStarted(2, "cmd", atEpochMs = 2)
        assertTrue("新的执行重新出现", state.visible)
        assertFalse("重新出现时保持最小化", state.expanded)

        state.expand()
        assertTrue(state.expanded)
        state.clear()
        assertFalse(state.visible)
        assertTrue(state.entries.isEmpty())
        assertNull(state.selected)
    }

    @Test
    fun `命令数与行数都有上限`() {
        val state = ExecConsoleState()
        repeat(ExecConsoleLimits.MAX_ENTRIES + 5) { index ->
            state.onStarted(index + 1L, "cmd $index", atEpochMs = 1)
        }
        assertEquals(ExecConsoleLimits.MAX_ENTRIES, state.entries.size)
        assertEquals("最近执行的排第一", "cmd ${ExecConsoleLimits.MAX_ENTRIES + 4}", state.entries.first().command)

        val runId = 100L
        state.onStarted(runId, "cmd 0", atEpochMs = 2)
        val entry = state.entries.first()
        assertEquals("cmd 0", entry.command)
        repeat(ExecConsoleLimits.MAX_LINES_PER_ENTRY + 10) {
            state.onLine(runId, stderr = false, text = "line")
        }
        assertEquals(ExecConsoleLimits.MAX_LINES_PER_ENTRY, entry.lines.size)
        assertTrue(entry.linesDropped)
        assertEquals(1, entry.runCount)
    }

    @Test
    fun `stderr 行不计入一眼结论`() {
        val state = ExecConsoleState()
        state.onStarted(1, "cmd", atEpochMs = 1)
        state.onLine(1, stderr = true, text = "warning")
        assertEquals("执行中", state.selected!!.headline)
        state.onLine(1, stderr = false, text = "ok")
        assertEquals("ok", state.selected!!.headline)
    }

    @Test
    fun `未知执行编号的事件被忽略`() {
        val state = ExecConsoleState()
        state.onLine(9, stderr = false, text = "orphan")
        state.onFinished(9, 0, null, null, truncated = false, linesDropped = false, elapsedMs = 1)
        assertFalse(state.visible)
    }
}
