package com.abyss.tools.core.device.compat.signed

import com.abyss.tools.core.common.crypto.MinisignVerifier
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.DataSource
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json

/**
 * P11-D · 最小签名兼容档案验证结果（sealed——调用方穷尽处理，无布尔兜底）。
 *
 * [signatureValid] = true 的分支（[Accepted] / [Revoked]）表示「签名与密钥可信」，
 * 调用方应据 [revision] 推进防回滚高水位——撤销墓碑与外部撤销同样抬高高水位，
 * 使攻击者无法回放更早的合法版本。
 */
sealed interface SignedProfileVerification {
    /** 全部检查通过——产出一条 RemoteCurrent 证据进入组合层（L1 仍照常全额判定）。 */
    data class Accepted(
        val profile: SignedCompatProfile,
        val compatProfile: CompatProfile,
        val dataSource: DataSource.RemoteCurrent,
        val keyId: String,
        /** 原始字节指纹（冲突隔离——同版本不同内容即拒）。 */
        val contentHash: String,
    ) : SignedProfileVerification {
        override val signatureValid: Boolean get() = true
        override val revision: Int get() = profile.revision
    }

    /** 撤销墓碑（签名有效但 revoked=true）——不产出证据，仍推进高水位。 */
    data class Revoked(val profileId: String, override val revision: Int, val detail: String) : SignedProfileVerification {
        override val signatureValid: Boolean get() = true
    }

    /** 信任根未配置——验证器未激活（生产默认，直到负责人批准）。 */
    data object TrustRootUnconfigured : SignedProfileVerification {
        override val signatureValid: Boolean get() = false
        override val revision: Int get() = 0
    }

    /** 拒收（任何异常路径——绝不降级成「当作有效」）。 */
    data class Rejected(
        val reason: RejectionReason,
        val detail: String,
        override val signatureValid: Boolean,
        override val revision: Int,
        /** 档案标识（签名有效后的拒收携带——撤销处理用；签名无效时为 null）。 */
        val profileId: String? = null,
    ) : SignedProfileVerification

    val signatureValid: Boolean
    val revision: Int

    enum class RejectionReason {
        SCHEMA_VERSION,     // schema 标识非本域
        MALFORMED,          // JSON 损坏 / 未知字段 / 字段校验失败
        SIGNATURE_INVALID,  // 签名格式非法或与内容不匹配
        KEY_UNKNOWN,        // 签名密钥标识不在信任根
        KEY_ID_MISMATCH,    // 档案声明 keyId 与实际签名密钥不一致
        ISSUER_UNKNOWN,     // 签发者不在信任根允许集
        NOT_YET_VALID,      // 未到生效日期
        EXPIRED,            // 已过失效日期
        REVOKED,            // 外部撤销名单命中（签名有效——仍推进高水位）
        ROLLBACK,           // revision 低于已接收高水位
        CONFLICT,           // 同 profileId 已接收内容不同（冲突隔离）
        TRUST_ROOT_INVALID, // 信任根自身非法（公钥不可解析等）
    }
}

/**
 * P11-D · 最小签名兼容档案验证器（纯 JVM、零 I/O；授权书 3.3 全部检查项）。
 *
 * 管线次序固定（任一步失败即返回，后续不执行）：
 *  1. 信任根已配置？否 → [SignedProfileVerification.TrustRootUnconfigured]
 *  2. 签名可解析、密钥标识 ∈ 信任根？否 → KEY_UNKNOWN / SIGNATURE_INVALID
 *  3. detached 验签（Ed25519，MinisignVerifier 同源）失败 → SIGNATURE_INVALID
 *  4. JSON 解析（未知字段即拒）+ schema 版本 + 逐字段校验（含 v1 字段同口径：正则可编译 / kernelBuild 形态 / API 正数）→ MALFORMED / SCHEMA_VERSION
 *  5. keyId 与签名密钥一致 / issuer ∈ 允许集 → KEY_ID_MISMATCH / ISSUER_UNKNOWN
 *  6. 有效期（notBefore ≤ now ≤ expiresAt）→ NOT_YET_VALID / EXPIRED
 *  7. 外部撤销名单 → REVOKED（签名有效，推进高水位）
 *  8. 防回滚（revision < 高水位）→ ROLLBACK（旧墓碑同拒）
 *  9. 撤销墓碑（不低于高水位）→ Revoked（签名有效，推进高水位）
 * 10. 冲突隔离（同 revision 不同内容）→ CONFLICT（指纹缺失按 ROLLBACK）
 * 11. Accepted → [SignedCompatProfile.toCompatProfile]（同 revision 同内容 = 幂等再接收）
 *
 * 错误档案隔离：单份档案的任何拒收只影响该份——不影响已接收档案，不抛异常。
 * 档案缺失：本验证器不被调用即无证据（调用方 fail-closed：无档案 → 组合层
 * UNKNOWN(NO_PROFILE) → L1 拒绝）。更新失败：拒收不改高水位、不清既有证据。
 */
class SignedCompatProfileVerifier(
    private val trustRoot: CompatTrustRoot,
) {
    /** 严格 JSON 固定不可注入（独立安全审查：注入 ignoreUnknownKeys=true 会让未知字段被接收）。 */
    private val json: Json = STRICT_JSON

    /** 已接收档案索引（冲突检测 + 防回滚事实源；由 [SignedProfileStore] 持有）。 */
    interface AcceptedIndex {
        fun revisionOf(profileId: String): Int?
        fun contentHashOf(profileId: String): String?
    }

    /** 验证一份档案字节对。 */
    fun verify(
        content: ByteArray,
        minisig: String,
        now: LocalDate,
        accepted: AcceptedIndex,
        externallyRevoked: Set<String> = emptySet(),
    ): SignedProfileVerification {
        if (!trustRoot.configured) return SignedProfileVerification.TrustRootUnconfigured

        // ② 签名解析 + 密钥标识匹配
        val parsedSig = MinisignVerifier.parseSignature(minisig)
            ?: return rejected(SignedProfileVerification.RejectionReason.SIGNATURE_INVALID, "签名文件格式非法（minisig 不可解析）", signatureValid = false, revision = 0)
        val (sigKeyId, _) = parsedSig
        val keys = trustRoot.trustedKeys()
        if (keys.isEmpty()) return rejected(SignedProfileVerification.RejectionReason.TRUST_ROOT_INVALID, "信任根公钥集为空", false, 0)
        val matchedKey = keys.firstOrNull { keyText ->
            MinisignVerifier.parsePublicKey(keyText)?.keyId?.contentEquals(sigKeyId) == true
        } ?: return rejected(SignedProfileVerification.RejectionReason.KEY_UNKNOWN, "签名密钥标识不在信任根（未知密钥）", false, 0)
        if (keys.any { MinisignVerifier.parsePublicKey(it) == null }) {
            return rejected(SignedProfileVerification.RejectionReason.TRUST_ROOT_INVALID, "信任根含不可解析公钥", false, 0)
        }

        // ③ detached 验签（逐字节原文——禁止 JSON 归一化）
        if (content.isEmpty()) return rejected(SignedProfileVerification.RejectionReason.MALFORMED, "档案为空", false, 0)
        if (!MinisignVerifier.verify(matchedKey, minisig, content)) {
            return rejected(SignedProfileVerification.RejectionReason.SIGNATURE_INVALID, "档案签名校验失败（内容被篡改或非本密钥签名）", false, 0)
        }

        // ④ 解析 + 校验（签名有效之后——后续拒收仍可携带 revision）
        val text = String(content, Charsets.UTF_8)
        val profile = try {
            json.decodeFromString(SignedCompatProfile.serializer(), text)
        } catch (e: Exception) {
            return rejected(SignedProfileVerification.RejectionReason.MALFORMED, "档案 JSON 损坏或含未知字段：${e.javaClass.simpleName}", true, 0)
        }
        if (profile.schema != SignedCompatProfile.SCHEMA_ID) {
            return rejected(SignedProfileVerification.RejectionReason.SCHEMA_VERSION, "schema 版本不支持：${profile.schema}", true, profile.revision, profile.profileId)
        }
        profile.validate()?.let {
            return rejected(SignedProfileVerification.RejectionReason.MALFORMED, "档案字段校验失败：$it", true, profile.revision, profile.profileId)
        }

        // ⑤ 密钥标识一致性 / 签发者
        val sigKeyIdHex = sigKeyId.joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }
        if (!sigKeyIdHex.equals(profile.keyId, ignoreCase = true)) {
            return rejected(SignedProfileVerification.RejectionReason.KEY_ID_MISMATCH, "档案 keyId 与实际签名密钥不一致", true, profile.revision, profile.profileId)
        }
        if (profile.issuer !in trustRoot.allowedIssuers) {
            return rejected(SignedProfileVerification.RejectionReason.ISSUER_UNKNOWN, "签发者不在信任根允许集：${profile.issuer}", true, profile.revision, profile.profileId)
        }

        // ⑥ 有效期
        profile.notBefore?.let { raw ->
            val nb = try {
                LocalDate.parse(raw)
            } catch (e: DateTimeParseException) {
                return rejected(SignedProfileVerification.RejectionReason.MALFORMED, "notBefore 不可解析：$raw", true, profile.revision, profile.profileId)
            }
            if (now.isBefore(nb)) {
                return rejected(SignedProfileVerification.RejectionReason.NOT_YET_VALID, "档案尚未生效（notBefore=$raw）", true, profile.revision, profile.profileId)
            }
        }
        val expiresAt = try {
            LocalDate.parse(profile.expiresAt)
        } catch (e: DateTimeParseException) {
            return rejected(SignedProfileVerification.RejectionReason.MALFORMED, "expiresAt 不可解析：${profile.expiresAt}", true, profile.revision, profile.profileId)
        }
        if (now.isAfter(expiresAt)) {
            return rejected(SignedProfileVerification.RejectionReason.EXPIRED, "档案已过期（expiresAt=${profile.expiresAt}）", true, profile.revision, profile.profileId)
        }

        // ⑦ 外部撤销名单（紧急撤销——不论版本）
        if (profile.profileId in externallyRevoked) {
            return rejected(SignedProfileVerification.RejectionReason.REVOKED, "档案 ${profile.profileId} 已被撤销（外部撤销名单）", true, profile.revision, profile.profileId)
        }

        // ⑧ 防回滚：revision 低于已接收高水位即拒（旧版本 / 旧墓碑重放）
        val highWater = accepted.revisionOf(profile.profileId)
        val knownHash = accepted.contentHashOf(profile.profileId)
        val hash = contentHash(content)
        if (highWater != null && profile.revision < highWater) {
            return rejected(SignedProfileVerification.RejectionReason.ROLLBACK, "档案 revision=${profile.revision} 低于已接收高水位 $highWater（防回滚拒绝）", true, profile.revision, profile.profileId)
        }

        // ⑨ 撤销墓碑（不低于高水位才有效）
        if (profile.revoked) {
            return SignedProfileVerification.Revoked(profile.profileId, profile.revision, "档案 ${profile.profileId} 为撤销墓碑（revoked=true）")
        }

        // ⑩ 冲突隔离：同 profileId、同 revision、不同内容（双签 / 篡改后的「同版本」）；
        //    指纹缺失按回滚拒绝（fail-closed）
        if (highWater != null && highWater == profile.revision && knownHash != hash) {
            val reason = if (knownHash == null) SignedProfileVerification.RejectionReason.ROLLBACK else SignedProfileVerification.RejectionReason.CONFLICT
            return rejected(reason, "档案 ${profile.profileId} 同版本（revision=${profile.revision}）内容与已接收指纹不一致（冲突隔离 / 指纹缺失按回滚拒绝）", true, profile.revision, profile.profileId)
        }

        // ⑪ 与已接收版本逐字节相同的重提交（revision == 高水位 ∧ 指纹相同）= 幂等再接收
        //    （进程重启后回填证据的合法路径；不改变任何事实）

        // ⑩ 接收
        return SignedProfileVerification.Accepted(
            profile = profile,
            compatProfile = profile.toCompatProfile(),
            dataSource = DataSource.RemoteCurrent(profile.revision),
            keyId = sigKeyIdHex,
            contentHash = hash,
        )
    }

    private fun rejected(
        reason: SignedProfileVerification.RejectionReason,
        detail: String,
        signatureValid: Boolean,
        revision: Int,
        profileId: String? = null,
    ) = SignedProfileVerification.Rejected(reason, detail, signatureValid, revision, profileId)

    companion object {
        /** 严格 JSON：未知字段即拒（fail-closed——不猜测）。 */
        val STRICT_JSON: Json = Json { ignoreUnknownKeys = false; isLenient = false }

        /** 内容指纹（冲突检测——SHA-256 前 16 字节十六进制）。 */
        fun contentHash(content: ByteArray): String {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            return md.digest(content).take(16).joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }
        }
    }
}
