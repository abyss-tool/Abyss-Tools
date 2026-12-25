package com.abyss.tools.feature.filemgr

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 回收站内核（N-RECV-001，纯 Kotlin + kotlinx-serialization —— 可单测，
 * JSON 契约纪律对齐剪贴板 history.json 先例）。
 *
 * 口径（诚实边界，与规格 `N-RECV-001` 同源）：
 *  - 只覆盖文件管理器自身的删除动作 —— 删除 = 先把内容拷入回收站、再删原件，
 *    任一步失败则中止并保留原件（fail-closed，绝不出现「两边都没有」）；
 *  - 目录布局：`trash/<时间戳-随机>/{payload, meta.json}`；meta 损坏 → 列为
 *    「损坏条目」交人工处理，**自动清理只动有有效 meta 的过期条目**（读不出
 *    删除时间的条目不猜、不删）；
 *  - 保留期 7 天：回收站页每次打开先跑 [sweep]，过期条目整目录清除；
 *  - 恢复计划 fail-closed：目标被占用 / 目标父不可写 / 未知来源通道 → 保留
 *    条目并给人话理由，绝不覆盖既有文件。
 */
object FileMgrTrash {

    /** 回收站保留期（7 天）。 */
    const val RETENTION_MS: Long = 7L * 24 * 60 * 60 * 1000

    /** 条目内载荷文件名（固定名，原名进 meta；避免与 meta.json 撞名）。 */
    const val PAYLOAD_NAME = "payload"

    /** 元数据文件名。 */
    const val META_NAME = "meta.json"

    private val json = Json { ignoreUnknownKeys = true }

    /** 删除来源通道（meta 里存字符串，枚举演进不破坏旧条目）。 */
    @Serializable
    data class TrashMeta(
        val id: String,
        /** [ChannelKind.name]：SAF / SHELL / LOCAL。 */
        val originKind: String,
        /** 原父位置引用：SAF = 父 document uri 字符串；shell / local = 父绝对路径。 */
        val originParent: String,
        /** 原显示名。 */
        val displayName: String,
        val sizeBytes: Long,
        val deletedAtMs: Long,
    )

    /** 回收站一条（kind 为 SAF 时 parentRef 是 uri 字符串）。 */
    data class TrashEntry(
        val dir: File,
        val meta: TrashMeta?,
        val payload: File?,
    ) {
        val isBroken: Boolean get() = meta == null || payload == null
    }

    /** 恢复计划（fail-closed：任何不 Ready 的计划都保留条目并给人话理由）。 */
    sealed interface RestorePlan {
        data object Ready : RestorePlan
        data object Occupied : RestorePlan
        data class NotWritable(val reason: String) : RestorePlan
        data object Broken : RestorePlan
    }

    // ── 布局与扫描 ───────────────────────────────────────────────────

    /** 回收站根（filesDir 优先于外部专属目录：不占用用户可见存储、卸载即除）。 */
    fun root(contextFilesDir: File): File = File(contextFilesDir, "filemgr/trash")

    /** 新条目目录（时间戳 + 随机后缀，同毫秒不撞名）。 */
    fun newEntryDir(root: File, nowMs: Long): File {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS", java.util.Locale.US).format(java.util.Date(nowMs))
        val suffix = Integer.toHexString((Math.random() * Int.MAX_VALUE).toInt())
        val dir = File(root, "$stamp-$suffix")
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw java.io.IOException("无法创建回收站条目目录：${dir.absolutePath}")
        }
        return dir
    }

    /** 全量扫描（meta / payload 缺失 → broken 条目，照列不吞；载荷可为目录树）。 */
    fun scan(root: File): List<TrashEntry> {
        val dirs = root.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.map { dir ->
            val meta = runCatching {
                val file = File(dir, META_NAME)
                if (!file.isFile) return@runCatching null
                json.decodeFromString(TrashMeta.serializer(), file.readText())
            }.getOrNull()
            TrashEntry(dir = dir, meta = meta, payload = File(dir, PAYLOAD_NAME).takeIf { it.exists() })
        }.sortedByDescending { it.meta?.deletedAtMs ?: 0L }
    }

    /** 写 meta（删除流程的最后一步 —— 写失败则整个条目作废并清目录）。 */
    fun writeMeta(entryDir: File, meta: TrashMeta) {
        File(entryDir, META_NAME).writeText(json.encodeToString(TrashMeta.serializer(), meta))
    }

    // ── 保留期清理（FR：7 天自动清理）────────────────────────────────

    /** 过期清扫：只清「meta 可读且超期」的条目；损坏条目不动（交人工）。 */
    fun sweep(root: File, nowMs: Long): List<File> {
        val purged = ArrayList<File>()
        scan(root).forEach { entry ->
            val meta = entry.meta ?: return@forEach
            if (nowMs - meta.deletedAtMs > RETENTION_MS) {
                if (entry.dir.deleteRecursively()) purged += entry.dir
            }
        }
        return purged
    }

    // ── 恢复计划 ────────────────────────────────────────────────────

    /**
     * 恢复前裁决：目标同名是否已存在 / 目标父是否可写。
     * 参数由 Io 层按通道实测后传入（内核不做 IO，纯决策可单测）。
     */
    fun planRestore(meta: TrashMeta?, targetExists: Boolean, targetWritable: Boolean): RestorePlan = when {
        meta == null -> RestorePlan.Broken
        !targetWritable -> RestorePlan.NotWritable("目标位置不可写（shell uid 只读或目录已消失）")
        targetExists -> RestorePlan.Occupied
        else -> RestorePlan.Ready
    }

    /** 恢复后的显示名（SAF provider 自动改名时不覆盖既有文件；返回 null = 恢复失败）。 */
    fun readMeta(entryDir: File): TrashMeta? = runCatching {
        val file = File(entryDir, META_NAME)
        if (!file.isFile) return@runCatching null
        json.decodeFromString(TrashMeta.serializer(), file.readText())
    }.getOrNull()

    /** 目录载荷的递归大小（meta.sizeBytes 用；失败按 0 如实记）。 */
    fun dirSize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) total += file.length()
        }
        return total
    }
}
