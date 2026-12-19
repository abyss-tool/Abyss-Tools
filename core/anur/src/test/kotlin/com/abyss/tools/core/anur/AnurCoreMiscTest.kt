package com.abyss.tools.core.anur

import com.abyss.tools.core.anur.AnurInstallResult.Installed
import com.abyss.tools.core.anur.AnurInstallResult.Rejected
import com.abyss.tools.core.anur.AnurModuleStore.OpenResult.Broken
import com.abyss.tools.core.anur.AnurModuleStore.OpenResult.Missing
import com.abyss.tools.core.anur.AnurModuleStore.OpenResult.Open
import com.abyss.tools.core.anur.AnurTestPackages.MAIN_JS
import com.abyss.tools.core.anur.AnurTestPackages.OTHER_AUTHOR
import com.abyss.tools.core.anur.AnurTestPackages.a
import com.abyss.tools.core.anur.AnurTestPackages.build
import com.abyss.tools.core.anur.AnurTestPackages.j
import com.abyss.tools.core.anur.AnurTestPackages.manifest
import com.abyss.tools.core.anur.AnurTestPackages.writerManifest
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 状态机、崩溃隔离、总线、分享链接、降级链、自检、触发器、存储：各管一摊的纯逻辑部件。 */
class AnurCoreMiscTest {

    private val tmp: File = Files.createTempDirectory("anur-test").toFile()

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private fun m(overrides: Map<String, JsonElement> = emptyMap(), drop: Set<String> = emptySet()): AnurManifest =
        (AnurManifestParser.parse(manifest(AnurTestPackages.o("{}") + overrides, drop)) as AnurManifestParseResult.Ok).manifest

    private val id = "com.example.toy.demo"

    // ── 生命周期与崩溃隔离 ─────────────────────────────────────────────────

    @Test
    fun `生命周期状态机`() {
        var s: AnurModuleState? = null
        s = AnurLifecycle.next(s, AnurLifecycleEvent.INSTALL)
        assertEquals(AnurModuleState.INSTALLING, s)
        s = AnurLifecycle.next(s, AnurLifecycleEvent.VERIFIED)
        assertEquals(AnurModuleState.VERIFIED, s)
        s = AnurLifecycle.next(s, AnurLifecycleEvent.START)
        assertEquals(AnurModuleState.RUNNING, s)
        s = AnurLifecycle.next(s, AnurLifecycleEvent.FINISH_OK)
        assertEquals(AnurModuleState.IDLE, s)
        s = AnurLifecycle.next(s, AnurLifecycleEvent.START)
        s = AnurLifecycle.next(s, AnurLifecycleEvent.FINISH_ERROR)
        assertEquals(AnurModuleState.CRASHED, s)
        assertEquals("崩溃之后还能重跑", AnurModuleState.RUNNING, AnurLifecycle.next(s, AnurLifecycleEvent.START))
        assertEquals(AnurModuleState.DISABLED, AnurLifecycle.next(AnurModuleState.RUNNING, AnurLifecycleEvent.CRASH_LIMIT))
        assertEquals(AnurModuleState.DISABLED, AnurLifecycle.next(AnurModuleState.CRASHED, AnurLifecycleEvent.CRASH_LIMIT))
        assertEquals(AnurModuleState.IDLE, AnurLifecycle.next(AnurModuleState.DISABLED, AnurLifecycleEvent.ENABLE))
        assertNull(AnurLifecycle.next(AnurModuleState.DISABLED, AnurLifecycleEvent.START))
        assertNull(AnurLifecycle.next(AnurModuleState.IDLE, AnurLifecycleEvent.ENABLE))
        assertNull(AnurLifecycle.next(AnurModuleState.IDLE, AnurLifecycleEvent.FINISH_OK))
        assertNull(AnurLifecycle.next(AnurModuleState.RUNNING, AnurLifecycleEvent.START))
        assertNull(AnurLifecycle.next(AnurModuleState.INSTALLING, AnurLifecycleEvent.START))
        assertNull(AnurLifecycle.next(AnurModuleState.VERIFIED, AnurLifecycleEvent.INSTALL))
        assertEquals(AnurModuleState.IDLE, AnurLifecycle.installed())
        val status = AnurModuleStatus()
        assertEquals(AnurModuleState.IDLE, status.moduleState)
        assertTrue(status.enabled)
        assertEquals(AnurModuleState.RUNNING, status.withState(AnurModuleState.RUNNING).moduleState)
        assertEquals(AnurModuleState.IDLE, AnurModuleStatus(state = "BOGUS").moduleState)
    }

    @Test
    fun `崩溃隔离：十分钟内三次就停用，窗口从第一次出错算起`() {
        var now = 0L
        val guard = AnurCrashGuard { now }
        assertEquals(AnurCrashGuard.Verdict.Tolerated(1, 3), guard.record("m"))
        now = 4 * 60_000
        assertEquals(AnurCrashGuard.Verdict.Tolerated(2, 3), guard.record("m"))
        now = 8 * 60_000
        assertEquals("每 4 分钟崩一次也算三次", AnurCrashGuard.Verdict.Disable, guard.record("m"))
        assertEquals(0, guard.countInWindow("m"))
        assertEquals(AnurCrashGuard.Verdict.Tolerated(1, 3), guard.record("m"))
        assertEquals("别的模块不受影响", AnurCrashGuard.Verdict.Tolerated(1, 3), guard.record("n"))
        now = 8 * 60_000 + 600_001
        assertEquals(AnurCrashGuard.Verdict.Tolerated(1, 3), guard.record("m"))
        guard.record("m")
        guard.reset("m")
        assertEquals(0, guard.countInWindow("m"))
        assertEquals("窗口滑过去就过期", 0, guard.countInWindow("n"))
        guard.forgetAll()
        assertEquals(0, guard.countInWindow("n"))
    }

    // ── 总线 ───────────────────────────────────────────────────────────────

    @Test
    fun `总线：命名空间、限速、订阅上限、连线图`() {
        var now = 0L
        val bus = AnurBus(clock = { now })
        assertEquals("com.a:tick", bus.namespaced("com.a", "tick"))
        assertEquals("com.b:tick", bus.namespaced("com.a", "com.b:tick"))
        assertTrue(bus.subscribe("com.a", "tick"))
        assertTrue("重复订阅幂等", bus.subscribe("com.a", "tick"))
        assertTrue(bus.subscribe("com.a", "com.b:tock"))
        assertFalse(bus.subscribe("com.a", "Bad Name"))
        assertEquals(setOf("com.a:tick", "com.b:tock"), bus.subscriptionsOf("com.a").toSet())
        repeat(16) { assertTrue(bus.subscribe("com.c", "e$it")) }
        assertFalse("单模块最多 16 个订阅", bus.subscribe("com.c", "e99"))
        runBlocking {
            val seen = ArrayList<AnurBusMessage>()
            val job = launch(Dispatchers.Unconfined) { bus.messages.collect { seen += it } }
            assertEquals(AnurBusResult.Published(1), bus.publish("com.b", "tock", "{}"))
            job.cancel()
            assertEquals(1, seen.size)
            assertEquals("com.b:tock", seen[0].event)
            assertEquals("tock", seen[0].shortName)
            assertEquals("com.b", seen[0].namespace)
            assertTrue(seen[0].matches("tock", "com.b"))
            assertTrue(seen[0].matches("com.b:tock", "com.a"))
            assertFalse(seen[0].matches("tock", "com.a"))
            fun rejected(result: AnurBusResult, contains: String) {
                assertTrue("应当被拒绝，实际：$result", result is AnurBusResult.Rejected)
                assertTrue((result as AnurBusResult.Rejected).reason.contains(contains))
            }
            rejected(bus.publish("com.b", "b:tick", "{}"), "命名空间")
            rejected(bus.publish("com.b", "tick", "x".repeat(4097)), "4097")
            repeat(29) { bus.publish("com.b", "tick", "{}") }
            rejected(bus.publish("com.b", "tick", "{}"), "30")
            now = 10_001
            assertEquals(AnurBusResult.Published(0), bus.publish("com.b", "tick", "{}"))
        }
        assertEquals(31L, bus.published)
        val wired = bus.links().first { it.event == "com.b:tock" }
        assertFalse(wired.dangling)
        assertEquals(listOf("com.b"), wired.publishers)
        assertEquals(listOf("com.a"), wired.subscribers)
        assertTrue("只有发布没有订阅的线是虚线", bus.links().first { it.event == "com.b:tick" }.dangling)
        assertTrue(bus.endpoints().containsAll(listOf("com.a", "com.b", "com.c")))
        bus.release("com.a")
        assertTrue(bus.subscriptionsOf("com.a").isEmpty())
        bus.forget("com.b")
        assertTrue(bus.links().none { it.event == "com.b:tick" })
        bus.reset()
        assertEquals(0L, bus.published)
        assertTrue(bus.links().isEmpty())
    }

    @Test
    fun `总线：连线图版本号只在图真的变了时加一`() {
        val bus = AnurBus()
        assertEquals(0L, bus.version.value)
        bus.subscribe("com.a", "tick")
        assertEquals("新订阅加一", 1L, bus.version.value)
        bus.subscribe("com.a", "tick")
        assertEquals("重复订阅不加", 1L, bus.version.value)
        bus.subscribe("com.a", "Bad Name")
        assertEquals("被拒的订阅不加", 1L, bus.version.value)
        runBlocking {
            bus.publish("com.b", "tick", "{}")
            assertEquals("新发布方加一", 2L, bus.version.value)
            bus.publish("com.b", "tick", "{}")
            assertEquals("同一发布方再发不加", 2L, bus.version.value)
        }
        bus.unsubscribe("com.a", "tick")
        assertEquals(3L, bus.version.value)
        bus.unsubscribe("com.a", "tick")
        assertEquals("撤销不存在的订阅不加", 3L, bus.version.value)
        bus.release("com.a")
        assertEquals("没有订阅可撤不加", 3L, bus.version.value)
        bus.forget("com.b")
        assertEquals(4L, bus.version.value)
        bus.reset()
        assertEquals(5L, bus.version.value)
    }

    // ── 分享链接与卡带 ─────────────────────────────────────────────────────

    @Test
    fun `分享链接解析与构造`() {
        val parsed = AnurLinks.parse("anur://s?m=com.example.toy.demo&p=speed:9,mode:chaos&f=quick")
        assertTrue(parsed is AnurLinkResult.Parsed)
        val link = (parsed as AnurLinkResult.Parsed).link
        assertEquals("com.example.toy.demo", link.moduleId)
        assertEquals(mapOf("speed" to "9", "mode" to "chaos"), link.params)
        assertEquals("quick", link.faceId)
        assertEquals("anur://s?m=com.example.a&p=speed%3A9&f=quick", AnurLinks.build("com.example.a", mapOf("speed" to "9"), "quick"))
        assertEquals("anur://s?m=com.example.a", AnurLinks.build("com.example.a", emptyMap()))
        assertEquals("anur://s?m=a.b&p=x%3A1", AnurDeepLink("a.b", mapOf("x" to "1")).encode())
        assertEquals(AnurDeepLink("a.b", mapOf("x" to "1"), "f"), (AnurLinks.parse(AnurDeepLink("a.b", mapOf("x" to "1"), "f").encode()) as AnurLinkResult.Parsed).link)
        assertTrue(AnurLinks.parse("ANUR://s?m=a.b") is AnurLinkResult.Parsed)
        assertTrue(AnurLinks.parse("  anur://s?m=a.b  ") is AnurLinkResult.Parsed)
        listOf(
            "https://example.com", "anur://x?m=a.b", "anur://s", "anur://s?m=Bad", "anur://s?m=.a", "anur://s?m=a..b",
            "anur://s?m=a.b&p=a", "anur://s?m=a.b&p=Bad:1", "anur://s?m=a.b&p=a:1,a:2", "anur://s?m=a.b&f=Bad!",
            "anur://s?m=a.b&m=c.d", "anur://s?m=a.b&p=%zz",
        ).forEach { raw -> assertTrue("「$raw」应当无效，实际：${AnurLinks.parse(raw)}", AnurLinks.parse(raw) is AnurLinkResult.Invalid) }
        assertTrue(AnurLinks.parse("anur://s?m=a.b&p=" + (1..13).joinToString(",") { "k$it:v" }) is AnurLinkResult.Invalid)
        assertEquals(
            mapOf("speed" to "9", "enabled" to "true"),
            AnurLinks.sanitizeParams(m(), mapOf("speed" to "9", "mode" to "nope", "hack" to "x", "enabled" to "true")),
        )
    }

    @Test
    fun `卡带文件往返与校验`() {
        val card = AnurCardFile(module = id, name = "演示", face = "quick", params = mapOf("speed" to "9"), note = "快一点")
        assertEquals(AnurCardFileResult.Parsed(card), AnurCardFiles.parse(AnurCardFiles.encode(card)))
        assertEquals(AnurCardFileResult.Parsed(AnurCardFile(module = "a.b")), AnurCardFiles.parse("""{"module":"a.b"}"""))
        fun bad(text: String, why: String) {
            val r = AnurCardFiles.parse(text)
            assertTrue("应当无效（$why），实际：$r", r is AnurCardFileResult.Invalid)
        }
        bad("not json", "不是 JSON")
        bad(AnurCardFiles.encode(card.copy(spec = 2)), "spec")
        bad(AnurCardFiles.encode(card.copy(module = "Bad")), "模块 id")
        bad(AnurCardFiles.encode(card.copy(version = "1.0")), "版本")
        bad(AnurCardFiles.encode(card.copy(name = "长".repeat(41))), "name")
        bad(AnurCardFiles.encode(card.copy(note = "长".repeat(201))), "note")
        bad(AnurCardFiles.encode(card.copy(face = "Bad!")), "入口")
        bad(AnurCardFiles.encode(card.copy(params = (1..13).associate { "k$it" to "v" })), "参数个数")
        bad("x".repeat(16 * 1024 + 1), "体积")
    }

    // ── 降级链 ─────────────────────────────────────────────────────────────

    @Test
    fun `降级链：按清单声明降级、切换或停止`() {
        fun withFallback(action: String, drop: Set<String> = emptySet()) = m(
            mapOf(
                "capabilities" to a("ui.toast", "settings.global.read"),
                "fallback" to j("""{"on":"settings.global.read","do":"$action","params":{"speed":2}}"""),
            ),
            drop,
        )
        val none = AnurAvailability(sdkInt = 34)
        val shizuku = AnurAvailability(shizuku = true, sdkInt = 34)
        val base = mapOf("speed" to "5", "mode" to "calm", "enabled" to "true")
        fun statuses(manifest: AnurManifest, availability: AnurAvailability) =
            AnurCapAvailability.forManifest(manifest, AnurCapabilities, availability)

        val degradedOne = withFallback("degrade")
        val run = AnurFallbackPlanner.plan(degradedOne, "main", base, statuses(degradedOne, shizuku))
        assertEquals(AnurPlanAction.RUN, run.action)
        assertFalse(run.degraded)
        assertNull(run.degradeNote)
        assertEquals(base, run.params)

        val degraded = AnurFallbackPlanner.plan(degradedOne, "main", base, statuses(degradedOne, none))
        assertEquals(AnurPlanAction.DEGRADE, degraded.action)
        assertTrue(degraded.degraded)
        assertEquals("settings.global.read", degraded.missingTag)
        assertEquals("2", degraded.params["speed"])
        assertEquals("calm", degraded.params["mode"])
        assertTrue(degraded.degradeNote!!.startsWith("settings.global.read|"))
        assertTrue(degraded.reason.contains("降级模式"))

        val abortOne = withFallback("abort")
        val abort = AnurFallbackPlanner.plan(abortOne, "main", base, statuses(abortOne, none))
        assertEquals(AnurPlanAction.ABORT, abort.action)
        assertFalse(abort.degraded)
        assertEquals(base, abort.params)
        assertEquals("main", abort.faceId)
        assertTrue(abort.reason.contains("停止"))

        val switchOne = withFallback("switch")
        val switchPlan = AnurFallbackPlanner.plan(switchOne, "main", base, statuses(switchOne, none))
        assertEquals(AnurPlanAction.SWITCH, switchPlan.action)
        assertEquals("quick", switchPlan.faceId)
        assertEquals("9", switchPlan.params["speed"])
        assertTrue(switchPlan.degraded)
        val back = AnurFallbackPlanner.plan(switchOne, "quick", base, statuses(switchOne, none))
        assertEquals(AnurPlanAction.SWITCH, back.action)
        assertEquals("main", back.faceId)
        assertEquals("2", back.params["speed"])

        val solo = withFallback("switch", drop = setOf("faces"))
        val soloPlan = AnurFallbackPlanner.plan(solo, "default", base, statuses(solo, none))
        assertEquals(AnurPlanAction.DEGRADE, soloPlan.action)
        assertTrue(soloPlan.reason.contains("没有可切换"))

        val plain = m()
        assertEquals(AnurPlanAction.RUN, AnurFallbackPlanner.plan(plain, "main", base, statuses(plain, none)).action)

        val unknown = m(mapOf("capabilities" to a("ui.toast", "teleport.warp"), "fallback" to j("""{"on":"teleport.warp","do":"abort"}""")))
        assertEquals(AnurPlanAction.ABORT, AnurFallbackPlanner.plan(unknown, "main", base, statuses(unknown, shizuku)).action)
    }

    // ── 自检 ───────────────────────────────────────────────────────────────

    @Test
    fun `自检报告解析与落盘形态`() {
        val good = AnurSelftestReportParser.parse(
            mapOf<String, Any?>("ok" to true, "checks" to listOf(mapOf("name" to "提示", "state" to "ok"), mapOf("name" to "震动", "state" to "pass", "note" to "正常"))),
            7L,
        )
        assertTrue(good.ok)
        assertEquals(2, good.checks.size)
        assertEquals(AnurCheckState.OK, good.worst)
        assertEquals("全部通过（2 项）", good.summary)
        assertEquals(7L, good.atMs)
        assertFalse(good.timedOut)

        val mixed = AnurSelftestReportParser.parse(
            mapOf<String, Any?>(
                "ok" to false,
                "checks" to listOf(
                    mapOf("name" to "a", "state" to "degraded"),
                    mapOf("name" to "b", "state" to "skip"),
                    mapOf("name" to "c", "state" to "whatever"),
                    mapOf("state" to "ok"),
                    mapOf("name" to "", "state" to "ok"),
                ),
            ),
            8L,
        )
        assertFalse(mixed.ok)
        assertEquals(listOf(AnurCheckState.DEGRADED, AnurCheckState.SKIP, AnurCheckState.FAIL), mixed.checks.map { it.state })
        assertEquals(AnurCheckState.FAIL, mixed.worst)
        assertEquals("可用，但 3 项打折", mixed.summary)
        assertEquals("降级", mixed.checks[0].state.label)

        val partial = AnurSelftestReportParser.parse(mapOf<String, Any?>("ok" to false, "checks" to listOf(mapOf("name" to "a", "state" to "partial"))), 1L)
        assertEquals(AnurCheckState.DEGRADED, partial.checks.single().state)
        val notMap = AnurSelftestReportParser.parse("oops", 9L)
        assertFalse(notMap.ok)
        assertEquals("自检脚本没有返回 { ok, checks } 结构", notMap.summary)
        assertEquals(AnurCheckState.SKIP, notMap.worst)
        val timeout = AnurSelftestReportParser.parse(mapOf<String, Any?>("ok" to true), 1L, timedOut = true)
        assertFalse(timeout.ok)
        assertTrue(timeout.summary.contains("超时"))
        assertEquals("自检没有返回任何检查项", AnurSelftestReportParser.parse(mapOf<String, Any?>("ok" to true), 1L).summary)

        assertEquals(
            AnurSelftestRecord(false, "可用，但 3 项打折", 8L, listOf(AnurCheckRecord("a", "degraded"), AnurCheckRecord("b", "skip"), AnurCheckRecord("c", "fail"))),
            AnurSelftestRecord.from(mixed),
        )
    }

    // ── 触发器 ─────────────────────────────────────────────────────────────

    @Test
    fun `触发器解析`() {
        assertEquals(AnurTrigger.Manual, AnurTriggerParser.parse("manual"))
        assertEquals(AnurTrigger.Interval(1_800_000, "interval:30m"), AnurTriggerParser.parse("interval:30m"))
        assertEquals(AnurTrigger.Interval(90_000, "interval:90s"), AnurTriggerParser.parse("interval:90s"))
        assertEquals(AnurTrigger.Interval(3_600_000, "interval:1h"), AnurTriggerParser.parse("interval:1h"))
        assertEquals(AnurTrigger.Interval(86_400_000, "interval:1d"), AnurTriggerParser.parse("interval:1d"))
        listOf("interval:59s", "interval:0m", "interval:5M", "interval:1234567m", "every:5m", "Manual", "interval:1w", "").forEach {
            assertNull("「$it」不是合法触发器", AnurTriggerParser.parse(it))
        }
        assertEquals(AnurTrigger.Boot, AnurTriggerParser.parse("boot"))
        assertEquals(AnurTrigger.Boot, AnurTriggerParser.parse(" boot "))
        assertEquals(
            AnurTrigger.Broadcast("android.intent.action.BOOT_COMPLETED", null, "broadcast:android.intent.action.BOOT_COMPLETED"),
            AnurTriggerParser.parse("broadcast:android.intent.action.BOOT_COMPLETED"),
        )
        assertEquals(
            AnurTrigger.Broadcast("a.b.c", "Home.Category", "broadcast:a.b.c:Home.Category"),
            AnurTriggerParser.parse("broadcast:a.b.c:Home.Category"),
        )
        assertNull(AnurTriggerParser.parse("broadcast:nodot"))
        assertNull(AnurTriggerParser.parse("broadcast:a.b"))
        assertEquals("每 30 分钟", AnurTriggerParser.describe(AnurTriggerParser.parse("interval:30m")!!))
        assertEquals("每 1 天", AnurTriggerParser.describe(AnurTriggerParser.parse("interval:1d")!!))
        assertEquals("每 90 秒", AnurTriggerParser.describe(AnurTriggerParser.parse("interval:90s")!!))
        assertEquals("手动触发", AnurTriggerParser.describe(AnurTrigger.Manual))
        assertEquals("宿主启动后", AnurTriggerParser.describe(AnurTrigger.Boot))
        assertEquals("收到广播 a.b.c（Home.Category）", AnurTriggerParser.describe(AnurTriggerParser.parse("broadcast:a.b.c:Home.Category")!!))
        assertEquals("1 小时", AnurTriggerParser.humanPeriod(3_600_000))
        assertEquals(AnurScheduling.MIN_WORK_PERIOD_MS, AnurScheduling.clampPeriod(60_000))
        assertEquals(1_800_000L, AnurScheduling.clampPeriod(1_800_000))
        assertEquals(AnurScheduling.MAX_WORK_PERIOD_MS, AnurScheduling.clampPeriod(48L * 3_600_000))
    }

    // ── 存储 ───────────────────────────────────────────────────────────────

    @Test
    fun `模块仓库：安装、打开、升级、移除、重新加载`() {
        var now = 5_000L
        val dir = File(tmp, "store")
        val store = AnurModuleStore(dir) { now }
        assertTrue(store.records().isEmpty())
        assertNull(store.indexProblem)
        assertEquals(Missing, store.open(id))
        assertEquals(0L, store.bytesOnDisk())

        val bytes = build(writerManifest())
        val installed = store.install(bytes, AnurPinTable.EMPTY)
        assertTrue("应当安装成功，实际：$installed", installed is Installed)
        val record = (installed as Installed).record
        assertEquals(id, record.id)
        assertEquals("1.0.0", record.version)
        assertFalse(record.builtin)
        assertEquals("测试作者", record.authorName)
        assertEquals(AnurHashes.sha256Hex(bytes), record.sha256Hex)
        assertEquals(5_000L, record.installedAtMs)
        assertTrue(record.l1Consented.isEmpty())
        assertEquals(AnurModuleState.IDLE, record.status.moduleState)
        assertFalse(installed.replaced)
        assertEquals(bytes.size.toLong(), store.bytesOnDisk())
        assertTrue(store.install(build(writerManifest(), skipSignature = true), AnurPinTable.EMPTY) is Rejected)
        assertTrue(store.install(build(writerManifest(), author = OTHER_AUTHOR), AnurPinTable.EMPTY) is Rejected)
        assertFalse(store.install(ByteArray(0), AnurPinTable.EMPTY) is Installed)

        // 整包摘要命中固定表：内置包，不需要签名
        val builtinBytes = build(manifest(), skipSignature = true)
        val pins = AnurPinTable { it == AnurHashes.sha256Hex(builtinBytes) }
        now = 6_000
        val builtin = store.install(builtinBytes, pins, l1Consented = setOf("settings.global.write"))
        assertTrue(builtin is Installed)
        assertTrue((builtin as Installed).replaced)
        assertTrue(builtin.record.builtin)
        assertTrue("新版本不再声明的 L1 标签，同意不保留", builtin.record.l1Consented.isEmpty())

        val opened = store.open(id)
        assertTrue(opened is Open)
        assertEquals(builtinBytes.size, (opened as Open).module.pkg.sizeBytes)
        assertTrue(builtinBytes.contentEquals(store.packageBytes(id)))

        val file = File(dir, "modules/${AnurHashes.sha256Hex(builtinBytes)}.anur")
        val good = file.readBytes()
        file.writeBytes(builtinBytes.copyOf().also { it[it.size - 12] = (it[it.size - 12] + 1).toByte() })
        assertTrue("落盘后被改过的包不会被执行", store.open(id) is Broken)
        file.writeBytes(good)
        assertTrue(store.open(id) is Open)

        store.setStatus(id, AnurModuleStatus(state = AnurModuleState.RUNNING.name))
        assertEquals(AnurModuleState.RUNNING, store.record(id)!!.status.moduleState)
        store.setFaceParams(id, "main", mapOf("speed" to "9"))
        assertEquals(mapOf("speed" to "9"), store.record(id)!!.faceParams["main"])
        store.setL1Consented(id, listOf("settings.global.write", "settings.global.write"))
        assertEquals(listOf("settings.global.write"), store.record(id)!!.l1Consented)
        store.setStatus(id, AnurModuleStatus(state = AnurModuleState.DISABLED.name, enabled = false))

        // 升级：停用状态不被升级替用户改回来，旧包文件删除
        val v2 = build(manifest(mapOf("version" to j("\"1.1.0\""))))
        val upgrade = store.install(v2, pins)
        assertTrue(upgrade is Installed)
        assertTrue((upgrade as Installed).replaced)
        assertEquals("1.1.0", upgrade.record.version)
        assertEquals(AnurModuleState.DISABLED, upgrade.record.status.moduleState)
        assertFalse(upgrade.record.status.enabled)
        assertEquals(mapOf("speed" to "9"), upgrade.record.faceParams["main"])
        assertEquals(1, store.records().size)
        assertFalse("旧包文件要删掉", file.exists())
        assertTrue(File(dir, "modules/${AnurHashes.sha256Hex(v2)}.anur").isFile)

        val reloaded = AnurModuleStore(dir)
        assertEquals(1, reloaded.records().size)
        assertEquals("1.1.0", reloaded.record(id)!!.version)
        assertTrue(reloaded.open(id) is Open)

        assertTrue(store.remove(id))
        assertFalse(store.has(id))
        assertEquals(Missing, store.open(id))
        assertFalse(File(dir, "modules/${AnurHashes.sha256Hex(v2)}.anur").exists())
        assertFalse(store.remove(id))
    }

    @Test
    fun `索引与回滚票的落盘`() {
        val broken = File(tmp, "broken").apply { mkdirs() }
        File(broken, "index.json").writeText("{not json")
        val store = AnurModuleStore(broken)
        assertTrue(store.indexProblem!!.contains("损坏"))
        assertTrue(File(broken, "index.json.broken").isFile)
        assertTrue(store.records().isEmpty())
        val tickets = listOf(
            AnurRevertTicket("t1", "i1", "com.a", "settings.global.write", "系统设置", listOf("settings put global k 'v'"), "v", false, 1, 2),
        )
        assertTrue(store.saveReverts(tickets))
        assertEquals(tickets, store.loadReverts())
        assertTrue(store.saveReverts(emptyList()))
        assertTrue(store.loadReverts().isEmpty())
        File(broken, "reverts.json").writeText("broken")
        assertTrue(store.loadReverts().isEmpty())
    }

    @Test
    fun `键值存储：限额、落盘、瞬态`() {
        val dir = File(tmp, "kv").apply { mkdirs() }
        val view = AnurKvView(dir, "com.a", ephemeral = false)
        assertNull(view.put("count", "1"))
        assertNull(view.put("tag", "a"))
        assertEquals("1", view["count"])
        assertEquals(listOf("count", "tag"), view.keys())
        assertTrue(view.dirty)
        assertTrue(view.put("", "x")!!.contains("不能为空"))
        assertTrue(view.put("Bad Key", "x")!!.contains("不合法"))
        assertTrue(view.put("big", "长".repeat(1400))!!.contains("上限"))
        repeat(62) { assertNull(view.put("k$it", "v")) }
        assertEquals("存储已满（最多 64 个键）", view.put("k99", "v"))
        assertTrue(view.flush())
        assertFalse(view.dirty)
        assertEquals("1", AnurKvView(dir, "com.a", ephemeral = false).get("count"))
        assertNull(view.put("tag", null))
        assertTrue(view.dirty)
        assertFalse("没有改动就不写盘", AnurKvView(dir, "com.a", ephemeral = false).flush())
        assertNull(AnurKv.load(dir, "com.b")["count"])
        assertTrue(AnurKv.load(File(tmp, "nothing"), "com.a").isEmpty())
        val ephemeral = AnurKvView(dir, "com.eph", ephemeral = true)
        assertNull(ephemeral.put("x", "1"))
        assertFalse("瞬态模块永不落盘", ephemeral.flush())
        assertNull(AnurKv.load(dir, "com.eph")["x"])
        assertEquals("键「a b」不合法（字母或数字开头，只含字母 / 数字 / _ . : -，不超过 64 字符）", AnurKv.keyProblem("a b"))
        assertNull(AnurKv.keyProblem("a-b_c.d:e"))
        assertNull(AnurKv.valueProblem("短"))
        assertEquals("值 4097 字节，上限 4096 字节", AnurKv.valueProblem("a".repeat(4097)))
        assertNull(AnurKv.valueProblem("中文"))
    }
}
