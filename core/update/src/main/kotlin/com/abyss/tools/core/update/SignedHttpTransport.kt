package com.abyss.tools.core.update

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.common.security.ChannelSignatureVerifier
import com.abyss.tools.core.common.security.SignatureVerificationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 * KDoc 漂移收口（N-UPD-004 §2.3）：旧注释写「自动并行拉取」，实现是
 * 严格串行 —— 本版把【单份内】串行字节保真语义保留（先清单后签名，
 * 两者各自走原始字节路径），【多份间】并发由 [getSignedBatch] 提供；
 * 单份拉取保持串行实现，行为与既有依赖方完全一致。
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
 */
class SignedHttpTransport(
    private val delegate: HttpTransport,
    private val manifestName: String = "manifest",
    private val sigUrlOverride: String? = null,
) {
    /** 暴露底层 delegate，供非清单场景（如 APK 下载）直接复用同一条 OkHttp 客户端。 */
    fun delegateTransport(): HttpTransport = delegate
    /**
     * 同步 GET 清单（调用方负责切 IO 线程）。
     * @throws IOException 网络层错误
     * @throws SignatureVerificationException 签名校验失败（fail-closed）
     */
    @Throws(IOException::class, SignatureVerificationException::class)
    fun getSigned(url: String): String {
        FetchHostPolicy.check(url)
        val sigUrl = sigUrlOverride ?: "$url.minisig"
        FetchHostPolicy.check(sigUrl)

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

    /**
     * N-UPD-004 §5.3 · 清单批量并发拉取与验签（R2：4–6 次串行 GET →
     * ≤2 轮并发 RTT，FR-006）。
     *
     *  - 每份清单独立走 [getSigned]：**单份内部仍是严格「原始字节 → 同名
     *    签名 → 验签 → 通过才 decode」**（UPD-006 B-04 字节保真不变量，
     *    禁止 get() 字符串往返）；
     *  - 多份之间在 [Dispatchers.IO] 上 `async + awaitAll` 并发；
     *  - 任一清单签名缺失 / 不符 / 网络失败 → 整批抛出（fail-closed，
     *    错误归类沿用 SIGNATURE_MISSING / SIGNATURE_VERIFICATION_FAILED）；
     *  - 返回 url → 原文映射（顺序稳定，与入参一致）。
     */
    suspend fun getSignedBatch(urls: List<String>): Map<String, String> {
        require(urls.isNotEmpty()) { "getSignedBatch：至少一份清单" }
        return coroutineScope {
            urls.map { url ->
                async(Dispatchers.IO) { url to getSigned(url) }
            }.awaitAll().toMap()
        }
    }
}

/**
 * 在现有 [UpdateChecker]/[com.abyss.tools.core.plugin.PluginRepository] 上
 * 最小侵入地加上验签：构造方法重载接收 [SignedHttpTransport]，拉取时用
 * [SignedHttpTransport.getSigned] 替代 raw [HttpTransport.get]。
 */
fun HttpTransport.signed(
    manifestName: String = "manifest",
    sigUrlOverride: String? = null,
): SignedHttpTransport = SignedHttpTransport(this, manifestName, sigUrlOverride)
