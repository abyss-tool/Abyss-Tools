package com.abyss.tools.core.device.compose

import com.abyss.tools.core.device.model.DeviceProfile

/**
 * U8 · 本地适配记录与组合层查询接口（N-DCP-001 0.4 FR-008 / §3.6 步骤 5）。
 *
 * 记录为本地追加式（append-only）：设备指纹摘要 + adapterId + 时间 + 结果状态 +
 * 会话引用；**不含用户身份信息**，仅本地留存供审计与 UNTESTED→VERIFIED 状态推进
 * （N6 释义：客户端不得凭本地记录自行升级任何档案状态）。
 *
 * 写入点随后端会话执行落地（P4，N-RTB-001 FR-012 会话生命周期内）；
 * P3 落本模型与查询面（空库起步）。
 */
data class AdaptationRecord(
    /** 设备指纹摘要（[DeviceDigest.of] 产物；非完整指纹，隐私最小化）。 */
    val deviceDigest: String,
    /** 后端标识（对应 BackendMetadata.id，N-RTB-001）。 */
    val adapterId: String,
    val executedAtEpochMs: Long,
    /** 结果状态（会话结果人话；不含命令明文）。 */
    val resultStatus: String,
    /** 会话引用（审计联动；null = 无关联会话）。 */
    val sessionRef: String?,
)

/** 组合层路径②的注册表查询面（事实源 = P2-B BackendRegistry；P3 运行时恒空注册表）。 */
fun interface AdapterRegistryQuery {
    /** adapterId 是否已注册为可用后端。 */
    fun isRegistered(adapterId: String): Boolean
}

/** 组合层路径①的本地执行记录查询面（事实源 = :app 本地追加式存储；P3 空库起步）。 */
fun interface AdaptationRecordQuery {
    /** 该「设备 × 后端」组合是否已有本地执行记录。 */
    fun hasRecord(deviceDigest: String, adapterId: String): Boolean
}

/**
 * 设备指纹摘要（N-DCP-001 0.4 FR-008）：`SHA-256(manufacturer|model|fingerprint)`
 * 十六进制前 16 位——本地留存的最小充分区分；无用户身份信息、不上传、不落日志。
 */
object DeviceDigest {
    fun of(profile: DeviceProfile): String {
        val raw = "${profile.manufacturer ?: ""}|${profile.model ?: ""}|${profile.fingerprint ?: ""}"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }
}
