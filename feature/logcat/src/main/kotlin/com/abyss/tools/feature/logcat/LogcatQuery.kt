package com.abyss.tools.feature.logcat

/**
 * logcat 查询编排（纯 JVM）：命令由固定枚举 + 固定行数常量拼接 ——
 * 不接任何用户自由文本输入，白名单即命令本身（NetAudit 同款纪律）。
 *
 * 为什么是 dump（`-d`）而不是常驻 follow（无 `-d` 的流式进程）：
 *  ShellGateway 的执行语义是一次性 `sh -c`（单命令 + 30s 超时 + 单流 1MB
 *  上限，AGENTS.md 模块纪律 5），没有长驻进程通道 —— 「自动跟随」用页面侧
 *  3 秒轮询 dump 窗口实现（规格 `N-LOG-001` §3 FR-007），语义诚实且连接
 *  断裂天然免疫。
 */
object LogcatQuery {

    /** 缓冲区（logcat -b 参数域）。[arg] 是命令实参，[label] 是页面 chip 文案。 */
    enum class Buffer(val arg: String, val label: String) {
        MAIN("main", "main"),
        SYSTEM("system", "system"),
        CRASH("crash", "crash"),
        EVENTS("events", "events"),
        RADIO("radio", "radio"),
        ;

        companion object {
            fun ofArg(arg: String): Buffer? = entries.firstOrNull { it.arg == arg }
        }
    }

    /**
     * dump 窗口：最近 N 行（`-t`）。固定常量 —— 2000 行 × 平均行长实测约
     * 240KB，稳居单流 1MB 上限之内；更大窗口留给后续规格（可调档位不在
     * N-LOG-001 范围，见规格 §1.2 非目标 4）。
     */
    const val TAIL_LINES: Int = 2000

    /** 一次性 dump 命令：`logcat -d -v time -b <buffer> -t <tail>`。 */
    fun dump(buffer: Buffer, tailLines: Int = TAIL_LINES): String =
        "logcat -d -v time -b ${buffer.arg} -t $tailLines"
}
