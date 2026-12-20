package com.abyss.tools.core.privilege

import java.util.Locale

/**
 * 取权签发器（N-NXS-002 §4.3）—— 全生态唯一授权动作（ADR-020 D-3）。
 *
 * 纪律：
 *  - `issue` 对调用方身份做证书摘要 / uid / 包名三重校验，坏输入直接拒绝；
 *  - `consume` 按 revoked → cert → uid → ttl → caps 顺序校验，任一失败即拒绝；
 *  - `revoke` 即时失效：已吊销 grantId 不可再用（RP-N2 回滚点）。
 *
 * 线程安全：内部用一把锁串行化签发 / 吊销 / 消费；纯 JVM，可单测。
 */
class NexusGrantIssuer(
    private val clock: () -> Long,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val randomHex16: () -> String,
) {
    init {
        require(ttlMs > 0) { "ttlMs 必须为正数：$ttlMs" }
        require(ttlMs <= MAX_TTL_MS) { "ttlMs 不得超过上限 $MAX_TTL_MS：$ttlMs" }
    }

    private val lock = Any()
    private val issued = LinkedHashMap<String, NexusGrant>()
    private val revoked = HashSet<String>()

    /** 当前仍有效的 grant 数（审计 / 诊断用；已吊销与已过期不计）。 */
    val activeCount: Int
        get() = synchronized(lock) {
            val now = clock()
            issued.values.count { it.grantId !in revoked && !it.isExpired(now) }
        }

    /**
     * 签发 grant。坏身份 / 空能力一律抛 [NexusGrantException]，绝不签出
     * 「看似成功」的空凭证。
     */
    fun issue(caller: CallerIdentity, caps: Set<NexusCapability>): NexusGrant {
        validateCaller(caller)
        if (caps.isEmpty()) throw NexusGrantException(GrantErrorCode.BAD_CAP, "能力集不能为空")
        val grantId = GrantId.new(randomHex16())
        val grant = NexusGrant(
            grantId = grantId,
            certDigest = caller.certDigest,
            uid = caller.uid,
            packageName = caller.packageName,
            capabilities = caps,
            issuedAtEpochMs = clock(),
            ttlMs = ttlMs,
        )
        synchronized(lock) {
            issued[grantId] = grant
            revoked.remove(grantId)
            sweepLocked(clock())
        }
        return grant
    }

    /**
     * 消费 grant：证书摘要、uid、TTL、能力集全部命中才放行。
     *
     * 校验顺序固定，便于单测逐条覆盖（DC-021 错误码表）。
     */
    fun consume(
        grant: NexusGrant,
        caller: CallerIdentity,
        required: Set<NexusCapability>,
        nowEpochMs: Long,
    ): Result<Unit> {
        if (required.isEmpty()) {
            return Result.failure(NexusGrantException(GrantErrorCode.EMPTY_REQUIRED, "所需能力不能为空"))
        }
        if (!GrantId.isValid(grant.grantId)) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_GRANT_ID, "grantId 形态非法"))
        }
        if (!CertDigest.isValid(grant.certDigest)) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_CERT, "证书摘要形态非法"))
        }
        val stored = synchronized(lock) {
            val found = issued[grant.grantId]
                ?: return Result.failure(NexusGrantException(GrantErrorCode.NOT_ISSUED, "grant 未由本签发器签发"))
            if (grant.grantId in revoked) {
                return Result.failure(NexusGrantException(GrantErrorCode.REVOKED, "grant 已被吊销"))
            }
            found
        }
        // 后续校验一律使用签发时的权威记录，不信任调用方传入的 grant 对象
        //（防止用真实 grantId 伪造更高能力集）。
        if (stored.certDigest != caller.certDigest) {
            return Result.failure(NexusGrantException(GrantErrorCode.CERT_MISMATCH, "签名证书与 grant 不符"))
        }
        if (stored.uid != caller.uid) {
            return Result.failure(NexusGrantException(GrantErrorCode.UID_MISMATCH, "uid 与 grant 不符"))
        }
        if (stored.isExpired(nowEpochMs)) {
            return Result.failure(NexusGrantException(GrantErrorCode.EXPIRED, "grant 已过期，请重新取权"))
        }
        if (!stored.allows(required)) {
            return Result.failure(
                NexusGrantException(GrantErrorCode.INSUFFICIENT_CAPS, "grant 能力不足：$required"),
            )
        }
        return Result.success(Unit)
    }

    /** 吊销；未知 grantId 返回 false（不抛，调用方据实展示）。 */
    fun revoke(grantId: String): Boolean = synchronized(lock) {
        if (grantId in issued && grantId !in revoked) {
            revoked += grantId
            true
        } else {
            false
        }
    }

    /** 诊断：某 grantId 是否已被本签发器吊销。 */
    fun isRevoked(grantId: String): Boolean = synchronized(lock) { grantId in revoked }

    /**
     * 全量失效（归墟 Binder 死亡 / 常驻服务重启 —— N-NXS-003「旧 grant 被清理」）：
     * 清空签发表与吊销表，此后任何旧 grantId 一律按「未由本签发器签发」拒绝。
     * 返回失效前仍有效的 grant 数。
     */
    fun invalidateAll(): Int = synchronized(lock) {
        val now = clock()
        val active = issued.values.count { it.grantId !in revoked && !it.isExpired(now) }
        issued.clear()
        revoked.clear()
        active
    }

    /**
     * 机会性清扫：过期超过一个 TTL 的 grant 移出签发表（已吊销的连同吊销记录一并移除），
     * 长驻进程不再无界增长 —— 否则宿主授权模式下每次会话回收都会留下一条永久记录。
     *
     * 宽限一个 TTL 是为了保住错误码语义：刚过期或刚吊销的 grant 仍能分别返回
     * [GrantErrorCode.EXPIRED] 与 [GrantErrorCode.REVOKED]；过期已久之后无论哪种
     * 情况都会被拒绝，此时按 [GrantErrorCode.NOT_ISSUED] 处理。
     */
    private fun sweepLocked(now: Long) {
        if (issued.size < SWEEP_THRESHOLD) return
        val iterator = issued.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val grant = entry.value
            val expiredAt = grant.issuedAtEpochMs + grant.ttlMs
            if (now - expiredAt > grant.ttlMs) {
                iterator.remove()
                revoked.remove(grant.grantId)
            }
        }
    }

    private fun validateCaller(caller: CallerIdentity) {
        if (caller.uid < 0) throw NexusGrantException(GrantErrorCode.BAD_UID, "uid 不能为负")
        if (caller.packageName.isBlank()) throw NexusGrantException(GrantErrorCode.BAD_PACKAGE, "包名不能为空")
        if (!CertDigest.isValid(caller.certDigest)) {
            throw NexusGrantException(GrantErrorCode.BAD_CERT, "证书摘要必须是 64 位小写十六进制")
        }
    }

    companion object {
        const val DEFAULT_TTL_MS: Long = 60_000L

        /** DC-021：ttlMs 上限 10 分钟，超限拒绝。 */
        const val MAX_TTL_MS: Long = 10 * 60_000L

        /** 清扫门槛：签发表小于该规模不扫（避免每次签发都遍历小表）。 */
        const val SWEEP_THRESHOLD: Int = 64

        /** 默认随机源：16 位小写十六进制（测试可注入确定性实现）。 */
        fun defaultRandomHex16(): String {
            val bytes = ByteArray(8)
            java.security.SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { b ->
                String.format(Locale.ROOT, "%02x", b.toInt() and 0xff)
            }
        }
    }
}
