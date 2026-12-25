package com.abyss.tools.feature.downloader.engine

/**
 * N-DL-006 —— 下载产物「安装」衔接的**纯策略**（任务卡按钮 / 完成通知动作 / 仓储入口
 * 共用同一判据，Android 侧只负责触发与展示）。
 *
 * fail-closed 口径：
 *  - 未到 [DownloadPhase.COMPLETED] 不安装（在途 / 暂停 / 失败 / 取消一律拒）；
 *  - 非 `.apk` 不安装（其它文件继续走「打开 / 分享」）；
 *  - [VerifyState.UNVERIFIED]（崩溃窗口完成件，**无校验依据**）不安装 —— 不把
 *    「不知道对不对」的文件塞进系统安装器（可重新下载后再装）；
 *  - 产物文件缺失 / 安装网关未装配不安装。
 *
 * 本策略只管「能不能装」；同签名门禁、用户确认转发、结果等待全在
 * [com.abyss.tools.core.update.ApkInstallGateway] 实现里（宿主 PackageInstaller 通道）。
 */
object ApkInstallPolicy {

    /** 文件名是否为 APK（大小写不敏感）。 */
    fun isApk(fileName: String): Boolean = fileName.endsWith(".apk", ignoreCase = true)

    /**
     * 返回拒绝原因（人话，可直接展示）；null = 可交给系统安装通道。
     *
     * @param fileExists 产物文件是否落地（调用方用 [TaskSnapshot] 之外的 IO 读真值，默认 true）
     * @param installerReady 安装网关是否已装配（默认 true）
     */
    fun refusal(
        snapshot: TaskSnapshot,
        fileExists: Boolean = true,
        installerReady: Boolean = true,
    ): String? = when {
        snapshot.state != DownloadPhase.COMPLETED -> "任务未完成，不能安装"
        !isApk(snapshot.fileName) -> "不是 APK 文件"
        snapshot.verifyState == VerifyState.UNVERIFIED -> "文件无校验依据，已拒绝安装"
        !fileExists -> "安装文件不存在"
        !installerReady -> "安装通道未装配"
        else -> null
    }

    /** 任务卡是否展示「安装」按钮（只看快照；文件 / 网关在点击时由仓储再校验）。 */
    fun canOffer(snapshot: TaskSnapshot): Boolean = refusal(snapshot) == null
}