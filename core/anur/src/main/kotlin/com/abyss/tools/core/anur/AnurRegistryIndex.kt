package com.abyss.tools.core.anur

import com.abyss.tools.core.common.SemVer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 官方模块仓库的注册表索引（`anur-registry-v1`，DC-022 §9 · FEAT-048 §7）。
 *
 * 索引由 `abyss-tool/Abyss-Modules` 生成，经 `.minisig` detached 签名保护（N-SEC-001 同一把
 * 官方钥）；宿主在**验签之后**才把原文交给 [AnurRegistryParser]。字段与仓库侧
 * `tools/registry_common.py` 一一对应 —— 两份实现互为校验，改契约须两侧同步。
 */
@Serializable
data class AnurRegistryAuthor(val name: String, val key: String)

/** 资产描述：下载地址（只认 GitHub Release 路径）+ 整包 SHA-256 + 字节数。 */
@Serializable
data class AnurRegistryDownload(val url: String, val sha256: String, val sizeBytes: Long)

@Serializable
data class AnurRegistryEntry(
    val id: String,
    val name: String,
    val version: String,
    val kind: String,
    val category: String,
    val summary: String,
    val description: String? = null,
    val author: AnurRegistryAuthor,
    val capabilities: List<String>,
    /** 仓库侧按能力表推导的最高风险（L0 / L1 / L2；未知标签 L3）。宿主会重算核对。 */
    val risk: String,
    val minApp: String,
    val official: Boolean,
    val builtin: Boolean,
    val source: String,
    val homepage: String? = null,
    val download: AnurRegistryDownload,
    val publishedAt: String,
)

@Serializable
data class AnurRegistryIndex(
    val schema: String,
    val registryVersion: String,
    val generatedAt: String,
    val modules: List<AnurRegistryEntry>,
)

/** 被运行时策略拒收的条目（UI 可点名展示原因）。 */
data class RejectedAnurEntry(val id: String, val reason: String)

sealed interface AnurRegistryParseResult {
    /** 整份索引的结构合法；单条目的问题逐条进 [rejected]，不让一条坏条目拖垮整个仓库。 */
    data class Ok(val index: AnurRegistryIndex, val rejected: List<RejectedAnurEntry>) : AnurRegistryParseResult
    data class Invalid(val reason: String) : AnurRegistryParseResult
}

/**
 * 注册表解析：先做顶层键白名单，再解码；条目级问题（未知键 / 类型不符 / 重复 id）
 * 只拒收该条目。索引整体结构不对（schema 不符 / 顶层未知键 / modules 非数组）才整份拒绝 ——
 * 契约变更必须走 `registryVersion`，宿主不猜新字段的意思。
 */
object AnurRegistryParser {

    const val SCHEMA: String = "anur-registry-v1"

    /** 索引体积上限：当前索引 < 10 KB，256 KB 冗余 25×，防「超大索引撑爆内存」。 */
    const val MAX_INDEX_BYTES: Int = 256 * 1024

    /** 条目数上限（生态规模远低于此；超过即视为异常输入）。 */
    const val MAX_ENTRIES: Int = 512

    private val TOP_KEYS = setOf("schema", "registryVersion", "generatedAt", "modules")
    private val ENTRY_KEYS = setOf(
        "id", "name", "version", "kind", "category", "summary", "description", "author", "capabilities",
        "risk", "minApp", "official", "builtin", "source", "homepage", "download", "publishedAt",
    )
    private val AUTHOR_KEYS = setOf("name", "key")
    private val DOWNLOAD_KEYS = setOf("url", "sha256", "sizeBytes")

    private val DECODER = Json { ignoreUnknownKeys = false; isLenient = false }

    fun parse(bytes: ByteArray): AnurRegistryParseResult {
        if (bytes.isEmpty()) return invalid("注册表索引为空")
        if (bytes.size > MAX_INDEX_BYTES) return invalid("注册表索引超过 ${MAX_INDEX_BYTES / 1024} KB")
        val text = bytes.decodeToString()
        if ('\u0000' in text) return invalid("注册表索引含 NUL 字符")
        val root = try {
            Json.parseToJsonElement(text)
        } catch (_: Exception) {
            return invalid("注册表索引不是合法 JSON")
        }
        if (root !is JsonObject) return invalid("注册表索引顶层必须是对象")
        val unknown = root.keys - TOP_KEYS
        if (unknown.isNotEmpty()) return invalid("注册表索引含未知顶层键：${unknown.sorted()}")

        val schema = (root["schema"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (schema != SCHEMA) return invalid("注册表 schema 应为 $SCHEMA（当前 $schema）")
        val modules = root["modules"] as? JsonArray ?: return invalid("注册表 modules 必须是数组")
        if (modules.size > MAX_ENTRIES) return invalid("注册表条目超过 $MAX_ENTRIES 条")

        val entries = mutableListOf<AnurRegistryEntry>()
        val rejected = mutableListOf<RejectedAnurEntry>()
        val seen = HashSet<String>()
        for (element in modules) {
            val obj = element as? JsonObject ?: run {
                rejected += RejectedAnurEntry("<非对象>", "条目必须是对象")
                continue
            }
            val id = (obj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "<无 id>"
            val unknownKeys = obj.keys - ENTRY_KEYS
            if (unknownKeys.isNotEmpty()) {
                rejected += RejectedAnurEntry(id, "含未知键 ${unknownKeys.sorted()}")
                continue
            }
            val authorBad = (obj["author"] as? JsonObject)?.let { (it.keys - AUTHOR_KEYS).isNotEmpty() } ?: true
            val downloadBad = (obj["download"] as? JsonObject)?.let { (it.keys - DOWNLOAD_KEYS).isNotEmpty() } ?: true
            if (authorBad || downloadBad) {
                rejected += RejectedAnurEntry(id, "author / download 键集不符")
                continue
            }
            val entry = try {
                DECODER.decodeFromJsonElement(AnurRegistryEntry.serializer(), obj)
            } catch (_: Exception) {
                rejected += RejectedAnurEntry(id, "字段类型不符 $SCHEMA")
                continue
            }
            if (!seen.add(entry.id)) {
                rejected += RejectedAnurEntry(entry.id, "重复登记")
                continue
            }
            entries += entry
        }
        val index = AnurRegistryIndex(
            schema = schema,
            registryVersion = (root["registryVersion"] as? JsonPrimitive)?.content.orEmpty(),
            generatedAt = (root["generatedAt"] as? JsonPrimitive)?.content.orEmpty(),
            modules = entries,
        )
        return AnurRegistryParseResult.Ok(index, rejected)
    }

    private fun invalid(reason: String) = AnurRegistryParseResult.Invalid(reason)
}

/**
 * 注册表条目的运行时白名单（fail-closed；与仓库侧 `registry_common.validate_entry` 同构）。
 *
 * 仓库自己的 CI 已经校验过一遍，但那是「入库时」的事实；这里是「拉到之后」的复核 ——
 * 索引被篡改、仓库与宿主版本错位、能力表演进后的老索引，都在这一关被剔除：
 * 不合规条目整条拒收（不展示、不可装），绝不「拉到什么用什么」。
 */
object AnurRegistryPolicy {

    val CATEGORIES: Set<String> = setOf(
        "system", "performance", "battery", "network", "media", "automation", "data", "dev", "toy", "game",
    )

    private val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")
    private val DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val HTTPS_PATTERN = Regex("^https://[^\\s\"'<>\\\\\\x00-\\x1f]{1,300}$")

    /** 资产只认 GitHub Release 路径：`https://github.com/<owner>/<repo>/releases/download/<tag>/<file>.anur`。 */
    private val ASSET_HOSTS = setOf("github.com")
    private val ASSET_PATH = Regex(
        "^/[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9_.-]+/releases/download/[A-Za-z0-9_.+-]+/[A-Za-z0-9_.+-]+\\.anur$",
    )

    private val RISK_RANK = mapOf("L0" to 0, "L1" to 1, "L2" to 2, "L3" to 3)

    /** 官方命名空间：`abyss.*` 只允许官方条目，官方条目必须用它。 */
    private const val OFFICIAL_PREFIX = "abyss."

    /** 条目校验：null = 合规；否则为人话拒收理由。[hostVersion] 为 null 时不做版本门槛判断。 */
    fun validate(entry: AnurRegistryEntry, hostVersion: String?): String? {
        val id = entry.id
        if (!AnurSpec.ID_PATTERN.matches(id) || id.startsWith('.') || id.endsWith('.') || ".." in id) {
            return "id 形态非法"
        }
        if (entry.name.isBlank() || entry.name.length > 40 || entry.name.any { it.isISOControl() }) {
            return "名称长度须为 1~40"
        }
        if (SemVer.parse(entry.version) == null) return "版本号不是语义化版本"
        if (entry.kind !in AnurSpec.KINDS) return "kind 不合法"
        if (entry.category !in CATEGORIES) return "分类不在白名单"
        if (entry.summary.isBlank() || entry.summary.length > 120 || entry.summary.any { it.isISOControl() }) {
            return "简介长度须为 1~120"
        }
        if (entry.author.name.isBlank() || entry.author.name.length > 40) return "作者名不合法"
        if (!AnurSpec.AUTHOR_KEY_PATTERN.matches(entry.author.key)) return "作者公钥形态非法"

        // 能力：唯一权限来源，不允许 "*"，不允许宿主不认识的标签
        if ("*" in entry.capabilities) return "能力清单含 \"*\""
        if (entry.capabilities.toSet().size != entry.capabilities.size) return "能力清单有重复标签"
        val unknownTag = entry.capabilities.firstOrNull { !AnurCapabilities.knows(it) }
            ?: entry.capabilities.firstOrNull { !AnurSpec.TAG_PATTERN.matches(it) || it.length > 32 }
        if (unknownTag != null) return "能力「$unknownTag」宿主不认识"
        // 风险等级由宿主按自己的能力表重算：仓库报低了就不认
        val hostRisk = highestRisk(entry.capabilities)
        if (RISK_RANK[entry.risk] != RISK_RANK[hostRisk]) return "风险等级与宿主能力表不符"

        val minApp = SemVer.parse(entry.minApp) ?: return "minApp 不是语义化版本"
        if (hostVersion != null) {
            val host = SemVer.parse(hostVersion) ?: return "宿主版本号无法解析"
            if (host.compareTo(minApp) < 0) return "需要宿主 ≥ ${entry.minApp}"
        }
        if (entry.builtin && !entry.official) return "builtin 只允许官方条目"
        if (id.startsWith(OFFICIAL_PREFIX) != entry.official) {
            return if (entry.official) "官方条目 id 必须以 abyss. 开头" else "abyss.* 命名空间只允许官方条目"
        }

        assetProblem(entry.download)?.let { return it }
        if (!HTTPS_PATTERN.matches(entry.source)) return "源码地址必须是 https"
        if (entry.homepage != null && !HTTPS_PATTERN.matches(entry.homepage)) return "主页地址必须是 https"
        if (!DATE_PATTERN.matches(entry.publishedAt)) return "发布日期格式不对"
        return null
    }

    /** 仓库下发的风险标签必须等于宿主按能力表推出的最高风险。 */
    fun highestRisk(capabilities: List<String>): String {
        var best = 0
        for (tag in capabilities) {
            val rank = when (AnurCapabilities.risk(tag)) {
                AnurRisk.L0 -> 0
                AnurRisk.L1 -> 1
                AnurRisk.L2 -> 2
                else -> 3
            }
            if (rank > best) best = rank
        }
        return "L$best"
    }

    /** 已装版本可否升级到候选版本：候选更高才可；任一版本号读不懂一律不动（不替用户降级 / 盲升）。 */
    fun isUpdate(installedVersion: String?, candidateVersion: String): Boolean {
        val installed = installedVersion?.let(SemVer::parse) ?: return false
        val candidate = SemVer.parse(candidateVersion) ?: return false
        return candidate.compareTo(installed) > 0
    }

    /**
     * 下载到的包与登记条目是否一致 —— 仓库侧 CI 的 P3 / P4（`verify_package.py`）在宿主侧重做一遍。
     * 包经整包 SHA-256 绑定到条目、条目经签名索引下发，本来已经闭环；这里再多一道：
     * 即使仓库侧校验被绕过（资产替换 / 条目写错），「装的不是登记的那个」的包也进不了安装链。
     * 包内清单的 `id` / `version` / `author.key` 必须与条目逐字相等，清单声明的每项能力都必须
     * 出现在条目里（条目可以多登记，不能少登记）。null = 一致；否则为人话原因。
     */
    fun packageMismatch(manifest: AnurManifest, entry: AnurRegistryEntry): String? {
        if (manifest.id != entry.id) return "模块 id 不一致（包内 ${manifest.id}）"
        if (manifest.version != entry.version) return "版本不一致（包内 ${manifest.version}）"
        if (manifest.author.key != entry.author.key) return "作者公钥与登记不一致"
        val undeclared = manifest.capabilities.filter { it !in entry.capabilities }
        if (undeclared.isNotEmpty()) return "包声明了未登记的能力：${undeclared.joinToString("，")}"
        return null
    }

    private fun assetProblem(download: AnurRegistryDownload): String? {
        // URI 解析失败不是「可选能力探测」而是坏输入：这里不吞没 —— 解析不出即返回拒收理由（fail-closed），
        // 条目不会以任何形态进入可安装集合。
        val uri = runCatching { java.net.URI(download.url) }.getOrNull() ?: return "资产地址无法解析"
        if (!uri.scheme.equals("https", ignoreCase = true)) return "资产地址必须是 https"
        val host = uri.host?.lowercase()
        if (host == null || host !in ASSET_HOSTS) return "资产域不在白名单（$host）"
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return "资产地址不得带用户信息 / 查询串 / 片段"
        if (!ASSET_PATH.matches(uri.rawPath ?: "")) return "资产地址必须是 GitHub Release 的 .anur 路径"
        if (!SHA256_PATTERN.matches(download.sha256)) return "资产缺少合法 sha256"
        if (download.sizeBytes <= 0 || download.sizeBytes > AnurSpec.MAX_PACKAGE_BYTES) return "资产字节数超出 1~${AnurSpec.MAX_PACKAGE_BYTES}"
        return null
    }
}
