package com.abyss.tools.feature.appupdate

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.abyss.tools.core.update.Digests
import java.io.File
import java.io.IOException

/**
 * 签名证书读取（Android 薄层）—— 把 PackageManager 的签名信息换算成 SHA-256 指纹集合。
 *
 * 口径（与 :app 的 PackageInstallerApkGateway / feature:guard 的 GuardScanEngine 同款）：
 *  - API 28+ 用 `GET_SIGNING_CERTIFICATES` 读 `signingInfo.apkContentsSigners`（当前签名者）；
 *  - API 26 / 27 退回 `GET_SIGNATURES` 读 `signatures`（这两个版本没有 SigningInfo）；
 *  - 只取**当前签名者**，不采信签名历史（理由见 [SignatureGate]）。
 *
 * 诚实边界：`getPackageArchiveInfo` 只解析签名块里的证书，不验证签名链的密码学正确性
 * —— 那一步由系统安装器在提交安装时完成。本层回答的问题只有一个：「这张证书和
 * 已装应用的是不是同一张」。
 *
 * 指纹 = `SHA-256(证书 DER 字节)` 的小写十六进制，经 `core:update` 的 `Digests` 计算
 * （全仓摘要单一实现）。
 */
@Suppress("DEPRECATION") // GET_SIGNATURES 与 Int 形态的 getPackageArchiveInfo：26 / 27 全版本可用
object ApkSignatureReader {

    /** 待装 APK 的归档信息（解析自签名块之前的包清单）。 */
    data class ArchiveInfo(
        val packageName: String,
        val versionCode: Long,
        val versionName: String?,
        /** 当前签名者的 SHA-256 指纹；空集 = 未签名或签名块不可读。 */
        val signerSha256: Set<String>,
    )

    private fun signatureFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    /** 已装应用的当前签名者指纹；未安装或不可读返回空集（调用方按 fail-closed 处理）。 */
    fun installedSignerSha256(pm: PackageManager, packageName: String): Set<String> {
        val info = try {
            pm.getPackageInfo(packageName, signatureFlags())
        } catch (_e: PackageManager.NameNotFoundException) {
            return emptySet()
        }
        return fingerprintsOf(info)
    }

    /** 读取待装 APK 的包名 / 版本号 / 签名者指纹；读不出即失败（人话原因）。 */
    fun readArchive(pm: PackageManager, apk: File): Result<ArchiveInfo> = runCatching {
        val info = pm.getPackageArchiveInfo(apk.path, signatureFlags())
            ?: throw IOException("无法读取 APK 包信息（文件损坏或不是有效安装包）")
        val packageName = info.packageName
        if (packageName.isBlank()) throw IOException("APK 缺少包名，已拒绝")
        ArchiveInfo(
            packageName = packageName,
            versionCode = versionCodeOf(info),
            versionName = info.versionName,
            signerSha256 = fingerprintsOf(info),
        )
    }

    private fun fingerprintsOf(info: PackageInfo): Set<String> =
        currentSignersOf(info).map { Digests.sha256(it.toByteArray()) }.toSet()

    private fun currentSignersOf(info: PackageInfo): Array<Signature> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: emptyArray()
        } else {
            info.signatures ?: emptyArray()
        }

    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
}
