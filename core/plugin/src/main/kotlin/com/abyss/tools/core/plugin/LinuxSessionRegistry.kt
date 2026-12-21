package com.abyss.tools.core.plugin

import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.HostGrantDecision
import com.abyss.tools.core.privilege.HostGrantDeniedException
import com.abyss.tools.core.privilege.SessionAuthMode
import com.abyss.tools.plugin.api.PluginContract
import java.util.concurrent.ConcurrentHashMap

/**
 * Linux 会话账本（纯 JVM）：会话与 grant 的生命周期由主壳统一管理。
 *
 * 为什么需要它：插件侧在每个会话方法上都会校验 grant 的时效（TTL ≤300s，内部通道
 * ≤60s），而一个终端会话可能开着几十分钟。续签不能「延长旧令牌」—— 必须为同一个
 * sessionId 重新签发一个新 nonce 的 grant，且调用方身份（包名 + 签名）保持不变：
 * 插件在 openSession 时把 grant 的 caller 字段钉成会话的 driver，之后逐次比对。
 *
 * 职责：
 *  - [register]：会话建立时登记 driver 并签发首个 grant；
 *  - [grantFor]：取当前可用 grant，临近过期自动续签；
 *  - [release] / [releaseByDriver] / [releaseAll]：会话关闭、消费方进程死亡、主壳退出时
 *    收缩账本并撤销令牌。
 *
 * 线程模型：运行在 Binder 池线程 + 主壳协程，全部表为 ConcurrentHashMap。
 */
class LinuxSessionRegistry(
    private val issuer: SessionGrantIssuer,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** 会话由谁驱动（决定 grant 作用域与 TTL）。 */
    enum class Owner { HOST_INTERNAL, CONSUMER_PLUGIN }

    /** 会话 driver：grant 的 caller 五元组里属于调用方的两个字段。 */
    data class Driver(
        val callerPackage: String,
        val callerSignerSha256: String,
        val owner: Owner,
        /** 内部会话的审计分账标识（形如 `internal:terminal`）。 */
        val requesterId: String? = null,
        /**
         * ADR-020 D-4：会话授权模式，由能力提供方的 `shizuku.ownAuth` 声明推导
         * （[SessionAuthMode.ofProviderOwnAuth]）。默认旧授权点 —— 与迁移前行为一致；
         * 生产登记处必须显式传入。
         */
        val authMode: SessionAuthMode = SessionAuthMode.LEGACY_OWN_AUTH,
        /**
         * 取权用的调用方 uid（宿主授权模式必填；旧授权点模式不使用）。
         * 续签沿用登记时的身份，因此 uid 随 driver 一起留存。
         */
        val callerUid: Int? = null,
    ) {
        /** 取权身份（证书摘要归一为 64 位小写十六进制，与归墟契约同口径）。 */
        fun toCaller(): CallerIdentity? = callerUid?.let { uid ->
            CallerIdentity(uid = uid, packageName = callerPackage, certDigest = callerSignerSha256.lowercase())
        }

        /** 经授权点取得放行凭证；拒绝抛 [HostGrantDeniedException]（`[E_XXX] 人话`）。 */
        internal fun authorize(issuer: SessionGrantIssuer): HostGrantDecision.Authorized =
            when (val decision = issuer.authorize(authMode, toCaller())) {
                is HostGrantDecision.Authorized -> decision
                is HostGrantDecision.Denied -> throw HostGrantDeniedException(decision)
            }
    }

    data class ActiveSession(val sessionId: String, val driver: Driver)

    sealed interface Lookup {
        data class Granted(val grant: SessionGrant) : Lookup
        data class Rejected(val code: String, val humanReason: String) : Lookup
    }

    private val drivers = ConcurrentHashMap<String, Driver>()
    private val latest = ConcurrentHashMap<String, SessionGrant>()

    /**
     * 登记会话并签发首个 grant（同一 sessionId 重复登记以后者为准）。
     * 先经授权点再写账本：授权被拒时不在账本留下任何会话，避免出现
     * 「driver 已登记、令牌永远拿不到」的半开会话。
     */
    fun register(sessionId: String, driver: Driver): SessionGrant {
        val authorization = driver.authorize(issuer)
        drivers[sessionId] = driver
        return issue(sessionId, driver, authorization)
    }

    /**
     * 登记会话并沿用调用方**已经签发**的首个 grant（不再取权、不再签发）。
     *
     * 会话打开时 PluginBroker / CapabilityBinder 已经经授权点签过一份令牌；账本登记
     * 只负责把它记住，供续签与关闭使用 —— 避免一次会话打开签出两份令牌、留下一枚
     * 无人回收的归墟 grant。
     *
     * @throws IllegalArgumentException 令牌不属于该会话（拒绝登记，绝不替调用方改写归属）。
     */
    fun registerWith(sessionId: String, driver: Driver, firstGrant: SessionGrant) {
        require(firstGrant.sessionId == sessionId) { "首个 grant 不属于该会话，拒绝登记" }
        drivers[sessionId] = driver
        latest[sessionId] = firstGrant
    }

    /**
     * 取当前可用 grant：缓存的一份尚未临近过期则原样复用；否则为同一会话重新签发
     * （新 nonce，身份与 sessionId 不变）。并发续签可能各拿到一份不同 nonce 的 grant，
     * 二者都有效 —— 插件只做形态与钉定校验，不消耗 nonce。
     *
     * 续签同样是签发，必须重新经授权点（ADR-020 D-4）：归墟 grant 被吊销、双读窗口到期，
     * 都会在下一次续签时 fail-closed，返回人话错误码。
     *
     * 授权模式在登记时随 driver 钉死，续签沿用同一口径；提供方 `shizuku.ownAuth` 声明的
     * 变化自下一次建会话起生效 —— 提供方插件更新或重启时其 Binder 死亡，既有会话已整体回收。
     */
    fun grantFor(sessionId: String, refreshLeadMs: Long = REFRESH_LEAD_MS): Lookup {
        val driver = drivers[sessionId]
            ?: return Lookup.Rejected("E_SESSION_CLOSED", "会话未登记或已关闭")
        val now = clock()
        val cached = latest[sessionId]
        if (cached != null && !cached.isExpired(now) && now < cached.expiryEpochMs - refreshLeadMs) {
            return Lookup.Granted(cached)
        }
        val authorization = when (val decision = issuer.authorize(driver.authMode, driver.toCaller())) {
            is HostGrantDecision.Authorized -> decision
            is HostGrantDecision.Denied -> return Lookup.Rejected(decision.code, decision.humanReason)
        }
        return Lookup.Granted(issue(sessionId, driver, authorization))
    }

    /**
     * 账本里缓存的当前令牌（未过期才有）。不触发续签、不经授权点 —— 会话收尾（通知插件
     * 关闭、摘除死亡回调）不需要新的授权；授权点拒绝续签时，正是靠它把插件侧会话关掉。
     */
    fun cachedGrant(sessionId: String): SessionGrant? {
        val grant = latest[sessionId] ?: return null
        return if (grant.isExpired(clock())) null else grant
    }

    fun driverOf(sessionId: String): Driver? = drivers[sessionId]

    /** 关闭单个会话：收缩账本并撤销其全部令牌。返回是否确有此会话。 */
    fun release(sessionId: String): Boolean {
        val removed = drivers.remove(sessionId) != null
        latest.remove(sessionId)
        issuer.revoke(sessionId)
        return removed
    }

    /** 某一方（消费方插件进程死亡 / 宿主内部模块退出）名下的会话全部关闭，返回关闭数。 */
    fun releaseByDriver(callerPackage: String): Int {
        val ids = drivers.filterValues { it.callerPackage == callerPackage }.keys.toList()
        ids.forEach { release(it) }
        return ids.size
    }

    /** 全量释放（主壳退出）。 */
    fun releaseAll(): Int {
        val ids = drivers.keys.toList()
        ids.forEach { release(it) }
        return ids.size
    }

    fun active(): List<ActiveSession> = drivers.map { (id, driver) -> ActiveSession(id, driver) }

    private fun issue(
        sessionId: String,
        driver: Driver,
        authorization: HostGrantDecision.Authorized,
    ): SessionGrant {
        val grant = when (driver.owner) {
            // requesterId 缺失时用固定审计标识兜底，绝不因审计字段为空让签发抛异常
            Owner.HOST_INTERNAL -> issuer.issueInternal(
                callerPackage = driver.callerPackage,
                callerSignerSha256 = driver.callerSignerSha256,
                capability = PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
                sessionId = sessionId,
                requesterId = driver.requesterId ?: FALLBACK_REQUESTER_ID,
                authorization = authorization,
            )
            Owner.CONSUMER_PLUGIN -> issuer.issue(
                callerPackage = driver.callerPackage,
                callerSignerSha256 = driver.callerSignerSha256,
                capability = PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
                sessionId = sessionId,
                authorization = authorization,
            )
        }
        latest[sessionId] = grant
        return grant
    }

    companion object {
        /** 续签提前量：距过期不足该值即重新签发，避免在途调用撞上过期。 */
        const val REFRESH_LEAD_MS: Long = 10_000L
        private const val FALLBACK_REQUESTER_ID: String = "internal:linux-runtime"
    }
}

/**
 * Linux 插件 APK 的签名校验（绑定前的第一道门）。
 *
 * 主壳只绑定签名证书命中发布者指纹（[com.abyss.tools.install.PublisherSignatures.PINNED_SHA256]）
 * 的 Linux 插件：插件服务是 exported 的，若有人装了同包名的仿冒 APK，主壳不能把宿主
 * 身份的 grant 交给它。读不到签名同样拒绝（fail-closed）。
 */
object PluginSignerGuard {

    /** @return null = 通过；否则为人话原因。单指纹入口（等价于只含一枚指纹的集合）。 */
    fun verify(pluginSignerSha256: String?, pinnedPublisherSha256: String): String? =
        verify(pluginSignerSha256, listOf(pinnedPublisherSha256))

    /**
     * 多指纹入口：插件 APK 的签名证书命中任一枚钉死的插件发布指纹即通过。
     *
     * 为什么要多枚：插件 APK 由各插件仓的发布流水线签名（密钥 `abyss-plugin-signing`，
     * 存在各插件仓的 Actions secrets），与主壳自身的更新密钥**不是同一把**。此前这里
     * 只认主壳密钥，于是所有已发布的插件 APK 都会被拒（「签名与发布者指纹不符」）。
     * 集合只增不减 —— 轮换 = 新增一枚 + 引导用户重装，绝不放宽为「任意签名」。
     *
     * @param pinnedPublishers 钉死的插件发布指纹（64 位 hex，可带冒号）；空集或含坏值一律拒绝
     */
    fun verify(pluginSignerSha256: String?, pinnedPublishers: Collection<String>): String? {
        val pinned = pinnedPublishers.map { PluginBroker.normalizeSha256(it) }
        if (pinned.isEmpty() || pinned.any { it == null }) {
            return "插件发布指纹常量配置错误，无法校验 Linux 插件来源"
        }
        val actual = PluginBroker.normalizeSha256(pluginSignerSha256)
            ?: return "无法读取 Linux 插件的签名证书，已拒绝连接"
        return if (actual in pinned) null else "Linux 插件签名与发布者指纹不符，已拒绝连接"
    }
}
