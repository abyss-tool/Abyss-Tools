package com.abyss.tools.core.statusbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * N-SBAR-002 · 几何内核与重叠裁决决策表（BarGeometry / OverlapResolver，纯 JVM）。
 *
 * 夹具口径：密度 2、宽 360 dp（720 px）、高 26 dp（52 px）。估算占用区 =
 * 左 88 dp [0,176] / 右 96 dp [528,720] / 居中 ±28 dp [304,416]；
 * 留缝 8 px、内边距 24 px 后，安全空档 = [184,296] 与 [424,520]。
 */
class BarGeometryTest {

    // ── 夹具 ─────────────────────────────────────────────────────────────

    private val now = 1_769_000_000_000L

    private fun facts(
        widthDp: Int = 360,
        cutout: List<RectPx>? = emptyList(),
        rtl: Boolean = false,
        rotation: Int = 0,
        density: Float = 2f,
    ) = PlatformFacts(
        widthPx = widthDp * density,
        heightPx = 26f * density,
        statusBarHeightPx = (26f * density).toInt(),
        density = density,
        rtl = rtl,
        rotation = rotation,
        cutout = cutout,
    )

    private fun zone(kind: ZoneKind, left: Float, right: Float, source: GeometrySource = GeometrySource.ESTIMATED_ROM) =
        BarZone(kind, RectPx(left, 0f, right, 52f), source)

    private fun estimated() = BarGeometry.estimatedZones(720f, 52f, 2f, false, GeometrySource.ESTIMATED_ROM)

    private fun l1(): StatusBarGeometry = BarGeometry.compose(facts(cutout = emptyList()), emptyList(), 12, now)

    private fun l0(center: Boolean = true): StatusBarGeometry {
        val base = BarGeometry.compose(facts(cutout = emptyList()), emptyList(), 12, now)
        return BarGeometry.compose(facts(cutout = emptyList()), calibration(center, base.fingerprint), 12, now)
    }

    private fun calibration(center: Boolean, fingerprint: String): List<ZoneSpec> = listOfNotNull(
        ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, fingerprint),
        ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, fingerprint),
        ZoneSpec(ZoneKind.CENTER_CLOCK, 160, 200, fingerprint).takeIf { center },
    )

    private fun geometryFor(trust: TrustLevel): StatusBarGeometry = when (trust) {
        TrustLevel.L0_CALIBRATED -> l0()
        TrustLevel.L1_PLATFORM -> l1()
        TrustLevel.L2_ESTIMATED -> BarGeometry.compose(facts(cutout = null), emptyList(), 12, now)
        TrustLevel.L3_UNKNOWN -> BarGeometry.unknown(720f, 52f, 2f, false, "状态栏几何不可用", now)
    }

    private fun contract(
        flags: FeatureFlags = FeatureFlags(),
        order: List<IconSlot> = listOf(IconSlot.SIGNAL, IconSlot.WIFI, IconSlot.NET_SPEED, IconSlot.BATTERY),
        overlap: OverlapConfig = OverlapConfig(),
        hiding: IconHidingConfig = IconHidingConfig(),
        tintHex: String? = null,
        slot: AbyssIconSlot = AbyssIconSlot.OVERLAY_SELF_DRAW,
    ) = StatusBarContract(
        features = flags,
        tokens = ThemeTokens(icons = IconTokens(order = order), color = ColorTokens(tintHex = tintHex)),
        icon = IconConfig(slot = slot),
        iconHiding = hiding,
        overlap = overlap,
    )

    private val noneReadback = IconBlacklistReadback(matches = false, hidden = emptySet())
    private val bothHidden = IconBlacklistReadback(matches = true, hidden = setOf(SystemIconId.BATTERY, SystemIconId.CLOCK))

    private fun items(netWidth: Float, marquee: Boolean = false, widthPx: Float = 720f): OverlapItems = OverlapItems(
        widthPx = widthPx,
        heightPx = 52f,
        paddingPx = 24f,
        gapPx = 8f,
        clockAlign = HorizAlign.LEFT,
        leading = listOf(BarItem(BarItemKey.NET_SPEED, netWidth, 22f)),
        trailing = emptyList(),
        clock = null,
        wantMarquee = marquee,
        minMarqueePx = 96f,
    )

    private fun resolve(
        contract: StatusBarContract,
        geometry: StatusBarGeometry,
        owner: OverlayOwnerState = OverlayOwnerState.SBAR_TUNING,
        readback: IconBlacklistReadback = noneReadback,
        signalDisguiseActive: Boolean = false,
        items: OverlapItems? = null,
        smallIconActive: Boolean = false,
    ) = OverlapResolver.resolve(contract, geometry, owner, readback, signalDisguiseActive, items, smallIconActive)

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
            fail("应当抛出 ${T::class.simpleName}")
        } catch (e: Throwable) {
            assertTrue("异常类型不符：$e", e is T)
        }
    }

    private fun blockedKeys(decision: OverlapDecision) = decision.blocked.map { it.first }.toSet()

    private fun StatusBarGeometry.assertsNoOverlap(decision: OverlapDecision) {
        val forbidden = BarGeometry.forbidden(this)
        decision.allowedPlacements.forEach { placement ->
            forbidden.forEach { zoneRect ->
                assertFalse("${placement.key} 与禁区相交：${placement.rect()} × $zoneRect", placement.rect().intersects(zoneRect))
            }
        }
    }

    // ── RectPx ───────────────────────────────────────────────────────────

    @Test
    fun `矩形相交：相切不算重叠`() {
        val a = RectPx(0f, 0f, 10f, 10f)
        assertFalse(a.intersects(RectPx(10f, 0f, 20f, 10f)))
        assertTrue(a.intersects(RectPx(9f, 0f, 20f, 10f)))
        assertFalse("上下相切不算", a.intersects(RectPx(0f, 10f, 10f, 20f)))
        assertTrue(a.intersects(RectPx(5f, 5f, 15f, 15f)))
    }

    @Test
    fun `矩形包含与裁剪`() {
        val a = RectPx(0f, 0f, 10f, 10f)
        assertTrue(a.contains(RectPx(0f, 0f, 10f, 10f)))
        assertTrue(a.contains(RectPx(2f, 2f, 8f, 8f)))
        assertFalse(a.contains(RectPx(9f, 0f, 11f, 4f)))
        assertEquals(RectPx(5f, 5f, 10f, 10f), a.clippedTo(RectPx(5f, 5f, 20f, 20f)))
        assertNull("无面积重叠 → null", a.clippedTo(RectPx(20f, 20f, 30f, 30f)))
        assertEquals(RectPx(3f, 4f, 13f, 14f), a.offsetBy(3f, 4f))
    }

    @Test
    fun `非法矩形一律拒绝构造`() {
        assertThrows<IllegalArgumentException> { RectPx(Float.NaN, 0f, 1f, 1f) }
        assertThrows<IllegalArgumentException> { RectPx(5f, 0f, 4f, 1f) }
        assertThrows<IllegalArgumentException> { RectPx(0f, 2f, 1f, 1f) }
        assertThrows<IllegalArgumentException> { RectPx(0f, 0f, 1f, Float.NEGATIVE_INFINITY) }
    }

    // ── 安全空档 ─────────────────────────────────────────────────────────

    @Test
    fun `安全空档：占用区整列扣除并两侧留缝`() {
        val boxes = BarGeometry.safeBoxes(720f, 52f, estimated().map { it.rect }, 24f, 8f)
        assertEquals(listOf(RectPx(184f, 0f, 296f, 52f), RectPx(424f, 0f, 520f, 52f)), boxes)
    }

    @Test
    fun `安全空档：零面积与条外禁区不算`() {
        val boxes = BarGeometry.safeBoxes(720f, 52f, listOf(RectPx(0f, 10f, 0f, 52f), RectPx(800f, 0f, 900f, 52f)), 24f, 8f)
        assertEquals(listOf(RectPx(24f, 0f, 696f, 52f)), boxes)
    }

    @Test
    fun `安全空档：相邻与交叠禁区合并`() {
        val boxes = BarGeometry.safeBoxes(720f, 52f, listOf(RectPx(0f, 0f, 176f, 52f), RectPx(170f, 0f, 200f, 52f)), 24f, 8f)
        assertEquals(listOf(RectPx(208f, 0f, 696f, 52f)), boxes)
    }

    @Test
    fun `安全空档：全占满即无空档`() {
        val zones = BarGeometry.estimatedZones(400f, 52f, 2f, false, GeometrySource.ESTIMATED_ROM).map { it.rect }
        assertTrue("左 120 + 居中 56 × 2 无缝相接", BarGeometry.safeBoxes(400f, 52f, zones, 24f, 8f).none { it.width > 8f })
    }

    @Test
    fun `安全空档：无禁区只剩内边距`() {
        assertEquals(listOf(RectPx(24f, 0f, 696f, 52f)), BarGeometry.safeBoxes(720f, 52f, emptyList(), 24f, 8f))
        assertTrue(BarGeometry.safeBoxes(0f, 52f, emptyList(), 24f, 8f).isEmpty())
    }

    @Test
    fun `安全空档：间隙过大把剩余挤没`() {
        assertTrue(BarGeometry.safeBoxes(720f, 52f, estimated().map { it.rect }, 24f, 400f).isEmpty())
    }

    // ── 估算占用区 / 禁区 ────────────────────────────────────────────────

    @Test
    fun `估算占用区：左右与居中的保守口径`() {
        val zones = estimated()
        assertEquals(ZoneKind.LEADING_NOTIFICATION_ICON, zones[0].kind)
        assertEquals(RectPx(0f, 0f, 176f, 52f), zones[0].rect)
        assertEquals(ZoneKind.TRAILING_SYSTEM_ICON, zones[1].kind)
        assertEquals(RectPx(528f, 0f, 720f, 52f), zones[1].rect)
        assertEquals(ZoneKind.CENTER_CLOCK, zones[2].kind)
        assertEquals(RectPx(304f, 0f, 416f, 52f), zones[2].rect)
        assertTrue(zones.all { it.source == GeometrySource.ESTIMATED_ROM })
    }

    @Test
    fun `估算占用区：RTL 水平镜像`() {
        val zones = BarGeometry.estimatedZones(720f, 52f, 2f, true, GeometrySource.ESTIMATED_ROM)
        assertEquals("通知图标镜像到右", RectPx(544f, 0f, 720f, 52f), zones[0].rect)
        assertEquals("系统图标镜像到左", RectPx(0f, 0f, 192f, 52f), zones[1].rect)
        assertEquals("居中区不变", RectPx(304f, 0f, 416f, 52f), zones[2].rect)
    }

    @Test
    fun `估算占用区：未知口径更宽且来源标 UNKNOWN`() {
        val zones = BarGeometry.estimatedZones(720f, 52f, 2f, false, GeometrySource.UNKNOWN)
        assertEquals(216f, zones[0].rect.right, 0.001f)
        assertEquals(504f, zones[1].rect.left, 0.001f)
        assertTrue(zones.all { it.source == GeometrySource.UNKNOWN })
        assertTrue("未知口径左右各比估算宽一档", zones[0].rect.width > estimated()[0].rect.width && zones[1].rect.width > estimated()[1].rect.width)
    }

    @Test
    fun `估算占用区：窄屏按比例收敛且不超过三成`() {
        val zones = BarGeometry.estimatedZones(480f, 52f, 2f, false, GeometrySource.ESTIMATED_ROM)
        assertEquals(RectPx(0f, 0f, 144f, 52f), zones[0].rect)
        assertEquals(RectPx(336f, 0f, 480f, 52f), zones[1].rect)
        assertEquals(RectPx(184f, 0f, 296f, 52f), zones[2].rect)
        assertTrue(BarGeometry.estimatedZones(0f, 52f, 2f, false, GeometrySource.ESTIMATED_ROM).isEmpty())
    }

    @Test
    fun `禁绘区：裁到条内并去重`() {
        val geometry = l1().copy(zones = l1().zones + zone(ZoneKind.CENTER_CUTOUT, 700f, 800f, GeometrySource.DISPLAY_CUTOUT))
        val forbidden = BarGeometry.forbidden(geometry)
        assertTrue(forbidden.contains(RectPx(700f, 0f, 720f, 52f)))
        assertEquals("三块估算区 + 一块裁剪后的挖孔区", 4, forbidden.size)
        assertEquals("重复禁区去重", 3, BarGeometry.forbidden(l1()).size)
        assertTrue(BarGeometry.forbidden(l1().copy(widthPx = 0f)).isEmpty())
    }

    // ── 指纹与 compose ───────────────────────────────────────────────────

    @Test
    fun `几何指纹：任一维度变化即不同`() {
        val base = BarGeometry.fingerprintOf(facts())
        assertNotEquals(base, BarGeometry.fingerprintOf(facts().copy(widthPx = 721f)))
        assertNotEquals(base, BarGeometry.fingerprintOf(facts().copy(heightPx = 54f)))
        assertNotEquals(base, BarGeometry.fingerprintOf(facts().copy(statusBarHeightPx = 50)))
        assertNotEquals(base, BarGeometry.fingerprintOf(facts().copy(density = 3f)))
        assertNotEquals(base, BarGeometry.fingerprintOf(facts().copy(rotation = 1)))
        assertNotEquals(base, BarGeometry.fingerprintOf(facts().copy(rtl = true)))
        assertNotEquals("无挖孔与挖孔位置不同", base, BarGeometry.fingerprintOf(facts(cutout = listOf(RectPx(330f, 0f, 390f, 26f)))))
        assertEquals(base, BarGeometry.fingerprintOf(facts()))
    }

    @Test
    fun `几何指纹：64 位十六进制且亚像素不漂`() {
        val fingerprint = BarGeometry.fingerprintOf(facts())
        assertTrue(fingerprint, Regex("^[0-9a-f]{64}$").matches(fingerprint))
        assertEquals(fingerprint, BarGeometry.fingerprintOf(facts().copy(widthPx = 720.3f, density = 2.0004f)))
    }

    @Test
    fun `compose：挖孔信息不可得为 L2，可得为 L1`() {
        assertEquals(TrustLevel.L2_ESTIMATED, BarGeometry.compose(facts(cutout = null), emptyList(), 12, now).trust)
        assertEquals(TrustLevel.L1_PLATFORM, l1().trust)
        assertTrue(l1().valid)
    }

    @Test
    fun `compose：挖孔真值成为 CENTER_CUTOUT 并两侧留白`() {
        val geometry = BarGeometry.compose(facts(cutout = listOf(RectPx(330f, 0f, 390f, 26f))), emptyList(), 12, now)
        val cutout = geometry.zones.single { it.kind == ZoneKind.CENTER_CUTOUT }
        assertEquals(GeometrySource.DISPLAY_CUTOUT, cutout.source)
        assertEquals(RectPx(306f, 0f, 414f, 26f), cutout.rect)
        assertTrue("有挖孔就不再留居中时钟估算区", geometry.zones.none { it.kind == ZoneKind.CENTER_CLOCK })
    }

    @Test
    fun `compose：校准齐全且指纹一致即 L0`() {
        val geometry = l0()
        assertEquals(TrustLevel.L0_CALIBRATED, geometry.trust)
        assertEquals(3, geometry.zones.size)
        assertEquals(listOf(RectPx(0f, 0f, 140f, 52f), RectPx(580f, 0f, 720f, 52f), RectPx(320f, 0f, 400f, 52f)), geometry.zones.map { it.rect })
        assertTrue(geometry.zones.all { it.source == GeometrySource.USER_CALIBRATED })
    }

    @Test
    fun `compose：校准指纹漂移即作废（不拿旧校准硬画）`() {
        val stale = BarGeometry.compose(facts(cutout = emptyList()), calibration(true, "a".repeat(64)), 12, now)
        assertEquals(TrustLevel.L1_PLATFORM, stale.trust)
        assertTrue(stale.calibratedZones.isEmpty())
        assertTrue(stale.note.orEmpty().contains("作废"))
    }

    @Test
    fun `compose：只校准一侧不成立 L0`() {
        val base = l1()
        val partial = BarGeometry.compose(facts(cutout = emptyList()), listOf(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, base.fingerprint)), 12, now)
        assertEquals(TrustLevel.L1_PLATFORM, partial.trust)
        assertTrue(partial.note.orEmpty().contains("须同时包含"))
    }

    @Test
    fun `compose：尺寸不可得即 L3`() {
        val broken = BarGeometry.compose(facts().copy(widthPx = 0f), emptyList(), 12, now)
        assertEquals(TrustLevel.L3_UNKNOWN, broken.trust)
        assertFalse(broken.valid)
        assertEquals("", broken.fingerprint)
        val unknown = BarGeometry.unknown(720f, 52f, 2f, false, "状态栏几何不可用", now)
        assertEquals(TrustLevel.L3_UNKNOWN, unknown.trust)
        assertEquals(3, unknown.zones.size)
        assertTrue("未知口径的指纹可读回", Regex("^[0-9a-f]{64}$").matches(unknown.fingerprint))
        assertEquals("状态栏几何不可用", unknown.note)
    }

    @Test
    fun `过期判定与校准区换算`() {
        val geometry = l1()
        assertTrue(geometry.isExpired(now + 1_501, 1_500))
        assertFalse(geometry.isExpired(now + 1_500, 1_500))
        assertFalse("TTL 为负 = 永不过期", geometry.isExpired(now + 100_000, -1))
        val zone = ZoneSpec(ZoneKind.CENTER_CLOCK, 10, 20, "f".repeat(64))
        assertEquals(RectPx(20f, 0f, 40f, 52f), zone.toRect(720f, 52f, 2f))
        assertNull("完全在屏外 → null", ZoneSpec(ZoneKind.CENTER_CLOCK, 400, 420, "f".repeat(64)).toRect(720f, 52f, 2f))
        assertNull(zone.toRect(0f, 52f, 2f))
    }

    // ── 决策表不变量（≥ 24 组合）────────────────────────────────────────

    @Test
    fun `决策表：四信任级 × 三模式 × 三读回共 36 组合不变量全部成立`() {
        val replicas = contract(
            flags = FeatureFlags(netSpeed = false, clock = true, battery = true, iconHiding = true),
            order = listOf(IconSlot.SIGNAL, IconSlot.WIFI, IconSlot.BATTERY, IconSlot.NET_SPEED),
            hiding = IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST, listOf(SystemIconId.BATTERY, SystemIconId.CLOCK)),
        )
        val contracts = listOf(
            replicas.copy(overlap = OverlapConfig(mode = OverlapMode.STRICT_AVOID)),
            replicas.copy(overlap = OverlapConfig(mode = OverlapMode.BLACKLIST)),
            replicas.copy(
                overlap = OverlapConfig(mode = OverlapMode.MASK),
                iconHiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.BATTERY, SystemIconId.CLOCK)),
                tokens = replicas.tokens.copy(color = ColorTokens(tintHex = "#1B1C20")),
            ),
        )
        val readbacks = listOf(
            noneReadback,
            bothHidden,
            IconBlacklistReadback(matches = false, hidden = setOf(SystemIconId.BATTERY)),
        )
        var combinations = 0
        TrustLevel.entries.forEach { trust ->
            val geometry = geometryFor(trust)
            contracts.forEach { contract ->
                readbacks.forEach { readback ->
                    combinations++
                    val decision = resolve(contract, geometry, readback = readback, items = items(netWidth = 100f))
                    val label = "$trust ${contract.overlap.mode} matches=${readback.matches}"
                    assertTrue("$label 裁决必须有理由", decision.reasons.isNotEmpty())
                    assertTrue("$label 裁决理由必须是人话", decision.reasons.all { it.message.isNotBlank() })
                    assertFalse("$label 不得越权开启功能", decision.effectiveFeatures.enabled().any { it !in contract.features.enabled() })
                    geometry.assertsNoOverlap(decision)
                    decision.allowedPlacements.forEach { placement ->
                        assertFalse("$label 被裁项不得落位：${placement.key}", placement.key in blockedKeys(decision))
                    }
                    val maskOnlyOnCalibratedMask = decision.maskRects.isEmpty() || (trust == TrustLevel.L0_CALIBRATED && contract.overlap.mode == OverlapMode.MASK)
                    assertTrue("$label 遮罩只在校准 + 遮罩模式", maskOnlyOnCalibratedMask)
                    val covered = decision.reasons.any { it.detail.orEmpty().startsWith("R3 ") }
                    val clockAllowed = decision.effectiveFeatures.clock
                    if (clockAllowed && covered) {
                        assertEquals("$label 时钟被放行必须有可信隐藏依据", true, readback.hidden.contains(SystemIconId.CLOCK) || contract.overlap.mode == OverlapMode.MASK)
                    }
                    if (decision.action != OverlapAction.KEEP_OVERLAY) {
                        assertTrue("$label 降级 / 摘窗必须逐条说明", decision.reasons.any { !it.message.contains("避让原状态栏") })
                    }
                    if (decision.blocked.isNotEmpty()) assertTrue("$label 有裁剪即有理由", decision.reasons.size >= 1)
                }
            }
        }
        assertEquals(36, combinations)
    }

    // ── 规则逐条 ─────────────────────────────────────────────────────────

    @Test
    fun `R0：信号伪装持有覆盖层即 DROP`() {
        val decision = resolve(contract(), l1(), owner = OverlayOwnerState.SIGNAL_DISGUISE)
        assertEquals(OverlapAction.DROP_OVERLAY, decision.action)
        assertEquals(OverlapAction.DROP_OVERLAY, OverlapDecision.dropped("fp", OverlapReason("x")).action)
        assertEquals("信号显示伪装已占用状态栏覆盖层，已改用通知行 / 小组件 / 应用内条", decision.reasons.first().message)
        assertTrue(decision.allowedPlacements.isEmpty())
        assertFalse(OverlapDecision.NOTHING.enabled().any { it != FeatureId.ICON_HIDING })
    }

    @Test
    fun `R0：信号伪装在屏事实位独立拦截`() {
        val decision = resolve(contract(), l1(), owner = OverlayOwnerState.NONE, signalDisguiseActive = true)
        assertEquals(OverlapAction.DROP_OVERLAY, decision.action)
        assertEquals("R0 overlay_owner=NONE signal_disguise_active=true", decision.reasons.single().detail)
    }

    @Test
    fun `R1：L2 估算按 L3 处理且不画底色`() {
        val decision = resolve(contract(), geometryFor(TrustLevel.L2_ESTIMATED))
        assertEquals(OverlapAction.DEGRADE_TO_SAFE, decision.action)
        assertFalse(decision.drawSkin)
        assertTrue(decision.reasons.first().message.contains("最保守"))
    }

    @Test
    fun `R1：几何无效即 DROP`() {
        val decision = resolve(contract(), geometryFor(TrustLevel.L3_UNKNOWN).copy(widthPx = 0f, fingerprint = ""))
        assertEquals(OverlapAction.DROP_OVERLAY, decision.action)
        assertEquals("状态栏几何不可用，覆盖层未启动", decision.reasons.single().message)
    }

    @Test
    fun `R2：落位全部避开禁区且只在安全空档内`() {
        val geometry = l0()
        val decision = resolve(contract(order = listOf(IconSlot.NET_SPEED)), geometry, items = items(100f))
        assertEquals(OverlapAction.KEEP_OVERLAY, decision.action)
        assertEquals(1, decision.allowedPlacements.size)
        geometry.assertsNoOverlap(decision)
        val placement = decision.allowedPlacements.single()
        assertEquals(148f, placement.left, 0.001f)
        assertEquals(RectPx(0f, 0f, 140f, 52f), decision.forbidden.first())
    }

    @Test
    fun `R3：默认契约裁掉装饰信号与 Wi-Fi`() {
        val decision = resolve(contract(), l1())
        assertEquals(setOf(BarItemKey.SIGNAL, BarItemKey.WIFI), blockedKeys(decision))
        assertEquals(OverlapAction.DEGRADE_TO_SAFE, decision.action)
        assertTrue(decision.blocked.any { it.second.message == "系统状态栏右侧已有信号图标，已不画自绘「信号格」" })
        assertTrue(decision.blocked.any { it.second.message == "系统状态栏右侧已有Wi-Fi 图标，已不画自绘「Wi-Fi」" })
        assertEquals("契约开关不被裁决改写", FeatureFlags(), decision.effectiveFeatures)
    }

    @Test
    fun `R3：复刻项未获许可一律裁掉并逐条说明`() {
        val wanted = contract(
            flags = FeatureFlags(netSpeed = false, clock = true, battery = true),
            order = listOf(IconSlot.SIGNAL, IconSlot.WIFI, IconSlot.BATTERY, IconSlot.ABYSS_ICON),
        ).let { it.copy(features = it.features.copy(abyssIcon = true)) }
        val decision = resolve(wanted, l1())
        assertEquals(setOf(BarItemKey.CLOCK, BarItemKey.BATTERY, BarItemKey.SIGNAL, BarItemKey.WIFI), blockedKeys(decision))
        assertFalse(decision.effectiveFeatures.clock)
        assertFalse(decision.effectiveFeatures.battery)
        assertTrue(decision.effectiveFeatures.abyssIcon)
        assertTrue(decision.blocked.any { it.second.message == "系统状态栏已有时钟，已不画自绘「时钟」" })
    }

    @Test
    fun `R3：黑名单读回一致才放行复刻项`() {
        val blacklist = contract(
            flags = FeatureFlags(netSpeed = false, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY, IconSlot.NET_SPEED),
            overlap = OverlapConfig(mode = OverlapMode.BLACKLIST),
            hiding = IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST, listOf(SystemIconId.BATTERY, SystemIconId.CLOCK)),
        )
        val allowed = resolve(blacklist, l1(), readback = bothHidden)
        assertTrue(allowed.blocked.isEmpty())
        assertTrue(allowed.effectiveFeatures.battery)
        assertEquals("系统「电池」已确认隐藏，自绘「电量」只落在安全空档", allowed.reasons.last().message)
        assertEquals("R3 BATTERY via=BLACKLIST", allowed.reasons.last().detail)
        assertEquals(OverlapAction.KEEP_OVERLAY, allowed.action)

        val partial = resolve(
            blacklist.copy(tokens = blacklist.tokens.copy(icons = IconTokens(order = listOf(IconSlot.SIGNAL, IconSlot.BATTERY)))),
            l1(),
            readback = bothHidden,
        )
        assertEquals("移动信号不在黑名单 → 信号格仍被裁", setOf(BarItemKey.SIGNAL), blockedKeys(partial))
        assertTrue(partial.effectiveFeatures.battery)
    }

    @Test
    fun `R3：黑名单读回不一致不放行并说明`() {
        val blacklist = contract(
            flags = FeatureFlags(netSpeed = false, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY, IconSlot.NET_SPEED),
            overlap = OverlapConfig(mode = OverlapMode.BLACKLIST),
            hiding = IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST, listOf(SystemIconId.BATTERY)),
        )
        val mismatch = resolve(blacklist, l1(), readback = IconBlacklistReadback(matches = false, hidden = setOf(SystemIconId.BATTERY)))
        assertEquals(setOf(BarItemKey.BATTERY), blockedKeys(mismatch))
        assertTrue(mismatch.reasons.any { it.message.contains("读回与期望不一致") })
        val idle = resolve(blacklist, l1(), readback = noneReadback)
        assertEquals("未选黑名单模式时读回不参与裁决", setOf(BarItemKey.BATTERY), blockedKeys(idle))
    }

    @Test
    fun `R3：L3 下黑名单读回一致复刻项仍只在安全空档放行`() {
        val blacklist = contract(
            flags = FeatureFlags(netSpeed = false, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.BLACKLIST),
            hiding = IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST, listOf(SystemIconId.BATTERY)),
        )
        val decision = resolve(blacklist, geometryFor(TrustLevel.L3_UNKNOWN), readback = bothHidden)
        assertTrue(decision.blocked.none { it.first == BarItemKey.BATTERY && it.second.detail.orEmpty().startsWith("R3") })
        assertEquals(OverlapAction.DEGRADE_TO_SAFE, decision.action)
    }

    @Test
    fun `R4：遮罩只画校准区且染色可信`() {
        val mask = contract(
            flags = FeatureFlags(netSpeed = false, clock = true, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.MASK),
            hiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.BATTERY, SystemIconId.CLOCK)),
            tintHex = "#1B1C20",
        )
        val decision = resolve(mask, l0())
        assertEquals(listOf(RectPx(320f, 0f, 400f, 52f), RectPx(580f, 0f, 720f, 52f)), decision.maskRects)
        assertTrue(decision.blocked.isEmpty())
        assertTrue(decision.effectiveFeatures.clock && decision.effectiveFeatures.battery)
        assertTrue(decision.drawSkin)
        assertEquals(TrustLevel.L0_CALIBRATED, decision.trust)
    }

    @Test
    fun `R4：左置时钟只认左侧区，不误盖右侧区`() {
        val mask = contract(
            flags = FeatureFlags(netSpeed = false, clock = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.MASK),
            hiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.CLOCK)),
            tintHex = "#1B1C20",
        )
        val decision = resolve(mask, l0(center = false))
        assertEquals(listOf(RectPx(0f, 0f, 140f, 52f)), decision.maskRects)
        assertEquals(TrustLevel.L0_CALIBRATED, decision.trust)
    }

    @Test
    fun `R4：遮罩底色未知不再静默`() {
        val mask = contract(
            flags = FeatureFlags(netSpeed = false, clock = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.MASK),
            hiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.CLOCK)),
        )
        val strict = resolve(mask, l0())
        assertTrue(strict.maskRects.isEmpty())
        assertTrue(strict.reasons.any { it.message.contains("遮罩底色未知") })
        assertEquals(setOf(BarItemKey.CLOCK), blockedKeys(strict))
        val fallback = resolve(mask.copy(overlap = OverlapConfig(mode = OverlapMode.MASK, allowMaskFallback = true)), l0())
        assertTrue(fallback.reasons.any { it.message == "遮罩底色未知，已改为严格避让" })
        assertTrue(fallback.maskRects.isEmpty())
    }

    @Test
    fun `R4：未校准不画遮罩`() {
        val mask = contract(
            flags = FeatureFlags(netSpeed = false, clock = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.MASK),
            hiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.CLOCK)),
            tintHex = "#1B1C20",
        )
        val decision = resolve(mask, l1())
        assertTrue(decision.maskRects.isEmpty())
        assertTrue(decision.reasons.any { it.message.contains("先校准") })
        assertEquals(setOf(BarItemKey.CLOCK), blockedKeys(decision))
        val auto = resolve(mask.copy(overlap = OverlapConfig(mode = OverlapMode.MASK, allowMaskFallback = true)), l1())
        assertTrue(auto.reasons.any { it.message.contains("已改为严格避让") })
    }

    @Test
    fun `R4：遮罩不与所选图标对上时不画遮罩`() {
        val mask = contract(
            flags = FeatureFlags(netSpeed = false, battery = true, iconHiding = true),
            order = listOf(IconSlot.BATTERY),
            overlap = OverlapConfig(mode = OverlapMode.MASK),
            hiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.BATTERY)),
            tintHex = "#1B1C20",
        )
        val base = l1()
        val onlyLeading = BarGeometry.compose(facts(cutout = emptyList()), calibration(false, base.fingerprint).filter { it.kind == ZoneKind.LEADING_NOTIFICATION_ICON }, 12, now)
        val decision = resolve(mask, onlyLeading)
        assertEquals("校准不齐 → 回落平台真值，仍无校准遮罩", TrustLevel.L1_PLATFORM, decision.trust)
        assertTrue(decision.maskRects.isEmpty())
        assertEquals(setOf(BarItemKey.BATTERY), blockedKeys(decision))
    }

    @Test
    fun `R6：通知小图标位已显示深渊图标则覆盖层不重复，BOTH 是显式两处`() {
        val abyss = contract(
            flags = FeatureFlags(netSpeed = false, abyssIcon = true),
            order = listOf(IconSlot.ABYSS_ICON),
        )
        val single = resolve(abyss, l1(), smallIconActive = true)
        assertEquals(setOf(BarItemKey.ABYSS_ICON), blockedKeys(single))
        assertFalse(single.effectiveFeatures.abyssIcon)
        assertEquals("通知小图标位已显示深渊图标，覆盖层不再重复绘制", single.blocked.single().second.message)
        assertTrue("小图标位未点亮则照画", resolve(abyss, l1()).blocked.isEmpty())
        val both = resolve(abyss.copy(icon = IconConfig(slot = AbyssIconSlot.BOTH)), l1(), smallIconActive = true)
        assertTrue(both.blocked.isEmpty())
        assertTrue(both.reasons.any { it.message.contains("显式选择") })
    }

    @Test
    fun `R8：没有可绘制内容即 DROP`() {
        val replicasOnly = contract(flags = FeatureFlags(netSpeed = false, clock = true), order = listOf(IconSlot.BATTERY))
        val decision = resolve(replicasOnly, l1())
        assertEquals(OverlapAction.DROP_OVERLAY, decision.action)
        assertEquals("没有可绘制的内容：复刻项全部被裁且未开启加法项", decision.reasons.last().message)
    }

    @Test
    fun `R8：全部放不进安全空档即 DROP`() {
        val decision = resolve(contract(), geometryFor(TrustLevel.L2_ESTIMATED), items = items(144f))
        assertEquals(OverlapAction.DROP_OVERLAY, decision.action)
        assertEquals("全部内容都放不进安全空档（合计约 104 dp），覆盖层未启动", decision.reasons.last().message)
        assertTrue(decision.blocked.any { it.first == BarItemKey.NET_SPEED && it.second.message.contains("放不下「网速」") })
    }

    @Test
    fun `R8：无安全空档即 DROP`() {
        val narrow = BarGeometry.compose(facts(widthDp = 200, cutout = emptyList()), emptyList(), 12, now)
        assertTrue("200 dp 窄屏只剩不到一图标宽的缝", BarGeometry.safeBoxes(400f, 52f, BarGeometry.forbidden(narrow), 24f, 8f).all { it.width < 40f })
        val decision = resolve(contract(order = listOf(IconSlot.NET_SPEED)), narrow, items = items(40f, widthPx = 400f))
        assertEquals(OverlapAction.DROP_OVERLAY, decision.action)
    }

    @Test
    fun `R9：每条裁剪降级拦截都有人话与诊断细节`() {
        val decision = resolve(contract(), l1())
        decision.blocked.forEach { (_, reason) ->
            assertTrue(reason.message, reason.message.isNotBlank() && reason.message.length <= 40)
            assertTrue(reason.detail.orEmpty(), reason.detail.orEmpty().startsWith("R3 "))
        }
        decision.reasons.forEach { reason ->
            assertTrue(reason.message.isNotBlank())
            assertFalse(reason.message.contains("。"))
        }
    }

    @Test
    fun `裁决不回写契约且放得下即 KEEP`() {
        val source = contract(flags = FeatureFlags(clock = true))
        val decision = resolve(source, l1())
        assertFalse(decision.effectiveFeatures.clock)
        assertTrue("契约开关原样", source.features.clock)
        val clean = resolve(contract(order = listOf(IconSlot.NET_SPEED)), l1())
        assertEquals(OverlapAction.KEEP_OVERLAY, clean.action)
        assertTrue(clean.blocked.isEmpty())
        assertTrue(clean.drawSkin)
        assertTrue(clean.reasons.single().message.contains("校准后可精确避让"))
        assertEquals(TrustLevel.L1_PLATFORM, clean.trust)
        assertEquals(l1().fingerprint, clean.geometryFingerprint)
    }

    @Test
    fun `R5：skinOnUnsafeZone 显式开启才在平台真值下画底色`() {
        val source = contract(order = listOf(IconSlot.NET_SPEED))
        assertTrue("默认：平台真值下允许皮肤底色", resolve(source, l1()).drawSkin)
        assertTrue(resolve(source, l0()).drawSkin)
        val unsafe = resolve(source.copy(overlap = OverlapConfig(skinOnUnsafeZone = true)), l1())
        assertFalse("请求覆盖非安全区 → 拒绝画底色并说明", unsafe.drawSkin)
        assertEquals("已拒绝在非安全区画皮肤底色：底色不得盖住原状态栏图标", unsafe.reasons.last().message)
        val unknown = resolve(source, geometryFor(TrustLevel.L2_ESTIMATED))
        assertFalse(unknown.drawSkin)
        assertTrue(unknown.reasons.any { it.message == "几何不足信，本次不画皮肤底色" })
    }

    @Test
    fun `R7：校准失效如实上报并回落估算`() {
        val base = l1()
        val stale = BarGeometry.compose(facts(cutout = emptyList()), calibration(true, "b".repeat(64)), 12, now)
        val decision = resolve(
            contract(order = listOf(IconSlot.NET_SPEED), overlap = OverlapConfig(calibratedZones = calibration(true, "b".repeat(64)))),
            stale,
        )
        assertEquals(TrustLevel.L1_PLATFORM, decision.trust)
        assertTrue(decision.reasons.any { it.message == "校准已失效，请重新校准状态栏占用区" })
    }

    @Test
    fun `L0 精确避让：安全空档比估算宽且只认校准区`() {
        val estimatedSafe = BarGeometry.totalSafePx(l1(), 24f, 8f)
        val calibratedSafe = BarGeometry.totalSafePx(l0(), 24f, 8f)
        assertEquals(208f, estimatedSafe, 0.001f)
        assertEquals(328f, calibratedSafe, 0.001f)
        assertEquals(listOf(RectPx(148f, 0f, 312f, 52f), RectPx(408f, 0f, 572f, 52f)), BarGeometry.safeBoxes(720f, 52f, BarGeometry.forbidden(l0()), 24f, 8f))
    }

    @Test
    fun `放行与否与槽位顺序一致：未登记的装饰槽位不参与裁决`() {
        val noSlots = contract(order = listOf(IconSlot.NET_SPEED, IconSlot.METRICS))
        assertTrue(resolve(noSlots, l1()).blocked.isEmpty())
    }
}
