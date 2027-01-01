package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurHashes
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurPackageReader
import com.abyss.tools.core.anur.AnurReadResult
import com.abyss.tools.core.anur.AnurRegistryEntry
import com.abyss.tools.core.anur.AnurRegistryIndex
import com.abyss.tools.core.anur.AnurRegistryParseResult
import com.abyss.tools.core.anur.AnurRegistryParser
import com.abyss.tools.core.anur.AnurRegistryPolicy
import com.abyss.tools.core.anur.AnurSpec
import com.abyss.tools.core.anur.RejectedAnurEntry
import com.abyss.tools.core.common.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * 模块仓库的网络触点。用接口隔离核心更新层的传输实现（`SignedHttpTransport` / `OkHttpTransport`
 * 只在 app 装配处接入）：仓库编排本身零网络依赖，可纯 JVM 单测。
 */
interface AnurStoreTransport {
    /**
     * 拉取**已验签**的注册表索引原文。实现必须先验 `.minisig` 再返回（N-SEC-001 同款）；
     * 签名缺失 / 验不过抛 [AnurStoreSignatureException]，网络问题抛 [IOException]。
     */
    @Throws(IOException::class)
    fun getIndex(url: String): String

    /** 下载资产到 [dest]（可续传；实现负责域白名单与重定向落点复检）。 */
    @Throws(IOException::class)
    fun download(url: String, dest: File, onProgress: (readBytes: Long, totalBytes: Long) -> Unit)
}

/** 索引签名校验失败（通道可能被劫持）—— 与网络错误区分开，给人话。 */
class AnurStoreSignatureException(message: String) : IOException(message)

/** 仓库里的一条可安装项：注册表条目 + 本机安装情况。 */
data class AnurStoreItem(
    val entry: AnurRegistryEntry,
    val installedVersion: String?,
    val updateAvailable: Boolean,
) {
    val installed: Boolean get() = installedVersion != null
}

/** 一次刷新后的仓库快照（Data 态载荷）。 */
data class AnurStoreCatalog(
    val items: List<AnurStoreItem>,
    val rejected: List<RejectedAnurEntry>,
    val generatedAt: String,
)

/** 下载结果：包字节已经过「字节数 + 整包 SHA-256 == 条目声明」断言，可以交给安装链。 */
sealed interface AnurPackageResult {
    data class Fetched(val bytes: ByteArray, val entry: AnurRegistryEntry) : AnurPackageResult
    data class Failed(val reason: String) : AnurPackageResult
}

/**
 * 官方模块仓库（abyss-tool/Abyss-Modules）客户端：拉索引 → 运行时策略逐条复核 → 暴露
 * Loading / Error / Data 三态；安装前先把包下载到缓存并核对字节。
 *
 * 纪律：
 *  - 索引原文必须来自已验签的传输（[AnurStoreTransport.getIndex]）；解析后每条条目再过
 *    [AnurRegistryPolicy]（fail-closed：不合规条目进 `rejected`，不展示、不可装）；
 *  - 下载的包先比对字节数与整包 SHA-256，再读包内清单与条目逐项比对（id / 版本 / 作者公钥 /
 *    能力不少报），最后交给模块仓库的安装链 —— 安装链自己还会验 ANUR-1 结构 / 哈希清单 /
 *    作者签名，这里不替代它；
 *  - 缓存目录里不留长期文件：包读入内存后即删除。
 */
class AnurStoreRepository(
    private val transport: AnurStoreTransport,
    private val indexUrl: String,
    private val downloadDir: File,
    private val hostVersion: () -> String?,
    private val installed: () -> List<AnurModuleRecord>,
) {

    private val _state = MutableStateFlow<UiState<AnurStoreCatalog>>(UiState.Loading)
    val state: StateFlow<UiState<AnurStoreCatalog>> = _state.asStateFlow()

    /** 正在下载的模块 id（UI 据此禁用重复点击）；null = 空闲。 */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** 最近一次解析成功的索引与其解析期拒收项（reconcile 时重算安装标记用）。 */
    @Volatile
    private var lastParsed: Pair<AnurRegistryIndex, List<RejectedAnurEntry>>? = null

    /** 刷新索引。失败折叠为 Error（人话原因），不保留上一次的 Data —— 加载中绝不显示旧值。 */
    suspend fun refresh(): Result<AnurStoreCatalog> = withContext(Dispatchers.IO) {
        _state.value = UiState.Loading
        runCatching {
            val raw = transport.getIndex(indexUrl)
            when (val parsed = AnurRegistryParser.parse(raw.toByteArray(Charsets.UTF_8))) {
                is AnurRegistryParseResult.Invalid -> error(parsed.reason)
                is AnurRegistryParseResult.Ok -> {
                    lastParsed = parsed.index to parsed.rejected
                    buildCatalog(parsed.index, parsed.rejected)
                }
            }
        }.onSuccess { _state.value = UiState.Data(it) }
            .onFailure { _state.value = UiState.Error(humanReason(it)) }
    }

    private fun buildCatalog(index: AnurRegistryIndex, parseRejected: List<RejectedAnurEntry>): AnurStoreCatalog {
        val host = hostVersion()
        val rejected = parseRejected.toMutableList()
        val installedById = installed().associateBy { it.id }
        val items = mutableListOf<AnurStoreItem>()
        for (entry in index.modules) {
            val reason = AnurRegistryPolicy.validate(entry, host)
            if (reason != null) {
                rejected += RejectedAnurEntry(entry.id, reason)
            } else {
                val current = installedById[entry.id]?.version
                items += AnurStoreItem(entry, current, AnurRegistryPolicy.isUpdate(current, entry.version))
            }
        }
        return AnurStoreCatalog(
            // 官方在前、其余按名称；同一 id 只会出现一次（解析期已去重）
            items = items.sortedWith(compareBy<AnurStoreItem> { !it.entry.official }.thenBy { it.entry.name }),
            rejected = rejected,
            generatedAt = index.generatedAt,
        )
    }

    /**
     * 下载并校验一个条目的安装包。同一时刻只处理一个下载（[_busy]）；
     * 返回 [AnurPackageResult.Failed] 时缓存文件已清理。
     */
    suspend fun fetchPackage(
        entry: AnurRegistryEntry,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): AnurPackageResult = withContext(Dispatchers.IO) {
        if (!_busy.compareAndSet(null, entry.id)) {
            return@withContext AnurPackageResult.Failed("另一个模块正在下载")
        }
        try {
            downloadDir.mkdirs()
            val dest = File(downloadDir, "${entry.download.sha256}.anur")
            try {
                if (dest.exists() && dest.length() != entry.download.sizeBytes) dest.delete()
                if (!dest.exists()) transport.download(entry.download.url, dest, onProgress)
                val size = dest.length()
                val failed = when {
                    size != entry.download.sizeBytes -> "下载不完整（$size / ${entry.download.sizeBytes} 字节）"
                    size > AnurSpec.MAX_PACKAGE_BYTES -> "包体超过上限"
                    else -> null
                }
                if (failed != null) {
                    dest.delete()
                    return@withContext AnurPackageResult.Failed(failed)
                }
                val bytes = dest.readBytes()
                dest.delete()
                if (AnurHashes.sha256Hex(bytes) != entry.download.sha256) {
                    AnurPackageResult.Failed("包校验不符（SHA-256）")
                } else {
                    // 字节对了，再看「装的是不是登记的那个」：包内清单 ↔ 条目逐项比对（仓库侧 P3 / P4 的宿主复刻）
                    when (val read = AnurPackageReader.read(bytes)) {
                        is AnurReadResult.Rejected -> AnurPackageResult.Failed("包无法读取：${read.detail}")
                        is AnurReadResult.Read -> AnurRegistryPolicy.packageMismatch(read.pkg.manifest, entry)
                            ?.let { AnurPackageResult.Failed("包与仓库登记不一致：$it") }
                            ?: AnurPackageResult.Fetched(bytes, entry)
                    }
                }
            } catch (e: IOException) {
                dest.delete()
                AnurPackageResult.Failed("下载失败：${e.message ?: "网络错误"}")
            }
        } finally {
            _busy.value = null
        }
    }

    /** 装机记录变化后（安装 / 升级 / 卸载）重算「已安装 / 可更新」标记，不重新拉索引。 */
    fun reconcile() {
        val parsed = lastParsed ?: return
        if (_state.value !is UiState.Data) return
        _state.value = UiState.Data(buildCatalog(parsed.first, parsed.second))
    }

    private fun humanReason(t: Throwable): String = when (t) {
        is AnurStoreSignatureException -> "模块仓库签名校验失败，通道可能被劫持"
        is IOException -> "模块仓库暂时无法访问"
        else -> t.message ?: "模块仓库加载失败"
    }
}
