package com.abyss.tools.backend

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.device.model.DeviceProbe
import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusStartSpec
import com.abyss.tools.core.privilege.backend.BackendRegistry
import com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS
import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession
import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSessionStore
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe
import com.abyss.tools.core.privilege.backend.rootsu.RootExecChannel
import com.abyss.tools.core.privilege.backend.rootsu.RootShellOutcome
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.schedule.DispatchAuditRecord
import com.abyss.tools.core.privilege.backend.schedule.DispatchAuditSink
import com.abyss.tools.core.privilege.backend.schedule.DispatchChoice
import com.abyss.tools.core.privilege.backend.schedule.DispatchChoiceCodec
import com.abyss.tools.core.privilege.backend.schedule.DispatchChoiceResolution
import com.abyss.tools.core.privilege.backend.schedule.DispatchPreferenceStore
import com.abyss.tools.core.privilege.backend.schedule.JsonlDispatchAuditJournal
import com.abyss.tools.core.privilege.backend.schedule.KeyValueDispatchPreferenceStore
import com.abyss.tools.device.DeviceRepository
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-F · F-01 / F-02 · 权限中心控制器的钉选管理 JVM 测试（P11-E 遗留：控制器层此前无自动化测试）。
 *
 * 测试能力来源：控制器经注入口 [PrivilegeCenterController] 的 `suProbe` 采集 su 探测输入——本类因此
 * 零 Android 依赖，可在纯 JVM 下用**真实**核心对象（注册表 / 真实 `RootSuBackend` / 真实执行引擎 /
 * 真实调度器）运行，只需替身 su 通道、内存会话存储与内存偏好后备。不引 Robolectric，不为测试重构架构。
 *
 * 验证面（授权书 F-01 / F-02）：
 *  - 钉选记录损坏时拒绝执行（不派发、不触碰任何后端、不落审计）；损坏的钉选不静默切换到其它通道；
 *  - 非法输入不写入；钉选写入失败时给出正确提示；
 *  - 恢复默认的正确性（按操作钉选 / 损坏的按操作键 / **损坏的全局键**——P11-E 遗留 F-02）、不误删其它配置、
 *    写入失败时如实提示不假装成功；
 *  - 用户操作与持久化状态一致（界面钉选状态 ↔ 偏好后备 ↔ 审计记录）。
 *
 * 等待纪律：控制器在自有协程域工作（IO / Default 线程），断言经带显式超时的状态流等待；「未执行」类
 * 否定断言在一段采样窗口内反复成立才算通过（不是 sleep 等待某个事件）。
 */
class PrivilegeCenterControllerPinTest {

    private companion object {
        const val PROBE = "identity-probe"
        const val DAEMON = "nexus-daemon-start"
        const val PROBE_TITLE = "Root 身份验证（只读）"
        const val DAEMON_TITLE = "归墟 daemon Root 启动"
        const val OP_PROBE_KEY = KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + PROBE
        const val OP_DAEMON_KEY = KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + DAEMON
        const val GLOBAL_KEY = KeyValueDispatchPreferenceStore.KEY_GLOBAL
        const val RESEARCH_ID = "research-ghostlock"
        val DEFAULT: DispatchChoice = DispatchChoice.Pin(RootSuBackend.BACKEND_ID)

        /** 否定断言的采样窗口：窗口内「未执行」恒成立才算通过。 */
        const val SAMPLE_WINDOW_MS = 800L
    }

    /**
     * 偏好后备（线程安全 + 写入失败注入 + 损坏值注入——模拟偏好文件被外部改动）。
     * 测试线程一律经快照读 / 走锁写（控制器在 IO 线程写同一个 map——不绕过锁直读）。
     */
    private class Backing {
        private val lock = Any()
        private val map = LinkedHashMap<String, String>()
        val writes = CopyOnWriteArrayList<Pair<String, String?>>()

        @Volatile
        var failOn: ((String) -> Boolean)? = null

        /** P11-F 后续（F-POST-03）：写入闸门（在记录与落盘**之前**调用——制造一次可控的 IO 延迟窗口）。 */
        @Volatile
        var writeGate: ((key: String) -> Unit)? = null

        /**
         * 测试专用存取包装（F-POST-03）：闸门在**存储内部锁之外**触发。
         * 直接把闸门挂进 [Backing.write] 会落在 KeyValueDispatchPreferenceStore 的 monitor 内——
         * 后续动作会被存储自身的锁挡住，测试就分不清「控制器串行化」与「存储锁串行化」。
         * 包装在委托前拦闸：窗口期 A 不持有任何存储锁，控制器的 pinMutex 成为唯一串行化者。
         */
        fun gatedStore(): DispatchPreferenceStore = object : DispatchPreferenceStore {
            private val inner = store
            override fun resolve(operationId: String) = inner.resolve(operationId)
            override fun resolveStrict(operationId: String) = inner.resolveStrict(operationId)
            override fun snapshot() = inner.snapshot()
            override fun setGlobalDefault(choice: DispatchChoice) = inner.setGlobalDefault(choice)
            override fun setOperationChoice(operationId: String, choice: DispatchChoice?) {
                writeGate?.invoke(KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + operationId)
                inner.setOperationChoice(operationId, choice)
            }
            override fun restoreDefault(operationId: String) {
                writeGate?.invoke("restore:" + operationId)
                inner.restoreDefault(operationId)
            }
        }

        fun read(key: String): String? = synchronized(lock) { map[key] }

        fun write(key: String, value: String?) {
            writeGate?.invoke(key)
            writes += key to value
            if (failOn?.invoke(key) == true) throw IllegalStateException("调度偏好写入失败：$key")
            synchronized(lock) { if (value == null) map.remove(key) else map[key] = value }
        }

        /** 夹具写入（走锁；返回自身便于 `apply { put(...) }` 链式）。 */
        fun put(key: String, value: String): Backing = synchronized(lock) { map[key] = value; this }

        fun corrupt(key: String) = put(key, "garbage")

        fun get(key: String): String? = synchronized(lock) { map[key] }

        fun contains(key: String): Boolean = synchronized(lock) { map.containsKey(key) }

        val entries: Map<String, String> get() = synchronized(lock) { map.toMap() }

        val store get() = KeyValueDispatchPreferenceStore(DispatchChoice.Pin(RootSuBackend.BACKEND_ID), ::read, ::write) {
            synchronized(lock) { map.keys.toList() }
        }
    }

    /**
     * 真实核心对象 + 替身通道 / 存储；`suPresent=false` 时 root-su 通道恒判未连接（结果与环境无关）。
     * `rootReadback=true` 时替身通道按后端白名单命令给出真实形态的读回（阳性对照用）；`preferences=null` 模拟偏好存储未装配；
     * `compat=true` 时设备仓库带一份与读数匹配的 VERIFIED 档案 + 具资格数据源（阳性对照：资格门可过——默认无档案 → 档案轴不放行）。
     */
    private class Harness(
        val backing: Backing = Backing(),
        suPresent: Boolean = false,
        rootReadback: Boolean = false,
        compat: Boolean = false,
        preferences: DispatchPreferenceStore? = backing.store,
        auditRotationState: (() -> JsonlDispatchAuditJournal.AuditRotationState?)? = null,
    ) {
        val channelCalls = AtomicInteger()
        val audit = CopyOnWriteArrayList<DispatchAuditRecord>()
        val sessions = CopyOnWriteArrayList<ExecutionSession>()
        val registry = BackendRegistry().apply { RESEARCH_BACKENDS.forEach(::register) }
        val backend = RootSuBackend(
            channel = RootExecChannel { command, _ ->
                channelCalls.incrementAndGet()
                if (!rootReadback) Result.failure<RootShellOutcome>(IllegalStateException("JVM 单测：无 su 通道")) else cannedRootReadback(command)
            },
            availability = { RootAvailabilityProbe.evaluate(probeInputs(suPresent)) },
        ).also(registry::register)
        val sessionStore = object : ExecutionSessionStore {
            override fun append(session: ExecutionSession): Result<Unit> {
                sessions += session
                return Result.success(Unit)
            }

            override fun recent(limit: Int): List<ExecutionSession> = sessions.takeLast(limit).reversed()

            override fun recoverIncomplete(): List<ExecutionSession> = emptyList()
        }
        val engine = PrivilegeExecutionEngine(registry = registry, sessionStore = sessionStore)
        val deviceRepository = if (compat) {
            DeviceRepository(
                probe = object : DeviceProbe {
                    override suspend fun probe(shellAvailable: Boolean): DeviceProfile = COMPAT_DEVICE
                },
                shellAvailability = MutableStateFlow(false),
                records = { listOf(COMPAT_RECORD) },
                registry = AdapterRegistryQuery { registry.isRegistered(it) }, // 与装配同源：注册表应答来自真实 BackendRegistry
                dataSource = { DataSource.RemoteCurrent(3) },
            )
        } else {
            DeviceRepository(
                probe = object : DeviceProbe {
                    override suspend fun probe(shellAvailable: Boolean): DeviceProfile =
                        throw UnsupportedOperationException("JVM 单测不探测设备")
                },
                shellAvailability = MutableStateFlow(false),
            )
        }
        val controller = PrivilegeCenterController(
            suProbe = { probeInputs(suPresent) },
            registry = registry,
            backend = backend,
            engine = engine,
            sessionStore = sessionStore,
            deviceRepository = deviceRepository,
            dispatchAudit = DispatchAuditSink { audit += it },
            preferences = preferences,
            auditRotationState = auditRotationState,
            // 与装配层同源：矩阵档案轴的作用域档案全集（生产由 AbyssApplication 注入同一份档案）
            compatRecords = { if (compat) listOf(COMPAT_RECORD) else emptyList() },
        )

        private fun probeInputs(present: Boolean) =
            RootAvailabilityProbe.RootProbeInputs(suPath = if (present) "/system/xbin/su" else null, installedPackages = emptySet())

        /** 阳性对照：设备读数 + 与之匹配的 VERIFIED 档案（adapter = root-su）。 */
        private companion object {
            val COMPAT_DEVICE = DeviceProfile(
                manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
                brand = "google", socManufacturer = "Qualcomm", socModel = "SM8350",
                abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
                fingerprint = "google/redfin/redfin:13/TQ3A.230805.001/10316531:user/release-keys",
                kernelVersion = KernelVersion(6, 1, 75, "6.1.75-android13-4"),
                securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING,
                bootloaderLocked = true, probedAtEpochMs = 1_767_052_800_000L, fieldNotes = emptyMap(),
            )
            val COMPAT_RECORD = CompatProfile(
                profileId = "p-1", manufacturer = "Google", model = null, fingerprintPattern = null,
                apiLevelMin = null, apiLevelMax = null, kernelBuild = null,
                patchedAfter = null, adapterId = RootSuBackend.BACKEND_ID, adapterVersion = "1.0.0",
                status = com.abyss.tools.core.device.compat.CompatibilityStatus.VERIFIED, verificationDate = null, notes = null,
            )
        }

        /** 阳性对照：身份断言三段读回（uid / SELinux 域 / CapEff）的真实形态输出。 */
        private fun cannedRootReadback(command: String): Result<RootShellOutcome> {
            val stdout = when (command) {
                RootSuBackend.ID_PROBE -> "uid=0(root) gid=0(root) context=u:r:magisk:s0"
                RootSuBackend.SELINUX_PROBE -> "u:r:magisk:s0"
                RootSuBackend.CAP_PROBE -> "CapEff:\tffffffffffffffff"
                else -> ""
            }
            return Result.success(RootShellOutcome(exitCode = 0, stdout = stdout, stderr = "", timedOut = false))
        }

        /** 带显式超时的状态等待。 */
        fun await(what: String, timeoutMs: Long = 15_000, predicate: (PrivilegeCenterController.Model) -> Boolean): PrivilegeCenterController.Model =
            runBlocking {
                withTimeoutOrNull(timeoutMs) { controller.state.first { predicate(it) } }
                    ?: error("状态在 ${timeoutMs}ms 内未满足：$what（当前 hint=${controller.state.value.lastResultHint}）")
            }

        /** 初始装配完成：su 探测、总览与钉选分区全部就绪（每操作一行）——此后才做用户操作。 */
        fun awaitPins() = await("初始装配（探测 / 总览 / 钉选分区）") {
            it.availability != null && it.overviews.isNotEmpty() && it.pins.map { p -> p.operationId }.toSet() == setOf(PROBE, DAEMON)
        }

        /**
         * 流外状态（后备 / 回调）的等待：带显式超时的 20ms 轮询。**不能**用 `state.first { … }` 等这类事件——
         * StateFlow 值不变就不再发射，谓词依赖流外状态时会一直等到超时（独立审查 M-1 实测复现）。
         */
        fun <T> awaitValue(what: String, timeoutMs: Long = 15_000, detail: () -> String = { "" }, read: () -> T?): T {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                read()?.let { return it }
                // 诊断信息在超时那一刻才求值（等待前的快照通常是「还没落盘」，没有诊断价值）
                if (System.currentTimeMillis() > deadline) error("状态在 ${timeoutMs}ms 内未满足：$what${detail()}")
                Thread.sleep(20)
            }
        }

        /** 偏好后备条件等待（超时信息附当时的偏好快照）。 */
        fun awaitBacking(what: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
            awaitValue(what, timeoutMs, detail = { "（偏好=${backing.entries}）" }) { if (condition()) Unit else null }
        }

        fun pin(operationId: String) = controller.state.value.pins.single { it.operationId == operationId }

        fun hint() = controller.state.value.lastResultHint

        /** 否定断言：采样窗口内恒成立——未派发、未触碰任何后端、未落审计、无挂起确认。 */
        fun assertNothingExecuted() {
            val deadline = System.currentTimeMillis() + SAMPLE_WINDOW_MS
            while (true) {
                val m = controller.state.value
                assertNull("不得产生调度轨迹（hint=${m.lastResultHint}）", m.lastDispatch)
                assertTrue("不得产生调度历史", m.dispatchHistory.isEmpty())
                assertNull("不得进入用户确认", m.pending)
                assertEquals("引擎零会话", 0, sessions.size)
                assertEquals("su 通道零调用", 0, channelCalls.get())
                if (System.currentTimeMillis() >= deadline) break
                Thread.sleep(50)
            }
            assertEquals("审计零记录", 0, audit.size)
        }
    }

    private fun startSpec() = NexusStartSpec(
        apkPath = "/data/app/x/base.apk",
        bootEnv = BootEnv(preserved = setOf(BootEnv.BOOTCLASSPATH), removed = setOf(BootEnv.CLASSPATH), source = BootEnvSource.INHERITED),
    )

    // ── 钉选记录损坏时拒绝执行 ─────────────────────────────────────────────

    @Test fun `corrupted operation pin refuses dispatch and never touches any backend`() {
        val b = Backing().apply { put(OP_PROBE_KEY, "pin:\u0000") }
        val h = Harness(b)
        val pins = h.awaitPins().pins
        assertEquals("钉选分区如实显示损坏", "钉选记录损坏——请重新设置", pins.single { it.operationId == PROBE }.effectiveChoiceText)
        assertTrue("损坏记录须可被用户清除（显示恢复默认）", pins.single { it.operationId == PROBE }.operationOverride)
        assertEquals("未损坏的操作不受影响", "已钉选 root-su", pins.single { it.operationId == DAEMON }.effectiveChoiceText)

        h.controller.runIdentityProbe()

        val hint = h.await("损坏提示") { it.lastResultHint?.startsWith("钉选记录损坏") == true }.lastResultHint!!
        assertTrue("提示须指出损坏的键并说明未执行：$hint", hint.contains(OP_PROBE_KEY) && hint.contains("未执行"))
        assertFalse("不得改写为其它人话结论", hint.contains("未完成："))
        h.assertNothingExecuted()
    }

    @Test fun `corrupted operation pin refuses daemon start and reports through onFinished`() {
        val b = Backing().apply { put(OP_DAEMON_KEY, "pin:\u0000") }
        val h = Harness(b)
        h.awaitPins()
        val finished = CopyOnWriteArrayList<String>()
        h.controller.runNexusDaemonStart(startSpec()) { finished += it }
        val note = h.awaitValue("onFinished 回调") { finished.singleOrNull() }
        assertTrue("回调人话即损坏提示：$note", note.contains(OP_DAEMON_KEY) && note.contains("未执行"))
        h.assertNothingExecuted()
        // 按操作钉选各自独立：identity-probe 未损坏——仍可派发（不会因另一操作损坏而被一并拒绝）
        h.controller.runIdentityProbe()
        assertNotNull(h.await("identity-probe 照常派发") { it.lastDispatch != null }.lastDispatch)
    }

    @Test fun `corrupted global default refuses dispatch for every operation`() {
        val b = Backing().apply { corrupt(GLOBAL_KEY) }
        val h = Harness(b)
        val pins = h.awaitPins().pins
        assertTrue("全局键损坏 → 每个操作都显示损坏", pins.all { it.effectiveChoiceText == "钉选记录损坏——请重新设置" && it.operationOverride })

        h.controller.runIdentityProbe()
        val hint = h.await("损坏提示") { it.lastResultHint?.startsWith("钉选记录损坏") == true }.lastResultHint!!
        assertTrue("提示须指向全局键：$hint", hint.contains(GLOBAL_KEY) && hint.contains("未执行"))
        h.assertNothingExecuted()
    }

    @Test fun `corrupted pin still refuses dispatch even when root-su is fully executable`() {
        // 与阳性对照同配置（有 su + VERIFIED 档案 + 真实形态读回）：「能执行」的前提下损坏记录照样把门关死
        val h = Harness(Backing().apply { put(OP_PROBE_KEY, "pin:\u0000") }, suPresent = true, rootReadback = true, compat = true)
        h.deviceRepository.refresh()
        h.awaitValue("兼容性资格门读数") { h.deviceRepository.compatibility.value.firstOrNull { it.allowsHighPrivilege() } }
        assertEquals("钉选记录损坏——请重新设置", h.awaitPins().pins.single { it.operationId == PROBE }.effectiveChoiceText)
        h.controller.runIdentityProbe()
        val hint = h.await("损坏提示") { it.lastResultHint?.startsWith("钉选记录损坏") == true }.lastResultHint!!
        assertTrue("提示指出损坏的键：$hint", hint.contains(OP_PROBE_KEY) && hint.contains("未执行"))
        h.assertNothingExecuted()
    }

    @Test fun `healthy pin reaches the scheduler (positive control for the corrupted-pin cases)`() {
        val h = Harness(Backing(), suPresent = false)
        h.awaitPins()
        h.controller.runIdentityProbe()
        val m = h.await("调度完成") { it.lastDispatch != null }
        val trace = m.lastDispatch!!
        assertEquals(PROBE, trace.operationId)
        assertTrue("调度确实发生并留下结论：${trace.outcome}", trace.outcome.isNotBlank())
        assertEquals("钉选的通道如实记入轨迹（root-su 不可用时如实失败）", "root-su", trace.selectedBackendId)
        assertEquals(1, m.dispatchHistory.size)
        assertEquals("终态审计落账一条", 1, h.audit.size)
        assertTrue(h.await("结果人话") { it.lastResultHint?.startsWith("未完成：") == true }.lastResultHint!!.length > "未完成：".length)
    }

    @Test fun `root-su dispatch reaches the engine and the channel when su is present (positive control for the zero-execution assertions)`() {
        // 否定断言（「引擎零会话」「su 通道零调用」）只有在「能执行时会真的执行」的对照下才有意义
        val h = Harness(Backing(), suPresent = true, rootReadback = true, compat = true)
        h.deviceRepository.refresh() // 读数 + 兼容性裁决是异步扇出：先等 VERIFIED ∧ 具资格来源的裁决就绪
        h.awaitValue("兼容性资格门读数") { h.deviceRepository.compatibility.value.firstOrNull { it.allowsHighPrivilege() } }
        h.awaitPins()
        h.controller.runIdentityProbe()
        h.await("用户确认对话框（identity-probe 须用户确认）") { it.pending != null }
        // 引擎进入即登记「未完成」会话（崩溃取证用）；确认之前不得触达 su 通道、不得记为已授权
        val open = h.sessions.single()
        assertEquals(ExecutionSession.Outcome.INCOMPLETE, open.outcome)
        assertFalse("确认之前不得记为已授权", open.userAuthorized)
        assertEquals("确认之前 su 通道零调用", 0, h.channelCalls.get())
        h.controller.answerConfirmation(true)
        val m = h.await("调度完成") { it.lastDispatch != null }
        assertEquals("Success", m.lastDispatch!!.outcome)
        // 轨迹与断言结论分两次写入状态：等断言结论这一拍
        val done = h.await("身份断言结论") { it.lastResultHint?.startsWith("身份断言通过：") == true }
        assertNotNull("身份断言成立（断言缓存写入）", done.lastElevation)
        assertTrue("引擎会话落档（${h.sessions.size} 条）", h.sessions.isNotEmpty())
        assertTrue("su 通道被调用：授权探测 + 三段读回（实际 ${h.channelCalls.get()} 次）", h.channelCalls.get() >= 4)
        assertEquals("终态审计落账一条", 1, h.audit.size)
        assertEquals("审计记录的是实际执行的通道", "root-su", h.audit.single().selectedBackendId)
    }

    // ── 不允许在钉选失效时静默切换到其它通道 ──────────────────────────────

    @Test fun `pinned unavailable backend is reported as such and never silently switched`() {
        val h = Harness(Backing(), suPresent = false)
        h.awaitPins()
        assertTrue(h.controller.setDispatchChoice(PROBE, DispatchChoice.Pin(RESEARCH_ID)))
        h.await("钉选已设置") { it.lastResultHint?.startsWith("已设置为「已钉选 $RESEARCH_ID」") == true }
        val row = h.await("界面钉选行刷新") { m -> m.pins.single { it.operationId == PROBE }.let { it.effectiveChoiceText == "已钉选 $RESEARCH_ID" && it.operationOverride } }
            .pins.single { it.operationId == PROBE }
        assertEquals("界面钉选状态与用户动作一致", "已钉选 $RESEARCH_ID", row.effectiveChoiceText)
        assertTrue("持久化状态与界面一致", row.operationOverride)

        h.controller.runIdentityProbe()
        val trace = h.await("调度完成") { it.lastDispatch != null }.lastDispatch!!
        assertEquals("轨迹记录的就是被钉选的通道", RESEARCH_ID, trace.selectedBackendId)
        assertFalse("钉选不可用 → 如实失败", trace.outcome == "Success")
        assertTrue("人话说明不自动改用其它权限模式：${trace.humanDetail}", trace.humanDetail.contains("不自动改用其它权限模式"))
        assertEquals("审计记录同样是被钉选的通道（没有换成 root-su）", RESEARCH_ID, h.audit.single().selectedBackendId)
        assertEquals("引擎零会话（钉选通道是占位登记，不可执行）", 0, h.sessions.size)
        assertEquals("su 通道零调用——未被静默切换到 root-su", 0, h.channelCalls.get())
    }

    // ── 非法输入不写入 ────────────────────────────────────────────────────

    @Test fun `unknown operation and unregistered backend are rejected without writing`() {
        val h = Harness(Backing())
        h.awaitPins()

        assertFalse(h.controller.setDispatchChoice("not-an-operation", DispatchChoice.Auto))
        assertEquals("钉选未更改：未知操作", h.hint())

        assertFalse(h.controller.setDispatchChoice(PROBE, DispatchChoice.Pin("unregistered-backend")))
        assertEquals("钉选未更改：未注册的通道", h.hint())

        assertTrue("非法输入不得产生任何偏好写入", h.backing.writes.isEmpty())
        assertTrue(h.backing.entries.isEmpty())
        h.await("钉选状态保持默认") { it.pins.all { p -> p.effectiveChoiceText == "已钉选 root-su" && !p.operationOverride } }
    }

    // ── 写入失败时正确提示 ────────────────────────────────────────────────

    @Test fun `pin write failure is reported and nothing changes`() {
        val b = Backing().apply { failOn = { true } }
        val h = Harness(b)
        h.awaitPins()
        assertTrue("受理（写入在 IO 线程异步进行）", h.controller.setDispatchChoice(PROBE, DispatchChoice.Auto))
        h.await("写入失败提示") { it.lastResultHint == "钉选未更改：写入失败，请重试（$PROBE_TITLE）" }
        assertTrue("失败即未写入", b.entries.isEmpty())
        h.await("钉选状态不变") { it.pins.all { p -> p.effectiveChoiceText == "已钉选 root-su" } }
    }

    @Test fun `missing preference store rejects pin actions without writing`() {
        val b = Backing()
        val h = Harness(b, preferences = null) // 模拟偏好存储未装配
        h.awaitPins()

        assertFalse(h.controller.setDispatchChoice(PROBE, DispatchChoice.Auto))
        assertEquals("钉选未更改：偏好存储未装配", h.hint())
        assertFalse(h.controller.clearDispatchChoice(PROBE))
        assertEquals("钉选未更改：偏好存储未装配", h.hint())
        assertTrue("未装配即零写入", b.writes.isEmpty())
        assertTrue(b.entries.isEmpty())
    }

    // ── 恢复默认 ──────────────────────────────────────────────────────────

    @Test fun `restore default clears the operation override and persisted state agrees`() {
        val h = Harness(Backing())
        h.awaitPins()

        h.controller.setDispatchChoice(PROBE, DispatchChoice.Auto)
        val pinned = h.await("自动选择生效") { it.pins.single { p -> p.operationId == PROBE }.effectiveChoiceText == "自动选择" }
        assertTrue(pinned.pins.single { it.operationId == PROBE }.operationOverride)
        assertEquals("持久化状态与界面一致", DispatchChoice.Auto, h.backing.store.snapshot().perOperation[PROBE])

        h.controller.clearDispatchChoice(PROBE)
        h.await("恢复默认提示") { it.lastResultHint == "已恢复默认（$PROBE_TITLE）" }
        h.await("钉选回到默认") { it.pins.single { p -> p.operationId == PROBE }.let { it.effectiveChoiceText == "已钉选 root-su" && !it.operationOverride } }
        assertTrue("偏好里不再有按操作键", h.backing.entries.isEmpty())
        assertEquals(DispatchChoiceResolution.Resolved(DispatchChoice.Pin("root-su"), overridden = false), h.backing.store.resolveStrict(PROBE))
        assertEquals("另一操作全程未被动", DispatchChoiceResolution.Resolved(DispatchChoice.Pin("root-su"), overridden = false), h.backing.store.resolveStrict(DAEMON))
    }

    @Test fun `restore default recovers a corrupted operation pin`() {
        val b = Backing().apply { put(OP_PROBE_KEY, "pin:\u0000") }
        val h = Harness(b)
        assertEquals("钉选记录损坏——请重新设置", h.awaitPins().pins.single { it.operationId == PROBE }.effectiveChoiceText)
        h.controller.clearDispatchChoice(PROBE)
        h.await("恢复默认提示") { it.lastResultHint == "已恢复默认（$PROBE_TITLE）" }
        h.await("钉选恢复") { it.pins.single { p -> p.operationId == PROBE }.effectiveChoiceText == "已钉选 root-su" }
        assertTrue(b.store.snapshot().corruptedKeys.isEmpty())
        h.controller.runIdentityProbe()
        assertNotNull("恢复后调度照常进行", h.await("恢复后可派发") { it.lastDispatch != null }.lastDispatch)
    }

    @Test fun `restore default recovers a corrupted global default without deleting other pins (F-02 regression)`() {
        val b = Backing().apply {
            corrupt(GLOBAL_KEY)
            put(OP_DAEMON_KEY, DispatchChoiceCodec.AUTO) // 另一操作有一条正常的单独钉选
        }
        val h = Harness(b)
        val before = h.awaitPins().pins
        assertEquals("无单独钉选的操作：全局键损坏 → 如实显示损坏", "钉选记录损坏——请重新设置", before.single { it.operationId == PROBE }.effectiveChoiceText)
        assertTrue(before.single { it.operationId == PROBE }.operationOverride)
        assertEquals("有正常单独钉选的操作不受全局键损坏影响", "自动选择", before.single { it.operationId == DAEMON }.effectiveChoiceText)

        // 回归钉（P11-E 遗留旧行为）：只清按操作键恢复不了全局键损坏——这也是旧「恢复默认」做的事
        b.store.setOperationChoice(PROBE, null)
        assertEquals(DispatchChoiceResolution.Corrupted(GLOBAL_KEY), b.store.resolveStrict(PROBE))

        h.controller.clearDispatchChoice(PROBE)
        h.await("恢复默认提示") { it.lastResultHint == "已恢复默认（$PROBE_TITLE）" }
        h.await("钉选恢复") { it.pins.single { p -> p.operationId == PROBE }.effectiveChoiceText == "已钉选 root-su" }

        assertEquals("损坏的全局键被清除", null, b.get(GLOBAL_KEY))
        assertTrue(b.store.snapshot().corruptedKeys.isEmpty())
        assertEquals("每个操作都恢复到装配默认（未单独钉选的）", DispatchChoiceResolution.Resolved(DispatchChoice.Pin("root-su"), false), b.store.resolveStrict(PROBE))
        assertEquals("其它操作的正常钉选未被误删", "auto", b.get(OP_DAEMON_KEY))
        assertEquals(DispatchChoiceResolution.Resolved(DispatchChoice.Auto, overridden = true), b.store.resolveStrict(DAEMON))
        val pins = h.controller.state.value.pins
        assertEquals("已钉选 root-su", pins.single { it.operationId == PROBE }.effectiveChoiceText)
        assertFalse(pins.single { it.operationId == PROBE }.operationOverride)
        assertEquals("自动选择", pins.single { it.operationId == DAEMON }.effectiveChoiceText)
        assertTrue(pins.single { it.operationId == DAEMON }.operationOverride)
    }

    @Test fun `restore default write failure is reported honestly and never claims success`() {
        val b = Backing().apply { failOn = { it == GLOBAL_KEY } }
        val h = Harness(b)
        // 先在健康偏好上完成初始装配（钉选行 = 默认），再模拟偏好文件被外部改坏——此后界面行与持久化状态失步
        h.awaitPins()
        b.corrupt(GLOBAL_KEY)
        h.controller.clearDispatchChoice(PROBE)
        h.await("恢复失败提示") { it.lastResultHint?.startsWith("恢复默认未完成") == true }
        val hint = h.hint()!!
        assertTrue("如实说明写入失败与仍然损坏的键：$hint", hint.contains("恢复默认未完成") && hint.contains("写入失败") && hint.contains(GLOBAL_KEY))
        assertFalse("不得假装恢复成功", hint.contains("已恢复默认"))
        assertEquals("全局键仍在（写失败 → 不变）", "garbage", b.get(GLOBAL_KEY))
        assertEquals(DispatchChoiceResolution.Corrupted(GLOBAL_KEY), b.store.resolveStrict(PROBE))
        // 恢复失败后钉选分区必须重新取数：不刷新的话行内仍是装配时的「已钉选 root-su」
        h.await("钉选分区反映仍损坏的持久化状态") { it.pins.single { p -> p.operationId == PROBE }.effectiveChoiceText == "钉选记录损坏——请重新设置" }
        h.controller.runIdentityProbe()
        h.await("损坏提示压过恢复提示") { it.lastResultHint?.startsWith("钉选记录损坏") == true }
        h.assertNothingExecuted()
    }

    @Test fun `restore default rejects an operation outside the catalog without writing`() {
        val b = Backing()
        val h = Harness(b)
        h.awaitPins()
        assertFalse(h.controller.clearDispatchChoice("not-an-operation"))
        assertEquals("钉选未更改：未知操作", h.hint())
        assertTrue(b.writes.isEmpty())
    }

    // ── 用户操作与持久化状态一致性 ──────────────────────────────────────────

    @Test fun `every accepted pin action is reflected identically by the persisted store and the pin rows`() {
        val b = Backing()
        val h = Harness(b)
        h.awaitPins()
        // (操作, 用户选择)
        val steps = listOf(
            DAEMON to DispatchChoice.Auto,
            PROBE to DispatchChoice.Pin(RESEARCH_ID),
            DAEMON to DispatchChoice.Pin(RootSuBackend.BACKEND_ID),
            PROBE to DispatchChoice.Auto,
        )
        val expectedPins = LinkedHashMap<String, DispatchChoice>()
        fun shown(op: String) = when (val c = expectedPins[op] ?: DEFAULT) {
            is DispatchChoice.Pin -> "已钉选 ${c.backendId}"
            DispatchChoice.Auto -> "自动选择"
        }
        for ((op, choice) in steps) {
            assertTrue(h.controller.setDispatchChoice(op, choice))
            expectedPins[op] = choice
            h.awaitBacking("按操作键落盘") { b.get(KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + op) == DispatchChoiceCodec.encode(choice) }
            // 界面两行都与会话内预期一致（另一操作不得被连带改写）
            h.await("界面钉选行刷新") { m -> m.pins.all { p -> p.effectiveChoiceText == shown(p.operationId) && p.operationOverride == expectedPins.containsKey(p.operationId) } }
            for (o in listOf(PROBE, DAEMON)) {
                assertEquals("偏好解析与用户操作一致：$o", DispatchChoiceResolution.Resolved(expectedPins[o] ?: DEFAULT, overridden = expectedPins.containsKey(o)), b.store.resolveStrict(o))
                assertEquals("界面行与偏好解析一致：$o", h.pin(o).effectiveChoiceText, shown(o))
            }
        }
        // 恢复默认：两行都回到「跟随装配默认」，后备里不再有按操作键
        assertTrue(h.controller.clearDispatchChoice(DAEMON))
        h.awaitBacking("daemon 键清除") { !b.contains(OP_DAEMON_KEY) }
        assertTrue(h.controller.clearDispatchChoice(PROBE))
        h.awaitBacking("probe 键清除") { !b.contains(OP_PROBE_KEY) }
        h.await("两行回到默认") { it.pins.all { p -> p.effectiveChoiceText == "已钉选 root-su" && !p.operationOverride } }
        assertTrue(b.entries.isEmpty())
        assertEquals(
            "两次恢复各删除一个按操作键（没有多余写入）",
            setOf(OP_DAEMON_KEY, OP_PROBE_KEY),
            b.writes.filter { it.second == null }.map { it.first }.toSet(),
        )
        for (op in listOf(PROBE, DAEMON)) {
            assertEquals(DispatchChoiceResolution.Resolved(DEFAULT, overridden = false), b.store.resolveStrict(op))
            assertEquals("已钉选 root-su", h.pin(op).effectiveChoiceText)
        }
    }

    // ── P11-F 后续 · F-POST-03：钉选动作并发串行化（OPEN-8 落地） ───────────

    @Test fun `concurrent pin actions are serialized so hints never contradict persisted state`() {
        val b = Backing()
        // 闸门挂在存储锁之外（gatedStore 包装层）——窗口期控制器互斥是唯一串行化者，
        // 该断言对「去掉 pinMutex」的变异确定性变红（详见 PR #480 审查修正记录）
        val h = Harness(b, preferences = b.gatedStore())
        h.awaitPins()
        // 制造一次受控的写入延迟窗口：第一个到达的 op:daemon 写入在存储锁之前挂起
        val firstWriteStarted = CountDownLatch(1)
        val releaseFirstWrite = CountDownLatch(1)
        val gatedOnce = AtomicInteger(0)
        b.writeGate = { key ->
            if (key == OP_DAEMON_KEY && gatedOnce.compareAndSet(0, 1)) {
                firstWriteStarted.countDown()
                releaseFirstWrite.await(20, TimeUnit.SECONDS)
            }
        }
        // 动作 1：钉选 research（写入被闸门挂起——动作已受理、持久化在途）
        assertTrue(h.controller.setDispatchChoice(DAEMON, DispatchChoice.Pin(RESEARCH_ID)))
        assertTrue("闸门内的写入必须已开始（测试前提）", firstWriteStarted.await(20, TimeUnit.SECONDS))

        // 动作 2（钉选 root-su）此刻受理：串行化意味着它的持久化写入必须等动作 1
        // 完整结束（写入+提示+刷新）后才开始——否则提示与钉选行会短暂矛盾（OPEN-8）
        assertTrue(h.controller.setDispatchChoice(DAEMON, DEFAULT))
        val deadline = System.currentTimeMillis() + SAMPLE_WINDOW_MS
        while (System.currentTimeMillis() < deadline) {
            assertEquals("后到动作的写入必须等前一动作完整结束（串行化）", 0, b.writes.size)
            Thread.sleep(50)
        }

        releaseFirstWrite.countDown()
        // 串行结果：写入按到达序完整落盘（先 research 后 root-su），提示与钉选行一致（后到达者生效）
        h.await("后到动作的提示最终生效") { it.lastResultHint == "已设置为「已钉选 root-su」（$DAEMON_TITLE）" }
        h.await("钉选行与最终写入一致") { m ->
            m.pins.single { p -> p.operationId == DAEMON }.let { p -> p.effectiveChoiceText == "已钉选 root-su" && p.operationOverride }
        }
        assertEquals(
            "写入按到达序完整落盘（无交错、无丢失）",
            listOf(OP_DAEMON_KEY to "pin:$RESEARCH_ID", OP_DAEMON_KEY to "pin:root-su"),
            b.writes.toList(),
        )
        assertEquals("持久化终态与界面钉选行一致", DispatchChoiceResolution.Resolved(DEFAULT, overridden = true), b.store.resolveStrict(DAEMON))
    }

    @Test fun `pin write failure is reported honestly and never claims success`() {
        // F-POST-03 失败场景（顺序）：写入失败的提示如实、不假装成功；互斥不吞失败、
        // 不阻断下一个用户动作（恢复默认照常生效）
        val b = Backing().apply { failOn = { it == OP_DAEMON_KEY } }
        val h = Harness(b)
        h.awaitPins()
        assertTrue(h.controller.setDispatchChoice(DAEMON, DispatchChoice.Pin(RESEARCH_ID)))
        h.await("写入失败如实提示") { it.lastResultHint == "钉选未更改：写入失败，请重试（$DAEMON_TITLE）" }
        b.failOn = null
        assertTrue(h.controller.clearDispatchChoice(DAEMON))
        h.await("恢复默认照常生效（锁不吞失败）") { it.lastResultHint == "已恢复默认（$DAEMON_TITLE）" }
        h.await("钉选行回到默认") { m -> m.pins.single { p -> p.operationId == DAEMON }.let { p -> p.effectiveChoiceText == "已钉选 root-su" && !p.operationOverride } }
    }

    // ── P11-F 后续 · F-POST-01：审计存储健康呈现 ──────────────────────────

    @Test fun `audit storage note appears when rotation fails and clears after recovery`() {
        val states = AtomicReference<JsonlDispatchAuditJournal.AuditRotationState?>(null)
        val h = Harness(Backing(), auditRotationState = { states.get() })
        h.awaitPins()
        assertNull("健康（从未失败）时无提示", h.controller.state.value.auditStorageNote)

        states.set(JsonlDispatchAuditJournal.AuditRotationState(succeeded = false, atEpochMs = 1L, diagnosis = "审计目录不可写（写入仍成功，重命名被拒）"))
        h.controller.refreshOverviews()
        val m = h.await("轮转失败提示可见") { it.auditStorageNote != null }
        assertTrue(
            "提示说明现状与去向（不删数据 / 仍追加 / 自动重试）：${m.auditStorageNote}",
            m.auditStorageNote!!.startsWith("审计存储异常：日志轮转失败") && m.auditStorageNote.contains("审计行仍在追加") && m.auditStorageNote.contains("自动重试"),
        )

        states.set(JsonlDispatchAuditJournal.AuditRotationState(succeeded = true, atEpochMs = 2L, diagnosis = null))
        h.controller.refreshOverviews()
        h.await("恢复后提示清空") { it.auditStorageNote == null }
    }
}
