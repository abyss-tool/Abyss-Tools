package com.abyss.tools.feature.archivelab

/**
 * 本工具能读懂的压缩档格式。
 *
 * 只按魔数识别，不看扩展名（扩展名可以随手改，魔数改不了）；RAR / zstd /
 * 分卷 / 加密 7z 不在表内，嗅探阶段就给出人话拒绝（见 [ArchiveFormatSniffer]）。
 */
enum class ArchiveFormat(val label: String) {
    ZIP("zip"),
    SEVEN_Z("7z"),
    TAR("tar"),
    TAR_GZ("tar.gz"),
    TAR_XZ("tar.xz"),
    GZIP("gzip 单文件"),
    ;

    /** tar 家族（顺序流，压缩比按整档而非逐条目计）。 */
    val isTarFamily: Boolean
        get() = this == TAR || this == TAR_GZ || this == TAR_XZ
}

/** 条目在压缩包里的真实形态（由格式读取器如实上报，不靠名字后缀猜）。 */
enum class EntryKind {
    REGULAR,
    DIRECTORY,
    SYMBOLIC_LINK,
    HARD_LINK,
    /** 设备节点 / FIFO 等其余特殊条目。 */
    SPECIAL,
}

/**
 * 条目清单的一行（解压前预检的唯一输入）。
 *
 * [size] / [compressedSize] 为 -1 表示该格式读不出声明大小：预检放行，
 * 运行期由 [ExtractBudget] 对真正写出的字节兜底。
 */
data class ArchiveEntryInfo(
    val name: String,
    val size: Long,
    val compressedSize: Long,
    val kind: EntryKind,
    val encrypted: Boolean = false,
) {
    val isDirectory: Boolean
        get() = kind == EntryKind.DIRECTORY
}
