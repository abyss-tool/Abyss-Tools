package com.abyss.tools.feature.shizukukit

import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading

/**
 * P9 · 设备识别结果 → 展示行（纯函数，可 JVM 单测；N-DPR-001 0.5 FR-012 / FR-015）。
 *
 * 展示纪律：每行带证据来源标签（实测 / 声明 / 推断 / 未知）——标签取该行**实际展示的读数**里第一个
 * 已知的来源；未知值如实写「未知」并优先展示内核给出的人话原因；root 线索只作说明，不写成任何授权事实。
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

    /** 该行实际展示的若干读数中第一个已知的来源；全未知 → UNKNOWN。 */
    private fun firstKnownSource(vararg readings: FieldReading<*>): EvidenceSource =
        readings.firstOrNull { it.isKnown }?.source ?: EvidenceSource.UNKNOWN

    private fun onOffUnknown(r: FieldReading<Boolean>): String = when (r.value) {
        true -> "开"
        false -> "关"
        null -> "未知"
    }

    private fun <T> valueOrUnknown(r: FieldReading<T>): String = r.value?.let(::render) ?: "未知"

    /** 集合值按「 / 」连接（如「Magisk / KernelSU」），不直接输出 List 的方括号形式。 */
    private fun render(value: Any?): String =
        if (value is Collection<*>) value.joinToString(" / ") else value.toString()

    /** 空集合 / 空值时优先展示内核的人话原因（如「隐藏 / 改包名时不可见」）。 */
    private fun valueOrNote(r: FieldReading<*>, fallback: String): String =
        r.value?.takeIf { it !is Collection<*> || it.isNotEmpty() }?.let { valueOrUnknown(r) } ?: (r.note ?: fallback)

    fun rows(id: DeviceIdentity): List<IdentityRow> {
        val rows = mutableListOf<IdentityRow>()
        val family = id.soc.family
        val socDetail = listOfNotNull(id.soc.model.value, id.soc.hardware.value).distinct().joinToString(" · ")
        rows += IdentityRow(
            "SoC 家族",
            listOfNotNull(family.value?.displayName, socDetail.takeIf { it.isNotEmpty() }).joinToString(" · ").ifEmpty { "未知" },
            firstKnownSource(family, id.soc.model, id.soc.hardware),
        )
        val cores = id.cpu.coreCount.value
        val cluster = id.cpu.clusterSummary.value
        rows += IdentityRow(
            "CPU",
            when {
                cores != null && cluster != null -> "$cores 核 · $cluster"
                cores != null -> "$cores 核"
                cluster != null -> cluster // 核心数不可读但簇组成可读（如 shell cpuinfo 失败而本地成功）
                else -> id.cpu.coreCount.note ?: "未知"
            },
            firstKnownSource(id.cpu.coreCount, id.cpu.clusterSummary),
        )
        val gpu = id.gpu
        rows += IdentityRow(
            "GPU",
            listOfNotNull(gpu.renderer.value ?: gpu.vendor.value, gpu.family.value?.let { "${it.displayName}（推断）" })
                .joinToString(" · ").ifEmpty { gpu.renderer.note ?: "未知" },
            firstKnownSource(gpu.renderer, gpu.vendor, gpu.family),
        )
        val build = id.androidBuild
        rows += IdentityRow(
            "构建",
            listOfNotNull(build.type.value?.displayName, build.tags.value?.displayName, build.buildId.value)
                .joinToString(" · ").ifEmpty { "未知" },
            firstKnownSource(build.type, build.tags, build.buildId),
        )
        val boot = id.boot
        rows += IdentityRow(
            "启动验证",
            listOfNotNull(boot.verifiedBootState.value?.displayName, boot.vbmetaDeviceState.value, boot.verityMode.value)
                .joinToString(" · ").ifEmpty { "未知" },
            firstKnownSource(boot.verifiedBootState, boot.vbmetaDeviceState, boot.verityMode),
        )
        rows += IdentityRow(
            "调试属性",
            listOfNotNull(
                boot.debuggable.value?.let { "debuggable=${if (it) 1 else 0}" },
                boot.secure.value?.let { "secure=${if (it) 1 else 0}" },
            ).joinToString(" · ").ifEmpty { "未知" },
            firstKnownSource(boot.debuggable, boot.secure),
        )
        rows += IdentityRow(
            "模拟器线索",
            if (boot.emulator.value == true) "发现线索" else (boot.emulator.note ?: "未见线索"),
            boot.emulator.source,
        )
        val priv = id.privilege
        rows += IdentityRow("ADB 调试", onOffUnknown(priv.adbEnabled), priv.adbEnabled.source)
        rows += IdentityRow("开发者选项", onOffUnknown(priv.developerSettingsEnabled), priv.developerSettingsEnabled.source)
        rows += IdentityRow("su 线索", priv.suPath.value ?: (priv.suPath.note ?: "未发现"), priv.suPath.source)
        rows += IdentityRow("root 管理器", valueOrNote(priv.rootManagerFamilies, "未发现"), priv.rootManagerFamilies.source)
        rows += IdentityRow("Shell 身份", priv.shellIdentity.value?.summary ?: "未知", priv.shellIdentity.source)
        rows += IdentityRow(
            "识别键",
            id.identityKey.value?.let { "${it.take(8)}…（可信度 ${confidenceLabel(id.identityKey.confidence)}）" } ?: "未知",
            id.identityKey.source,
        )
        return rows
    }
}
