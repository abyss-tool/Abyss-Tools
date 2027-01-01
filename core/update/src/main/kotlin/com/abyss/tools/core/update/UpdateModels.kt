package com.abyss.tools.core.update

import com.abyss.tools.core.common.SemVer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 发布仓（abyss-tool/Abyss-Tools-Release）更新通道数据契约。
 *
 * 与 Android-Guru-Agent-Release 的 version.json / patches.json 字段语义
 * 对齐（versionName / versionCode / tag / download / patch），在其上
 * 增加 `schema` 字段做前向兼容锚点；客户端解析一律 ignoreUnknownKeys ——
 * 通道加字段不炸旧客户端。
 */

@Serializable
data class DownloadInfo(
    val url: String,
    val sizeBytes: Long = 0,
    val sha256: String? = null,
    // N-UPD-004 v3（v0.12.20）· 实验下线裁决：chunkSize / chunkSha256s 分片
    // 声明字段随条件式分片实验移除 —— 通道清单如仍携带该字段，
    // ignoreUnknownKeys 前向兼容直接忽略（客户端一律单连接下载）。
)

@Serializable
data class PatchInfo(
    val url: String,
    val fromTag: String,
    val toTag: String? = null,
    val sizeBytes: Long = 0,
    /** 补丁文件本体的 SHA-256（下载后先验它，再进合成）。 */
    val sha256: String? = null,
    /**
     * BUG-P1（补丁更新排查报告 §五·P1-1）：合成所需的两个摘要 ——
     *  - [baseSha256]：补丁基线版本 APK 的 SHA-256（vcdiff 合成前校验
     *    设备上安装包与补丁基线一致；不一致 → 回退整包）；
     *  - [targetSha256]：合成产物（目标 APK）的 SHA-256（与
     *    version.json.download.sha256 语义一致，双重校验之一）。
     * 通道向后兼容：旧清单无这两个字段（null）→ 客户端跳过合成、
     * 自动回退整包下载（fail-closed，绝不盲合成）。
     */
    val baseSha256: String? = null,
    val targetSha256: String? = null,
    // N-UPD-004 v3（v0.12.20）· 实验下线裁决：compression 差分工艺信息性
    // 字段随实验链移除（通道仍可携带，ignoreUnknownKeys 前向兼容忽略）。
)

/**
 * 发布侧交付声明（N-UPD-005 · FR-004，可选字段，旧清单缺省 null）。
 *
 * 发布流水线按 `delivery_mode` 如实写入：`patch` 模式 `patch=true`（缺
 * 真实差分资产即红灯拒发）；`full` 模式 `patch=false`；`auto` 模式按
 * 实际产物写（诚实降级）。客户端只把它当**通道元数据**用于 UI 提示与
 * 诊断 —— 模式裁决以补丁链可用性三判据为准（UpdateModeResolver），
 * 永不因 delivery.patch=true 就盲信链可合成（信任锚仍是 SHA-256 摘要）。
 *
 * 前向兼容：全部字段可选、不换 schema；旧客户端 ignoreUnknownKeys
 * 直接忽略；坏类型解析失败进 Failed（fail-closed）。
 */
@Serializable
data class DeliveryInfo(
    /** 本次发布是否携带真实差分资产（patch 模式红灯语义的通道面声明）。 */
    val patch: Boolean = false,
    /** 是否发布整包资产（恒 true —— 通道从不发布无整包的版本）。 */
    val full: Boolean = true,
    /** 差分基线 tag（诊断展示用；无差分时 null）。 */
    val patchFromTag: String? = null,
)

@Serializable
data class VersionManifest(
    val schema: String = "abyss-version-v1",
    val versionName: String,
    val versionCode: Int = 0,
    val tag: String? = null,
    val publishedAt: String? = null,
    val notes: String? = null,
    val channel: String? = null,
    val download: DownloadInfo? = null,
    val patch: PatchInfo? = null,
    /** N-UPD-005：发布侧交付声明（可选；旧清单无此字段 → null，零破坏）。 */
    val delivery: DeliveryInfo? = null,
    val commitSha: String? = null,
) {
    val resolvedTag: String get() = tag ?: "v$versionName"
    val version: SemVer? get() = SemVer.parse(versionName)
}

@Serializable
data class PatchesManifest(
    val schema: String = "abyss-patches-v1",
    val generatedAt: String? = null,
    val latestTag: String? = null,
    val patches: List<PatchInfo> = emptyList(),
    // N-UPD-004 v3（v0.12.20）· 实验下线裁决：aggregates 聚合直达窗口随
    // delta 实验链移除 —— 发布侧写入 patches[] 的聚合腿与普通腿同构，
    // BFS 按最短路天然消费（单跳聚合腿即最短路径），无需专用字段；
    // 通道清单如仍携带 aggregates，ignoreUnknownKeys 前向兼容忽略。
)

object UpdateParsers {
    // 严格 JSON（v0.6.0 起去掉 isLenient）：坏清单直接解析失败进 Failed，
    // 绝不把畸形值猜成合法态；ignoreUnknownKeys 保留做前向兼容。
    private val json = Json {
        ignoreUnknownKeys = true
    }

    fun parseVersionManifest(raw: String): VersionManifest = json.decodeFromString(raw)

    fun parsePatchesManifest(raw: String): PatchesManifest = json.decodeFromString(raw)

    fun parseChangelogManifest(raw: String): ChangelogManifest = json.decodeFromString(raw)
}
