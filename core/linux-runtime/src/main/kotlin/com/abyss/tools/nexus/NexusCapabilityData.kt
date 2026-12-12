package com.abyss.tools.nexus

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** AIDL 能力集合（序号数组；未知序号 fail-closed）。契约实现位于 :core:linux-runtime。 */
@Parcelize
data class NexusCapabilityData(
    val capabilities: IntArray,
) : Parcelable
