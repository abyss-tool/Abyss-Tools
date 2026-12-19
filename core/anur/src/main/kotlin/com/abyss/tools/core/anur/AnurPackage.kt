package com.abyss.tools.core.anur

import com.abyss.tools.core.common.crypto.Ed25519Verifier
import java.security.MessageDigest

/** 一条哈希清单记录（`<64 位十六进制>␠␠<路径>`，与 sha256sum 输出同格式）。 */
data class AnurHashEntry(val sha256Hex: String, val path: String)

/** 哈希清单解析结果：[entries] 顺序即文件内顺序；失败带人话原因。 */
sealed interface AnurHashListResult {
    data class Parsed(val entries: List<AnurHashEntry>) : AnurHashListResult
    data class Bad(val reason: String) : AnurHashListResult
}

/**
 * `META-INF/hashes.sha256`：除 META-INF 目录下的文件外，全部文件的摘要。规范只有一条 ——
 * 漏一个就是验签漏洞，所以「包内每个非 META-INF 文件都必须且只能出现一次」。
 */
object AnurHashes {
    private const val HEX = "0123456789abcdef"
    private val LINE = Regex("^([0-9a-f]{64})  (\\S+)$")

    fun parse(bytes: ByteArray): AnurHashListResult {
        if (bytes.size > AnurSpec.MAX_HASH_LIST_BYTES) return AnurHashListResult.Bad("哈希清单超过 ${AnurSpec.MAX_HASH_LIST_BYTES} 字节")
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            return AnurHashListResult.Bad("哈希清单不是合法 UTF-8")
        }
        if ('\r' in text) return AnurHashListResult.Bad("哈希清单必须用 LF 换行")
        if (text.isEmpty()) return AnurHashListResult.Bad("哈希清单为空")
        val lines = text.split('\n').dropLastWhile { it.isEmpty() }
        if (lines.size > AnurSpec.MAX_ENTRIES) return AnurHashListResult.Bad("哈希清单行数超过 ${AnurSpec.MAX_ENTRIES}")
        val entries = ArrayList<AnurHashEntry>(lines.size)
        lines.forEachIndexed { index, line ->
            val m = LINE.matchEntire(line)
                ?: return AnurHashListResult.Bad("第 ${index + 1} 行格式错误（应为「<sha256>␠␠<路径>」）")
            val path = m.groupValues[2]
            AnurPaths.check(path)?.let { return AnurHashListResult.Bad("第 ${index + 1} 行路径不合法：$it") }
            if (path.startsWith(AnurSpec.META_DIR)) {
                return AnurHashListResult.Bad("第 ${index + 1} 行把 META-INF 下的文件列进了哈希清单")
            }
            if (entries.any { it.path == path }) return AnurHashListResult.Bad("路径「$path」在哈希清单里出现多次")
            entries += AnurHashEntry(m.groupValues[1], path)
        }
        return AnurHashListResult.Parsed(entries)
    }

    fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    fun hex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        bytes.forEachIndexed { i, b ->
            val v = b.toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0xF]
        }
        return String(out)
    }

    fun sha256Hex(bytes: ByteArray): String = hex(sha256(bytes))

    /** 签名载荷：`manifest_bytes + 0x00 + hashes_bytes`（对原始字节做，不做 JSON 规范化）。 */
    fun signaturePayload(manifestBytes: ByteArray, hashesBytes: ByteArray): ByteArray {
        val payload = ByteArray(manifestBytes.size + 1 + hashesBytes.size)
        manifestBytes.copyInto(payload)
        payload[manifestBytes.size] = 0
        hashesBytes.copyInto(payload, manifestBytes.size + 1)
        return payload
    }
}

/**
 * 解析完成的模块包。`META-INF` 之外的全部文件都在 [files]（已通过长度 / CRC 检查）。
 * 清单有没有被改、文件有没有被换，由 [AnurPackageVerifier] 回答。
 */
class AnurPackage internal constructor(
    val manifest: AnurManifest,
    val manifestBytes: ByteArray,
    val files: Map<String, ByteArray>,
    val hashesRaw: ByteArray?,
    val signature: ByteArray?,
    /** 原始包字节：安装时原样落盘，固定哈希表也对它取摘要。 */
    val raw: ByteArray,
) {
    val id: String get() = manifest.id
    val sizeBytes: Int get() = raw.size

    /** 整包文件摘要（`sha256sum module.anur`），内置固定哈希表的键。 */
    val sha256Hex: String = AnurHashes.sha256Hex(raw)

    fun has(path: String): Boolean = files.containsKey(path)

    fun text(path: String): String? = files[path]?.toString(Charsets.UTF_8)
}

/** 逐条解析（不带信任判定）。 */
sealed interface AnurReadResult {
    data class Read(val pkg: AnurPackage) : AnurReadResult
    data class Rejected(val error: AnurPackageError, val detail: String) : AnurReadResult
}

/**
 * 包读取器：体积 → ZIP 结构 → 路径 / 条目类型 → 白名单 → 有界解压 → 清单。
 *
 * 每一步失败都带 [AnurPackageError] 与人话细节；任何一步都不做「尽力解析」。
 */
object AnurPackageReader {

    fun read(bytes: ByteArray): AnurReadResult = try {
        AnurReadResult.Read(readOrThrow(bytes))
    } catch (e: AnurPackageException) {
        AnurReadResult.Rejected(e.error, e.message ?: e.error.label)
    }

    fun readOrThrow(bytes: ByteArray): AnurPackage {
        if (bytes.isEmpty()) throw AnurPackageException(AnurPackageError.EMPTY, "文件为空")
        if (bytes.size > AnurSpec.MAX_PACKAGE_BYTES) {
            throw AnurPackageException(AnurPackageError.TOO_LARGE, "${bytes.size} 字节，上限 ${AnurSpec.MAX_PACKAGE_BYTES}")
        }
        val (entries, comment) = AnurZip.readCentralDirectory(bytes)
        if (comment != AnurSpec.ZIP_COMMENT) {
            throw AnurPackageException(AnurPackageError.NOT_ANUR, "ZIP 注释应为「${AnurSpec.ZIP_COMMENT}」，实际为「$comment」")
        }
        if (entries.size > AnurSpec.MAX_ENTRIES) {
            throw AnurPackageException(AnurPackageError.TOO_MANY_ENTRIES, "${entries.size} 个条目，上限 ${AnurSpec.MAX_ENTRIES}")
        }
        // manifest.json 必须是首条目且 STORED —— 让宿主不解压就能读清单，unzip -p 秒开
        val first = entries.first()
        if (first.name != AnurSpec.MANIFEST_ENTRY || first.method != AnurZip.METHOD_STORED) {
            throw AnurPackageException(AnurPackageError.NOT_ANUR, "manifest.json 必须是首条目且不压缩（STORED）")
        }

        val seen = HashMap<String, String>()
        var total = 0L
        val all = HashMap<String, ByteArray>()
        entries.forEach { entry ->
            AnurPaths.check(entry.name)?.let {
                throw AnurPackageException(AnurPackageError.BAD_PATH, "${entry.name}：$it")
            }
            if (!entry.isRegularFile) {
                throw AnurPackageException(AnurPackageError.UNSUPPORTED_ENTRY, "${entry.name} 不是常规文件（符号链接 / 目录 / 设备）")
            }
            seen[entry.name.lowercase()]?.let {
                throw AnurPackageException(AnurPackageError.DUPLICATE_ENTRY, "「$it」与「${entry.name}」重名")
            }
            seen[entry.name.lowercase()] = entry.name
            whitelistProblem(entry.name)?.let { reason ->
                throw AnurPackageException(AnurPackageError.UNEXPECTED_ENTRY, "$reason：${entry.name}")
            }
            total += entry.size
            if (total > AnurSpec.MAX_TOTAL_BYTES) {
                throw AnurPackageException(AnurPackageError.ENTRY_TOO_LARGE, "解压后总量超过 ${AnurSpec.MAX_TOTAL_BYTES} 字节")
            }
            val data = AnurZip.extract(bytes, entry, limitFor(entry.name))
            if (entry.compSize > 0 && data.size / entry.compSize > AnurSpec.MAX_COMPRESS_RATIO) {
                throw AnurPackageException(
                    AnurPackageError.ZIP_BOMB,
                    "${entry.name} 压缩比 ${data.size / entry.compSize} 超过 ${AnurSpec.MAX_COMPRESS_RATIO}",
                )
            }
            all[entry.name] = data
        }
        val manifestBytes = all.getValue(AnurSpec.MANIFEST_ENTRY)
        val manifest = when (val parsed = AnurManifestParser.parse(manifestBytes)) {
            is AnurManifestParseResult.Invalid -> throw AnurPackageException(
                AnurPackageError.BAD_MANIFEST,
                parsed.issues.joinToString("；"),
            )
            is AnurManifestParseResult.Ok -> parsed.manifest
        }
        val files = all.filterKeys { !it.startsWith(AnurSpec.META_DIR) }
        return AnurPackage(
            manifest = manifest,
            manifestBytes = manifestBytes,
            files = files,
            hashesRaw = all[AnurSpec.HASHES_ENTRY],
            signature = all[AnurSpec.SIG_ENTRY],
            raw = bytes,
        )
    }

    private fun limitFor(name: String): Long = when (name) {
        AnurSpec.MANIFEST_ENTRY -> AnurSpec.MAX_MANIFEST_BYTES.toLong()
        AnurSpec.HASHES_ENTRY -> AnurSpec.MAX_HASH_LIST_BYTES.toLong()
        AnurSpec.SIG_ENTRY -> 64L
        AnurSpec.ICON_ENTRY -> AnurSpec.MAX_ICON_BYTES.toLong()
        else -> AnurSpec.MAX_ENTRY_BYTES
    }

    /**
     * META-INF 只允许签名与哈希清单两个文件；包根只允许 manifest.json / icon.png / .js
     * 入口；其余文件只能落在 libs / actions / webui 三个目录里，且扩展名在白名单内。
     */
    private fun whitelistProblem(name: String): String? {
        if (name.startsWith(AnurSpec.META_DIR)) {
            return if (name == AnurSpec.SIG_ENTRY || name == AnurSpec.HASHES_ENTRY) null
            else "META-INF 内只允许 sig.ed25519 与 hashes.sha256"
        }
        val ext = AnurPaths.extensionOf(name)
        if (ext !in AnurSpec.ALLOWED_EXTENSIONS) return "不支持的文件类型「$ext」"
        val isTopFile = '/' !in name
        return when {
            isTopFile && name !in AnurSpec.ALLOWED_ROOT_FILES && ext != ".js" ->
                "包根只允许 manifest.json / icon.png 与 .js 入口"
            !isTopFile && name.substringBefore('/') !in AnurSpec.ALLOWED_ROOT_DIRS ->
                "不认识的顶层目录「${name.substringBefore('/')}」（允许 libs / actions / webui）"
            else -> null
        }
    }
}

/** 信任级别：固定哈希表命中的内置包，或作者签名有效的第三方包。二者都不等于「官方认证」。 */
sealed interface AnurTrust {
    val label: String
    val description: String

    /** 包字节与宿主固定表一致，随 APK 一起分发，由 APK 签名背书。 */
    data class Builtin(val sha256Hex: String) : AnurTrust {
        override val label: String get() = "内置 · 随应用发布"
        override val description: String get() = "包的 SHA-256 与宿主固定表一致（$sha256Hex），随 APK 一起分发"
    }

    /** 作者身份 = 签名公钥。签名有效只证明「确实是这位作者发的」，不代表官方认证。 */
    data class AuthorSigned(val authorName: String, val authorKey: String) : AnurTrust {
        override val label: String get() = "作者签名有效"
        override val description: String get() = "作者身份 = 签名公钥（${authorKey}）；有效签名不代表官方认证"
    }
}

/** 固定哈希表（内置包）：键是整包文件的 SHA-256。 */
fun interface AnurPinTable {
    fun isPinned(sha256Hex: String): Boolean

    companion object {
        val EMPTY: AnurPinTable = AnurPinTable { false }
    }
}

/** 验签结果：哈希清单、签名各自成立与否分开表达（UI 要分别显示 ✓ / ✗）。 */
data class AnurVerification(
    val hashesOk: Boolean,
    val hashDetail: String?,
    val hasSignature: Boolean,
    val signatureValid: Boolean,
) {
    /** 签名链完整：哈希清单覆盖全部文件且签名有效。 */
    val intact: Boolean get() = hashesOk && hasSignature && signatureValid
}

object AnurPackageVerifier {

    fun verify(pkg: AnurPackage): AnurVerification {
        val raw = pkg.hashesRaw
        val (hashesOk, hashDetail) = when (val parsed = if (raw == null) null else AnurHashes.parse(raw)) {
            null -> false to "缺少 hashes.sha256"
            is AnurHashListResult.Bad -> false to parsed.reason
            is AnurHashListResult.Parsed -> {
                val listed = parsed.entries.mapTo(HashSet()) { it.path }
                val missing = pkg.files.keys.count { it !in listed }
                val orphan = parsed.entries.firstOrNull { it.path !in pkg.files }
                val mismatch = parsed.entries.firstOrNull { e ->
                    pkg.files[e.path]?.let { AnurHashes.sha256Hex(it) } != e.sha256Hex
                }
                when {
                    missing > 0 -> false to "有 $missing 个文件没有列进哈希清单（漏一个就是验签漏洞）"
                    orphan != null -> false to "哈希清单列出了包里没有的文件：${orphan.path}"
                    mismatch != null -> false to "${mismatch.path} 的内容与哈希清单不符"
                    else -> true to null
                }
            }
        }
        val sig = pkg.signature
        val sigValid = sig != null && Ed25519Verifier.verifyBase64(
            pkg.manifest.authorKeyBase64(),
            java.util.Base64.getEncoder().encodeToString(sig),
            AnurHashes.signaturePayload(pkg.manifestBytes, pkg.hashesRaw ?: ByteArray(0)),
        ) && run {
            // verifyBase64 对「哈希清单缺失」的包无意义：载荷里没有清单，签名无约束力
            pkg.hashesRaw != null
        }
        return AnurVerification(hashesOk, hashDetail, sig != null, sigValid)
    }
}

sealed interface AnurTrustVerdict {
    data class Trusted(val trust: AnurTrust) : AnurTrustVerdict
    data class Refused(val error: AnurPackageError, val detail: String) : AnurTrustVerdict
}

/**
 * 信任裁决：
 *  1. 整包 SHA-256 命中固定表 → 内置包（APK 签名背书；签名文件只作展示）；
 *  2. 否则哈希清单必须完整且作者签名有效 → 作者签名包；
 *  3. 其余一律拒绝。没有「仅本地使用」的免签例外。
 */
object AnurTrustPolicy {

    fun decide(pkg: AnurPackage, verification: AnurVerification, pins: AnurPinTable): AnurTrustVerdict = when {
        pins.isPinned(pkg.sha256Hex) -> AnurTrustVerdict.Trusted(AnurTrust.Builtin(pkg.sha256Hex))
        !verification.hashesOk ->
            AnurTrustVerdict.Refused(AnurPackageError.HASH_MISMATCH, verification.hashDetail ?: "哈希清单不完整")
        !verification.hasSignature ->
            AnurTrustVerdict.Refused(AnurPackageError.BAD_SIGNATURE, "包里没有 META-INF/sig.ed25519 —— 不支持免签模块")
        !verification.signatureValid ->
            AnurTrustVerdict.Refused(AnurPackageError.BAD_SIGNATURE, "签名与清单 / 哈希清单不符，包可能被改过")
        else -> AnurTrustVerdict.Trusted(AnurTrust.AuthorSigned(pkg.manifest.author.name, pkg.manifest.author.key))
    }
}

/** 安装用的完整加载：读取 → 清单引用校验 → 信任裁决。 */
sealed interface AnurLoadResult {
    data class Ready(
        val pkg: AnurPackage,
        val trust: AnurTrust,
        val verification: AnurVerification,
        val warnings: List<AnurIssue>,
    ) : AnurLoadResult

    data class Rejected(val error: AnurPackageError, val detail: String, val issues: List<AnurIssue> = emptyList()) : AnurLoadResult
}

object AnurPackageLoader {

    private val ICON_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** PNG 魔数 + IEND 结尾：声明成 PNG 的文件必须首尾都是 PNG。 */
    private fun isPng(data: ByteArray): Boolean =
        data.size >= 12 && data.copyOfRange(0, 8).contentEquals(ICON_MAGIC) &&
            data.copyOfRange(data.size - 8, data.size).contentEquals(byteArrayOf(0x49, 0x45, 0x4E, 0x44.toByte(), 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()))


    fun load(bytes: ByteArray, pins: AnurPinTable): AnurLoadResult {
        val pkg = when (val read = AnurPackageReader.read(bytes)) {
            is AnurReadResult.Rejected -> return AnurLoadResult.Rejected(read.error, read.detail)
            is AnurReadResult.Read -> read.pkg
        }
        val problems = AnurManifestValidator.structure(pkg.manifest) +
            AnurManifestValidator.references(pkg.manifest, pkg::has, AnurCapabilities)
        val errors = problems.filter { it.isError }
        if (errors.isNotEmpty()) return AnurLoadResult.Rejected(AnurPackageError.BAD_MANIFEST, "清单校验未通过", errors)
        // 图标是唯一会被宿主解码的图片：先验魔数，别把解码器的攻击面交给包
        val icon = pkg.files[AnurSpec.ICON_ENTRY]
        if (icon != null && !isPng(icon)) {
            return AnurLoadResult.Rejected(AnurPackageError.CORRUPT_ENTRY, "${AnurSpec.ICON_ENTRY} 不是 PNG 图片")
        }
        pkg.manifest.ui.icon?.let { path ->
            pkg.files[path]?.let { data ->
                if (data.sliceArray(0 until minOf(8, data.size)).contentEquals(ICON_MAGIC) && !isPng(data)) {
                    return AnurLoadResult.Rejected(AnurPackageError.CORRUPT_ENTRY, "$path 不是完整的 PNG 图片")
                }
            }
        }
        val verification = AnurPackageVerifier.verify(pkg)
        return when (val verdict = AnurTrustPolicy.decide(pkg, verification, pins)) {
            is AnurTrustVerdict.Refused -> AnurLoadResult.Rejected(verdict.error, verdict.detail)
            is AnurTrustVerdict.Trusted ->
                AnurLoadResult.Ready(pkg, verdict.trust, verification, problems.filter { !it.isError })
        }
    }
}
