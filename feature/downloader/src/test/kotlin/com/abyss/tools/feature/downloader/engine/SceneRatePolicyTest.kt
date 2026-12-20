package com.abyss.tools.feature.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-DL-005 —— 分场景限速纯策略表（网络计量 × 省电 × 充电 × 低电）。
 */
class SceneRatePolicyTest {

    @Test
    fun `非计量且非省电时透传不限速`() {
        val d = DeviceScene(metered = false, powerSave = false, batteryPercent = 80, charging = false)
        assertEquals(DownloadScene.UNRESTRICTED, SceneRatePolicy.sceneOf(d))
        assertEquals(0L, SceneRatePolicy.bpsFor(d))
    }

    @Test
    fun `计量网络限 2 MiB 每秒`() {
        val d = DeviceScene(metered = true, powerSave = false, batteryPercent = 80, charging = false)
        assertEquals(DownloadScene.CELLULAR, SceneRatePolicy.sceneOf(d))
        assertEquals(2L * 1024 * 1024, SceneRatePolicy.bpsFor(d))
    }

    @Test
    fun `系统省电模式限 512 KiB 每秒`() {
        val d = DeviceScene(metered = false, powerSave = true, batteryPercent = 60, charging = true)
        assertEquals(DownloadScene.POWER_SAVE, SceneRatePolicy.sceneOf(d))
        assertEquals(512L * 1024, SceneRatePolicy.bpsFor(d))
    }

    @Test
    fun `未充电且电量不高于 20 百分比进省电档`() {
        val low = DeviceScene(metered = false, powerSave = false, batteryPercent = 20, charging = false)
        assertEquals(DownloadScene.POWER_SAVE, SceneRatePolicy.sceneOf(low))
        val justAbove = DeviceScene(metered = false, powerSave = false, batteryPercent = 21, charging = false)
        assertEquals(DownloadScene.UNRESTRICTED, SceneRatePolicy.sceneOf(justAbove))
        val charging = DeviceScene(metered = false, powerSave = false, batteryPercent = 5, charging = true)
        assertEquals("充电中低电不降速", DownloadScene.UNRESTRICTED, SceneRatePolicy.sceneOf(charging))
    }

    @Test
    fun `电量不可读不误判省电`() {
        val d = DeviceScene(metered = false, powerSave = false, batteryPercent = null, charging = false)
        assertEquals(DownloadScene.UNRESTRICTED, SceneRatePolicy.sceneOf(d))
    }

    @Test
    fun `计量加省电取最严档`() {
        val d = DeviceScene(metered = true, powerSave = true, batteryPercent = 15, charging = false)
        assertEquals(DownloadScene.CELLULAR_SAVING, SceneRatePolicy.sceneOf(d))
        assertEquals(256L * 1024, SceneRatePolicy.bpsFor(d))
    }

    @Test
    fun `手动限速与场景限速合并取更严者`() {
        assertEquals("都未限", 0L, SceneRatePolicy.combine(0L, 0L))
        assertEquals("仅场景限", 512L * 1024, SceneRatePolicy.combine(0L, 512L * 1024))
        assertEquals("仅手动限", 100L * 1024, SceneRatePolicy.combine(100L * 1024, 0L))
        assertEquals("手动更严 → 手动", 100L * 1024, SceneRatePolicy.combine(100L * 1024, 2L * 1024 * 1024))
        assertEquals("场景更严 → 场景", 512L * 1024, SceneRatePolicy.combine(5L * 1024 * 1024, 512L * 1024))
        assertEquals("负值按 0 处理", 0L, SceneRatePolicy.combine(-1L, -2L))
    }
}