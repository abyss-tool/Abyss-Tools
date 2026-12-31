package com.abyss.tools.core.device.parse

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * U5 · abyss-compat-v1 契约解析与校验（DC-027 §2/§3/§4 fail-closed 矩阵 · C4 闭合原则）。
 *
 * 纪律：ignoreUnknownKeys 前向兼容（DC-026 §5 同款——未知字段不拒）；已知字段值域
 * 违规一律拒整档（坏条目不得部分放行）；错误码有且仅有一个（矩阵闭合）。
 * minApp 的宿主版本比较在装配层（P5），本层只验 SemVer 形态（C6 / D-7）。
 */
object CompatManifestParser {

    const val SCHEMA = "abyss-compat-v1"

    /** P10-B（DC-027 0.5）：v2 在 v1 字段之上新增可选 SoC / GPU 家族 / Android 版本维度；v1 仍可读。 */
    const val SCHEMA_V2 = "abyss-compat-v2"
    val SCHEMAS: Set<String> = setOf(SCHEMA, SCHEMA_V2)

    /** v2 专属字段名（v1 清单携带即拒——schema 字符串即契约版本，不得混用）。 */
    private val V2_FIELDS = listOf("socFamily", "gpuFamily", "androidRelease")
    private val SOC_FAMILIES = com.abyss.tools.core.device.identification.SocFamily.entries.filter { it != com.abyss.tools.core.device.identification.SocFamily.UNKNOWN }.map { it.name }.toSet()
    private val GPU_FAMILIES = com.abyss.tools.core.device.identification.GpuFamily.entries.filter { it != com.abyss.tools.core.device.identification.GpuFamily.UNKNOWN }.map { it.name }.toSet()
    private val RELEASE_RE = Regex("""\d+(\.\d+)?""")

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class ManifestDto(
        val schema: String,
        val revision: Int,
        val generatedAt: String,
        val minApp: String,
        val profiles: List<ProfileDto>, // 空数组合法（= 无已知档案，全部设备 UNKNOWN）；键缺失即拒（§2）
    )

    /**
     * 结构探针：任一 profile 对象携带 v2 键即为 true（DTO 以 ignoreUnknownKeys 解码，v1 清单里的 v2 键
     * 会被静默忽略——所以必须另做键在场检查；本函数只在 DTO 解码成功后调用，解析失败按无 v2 键处理）。
     */
    private fun carriesV2Fields(text: String): Boolean {
        val tree = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return false // 理由：解码已成功，此处解析失败只可能来自并发改动输入——按无 v2 键交由后续矩阵裁决
        val profiles = (tree as? kotlinx.serialization.json.JsonObject)?.get("profiles") as? kotlinx.serialization.json.JsonArray ?: return false
        return profiles.any { element ->
            val obj = element as? kotlinx.serialization.json.JsonObject
            obj != null && V2_FIELDS.any { obj.containsKey(it) }
        }
    }

    @Serializable
    private data class ProfileDto(
        val profileId: String,
        val manufacturer: String,
        val model: String? = null,
        val fingerprintPattern: String? = null,
        val apiLevelMin: Int? = null,
        val apiLevelMax: Int? = null,
        val kernelBuild: String? = null,
        val patchedAfter: String? = null,
        val adapterId: String,
        val adapterVersion: String,
        val compatibilityStatus: String,
        val verificationDate: String? = null,
        val notes: String? = null,
        val socFamily: String? = null,
        val gpuFamily: String? = null,
        val androidRelease: String? = null,
    )

    data class Manifest(
        val schema: String,
        val revision: Int,
        val generatedAt: String,
        val minApp: String,
        val profiles: List<CompatProfile>,
    )

    /**
     * @param cachedRevision 本地缓存 revision（防降级比对；null = 无缓存）。
     * @param expectedSchema 调用方所在 schema 域（档案链按自身域校验；null = 接受 v1 / v2 任一）。
     * @throws CompatValidationException 拒整档（人话 reason）。
     */
    fun parseAndValidate(text: String, cachedRevision: Int? = null, expectedSchema: String? = null): Manifest {
        val dto = try {
            json.decodeFromString<ManifestDto>(text)
        } catch (e: SerializationException) {
            throw CompatValidationException(
                CompatErrorCode.E_COMPAT_SCHEMA,
                "schema 不符 / 结构坏 JSON / profiles 缺失：${e.message}",
            )
        } catch (e: IllegalArgumentException) {
            throw CompatValidationException(
                CompatErrorCode.E_COMPAT_SCHEMA,
                "结构坏 JSON：${e.message}",
            )
        }
        if (dto.schema !in SCHEMAS) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_SCHEMA, "schema 应为 $SCHEMAS 之一，实际 ${dto.schema}")
        }
        if (expectedSchema != null && dto.schema != expectedSchema) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_SCHEMA, "schema 应为 $expectedSchema（当前档案链域），实际 ${dto.schema}")
        }
        if (dto.schema == SCHEMA && carriesV2Fields(text)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_SCHEMA, "abyss-compat-v1 清单禁携 v2 字段（socFamily / gpuFamily / androidRelease）")
        }
        if (dto.revision <= 0) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_DOWNGRADE, "revision 非正数：${dto.revision}")
        }
        if (cachedRevision != null && dto.revision < cachedRevision) {
            throw CompatValidationException(
                CompatErrorCode.E_COMPAT_DOWNGRADE,
                "revision ${dto.revision} 低于本地缓存 $cachedRevision（防降级）",
            )
        }
        if (!SEMVER_RE.matches(dto.minApp)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VERSION, "minApp 形态违规：${dto.minApp}")
        }
        val ids = HashSet<String>()
        val profiles = dto.profiles.map { p ->
            validateProfile(p, ids)
            CompatProfile(
                profileId = p.profileId,
                manufacturer = p.manufacturer,
                model = p.model,
                fingerprintPattern = p.fingerprintPattern,
                apiLevelMin = p.apiLevelMin,
                apiLevelMax = p.apiLevelMax,
                kernelBuild = p.kernelBuild,
                patchedAfter = p.patchedAfter,
                adapterId = p.adapterId,
                adapterVersion = p.adapterVersion,
                status = CompatibilityStatus.valueOf(p.compatibilityStatus),
                verificationDate = p.verificationDate,
                notes = p.notes,
                socFamily = p.socFamily,
                gpuFamily = p.gpuFamily,
                androidRelease = p.androidRelease,
            )
        }
        return Manifest(dto.schema, dto.revision, dto.generatedAt, dto.minApp, profiles)
    }

    private fun validateProfile(p: ProfileDto, ids: MutableSet<String>) {
        if (!PROFILE_ID_RE.matches(p.profileId) || !ids.add(p.profileId)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_PROFILE_ID, "profileId 形态违规或重复：${p.profileId}")
        }
        if (p.manufacturer.isBlank()) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "manufacturer 为空：${p.profileId}")
        }
        // 理由：valueOf 对越界字符串抛 IllegalArgumentException——此处捕获仅为了
        // 换成 fail-closed 人话错误码 E_COMPAT_ENUM 拒整档，不是静默吞错（C-001b）
        val status = runCatching { CompatibilityStatus.valueOf(p.compatibilityStatus) }
            .getOrElse { throw CompatValidationException(CompatErrorCode.E_COMPAT_ENUM, "枚举越界：${p.compatibilityStatus}") }
        if (status !in DECLARABLE) {
            throw CompatValidationException(
                CompatErrorCode.E_COMPAT_ENUM,
                "compatibilityStatus 禁携 ${status}（仅 VERIFIED / THEORETICAL / UNSUPPORTED）",
            )
        }
        if (p.notes != null && p.notes.length > 200) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "notes 超 200 字符：${p.profileId}")
        }
        if (p.apiLevelMin != null && p.apiLevelMin <= 0) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "apiLevelMin 非正：${p.profileId}")
        }
        if (p.apiLevelMax != null && p.apiLevelMax <= 0) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "apiLevelMax 非正：${p.profileId}")
        }
        if (p.apiLevelMin != null && p.apiLevelMax != null && p.apiLevelMin > p.apiLevelMax) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "apiLevel 区间倒挂：${p.profileId}")
        }
        if (p.patchedAfter != null && !DATE_RE.matches(p.patchedAfter)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_DATE, "patchedAfter 日期形态违规：${p.profileId}")
        }
        if (status == CompatibilityStatus.UNSUPPORTED && p.patchedAfter != null) {
            throw CompatValidationException(
                CompatErrorCode.E_COMPAT_VALUE,
                "UNSUPPORTED 条目禁携 patchedAfter（C5 / P2A-D-5）：${p.profileId}",
            )
        }
        if (p.verificationDate != null && !DATE_RE.matches(p.verificationDate)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_DATE, "verificationDate 日期形态违规：${p.profileId}")
        }
        if (!SEMVER_RE.matches(p.adapterVersion)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VERSION, "adapterVersion 形态违规：${p.profileId}")
        }
        if (p.fingerprintPattern != null) {
            try {
                Regex("(?:${p.fingerprintPattern})$")
            } catch (e: Exception) {
                throw CompatValidationException(
                    CompatErrorCode.E_COMPAT_VALUE,
                    "fingerprintPattern 非法正则（C1）：${p.profileId}：${e.message}",
                )
            }
        }
        if (p.kernelBuild != null && !kernelBuildWellFormed(p.kernelBuild)) {
            throw CompatValidationException(
                CompatErrorCode.E_COMPAT_VALUE,
                "kernelBuild 坏形态（C3′：M.m / M.m.p 数值形态或完整 release 串）：${p.profileId}：${p.kernelBuild}",
            )
        }
        // ── v2 维度值域（DC-027 0.5）：枚举名须在册且非 UNKNOWN；Android 版本为数值段形态 ──
        if (p.socFamily != null && p.socFamily !in SOC_FAMILIES) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "socFamily 取值越界：${p.profileId}：${p.socFamily}")
        }
        if (p.gpuFamily != null && p.gpuFamily !in GPU_FAMILIES) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "gpuFamily 取值越界：${p.profileId}：${p.gpuFamily}")
        }
        if (p.androidRelease != null && !RELEASE_RE.matches(p.androidRelease)) {
            throw CompatValidationException(CompatErrorCode.E_COMPAT_VALUE, "androidRelease 形态违规（\\d+(\\.\\d+)?）：${p.profileId}：${p.androidRelease}")
        }
    }

    /** C3′ / R-5c：数值形态 M.m / M.m.p，或非空无空白的完整 release 串。 */
    internal fun kernelBuildWellFormed(kb: String): Boolean {
        if (kb.isBlank() || kb != kb.trim()) return false
        if (NUMERIC_KERNEL_RE.matches(kb)) return true
        // 完整串：非纯数字/点（否则应由数值形态覆盖），无空白
        if (kb.any { it.isWhitespace() }) return false
        return !kb.all { it.isDigit() || it == '.' } || NUMERIC_KERNEL_RE.matches(kb)
    }

    internal val NUMERIC_KERNEL_RE = Regex("""\d+\.\d+(\.\d+)?""")
    private val PROFILE_ID_RE = Regex("""^[a-z0-9-]+$""")
    private val SEMVER_RE = Regex("""\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?""")
    private val DATE_RE = Regex("""\d{4}-\d{2}-\d{2}""")
    private val DECLARABLE = setOf(CompatibilityStatus.VERIFIED, CompatibilityStatus.THEORETICAL, CompatibilityStatus.UNSUPPORTED)
}
