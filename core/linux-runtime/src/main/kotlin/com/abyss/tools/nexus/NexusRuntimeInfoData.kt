package com.abyss.tools.nexus

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** AIDL 运行时快照（pid / uid / nice-name / 相位 / 能力位）。契约实现位于 :core:linux-runtime。 */
@Parcelize
data class NexusRuntimeInfoData(
    val pid: Int,
    val uid: Int,
    val niceName: String,
    val alive: Boolean,
    val phase: String,
    val capabilities: IntArray,
) : Parcelable
