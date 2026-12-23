package com.abyss.tools.feature.appupdate

import java.net.URI

/**
 * 应用更新跟踪器的运行时 URL 口径（纯 JVM，可单测）。
 *
 * 与仓库既有白名单的关系（两道闸，缺一不可）：
 *  1. **拉取域白名单 = `core:update` 的 `FetchHostPolicy`**（既有机制，本功能不另造
 *     一份全局白名单）：`api.github.com` 按该机制登记在 `FetchHostPolicy.ALLOWED_HOSTS`；
 *     Release 资产域 `github.com` / `objects.githubusercontent.com` /
 *     `release-assets.githubusercontent.com` 本就在其中，直接复用。传输层对**每一跳**
 *     请求前都调用 `FetchHostPolicy.check`（重定向落点同样过闸）。
 *  2. **本对象的收紧口径**（安装器专用，在白名单之上再收窄）：
 *     - API 跳转只认 `api.github.com` 且路径必须是 `/repos/<owner>/<repo>/releases/latest`；
 *     - 资产的初始地址必须是 `https://github.com/<owner>/<repo>/releases/download/…`
 *       —— **仓库归属硬校验**（B-06 ② 同款教训：只做域级白名单时，被篡改的响应
 *       可以把下载引到任意仓库的 APK）；
 *     - 资产下载的重定向落点只认 Release 资产三域（见 [ASSET_HOSTS]）。
 *
 * 这里只做字符串层面的判定，不发请求；`FetchHostPolicy` 的调用在传输层。
 */
object GitHubReleasePolicy {

    const val API_HOST = "api.github.com"
    const val WEB_HOST = "github.com"

    /** Release 资产的 302 落点域（含初始域 github.com），是 FetchHostPolicy 资产域的子集。 */
    val ASSET_HOSTS: Set<String> = setOf(
        WEB_HOST,
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    private const val HTTPS = "https"
    private const val REPOS_PATH = "/repos/"
    private const val LATEST_RELEASE_PATH = "/releases/latest"
    private const val RELEASES_DOWNLOAD_PATH = "/releases/download/"

    private val API_PATH = Regex("^/repos/([^/]+)/([^/]+)/releases/latest$")

    /** `releases/latest` 的 API 地址（owner / repo 已经过 [SourceRef] 白名单校验，可安全拼入路径）。 */
    fun latestReleaseApiUrl(source: SourceRef): String =
        "https://$API_HOST$REPOS_PATH${source.owner}/${source.repo}$LATEST_RELEASE_PATH"

    /**
     * API 请求的每一跳都必须满足：https + `api.github.com` + 标准路径形态。
     * 返回该地址对应的仓库（仓库改名时 GitHub 以 301 指向新地址，资产归属以**最终
     * 生效的 API 地址**为准，而不是用户输入的旧名）；不合规返回 null。
     */
    fun repoOfApiUrl(url: String): SourceRef? {
        val parsed = parse(url) ?: return null
        if (!parsed.isHost(API_HOST)) return null
        // 本功能拼出的 API 地址从不带查询串或片段，GitHub 的改名跳转也不会附加：
        // 出现即说明地址不是预期形态
        if (parsed.hasQueryOrFragment) return null
        val match = API_PATH.matchEntire(parsed.path ?: return null) ?: return null
        return SourceRef.parse("${match.groupValues[1]}/${match.groupValues[2]}").getOrNull()
    }

    /**
     * 资产初始地址的归属校验：必须落在 `https://github.com/<owner>/<repo>/releases/download/` 之下。
     * 返回 null = 合规；否则为人话拒收原因。
     */
    fun assetUrlProblem(url: String, owner: String, repo: String): String? {
        val parsed = parse(url) ?: return "资产地址无法解析：$url"
        if (!parsed.isHost(WEB_HOST)) {
            return "资产地址不在 github.com（${parsed.host}）：$url"
        }
        val prefix = "/$owner/$repo$RELEASES_DOWNLOAD_PATH"
        val path = parsed.path ?: return "资产地址缺少路径：$url"
        if (!path.startsWith(prefix, ignoreCase = true)) {
            return "资产地址不属于本仓库的 Release（应为 $owner/$repo）：$url"
        }
        // 前缀之后是「<tag>/<文件名>」（tag 本身可含斜杠）。每一段都必须是正常路径段：
        // `..` 段会在服务端归一化后落到别的仓库路径，前缀校验就形同虚设。
        val rest = path.substring(prefix.length)
        val segments = rest.split('/')
        val wellFormed = segments.size >= 2 &&
            segments.none { it.isEmpty() || it == "." || it == ".." } &&
            !rest.contains('\\')
        if (!wellFormed) {
            return "资产地址路径形态异常：$url"
        }
        return null
    }

    /**
     * 资产下载重定向落点的校验：https + Release 资产三域。
     * 返回 null = 合规；否则为人话拒收原因。
     */
    fun redirectProblem(url: String): String? {
        val parsed = parse(url) ?: return "重定向地址无法解析：$url"
        val host = parsed.host
        // 非https 地址在 parse 阶段已被拒绝，这里只需核对主机
        if (host !in ASSET_HOSTS) {
            return "重定向落点不在 Release 资产域（$host）：$url"
        }
        return null
    }

    /** 发布页地址是否可安全交给浏览器（只认 https + github.com，防止远端字段把 Intent 引到其它应用）。 */
    fun isReleasePageUrl(url: String): Boolean =
        parse(url)?.isHost(WEB_HOST) == true

    /** 解析并做通用收口：https、无用户信息、无显式端口。不合规返回 null。 */
    private fun parse(url: String): ParsedUrl? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (!HTTPS.equals(uri.scheme, ignoreCase = true)) return null
        if (uri.userInfo != null || uri.port != -1 || uri.host == null) return null
        // 用解码后的路径做前缀比较：前缀字符全部是 ASCII 保留字之外的字母数字与 `-_`，
        // 百分号编码无法把它伪装成另一个仓库。
        return ParsedUrl(
            host = uri.host.lowercase(),
            path = uri.path ?: uri.rawPath,
            hasQueryOrFragment = uri.rawQuery != null || uri.rawFragment != null,
        )
    }

    private data class ParsedUrl(
        val host: String,
        val path: String?,
        val hasQueryOrFragment: Boolean,
    ) {
        fun isHost(expected: String): Boolean = host == expected
    }
}
