package com.abyss.tools.core.anur

import com.abyss.tools.core.common.SemVer
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

/**
 * 分享链接：`anur://s?m=<模块 id>&p=key:val,key:val[&f=<入口 id>]`。
 *
 * 「一行文字就是一张卡带」：模块 id + 参数快照，装的时候直接配好。链接里只有
 * id 和参数 —— 没有下载地址，没有代码；装不装、从哪装由宿主决定。
 */
data class AnurDeepLink(
    val moduleId: String,
    val params: Map<String, String>,
    val faceId: String? = null,
) {
    fun encode(): String = AnurLinks.build(moduleId, params, faceId)
}

sealed interface AnurLinkResult {
    data class Parsed(val link: AnurDeepLink) : AnurLinkResult

    data class Invalid(val reason: String) : AnurLinkResult
}

object AnurLinks {

    private const val SCHEME = "anur://"
    private const val HOST = "s"
    const val MAX_PARAMS = 12
    private const val MAX_LENGTH = 2048
    private val KEY = Regex("^[a-z][a-z0-9_]{0,31}$")

    /** 解析分享链接。纯字符串解析，不依赖平台 URI 实现（各家的 URI 解析有出入）。 */
    fun parse(raw: String): AnurLinkResult {
        val text = raw.trim()
        if (text.length > MAX_LENGTH) return AnurLinkResult.Invalid("链接过长")
        if (!text.startsWith(SCHEME, ignoreCase = true)) return AnurLinkResult.Invalid("不是 anur:// 链接")
        val rest = text.substring(SCHEME.length)
        val queryAt = rest.indexOf('?')
        val host = if (queryAt < 0) rest else rest.substring(0, queryAt)
        if (host != HOST) return AnurLinkResult.Invalid("链接的主机名应为「s」（anur://s?m=…）")
        if (queryAt < 0) return AnurLinkResult.Invalid("链接里没有模块 id（m=…）")

        val query = LinkedHashMap<String, String>()
        for (pair in rest.substring(queryAt + 1).split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq <= 0) return AnurLinkResult.Invalid("查询参数「$pair」格式不对")
            val key = pair.substring(0, eq)
            val value = decode(pair.substring(eq + 1)) ?: return AnurLinkResult.Invalid("参数「$key」不是合法的百分号编码")
            if (query.put(key, value) != null) return AnurLinkResult.Invalid("参数「$key」出现了多次")
        }

        val moduleId = query["m"] ?: return AnurLinkResult.Invalid("链接里没有模块 id（m=…）")
        if (!AnurSpec.ID_PATTERN.matches(moduleId) || moduleId.startsWith('.') || moduleId.endsWith('.') || ".." in moduleId) {
            return AnurLinkResult.Invalid("模块 id「$moduleId」不合法")
        }
        val params = LinkedHashMap<String, String>()
        query["p"]?.takeIf { it.isNotEmpty() }?.let { rawParams ->
            val items = rawParams.split(',')
            if (items.size > MAX_PARAMS) return AnurLinkResult.Invalid("参数最多 $MAX_PARAMS 个")
            for (item in items) {
                val colon = item.indexOf(':')
                if (colon <= 0) return AnurLinkResult.Invalid("参数「$item」应写成 key:val")
                val key = item.substring(0, colon)
                val value = item.substring(colon + 1)
                if (!KEY.matches(key)) return AnurLinkResult.Invalid("参数名「$key」不合法")
                if (value.length > 64) return AnurLinkResult.Invalid("参数「$key」的值过长")
                if (value.any { it.isISOControl() }) return AnurLinkResult.Invalid("参数「$key」的值含控制字符")
                if (params.put(key, value) != null) return AnurLinkResult.Invalid("参数「$key」出现了多次")
            }
        }
        val face = query["f"]?.takeIf { it.isNotEmpty() }
        face?.let { if (!AnurSpec.FACE_ID_PATTERN.matches(it)) return AnurLinkResult.Invalid("入口 id「$it」不合法") }
        return AnurLinkResult.Parsed(AnurDeepLink(moduleId, params, face))
    }

    fun build(moduleId: String, params: Map<String, String>, faceId: String? = null): String {
        val p = params.entries.joinToString(",") { (k, v) -> "$k:$v" }
        return buildString {
            append(SCHEME).append(HOST).append("?m=").append(moduleId)
            if (p.isNotEmpty()) append("&p=").append(URLEncoder.encode(p, "UTF-8"))
            faceId?.let { append("&f=").append(it) }
        }
    }

    /** 链接里的参数先用清单 schema 过一遍：不合法的丢弃（链接是别人发的，不能信）。 */
    fun sanitizeParams(manifest: AnurManifest, raw: Map<String, String>): Map<String, String> =
        raw.mapNotNull { (k, v) -> manifest.params[k]?.coerce(JsonPrimitive(v))?.let { k to it } }.toMap()

    private fun decode(text: String): String? = try {
        URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        null
    }
}

/**
 * 分享卡带（`.anurcard`）：模块 + 一次具体的玩法状态。模块 id 指向已安装或可获取的
 * 模块，`version` 可选地锁死版本；`params` 是呈现文本。
 */
@Serializable
data class AnurCardFile(
    val spec: Int = AnurSpec.SPEC,
    val module: String,
    val version: String? = null,
    val name: String? = null,
    val face: String? = null,
    val params: Map<String, String> = emptyMap(),
    val note: String? = null,
)

sealed interface AnurCardFileResult {
    data class Parsed(val card: AnurCardFile) : AnurCardFileResult

    data class Invalid(val reason: String) : AnurCardFileResult
}

object AnurCardFiles {

    private val JSON = Json { ignoreUnknownKeys = true; isLenient = false; prettyPrint = true }
    private const val MAX_BYTES = 16 * 1024
    private const val MAX_TEXT = 200

    fun parse(text: String): AnurCardFileResult {
        if (text.length > MAX_BYTES) return AnurCardFileResult.Invalid("卡带文件超过 16 KiB")
        val card = try {
            JSON.decodeFromString(AnurCardFile.serializer(), text)
        } catch (e: Exception) {
            return AnurCardFileResult.Invalid("不是合法的 .anurcard：${e.message?.take(120) ?: e::class.simpleName}")
        }
        if (card.spec != AnurSpec.SPEC) return AnurCardFileResult.Invalid("卡带 spec = ${card.spec}，宿主只支持 ${AnurSpec.SPEC}")
        val id = card.module
        if (!AnurSpec.ID_PATTERN.matches(id) || id.startsWith('.') || id.endsWith('.') || ".." in id) {
            return AnurCardFileResult.Invalid("模块 id「$id」不合法")
        }
        card.version?.let { if (SemVer.parse(it) == null) return AnurCardFileResult.Invalid("版本「$it」不是语义化版本") }
        if ((card.name?.length ?: 0) > 40 || (card.note?.length ?: 0) > MAX_TEXT) return AnurCardFileResult.Invalid("name ≤ 40 字，note ≤ $MAX_TEXT 字")
        if (card.params.size > AnurLinks.MAX_PARAMS) return AnurCardFileResult.Invalid("参数最多 ${AnurLinks.MAX_PARAMS} 个")
        card.params.forEach { (k, v) ->
            if (k.length > 32 || v.length > 64 || (k + v).any { it.isISOControl() }) return AnurCardFileResult.Invalid("参数「$k」不合法")
        }
        card.face?.let { if (!AnurSpec.FACE_ID_PATTERN.matches(it)) return AnurCardFileResult.Invalid("入口 id「$it」不合法") }
        return AnurCardFileResult.Parsed(card)
    }

    fun encode(card: AnurCardFile): String = JSON.encodeToString(card)
}
