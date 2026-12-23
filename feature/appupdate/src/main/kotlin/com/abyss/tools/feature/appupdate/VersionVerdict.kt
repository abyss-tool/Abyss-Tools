package com.abyss.tools.feature.appupdate

import com.abyss.tools.core.common.SemVer

/**
 * 版本判定结论。
 *
 * 诚实边界：只有「已装 versionName」与「Release 的 tag_name」**两侧**都能解析成
 * SemVer 时才给出自动结论；任一侧不是 SemVer 就不判定，由人对照两个字符串决定
 * （Android 常见的 `1.2.3.4` / `2024.01.15` / `1.0` 都不属于 SemVer，不做任何
 * 「补零 / 截段」式猜测 —— 猜错的后果是把降级包当成更新）。
 */
sealed interface VersionVerdict {

    /** 两侧均为 SemVer：按 SemVer 2.0.0 比较（全仓唯一的版本比较实现）。 */
    data class Decided(val relation: Relation) : VersionVerdict

    /** 任一侧不是 SemVer：不自动判定，需人工判断。 */
    data class NeedsManualCheck(val reason: ManualReason) : VersionVerdict

    enum class Relation {
        /** Release 版本高于已装版本。 */
        UPDATE_AVAILABLE,

        /** 两侧版本相同（构建元数据不参与比较）。 */
        UP_TO_DATE,

        /** 已装版本高于 Release 版本（可能是从别处装了更新的构建）。 */
        INSTALLED_NEWER,
    }

    enum class ManualReason {
        INSTALLED_NOT_SEMVER,
        TAG_NOT_SEMVER,
        BOTH_NOT_SEMVER,
    }
}

/** 版本裁决内核（纯 JVM）：已装 versionName 对比 Release tag_name。 */
object VersionJudge {

    /**
     * @param installedVersionName 已装应用的 versionName（PackageManager 原值）
     * @param tagName Release 的 tag_name（允许带前导 `v` / `V`，经 [SemVer.parseTag] 剥除）
     */
    fun evaluate(installedVersionName: String, tagName: String): VersionVerdict {
        val installed = SemVer.parse(installedVersionName)
        val release = SemVer.parseTag(tagName)
        if (installed == null || release == null) {
            val reason = when {
                installed == null && release == null -> VersionVerdict.ManualReason.BOTH_NOT_SEMVER
                installed == null -> VersionVerdict.ManualReason.INSTALLED_NOT_SEMVER
                else -> VersionVerdict.ManualReason.TAG_NOT_SEMVER
            }
            return VersionVerdict.NeedsManualCheck(reason)
        }
        // 只认 compareTo 的结果：`1.2.3+build.1` 与 `1.2.3` 按 SemVer 等价，
        // data class 的 equals 会把构建元数据算进去，不能用来判「版本相同」。
        val comparison = release.compareTo(installed)
        val relation = when {
            comparison > 0 -> VersionVerdict.Relation.UPDATE_AVAILABLE
            comparison == 0 -> VersionVerdict.Relation.UP_TO_DATE
            else -> VersionVerdict.Relation.INSTALLED_NEWER
        }
        return VersionVerdict.Decided(relation)
    }
}
