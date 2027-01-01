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

    /**
     * 读取条目（DL-029 A · 独立设计审查 F-4 的异常分类学）：
     *  - **条目干净不存在**（`containsAlias == false`）→ 返回 null（上层按未配对处理，可安全重建）；
     *  - **条目级损坏**（别名在但钥/证书不可用）→ 删除损坏条目后返回 null（该钥已不可用，
     *    配对必然丢失——重建是唯一出路）；
     *  - **存储级异常**（keystore 不可用 / 瞬时故障）→ **上抛**（上层人话化为失败，**不得**
     *    触发销毁式的 createNew——否则瞬时故障会误删健康条目）。
     */
    override fun load(): AdbKey? = translateKeystoreExceptions { loadEntryOrNull() }

    /** 条目读取（分类学见 [load]）：损坏条目清理后按无钥返回。 */
    private fun loadEntryOrNull(): AdbKey? {
        if (!keyStore.containsAlias(alias)) return null
        return try {
            readEntry()
        } catch (e: EntryCorruptException) {
            // 复审 F-H：条目级损坏（含证书 blob 损坏的平台 CertificateException——一并归入
            // EntryCorruptException）→ 删损坏条目 → null（配对必失，重建唯一出路）
            try {
                deleteEntryVerified()
            } catch (ignored: Exception) {
                // 理由：损坏条目清理失败不阻断「按无钥返回」——条目已不可用，下次触达重试清理
            }
            null
        }
    }

    /**
     * 复审 F-E：KeyStore2/Keymaster 实抛的 `android.security.KeyStoreException` 直承
     * `java.lang.Exception`（keystore1 与 keystore2 双树核实），core:shell 的定向人话映射
     * （`is java.security.KeyStoreException`）对它永不命中——在本类边界统一翻译为
     * `java.security.KeyStoreException`（携带原始错误信息）。
     */
    private inline fun <T> translateKeystoreExceptions(block: () -> T): T = try {
        block()
    } catch (e: android.security.KeyStoreException) {
        throw java.security.KeyStoreException("AndroidKeyStore 错误：${e.message}", e)
    }

    override fun createNew(): AdbKey = translateKeystoreExceptions { createNewEntry() }

    private fun createNewEntry(): AdbKey {
        deleteEntryVerified() // 生成前清残留条目（幂等——旧身份不残留）
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
        generator.initialize(
            // 复审 F-I：只授权 PURPOSE_SIGN——应用从不经 keystore 验签（验证用证书公钥 + 软件
            // 提供者），VERIFY 属装饰性过授权，收掉使授权集 = 实际使用面
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setKeySize(KEY_BITS)
                // 指数钉 65537（F4）：AndroidPubkey 硬校验，生成与编码两侧不允许漂移
                .setAlgorithmParameterSpec(RSAKeyGenParameterSpec(KEY_BITS, RSAKeyGenParameterSpec.F4))
                // SHA-256 = TLS 1.3 CertificateVerify（rsa_pss_rsae_sha256 / rsa_pkcs1_sha256）与平台自签证书所需；
                // NONE = JSSE/Conscrypt 委托路径的裸操作摘要（见下 NoPadding 注释——矩阵红灯修复）
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                // PKCS1 = 自签证书签名与算法回退；PSS = TLS 1.3 主路径（配对通道自实现栈 + 连接通道 JSSE 共用）
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                // 矩阵红灯修复（六腿实证 error:04000044）：JSSE 连接通道用本密钥签 TLS 1.3 CV 时，
                // Conscrypt 对不透明密钥走 ENGINE 委托——BoringSSL 库内完成 PSS 填充后以
                // RSA_NO_PADDING 调自定义 RSA 方法（rsa.cc.inc RSA_sign_pss_mgf1），Java 上行
                // CryptoUpcalls 用 Cipher "RSA/ECB/NoPadding" + ENCRYPT_MODE；AndroidKeyStore 的
                // RSACipherSpi.NoPadding 收私钥时覆写 purpose=SIGN + PAD_NONE + DIGEST_NONE
                // （keymaster 裸签名通道，Chromium 平台密钥同款生产路径）。公开 API 无裸签名
                // padding 常量，经 ENCRYPTION_PADDING_NONE("NoPadding"→KM_PAD_NONE) 授权——与
                // 签名 padding 同灌 KM_TAG_PADDING，keystore1/keystore2 双树均无 sign-only 拒绝
                // 校验；不加 PURPOSE_ENCRYPT（IND-CPA 会拒 NoPadding，且引入加密谕示面）。
                // 面内暴露评估：裸操作仅本应用进程内可达，与 SIGN 本身同信任域；密钥仍不可导出。
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setCertificateSubject(X500Principal("CN=AbyssTools"))
                .setCertificateSerialNumber(BigInteger(SERIAL_BITS, SecureRandom())) // 随机正序列号（API 23+ 实名 setCertificateSerialNumber）
                // 设计报告 §2 第 6 条：凭据威胁模型 = 提取，非设备解锁后滥用——不绑用户认证
                .setUserAuthenticationRequired(false)
                .build(),
        )
        generator.generateKeyPair()
        return load() ?: throw java.security.KeyStoreException("AndroidKeyStore 条目生成后读取失败（别名 $alias）")
    }

    override fun delete() = translateKeystoreExceptions { deleteEntryVerified() }

    /**
     * 幂等删除（撤销配对）：条目干净不存在 = no-op；**真失败上抛**（复审 F-D——
     * keystore 条目删除失败被吞会让撤销配对报告成功而条目仍在，违反 C5-D 撤销语义）。
     */
    private fun deleteEntryVerified() {
        if (!keyStore.containsAlias(alias)) return
        keyStore.deleteEntry(alias)
        if (keyStore.containsAlias(alias)) {
            throw java.security.KeyStoreException("条目删除后仍存在（别名 $alias）——撤销配对未生效")
        }
    }

    /** 当前条目的安全等级描述（仅诊断登记用——真机 TEE / 模拟器软件如实区分）。 */
    fun securityLevelDescription(): String = runCatching {
        val key = keyStore.getKey(alias, null) ?: return "无条目"
        // DL-029 A · 审查 F-6 + 复审 F-M：必须限定 AndroidKeyStore 提供者的工厂（KeyFactory.RSA
        // 注册于 AndroidKeyStoreProvider——BCWorkaround 只注册 Signature）——不限定会解析到
        // Conscrypt 的 RSA 工厂，getKeySpec 对 keystore 密钥抛 InvalidKeySpecException，
        // 安全等级登记整体静默失效。
        val factory = KeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
        val info = factory.getKeySpec(key, KeyInfo::class.java)
        if (Build.VERSION.SDK_INT >= 31) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "STRONGBOX（硬件安全单元）"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TRUSTED_ENVIRONMENT（TEE）"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "SOFTWARE（软件 KeyMint——模拟器形态，非硬件安全模块）"
                else -> "UNKNOWN(${info.securityLevel})"
            }
        } else {
            // API 30 无公开的安全等级查询接口（isInsideSecurityHardware 已从新 compileSdk 移除）——
            // 如实登记 UNKNOWN，不以「TEE 默认形态」冒充实测；真机等级归 M7-T9 真机项确认
            "UNKNOWN（API 30 平台无 KeyInfo.securityLevel 查询——如实登记未知）"
        }
    }.getOrDefault("UNKNOWN（读取失败）")

    private fun readEntry(): AdbKey {
        val key = keyStore.getKey(alias, null) as? PrivateKey ?: throw EntryCorruptException
        val certificate = try {
            keyStore.getCertificate(alias) as? X509Certificate ?: throw EntryCorruptException
        } catch (e: java.security.cert.CertificateException) {
            throw EntryCorruptException // 复审 F-H：证书 blob 损坏属条目级（不是存储级）
        }
        return AdbKey.fromCertificateEntry(key, certificate)
    }

    /** 条目级损坏的内部标记（与存储级异常区分——见 [load] 的异常分类学）。 */
    private object EntryCorruptException : RuntimeException("AndroidKeyStore 条目损坏（钥或证书不可用）")

    companion object {
        private const val ANDROID_KEYSTORE: String = "AndroidKeyStore"

        /** 生产配对密钥条目别名（测试用独立别名，勿共用）。 */
        const val DEFAULT_ALIAS: String = "abyss-adb-wireless-key"
        const val KEY_BITS: Int = 2048
        private const val SERIAL_BITS: Int = 63
    }
}
