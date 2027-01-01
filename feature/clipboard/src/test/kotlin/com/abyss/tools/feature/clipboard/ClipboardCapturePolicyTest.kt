package com.abyss.tools.feature.clipboard

import com.abyss.tools.core.shell.ClipboardChannelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 捕获档位裁决（N-CLP-001）：两档如实标注，降级必须带原因。 */
class ClipboardCapturePolicyTest {

    @Test
    fun `远端服务运行中即后台档且不带降级原因`() {
        val status = ClipboardCapturePolicy.resolve(
            pageVisible = false,
            backgroundEnabled = true,
            channel = ClipboardChannelState.Running(uid = 2000),
        )
        assertEquals(CaptureTier.BACKGROUND, status.tier)
        assertEquals("后台记录中（Shizuku 用户服务 · uid 2000）", status.headline)
        assertNull(status.degradeReason)
    }

    @Test
    fun `后台通道未运行而页面可见时为前台档`() {
        val status = ClipboardCapturePolicy.resolve(
            pageVisible = true,
            backgroundEnabled = false,
            channel = ClipboardChannelState.Idle,
        )
        assertEquals(CaptureTier.FOREGROUND, status.tier)
        assertNull(status.degradeReason)
    }

    @Test
    fun `后台记录已打开但不可用时给出降级原因`() {
        val status = ClipboardCapturePolicy.resolve(
            pageVisible = true,
            backgroundEnabled = true,
            channel = ClipboardChannelState.Unavailable("Shizuku 未运行"),
        )
        assertEquals(CaptureTier.FOREGROUND, status.tier)
        assertEquals("后台记录不可用：Shizuku 未运行", status.degradeReason)
    }

    @Test
    fun `后台记录失败时给出失败原因`() {
        val status = ClipboardCapturePolicy.resolve(
            pageVisible = false,
            backgroundEnabled = true,
            channel = ClipboardChannelState.Failed("用户服务启动超时（15 秒内未就绪）"),
        )
        assertEquals(CaptureTier.OFF, status.tier)
        assertEquals("后台记录失败：用户服务启动超时（15 秒内未就绪）", status.degradeReason)
    }

    @Test
    fun `后台记录关闭时不产生降级原因`() {
        val status = ClipboardCapturePolicy.resolve(
            pageVisible = false,
            backgroundEnabled = false,
            channel = ClipboardChannelState.Failed("任意原因"),
        )
        assertEquals(CaptureTier.OFF, status.tier)
        assertNull(status.degradeReason)
    }

    @Test
    fun `页面不可见且无后台服务时为未记录`() {
        val status = ClipboardCapturePolicy.resolve(
            pageVisible = false,
            backgroundEnabled = true,
            channel = ClipboardChannelState.Idle,
        )
        assertEquals(CaptureTier.OFF, status.tier)
        assertEquals("当前未记录", status.headline)
        assertEquals("后台服务未启动", status.degradeReason)
    }

    @Test
    fun `启动中如实标注暂按前台记录`() {
        assertEquals(
            "后台服务启动中，暂按前台记录",
            ClipboardCapturePolicy.degradeReason(ClipboardChannelState.Starting),
        )
    }
}
