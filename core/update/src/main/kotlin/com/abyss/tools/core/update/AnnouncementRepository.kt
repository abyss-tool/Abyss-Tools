// 作者公告 / 更新说明内容仓（Abyss-Announcements）读取模型与仓库。
// index.json 随仓库 raw 直出（FetchHostPolicy 白名单主机），fail-closed 解析。
package com.abyss.tools.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class AnnouncementAttachment(
    val name: String,
    val path: String,
    val sizeBytes: Long = 0L,
)

@Serializable
data class Announcement(
    val id: String,
    val title: String,
    val date: String? = null,
    val body: String = "",
    val images: List<String> = emptyList(),
    val files: List<AnnouncementAttachment> = emptyList(),
    /** 仅向不低于该版本的用户展示（null = 全部）。 */
    val minAppVersion: String? = null,
)

@Serializable
data class AnnouncementIndex(
    val schema: String = "abyss-announcements-v1",
    val generatedAt: String? = null,
    val announcements: List<Announcement> = emptyList(),
)

class AnnouncementRepository(
    private val transport: HttpTransport,
    private val indexUrl: String,
    private val rawBase: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(): Result<AnnouncementIndex> = withContext(Dispatchers.IO) {
        // 解析失败 / 坏 JSON 一律拒绝（不猜测、不静默回空）
        runCatching {
            val raw = transport.get(indexUrl)
            json.decodeFromString(AnnouncementIndex.serializer(), raw).also {
                require(it.schema == "abyss-announcements-v1") { "未知公告 schema：${it.schema}" }
            }
        }
    }

    /**
     * 相对路径 → raw 下载地址（配图 / 附件）。#504：绝对地址仅放行 https + 本内容仓前缀，
     * 拒绝 `..` 段 —— index.json 被篡改也不能把附件引到任意站点或越出目录。
     */
    fun resolve(path: String): String {
        val base = rawBase.trimEnd('/')
        if (path.contains("..")) return base + "/invalid-path"
        return if (path.startsWith("http")) {
            if (path.startsWith("https://") && path.startsWith(base)) path else base + "/invalid-path"
        } else {
            base + "/" + path.trimStart('/')
        }
    }
}
