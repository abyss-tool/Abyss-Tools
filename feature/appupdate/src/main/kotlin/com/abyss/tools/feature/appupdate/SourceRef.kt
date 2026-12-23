package com.abyss.tools.feature.appupdate

import java.util.Locale

/**
 * GitHub 跟踪源（owner / repo）—— 用户输入进入本功能的唯一自由文本面。
 *
 * 字符集白名单是安全边界而不是体验优化：owner / repo 会被拼进 API 路径
 * （`/repos/<owner>/<repo>/releases/latest`）与资产归属前缀
 * （`/<owner>/<repo>/releases/download/`），任一字符逸出都会让「跟踪的是哪个仓」
 * 失去确定性。因此只放行 GitHub 自身的命名规则，其余一律拒绝并给人话原因：
 *  - owner：字母数字 + 单个连字符，不以连字符开头或结尾，最长 39；
 *  - repo：字母 / 数字 / 下划线 / 点 / 连字符，首尾必须是字母数字，最长 100。
 *
 * 大小写：保留用户输入的原样（请求与展示用原样），身份去重用大小写无关的
 * [key] —— GitHub 的 owner / repo 不区分大小写，`Foo/Bar` 与 `foo/bar` 是同一个仓。
 */
data class SourceRef(
    val owner: String,
    val repo: String,
) {

    /** 展示形态（保留输入大小写）。 */
    val slug: String get() = "$owner/$repo"

    /** 大小写无关的身份键（跟踪清单去重与状态表键）。 */
    val key: String get() = slug.lowercase(Locale.ROOT)

    companion object {

        private const val OWNER_MAX_LEN = 39
        private const val REPO_MAX_LEN = 100

        private val OWNER_PATTERN = Regex("^[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$")
        private val REPO_PATTERN = Regex("^[A-Za-z0-9](?:[A-Za-z0-9_.-]*[A-Za-z0-9])?$")

        /** 已装应用的包名（关联跟踪源用）：字母开段的 Java 包名形态，不含任何 shell / URL 元字符。 */
        private val PACKAGE_PATTERN = Regex("^[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+$")

        /** 可选的 `https://github.com/` 前缀（大小写无关；www. 可选）。 */
        private val HOST_PREFIX = Regex("^(?:https://)?(?:www\\.)?github\\.com/", RegexOption.IGNORE_CASE)

        /**
         * 解析用户输入的仓库地址。
         *
         * 接受三种写法：`owner/repo`、`github.com/owner/repo`、
         * `https://github.com/owner/repo`（可带 `.git` 结尾、末尾斜杠、查询串或
         * 更深的路径段 —— 只取前两段）。非 GitHub 主机、http 明文、ssh 形态
         * （`git@github.com:…`）一律拒绝。
         */
        fun parse(raw: String): Result<SourceRef> = runCatching {
            val text = raw.trim().removePrefix("\uFEFF")
            require(text.isNotEmpty()) { "请输入仓库地址，例如 abyss-tool/Abyss-Tools" }
            require(!text.contains("://") || text.startsWith("https://", ignoreCase = true)) {
                "只支持 https 地址，请使用 https://github.com/<owner>/<repo>"
            }
            val remainder = text
                .substringBefore('?')
                .substringBefore('#')
                .replaceFirst(HOST_PREFIX, "")
            // 冒号是 `git@github.com:owner/repo`（ssh）与非 GitHub 主机地址的共同特征：
            // 前缀剥离后仍残留即说明输入不是 GitHub 网页形态。
            require(!remainder.contains("://") && !remainder.contains(':')) {
                "只支持 GitHub 仓库，请使用 github.com/<owner>/<repo> 形态"
            }
            val segments = remainder.split('/').map { it.trim() }.filter { it.isNotEmpty() }
            require(segments.size >= 2) { "地址缺少 owner 或 repo，例如 abyss-tool/Abyss-Tools" }
            val repo = segments[1].let {
                if (it.endsWith(".git", ignoreCase = true)) it.dropLast(4) else it
            }
            SourceRef(owner = segments[0], repo = repo).also(::validate)
        }

        /** 包名白名单校验（拼入 PackageManager 查询前必须过）。 */
        fun isValidPackageName(raw: String): Boolean = PACKAGE_PATTERN.matches(raw)

        private fun validate(ref: SourceRef) {
            require(ref.owner.length <= OWNER_MAX_LEN && OWNER_PATTERN.matches(ref.owner)) {
                "owner 形态不合法（只允许字母数字与单个连字符，最长 39）：${ref.owner}"
            }
            require(ref.repo.isNotEmpty() && ref.repo.length <= REPO_MAX_LEN && REPO_PATTERN.matches(ref.repo)) {
                "repo 形态不合法（只允许字母数字、下划线、点与连字符，最长 100）：${ref.repo}"
            }
        }
    }
}
