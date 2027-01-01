package com.abyss.tools.feature.appupdate

/**
 * 签名证书比对裁决（纯 JVM）。
 *
 * 指纹 = 签名证书字节的 SHA-256（64 位小写十六进制），由 Android 侧读取后传入；
 * 本对象只做集合裁决，不碰 PackageManager —— 规则可以零设备单测。
 *
 * fail-closed 规则：待装 APK 与已装应用的**当前签名者指纹集合**必须完全相等。
 *  - 任一侧读不到签名 → [Unreadable]（不是「一致」，不能放行）；
 *  - 集合不相等（含多签名者数量不同）→ [Mismatch]，页面并列展示两枚指纹；
 *  - 只比当前签名者、不采信签名历史：密钥轮换后的更新会被拒绝，这是有意的保守
 *    选择 —— 采信历史等于放行已退役的旧密钥，轮换场景请用户在发布页手动安装。
 */
sealed interface SignatureVerdict {

    /** 指纹集合完全一致，允许进入安装通道。 */
    data class Match(val fingerprints: Set<String>) : SignatureVerdict

    /** 指纹不一致，拒绝安装；两侧指纹原样带回供页面并列展示。 */
    data class Mismatch(
        val installed: Set<String>,
        val archive: Set<String>,
    ) : SignatureVerdict

    /** 任一侧读不到签名，拒绝安装（无法比对 ≠ 一致）。 */
    data class Unreadable(val reason: Reason) : SignatureVerdict

    enum class Reason {
        /** 待装 APK 没有签名信息（未签名构建或签名块不可读）。 */
        ARCHIVE_UNSIGNED,

        /** 已装应用的签名不可读。 */
        INSTALLED_UNREADABLE,
    }
}

object SignatureGate {

    fun compare(installed: Set<String>, archive: Set<String>): SignatureVerdict = when {
        archive.isEmpty() -> SignatureVerdict.Unreadable(SignatureVerdict.Reason.ARCHIVE_UNSIGNED)
        installed.isEmpty() -> SignatureVerdict.Unreadable(SignatureVerdict.Reason.INSTALLED_UNREADABLE)
        archive == installed -> SignatureVerdict.Match(installed)
        else -> SignatureVerdict.Mismatch(installed = installed, archive = archive)
    }

    /** 指纹的屏幕形态：大写、每两位一组、冒号分隔（与 apksigner 输出同形，便于人工核对）。 */
    fun display(fingerprint: String): String =
        fingerprint.uppercase().chunked(2).joinToString(":")
}
