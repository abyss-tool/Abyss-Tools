package com.abyss.tools.feature.appupdate

import java.util.Locale

/**
 * Release 资产择优内核（纯 JVM）。
 *
 * 一个 Release 常同时发布多个 APK（按 ABI 拆分）。自动推荐的排序规则：
 *  1. ABI：`arm64-v8a` 最优先，其次 `universal`（含全部 ABI 的整包），其余 ABI
 *     （armeabi-v7a / x86_64 / x86）排在后面并保持 GitHub 的原始顺序；
 *  2. 同一 ABI 档内，文件名含 debug / unsigned / unaligned 的构建靠后 —— 未签名
 *     包装不上、debug 构建通常不是用户想要的正式版（仅作推荐排序，用户仍可手选）；
 *  3. 其余保持原始顺序（排序稳定，不引入随机性）。
 *
 * 只认 `.apk` 结尾的资产：`.apkm` / `.xapk` 等拆分包不在本功能范围（装不了，
 * 也不假装能装）。
 */
object ReleaseAssetSelector {

    /** 文件名可识别的 ABI 档。 */
    enum class Abi(val label: String) {
        ARM64_V8A("arm64-v8a"),
        UNIVERSAL("universal"),
        ARMEABI_V7A("armeabi-v7a"),
        X86_64("x86_64"),
        X86("x86"),
        UNKNOWN("未知架构"),
    }

    private const val DEBUG_MARKER = 1
    private const val RELEASE_MARKER = 0

    private val ARM64 = token("arm64(?:-v8a)?|aarch64")
    private val UNIVERSAL = token("universal")
    private val ARMV7 = token("armeabi-v7a|armv7a?")
    private val X86_64 = token("x86[-_]64|amd64")
    private val X86 = token("x86")
    private val SUSPECT = Regex("debug|unsigned|unaligned")

    /** 整词匹配：两侧不能紧贴字母数字，避免 `x86` 命中 `x86_64` 之外的部分词、`arm64` 被拼接词误伤。 */
    private fun token(alternatives: String) =
        Regex("(?<![a-z0-9])(?:$alternatives)(?![a-z0-9])")

    fun isApk(name: String): Boolean = name.lowercase(Locale.ROOT).endsWith(".apk")

    fun abiOf(name: String): Abi {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            ARM64.containsMatchIn(lower) -> Abi.ARM64_V8A
            UNIVERSAL.containsMatchIn(lower) -> Abi.UNIVERSAL
            // x86_64 必须先于 x86 判定（`x86_64` 里含有 `x86` 片段）
            X86_64.containsMatchIn(lower) -> Abi.X86_64
            ARMV7.containsMatchIn(lower) -> Abi.ARMEABI_V7A
            X86.containsMatchIn(lower) -> Abi.X86
            else -> Abi.UNKNOWN
        }
    }

    /** 全部资产按推荐度排序：APK 在前（按上述规则），非 APK 保持原序排在最后。 */
    fun rank(assets: List<ReleaseAsset>): List<ReleaseAsset> =
        ranked(assets).map { it.asset }

    /** 推荐安装的 APK 资产；没有任何 APK 资产时返回 null（不猜、不退而求其次）。 */
    fun pick(assets: List<ReleaseAsset>): ReleaseAsset? =
        ranked(assets).firstOrNull { isApk(it.asset.name) }?.asset

    private fun ranked(assets: List<ReleaseAsset>): List<RankedAsset> =
        assets.mapIndexed { index, asset ->
            val lower = asset.name.lowercase(Locale.ROOT)
            val apk = isApk(lower)
            RankedAsset(
                asset = asset,
                apkRank = if (apk) 0 else 1,
                // 非 APK 不参与 ABI 排序，统一给 0，保证它们只按「是否 APK」与其后的键排序
                abiRank = if (apk) abiRank(abiOf(lower)) else 0,
                suspect = suspectOf(lower),
                index = index,
            )
        }.sortedWith(
            compareBy<RankedAsset> { it.apkRank }.thenBy { it.abiRank }.thenBy { it.suspect }.thenBy { it.index }
        )

    private fun abiRank(abi: Abi): Int = when (abi) {
        Abi.ARM64_V8A -> 0
        Abi.UNIVERSAL -> 1
        else -> 2
    }

    private fun suspectOf(lowerName: String): Int =
        if (SUSPECT.containsMatchIn(lowerName)) DEBUG_MARKER else RELEASE_MARKER

    /** 排序键依次为：是否 APK → ABI 档 → 可疑构建 → 原始序（字典序比较）。 */
    private data class RankedAsset(
        val asset: ReleaseAsset,
        val apkRank: Int,
        val abiRank: Int,
        val suspect: Int,
        val index: Int,
    )
}
