package com.abyss.tools.feature.polyglot

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Android 侧文件 IO：SAF 流式拷贝到缓存会话目录 + 缓存清理。
 *
 * 内存纪律：所有拷贝走 64 KiB 固定缓冲，绝不 readBytes() 整文件入内存；
 * 大文件（如 200MB MP4 + ZIP）内存平稳。
 */
object PolyglotIo {
    private const val BUFFER_SIZE = 64 * 1024

    /**
     * 缓存清理防爆盘（工程叮嘱 1）：进入页面即清理 cacheDir/polyglot/ 历史残留。
     * 清理失败不阻断本次生成（尽力而为），创建目录失败才抛错。
     */
    fun prepareCache(context: Context): File {
        val root = File(context.cacheDir, "polyglot")
        runCatching { root.listFiles()?.forEach { it.deleteRecursively() } }
        if (!root.exists() && !root.mkdirs()) throw IOException("无法创建缓存目录")
        return root
    }

    fun newSession(root: File): File {
        val session = File(root, "session-${System.currentTimeMillis()}")
        if (!session.mkdirs()) throw IOException("无法创建会话目录")
        return session
    }

    /** 把 SAF URI 流式拷贝到本地文件，返回字节数。 */
    fun copyUri(context: Context, uri: Uri, destination: File): Long {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取所选文件")
        input.use { source ->
            FileOutputStream(destination).use { sink ->
                val buffer = ByteArray(BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                    total += read
                }
                return total
            }
        }
    }

    /**
     * 把本地文件复制为另一个文件（64 KiB 缓冲，不整文件入内存）。
     * 用于把内含的原 APK 另存为可安装的 `.apk` 文件。
     */
    fun copyFile(source: File, destination: File): Long =
        source.copyTo(destination, overwrite = true, bufferSize = BUFFER_SIZE)

    /** SAF 显示名；拿不到时退回 URI 末段，绝不编造文件名。 */
    fun displayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "已选择文件"
    }
}
