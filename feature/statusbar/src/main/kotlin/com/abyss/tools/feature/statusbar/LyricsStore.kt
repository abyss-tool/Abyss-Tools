package com.abyss.tools.feature.statusbar

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.abyss.tools.core.statusbar.ContractDecode
import com.abyss.tools.core.statusbar.LrcFile
import com.abyss.tools.core.statusbar.LrcParse
import com.abyss.tools.core.statusbar.LrcParser
import com.abyss.tools.core.statusbar.LyricsSource
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarContractCodec
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Locale

/** 歌词导入结果（文件名仅 basename，供契约 `lyrics.localFileName` 登记）。 */
internal data class LyricsImport(val sha256: String, val fileName: String, val file: LrcFile)

/**
 * 本地歌词仓库：SAF 选中的 `.lrc` → 解析 → 落 `filesDir/lyrics/<sha256>.lrc` → 记录指纹。
 *
 * 隐私与安全（N-SBAR-001 FR-LYR-004）：只进内部存储、不出端、不上传、不写日志正文；
 * 文件名只取 basename（禁止路径分隔符）；读入体量上限 [MAX_BYTES]；解析失败 → 拒绝并
 * 给人话原因，用户原文件不动。
 */
internal object LyricsStore {

    const val DIR = "lyrics"
    const val MAX_BYTES = 1024 * 1024
    private const val MAX_NAME = 80

    fun directory(context: Context): File = File(context.filesDir, DIR)

    /** 由契约读回已导入歌词：指纹不符 / 文件缺失 → null（fail-closed，不拿别的文件顶替）。 */
    fun load(context: Context, contract: StatusBarContract): LrcFile? {
        val sha = contract.lyrics.localFileSha256 ?: return null
        val name = contract.lyrics.localFileName
        if (!SHA256_PATTERN.matches(sha) || (name != null && !validName(name))) return null
        val file = directory(context).resolve("$sha.lrc")
        if (!file.isFile) return null
        val bytes = runCatching { file.readBytes() }.getOrElse { return null }
        if (sha256(bytes) != sha) return null
        val text = decodeText(bytes) ?: return null
        return (LrcParser.parse(text, contract.lyrics.maxChars) as? LrcParse.Ok)?.file
    }

    sealed interface Import {
        data class Done(val value: LyricsImport) : Import
        data class Failed(val message: String) : Import
    }

    fun import(context: Context, uri: Uri): Import {
        val bytes = readCapped(context, uri)
            ?: return Import.Failed("无法读取所选文件")
        if (bytes.isEmpty()) return Import.Failed("歌词文件为空")
        val text = decodeText(bytes) ?: return Import.Failed("文件编码无法识别（需 UTF-8 或 GB18030）")
        val name = displayName(context, uri, bytes)
        if (!validName(name)) return Import.Failed("文件名不合法（请去掉特殊字符）")
        val parsed = LrcParser.parse(text)
        if (parsed !is LrcParse.Ok) {
            return Import.Failed((parsed as? LrcParse.Rejected)?.message ?: "歌词文件无法解析")
        }
        val sha = sha256(bytes)
        val saved = runCatching {
            directory(context).mkdirs()
            directory(context).resolve("$sha.lrc").writeBytes(bytes)
        }
        saved.onFailure { BarDiagnostics.warn("歌词落盘失败：${it.javaClass.simpleName}") }
        if (saved.isFailure) return Import.Failed("歌词保存失败（内部存储不可写）")
        return Import.Done(LyricsImport(sha, name, parsed.file))
    }

    /** 把导入结果登记进契约（经 Codec 往返校验：其余字段不变）。 */
    fun contractWithLyrics(current: StatusBarContract, imported: LyricsImport): ContractDecode =
        StatusBarContractCodec.decode(
            StatusBarContractCodec.encode(
                current.copy(
                    lyrics = current.lyrics.copy(
                        source = LyricsSource.LOCAL_LRC,
                        localFileSha256 = imported.sha256,
                        localFileName = imported.fileName,
                    ),
                ),
            ),
        )

    /** 清除已导入歌词（契约字段置空 + 文件删除）。 */
    fun clear(context: Context, contract: StatusBarContract): ContractDecode {
        val sha = contract.lyrics.localFileSha256
        val removed = sha?.let { runCatching { directory(context).resolve("$it.lrc").delete() } }
        removed?.onFailure { BarDiagnostics.warn("歌词文件删除失败：${it.javaClass.simpleName}") }
        return StatusBarContractCodec.decode(
            StatusBarContractCodec.encode(
                contract.copy(
                    lyrics = contract.lyrics.copy(
                        source = LyricsSource.MEDIA_SESSION,
                        localFileSha256 = null,
                        localFileName = null,
                    ),
                ),
            ),
        )
    }

    fun validName(name: String): Boolean =
        name.length in 1..MAX_NAME && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it.isISOControl() }

    /** 读取并限长：超限 / 读不到返回 null（原因只记异常类名，不记内容）。 */
    private fun readCapped(context: Context, uri: Uri): ByteArray? = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_BYTES) {
                    BarDiagnostics.warn("歌词文件超过体量上限")
                    return null
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (t: Throwable) {
        BarDiagnostics.warn("歌词读取失败：${t.javaClass.simpleName}")
        null
    }

    private fun displayName(context: Context, uri: Uri, bytes: ByteArray): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val raw = queried?.substringAfterLast('/')?.substringAfterLast('\\')?.trim()?.trimStart('.')?.trim().orEmpty()
        val safe = raw.filterNot { it.isISOControl() }.take(MAX_NAME)
        val base = if (validName(safe)) safe else "歌词-" + sha256(bytes).take(8)
        return if (base.lowercase(Locale.ROOT).endsWith(".lrc")) base else "$base.lrc"
    }

    /** 先按 UTF-8（严格），再按 GB18030（国内歌词常见）；都失败 → null（不猜）。 */
    private fun decodeText(bytes: ByteArray): String? {
        val strict = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val utf = runCatching { strict.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
        if (utf != null) return utf
        return runCatching { String(bytes, charset("GB18030")) }.getOrNull()
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(Locale.ROOT, it) }

    private val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")
}
