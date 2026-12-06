package com.abyss.tools.core.appearance

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * 背景图片私有缓存（ARC-013 §5.4 ⑤ / §5.9）：选择图片时把原始字节复制到
 * 应用私有目录 files/appearance/bg.<ext>（覆盖式单文件，LRU 上限 1 张），
 * 运行期渲染只读私有缓存 —— 原始 URI 授权被撤销也不影响已选背景；
 * 清除设置时整目录删除。
 *
 * 隐私与安全（§5.9）：
 *  - 不申请任何存储权限（SAF / Photo Picker 自带一次性授权）；
 *  - 图片只落应用私有目录，不上传、不写日志、不进备份包（BackupEngine
 *    的 zip 根白名单不含 appearance/，天然排除）；
 *  - MIME 白名单 {png, jpeg, webp}，拒绝 SVG / 网络 URI / 非 content://。
 */
object AppearanceImageCache {

    private const val DIR_NAME = "appearance"
    private const val FILE_BASE = "bg"

    /** 单图字节上限（32MB）：拒绝超大原图（OOM 防线之一，§5.8）。 */
    const val MAX_BYTES = 32L * 1024 * 1024

    val ALLOWED_MIME = setOf("image/png", "image/jpeg", "image/webp")

    fun dir(context: Context): File = File(context.filesDir, DIR_NAME)

    /** 当前缓存文件（目录内唯一 bg.* 文件；无则 null）。 */
    fun cachedFile(context: Context): File? =
        dir(context).listFiles()?.firstOrNull { it.isFile && it.name.startsWith(FILE_BASE) }

    /**
     * 复制所选图片到私有缓存（原子替换：tmp + rename）。
     * fail-closed：非 content:// / 非白名单 MIME / 空流 / 超限 →
     * Result.failure（人话 message），调用方给用户提示并保持原设置（ADR-007）。
     */
    fun copyFromUri(context: Context, uri: Uri): Result<File> = runCatching {
        require(uri.scheme == "content") { "仅支持本地相册图片（content://），不支持：${uri.scheme}" }
        val mime = context.contentResolver.getType(uri)
        require(mime in ALLOWED_MIME) { "不支持的图片格式：$mime（仅 PNG / JPEG / WebP）" }
        val cacheDir = dir(context).apply { mkdirs() }
        val ext = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val tmp = File(cacheDir, "$FILE_BASE.tmp")
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取所选图片（来源已拒绝授权或已删除）")
        if (bytes <= 0L) {
            tmp.delete()
            error("所选图片为空文件")
        }
        if (bytes > MAX_BYTES) {
            tmp.delete()
            error("图片过大（${bytes / 1024 / 1024} MB，上限 ${MAX_BYTES / 1024 / 1024} MB）")
        }
        clear(context)
        val dst = File(cacheDir, "$FILE_BASE.$ext")
        if (!tmp.renameTo(dst)) {
            tmp.delete()
            error("缓存写入失败，请重试")
        }
        dst
    }

    /** 清空缓存（清除设置 / 恢复默认时调用）。 */
    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }
}
