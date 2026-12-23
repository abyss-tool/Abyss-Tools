package com.abyss.tools.feature.lantransfer.core

import java.io.File
import java.text.Normalizer
import java.util.Locale

/**
 * 路径与文件名净化（fail-closed）。
 *
 * 接收方落盘的唯一入口：对端发来的 `fileName` 一律先过 [sanitizeFileName]，
 * 再经 [uniqueTarget] 落到接收目录内。任何拿不准的名字都拒绝该文件，
 * 绝不「猜一个安全名」—— 被拒绝的文件不会出现在 prepare-upload 的接受集合里，
 * 发送方会看到它没被接收（而不是落到了错误的位置）。
 */
object LsNames {

    /** 文件名长度上限（字符数，按 Unicode 码点计）。 */
    const val MAX_LENGTH = 200

    /** 同名避让的上限（`name (2).ext` … `name (N).ext`）。 */
    const val MAX_DEDUPE_ATTEMPTS = 999

    private val CONTROL = Regex("[\\x00-\\x1F\\x7F]")
    private val DRIVE_LETTER = Regex("^[A-Za-z]:.*")
    private val WINDOWS_RESERVED = Regex(
        "^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]|CONIN\\$|CONOUT\\$)(\\..*)?$",
        RegexOption.IGNORE_CASE,
    )

    /** 净化结果：[value] 是可直接拼进接收目录的纯文件名。 */
    sealed interface Sanitized {
        data class Ok(val value: String) : Sanitized
        data class Rejected(val reason: String) : Sanitized
    }

    /**
     * 对端文件名 → 安全的纯文件名。
     *
     * 拒绝：空 / 全空白、超长、含路径分隔符（`/` `\`）、`.` 与 `..`、
     * 绝对路径（`/` 开头、盘符、`~` 开头）、含控制字符、Windows 保留设备名。
     * 调整：统一 NFC（macOS 发来的 NFD 名字归一）、去掉尾部句点与空格
     * （Windows 无法保存这类名字）。
     */
    fun sanitize(raw: String): Sanitized {
        val name = Normalizer.normalize(raw, Normalizer.Form.NFC)
        if (name.isBlank()) return Sanitized.Rejected("文件名为空")
        if (name.codePointCount(0, name.length) > MAX_LENGTH) {
            return Sanitized.Rejected("文件名超过 $MAX_LENGTH 字符")
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            return Sanitized.Rejected("文件名含路径分隔符")
        }
        if (CONTROL.containsMatchIn(name)) return Sanitized.Rejected("文件名含控制字符")
        if (name.startsWith("~")) return Sanitized.Rejected("文件名是用户目录相对路径")
        if (DRIVE_LETTER.matches(name)) return Sanitized.Rejected("文件名是绝对路径（盘符）")
        val trimmed = name.trimEnd('.', ' ')
        // 只剩句点 / 空白的名字（"."、".."、"..."）是相对路径片段，直接拒绝。
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") {
            return Sanitized.Rejected("文件名是相对路径片段")
        }
        if (WINDOWS_RESERVED.matches(trimmed)) return Sanitized.Rejected("文件名是 Windows 保留设备名")
        return Sanitized.Ok(trimmed)
    }

    /**
     * 同名避让：`name` 已存在时依次尝试 `stem (2).ext`、`stem (3).ext` …
     * 隐藏文件（`.gitignore`）整体当作主干。全部占满返回 null（调用方按失败处理）。
     */
    fun uniqueTarget(dir: File, name: String): File? {
        val direct = File(dir, name)
        if (!direct.exists()) return direct
        val dot = name.lastIndexOf('.')
        val stem: String
        val ext: String
        if (dot <= 0) {
            stem = name
            ext = ""
        } else {
            stem = name.substring(0, dot)
            ext = name.substring(dot)
        }
        for (counter in 2..MAX_DEDUPE_ATTEMPTS) {
            val candidate = File(dir, "$stem ($counter)$ext")
            if (!candidate.exists()) return candidate
        }
        return null
    }

    /**
     * 目标文件必须严格落在 [dir] 之内（规范路径逐段比对 —— 净化后的名字
     * 不含分隔符，这里是第二道防线）。
     */
    fun isDirectChild(dir: File, target: File): Boolean {
        val canonicalDir = dir.canonicalFile
        val canonicalTarget = target.canonicalFile
        return canonicalTarget.parentFile == canonicalDir && canonicalTarget.name != canonicalDir.name
    }
}

/** 人话字节（1024 进制，与仓内 formatBytes 口径一致）。 */
object LsBytes {
    fun format(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}

/** 指纹展示：64 位十六进制按每 8 位分组，便于人眼比对。 */
object LsFingerprintFormat {
    fun group(fingerprint: String, groupSize: Int = 8): String {
        val upper = fingerprint.trim().uppercase()
        if (upper.isEmpty()) return ""
        return upper.chunked(groupSize).joinToString(" ")
    }

    /** 列表行用的短指纹：前 16 位。 */
    fun short(fingerprint: String?): String = fingerprint?.take(16)?.uppercase() ?: ""
}
