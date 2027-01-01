package com.abyss.tools.core.anur

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 模块的键值存储（`anur.store`）：一个模块最多 64 个键、单值 ≤ 4 KiB。
 * 数值一律按文本存，脚本拿到什么类型由脚本自己决定 —— 存储层不猜。
 */
object AnurKv {

    private val KEY = Regex("^[a-z0-9][A-Za-z0-9_.:-]{0,63}$")
    private val JSON = Json { ignoreUnknownKeys = true; prettyPrint = false }

    @Serializable
    private data class FileFormat(val id: String, val values: Map<String, String>)

    /** 键不合法时返回人话原因。 */
    fun keyProblem(key: String): String? = when {
        key.isEmpty() -> "键不能为空"
        !KEY.matches(key) -> "键「$key」不合法（字母或数字开头，只含字母 / 数字 / _ . : -，不超过 64 字符）"
        else -> null
    }

    fun valueProblem(value: String): String? {
        val bytes = value.toByteArray(Charsets.UTF_8).size
        return if (bytes > AnurSpec.STORE_MAX_VALUE_BYTES) "值 $bytes 字节，上限 ${AnurSpec.STORE_MAX_VALUE_BYTES} 字节" else null
    }

    /** 文件名用 id 的摘要：id 最长 255 字符，加上扩展名会超过文件系统 255 的上限。 */
    private fun fileName(moduleId: String): String = AnurHashes.sha256Hex(moduleId.toByteArray(Charsets.UTF_8)) + ".json"

    fun load(dir: File, moduleId: String): Map<String, String> {
        val file = File(dir, fileName(moduleId))
        if (!file.isFile) return emptyMap()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyMap()
        val parsed = runCatching { JSON.decodeFromString(FileFormat.serializer(), text) }.getOrNull() ?: return emptyMap()
        // 内容里的 id 必须与请求的一致：文件被换过就不能把别人的数据当成这个模块的
        return if (parsed.id == moduleId) parsed.values else emptyMap()
    }

    fun save(dir: File, moduleId: String, values: Map<String, String>) {
        if (values.isEmpty()) {
            File(dir, fileName(moduleId)).delete()
            return
        }
        AnurFiles.atomicWrite(File(dir, fileName(moduleId)), JSON.encodeToString(FileFormat(moduleId, values)).toByteArray(Charsets.UTF_8))
    }

    fun delete(dir: File, moduleId: String) {
        File(dir, fileName(moduleId)).delete()
    }
}

/**
 * 一次运行里的存储视图：读写都在内存，标记 dirty，由运行时在合适的时候落盘。
 * 瞬态模块用 [ephemeral = true]：永不落盘，运行结束即消失。
 */
class AnurKvView(private val dir: File?, private val moduleId: String, ephemeral: Boolean) {
    private val values = LinkedHashMap<String, String>(dir?.let { AnurKv.load(it, moduleId) } ?: emptyMap())
    private val isEphemeral = ephemeral || dir == null

    @Volatile
    var dirty: Boolean = false
        private set

    fun keys(): List<String> = values.keys.toList()

    operator fun get(key: String): String? = values[key]

    /** 设置或删除（value 为 null）。返回错误原因，成功返回 null。 */
    fun put(key: String, value: String?): String? {
        AnurKv.keyProblem(key)?.let { return it }
        if (value != null) {
            AnurKv.valueProblem(value)?.let { return it }
            if (key !in values && values.size >= AnurSpec.STORE_MAX_KEYS) {
                return "存储已满（最多 ${AnurSpec.STORE_MAX_KEYS} 个键）"
            }
        }
        if (value == null) {
            if (values.remove(key) == null) return null
        } else {
            values[key] = value
        }
        dirty = true
        return null
    }

    /** 落盘并清除 dirty。没有改动、或瞬态模块时什么都不做。 */
    fun flush(): Boolean {
        if (!dirty || isEphemeral) return false
        val target = dir ?: return false
        AnurKv.save(target, moduleId, values)
        dirty = false
        return true
    }

    fun clear() {
        if (values.isEmpty()) return
        values.clear()
        dirty = true
    }
}

/** 原子文件写入：先写临时文件并 fsync，再 rename 覆盖 —— 掉电不会留下半个 JSON。 */
object AnurFiles {

    fun atomicWrite(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        java.io.FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw java.io.IOException("无法写入 ${target.name}")
        }
    }

    fun readBytes(file: File, maxBytes: Long): ByteArray? {
        if (!file.isFile || file.length() > maxBytes) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun readText(file: File, maxBytes: Long): String? = readBytes(file, maxBytes)?.toString(Charsets.UTF_8)
}
