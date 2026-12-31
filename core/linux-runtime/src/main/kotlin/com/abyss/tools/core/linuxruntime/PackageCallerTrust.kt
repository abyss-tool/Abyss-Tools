package com.abyss.tools.core.linuxruntime

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.plugin.CapabilityBinder

/**
 * 基于包管理与动态登记表的调用方信任源（纯判定，零 Android 依赖 —— 可单测）。
 *
 * 登记来源两级（动态优先）：
 *  1. **动态**：已安装插件 manifest 的 `packageName`（hub 0.5.0 起索引/manifest 透传）
 *     —— 新插件升版自带包名即自动入册，无需主壳发版；
 *  2. **静态兜底**：[LinuxPluginPackages.CONSUMER_PACKAGES]（索引未携带包名的旧插件，
 *     manifest 缺字段时仍可用）。
 *
 * 发布者指纹使用主壳钉死的**插件发布指纹集合**（abyss-plugin-* 各仓发布密钥；
 * 签名不在集合内由 CapabilityBinder 拒绝）。
 */
class PackageCallerTrust(
    pluginSignersSha256: Collection<String>,
    private val installed: () -> Map<String, SemVer>,
    private val installedPackageNames: () -> Map<String, String> = { emptyMap() },
) : CapabilityBinder.CallerTrust {

    private val fingerprints: Set<String> = pluginSignersSha256.map { it.trim().replace(":", "").uppercase() }.toSet()

    /** 包名 → 插件 id 的合并视图（动态 manifest 登记 + 静态兜底；动态优先 ——
     * Map.plus 右操作数覆盖同键，静态表在左侧只作缺键兜底）。 */
    private fun registry(): Map<String, String> = LinuxPluginPackages.CONSUMER_PACKAGES + installedPackageNames()

    override fun isConsumerPlugin(packageName: String): Boolean {
        val pluginId = registry()[packageName] ?: return false
        return installed().containsKey(pluginId)
    }

    override fun publisherFingerprint(packageName: String): String? =
        if (registry().containsKey(packageName)) fingerprints.firstOrNull() else null

    override fun publisherFingerprints(packageName: String): Set<String> =
        if (registry().containsKey(packageName)) fingerprints else emptySet()

    override fun pluginIdOf(packageName: String): String? = registry()[packageName]
}
