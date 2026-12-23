package com.abyss.tools.feature.appupdate

import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Release 资产（GitHub `assets[]` 条目的本功能视图）。 */
data class ReleaseAsset(
    val name: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    /** GitHub 记录的 SHA-256（64 位小写十六进制）；null = 该资产未提供摘要。 */
    val sha256: String?,
)

/** 一次 `releases/latest` 响应的本功能视图（已通过 fail-closed 解析）。 */
data class GitHubRelease(
    val tagName: String,
    val name: String?,
    val publishedAt: String?,
    val htmlUrl: String,
    val body: String?,
    val assets: List<ReleaseAsset>,
) {
    /** 展示名：Release 标题优先，缺失时退回版本标签（标签必有，解析层已保证）。 */
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: tagName
}

@Serializable
internal data class AssetDto(
    val name: String,
    val size: Long,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val digest: String? = null,
)

@Serializable
internal data class ReleaseDto(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    val body: String? = null,
    // 无默认值：assets 是契约必需字段，缺失即拒绝（空数组才是「没有附件」）。
    val assets: List<AssetDto>,
)

/**
 * GitHub Releases API 响应解析内核（纯 JVM，kotlinx.serialization —— 仓内既有
 * JSON 惯用方式）。
 *
 * fail-closed 契约（响应来自第三方，不猜、不降级）：
 *  - 空响应 / 顶层不是对象 / 类型不符 → 整份拒绝；
 *  - `tag_name` / `html_url` / `assets` 缺失或空白 → 拒绝（GitHub 的错误响应体
 *    如 `{"message": "API rate limit exceeded…"}` 正是在这里被拦下）；
 *  - 资产条目缺名称 / 大小 / 下载地址 → 整份拒绝（不静默丢弃某条资产）；
 *  - `digest` 缺省（旧资产没有）视为「无摘要」；存在但不是 `sha256:<64 hex>` →
 *    拒绝（无法按声明完成校验的资产不提供下载）；
 *  - 未知字段一律忽略（GitHub 持续加字段，前向兼容）。
 */
@OptIn(ExperimentalSerializationApi::class)
object GitHubReleaseParser {

    private val json = Json { ignoreUnknownKeys = true }

    private val SHA256_DIGEST = Regex("^sha256:([0-9a-fA-F]{64})$")

    /** 缺失字段的屏幕用语（字段名保留在括号里，便于对照 GitHub 文档）。 */
    private val FIELD_LABELS = mapOf(
        "tag_name" to "tag_name（版本标签）",
        "html_url" to "html_url（发布页地址）",
        "assets" to "assets（资产列表）",
        "name" to "name（名称）",
        "size" to "size（资产大小）",
        "browser_download_url" to "browser_download_url（下载地址）",
    )

    fun parse(raw: String): Result<GitHubRelease> = runCatching {
        val text = raw.trim().removePrefix("\uFEFF")
        require(text.isNotEmpty()) { "GitHub 返回了空响应" }
        val dto = try {
            json.decodeFromString<ReleaseDto>(text)
        } catch (e: MissingFieldException) {
            throw IllegalArgumentException(missingFieldMessage(e.missingFields), e)
        } catch (e: SerializationException) {
            throw IllegalArgumentException("GitHub 返回的内容不是合法的 Release 数据", e)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("GitHub 返回的内容不是合法的 Release 数据", e)
        }
        require(dto.tagName.isNotBlank()) { "Release 数据的 tag_name 为空" }
        require(dto.htmlUrl.isNotBlank()) { "Release 数据的 html_url 为空" }
        GitHubRelease(
            tagName = dto.tagName,
            name = dto.name,
            publishedAt = dto.publishedAt,
            htmlUrl = dto.htmlUrl,
            body = dto.body,
            assets = dto.assets.map { asset ->
                require(asset.name.isNotBlank()) { "Release 资产缺少名称" }
                require(asset.size >= 0) { "Release 资产 ${asset.name} 的大小为负数" }
                require(asset.browserDownloadUrl.isNotBlank()) { "Release 资产 ${asset.name} 缺少下载地址" }
                ReleaseAsset(
                    name = asset.name,
                    sizeBytes = asset.size,
                    downloadUrl = asset.browserDownloadUrl,
                    sha256 = digestOf(asset.name, asset.digest),
                )
            },
        )
    }

    private fun missingFieldMessage(fields: List<String>): String =
        "Release 数据缺少必需字段：" + fields.joinToString("、") { FIELD_LABELS[it] ?: it }

    private fun digestOf(assetName: String, digest: String?): String? {
        if (digest == null) return null
        val match = SHA256_DIGEST.matchEntire(digest.trim())
        requireNotNull(match) {
            "Release 资产 $assetName 的摘要格式不受支持（只认 sha256），拒绝该资产"
        }
        return match.groupValues[1].lowercase()
    }

    /** 更新说明的纯文本展示稿：换行归一 + 截断（Markdown 不渲染，如实按纯文本展示）。 */
    fun shortenBody(body: String?, maxChars: Int = 400): String {
        val text = body?.replace("\r\n", "\n")?.trim().orEmpty()
        if (text.isEmpty()) return ""
        return if (text.length <= maxChars) text else text.take(maxChars) + "…"
    }

    /**
     * 发布时间的人话形态（本机时区）。解析不了就原样返回 —— 时间是展示信息，
     * 不参与任何判定，宁可显示原始字符串也不猜。
     */
    fun formatPublishedAt(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        return try {
            val instant = Instant.from(DateTimeFormatter.ISO_OFFSET_DATE_TIME.parse(text))
            DATE_TIME_FORMAT.format(instant.atZone(ZoneId.systemDefault()))
        } catch (_e: DateTimeParseException) {
            text
        }
    }

    private val DATE_TIME_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
}
