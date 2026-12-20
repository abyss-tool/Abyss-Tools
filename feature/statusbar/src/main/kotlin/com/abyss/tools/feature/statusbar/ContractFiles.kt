package com.abyss.tools.feature.statusbar

import android.content.Context
import android.net.Uri
import com.abyss.tools.core.statusbar.ContractDecode
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarContractCodec
import com.abyss.tools.core.statusbar.StatusBarContractCodec.MAX_DOCUMENT_CHARS
import java.io.ByteArrayOutputStream

/**
 * 契约文件读写（DC-023「一份契约文档即一份配置」）：导入 / 导出与持久化走**同一** Codec。
 *
 * 纪律：读入体量上限 [MAX_DOCUMENT_CHARS]（超限拒绝，不截断冒充完整）；解析失败一律
 * 返回 [ContractDecode.Rejected] 与人话，绝不静默回落默认值。
 */
internal object ContractFiles {

    /** SAF 选中的 JSON → 契约（超过体量上限 / 读不到 → Rejected）。 */
    fun read(context: Context, uri: Uri): ContractDecode {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_DOCUMENT_CHARS) return ContractDecode.Rejected("配置文件超过体量上限（64 KiB）")
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return ContractDecode.Rejected("无法读取所选文件")
        val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
            ?: return ContractDecode.Rejected("文件编码无法识别（需 UTF-8）")
        return StatusBarContractCodec.decode(text)
    }

    /** 契约 → SAF 目标（写失败返回 false，调用方给提示）。 */
    fun write(context: Context, uri: Uri, contract: StatusBarContract): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
            stream.write(StatusBarContractCodec.encode(contract).toByteArray(Charsets.UTF_8))
        } != null
    }.isSuccess
}
