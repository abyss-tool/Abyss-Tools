package com.abyss.tools.feature.polyglot

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * 结果页动作（Spec 3.4）：主动设置 MIME + ClipData + 读权限，三者缺一不可。
 *
 * 后缀只影响默认打开方式，不改变字节内容；FileProvider 路径见宿主
 * res/xml/file_paths.xml 的 cache-path polyglot。
 */
object PolyglotShare {
    private fun authority(context: Context): String = "${context.packageName}.fileprovider"

    /** 「以主格式打开预览」：ACTION_VIEW + 宿主 MIME。 */
    fun open(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            clipData = ClipData.newUri(context.contentResolver, "polyglot", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    const val APK_MIME: String = "application/vnd.android.package-archive"

    /**
     * 「安装内含的 APK」：交给系统安装器（ACTION_VIEW + APK MIME + 读权限）。
     *
     * 合成产物本身不能安装 —— 宿主前缀会破坏 APK 签名摘要；可安装的是内含的
     * 原 APK（生成时另存的 `.apk` 文件）。
     *
     * @return null = 已唤起安装器；否则为人话原因。
     */
    fun installApk(context: Context, file: File): String? = runCatching {
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            clipData = ClipData.newUri(context.contentResolver, "polyglot-apk", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }.exceptionOrNull()?.let { failure ->
        "无法唤起安装器：${failure.message ?: "没有可处理安装包的应用"}"
    }

    /**
     * 打开「安装未知应用」设置页（Android 8+ 安装 APK 前需用户为本应用放行）。
     * @return null = 已打开；否则为人话原因。
     */
    fun openInstallSourcesSettings(context: Context): String? = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
        )
    }.exceptionOrNull()?.let { failure ->
        "无法打开「安装未知应用」设置页：${failure.message ?: "未知错误"}"
    }

    /** 「以附加格式分享出去」：ACTION_SEND + 附加格式 MIME。 */
    fun share(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "polyglot", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "以附加格式分享"))
    }
}
