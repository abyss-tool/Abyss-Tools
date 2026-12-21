package com.abyss.tools.core.plugin

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.privilege.CallerIdentity as NexusCallerIdentity
import com.abyss.tools.core.privilege.HostGrantDecision
import com.abyss.tools.core.privilege.SessionAuthMode
import com.abyss.tools.plugin.api.PluginContract

/**
 * 能力绑定器（ARC-102 §4 —— `IAbyssPluginHost.getCapability` 的四重校验，
 * 纯 JVM 可单测；Android 侧 Binder/PackageManager 由宿主 app 注入）。
 *
 * 四重校验（FR-001，缺一不可）：
 *  1. 调用方包名 ∈ 白名单（[CallerTrust.isConsumerPlugin]）；
 *  2. 调用方签名集 == 发布者指纹（[CallerTrust.publisherFingerprint]）；
 *  3. 索引中存在匹配 depends 声明（[DependencyResolver] 解析通过）；
 *  4. minHost 满足（resolver 的宿主门槛，含 v1 宿主 fail-closed）。
 *
 * 任一校验失败返回人话错误码（FR-002），不抛异常穿透 UI，不返回半可用
 * Binder —— 「无中介直连」在此即被拒（E_DIRECT_BIND_DENIED 语义由
 * 非白名单包名触发：插件间永不直连）。
 */
class CapabilityBinder(
    private val resolver: DependencyResolver,
    private val grantIssuer: SessionGrantIssuer,
    /** 调用方信任锚（Android 侧注入：包名白名单 + 发布者指纹比对）。 */
    private val trust: CallerTrust,
) {

    /** 调用方身份（Binder.getCallingUid → 包名 + 签名集摘要）。 */
    data class CallerIdentity(
        val packageName: String,
        val signerSha256: String?,
    )

    /**
     * 调用方信任锚（宿主 app 注入；纯 JVM 测试用 fake 实现）：
     * 白名单语义 = 「在索引中声明 depends 的消费方插件」。
     */
    interface CallerTrust {
        /** 调用方包名是否为已知的消费方插件（索引白名单）。 */
        fun isConsumerPlugin(packageName: String): Boolean

        /** 该包的发布者签名指纹（64 位 hex；未知包返回 null）。 */
        fun publisherFingerprint(packageName: String): String?

        /**
         * 该包允许的发布者签名指纹集合（多把发布密钥并存；缺省 = [publisherFingerprint] 单枚）。
         * 调用方签名命中任一枚即通过 —— 插件由插件仓的发布密钥签名，与主壳更新密钥不同。
         */
        fun publisherFingerprints(packageName: String): Set<String> = setOfNotNull(publisherFingerprint(packageName))

        /** 包名 → 插件 id 映射（宿主安装账本 / 索引约定）。 */
        fun pluginIdOf(packageName: String): String?
    }

    /**
     * 调用方包名是否已登记为消费方（动态登记优先：已装插件 manifest 的 packageName；
     * 静态表兜底）。这只是中介服务的**前置门**：通过后仍须经 [getCapability] 的
     * 全量校验（发布者指纹、索引 depends 声明、依赖解析、授权点），不构成放行依据。
     */
    fun isRegisteredConsumer(packageName: String): Boolean = trust.isConsumerPlugin(packageName)

    sealed interface Binding {
        /** 授权通过：下发受限代理所需的令牌（能力绑定完成）。 */
        data class Authorized(
            val callerPackage: String,
            val capability: String,
            val grant: SessionGrant,
            /** ADR-020 D-4：本次签发所用的授权模式（跟随能力提供方的声明，会话登记沿用）。 */
            val authMode: SessionAuthMode = SessionAuthMode.LEGACY_OWN_AUTH,
        ) : Binding

        data class Denied(val code: String, val humanReason: String) : Binding
    }

    /**
     * `getCapability(capability)`（ARC-102 §4 时序 ②~④）：
     * 校验调用方 → 解析 depends → 签发 SessionGrant。
     *
     * @param capability 消费方请求的能力 id（必须为 linux-runtime-v1）
     * @param index 插件中心索引快照
     * @param installed 本地安装账本（id → 当前版本）
     * @param sessionId 本次会话 id（宿主侧分配；grant 绑定该会话）
     * @param callerUid Binder 调用方 uid（ADR-020 D-4：宿主授权模式取权必填；旧授权点模式不使用）
     */
    fun getCapability(
        caller: CallerIdentity,
        capability: String,
        index: PluginIndex,
        installed: Map<String, SemVer>,
        sessionId: String,
        callerUid: Int? = null,
    ): Binding {
        // ⓪ 能力必须是注册能力
        if (capability != PluginContract.CAPABILITY_LINUX_RUNTIME_V1) {
            return denied("E_CAPABILITY_MISMATCH", "请求的能力未注册：$capability")
        }
        // ⓪′ 会话标识预校验（NB-26）：issue 的入参 require 非空 —— 直接传入
        // 会让 IllegalArgumentException 穿透 Binder / UI 调用栈（违反 FR-002）。
        if (sessionId.isBlank()) {
            return denied("E_GRANT_INVALID", "会话标识为空 —— 拒绝签发令牌（请重试并携带 sessionId）")
        }
        // ① 包名白名单（插件间永不直连 —— 非白名单包即「无中介直连」）
        if (!trust.isConsumerPlugin(caller.packageName)) {
            return denied("E_DIRECT_BIND_DENIED", "请通过插件中心启动（能力绑定仅对注册消费方开放）")
        }
        // ② 签名集 == 发布者指纹（命中任一枚钉死的插件发布指纹即可；空集即拒）
        val allowed = trust.publisherFingerprints(caller.packageName)
        val callerSigner = caller.signerSha256
        if (allowed.isEmpty() || callerSigner == null || allowed.none { it.equals(callerSigner, ignoreCase = true) }) {
            return denied("E_SIGNATURE_MISMATCH", "插件来源不可信（签名集/发布者指纹不符）—— 拒绝能力绑定")
        }
        // ③④ 依赖解析（depends 声明匹配 + minHost + 版本区间 + 通道策略）
        val pluginId = trust.pluginIdOf(caller.packageName)
            ?: return denied("E_DIRECT_BIND_DENIED", "调用方不在插件账本（包名无法映射插件 id）—— 请通过插件中心启动")
        // ③′ 能力声明硬校验（NB-28）：白名单只证明「是消费方」，不等于
        // 「可拿任意能力」—— 消费方必须在索引里 depends 声明所请求的能力，
        // 否则拒发（HOST_API v3 引入第二能力后，这条是防越权的唯一契约锚）。
        val consumerEntry = index.plugins.firstOrNull { it.id == pluginId }
        if (consumerEntry == null || consumerEntry.depends.none { it.capability == capability }) {
            return denied("E_DIRECT_BIND_DENIED", "消费方未声明依赖该能力（$capability）—— 拒绝签发")
        }
        when (val resolution = resolver.resolve(pluginId, index, installed)) {
            is DependencyResolver.Resolution.Rejection -> {
                return denied(resolution.code, resolution.humanReason)
            }
            is DependencyResolver.Resolution.InstallPlan -> {
                // 目标插件（调用方自身）已装运行中；仅看依赖方是否满足
                val unsatisfied = resolution.missingDeps.filter { it.id != pluginId }
                if (unsatisfied.isNotEmpty()) {
                    return denied(
                        "E_DEP_MISSING",
                        "请先安装依赖插件（${unsatisfied.joinToString("、") { it.name }}），再重新启动",
                    )
                }
            }
        }
        // ⑥ 授权点（ADR-020 D-4）：授权动作只在宿主。授权模式由**能力提供方**的
        //    `shizuku.ownAuth` 声明推导 —— 消费方自己不持有授权，跟随它所依赖的底座。
        //    旧授权点（提供方自授权）在双读窗口内放行；窗口关闭或提供方已改为宿主
        //    授权时，必须先经宿主取得归墟 grant，取不到即 fail-closed，绝不签发。
        //    注：本类已有一个嵌套 [CallerIdentity]（包名 + 签名），归墟的取权身份
        //    另含 uid 与证书摘要，经 import 别名区分，二者不混用。
        val provider = index.plugins.firstOrNull { entry ->
            entry.provides.any { it.capability == capability }
        }
        val authMode = SessionAuthMode.ofProviderOwnAuth(provider?.shizuku?.ownAuth)
        val grantCaller = callerUid?.let { uid ->
            NexusCallerIdentity(uid = uid, packageName = caller.packageName, certDigest = callerSigner.lowercase())
        }
        val authorization = when (val decision = grantIssuer.authorize(authMode, grantCaller)) {
            is HostGrantDecision.Denied -> return denied(decision.code, decision.humanReason)
            is HostGrantDecision.Authorized -> decision
        }
        // ⑦ 签发令牌（五元组 + TTL ≤300s + 一次性 nonce）
        val grant = grantIssuer.issue(
            callerPackage = caller.packageName,
            callerSignerSha256 = callerSigner,
            capability = capability,
            sessionId = sessionId,
            authorization = authorization,
        )
        return Binding.Authorized(caller.packageName, capability, grant, authMode)
    }

    private fun denied(code: String, human: String): Binding = Binding.Denied(code, human)
}
