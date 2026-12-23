package com.abyss.tools.feature.clipboard

import com.abyss.tools.core.shell.ClipboardChannelState

/** 当前生效的捕获档位（两档如实标注，页面只显示这一份事实）。 */
enum class CaptureTier {
    /** Shizuku 用户服务在 shell / root uid 下监听，应用退到后台也在记录。 */
    BACKGROUND,

    /** 应用进程自己的 ClipboardManager 监听，只在页面可见时有效。 */
    FOREGROUND,

    /** 没有任何一档在记录。 */
    OFF,
}

/**
 * 捕获状态：[tier] 是当前真实档位，[headline] 是给人看的一句话，
 * [degradeReason] 在「后台记录已打开但没有生效」时给出人话原因（null = 无降级）。
 */
data class CaptureStatus(
    val tier: CaptureTier,
    val headline: String,
    val degradeReason: String?,
)

/**
 * 捕获档位裁决内核（纯函数，可单测）。
 *
 * 裁决顺序：远端服务在运行 → 后台档；否则页面可见 → 前台档；否则未记录。
 * 「后台记录」开关打开但服务没起来时，无论处于哪一档都带上降级原因 ——
 * 页面据此横幅说明，绝不把后台档显示成可用。
 */
object ClipboardCapturePolicy {

    fun resolve(
        pageVisible: Boolean,
        backgroundEnabled: Boolean,
        channel: ClipboardChannelState,
    ): CaptureStatus {
        val degrade = if (backgroundEnabled) degradeReason(channel) else null
        return when {
            channel is ClipboardChannelState.Running -> CaptureStatus(
                tier = CaptureTier.BACKGROUND,
                headline = "后台记录中（Shizuku 用户服务 · uid ${channel.uid}）",
                degradeReason = null,
            )

            pageVisible -> CaptureStatus(
                tier = CaptureTier.FOREGROUND,
                headline = "前台记录中（仅本页可见时）",
                degradeReason = degrade,
            )

            else -> CaptureStatus(
                tier = CaptureTier.OFF,
                headline = "当前未记录",
                degradeReason = degrade,
            )
        }
    }

    /** 后台通道没有生效的人话原因；服务运行中返回 null。 */
    fun degradeReason(channel: ClipboardChannelState): String? = when (channel) {
        is ClipboardChannelState.Running -> null
        ClipboardChannelState.Starting -> "后台服务启动中，暂按前台记录"
        ClipboardChannelState.Idle -> "后台服务未启动"
        is ClipboardChannelState.Unavailable -> "后台记录不可用：${channel.reason}"
        is ClipboardChannelState.Failed -> "后台记录失败：${channel.reason}"
    }
}
