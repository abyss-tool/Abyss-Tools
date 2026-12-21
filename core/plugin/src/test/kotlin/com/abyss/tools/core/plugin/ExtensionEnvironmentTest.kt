package com.abyss.tools.core.plugin

import com.abyss.tools.plugin.api.PluginContract
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 扩展点仲裁环境装配（N-SUB-001 FR-003）：能力与特性的事实源只认索引与安装账本。 */
class ExtensionEnvironmentTest {

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)!!.readBytes().decodeToString()

    private val index: PluginIndex = PluginParsers.parseIndex(resource("plugins-index.json"))

    @Test
    fun `索引夹具携带 Linux 插件的五个扩展声明`() {
        val linux = index.plugins.single { it.id == "abyss-plugin-linux" }
        assertEquals(5, linux.extensions.size)
        // 夹具不带 negotiation：缺省即 STRICT（旧插件行为不变），协商放行由 NegotiationPolicyTest 覆盖
        assertEquals(null, linux.negotiation)
        assertEquals(NegotiationPolicy.STRICT, linux.negotiationPolicy)
        // 夹具与 abyss-plugin-linux 仓的契约夹具逐字节同源（测试夹具即通道契约镜像）
        val fixture = resource("abyss-extension-v1.json")
        assertTrue(fixture.contains("abyss-plugin-linux.terminal"))
        linux.extensions.forEach { declaration ->
            assertTrue(fixture.contains("\"${declaration.id}\""))
        }
    }

    @Test
    fun `已安装时的能力环境 - Linux 特性取自已实现的域`() {
        val installed = setOf("abyss-plugin-linux")
        val environment = ExtensionEnvironment.of(index, installed)
        assertEquals(PluginContract.HOST_API_VERSION, environment.hostApi)
        assertEquals(setOf("EXEC", "PTY", "FILE_IO", "PKG_INSTALL"), environment.availableFeatures)
        assertTrue("linux-runtime-v1" in environment.availableCapabilities)
    }

    @Test
    fun `未安装 Linux 时特性为空 能力只含已安装插件`() {
        val environment = ExtensionEnvironment.of(index, installedIds = setOf("abyss-plugin-virus-guard"))
        assertTrue(environment.availableFeatures.isEmpty())
        assertTrue("linux-runtime-v1" !in environment.availableCapabilities)
    }

    @Test
    fun `v2 描述符只取 implemented 域的特性`() {
        val descriptor = buildJsonObject {
            put(
                "domains",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("id", JsonPrimitive("PROOT_USERLAND"))
                            put("implemented", JsonPrimitive(true))
                            put("features", buildJsonArray { add(JsonPrimitive("EXEC")); add(JsonPrimitive("PTY")) })
                        },
                    )
                    add(
                        buildJsonObject {
                            put("id", JsonPrimitive("QEMU_VM"))
                            put("implemented", JsonPrimitive(false))
                            put("features", buildJsonArray { add(JsonPrimitive("VNC")) })
                        },
                    )
                },
            )
        }
        assertEquals(setOf("EXEC", "PTY"), ExtensionEnvironment.implementedFeatures(descriptor, implementedOnly = true))
        // v1 模式只认 PRoot 域（v1 时代唯一实现的域）：QEMU 域的 VNC 即使声明了也不计入
        assertEquals(setOf("EXEC", "PTY"), ExtensionEnvironment.implementedFeatures(descriptor, implementedOnly = false))
    }

    @Test
    fun `声明清单按索引展开且安装态随账本`() {
        val declarations = ExtensionEnvironment.declarations(index, installedIds = setOf("abyss-plugin-linux"))
        assertEquals(5, declarations.size)
        assertTrue(declarations.all { it.first.pluginId == "abyss-plugin-linux" && it.first.installed && it.first.trusted })
        val none = ExtensionEnvironment.declarations(index, installedIds = emptySet())
        assertTrue(none.all { !it.first.installed })
    }
}
