package com.abyss.tools.core.device.archive

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.common.security.SignatureVerificationException
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.parse.CompatErrorCode
import com.abyss.tools.core.device.parse.CompatManifestParser
import com.abyss.tools.core.device.parse.CompatValidationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 装配层拒收事件码（DC-027 §2 / N-DCP-001 FR-007，D-7）：`minApp` 高于宿主
 * 版本的拒收——不属于 parseAndValidate 矩阵（纯 JVM 无宿主版本事实），由
 * 档案链（装配面）定义并落账。
 */
enum class CompatAssemblyCode { E_COMPAT_HOST_TOO_OLD }

/**
 * U11 · 远程签名档案链（N-DCP-001 FR-006/007 + DC-027 §5/§6，P5 批次）。
 *
 * 一次 [refresh] = 完整信任链：拉取（字节对）→ **detached 验签**（可注入
 * 信任键集）→ `parseAndValidate`（fail-closed 矩阵 + 防回滚比对）→
 * `minApp` 宿主版本比较（E_COMPAT_HOST_TOO_OLD 拒收 + 升级提示，D-7）→
 * 全过才「接收」：高水位只增不减（G-5 域隔离——`abyss-compat-v1` 单域）+
 * 缓存落盘 + 来源层 `REMOTE_CURRENT`。
 *
 * 读取层级（FR-006 D-10）：`REMOTE_CURRENT → REMOTE_CACHED → LOCAL_BUILTIN → NONE`
 * 逐层降级、**每层过 parseAndValidate**；降级不改变高水位（只作用于「接收」）。
 *
 * **会话边界（G-11 定案，N-DCP-001 0.6）**：「会话」= **进程生命周期**——
 * `REMOTE_CURRENT` 只在本进程内成立（内存态即会话态）；进程重启后缓存
 * 按契约降级为 `REMOTE_CACHED`（不具资格——E1 资格门语义由既有组合层
 * `DataSource.isEligible` 消费，本链不重复裁决）。
 *
 * **诚实边界（任务书 §7.3 生产基础设施边界）**：拉取点指向发布仓约定路径
 * （[fetch] 注入）；当前**无生产档案资产**时拉取如实失败 → 按层级降级，
 * 绝不伪造「已接收」。内置兜底 = 随 APK 的同 schema 档案（空 profiles 合法
 * ——无已知档案全 UNKNOWN，不虚构设备兼容事实）。
 *
 * **v1 无 TTL / 撤销纪元**（DC-027 §5 E1 残余风险 + G-10 登记）：档案新鲜度
 * 由会话边界（CURRENT 单会话有效）+ revision 单调防回滚承载；TTL 与撤销
 * 列表登记 `abyss-compat-v2`（契约只增不减，新增字段须开新 schema 域）。
 */
class CompatArchiveChain(
    /** 远程拉取（字节对——content + .minisig；装配层注入，测试注入 Mock）。 */
    private val fetch: suspend () -> Result<ArchiveBytes>,
    /** 内置兜底档案（随 APK 分发；null = 无内置——全 NONE）。 */
    private val builtin: BuiltinArchive?,
    /** 缓存与高水位持久化（装配层注入落盘实现；测试注入内存实现）。 */
    private val store: CompatArchiveStore,
    /** 宿主版本（minApp 比较——装配层注入，D-7：比较与拒收在装配侧完成）。 */
    private val hostVersion: () -> SemVer,
    /** 信任公钥集（默认生产信任根；测试注入测试键）。 */
    private val trustedKeys: List<String>,
    /** 拒收 / 降级 / 接收事件（诊断出口；不含档案内容）。 */
    private val onEvent: (ArchiveEvent) -> Unit = {},
    /**
     * P10-B（DC-027 0.5 / §5 C7 域隔离）：本链所属 schema 域——拉取到的清单 schema 必须等于它，
     * 缓存与高水位按键域隔离存储；默认 `abyss-compat-v1`（既有装配零改动）。
     */
    private val schemaDomain: String = CompatManifestParser.SCHEMA,
) {
    init {
        require(schemaDomain in CompatManifestParser.SCHEMAS) { "未知的档案 schema 域：$schemaDomain" }
    }

    /** 远程拉取的字节对（同源成对——content 与签名来自同一拉取点）。 */
    data class ArchiveBytes(val content: ByteArray, val minisig: String)

    /** 内置兜底档案（同 schema；`revision` 固定为发布时值）。 */
    data class BuiltinArchive(val json: String, val revision: Int)

    /** 链路事件（诊断 / 审计出口——只记层级与原因，不记档案内容）。 */
    sealed interface ArchiveEvent {
        /** 远程档案接收成功（高水位推进 + 缓存落盘 + 本会话 CURRENT）。 */
        data class Accepted(val revision: Int) : ArchiveEvent

        /** 远程档案拒收（验签 / 解析 / 防回滚 / minApp 超标——人话原因 + 事件码）。 */
        data class Rejected(val reason: String, val code: String) : ArchiveEvent

        /** 拉取失败（网络 / 远端异常——按层级降级，不改变高水位）。 */
        data class FetchFailed(val reason: String) : ArchiveEvent

        /** 本地层事故（缓存损坏 / 内置损坏——拒该层不拒 App，G-4）。 */
        data class LocalLayerRejected(val layer: String, val reason: String) : ArchiveEvent
    }

    /** 链路快照（组合层 `records` / `dataSource` 提供方的唯一消费面）。 */
    data class ArchiveState(
        val profiles: List<CompatProfile>,
        val dataSource: DataSource,
        /** 层级 / 拒收原因人话（UI 明示数据源与时间——FR-006）。 */
        val note: String?,
        /** 档案生成时间（展示用，不作信任依据——DC-027 §2）。 */
        val generatedAt: String?,
        val revision: Int?,
    ) {
        companion object {
            val NONE = ArchiveState(
                profiles = emptyList(),
                dataSource = DataSource.None,
                note = "无兼容性档案（远程不可用且无内置兜底——全部设备 UNKNOWN）",
                generatedAt = null,
                revision = null,
            )
        }
    }

    private val mutex = Mutex()

    private val _state = MutableStateFlow(ArchiveState.NONE)
    val state: StateFlow<ArchiveState> = _state.asStateFlow()

    /** 当前档案集（组合层 records 提供方接线）。 */
    fun currentProfiles(): List<CompatProfile> = _state.value.profiles

    /** 当前来源层（组合层 dataSource 提供方接线——E1 资格门唯一消费口径）。 */
    fun currentDataSource(): DataSource = _state.value.dataSource

    /**
     * 启动装载：缓存（REMOTE_CACHED）→ 内置兜底（LOCAL_BUILTIN）逐层校验；
     * 都不可用 → NONE。缓存层与内置层互不取代（读取层级语义：缓存优先，
     * 内置只在缓存不可用时兜底；内置 revision 更高不覆盖缓存——缓存是
     * 「曾合法接收」的更高来源层）。
     */
    fun loadInitial() {
        val cached = store.readCached(schemaDomain)
        if (cached != null) {
            val loaded = acceptLocalLayer(
                layer = "cache",
                json = cached.json,
                revision = cached.revision,
                dataSourceOf = { DataSource.RemoteCached(it) },
            )
            if (loaded != null) return
        }
        val builtinArchive = builtin
        if (builtinArchive != null) {
            val loaded = acceptLocalLayer(
                layer = "builtin",
                json = builtinArchive.json,
                revision = builtinArchive.revision,
                dataSourceOf = { DataSource.LocalBuiltin(it) },
            )
            if (loaded != null) return
        }
        _state.value = ArchiveState.NONE
    }

    /**
     * 远程刷新（完整信任链）。并发调用经互斥串行化（后者看到前者推进后的
     * 高水位——防回滚在并发下仍然闭合）；任何失败按层级降级、不崩溃、
     * 不改变高水位（拒收 ≠ 接收）。
     */
    suspend fun refresh() = mutex.withLock {
        // 拉取（Result 形态 + 抛出形态都收敛为同一失败面——网络 / 远端异常
        // 按层级降级，不改变高水位）
        val bytes: ArchiveBytes = runCatching { fetch() } // 理由：拉取抛出形态（IOException）与 Result 形态收敛同一失败面（降级不崩溃）
            .getOrElse { Result.failure(it) }
            .getOrElse { e ->
                onEvent(ArchiveEvent.FetchFailed(e.message ?: e.javaClass.simpleName))
                return@withLock
            }

        // ① detached 验签（fail-closed——篡改 / 错误公钥 / 未知签名者全拒；
        // 既有通道语义 SignatureVerificationException，不占 E_COMPAT 矩阵码）
        try {
            CompatArchiveTrust.verifyOrThrow(bytes.content, bytes.minisig, trustedKeys)
        } catch (e: SignatureVerificationException) {
            onEvent(ArchiveEvent.Rejected(e.message ?: "验签失败", "E_COMPAT_SIGNATURE"))
            return@withLock
        }

        // ② 契约解析 + fail-closed 矩阵 + 防回滚（高水位比对）
        val text = String(bytes.content, Charsets.UTF_8)
        val manifest = try {
            CompatManifestParser.parseAndValidate(text, store.readHighWater(schemaDomain), expectedSchema = schemaDomain)
        } catch (e: CompatValidationException) {
            onEvent(ArchiveEvent.Rejected(e.reason, e.code.name))
            return@withLock
        }

        // ③ minApp 宿主版本比较（D-7：拒收 + 读取层级降级 + 升级提示人话）
        val minApp = SemVer.parse(manifest.minApp)
        if (minApp != null && hostVersion() < minApp) {
            onEvent(
                ArchiveEvent.Rejected(
                    "宿主版本过低（需 ≥ ${manifest.minApp}，当前 ${hostVersion()}）——请升级 App 后重试",
                    CompatAssemblyCode.E_COMPAT_HOST_TOO_OLD.name,
                ),
            )
            return@withLock
        }

        // ④ 接收：高水位只增不减（G-5 单域）+ 缓存落盘 + 本会话 CURRENT
        store.raiseHighWater(schemaDomain, manifest.revision)
        store.writeCached(text, manifest.revision, schemaDomain)
        _state.value = ArchiveState(
            profiles = manifest.profiles,
            dataSource = DataSource.RemoteCurrent(manifest.revision),
            note = "远程签名档案（本会话验签接收）",
            generatedAt = manifest.generatedAt,
            revision = manifest.revision,
        )
        onEvent(ArchiveEvent.Accepted(manifest.revision))
    }

    /** 单层装载（缓存 / 内置共用）：每层过 parseAndValidate（FR-006）；坏层拒层不拒 App（G-4）。 */
    private fun acceptLocalLayer(
        layer: String,
        json: String,
        revision: Int,
        dataSourceOf: (Int) -> DataSource,
    ): ArchiveState? {
        val manifest = try {
            CompatManifestParser.parseAndValidate(json, null, expectedSchema = schemaDomain)
        } catch (e: CompatValidationException) {
            onEvent(ArchiveEvent.LocalLayerRejected(layer, e.reason))
            return null
        }
        val state = ArchiveState(
            profiles = manifest.profiles,
            dataSource = dataSourceOf(manifest.revision),
            note = when (layer) {
                "cache" -> "缓存档案（上次会话合法接收——来源不具资格，仅展示）"
                else -> "内置兜底档案（随 APK 分发）"
            },
            generatedAt = manifest.generatedAt,
            revision = manifest.revision,
        )
        _state.value = state
        return state
    }
}

/**
 * 档案缓存与高水位持久化契约（装配层落盘实现 / 测试内存实现）。
 *
 * 高水位纪律（FR-006）：只增不减、只作用于「接收」（读取层级降级不改变）；
 * 域隔离（G-5）：v1 单域（`abyss-compat-v1`）——实现须按 schema 域隔离存键。
 */
interface CompatArchiveStore {

    /** 缓存档案（曾合法接收；null = 无缓存）。 */
    fun readCached(): CachedArchive?

    /** 覆写缓存（仅接收路径调用）。 */
    fun writeCached(json: String, revision: Int)

    /** 历史接收高水位（null = 从未接收）。 */
    fun readHighWater(): Int?

    /** 推进高水位（只增不减——实现内部取 max）。 */
    fun raiseHighWater(revision: Int)

    // ── P10-B：按 schema 域隔离的读写面（DC-027 §5 C7）。默认实现委托单域方法——
    //    既有内存实现零改动即可编译；生产文件实现须按键域分别落文件。

    fun readCached(schema: String): CachedArchive? = readCached()

    fun writeCached(json: String, revision: Int, schema: String) = writeCached(json, revision)

    fun readHighWater(schema: String): Int? = readHighWater()

    fun raiseHighWater(schema: String, revision: Int) = raiseHighWater(revision)

    data class CachedArchive(val json: String, val revision: Int)
}
