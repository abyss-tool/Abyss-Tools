package com.abyss.tools.core.device.compat.signed

/**
 * P11-D · 最小签名兼容档案的信任根管理接口（授权书 3.3「信任根管理接口」）。
 *
 * 信任根 = 允许为兼容档案签名的公钥集（minisign 公钥块文本）+ 允许的签发者
 * 标识集。**生产信任根的配置归负责人单独审批**：未获批前装配层必须使用
 * [Unconfigured]——验证器据此保持「未激活」（任何档案都不被接收，不得用测试
 * 密钥冒充生产信任根）。测试注入 [of] 构造的测试信任根（密钥在测试内生成）。
 */
interface CompatTrustRoot {
    /** 是否已配置（false = 验证器未激活——fail-closed，一律 [SignedProfileVerification.TrustRootUnconfigured]）。 */
    val configured: Boolean

    /** 受信公钥块文本（minisign 0.11 公钥格式）。 */
    fun trustedKeys(): List<String>

    /** 允许的签发者标识（档案 `issuer` 须在此集合内）。 */
    val allowedIssuers: Set<String>

    companion object {
        /** 未配置（生产默认——直到负责人批准信任根）。 */
        val Unconfigured: CompatTrustRoot = object : CompatTrustRoot {
            override val configured: Boolean get() = false
            override fun trustedKeys(): List<String> = emptyList()
            override val allowedIssuers: Set<String> get() = emptySet()
        }

        /** 已配置信任根（测试 / 未来生产装配用——生产使用须负责人批准）。 */
        fun of(keys: List<String>, issuers: Set<String>): CompatTrustRoot {
            require(keys.isNotEmpty()) { "信任根至少一把公钥" }
            require(issuers.isNotEmpty()) { "信任根至少一个签发者" }
            return object : CompatTrustRoot {
                override val configured: Boolean get() = true
                override fun trustedKeys(): List<String> = keys.toList()
                override val allowedIssuers: Set<String> = issuers.toSet()
            }
        }
    }
}
