package com.abyss.tools.core.privilege

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * abyss-nexus-grant-v1 契约（DC-021）。
 *
 * 双形态之一：审计 JSON（落盘 / 诊断导出）。AIDL Parcelable 是另一形态，
 * 字段一一对应。任何解析或校验失败一律 fail-closed，绝不猜测或静默补全。
 */
object GrantContract {
    const val SCHEMA: String = "abyss-nexus-grant-v1"

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    @Serializable
    private data class GrantJson(
        @SerialName("schema") val schema: String,
        @SerialName("grantId") val grantId: String,
        @SerialName("certDigest") val certDigest: String,
        @SerialName("uid") val uid: Int,
        @SerialName("packageName") val packageName: String,
        @SerialName("capabilities") val capabilities: List<Int>,
        @SerialName("issuedAtEpochMs") val issuedAtEpochMs: Long,
        @SerialName("ttlMs") val ttlMs: Long,
        @SerialName("scope") val scope: String = "host",
    )

    /**
     * 解析并校验审计 JSON。
     *
     * @param nowEpochMs 当前时刻；用于拒绝已过期凭证。传 0 表示跳过过期检查
     *        （仅用于夹具往返测试，运行时不得这样调用）。
     */
    fun parse(text: String, nowEpochMs: Long): Result<NexusGrant> {
        val raw = try {
            json.decodeFromString(GrantJson.serializer(), text)
        } catch (e: SerializationException) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_SCHEMA, "JSON 解析失败：${e.message}"))
        } catch (e: IllegalArgumentException) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_SCHEMA, "JSON 解析失败：${e.message}"))
        }
        if (raw.schema != SCHEMA) {
            return Result.failure(
                NexusGrantException(GrantErrorCode.BAD_SCHEMA, "schema 必须是 $SCHEMA，实际 ${raw.schema}"),
            )
        }
        if (!GrantId.isValid(raw.grantId)) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_GRANT_ID, "grantId 形态非法"))
        }
        if (!CertDigest.isValid(raw.certDigest)) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_CERT, "certDigest 非 64 位小写十六进制"))
        }
        if (raw.uid < 0) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_UID, "uid 不能为负"))
        }
        if (raw.packageName.isBlank()) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_PACKAGE, "packageName 不能为空"))
        }
        val caps = NexusCapability.fromCodes(raw.capabilities.toIntArray())
            ?: return Result.failure(NexusGrantException(GrantErrorCode.BAD_CAP, "capabilities 为空或含未知序号"))
        if (raw.ttlMs <= 0 || raw.ttlMs > NexusGrantIssuer.MAX_TTL_MS) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_CAP, "ttlMs 必须在 (0, ${NexusGrantIssuer.MAX_TTL_MS}]"))
        }
        if (raw.issuedAtEpochMs <= 0) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_CAP, "issuedAtEpochMs 必须为正"))
        }
        if (raw.scope !in SCOPES) {
            return Result.failure(NexusGrantException(GrantErrorCode.BAD_CAP, "scope 非法：${raw.scope}"))
        }
        val grant = NexusGrant(
            grantId = raw.grantId,
            certDigest = raw.certDigest,
            uid = raw.uid,
            packageName = raw.packageName,
            capabilities = caps,
            issuedAtEpochMs = raw.issuedAtEpochMs,
            ttlMs = raw.ttlMs,
        )
        if (nowEpochMs > 0 && grant.isExpired(nowEpochMs)) {
            return Result.failure(NexusGrantException(GrantErrorCode.EXPIRED, "grant 已过期"))
        }
        return Result.success(grant)
    }

    /** 序列化为审计 JSON（scope 固定 host，由签发侧决定，不接受外部覆盖）。 */
    fun toJson(grant: NexusGrant, scope: String = "host"): String {
        require(scope in SCOPES) { "scope 非法：$scope" }
        val raw = GrantJson(
            schema = SCHEMA,
            grantId = grant.grantId,
            certDigest = grant.certDigest,
            uid = grant.uid,
            packageName = grant.packageName,
            capabilities = NexusCapability.codesOf(grant.capabilities).toList(),
            issuedAtEpochMs = grant.issuedAtEpochMs,
            ttlMs = grant.ttlMs,
            scope = scope,
        )
        return json.encodeToString(GrantJson.serializer(), raw)
    }

    private val SCOPES = setOf("sandbox", "host", "plugin")
}
