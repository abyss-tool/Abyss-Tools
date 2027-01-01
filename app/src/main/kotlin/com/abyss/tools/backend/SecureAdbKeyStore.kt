package com.abyss.tools.backend

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import com.abyss.tools.core.shell.wireless.AdbKey
import com.abyss.tools.core.shell.wireless.AdbKeyStore
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.RSAKeyGenParameterSpec
import javax.security.auth.x500.X500Principal

/**
 * AndroidKeyStore 形态的配对密钥存储（DL-029 工作包 A，`:core:shell` 纯 JVM 之外的
 * Android 落地——经 [AdbKeyStore] 接口注入，模块纪律不破坏）。
 *
 * 安全性质（官方语义）：
 *  - 密钥在 keystore 内就地生成，材料不可导出、永不进入应用进程；
 *  - 条目按 uid 域隔离，仅本应用可用；
 *  - 真机默认 TEE/StrongBox 硬件背书；模拟器为软件 KeyMint——**模拟器证据不得
 *    写成硬件安全模块验证**（安全等级如实记录进 DiagnosticsLog）。
 *
 * fail-closed：keystore 不可用（生成/读取异常）→ 无线配对能力不可用（上层人话化），
 * **绝不回退文件明文存储**（设计报告 §2 第 3/12 条裁决）。
 */
class SecureAdbKeyStore(private val alias: String = DEFAULT_ALIAS) : AdbKeyStore {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    // 理由：条目损坏 / 被系统清除 / keystore 异常一律按「无钥」fail-closed（重新生成须重新配对），不抛到界面
    override fun load(): AdbKey? = runCatching { readEntry() }.getOrNull()

    override fun createNew(): AdbKey {
        delete() // 生成前清残留条目（幂等——旧身份不残留）
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setKeySize(KEY_BITS)
                // 指数钉 65537（F4）：AndroidPubkey 硬校验，生成与编码两侧不允许漂移
                .setAlgorithmParameterSpec(RSAKeyGenParameterSpec(KEY_BITS, RSAKeyGenParameterSpec.F4))
                // SHA-256 = TLS 1.3 CertificateVerify（rsa_pss_rsae_sha256 / rsa_pkcs1_sha256）与平台自签证书所需
                .setDigests(KeyProperties.DIGEST_SHA256)
                // PKCS1 = 自签证书签名与算法回退；PSS = TLS 1.3 主路径（配对通道自实现栈 + 连接通道 JSSE 共用）
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setCertificateSubject(X500Principal("CN=AbyssTools"))
                .setCertificateSerial(BigInteger(SERIAL_BITS, SecureRandom())) // 随机正序列号
                // 设计报告 §2 第 6 条：凭据威胁模型 = 提取，非设备解锁后滥用——不绑用户认证
                .setUserAuthenticationRequired(false)
                .build(),
        )
        generator.generateKeyPair()
        return load() ?: throw java.security.KeyStoreException("AndroidKeyStore 条目生成后读取失败（别名 $alias）")
    }

    override fun delete() {
        // 幂等删除（撤销配对）：条目不存在不视为失败
        runCatching { if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias) }
    }

    /** 当前条目的安全等级描述（仅诊断登记用——真机 TEE / 模拟器软件如实区分）。 */
    fun securityLevelDescription(): String = runCatching {
        val key = keyStore.getKey(alias, null) ?: return "无条目"
        val info = KeyFactory.getInstance(key.algorithm).getKeySpec(key, KeyInfo::class.java)
        if (Build.VERSION.SDK_INT >= 31) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "STRONGBOX（硬件安全单元）"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TRUSTED_ENVIRONMENT（TEE）"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "SOFTWARE（软件 KeyMint——模拟器形态，非硬件安全模块）"
                else -> "UNKNOWN(${info.securityLevel})"
            }
        } else {
            if (info.isInsideSecurityHardware) "HARDWARE（安全硬件内）" else "SOFTWARE（软件实现——非硬件安全模块）"
        }
    }.getOrDefault("UNKNOWN（读取失败）")

    private fun readEntry(): AdbKey? {
        val key = keyStore.getKey(alias, null) as? PrivateKey ?: return null
        val certificate = keyStore.getCertificate(alias) as? X509Certificate ?: return null
        return AdbKey.fromCertificateEntry(key, certificate)
    }

    companion object {
        private const val ANDROID_KEYSTORE: String = "AndroidKeyStore"

        /** 生产配对密钥条目别名（测试用独立别名，勿共用）。 */
        const val DEFAULT_ALIAS: String = "abyss-adb-wireless-key"
        const val KEY_BITS: Int = 2048
        private const val SERIAL_BITS: Int = 63
    }
}
