// GitHub REST API 最小客户端（身份 / Issue），仅承载反馈闭环所需端点。
// 出口统一 Result：取消（CancellationException）透传，其余失败带 GitHub 的 message 人话。
package com.abyss.tools.core.github

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class CreatedIssue(val number: Int, val htmlUrl: String, val title: String)

class GitHubApiClient(private val client: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** `GET /user` —— 每次拿到 token 都重新验证身份。 */
    suspend fun getAuthenticatedUser(token: String): Result<GitHubUser> = withContext(Dispatchers.IO) {
        // 取消透传、其余失败进 Result（不吞没 CancellationException）
        ioCall {
            val obj = json.parseToJsonElement(execute(token, "https://api.github.com/user")).asObject()
            GitHubUser(
                id = obj["id"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
                login = obj["login"]?.jsonPrimitive?.content ?: throw IOException("响应缺少 login"),
                name = obj["name"]?.jsonPrimitive?.content,
                avatarUrl = obj["avatar_url"]?.jsonPrimitive?.content,
                htmlUrl = obj["html_url"]?.jsonPrimitive?.content,
            )
        }
    }

    /** `POST /repos/{owner}/{repo}/issues` —— 用户反馈落 Issue。 */
    suspend fun createIssue(
        token: String,
        ownerRepo: String,
        title: String,
        body: String,
        labels: List<String> = emptyList(),
    ): Result<CreatedIssue> = withContext(Dispatchers.IO) {
        ioCall {
            val payload = buildJsonObject {
                put("title", title)
                put("body", body)
                if (labels.isNotEmpty()) put("labels", buildJsonArray { labels.forEach { add(it) } })
            }
            val obj = json.parseToJsonElement(execute(token, "https://api.github.com/repos/$ownerRepo/issues", payload.toString(), "POST")).asObject()
            CreatedIssue(
                number = obj["number"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                htmlUrl = obj["html_url"]?.jsonPrimitive?.content ?: "",
                title = obj["title"]?.jsonPrimitive?.content ?: title,
            )
        }
    }

    /**
     * 某用户在 [sinceIso8601] 之后**创建**于本仓的 Issue 数（#505：按 created_at 客户端过滤，
     * 不用 `since=`——它过滤的是 updated_at，维护者操作旧 issue 会误计）。
     */
    suspend fun countIssuesCreatedSince(
        token: String,
        ownerRepo: String,
        creator: String,
        sinceIso8601: String,
    ): Result<Int> = withContext(Dispatchers.IO) {
        ioCall {
            val url = "https://api.github.com/repos/$ownerRepo/issues?creator=$creator&state=all&sort=created&direction=desc&per_page=100"
            val element = json.parseToJsonElement(execute(token, url))
            val arr = (element as? JsonObject)?.get("items")?.jsonArray ?: element.jsonArray
            arr.count { item ->
                val o = item as? JsonObject ?: return@count false
                o["pull_request"] == null && (o["created_at"]?.jsonPrimitive?.content ?: "").compareTo(sinceIso8601) >= 0
            }
        }
    }

    /** 401 = token 失效（用于启动恢复时清理死 token）。 */
    fun isUnauthorized(failure: Throwable): Boolean = (failure as? IOException)?.message?.contains("401") == true

    private suspend inline fun <T> ioCall(crossinline block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun kotlinx.serialization.json.JsonElement.asObject(): JsonObject =
        this as? JsonObject ?: throw IOException("GitHub 响应不是 JSON 对象")

    private fun execute(token: String, url: String, jsonBody: String? = null, method: String = "GET"): String {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer $token")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "Abyss-Tools")
        if (jsonBody != null) {
            builder.method(method, jsonBody.toRequestBody(jsonType))
        }
        try {
            client.newCall(builder.build()).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val message = parseMessage(text)
                    throw IOException("GitHub API ${response.code}${if (message.isNotBlank()) "：$message" else ""}")
                }
                return text
            }
        } catch (e: IOException) {
            throw IOException(e.message ?: "GitHub 网络错误", e)
        }
    }

    private fun parseMessage(text: String): String = try {
        json.parseToJsonElement(text).jsonObject["message"]?.jsonPrimitive?.content.orEmpty()
    } catch (e: Exception) {
        // 非 JSON 错误体：无 message 可提取，返回空由调用方按状态码表述
        ""
    }
}
