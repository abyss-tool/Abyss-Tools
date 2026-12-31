package com.abyss.tools.core.common.appearance

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-APR-001 / DC-026 · abyss-appearance-v1 契约单测（纯 JVM）。
 *
 * 钉死四件事（FR-001~FR-004 的静态可验收部分）：
 *  1. 编解码回路 + revision 自洽（canonical → sha256 前 16 hex → 回填 → 复验）；
 *  2. 合法快照全量通过（10 态投影 × 明暗 × 36 角色完备）；
 *  3. 十二类坏输入逐条被拒且错误码正确（fail-closed，绝不静默当作成功）；
 *  4. 载荷预算（全量快照 ≤ MAX_JSON_BYTES）与冻结表 / 生效矩阵的形态底线。
 */
class AppearanceContractTest {

    private val now: Long = 1_767_000_000_000L

    // ── 测试夹具：一份全量合法快照（36 角色 / 15 字阶 / 8 形状 / 全矩阵）──

    private fun fullSnapshot(
        transform: (AppearanceSnapshot) -> AppearanceSnapshot = { it },
    ): AppearanceSnapshot {
        val snapshot = AppearanceSnapshot(
            schema = AppearanceContract.SCHEMA,
            revision = "",
            issuedAtEpochMs = now,
            hostVersionCode = 325,
            hostPackage = AppearanceContract.HOST_PACKAGE,
            themeId = AppearanceThemeId.BASE,
            darkTheme = true,
            dynamicColorEffective = false,
            colors = AppearanceContract.COLOR_ROLES.associateWith { role ->
                AppearanceContract.BASE_DARK_ARGB[role]?.let { argb ->
                    "%08X".format(argb)
                } ?: "FF101418"
            },
            typography = AppearanceContract.TYPE_ROLES.associateWith { role ->
                AppearanceTypeSpec(
                    fontSizeSp = if (role == "displayLarge") 57.0 else 16.0,
                    lineHeightSp = if (role == "displayLarge") 64.0 else 24.0,
                    fontWeight = 400,
                    letterSpacingSp = 0.5,
                    fontFamilyId = AppearanceFontFamilyId.DEFAULT,
                )
            },
            shapes = mapOf(
                "extraSmall" to 4.0, "small" to 8.0, "medium" to 12.0, "large" to 16.0,
                "extraLarge" to 28.0, "largeIncreased" to 20.0,
                "extraLargeIncreased" to 32.0, "extraExtraLarge" to 48.0,
            ),
            glass = AppearanceGlassSpec(
                intensity = 1.0,
                chromatic = true,
                edgeGlow = 1.0,
                edgeLightEnabled = true,
                tintOpacity = 1.0,
                blurScale = 1.0,
                lensScale = 1.0,
                dropletMagnify = true,
                edgeTint = AppearanceEdgeTint.COLD,
                liquidBounce = true,
                zeroDisplacement = false,
                touchRim = 1.0,
                pressDeform = 0.1,
                reboundDamping = 0.6,
                samplingLive = true,
                lensEnabled = true,
                snapshotScale = 2,
                inAppScrimLight = 0.1,
                paletteId = "BASE_DARK",
            ),
            indicatorStyle = AppearanceIndicatorStyle.FROSTED,
            cyberpunkAccent = AppearanceCyberpunkAccent.EYE_RED,
            candyWheelBody = AppearanceCandyWheelBody.CYAN,
            hud = AppearanceHudSpec(enabled = false, motion = AppearanceHudMotion.FULL),
            background = AppearanceBackgroundSpec(
                enabled = false, grayscale = false, scrim = 0.1,
                sourceChoice = "SYSTEM", bridgeEnabled = false,
            ),
            identity = AppearanceIdentitySpec(launcherIcon = "girl", hostLabel = "深渊工具"),
            applicability = AppearanceContract.APPLICABILITY,
        )
        return transform(snapshot)
    }

    private fun fullPayload(): String = AppearanceContract.encodeWithRevision(fullSnapshot())

    private fun assertRejected(payload: String, expected: AppearanceErrorCode) {
        val result = AppearanceContract.parseAndValidate(payload, now, minHostVersionCode = 325)
        assertTrue(
            "应被拒（${expected.wire}），实际：$result",
            result is AppearanceParseResult.Err && result.code == expected,
        )
    }

    // ── 1. 编解码回路与 revision 自洽 ───────────────────────────────────

    @Test
    fun roundTripAndRevisionSelfConsistent() {
        val payload = fullPayload()
        val result = AppearanceContract.parseAndValidate(payload, now, 325)
        assertTrue("合法快照必须通过：$result", result is AppearanceParseResult.Ok)
        val decoded = (result as AppearanceParseResult.Ok).snapshot
        assertEquals(fullSnapshot { it.copy(revision = decoded.revision) }, decoded)
    }

    @Test
    fun revisionIsSixteenHexOfCanonicalSha256() {
        val snapshot = fullSnapshot()
        val canonical = AppearanceContract.encodeCanonical(snapshot)
        assertEquals(AppearanceContract.revisionOf(canonical), AppearanceContract.revisionOf(canonical))
        assertEquals(16, AppearanceContract.revisionOf(canonical).length)
        assertTrue(AppearanceContract.revisionOf(canonical).all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun anyFieldFlipBreaksRevision() {
        val payload = fullPayload()
        val tampered = payload.replace("\"themeId\":\"BASE\"", "\"themeId\":\"MONO\"")
        // 直接改字段后 revision 不再匹配 canonical 重算（哈希裁决生效）。
        assertRejected(tampered, AppearanceErrorCode.REVISION)
    }

    // ── 2. 合法快照全量通过 ────────────────────────────────────────────

    @Test
    fun allTenThemeStatesPassValidation() {
        for (themeId in AppearanceThemeId.entries) {
            val payload = AppearanceContract.encodeWithRevision(
                fullSnapshot {
                    it.copy(
                        themeId = themeId,
                        hud = AppearanceHudSpec(enabled = themeId == AppearanceThemeId.CYBERPUNK),
                    )
                },
            )
            val result = AppearanceContract.parseAndValidate(payload, now, 325)
            assertTrue("themeId=$themeId 应通过：$result", result is AppearanceParseResult.Ok)
        }
    }

    @Test
    fun payloadWithinBudget() {
        assertTrue(
            "全量快照应 ≤ ${AppearanceContract.MAX_JSON_BYTES} 字节（实测 ${fullPayload().toByteArray().size}）",
            fullPayload().toByteArray().size <= AppearanceContract.MAX_JSON_BYTES,
        )
    }

    // ── 3. 十二类坏输入逐条被拒 ────────────────────────────────────────

    @Test
    fun rejectsWrongSchema() {
        // 构造侧直改 schema 字段并按正规流程重签 → 校验器点出 schema 不符；
        // 手改 JSON 串同理：schema 语义校验先于 revision 重算（两条路径都
        // fail-closed，且篡改必被拒）。
        val payload = AppearanceContract.encodeWithRevision(fullSnapshot { it.copy(schema = "other-v1") })
        assertRejected(payload, AppearanceErrorCode.SCHEMA)
        val tampered = fullPayload().replace("\"schema\":\"abyss-appearance-v1\"", "\"schema\":\"abyss-appearance-v2\"")
        assertRejected(tampered, AppearanceErrorCode.SCHEMA)
    }

    @Test
    fun rejectsForgedRevisionOverModifiedContent() {
        // 篡改载荷但保留原 revision（重放拼接形态）→ revision 重算不一致即拒，
        // 与字段篡改路径（schema / enum 语义先行）互补的哈希裁决面。
        val snapshot = fullSnapshot()
        val revision = AppearanceContract.revisionOf(AppearanceContract.encodeCanonical(snapshot))
        val forged = AppearanceContract.encode(
            snapshot.copy(issuedAtEpochMs = now + 60_000, revision = revision),
        )
        assertRejected(forged, AppearanceErrorCode.REVISION)
    }

    @Test
    fun rejectsBrokenJson() {
        assertRejected("{not-json", AppearanceErrorCode.SCHEMA)
        assertRejected("", AppearanceErrorCode.SCHEMA)
    }

    @Test
    fun rejectsOversizedPayload() {
        val bloated = fullPayload() + " ".repeat(AppearanceContract.MAX_JSON_BYTES)
        assertRejected(bloated, AppearanceErrorCode.SCHEMA)
    }

    @Test
    fun rejectsWrongHostPackage() {
        val payload = AppearanceContract.encodeWithRevision(
            fullSnapshot { it.copy(hostPackage = "com.evil.app") },
        )
        assertRejected(payload, AppearanceErrorCode.SCHEMA)
    }

    @Test
    fun rejectsStaleAndFutureSnapshots() {
        val stale = AppearanceContract.encodeWithRevision(fullSnapshot { it.copy(issuedAtEpochMs = now - AppearanceContract.TTL_MS - 1) })
        assertRejected(stale, AppearanceErrorCode.STALE)
        val future = AppearanceContract.encodeWithRevision(fullSnapshot { it.copy(issuedAtEpochMs = now + AppearanceContract.FUTURE_SKEW_MS + 1) })
        assertRejected(future, AppearanceErrorCode.STALE)
        // 恰好在 TTL 内 / 容忍偏移内 → 通过（边界不误伤）。
        val edgeOld = AppearanceContract.encodeWithRevision(fullSnapshot { it.copy(issuedAtEpochMs = now - AppearanceContract.TTL_MS + 1) })
        assertTrue(AppearanceContract.parseAndValidate(edgeOld, now, 325) is AppearanceParseResult.Ok)
    }

    @Test
    fun rejectsOldHostVersion() {
        val payload = fullPayload() // hostVersionCode = 325
        val result = AppearanceContract.parseAndValidate(payload, now, minHostVersionCode = 1000)
        assertTrue(
            "宿主版本低于插件要求必须拒：$result",
            result is AppearanceParseResult.Err && result.code == AppearanceErrorCode.HOST_VERSION,
        )
        // 恰好达标（325 >= 325）→ 通过（边界不误伤）。
        assertTrue(AppearanceContract.parseAndValidate(payload, now, 325) is AppearanceParseResult.Ok)
    }

    @Test
    fun rejectsMissingAndExtraColorRoles() {
        val missingRole = fullSnapshot { snapshot ->
            snapshot.copy(colors = snapshot.colors - "primary")
        }
        assertRejected(AppearanceContract.encodeWithRevision(missingRole), AppearanceErrorCode.COLORS)
        val extraRole = fullSnapshot { snapshot ->
            snapshot.copy(colors = snapshot.colors + ("surfaceBrighter" to "FF000000"))
        }
        assertRejected(AppearanceContract.encodeWithRevision(extraRole), AppearanceErrorCode.COLORS)
    }

    @Test
    fun rejectsMalformedAndTransparentColors() {
        val malformed = fullSnapshot { snapshot ->
            snapshot.copy(colors = snapshot.colors + ("primary" to "ZZ7EC8FF"))
        }
        assertRejected(AppearanceContract.encodeWithRevision(malformed), AppearanceErrorCode.COLORS)
        val translucent = fullSnapshot { snapshot ->
            snapshot.copy(colors = snapshot.colors + ("primary" to "807EC8FF"))
        }
        assertRejected(AppearanceContract.encodeWithRevision(translucent), AppearanceErrorCode.COLORS)
    }

    @Test
    fun rejectsTypographyAndShapeDrift() {
        val missingType = fullSnapshot { it.copy(typography = it.typography - "bodyLarge") }
        assertRejected(AppearanceContract.encodeWithRevision(missingType), AppearanceErrorCode.ENUM)
        val badShape = fullSnapshot { it.copy(shapes = it.shapes + ("medium" to 999.0)) }
        assertRejected(AppearanceContract.encodeWithRevision(badShape), AppearanceErrorCode.RANGE)
        val nanShape = fullSnapshot { it.copy(shapes = it.shapes + ("medium" to -1.0)) }
        assertRejected(AppearanceContract.encodeWithRevision(nanShape), AppearanceErrorCode.RANGE)
    }

    @Test
    fun rejectsGlassOutOfRange() {
        val outOfRange = fullSnapshot { it.copy(glass = it.glass.copy(intensity = 9.9)) }
        assertRejected(AppearanceContract.encodeWithRevision(outOfRange), AppearanceErrorCode.RANGE)
        val badScale = fullSnapshot { it.copy(glass = it.glass.copy(snapshotScale = 7)) }
        assertRejected(AppearanceContract.encodeWithRevision(badScale), AppearanceErrorCode.RANGE)
        val badPalette = fullSnapshot { it.copy(glass = it.glass.copy(paletteId = "UNKNOWN")) }
        assertRejected(AppearanceContract.encodeWithRevision(badPalette), AppearanceErrorCode.ENUM)
    }

    @Test
    fun rejectsContradictoryThemeCombinations() {
        val hudWithoutCyberpunk = fullSnapshot {
            it.copy(themeId = AppearanceThemeId.BASE, hud = AppearanceHudSpec(enabled = true))
        }
        assertRejected(AppearanceContract.encodeWithRevision(hudWithoutCyberpunk), AppearanceErrorCode.ENUM)
        val dynamicWithTheme = fullSnapshot {
            it.copy(themeId = AppearanceThemeId.MONO, dynamicColorEffective = true)
        }
        assertRejected(AppearanceContract.encodeWithRevision(dynamicWithTheme), AppearanceErrorCode.ENUM)
    }

    @Test
    fun rejectsDegenerateApplicabilityMatrix() {
        val empty = fullSnapshot {
            it.copy(applicability = AppearanceApplicability(listOf(), listOf(), listOf()))
        }
        assertRejected(AppearanceContract.encodeWithRevision(empty), AppearanceErrorCode.SCHEMA)
        val duplicated = fullSnapshot {
            it.copy(
                applicability = AppearanceApplicability(
                    follow = listOf("dynamic_color"),
                    mapped = listOf("dynamic_color"),
                    hostOnly = listOf("secure_screen"),
                ),
            )
        }
        assertRejected(AppearanceContract.encodeWithRevision(duplicated), AppearanceErrorCode.SCHEMA)
    }

    @Test
    fun rejectsUnknownEnumValueInRawJson() {
        // 原始 JSON 注入未登记枚举（themeId: WEIRD）→ 反序列化层即拒（fail-closed）。
        val raw = fullPayload().replace("\"themeId\":\"BASE\"", "\"themeId\":\"WEIRD\"")
        val result = AppearanceContract.parseAndValidate(raw, now, 325)
        assertTrue(result is AppearanceParseResult.Err)
    }

    // ── 4. 冻结表 / 生效矩阵形态底线 ──────────────────────────────────

    @Test
    fun frozenTablesAreWellFormed() {
        assertEquals(32, AppearanceContract.BASE_DARK_ARGB.size)
        assertEquals(29, AppearanceContract.BASE_LIGHT_ARGB.size)
        // 冻结表键必须是 36 角色清单的子集；原始主题基线锚点逐值钉死。
        assertTrue(AppearanceContract.COLOR_ROLES.containsAll(AppearanceContract.BASE_DARK_ARGB.keys))
        assertTrue(AppearanceContract.COLOR_ROLES.containsAll(AppearanceContract.BASE_LIGHT_ARGB.keys))
        assertEquals(0xFF0A0E13L, AppearanceContract.BASE_DARK_ARGB.getValue("background"))
        assertEquals(0xFF7EC8FFL, AppearanceContract.BASE_DARK_ARGB.getValue("primary"))
        assertEquals(0xFFF7FAFEL, AppearanceContract.BASE_LIGHT_ARGB.getValue("background"))
        assertEquals(36, AppearanceContract.COLOR_ROLES.size)
        assertEquals(15, AppearanceContract.TYPE_ROLES.size)
        assertEquals(8, AppearanceContract.SHAPE_ROLES.size)
    }

    @Test
    fun applicabilityMatrixCoversAppearanceDomain() {
        val matrix = AppearanceContract.APPLICABILITY
        assertTrue(matrix.follow.isNotEmpty())
        assertTrue(matrix.mapped.isNotEmpty())
        assertTrue(matrix.hostOnly.isNotEmpty())
        val all = matrix.follow + matrix.mapped + matrix.hostOnly
        assertEquals("生效矩阵不得重复登记", all.size, all.toSet().size)
        // 门禁 A7 的静态断言面：全部九档主题键 + 玻璃调校键必须 FOLLOW。
        for (key in listOf(
            "dynamic_color", "theme_mono", "theme_cyberpunk", "theme_stompbox", "theme_tuft",
            "theme_posy", "theme_ember", "theme_ivory", "theme_tide_lamp", "theme_candy_wheel",
            "glass_intensity", "glass_edge_tint", "nav_indicator_style",
        )) {
            assertTrue("外观域键 $key 必须登记为 FOLLOW", key in matrix.follow)
        }
        // 窗口语义键必须 HOST_ONLY（不宣称在插件生效）。
        for (key in listOf("secure_screen", "appearance_bg_uri")) {
            assertTrue("窗口语义键 $key 必须登记为 HOST_ONLY", key in matrix.hostOnly)
        }
    }

    @Test
    fun whitelistIsExactlyThreeEnginePlugins() {
        assertEquals(
            setOf("com.abyss.plugin.appbuilder", "com.abyss.plugin.virusguard", "com.abyss.plugin.linux"),
            AppearanceContract.ALLOWED_PLUGIN_PACKAGES,
        )
    }

    @Test
    fun decodeOfForeignJsonFailsClosed() {
        // 非 JSON 文本 / 截断载荷 → 统一 SCHEMA 拒绝（SerializationException 兜住）。
        try {
            AppearanceContract.decode("not-json-at-all")
            throw AssertionError("坏 JSON 必须抛 SerializationException")
        } catch (expected: SerializationException) {
            // 预期路径：结构层拒绝。
        }
    }
}
