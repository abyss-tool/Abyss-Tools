package com.abyss.tools.install

import android.content.pm.Signature
import java.security.MessageDigest

/**
 * 发布者签名指纹（fail-closed 硬校验常量）。
 *
 * v0.5.0 起 meng411722 身份签名，指纹恒定 —— 宿主自更新（包名
 * com.abyss.tools 的覆盖安装）在「与在装版本同签名」之上额外做
 * **发布者指纹硬校验**：待装 APK 的签名证书 SHA-256 必须命中本常量。
 * 双保险语义：同签名防「伪装成任意第三方包」，指纹锚点防「历史泄露
 * 签名之外的新来源」被误认为可信（两者都过才放行）。
 *
 * 轮换流程（如未来需要）见 docs/SECURITY.md —— 需同步更新本常量并
 * 引导存量用户卸载重装。
 */
object PublisherSignatures {

    /** 期望的发布签名证书 SHA-256 指纹（冒号分隔大写十六进制）。 */
    const val PINNED_SHA256: String =
        "76:03:78:21:44:88:D6:20:79:78:BA:1E:37:E6:DC:82:AB:C2:DE:72:C9:F6:C6:7D:9B:44:95:15:8A:99:B7:69"

    fun matches(fingerprint: String): Boolean =
        fingerprint.equals(PINNED_SHA256, ignoreCase = true)

    /**
     * 插件发布签名证书的 SHA-256 指纹集合（冒号分隔大写十六进制）。
     *
     * 插件 APK（abyss-plugin-* 各仓）由各插件仓的 Plugin Release 流水线签名，密钥
     * `abyss-plugin-signing` 存在各插件仓的 Actions secrets —— 与主壳自更新用的
     * [PINNED_SHA256] **不是同一把**。主壳在两处校验插件签名，均以本集合为准：
     *  - 绑定 Linux 运行环境插件（导出的服务，拿到的是宿主身份的 grant）；
     *  - 消费方插件申请能力绑定（`CapabilityBinder` 四重校验的第二重）。
     * 此前这两处直接复用 [PINNED_SHA256]，而所有已发布的插件 APK 都由插件密钥签名，
     * 结果是主壳对任何一个已发布插件都报「签名与发布者指纹不符」。
     *
     * 纪律：**只增不减**。新增一把插件发布密钥 = 新增一行 + 走 ADR；轮换不删旧行
     * （存量用户重装前仍需通过）。指纹取自发布流水线 `apksigner verify --print-certs`
     * 的实测值（各插件仓 Release 说明里标注了前 16 位）。
     */
    val PLUGIN_SIGNERS_SHA256: List<String> = listOf(
        // abyss-plugin-signing（abyss-plugin-linux v0.3.0 / v0.5.0、abyss-plugin-app-builder v0.4.1 实测）
        "D0:C7:38:F4:C9:46:6B:D1:20:F7:B1:9D:0F:D1:C6:EB:7D:BD:D8:68:D9:73:69:17:54:E9:54:17:43:5B:7D:CA",
    )

    /** 插件签名证书指纹是否命中钉死的插件发布指纹集合（与冒号写法、大小写无关）。 */
    fun matchesPluginSigner(fingerprint: String): Boolean {
        val actual = fingerprint.replace(":", "").uppercase()
        return PLUGIN_SIGNERS_SHA256.any { it.replace(":", "").uppercase() == actual }
    }

    /** 签名证书 → SHA-256 指纹（与 apksigner verify --print-certs 同形态）。 */
    fun sha256Fingerprint(signature: Signature): String =
        MessageDigest.getInstance("SHA-256")
            .digest(signature.toByteArray())
            .joinToString(":") { "%02X".format(it) }
}
