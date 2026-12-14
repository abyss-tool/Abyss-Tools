package com.abyss.tools.feature.polyglot

import android.content.ClipData
import android.content.Context
import android.content.Intent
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
