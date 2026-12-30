package com.abyss.tools.feature.shizukukit

import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading

/**
 * P9 · 设备识别结果 → 展示行（纯函数，可 JVM 单测；N-DPR-001 0.5 FR-012 / FR-015）。
 *
 * 展示纪律：每行带证据来源标签（实测 / 声明 / 推断 / 未知）；未知值如实写「未知」并优先展示
 * 内核给出的人话原因；root 线索只作说明，不写成任何授权事实。
 */
data class IdentityRow(
    val label: String,
    val value: String,
    val source: EvidenceSource,
)

object DeviceIdentityTexts {

    const val SOURCE_MEASURED = "实测"
    const val SOURCE_DECLARED = "声明"
    const val SOURCE_INFERRED = "推断"
    const val SOURCE_UNKNOWN = "未知"

    fun sourceLabel(source: EvidenceSource): String = when (source) {
        EvidenceSource.MEASURED -> SOURCE_MEASURED
        EvidenceSource.DECLARED -> SOURCE_DECLARED
        EvidenceSource.INFERRED -> SOURCE_INFERRED
        EvidenceSource.UNKNOWN -> SOURCE_UNKNOWN
    }

    fun confidenceLabel(c: Confidence): String = when (c) {
        Confidence.HIGH -> "高"
        Confidence.MEDIUM -> "中"
        Confidence.LOW -> "低"
        Confidence.NONE -> "无"
    }

    private fun onOffUnknown(r: FieldReading<Boolean>): String = when (r.value) {
        true -> "开"
        false -> "关"
        null -> "未知"
    }

    private fun <T> valueOrUnknown(r: FieldReading<T>): String = r.value?.toString() ?: "未知"

    fun rows(id: DeviceIdentity): List<IdentityRow> {
        val rows = mutableListOf<IdentityRow>()
        val family = id.soc.family
        val socDetail = listOfNotNull(id.soc.model.value, id.soc.hardware.value).distinct().joinToString(" · ")
        rows += IdentityRow(
            "SoC",
            listOfNotNull(family.value?.displayName, socDetail.takeIf { it.isNotEmpty() }).joinToString(" · ").ifEmpty { "未知" },
            if (family.isKnown) EvidenceSource.INFERRED else EvidenceSource.UNKNOWN,
        )
        val cores = id.cpu.coreCount.value
        val cluster = id.cpu.clusterSummary.value
        rows += IdentityRow(
            "CPU",
            when {
                cores != null && cluster != null -> "$cores 核 · $cluster"
                cores != null -> "$cores 核"
                else -> "未知"
            },
            id.cpu.coreCount.source,
        )
        val gpu = id.gpu
        rows += IdentityRow(
            "GPU",
            listOfNotNull(gpu.renderer.value ?: gpu.vendor.value, gpu.family.value?.let { "${it.displayName}（推断）" })
                .joinToString(" · ").ifEmpty { "未知" },
            gpu.renderer.source.takeIf { it != EvidenceSource.UNKNOWN } ?: gpu.vendor.source,
        )
        val build = id.androidBuild
        rows += IdentityRow(
            "构建",
            listOfNotNull(build.type.value?.displayName, build.tags.value?.displayName, build.buildId.value)
                .joinToString(" · ").ifEmpty { "未知" },
            build.type.source.takeIf { it != EvidenceSource.UNKNOWN } ?: build.buildId.source,
        )
        val boot = id.boot
        rows += IdentityRow(
            "启动验证",
            listOfNotNull(boot.verifiedBootState.value?.displayName, boot.vbmetaDeviceState.value, boot.verityMode.value)
                .joinToString(" · ").ifEmpty { valueOrUnknown(boot.verifiedBootState) },
            boot.verifiedBootState.source,
        )
        rows += IdentityRow(
            "调试属性",
            listOfNotNull(
                boot.debuggable.value?.let { "debuggable=${if (it) 1 else 0}" },
                boot.secure.value?.let { "secure=${if (it) 1 else 0}" },
            ).joinToString(" · ").ifEmpty { "未知" },
            boot.debuggable.source,
        )
        rows += IdentityRow(
            "模拟器线索",
            if (boot.emulator.value == true) "发现线索" else "未见线索",
            boot.emulator.source,
        )
        val priv = id.privilege
        rows += IdentityRow("ADB 调试", onOffUnknown(priv.adbEnabled), priv.adbEnabled.source)
        rows += IdentityRow("开发者选项", onOffUnknown(priv.developerSettingsEnabled), priv.developerSettingsEnabled.source)
        rows += IdentityRow(
            "su 线索",
            priv.suPath.value ?: (priv.suPath.note ?: "未发现"),
            priv.suPath.source,
        )
        val managers = priv.rootManagerFamilies.value
        rows += IdentityRow(
            "root 管理器",
            when {
                managers == null -> "未知"
                managers.isEmpty() -> "未发现"
                else -> managers.joinToString("、")
            },
            priv.rootManagerFamilies.source,
        )
        rows += IdentityRow("Shell 身份", priv.shellIdentity.value?.summary ?: "未知", priv.shellIdentity.source)
        rows += IdentityRow(
            "识别键",
            id.identityKey.value?.let { "${it.take(8)}…（可信度 ${confidenceLabel(id.identityKey.confidence)}）" } ?: "未知",
            id.identityKey.source,
        )
        return rows
    }

}
