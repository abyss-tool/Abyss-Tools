package com.abyss.tools.feature.archivelab

import java.io.IOException
import net.lingala.zip4j.exception.ZipException

/**
 * N-ZIP-001 fail-closed 契约的唯一错误载体。
 *
 * 每一次拒绝都带稳定 [code]（单测断言对象）与人话 [message]（直接上屏），
 * 绝不以「静默跳过条目」或「部分成功」掩盖失败：解析失败 / 密码错误 /
 * 超限 / 路径不安全全部是异常，由调用方落 UiState.Error 或横幅。
 */
class ArchiveLabException(
    val code: Code,
    override val message: String,
    cause: Throwable? = null,
) : IOException(message, cause) {

    /** 拒绝原因的稳定枚举（页面与单测只认它，不解析文案）。 */
    enum class Code {
        /** 魔数认不出，或文件头属于明示不支持的格式。 */
        UNSUPPORTED_FORMAT,

        /** 格式认得但形态不支持（分卷 zip 等）。 */
        UNSUPPORTED_ARCHIVE,

        /** 压缩包已加密而未提供密码。 */
        NEED_PASSWORD,

        /** 密码错误。 */
        WRONG_PASSWORD,

        /** 加密方式本工具解不了（加密 7z 等）。 */
        UNSUPPORTED_ENCRYPTION,

        /** 压缩算法本工具解不了。 */
        UNSUPPORTED_COMPRESSION,

        /** Zip Slip：条目名可能逃出解压目录。 */
        PATH_UNSAFE,

        /** 解压炸弹闸：条目数超限。 */
        TOO_MANY_ENTRIES,

        /** 解压炸弹闸：单条目解压体积超限。 */
        ENTRY_TOO_LARGE,

        /** 解压炸弹闸：解压总体积超限。 */
        TOTAL_TOO_LARGE,

        /** 解压炸弹闸：压缩比异常。 */
        SUSPICIOUS_RATIO,

        /** 压缩包结构读不出来（坏档 / 截断 / 清单与解压阶段不一致）。 */
        CORRUPT_ARCHIVE,

        /** 解压字典超出内存上限（xz / 7z 的字典放大攻击）。 */
        MEMORY_LIMIT,

        /** 存储空间不足。 */
        STORAGE_FULL,

        /** 其余 IO 失败（读写文件 / 打开文档）。 */
        IO_FAILURE,

        /** 用户取消。 */
        CANCELLED,
    }

    companion object {
        private const val NO_SPACE_HINT = "No space left on device"
        private const val NO_SPACE_ERRNO = "ENOSPC"

        /**
         * 把三方库抛出的任意异常翻译成人话：已知形态对号入座，其余按
         * [fallback] 归类（读档阶段默认坏档，写出阶段可传 [Code.IO_FAILURE]）。
         * 已经是 [ArchiveLabException] 的原样返回，不二次包装。
         */
        fun translate(
            error: Throwable,
            action: String,
            fallback: Code = Code.CORRUPT_ARCHIVE,
        ): ArchiveLabException {
            if (error is ArchiveLabException) return error

            val detail = describe(error)
            val lower = detail.lowercase()

            return when {
                // 7z 解码器与 xz 解码器各有一个同名的 MemoryLimitException，都带需求量与上限。
                error is org.apache.commons.compress.MemoryLimitException -> memoryLimit(
                    neededBytes = error.memoryNeededInKb * 1024L,
                    limitBytes = error.memoryLimitInKb.toLong() * 1024L,
                    error,
                )

                error is org.tukaani.xz.MemoryLimitException -> memoryLimit(
                    neededBytes = error.memoryNeeded.toLong(),
                    limitBytes = error.memoryLimit.toLong(),
                    error,
                )

                error is OutOfMemoryError -> ArchiveLabException(
                    Code.MEMORY_LIMIT,
                    "解压时内存不足，该压缩档的解压字典过大，已拒绝解析",
                    error,
                )

                NO_SPACE_HINT in lower || NO_SPACE_ERRNO in lower -> ArchiveLabException(
                    Code.STORAGE_FULL,
                    "存储空间不足，请清理后重试",
                    error,
                )

                error is ZipException -> translateZip4j(error, action, detail)

                error is java.util.zip.ZipException -> ArchiveLabException(
                    fallback,
                    "$action 失败：压缩包结构异常（$detail）",
                    error,
                )

                error is java.io.EOFException -> ArchiveLabException(
                    Code.CORRUPT_ARCHIVE,
                    "$action 失败：压缩包不完整或已损坏",
                    error,
                )

                // commons-compress 读到加密内容却没拿到密码时的专用异常。
                error is org.apache.commons.compress.PasswordRequiredException -> ArchiveLabException(
                    Code.UNSUPPORTED_ENCRYPTION,
                    "该压缩包已加密，本工具只支持带密码的 zip，请先在电脑上解密后再试",
                    error,
                )

                else -> ArchiveLabException(fallback, "$action 失败：$detail", error)
            }
        }

        /**
         * 7z 专用人话：commons-compress 的 7z 读取器在「头部已加密但未给密码」
         * 与「压缩包损坏」两种情况下抛出的异常类型不稳定，无法可靠区分，
         * 所以如实把两种可能都写出来，并附底层细节。
         */
        fun translateSevenZ(error: Throwable, action: String): ArchiveLabException {
            if (error is ArchiveLabException) return error
            if (error is org.apache.commons.compress.MemoryLimitException ||
                error is org.tukaani.xz.MemoryLimitException ||
                error is org.apache.commons.compress.PasswordRequiredException ||
                error is OutOfMemoryError
            ) {
                return translate(error, action)
            }
            return ArchiveLabException(
                Code.CORRUPT_ARCHIVE,
                "$action 失败：7z 头部或数据读不出来，常见原因是压缩包已加密" +
                    "（加密 7z 不受支持，请先在电脑上解密）或文件已损坏（${describe(error)}）",
                error,
            )
        }

        private fun translateZip4j(error: ZipException, action: String, detail: String): ArchiveLabException =
            when (error.type) {
                ZipException.Type.WRONG_PASSWORD ->
                    ArchiveLabException(Code.WRONG_PASSWORD, "密码错误，请重新输入密码", error)

                ZipException.Type.CHECKSUM_MISMATCH -> ArchiveLabException(
                    Code.CORRUPT_ARCHIVE,
                    "条目校验和不符，压缩包可能已损坏，或密码不正确",
                    error,
                )

                ZipException.Type.UNSUPPORTED_ENCRYPTION -> ArchiveLabException(
                    Code.UNSUPPORTED_ENCRYPTION,
                    "该 zip 使用了本工具不支持的加密方式",
                    error,
                )

                ZipException.Type.UNKNOWN_COMPRESSION_METHOD -> ArchiveLabException(
                    Code.UNSUPPORTED_COMPRESSION,
                    "该 zip 使用了本工具不支持的压缩算法",
                    error,
                )

                ZipException.Type.TASK_CANCELLED_EXCEPTION -> ArchiveLabException(
                    Code.CANCELLED,
                    "操作已取消",
                    error,
                )

                else -> ArchiveLabException(Code.CORRUPT_ARCHIVE, "$action 失败：压缩包结构异常（$detail）", error)
            }

        private fun memoryLimit(neededBytes: Long, limitBytes: Long, cause: Throwable) = ArchiveLabException(
            Code.MEMORY_LIMIT,
            "压缩档要求的解压字典约 ${ByteFormat.format(neededBytes)}，超过内存上限 " +
                "${ByteFormat.format(limitBytes)}，已拒绝解析（防字典放大攻击）",
            cause,
        )

        private fun describe(error: Throwable): String =
            error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    }
}
