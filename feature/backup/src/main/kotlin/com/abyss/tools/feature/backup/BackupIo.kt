package com.abyss.tools.feature.backup
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun exportApkToDownloads(context: Context, entry: ApkEntry): Result<ExportedApk> = runCatching {
    if (entry.sourceDir.isBlank()) {
        throw IllegalStateException("该应用没有可提取的安装包路径：${entry.label}")
    }
    val source = File(entry.sourceDir)
    if (!source.isFile) {
        throw IllegalStateException("源安装包不存在（应用可能已被卸载或隐藏）：${entry.label}")
    }
    val displayName = sanitizeFileName(
        "${entry.packageName}_${entry.versionName ?: entry.versionCode}",
    ) + ".apk"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, APK_MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + BACKUP_DIR_NAME)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("系统下载库拒绝了写入请求（MediaStore insert 失败）")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            source.inputStream().use { input -> input.copyTo(out) }
        } ?: throw IOException("无法打开下载库输出流")
        ExportedApk(packageName = entry.packageName, displayName = displayName, uri = uri, file = null)
    } else {
        val file = exportLegacyToDownloads(context, source, displayName, APK_MIME)
        ExportedApk(packageName = entry.packageName, displayName = displayName, uri = null, file = file)
    }
}

/** 生成的备份包发布到下载库（zip / 同款双分支）。 */
internal fun publishZipToDownloads(context: Context, built: File): Result<PublishedZip> = runCatching {
    val displayName = "abyss-backup_" + timestampName() + ".zip"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, ZIP_MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + BACKUP_DIR_NAME)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("系统下载库拒绝了写入请求（MediaStore insert 失败）")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            built.inputStream().use { input -> input.copyTo(out) }
        } ?: throw IOException("无法打开下载库输出流")
        PublishedZip(displayName = displayName, sizeBytes = built.length(), uri = uri, file = null)
    } else {
        val file = exportLegacyToDownloads(context, built, displayName, ZIP_MIME)
        PublishedZip(displayName = displayName, sizeBytes = file.length(), uri = null, file = file)
    }
}

/** API 26–28：公共下载目录直写（需 WRITE_EXTERNAL_STORAGE，UI 层已闸门）。 */
@Suppress("DEPRECATION")
private fun exportLegacyToDownloads(context: Context, source: File, displayName: String, mime: String): File {
    val dir = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        BACKUP_DIR_NAME,
    )
    if (!dir.exists() && !dir.mkdirs()) {
        throw IOException("无法创建公共下载目录：${dir.absolutePath}")
    }
    val target = File(dir, displayName)
    source.copyTo(target, overwrite = true)
    // 直写不经 MediaStore → 手动扫进媒体库（下载类应用立即可见）
    MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
    return target
}

/** 分享导出的 APK（文件级 ACTION_SEND —— 文件夹整体分享不可行，逐文件给入口）。 */
internal fun shareApk(context: Context, apk: ExportedApk): Result<Unit> = runCatching {
    val uri = shareableUri(context, apk.uri, apk.file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = APK_MIME
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newUri(context.contentResolver, apk.displayName, uri)
    }
    context.startActivity(Intent.createChooser(send, "分享安装包"))
}

/** 分享备份包（zip）。 */
internal fun shareZip(context: Context, zip: PublishedZip): Result<Unit> = runCatching {
    val uri = shareableUri(context, zip.uri, zip.file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = ZIP_MIME
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newUri(context.contentResolver, zip.displayName, uri)
    }
    context.startActivity(Intent.createChooser(send, "分享备份包"))
}

/** 用系统 zip 查看器打开备份包（本机没有能打开的 → 人话失败，不 crash）。 */
internal fun openZip(context: Context, zip: PublishedZip): Result<Unit> = runCatching {
    val uri = shareableUri(context, zip.uri, zip.file)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, ZIP_MIME)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newUri(context.contentResolver, zip.displayName, uri)
    }
    try {
        context.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        throw IllegalStateException("本机没有能打开 zip 的应用 —— 请安装文件管理器后再试", e)
    }
}

/**
 * 可分享 Uri 解析：优先 MediaStore 内容 Uri；旧版公共目录的 file:// 直分享
 * 在 API 24+ 会触发 FileUriExposedException → 复制进主壳已接线的
 * filesDir/extracted/（FileProvider 白名单路径）再授权分享。
 */
private fun shareableUri(context: Context, uri: Uri?, legacyFile: File?): Uri {
    uri?.let { return it }
    val legacy = legacyFile ?: throw IllegalStateException("导出记录缺少可分享的文件")
    val shareDir = File(context.filesDir, "extracted")
    if (!shareDir.exists() && !shareDir.mkdirs()) {
        throw IOException("无法创建分享缓存目录：${shareDir.absolutePath}")
    }
    val copy = File(shareDir, legacy.name)
    legacy.copyTo(copy, overwrite = true)
    return FileProvider.getUriForFile(context, context.packageName + FILE_PROVIDER_AUTHORITY_SUFFIX, copy)
}

/** 选择的备份包落地缓存（引擎按 File 工作 —— SAF Uri 先拷进自家缓存再校验）。 */
internal fun pickedZipFile(context: Context): File {
    val dir = File(context.cacheDir, "backup")
    if (!dir.exists() && !dir.mkdirs()) {
        throw IOException("无法创建备份缓存目录：${dir.absolutePath}")
    }
    return File(dir, "picked.zip")
}

internal fun copyUriToCache(context: Context, uri: Uri, dest: File): Result<File> = runCatching {
    if (dest.exists()) dest.delete()
    context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(dest).use { out -> input.copyTo(out) }
    } ?: throw IOException("无法读取所选的备份包（Uri 不可打开）")
    dest
}

// ── 列表数据 / 格式化（appmgr 的 AppManagerShared 是 internal 跨模块不可见 —— 本地同款实现）──

@Suppress("DEPRECATION") // PackageInfo.versionCode：minSdk 26 的回退分支
internal fun PackageInfo.toApkEntry(pm: PackageManager): ApkEntry {
    val appInfo = applicationInfo ?: error("包 ${packageName ?: "?"} 无 applicationInfo（跳过）")
    val pkg = packageName ?: error("包信息缺失 packageName（跳过）")
    val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        this.versionCode.toLong()
    }
    return ApkEntry(
        packageName = pkg,
        label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg),
        versionName = versionName,
        versionCode = versionCode,
        sourceDir = appInfo.sourceDir ?: "",
        icon = runCatching { appInfo.loadIcon(pm) }.getOrNull(),
    )
}

/** 插件计数：filesDir/plugins 下的 plugin.json（跳过直属 cache/ —— 与引擎打包口径一致）。 */
internal fun countPluginManifests(pluginsRoot: File): Int {
    if (!pluginsRoot.isDirectory) return 0
    return pluginsRoot.walkTopDown()
        .onEnter { dir ->
            dir == pluginsRoot || dir.parentFile != pluginsRoot || dir.name != "cache"
        }
        .filter { it.isFile && it.name == "plugin.json" }
        .count()
}

/** 蓝图计数：filesDir/blueprints 下的 .json（排除 runs.json —— 执行历史不是蓝图，与 BlueprintStore 口径一致）。 */
internal fun countBlueprintFiles(blueprintsRoot: File): Int {
    if (!blueprintsRoot.isDirectory) return 0
    return blueprintsRoot.listFiles { file ->
        file.isFile && file.name.endsWith(".json") && file.name != "runs.json"
    }?.size ?: 0
}

/** 文件名白名单：仅保留字母 / 数字 / 点 / 下划线 / 连字符（appmgr 同款纪律）。 */
internal fun sanitizeFileName(raw: String): String =
    raw.replace(Regex("[^A-Za-z0-9._-]"), "_")

internal fun initialLetter(label: String): String =
    label.trim().firstOrNull()?.uppercase(Locale.getDefault())?.toString() ?: "?"

/** 时间戳人话格式化（预览卡 / 报告共用；未知值 ≤0 → 「未知」）。 */
internal fun formatTimestamp(millis: Long): String =
    if (millis <= 0) {
        "未知"
    } else {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
    }

/** 会话日志用时钟（时分秒）。 */
internal fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))

/** 导出文件名时间戳（固定 Locale.US —— 文件名不随系统语言漂移）。 */
private fun timestampName(): String =
    SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
