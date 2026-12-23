package com.abyss.tools.feature.archivelab

/**
 * 解压预算账本（纯 JVM）：对真正写出的字节做累计，任一超限即抛异常。
 *
 * 为什么需要它：压缩包头部声明的大小可以造假（zip 本地头与中央目录可以不一致，
 * 流式格式也可能根本不带大小），[ArchiveEntryGuard] 的预检只信声明值；
 * 这里按「实际写盘字节数」兜底，是解压炸弹防护的最后一道闸。
 *
 * 非线程安全：一次解压只在一个工作线程内使用。
 */
class ExtractBudget(
    private val maxEntryBytes: Long = ArchiveEntryGuard.MAX_ENTRY_BYTES,
    private val maxTotalBytes: Long = ArchiveEntryGuard.MAX_TOTAL_BYTES,
) {
    /** 本次解压累计写出的字节数。 */
    var totalBytes: Long = 0L
        private set

    /** 当前条目已写出的字节数。 */
    var entryBytes: Long = 0L
        private set

    /** 当前条目名（用于人话原因）。 */
    var entryName: String = ""
        private set

    /** 开始一个新条目的记账。 */
    fun startEntry(name: String) {
        entryBytes = 0L
        entryName = name
    }

    /**
     * 记入 [count] 个即将写出的字节；单条目或总量越界即抛 [ArchiveLabException]，
     * 且账本不前进（越界的那一批字节不算已写）。
     */
    fun charge(count: Int) {
        require(count >= 0) { "charge count must be non-negative, got $count" }
        if (count == 0) return

        val nextEntry = entryBytes + count
        if (nextEntry < 0 || nextEntry > maxEntryBytes) {
            throw ArchiveLabException(
                ArchiveLabException.Code.ENTRY_TOO_LARGE,
                "条目实际解压体积超过单条目上限 ${ByteFormat.format(maxEntryBytes)}，已停止解压",
            )
        }
        val nextTotal = totalBytes + count
        if (nextTotal < 0 || nextTotal > maxTotalBytes) {
            throw ArchiveLabException(
                ArchiveLabException.Code.TOTAL_TOO_LARGE,
                "实际解压总量超过上限 ${ByteFormat.format(maxTotalBytes)}，已停止解压（防解压炸弹）",
            )
        }
        entryBytes = nextEntry
        totalBytes = nextTotal
    }
}
