package com.abyss.tools.feature.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮球手势状态机单测：单击（延迟确认）/ 双击（吞掉首击）/ 长按（只触发一次）/
 * 拖拽 / 取消 / 迟到定时器 / 第二次按压的各种变体。slop 固定 10px。
 */
class BallGestureMachineTest {

    private val slop = 10f

    @Test
    fun `单击 —— 抬起后延迟确认窗口到期才产出 TAP`() {
        val m = BallGestureMachine(slop)
        assertEquals(BallGesture.NONE, m.down(100f, 100f, 0))
        assertEquals(500L, m.deadlineMs())
        assertEquals(BallGesture.NONE, m.up(100))
        // 待确认：deadline = 抬起时刻 + 300ms；窗口内不产出
        assertEquals(400L, m.deadlineMs())
        assertEquals(BallGesture.NONE, m.advance(399))
        assertEquals(BallGesture.TAP, m.advance(400))
        assertNull(m.deadlineMs())
        assertEquals(BallGesture.NONE, m.advance(1000))
    }

    @Test
    fun `双击 —— 窗口内第二次点击产出 DOUBLE_TAP，首击被吞掉`() {
        val m = BallGestureMachine(slop)
        m.down(100f, 100f, 0)
        assertEquals(BallGesture.NONE, m.up(100))
        assertEquals(BallGesture.NONE, m.down(102f, 99f, 200))
        assertEquals(BallGesture.DOUBLE_TAP, m.up(250))
        // 任何时刻都不再有迟到的单击
        assertEquals(BallGesture.NONE, m.advance(10_000))
        assertNull(m.deadlineMs())
    }

    @Test
    fun `双击超窗 —— 两次相隔超过 300ms 的点击各自算单击`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        m.up(50)
        assertEquals(BallGesture.TAP, m.advance(350))
        assertEquals(BallGesture.NONE, m.down(0f, 0f, 400))
        assertEquals(BallGesture.NONE, m.up(450))
        assertEquals(BallGesture.TAP, m.advance(750))
    }

    @Test
    fun `迟到的第二次按下 —— 定时器未派发但窗口已过，按下事件补发首击 TAP`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        m.up(50)
        // 400ms 时 DOWN 先于定时器到达：首击当场结算，新按压照常进入待确认
        assertEquals(BallGesture.TAP, m.down(0f, 0f, 400))
        assertEquals(BallGesture.NONE, m.up(450))
        assertEquals(BallGesture.TAP, m.advance(750))
    }

    @Test
    fun `长按 —— 按住 500ms 产出一次，之后不再重复`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        assertEquals(BallGesture.NONE, m.advance(499))
        assertEquals(BallGesture.LONG_PRESS, m.advance(500))
        assertEquals(BallGesture.NONE, m.advance(900))
        assertNull(m.deadlineMs())
        // 长按后原地抬起：不再产出点击
        assertEquals(BallGesture.NONE, m.up(700))
    }

    @Test
    fun `长按后继续拖动 —— 转为拖拽，抬起产出 DRAG_END`() {
        val m = BallGestureMachine(slop)
        m.down(100f, 100f, 0)
        assertEquals(BallGesture.LONG_PRESS, m.advance(500))
        assertEquals(BallGesture.DRAG_START, m.move(150f, 100f, 600))
        assertTrue(m.isDragging)
        assertEquals(BallGesture.DRAG(60f, 10f), m.move(160f, 110f, 620))
        assertEquals(BallGesture.DRAG_END, m.up(650))
        assertFalse(m.isDragging)
    }

    @Test
    fun `拖拽 —— 越过 slop 才开始，位移相对按下起点累计`() {
        val m = BallGestureMachine(slop)
        m.down(100f, 100f, 0)
        assertEquals(BallGesture.NONE, m.move(105f, 103f, 50))
        assertFalse(m.isDragging)
        assertEquals(BallGesture.DRAG_START, m.move(120f, 100f, 80))
        assertEquals(20.0, m.dragDx.toDouble(), 1e-6)
        assertEquals(0.0, m.dragDy.toDouble(), 1e-6)
        assertTrue(m.isDragging)
        assertNull(m.deadlineMs())
        assertEquals(BallGesture.DRAG(50f, 10f), m.move(150f, 110f, 100))
        assertEquals(BallGesture.DRAG_END, m.up(120))
        assertEquals(BallGesture.NONE, m.advance(10_000))
    }

    @Test
    fun `拖拽后快速抬起再点 —— 不构成双击`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        m.move(40f, 0f, 50)
        assertEquals(BallGesture.DRAG_END, m.up(80))
        m.down(0f, 0f, 150)
        assertEquals(BallGesture.NONE, m.up(200))
        // 前一次是拖拽不是单击：这次只算单击
        assertEquals(BallGesture.TAP, m.advance(500))
    }

    @Test
    fun `取消 —— 拖拽中按 DRAG_END 收尾，待确认单击作废`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        m.move(40f, 0f, 50)
        assertEquals(BallGesture.DRAG_END, m.cancel())
        assertFalse(m.isDragging)

        m.down(0f, 0f, 100)
        m.up(150)
        assertEquals(BallGesture.NONE, m.cancel())
        assertEquals(BallGesture.NONE, m.advance(5000))
        assertNull(m.deadlineMs())
    }

    @Test
    fun `取消 —— 按住未动时取消不产出长按`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        assertEquals(BallGesture.NONE, m.cancel())
        assertEquals(BallGesture.NONE, m.advance(1000))
    }

    @Test
    fun `慢按 —— 抬起时超过 250ms 未到长按阈值，既非单击也非长按`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        assertEquals(BallGesture.NONE, m.up(300))
        assertEquals(BallGesture.NONE, m.advance(1000))
        assertNull(m.deadlineMs())
    }

    @Test
    fun `第二次按压变体 —— 按久变长按、拖走变拖拽，都不产出双击`() {
        val m = BallGestureMachine(slop)
        m.down(0f, 0f, 0)
        m.up(50)
        m.down(0f, 0f, 100)
        assertEquals(BallGesture.LONG_PRESS, m.advance(600))
        assertEquals(BallGesture.NONE, m.up(700))

        m.down(0f, 0f, 1000)
        m.up(1050)
        m.down(0f, 0f, 1100)
        assertEquals(BallGesture.DRAG_START, m.move(30f, 0f, 1150))
        assertEquals(BallGesture.DRAG_END, m.up(1200))
        assertEquals(BallGesture.NONE, m.advance(5000))
    }

    @Test
    fun `空转 —— 无按压时的 move、up、advance 一律 NONE`() {
        val m = BallGestureMachine(slop)
        assertEquals(BallGesture.NONE, m.move(10f, 10f, 0))
        assertEquals(BallGesture.NONE, m.up(10))
        assertEquals(BallGesture.NONE, m.advance(10))
        assertEquals(BallGesture.NONE, m.cancel())
        assertNull(m.deadlineMs())
    }
}
