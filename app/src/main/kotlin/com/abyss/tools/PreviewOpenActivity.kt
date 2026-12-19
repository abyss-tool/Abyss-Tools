package com.abyss.tools

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.IntentCompat
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.preview.contract.PreviewHint
import com.abyss.tools.core.preview.contract.PreviewOptions
import com.abyss.tools.core.preview.contract.PreviewRequest
import com.abyss.tools.core.preview.ui.PreviewHost

/**
 * N-FPV-010 · 文件预览分享入口。
 *
 * 只做一件事：把外部 Intent 翻译成 [PreviewRequest]，然后交给
 * `:core:preview` 的 [PreviewHost] 渲染。**不做格式裁决** —— 魔数 / MIME /
 * 扩展名 / 启发式四级路由全部由 `PreviewRouter` 负责（N-FPV-003），
 * 这里再写一份映射会在模块升级后悄悄失同步。
 *
 * 入站通道（按优先级）：
 *   1. `Intent.EXTRA_STREAM`（ACTION_SEND 的标准载荷）
 *   2. `Intent.clipData` 第 0 项（多件分享时系统只填 ClipData）
 *   3. `Intent.data`（ACTION_VIEW 的单 Uri）
 * 三者皆无 → 判为「非文件分享」（例如分享一段纯文本），直接 finish，
 * 不构造错误页 —— 用户分享文字时不该看到「不支持该格式」。
 *
 * 安全边界：
 *   - 只接受 `content` / `file` scheme，其他（http / mailto）一律拒绝；
 *   - 只读：不申请任何写权限，不做 takePersistableUriPermission
 *     （预览是一次性的，把持久授权留在 targetSdk=28 的进程里没有收益）；
 *   - 大小 / 条目 / 解压比 / 树深等预算由 [PreviewOptions] 默认值执行
 *     （64 MiB / 30 s / 100:1 / 64 层），不在这里另设阈值。
 */
class PreviewOpenActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = PreviewShareEntry.toRequest(this, intent)
        if (request == null) {
            finish()   // 非文件分享 / scheme 不接受 —— 静默退出，不弹错误页
            return
        }
        setContent {
            AbyssTheme {
                PreviewHost(
                    request = request,
                    onClose = { finish() },
                )
            }
        }
    }
}

/**
 * Intent → [PreviewRequest] 的纯翻译层（无 Android 生命周期依赖，便于单测）。
 */
object PreviewShareEntry {

    private val ACCEPTED_SCHEMES = setOf(ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE)

    /** @return null 表示这不是一个可预览的入站 intent，调用方应直接 finish。 */
    fun toRequest(context: Context, intent: Intent?): PreviewRequest? {
        if (intent == null) return null
        val uri = extractUri(intent) ?: return null
        if (uri.scheme !in ACCEPTED_SCHEMES) return null

        val resolver = context.contentResolver
        return PreviewRequest(
            uri = uri.toString(),
            displayName = queryDisplayName(resolver, uri),
            mimeType = runCatching { resolver.getType(uri) }.getOrNull(),
            hint = PreviewHint.Auto,        // 交给 PreviewRouter 裁决，不在此猜测
            options = PreviewOptions(),      // 默认预算，不覆写
        )
    }

    private fun extractUri(intent: Intent): Uri? {
        // Android 13 起无参 getParcelableExtra 已废弃，用 IntentCompat 兼容读取。
        val fromStream: Uri? = IntentCompat.getParcelableExtra(
            intent, Intent.EXTRA_STREAM, Uri::class.java,
        )
        if (fromStream != null) return fromStream
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            // 多件分享（ACTION_SEND_MULTIPLE / 或把多件塞进单件 ACTION_SEND）：
            // 只预览第 0 件。PreviewRequest 是单文件模型，多件阅读器另开规格。
            return clip.getItemAt(0).uri
        }
        return intent.data
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
                }
        }.getOrNull()
    }
}
