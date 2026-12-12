package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant

/**
 * AIDL Parcelable ↔ 纯 JVM 模型映射（:app 侧）。
 *
 * 契约数据类在 :core:linux-runtime（AIDL 唯一落点），映射留在 :app 以免
 * core:linux-runtime 反向依赖 core:privilege；字段一一对应，未知能力序号
 * 一律返回 null（fail-closed）。
 */
fun CallerIdentityData.toModel(): CallerIdentity = CallerIdentity(uid, packageName, certDigest)

fun CallerIdentity.toParcel(): CallerIdentityData = CallerIdentityData(uid, packageName, certDigest)

fun Set<NexusCapability>.toParcel(): NexusCapabilityData =
    NexusCapabilityData(NexusCapability.codesOf(this))

fun NexusCapabilityData.toCaps(): Set<NexusCapability>? = NexusCapability.fromCodes(capabilities)

fun Set<NexusCapability>.toRuntimeCaps(): IntArray = NexusCapability.codesOf(this)

fun NexusSessionGrantData.toGrant(): NexusGrant? {
    val caps = NexusCapability.fromCodes(capabilities) ?: return null
    return NexusGrant(
        grantId = grantId,
        certDigest = certDigest,
        uid = uid,
        packageName = packageName,
        capabilities = caps,
        issuedAtEpochMs = issuedAtEpochMs,
        ttlMs = ttlMs,
    )
}

fun NexusGrant.toParcel(): NexusSessionGrantData = NexusSessionGrantData(
    grantId = grantId,
    certDigest = certDigest,
    uid = uid,
    packageName = packageName,
    capabilities = NexusCapability.codesOf(capabilities),
    issuedAtEpochMs = issuedAtEpochMs,
    ttlMs = ttlMs,
)
