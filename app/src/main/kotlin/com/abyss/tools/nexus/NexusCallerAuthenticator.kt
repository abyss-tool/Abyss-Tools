package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity

/**
 * daemon 侧调用方鉴权（ADR-025 授权闭环）。
 *
 * 归墟的 grant 与执行通道只发给「宿主自己」。判定全部以 Binder 调用方 uid 为准：
 *  1. uid 由 [resolve] 反查成系统登记的身份（uid → 宿主包 → 签名摘要），反查不到即拒绝；
 *  2. 客户端自报的 uid / 包名 / 证书摘要必须与反查结果逐项一致，不一致即拒绝；
 *  3. 每次拒绝都经 [deny] 落审计（只记 uid 与原因，不记命令明文）。
 *
 * 反查结果按 uid 缓存一小段时间（安装 / 卸载才会改变 uid 的归属），过期后重新反查；
 * 本类不碰 Android 类，可用假反查器单测。
 */
class NexusCallerAuthenticator(
    private val resolve: (Int) -> CallerIdentity?,
    private val deny: (String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
) {

    private data class Entry(val identity: CallerIdentity, val at: Long)

    @Volatile
    private var cache: Entry? = null

    /**
     * 只校验调用方 uid 是否为归墟宿主（无自报身份的动作——如停用），返回反查出的身份。
     * 不通过时抛 [SecurityException]。
     */
    @Synchronized
    fun requireHost(callingUid: Int): CallerIdentity {
        val resolved = lookup(callingUid)
        if (resolved == null) {
            deny("uid=$callingUid 不是宿主包的持有者")
            throw SecurityException("调用方不是归墟宿主")
        }
        return resolved
    }

    /**
     * 校验调用方并返回**系统反查出的**身份（后续签发 / 消费一律用这份身份，不用自报值）。
     * 不通过时抛 [SecurityException]。
     */
    @Synchronized
    fun verify(callingUid: Int, selfReported: CallerIdentity): CallerIdentity {
        val resolved = requireHost(callingUid)
        if (selfReported.uid != callingUid) {
            deny("uid=$callingUid 自报 uid=${selfReported.uid} 不符")
            throw SecurityException("调用方 uid 与自报身份不符")
        }
        if (selfReported.packageName != resolved.packageName || !sameDigest(selfReported.certDigest, resolved.certDigest)) {
            deny("uid=$callingUid 自报包名或证书摘要与系统记录不符")
            throw SecurityException("调用方自报身份与系统记录不符")
        }
        return resolved
    }

    private fun lookup(callingUid: Int): CallerIdentity? {
        val now = clock()
        cache?.takeIf { it.identity.uid == callingUid && now - it.at < cacheTtlMs }?.let { return it.identity }
        val fresh = resolve(callingUid) ?: return null
        if (fresh.uid != callingUid) return null
        cache = Entry(fresh, now)
        return fresh
    }

    /** 证书摘要只比对其中的十六进制字符（冒号分隔 / 大小写写法差异不算不符）。 */
    private fun sameDigest(left: String, right: String): Boolean =
        left.replace(":", "").equals(right.replace(":", ""), ignoreCase = true)

    companion object {
        const val DEFAULT_CACHE_TTL_MS = 30_000L
    }
}
