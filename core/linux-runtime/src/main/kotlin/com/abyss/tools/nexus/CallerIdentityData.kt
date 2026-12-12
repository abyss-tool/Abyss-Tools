package com.abyss.tools.nexus

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** AIDL 调用方身份（uid / 包名 / 签名证书摘要）。契约实现位于 :core:linux-runtime。 */
@Parcelize
data class CallerIdentityData(
    val uid: Int,
    val packageName: String,
    val certDigest: String,
) : Parcelable
