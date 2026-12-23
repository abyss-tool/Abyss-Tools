package com.abyss.tools.feature.cleaner

/**
 * 应用残留清理与存储占用分析的系统级指令编排（纯 Kotlin，零 Android 依赖 ——
 * 可单测，对齐 appmgr 的 AppManagerCommands 纪律）。
 *
 * 口径（诚实边界，与规格 `N-CLN-001` §4 同源）：
 *  - 残留判定 = `/sdcard/Android/{data,obb}` 下的目录名（= 包名）**不在**
 *    `pm list packages -u --user 0` 全集里 —— `-u` 含「已卸载但保留数据」的
 *    包，所以 `pm uninstall -k`（N-DBL-001）保留的数据目录不会被误判为残留；
 *  - 删除只有两种形态：残留目录 `rm -rf /sdcard/Android/<section>/<pkg>`（包名
 *    过白名单）与空目录 `rmdir '<path>'`（路径过白名单；rmdir 只删空目录，
 *    天然不会误删内容）—— 不提供任何「按扩展名 / 按大小」的批量删除；
 *  - 占用排行 = `du -sk` 对共享存储一级目录的统计口径（不进 /data/data：
 *    shell uid 不可读，页面如实标注）。
 */
object CleanerCommands {

    /** 合法包名白名单：段 = 字母/数字/下划线，至少两个段。 */
    private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

    /** 安全路径：以 /sdcard/ 开头，不含控制字符 / 引号 / 反斜杠 / shell 元字符。 */
    private val SAFE_PATH = Regex("/sdcard(?:/[^\u0000-\u001f\u007f'\"`\\\\;&|<>()\\[\\]{}\\$*?!~]+)*")

    /** `pm list packages` 行前缀。 */
    private const val PACKAGE_LINE_PREFIX = "package:"

    /** 残留扫描的两个根目录（目录名即包名）。 */
    enum class Section(val arg: String, val label: String) {
        DATA("data", "data"),
        OBB("obb", "obb"),
        ;

        companion object {
            fun ofArg(arg: String): Section? = entries.firstOrNull { it.arg == arg }
        }
    }

    /** 占用排行条目（[kilobytes] 来自 `du -sk`）。 */
    data class UsageEntry(val kilobytes: Long, val path: String) {
        val name: String get() = path.trimEnd('/').substringAfterLast('/')
    }

    /** 残留条目：包名 + 所在根目录。 */
    data class Corpse(val pkg: String, val section: Section)

    // ── 只读命令 ────────────────────────────────────────────────────

    /** 列出两个残留根目录下的目录名（`ls -1 dirA dirB` 会输出「目录:」分组头）。 */
    fun listDataDirs(): String = "ls -1 /sdcard/Android/data /sdcard/Android/obb"

    /** 系统已知的全部包（`-u` 含已卸载但保留数据的包）。 */
    fun listKnownPackages(): String = "pm list packages -u --user 0"

    /** 浅层空目录扫描（限深 5 层，避免全盘遍历卡死）。 */
    fun findEmptyDirs(): String = "find /sdcard -maxdepth 5 -type d -empty"

    /** 共享存储一级目录占用（KB）。 */
    fun diskUsage(): String = "du -sk /sdcard/*/"

    // ── 写入命令（全部过白名单）────────────────────────────────────

    /** 删除残留目录（包名白名单）。 */
    fun removeDataDir(section: Section, pkg: String): String =
        "rm -rf /sdcard/Android/${section.arg}/" + requireValidPackage(pkg)

    /** 删除空目录（路径白名单 + 单引号引用；rmdir 仅对空目录生效）。 */
    fun removeEmptyDir(path: String): String = "rmdir '" + requireSafePath(path).replace("'", "") + "'"

    /** 读回验证：路径是否仍存在（不存在时 ls 退出码非 0 → isSuccess=false）。 */
    fun existsQuery(path: String): String = "ls -d '" + requireSafePath(path) + "'"

    /** 残留目录路径（供读回验证）。 */
    fun dataDirPath(section: Section, pkg: String): String =
        "/sdcard/Android/${section.arg}/" + requireValidPackage(pkg)

    // ── 判定与解析 ──────────────────────────────────────────────────

    fun isValidPackageName(pkg: String): Boolean = pkg.matches(PACKAGE_NAME)

    /** 安全路径白名单：/sdcard 下、无 `..` 段、无控制字符与 shell 元字符。 */
    fun isSafePath(path: String): Boolean =
        path.matches(SAFE_PATH) && path.split('/').none { it == ".." }

    /** 残留 = 目录名不在系统已知包全集里。 */
    fun corpses(dirs: Map<Section, List<String>>, known: Set<String>): List<Corpse> =
        Section.entries.flatMap { section ->
            dirs[section].orEmpty().filter { it !in known }.map { Corpse(it, section) }
        }

    /**
     * 解析 `ls -1 /sdcard/Android/data /sdcard/Android/obb` 输出：以「根目录:」
     * 行切换分组，其余非空行过包名白名单后归入当前分组；坏行跳过不猜。
     */
    fun parseDataDirs(output: String): Map<Section, List<String>> {
        val result = mutableMapOf<Section, MutableList<String>>()
        var current: Section? = null
        output.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            val header = line.removeSuffix(":")
            val headerSection = Section.ofArg(header.substringAfterLast('/'))
            if (line.endsWith(":") && header.startsWith("/sdcard/Android/") && headerSection != null) {
                current = headerSection
                return@forEach
            }
            val section = current ?: return@forEach
            if (isValidPackageName(line)) result.getOrPut(section) { mutableListOf() }.add(line)
        }
        return result
    }

    /** 解析 `pm list packages` 系列输出 → 包名集合（坏行跳过）。 */
    fun parsePackageList(output: String): Set<String> = buildSet {
        output.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.startsWith(PACKAGE_LINE_PREFIX)) return@forEach
            val pkg = line.removePrefix(PACKAGE_LINE_PREFIX).trim()
            if (isValidPackageName(pkg)) add(pkg)
        }
    }

    /** 解析 `find … -type d -empty` 输出 → 安全路径列表（不过白名单的行跳过）。 */
    fun parseEmptyDirs(output: String): List<String> =
        output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && isSafePath(it) }.toList()

    /** 解析 `du -sk` 输出 → 占用条目（降序；坏行跳过）。 */
    fun parseDiskUsage(output: String): List<UsageEntry> =
        output.lineSequence().mapNotNull { raw ->
            val line = raw.trim()
            val sep = line.indexOfFirst { it == '\t' || it == ' ' }
            if (sep <= 0) return@mapNotNull null
            val kb = line.substring(0, sep).toLongOrNull() ?: return@mapNotNull null
            val path = line.substring(sep + 1).trim()
            if (!isSafePath(path)) return@mapNotNull null
            UsageEntry(kb, path)
        }.sortedByDescending { it.kilobytes }.toList()

    // ── fail-closed 门卫 ────────────────────────────────────────────

    private fun requireValidPackage(pkg: String): String {
        require(isValidPackageName(pkg)) {
            "非法包名，已拒绝执行：$pkg（包名只允许字母/数字/下划线与点）"
        }
        return pkg
    }

    private fun requireSafePath(path: String): String {
        require(isSafePath(path)) {
            "非法路径，已拒绝执行：$path（只允许 /sdcard 下不含特殊字符的路径）"
        }
        return path
    }
}

/** 字节人话化（1024 进制，一位小数；0 / 负数如实返回）。 */
object CleanerBytes {
    fun format(kilobytes: Long): String {
        if (kilobytes <= 0) return "0 B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = kilobytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) "${kilobytes} KB" else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
    }
}
