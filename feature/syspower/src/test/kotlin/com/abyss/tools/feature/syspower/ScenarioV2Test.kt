package com.abyss.tools.feature.syspower

import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.RollbackRegistry
import com.abyss.tools.core.shell.SessionLogHub
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 场景引擎 v2 单测（N-SCN-002，纯 JVM；AC-001 ~ AC-010 的自动化部分）。
 *
 * 覆盖：契约校验矩阵 / 迁移桥 / 导出信封与存储 / 合并与预览（零网关）/
 * 逐字段读回断言与回滚 / 会话覆写与还原 / 自动套用编排内核 / 能力探测。
 */
class ScenarioV2Test {

    @After
    fun tearDown() {
        SessionLogHub.log = null
        RollbackRegistry.resetForTest()
    }

    private fun fastRunner() = ActionRunner(verifyDelaysMs = listOf(1L, 1L))

    private val uidOf: (String) -> Int? = { pkg ->
        mapOf(
            "com.example.game" to 10123,
            "com.example.chat" to 10456,
            "com.example.reader" to 10789,
        )[pkg]
    }

    private fun fixtureProfiles(): List<ScenarioProfileV2> {
        val raw = javaClass.getResource("/scenario/scenario-profiles-v2.json")!!.readText(Charsets.UTF_8)
        return Json { ignoreUnknownKeys = false }.decodeFromString(ProfilesFixture.serializer(), raw).profiles
    }

    @Serializable
    private data class ProfilesFixture(val profiles: List<ScenarioProfileV2> = emptyList())

    private fun gameEntry(profile: ScenarioProfileV2) = profile.perApp.first { it.pkg == "com.example.game" }

    // ── 契约校验（FR-001 / FR-008 / AC-006）────────────────────────────

    @Test
    fun `夹具五档全部合规且内置三档与代码逐字段一致（DC-010 镜像）`() {
        val profiles = fixtureProfiles()
        assertEquals(5, profiles.size)
        profiles.forEach { p ->
            assertNull("夹具档位应合规：${p.id}", ScenarioValidationV2.validate(p))
        }
        ScenarioTemplatesV2.BUILT_INS.forEach { builtIn ->
            assertEquals("夹具与内置档位漂移：${builtIn.id}", builtIn, profiles.first { it.id == builtIn.id })
        }
        // 夹具纪律：≥2 自定义档、≥3 条 perApp（含会话覆写与 inherit 仅触发器两种形态）
        assertTrue(profiles.count { it.id !in ScenarioTemplatesV2.BUILT_INS.map { b -> b.id } } >= 2)
        val custom = profiles.first { it.id == "game-custom" }
        assertEquals(3, custom.perApp.size)
        assertTrue(ScenarioValidationV2.hasSessionOverride(gameEntry(custom)))
        assertTrue(custom.perApp.first { it.pkg == "com.example.chat" }.inherit)
    }

    @Test
    fun `校验矩阵逐项拒收并给人话`() {
        val base = fixtureProfiles().first { it.id == "game-custom" }
        fun reason(mutate: (ScenarioProfileV2) -> ScenarioProfileV2): String? =
            ScenarioValidationV2.validate(mutate(base))

        assertTrue(reason { it.copy(schema = "abyss-scenario-v1") }!!.contains("schema"))
        assertTrue(reason { it.copy(id = "../x") }!!.contains("id"))
        assertTrue(reason { it.copy(version = "1.0") }!!.contains("SemVer"))
        assertTrue(reason { it.copy(title = "bad;title") }!!.contains("元字符"))
        assertTrue(reason { it.copy(title = "x".repeat(25)) }!!.contains("超长"))
        assertTrue(
            reason { it.copy(display = it.display.copy(refreshRate = ScenarioRefreshRateV2.range(144, 120))) }!!
                .contains("minHz <= peakHz"),
        )
        assertTrue(reason { it.copy(display = it.display.copy(refreshRate = ScenarioRefreshRateV2.fixed(300))) }!!.contains("取值域"))
        assertTrue(
            reason { it.copy(display = it.display.copy(refreshRate = ScenarioRefreshRateV2(mode = "auto", peakHz = 120))) }!!
                .contains("auto"),
        )
        assertTrue(reason { it.copy(display = it.display.copy(density = 700)) }!!.contains("density"))
        assertTrue(reason { it.copy(display = it.display.copy(resolution = "200x1080")) }!!.contains("resolution"))
        assertTrue(reason { it.copy(display = it.display.copy(resolution = "1080x")) }!!.contains("resolution"))
        assertTrue(reason { it.copy(display = it.display.copy(animationScale = 0.3f)) }!!.contains("animationScale"))
        assertTrue(
            reason { it.copy(display = it.display.copy(brightness = ScenarioBrightness.Manual(300))) }!!.contains("brightness"),
        )
        assertTrue(reason { it.copy(quality = it.quality.copy(preset = "ultra")) }!!.contains("preset"))
        assertTrue(reason { it.copy(quality = it.quality.copy(gameMode = "performance")) }!!.contains("PER_APP_NATIVE"))
        assertTrue(reason { it.copy(memory = it.memory.copy(cacheProcesses = "8")) }!!.contains("cacheProcesses"))
        assertTrue(reason { it.copy(memory = it.memory.copy(residency = "always")) }!!.contains("residency"))
        assertTrue(reason { it.copy(memory = it.memory.copy(reclaim = true)) }!!.contains("reclaim"))
        assertTrue(reason { it.copy(scheduler = it.scheduler.copy(background = it.scheduler.background.copy(appOps = "allow"))) }!!.contains("PER_APP_NATIVE"))
        assertTrue(reason { it.copy(effectScope = it.effectScope.copy(invalidatedBy = emptyList())) }!!.contains("invalidatedBy"))
        assertTrue(reason { it.copy(effectScope = it.effectScope.copy(invalidatedBy = listOf("NEVER"))) }!!.contains("未登记"))
        assertTrue(reason { it.copy(triggers = listOf(ScenarioTriggerV2("SHAKE", "x"))) }!!.contains("触发器类型"))
        assertTrue(reason { it.copy(triggers = listOf(ScenarioTriggerV2("FOREGROUND_PACKAGE", "com.*"))) }!!.contains("精确包名"))
        assertTrue(reason { it.copy(triggers = listOf(ScenarioTriggerV2("TIME", "12:00", 3601))) }!!.contains("cooldownSec"))
        // perApp 规则
        fun entry(mutate: (ScenarioPerAppV2) -> ScenarioPerAppV2): String? = reason { p ->
            p.copy(perApp = p.perApp.map { if (it.pkg == "com.example.game") mutate(it) else it })
        }
        assertTrue(entry { it.copy(pkg = "com.*") }!!.contains("包名形态非法"))
        assertTrue(entry { it.copy(display = it.display.copy(animationScale = 1f)) }!!.contains("GLOBAL_ONLY"))
        assertTrue(entry { it.copy(display = it.display.copy(brightness = ScenarioBrightness.Auto)) }!!.contains("GLOBAL_ONLY"))
        assertTrue(entry { it.copy(memory = it.memory.copy(cacheProcesses = "32")) }!!.contains("GLOBAL_ONLY"))
        assertTrue(entry { it.copy(quality = it.quality.copy(preset = "sharp")) }!!.contains("preset"))
        assertTrue(entry { it.copy(scheduler = it.scheduler.copy(background = it.scheduler.background.copy(netPolicy = "explicitAllow"))) }!!
            .contains("explicitAllow"))
        assertTrue(entry { it.copy(triggers = listOf(ScenarioTriggerV2("FOREGROUND_PACKAGE", "com.example.chat"))) }!!.contains("必须等于"))
        assertTrue(entry { it.copy(inherit = true) }!!.contains("inherit=true"))
        assertTrue(reason { it.copy(perApp = it.perApp + it.perApp.first()) }!!.contains("包名重复"))
        val many = (1..(ScenarioContractV2.PER_APP_LIMIT + 1)).map { n ->
            ScenarioPerAppV2(pkg = "com.example.app$n", scheduler = ScenarioSchedulerV2(ScenarioBackgroundV2(appOps = "allow")))
        }
        assertTrue(reason { it.copy(perApp = many) }!!.contains("上限"))
    }

    @Test
    fun `未知键与弃用别名一律拒收并给人话提示`() {
        val raw = ScenarioParsersV2.encodeProfile(ScenarioTemplatesV2.daily())
        val unknown = raw.trimEnd('}') + ", \"deviceConfigCache\": \"32\"}"
        val error = ScenarioParsersV2.parseProfile(unknown).exceptionOrNull()
        assertNotNull(error)
        assertTrue(error!!.message!!.contains("deviceConfigCache"))

        val other = raw.trimEnd('}') + ", \"foo\": 1}"
        assertTrue(ScenarioParsersV2.parseProfile(other).isFailure)
        // 坏 JSON / 缺必填字段
        assertTrue(ScenarioParsersV2.parseProfile("{broken").isFailure)
        assertTrue(ScenarioParsersV2.parseProfile("""{"schema":"abyss-scenario-v2"}""").isFailure)
        // 亮度形态：auto 或整数，其余拒收
        assertTrue(ScenarioParsersV2.parseProfile("""{"id":"x","version":"1.0.0","display":{"brightness":"bright"}}""").isFailure)
        assertEquals(
            ScenarioBrightness.Manual(128),
            ScenarioParsersV2.parseProfile("""{"id":"x","version":"1.0.0","display":{"brightness":128}}""").getOrThrow().display.brightness,
        )
    }

    @Test
    fun `作用域矩阵与字段表同源`() {
        assertEquals(ScenarioScope.GLOBAL_OVERRIDABLE, ScenarioFieldV2.REFRESH_RATE.scope)
        assertEquals(ScenarioScope.GLOBAL_OVERRIDABLE, ScenarioFieldV2.RESOLUTION.scope)
        assertEquals(ScenarioScope.GLOBAL_OVERRIDABLE, ScenarioFieldV2.DENSITY.scope)
        assertEquals(ScenarioScope.GLOBAL_ONLY, ScenarioFieldV2.ANIMATION_SCALE.scope)
        assertEquals(ScenarioScope.GLOBAL_ONLY, ScenarioFieldV2.BRIGHTNESS.scope)
        assertEquals(ScenarioScope.GLOBAL_ONLY, ScenarioFieldV2.PRESET.scope)
        assertEquals(ScenarioScope.GLOBAL_ONLY, ScenarioFieldV2.CACHE_PROCESSES.scope)
        assertEquals(ScenarioScope.PER_APP_NATIVE, ScenarioFieldV2.GAME_MODE.scope)
        assertEquals(ScenarioScope.PER_APP_NATIVE, ScenarioFieldV2.BACKGROUND_APP_OPS.scope)
        assertEquals(ScenarioScope.PER_APP_NATIVE, ScenarioFieldV2.BACKGROUND_NET_POLICY.scope)
        assertEquals(ScenarioScope.PER_APP_NATIVE, ScenarioFieldV2.BACKGROUND_DOZE.scope)
        assertEquals(ScenarioScope.PER_APP_NATIVE, ScenarioFieldV2.RESIDENCY.scope)
        assertEquals(ScenarioScope.PER_APP_NATIVE, ScenarioFieldV2.RECLAIM.scope)
        assertEquals(ScenarioScope.ARCHIVE_ONLY, ScenarioFieldV2.OVERLAY.scope)
        assertEquals(14, ScenarioFieldV2.entries.size)
    }

    @Test
    fun `P-5 守护位不一致拒收而 normalizeGuard 自动提升`() {
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val inconsistent = custom.copy(effectScope = custom.effectScope.copy(needsGuard = false))
        assertTrue(ScenarioValidationV2.validate(inconsistent)!!.contains("needsGuard"))
        val missingInvalidator = custom.copy(effectScope = custom.effectScope.copy(invalidatedBy = listOf("REBOOT")))
        assertTrue(ScenarioValidationV2.validate(missingInvalidator)!!.contains("FOREGROUND_CHANGE"))

        val promoted = ScenarioValidationV2.normalizeGuard(inconsistent)
        assertTrue(promoted.effectScope.needsGuard)
        assertTrue("FOREGROUND_CHANGE" in promoted.effectScope.invalidatedBy)
        assertNull(ScenarioValidationV2.validate(promoted))
        // 无会话覆写的档位不被误提升
        assertEquals(ScenarioTemplatesV2.daily(), ScenarioValidationV2.normalizeGuard(ScenarioTemplatesV2.daily()))
    }

    @Test
    fun `分辨率安全校验（面积与长宽比）`() {
        val physical = 1080 to 2400
        assertNull(ScenarioContractV2.resolutionViolation(1080 to 2340, physical))
        assertNull(ScenarioContractV2.resolutionViolation(720 to 1600, physical))
        assertTrue(ScenarioContractV2.resolutionViolation(2160 to 4800, physical)!!.contains("面积"))
        assertTrue(ScenarioContractV2.resolutionViolation(2400 to 1080, physical)!!.contains("长宽比"))
        assertTrue(ScenarioContractV2.resolutionViolation(1080 to 2340, null)!!.contains("物理分辨率"))
    }

    @Test
    fun `组合档展开表锁死且 custom 不展开`() {
        val sharp = ScenarioPresetsV2.expand("sharp")!!
        assertEquals(ScenarioRefreshRateV2.fixed(120), sharp.refreshRate)
        assertEquals("reset", sharp.resolution)
        assertEquals(1.0f, sharp.animationScale, 0.0001f)
        assertEquals(ScenarioRefreshRateV2.range(60, 120), ScenarioPresetsV2.expand("smooth")!!.refreshRate)
        assertEquals(ScenarioRefreshRateV2.fixed(60), ScenarioPresetsV2.expand("saver")!!.refreshRate)
        assertEquals(ScenarioRefreshRateV2.auto(), ScenarioPresetsV2.expand("standard")!!.refreshRate)
        assertNull(ScenarioPresetsV2.expand("custom"))
        assertNull(ScenarioPresetsV2.expand(null))
    }

    // ── 迁移桥（FR-002 / FR-019 / AC-004）─────────────────────────────

    @Test
    fun `v1 三内置档迁移为 v2 内置档且不引入新写入`() {
        ScenarioTemplates.BUILT_INS.forEach { v1 ->
            val v2 = ScenarioMigration.fromV1(v1)
            assertEquals(v1.id, v2.id)
            assertEquals("2.0.0", v2.version)
            assertEquals("档位漂移：${v1.id}", ScenarioTemplatesV2.BUILT_INS.first { it.id == v1.id }, v2)
            // 迁移后的目标字段只有 v1 已有的刷新率与缓存进程（分辨率 / 动画 / 亮度一律不触碰）
            val fields = ScenarioResolver.merge(v2).fields.map { it.field }.toSet()
            assertTrue(fields.all { it == ScenarioFieldV2.REFRESH_RATE || it == ScenarioFieldV2.CACHE_PROCESSES })
        }
    }

    @Test
    fun `v1 自定义档迁移映射规则`() {
        val v1 = ScenarioProfile(
            id = "game-custom",
            version = "1.1.0",
            title = "游戏自定义示例",
            display = ScenarioDisplay(refreshRate = "144", dpi = 400),
            scheduler = ScenarioScheduler(deviceConfigCache = "64"),
            overlay = ScenarioOverlay(enabled = true),
            triggers = listOf(ScenarioTrigger("FOREGROUND_PACKAGE", "com.example.game", 120)),
            effectScope = ScenarioEffect(invalidatedBy = listOf("REBOOT", "ROM_REWRITE"), needsGuard = true),
        )
        val v2 = ScenarioMigration.fromV1(v1)
        assertEquals("2.0.0", v2.version)
        assertEquals(ScenarioRefreshRateV2.fixed(144), v2.display.refreshRate)
        assertEquals(400, v2.display.density)
        assertNull(v2.display.resolution)
        assertNull(v2.display.animationScale)
        assertEquals("64", v2.memory.cacheProcesses)
        assertTrue(v2.overlay.enabled)
        assertEquals(1, v2.triggers.size)
        assertEquals(120, v2.triggers[0].cooldownSec)
        assertEquals(listOf("REBOOT", "ROM_REWRITE"), v2.effectScope.invalidatedBy)
        assertTrue(v2.effectScope.needsGuard)
        assertNull(ScenarioValidationV2.validate(v2))
    }

    @Test
    fun `坏 v1 拒收且旧档不变，重复迁移幂等`() {
        val dir = Files.createTempDirectory("scenario-v2-test").toFile()
        val legacy = Files.createTempDirectory("scenario-v1-test").toFile()
        val v1File = java.io.File(legacy, "profiles.json")
        val good = """[{"schema":"abyss-scenario-v1","id":"mine","version":"1.0.0","title":"我的档","display":{"refreshRate":"90","dpi":null},"scheduler":{"deviceConfigCache":"32"},"overlay":{"enabled":false},"triggers":[],"effectScope":{"invalidatedBy":["REBOOT"],"needsGuard":false}}]"""
        v1File.writeText(good)

        // 坏档在前：整体拒收，v1 原样保留，v2 目录不落任何文件
        val bad = """[{"schema":"abyss-scenario-v1","id":"bad","version":"1.0.0","display":{"refreshRate":"300"}}]"""
        v1File.writeText(bad)
        val store = ScenarioStoreV2(dir, legacy)
        assertTrue(store.migrateFromV1(v1File) { 7L }.isFailure)
        assertEquals(bad, v1File.readText())
        assertFalse(java.io.File(dir, ScenarioStoreV2.PROFILES_FILE).exists())

        v1File.writeText(good)
        var now = 1_700_000_000_000L
        val ticket = store.migrateFromV1(v1File) { now }.getOrThrow()!!
        assertEquals(ScenarioCodecV2.sha256Hex(good), ticket.fromSha256)
        assertEquals(ScenarioCodecV2.sha256Hex(ScenarioParsersV2.encodeProfiles(store.load().getOrThrow())), ticket.toSha256)
        assertEquals(now, ticket.migratedAtMs)
        assertEquals("abyss-scenario-v1", ticket.sourceSchema)
        assertEquals("我的档", store.load().getOrThrow().single().title)
        assertEquals(ScenarioRefreshRateV2.fixed(90), store.load().getOrThrow().single().display.refreshRate)
        assertEquals(good, v1File.readText()) // 旧档只读

        // 幂等：重复迁移返回既有迁移票，不重写
        now += 1
        val again = store.migrateFromV1(v1File) { now }.getOrThrow()
        assertEquals(ticket, again)
        assertEquals(ticket, store.migrationTicket().getOrThrow())
        assertEquals(0, dir.listFiles { f -> f.name.endsWith(".tmp") }!!.size)
        dir.deleteRecursively()
        legacy.deleteRecursively()
    }

    // ── 导出信封 / 存储（FR-018 / AC-005）────────────────────────────

    @Test
    fun `导出导入往返字节一致且摘要篡改拒收`() {
        val profile = fixtureProfiles().first { it.id == "game-custom" }
        var now = 1_700_000_000_000L
        val exported = ScenarioCodecV2.export(profile) { now }
        val imported = ScenarioCodecV2.import(exported).getOrThrow()
        assertEquals(profile, imported)
        assertEquals(exported, ScenarioCodecV2.export(imported) { now })
        assertEquals(64, ScenarioCodecV2.contentDigest(imported).length)
        // 自动亮度 / 手动亮度序列化形态
        val manual = profile.copy(display = profile.display.copy(brightness = ScenarioBrightness.Auto, animationScale = 1.5f))
        assertTrue(ScenarioCodecV2.export(manual) { now }.contains("\"brightness\":\"auto\""))
        assertEquals(manual, ScenarioCodecV2.import(ScenarioCodecV2.export(manual) { now }).getOrThrow())

        val tampered = exported.replace("\"peakHz\":144", "\"peakHz\":143")
        assertTrue(ScenarioCodecV2.import(tampered).isFailure)
        val edited = exported.replace("游戏自定义示例", "被改动标题")
        assertTrue(ScenarioCodecV2.import(edited).exceptionOrNull()!!.message!!.contains("摘要"))
        assertTrue(ScenarioCodecV2.import(tampered).exceptionOrNull()!!.message!!.contains("摘要"))
        // v1 信封与未知键一律拒收（不回落 v1）
        assertTrue(ScenarioCodecV2.import(ScenarioCodec.export(ScenarioTemplates.balanced()) { 1L }).isFailure)
    }

    @Test
    fun `存储 upsert 校验拒收与原子写`() {
        val dir = Files.createTempDirectory("scenario-v2-store").toFile()
        val store = ScenarioStoreV2(dir)
        assertEquals(emptyList<ScenarioProfileV2>(), store.load().getOrThrow())
        val custom = ScenarioTemplatesV2.balanced().copy(id = "my-profile", title = "我的档")
        assertEquals(1, store.upsert(custom).getOrThrow().size)
        assertEquals(custom, store.load().getOrThrow().single())
        assertTrue(store.upsert(custom.copy(schema = "abyss-scenario-v1")).isFailure)
        assertEquals(1, store.upsert(custom.copy(title = "改名")).getOrThrow().size)
        assertEquals("改名", store.load().getOrThrow().single().title)
        assertEquals(0, store.delete("my-profile").getOrThrow().size)
        assertEquals(0, dir.listFiles { f -> f.name.endsWith(".tmp") }!!.size)
        // 坏档 fail-closed：load 失败而不是返回空表假装成功
        java.io.File(dir, ScenarioStoreV2.PROFILES_FILE).writeText("{broken")
        assertTrue(store.load().isFailure)
        dir.deleteRecursively()
    }

    // ── 合并与预览（FR-009 / FR-011 / AC-001 / AC-008）───────────────

    @Test
    fun `预览纯函数零网关调用（AC-001）`() {
        val gateway = FakeScenarioGatewayV2()
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val preview = ScenarioPlannerV2.preview(custom, gameEntry(custom), uidOf)
        assertTrue(preview.executable)
        assertNotNull(preview.sessionNote)
        assertTrue(preview.needsGuard)
        // 预览与执行同源：行里的命令就是命令单一事实源产出的串
        assertEquals(
            PerformanceCommands.setRefreshRates(144),
            preview.rows.first { it.field == ScenarioFieldV2.REFRESH_RATE }.command,
        )
        assertEquals(0, gateway.commands.size)
        // 仅全局档预览无会话提示
        val globalOnly = ScenarioPlannerV2.preview(custom, uidOf = uidOf)
        assertNull(globalOnly.sessionNote)
        assertEquals(1, globalOnly.profileOnlyRows.size)
    }

    @Test
    fun `合并矩阵：未给字段不触碰，inherit 条目只展开全局档`() {
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val reader = custom.perApp.first { it.pkg == "com.example.reader" }
        val merged = ScenarioResolver.merge(custom, reader, uidOf)
        assertEquals("com.example.reader", merged.pkg)
        // reader 条目未给出刷新率 / 密度 / 游戏模式：这些字段不出现在目标里（不触碰而非清零）
        val fields = merged.fields.map { it.field }.toSet()
        assertFalse(ScenarioFieldV2.REFRESH_RATE in fields)
        assertFalse(ScenarioFieldV2.DENSITY in fields)
        assertFalse(ScenarioFieldV2.GAME_MODE in fields)
        assertEquals(
            setOf(
                ScenarioFieldV2.BACKGROUND_APP_OPS,
                ScenarioFieldV2.BACKGROUND_NET_POLICY,
                ScenarioFieldV2.BACKGROUND_DOZE,
                ScenarioFieldV2.RESIDENCY,
                ScenarioFieldV2.RECLAIM,
            ),
            fields,
        )
        assertFalse(merged.hasSessionOverride())
        // inherit=true：只展开全局档，不产生任何单应用字段
        val inherit = ScenarioResolver.merge(custom, custom.perApp.first { it.pkg == "com.example.chat" }, uidOf)
        assertNull(inherit.pkg)
        assertTrue(inherit.fields.all { it.origin == ScenarioOrigin.GLOBAL })
        assertEquals(1, inherit.profileOnly.size)
        assertEquals(7, ScenarioLabelsV2.customizedCount(gameEntry(custom)))
    }

    @Test
    fun `全局块展开含组合档与显式字段`() {
        val sharp = fixtureProfiles().first { it.id == "sharp-demo" }
        val fields = ScenarioResolver.merge(sharp).fields.associateBy { it.field }
        assertEquals(PerformanceCommands.setRefreshRates(120), fields[ScenarioFieldV2.REFRESH_RATE]!!.command)
        assertEquals(DisplayCommands.resetSize(), fields[ScenarioFieldV2.RESOLUTION]!!.command)
        assertEquals(DisplayCommands.setAnimationScale(1f), fields[ScenarioFieldV2.ANIMATION_SCALE]!!.command)
        assertEquals("物理分辨率（清除覆写）", fields[ScenarioFieldV2.RESOLUTION]!!.targetLabel)
        // custom：逐项取显式值，空 display 即零目标
        val customOnly = sharp.copy(quality = sharp.quality.copy(preset = "custom"))
        val remaining = ScenarioResolver.merge(customOnly).fields.map { it.field }
        // custom：组合档不再展开任何显示目标，只剩显式给出的字段（本例只有缓存进程）
        assertFalse(ScenarioFieldV2.REFRESH_RATE in remaining)
        assertFalse(ScenarioFieldV2.RESOLUTION in remaining)
        assertFalse(ScenarioFieldV2.ANIMATION_SCALE in remaining)
        assertEquals(listOf(ScenarioFieldV2.CACHE_PROCESSES), remaining)
    }

    @Test
    fun `取不到 UID 或能力未通过的字段进 blocked 而不是静默丢弃`() {
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val noUid = ScenarioResolver.merge(custom, gameEntry(custom), uidOf = { null })
        assertTrue(noUid.blocked.any { it.field == ScenarioFieldV2.BACKGROUND_NET_POLICY && it.reason.contains("UID") })
        assertFalse(noUid.fields.any { it.field == ScenarioFieldV2.BACKGROUND_NET_POLICY })

        val noGame = ScenarioResolver.merge(custom, gameEntry(custom), uidOf) { field ->
            if (field == ScenarioFieldV2.GAME_MODE) ScenarioCapability.UNSUPPORTED else ScenarioCapability.SUPPORTED
        }
        val blocked = noGame.blocked.first { it.field == ScenarioFieldV2.GAME_MODE }
        assertTrue(blocked.reason.contains("GameManager"))
        assertTrue(noGame.fields.none { it.field == ScenarioFieldV2.GAME_MODE })
    }

    @Test
    fun `会话覆写字段强制 needsGuard 与失效条件`() {
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val merged = ScenarioResolver.merge(custom, gameEntry(custom), uidOf)
        val refresh = merged.fields.first { it.field == ScenarioFieldV2.REFRESH_RATE }
        assertTrue(refresh.needsGuard)
        assertTrue("FOREGROUND_CHANGE" in refresh.invalidatedBy)
        assertTrue("GUARD_LOST" in refresh.invalidatedBy)
        assertTrue(refresh.honestLabel.contains("全局键"))
        assertEquals(
            setOf(ScenarioFieldV2.REFRESH_RATE, ScenarioFieldV2.DENSITY),
            merged.sessionOverrideFields().toSet(),
        )
        // PER_APP_NATIVE 字段不参与会话还原
        assertFalse(merged.sessionOverrideFields().contains(ScenarioFieldV2.RESIDENCY))
    }

    // ── 应用引擎（FR-003 ~ FR-013 / AC-002 / AC-003 / AC-012）────────

    @Test
    fun `全局六轴与单应用字段逐字段 Applied 且读回断言全覆盖`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val profile = ScenarioProfileV2(
            id = "all-fields",
            version = "2.0.0",
            title = "全字段",
            display = ScenarioDisplayV2(
                refreshRate = ScenarioRefreshRateV2.range(60, 120),
                resolution = "1080x2340",
                density = 400,
                animationScale = 0.5f,
                brightness = ScenarioBrightness.Manual(120),
            ),
            memory = ScenarioMemoryV2(cacheProcesses = "32"),
            effectScope = ScenarioEffectV2(invalidatedBy = listOf("REBOOT")),
        )
        val report = ScenarioEngineV2.apply(profile, gateway = gateway, runner = fastRunner())
        assertEquals(6, report.outcomes.size)
        report.outcomes.forEach { outcome ->
            assertTrue("字段 ${outcome.field} 应 Applied：${outcome.state}", outcome.state is EffectState.Applied<*>)
            assertFalse(outcome.alreadyOk)
        }
        assertEquals(6, report.appliedCount())
        assertTrue(gateway.writes.any { it.startsWith("settings put system peak_refresh_rate 120.0") })
        assertTrue(gateway.writes.any { it.startsWith("settings put system min_refresh_rate 60.0") })
        assertTrue(gateway.writes.any { it == "wm size 1080x2340" })
        assertTrue(gateway.writes.any { it == "wm density 400" })
        assertTrue(gateway.writes.any { it.startsWith("settings put global window_animation_scale 0.5") })
        assertTrue(gateway.writes.any { it == "settings put system screen_brightness 120" })
        assertTrue(gateway.writes.any { it == "device_config put activity_manager max_cached_processes 32" })

        val entry = ScenarioPerAppV2(
            pkg = "com.example.game",
            quality = ScenarioQualityV2(gameMode = "performance"),
            scheduler = ScenarioSchedulerV2(
                ScenarioBackgroundV2(appOps = "allow", netPolicy = "reject", dozeWhitelist = "add"),
            ),
            memory = ScenarioMemoryV2(residency = "active", reclaim = true),
        )
        val perApp = ScenarioEngineV2.apply(profile, entry, gateway, fastRunner(), uidOf)
        assertEquals(6, perApp.outcomes.size)
        perApp.outcomes.forEach { outcome ->
            assertTrue("字段 ${outcome.field} 应 Applied：${outcome.state}", outcome.state is EffectState.Applied<*>)
            assertEquals("com.example.game", outcome.pkg)
        }
        assertEquals(6, perApp.appliedCount())
        assertTrue(gateway.writes.contains("cmd game mode performance com.example.game"))
        assertTrue(gateway.writes.contains("appops set com.example.game RUN_IN_BACKGROUND allow"))
        assertTrue(gateway.writes.contains("cmd netpolicy set uid-policy 10123 1"))
        assertTrue(gateway.writes.contains("dumpsys deviceidle whitelist +com.example.game"))
        assertTrue(gateway.writes.contains("am set-standby-bucket com.example.game active"))
        assertTrue(gateway.writes.contains("am force-stop com.example.game"))
        // 读回链路可追溯：每条写命令都对应读回命令
        assertTrue(gateway.commands.contains("cmd game list-modes com.example.game"))
        assertTrue(gateway.commands.contains("pidof com.example.game"))
    }

    @Test
    fun `已是目标态的字段不下发（alreadyOk）`() = runTest {
        val gateway = FakeScenarioGatewayV2(
            initial = mapOf(
                "system:peak_refresh_rate" to "120.0",
                "system:min_refresh_rate" to "120.0",
                "device_config:cache" to "null",
            ),
        )
        val report = ScenarioEngineV2.apply(ScenarioTemplatesV2.balanced(), gateway = gateway, runner = fastRunner())
        assertEquals(2, report.outcomes.size)
        report.outcomes.forEach { assertTrue(it.alreadyOk) }
        assertEquals(2, report.alreadyOkCount())
        assertEquals(0, report.appliedCount())
        assertTrue(gateway.writes.isEmpty())
    }

    @Test
    fun `ROM 回写后字段 Reverted 并执行回滚（AC-003）`() = runTest {
        val gateway = FakeScenarioGatewayV2(
            initial = mapOf("system:peak_refresh_rate" to "60.0", "system:min_refresh_rate" to "60.0"),
            romRewrite = true,
        )
        val report = ScenarioEngineV2.apply(ScenarioTemplatesV2.balanced(), gateway = gateway, runner = fastRunner())
        val refresh = report.outcomes.first { it.field == ScenarioFieldV2.REFRESH_RATE }
        assertTrue("应为 Reverted：${refresh.state}", refresh.state is EffectState.Reverted)
        // 回滚命令已执行（恢复 60Hz），且不登记为可还原旧态
        assertTrue(gateway.writes.any { it.startsWith("settings put system peak_refresh_rate 60.0") })
        assertNull(refresh.priorToken)
        assertEquals(0, report.appliedCount())
    }

    @Test
    fun `读当前值失败的字段 Blocked 其余独立判定`() = runTest {
        val gateway = FakeScenarioGatewayV2(failReadPrefixes = setOf("device_config", "wm density"))
        val profile = ScenarioTemplatesV2.balanced().copy(display = ScenarioTemplatesV2.balanced().display.copy(density = 400))
        val report = ScenarioEngineV2.apply(profile, gateway = gateway, runner = fastRunner())
        val cache = report.outcomes.first { it.field == ScenarioFieldV2.CACHE_PROCESSES }
        val density = report.outcomes.first { it.field == ScenarioFieldV2.DENSITY }
        val refresh = report.outcomes.first { it.field == ScenarioFieldV2.REFRESH_RATE }
        assertTrue(cache.state is EffectState.Blocked)
        assertTrue(density.state is EffectState.Blocked)
        assertTrue((density.state as EffectState.Blocked).error.code == ScenarioEngineV2.CODE_READ_FAILED)
        assertTrue(refresh.state is EffectState.Applied<*>)
        assertTrue(gateway.writes.none { it.startsWith("wm density") })
    }

    @Test
    fun `单应用会话覆写记录旧态 token 供还原`() = runTest {
        val gateway = FakeScenarioGatewayV2(
            initial = mapOf(
                "system:peak_refresh_rate" to "60.0",
                "system:min_refresh_rate" to "60.0",
                "size-override" to "720x1600",
            ),
        )
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val entry = gameEntry(custom).let { it.copy(display = it.display.copy(resolution = "1080x2340")) }
        val report = ScenarioEngineV2.apply(custom, entry, gateway, fastRunner(), uidOf)
        val tokens = report.priorTokens()
        assertEquals("fixed:60", tokens[ScenarioFieldV2.REFRESH_RATE])
        assertEquals("720x1600", tokens[ScenarioFieldV2.RESOLUTION]) // 全局档未触碰分辨率：旧态 = 会话前真值
        assertEquals("440", tokens[ScenarioFieldV2.DENSITY])
        assertEquals("com.example.game", report.pkg)
        // 会话覆写还原后全局键回到旧态
        val restored = ScenarioEngineV2.restore(custom, tokens, gateway, fastRunner())
        assertTrue(restored.outcomes.all { it.state is EffectState.Applied<*> })
        assertTrue(gateway.writes.contains("settings put system peak_refresh_rate 60.0"))
        assertTrue(gateway.writes.contains("wm size 720x1600"))
        assertTrue(gateway.writes.contains("wm density 440"))
        // 再还原一次：已是旧态，全部 alreadyOk 且零写命令
        val writesBefore = gateway.writes.size
        val again = ScenarioEngineV2.restore(custom, tokens, gateway, fastRunner())
        assertTrue(again.outcomes.all { it.alreadyOk })
        assertEquals(writesBefore, gateway.writes.size)
    }

    @Test
    fun `一键缺省的刷新率旧态逐键还原`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val tokens = mapOf(ScenarioFieldV2.REFRESH_RATE to "partial:120:-")
        val report = ScenarioEngineV2.restore(ScenarioTemplatesV2.daily(), tokens, gateway, fastRunner())
        assertTrue(report.outcomes.single().state is EffectState.Applied<*>)
        assertTrue(gateway.writes.contains("settings put system peak_refresh_rate 120.0"))
        assertTrue(gateway.writes.contains("settings delete system min_refresh_rate"))
    }

    @Test
    fun `游戏模式探测不过时 Blocked 且文案不冒称`() = runTest {
        val gateway = FakeScenarioGatewayV2(gameModeSupported = false)
        val probe = ScenarioProbe.probePerApp(gateway, "com.example.game", 10123)
        assertEquals(ScenarioCapability.UNSUPPORTED, probe.capability(ScenarioFieldV2.GAME_MODE))
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val report = ScenarioEngineV2.apply(custom, gameEntry(custom), gateway, fastRunner(), uidOf, probe::capability)
        val gameMode = report.outcomes.first { it.field == ScenarioFieldV2.GAME_MODE }
        val blocked = gameMode.state as EffectState.Blocked
        assertEquals(ScenarioEngineV2.CODE_CAPABILITY, blocked.error.code)
        assertTrue(blocked.error.humanMessage.contains("GameManager"))
        assertFalse(blocked.error.humanMessage.contains("已优化"))
        // 其余字段独立判定，不整档拒绝
        assertTrue(report.outcomes.first { it.field == ScenarioFieldV2.RESIDENCY }.state is EffectState.Applied<*>)
        assertTrue(gateway.writes.none { it.startsWith("cmd game mode ") })
    }

    @Test
    fun `分辨率越界与缓存旧值超安全域一律 Blocked 不下发`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val unsafe = ScenarioTemplatesV2.daily().copy(
            id = "unsafe",
            display = ScenarioDisplayV2(resolution = "2160x4800"),
        )
        val report = ScenarioEngineV2.apply(unsafe, gateway = gateway, runner = fastRunner())
        val resolution = report.outcomes.first { it.field == ScenarioFieldV2.RESOLUTION }
        val blocked = resolution.state as EffectState.Blocked
        assertEquals(ScenarioEngineV2.CODE_UNSAFE, blocked.error.code)
        assertTrue(blocked.error.humanMessage.contains("面积"))
        assertTrue(gateway.writes.none { it.startsWith("wm size") })

        val oddCache = FakeScenarioGatewayV2(initial = mapOf("device_config:cache" to "1024"))
        val cacheReport = ScenarioEngineV2.apply(ScenarioTemplatesV2.powerSaver(), gateway = oddCache, runner = fastRunner())
        val cache = cacheReport.outcomes.first { it.field == ScenarioFieldV2.CACHE_PROCESSES }.state as EffectState.Blocked
        assertEquals(ScenarioEngineV2.CODE_UNSAFE, cache.error.code)
        assertTrue(oddCache.writes.none { it.startsWith("device_config") })
    }

    @Test
    fun `系统应用拒绝收编而普通应用 Applied`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val system = ScenarioPerAppV2(pkg = "com.android.settings", memory = ScenarioMemoryV2(reclaim = true))
        val blocked = ScenarioEngineV2.apply(ScenarioTemplatesV2.daily(), system, gateway, fastRunner(), uidOf)
            .outcomes.single().state as EffectState.Blocked
        assertEquals(ScenarioEngineV2.CODE_UNSAFE, blocked.error.code)
        assertTrue(blocked.error.humanMessage.contains("系统应用"))
        assertTrue(gateway.writes.none { it.startsWith("am force-stop") })

        val app = ScenarioPerAppV2(pkg = "com.example.game", memory = ScenarioMemoryV2(reclaim = true))
        val outcome = ScenarioEngineV2.apply(ScenarioTemplatesV2.daily(), app, gateway, fastRunner(), uidOf).outcomes.single()
        assertTrue("应 Applied：${outcome.state}", outcome.state is EffectState.Applied<*>)
        assertTrue(gateway.writes.contains("am force-stop com.example.game"))
    }

    @Test
    fun `overlay 显式 ProfileOnly 不计入成功`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val report = ScenarioEngineV2.apply(custom, gateway = gateway, runner = fastRunner())
        // overlay 无命令通道：不产生任何 outcome（不计入成功），由预览的 ProfileOnly 分组显式列出
        assertTrue(report.outcomes.none { it.field == ScenarioFieldV2.OVERLAY })
        assertTrue(ScenarioPlannerV2.preview(custom).profileOnlyRows.single().note.contains("不新增前台服务"))
        assertFalse(ScenarioResolver.merge(custom).fields.any { it.field == ScenarioFieldV2.OVERLAY })
    }

    @Test
    fun `verifySession 读回一致与不一致`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val custom = fixtureProfiles().first { it.id == "game-custom" }
        val entry = gameEntry(custom)
        ScenarioEngineV2.apply(custom, entry, gateway, fastRunner(), uidOf)
        val targets = mapOf(ScenarioFieldV2.REFRESH_RATE to "fixed:144")
        assertTrue(ScenarioEngineV2.verifySession(entry, targets, gateway, uidOf).values.single())
        // 模拟 ROM 回写全局键
        gateway.exec("settings put system peak_refresh_rate 60.0")
        assertFalse(ScenarioEngineV2.verifySession(entry, targets, gateway, uidOf).values.single())
    }

    // ── 自动套用编排内核（FR-010 / FR-014 / FR-016 / AC-009 / AC-010）──

    private val customProfile: ScenarioProfileV2 by lazy { fixtureProfiles().first { it.id == "game-custom" } }

    @Test
    fun `前台切换先还原上一应用再套用下一应用`() {
        val chat = ScenarioPerAppV2(
            pkg = "com.example.chat",
            display = ScenarioDisplayV2(refreshRate = ScenarioRefreshRateV2.fixed(90)),
        )
        val profile = customProfile.copy(perApp = customProfile.perApp + chat)
        val state = ScenarioSessionState(
            activeProfileId = profile.id,
            overriddenPkg = "com.example.game",
            priorTokens = mapOf("REFRESH_RATE" to "fixed:60"),
            lastSwitchAtMs = 1_000L,
        )
        val decision = ScenarioAutoApplyPlanner.onForeground(state, profile, "com.example.chat", nowMs = 100_000L)
        assertTrue(decision is ScenarioAutoDecision.Switch)
        decision as ScenarioAutoDecision.Switch
        assertEquals("com.example.chat", decision.entry.pkg)
        assertEquals(mapOf("REFRESH_RATE" to "fixed:60"), decision.restoreTokens) // 先还原上一应用
        assertEquals(60, decision.cooldownSec)
        // 切到未配置覆写的应用：只还原
        val restore = ScenarioAutoApplyPlanner.onForeground(state, profile, "com.example.reader", 100_000L)
        assertTrue(restore is ScenarioAutoDecision.RestoreGlobal)
        assertEquals("com.example.game", state.overriddenPkg)
    }

    @Test
    fun `前台未知不产生任何动作（AC-010）`() {
        val state = ScenarioSessionState(activeProfileId = "game-custom")
        val decision = ScenarioAutoApplyPlanner.onForeground(state, customProfile, foregroundPkg = null, nowMs = 100_000L)
        assertTrue(decision is ScenarioAutoDecision.Noop)
        assertTrue((decision as ScenarioAutoDecision.Noop).reason.contains("前台未知"))
        // 无档位 / 同一应用同样不动作
        assertTrue(ScenarioAutoApplyPlanner.onForeground(ScenarioSessionState(), customProfile, "com.example.game", 1L) is ScenarioAutoDecision.Noop)
        val holding = state.copy(overriddenPkg = "com.example.game", priorTokens = mapOf("REFRESH_RATE" to "fixed:60"))
        assertTrue(ScenarioAutoApplyPlanner.onForeground(holding, customProfile, "com.example.game", 1L) is ScenarioAutoDecision.Noop)
    }

    @Test
    fun `冷却期只压制套用不压制还原`() {
        val state = ScenarioSessionState(activeProfileId = "game-custom", lastSwitchAtMs = 100_000L)
        val cooled = ScenarioAutoApplyPlanner.onForeground(state, customProfile, "com.example.game", nowMs = 100_001L)
        assertTrue(cooled is ScenarioAutoDecision.Noop)
        assertTrue((cooled as ScenarioAutoDecision.Noop).reason.contains("冷却"))
        // 冷却期内但持有上一应用覆写：仍要还原（先还原再谈套用）
        val holding = state.copy(overriddenPkg = "com.example.chat", priorTokens = mapOf("REFRESH_RATE" to "auto"))
        val restore = ScenarioAutoApplyPlanner.onForeground(holding, customProfile, "com.example.game", 100_001L)
        assertTrue(restore is ScenarioAutoDecision.RestoreGlobal)
        // 冷却结束后放行
        val pass = ScenarioAutoApplyPlanner.onForeground(state, customProfile, "com.example.game", 100_000L + 120_000L)
        assertTrue(pass is ScenarioAutoDecision.Switch)
    }

    @Test
    fun `失效事件与温度阈值回全局档`() {
        val holding = ScenarioSessionState(
            activeProfileId = "game-custom",
            overriddenPkg = "com.example.game",
            priorTokens = mapOf("REFRESH_RATE" to "fixed:60"),
        )
        val invalid = ScenarioAutoApplyPlanner.onInvalidate(holding, ScenarioInvalidation.REBOOT)
        assertTrue(invalid is ScenarioAutoDecision.RestoreGlobal)
        assertTrue((invalid as ScenarioAutoDecision.RestoreGlobal).reason.contains("重启"))
        assertTrue(ScenarioAutoApplyPlanner.onInvalidate(ScenarioSessionState(), ScenarioInvalidation.REBOOT) is ScenarioAutoDecision.Noop)

        assertTrue(ScenarioAutoApplyPlanner.onThermal(holding, 46.0, 45, enabled = true) is ScenarioAutoDecision.RestoreGlobal)
        assertTrue(ScenarioAutoApplyPlanner.onThermal(holding, 44.0, 45, enabled = true) is ScenarioAutoDecision.Noop)
        assertTrue(ScenarioAutoApplyPlanner.onThermal(holding, null, 45, enabled = true) is ScenarioAutoDecision.Noop)
        assertTrue(ScenarioAutoApplyPlanner.onThermal(holding, 50.0, 45, enabled = false) is ScenarioAutoDecision.Noop)
        assertTrue(ScenarioAutoApplyPlanner.onReadBack(holding, allMatch = true) is ScenarioAutoDecision.Noop)
        assertTrue(ScenarioAutoApplyPlanner.onReadBack(holding, allMatch = false) is ScenarioAutoDecision.RestoreGlobal)
    }

    @Test
    fun `afterSwitch 只登记实际下发的会话字段旧态`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val report = ScenarioEngineV2.apply(customProfile, gameEntry(customProfile), gateway, fastRunner(), uidOf)
        val next = ScenarioAutoApplyPlanner.afterSwitch(
            ScenarioSessionState(activeProfileId = "game-custom"),
            "com.example.game",
            report,
            nowMs = 500L,
        )
        assertEquals("com.example.game", next.overriddenPkg)
        assertEquals(setOf("REFRESH_RATE", "DENSITY"), next.priorTokens.keys) // 全局档未触碰分辨率 → 条目覆写仍记录旧态
        assertTrue(next.hasOverride)
        assertEquals(500L, next.lastSwitchAtMs)
        assertEquals(
            mapOf(ScenarioFieldV2.REFRESH_RATE to "auto", ScenarioFieldV2.DENSITY to "440"),
            ScenarioAutoApplyPlanner.tokensToFields(next.priorTokens),
        )
        // 清空会话后不再持有覆写
        assertFalse(next.cleared().hasOverride)
    }

    // ── 能力探测（FR-013）────────────────────────────────────────────

    @Test
    fun `能力探测结果与缓存合并`() = runTest {
        val gateway = FakeScenarioGatewayV2()
        val global = ScenarioProbe.probeGlobal(gateway)
        assertEquals(1080 to 2400, global.physicalSize)
        listOf(
            ScenarioFieldV2.REFRESH_RATE,
            ScenarioFieldV2.RESOLUTION,
            ScenarioFieldV2.DENSITY,
            ScenarioFieldV2.ANIMATION_SCALE,
            ScenarioFieldV2.BRIGHTNESS,
            ScenarioFieldV2.CACHE_PROCESSES,
            ScenarioFieldV2.BACKGROUND_DOZE,
        ).forEach { assertEquals("字段 $it 应可用", ScenarioCapability.SUPPORTED, global.capability(it)) }
        val perApp = ScenarioProbe.probePerApp(gateway, "com.example.game", 10123)
        assertEquals(ScenarioCapability.SUPPORTED, perApp.capability(ScenarioFieldV2.GAME_MODE))
        assertEquals(ScenarioCapability.SUPPORTED, perApp.capability(ScenarioFieldV2.BACKGROUND_NET_POLICY))
        val merged = global.merge(perApp)
        assertEquals(12, merged.supportedCount())
        assertEquals(ScenarioCapability.UNKNOWN, merged.capability(ScenarioFieldV2.PRESET))
        // 无 UID 时后台流量策略保持未知（保守按不可用）
        assertEquals(
            ScenarioCapability.UNKNOWN,
            ScenarioProbe.probePerApp(gateway, "com.example.game", null).capability(ScenarioFieldV2.BACKGROUND_NET_POLICY),
        )
        assertTrue(gateway.writes.isEmpty()) // 探测零写入
    }

    // ── 测试基建：有状态假网关 ────────────────────────────────────────

    /**
     * 有状态假网关：settings / wm / device_config / cmd game / appops /
     * netpolicy / Doze / 待机桶 / pidof 逐命令模拟；[romRewrite] = 写入不落地
     * （读回永远看到旧值，模拟 ROM 回写）；[failReadPrefixes] = 读命令失败。
     */
    private class FakeScenarioGatewayV2(
        initial: Map<String, String> = emptyMap(),
        private val romRewrite: Boolean = false,
        private val failReadPrefixes: Set<String> = emptySet(),
        private val gameModeSupported: Boolean = true,
    ) : ShellGateway {
        val commands = mutableListOf<String>()
        val writes = mutableListOf<String>()

        private val state = (
            mapOf(
                "system:peak_refresh_rate" to "null",
                "system:min_refresh_rate" to "null",
                "global:window_animation_scale" to "1.0",
                "system:screen_brightness" to "128",
                "system:screen_brightness_mode" to "1",
                "device_config:cache" to "null",
            ) + initial
            ).toMutableMap()
        private val doze = mutableSetOf("com.android.shell")
        private val running = mutableSetOf("com.example.game", "com.example.chat")
        private val systemPkgs = setOf("com.android.settings")

        override suspend fun exec(command: String): Result<ShellResult> {
            commands += command
            if (failReadPrefixes.any { command.startsWith(it) }) {
                return Result.failure(IllegalStateException("读通道被拒（测试注入）"))
            }
            if (command.contains(" && ")) {
                command.split(" && ").forEach { applySingle(it.trim()) }
                return Result.success(ShellResult(0, "", ""))
            }
            if (applySingle(command)) return Result.success(ShellResult(0, "", ""))
            return read(command)
        }

        private val writePrefixes = listOf(
            "settings put ", "settings delete ", "wm size ", "wm size reset", "wm density ", "wm density reset",
            "device_config put ", "device_config delete ", "cmd game mode ", "appops set ",
            "cmd netpolicy set uid-policy ", "dumpsys deviceidle whitelist +", "dumpsys deviceidle whitelist -",
            "am set-standby-bucket ", "am force-stop ",
        )

        /** 返回 true = 该命令是写命令（已入账并生效）。 */
        private fun applySingle(cmd: String): Boolean {
            if (romRewrite && writePrefixes.any { cmd.startsWith(it) }) {
                writes += cmd // ROM 回写：写命令照发，但系统随后改回旧值（读回永远看到旧值）
                return true
            }
            val sp = cmd.split(' ')
            val matched = when {
                cmd.startsWith("settings put ") && sp.size == 5 -> {
                    state["${sp[2]}:${sp[3]}"] = sp[4]
                    true
                }
                cmd.startsWith("settings delete ") && sp.size == 4 -> {
                    state.remove("${sp[2]}:${sp[3]}")
                    true
                }
                cmd == "wm size reset" -> {
                    state.remove("size-override")
                    true
                }
                cmd.startsWith("wm size ") -> {
                    state["size-override"] = sp[2]
                    true
                }
                cmd == "wm density reset" -> {
                    state.remove("density-override")
                    true
                }
                cmd.startsWith("wm density ") -> {
                    state["density-override"] = sp[2]
                    true
                }
                cmd.startsWith("device_config put activity_manager max_cached_processes ") -> {
                    state["device_config:cache"] = sp.last()
                    true
                }
                cmd == "device_config delete activity_manager max_cached_processes" -> {
                    state.remove("device_config:cache")
                    true
                }
                // AOSP 顺序：cmd game mode <mode> <PACKAGE>
                cmd.startsWith("cmd game mode ") -> {
                    state["game:${sp[4]}"] = sp[3]
                    true
                }
                cmd.startsWith("appops set ") && sp.size == 5 -> {
                    state["appops:${sp[2]}:${sp[3]}"] = sp[4]
                    true
                }
                cmd.startsWith("cmd netpolicy set uid-policy ") -> {
                    state["netpolicy:${sp[4]}"] = sp[5]
                    true
                }
                cmd.startsWith("dumpsys deviceidle whitelist +") -> doze.add(cmd.substringAfterLast("+"))
                cmd.startsWith("dumpsys deviceidle whitelist -") -> doze.remove(cmd.substringAfterLast("-"))
                cmd.startsWith("am set-standby-bucket ") -> {
                    state["bucket:${sp[2]}"] = bucketValue(sp[3]).toString()
                    true
                }
                cmd.startsWith("am force-stop ") -> running.remove(sp[2])
                else -> false
            }
            if (matched) writes += cmd
            return matched
        }

        private fun bucketValue(cli: String): Int = when (cli) {
            "active" -> 10
            "working_set" -> 20
            "frequent" -> 30
            "rare" -> 40
            "restricted" -> 45
            else -> 50
        }

        private suspend fun read(cmd: String): Result<ShellResult> {
            val sp = cmd.split(' ')
            if (cmd.startsWith("pidof ")) {
                return Result.success(
                    if (sp[1] in running) ShellResult(0, "4321", "") else ShellResult(1, "", ""),
                )
            }
            if (cmd.startsWith("cmd game list-modes ") && !gameModeSupported) {
                return Result.success(ShellResult(1, "Unknown command: game", ""))
            }
            val out = when {
                cmd.startsWith("settings get ") -> state["${sp[2]}:${sp[3]}"] ?: "null"
                cmd == "wm size" -> "Physical size: 1080x2400" + (state["size-override"]?.let { "\nOverride size: $it" } ?: "")
                cmd == "wm density" -> "Physical density: 440dpi" + (state["density-override"]?.let { "\nOverride density: ${it}dpi" } ?: "")
                cmd == "device_config get activity_manager max_cached_processes" -> state["device_config:cache"] ?: "null"
                cmd.startsWith("cmd game list-modes ") -> sp[3] + " current mode: " + (state["game:${sp[3]}"] ?: "standard") +
                    ", available game modes: [standard,performance,battery]"
                cmd.startsWith("appops get ") -> "${sp[3]}: " + (state["appops:${sp[2]}:${sp[3]}"] ?: "default")
                cmd.startsWith("cmd netpolicy get uid-policy ") -> state["netpolicy:${sp[4]}"] ?: "0"
                cmd == "dumpsys deviceidle whitelist" -> doze.joinToString("\n") { "user,$it," }
                cmd.startsWith("am get-standby-bucket ") -> state["bucket:${sp[2]}"] ?: "30"
                cmd.startsWith("pm path ") -> if (sp[2] in systemPkgs) "package:/system/priv-app/Settings/Settings.apk" else "package:/data/app/~~abc/${sp[2]}-1/base.apk"
                else -> ""
            }
            return Result.success(ShellResult(0, out, ""))
        }

        private fun gameCode(mode: String): Int = when (mode) {
            "standard" -> 1
            "performance" -> 2
            "battery" -> 3
            "custom" -> 4
            else -> 0
        }
    }
}
