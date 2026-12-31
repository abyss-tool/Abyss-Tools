package com.abyss.tools.core.device.identification

import kotlinx.serialization.Serializable

/**
 * P9 · 证据来源四态（N-DPR-001 0.5 FR-012）。
 *
 * 为什么需要：P3 的 [com.abyss.tools.core.device.model.DeviceProfile] 是扁平可空模型——null 混同
 * 「未探测 / 读取失败 / 不可判」，也没有任何字段说明「这个值是怎么来的」。设备识别要服务后续
 * 的档案（P10）与权限调度（P12），必须能区分「本机实测」「系统镜像声明」「规则推断」「未知」：
 * 系统声明值可被 ROM / hook 改写，绝不能当作已验证的硬件事实。
 */
@Serializable
enum class EvidenceSource {
    /** 实测：本机运行时直接观测（文件 / 系统调用 / GL 驱动 / 设置 / shell 输出）。 */
    MEASURED,

    /** 系统声明：系统镜像构建期标签（`Build.*` / `ro.product.*` / `ro.build.*`），可被改写。 */
    DECLARED,

    /** 推断：由一个或多个读数经规则推导，附推导依据。 */
    INFERRED,

    /** 未知：无可靠证据（value 必为 null）。 */
    UNKNOWN,
}

/** 读取通道（证据来自哪里）。 */
@Serializable
enum class ReadingChannel {
    /** `android.os.Build.*` 常量。 */
    BUILD_API,

    /** 进程运行时（系统属性 / 可用处理器数）。 */
    RUNTIME,

    /** 本地文件（/proc 下的节点）。 */
    LOCAL_FILE,

    /** GL 驱动字符串。 */
    GL_DRIVER,

    /** 系统设置（`Settings.Global`）。 */
    SETTINGS,

    /** 特权只读 shell 通道（归墟会话）。 */
    SHELL,

    /** 包可见性查询。 */
    PACKAGE_VISIBILITY,

    /** 无通道（未知态）。 */
    NONE,
}

/**
 * 可信度（保守推导，N-DPR-001 0.5 AC-005）：DECLARED 与 INFERRED 永不 HIGH——
 * 再多线索一致也只是「更确信声明 / 推断」，不是实测。UNKNOWN 恒 NONE。
 */
@Serializable
enum class Confidence { HIGH, MEDIUM, LOW, NONE }

/**
 * 带证据的单字段读数。不变量：[source] == UNKNOWN ⇔ value == null。
 * [evidence] 只放属性键值 / 命令输出摘要，**不含完整构建指纹**（FR-010 零外发纪律）。
 */
@Serializable
data class FieldReading<T>(
    val value: T?,
    val source: EvidenceSource,
    val channel: ReadingChannel,
    val confidence: Confidence,
    val evidence: String? = null,
    val note: String? = null,
) {
    init {
        // 理由：不变量由构造期守住——任何路径产出「UNKNOWN 却带值」或「有值却标 UNKNOWN」都是识别内核缺陷，
        // 应在测试期暴露而不是静默流入档案（P10）与调度（P12）
        require((source == EvidenceSource.UNKNOWN) == (value == null)) {
            "FieldReading 不变量被破坏：source=$source value=$value"
        }
    }

    val isKnown: Boolean get() = source != EvidenceSource.UNKNOWN

    /** 交叉核验冲突时降级并留痕（不改值）。 */
    fun degraded(conflictNote: String): FieldReading<T> = copy(
        confidence = ConfidenceRules.degrade(confidence),
        note = listOfNotNull(note, conflictNote).joinToString("；"),
    )

    companion object {
        fun <T> unknown(channel: ReadingChannel = ReadingChannel.NONE, note: String? = null): FieldReading<T> =
            FieldReading(null, EvidenceSource.UNKNOWN, channel, Confidence.NONE, null, note)

        fun <T> measured(
            value: T,
            channel: ReadingChannel,
            confidence: Confidence = Confidence.HIGH,
            evidence: String? = null,
            note: String? = null,
        ): FieldReading<T> = FieldReading(value, EvidenceSource.MEASURED, channel, confidence.clampFor(EvidenceSource.MEASURED), evidence, note)

        fun <T> declared(
            value: T,
            channel: ReadingChannel = ReadingChannel.BUILD_API,
            confidence: Confidence = Confidence.MEDIUM,
            evidence: String? = null,
            note: String? = null,
        ): FieldReading<T> = FieldReading(value, EvidenceSource.DECLARED, channel, confidence.clampFor(EvidenceSource.DECLARED), evidence, note)

        fun <T> inferred(
            value: T,
            confidence: Confidence = Confidence.LOW,
            evidence: String? = null,
            note: String? = null,
        ): FieldReading<T> = FieldReading(value, EvidenceSource.INFERRED, ReadingChannel.NONE, confidence.clampFor(EvidenceSource.INFERRED), evidence, note)

        /** 可空值的便捷收敛：null → UNKNOWN（带原因），非 null → [measured]。 */
        fun <T> measuredOrUnknown(
            value: T?,
            channel: ReadingChannel,
            failureNote: String?,
            confidence: Confidence = Confidence.HIGH,
            evidence: String? = null,
        ): FieldReading<T> = if (value == null) {
            unknown(channel, failureNote)
        } else {
            measured(value, channel, confidence, evidence)
        }

        /** 可空声明值的便捷收敛：null / 空白 → UNKNOWN，非空 → [declared]。 */
        fun declaredOrUnknown(
            value: String?,
            channel: ReadingChannel = ReadingChannel.BUILD_API,
            note: String? = null,
        ): FieldReading<String> {
            val v = value?.trim()?.takeIf { it.isNotEmpty() }
            return if (v == null) unknown(channel, note ?: "读数缺失") else declared(v, channel)
        }
    }
}

private fun Confidence.clampFor(source: EvidenceSource): Confidence = when (source) {
    EvidenceSource.MEASURED -> this
    EvidenceSource.DECLARED -> if (this == Confidence.HIGH) Confidence.MEDIUM else this
    EvidenceSource.INFERRED -> if (this == Confidence.HIGH) Confidence.MEDIUM else this
    EvidenceSource.UNKNOWN -> Confidence.NONE
}

/** 交叉核验结论。 */
enum class CrossCheck { NOT_AVAILABLE, AGREE, CONFLICT }

/** 可信度推导规则（N-DPR-001 0.5 技术方案 §3.1 表）。 */
object ConfidenceRules {

    fun of(source: EvidenceSource, crossCheck: CrossCheck = CrossCheck.NOT_AVAILABLE, clues: Int = 1): Confidence =
        when (source) {
            EvidenceSource.MEASURED -> if (crossCheck == CrossCheck.CONFLICT) Confidence.MEDIUM else Confidence.HIGH
            EvidenceSource.DECLARED -> if (crossCheck == CrossCheck.CONFLICT) Confidence.LOW else Confidence.MEDIUM
            EvidenceSource.INFERRED -> if (clues >= 2) Confidence.MEDIUM else Confidence.LOW
            EvidenceSource.UNKNOWN -> Confidence.NONE
        }

    fun degrade(c: Confidence): Confidence = when (c) {
        Confidence.HIGH -> Confidence.MEDIUM
        Confidence.MEDIUM -> Confidence.LOW
        Confidence.LOW, Confidence.NONE -> c
    }
}
