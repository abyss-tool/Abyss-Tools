package com.abyss.tools.feature.background

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.abyss.tools.core.common.background.BackgroundErrorCode
import com.abyss.tools.core.common.background.BackgroundFileSignature
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

/**
 * N-BG-007 §5.1 · SAF 来源解析器（Android 侧唯一搬运工，R-13）。
 *
 * **URI 只读一次**：字节流式复制到私有临时区 `backgrounds/.incoming/
 * <uuid>.tmp`（边读边算 SHA-256 / 截取头部魔数），后续全部判定与解包
 * 都基于本地文件 —— 授权失效 / Photo Picker 来源不再影响导入
 * （AC-012）；旧实现同一 URI 被打开 2–3 次（读字节 / bounds /
 * Retriever）。
 *
 * 失败语义（fail-closed，不产生半份文件）：
 *  - 流打不开 / 中途断流 → `E_BG_URI_REVOKED`；
 *  - 超过 [MAX_INCOMING_BYTES]（对齐解包链 32MiB 前置门）→ `E_BG_RANGE`。
 *
 * `DISPLAY_NAME` / `getType` 仅作交叉校验线索（魔数判定见
 * [BackgroundFileSignature]，D-1：声明 MIME 不可信）。
 */
object SourceResolver {

    /** 私有临时区单文件前置上限（解包链 32MiB；媒体链另有 20MiB 再校验）。 */
    const val MAX_INCOMING_BYTES = 32L * 1024 * 1024

    /** 魔数探读长度（决策表最长 21 字节，取整 32）。 */
    const val HEAD_BYTES = 32

    /** 一次性来源快照（后续判定 / 解包 / 落盘全部基于它，不再回读 URI）。 */
    data class SourceSnapshot(
        val file: File,
        val head: ByteArray,
        val displayName: String?,
        val declaredMime: String?,
        val sizeBytes: Long,
        val sha256: String,
    )

    /** SAF URI → 私有临时快照（IO 阻塞 —— 调用方走 Dispatchers.IO）。 */
    fun resolve(
        context: Context,
        uri: Uri,
        repo: BackgroundRepository,
    ): Result<SourceSnapshot> = runCatching {
        val incoming = File(repo.dirForAssets(), ".incoming")
        if (!incoming.exists()) incoming.mkdirs()
        val tmp = File(incoming, "${UUID.randomUUID()}.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException(
                    SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_URI_REVOKED),
                )
            val digest = MessageDigest.getInstance("SHA-256")
            val head = ByteArray(HEAD_BYTES)
            var headFilled = 0
            var total = 0L
            try {
                input.use { stream ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = stream.read(buffer)
                            if (n < 0) break
                            if (n > 0) {
                                if (headFilled < HEAD_BYTES) {
                                    val take = minOf(n, HEAD_BYTES - headFilled)
                                    System.arraycopy(buffer, 0, head, headFilled, take)
                                    headFilled += take
                                }
                                digest.update(buffer, 0, n)
                                output.write(buffer, 0, n)
                                total += n
                                if (total > MAX_INCOMING_BYTES) {
                                    throw IllegalStateException(
                                        SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_RANGE),
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (io: IOException) {
                // 中途断流与打不开同语义（R-13：不再回读 URI 重试）。
                throw IllegalStateException(
                    SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_URI_REVOKED),
                    io,
                )
            }
            SourceSnapshot(
                file = tmp,
                head = head.copyOf(headFilled),
                displayName = queryDisplayName(context, uri),
                declaredMime = runCatching { context.contentResolver.getType(uri) }.getOrNull(),
                sizeBytes = total,
                sha256 = digest.digest().joinToString("") { "%02x".format(it) },
            )
        } catch (t: Throwable) {
            runCatching { tmp.delete() } // 不产生半份文件（FR-002）
            throw t
        }
    }

    /** zip 场景探测（D-2）：只枚举条目名，不解压不读内容。 */
    fun zipHasScene(file: File): Boolean = runCatching {
        ZipFile(file).use { zip ->
            BackgroundFileSignature.zipHasSceneJson(
                zip.entries().asSequence().map { it.name }.toList(),
            )
        }
    }.getOrDefault(false)

    /** DISPLAY_NAME（取不到为 null，不阻断 —— 仅交叉校验线索）。 */
    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
    }.getOrNull()
}
