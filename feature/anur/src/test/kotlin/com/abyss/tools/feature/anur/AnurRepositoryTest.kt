package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurAuditLog
import com.abyss.tools.core.anur.AnurAvailability
import com.abyss.tools.core.anur.AnurBus
import com.abyss.tools.core.anur.AnurBusResult
import com.abyss.tools.core.anur.AnurCallContext
import com.abyss.tools.core.anur.AnurCapabilityExecutor
import com.abyss.tools.core.anur.AnurCapabilityGateway
import com.abyss.tools.core.anur.AnurCapabilitySpec
import com.abyss.tools.core.anur.AnurCrashGuard
import com.abyss.tools.core.anur.AnurDecision
import com.abyss.tools.core.anur.AnurExecResult
import com.abyss.tools.core.anur.AnurHashes
import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.core.anur.AnurKv
import com.abyss.tools.core.anur.AnurL2Consent
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurModuleState
import com.abyss.tools.core.anur.AnurModuleStore
import com.abyss.tools.core.anur.AnurPinTable
import com.abyss.tools.core.anur.AnurPlanAction
import com.abyss.tools.core.anur.AnurProvider
import com.abyss.tools.core.anur.AnurRevertBook
import com.abyss.tools.core.anur.AnurScheduling
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模块仓库编排层：安装（含自检）、会话与动作、L1 同意链路、崩溃三次停用、
 * 总线分发、回滚票到期执行、间隔触发。执行器用假的（bus 真实接线）。
 */
class AnurRepositoryTest {

    private val tmp: File = Files.createTempDirectory("anur-feature").toFile()

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private class FakeExecutor(val bus: AnurBus) : AnurCapabilityExecutor {
        override var availability = AnurAvailability(shizuku = true, sdkInt = 34)
        val commands = ArrayList<String>()
        val hostCalls = ArrayList<Pair<String, Map<String, String>>>()

        override suspend fun shell(command: String, provider: AnurProvider, ctx: AnurCallContext): AnurExecResult {
            commands += command
            return if (command.startsWith("settings get ")) {
                AnurExecResult(ok = true, stdout = "old")
            } else {
                AnurExecResult(ok = true)
            }
        }

        override suspend fun host(spec: AnurCapabilitySpec, args: Map<String, String>, ctx: AnurCallContext): AnurExecResult {
            hostCalls += spec.tag to args
            return when (spec.tag) {
                "bus.subscribe" -> {
                    val event = args.getValue("event")
                    if (bus.subscribe(ctx.moduleId, event)) {
                        AnurExecResult(ok = true, value = bus.namespaced(ctx.moduleId, event))
                    } else {
                        AnurExecResult.failed("订阅被拒")
                    }
                }
                "bus.emit" -> when (val r = bus.publish(ctx.moduleId, args.getValue("event"), args["payload"] ?: "{}")) {
                    is AnurBusResult.Published -> AnurExecResult(ok = true, value = r.receivers)
                    is AnurBusResult.Rejected -> AnurExecResult.failed(r.reason)
                }
                else -> AnurExecResult(ok = true)
            }
        }
    }

    private class Rig(temp: File) {
        var now = 0L
        val bus = AnurBus(clock = { now })
        val audit = AnurAuditLog()
        val reverts = AnurRevertBook { now }
        val crashGuard = AnurCrashGuard { now }
        val store = AnurModuleStore(File(temp, "modules")) { now }
        val executor = FakeExecutor(bus)
        val gateway = AnurCapabilityGateway(
            executor = executor,
            consent = AnurL2Consent.DENY_ALL,
            reverts = reverts,
            audit = audit,
            clock = { now },
            selfPackageName = "com.abyss.tools",
        )
        val repository = AnurModuleRepository(
            store = store,
            gateway = gateway,
            executor = executor,
            reverts = reverts,
            crashGuard = crashGuard,
            bus = bus,
            clock = { now },
            audit = audit,
        )
    }

    private fun install(
        rig: Rig,
        manifest: ByteArray,
        l1: Set<String> = emptySet(),
        extra: Map<String, ByteArray> = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray()),
    ): AnurInstallResult = rig.repository.install(AnurFeaturePkg.build(manifest, extra), l1Consented = l1)

    private fun installBackground(
        rig: Rig,
        triggers: List<String>,
        capabilities: List<String> = listOf("ui.toast"),
    ): AnurInstallResult = install(
        rig,
        AnurFeaturePkg.manifest(capabilities = capabilities, triggers = triggers),
        extra = mapOf("main.js" to AnurFeaturePkg.INTERVAL_MAIN_JS.toByteArray()),
    )

    @Test
    fun `间隔按模块声明的周期到期才跑，会话打开期间让行`() {
        val rig = Rig(tmp)
        assertEquals(AnurInstallResult.Installed::class, installBackground(rig, listOf("manual", "interval:30m"))::class)
        assertEquals(1_800_000L, AnurIntervalPlan.periodOf(listOf("manual", "interval:30m")))
        assertTrue(AnurIntervalPlan.isDue(listOf("interval:30m"), lastRunAtMs = null, now = 0))
        assertFalse(AnurIntervalPlan.isDue(listOf("interval:30m"), 0, 29 * 60_000))
        assertTrue(AnurIntervalPlan.isDue(listOf("interval:30m"), 0, 30 * 60_000))
        assertFalse("没有 interval 触发就永不到期", AnurIntervalPlan.isDue(listOf("manual"), null, Long.MAX_VALUE))

        assertEquals(listOf(AnurFeaturePkg.ID), runBlocking { rig.repository.runIntervals() })
        assertTrue("周期没到不该再跑（15 分钟的系统节拍不能加速 30 分钟的声明）", runBlocking { rig.repository.runIntervals() }.isEmpty())

        // 会话打开期间后台触发一律让行，而且这一轮不算「跑过」
        rig.now += 30 * 60_000
        val session = (rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Opened).session
        assertTrue(runBlocking { rig.repository.runIntervals() }.isEmpty())
        assertTrue("让行不能把用户打开的会话关掉", rig.repository.sessionOf(AnurFeaturePkg.ID) === session)
        rig.repository.closeSession(AnurFeaturePkg.ID)
        assertEquals(listOf(AnurFeaturePkg.ID), runBlocking { rig.repository.runIntervals() })

        rig.now += 30 * 60_000
        assertEquals(listOf(AnurFeaturePkg.ID), runBlocking { rig.repository.runIntervals() })
    }

    @Test
    fun `广播触发只跑订阅了该 action 的模块，一秒内不重复`() {
        val rig = Rig(tmp)
        assertEquals(
            AnurInstallResult.Installed::class,
            installBackground(rig, listOf("manual", "broadcast:android.intent.action.BATTERY_CHANGED"))::class,
        )
        assertTrue(runBlocking { rig.repository.runBroadcast("android.intent.action.SCREEN_ON", emptySet()) }.isEmpty())
        assertTrue("没订阅的广播不跑入口", rig.executor.hostCalls.isEmpty())

        assertEquals(
            listOf(AnurFeaturePkg.ID),
            runBlocking { rig.repository.runBroadcast("android.intent.action.BATTERY_CHANGED", emptySet()) },
        )
        val calls = rig.executor.hostCalls.size
        assertTrue(rig.executor.hostCalls.isNotEmpty())
        assertTrue("一秒内的重复广播限流", runBlocking { rig.repository.runBroadcast("android.intent.action.BATTERY_CHANGED", emptySet()) }.isEmpty())
        assertEquals(calls, rig.executor.hostCalls.size)
        rig.now += AnurBroadcastPolicy.MIN_GAP_MS
        assertEquals(
            listOf(AnurFeaturePkg.ID),
            runBlocking { rig.repository.runBroadcast("android.intent.action.BATTERY_CHANGED", emptySet()) },
        )
        assertEquals(AnurModuleState.IDLE, rig.store.record(AnurFeaturePkg.ID)!!.status.moduleState)
    }

    @Test
    fun `广播触发器写了 category 就按 category 匹配`() {
        val rig = Rig(tmp)
        assertEquals(
            AnurInstallResult.Installed::class,
            installBackground(rig, listOf("manual", "broadcast:android.intent.action.POWER_TRACE:com.example.POWER"))::class,
        )
        assertTrue(runBlocking { rig.repository.runBroadcast("android.intent.action.POWER_TRACE", emptySet()) }.isEmpty())
        assertTrue(runBlocking { rig.repository.runBroadcast("android.intent.action.POWER_TRACE", setOf("com.example.OTHER")) }.isEmpty())
        assertEquals(
            listOf(AnurFeaturePkg.ID),
            runBlocking { rig.repository.runBroadcast("android.intent.action.POWER_TRACE", setOf("com.example.OTHER", "com.example.POWER")) },
        )
    }

    @Test
    fun `广播限流与匹配的纯规则`() {
        assertTrue(AnurBroadcastPolicy.shouldRun(lastRunAtMs = null, now = 0, inFlight = false))
        assertFalse(AnurBroadcastPolicy.shouldRun(1_000, 1_999, inFlight = false))
        assertTrue(AnurBroadcastPolicy.shouldRun(1_000, 2_000, inFlight = false))
        assertFalse("上一次没跑完不排队", AnurBroadcastPolicy.shouldRun(lastRunAtMs = null, now = 5, inFlight = true))

        val triggers = listOf("manual", "boot", "interval:30m", "broadcast:a.b.C:d.e", "broadcast:a.b.OTHER")
        assertTrue(AnurBroadcastPolicy.matches(triggers, "a.b.C", setOf("d.e")))
        assertTrue(AnurBroadcastPolicy.matches(triggers, "a.b.C", setOf("x", "d.e")))
        assertFalse(AnurBroadcastPolicy.matches(triggers, "a.b.C", emptySet()))
        assertFalse(AnurBroadcastPolicy.matches(triggers, "a.b.c", emptySet()))
        assertFalse(AnurBroadcastPolicy.matches(triggers, "a.b", emptySet()))
        assertTrue("没写 category 的触发器只认 action", AnurBroadcastPolicy.matches(triggers, "a.b.OTHER", emptySet()))
        assertFalse(AnurBroadcastPolicy.matches(listOf("manual"), "a.b.C", emptySet()))
        assertFalse(AnurBroadcastPolicy.matches(triggers, null, emptySet()))
    }

    @Test
    fun `开机触发：纯 L0 模块后台运行`() {
        val rig = Rig(tmp)
        assertEquals(AnurInstallResult.Installed::class, installBackground(rig, listOf("manual", "boot"))::class)
        assertTrue(rig.repository.hasBootModules())
        assertEquals(emptyList<String>(), runBlocking { rig.repository.runBoot() })
        assertTrue("入口脚本执行过", rig.executor.hostCalls.isNotEmpty())
        assertEquals(AnurModuleState.IDLE, rig.store.record(AnurFeaturePkg.ID)!!.status.moduleState)
        assertEquals("开机跳过时不该写审计", 0, rig.audit.entries().count { it.tag == "trigger.boot" })
    }

    @Test
    fun `开机触发：声明了写能力的模块在权限源不可用时跳过并写审计`() {
        val rig = Rig(tmp)
        assertEquals(
            AnurInstallResult.Installed::class,
            installBackground(rig, listOf("manual", "boot"), capabilities = listOf("ui.toast", "settings.global.write"))::class,
        )
        rig.executor.availability = AnurAvailability(shizuku = false, root = false, sdkInt = 34)
        assertEquals(listOf(AnurFeaturePkg.ID), runBlocking { rig.repository.runBoot() })
        assertTrue("权限源不在，一条能力都不该调", rig.executor.hostCalls.isEmpty())
        val entry = rig.audit.entries().single { it.tag == "trigger.boot" }
        assertEquals(AnurDecision.DENY_UNAVAILABLE, entry.decision)
        assertEquals(AnurFeaturePkg.ID, entry.moduleId)
        assertTrue(entry.detail.contains("settings.global.write"))

        // 权限源回来了就照常后台运行（DAEMON 模式只放行 L0，入口里的 toast）
        rig.executor.availability = AnurAvailability(shizuku = true, root = false, sdkInt = 34)
        assertEquals(emptyList<String>(), runBlocking { rig.repository.runBoot() })
        assertTrue(rig.executor.hostCalls.isNotEmpty())
        assertEquals(AnurModuleState.IDLE, rig.store.record(AnurFeaturePkg.ID)!!.status.moduleState)
    }

    @Test
    fun `没有 boot 模块、或模块已停用时开机触发不排队`() {
        val rig = Rig(tmp)
        installBackground(rig, listOf("manual", "interval:1h"))
        assertFalse(rig.repository.hasBootModules())
        assertEquals(emptyList<String>(), runBlocking { rig.repository.runBoot() })

        // 同 id 换触发器重装：manual 是清单的最低要求，boot 只是追加项
        val reinstalled = installBackground(rig, listOf("manual", "boot"))
        assertTrue("同 id 换触发器重装应当替换旧记录：$reinstalled", reinstalled is AnurInstallResult.Installed)
        assertTrue(rig.repository.hasBootModules())
        rig.repository.enable(AnurFeaturePkg.ID, false)
        assertFalse(rig.repository.hasBootModules())
        assertTrue(runBlocking { rig.repository.runBoot() }.isEmpty())
    }

    @Test
    fun `卡片参数回写：按清单校验、保存到入口、重开会话后生效`() {
        val rig = Rig(tmp)
        assertEquals(
            AnurInstallResult.Installed::class,
            install(
                rig,
                AnurFeaturePkg.manifest(params = AnurFeaturePkg.PARAMS),
                extra = mapOf("main.js" to AnurFeaturePkg.PARAM_MAIN_JS.toByteArray()),
            )::class,
        )
        rig.repository.openSession(AnurFeaturePkg.ID)
        assertEquals("1|均衡", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)

        val applied = rig.repository.applyCardParam(AnurFeaturePkg.ID, "main", "level", "3")
        assertTrue("应当重开会话，实际：$applied", applied is AnurSessionResult.Opened)
        assertEquals("3|均衡", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)
        assertEquals(mapOf("level" to "3"), rig.store.record(AnurFeaturePkg.ID)!!.faceParams["main"])

        assertTrue(rig.repository.applyCardParam(AnurFeaturePkg.ID, "main", "level", "9") is AnurSessionResult.Failed)
        assertTrue(rig.repository.applyCardParam(AnurFeaturePkg.ID, "main", "level", "x") is AnurSessionResult.Failed)
        assertTrue(rig.repository.applyCardParam(AnurFeaturePkg.ID, "main", "mode", "极速") is AnurSessionResult.Failed)
        assertTrue(rig.repository.applyCardParam(AnurFeaturePkg.ID, "main", "nope", "1") is AnurSessionResult.Failed)
        assertTrue(rig.repository.applyCardParam(AnurFeaturePkg.ID, "ghost", "level", "1") is AnurSessionResult.Failed)
        assertEquals("写坏的值不落盘", mapOf("level" to "3"), rig.store.record(AnurFeaturePkg.ID)!!.faceParams["main"])
        assertEquals("会话还在，没被失败的回写关掉", "3|均衡", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)
    }

    @Test
    fun `深链参数整单写入：未声明的与不合法的丢弃，其余覆盖入口参数`() {
        val rig = Rig(tmp)
        install(
            rig,
            AnurFeaturePkg.manifest(params = AnurFeaturePkg.PARAMS),
            extra = mapOf("main.js" to AnurFeaturePkg.PARAM_MAIN_JS.toByteArray()),
        )
        val applied = rig.repository.applyParams(
            AnurFeaturePkg.ID,
            "main",
            mapOf("level" to "2", "mode" to "性能", "nope" to "x", "bad" to "y"),
        )
        assertTrue(applied is AnurSessionResult.Opened)
        assertEquals("2|性能", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)
        assertEquals(mapOf("level" to "2", "mode" to "性能"), rig.store.record(AnurFeaturePkg.ID)!!.faceParams["main"])
        assertTrue(rig.repository.applyParams(AnurFeaturePkg.ID, "ghost", emptyMap()) is AnurSessionResult.Failed)
        assertTrue(rig.repository.applyParams("com.example.nope", "main", emptyMap()) is AnurSessionResult.Failed)
    }

    @Test
    fun `装机记录变化通知（广播接收器据此对账）`() {
        val rig = Rig(tmp)
        val seen = ArrayList<List<AnurModuleRecord>>()
        rig.repository.onRecordsChanged = { seen += it }
        installBackground(rig, listOf("manual", "boot"))
        assertTrue("通知带上了装机记录", seen.any { records -> records.any { it.id == AnurFeaturePkg.ID } })
        rig.repository.onRecordsChanged = null
    }

    @Test
    fun `安装带自检的模块，装完即实测`() {
        val rig = Rig(tmp)
        val result = install(
            rig,
            AnurFeaturePkg.manifest(selftest = true),
            extra = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray(), "selftest.js" to AnurFeaturePkg.selftestJs()),
        )
        assertTrue("应当安装成功，实际：$result", result is AnurInstallResult.Installed)
        val record = rig.repository.modules.value.single()
        assertEquals(AnurFeaturePkg.ID, record.id)
        assertEquals(listOf("manual"), record.triggers)
        assertNotNull("装完就该有自检结果", record.selftest)
        assertTrue(record.selftest!!.ok)
        assertEquals(AnurModuleState.IDLE, record.status.moduleState)
    }

    @Test
    fun `升级保留同意过的 L1 与停用状态，新加的 L1 要重新同意`() {
        val rig = Rig(tmp)
        val first = install(
            rig,
            AnurFeaturePkg.manifest(capabilities = listOf("settings.global.write", "ui.toast")),
            l1 = setOf("settings.global.write"),
        )
        assertTrue(first is AnurInstallResult.Installed)
        rig.repository.enable(AnurFeaturePkg.ID, false)

        // 新版本多声明一个 L1 能力（设一路音量），版本号升到 1.1.0
        val next = AnurFeaturePkg.manifest(capabilities = listOf("settings.global.write", "media.volume", "ui.toast"))
            .toString(Charsets.UTF_8)
            .replace("\"version\":\"1.0.0\"", "\"version\":\"1.1.0\"")
        val upgraded = install(rig, next.toByteArray())
        assertTrue("升级应当成功，实际：$upgraded", upgraded is AnurInstallResult.Installed)
        assertTrue("同 id 再装是替换旧版", (upgraded as AnurInstallResult.Installed).replaced)
        assertEquals(1, rig.repository.modules.value.size)
        assertEquals("旧包文件要清掉", 1, File(tmp, "modules/modules").listFiles { f -> f.extension == "anur" }!!.size)
        val record = rig.store.record(AnurFeaturePkg.ID)!!
        assertEquals("1.1.0", record.version)
        assertEquals("旧版同意过的 L1 保留，新加的不算同意", listOf("settings.global.write"), record.l1Consented)
        assertFalse("用户停用的模块，升级不替他重新启用", record.status.enabled)
        assertEquals(AnurModuleState.DISABLED, record.status.moduleState)
    }

    @Test
    fun `随包示例该不该装：没装要装，旧版本升级，其余不动`() {
        assertTrue(AnurBuiltinPins.shouldInstall(null, "1.2.0"))
        assertTrue(AnurBuiltinPins.shouldInstall("1.1.0", "1.2.0"))
        assertTrue("预发布排在正式版之前", AnurBuiltinPins.shouldInstall("1.2.0-beta.1", "1.2.0"))
        assertFalse("同版本不动", AnurBuiltinPins.shouldInstall("1.2.0", "1.2.0"))
        assertFalse("不替用户降级", AnurBuiltinPins.shouldInstall("1.3.0", "1.2.0"))
        assertFalse("装机记录的版本号读不懂就不动", AnurBuiltinPins.shouldInstall("v1.1", "1.2.0"))
        assertFalse("随包版本号读不懂也不动", AnurBuiltinPins.shouldInstall("1.1.0", "v1.2"))
    }

    @Test
    fun `仓库条目的整包哈希命中固定表才能用随包资产；没有命中就没有`() {
        assertEquals("perf-mode.anur", AnurBuiltinPins.assetNameFor("9d77f90fa15576be5e56a1fc72de0ddeed35b6685d6d78f21b0d048d294933b4"))
        assertEquals("battery-report.anur", AnurBuiltinPins.assetNameFor("0cb23aa13fa3297f0b3fbd674472f1424c860395bda69bbf8daa43cf4b8f5c08"))
        assertNull("大写 / 不全 / 未登记的哈希都不命中", AnurBuiltinPins.assetNameFor("9D77F90F"))
        assertNull(AnurBuiltinPins.assetNameFor("0".repeat(64)))
    }

    @Test
    fun `随包字节必须与仓库登记的字节数和 SHA-256 同时一致才当作登记的那个包`() {
        val main = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray())
        val bytes = AnurFeaturePkg.build(AnurFeaturePkg.manifest(capabilities = listOf("ui.toast")), main)
        val mismatched = AnurFeaturePkg.build(
            AnurFeaturePkg.manifest(capabilities = listOf("ui.toast")).toString(Charsets.UTF_8)
                .replace("\"id\":\"${AnurFeaturePkg.ID}\"", "\"id\":\"com.example.other\"").toByteArray(),
            main,
        )
        val entry = com.abyss.tools.core.anur.AnurRegistryEntry(
            id = AnurFeaturePkg.ID, name = "演示模块", version = "1.0.0", kind = "toy", category = "toy", summary = "s",
            author = com.abyss.tools.core.anur.AnurRegistryAuthor("测试作者", AnurFeaturePkg.authorKey),
            capabilities = listOf("ui.toast"), risk = "L0", minApp = "0.12.80", official = false, builtin = false,
            source = "https://github.com/abyss-tool/Abyss-Tools",
            download = com.abyss.tools.core.anur.AnurRegistryDownload(
                "https://github.com/abyss-tool/Abyss-Modules/releases/download/x/x.anur",
                com.abyss.tools.core.anur.AnurHashes.sha256Hex(bytes), bytes.size.toLong(),
            ),
            publishedAt = "2027-01-01",
        )
        assertArrayEquals(bytes, acceptBundled(bytes, entry))
        assertNull("内容不同", acceptBundled("BUNDLEX".toByteArray(), entry))
        assertNull("字节数不同", acceptBundled("BUNDLED!".toByteArray(), entry.copy(download = entry.download.copy(sizeBytes = 99))))
        assertNull("哈希登记不同", acceptBundled(bytes, entry.copy(download = entry.download.copy(sha256 = "0".repeat(64)))))
        // 随包字节同样要过「包内清单 ↔ 条目」比对（与下载路径同一道关）
        assertNull("包内 id 与登记不一致", acceptBundled(mismatched, entry))
    }

    @Test
    fun `随包示例：首启装好，同版本不重装，旧版本升级，更新的不降级`() {
        val rig = Rig(tmp)
        val assets = HashMap<String, ByteArray>()
        val warnings = ArrayList<String>()
        fun sync() = AnurBuiltinPins.installInto(
            store = rig.store,
            repository = rig.repository,
            readAsset = { assets.getValue(it) },
            warn = { file, _ -> warnings += file },
        )
        fun pkg(id: String, version: String): ByteArray {
            val manifest = AnurFeaturePkg.manifest(capabilities = listOf("settings.global.write", "ui.toast"))
                .toString(Charsets.UTF_8)
                .replace("\"id\":\"${AnurFeaturePkg.ID}\"", "\"id\":\"$id\"")
                .replace("\"version\":\"1.0.0\"", "\"version\":\"$version\"")
            return AnurFeaturePkg.build(manifest.toByteArray(), mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray()))
        }
        assets["perf-mode.anur"] = pkg("abyss.sample.perfmode", "1.1.0")
        assets["battery-report.anur"] = pkg("abyss.sample.battery", "1.1.0")

        assertEquals("首启两个示例都装上", 2, sync())
        assertEquals(
            setOf("abyss.sample.perfmode", "abyss.sample.battery"),
            rig.repository.modules.value.map { it.id }.toSet(),
        )
        rig.now += 1_000
        assertEquals("同版本不动", 0, sync())
        assertEquals("不重装就不会刷新装机时间", 0L, rig.store.record("abyss.sample.perfmode")!!.installedAtMs)

        rig.repository.grantL1("abyss.sample.perfmode", listOf("settings.global.write"))
        rig.repository.enable("abyss.sample.perfmode", false)
        assets["perf-mode.anur"] = pkg("abyss.sample.perfmode", "1.2.0")
        assertEquals("旧版本升级到随包版本", 1, sync())
        val upgraded = rig.store.record("abyss.sample.perfmode")!!
        assertEquals("1.2.0", upgraded.version)
        assertEquals("同意过的 L1 跟着升级保留", listOf("settings.global.write"), upgraded.l1Consented)
        assertFalse("停用状态跟着升级保留", upgraded.status.enabled)

        assertTrue(
            "用户自己装的更新版本不被随包版本覆盖",
            rig.repository.install(pkg("abyss.sample.perfmode", "1.3.0")) is AnurInstallResult.Installed,
        )
        assertEquals(0, sync())
        assertEquals("1.3.0", rig.store.record("abyss.sample.perfmode")!!.version)

        assets["battery-report.anur"] = "这不是模块包".toByteArray()
        assertEquals("随包损坏只是不装，不抛", 0, sync())
        assertEquals(listOf("battery-report.anur"), warnings)
    }

    @Test
    fun `固定表接进装配后，随包示例按内置信任装机`() {
        val rig = Rig(tmp)
        val main = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray())
        val bundled = AnurFeaturePkg.build(AnurFeaturePkg.manifest(), main)
        val pinned = AnurModuleRepository(
            store = rig.store,
            gateway = rig.gateway,
            executor = rig.executor,
            reverts = rig.reverts,
            crashGuard = rig.crashGuard,
            bus = rig.bus,
            pins = AnurPinTable { it == AnurHashes.sha256Hex(bundled) },
            clock = { rig.now },
            audit = rig.audit,
        )
        assertTrue(pinned.install(bundled) is AnurInstallResult.Installed)
        assertTrue("整包哈希命中固定表 → 内置信任", rig.store.record(AnurFeaturePkg.ID)!!.builtin)

        val other = AnurFeaturePkg.build(
            AnurFeaturePkg.manifest().toString(Charsets.UTF_8).replace("\"version\":\"1.0.0\"", "\"version\":\"1.0.1\"").toByteArray(),
            main,
        )
        assertTrue(pinned.install(other) is AnurInstallResult.Installed)
        assertFalse("哈希不在固定表里 → 只认作者签名", rig.store.record(AnurFeaturePkg.ID)!!.builtin)
    }

    @Test
    fun `随包自选模块：没装不替用户装，装了旧版本才按升级规则升级`() {
        val rig = Rig(tmp)
        val main = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray())
        fun bundledVersion(version: String): ByteArray {
            val manifest = AnurFeaturePkg.manifest().toString(Charsets.UTF_8)
                .replace("\"id\":\"${AnurFeaturePkg.ID}\"", "\"id\":\"abyss.sample.volume\"")
                .replace("\"version\":\"1.0.0\"", "\"version\":\"$version\"")
            return AnurFeaturePkg.build(manifest.toByteArray(), main)
        }
        val onlyVolume: (String) -> ByteArray = { file ->
            if (file == "volume.anur") bundledVersion("1.1.0") else throw java.io.FileNotFoundException(file)
        }
        val warnings = mutableListOf<String>()
        fun warn(file: String, error: Throwable) { warnings += file }

        // 没装过：自选模块一个都不装（其余随包资产读不到只记诊断）
        assertEquals(0, AnurBuiltinPins.installInto(rig.store, rig.repository, onlyVolume, { file, error -> warn(file, error) }))
        assertNull(rig.store.record("abyss.sample.volume"))

        // 用户装过 1.0.0：随包带来 1.1.0 → 升级
        assertTrue(rig.repository.install(bundledVersion("1.0.0")) is AnurInstallResult.Installed)
        assertEquals(1, AnurBuiltinPins.installInto(rig.store, rig.repository, onlyVolume, { file, error -> warn(file, error) }))
        assertEquals("1.1.0", rig.store.record("abyss.sample.volume")!!.version)

        // 同版本不再动；用户装的更新版本不降级
        assertEquals(0, AnurBuiltinPins.installInto(rig.store, rig.repository, onlyVolume, { file, error -> warn(file, error) }))
        assertTrue(rig.repository.install(bundledVersion("1.2.0")) is AnurInstallResult.Installed)
        assertEquals(0, AnurBuiltinPins.installInto(rig.store, rig.repository, onlyVolume, { file, error -> warn(file, error) }))
        assertEquals("1.2.0", rig.store.record("abyss.sample.volume")!!.version)
        assertTrue("读不到的资产只记诊断不抛", warnings.isNotEmpty())
    }

    @Test
    fun `模块存储落在仓库的存储目录里，卸载时一并清掉`() {
        val rig = Rig(tmp)
        install(
            rig,
            AnurFeaturePkg.manifest(),
            extra = mapOf("main.js" to """anur.action("save", function () { anur.store.set("count", "3"); return "saved"; });""".toByteArray()),
        )
        val saved = rig.repository.runAction(AnurFeaturePkg.ID, "save")
        assertTrue(saved.error, saved.ok)
        val kvDir = rig.store.kvDirectory()
        assertEquals("3", AnurKv.load(kvDir, AnurFeaturePkg.ID)["count"])

        assertTrue(rig.repository.uninstall(AnurFeaturePkg.ID))
        assertTrue(
            "卸载要连模块存储一起清掉，实际残留：${kvDir.listFiles()?.map { it.name }}",
            kvDir.listFiles()!!.isEmpty(),
        )
    }

    @Test
    fun `会话注册动作并运行，能力经网关放行`() {
        val rig = Rig(tmp)
        install(rig, AnurFeaturePkg.manifest())
        val session = (rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Opened).session
        assertEquals(setOf("quick", "boom", "write", "peek"), session.actions)
        rig.repository.closeSession(AnurFeaturePkg.ID)

        val r = rig.repository.runAction(AnurFeaturePkg.ID, "quick", mapOf("speed" to "9"))
        assertTrue(r.error, r.ok)
        assertEquals("ran:9", r.value)
        assertTrue(rig.executor.hostCalls.isEmpty())
        assertEquals(AnurModuleState.IDLE, rig.store.record(AnurFeaturePkg.ID)!!.status.moduleState)
    }

    @Test
    fun `L1 未同意被拒，补同意后成功并登记回滚票`() {
        val rig = Rig(tmp)
        install(rig, AnurFeaturePkg.manifest(capabilities = listOf("settings.global.write")))
        val denied = rig.repository.runAction(AnurFeaturePkg.ID, "write")
        assertFalse(denied.ok)
        assertTrue("应当提示同意，实际：${denied.error}", denied.error!!.contains("同意"))
        assertTrue("没同意就一条命令都不该发", rig.executor.commands.isEmpty())

        rig.repository.grantL1(AnurFeaturePkg.ID, listOf("settings.global.write"))
        val granted = rig.repository.runAction(AnurFeaturePkg.ID, "write")
        assertTrue(granted.error, granted.ok)
        assertEquals(
            listOf("settings get global mode", "settings put global mode 'night'"),
            rig.executor.commands,
        )
        val ticket = rig.reverts.forModule(AnurFeaturePkg.ID).single()
        assertEquals(listOf("settings put global mode 'old'"), ticket.restoreCommands)

        rig.now += 61_000
        val applied = runBlocking { rig.repository.applyDueReverts() }
        assertEquals(1, applied)
        assertTrue("到期执行恢复命令", rig.executor.commands.contains("settings put global mode 'old'"))
        assertTrue(rig.reverts.all().isEmpty())
    }

    @Test
    fun `回滚票不用等到期，按模块或全部都能立即恢复`() {
        val rig = Rig(tmp)
        install(rig, AnurFeaturePkg.manifest(capabilities = listOf("settings.global.write")))
        rig.repository.grantL1(AnurFeaturePkg.ID, listOf("settings.global.write"))
        assertTrue(rig.repository.runAction(AnurFeaturePkg.ID, "write").ok)
        assertEquals(1, rig.reverts.all().size)
        assertEquals("没到期的票心跳不处理", 0, runBlocking { rig.repository.applyDueReverts() })
        assertEquals("别的模块没有票", 0, runBlocking { rig.repository.restoreNow("other.module") })
        assertEquals(1, rig.reverts.all().size)

        assertEquals(1, runBlocking { rig.repository.restoreNow(AnurFeaturePkg.ID) })
        assertTrue("立即恢复执行恢复命令", rig.executor.commands.contains("settings put global mode 'old'"))
        assertTrue(rig.reverts.all().isEmpty())
        assertEquals("落盘的回滚票跟着销掉", 0, rig.store.loadReverts().size)
        assertEquals("没有票可恢复", 0, runBlocking { rig.repository.restoreAll() })

        assertTrue(rig.repository.runAction(AnurFeaturePkg.ID, "write").ok)
        assertEquals(1, runBlocking { rig.repository.restoreAll() })
        assertTrue(rig.reverts.all().isEmpty())
    }

    @Test
    fun `崩溃三次自动停用`() {
        val rig = Rig(tmp)
        install(rig, AnurFeaturePkg.manifest())
        repeat(2) {
            val r = rig.repository.runAction(AnurFeaturePkg.ID, "boom")
            assertFalse(r.ok)
            assertEquals(AnurModuleState.CRASHED, rig.store.record(AnurFeaturePkg.ID)!!.status.moduleState)
        }
        assertFalse(rig.repository.runAction(AnurFeaturePkg.ID, "boom").ok)
        val record = rig.store.record(AnurFeaturePkg.ID)!!
        assertEquals("第三次就该自动停用", AnurModuleState.DISABLED, record.status.moduleState)
        assertFalse(record.status.enabled)
        val blocked = rig.repository.runAction(AnurFeaturePkg.ID, "quick")
        assertTrue(blocked.error!!.contains("停用"))
    }

    @Test
    fun `总线订阅与事件分发`() {
        val rig = Rig(tmp)
        install(
            rig,
            AnurFeaturePkg.manifest(capabilities = listOf("ui.toast", "bus.subscribe", "bus.emit")),
            extra = mapOf("main.js" to AnurFeaturePkg.BUS_MAIN_JS.toByteArray()),
        )
        val r = rig.repository.runAction(AnurFeaturePkg.ID, "peek")
        assertTrue(r.error, r.ok)
        assertEquals("null", r.value)
        rig.repository.dispatchBusMessage("${AnurFeaturePkg.ID}:tick", AnurFeaturePkg.ID, """{"hello":"world"}""")
        assertEquals("""{"hello":"world"}""", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)
    }

    @Test
    fun `间隔触发只跑声明 interval 的模块，L0 在后台放行`() {
        val rig = Rig(tmp)
        install(
            rig,
            AnurFeaturePkg.manifest(triggers = listOf("manual", "interval:30m")),
            extra = mapOf("main.js" to AnurFeaturePkg.INTERVAL_MAIN_JS.toByteArray()),
        )
        assertTrue(AnurIntervalPlan.isNeeded(rig.repository.modules.value))
        val ran = runBlocking { rig.repository.runIntervals() }
        assertEquals(listOf(AnurFeaturePkg.ID), ran)
        assertTrue("入口脚本执行过（后台放行 L0）", rig.executor.hostCalls.isNotEmpty())
        assertEquals(AnurModuleState.IDLE, rig.store.record(AnurFeaturePkg.ID)!!.status.moduleState)
    }

    @Test
    fun `没有间隔模块时不需要调度，周期抬到系统下限`() {
        val rig = Rig(tmp)
        install(rig, AnurFeaturePkg.manifest())
        assertFalse(AnurIntervalPlan.isNeeded(rig.repository.modules.value))
        assertEquals(AnurScheduling.MIN_WORK_PERIOD_MS, AnurIntervalPlan.periodMs("interval:1m"))
        assertEquals(1_800_000L, AnurIntervalPlan.periodMs("interval:30m"))
        assertEquals(AnurScheduling.MIN_WORK_PERIOD_MS, AnurIntervalPlan.periodMs("manual"))
        val empty = runBlocking { rig.repository.runIntervals() }
        assertTrue(empty.isEmpty())
    }

    @Test
    fun `停用与卸载`() {
        val rig = Rig(tmp)
        install(rig, AnurFeaturePkg.manifest())
        rig.repository.enable(AnurFeaturePkg.ID, false)
        assertFalse(rig.repository.modules.value.single().status.enabled)
        val blocked = rig.repository.runAction(AnurFeaturePkg.ID, "quick")
        assertTrue(blocked.error!!.contains("停用"))
        rig.repository.enable(AnurFeaturePkg.ID, true)
        assertTrue(rig.repository.runAction(AnurFeaturePkg.ID, "quick").ok)
        assertTrue(rig.repository.uninstall(AnurFeaturePkg.ID))
        assertTrue(rig.repository.modules.value.isEmpty())
        assertTrue(rig.repository.runAction(AnurFeaturePkg.ID, "quick").error!!.contains("没有安装"))
    }

    @Test
    fun `损坏包与未知模块的人话错误`() {
        val rig = Rig(tmp)
        assertTrue(rig.repository.openSession("com.example.nope") is AnurSessionResult.Failed)
        val bytes = AnurFeaturePkg.build(AnurFeaturePkg.manifest())
        val tampered = bytes.copyOf().also { it[it.size - 12] = (it[it.size - 12] + 1).toByte() }
        val rejected = rig.repository.install(tampered)
        assertTrue(rejected !is AnurInstallResult.Installed)
    }

    // ── 降级链（运行前定方案）──────────────────────────────────────────────

    /** 没有任何权限源的设备：shell 类能力在这台设备上用不了。 */
    private fun noProvider(rig: Rig) {
        rig.executor.availability = AnurAvailability(shizuku = false, root = false, sdkInt = 34)
    }

    private fun installFallback(rig: Rig, action: String, triggers: List<String> = listOf("manual"), mainJs: String = AnurFeaturePkg.PARAM_MAIN_JS) {
        val result = install(
            rig,
            AnurFeaturePkg.manifest(
                capabilities = listOf("ui.toast", "settings.global.write"),
                triggers = triggers,
                params = AnurFeaturePkg.PARAMS,
                fallback = """{"on":"settings.global.write","do":"$action","params":{"mode":"性能"}}""",
            ),
            extra = mapOf("main.js" to mainJs.toByteArray()),
        )
        assertTrue("应当安装成功，实际：$result", result is AnurInstallResult.Installed)
    }

    @Test
    fun `降级链：核心能力不可用时按清单降级运行，脚本读到降级标记`() {
        val rig = Rig(tmp)
        noProvider(rig)
        installFallback(rig, "degrade")

        val session = (rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Opened).session
        assertEquals(AnurPlanAction.DEGRADE, session.plan.action)
        assertEquals("main", session.faceId)
        assertEquals("settings.global.write", session.host.degrade?.missingTag)
        assertTrue(session.host.degrade!!.reason.contains("需要 Shizuku 或 Root"))
        // 清单 fallback.params 随降级一起生效（按参数 schema 校验过）
        assertEquals("性能", session.host.params["mode"])
        val self = rig.repository.runAction(AnurFeaturePkg.ID, "self")
        assertTrue(self.error, self.ok)
        assertEquals("true|settings.global.write|", self.value.toString().substringBefore("核心能力"))
        assertTrue(self.value.toString().endsWith("以降级模式运行|main"))
        val entry = rig.audit.entries().first { it.tag == "plan.degrade" }
        assertEquals(AnurDecision.ALLOW, entry.decision)
        assertEquals("settings.global.write", entry.argSummary)

        // 权限源回来后：方案回到正常，降级参数不再强加，脚本读到 degraded=false
        rig.executor.availability = AnurAvailability(shizuku = true, sdkInt = 34)
        val again = (rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Opened).session
        assertEquals(AnurPlanAction.RUN, again.plan.action)
        assertEquals("均衡", again.host.params["mode"])
        assertEquals("false|null|null|main", rig.repository.runAction(AnurFeaturePkg.ID, "self").value)
    }

    @Test
    fun `降级链：清单声明停止时明确失败并写审计，不计入崩溃隔离`() {
        val rig = Rig(tmp)
        noProvider(rig)
        installFallback(rig, "abort")

        val failed = rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Failed
        assertTrue(failed.reason, failed.reason.startsWith("无法运行：核心能力「settings.global.write」在当前设备不可用"))
        assertTrue(failed.reason.contains("模块声明了遇到这种情况就停止"))
        assertEquals(AnurDecision.DENY_UNAVAILABLE, rig.audit.entries().first { it.tag == "plan.abort" }.decision)
        val status = rig.store.record(AnurFeaturePkg.ID)!!.status
        assertTrue("定方案失败不是脚本崩溃", status.state != AnurModuleState.CRASHED.name && status.enabled)
        assertFalse("动作同样跑不起来", rig.repository.runAction(AnurFeaturePkg.ID, "quick").ok)
    }

    @Test
    fun `降级链：后台触发同样先定方案，声明停止的模块这一轮不跑`() {
        val rig = Rig(tmp)
        noProvider(rig)
        installFallback(rig, "abort", triggers = listOf("manual", "interval:30m"), mainJs = AnurFeaturePkg.INTERVAL_MAIN_JS)

        assertTrue(runBlocking { rig.repository.runIntervals() }.isEmpty())
        assertTrue(rig.executor.hostCalls.isEmpty())
        assertTrue(rig.audit.entries().any { it.tag == "plan.abort" })
    }

    @Test
    fun `降级链：声明换入口时改从另一个入口运行，参数仍按用户点开的入口保存`() {
        val rig = Rig(tmp)
        noProvider(rig)
        installFallback(rig, "switch")

        val session = (rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Opened).session
        assertEquals(AnurPlanAction.SWITCH, session.plan.action)
        assertEquals("quick", session.faceId)
        assertTrue(session.plan.reason.contains("改从入口「快跑」运行"))
        assertEquals("true|settings.global.write|", rig.repository.runAction(AnurFeaturePkg.ID, "self").value.toString().substringBefore("核心能力"))

        // 卡片控件回写：参数存在用户点开的 main 入口下，换入口运行时照样生效
        val reopened = rig.repository.applyCardParam(AnurFeaturePkg.ID, "main", "level", "2") as AnurSessionResult.Opened
        assertEquals("quick", reopened.session.faceId)
        assertEquals("2", reopened.session.host.params["level"])
        assertEquals(mapOf("level" to "2"), rig.store.record(AnurFeaturePkg.ID)!!.faceParams["main"])
    }

    @Test
    fun `降级链：自检不参与定方案，没有权限源也照常实测`() {
        val rig = Rig(tmp)
        noProvider(rig)
        val result = install(
            rig,
            AnurFeaturePkg.manifest(
                capabilities = listOf("ui.toast", "settings.global.write"),
                selftest = true,
                fallback = """{"on":"settings.global.write","do":"abort"}""",
            ),
            extra = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray(), "selftest.js" to AnurFeaturePkg.selftestJs()),
        )
        assertTrue(result is AnurInstallResult.Installed)
        assertTrue("自检是量设备的尺子，不能被降级方案拦掉", rig.repository.modules.value.single().selftest!!.ok)
        assertTrue(rig.audit.entries().none { it.tag.startsWith("plan.") })
    }

    @Test
    fun `没有声明 fallback 的模块不定方案，照常运行`() {
        val rig = Rig(tmp)
        noProvider(rig)
        install(rig, AnurFeaturePkg.manifest(capabilities = listOf("ui.toast", "settings.global.write")))
        val session = (rig.repository.openSession(AnurFeaturePkg.ID) as AnurSessionResult.Opened).session
        assertEquals(AnurPlanAction.RUN, session.plan.action)
        assertTrue(rig.audit.entries().none { it.tag.startsWith("plan.") })
    }

    // ── 图标与参数预设 ─────────────────────────────────────────────────────

    /** 过得了安装器 PNG 魔数检查的最小图片字节：签名 + IHDR（宽高）+ IEND 尾。 */
    private fun fakePng(width: Int, height: Int): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        write(byteArrayOf(0, 0, 0, 13))
        write("IHDR".toByteArray())
        write(ByteBuffer.allocate(4).putInt(width).array())
        write(ByteBuffer.allocate(4).putInt(height).array())
        write(ByteArray(9))
        write(byteArrayOf(0x49, 0x45, 0x4E, 0x44.toByte(), 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()))
    }.toByteArray()

    @Test
    fun `图标：优先包内 icon_png，其次清单 ui_icon 指向的 PNG，都没有返回空`() {
        val png = fakePng(96, 96)
        val alt = fakePng(48, 48)

        val packed = Rig(File(tmp, "packed"))
        install(packed, AnurFeaturePkg.manifest(), extra = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray(), "icon.png" to png))
        assertTrue(packed.repository.icon(AnurFeaturePkg.ID)!!.contentEquals(png))

        val hinted = Rig(File(tmp, "hinted"))
        install(
            hinted,
            AnurFeaturePkg.manifest(ui = """{"icon":"actions/alt.png"}"""),
            extra = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray(), "actions/alt.png" to alt),
        )
        assertTrue(hinted.repository.icon(AnurFeaturePkg.ID)!!.contentEquals(alt))

        val blank = Rig(File(tmp, "blank"))
        // 清单 ui.icon 指向的不是 PNG：安装器只验 PNG 魔数，不拦别的文件；图标接口必须拒绝把它交给解码器
        install(
            blank,
            AnurFeaturePkg.manifest(ui = """{"icon":"actions/alt.png"}"""),
            extra = mapOf("main.js" to AnurFeaturePkg.MAIN_JS.toByteArray(), "actions/alt.png" to "<svg/>".toByteArray()),
        )
        assertNull(blank.repository.icon(AnurFeaturePkg.ID))
        assertNull("没有装的模块没有图标", blank.repository.icon("com.example.nope"))
    }

    @Test
    fun `参数预设：整组写入当前入口并重开会话，预设没写到的参数保持不变`() {
        val rig = Rig(tmp)
        install(
            rig,
            AnurFeaturePkg.manifest(
                params = AnurFeaturePkg.PARAMS,
                instances = """[{"id":"fast","name":"性能","params":{"mode":"性能","level":"3"}},{"id":"calm","name":"安静","params":{"level":"0"}}]""",
            ),
            extra = mapOf("main.js" to AnurFeaturePkg.PARAM_MAIN_JS.toByteArray()),
        )
        assertEquals("1|均衡", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)

        rig.repository.applyInstance(AnurFeaturePkg.ID, "main", "fast") as AnurSessionResult.Opened
        assertEquals("3|性能", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)
        assertEquals(mapOf("level" to "3", "mode" to "性能"), rig.store.record(AnurFeaturePkg.ID)!!.faceParams["main"])

        rig.repository.applyInstance(AnurFeaturePkg.ID, "main", "calm") as AnurSessionResult.Opened
        assertEquals("0|性能", rig.repository.runAction(AnurFeaturePkg.ID, "peek").value)

        val missing = rig.repository.applyInstance(AnurFeaturePkg.ID, "main", "nope") as AnurSessionResult.Failed
        assertTrue(missing.reason, missing.reason.contains("没有预设「nope」"))
    }
}
