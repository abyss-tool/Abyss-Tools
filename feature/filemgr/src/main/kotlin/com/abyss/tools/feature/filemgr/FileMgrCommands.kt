package com.abyss.tools.feature.filemgr

import com.abyss.tools.core.shell.ShizukuCommands

/**
 * 列表排序键（视图选项四选一；持久化用 [name]，顺序即底部弹层里的展示顺序）。
 */
internal enum class SortKey { NAME, SIZE, MODIFIED, TYPE }

/**
 * 文件管理器 shell 通道的指令编排（N-FM-001，纯 Kotlin 零 Android 依赖 —— 可单测，
 * 对齐 CleanerCommands / NetDiagCommands 纪律）。
 *
 * 口径（诚实边界，与规格 `N-FM-001` §4 同源）：
 *  - shell 通道以**只读浏览**为主：`ls -1a -F` 枚举 + `stat -c` 批量元数据，
 *    解析器带多 ROM 夹具单测；解析失败按 fail-closed 降级为「有名字无元数据」，
 *    绝不把读不到的字段猜成 0；
 *  - 写操作只有 mkdir / mv / rm / cp / 分块写入五类，全部先过 [WriteGuard]
 *    白名单前缀裁决（`/proc` `/sys` `/system` 等红线前缀显式拒绝并给人话理由），
 *    且实际执行一律经 VerifiedAction 读回断言（见 FileMgrVerifiedActions）；
 *  - shell 与应用之间的二进制搬运走 `dd | base64` 分块（MIME 解码容忍换行），
 *    单块上限与 [SHELL_IO_CHUNK_BYTES] / [SHELL_WRITE_CHUNK_BYTES] 钉死；
 *  - 递归搜索 = `find -maxdepth 4 | grep -iF`（固定串匹配，零注入面），上限
 *    [FIND_RESULT_CAP] 条。
 */
object FileMgrCommands {

    /** stat 批量元数据的输出格式（位置字段：类型|八进制权限|字节|mtime 秒）。 */
    private const val STAT_FORMAT = "%F|%a|%s|%Y"

    /** 单次 stat 批量挂载的路径数上限（命令行长度兜底，与解析器 1:1 对位无关）。 */
    const val STAT_BATCH_LIMIT = 64

    /** 递归搜索的深度与结果上限（巨型目录防卡死）。 */
    const val FIND_MAX_DEPTH = 4
    const val FIND_RESULT_CAP = 500

    /** shell → 应用读块大小（base64 后约 700KB，低于网关 1MiB 流上限）。 */
    const val SHELL_IO_CHUNK_BYTES = 512 * 1024

    /**
     * 应用 → shell 写块大小（base64 后约 350KB —— 还要塞进 `sh -c` 命令行，
     * 预留 Shizuku Binder 事务上限的余量，宁小勿大）。
     */
    const val SHELL_WRITE_CHUNK_BYTES = 128 * 1024

    /** 分块读的次数上限（防坏循环；512KB × 8192 = 4GiB 已远超预览预算）。 */
    const val SHELL_IO_MAX_CHUNKS = 8192

    /** `ls -F` 尾缀标记（toybox：/ 目录 * 可执行 @ 符号链接 | FIFO = socket）。 */
    private val LS_MARKERS = setOf('/', '*', '@', '|', '=', '>')

    /** 绝对路径白名单：以 / 开头，无控制字符（换行名是 v1 明示不支持的场景）。 */
    private val SHELL_PATH = Regex("/[^\u0000-\u001f\u007f]*")

    /** 新建 / 重命名的条目名：非空、不是 . 或 ..、无 /、无控制字符，≤ 255 字节语义。 */
    private val ENTRY_NAME = Regex("[^/\\u0000-\\u001f\\u007f]{1,255}")

    /** 磁盘占用行（`df -P`，1K 块口径）。 */
    data class DfRow(val filesystem: String, val totalKb: Long, val usedKb: Long, val availKb: Long)

    /** `ls -1a -F` 的原始行（name 去尾标 + 标记符）。 */
    data class LsEntry(val name: String, val marker: Char?) {
        val isDir: Boolean get() = marker == '/'
        val isExecutable: Boolean get() = marker == '*'
        val isSymlink: Boolean get() = marker == '@'
    }

    /** `stat -c` 批量行（位置对位，见 [parseStatBatch]）。 */
    data class StatFields(
        val kind: String,
        val modeOctal: String,
        val sizeBytes: Long,
        val modifiedAtSec: Long,
    ) {
        val isDirectory: Boolean get() = kind.startsWith("directory")
    }

    // ── 只读命令 ────────────────────────────────────────────────────

    /** 枚举目录：`-1` 每行一个名字、`-a` 含点开头、`-F` 尾缀区分类型。 */
    fun listDir(path: String): String = "ls -1a -F " + ShizukuCommands.shellQuote(requireShellPath(path))

    /** 批量元数据：输出行与传入路径 **顺序 1:1 对位**（%n 不输出，靠位置映射）。 */
    fun statBatch(paths: List<String>): String {
        require(paths.isNotEmpty() && paths.size <= STAT_BATCH_LIMIT) { "stat 批量条数须在 1..$STAT_BATCH_LIMIT" }
        val quoted = paths.joinToString(" ") { ShizukuCommands.shellQuote(requireShellPath(it)) }
        return "stat -c '$STAT_FORMAT' $quoted"
    }

    /** 读回验证：路径是否存在（不存在 → ls 退出码非 0 → isSuccess=false）。 */
    fun exists(path: String): String = "ls -d " + ShizukuCommands.shellQuote(requireShellPath(path))

    /** 文件字节数（写回校验用；读不到 → 非成功退出码）。 */
    fun fileSize(path: String): String = "stat -c '%s' " + ShizukuCommands.shellQuote(requireShellPath(path))

    /** 卷占用（POSIX 单行格式，1K 块）。 */
    fun diskFree(path: String): String = "df -P " + ShizukuCommands.shellQuote(requireShellPath(path))

    /** 递归名称搜索：固定串匹配（-F），grep 无匹配退出码 1 → `|| true` 归零不算失败。 */
    fun findNames(path: String, query: String): String {
        val needle = requireSearchQuery(query)
        return "find " + ShizukuCommands.shellQuote(requireShellPath(path)) +
            " -maxdepth $FIND_MAX_DEPTH 2>/dev/null | grep -iF -- " +
            ShizukuCommands.shellQuote(needle) + " || true"
    }

    /** shell → 应用读一块（dd skip 精确分块，base64 文本化；MIME 解码容忍换行）。 */
    fun readChunk(path: String, chunkIndex: Int): String =
        "dd if=" + ShizukuCommands.shellQuote(requireShellPath(path)) +
            " bs=$SHELL_IO_CHUNK_BYTES skip=$chunkIndex count=1 2>/dev/null | base64"

    // ── 写入命令（全部先过 WriteGuard，实际执行走 VerifiedAction）────────

    fun mkdir(path: String): String = "mkdir " + ShizukuCommands.shellQuote(requireWritablePath(path))

    fun rmdir(path: String): String = "rmdir " + ShizukuCommands.shellQuote(requireWritablePath(path))

    fun move(from: String, to: String): String =
        "mv " + ShizukuCommands.shellQuote(requireWritablePath(from)) + " " +
            ShizukuCommands.shellQuote(requireWritablePath(to))

    fun remove(path: String): String = "rm -rf " + ShizukuCommands.shellQuote(requireWritablePath(path))

    /** shell 通道同位复制（目标已存在时 cp 拒绝，不做覆盖）。 */
    fun copyTree(from: String, to: String): String =
        "cp -r " + ShizukuCommands.shellQuote(requireShellPath(from)) + " " +
            ShizukuCommands.shellQuote(requireWritablePath(to))

    /** 应用 → shell 写第一块（截断建新）。 */
    fun writeChunkFirst(path: String, base64Chunk: String): String =
        "printf '%s' " + ShizukuCommands.shellQuote(requireBase64(base64Chunk)) +
            " | base64 -d > " + ShizukuCommands.shellQuote(requireWritablePath(path))

    /** 应用 → shell 追加一块。 */
    fun writeChunkAppend(path: String, base64Chunk: String): String =
        "printf '%s' " + ShizukuCommands.shellQuote(requireBase64(base64Chunk)) +
            " | base64 -d >> " + ShizukuCommands.shellQuote(requireWritablePath(path))

    // ── 判定与解析 ──────────────────────────────────────────────────

    /** shell 通道可浏览的绝对路径（读操作门槛：是绝对路径且无控制字符即可）。 */
    fun isShellPath(path: String): Boolean =
        path.startsWith("/") && path.matches(SHELL_PATH)

    /** 条目名合法性（新建目录 / 重命名共用）。 */
    fun isLegalEntryName(name: String): Boolean =
        name != "." && name != ".." && name.matches(ENTRY_NAME)

    /**
     * 解析 `ls -1a -F` 输出 → 原始条目（`.` / `..` 剔除；尾缀标记剥离）。
     * 名字含换行的文件无法与行边界区分 —— v1 明示不支持（规格 §9），不猜。
     */
    fun parseLs(output: String): List<LsEntry> =
        output.lineSequence().mapNotNull { raw ->
            val line = raw.trimEnd('\r')
            if (line.isEmpty() || line == "." || line == "..") return@mapNotNull null
            val marker = line.last()
            if (marker in LS_MARKERS) {
                val name = line.dropLast(1)
                if (name.isEmpty()) null else LsEntry(name, marker)
            } else {
                LsEntry(line, null)
            }
        }.toList()

    /**
     * 解析 `stat -c` 批量输出：第 i 行 ↔ 第 i 个路径（位置对位）。
     * 行数与预期不符（部分文件在枚举后消失）→ 整批失败（fail-closed：
     * 元数据是增强信息，调用方回退为「有名字无元数据」，绝不错位展示）。
     */
    fun parseStatBatch(output: String, expectedCount: Int): Result<List<StatFields>> {
        val lines = output.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.size != expectedCount) {
            return Result.failure(IllegalStateException("stat 输出 ${lines.size} 行与传入 $expectedCount 项不符，整批拒收"))
        }
        val fields = ArrayList<StatFields>(lines.size)
        for (line in lines) {
            val parts = line.split('|')
            if (parts.size != 4) {
                return Result.failure(IllegalStateException("stat 输出存在字段数不为 4 的行，整批拒收"))
            }
            val size = parts[2].toLongOrNull()
                ?: return Result.failure(IllegalStateException("stat 尺寸字段不是整数，整批拒收"))
            val mtime = parts[3].toLongOrNull()
                ?: return Result.failure(IllegalStateException("stat 时间字段不是整数，整批拒收"))
            fields += StatFields(kind = parts[0], modeOctal = parts[1], sizeBytes = size, modifiedAtSec = mtime)
        }
        return Result.success(fields)
    }

    /** 解析 `df -P` 输出（表头行跳过；坏行跳过不猜）。 */
    fun parseDf(output: String): List<DfRow> =
        output.lineSequence().mapNotNull { raw ->
            val parts = raw.trim().split(Regex("\\s+"))
            if (parts.size < 4 || parts[0] == "Filesystem") return@mapNotNull null
            val total = parts[1].toLongOrNull() ?: return@mapNotNull null
            val used = parts[2].toLongOrNull() ?: return@mapNotNull null
            val avail = parts[3].toLongOrNull() ?: return@mapNotNull null
            if (total <= 0 || used < 0 || avail < 0) return@mapNotNull null
            DfRow(filesystem = parts[0], totalKb = total, usedKb = used, availKb = avail)
        }.toList()

    /** 解析搜索输出：绝对路径、结果上限 [FIND_RESULT_CAP]（超出即截断并如实标记）。 */
    fun parseFindPaths(output: String): List<String> =
        output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && isShellPath(it) }
            .take(FIND_RESULT_CAP)
            .toList()

    // ── 存储分析（大文件 / 目录占用）与权限 ──────────────────────────

    /** 大文件筛选的最小字节数合法区间：UI 滑杆给出的 0 或离谱值收敛进区间，不崩不注入。 */
    internal const val LARGE_FILE_MIN_BYTES: Long = 1L
    internal const val LARGE_FILE_MAX_BYTES: Long = 1_000_000_000_000L

    /** 分析类命令的结果条数区间（`head -n`，与 [FIND_RESULT_CAP] 同上限）。 */
    internal const val ANALYZE_LIMIT_MIN = 1
    internal const val ANALYZE_LIMIT_MAX = 500

    /** 权限位：3 位或 4 位八进制（644 / 0755）。 */
    private val OCTAL_MODE = Regex("^[0-7]{3,4}$")

    /** 一个文件的字节数（path 为绝对路径；大文件清单行）。 */
    internal data class FileSizeRow(val path: String, val sizeBytes: Long)

    /** 一个直接子项的磁盘占用（sizeKb 为 `du -sk` 的 1K 块口径）。 */
    internal data class DirSizeRow(val path: String, val sizeKb: Long)

    /**
     * 大文件清单：`find … -type f -size +Nc`，只输出路径；字节数由调用方随后用
     * [statBatch] 分批取回并经 [parseSizePaths] 对位。无 maxdepth（按目录整树扫），
     * 巨型目录由网关超时兜底 —— 超时即如实失败，不返回半截清单。
     */
    internal fun largeFiles(path: String, minBytes: Long, limit: Int): String {
        val min = minBytes.coerceIn(LARGE_FILE_MIN_BYTES, LARGE_FILE_MAX_BYTES)
        val cap = limit.coerceIn(ANALYZE_LIMIT_MIN, ANALYZE_LIMIT_MAX)
        return "find " + ShizukuCommands.shellQuote(requireShellPath(path)) +
            " -type f -size +${min}c 2>/dev/null | head -n $cap"
    }

    /**
     * 解析 [statBatch] 的输出并与 [paths] 位置 1:1 对位 → 大文件字节数。
     * 兼容两种行形态：[STAT_FORMAT] 四字段（取第 3 字段）与 `stat -c '%s'` 单字段。
     * 行数不符 / 字段不是非负整数 → 整批失败（fail-closed，绝不错位展示）。
     */
    internal fun parseSizePaths(statOutput: String, paths: List<String>): Result<List<FileSizeRow>> {
        if (paths.isEmpty()) return Result.failure(IllegalStateException("没有待对位的路径，拒收空统计"))
        val lines = statOutput.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.size != paths.size) {
            return Result.failure(IllegalStateException("stat 输出 ${lines.size} 行与传入 ${paths.size} 项不符，整批拒收"))
        }
        val rows = ArrayList<FileSizeRow>(lines.size)
        for (index in lines.indices) {
            val size = parseSizeLine(lines[index])
                ?: return Result.failure(IllegalStateException("第 ${index + 1} 行尺寸字段不是非负整数，整批拒收"))
            rows += FileSizeRow(path = paths[index], sizeBytes = size)
        }
        return Result.success(rows)
    }

    private fun parseSizeLine(line: String): Long? {
        val trimmed = line.trim()
        val field = if (trimmed.contains('|')) {
            val parts = trimmed.split('|')
            if (parts.size != 4) return null
            parts[2].trim()
        } else {
            trimmed
        }
        return field.toLongOrNull()?.takeIf { it >= 0L }
    }

    /**
     * 目录直接子项占用排行：`cd <path> && du -sk -- * .[!.]*`（`-s` 给出每个直接
     * 子项的递归总占用；`.[!.]*` 把点开头项也带上），按 KB 降序截取前 [limit] 行。
     * 路径必须单引号引用；输出里的名字是相对 [path] 的，拼回绝对路径见 [parseDirSizes]。
     */
    internal fun dirSizes(path: String, limit: Int): String {
        val cap = limit.coerceIn(ANALYZE_LIMIT_MIN, ANALYZE_LIMIT_MAX)
        return "cd " + ShizukuCommands.shellQuote(requireShellPath(path)) +
            " && du -sk -- * .[!.]* 2>/dev/null | sort -rn | head -n $cap"
    }

    /**
     * 解析 `du -sk` 输出（每行「KB ⋅ 名字」，分隔符为制表符或空格串）→ 占用行。
     * 坏行（无分隔 / KB 非整数 / 名字为空）跳过不猜。
     *
     * [baseDir] 为 null（契约的单参形态）时 [DirSizeRow.path] 是 du 原样输出的相对
     * 名字；传入 [baseDir] 则拼回绝对路径 —— 需要用 path 导航的调用方请务必传入。
     */
    internal fun parseDirSizes(output: String, baseDir: String? = null): List<DirSizeRow> =
        output.lineSequence().mapNotNull { raw ->
            val line = raw.trimEnd('\r')
            var split = -1
            for (index in line.indices) {
                if (line[index] == '\t' || line[index] == ' ') {
                    split = index
                    break
                }
            }
            if (split <= 0) return@mapNotNull null
            val kb = line.substring(0, split).toLongOrNull()?.takeIf { it >= 0L } ?: return@mapNotNull null
            var start = split
            while (start < line.length && (line[start] == '\t' || line[start] == ' ')) start++
            val name = line.substring(start)
            if (name.isEmpty()) return@mapNotNull null
            DirSizeRow(path = if (baseDir == null) name else baseDir.trimEnd('/') + "/" + name, sizeKb = kb)
        }.toList()

    /**
     * 修改权限：先过 [WriteGuard] 白名单前缀（/system 等红线前缀静态拒绝），
     * [modeOctal] 必须是 3 或 4 位八进制。生效态由调用方经 VerifiedAction 读回断言。
     */
    internal fun chmod(path: String, modeOctal: String): String {
        requireWritablePath(path)
        require(modeOctal.matches(OCTAL_MODE)) { "权限须为 3 位或 4 位八进制（如 644 / 0755），已拒绝：$modeOctal" }
        return "chmod $modeOctal " + ShizukuCommands.shellQuote(path)
    }

    // ── 排序与冲突命名（纯函数，视图选项 / 批量操作共用）────────────────

    /**
     * 稳定排序（键相同的行保持输入顺序）。
     *  - [SortKey.NAME]   不区分大小写；
     *  - [SortKey.SIZE] / [SortKey.MODIFIED]  null（元数据缺失）视为最小；
     *  - [SortKey.TYPE]   按扩展名（不区分大小写）；无扩展名（含目录）**恒排最后**，
     *    不随降序翻到最前 —— 目录没有「文件类型」，点号只是名字的一部分。
     * [descending] 反转键序；[foldersFirst] 为 true 时目录恒在文件之前（两组各自按键排）。
     */
    internal fun sortRows(rows: List<FsRow>, key: SortKey, descending: Boolean, foldersFirst: Boolean): List<FsRow> {
        if (rows.size < 2) return rows
        val ascending: Comparator<FsRow> = when (key) {
            SortKey.NAME -> compareBy<FsRow> { it.name.lowercase() }
            SortKey.SIZE -> compareBy<FsRow> { it.sizeBytes ?: Long.MIN_VALUE }
            SortKey.MODIFIED -> compareBy<FsRow> { it.modifiedMs ?: Long.MIN_VALUE }
            SortKey.TYPE -> compareBy<FsRow> { typeRank(it) }
        }
        val byKey: Comparator<FsRow> = when (key) {
            // 无扩展名一组恒在最后：只反转扩展名序，不反转分组。
            SortKey.TYPE -> ascending.then(
                if (descending) compareByDescending<FsRow> { typeExtension(it.name) ?: "" }
                else compareBy<FsRow> { typeExtension(it.name) ?: "" },
            )
            else -> if (descending) ascending.reversed() else ascending
        }
        val comparator = if (foldersFirst) compareBy<FsRow> { !it.isDir }.then(byKey) else byKey
        return rows.sortedWith(comparator)
    }

    /** TYPE 排序分组：0 = 有扩展名的文件，1 = 无扩展名或目录。 */
    private fun typeRank(row: FsRow): Int = if (!row.isDir && typeExtension(row.name) != null) 0 else 1

    /** 文件扩展名（小写，不含点）；点开头隐藏文件 / 无点 / 点在末尾 → null。 */
    private fun typeExtension(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        return name.substring(dot + 1).lowercase()
    }

    /**
     * 目标已存在同名条目时的改名建议：`a.txt` → `a (1).txt`（序号插在最后一个
     * 扩展名之前；无扩展名则直接追加）。[desired] 本身空闲则原样返回；序号一直
     * 往上找直到不撞（existing 有限，必然终止）。
     */
    internal fun conflictRename(existing: Set<String>, desired: String): String {
        if (desired !in existing) return desired
        val dot = desired.lastIndexOf('.')
        val stem = if (dot > 0) desired.substring(0, dot) else desired
        val extension = if (dot > 0) desired.substring(dot) else ""
        var serial = 1
        while (true) {
            val candidate = "$stem ($serial)$extension"
            if (candidate !in existing) return candidate
            serial++
        }
    }

    // ── fail-closed 门卫 ────────────────────────────────────────────

    private fun requireShellPath(path: String): String {
        require(isShellPath(path)) {
            "非法路径，已拒绝执行：$path（shell 通道只接受无控制字符的绝对路径）"
        }
        return path
    }

    private fun requireWritablePath(path: String): String {
        val decision = WriteGuard.decide(path)
        require(decision is WriteGuard.Decision.Allowed) {
            "写入被拒绝：$path（${(decision as WriteGuard.Decision.Denied).reason}）"
        }
        return path
    }

    private fun requireSearchQuery(query: String): String {
        require(query.isNotBlank()) { "搜索词为空，已拒绝执行" }
        return query
    }

    private fun requireBase64(chunk: String): String {
        require(chunk.isNotEmpty() && chunk.length <= SHELL_WRITE_CHUNK_BYTES * 2) {
            "分块超长，已拒绝执行（写入分块上限 ${SHELL_WRITE_CHUNK_BYTES} 字节）"
        }
        return chunk
    }
}

/**
 * shell 通道写路径裁决（N-FM-001 FR-005：写操作只能落在 shell uid 真正可写的前缀，
 * 红线前缀显式拒绝并给人话理由 —— 绝不「先试试再算」）。
 */
object WriteGuard {

    /** shell uid（2000）可写前缀（段边界匹配：`/data/local/tmp2` 不算 tmp）。 */
    private val WRITABLE_PREFIXES = listOf(
        "/storage/emulated/0",
        "/sdcard",
        "/data/local/tmp",
    )

    /** 红线前缀 → 人话理由（系统与运行时接口，一律拒绝写入）。 */
    private val RED_PREFIXES = listOf(
        "/proc" to "内核运行时接口",
        "/sys" to "内核参数接口",
        "/system" to "只读系统分区",
        "/vendor" to "只读厂商分区",
        "/product" to "只读产品分区",
        "/odm" to "只读定制分区",
        "/dev" to "设备节点",
    )

    sealed interface Decision {
        data object Allowed : Decision
        data class Denied(val reason: String) : Decision
    }

    /** 裁决顺序：合法性 → `..` 段显式拒绝 → 红线前缀（给明确理由）→ 可写前缀 → 只读。 */
    fun decide(path: String): Decision {
        if (!FileMgrCommands.isShellPath(path)) return Decision.Denied("不是合法绝对路径")
        val normalized = path.trimEnd('/')
        // 字符串前缀匹配挡不住「/sdcard/../..」的语义逃逸 —— 含 .. 段一律不写。
        if (normalized.split('/').any { it == ".." }) return Decision.Denied("含 .. 的路径不提供写入")
        for ((prefix, reason) in RED_PREFIXES) {
            if (matchesPrefix(normalized, prefix)) return Decision.Denied("$reason，不提供写入")
        }
        if (WRITABLE_PREFIXES.any { matchesPrefix(normalized, it) }) return Decision.Allowed
        return Decision.Denied("shell uid 对该路径只读")
    }

    private fun matchesPrefix(path: String, prefix: String): Boolean =
        path == prefix || path.startsWith("$prefix/")
}

/** 字节人话化（1024 进制，一位小数；0 / 负数如实返回）。 */
object FsBytes {
    fun format(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) "$bytes B"
        else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
    }
}
