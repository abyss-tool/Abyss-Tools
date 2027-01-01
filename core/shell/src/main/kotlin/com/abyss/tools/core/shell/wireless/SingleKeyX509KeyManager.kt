package com.abyss.tools.core.shell.wireless

import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/**
 * 单证书单别名的 TLS 客户端 KeyManager（DL-029 工作包 A）。
 *
 * 替换原「内存 PKCS12 + KeyManagerFactory」装配：PKCS12 `setKeyEntry` 要求私钥
 * 可编码导出，AndroidKeyStore 不可导出密钥物理上装不进去——而 JSSE 只需要
 * KeyManager 在握手时交出私钥句柄与证书链，签名由 TLS 栈委托密钥后端完成
 * （官方背书：Android Keystore 等不透明签名密钥可用于 TLS 的 RSA-PSS 签名）。
 *
 * 软件密钥与 keystore 密钥同走本类——单一路径，消除双路径行为漂移；
 * 软件面由既有 JDK 互通测试继续覆盖，keystore 面由模拟器矩阵覆盖。
 */
class SingleKeyX509KeyManager(
    private val alias: String,
    private val privateKey: PrivateKey,
    private val certificateChain: Array<X509Certificate>,
) : X509ExtendedKeyManager() {

    override fun getClientAliases(keyType: String, issuers: Array<out Principal>?): Array<String> = arrayOf(alias)

    override fun chooseClientAlias(
        keyType: Array<out String>,
        issuers: Array<out Principal>?,
        socket: Socket?,
    ): String = alias

    override fun chooseEngineClientAlias(
        keyType: Array<out String>,
        issuers: Array<out Principal>?,
        engine: SSLEngine?,
    ): String = alias

    override fun getServerAliases(keyType: String, issuers: Array<out Principal>?): Array<String>? = null

    override fun chooseServerAlias(keyType: String, issuers: Array<out Principal>?, socket: Socket?): String? = null

    override fun chooseEngineServerAlias(keyType: String, issuers: Array<out Principal>?, engine: SSLEngine?): String? = null

    override fun getCertificateChain(alias: String): Array<X509Certificate>? =
        // 复审 F-G：JCA 契约——陌生 alias 返回 null（空数组会被当作「有链但空」）；
        // JSSE 实际只查询 chooseClientAlias 返回的别名，此处为契约正确性钉死
        if (alias == this.alias) certificateChain.copyOf() else null

    override fun getPrivateKey(alias: String): PrivateKey? = if (alias == this.alias) privateKey else null
}
