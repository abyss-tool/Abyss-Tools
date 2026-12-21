package com.abyss.tools.core.plugin

import com.abyss.tools.plugin.api.PluginContract
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 扩展点仲裁环境装配（N-SUB-001 FR-003 —— 纯 JVM）：把「签名索引 + 本机安装账本」
 * 折算成 [ExtensionRegistry.Environment] 与待仲裁的声明清单。
 *
 * 能力环境的事实源只有两处：索引里各插件的 `provides[]`（能力 id）与 Linux 底座的
 * 能力描述（当前**已实现**的域能提供哪些特性）。不在这里自判引擎状态 —— 引擎是否
 * 真正就绪由底座在打开会话时裁决。
 */
object ExtensionEnvironment {

    /** v3 契约族描述符里的已实现域特性；缺省回落 v1 描述的 PRoot 域（唯一已实现的域）。 */
    const val CAPABILITY_LINUX_RUNTIME_V2: String = "linux-runtime-v2"
    const val CAPABILITY_LINUX_RUNTIME_V1: String = "linux-runtime-v1"
    const val DOMAIN_PROOT_USERLAND: String = "PROOT_USERLAND"

    /**
     * 汇总索引里全部扩展声明。
     *
     * 可信度：索引经 minisign detached 签名与 `ChannelPolicy` 校验后才到达这里，声明本身
     * 视为可信；**已安装 APK 的签名**在宿主绑定 / 打开面板时另行按发布者指纹校验
     * （`PluginSignerGuard` / `LinuxRuntimeClient`），不采信插件自报。
     */
    fun declarations(index: PluginIndex, installedIds: Set<String>): List<Pair<ExtensionRegistry.Provider, com.abyss.tools.plugin.api.ExtensionDeclaration>> =
        index.plugins.flatMap { entry ->
            entry.extensions.map { declaration ->
                ExtensionRegistry.Provider(
                    pluginId = entry.id,
                    packageName = entry.packageName,
                    installed = entry.id in installedIds,
                    trusted = true,
                ) to declaration
            }
        }

    /** Linux 底座当前可提供的特性（已安装时；未安装为空集）。 */
    fun linuxRuntimeFeatures(index: PluginIndex, installedIds: Set<String>): Set<String> {
        val provider = index.plugins.firstOrNull { it.id in installedIds && it.providesLinuxRuntime }
            ?: return emptySet()
        val capabilities = provider.capabilities ?: return emptySet()
        val v2 = implementedFeatures(capabilities[CAPABILITY_LINUX_RUNTIME_V2], implementedOnly = true)
        if (v2.isNotEmpty()) return v2
        return implementedFeatures(capabilities[CAPABILITY_LINUX_RUNTIME_V1], implementedOnly = false)
    }

    /**
     * 从能力描述对象里取特性集合。
     * - v2 描述符（[implementedOnly] = true）：只取 `implemented != false` 的域；
     * - v1 描述（[implementedOnly] = false）：只取 PRoot 域（v1 时代唯一实现的域）。
     */
    fun implementedFeatures(description: kotlinx.serialization.json.JsonElement?, implementedOnly: Boolean): Set<String> {
        val obj = description as? JsonObject ?: return emptySet()
        val domains = obj["domains"] as? JsonArray ?: return emptySet()
        return domains.mapNotNull { it as? JsonObject }
            .filter { domain ->
                if (implementedOnly) domain["implemented"]?.jsonPrimitive?.booleanOrNull != false else domain["id"]?.jsonPrimitive?.content == DOMAIN_PROOT_USERLAND
            }
            .flatMap { domain -> (domain["features"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty() }
            .toSet()
    }

    fun of(
        index: PluginIndex,
        installedIds: Set<String>,
        hostApi: Int = PluginContract.HOST_API_VERSION,
    ): ExtensionRegistry.Environment = ExtensionRegistry.Environment(
        hostApi = hostApi,
        availableFeatures = linuxRuntimeFeatures(index, installedIds),
        availableCapabilities = index.plugins
            .filter { it.id in installedIds }
            .flatMap { it.provides }
            .map { it.capability }
            .toSet(),
    )
}
