package com.abyss.tools.core.statusbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * N-SBAR-002 · 裁决器专项（复刻项映射 / 遮罩色可信链 / 单活闸门 / 不回写契约）。
 * 决策表与几何夹具见 [BarGeometryTest]，这里只守「映射与语义」。
 */
class OverlapResolverTest {

    private val now = 1_769_000_000_000L

    private fun facts() = PlatformFacts(720f, 52f, 52, 2f, rtl = false, rotation = 0, cutout = emptyList())

    private fun l1() = BarGeometry.compose(facts(), emptyList(), 12, now)

    private fun l0(facts: PlatformFacts = facts()): StatusBarGeometry {
        val base = BarGeometry.compose(facts, emptyList(), 12, now)
        return BarGeometry.compose(
            facts,
            listOf(
                ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, base.fingerprint),
                ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, base.fingerprint),
                ZoneSpec(ZoneKind.CENTER_CLOCK, 160, 200, base.fingerprint),
            ),
            12,
            now,
        )
    }

    private fun contract(
        flags: FeatureFlags = FeatureFlags(),
        order: List<IconSlot> = listOf(IconSlot.SIGNAL, IconSlot.WIFI, IconSlot.NET_SPEED, IconSlot.BATTERY),
        overlap: OverlapConfig = OverlapConfig(),
        hiding: IconHidingConfig = IconHidingConfig(),
        tintHex: String? = null,
    ) = StatusBarContract(
        features = flags,
        tokens = ThemeTokens(icons = IconTokens(order = order), color = ColorTokens(tintHex = tintHex)),
        iconHiding = hiding,
        overlap = overlap,
    )

    private val hidden = IconBlacklistReadback(matches = true, hidden = setOf(SystemIconId.BATTERY, SystemIconId.CLOCK))

    private fun resolve(
        contract: StatusBarContract,
        geometry: StatusBarGeometry = l1(),
        readback: IconBlacklistReadback = IconBlacklistReadback(matches = false, hidden = emptySet()),
        items: OverlapItems? = null,
    ) = OverlapResolver.resolve(contract, geometry, OverlayOwnerState.SBAR_TUNING, readback, signalDisguiseActive = false, items = items)

    private fun batteryItems() = OverlapItems(
        widthPx = 720f, heightPx = 52f, paddingPx = 24f, gapPx = 8f, clockAlign = HorizAlign.LEFT,
        leading = emptyList(),
        trailing = listOf(BarItem(BarItemKey.BATTERY, 30f, 20f)),
        clock = null, wantMarquee = false, minMarqueePx = 96f,
    )

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
            fail("应当抛出 ${T::class.simpleName}")
        } catch (e: Throwable) {
            assertTrue("异常类型不符：$e", e is T)
        }
    }

    // ── R3 映射：复刻项 ↔ 系统图标 ──────────────────────────────────────

    @Test
    fun `复刻项映射：时钟与电量按功能，信号格与 Wi-Fi 按条目`() {
        assertEquals(SystemIconId.CLOCK, IconBlacklistPlan.requiredIconFor(FeatureId.CLOCK))
        assertEquals(SystemIconId.BATTERY, IconBlacklistPlan.requiredIconFor(FeatureId.BATTERY))
        listOf(FeatureId.NET_SPEED, FeatureId.LYRICS, FeatureId.ABYSS_ICON, FeatureId.BAR_SKIN, FeatureId.CALENDAR, FeatureId.ICON_HIDING).forEach {
            assertNull("${it.name} 不是复刻项", IconBlacklistPlan.requiredIconFor(it))
        }
        assertEquals(SystemIconId.MOBILE, IconBlacklistPlan.requiredIconForKey(BarItemKey.SIGNAL))
        assertEquals(SystemIconId.WIFI, IconBlacklistPlan.requiredIconForKey(BarItemKey.WIFI))
        assertNull(IconBlacklistPlan.requiredIconForKey(BarItemKey.METRICS))
        assertNull(IconBlacklistPlan.requiredIconForKey(BarItemKey.DATE))
    }

    @Test
    fun `covers 只认真被隐藏的图标`() {
        assertTrue(IconBlacklistPlan.covers(FeatureId.CLOCK, setOf(SystemIconId.CLOCK)))
        assertFalse("电池被隐藏不等于时钟被隐藏", IconBlacklistPlan.covers(FeatureId.CLOCK, setOf(SystemIconId.BATTERY)))
        assertFalse("加法项没有对应系统图标，恒 false", IconBlacklistPlan.covers(FeatureId.NET_SPEED, SystemIconId.entries.toSet()))
        assertTrue(IconBlacklistPlan.coversKey(BarItemKey.SIGNAL, setOf(SystemIconId.MOBILE)))
        assertTrue(IconBlacklistPlan.coversKey(BarItemKey.WIFI, setOf(SystemIconId.WIFI)))
        assertFalse(IconBlacklistPlan.coversKey(BarItemKey.WIFI, setOf(SystemIconId.MOBILE)))
        assertFalse(IconBlacklistPlan.coversKey(BarItemKey.SECOND_ZONE, SystemIconId.entries.toSet()))
    }

    @Test
    fun `黑名单读回值：matches 与 hidden 同源`() {
        val readback = IconBlacklistReadback.of("wifi,battery", setOf(SystemIconId.BATTERY, SystemIconId.WIFI))
        assertTrue(readback.matches)
        assertEquals(setOf(SystemIconId.BATTERY, SystemIconId.WIFI), readback.hidden)
        val mismatch = IconBlacklistReadback.of("battery", setOf(SystemIconId.BATTERY, SystemIconId.WIFI))
        assertFalse(mismatch.matches)
        assertEquals("读回里有什么就是什么（不因不一致而清空）", setOf(SystemIconId.BATTERY), mismatch.hidden)
        assertFalse(IconBlacklistReadback.of("null", setOf(SystemIconId.BATTERY)).matches)
    }

    @Test
    fun `覆盖层口径只要求点名的图标都在读回值里`() {
        val extra = IconBlacklistReadback.coversOf("battery,wifi", setOf(SystemIconId.BATTERY))
        assertTrue("系统原有 wifi 项不应让电池复刻被误裁", extra.matches)
        assertEquals(setOf(SystemIconId.BATTERY, SystemIconId.WIFI), extra.hidden)
        assertFalse(IconBlacklistReadback.coversOf("wifi", setOf(SystemIconId.BATTERY)).matches)
        assertFalse("没点名图标 = 无可信隐藏", IconBlacklistReadback.coversOf("battery", emptyList()).matches)
        assertFalse(IconBlacklistReadback.coversOf(null, setOf(SystemIconId.BATTERY)).matches)
    }

    // ── 单活所有权闸门（R0 的状态来源）─────────────────────────────────

    @Test
    fun `所有权闸门：先到先得，他人持有即被拒且不抢占`() {
        OverlayOwnerGate.resetForTest()
        assertTrue(OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING))
        assertEquals(OverlayOwnerState.SBAR_TUNING, OverlayOwnerGate.current())
        assertTrue("本人重复登记幂等", OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING))
        assertFalse("信号伪装遇状态栏调整持有 → 被拒", OverlayOwnerGate.tryClaim(OverlayOwnerState.SIGNAL_DISGUISE))
        assertEquals(OverlayOwnerState.SBAR_TUNING, OverlayOwnerGate.current())
        OverlayOwnerGate.resetForTest()
        assertTrue(OverlayOwnerGate.tryClaim(OverlayOwnerState.SIGNAL_DISGUISE))
        assertFalse("状态栏调整遇信号伪装持有 → 被拒（让贤）", OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING))
        assertTrue(OverlayOwnerGate.heldByStatusBarTuning().not())
    }

    @Test
    fun `所有权闸门：只有持有者能释放，重复释放无害`() {
        OverlayOwnerGate.resetForTest()
        OverlayOwnerGate.tryClaim(OverlayOwnerState.SIGNAL_DISGUISE)
        assertFalse("非持有者不得释放他人的所有权", OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING))
        assertEquals(OverlayOwnerState.SIGNAL_DISGUISE, OverlayOwnerGate.current())
        assertTrue(OverlayOwnerGate.release(OverlayOwnerState.SIGNAL_DISGUISE))
        assertEquals(OverlayOwnerState.NONE, OverlayOwnerGate.current())
        assertFalse("重复释放不报错", OverlayOwnerGate.release(OverlayOwnerState.SIGNAL_DISGUISE))
        assertThrows<IllegalArgumentException> { OverlayOwnerGate.tryClaim(OverlayOwnerState.NONE) }
    }

    @Test
    fun `所有权闸门：revoke 同步调用持有者的让贤回调并确认空出`() {
        OverlayOwnerGate.resetForTest()
        assertTrue("无人持有 → 视为已空出", OverlayOwnerGate.revoke(OverlayOwnerState.SIGNAL_DISGUISE))
        var revoked = 0
        OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING) {
            revoked++
            OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        }
        assertTrue(OverlayOwnerGate.revoke(OverlayOwnerState.SIGNAL_DISGUISE))
        assertEquals(1, revoked)
        assertEquals(OverlayOwnerState.NONE, OverlayOwnerGate.current())
        // 让贤回调没有释放 → revoke 如实返回 false（不假装已空出）
        OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING) { }
        assertFalse(OverlayOwnerGate.revoke(OverlayOwnerState.SIGNAL_DISGUISE))
        OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        // 自己就是持有者：不调自己的让贤回调（重新挂窗不该把自己停掉），视为可用
        var selfStops = 0
        OverlayOwnerGate.tryClaim(OverlayOwnerState.SIGNAL_DISGUISE) { selfStops++ }
        assertTrue(OverlayOwnerGate.revoke(OverlayOwnerState.SIGNAL_DISGUISE))
        assertEquals(0, selfStops)
        assertThrows<IllegalArgumentException> { OverlayOwnerGate.revoke(OverlayOwnerState.NONE) }
        OverlayOwnerGate.release(OverlayOwnerState.SIGNAL_DISGUISE)
    }

    @Test
    fun `所有权闸门：observe 持久化出口收到完整状态流，信号伪装在屏位独立`() {
        OverlayOwnerGate.resetForTest()
        val stream = ArrayList<OverlayOwnerState>()
        OverlayOwnerGate.observe { stream += it }
        OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING)
        OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        OverlayOwnerGate.noteSignalDisguise(true)
        assertTrue(OverlayOwnerGate.signalDisguiseActive())
        OverlayOwnerGate.noteSignalDisguise(false)
        assertFalse(OverlayOwnerGate.signalDisguiseActive())
        OverlayOwnerGate.observe(null)
        OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        assertEquals(listOf(OverlayOwnerState.SBAR_TUNING, OverlayOwnerState.NONE), stream)
    }

    // ── 语义细节 ─────────────────────────────────────────────────────────

    @Test
    fun `裁决不回写契约：effectiveFeatures 只是帧内事实`() {
        val source = contract(flags = FeatureFlags(netSpeed = false, clock = true, battery = true))
        val decision = resolve(source)
        assertFalse(decision.effectiveFeatures.clock)
        assertFalse(decision.effectiveFeatures.battery)
        assertTrue("契约开关原样", source.features.clock && source.features.battery)
        assertFalse("iconHiding 是裁决输入，不随裁决翻转", decision.effectiveFeatures.iconHiding)
    }

    @Test
    fun `遮罩放行的复刻项仍只落安全空档，不落被腾空区`() {
        val mask = contract(
            flags = FeatureFlags(netSpeed = false, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.MASK),
            hiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.BATTERY)),
            tintHex = "#1B1C20",
        )
        val geometry = l0()
        val decision = resolve(mask, geometry, items = batteryItems())
        assertEquals(OverlapAction.KEEP_OVERLAY, decision.action)
        assertEquals(listOf(RectPx(580f, 0f, 720f, 52f)), decision.maskRects)
        val placement = decision.allowedPlacements.single()
        assertFalse("自绘电量不得落在遮罩区上（遮罩色与文字同源，落上去不可读）", placement.rect().intersects(decision.maskRects.single()))
        assertTrue(placement.rect().left >= 148f && placement.rect().right <= 572f)
    }

    @Test
    fun `黑名单放行的复刻项落位避开全部占用区`() {
        val blacklist = contract(
            flags = FeatureFlags(netSpeed = false, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.BLACKLIST),
            hiding = IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST, listOf(SystemIconId.BATTERY)),
        )
        val decision = resolve(blacklist, l1(), readback = hidden, items = batteryItems())
        assertEquals(OverlapAction.KEEP_OVERLAY, decision.action)
        val placement = decision.allowedPlacements.single()
        decision.forbidden.forEach { assertFalse(placement.rect().intersects(it)) }
        assertEquals(490f, placement.left, 0.001f)
    }

    @Test
    fun `几何级裁剪逐项上报并带安全空档人话`() {
        val decision = resolve(contract(order = listOf(IconSlot.NET_SPEED)), l1(), items = batteryItems().copy(leading = listOf(BarItem(BarItemKey.NET_SPEED, 144f, 22f)), trailing = emptyList()))
        assertNotNull(decision.reasons.firstOrNull { it.message.startsWith("按平台挖孔真值") })
        val net = decision.blocked.single { it.first == BarItemKey.NET_SPEED }.second
        assertEquals("安全空档过窄（合计约 104 dp），放不下「网速」", net.message)
        assertTrue(net.detail.orEmpty().startsWith("R2 "))
        assertEquals("唯一内容放不下 → R8 摘窗而不是留一条空覆盖层", OverlapAction.DROP_OVERLAY, decision.action)
    }

    @Test
    fun `上屏人话不带技术细节，detail 才进诊断`() {
        val decision = resolve(contract(flags = FeatureFlags(netSpeed = false, clock = true)), l1(), readback = hidden)
        assertTrue(decision.reasons.first().detail.orEmpty().startsWith("按"))
        decision.blocked.forEach { (_, reason) ->
            assertFalse(reason.message, reason.message.contains("R3 ") || reason.message.contains('='))
            assertNotNull(reason.detail)
        }
        assertNull("未画遮罩不产技术细节", resolve(contract(order = listOf(IconSlot.NET_SPEED)), l1()).maskRects.firstOrNull())
    }

    @Test
    fun `日历等加法项不受复刻规则裁剪`() {
        val additive = contract(flags = FeatureFlags(netSpeed = false, calendar = true, metrics = true, customText = true, lyrics = true), order = listOf(IconSlot.METRICS))
        val decision = resolve(additive, l1())
        assertTrue(decision.blocked.isEmpty())
        assertEquals(additive.features, decision.effectiveFeatures)
        assertEquals(OverlapAction.KEEP_OVERLAY, decision.action)
    }
}
