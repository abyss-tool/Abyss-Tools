// GitHub REST API 最小客户端（身份 / Issue），仅承载反馈闭环所需端点。
// 出口统一 Result；错误带 GitHub 的 message 人话，不猜测、不静默。
package com.abyss.tools.core.github

import java.io.IOException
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

    /** `GET /user` —— 每次拿到 token 都重新验证身份（用户可能在浏览器切换账号）。 */
    suspend fun getAuthenticatedUser(token: String): Result<GitHubUser> = withContext(Dispatchers.IO) {
        // 出口 Result：失败由调用方按人话展示，不吞没
        runCatching {
            val obj = json.parseToJsonElement(execute(token, "https://api.github.com/user")).jsonObject
            GitHubUser(
                id = obj["id"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
                login = obj["login"]?.jsonPrimitive?.content ?: throw IOException("响应缺少 login"),
                name = obj["name"]?.jsonPrimitive?.content,
                avatarUrl = obj["avatar_url"]?.jsonPrimitive?.content,
                htmlUrl = obj["html_url"]?.jsonPrimitive?.content,
            )
        }
    }

    /** `POST /repos/{owner}/{repo}/issues` —— 用户反馈落 Issue（labels 不可用时静默去标签重试）。 */
    suspend fun createIssue(
        token: String,
        ownerRepo: String,
        title: String,
        body: String,
        labels: List<String> = emptyList(),
    ): Result<CreatedIssue> = withContext(Dispatchers.IO) {
        // 出口 Result：失败由调用方按人话展示，不吞没
        runCatching {
            val payload = buildJsonObject {
                put("title", title)
                put("body", body)
                if (labels.isNotEmpty()) put("labels", buildJsonArray { labels.forEach { add(it) } })
            }
            val text = execute(token, "https://api.github.com/repos/$ownerRepo/issues", payload.toString(), "POST")
            val obj = json.parseToJsonElement(text).jsonObject
            CreatedIssue(
                number = obj["number"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                htmlUrl = obj["html_url"]?.jsonPrimitive?.content ?: "",
                title = obj["title"]?.jsonPrimitive?.content ?: title,
            )
        }
    }

    /** 某用户近 [sinceIso8601] 起在本仓提交的 Issue 数（重复 / 刷屏的服务端侧校验）。 */
    suspend fun countIssuesBy(
        token: String,
        ownerRepo: String,
        creator: String,
        sinceIso8601: String,
    ): Result<Int> = withContext(Dispatchers.IO) {
        // 出口 Result：失败由调用方按人话展示，不吞没
        runCatching {
            val url = "https://api.github.com/repos/$ownerRepo/issues?creator=$creator&state=all&since=$sinceIso8601&per_page=100"
            val element = json.parseToJsonElement(execute(token, url))
            val arr = (element as? JsonObject)?.get("items")?.jsonArray ?: element.jsonArray
            arr.count { (it as JsonObject)["pull_request"] == null }
        }
    }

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
