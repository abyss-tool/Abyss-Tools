package com.abyss.tools.device

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.signed.CompatTrustRoot
import com.abyss.tools.core.device.compat.signed.SignedCompatProfileVerifier
import com.abyss.tools.core.device.compat.signed.SignedProfileHighWaterStore
import com.abyss.tools.core.device.compat.signed.SignedProfileStore
import com.abyss.tools.core.device.compat.signed.SignedProfileVerification
import java.io.File

/**
 * P11-D · 最小签名兼容档案装配（OPEN-3 裁决 DL-023 数据支的客户端落点）。
 *
 * **生产信任根未配置 = 验证器未激活。** 负责人尚未批准兼容档案的生产签名密钥 /
 * 签发者 / 正式档案发布——在此之前 [PRODUCTION_TRUST_ROOT] 恒为
 * [CompatTrustRoot.Unconfigured]：任何档案字节对都得到 [SignedProfileVerification.TrustRootUnconfigured]，
 * 不产出任何证据，设备兼容性判定与 P11-C 之前**逐位一致**（无档案 → UNKNOWN(NO_PROFILE)）。
 * 不得用测试密钥冒充生产信任根；激活须负责人单独审批并随独立 PR 修改常量。
 *
 * 消费面（P11-D 调度器的兼容证据层）：[currentProfiles] 只返回**全部检查通过**的
 * 档案（验签 / 信任根 / 有效期 / 撤销 / 防回滚 / 冲突），作为组合层 RemoteCurrent
 * 证据进入 PreFlight L1 资格门——资格门仍照常全额判定，档案不代替任何授权条件。
 */
object SignedCompatProfileAssembly {

    /** 生产信任根——**未配置**（负责人批准前唯一合法值；见类说明）。 */
    val PRODUCTION_TRUST_ROOT: CompatTrustRoot = CompatTrustRoot.Unconfigured

    fun createVerifier(trustRoot: CompatTrustRoot = PRODUCTION_TRUST_ROOT): SignedCompatProfileVerifier =
        SignedCompatProfileVerifier(trustRoot)

    /** 高水位落盘（`filesDir/compat/signed.highwater.properties`——与档案链同目录、独立文件）。 */
    fun fileHighWaterStore(dir: File): SignedProfileHighWaterStore = FileSignedProfileHighWaterStore(File(dir, "signed.highwater.properties"))

    /** 已接收档案索引（进程重启后回填高水位）。 */
    fun createStore(highWater: SignedProfileHighWaterStore): SignedProfileStore =
        SignedProfileStore().apply { restore(highWater.load()) }

    /** 装配层只读证据面（未激活时恒空——调用方 fail-closed）。 */
    fun currentProfiles(store: SignedProfileStore): List<CompatProfile> = store.compatProfiles()
}

/** 文件实现：原子写（临时文件 → rename），读失败按空（fail-closed：无高水位只会更难接收）。 */
internal class FileSignedProfileHighWaterStore(private val file: File) : SignedProfileHighWaterStore {
    override fun load(): Map<String, Int> = try {
        if (file.isFile) InMemorySignedProfileHighWaterStore.decode(file.readText()) else emptyMap()
    } catch (e: Exception) {
        // 理由：高水位文件损坏按空处理——回填缺失只会让档案更难被接收（fail-closed 方向）
        emptyMap()
    }

    override fun save(highWater: Map<String, Int>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(InMemorySignedProfileHighWaterStore.encode(highWater))
        if (!tmp.renameTo(file)) {
            tmp.delete()
        }
    }
}
