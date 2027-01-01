package com.abyss.tools.feature.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 吸边几何单测：左右两侧 × 开关贴边半隐藏、纵坐标夹取、半隐藏态恢复、退化输入。
 * 约定：屏 1080×2400，球 120px（半球 60px）。
 */
class EdgeSnapTest {

    private val screenW = 1080
    private val screenH = 2400
    private val ball = 120

    @Test
    fun `球心在左半屏 —— 贴左缘，开关决定是否滑出一半`() {
        val shown = EdgeSnap.resolve(x = 300, y = 500, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(SnapResult(x = 0, y = 500, hidden = false), shown)

        val hidden = EdgeSnap.resolve(x = 300, y = 500, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = true)
        assertEquals(SnapResult(x = -60, y = 500, hidden = true), hidden)
    }

    @Test
    fun `球心在右半屏 —— 贴右缘，开关决定是否滑出一半`() {
        val shown = EdgeSnap.resolve(x = 700, y = 500, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(SnapResult(x = screenW - ball, y = 500, hidden = false), shown)

        val hidden = EdgeSnap.resolve(x = 700, y = 500, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = true)
        assertEquals(SnapResult(x = screenW - 60, y = 500, hidden = true), hidden)
    }

    @Test
    fun `左右判定按球心而非左上角 —— 球心越过中线即贴右缘`() {
        // 左上角 540，球心 600 > 540 → 右半屏
        val right = EdgeSnap.resolve(x = 540, y = 0, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(screenW - ball, right.x)
        // 左上角 479，球心 539 < 540 → 左半屏
        val left = EdgeSnap.resolve(x = 479, y = 0, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(0, left.x)
    }

    @Test
    fun `纵坐标夹在屏内 —— 顶部不小于 0，底部不越过 screenHeight - ballPx`() {
        val top = EdgeSnap.resolve(x = 0, y = -50, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(0, top.y)
        val bottom = EdgeSnap.resolve(x = 0, y = 3000, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(screenH - ball, bottom.y)
        val inside = EdgeSnap.resolve(x = 0, y = 1234, ballPx = ball, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(1234, inside.y)
    }

    @Test
    fun `半隐藏态恢复 —— 同侧完整贴边，hidden 置假；非隐藏态原样返回`() {
        val leftHidden = SnapResult(x = -60, y = 500, hidden = true)
        assertEquals(SnapResult(x = 0, y = 500, hidden = false), leftHidden.revealed(ballPx = ball, screenWidth = screenW))

        val rightHidden = SnapResult(x = screenW - 60, y = 500, hidden = true)
        assertEquals(SnapResult(x = screenW - ball, y = 500, hidden = false), rightHidden.revealed(ballPx = ball, screenWidth = screenW))

        val shown = SnapResult(x = 0, y = 500, hidden = false)
        assertEquals(shown, shown.revealed(ballPx = ball, screenWidth = screenW))
    }

    @Test
    fun `退化输入 —— 屏宽或球径非正时不产负的可见坐标`() {
        val zeroScreen = EdgeSnap.resolve(x = 0, y = 0, ballPx = ball, screenWidth = 0, screenHeight = 0, edgeHide = false)
        assertEquals(0, zeroScreen.x)
        assertEquals(0, zeroScreen.y)
        val zeroBall = EdgeSnap.resolve(x = 100, y = 100, ballPx = 0, screenWidth = screenW, screenHeight = screenH, edgeHide = false)
        assertEquals(0, zeroBall.x)
        assertTrue(zeroBall.y == 100)
        assertFalse(zeroBall.hidden)
    }
}
