package com.abyss.tools.feature.appupdate

/**
 * 安装管线的阶段（纯 Kotlin，页面按阶段如实显示进度，不编造阶段）。
 *
 * 阶段只由 [AppUpdateInstaller] 在真实推进到对应步骤时上报：页面看到的
 * 「正在核对签名」一定意味着下载已经完成并通过体量与摘要校验。
 */
sealed interface InstallStage {
    /** 正在下载：已接收字节 / 总字节（总字节未知时为 -1）。 */
    data class Downloading(val receivedBytes: Long, val totalBytes: Long) : InstallStage

    /** 下载完成，正在做包名归属与签名证书比对。 */
    data object Verifying : InstallStage

    /** 已提交系统安装器，等待系统确认页与最终结果。 */
    data object Installing : InstallStage

    /** 系统回报安装成功。 */
    data object Done : InstallStage
}
