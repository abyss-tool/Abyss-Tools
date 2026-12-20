package com.abyss.tools.core.plugin

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.GrantErrorCode
import com.abyss.tools.core.privilege.GrantAuthority
import com.abyss.tools.core.privilege.HostGrantDecision
import com.abyss.tools.core.privilege.HostGrantGate
import com.abyss.tools.core.privilege.HostGrantDeniedException
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant
import com.abyss.tools.core.privilege.NexusGrantException
import com.abyss.tools.core.privilege.NexusGrantIssuer
import com.abyss.tools.core.privilege.SessionAuthMode
import com.abyss.tools.plugin.api.PluginContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * ADR-020 D-4 / QA-009 V-004～V-006：授权点收回宿主后的会话令牌签发链。
 *
 * 覆盖：旧授权点在双读窗口内外的行为、宿主授权模式经归墟取权签发、续签重新经授权点、
 * 会话回收联动吊销归墟 grant、提供方 ownAuth 声明决定授权模式（内部通道与消费方通道）。
 */
class HostGrantMigrationTest {

    private val hostSignerColons: String =
        "76:03:78:21:44:88:D6:20:79:78:BA:1E:37:E6:DC:82:AB:C2:DE:72:C9:F6:C6:7D:9B:44:95:15:8A:99:B7:69"
    private val hostSignerHex: String = hostSignerColons.replace(":", "")
    private val hostCert: String = hostSignerHex.lowercase()
    private val hostUid = 10234
    private val hostCaller = CallerIdentity(uid = hostUid, packageName = "com.abyss.tools", certDigest = hostCert)

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)!!.readBytes().decodeToString()

    private fun fixtureIndex(): PluginIndex = PluginParsers.parseIndex(resource("plugins-index.json"))

    private val installedBase: Map<String, SemVer> = mapOf("abyss-plugin-linux" to SemVer.parse("0.2.0")!!)

    /** 可控的归墟取权口径：记录取权与吊销，可切换放行 / 拒绝。 */
    private class FakeAuthority(var grant: Boolean = true) : GrantAuthority {
        val authorized = mutableListOf<Pair<CallerIdentity, Set<NexusCapability>>>()
        val revoked = mutableListOf<String>()
        private var seq = 0

        override fun authorize(caller: CallerIdentity, required: Set<NexusCapability>): Result<NexusGrant> {
            authorized += caller to required
            if (!grant) {
                return Result.failure<NexusGrant>(NexusGrantException(GrantErrorCode.PHASE_NOT_READY, "归墟未就绪（Idle）"))
            }
            return Result.success(
                NexusGrant(
                    grantId = "nx-" + "%016x".format(++seq),
                    certDigest = caller.certDigest,
                    uid = caller.uid,
                    packageName = caller.packageName,
                    capabilities = required,
                    issuedAtEpochMs = 1_000L,
                    ttlMs = 60_000L,
                ),
            )
        }

        override fun revoke(grantId: String) {
            revoked += grantId
        }
    }

    private class Audits {
        val decisions = mutableListOf<Pair<HostGrantDecision, SessionAuthMode>>()

        fun sink(): (HostGrantDecision, SessionAuthMode, CallerIdentity?) -> Unit = { decision, mode, _ ->
            decisions += decision to mode
        }
    }

    private fun issuer(
        authority: GrantAuthority?,
        windowOpen: () -> Boolean,
        audits: Audits = Audits(),
        clock: () -> Long = { 1_000L },
    ) = SessionGrantIssuer(
        clock = clock,
        hostIdentity = "test-host",
        hostGrantGate = HostGrantGate(
            authority = authority,
            dualReadWindowOpen = windowOpen,
            audit = audits.sink(),
        ),
    )

    // ── 旧授权点：双读窗口 ───────────────────────────────────────────────

    @Test
    fun `旧授权点 - 窗口内签发成功且不带归墟 grant（与迁移前行为一致）`() {
        val authority = FakeAuthority()
        val audits = Audits()
        val sessionIssuer = issuer(authority, { true }, audits)
        val authorization = sessionIssuer.authorize(SessionAuthMode.LEGACY_OWN_AUTH, hostCaller)
        assertTrue(authorization is HostGrantDecision.Authorized)
        val grant = sessionIssuer.issue(
            "com.abyss.plugin.appbuilder",
            hostSignerHex,
            "linux-runtime-v1",
            "sess-1",
            authorization = authorization as HostGrantDecision.Authorized,
        )
        assertEquals(GrantScope.PLUGIN, grant.scope)
        assertNull("旧授权点的授权动作在插件自己那边", grant.nexusGrantId)
        assertTrue("旧授权点不该发起宿主取权", authority.authorized.isEmpty())
        assertEquals(1, audits.decisions.size)
        assertTrue(audits.decisions.single().first is HostGrantDecision.Authorized)
        assertEquals(SessionAuthMode.LEGACY_OWN_AUTH, audits.decisions.single().second)
    }

    @Test
    fun `旧授权点 - 窗口关闭即拒绝并提示升级插件`() {
        val gateIssuer = issuer(FakeAuthority(), { false })
        val decision = gateIssuer.authorize(SessionAuthMode.LEGACY_OWN_AUTH, hostCaller)
        val denied = decision as HostGrantDecision.Denied
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", denied.code)
        assertTrue(denied.humanReason.contains("升级插件"))
    }

    // ── 宿主授权模式 ─────────────────────────────────────────────────────

    @Test
    fun `宿主授权 - 取权成功后会话令牌溯源到归墟 grant`() {
        val authority = FakeAuthority()
        val grant = issuer(authority, { false })
            .issue("com.abyss.plugin.appbuilder", hostSignerHex, "linux-runtime-v1", "sess-2", authorization = authorized(authority))
        assertEquals("nx-0000000000000001", grant.nexusGrantId)
        assertEquals(1, authority.authorized.size)
    }

    @Test
    fun `宿主授权 - 归墟取权失败即拒绝且不签发`() {
        val authority = FakeAuthority(grant = false)
        val decision = issuer(authority, { true })
            .authorize(SessionAuthMode.HOST_GRANT, hostCaller)
        assertEquals("E_NEXUS_DENIED", (decision as HostGrantDecision.Denied).code)
        assertEquals(1, authority.authorized.size)
    }

    @Test
    fun `宿主授权 - 缺少取权身份即拒绝`() {
        val authority = FakeAuthority()
        val decision = issuer(authority, { true }).authorize(SessionAuthMode.HOST_GRANT, null)
        assertEquals("E_NEXUS_DENIED", (decision as HostGrantDecision.Denied).code)
        assertTrue("没有身份不该发起取权", authority.authorized.isEmpty())
    }

    @Test
    fun `nexusGrantId 形态非法 - 构造即拒（不把任意串带进审计与吊销链）`() {
        try {
            SessionGrant(
                callerPackage = "com.abyss.tools",
                callerSignerSha256 = hostSignerHex,
                capability = "linux-runtime-v1",
                sessionId = "s",
                nonce = "n",
                issuedAtEpochMs = 1L,
                expiryEpochMs = 2L,
                hostSignature = "sig",
                nexusGrantId = "not-a-grant-id",
            )
            fail("非法 nexusGrantId 应当被拒绝")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("nexusGrantId"))
        }
    }

    private fun authorized(authority: GrantAuthority): HostGrantDecision.Authorized {
        val decision = HostGrantGate(authority, { true }).authorize(SessionAuthMode.HOST_GRANT, hostCaller)
        return decision as HostGrantDecision.Authorized
    }

    // ── 会话账本：续签与联动吊销 ─────────────────────────────────────────

    private val hostDriver = LinuxSessionRegistry.Driver(
        callerPackage = "com.abyss.tools",
        callerSignerSha256 = hostSignerHex,
        owner = LinuxSessionRegistry.Owner.HOST_INTERNAL,
        requesterId = "internal:terminal",
        authMode = SessionAuthMode.HOST_GRANT,
        callerUid = hostUid,
    )

    @Test
    fun `宿主授权会话 - 每次续签都重新经授权点并更新溯源`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        // 签发器与账本共用同一时钟：令牌何时临近过期、何时必须续签才是真实时机
        val registry = LinuxSessionRegistry(issuer(authority, { true }, clock = { now }), clock = { now })
        val first = registry.register("s-1", hostDriver)
        assertEquals("nx-0000000000000001", first.nexusGrantId)
        assertEquals(1, authority.authorized.size)

        // 距过期还早：沿用缓存令牌，不取权也不换 nonce
        now += 10_000L
        val cached = (registry.grantFor("s-1") as LinuxSessionRegistry.Lookup.Granted).grant
        assertEquals(first.nonce, cached.nonce)
        assertEquals(1, authority.authorized.size)

        // 进入提前量（距过期不足 10 秒）：重新经授权点取权并签发新令牌
        now += SessionGrantIssuer.INTERNAL_GRANT_TTL_SEC * 1000L - 10_000L - LinuxSessionRegistry.REFRESH_LEAD_MS
        val renewed = (registry.grantFor("s-1") as LinuxSessionRegistry.Lookup.Granted).grant
        assertEquals("nx-0000000000000002", renewed.nexusGrantId)
        assertTrue("续签必须换 nonce", renewed.nonce != first.nonce)
        assertEquals(2, authority.authorized.size)
        // 取权身份就是登记时钉下的 driver 身份（uid + 包名 + 证书摘要）
        assertEquals(hostCaller, authority.authorized.last().first)
    }

    @Test
    fun `续签替换旧令牌 - 被替换者依赖的归墟 grant 一并吊销`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        val registry = LinuxSessionRegistry(issuer(authority, { true }, clock = { now }), clock = { now })
        val first = registry.register("s-1", hostDriver)
        assertTrue("首个令牌仍在使用，不应被吊销", authority.revoked.isEmpty())

        now += SessionGrantIssuer.INTERNAL_GRANT_TTL_SEC * 1000L - LinuxSessionRegistry.REFRESH_LEAD_MS
        val renewed = (registry.grantFor("s-1") as LinuxSessionRegistry.Lookup.Granted).grant
        assertEquals(listOf(first.nexusGrantId), authority.revoked)

        registry.release("s-1")
        assertEquals("关闭会话只吊销当前令牌依赖的 grant", listOf(first.nexusGrantId, renewed.nexusGrantId), authority.revoked)
    }

    @Test
    fun `续签提前量的边界 - 差一毫秒仍沿用，正好到达即续签`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        val registry = LinuxSessionRegistry(issuer(authority, { true }, clock = { now }), clock = { now })
        val first = registry.register("s-1", hostDriver)
        val renewAt = first.expiryEpochMs - LinuxSessionRegistry.REFRESH_LEAD_MS

        now = renewAt - 1
        val before = (registry.grantFor("s-1") as LinuxSessionRegistry.Lookup.Granted).grant
        assertEquals("差一毫秒仍在沿用区间", first.nonce, before.nonce)
        assertEquals(1, authority.authorized.size)

        now = renewAt
        val atBoundary = (registry.grantFor("s-1") as LinuxSessionRegistry.Lookup.Granted).grant
        assertEquals("正好到达提前量即续签", "nx-0000000000000002", atBoundary.nexusGrantId)
        assertEquals(2, authority.authorized.size)
    }

    @Test
    fun `收尾用的缓存令牌 - 不经授权点、不续签，过期或释放后为空`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        val registry = LinuxSessionRegistry(issuer(authority, { true }, clock = { now }), clock = { now })
        val first = registry.register("s-1", hostDriver)
        // 授权点此刻已拒绝：收尾必须仍然拿得到尚未过期的那份令牌，且不再发起取权
        authority.grant = false
        now = first.expiryEpochMs - 1
        assertEquals(first, registry.cachedGrant("s-1"))
        assertEquals("取缓存令牌不经过授权点", 1, authority.authorized.size)

        now = first.expiryEpochMs
        assertNull("已过期的令牌不能再用于收尾", registry.cachedGrant("s-1"))
        assertNull(registry.cachedGrant("s-unknown"))

        registry.release("s-1")
        assertNull("会话释放后不再留下令牌", registry.cachedGrant("s-1"))
    }

    @Test
    fun `registerWith 沿用已签发的首个令牌 - 不再取权也不再签发`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        val sessionIssuer = issuer(authority, { true }, clock = { now })
        val registry = LinuxSessionRegistry(sessionIssuer, clock = { now })
        // 会话打开的真实流程：底座不再自行持有授权 → broker 经授权点签发首个令牌
        //（一次取权、一次签发），并把所用授权模式带在结果上
        val stripped = PluginIndex(plugins = fixtureIndex().plugins.map { it.copy(shizuku = null) })
        val binding = broker(sessionIssuer).getInternalSession(internalRequest(), stripped, installedBase, "s-open")
        val opened = binding as PluginBroker.Binding.Authorized
        assertEquals(SessionAuthMode.HOST_GRANT, opened.authMode)
        assertEquals(1, authority.authorized.size)

        registry.registerWith("s-open", hostDriver, opened.grant)
        val cached = (registry.grantFor("s-open") as LinuxSessionRegistry.Lookup.Granted).grant
        assertEquals("账本沿用的就是已签发的那份令牌", opened.grant.nonce, cached.nonce)
        assertEquals("登记本身不再取权", 1, authority.authorized.size)

        try {
            registry.registerWith("s-other", hostDriver, opened.grant)
            fail("令牌不属于该会话时应当拒绝登记")
        } catch (e: IllegalArgumentException) {
            assertNull(registry.driverOf("s-other"))
        }
    }

    @Test
    fun `宿主授权会话 - 归墟被吊销后续签 fail-closed 并给出人话错误码`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        val registry = LinuxSessionRegistry(issuer(authority, { true }, clock = { now }), clock = { now })
        registry.register("s-1", hostDriver)
        authority.grant = false
        now += SessionGrantIssuer.INTERNAL_GRANT_TTL_SEC * 1000L - LinuxSessionRegistry.REFRESH_LEAD_MS
        val lookup = registry.grantFor("s-1") as LinuxSessionRegistry.Lookup.Rejected
        assertEquals("E_NEXUS_DENIED", lookup.code)
        assertTrue(lookup.humanReason.contains("归墟未就绪"))
    }

    @Test
    fun `旧授权点会话 - 窗口到期后续签被拒并提示升级插件`() {
        val authority = FakeAuthority()
        var windowOpen = true
        var now = 1_000_000L
        val registry = LinuxSessionRegistry(issuer(authority, { windowOpen }, clock = { now }), clock = { now })
        val legacyDriver = hostDriver.copy(authMode = SessionAuthMode.LEGACY_OWN_AUTH, callerUid = null)
        assertNull(registry.register("s-legacy", legacyDriver).nexusGrantId)
        windowOpen = false
        now += SessionGrantIssuer.INTERNAL_GRANT_TTL_SEC * 1000L - LinuxSessionRegistry.REFRESH_LEAD_MS
        val lookup = registry.grantFor("s-legacy") as LinuxSessionRegistry.Lookup.Rejected
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", lookup.code)
        assertTrue(authority.authorized.isEmpty())
    }

    @Test
    fun `会话关闭 - 联动吊销该会话依赖的归墟 grant`() {
        val authority = FakeAuthority()
        val registry = LinuxSessionRegistry(issuer(authority, { true }))
        val grant = registry.register("s-1", hostDriver)
        assertTrue(registry.release("s-1"))
        assertFalse("不存在的会话无可释放", registry.release("s-1"))
        assertEquals(listOf(grant.nexusGrantId), authority.revoked)
        // 旧授权点会话没有归墟 grant，回收时不应产生吊销
        registry.register("s-legacy", hostDriver.copy(authMode = SessionAuthMode.LEGACY_OWN_AUTH))
        registry.release("s-legacy")
        assertEquals(1, authority.revoked.size)
    }

    @Test
    fun `宿主重启全量失效 - 所有会话依赖的归墟 grant 一并吊销且不重复`() {
        val authority = FakeAuthority()
        val sessionIssuer = issuer(authority, { true })
        val registry = LinuxSessionRegistry(sessionIssuer)
        registry.register("s-1", hostDriver)
        registry.register("s-2", hostDriver)
        assertEquals(2, registry.releaseAll())
        assertEquals(2, authority.revoked.size)
        assertEquals("每枚归墟 grant 只吊销一次", 2, authority.revoked.distinct().size)
        assertEquals("账本已清空，全量失效不再有可失效的会话", 0, sessionIssuer.invalidateAll())
        assertTrue(authority.revoked.all { it.startsWith("nx-") })
    }

    @Test
    fun `续签被拒 - 返回人话错误码且不签发新令牌，会话由调用方释放`() {
        val authority = FakeAuthority()
        var now = 1_000_000L
        val registry = LinuxSessionRegistry(issuer(authority, { true }, clock = { now }), clock = { now })
        registry.register("s-1", hostDriver)
        authority.grant = false
        now += SessionGrantIssuer.INTERNAL_GRANT_TTL_SEC * 1000L
        val lookup = registry.grantFor("s-1")
        assertTrue(lookup is LinuxSessionRegistry.Lookup.Rejected)
        assertEquals("E_NEXUS_DENIED", (lookup as LinuxSessionRegistry.Lookup.Rejected).code)
        // 登记时取权一次，被拒的续签又重新经了一次授权点：共两次取权尝试，均无新令牌
        assertEquals(2, authority.authorized.size)
        // 账本本身只报告结果；会话的收缩由调用方（LinuxRuntimeGateway）按统一口径执行
        assertNotNull(registry.driverOf("s-1"))
        registry.release("s-1")
        assertNull(registry.driverOf("s-1"))
    }

    @Test
    fun `Driver 取权身份 - 证书摘要归一为小写且缺 uid 时为空`() {
        assertEquals(hostCaller, hostDriver.toCaller())
        assertNull(hostDriver.copy(callerUid = null).toCaller())
        assertEquals(hostCaller, hostDriver.copy(authMode = SessionAuthMode.LEGACY_OWN_AUTH).toCaller())
    }

    @Test
    fun `登记时授权点拒绝 - 抛出带错误码的异常而不是签发`() {
        val authority = FakeAuthority(grant = false)
        val registry = LinuxSessionRegistry(issuer(authority, { true }))
        try {
            registry.register("s-denied", hostDriver)
            fail("授权点拒绝时不应完成登记")
        } catch (e: HostGrantDeniedException) {
            assertTrue(e.message!!.startsWith("[E_NEXUS_DENIED]"))
            assertNull("授权被拒的会话不得留在账本里", registry.driverOf("s-denied"))
            assertTrue(registry.active().isEmpty())
        }
    }

    // ── 内部通道：授权模式由底座提供方的声明决定 ─────────────────────────

    private fun broker(grantIssuer: SessionGrantIssuer, audits: MutableList<PluginBroker.AuditEvent> = mutableListOf()) =
        PluginBroker(
            resolver = DependencyResolver(hostAppVersion = SemVer.parse("0.10.0")!!),
            grantIssuer = grantIssuer,
            hostPackage = "com.abyss.tools",
            hostSignerSha256 = hostSignerColons,
            onAudit = { audits += it },
            hostUid = hostUid,
        )

    private fun internalRequest() = PluginBroker.Request(
        requesterId = "internal:terminal",
        capability = PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
        callerPackage = "com.abyss.tools",
        callerSignerSha256 = hostSignerHex,
    )

    @Test
    fun `内部通道 - 底座声明 ownAuth 即旧授权点，窗口内照常签发`() {
        val authority = FakeAuthority()
        val binding = broker(issuer(authority, { true })).getInternalSession(internalRequest(), fixtureIndex(), installedBase, "s-int")
        val ok = binding as PluginBroker.Binding.Authorized
        assertEquals("底座声明 ownAuth → 旧授权点", SessionAuthMode.LEGACY_OWN_AUTH, ok.authMode)
        assertNull(ok.grant.nexusGrantId)
        assertTrue(authority.authorized.isEmpty())
    }

    @Test
    fun `内部通道 - 底座声明 ownAuth 而窗口已关闭 - E_PLUGIN_UPGRADE_REQUIRED`() {
        val audits = mutableListOf<PluginBroker.AuditEvent>()
        val binding = broker(issuer(FakeAuthority(), { false }, Audits()), audits)
            .getInternalSession(internalRequest(), fixtureIndex(), installedBase, "s-int")
        val denied = binding as PluginBroker.Binding.Denied
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", denied.code)
        assertTrue(audits.single().outcome.startsWith("DENIED:E_PLUGIN_UPGRADE_REQUIRED"))
    }

    @Test
    fun `内部通道 - 索引里没有底座授权声明时按宿主授权并取权`() {
        val authority = FakeAuthority()
        val index = fixtureIndex()
        val stripped = PluginIndex(
            plugins = index.plugins.map { entry ->
                if (entry.id == PluginBroker.LINUX_BASE_PLUGIN_ID) entry.copy(shizuku = null) else entry
            },
        )
        val binding = broker(issuer(authority, { false })).getInternalSession(internalRequest(), stripped, installedBase, "s-int")
        val ok = binding as PluginBroker.Binding.Authorized
        assertNotNull(ok.grant.nexusGrantId)
        assertEquals(SessionAuthMode.HOST_GRANT, ok.authMode)
        assertEquals(hostCaller, authority.authorized.single().first)
    }

    @Test
    fun `内部通道 - 宿主授权模式但未装配宿主 uid - 拒绝取权`() {
        val authority = FakeAuthority()
        val noUidBroker = PluginBroker(
            resolver = DependencyResolver(hostAppVersion = SemVer.parse("0.10.0")!!),
            grantIssuer = issuer(authority, { true }),
            hostPackage = "com.abyss.tools",
            hostSignerSha256 = hostSignerColons,
        )
        val index = fixtureIndex()
        val stripped = PluginIndex(plugins = index.plugins.map { it.copy(shizuku = null) })
        val denied = noUidBroker.getInternalSession(internalRequest(), stripped, installedBase, "s-int") as PluginBroker.Binding.Denied
        assertEquals("E_NEXUS_DENIED", denied.code)
        assertTrue(authority.authorized.isEmpty())
    }

    // ── 消费方通道：授权模式跟随能力提供方 ───────────────────────────────

    private fun capabilityBinder(grantIssuer: SessionGrantIssuer, consumer: String): CapabilityBinder {
        val installed = mapOf(
            PluginBroker.LINUX_BASE_PLUGIN_ID to SemVer.parse("0.2.0")!!,
            "abyss-plugin-app-builder" to SemVer.parse("0.2.0")!!,
        )
        val trust = object : CapabilityBinder.CallerTrust {
            override fun isConsumerPlugin(packageName: String) = packageName == consumer
            override fun publisherFingerprint(packageName: String) = if (packageName == consumer) hostSignerHex else null
            override fun pluginIdOf(packageName: String) = if (packageName == consumer) "abyss-plugin-app-builder" else null
        }
        return CapabilityBinder(DependencyResolver(hostAppVersion = SemVer.parse("0.10.0")!!), grantIssuer, trust)
    }

    @Test
    fun `消费方通道 - 跟随底座声明走旧授权点（窗口内）`() {
        val authority = FakeAuthority()
        val binding = capabilityBinder(issuer(authority, { true }), "com.abyss.plugin.appbuilder").getCapability(
            CapabilityBinder.CallerIdentity("com.abyss.plugin.appbuilder", hostSignerHex),
            PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
            fixtureIndex(),
            installedBase + ("abyss-plugin-app-builder" to SemVer.parse("0.2.0")!!),
            "s-consumer",
            callerUid = 20001,
        )
        assertTrue(binding is CapabilityBinder.Binding.Authorized)
        assertNull((binding as CapabilityBinder.Binding.Authorized).grant.nexusGrantId)
        assertTrue(authority.authorized.isEmpty())
    }

    @Test
    fun `消费方通道 - 底座改为宿主授权后以消费方身份取权`() {
        val authority = FakeAuthority()
        val index = fixtureIndex()
        val stripped = PluginIndex(
            plugins = index.plugins.map { entry ->
                if (entry.id == PluginBroker.LINUX_BASE_PLUGIN_ID) entry.copy(shizuku = null) else entry
            },
        )
        val binding = capabilityBinder(issuer(authority, { false }), "com.abyss.plugin.appbuilder").getCapability(
            CapabilityBinder.CallerIdentity("com.abyss.plugin.appbuilder", hostSignerHex),
            PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
            stripped,
            installedBase + ("abyss-plugin-app-builder" to SemVer.parse("0.2.0")!!),
            "s-consumer",
            callerUid = 20001,
        )
        val ok = binding as CapabilityBinder.Binding.Authorized
        assertNotNull(ok.grant.nexusGrantId)
        val who = authority.authorized.single().first
        assertEquals(20001, who.uid)
        assertEquals("com.abyss.plugin.appbuilder", who.packageName)
        assertEquals(hostCert, who.certDigest)
    }

    @Test
    fun `消费方通道 - 宿主授权但拿不到 Binder 调用方 uid - 拒绝且不取权`() {
        val authority = FakeAuthority()
        val index = fixtureIndex()
        val stripped = PluginIndex(plugins = index.plugins.map { it.copy(shizuku = null) })
        val binding = capabilityBinder(issuer(authority, { false }), "com.abyss.plugin.appbuilder").getCapability(
            CapabilityBinder.CallerIdentity("com.abyss.plugin.appbuilder", hostSignerHex),
            PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
            stripped,
            installedBase + ("abyss-plugin-app-builder" to SemVer.parse("0.2.0")!!),
            "s-consumer",
        )
        assertEquals("E_NEXUS_DENIED", (binding as CapabilityBinder.Binding.Denied).code)
        assertTrue(authority.authorized.isEmpty())
    }

    // ── 双读窗口判定（Q-26）─────────────────────────────────────────────

    @Test
    fun `双读窗口 - 覆盖归墟落库的 minor 线与其后一条，到期自动关闭`() {
        assertTrue(NexusMigration.dualReadWindowOpen(SemVer.parse("0.12.44")))
        assertTrue(NexusMigration.dualReadWindowOpen(SemVer.parse("0.12.98")))
        assertTrue(NexusMigration.dualReadWindowOpen(SemVer.parse("0.13.0")))
        assertTrue(NexusMigration.dualReadWindowOpen(SemVer.parse("0.13.99")))
        assertFalse("达到窗口终点起旧授权点一律 fail-closed", NexusMigration.dualReadWindowOpen(SemVer.parse("0.14.0")))
        assertFalse(NexusMigration.dualReadWindowOpen(SemVer.parse("1.0.0")))
    }

    @Test
    fun `双读窗口 - 宿主版本解析不出来按窗口已关闭处理`() {
        assertFalse(NexusMigration.dualReadWindowOpen(null))
        assertEquals("0.14.0", NexusMigration.DUAL_READ_WINDOW_ENDS_AT)
    }

    // ── 授权动作唯一：签发必须携带授权点凭证 ───────────────────────────

    @Test
    fun `默认凭证只代表旧授权点放行 - 宿主授权签发必须显式携带取权结果`() {
        val legacy = HostGrantDecision.Authorized.LEGACY
        assertEquals(SessionAuthMode.LEGACY_OWN_AUTH, legacy.mode)
        assertNull(legacy.nexusGrant)
    }
}
