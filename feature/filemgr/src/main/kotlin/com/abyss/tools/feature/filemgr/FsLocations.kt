package com.abyss.tools.feature.filemgr

/**
 * 文件管理器的位置与书签模型（N-FM-001，纯 Kotlin 零 Android 依赖 —— 可单测）。
 *
 * 三通道（FR-001）：
 *  - [ChannelKind.SAF]   共享存储（用户授权的 SAF 目录树，零权限浏览）；
 *  - [ChannelKind.SHELL] Shizuku shell 全域（uid 2000 视角，只读为主 + 白名单前缀可写）；
 *  - [ChannelKind.LOCAL] 本应用私有目录直达（filesDir / cacheDir —— shell 反而读不到
 *    应用自己的私有目录，这是补 shell 通道盲区，不是「第三特权面」）。
 *
 * 位置是**值**：SAF 用「树 + 段序列」、shell / local 用绝对路径。SAF 的 docId/docUri
 * 只是「已解析」提示（从行点击进入时由行携带填充）；面包屑跳转时置空，由 Io 层
 * 沿段名从树根重解析 —— 位置值永不持有过期句柄，页面重建零泄漏。
 */

/** 通道三态（页面徽章与写权限裁决共用同一个枚举）。 */
enum class ChannelKind(val label: String) {
    SAF("SAF 共享存储"),
    SHELL("shell 全域"),
    LOCAL("本应用目录"),
}

/** 面包屑一段（display：展示名；location：点击回到该段对应的父位置）。 */
data class Crumb(val display: String, val location: FsLocation)

/** 导航位置值。 */
sealed interface FsLocation {
    val channel: ChannelKind

    /** 面包屑（根 → 当前位置的完整段序列）。 */
    fun crumbs(): List<Crumb>

    /** 是否是通道根（「上级」按钮置灰）。 */
    fun isRoot(): Boolean

    /** SAF：共享存储授权树内位置。 */
    data class Saf(
        val treeUri: String,
        val rootDocId: String,
        /** 从树根到当前目录的段（不含树根名）。 */
        val segments: List<String>,
        /** 当前目录 documentId 的已解析提示；null = 未解析（Io 层沿段名重解析）。 */
        val docId: String? = null,
        /** 当前目录 document uri 的已解析提示（树根时可直接由 tree + rootDocId 推出）。 */
        val docUri: String? = null,
    ) : FsLocation {
        override val channel: ChannelKind get() = ChannelKind.SAF
        override fun isRoot(): Boolean = segments.isEmpty()

        override fun crumbs(): List<Crumb> {
            val result = ArrayList<Crumb>(segments.size + 1)
            result += Crumb(
                "共享存储",
                copy(segments = emptyList(), docId = rootDocId, docUri = null),
            )
            segments.forEachIndexed { index, name ->
                result += Crumb(name, copy(segments = segments.subList(0, index + 1), docId = null, docUri = null))
            }
            return result
        }
    }

    /** Shell：绝对路径位置。 */
    data class Shell(val path: String) : FsLocation {
        override val channel: ChannelKind get() = ChannelKind.SHELL
        override fun isRoot(): Boolean = path == "/"

        override fun crumbs(): List<Crumb> {
            val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
            val result = ArrayList<Crumb>(parts.size + 1)
            result += Crumb("root", Shell("/"))
            var acc = ""
            for (part in parts) {
                acc = "$acc/$part"
                result += Crumb(part, Shell(acc))
            }
            return result
        }
    }

    /** Local：本应用私有目录位置（rootLabel 人话根名，rootPath 根绝对路径，dir 当前路径）。 */
    data class Local(val rootLabel: String, val rootPath: String, val dir: String) : FsLocation {
        override val channel: ChannelKind get() = ChannelKind.LOCAL
        override fun isRoot(): Boolean = dir == rootPath

        override fun crumbs(): List<Crumb> {
            // 本应用目录只展示两级（根标签 → 当前目录），深层面包屑无导航价值。
            val tail = dir.removePrefix(rootPath).trim('/')
            return if (tail.isEmpty()) {
                listOf(Crumb(rootLabel, this))
            } else {
                listOf(
                    Crumb(rootLabel, copy(dir = rootPath)),
                    Crumb(tail.substringAfterLast('/'), this),
                )
            }
        }
    }
}

/** 一行文件条目（三通道统一展示形态；ref 由 Io 层解释为 docId / 绝对路径）。 */
data class FsRow(
    val name: String,
    val isDir: Boolean,
    val executable: Boolean,
    val sizeBytes: Long?,
    val modeOctal: String?,
    val modifiedMs: Long?,
    val kind: ChannelKind,
    /** SAF documentId / shell 与 local 的绝对路径。 */
    val ref: String,
) {
    val isFile: Boolean get() = !isDir
}

/**
 * shell 通道内置书签（FR-006：/sdcard 与 /data/local/tmp 可写、/ 与 /system 只读浏览）。
 * 应用私有目录不在此列 —— shell uid 读不到它，由 LOCAL 通道直达。
 */
object ShellBookmarks {
    val SD_CARD = FsLocation.Shell("/sdcard")
    val LOCAL_TMP = FsLocation.Shell("/data/local/tmp")
    val SYSTEM = FsLocation.Shell("/system")
    val ROOT = FsLocation.Shell("/")

    val all: List<FsLocation.Shell> = listOf(SD_CARD, LOCAL_TMP, SYSTEM, ROOT)
}

/** 递归搜索结果行（点击结果跳到其所在父目录）。 */
data class FsSearchHit(val path: String, val name: String, val isDir: Boolean)
