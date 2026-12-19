package com.abyss.tools.core.anur

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 自检结果的落盘形态（详情页展示用）。 */
@Serializable
data class AnurSelftestRecord(
    val ok: Boolean,
    val summary: String,
    val atMs: Long,
    val checks: List<AnurCheckRecord> = emptyList(),
) {
    companion object {
        fun from(report: AnurSelftestReport) = AnurSelftestRecord(
            ok = report.ok,
            summary = report.summary,
            atMs = report.atMs,
            checks = report.checks.map { AnurCheckRecord(it.name, it.state.name.lowercase(), it.note) },
        )
    }
}

@Serializable
data class AnurCheckRecord(val name: String, val state: String, val note: String? = null)

/** 一条装机记录。包本体另存，这里只放要立刻能读到的东西。 */
@Serializable
data class AnurModuleRecord(
    val id: String,
    val version: String,
    val name: String,
    val kind: String,
    val sha256Hex: String,
    /** 命中宿主固定哈希表（随 APK 发布）。否则是作者签名包。 */
    val builtin: Boolean,
    val authorName: String,
    val authorKey: String,
    val sizeBytes: Int,
    val installedAtMs: Long,
    /** 用户在安装 / 启用时同意过的 L1 标签。 */
    val l1Consented: List<String> = emptyList(),
    /** 各入口保存的参数（呈现文本）。键是 face id，`default` 表示由 entry 推导的默认脸。 */
    val faceParams: Map<String, Map<String, String>> = emptyMap(),
    /** 声明的触发器原文（间隔调度不重新解包就能判断）。 */
    val triggers: List<String> = emptyList(),
    val selftest: AnurSelftestRecord? = null,
    val status: AnurModuleStatus = AnurModuleStatus(),
)

/** 已打开的模块：装机记录 + 解析校验过的包。 */
data class AnurStoredModule(val record: AnurModuleRecord, val pkg: AnurPackage)

sealed interface AnurInstallResult {
    data class Installed(
        val record: AnurModuleRecord,
        /** 同 id 的旧版本被替换。 */
        val replaced: Boolean,
        val warnings: List<String>,
    ) : AnurInstallResult

    data class Rejected(val error: AnurPackageError, val detail: String, val issues: List<String> = emptyList()) : AnurInstallResult

    /** 包没问题，是文件系统出了问题（空间不足等）。 */
    data class Failed(val message: String) : AnurInstallResult
}

/**
 * 已安装模块仓库。磁盘布局：
 * ```
 * <dir>/index.json              装机记录（原子写）
 * <dir>/modules/<sha256>.anur    包本体，原样落盘
 * <dir>/kv/<摘要>.json           各模块的 anur.store
 * <dir>/reverts.json             未到期的回滚票据（进程被杀后仍能恢复）
 * ```
 *
 * 每次打开模块都重算整包摘要与记录比对：落盘之后被改过的包不会被运行。
 */
class AnurModuleStore(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {

    @Serializable
    private data class Index(val format: Int = FORMAT, val modules: List<AnurModuleRecord> = emptyList())

    @Serializable
    private data class TicketFile(val tickets: List<AnurRevertTicket>)

    sealed interface OpenResult {
        data class Open(val module: AnurStoredModule) : OpenResult

        /** 包没变但这个版本的主机读不了（或包损坏）：带人话原因。 */
        data class Broken(val reason: String) : OpenResult

        data object Missing : OpenResult
    }

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val indexFile = File(dir, "index.json")
    private val modulesDir = File(dir, "modules")
    private val kvDir = File(dir, "kv")
    private val revertsFile = File(dir, "reverts.json")
    private val records = ArrayList<AnurModuleRecord>()

    /** 索引损坏时的人话原因（UI 可提示）；正常情况为 null。 */
    var indexProblem: String? = null
        private set

    init {
        modulesDir.mkdirs()
        kvDir.mkdirs()
        // 索引读不出来（首次启动 / 太大）就从空库开始
        AnurFiles.readText(indexFile, MAX_INDEX_BYTES)?.let { text ->
            runCatching { json.decodeFromString(Index.serializer(), text) }.onSuccess { loaded ->
                records.addAll(loaded.modules.filter { AnurSpec.ID_PATTERN.matches(it.id) })
            }.onFailure {
                // 索引坏了：把坏文件挪开留证据，从空库开始；包文件还在 modules/ 里，没有删
                indexFile.renameTo(File(dir, "index.json.broken"))
                indexProblem = "模块索引损坏，已重新建立（旧索引保留为 index.json.broken）"
            }
        }
    }

    fun records(): List<AnurModuleRecord> = synchronized(lock) { records.toList() }

    fun record(id: String): AnurModuleRecord? = synchronized(lock) { records.firstOrNull { it.id == id } }

    fun has(id: String): Boolean = synchronized(lock) { records.any { it.id == id } }

    /**
     * 安装（或同 id 升级）。校验顺序：包结构 → 清单 → 信任裁决 → 落盘。
     *
     * @param l1Consented 用户在安装对话里同意的 L1 标签
     */
    fun install(
        bytes: ByteArray,
        pins: AnurPinTable,
        l1Consented: Set<String> = emptySet(),
        registry: AnurCapabilityLookup = AnurCapabilities,
    ): AnurInstallResult = synchronized(lock) {
        val loaded = AnurPackageLoader.load(bytes, pins)
        if (loaded !is AnurLoadResult.Ready) {
            val rejected = loaded as AnurLoadResult.Rejected
            return@synchronized AnurInstallResult.Rejected(rejected.error, rejected.detail, rejected.issues.map(AnurIssue::toString))
        }
        val pkg = loaded.pkg
        val m = pkg.manifest
        val old = records.firstOrNull { it.id == m.id }
        // 升级时保留的同意只对「新版本仍然声明的 L1 标签」有效；新加的 L1 必须重新征得同意
        val l1InNew = m.capabilities.filter { registry.find(it)?.risk == AnurRisk.L1 }.toSet()
        val agreed = (l1Consented + old?.l1Consented.orEmpty()).filter { it in l1InNew }.distinct().sorted()
        // 用户停用过（或崩溃隔离停用）的模块，升级不替他重新启用
        val status = when {
            old == null -> AnurModuleStatus()
            old.status.moduleState == AnurModuleState.DISABLED ->
                AnurModuleStatus(state = AnurModuleState.DISABLED.name, enabled = false)
            !old.status.enabled -> AnurModuleStatus(enabled = false)
            else -> AnurModuleStatus()
        }
        val record = AnurModuleRecord(
            id = m.id,
            version = m.version,
            name = m.name,
            kind = m.kind,
            sha256Hex = pkg.sha256Hex,
            builtin = loaded.trust is AnurTrust.Builtin,
            authorName = m.author.name,
            authorKey = m.author.key,
            sizeBytes = pkg.sizeBytes,
            installedAtMs = clock(),
            l1Consented = agreed,
            faceParams = old?.faceParams.orEmpty(),
            triggers = m.triggers,
            selftest = null,
            status = status,
        )
        val warnings = loaded.warnings.map(AnurIssue::toString)
        try {
            // 每次安装都重写：落盘的内容必须和这次校验过的字节逐位相同
            AnurFiles.atomicWrite(File(modulesDir, record.sha256Hex + "." + AnurSpec.EXTENSION), pkg.raw)
            old?.let {
                if (it.sha256Hex != record.sha256Hex) File(modulesDir, it.sha256Hex + "." + AnurSpec.EXTENSION).delete()
            }
            records.removeAll { it.id == record.id }
            records.add(record)
            saveIndex()
            AnurInstallResult.Installed(record, replaced = old != null, warnings)
        } catch (e: IOException) {
            AnurInstallResult.Failed("写入失败：${e.message ?: e::class.simpleName}")
        }
    }

    /** 打开模块：读包 → 比对摘要 → 解析。任何一步不符都不返回模块。 */
    fun open(id: String): OpenResult = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return OpenResult.Missing
        val file = File(modulesDir, record.sha256Hex + "." + AnurSpec.EXTENSION)
        val bytes = AnurFiles.readBytes(file, AnurSpec.MAX_PACKAGE_BYTES) ?: return OpenResult.Broken("安装包文件丢失或大小不对（${file.name}）")
        if (AnurHashes.sha256Hex(bytes) != record.sha256Hex) return OpenResult.Broken("安装包与安装时不一致，可能被改过 —— 请重新安装")
        val pkg = when (val read = AnurPackageReader.read(bytes)) {
            is AnurReadResult.Read -> read.pkg
            is AnurReadResult.Rejected -> return OpenResult.Broken("安装包无法解析：${read.detail}")
        }
        if (pkg.manifest.version != record.version || pkg.manifest.id != record.id) {
            return OpenResult.Broken("安装包与装机记录不匹配，请重新安装")
        }
        OpenResult.Open(AnurStoredModule(record, pkg))
    }

    /** 导出安装包原文（分享 / 备份）。 */
    fun packageBytes(id: String): ByteArray? = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return null
        AnurFiles.readBytes(File(modulesDir, record.sha256Hex + "." + AnurSpec.EXTENSION), AnurSpec.MAX_PACKAGE_BYTES)
    }

    fun remove(id: String): Boolean = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return false
        records.removeAll { it.id == id }
        File(modulesDir, record.sha256Hex + "." + AnurSpec.EXTENSION).delete()
        AnurKv.delete(kvDir, id)
        saveIndex()
        true
    }

    fun update(id: String, change: (AnurModuleRecord) -> AnurModuleRecord): AnurModuleRecord? = synchronized(lock) {
        val index = records.indexOfFirst { it.id == id }
        if (index < 0) return null
        val next = change(records[index])
        records[index] = next
        saveIndex()
        next
    }

    fun setStatus(id: String, status: AnurModuleStatus): AnurModuleRecord? = update(id) { it.copy(status = status) }

    fun setFaceParams(id: String, faceId: String, params: Map<String, String>): AnurModuleRecord? =
        update(id) { it.copy(faceParams = it.faceParams + (faceId to params)) }

    fun setSelftest(id: String, report: AnurSelftestReport): AnurModuleRecord? =
        update(id) { it.copy(selftest = AnurSelftestRecord.from(report)) }

    fun setL1Consented(id: String, tags: Collection<String>): AnurModuleRecord? =
        update(id) { it.copy(l1Consented = tags.distinct().sorted()) }

    /** 这个模块的存储目录（给 [AnurKv] 用）。瞬态模块不应该拿到它。 */
    fun kvDirectory(): File = kvDir

    fun saveReverts(tickets: List<AnurRevertTicket>): Boolean = try {
        AnurFiles.atomicWrite(revertsFile, json.encodeToString(TicketFile(tickets)).toByteArray(Charsets.UTF_8))
        true
    } catch (_: IOException) {
        false
    }

    fun loadReverts(): List<AnurRevertTicket> {
        val text = AnurFiles.readText(revertsFile, MAX_TICKETS_BYTES) ?: return emptyList()
        return runCatching { json.decodeFromString(TicketFile.serializer(), text).tickets }.getOrDefault(emptyList())
    }

    fun bytesOnDisk(): Long = synchronized(lock) {
        modulesDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun saveIndex() {
        AnurFiles.atomicWrite(indexFile, json.encodeToString(Index(modules = records.toList())).toByteArray(Charsets.UTF_8))
    }

    companion object {
        private const val FORMAT = 1
        private const val MAX_INDEX_BYTES = 2L * 1024 * 1024
        private const val MAX_TICKETS_BYTES = 512L * 1024
    }
}
