package com.abyss.tools.feature.settings

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 崩溃报告导出 IO（CORE-007 FR-003「诊断摘要可在设置页导出」）：CrashGuard
 * 本地取证（files/crash/last-crash.txt，只读不写）→ 系统下载库，双分支纪律
 * 与 QrImageIo / BackupScreen 同款：
 *
 *  - API 29+：MediaStore.Downloads（RELATIVE_PATH = Download 根，免权限）；
 *  - API 26–28：公共下载目录直写 + MediaScanner 扫描入库
 *    （WRITE_EXTERNAL_STORAGE 运行时权限由 UI 层闸门 —— app manifest 已声明
 *    maxSdkVersion 28）。
 *
 * 报告为纯文本小文件（CrashGuard 滚动留存 8 份、每份数十 KB 量级），整包
 * 内存写、无临时文件、无中转拷贝 —— fail-closed：任一步失败给人话错误，
 * 不静默当作已导出。
 */
object CrashReportIo {

    private val FILE_NAME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    /** 导出文件名：以下载时刻命名（报告正文头部自带崩溃时刻，不靠文件名携带）。 */
    fun newDisplayName(): String = "abyss-crash-" + LocalDateTime.now().format(FILE_NAME_FORMAT) + ".txt"

    /**
     * 报告全文落系统下载库，成功返回展示文件名。文本为 UTF-8（CrashGuard
     * 落盘同编码，含中文与全角分隔线，Windows 记事本等也按 UTF-8 可读）。
     */
    fun saveText(
        context: Context,
        text: String,
        displayName: String = newDisplayName(),
    ): Result<String> = runCatching {
        // keep-text: 错误（fail-closed 拒绝语义 —— 人话错误是本仓纪律）
        if (text.isEmpty()) throw IllegalArgumentException("报告内容为空 —— 没有可下载的崩溃记录")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("系统下载库拒绝了写入请求（MediaStore insert 失败）")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: throw IOException("无法打开下载库输出流")
        } else {
            saveTextLegacy(context, text, displayName)
        }
        displayName
    }

    /** API 26–28：公共下载目录直写 + 扫描入库（UI 层已闸门运行时权限）。 */
    @Suppress("DEPRECATION")
    private fun saveTextLegacy(context: Context, text: String, displayName: String) {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("无法创建公共下载目录：${dir.absolutePath}")
        }
        val target = File(dir, displayName)
        target.writeText(text, Charsets.UTF_8)
        // 直写不经 MediaStore → 手动扫进媒体库（下载类应用立即可见）
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("text/plain"), null)
    }
}
