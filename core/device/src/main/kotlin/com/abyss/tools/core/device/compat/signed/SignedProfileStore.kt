package com.abyss.tools.core.device.compat.signed

import com.abyss.tools.core.device.compat.CompatProfile
import java.util.concurrent.ConcurrentHashMap

/**
 * P11-D · 已接收签名档案索引（验证器 [SignedCompatProfileVerifier.AcceptedIndex] 的
 * 内存实现 + 防回滚高水位）。
 *
 * 职责：记录每个 profileId 已接收的 revision（高水位——只增不减）与内容指纹
 * （同版本冲突隔离）；产出组合层输入 [compatProfiles]。**持久化由装配层负责**
 * （`CompatArchiveStore` 以 `abyss-compat-signed-v1` 域隔离落盘；进程重启后经
 * [restore] 回填高水位——否则重启即可回放旧版本）。
 *
 * 纪律：只接受 [SignedProfileVerification] 中「签名有效」的结论推进高水位
 * （拒收不改高水位、不清既有证据）；[compatProfiles] 只含 Accepted 结论——
 * 撤销墓碑一经接收即移除同 profileId 的证据。
 */
class SignedProfileStore {

    private val revisions = ConcurrentHashMap<String, Int>()
    private val hashes = ConcurrentHashMap<String, String>()
    private val accepted = ConcurrentHashMap<String, CompatProfile>()
    private val scopes = ConcurrentHashMap<String, Set<String>>()
    private val lock = Any()

    /** 验证器冲突/回滚查询面。 */
    val index: SignedCompatProfileVerifier.AcceptedIndex = object : SignedCompatProfileVerifier.AcceptedIndex {
        override fun revisionOf(profileId: String): Int? = revisions[profileId]
        override fun contentHashOf(profileId: String): String? = hashes[profileId]
    }

    /** 已接收档案对应的组合层证据（RemoteCurrent——资格门仍照常全额判定；**不按操作过滤**）。 */
    fun compatProfiles(): List<CompatProfile> = accepted.values.toList().sortedBy { it.profileId }

    /**
     * 为指定操作提供证据的档案子集（`operationScope` 精确覆盖）——**调度器消费面必须
     * 使用本方法**：一份只为 `identity-probe` 签发的档案不得为 `nexus-daemon-start`
     * 提供证据（独立安全审查 MAJOR：operationScope 不得被丢弃）。
     */
    fun compatProfilesFor(operationId: String): List<CompatProfile> =
        accepted.values.filter { scopes[it.profileId]?.contains(operationId) == true }.sortedBy { it.profileId }

    fun revisionOf(profileId: String): Int? = revisions[profileId]

    fun isAccepted(profileId: String): Boolean = accepted.containsKey(profileId)

    /**
     * 记录一次验证结论：Accepted → 登记证据并抬高水位；Revoked / REVOKED（签名有效）
     * → 移除证据并抬高水位（阻止回放更早合法版本）；其余结论零副作用。
     */
    @Synchronized
    fun record(result: SignedProfileVerification): Boolean = when (result) {
        is SignedProfileVerification.Accepted -> {
            val id = result.profile.profileId
            revisions.merge(id, result.revision, ::maxOf)
            hashes[id] = result.contentHash
            accepted[id] = result.compatProfile
            scopes[id] = result.profile.operationScope.toSet()
            true
        }

        is SignedProfileVerification.Revoked -> revoke(result.profileId, result.revision)

        is SignedProfileVerification.Rejected ->
            // 外部撤销名单命中（签名有效）：移除证据并抬高水位——签名事实足以证明该版本
            // 真实存在，须阻止回放更早的合法版本；其余拒收零副作用
            if (result.reason == SignedProfileVerification.RejectionReason.REVOKED &&
                result.signatureValid && result.profileId != null
            ) {
                revoke(result.profileId, result.revision)
            } else {
                false
            }

        SignedProfileVerification.TrustRootUnconfigured -> false
    }

    /**
     * 撤销：仅当撤销版本 **不低于** 当前高水位时才移除证据——旧墓碑重放不得删除
     * 更新版本的合法证据（独立安全审查 MINOR）。
     */
    private fun revoke(profileId: String, revision: Int): Boolean {
        val current = revisions[profileId]
        if (current != null && revision < current) return false
        accepted.remove(profileId)
        scopes.remove(profileId)
        revisions.merge(profileId, revision, ::maxOf)
        return true
    }

    /** 从持久化回填高水位与指纹（进程重启后调用；只增不减）。指纹随行——重启后同一档案可幂等再接收。 */
    fun restore(snapshot: SignedProfileHighWater) {
        snapshot.revisions.forEach { (id, rev) -> revisions.merge(id, rev, ::maxOf) }
        snapshot.hashes.forEach { (id, h) -> hashes.putIfAbsent(id, h) }
    }

    fun highWaterSnapshot(): SignedProfileHighWater = SignedProfileHighWater(revisions.toMap(), hashes.toMap())

}
