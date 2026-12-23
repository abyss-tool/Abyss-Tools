package com.abyss.tools.feature.logcat

/**
 * `logcat -v time` 输出的行级解析器（纯 Kotlin，零 Android 依赖 —— 可单测，
 * 对齐 NetStatsParser / ShizukuCommands 的编排纪律）。
 *
 * 口径（诚实边界，与规格 `N-LOG-001` §4 同源）：
 *  - 只认 `-v time` 的「时间 级别/标签(pid): 消息」单行形态；识别不了的行
 *    （`--------- beginning of` 分隔线 / OEM 漂移形态 / 消息折行）**原样
 *    保留为原始行**（level = null），绝不丢弃也绝不猜测归属 —— 原始行只在
 *    「全部」级别档参与渲染，导出时逐字节还原（[LogcatLine.raw]）；
 *  - 输入先统一剥 `\r`（Windows 式换行防御），空串输入返回空结果
 *    （fail-closed 但不抛：空缓冲区是合法状态，页面如实呈现空态）。
 */
object LogcatParser {

    /** 日志级别（ordinal 即严重度序：V < D < I < W < E < F）。 */
    enum class Level(val letter: Char) {
        VERBOSE('V'),
        DEBUG('D'),
        INFO('I'),
        WARN('W'),
        ERROR('E'),
        FATAL('F'),
        ;

        companion object {
            fun of(letter: Char): Level? = entries.firstOrNull { it.letter == letter }
        }
    }

    /**
     * 单行日志。四个可选字段来自头部解析（未识别行全空）；[message] 是
     * 冒号后的原文；[raw] 恒为该行的原始文本 —— 导出分享走 raw，不靠重组。
     */
    data class LogcatLine(
        val timestamp: String?,
        val level: Level?,
        val tag: String?,
        val pid: Int?,
        val message: String,
        val raw: String,
    )

    /** 一次 dump 的解析产物：[lines] 含原始行；[parsedCount] 只统计识别行。 */
    data class ParseResult(
        val lines: List<LogcatLine>,
        val parsedCount: Int,
    )

    /** `12-24 10:00:00.123 D/Tag( 123): message` —— pid 前空格随位数漂移。 */
    private val LINE = Regex(
        """(\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3})\s+([VDIWEF])/(.+?)\(\s*(\d+)\)\s*:\s?(.*)"""
    )

    fun parse(stdout: String): ParseResult {
        if (stdout.isEmpty()) return ParseResult(emptyList(), 0)
        val lines = ArrayList<LogcatLine>()
        var parsed = 0
        for (rawLine in stdout.split('\n')) {
            val line = rawLine.removeSuffix("\r")
            if (line.isEmpty()) continue
            val match = LINE.matchEntire(line)
            val level = match?.let { Level.of(it.groupValues[2][0]) }
            if (match == null || level == null) {
                // 理论上 regex 字符集已保证 of() 非空；防御分支保持「不猜」。
                lines.add(LogcatLine(null, null, null, null, line, line))
                continue
            }
            lines.add(
                LogcatLine(
                    timestamp = match.groupValues[1],
                    level = level,
                    tag = match.groupValues[3].trim(),
                    pid = match.groupValues[4].toIntOrNull(),
                    message = match.groupValues[5],
                    raw = line,
                )
            )
            parsed++
        }
        return ParseResult(lines, parsed)
    }
}

/**
 * 渲染侧过滤（纯 JVM）：最低级别档 + 标签 / 消息关键字（大小写不敏感）。
 * 无级别原始行只在「全部」档（minLevel == null）出现，且照常参与关键字过滤。
 */
data class LogcatFilter(
    val minLevel: LogcatParser.Level? = null,
    val keyword: String? = null,
) {
    fun matches(line: LogcatParser.LogcatLine): Boolean {
        if (minLevel != null) {
            val level = line.level ?: return false
            if (level.ordinal < minLevel.ordinal) return false
        }
        val kw = keyword?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val hitTag = line.tag?.contains(kw, ignoreCase = true) == true
        val hitMessage = line.message.contains(kw, ignoreCase = true)
        return hitTag || hitMessage
    }
}
