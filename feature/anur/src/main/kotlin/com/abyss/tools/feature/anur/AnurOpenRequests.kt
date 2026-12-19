package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurCardFile
import com.abyss.tools.core.anur.AnurCardFileResult
import com.abyss.tools.core.anur.AnurCardFiles
import com.abyss.tools.core.anur.AnurLinkResult
import com.abyss.tools.core.anur.AnurLinks
import com.abyss.tools.core.anur.AnurManifest
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurPackageReader
import com.abyss.tools.core.anur.AnurReadResult
import com.abyss.tools.core.anur.AnurSpec
import com.abyss.tools.core.common.SemVer

/** 外部打开请求的来源：anur:// 分享链接，或 .anurcard 卡带文件。 */
enum class AnurOpenSource {
    /** `anur://s?m=<id>&p=key:val[&f=<face>]`：模块 id + 参数快照。 */
    DEEP_LINK,

    /** `.anurcard` JSON：模块 + 一次具体的玩法状态，可锁版本。 */
    CARD_FILE,
}

/**
 * 一次外部打开请求（anur:// 深链 / .anurcard 卡带）。只说明「开哪个模块的哪个
 * 入口、带哪些参数」—— 没有代码、没有下载地址，装没装、参数合不合法都由宿主
 * 在 [AnurOpenRequests.resolve] 里对照装机记录裁决。
 */
data class AnurOpenRequest(
    val moduleId: String,
    val faceId: String?,
    val params: Map<String, String>,
    /** 卡带可选的版本锁（语义化版本原文）；深链没有。 */
    val versionLock: String?,
    /** 卡带的显示名与备注（进页时提示用）；深链没有。 */
    val cardName: String?,
    val note: String?,
    val source: AnurOpenSource,
)

sealed interface AnurOpenParse {
    data class Ok(val request: AnurOpenRequest) : AnurOpenParse

    data class Bad(val reason: String) : AnurOpenParse
}

/** 对照装机记录的裁决结果。 */
sealed interface AnurOpenResolution {
    /** 已安装、已启用、入口存在：参数已按清单 schema 清洗（链接是别人发的，不能信）。 */
    data class Ready(val faceId: String, val params: Map<String, String>) : AnurOpenResolution

    data class Missing(val moduleId: String) : AnurOpenResolution

    data class Disabled(val name: String) : AnurOpenResolution

    data class VersionMismatch(val moduleId: String, val want: String, val have: String) : AnurOpenResolution

    data class NoFace(val moduleId: String, val faceId: String) : AnurOpenResolution
}

/** 裁决结果的人话提示（主壳 Toast 用）。 */
fun AnurOpenResolution.userMessage(): String = when (this) {
    is AnurOpenResolution.Ready -> "可以打开"
    is AnurOpenResolution.Missing -> "还没有安装模块「$moduleId」，请先在模块库里安装"
    is AnurOpenResolution.Disabled -> "「$name」已停用，请先在模块库里启用"
    is AnurOpenResolution.VersionMismatch -> "卡带要求版本 $want，已安装的是 $have"
    is AnurOpenResolution.NoFace -> "模块「$moduleId」没有「$faceId」这个入口"
}

/** 文件管理器「打开方式」送来的安装包：包字节 + 确认页要显示的清单摘要。 */
class AnurInstallRequest(
    val bytes: ByteArray,
    val moduleId: String,
    val name: String,
    val version: String,
    val author: String,
    val capabilities: List<String>,
)

sealed interface AnurInstallParse {
    data class Ok(val request: AnurInstallRequest) : AnurInstallParse

    data class Bad(val reason: String) : AnurInstallParse
}

/**
 * 外部打开请求的解析与裁决（纯 JVM，不碰平台 URI 实现）。平台 URI 的解析各家
 * 有出入，所以这里只接收字符串：Activity 读到 intent.data 之后转成字符串再交
 * 进来；卡带文件先按 16 KiB 截断读取，再解析。
 */
object AnurOpenRequests {

    /** 卡带文件的大小上限（与 core 的 AnurCardFiles.parse 一致）。 */
    const val MAX_CARD_BYTES: Int = 16 * 1024

    fun fromLink(raw: String): AnurOpenParse = when (val result = AnurLinks.parse(raw)) {
        is AnurLinkResult.Parsed -> AnurOpenParse.Ok(
            AnurOpenRequest(
                moduleId = result.link.moduleId,
                faceId = result.link.faceId,
                params = result.link.params,
                versionLock = null,
                cardName = null,
                note = null,
                source = AnurOpenSource.DEEP_LINK,
            ),
        )
        is AnurLinkResult.Invalid -> AnurOpenParse.Bad(result.reason)
    }

    fun fromCard(text: String): AnurOpenParse {
        if (text.toByteArray(Charsets.UTF_8).size > MAX_CARD_BYTES) return AnurOpenParse.Bad("卡带文件超过 16 KiB")
        return when (val result = AnurCardFiles.parse(text)) {
            is AnurCardFileResult.Parsed -> AnurOpenParse.Ok(requestOf(result.card))
            is AnurCardFileResult.Invalid -> AnurOpenParse.Bad(result.reason)
        }
    }

    fun requestOf(card: AnurCardFile): AnurOpenRequest = AnurOpenRequest(
        moduleId = card.module,
        faceId = card.face,
        params = card.params,
        versionLock = card.version,
        cardName = card.name,
        note = card.note,
        source = AnurOpenSource.CARD_FILE,
    )

    /**
     * 文件管理器「打开方式」送来的 `.anur` 安装包。这里只做结构读取（体积 → ZIP →
     * 清单），取出确认页要显示的名字、版本、作者与申请的能力；这个包能不能信、
     * 装不装，由模块库页的安装流程照常裁决（固定表或作者签名，L1 逐个同意）。
     */
    fun fromPackage(bytes: ByteArray): AnurInstallParse {
        if (bytes.size > AnurSpec.MAX_PACKAGE_BYTES) return AnurInstallParse.Bad("模块包超过 8 MiB 上限")
        return when (val read = AnurPackageReader.read(bytes)) {
            is AnurReadResult.Rejected -> AnurInstallParse.Bad("这不是有效的 anurjs 模块包：${read.detail}")
            is AnurReadResult.Read -> {
                val manifest = read.pkg.manifest
                AnurInstallParse.Ok(
                    AnurInstallRequest(
                        bytes = bytes,
                        moduleId = manifest.id,
                        name = manifest.name,
                        version = manifest.version,
                        author = manifest.author.name,
                        capabilities = manifest.capabilities,
                    ),
                )
            }
        }
    }

    /**
     * 对照装机记录裁决。`described` 是仓库对模块的描述（未安装 / 包损坏时为 null）。
     * 入口省略时取模块的会话入口；参数只保留清单里声明过且取值合法的。
     */
    fun resolve(
        request: AnurOpenRequest,
        described: Pair<AnurModuleRecord, AnurManifest>?,
    ): AnurOpenResolution {
        if (described == null) return AnurOpenResolution.Missing(request.moduleId)
        val (record, manifest) = described
        if (!record.status.enabled) return AnurOpenResolution.Disabled(record.name)
        request.versionLock?.let { lock ->
            val want = SemVer.parse(lock) ?: return AnurOpenResolution.VersionMismatch(record.id, lock, record.version)
            val have = SemVer.parse(record.version) ?: return AnurOpenResolution.VersionMismatch(record.id, lock, record.version)
            if (want.compareTo(have) != 0) return AnurOpenResolution.VersionMismatch(record.id, lock, record.version)
        }
        val faceId = request.faceId ?: manifest.sessionFace()?.id ?: return AnurOpenResolution.NoFace(record.id, request.faceId ?: "")
        if (manifest.faceById(faceId) == null && manifest.sessionFace()?.id != faceId) {
            return AnurOpenResolution.NoFace(record.id, faceId)
        }
        return AnurOpenResolution.Ready(faceId, AnurLinks.sanitizeParams(manifest, request.params))
    }
}
