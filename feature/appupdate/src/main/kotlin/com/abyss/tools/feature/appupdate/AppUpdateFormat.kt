package com.abyss.tools.feature.appupdate

import java.util.Locale

/** 页面展示用的纯函数（纯 JVM，可单测；不依赖 Compose 与主题类型）。 */
object AppUpdateFormat {

    /** 版本判定结论的屏幕用语；null = 没有可比对的已装应用（未关联或已卸载）。 */
    fun verdictLabel(verdict: VersionVerdict?): String = when (verdict) {
        null -> "未关联已装应用"
        is VersionVerdict.Decided -> when (verdict.relation) {
            VersionVerdict.Relation.UPDATE_AVAILABLE -> "有新版本"
            VersionVerdict.Relation.UP_TO_DATE -> "已是最新"
            VersionVerdict.Relation.INSTALLED_NEWER -> "已装版本更新"
        }
        is VersionVerdict.NeedsManualCheck -> "需人工判断"
    }

    /** 需人工判断时的原因说明（并列两个版本字符串，由人对照）。 */
    fun manualCheckReason(verdict: VersionVerdict.NeedsManualCheck): String = when (verdict.reason) {
        VersionVerdict.ManualReason.INSTALLED_NOT_SEMVER -> "已装版本号不是语义化版本"
        VersionVerdict.ManualReason.TAG_NOT_SEMVER -> "Release 标签不是语义化版本"
        VersionVerdict.ManualReason.BOTH_NOT_SEMVER -> "两个版本号都不是语义化版本"
    }

    /** 安装阶段的屏幕用语。 */
    fun stageLabel(stage: InstallStage): String = when (stage) {
        is InstallStage.Downloading ->
            if (stage.totalBytes > 0) {
                "正在下载 ${formatBytes(stage.receivedBytes)} / ${formatBytes(stage.totalBytes)}"
            } else {
                "正在下载，已接收 ${formatBytes(stage.receivedBytes)}"
            }
        InstallStage.Verifying -> "正在核对包名与签名证书"
        InstallStage.Installing -> "已提交系统安装器，请在系统确认页点安装"
        InstallStage.Done -> "安装成功"
    }

    /** 字节的人话形态（B / KB / MB / GB，一位小数）。 */
    fun formatBytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var number = value.toDouble()
        var unit = 0
        while (number >= 1024 && unit < units.lastIndex) {
            number /= 1024
            unit++
        }
        return if (unit == 0) {
            "$value ${units[0]}"
        } else {
            String.format(Locale.ROOT, "%.1f %s", number, units[unit])
        }
    }
}
