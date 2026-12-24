package com.abyss.tools.feature.statusbar

import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarContractCodec
import com.abyss.tools.core.statusbar.ContractDecode
import com.abyss.tools.core.statusbar.ZoneKind
import com.abyss.tools.core.statusbar.ZoneSpec
import com.abyss.tools.core.statusbar.validateStatusBarContract
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 校准草稿（N-SBAR-002 §6）：任何输入都必须收敛成过契约校验的占用区。 */
class CalibrationDraftTest {

    private val fingerprint = "a1".repeat(32)

    private fun zones(draft: CalibrationDraft, widthDp: Float) = draft.toZones(fingerprint, widthDp)

    @Test
    fun `默认估算起步即合法，常见屏宽都能过契约校验`() {
        listOf(320f, 360f, 392.73f, 411.375f, 432f, 600f, 16f).forEach { width ->
            val zones = zones(CalibrationDraft.initial(width, emptyList()), width)
            assertEquals("width=$width", 2, zones.size)
            assertTrue("width=$width zones=$zones", zones.all { it.geometryFingerprint == fingerprint })
            assertEquals(0, zones.first { it.kind == ZoneKind.LEADING_NOTIFICATION_ICON }.startDp)
            assertEquals(ceil(width).toInt(), zones.first { it.kind == ZoneKind.TRAILING_SYSTEM_ICON }.endDp)
            val contract = StatusBarContract(overlap = StatusBarContract().overlap.copy(calibratedZones = zones))
            assertTrue("width=$width", validateStatusBarContract(contract, fingerprint).isEmpty())
            assertEquals(contract, (StatusBarContractCodec.decode(StatusBarContractCodec.encode(contract)) as ContractDecode.Ok).contract)
        }
    }

    @Test
    fun `乱序 越界 交叠的输入归一后仍合法`() {
        val rng = java.util.Random(20261224L)
        repeat(400) { round ->
            val width = 300f + rng.nextInt(300)
            val draft = CalibrationDraft(
                leftEnd = (rng.nextInt(600) - 100).toFloat(),
                centerOn = rng.nextBoolean(),
                centerStart = (rng.nextInt(600) - 100).toFloat(),
                centerEnd = (rng.nextInt(600) - 100).toFloat(),
                rightStart = (rng.nextInt(600) - 100).toFloat(),
            )
            val n = draft.normalized(width)
            assertTrue("round=$round $n", n.leftEnd > 0f && n.rightStart < width && n.leftEnd < n.rightStart)
            if (n.centerOn) assertTrue("round=$round $n", n.leftEnd < n.centerStart && n.centerStart < n.centerEnd && n.centerEnd < n.rightStart)
            val zones = zones(draft, width)
            val contract = StatusBarContract(overlap = StatusBarContract().overlap.copy(calibratedZones = zones))
            assertTrue("round=$round width=$width $n → $zones", validateStatusBarContract(contract, fingerprint).isEmpty())
        }
    }

    @Test
    fun `取整只宽不窄：契约区覆盖草稿区间`() {
        val draft = CalibrationDraft.initial(360f, emptyList()).copy(leftEnd = 70.6f, centerOn = true, centerStart = 150.4f, centerEnd = 190.2f, rightStart = 280.9f)
        val zones = zones(draft, 360f)
        val leading = zones.first { it.kind == ZoneKind.LEADING_NOTIFICATION_ICON }
        val center = zones.first { it.kind == ZoneKind.CENTER_CLOCK }
        val trailing = zones.first { it.kind == ZoneKind.TRAILING_SYSTEM_ICON }
        assertEquals(71, leading.endDp)
        assertEquals(150, center.startDp)
        assertEquals(191, center.endDp)
        assertEquals(280, trailing.startDp)
        assertEquals("整屏宽时右区贴到屏边", 360, trailing.endDp)
        assertTrue(leading.endDp <= center.startDp && center.endDp <= trailing.startDp)
    }

    @Test
    fun `有旧校准则沿用旧值，中区缺省关闭`() {
        val old = listOf(
            ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, fingerprint),
            ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, fingerprint),
        )
        val draft = CalibrationDraft.initial(360f, old)
        assertEquals(70f, draft.leftEnd, 0f)
        assertEquals(290f, draft.rightStart, 0f)
        assertEquals(false, draft.centerOn)
        val withCenter = old + ZoneSpec(ZoneKind.CENTER_CLOCK, 150, 210, fingerprint)
        val center = CalibrationDraft.initial(360f, withCenter)
        assertEquals(true, center.centerOn)
        assertEquals(150f, center.centerStart, 0f)
        assertEquals(210f, center.centerEnd, 0f)
    }

    @Test
    fun `中区关着时左右区可以只隔 1 dp，重新打开按三块区重新归一`() {
        val tight = CalibrationDraft(leftEnd = 100f, centerOn = false, centerStart = 40f, centerEnd = 60f, rightStart = 101f).normalized(360f)
        assertEquals(101f, tight.rightStart, 0f)
        val opened = tight.copy(centerOn = true).normalized(360f)
        assertTrue("$opened", opened.leftEnd < opened.centerStart && opened.centerStart < opened.centerEnd && opened.centerEnd < opened.rightStart)
        assertTrue(validateStatusBarContract(StatusBarContract(overlap = StatusBarContract().overlap.copy(calibratedZones = zones(opened, 360f))), fingerprint).isEmpty())
    }

    @Test
    fun `中区开关往返不丢其它边界`() {
        val base = CalibrationDraft.initial(392.5f, emptyList()).copy(centerOn = false)
        val on = base.copy(centerOn = true).normalized(392.5f).copy(centerOn = false).normalized(392.5f)
        assertEquals(base.leftEnd, on.leftEnd, 0f)
        assertEquals(base.rightStart, on.rightStart, 0f)
        assertEquals(2, zones(on, 392.5f).size)
    }
}
