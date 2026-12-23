package com.abyss.tools.feature.lantransfer.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 接收落盘（唯一的写盘入口）。
 *
 * 不变量：
 *  - 文件名先过 [LsNames.sanitize]，目标必须严格位于接收目录内；
 *  - 写入临时文件，长度 / 校验全部通过后才改名落位（绝不留半截成品）；
 *  - 实际字节数必须等于对端声明的 `size`，多一字节少一字节都拒绝；
 *  - 对端给了 `sha256` 就必须一致（大小写不敏感），否则拒绝；
 *  - 单文件不超过 [maxFileBytes]。
 * 任何一步失败都删除临时文件并抛 [RejectedException]（人话原因）。
 */
class LsInbox(
    val dir: File,
    val maxFileBytes: Long = LsProtocol.MAX_FILE_BYTES,
) {

    class RejectedException(message: String, cause: Throwable? = null) : IOException(message, cause)

    fun receive(
        fileName: String,
        expectedSize: Long,
        expectedSha256: String?,
        source: InputStream,
        cancelled: () -> Boolean = { false },
        onProgress: (received: Long, total: Long) -> Unit = { _, _ -> },
    ): File {
        if (expectedSize < 0 || expectedSize > maxFileBytes) {
            throw RejectedException("文件大小超出上限（单文件最多 ${LsBytes.format(maxFileBytes)}）")
        }
        if (!dir.isDirectory && !dir.mkdirs()) throw RejectedException("无法创建接收目录")
        val target = allocateTarget(fileName)
        val part = File(dir, ".abyss-${System.nanoTime()}.part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            part.outputStream().use { raw ->
                val out = DigestOutputStream(raw, digest)
                val buffer = ByteArray(64 * 1024)
                while (received < expectedSize) {
                    if (cancelled()) throw RejectedException("传输已取消")
                    val n = source.read(buffer, 0, minOf(buffer.size.toLong(), expectedSize - received).toInt())
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    received += n
                    onProgress(received, expectedSize)
                }
                if (received < expectedSize) throw RejectedException("文件比声明的短（收到 $received 字节）")
                // 多一字节也拒绝：声明长度与实际内容必须严格一致。
                if (source.read() >= 0) throw RejectedException("文件比声明的长")
                out.flush()
                raw.fd.sync()
            }
            if (expectedSha256 != null) {
                val actual = LsIdentity.hexUpper(digest.digest())
                if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                    throw RejectedException("校验和不匹配（sha256）")
                }
            }
            if (!part.renameTo(target)) {
                try {
                    Files.move(
                        part.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
            return target
        } catch (e: Exception) {
            part.delete()
            if (e is RejectedException) throw e
            throw RejectedException("写入接收目录失败：${e.javaClass.simpleName}: ${e.message}", e)
        }
    }

    /** 净化文件名并做同名避让；名字不合规直接拒绝该文件。 */
    private fun allocateTarget(rawName: String): File {
        val name = when (val result = LsNames.sanitize(rawName)) {
            is LsNames.Sanitized.Ok -> result.value
            is LsNames.Sanitized.Rejected -> throw RejectedException(result.reason)
        }
        val target = LsNames.uniqueTarget(dir, name) ?: throw RejectedException("同名文件过多")
        if (!LsNames.isDirectChild(dir, target)) throw RejectedException("文件名越出接收目录")
        return target
    }
}
