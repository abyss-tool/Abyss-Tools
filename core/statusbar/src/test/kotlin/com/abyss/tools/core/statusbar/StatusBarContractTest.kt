package com.abyss.tools.core.statusbar

import com.abyss.tools.core.common.Capability
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** DC-023 · abyss-statusbar-v1 契约 fail-closed（坏输入必须被拒，好输入往返无损）。 */
class StatusBarContractTest {

    private fun rejected(raw: String): ContractDecode.Rejected =
        when (val result = StatusBarContractCodec.decode(raw)) {
            is ContractDecode.Rejected -> result
            is ContractDecode.Ok -> fail("应当拒绝，却解析成功：$raw").let { error("unreachable") }
        }

    private fun ok(raw: String): StatusBarContract =
        when (val result = StatusBarContractCodec.decode(raw)) {
            is ContractDecode.Ok -> result.contract
            is ContractDecode.Rejected -> fail("应当通过，却被拒：${result.message}（${result.detail}）")
                .let { error("unreachable") }
        }

    private fun edit(block: (Map<String, JsonElement>) -> Map<String, JsonElement>): String {
        val root = Json.parseToJsonElement(StatusBarContractCodec.encode(StatusBarContract())).jsonObject
        return Json.encodeToString(JsonObject.serializer(), JsonObject(block(root)))
    }

    private val plain = Json { encodeDefaults = false }

    @Test
    fun `默认契约往返无损`() {
        val contract = StatusBarContract()
        assertEquals(contract, ok(StatusBarContractCodec.encode(contract)))
        assertTrue(validateStatusBarContract(contract).isEmpty())
    }

    @Test
    fun `四套皮肤预设契约均合法且往返无损`() {
        BarPreset.entries.forEach { preset ->
            val contract = StatusBarPresets.contract(preset)
            assertTrue("预设 $preset 违例：${validateStatusBarContract(contract)}", validateStatusBarContract(contract).isEmpty())
            assertEquals(contract, ok(StatusBarContractCodec.encode(contract)))
        }
    }

    @Test
    fun `坏 JSON 与坏结构一律拒绝并给人话`() {
        assertTrue(rejected("").message.contains("为空"))
        assertTrue(rejected("   ").message.contains("为空"))
        assertTrue(rejected("{not json").message.contains("合法 JSON"))
        assertTrue(rejected("[1,2,3]").message.contains("顶层必须是对象"))
        assertTrue(rejected("{}").message.contains("缺少字段：schema"))
        val missingTwo = edit { obj -> JsonObject(obj - "icon" - "customText") }
        assertEquals("配置缺少字段：icon、customText", rejected(missingTwo).message)
    }

    @Test
    fun `未知字段不被静默吞掉`() {
        val raw = edit { obj -> obj + ("effectScope" to JsonPrimitive("x")) }
        val result = rejected(raw)
        assertTrue(result.message, result.message.contains("未知字段：effectScope"))
    }

    @Test
    fun `schema 不符即拒`() {
        val raw = edit { it + ("schema" to JsonPrimitive("abyss-hud-theme-v1")) }
        assertTrue(rejected(raw).message.contains("不是状态栏配置"))
    }

    @Test
    fun `版本号只用 SemVer 判定且主号须兼容`() {
        listOf("1.0", "v1.0.0", "1.0.0.0", "latest").forEach { bad ->
            val raw = edit { it + ("version" to JsonPrimitive(bad)) }
            assertTrue(bad, rejected(raw).message.contains("版本号不合法"))
        }
        val future = edit { it + ("version" to JsonPrimitive("2.0.0")) }
        assertTrue(rejected(future).message.contains("不兼容"))
        val patch = edit { it + ("version" to JsonPrimitive("1.9.3")) }
        assertTrue(StatusBarContractCodec.decode(patch) is ContractDecode.Ok)
    }

    @Test
    fun `未知枚举与类型不符被拒`() {
        val badPreset = edit { it + ("preset" to JsonPrimitive("SAMSUNG")) }
        val result = rejected(badPreset)
        assertEquals("配置字段无法识别（取值或类型不受支持）", result.message)
        assertNotNull(result.detail)
        val badType = edit { it + ("preset" to JsonPrimitive(3)) }
        assertTrue(StatusBarContractCodec.decode(badType) is ContractDecode.Rejected)
    }

    @Test
    fun `数值越界逐项被拒`() {
        fun tokens(block: (ThemeTokens) -> ThemeTokens): String =
            StatusBarContractCodec.encode(StatusBarContract(tokens = block(StatusBarContract().tokens)))
        val cases = listOf(
            "栏高" to tokens { it.copy(barHeightDp = 41) },
            "时钟字号" to tokens { it.copy(clock = it.clock.copy(sizeSp = 7)) },
            "网速字号" to tokens { it.copy(netSpeed = it.netSpeed.copy(sizeSp = 21)) },
            "挖孔留白" to tokens { it.copy(cutout = it.cutout.copy(sidePaddingDp = 49)) },
            "小数位" to tokens { it.copy(netSpeed = it.netSpeed.copy(decimals = 3)) },
            "空闲阈值" to tokens { it.copy(netSpeed = it.netSpeed.copy(idleThresholdBytes = 2 shl 20)) },
            "低电量阈值" to tokens { it.copy(battery = it.battery.copy(lowThreshold = 51)) },
            "信号格数" to tokens { it.copy(signal = it.signal.copy(bars = 2)) },
            "图标间距" to tokens { it.copy(icons = it.icons.copy(gapDp = 13)) },
            "监控采样间隔" to tokens { it.copy(metrics = it.metrics.copy(intervalSec = 61)) },
            "不透明度" to tokens { it.copy(color = it.color.copy(opacity = 0.0)) },
            "染色" to tokens { it.copy(color = it.color.copy(tintHex = "FF00AA")) },
            "内容底色不透明度" to tokens { it.copy(color = it.color.copy(pillOpacity = 0.9)) },
            "歌词行长" to StatusBarContractCodec.encode(StatusBarContract(lyrics = LyricsConfig(maxChars = 7))),
        )
        cases.forEach { (label, raw) ->
            val result = rejected(raw)
            assertTrue("$label 应被拒：$raw", result.message.contains(label))
        }
    }

    @Test
    fun `图标槽位不得重复且受上限约束`() {
        val dup = StatusBarContract(tokens = ThemeTokens(icons = IconTokens(order = listOf(IconSlot.WIFI, IconSlot.WIFI))))
        assertTrue(rejected(StatusBarContractCodec.encode(dup)).message.contains("图标槽位不得重复"))
        // 六个槽位全部登记 = 上限本身，合法；越界只能靠重复，已被上一条拦截
        assertTrue(StatusBarContractCodec.decode(StatusBarContractCodec.encode(StatusBarContract(tokens = ThemeTokens(icons = IconTokens(order = IconSlot.entries.toList()))))) is ContractDecode.Ok)
        assertEquals(6, TokenBounds.ICON_ORDER_MAX)
    }

    @Test
    fun `第二时区无法识别即拒`() {
        val bad = StatusBarContract(tokens = ThemeTokens(clock = ClockTokens(secondZone = "Mars/Olympus")))
        assertTrue(rejected(StatusBarContractCodec.encode(bad)).message.contains("第二时区无法识别"))
        val good = StatusBarContract(tokens = ThemeTokens(clock = ClockTokens(secondZone = "Asia/Shanghai")))
        assertTrue(StatusBarContractCodec.decode(StatusBarContractCodec.encode(good)) is ContractDecode.Ok)
    }

    @Test
    fun `歌词文件路径穿越与指纹格式被拒`() {
        fun lyrics(file: String?, sha: String?) =
            StatusBarContractCodec.encode(StatusBarContract(lyrics = LyricsConfig(localFileName = file, localFileSha256 = sha)))
        listOf("../../etc/passwd", "a/b.lrc", "a\\b.lrc", ".hidden.lrc", "..", "bad\u0000name").forEach {
            assertTrue(it, rejected(lyrics(it, "a".repeat(64))).message.contains("歌词文件名不合法"))
        }
        assertTrue(rejected(lyrics("song.lrc", "xyz")).message.contains("64 位十六进制"))
        assertTrue(rejected(lyrics("song.lrc", null)).message.contains("成对出现"))
        assertTrue(rejected(lyrics(null, "a".repeat(64))).message.contains("成对出现"))
        assertTrue(rejected(lyrics(null, "A".repeat(64))).message.contains("64 位十六进制"))
        assertTrue(StatusBarContractCodec.decode(lyrics("song.lrc", "a".repeat(64))) is ContractDecode.Ok)
    }

    @Test
    fun `歌词源选本地文件却未导入被拒`() {
        val raw = StatusBarContractCodec.encode(StatusBarContract(lyrics = LyricsConfig(source = LyricsSource.LOCAL_LRC)))
        assertTrue(rejected(raw).message.contains("尚未导入"))
    }

    @Test
    fun `自定义文字与倒计时的语义校验`() {
        val blank = StatusBarContract(features = FeatureFlags(customText = true))
        assertTrue(rejected(StatusBarContractCodec.encode(blank)).message.contains("既无文字"))
        val longText = StatusBarContract(customText = CustomTextConfig(text = "字".repeat(65)))
        assertTrue(rejected(StatusBarContractCodec.encode(longText)).message.contains("不得超过 64 字"))
        val badDate = StatusBarContract(customText = CustomTextConfig(countdown = CountdownConfig(targetDate = "2026/12/25")))
        assertTrue(rejected(StatusBarContractCodec.encode(badDate)).message.contains("YYYY-MM-DD"))
        val longLabel = StatusBarContract(customText = CustomTextConfig(countdown = CountdownConfig(label = "一二三四五六七八九", targetDate = "2026-12-25")))
        assertTrue(rejected(StatusBarContractCodec.encode(longLabel)).message.contains("倒计时名"))
        val good = StatusBarContract(features = FeatureFlags(customText = true), customText = CustomTextConfig(countdown = CountdownConfig(label = "考研", targetDate = "2026-12-25")))
        assertTrue(StatusBarContractCodec.decode(StatusBarContractCodec.encode(good)) is ContractDecode.Ok)
    }

    @Test
    fun `图标隐藏的语义校验`() {
        val noneMode = StatusBarContract(features = FeatureFlags(iconHiding = true), iconHiding = IconHidingConfig(mode = IconHidingMode.NONE, systemIcons = listOf(SystemIconId.BATTERY)))
        val masked = StatusBarContract(
            features = FeatureFlags(iconHiding = true),
            tokens = ThemeTokens(color = ColorTokens(tintHex = "#1A1B1E")),
            iconHiding = IconHidingConfig(mode = IconHidingMode.OVERLAY_MASK, systemIcons = listOf(SystemIconId.BATTERY, SystemIconId.CLOCK)),
        )
        assertTrue(StatusBarContractCodec.decode(StatusBarContractCodec.encode(masked)) is ContractDecode.Ok)
        assertTrue(rejected(StatusBarContractCodec.encode(noneMode)).message.contains("模式仍为「不隐藏」"))
        val maskNoTint = StatusBarContract(
            features = FeatureFlags(iconHiding = true),
            iconHiding = IconHidingConfig(mode = IconHidingMode.OVERLAY_MASK, systemIcons = listOf(SystemIconId.BATTERY)),
        )
        assertTrue(rejected(StatusBarContractCodec.encode(maskNoTint)).message.contains("遮罩需设置染色"))
        val noIcons = StatusBarContract(features = FeatureFlags(iconHiding = true), iconHiding = IconHidingConfig(mode = IconHidingMode.OVERLAY_MASK))
        assertTrue(rejected(StatusBarContractCodec.encode(noIcons)).message.contains("未选择任何系统图标"))
        val dup = StatusBarContract(iconHiding = IconHidingConfig(systemIcons = listOf(SystemIconId.WIFI, SystemIconId.WIFI)))
        assertTrue(rejected(StatusBarContractCodec.encode(dup)).message.contains("隐藏图标不得重复"))
    }

    @Test
    fun `启动策略校验：未知方式与越界一律拒绝`() {
        val wrongFeature = StatusBarContract(launch = LaunchConfig(manualChoice = listOf(FeatureMethodChoice(FeatureId.LYRICS, MethodId.NOTIFICATION_SMALL_ICON))))
        val result = rejected(StatusBarContractCodec.encode(wrongFeature))
        assertTrue(result.message, result.message.contains("歌词不支持启动方式"))
        val unknownOrder = StatusBarContract(launch = LaunchConfig(order = listOf(FeatureMethodOrder(FeatureId.CLOCK, listOf(MethodId.LOCAL_LRC)))))
        assertTrue(rejected(StatusBarContractCodec.encode(unknownOrder)).message.contains("时钟不支持启动方式"))
        val badCooldown = StatusBarContract(launch = LaunchConfig(cooldownMs = 60_001))
        assertTrue(rejected(StatusBarContractCodec.encode(badCooldown)).message.contains("冷却时间"))
        val badRetries = StatusBarContract(launch = LaunchConfig(maxRetries = 4))
        assertTrue(rejected(StatusBarContractCodec.encode(badRetries)).message.contains("重试上限"))
        val gate = StatusBarContract(launch = LaunchConfig(gateConcurrency = 2))
        assertTrue(rejected(StatusBarContractCodec.encode(gate)).message.contains("并发闸门恒为 1"))
        val dupOrder = StatusBarContract(launch = LaunchConfig(order = listOf(FeatureMethodOrder(FeatureId.CLOCK, listOf(MethodId.OVERLAY_BAR, MethodId.OVERLAY_BAR)))))
        assertTrue(rejected(StatusBarContractCodec.encode(dupOrder)).message.contains("启动顺序不得重复"))
        val emptyOrder = StatusBarContract(launch = LaunchConfig(order = listOf(FeatureMethodOrder(FeatureId.CLOCK, emptyList()))))
        assertTrue(rejected(StatusBarContractCodec.encode(emptyOrder)).message.contains("启动顺序不得为空"))
        val twice = StatusBarContract(launch = LaunchConfig(order = listOf(FeatureMethodOrder(FeatureId.CLOCK, listOf(MethodId.OVERLAY_BAR)), FeatureMethodOrder(FeatureId.CLOCK, listOf(MethodId.IN_APP_BAR)))))
        assertTrue(rejected(StatusBarContractCodec.encode(twice)).message.contains("只能登记一条"))
    }

    @Test
    fun `手动指定策略下每项已开启功能都须指定方式`() {
        val raw = StatusBarContractCodec.encode(StatusBarContract(launch = LaunchConfig(strategy = LaunchStrategy.MANUAL)))
        assertTrue(rejected(raw).message.contains("手动指定策略下"))
        val fixed = StatusBarContract(
            features = FeatureFlags(barSkin = false),
            launch = LaunchConfig(strategy = LaunchStrategy.MANUAL, manualChoice = listOf(FeatureMethodChoice(FeatureId.NET_SPEED, MethodId.IN_APP_BAR))),
        )
        assertTrue(StatusBarContractCodec.decode(StatusBarContractCodec.encode(fixed)) is ContractDecode.Ok)
    }

    @Test
    fun `导出自描述（默认值显式写出）且显式 null 可回读`() {
        val raw = StatusBarContractCodec.encode(StatusBarContract())
        assertTrue(raw.contains("\"tintHex\":null"))
        assertTrue(raw.contains("\"slot\":\"OVERLAY_SELF_DRAW\""))
        assertTrue(raw.contains("\"schema\":\"abyss-statusbar-v1\""))
        assertTrue(raw.contains("\"version\":\"1.1.0\""))
        assertTrue("第 11 个顶层键自描述", raw.contains("\"overlap\":{") && raw.contains("\"maxOverlayOwners\":1") && raw.contains("\"calibratedZones\":[]"))
    }

    // ── N-SBAR-002：DC-023 v1.1.0 避让节 ───────────────────────────────

    /** 旧版（1.0.x）文档：恰为 10 个旧键、无 overlap。 */
    private fun legacy(block: (JsonObject) -> JsonObject = { it }): String {
        val root = Json.parseToJsonElement(StatusBarContractCodec.encode(StatusBarContract())).jsonObject
        val old = JsonObject(block(JsonObject(root - "overlap")) + ("version" to JsonPrimitive("1.0.0")))
        return Json.encodeToString(JsonObject.serializer(), old)
    }

    private val zoneFingerprint = "a1".repeat(32)

    private fun calibrated(
        zones: List<ZoneSpec> = listOf(
            ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, zoneFingerprint),
            ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint),
        ),
    ) = OverlapConfig(mode = OverlapMode.BLACKLIST, geometryTtlMs = 3_000, calibratedZones = zones)

    private val blacklistHiding = IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST, listOf(SystemIconId.BATTERY))

    @Test
    fun `迁移桥：1_0_x 文档补齐默认避让节并标记 migrated`() {
        val raw = legacy { JsonObject(it + ("features" to JsonObject((it["features"] as JsonObject) + ("clock" to JsonPrimitive(true))))) }
        val result = StatusBarContractCodec.decode(raw)
        assertTrue("应当迁移成功，却被拒：${(result as? ContractDecode.Rejected)?.message}", result is ContractDecode.Ok)
        result as ContractDecode.Ok
        assertTrue(result.migrated)
        assertEquals(OverlapConfig(), result.contract.overlap)
        assertEquals("1.1.0", result.contract.version)
        assertTrue("用户配置原样保留", result.contract.features.clock)
        assertTrue(validateStatusBarContract(result.contract).isEmpty())
        val again = StatusBarContractCodec.decode(StatusBarContractCodec.encode(result.contract)) as ContractDecode.Ok
        assertFalse("回写后的 1.1.0 文档不再算迁移", again.migrated)
        assertEquals(result.contract, again.contract)
    }

    @Test
    fun `迁移桥：避让策略随原图标隐藏模式走，遮罩与黑名单用户升级后不被降级`() {
        fun legacyHiding(mode: IconHidingMode, icons: List<SystemIconId>, hidingOn: Boolean = true): String = legacy { root ->
            val tokens = root["tokens"]!!.jsonObject
            val color = tokens["color"]!!.jsonObject
            JsonObject(
                root +
                    ("features" to JsonObject((root["features"] as JsonObject) + ("iconHiding" to JsonPrimitive(hidingOn)))) +
                    ("iconHiding" to JsonObject(
                        (root["iconHiding"] as JsonObject) +
                            ("mode" to JsonPrimitive(mode.name)) +
                            ("systemIcons" to JsonArray(icons.map { JsonPrimitive(it.name) })),
                    )) +
                    // 遮罩模式要求染色可信（校验项），旧文档里原本就有，这里补上以便合法
                    ("tokens" to JsonObject(tokens + ("color" to JsonObject(color + ("tintHex" to JsonPrimitive("#1B1C20")))))),
            )
        }
        fun migrated(raw: String): OverlapMode {
            val result = StatusBarContractCodec.decode(raw)
            assertTrue("应当迁移成功，却被拒：${(result as? ContractDecode.Rejected)?.message}", result is ContractDecode.Ok)
            return (result as ContractDecode.Ok).contract.overlap.mode
        }
        val battery = listOf(SystemIconId.BATTERY)
        assertEquals(OverlapMode.MASK, migrated(legacyHiding(IconHidingMode.OVERLAY_MASK, battery)))
        assertEquals(OverlapMode.BLACKLIST, migrated(legacyHiding(IconHidingMode.SHIZUKU_BLACKLIST, battery)))
        assertTrue(
            "开了黑名单却没选图标，旧文档本就不合法",
            StatusBarContractCodec.decode(legacyHiding(IconHidingMode.SHIZUKU_BLACKLIST, emptyList())) is ContractDecode.Rejected,
        )
        assertEquals("图标隐藏关着即严格避让", OverlapMode.STRICT_AVOID, migrated(legacyHiding(IconHidingMode.OVERLAY_MASK, battery, hidingOn = false)))
    }

    @Test
    fun `迁移桥不是静默降级：旧文档夹带未知键或缺键照旧拒绝`() {
        val extra = legacy { JsonObject(it + ("effectScope" to JsonPrimitive("x"))) }
        assertTrue(rejected(extra).message.contains("未知字段：effectScope"))
        val missing = legacy { JsonObject(it - "launch") }
        assertTrue(rejected(missing).message.contains("缺少字段：launch"))
        assertFalse((StatusBarContractCodec.decode(StatusBarContractCodec.encode(StatusBarContract())) as ContractDecode.Ok).migrated)
    }

    @Test
    fun `overlap 节的未知子键与坏枚举一律拒绝`() {
        val unknownKey = edit { obj ->
            val overlap = obj["overlap"] as JsonObject
            obj + ("overlap" to JsonObject(overlap + ("zones" to JsonPrimitive("x"))))
        }
        assertEquals("配置字段无法识别（取值或类型不受支持）", rejected(unknownKey).message)
        val badMode = edit { obj ->
            val overlap = obj["overlap"] as JsonObject
            obj + ("overlap" to JsonObject(overlap + ("mode" to JsonPrimitive("FORCE"))))
        }
        assertTrue(rejected(badMode).message.contains("无法识别"))
    }

    @Test
    fun `1_1_0 文档缺 overlap 即拒绝并点名`() {
        val raw = edit { JsonObject(it - "overlap" - "launch") }
        assertEquals("配置缺少字段：launch、overlap", rejected(raw).message)
    }

    @Test
    fun `状态栏覆盖层只能单活`() {
        val two = StatusBarContract(overlap = OverlapConfig(maxOverlayOwners = 2))
        assertTrue(rejected(StatusBarContractCodec.encode(two)).message.contains("只能单活"))
        val zero = StatusBarContract(overlap = OverlapConfig(maxOverlayOwners = 0))
        assertTrue(rejected(StatusBarContractCodec.encode(zero)).message.contains("只能单活"))
    }

    @Test
    fun `几何缓存有效期须在 0 到 10000 毫秒之间`() {
        listOf(-1L, 10_001L).forEach { ttl ->
            val raw = StatusBarContractCodec.encode(StatusBarContract(overlap = OverlapConfig(geometryTtlMs = ttl)))
            assertTrue("$ttl 应被拒", rejected(raw).message.contains("几何缓存有效期"))
        }
        listOf(0L, 10_000L).forEach { ttl ->
            assertTrue(StatusBarContractCodec.decode(StatusBarContractCodec.encode(StatusBarContract(overlap = OverlapConfig(geometryTtlMs = ttl)))) is ContractDecode.Ok)
        }
    }

    @Test
    fun `避让策略与图标隐藏模式必须一致`() {
        fun withOverlap(overlap: OverlapConfig, hiding: IconHidingConfig) =
            StatusBarContractCodec.encode(StatusBarContract(overlap = overlap, iconHiding = hiding))
        val maskMismatch = withOverlap(OverlapConfig(mode = OverlapMode.MASK), IconHidingConfig(IconHidingMode.NONE))
        assertTrue(rejected(maskMismatch).message.contains("选了遮罩"))
        val listMismatch = StatusBarContractCodec.encode(
            StatusBarContract(
                overlap = OverlapConfig(mode = OverlapMode.BLACKLIST),
                iconHiding = IconHidingConfig(IconHidingMode.OVERLAY_MASK, listOf(SystemIconId.BATTERY)),
                tokens = ThemeTokens(color = ColorTokens(tintHex = "#1B1C20")),
            ),
        )
        assertTrue(rejected(listMismatch).message.contains("选了黑名单"))
        val emptyIcons = withOverlap(OverlapConfig(mode = OverlapMode.BLACKLIST), IconHidingConfig(IconHidingMode.SHIZUKU_BLACKLIST))
        assertTrue(rejected(emptyIcons).message.contains("未选择要隐藏的系统图标"))
    }

    @Test
    fun `校准区：非法种类、越界逆序、坏指纹逐条被拒`() {
        fun withZone(vararg zones: ZoneSpec) =
            StatusBarContractCodec.encode(StatusBarContract(overlap = OverlapConfig(calibratedZones = zones.toList())))
        val cases = listOf(
            "种类须为" to withZone(ZoneSpec(ZoneKind.CENTER_CUTOUT, 160, 200, zoneFingerprint), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint)),
            "起止区间" to withZone(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, -1, 70, zoneFingerprint), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint)),
            "起止区间" to withZone(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, zoneFingerprint), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, TokenBounds.CALIBRATED_ZONE_MAX_DP, TokenBounds.CALIBRATED_ZONE_MAX_DP + 1, zoneFingerprint)),
            "起止区间" to withZone(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 70, 70, zoneFingerprint), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint)),
            "64 位十六进制" to withZone(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, "fp"), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint)),
        )
        cases.forEach { (label, raw) ->
            assertTrue("$label 应被拒：$raw", rejected(raw).message.contains(label))
        }
        val overlapZones = withZone(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 150, zoneFingerprint), ZoneSpec(ZoneKind.CENTER_CLOCK, 100, 160, zoneFingerprint), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint))
        assertTrue(rejected(overlapZones).message.contains("不得互相重叠"))
        val adjacent = withZone(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 150, zoneFingerprint), ZoneSpec(ZoneKind.CENTER_CLOCK, 150, 160, zoneFingerprint), ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, 290, 360, zoneFingerprint))
        assertTrue("相接不算重叠", StatusBarContractCodec.decode(adjacent) is ContractDecode.Ok)
    }

    @Test
    fun `校准须左右两侧齐全`() {
        val raw = StatusBarContractCodec.encode(StatusBarContract(overlap = OverlapConfig(calibratedZones = listOf(ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, 70, zoneFingerprint)))))
        assertTrue(rejected(raw).message.contains("须同时框选左侧区与右侧区"))
        assertEquals(4096, TokenBounds.CALIBRATED_ZONE_MAX_DP)
    }

    @Test
    fun `写契约时比对几何指纹：校准区对不上即拒，不传指纹只做结构校验`() {
        val contract = StatusBarContract(overlap = calibrated(), iconHiding = blacklistHiding)
        assertTrue(validateStatusBarContract(contract, zoneFingerprint).isEmpty())
        val stale = validateStatusBarContract(contract, "ff".repeat(32))
        assertEquals(1, stale.size)
        assertEquals("校准区与当前显示几何不匹配，请重新校准", stale.single().message)
        assertTrue(validateStatusBarContract(StatusBarContract(), "ff".repeat(32)).isEmpty())
    }

    @Test
    fun `1_1_0 契约带避让节往返无损且合法`() {
        val contract = StatusBarContract(overlap = calibrated(), iconHiding = blacklistHiding)
        assertTrue(validateStatusBarContract(contract).isEmpty())
        assertEquals(contract, ok(StatusBarContractCodec.encode(contract)))
        assertEquals(OverlapMode.BLACKLIST, contract.overlap.mode)
        assertEquals(1, STATUS_BAR_CONTRACT_MAJOR)
        assertEquals("1.1.0", StatusBarContract().version)
    }

    @Test
    fun `文档体量超限被拒`() {
        val huge = "{\"schema\":\"abyss-statusbar-v1\",\"version\":\"1.0.0\",\"preset\":\"ABYSS_NATIVE\",\"x\":\"" + "a".repeat(StatusBarContractCodec.MAX_DOCUMENT_CHARS) + "\"}"
        assertTrue(rejected(huge).message.contains("配置文件过大"))
    }

    @Test
    fun `功能开关映射到功能 id`() {
        val all = FeatureFlags(
            netSpeed = true, battery = true, lyrics = true, abyssIcon = true, barSkin = true,
            clock = true, calendar = true, metrics = true, customText = true, iconHiding = true,
        )
        assertEquals(FeatureId.entries.toSet(), all.enabled())
        assertEquals(FeatureId.NET_SPEED, FeatureFlags().with(FeatureId.BAR_SKIN, false).enabled().single())
        assertEquals(FeatureFlags(), FeatureFlags(barSkin = false).with(FeatureId.BAR_SKIN, true))
    }
}

/** 启动方式注册表单一事实源的不变量（FR-LCH-001 / FR-LCH-008）。 */
class LaunchRegistryTest {

    @Test
    fun `方式 id 全局唯一且每项功能登记不小于 3 种`() {
        assertEquals(LaunchRegistry.methods.size, LaunchRegistry.methods.map { it.id }.toSet().size)
        FeatureId.entries.forEach { feature ->
            assertTrue("${feature.name} 登记不足", LaunchRegistry.displaysOf(feature).size >= LaunchRegistry.MIN_METHODS_PER_FEATURE)
            assertTrue("${feature.name} 无已接线显示面", LaunchRegistry.wiredCount(feature) >= 1)
        }
    }

    @Test
    fun `已接线显示面数量逐功能钉死（规格表如实登记）`() {
        val expected = mapOf(
            FeatureId.NET_SPEED to 4, FeatureId.BATTERY to 4, FeatureId.LYRICS to 4, FeatureId.ABYSS_ICON to 4,
            FeatureId.BAR_SKIN to 4,
            // 时钟 / 监控 / 自定义文字多一种：磁贴副标题承载（Android 10+）
            FeatureId.CLOCK to 5, FeatureId.CALENDAR to 4, FeatureId.METRICS to 5,
            FeatureId.CUSTOM_TEXT to 5,
            // 图标隐藏：系统图标黑名单（实验）+ 覆盖层遮罩；设备所有者通道登记未接线
            FeatureId.ICON_HIDING to 2,
        )
        expected.forEach { (feature, count) -> assertEquals(feature.name, count, LaunchRegistry.wiredCount(feature)) }
    }

    @Test
    fun `登记未接线的方式如实标注且集合固定`() {
        val unwired = LaunchRegistry.methods.filter { !it.wired }.map { it.id }.toSet()
        assertEquals(
            setOf(
                MethodId.DEEP_LINK, MethodId.PINNED_SHORTCUT, MethodId.SHIZUKU_APPOPS_OVERLAY,
                MethodId.SHIZUKU_NETSTATS, MethodId.DEVICE_OWNER_HIDE_BAR, MethodId.WORKMANAGER_REFRESH,
            ),
            unwired,
        )
        assertEquals(ProbeReasons.NOT_WIRED, "本批次未接线（规划中）")
    }

    @Test
    fun `除图标隐藏外每项功能都有零权限可达的显示面`() {
        FeatureId.entries.filter { it != FeatureId.ICON_HIDING }.forEach { feature ->
            assertTrue(
                "${feature.name} 没有零权限显示面",
                LaunchRegistry.methodsFor(LaunchRegistry.displaysOf(feature)).any { it.wired && it.required.isEmpty() && !it.experimental },
            )
        }
    }

    @Test
    fun `生效范围必须声明失效条件与可见对象（fail-closed）`() {
        LaunchRegistry.methods.forEach { method ->
            assertTrue(method.id.name, method.scope.invalidatedBy.isNotEmpty())
            assertTrue(method.id.name, method.scope.visibleTo.isNotEmpty())
            assertTrue(method.id.name, method.scope.honestLabel.isNotBlank())
        }
        // 覆盖层 / 通知 / 小组件 / 磁贴的诚实标注一律声明「非系统状态栏修改」
        listOf(MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR, MethodId.LAUNCHER_WIDGET, MethodId.QS_TILE).forEach {
            assertTrue(it.name, LaunchRegistry.method(it).scope.honestLabel.contains("非系统状态栏修改"))
        }
        assertFails<IllegalArgumentException> { LaunchScope("x", listOf("y"), emptySet(), false, "z") }
        assertFails<IllegalArgumentException> { LaunchScope("x", emptyList(), setOf("a"), false, "z") }
        assertFails<IllegalArgumentException> { LaunchScope("x", listOf("y"), setOf("a"), false, " ") }
    }

    @Test
    fun `零无障碍依赖且实验性方式显式标注（N-ACC-001 SEC-010）`() {
        LaunchRegistry.methods.forEach { assertFalse(it.id.name, Capability.ACCESSIBILITY in it.required) }
        assertEquals(
            setOf(MethodId.SHIZUKU_ICON_BLACKLIST, MethodId.DEVICE_OWNER_HIDE_BAR),
            LaunchRegistry.methods.filter { it.experimental }.map { it.id }.toSet(),
        )
        assertEquals(setOf(Capability.SHIZUKU_SHELL), LaunchRegistry.method(MethodId.SHIZUKU_ICON_BLACKLIST).required)
    }

    @Test
    fun `媒体会话依赖通知访问的探测口径（ADR-021 D-3 事实纠错）`() {
        val session = LaunchRegistry.method(MethodId.MEDIA_SESSION)
        assertEquals(ProbeKind.LISTENER_ENABLED, session.probe)
        assertEquals(ProbeReasons.text(ProbeKind.LISTENER_ENABLED), "未授予通知访问（歌词需读取媒体会话）")
        assertEquals(listOf(listOf(MethodId.MEDIA_SESSION)), LaunchRegistry.dataOf(FeatureId.LYRICS))
    }
}

private inline fun <reified T : Throwable> assertFails(block: () -> Unit) {
    try {
        block()
        fail("应当抛出 ${T::class.simpleName}")
    } catch (e: Throwable) {
        assertTrue("异常类型不符：$e", e is T)
    }
}
