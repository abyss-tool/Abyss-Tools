package com.abyss.tools.feature.sysprobe

import com.abyss.tools.core.shell.ShizukuCommands

/**
 * 进程监视器的指令编排与解析内核（N-PMON-001，纯 Kotlin 零 Android 依赖 ——
 * 可单测，对齐 CleanerCommands / NetStatsParser 纪律）。
 *
 * 口径（诚实边界，与规格 `N-PMON-001` §4 同源）：
 *  - **dump 快照语义**：一次性查看，页面离开即停 —— 不驻留服务、不后台轮询
 *    （Android 16 FGS 配额纪律，`N-CMP-002` 援引）；「跟随」档只在前台可见时
 *    节流轮询；
 *  - ps / dumpsys meminfo / /proc/meminfo 的输出格式没有稳定契约可镜像
 *    （跨版本与 OEM 漂移）—— 解析器**按表头列名定位**（不按列序猜测），
 *    坏行跳过计数上报，绝不显示半解析行；
 *  - 强停只对**合法包名**提供（`requireSafeToken` 白名单），不可逆动作走
 *    apply + `pidof` 读回断言（对齐 `N-CLN-001` 不可逆动作的断言范式，无
 *    回滚语义 —— 回滚会在页面上谎称「能撤销强停」）。
 */
object SysProbeCommands {

    /** 进程列表命令（固定列序；解析按表头自适应 USER 变体）。 */
    fun processList(): String = "ps -A -o PID,PPID,UID,NAME,RSS,WCHAN,STATE"

    /** 单进程内存分项（pid 只接本列表解析出的整数，无注入面）。 */
    fun meminfoOf(pid: Int): String = "dumpsys meminfo $pid"

    /** 设备内存总览（前几行）。 */
    fun procMeminfo(): String = "cat /proc/meminfo"

    /** 强停（包名白名单；不可逆，读回断言在页面侧完成）。 */
    fun forceStop(packageName: String): String =
        "am force-stop " + ShizukuCommands.requireSafeToken(packageName, "包名")

    /** 读回断言：包名是否仍有存活进程（无输出 → 退出码非 0 → isSuccess=false）。 */
    fun pidOf(packageName: String): String =
        "pidof " + ShizukuCommands.requireSafeToken(packageName, "包名")

    /** dumpsys activity processes 单包摘要（详情页补充段）。 */
    fun activityProcesses(packageName: String): String =
        "dumpsys activity processes " + ShizukuCommands.requireSafeToken(packageName, "包名")

    // ── 模型 ────────────────────────────────────────────────────────

    /** 一行进程。 */
    data class PsRow(
        val pid: Int,
        val ppid: Int,
        val uid: Int?,
        val user: String?,
        val name: String,
        val rssKb: Long?,
        val wchan: String?,
        val state: String?,
    ) {
        /** 内核线程：方括号名或 uid 0 且父为 2（kthreadd）。 */
        val isKernel: Boolean get() = name.startsWith("[") || (uid == 0 && ppid == 2 && name !in SYSTEM_USERLAND)
        /** 形如包名的用户态应用进程。 */
        val looksLikeApp: Boolean get() = PACKAGE_NAME.containsMatchIn(name) && !isKernel
    }

    /** 解析结果（坏行计数如实上报，不吞）。 */
    data class PsSnapshot(
        val rows: List<PsRow>,
        val skippedLines: Int,
        val userColumn: Boolean,
    )

    /** /proc/meminfo 前四行口径。 */
    data class ProcMeminfo(
        val totalKb: Long?,
        val freeKb: Long?,
        val availableKb: Long?,
        val buffersKb: Long?,
    )

    /** dumpsys meminfo 分项（Pss Total 列；读不到的字段如实 null）。 */
    data class MemDetail(
        val nativeHeapPss: Long?,
        val dalvikHeapPss: Long?,
        val totalPss: Long?,
        val views: Int?,
        val viewRoots: Int?,
        val appContexts: Int?,
        val activities: Int?,
    )

    private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

    /** 方括号名以外的 uid0 用户态系统进程名兜底集合（非内核线程）。 */
    private val SYSTEM_USERLAND = setOf("init", "zygote", "zygote64", "servicemanager", "surfaceflinger", "logd", "audioserver")

    private val INT = Regex("-?\\d+")

    // ── 解析 ────────────────────────────────────────────────────────

    /**
     * 解析 `ps -A -o …` 输出：首行为表头，按列名定位（PID / PPID / UID / USER /
     * NAME / RSS / WCHAN / STATE）；行 token 数不足表头列数 → 坏行跳过计数。
     */
    fun parseProcesses(output: String): PsSnapshot {
        val lines = output.lineSequence().map { it.trimEnd('\r') }.toList()
        if (lines.isEmpty()) return PsSnapshot(emptyList(), 0, userColumn = false)
        val header = lines.first().trim().split(Regex("\\s+"))
        if (!header.contains("PID") || !header.contains("NAME")) {
            return PsSnapshot(emptyList(), lines.size, userColumn = false)
        }
        fun indexOf(column: String) = header.indexOfFirst { it.equals(column, ignoreCase = true) }.takeIf { it >= 0 }
        val iPid = indexOf("PID")!!
        val iName = indexOf("NAME")!!
        val iPpid = indexOf("PPID")
        val iUid = indexOf("UID")
        val iUser = indexOf("USER")
        val iRss = indexOf("RSS")
        val iWchan = indexOf("WCHAN")
        val iState = indexOf("STATE")
        val width = header.size

        val rows = ArrayList<PsRow>()
        var skipped = 0
        for (raw in lines.drop(1)) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val tokens = line.split(Regex("\\s+"))
            // NAME（comm）不含空格；token 数应等于列数。个别 ROM 会把 STATE 省成单字母
            // 粘连 —— token 数不齐一律按坏行跳过，绝不猜列序。
            if (tokens.size < width) {
                skipped++
                continue
            }
            fun token(index: Int?): String? = index?.let { tokens.getOrNull(it) }
            val pid = token(iPid)?.let { it.toIntOrNull() }
            val name = token(iName)
            if (pid == null || name == null) {
                skipped++
                continue
            }
            rows += PsRow(
                pid = pid,
                ppid = token(iPpid)?.toIntOrNull() ?: -1,
                uid = token(iUid)?.takeIf { INT.matches(it) }?.toIntOrNull(),
                user = token(iUser),
                name = name,
                rssKb = token(iRss)?.toLongOrNull(),
                wchan = token(iWchan)?.takeIf { it != "0" },
                state = token(iState),
            )
        }
        return PsSnapshot(rows = rows, skippedLines = skipped, userColumn = iUser != null)
    }

    /** 解析 /proc/meminfo（前四行口径，坏行跳过）。 */
    fun parseProcMeminfo(output: String): ProcMeminfo {
        val map = HashMap<String, Long>()
        output.lineSequence().map { it.trim() }.take(20).forEach { line ->
            val sep = line.indexOf(':')
            if (sep <= 0) return@forEach
            val label = line.substring(0, sep).trim()
            val value = line.substring(sep + 1).trim().substringBefore(' ').toLongOrNull() ?: return@forEach
            map[label] = value
        }
        return ProcMeminfo(
            totalKb = map["MemTotal"],
            freeKb = map["MemFree"],
            availableKb = map["MemAvailable"],
            buffersKb = map["Buffers"],
        )
    }

    /** 解析 dumpsys meminfo <pid>：标签行按缩进 + 行首标签识别（Pss Total 列）。 */
    fun parseMemDetail(output: String): MemDetail {
        var nativeHeap: Long? = null
        var dalvikHeap: Long? = null
        var totalPss: Long? = null
        var views: Int? = null
        var viewRoots: Int? = null
        var appContexts: Int? = null
        var activities: Int? = null
        output.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            val trimmed = line.trim()
            // 「Native Heap   12345 …」—— 行首标签 + 数字列；Pss Total 是第一列。
            if (nativeHeap == null && trimmed.startsWith("Native Heap")) {
                nativeHeap = firstLong(trimmed.removePrefix("Native Heap"))
            }
            if (dalvikHeap == null && trimmed.startsWith("Dalvik Heap")) {
                dalvikHeap = firstLong(trimmed.removePrefix("Dalvik Heap"))
            }
            if (totalPss == null && trimmed.startsWith("TOTAL PSS:")) {
                totalPss = firstLong(trimmed.removePrefix("TOTAL PSS:"))
            }
            if (totalPss == null && trimmed == "TOTAL PSS") {
                // 新版 dumpsys 的合计行形如「TOTAL PSS:   23456」，也有「TOTAL」表行。
                totalPss = null
            }
            if (views == null && trimmed.contains("Views:")) {
                views = intAfter(trimmed, "Views:")
                viewRoots = intAfter(trimmed, "ViewRootImpl:")
            }
            if (appContexts == null && trimmed.contains("AppContexts:")) {
                appContexts = intAfter(trimmed, "AppContexts:")
                activities = intAfter(trimmed, "Activities:")
            }
        }
        // 老版 dumpsys：TOTAL 行在分项表里（缩进两空格 + TOTAL + 数字）。
        if (totalPss == null) {
            output.lineSequence().forEach { raw ->
                val line = raw.trimEnd('\r')
                if (totalPss == null && line.length > 2 && line[0] == ' ' &&
                    line.substring(0, 2).isBlank() && line.trimStart().startsWith("TOTAL")
                ) {
                    totalPss = firstLong(line.trimStart().removePrefix("TOTAL"))
                }
            }
        }
        return MemDetail(
            nativeHeapPss = nativeHeap,
            dalvikHeapPss = dalvikHeap,
            totalPss = totalPss,
            views = views,
            viewRoots = viewRoots,
            appContexts = appContexts,
            activities = activities,
        )
    }

    private fun firstLong(text: String): Long? =
        text.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()

    private fun intAfter(text: String, marker: String): Int? {
        val index = text.indexOf(marker)
        if (index < 0) return null
        return text.substring(index + marker.length).trim().split(Regex("\\s+"))
            .firstOrNull()?.toIntOrNull()
    }

    // ── 页面侧派生 ──────────────────────────────────────────────────

    /** 列表过滤档。 */
    enum class Filter(val label: String) {
        ALL("全部"),
        APPS("应用进程"),
        KERNEL("内核线程"),
    }

    fun filter(rows: List<PsRow>, filter: Filter, query: String): List<PsRow> {
        val byFilter = when (filter) {
            Filter.ALL -> rows
            Filter.APPS -> rows.filter { it.looksLikeApp }
            Filter.KERNEL -> rows.filter { it.isKernel }
        }
        if (query.isBlank()) return byFilter
        return byFilter.filter { it.name.contains(query, ignoreCase = true) || it.pid.toString() == query.trim() }
    }
}

/** KB 人话化（对齐 CleanerBytes 口径，负数如实返回）。 */
object ProbeBytes {
    fun format(kilobytes: Long): String {
        if (kilobytes <= 0) return "0 B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = kilobytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) "$kilobytes KB" else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
    }
}
