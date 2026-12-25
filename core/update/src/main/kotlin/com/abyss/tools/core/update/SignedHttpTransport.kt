package com.abyss.tools.core.update

import com.abyss.tools.core.common.MirrorCatalog
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.common.security.ChannelSignatureVerifier
import com.abyss.tools.core.common.security.SignatureVerificationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * 已验签通道 HTTP 传输装饰器（N-SEC-001）。
 *
 * 行为：拉取任意通道清单（JSON）时，自动拉取同名 `.minisig` 签名文件，
 * **先验签再返回原文**。签名校验失败直接抛
 * [SignatureVerificationException]（fail-closed），上层折叠为
 * UiState.Error 并人话展示。
 *
 * KDoc 漂移收口（N-UPD-004 §2.3）：本装饰器为**单份严格串行**实现 ——
 * 先清单后签名（两者各自走原始字节路径），多份清单由调用方逐份
 * 拉取。N-UPD-004 v3（v0.12.20）· 实验下线裁决：批量并发验签
 * （getSignedBatch）随 batch 实验链移除，行为回退 v0.11.49 基线。
 *
 * ── 同源成对拉取与换源重试（v0.12.28 更新失败实证修复）──────────────
 * 旧实现清单与 `.minisig` 是**两次独立** `getBytes`，各自由镜像链独立
 * 择镜：发布后镜像 CDN 缓存不同步（清单命中新字节、签名命中旧缓存，
 * 或反之 —— N-UPD-004 R2 登记过的「伪验签失败」）时直接 fail-closed，
 * 用户侧表现为「key#0 验签失败 / 通道疑似被劫持」，更新彻底不可用。
 * 修复语义（fail-closed 原则不降一寸）：
 *  - 注入 [mirrorRouter] 时，清单与签名**成对走同一镜像源**（同一 CDN
 *    缓存域），任一文件拉取失败或验签失败 → **成对换下一源重试**；
 *    同源旧缓存（旧清单 + 旧签名）仍验签通过 —— 签名真实性未破，内容
 *    只是滞旧，下次检查自然追平；
 *  - 全部镜像源（含直连）均失败才抛错，错误聚合各源失败原因；
 *  - 纯网络性失败（所有源均未拿到字节对）如实抛最后一次 IOException，
 *    不冒充签名失败。
 *
 * ── N-UPD-006（默认关闭的提速开关，全关 == 基线行为）────────────────
 *  - `update.fast.index304`（[manifestCache] 非空且开关开启）：每源先带
 *    `If-None-Match` 协商。**双 304**（清单与签名均未变）→ 对缓存字节对
 *    重新验签，通过即复用；**单 304**（清单新 × 签名旧或反之）→ 视为本源
 *    缓存错配，换下一源；任何 200 → 正常验签，通过后把「字节 + ETag」写入
 *    缓存。304 不新增信任面：能伪造 304 的镜像同样能回放旧字节对。
 *  - [getSignedBatch]：多份清单**并发**拉取并各自同源成对验签（清单之间
 *    并发，单份内部仍严格「同源 → 成对 → 原始字节验签」）；任一份失败
 *    整批 fail-closed。
 *
 * 设计原则：
 *  - 不改变 [HttpTransport] 的接口语义：对调用方而言 [getSigned] 仍是返回
 *    字符串，唯一区别是当通道签名缺失/不合法时直接 fail-closed；
 *  - `.minisig` URL 默认 = `url + ".minisig"`；特殊 URL 可通过
 *    [sigUrlOverride] 覆盖（例如插件补丁通道 `patches/index.json`
 *    对应 `patches/index.json.minisig`）；
 *  - 验签只在清单类资源启用（[getSigned]），二进制 APK/补丁包不做 minisign
 *    验签（APK 走 Android 安装器系统签名校验，补丁包走 SHA-256 摘要校验）。
 *
 * @param manifestName 用于诊断日志标识（"version.json" / "plugins.json" 等）
 * @param mirrorRouter 镜像路由器（v0.12.31 起装配处注入；null = 无镜像
 *    语义的直连 delegate（测试 / 特殊装配），保持旧「两次独立拉取」行为）
 * @param manifestCache 清单协商缓存（N-UPD-006；null = 不缓存）
 * @param fastFlags 提速开关实时读取口（N-UPD-006；缺省恒关）
 */
class SignedHttpTransport(
    private val delegate: HttpTransport,
    private val manifestName: String = "manifest",
    private val sigUrlOverride: String? = null,
    private val mirrorRouter: MirrorRouter? = null,
    private val manifestCache: ManifestCache? = null,
    private val fastFlags: () -> UpdateFastFlags = { UpdateFastFlags.OFF },
) {
    /** 暴露底层 delegate，供非清单场景（如 APK 下载）直接复用同一条 OkHttp 客户端。 */
    fun delegateTransport(): HttpTransport = delegate

    /**
     * 同步 GET 清单（调用方负责切 IO 线程）。
     * @throws IOException 网络层错误（全部镜像源拉取失败时如实抛出最后一次）
     * @throws SignatureVerificationException 签名校验失败（fail-closed：
     *    全部镜像源的成对验签均失败）
     */
    @Throws(IOException::class, SignatureVerificationException::class)
    fun getSigned(url: String): String {
        FetchHostPolicy.check(url)
        val sigUrl = sigUrlOverride ?: "$url.minisig"
        FetchHostPolicy.check(sigUrl)

        val router = mirrorRouter
        if (router == null) {
            // 无镜像语义（测试 / 特殊装配）：保持旧「两次独立拉取 + 单次验签」行为
            return fetchAndVerifyOnce(url, sigUrl)
        }

        // ── 同源成对 + 换源重试主链路 ────────────────────────────────────
        // 源序 = 路由器输出（探测缓存延迟序；DIRECT 恒在列兜底）。
        // 每源：改写清单与签名 URL 到同一镜像 → 成对拉取 → 验签；
        // 任一步失败（网络 / 4xx-5xx / 验签不过）→ 成对换下一源。
        val origins = router.orderedMirrors(url, lazyProbe = false)
        var lastNetworkError: IOException? = null
        val originFailures = mutableListOf<String>()
        for (mirror in origins) {
            val manifestUrl = MirrorCatalog.rewrite(mirror, url)
            val originSigUrl = MirrorCatalog.rewrite(mirror, sigUrl)
            val cache = manifestCache.takeIf { fastFlags().index304 }
            try {
                fetchFromOrigin(manifestUrl, originSigUrl, cache)?.let { return it }
                // 返回 null = 本源协商错配（单 304），按源失败换下一源
                originFailures.add("${mirror.id}:协商缓存错配")
            } catch (e: SignatureVerificationException) {
                // 该镜像源验签不过（新旧缓存错配或真投毒）——换下一源再试
                originFailures.add("${mirror.id}:验签失败")
            } catch (e: IOException) {
                lastNetworkError = e
                originFailures.add("${mirror.id}:拉取失败")
            }
        }
        val aggregate = "清单签名校验全部失败（fail-closed）：${originFailures.joinToString("; ")}。" +
            "通道可能被劫持，请切换网络或等待官方发布修复"
        DiagnosticsLog.error(
            DiagnosticsLog.Kind.SIGNATURE_FAILURE, manifestName, aggregate
        )
        // 至少一源拿到了字节对但验签不过 → 签名问题（fail-closed 原语义）；
        // 全源纯网络失败 → 如实抛 IOException（不冒充签名失败）。
        if (originFailures.any { it.endsWith("验签失败") || it.endsWith("协商缓存错配") }) {
            throw SignatureVerificationException(aggregate)
        }
        throw lastNetworkError ?: IOException("全部镜像源拉取失败：$url")
    }

    /**
     * 单源成对拉取 + 验签（N-UPD-006 抽取：协商缓存路径与全量路径共用）。
     *
     * @return 验签通过的清单文本；null = 协商错配（单 304），调用方换源
     * @throws IOException 网络层错误
     * @throws SignatureVerificationException 字节对验签不过（调用方记录后换源）
     */
    @Throws(IOException::class, SignatureVerificationException::class)
    private fun fetchFromOrigin(manifestUrl: String, sigUrl: String, cache: ManifestCache?): String? {
        val cachedManifest = cache?.get(manifestUrl)
        val cachedSig = cache?.get(sigUrl)
        val manifestResp = delegate.getBytesConditional(manifestUrl, cachedManifest?.etag)
        val sigResp = delegate.getBytesConditional(sigUrl, cachedSig?.etag)

        // 协商结果归一：304 一侧 = 服务端确认「你持有的字节仍是最新」→ 取缓存
        // 字节；200 一侧取本次响应字节。两侧都拿得到即构成**同一时刻**的连贯
        // 字节对（清单新 × 签名旧的 CDN 错配在这里天然表现为验签不过）。
        val manifestBytes = if (manifestResp.notModified) cachedManifest?.bytes else manifestResp.body
        val sigBytes = if (sigResp.notModified) cachedSig?.bytes else sigResp.body
        var verifyError: String? = null
        if (manifestBytes != null && sigBytes != null) {
            val diag = ChannelSignatureVerifier.verifyDiagnostic(
                manifestName, manifestBytes, sigBytes.toString(Charsets.UTF_8),
            )
            verifyError = diag.error
            if (diag.verified) {
                if (manifestResp.notModified && sigResp.notModified) {
                    DiagnosticsLog.info(
                        DiagnosticsLog.Kind.UPDATE_CHECK, manifestName,
                        "协商缓存命中（304/304）：复用已验签清单 ${manifestBytes.size} B",
                    )
                }
                // 只缓存本次实际拿到 ETag 的那一侧（304 一侧沿用既有条目）
                cache?.put(manifestUrl, manifestResp.etag, manifestResp.body)
                cache?.put(sigUrl, sigResp.etag, sigResp.body)
                return manifestBytes.toString(Charsets.UTF_8)
            }
        }

        // 纯 200/200 字节对验签不过 = 该源字节错配或被投毒：与基线一致，直接
        // 换下一源（在本源重拉同一对没有意义）。
        if (!manifestResp.notModified && !sigResp.notModified) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.SIGNATURE_FAILURE, manifestName,
                "镜像源验签失败，换下一源重试（${verifyError ?: "无细节"}）",
            )
            throw SignatureVerificationException(verifyError ?: "清单签名校验失败")
        }
        // 协商路径不连贯（304 但缺缓存）或验签不过（本地缓存被改）：作废缓存并在
        // 本源**无条件**重拉完整一对 —— 绝不把新旧字节拼对放行。
        cache?.remove(manifestUrl)
        cache?.remove(sigUrl)
        val freshManifest = delegate.getBytesConditional(manifestUrl, null)
        val freshSig = delegate.getBytesConditional(sigUrl, null)
        if (freshManifest.notModified || freshSig.notModified) {
            // 无条件请求仍回 304 = 源行为异常：按源失败处理，调用方换下一源
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.NETWORK, manifestName,
                "协商缓存错配（无条件请求回 ${freshManifest.code}/${freshSig.code}）—— 换源重试",
            )
            return null
        }
        return verifyAndCache(manifestUrl, sigUrl, freshManifest, freshSig, cache)
    }

    /** 对一对 200 响应验签；通过且带 ETag 时写入协商缓存。 */
    @Throws(SignatureVerificationException::class)
    private fun verifyAndCache(
        manifestUrl: String,
        sigUrl: String,
        manifestResp: ConditionalGet,
        sigResp: ConditionalGet,
        cache: ManifestCache?,
    ): String {
        val diag = ChannelSignatureVerifier.verifyDiagnostic(
            manifestName, manifestResp.body, sigResp.body.toString(Charsets.UTF_8),
        )
        if (!diag.verified) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.SIGNATURE_FAILURE, manifestName,
                "镜像源验签失败，换下一源重试（${diag.error ?: "无细节"}）",
            )
            throw SignatureVerificationException(diag.error ?: "清单签名校验失败")
        }
        cache?.put(manifestUrl, manifestResp.etag, manifestResp.body)
        cache?.put(sigUrl, sigResp.etag, sigResp.body)
        return manifestResp.body.toString(Charsets.UTF_8)
    }

    /**
     * 批量并发验签（N-UPD-006 · `update.fast.batch`）：多份清单并发拉取，
     * 每份内部仍走 [getSigned] 的同源成对原始字节验签 —— 并发只发生在
     * 「清单之间」。任一份失败即整批失败（fail-closed，不返回部分结果）。
     *
     * 调用方已在其协程上下文内（本方法内部 [runBlocking] 汇聚子协程）。
     */
    @Throws(IOException::class, SignatureVerificationException::class)
    fun getSignedBatch(urls: List<String>): Map<String, String> = runBlocking {
        coroutineScope {
            urls.map { u ->
                async(Dispatchers.IO) { u to getSigned(u) }
            }.awaitAll().toMap()
        }
    }

    /** 旧语义：两次独立拉取 + 单次验签（无镜像路由时使用）。 */
    private fun fetchAndVerifyOnce(url: String, sigUrl: String): String {
        val manifestBytes = try {
            delegate.getBytes(url)
        } catch (e: IOException) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.NETWORK, manifestName,
                "清单拉取失败: ${e.message}"
            )
            throw e
        }
        val sigText = try {
            // B-04 收口：签名文件同样走原始字节路径（base64+注释为纯 ASCII，
            // decode 恒等；但保持「签名链路零字符串往返」不变量，杜绝
            // delegate 自定义 get() 语义时引入归一化）
            delegate.getBytes(sigUrl).decodeToString()
        } catch (e: IOException) {
            val msg = "无法拉取清单签名文件（$sigUrl）：${e.message}"
            DiagnosticsLog.error(
                DiagnosticsLog.Kind.SIGNATURE_FAILURE, manifestName,
                "缺失 .minisig：${e.message}"
            )
            throw SignatureVerificationException(
                "$msg。镜像可能尚未同步，请稍后重试或切换网络"
            )
        }
        val diag = ChannelSignatureVerifier.verifyDiagnostic(manifestName, manifestBytes, sigText)
        if (!diag.verified) {
            DiagnosticsLog.error(
                DiagnosticsLog.Kind.SIGNATURE_FAILURE, manifestName,
                diag.error ?: "签名校验失败（无细节）"
            )
            throw SignatureVerificationException(diag.error ?: "清单签名校验失败")
        }
        return manifestBytes.toString(Charsets.UTF_8)
    }

    /**
     * 协程版：在 IO dispatcher 上执行 [getSigned]，异常封装为 [Result]。
     */
    suspend fun getSignedResult(url: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching { getSigned(url) }
        }
}

/**
 * 在现有 [UpdateChecker]/[com.abyss.tools.core.plugin.PluginRepository] 上
 * 最小侵入地加上验签：构造方法重载接收 [SignedHttpTransport]，拉取时用
 * [SignedHttpTransport.getSigned] 替代 raw [HttpTransport.get]。
 *
 * [mirrorRouter] 传入时启用「同源成对 + 换源重试」语义（装配处应传入
 * 无镜像改写的**直连** transport 作 delegate —— 镜像改写由本装饰器按源
 * 自控，避免双重择镜）；null = 旧的两次独立拉取行为。
 */
fun HttpTransport.signed(
    manifestName: String = "manifest",
    sigUrlOverride: String? = null,
    mirrorRouter: MirrorRouter? = null,
    manifestCache: ManifestCache? = null,
    fastFlags: () -> UpdateFastFlags = { UpdateFastFlags.OFF },
): SignedHttpTransport = SignedHttpTransport(this, manifestName, sigUrlOverride, mirrorRouter, manifestCache, fastFlags)
