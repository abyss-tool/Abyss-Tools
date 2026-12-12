package com.abyss.tools.nexus

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * AIDL 取权凭证（DC-021 Parcelable 形态）。
 *
 * 字段顺序与 `NexusSessionGrantData.aidl` 声明严格一致；`scope` 不进入
 * Parcelable（作用域由签发侧策略决定，防跨进程篡改）。契约实现位于
 * :core:linux-runtime（本仓 AIDL 唯一落点），映射扩展在 :app 侧。
 */
@Parcelize
data class NexusSessionGrantData(
    val grantId: String,
    val certDigest: String,
    val uid: Int,
    val packageName: String,
    val capabilities: IntArray,
    val issuedAtEpochMs: Long,
    val ttlMs: Long,
) : Parcelable
