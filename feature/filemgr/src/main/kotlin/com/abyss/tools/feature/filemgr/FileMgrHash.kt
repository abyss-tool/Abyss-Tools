package com.abyss.tools.feature.filemgr

import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32

/** 哈希算法（属性面板 / 批量操作里的四选一；[label] 既是 UI 文案也是 JCA 标准名）。 */
internal enum class HashAlgo(val label: String) {
    MD5("MD5"),
    SHA1("SHA-1"),
    SHA256("SHA-256"),
    CRC32("CRC-32"),
}

/**
 * 文件摘要（N-FM-001 引擎层，纯 JVM —— 可单测）。
 *
 * 诚实边界：
 *  - 流式分块计算，整文件永不入内存；
 *  - 读取字节数超过 [maxBytes] 即抛 [IOException]（「文件超出计算上限」），
 *    绝不静默截断后给出一个「看起来有效」的摘要；
 *  - 不负责关闭输入流（调用方持有流，见 `FileMgrIo.Opened`）；
 *  - shell 通道的文件要先经 `shellToAppFile` 暂存到应用侧才能计算，暂存上限
 *    由调用方传入（沿用 `FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES`），超限在暂存阶段
 *    就如实拒绝。
 */
internal object FileMgrHash {

    private const val BUFFER_BYTES = 64 * 1024

    private val HEX_DIGITS = "0123456789abcdef".toCharArray()

    /**
     * 流式摘要。CRC-32 返回 8 位十六进制（大写，不足补零）；其余返回小写十六进制。
     * 读取字节数超过 [maxBytes] 抛 IOException("文件超出计算上限")。
     */
    fun digest(input: InputStream, algo: HashAlgo, maxBytes: Long): String {
        require(maxBytes >= 0L) { "maxBytes 不能为负：$maxBytes" }
        return when (algo) {
            HashAlgo.CRC32 -> {
                val crc = CRC32()
                pump(input, maxBytes) { buffer, read -> crc.update(buffer, 0, read) }
                String.format(Locale.US, "%08X", crc.value)
            }
            else -> {
                val digest = MessageDigest.getInstance(algo.label)
                pump(input, maxBytes) { buffer, read -> digest.update(buffer, 0, read) }
                hex(digest.digest())
            }
        }
    }

    /** 字节数组 → 小写十六进制（空数组返回空串）。 */
    fun hex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (index in bytes.indices) {
            val value = bytes[index].toInt() and 0xFF
            out[index * 2] = HEX_DIGITS[value ushr 4]
            out[index * 2 + 1] = HEX_DIGITS[value and 0x0F]
        }
        return String(out)
    }

    /** 分块读取并喂给 [consume]；累计超过上限即抛错（越界的那一块不喂）。 */
    private fun pump(input: InputStream, maxBytes: Long, consume: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            if (read.toLong() > maxBytes - total) {
                throw IOException("文件超出计算上限（${FsBytes.format(maxBytes)}），已拒绝")
            }
            consume(buffer, read)
            total += read
        }
    }
}
