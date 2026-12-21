package com.abyss.tools.core.plugin

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.plugin.api.ExtensionDeclaration
import com.abyss.tools.plugin.api.ExtensionPointType
import com.abyss.tools.plugin.api.PluginContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扩展点注册表（Abyss Substratum M0 · N-SUB-001 FR-002 / FR-003 / FR-015）。
 *
 * 覆盖 AC-002（类型白名单与槽位）、AC-003（槽位仲裁与排序）、AC-004（不可用原因可见）、
 * AC-016（来源不可信不注册）。输入全部为纯数据，零 Android 依赖。
 */
class ExtensionRegistryTest {

    private val registry = ExtensionRegistry()

    private fun declaration(
        id: String,
        type: ExtensionPointType = ExtensionPointType.WORKSPACE_PANEL,
        slot: String = ExtensionRegistry.SlotRule.SLOT_WORKSPACE,
        rank: Int = 0,
        features: List<String> = emptyList(),
        capabilities: List<String> = emptyList(),
        minHostApi: Int = 3,
    ) = ExtensionDeclaration(
        id = id,
        type = type.name,
        provides = id.substringAfterLast('.'),
        slot = slot,
        version = "1.0.0",
        requiresFeatures = features,
        requiresCapabilities = capabilities,
        minHostApi = minHostApi,
        rank = rank,
    )

    private val linux = ExtensionRegistry.Provider(
        pluginId = "abyss-plugin-linux",
        packageName = "com.abyss.plugin.linux",
        installed = true,
        trusted = true,
    )

    private val ready = ExtensionRegistry.Environment(
        hostApi = PluginContract.HOST_API_VERSION,
        availableFeatures = setOf("EXEC", "PTY", "FILE_IO", "PKG_INSTALL"),
        availableCapabilities = setOf("linux-runtime-v1"),
    )

    @Test
    fun `十类扩展点均有默认槽位可落座`() {
        assertEquals(10, ExtensionPointType.entries.size)
        ExtensionPointType.entries.forEach { type ->
            assertTrue("类型 $type 无槽位", ExtensionRegistry.SlotRule.DEFAULT.any { it.accepts.contains(type) })
        }
        assertEquals(
            listOf("nav", "workspace", "panel", "terminal", "settings", "service"),
            ExtensionRegistry.SlotRule.DEFAULT.map { it.id },
        )
    }

    @Test
    fun `可信已安装且能力特性满足则可用并按槽位顺序排序`() {
        val result = registry.arbitrate(
            listOf(
                linux to declaration("abyss-plugin-linux.files", slot = ExtensionRegistry.SlotRule.SLOT_PANEL, rank = 30),
                linux to declaration("abyss-plugin-linux.status", rank = 10),
                linux to declaration("abyss-plugin-linux.terminal", ExtensionPointType.TERMINAL_BACKEND, ExtensionRegistry.SlotRule.SLOT_TERMINAL),
            ),
            ready,
        )
        // 顺序 = 槽位表顺序（workspace → panel → terminal），而不是声明顺序或 id 顺序
        assertEquals(
            listOf("abyss-plugin-linux.status", "abyss-plugin-linux.files", "abyss-plugin-linux.terminal"),
            result.available.map { it.declaration.id },
        )
        assertTrue(result.unavailable.isEmpty())
        assertTrue(result.rejected.isEmpty())
        assertEquals(1, result.availableIn(ExtensionRegistry.SlotRule.SLOT_TERMINAL).size)
    }

    @Test
    fun `特性不满足 - 显示但标不可用并点名特性（禁止隐藏失败）`() {
        val display = declaration("display-bridge-vnc", ExtensionPointType.DISPLAY_BRIDGE, features = listOf("VNC"))
        val result = registry.arbitrate(listOf(linux to display), ready)
        val bound = result.unavailable.single()
        assertEquals("X_EXT_UNAVAILABLE", bound.code)
        assertTrue(bound.reason.contains("VNC"))
        assertTrue(result.available.isEmpty())
    }

    @Test
    fun `能力不满足与未安装各有明确原因码`() {
        val result = registry.arbitrate(
            listOf(
                linux to declaration("abyss-plugin-linux.step", ExtensionPointType.TASK_STEP, ExtensionRegistry.SlotRule.SLOT_SERVICE, capabilities = listOf("linux-runtime-v2")),
                linux.copy(installed = false) to declaration("abyss-plugin-linux.status"),
            ),
            ready,
        )
        val byId = result.unavailable.associateBy { it.declaration.id }
        assertEquals("X_EXT_UNAVAILABLE", byId.getValue("abyss-plugin-linux.step").code)
        assertTrue(byId.getValue("abyss-plugin-linux.step").reason.contains("linux-runtime-v2"))
        assertEquals("E_DEP_MISSING", byId.getValue("abyss-plugin-linux.status").code)
    }

    @Test
    fun `宿主 API 不足 - 注册但不可用（X_EXT_HOST_API_TOO_LOW）`() {
        val result = registry.arbitrate(
            listOf(linux to declaration("abyss-plugin-linux.status", minHostApi = 4)),
            ready.copy(hostApi = 3),
        )
        assertEquals("X_EXT_HOST_API_TOO_LOW", result.unavailable.single().code)
    }

    @Test
    fun `来源不可信 - 一律不注册（E_SIGNATURE_MISMATCH）`() {
        val result = registry.arbitrate(listOf(linux.copy(trusted = false) to declaration("abyss-plugin-linux.status")), ready)
        assertEquals("E_SIGNATURE_MISMATCH", result.rejected.single().code)
        assertTrue(result.available.isEmpty() && result.unavailable.isEmpty())
    }

    @Test
    fun `类型未登记 槽位越界 id 重复 - 不予注册`() {
        val result = registry.arbitrate(
            listOf(
                linux to declaration("abyss-plugin-linux.root", slot = "nav"),
                linux to ExtensionDeclaration(id = "abyss-plugin-linux.shell", type = "ROOT_SHELL", provides = "sh", slot = "service", version = "1.0.0"),
                linux to declaration("abyss-plugin-linux.dup", rank = 5),
                linux to declaration("abyss-plugin-linux.dup", rank = 1),
            ),
            ready,
        )
        val byId = result.rejected.associateBy { it.declaration.id }
        assertEquals("X_EXT_SLOT_DENIED", byId.getValue("abyss-plugin-linux.root").code)
        assertEquals("X_EXT_TYPE_UNKNOWN", byId.getValue("abyss-plugin-linux.shell").code)
        assertEquals("X_EXT_DUPLICATE_ID", byId.getValue("abyss-plugin-linux.dup").code)
        // 重复 id 保留 rank 更小（更靠前）的一条：被拒的是 rank=5 的那条
        assertEquals(5, byId.getValue("abyss-plugin-linux.dup").declaration.rank)
        assertEquals(1, result.available.single { it.declaration.id == "abyss-plugin-linux.dup" }.declaration.rank)
    }

    @Test
    fun `槽位超限按 rank 截断（防刷屏）`() {
        val declarations = (1..5).map { linux to declaration("abyss-plugin-linux.t$it", ExtensionPointType.TERMINAL_BACKEND, ExtensionRegistry.SlotRule.SLOT_TERMINAL, rank = it) }
        val result = registry.arbitrate(declarations, ready)
        assertEquals(4, result.available.size)
        val overflow = result.unavailable.single()
        assertEquals("X_EXT_SLOT_FULL", overflow.code)
        assertEquals("abyss-plugin-linux.t5", overflow.declaration.id)
    }

    @Test
    fun `槽位规则形态校验`() {
        try {
            ExtensionRegistry.SlotRule("", setOf(ExtensionPointType.NAV_ENTRY), 1)
            error("空槽位 id 应被拒绝")
        } catch (expected: IllegalArgumentException) {
        }
        try {
            ExtensionRegistry.SlotRule("x", emptySet(), 1)
            error("空 accepts 应被拒绝")
        } catch (expected: IllegalArgumentException) {
        }
    }
}

/** 协商策略与依赖解析（N-SUB-001 FR-005 · AC-001 ③ / AC-007）。 */
class NegotiationPolicyTest {

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)!!.readBytes().decodeToString()

    private fun indexWith(negotiation: String?): PluginIndex {
        val base = PluginParsers.parseIndex(resource("plugins-index.json"))
        val entries = base.plugins.map { entry ->
            if (entry.id == "abyss-plugin-linux") {
                entry.copy(minHost = 3, negotiation = negotiation)
            } else {
                entry
            }
        }
        return base.copy(plugins = entries)
    }

    @Test
    fun `缺省与非法值一律按 STRICT`() {
        assertEquals(NegotiationPolicy.STRICT, NegotiationPolicy.parse(null))
        assertEquals(NegotiationPolicy.STRICT, NegotiationPolicy.parse("MAYBE"))
        assertEquals(NegotiationPolicy.STRICT, NegotiationPolicy.parse(""))
        assertEquals(NegotiationPolicy.DEGRADE, NegotiationPolicy.parse(" DEGRADE "))
        // 大小写敏感（与底座 kotlinx-serialization 枚举一致）：小写不是合法枚举名，不猜成「可降级」
        assertEquals(NegotiationPolicy.STRICT, NegotiationPolicy.parse("degrade"))
        assertEquals(NegotiationPolicy.STRICT, NegotiationPolicy.parse(" degrade "))
        assertEquals("E_HOST_API_TOO_LOW", NegotiationPolicy.diagnosticCode(NegotiationPolicy.STRICT, 3, 2))
        assertEquals("X_NEG_HOST_API_DEGRADED", NegotiationPolicy.diagnosticCode(NegotiationPolicy.DEGRADE, 3, 2))
        assertEquals("X_NEG_PROVISIONAL", NegotiationPolicy.diagnosticCode(NegotiationPolicy.PROVISIONAL, 3, 2))
        assertNull(NegotiationPolicy.diagnosticCode(NegotiationPolicy.DEGRADE, 2, 3))
    }

    @Test
    fun `STRICT 宿主 API 不足硬拒（旧插件行为不变）`() {
        val resolver = DependencyResolver(hostApiVersion = 2, hostAppVersion = SemVer.parse("0.10.0")!!)
        val rejection = resolver.resolve("abyss-plugin-linux", indexWith(null), installed = emptyMap())
        assertTrue(rejection is DependencyResolver.Resolution.Rejection)
        assertEquals("E_HOST_API_TOO_LOW", (rejection as DependencyResolver.Resolution.Rejection).code)
    }

    @Test
    fun `DEGRADE 与 PROVISIONAL 协商放行并携带诊断码`() {
        val resolver = DependencyResolver(hostApiVersion = 2, hostAppVersion = SemVer.parse("0.10.0")!!)
        val degraded = resolver.resolve("abyss-plugin-linux", indexWith("DEGRADE"), installed = emptyMap())
        val plan = degraded as DependencyResolver.Resolution.InstallPlan
        assertEquals("X_NEG_HOST_API_DEGRADED", plan.negotiationCodes["abyss-plugin-linux"])
        assertEquals(listOf("abyss-plugin-linux"), plan.installOrder.map { it.id })

        val provisional = resolver.resolve("abyss-plugin-linux", indexWith("PROVISIONAL"), installed = emptyMap())
        val provisionalPlan = provisional as DependencyResolver.Resolution.InstallPlan
        assertEquals("X_NEG_PROVISIONAL", provisionalPlan.negotiationCodes["abyss-plugin-linux"])
    }

    @Test
    fun `宿主满足门槛时无需协商`() {
        val resolver = DependencyResolver(hostApiVersion = 3, hostAppVersion = SemVer.parse("0.10.0")!!)
        val plan = resolver.resolve("abyss-plugin-linux", indexWith("DEGRADE"), installed = emptyMap())
        assertTrue(plan is DependencyResolver.Resolution.InstallPlan)
        assertTrue((plan as DependencyResolver.Resolution.InstallPlan).negotiationCodes.isEmpty())
    }

}
