package com.abyss.tools.core.device.compat.signed

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.parse.CompatManifestParser
import kotlinx.serialization.Serializable

/**
 * P11-D · 最小签名兼容档案（OPEN-3 裁决 DL-023 方案丙数据支的客户端载体）。
 *
 * **定位：只提供可信的兼容性证据。** 一份通过验签 / 信任根 / 有效期 / 撤销 /
 * 防回滚全部检查的档案，唯一效果 = 产出一条 `DataSource.RemoteCurrent` 的
 * [CompatProfile] 进入既有组合层 → PreFlight L1 资格门**照常全额判定**。
 * 它**不代替** `allows()` / G-7 / L1 / 用户确认 / 后端真实授权，不让原本不支持
 * 的操作变成可执行；档案不携带任何可执行内容（DC-027 纯数据红线）。
 *
 * 相对 DC-027 `abyss-compat-v1` 清单的增项（授权书 3.3 逐项）：Schema 版本 /
 * 唯一档案标识 / 适用设备范围 / 适用操作范围 / 结论与证据 / 证据来源与可信度 /
 * 有效期 / 签发者 / 数字签名（detached minisig）/ 密钥标识与算法版本 / 撤销状态 /
 * 防回滚版本（revision 单调）/ 冲突处理（同 profileId 不同内容拒收）。
 *
 * 解析纪律：`ignoreUnknownKeys = false`（未知字段即拒——不猜测）、全部字段
 * 构造后经 [validate] 逐项校验；任何异常路径都是拒绝，绝不降级成「当作有效」。
 */
@Serializable
data class SignedCompatProfile(
    /** Schema 标识兼版本：恒 [SCHEMA_ID]（新版本须开新 schema 域）。 */
    val schema: String,
    /** 唯一档案标识（`^[a-z0-9-]+$`；撤销 / 防回滚 / 冲突检测的键）。 */
    val profileId: String,
    /** 防回滚版本：同一 profileId 下单调不减；低于已接收高水位即拒。 */
    val revision: Int,
    /** 签发者标识（须在信任根允许集内——信息项，信任本身来自签名）。 */
    val issuer: String,
    /** 签发日期（ISO-8601 日期 `YYYY-MM-DD`）。 */
    val issuedAt: String,
    /** 生效日期（可空；非空时早于当前日期才有效）。 */
    val notBefore: String? = null,
    /** 失效日期（必填；到期即拒——档案不永久有效）。 */
    val expiresAt: String,
    /** 撤销标志：true = 本条为撤销墓碑（验签通过后仍不产出证据，并推进高水位）。 */
    val revoked: Boolean = false,
    /** 适用后端作用域（`BackendMetadata.id` 命名空间——root-su / shizuku-shell / …）。 */
    val adapterId: String,
    /** 适用操作范围（非空 operationId 列表——档案只为这些操作提供证据）。 */
    val operationScope: List<String>,
    /** 适用设备范围（档案侧 null = 显式通配；匹配由既有裁决器完成）。 */
    val deviceScope: DeviceScope,
    /** 兼容性结论：仅允许 `VERIFIED` / `UNSUPPORTED`（禁携 UNTESTED / PATCHED / UNKNOWN / THEORETICAL）。 */
    val verdict: String,
    /** 证据（来源 / 可信度 / 实测日期 / 备注）。 */
    val evidence: Evidence,
    /** 签名密钥标识（minisign keynum，16 位小写十六进制）——须与实际验签密钥一致。 */
    val keyId: String,
    /** 签名算法版本（本 schema 仅 `Ed25519`）。 */
    val algorithm: String = DEFAULT_ALGORITHM,
) {

    /** 设备范围（与 [CompatProfile] 字段同名同义——转换零推断）。 */
    @Serializable
    data class DeviceScope(
        val manufacturer: String,
        val model: String? = null,
        val fingerprintPattern: String? = null,
        val apiLevelMin: Int? = null,
        val apiLevelMax: Int? = null,
        val kernelBuild: String? = null,
    )

    /** 证据来源与可信度。 */
    @Serializable
    data class Evidence(
        /** 来源描述（如「维护者按公开机型数据编制 + 真机实测」）。 */
        val source: String,
        /** 可信度：仅 `HIGH` / `MEDIUM`（LOW 或其它一律拒收——可信度不足不签发）。 */
        val confidence: String,
        /** 实测日期（ISO-8601 日期）。 */
        val verificationDate: String,
        val notes: String? = null,
    )

    /** 逐字段校验（构造后、验签后各执行一次——fail-closed）；返回人话错误或 null。 */
    fun validate(): String? {
        if (schema != SCHEMA_ID) return "schema 版本不支持：$schema（仅 $SCHEMA_ID）"
        if (!PROFILE_ID_RE.matches(profileId)) return "profileId 形态违规：$profileId"
        if (revision <= 0) return "revision 必须为正整数：$revision"
        if (issuer.isBlank()) return "issuer 缺失"
        if (!ISO_DATE_RE.matches(issuedAt)) return "issuedAt 非 ISO 日期：$issuedAt"
        if (notBefore != null && !ISO_DATE_RE.matches(notBefore)) return "notBefore 非 ISO 日期：$notBefore"
        if (!ISO_DATE_RE.matches(expiresAt)) return "expiresAt 非 ISO 日期：$expiresAt"
        if (notBefore != null && notBefore > expiresAt) return "有效期区间非法：notBefore > expiresAt"
        if (!ADAPTER_ID_RE.matches(adapterId)) return "adapterId 形态违规：$adapterId"
        if (operationScope.isEmpty()) return "operationScope 不得为空（档案必须声明适用操作）"
        if (operationScope.any { !OPERATION_ID_RE.matches(it) }) return "operationScope 含非法 operationId"
        if (verdict != CompatibilityStatus.VERIFIED.name && verdict != CompatibilityStatus.UNSUPPORTED.name) {
            return "verdict 仅允许 VERIFIED / UNSUPPORTED：$verdict"
        }
        if (evidence.source.isBlank()) return "evidence.source 缺失"
        if (evidence.confidence !in ALLOWED_CONFIDENCE) return "evidence.confidence 可信度不足或非法：${evidence.confidence}"
        if (!ISO_DATE_RE.matches(evidence.verificationDate)) return "evidence.verificationDate 非 ISO 日期"
        if (verdict == CompatibilityStatus.VERIFIED.name && evidence.confidence != CONFIDENCE_HIGH) {
            return "VERIFIED 结论须 HIGH 可信度证据（MEDIUM 只可用于 UNSUPPORTED）"
        }
        if (!KEY_ID_RE.matches(keyId)) return "keyId 形态违规（16 位小写十六进制）：$keyId"
        if (algorithm != DEFAULT_ALGORITHM) return "algorithm 不支持：$algorithm（仅 $DEFAULT_ALGORITHM）"
        if (deviceScope.manufacturer.isBlank()) return "deviceScope.manufacturer 缺失"
        val min = deviceScope.apiLevelMin
        val max = deviceScope.apiLevelMax
        if (min != null && min <= 0) return "deviceScope.apiLevelMin 非正：$min"
        if (max != null && max <= 0) return "deviceScope.apiLevelMax 非正：$max"
        if (min != null && max != null && min > max) return "deviceScope API 区间非法：min=$min > max=$max"
        // 与 DC-027 v1 字段校验同口径（独立安全审查 MINOR：签名路径不得绕过 v1 校验——
        // 坏正则会在裁决器 Regex() 处抛异常；kernelBuild 坏形态同理）
        deviceScope.fingerprintPattern?.let { fp ->
            try {
                Regex("(?:$fp)$")
            } catch (e: Exception) {
                return "deviceScope.fingerprintPattern 非法正则：${e.message}"
            }
        }
        deviceScope.kernelBuild?.let { kb ->
            if (!CompatManifestParser.kernelBuildWellFormed(kb)) return "deviceScope.kernelBuild 坏形态（M.m / M.m.p 数值形态或完整 release 串）：$kb"
        }
        if ((evidence.notes?.length ?: 0) > 200) return "evidence.notes 超 200 字符"
        return null
    }

    /** 本档案是否为指定操作提供证据（operationScope 精确匹配）。 */
    fun covers(operationId: String): Boolean = operationId in operationScope

    /**
     * 转换为既有 [CompatProfile]（组合层输入）——字段同名同义，零推断。
     * 仅应由验证器在全部检查通过后调用（`internal` 由同模块验证器消费）。
     */
    internal fun toCompatProfile(): CompatProfile = CompatProfile(
        profileId = profileId,
        manufacturer = deviceScope.manufacturer,
        model = deviceScope.model,
        fingerprintPattern = deviceScope.fingerprintPattern,
        apiLevelMin = deviceScope.apiLevelMin,
        apiLevelMax = deviceScope.apiLevelMax,
        kernelBuild = deviceScope.kernelBuild,
        patchedAfter = null,
        adapterId = adapterId,
        adapterVersion = revision.toString(),
        status = CompatibilityStatus.valueOf(verdict),
        verificationDate = evidence.verificationDate,
        notes = evidence.notes,
    )

    companion object {
        const val SCHEMA_ID: String = "abyss-compat-signed-v1"
        const val DEFAULT_ALGORITHM: String = "Ed25519"
        const val CONFIDENCE_HIGH: String = "HIGH"
        const val CONFIDENCE_MEDIUM: String = "MEDIUM"
        val ALLOWED_CONFIDENCE: Set<String> = setOf(CONFIDENCE_HIGH, CONFIDENCE_MEDIUM)
        val PROFILE_ID_RE: Regex = Regex("^[a-z0-9-]{1,64}$")
        val OPERATION_ID_RE: Regex = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
        val ADAPTER_ID_RE: Regex = Regex("^[a-z0-9-]{1,64}$")
        val KEY_ID_RE: Regex = Regex("^[0-9a-f]{16}$")
        val ISO_DATE_RE: Regex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    }
}
