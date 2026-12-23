package com.abyss.tools.feature.appupdate

import android.content.pm.PackageManager
import com.abyss.tools.core.update.ApkInstallGateway
import com.abyss.tools.core.update.InstallExpectation
import java.io.File
import java.util.Locale

/**
 * 「下载 → 归属与签名门禁 → 安装」的编排（Android 薄层，阻塞；调用方切 IO 线程）。
 *
 * 安装通道复用既有的 [ApkInstallGateway]（:app 的 PackageInstaller 会话实现，含系统
 * 确认页转发与结果等待），本类不另造安装路径。进入安装通道之前依次过三道门，
 * 任一不过即删除下载文件并以人话失败：
 *  1. 签名基线存在：跟踪源已关联应用，且该应用的签名可读；
 *  2. 包名归属：APK 的包名必须等于被跟踪的应用（防「仓库里发了别的应用」）；
 *  3. 签名一致：APK 当前签名者指纹集合必须与已装应用完全相等（[SignatureGate]），
 *     不一致时把两枚指纹都写进错误信息供用户核对。
 *
 * 提交安装时附带 [InstallExpectation]：网关在会话提交前会再次核对待装包的
 * versionCode 不低于在装版本（防降级）与签名证书指纹（单签名者时），与本类的
 * 门禁互为纵深。
 */
class AppUpdateInstaller(
    private val pm: PackageManager,
    private val api: GitHubReleaseApi,
    private val installGateway: ApkInstallGateway,
    private val cacheDir: File,
) {

    /**
     * @param anchor Release 数据的实际来源仓库（仓库改名时为跳转后的新名），资产归属按它校验
     * @param asset 用户选定的 APK 资产（须属于同一份 Release 数据）
     */
    fun install(
        anchor: SourceRef,
        tracked: TrackedSource,
        asset: ReleaseAsset,
        onStage: (InstallStage) -> Unit,
        isCancelled: () -> Boolean = { false },
    ): Result<Unit> = runCatching {
        val packageName = tracked.packageName
            ?: throw IllegalStateException(
                "该跟踪源未关联已装应用，没有签名可比对，不提供一键安装（可在发布页手动安装）",
            )
        val installed = ApkSignatureReader.installedSignerSha256(pm, packageName)
        if (installed.isEmpty()) {
            throw IllegalStateException(
                "无法读取 $packageName 的签名（应用可能已卸载），没有签名基线，已拒绝安装",
            )
        }
        val dest = File(File(cacheDir, CACHE_DIR_NAME), downloadFileName(anchor, asset))
        try {
            api.downloadAsset(anchor, asset, dest, onProgress = { received, total ->
                onStage(InstallStage.Downloading(received, total))
            }, isCancelled = isCancelled)

            onStage(InstallStage.Verifying)
            val archive = ApkSignatureReader.readArchive(pm, dest).getOrThrow()
            if (archive.packageName != packageName) {
                throw SecurityException(
                    "APK 的包名（${archive.packageName}）与被跟踪的应用（$packageName）不一致，已拒绝安装",
                )
            }
            when (val verdict = SignatureGate.compare(installed, archive.signerSha256)) {
                is SignatureVerdict.Match -> Unit
                is SignatureVerdict.Mismatch -> throw SecurityException(
                    "签名证书不一致，已拒绝安装（防止被其它签名者的包覆盖）：" +
                        "已装应用 ${verdict.installed.joinToString("、", transform = SignatureGate::display)}，" +
                        "待装 APK ${verdict.archive.joinToString("、", transform = SignatureGate::display)}",
                )
                is SignatureVerdict.Unreadable -> throw SecurityException(
                    when (verdict.reason) {
                        SignatureVerdict.Reason.ARCHIVE_UNSIGNED -> "待装 APK 没有可读的签名信息（可能是未签名构建），已拒绝安装"
                        SignatureVerdict.Reason.INSTALLED_UNREADABLE -> "已装应用的签名不可读，无法比对，已拒绝安装"
                    },
                )
            }

            onStage(InstallStage.Installing)
            installGateway.install(
                dest,
                InstallExpectation(
                    expectedVersionCode = archive.versionCode,
                    expectedSigningCertSha256 = installed.singleOrNull(),
                ),
            ).getOrThrow()
            onStage(InstallStage.Done)
        } finally {
            // 安装包用完即删：缓存目录里不留来源为远端的 APK
            dest.delete()
        }
    }

    /**
     * 本地文件名 = 仓库标识 + 资产名（资产名只保留字母数字与 `._-`）。
     * 资产名来自远端 JSON，必须清洗后才能拼进路径（防路径穿越）。
     */
    private fun downloadFileName(anchor: SourceRef, asset: ReleaseAsset): String {
        val safeAssetName = asset.name.filter { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
        val repo = "${anchor.owner}-${anchor.repo}".lowercase(Locale.ROOT)
        return "$repo-${safeAssetName.ifBlank { "asset.apk" }}"
    }

    companion object {
        /** cacheDir 下的子目录（系统可随时回收）。 */
        const val CACHE_DIR_NAME = "appupdate"
    }
}
