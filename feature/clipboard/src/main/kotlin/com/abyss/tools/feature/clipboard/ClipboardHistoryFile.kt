package com.abyss.tools.feature.clipboard

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 历史持久化：`filesDir/clipboard/history.json`（只依赖 java.io / java.nio，
 * JVM 单测可用临时目录直接覆盖）。
 *
 * 纪律：
 *  - **fail-closed**：文件不存在 = 空历史（合法首启）；文件存在但读不出 /
 *    不是合法 UTF-8 / 不合 [ClipboardHistoryStore] 契约 → failure 并给出人话，
 *    原文件原样保留，绝不静默当作空历史，也绝不用空历史覆盖坏文件；
 *  - **原子落盘**：先写临时文件再原子改名，任何时刻磁盘上要么是完整的旧档，
 *    要么是完整的新档，不产生半截 JSON；
 *  - **落盘前复核**：写入内容先过 [ClipboardHistoryStore.validate]，不合法的
 *    列表拒绝落盘（防内存态异常扩散成坏文件）。
 */
class ClipboardHistoryFile(private val file: File) {

    private val tempFile: File
        get() = File(parentDir(), file.name + ".tmp")

    private fun parentDir(): File =
        file.absoluteFile.parentFile ?: throw IOException("历史文件没有上级目录：${file.absolutePath}")

    /** 读档：不存在 → 空列表；坏档 → failure（人话在异常消息里）。 */
    fun load(): Result<List<ClipboardItem>> = runCatching {
        if (!file.exists()) {
            return@runCatching emptyList<ClipboardItem>()
        }
        if (!file.isFile) {
            throw IOException("历史路径不是普通文件：${file.absolutePath}")
        }
        val raw = try {
            decodeStrictly(file.readBytes())
        } catch (e: CharacterCodingException) {
            throw ClipboardHistoryException("历史文件不是合法的 UTF-8 文本，内容已损坏")
        } catch (e: IOException) {
            throw IOException("历史文件读取失败：${e.message ?: e.javaClass.simpleName}", e)
        }
        ClipboardHistoryStore.deserialize(raw).getOrThrow()
    }

    /** 落盘（展示序写入）。保存失败时旧档保持不变。 */
    fun save(items: List<ClipboardItem>): Result<Unit> = runCatching {
        ClipboardHistoryStore.validate(items)?.let { problem ->
            throw ClipboardHistoryException("拒绝写入不合法的历史：$problem")
        }
        val dir = parentDir()
        // 同名路径被普通文件占用时 mkdirs 同样失败：统一按「目录不可用」给出人话。
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw IOException("无法创建历史目录：${dir.absolutePath}")
        }
        if (file.exists() && !file.isFile) {
            throw IOException("历史路径不是普通文件：${file.absolutePath}")
        }
        val tmp = tempFile
        tmp.writeText(
            ClipboardHistoryStore.serialize(ClipboardHistoryStore.sorted(items)),
            Charsets.UTF_8,
        )
        moveIntoPlace(tmp, file)
    }

    /** 删除历史文件（连同遗留的临时文件）。 */
    fun delete(): Result<Unit> = runCatching {
        if (file.exists() && !file.delete()) {
            throw IOException("无法删除历史文件：${file.absolutePath}")
        }
        val tmp = tempFile
        if (tmp.exists() && !tmp.delete()) {
            throw IOException("无法删除临时文件：${tmp.absolutePath}")
        }
    }

    private fun moveIntoPlace(tmp: File, target: File) {
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            // 文件系统不支持原子改名（本地应用目录上极罕见）：退回普通替换移动，
            // 目标文件要么是旧档要么是新档，不会留下半截内容。
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** 严格 UTF-8 解码：遇到非法字节序列即拒绝（不替换成乱码再往下猜）。 */
    private fun decodeStrictly(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
}
