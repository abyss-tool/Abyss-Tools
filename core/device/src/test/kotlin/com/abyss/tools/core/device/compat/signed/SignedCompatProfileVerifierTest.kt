package com.abyss.tools.core.device.compat.signed

import com.abyss.tools.core.device.archive.MinisignTestSigner
import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.AdaptationRecordQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import java.time.LocalDate
import java.util.Base64
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-D · 最小签名兼容档案验证器测试（授权书第九步「档案机制测试」逐项）。
 *
 * 全部使用**测试内生成**的 Ed25519 测试密钥（`MinisignTestSigner`，明标 TEST ONLY）
 * ——绝不与生产信任根混同；生产装配在信任根未配置时必须保持未激活（本文件钉死）。
 */
class SignedCompatProfileVerifierTest {

    private companion object {
        val NOW: LocalDate = LocalDate.of(2027, 1, 1)
        val JSON = Json { ignoreUnknownKeys = false }
    }

    private val key = MinisignTestSigner.generate("abyss signed-profile test key (TEST ONLY)")
    private val keyIdHex: String = Base64.getDecoder().decode(key.publicKeyText.lines().last { it.isNotBlank() })
        .sliceArray(2 until 10).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private val trustRoot = CompatTrustRoot.of(listOf(key.publicKeyText), setOf("abyss-test-issuer"))
    private val verifier = SignedCompatProfileVerifier(trustRoot)
    private val store = SignedProfileStore()

    private fun profile(
        profileId: String = "root-su-google-redfin",
        revision: Int = 1,
        issuer: String = "abyss-test-issuer",
        expiresAt: String = "2027-12-31",
        notBefore: String? = null,
        revoked: Boolean = false,
        adapterId: String = "root-su",
        operationScope: List<String> = listOf("identity-probe", "nexus-daemon-start"),
        manufacturer: String = "Google",
        model: String? = "redfin",
        fingerprintPattern: String? = null,
        kernelBuild: String? = null,
        apiLevelMin: Int? = 30,
        verdict: String = "VERIFIED",
        confidence: String = "HIGH",
        keyId: String = keyIdHex,
        schema: String = SignedCompatProfile.SCHEMA_ID,
    ) = SignedCompatProfile(
        schema = schema, profileId = profileId, revision = revision, issuer = issuer,
        issuedAt = "2026-12-01", notBefore = notBefore, expiresAt = expiresAt, revoked = revoked,
        adapterId = adapterId, operationScope = operationScope,
        deviceScope = SignedCompatProfile.DeviceScope(manufacturer = manufacturer, model = model, fingerprintPattern = fingerprintPattern, apiLevelMin = apiLevelMin, apiLevelMax = 36, kernelBuild = kernelBuild),
        verdict = verdict,
        evidence = SignedCompatProfile.Evidence(source = "维护者公开机型数据 + 真机实测（测试夹具）", confidence = confidence, verificationDate = "2026-11-20"),
        keyId = keyId,
    )

    private fun encode(p: SignedCompatProfile): ByteArray =
        JSON.encodeToString(SignedCompatProfile.serializer(), p).toByteArray(Charsets.UTF_8)

    private fun signed(p: SignedCompatProfile): Pair<ByteArray, String> {
        val bytes = encode(p)
        return bytes to MinisignTestSigner.sign(key, bytes)
    }

    private fun device(manufacturer: String = "Google", model: String = "redfin", api: Int = 33) = DeviceProfile(
        manufacturer = manufacturer, model = model, device = model, product = model,
        brand = manufacturer.lowercase(), socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = api, releaseVersion = "13",
        fingerprint = "$manufacturer/$model/$model:13/T:user/release-keys",
        kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = 0L, fieldNotes = emptyMap(),
    )

    private fun verdictsFor(d: DeviceProfile, records: List<com.abyss.tools.core.device.compat.CompatProfile>) =
        CompatComposer.compose(
            d, records, com.abyss.tools.core.device.compat.DataSource.RemoteCurrent(1),
            AdapterRegistryQuery { it == "root-su" }, AdaptationRecordQuery { _, _ -> false },
        ) { 0L }

    private fun rejectedReason(r: SignedProfileVerification): SignedProfileVerification.RejectionReason? =
        (r as? SignedProfileVerification.Rejected)?.reason

    // ── 合法签名 → 证据进组合层 ───────────────────────────────────────────

    @Test fun validSignatureIsAcceptedAndFeedsComposerAsRemoteCurrent() {
        val (content, sig) = signed(profile())
        val r = verifier.verify(content, sig, NOW, store.index)
        assertTrue(r is SignedProfileVerification.Accepted)
        val accepted = r as SignedProfileVerification.Accepted
        assertEquals(1, accepted.revision)
        assertTrue(accepted.dataSource.isEligible)
        assertTrue(store.record(r))
        // 组合层：证据 → VERIFIED ∧ REMOTE_CURRENT（allowsHighPrivilege=true——资格门仍照常全额判定）
        val verdict = verdictsFor(device(), store.compatProfiles()).first { it.matchedProfileId == "root-su-google-redfin" }
        assertEquals(CompatibilityStatus.VERIFIED, verdict.status)
        assertTrue(verdict.allowsHighPrivilege())
    }

    @Test fun unconfiguredTrustRootKeepsVerifierInactive() {
        val inactive = SignedCompatProfileVerifier(CompatTrustRoot.Unconfigured)
        val (content, sig) = signed(profile())
        val r = inactive.verify(content, sig, NOW, store.index)
        assertEquals(SignedProfileVerification.TrustRootUnconfigured, r)
        assertFalse(store.record(r))
        assertTrue(store.compatProfiles().isEmpty())
    }

    @Test fun missingProfileYieldsNoEvidenceAndComposerReportsNoProfile() {
        // 档案缺失：验证器不被调用——无证据 → 组合层 UNKNOWN(NO_PROFILE)（fail-closed）
        val v = verdictsFor(device(), store.compatProfiles()).single()
        assertEquals(CompatibilityStatus.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.rule == "UNKNOWN_REASON" && it.detail == "NO_PROFILE" })
    }

    // ── 签名 / 密钥 / 签发者 ─────────────────────────────────────────────

    @Test fun tamperedContentIsRejected() {
        val (content, sig) = signed(profile())
        val tampered = String(content, Charsets.UTF_8).replace("\"revision\":1", "\"revision\":2").toByteArray()
        assertEquals(SignedProfileVerification.RejectionReason.SIGNATURE_INVALID, rejectedReason(verifier.verify(tampered, sig, NOW, store.index)))
    }

    @Test fun unknownKeyIsRejected() {
        // MinisignTestSigner 的 keynum 由固定种子生成（同 keynum）——显式改写签名 keynum
        // 模拟「不在信任根的密钥标识」；验证器须在验签前按 keynum 判未知密钥
        val content = encode(profile())
        val sig = MinisignTestSigner.sign(key, content)
        val rekeyed = rekeySignature(sig, byteArrayOf(9, 9, 9, 9, 9, 9, 9, 9))
        assertEquals(SignedProfileVerification.RejectionReason.KEY_UNKNOWN, rejectedReason(verifier.verify(content, rekeyed, NOW, store.index)))
    }

    @Test fun sameKeyIdDifferentPublicKeyIsSignatureInvalid() {
        // keynum 相同但公钥不同（伪造同标识密钥）→ 验签失败（不得因 keynum 匹配而放行）
        val otherKey = MinisignTestSigner.generate("abyss OTHER test key (TEST ONLY)")
        val content = encode(profile())
        val sig = MinisignTestSigner.sign(otherKey, content)
        assertEquals(SignedProfileVerification.RejectionReason.SIGNATURE_INVALID, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    /** 改写 minisig 签名 blob 的 keynum（bytes 2..10）。 */
    private fun rekeySignature(sigText: String, keyId: ByteArray): String {
        val lines = sigText.lines().toMutableList()
        val idx = lines.indexOfFirst { it.isNotBlank() && !it.startsWith("untrusted comment:") && !it.startsWith("trusted comment:") }
        val blob = Base64.getDecoder().decode(lines[idx])
        keyId.copyInto(blob, 2)
        lines[idx] = Base64.getEncoder().encodeToString(blob)
        return lines.joinToString("\n")
    }

    @Test fun unknownIssuerIsRejected() {
        val (content, sig) = signed(profile(issuer = "someone-else"))
        assertEquals(SignedProfileVerification.RejectionReason.ISSUER_UNKNOWN, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    @Test fun keyIdMismatchIsRejected() {
        val (content, sig) = signed(profile(keyId = "0123456789abcdef"))
        assertEquals(SignedProfileVerification.RejectionReason.KEY_ID_MISMATCH, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    @Test fun malformedSignatureIsRejected() {
        val (content, _) = signed(profile())
        assertEquals(SignedProfileVerification.RejectionReason.SIGNATURE_INVALID, rejectedReason(verifier.verify(content, "garbage", NOW, store.index)))
    }

    // ── 损坏 / 版本 / 字段 ────────────────────────────────────────────────

    @Test fun corruptedJsonIsRejected() {
        val bad = "{\"schema\":\"abyss-compat-signed-v1\",\"profileId\":".toByteArray()
        val sig = MinisignTestSigner.sign(key, bad)
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(bad, sig, NOW, store.index)))
    }

    @Test fun unknownFieldIsRejected() {
        val (content, _) = signed(profile())
        val injected = (String(content, Charsets.UTF_8).dropLast(1) + ",\"command\":\"rm -rf /\"}").toByteArray()
        val sig = MinisignTestSigner.sign(key, injected)
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(injected, sig, NOW, store.index)))
    }

    @Test fun unsupportedSchemaVersionIsRejected() {
        val (content, sig) = signed(profile(schema = "abyss-compat-signed-v2"))
        assertEquals(SignedProfileVerification.RejectionReason.SCHEMA_VERSION, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    @Test fun illegalVerdictIsRejected() {
        val (content, sig) = signed(profile(verdict = "THEORETICAL"))
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    @Test fun insufficientConfidenceIsRejected() {
        val (content, sig) = signed(profile(confidence = "LOW"))
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
        // VERIFIED 结论须 HIGH：MEDIUM 也不足
        val (c2, s2) = signed(profile(confidence = "MEDIUM"))
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(c2, s2, NOW, store.index)))
    }

    // ── 有效期 ────────────────────────────────────────────────────────────

    @Test fun expiredProfileIsRejected() {
        val (content, sig) = signed(profile(expiresAt = "2026-12-31"))
        assertEquals(SignedProfileVerification.RejectionReason.EXPIRED, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    @Test fun notYetValidProfileIsRejected() {
        val (content, sig) = signed(profile(notBefore = "2027-01-02"))
        assertEquals(SignedProfileVerification.RejectionReason.NOT_YET_VALID, rejectedReason(verifier.verify(content, sig, NOW, store.index)))
    }

    // ── 撤销 ──────────────────────────────────────────────────────────────

    @Test fun tombstoneRevokesAcceptedEvidenceAndRaisesHighWater() {
        val (c1, s1) = signed(profile(revision = 1))
        store.record(verifier.verify(c1, s1, NOW, store.index))
        assertTrue(store.isAccepted("root-su-google-redfin"))
        val (c2, s2) = signed(profile(revision = 2, revoked = true))
        val r = verifier.verify(c2, s2, NOW, store.index)
        assertTrue(r is SignedProfileVerification.Revoked)
        assertTrue(store.record(r))
        assertFalse(store.isAccepted("root-su-google-redfin"))
        assertEquals(2, store.revisionOf("root-su-google-redfin"))
        // 撤销后旧版本不可回放
        assertEquals(SignedProfileVerification.RejectionReason.ROLLBACK, rejectedReason(verifier.verify(c1, s1, NOW, store.index)))
    }

    @Test fun externalRevocationListRemovesEvidenceAndRaisesHighWater() {
        val (c1, s1) = signed(profile(revision = 3))
        store.record(verifier.verify(c1, s1, NOW, store.index))
        val r = verifier.verify(c1, s1, NOW, store.index, externallyRevoked = setOf("root-su-google-redfin"))
        assertEquals(SignedProfileVerification.RejectionReason.REVOKED, rejectedReason(r))
        assertTrue(store.record(r))
        assertFalse(store.isAccepted("root-su-google-redfin"))
        assertEquals(3, store.revisionOf("root-su-google-redfin"))
    }

    // ── 防回滚 / 冲突 ─────────────────────────────────────────────────────

    @Test fun rollbackToOlderRevisionIsRejected() {
        val (c2, s2) = signed(profile(revision = 2))
        store.record(verifier.verify(c2, s2, NOW, store.index))
        val (c1, s1) = signed(profile(revision = 1))
        assertEquals(SignedProfileVerification.RejectionReason.ROLLBACK, rejectedReason(verifier.verify(c1, s1, NOW, store.index)))
        // 同版本同内容重放 = 幂等再接收（不改事实）；同版本不同内容 → CONFLICT（见下一用例）
        assertTrue(verifier.verify(c2, s2, NOW, store.index) is SignedProfileVerification.Accepted)
    }

    @Test fun sameRevisionDifferentContentIsConflict() {
        val (c1, s1) = signed(profile(revision = 1))
        store.record(verifier.verify(c1, s1, NOW, store.index))
        val (c1b, s1b) = signed(profile(revision = 1, model = "pixel"))
        assertEquals(SignedProfileVerification.RejectionReason.CONFLICT, rejectedReason(verifier.verify(c1b, s1b, NOW, store.index)))
        assertTrue(store.isAccepted("root-su-google-redfin")) // 冲突拒收不影响既有证据
    }

    @Test fun identicalDocumentIsReAcceptedAfterRestart() {
        // 重启后：高水位 + 指纹回填，同一档案（同 revision 同内容）幂等再接收——证据可恢复
        val (c2, s2) = signed(profile(revision = 2))
        store.record(verifier.verify(c2, s2, NOW, store.index))
        val fresh = SignedProfileStore().apply { restore(store.highWaterSnapshot()) }
        assertTrue(fresh.compatProfiles().isEmpty()) // 证据不持久化（只持久化水位 / 指纹）
        val again = verifier.verify(c2, s2, NOW, fresh.index)
        assertTrue("同内容须幂等再接收：$again", again is SignedProfileVerification.Accepted)
        fresh.record(again)
        assertEquals(1, fresh.compatProfiles().size)
    }

    @Test fun operationScopeFiltersEvidencePerOperation() {
        val (content, sig) = signed(profile(operationScope = listOf("identity-probe")))
        store.record(verifier.verify(content, sig, NOW, store.index))
        assertEquals(1, store.compatProfilesFor("identity-probe").size)
        assertTrue("只为 identity-probe 签发的档案不得为 nexus-daemon-start 提供证据", store.compatProfilesFor("nexus-daemon-start").isEmpty())
    }

    @Test fun oldTombstoneReplayDoesNotDeleteNewerEvidence() {
        val (c5, s5) = signed(profile(revision = 5))
        store.record(verifier.verify(c5, s5, NOW, store.index))
        val (t3, t3s) = signed(profile(revision = 3, revoked = true))
        val r = verifier.verify(t3, t3s, NOW, store.index)
        // 旧墓碑（低于高水位）按回滚拒绝，且不得删除 rev 5 的证据
        assertEquals(SignedProfileVerification.RejectionReason.ROLLBACK, rejectedReason(r))
        assertFalse(store.record(r))
        assertTrue(store.isAccepted("root-su-google-redfin"))
        assertEquals(5, store.revisionOf("root-su-google-redfin"))
    }

    @Test fun malformedRegexAndKernelBuildAreRejectedAtVerifyTime() {
        val (bad, badSig) = signed(profile(fingerprintPattern = "(unclosed"))
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(bad, badSig, NOW, store.index)))
        val (kb, kbSig) = signed(profile(kernelBuild = "not a kernel"))
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(kb, kbSig, NOW, store.index)))
        val (negApi, negSig) = signed(profile(apiLevelMin = -5))
        assertEquals(SignedProfileVerification.RejectionReason.MALFORMED, rejectedReason(verifier.verify(negApi, negSig, NOW, store.index)))
    }

    @Test fun restoreHighWaterSurvivesRestart() {
        val (c2, s2) = signed(profile(revision = 2))
        store.record(verifier.verify(c2, s2, NOW, store.index))
        val fresh = SignedProfileStore().apply { restore(store.highWaterSnapshot()) }
        val (c1, s1) = signed(profile(revision = 1))
        assertEquals(SignedProfileVerification.RejectionReason.ROLLBACK, rejectedReason(verifier.verify(c1, s1, NOW, fresh.index)))
    }

    // ── 隔离 / 更新失败安全 ───────────────────────────────────────────────

    @Test fun rejectedUpdateDoesNotTouchExistingEvidence() {
        val (c1, s1) = signed(profile(revision = 1))
        store.record(verifier.verify(c1, s1, NOW, store.index))
        val before = store.compatProfiles()
        val (bad, badSig) = signed(profile(revision = 2, expiresAt = "2026-01-01"))
        val r = verifier.verify(bad, badSig, NOW, store.index)
        assertFalse(store.record(r))
        assertEquals(before, store.compatProfiles())
        assertEquals(1, store.revisionOf("root-su-google-redfin"))
    }

    @Test fun badProfileIsIsolatedFromOtherAcceptedProfiles() {
        val (ok, okSig) = signed(profile(profileId = "root-su-google-redfin"))
        store.record(verifier.verify(ok, okSig, NOW, store.index))
        val (bad, badSig) = signed(profile(profileId = "root-su-samsung", manufacturer = "samsung", model = "x1", verdict = "UNTESTED"))
        val r = verifier.verify(bad, badSig, NOW, store.index)
        assertFalse(store.record(r))
        assertEquals(listOf("root-su-google-redfin"), store.compatProfiles().map { it.profileId })
    }

    // ── 设备 / 操作范围 ───────────────────────────────────────────────────

    @Test fun profileForOtherDeviceDoesNotProduceVerifiedVerdict() {
        val (content, sig) = signed(profile(manufacturer = "samsung", model = "x1"))
        store.record(verifier.verify(content, sig, NOW, store.index))
        val v = verdictsFor(device(manufacturer = "Google", model = "redfin"), store.compatProfiles())
            .first { it.matchedProfileId == "root-su-google-redfin" || it.evidence.any { e -> e.detail == "root-su" } }
        assertFalse(v.allowsHighPrivilege())
    }

    @Test fun operationScopeIsExactMatch() {
        val p = profile()
        assertTrue(p.covers("identity-probe"))
        assertFalse(p.covers("appops-set"))
    }

    @Test fun unsupportedVerdictIsAcceptedAsExclusion() {
        // UNSUPPORTED 档案合法（MEDIUM 可信度即可）——组合层产出 UNSUPPORTED，全轨排除
        val (content, sig) = signed(profile(verdict = "UNSUPPORTED", confidence = "MEDIUM"))
        val r = verifier.verify(content, sig, NOW, store.index)
        assertTrue(r is SignedProfileVerification.Accepted)
        store.record(r)
        val v = verdictsFor(device(), store.compatProfiles()).first { it.matchedProfileId == "root-su-google-redfin" }
        assertEquals(CompatibilityStatus.UNSUPPORTED, v.status)
        assertNotNull(v)
    }
}
