package com.abyss.tools.feature.filemgr

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 文件管理器 UI 纯模型（C2-7：选择集操作 / 视图选项映射 / 类型图标 / 书签序列化 /
 * 八进制归一化 —— 零 Android 依赖，全部可 JVM 单测，见 FileMgrUiModelTest）。
 *
 * 诚实边界：本文件不做任何 IO；排序委托契约的 [FileMgrCommands.sortRows]，
 * 冲突改名委托 [FileMgrCommands.conflictRename]，这里只负责把它们映射成页面语义。
 */

/** 视图模式（持久化键 `view_mode`）。 */
internal enum class ViewMode(val label: String) {
    LIST("列表"),
    GRID("网格"),
    ;

    companion object {
        fun fromPref(raw: String?): ViewMode = entries.firstOrNull { it.name == raw } ?: LIST
    }
}

/**
 * 视图选项（C2-1，持久化到 SharedPreferences `abyss_filemgr`）：
 * [sortKey] / [sortDesc] / [foldersFirst] 直接喂给契约排序器；[showHidden]
 * 控制点开头条目的可见性（默认隐藏）。
 */
internal data class ViewOptions(
    val viewMode: ViewMode = ViewMode.LIST,
    val sortKey: SortKey = SortKey.NAME,
    val sortDesc: Boolean = false,
    val foldersFirst: Boolean = true,
    val showHidden: Boolean = false,
) {
    /** 隐藏过滤 + 排序后的可见行（纯函数，Composable 以 remember 缓存）。 */
    fun visible(rows: List<FsRow>): List<FsRow> {
        val shown = if (showHidden) rows else rows.filterNot { FmTypes.isHidden(it.name) }
        return FileMgrCommands.sortRows(shown, sortKey, sortDesc, foldersFirst)
    }

    /** 被隐藏过滤掉的条目数（空目录文案据此提示「仅有隐藏条目」）。 */
    fun hiddenCount(rows: List<FsRow>): Int =
        if (showHidden) 0 else rows.count { FmTypes.isHidden(it.name) }

    fun toPrefs(): Map<String, String> = mapOf(
        PREF_VIEW_MODE to viewMode.name,
        PREF_SORT_KEY to sortKey.name,
        PREF_SORT_DESC to sortDesc.toString(),
        PREF_FOLDERS_FIRST to foldersFirst.toString(),
        PREF_SHOW_HIDDEN to showHidden.toString(),
    )

    companion object {
        const val PREF_VIEW_MODE = "view_mode"
        const val PREF_SORT_KEY = "sort_key"
        const val PREF_SORT_DESC = "sort_desc"
        const val PREF_FOLDERS_FIRST = "folders_first"
        const val PREF_SHOW_HIDDEN = "show_hidden"

        val DEFAULT = ViewOptions()

        /** 从偏好读回（坏值一律回落默认，不猜）。 */
        fun fromPrefs(read: (String) -> String?): ViewOptions = ViewOptions(
            viewMode = ViewMode.fromPref(read(PREF_VIEW_MODE)),
            sortKey = SortKey.entries.firstOrNull { it.name == read(PREF_SORT_KEY) } ?: SortKey.NAME,
            sortDesc = read(PREF_SORT_DESC) == "true",
            foldersFirst = read(PREF_FOLDERS_FIRST) != "false",
            showHidden = read(PREF_SHOW_HIDDEN) == "true",
        )

        fun sortLabel(key: SortKey): String = when (key) {
            SortKey.NAME -> "名称"
            SortKey.SIZE -> "大小"
            SortKey.MODIFIED -> "修改时间"
            SortKey.TYPE -> "类型"
        }
    }
}

/** 选择集操作（C2-2：按 [FsRow.ref] 选中；非空即选择模式）。 */
internal object FmSelection {
    fun toggle(selected: Set<String>, ref: String): Set<String> =
        if (ref in selected) selected - ref else selected + ref

    fun allRefs(rows: List<FsRow>): Set<String> = rows.mapTo(LinkedHashSet()) { it.ref }

    /** 选择集对应的行（保持列表顺序；已消失的 ref 自然被忽略）。 */
    fun rowsFor(selected: Set<String>, rows: List<FsRow>): List<FsRow> {
        if (selected.isEmpty()) return emptyList()
        return rows.filter { it.ref in selected }
    }
}

/** 条目类型判定（图标走 AbyssIcons 键，文案中文）。 */
internal object FmTypes {
    /** 行类型（图标键 + 中文标签；图标键必须是 AbyssIcons 已登记的键）。 */
    enum class Kind(val label: String, val iconKey: String) {
        FOLDER("目录", "folder"),
        ARCHIVE("压缩包", "folder_zip"),
        APK("APK", "apps"),
        IMAGE("图片", "image"),
        AUDIO("音频", "music"),
        VIDEO("视频", "movie"),
        TEXT("文本", "code"),
        OTHER("文件", "extension"),
    }

    private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "tbz2", "txz", "jar")
    private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "heic", "ico")
    private val AUDIO_EXT = setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "amr")
    private val VIDEO_EXT = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "ts")
    private val TEXT_EXT = setOf(
        "txt", "md", "log", "json", "xml", "kt", "java", "py", "sh", "csv", "html", "css", "js",
        "ini", "conf", "yaml", "yml", "properties", "gradle", "kts", "toml",
    )

    /** 扩展名（小写；`.bashrc` 与 `a.` 视为无扩展名）。 */
    fun extension(name: String): String? {
        val base = name.substringAfterLast('/')
        val dot = base.lastIndexOf('.')
        if (dot <= 0 || dot == base.lastIndex) return null
        return base.substring(dot + 1).lowercase(Locale.US)
    }

    fun isHidden(name: String): Boolean = name.startsWith(".")

    fun kind(row: FsRow): Kind {
        if (row.isDir) return Kind.FOLDER
        val ext = extension(row.name) ?: return Kind.OTHER
        return when {
            ext == "apk" -> Kind.APK
            ext in ARCHIVE_EXT -> Kind.ARCHIVE
            ext in IMAGE_EXT -> Kind.IMAGE
            ext in AUDIO_EXT -> Kind.AUDIO
            ext in VIDEO_EXT -> Kind.VIDEO
            ext in TEXT_EXT -> Kind.TEXT
            else -> Kind.OTHER
        }
    }

    /** 压缩包主名：`a.tar.gz` → `a`，`b.zip` → `b`，`c.tgz` → `c`。 */
    fun archiveStem(name: String): String {
        val lower = name.lowercase(Locale.US)
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz") -> name.dropLast(7)
            lower.endsWith(".tgz") || lower.endsWith(".tbz2") || lower.endsWith(".txz") -> name.dropLast(4)
            else -> name.substringBeforeLast('.', name)
        }
    }

    /**
     * 归档条目名：契约 [FileMgrIo.collectSafFiles] / [FileMgrIo.collectLocalFiles] 承诺
     * entryPath「以 row.name 开头」，这里对三种形态做归一（以 row.name 开头 /
     * 以绝对路径 row.ref 开头 / 裸相对路径），保证 zip 内层级稳定。
     */
    fun zipEntryName(rowName: String, rowRef: String, entryPath: String): String {
        val path = entryPath.replace('\\', '/')
        return when {
            path == rowName || path.startsWith("$rowName/") -> path
            rowRef.isNotEmpty() && (path == rowRef || path.startsWith("$rowRef/")) ->
                rowName + path.removePrefix(rowRef)
            else -> "$rowName/" + path.trimStart('/')
        }
    }

    /** 建议压缩包名：单项 → 主名.zip；多项 → 父目录名.zip（无父目录名 → 「归档.zip」）。 */
    fun suggestZipName(rows: List<FsRow>, parentName: String?): String = when {
        rows.size == 1 -> (if (rows[0].isDir) rows[0].name else archiveStem(rows[0].name)) + ".zip"
        !parentName.isNullOrBlank() -> "$parentName.zip"
        else -> "归档.zip"
    }

    /** 三位 / 四位八进制（与契约 chmod 校验同口径）。 */
    fun isOctal(input: String): Boolean = input.matches(OCTAL)

    /** `0644` → `644`（`stat %a` 读回为三位，下发与读回比较用同一形态）；`4755` 保持四位。 */
    fun normalizeOctal(input: String): String =
        if (input.length == 4 && input.startsWith("0")) input.drop(1) else input

    /** 父目录（`/a/b` → `/a`；`/` → `/`）。 */
    fun parentDir(path: String): String {
        val parent = path.trimEnd('/').substringBeforeLast('/', missingDelimiterValue = "")
        return parent.ifEmpty { "/" }
    }

    fun lastSegment(path: String): String {
        val trimmed = path.trimEnd('/')
        if (trimmed.isEmpty() || trimmed == "/") return "root"
        return trimmed.substringAfterLast('/')
    }

    /**
     * 自定义书签引用的序列化（纯字符串；契约 [FileMgrIo.readBookmarks] /
     * [FileMgrIo.writeBookmarks] 只做不透明存取）：
     *  - SAF：`<treeUri>|<rootDocId>|<seg1/seg2/…>`（树 uri 与 rootDocId 不含 `|`）；
     *  - shell / local：绝对路径 / 目录路径。
     */
    fun bookmarkRef(loc: FsLocation): String = when (loc) {
        is FsLocation.Saf -> "${loc.treeUri}|${loc.rootDocId}|${loc.segments.joinToString("/")}"
        is FsLocation.Shell -> loc.path
        is FsLocation.Local -> loc.dir
    }

    /** 书签引用 → 位置值；形态不符返回 null（调用方明示「书签已失效」，不猜）。 */
    fun locationFromBookmark(
        channel: ChannelKind,
        ref: String,
        localRoots: List<Pair<String, FsLocation.Local>> = emptyList(),
    ): FsLocation? = when (channel) {
        ChannelKind.SHELL -> ref.takeIf { FileMgrCommands.isShellPath(it) }?.let { FsLocation.Shell(it) }
        ChannelKind.LOCAL -> {
            if (!ref.startsWith("/")) return null
            val root = localRoots.firstOrNull { ref == it.second.rootPath || ref.startsWith(it.second.rootPath + "/") }
            FsLocation.Local(rootLabel = root?.first ?: lastSegment(ref), rootPath = root?.second?.rootPath ?: ref, dir = ref)
        }
        ChannelKind.SAF -> {
            val parts = ref.split('|', limit = 3)
            if (parts.size != 3 || parts[0].isEmpty() || parts[1].isEmpty()) return null
            FsLocation.Saf(
                treeUri = parts[0],
                rootDocId = parts[1],
                segments = parts[2].split('/').filter { it.isNotEmpty() },
            )
        }
    }

    /** 多件分享 MIME：全部同型给具体类型，否则 `*/*`（[mimeOf] 由 Android 侧注入）。 */
    fun commonMime(names: List<String>, mimeOf: (String) -> String): String {
        if (names.isEmpty()) return "*/*"
        val mimes = names.map(mimeOf).distinct()
        return if (mimes.size == 1) mimes[0] else "*/*"
    }

    /** 冲突改名预告（纯函数，文案与 [FileMgrCommands.conflictRename] 同源；未改名返回空串）。 */
    fun conflictRenameHint(existing: Set<String>, desired: String): String {
        val renamed = FileMgrCommands.conflictRename(existing, desired)
        return if (renamed == desired) "" else "将保存为：$renamed"
    }

    fun formatModified(ms: Long?): String =
        ms?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it)) } ?: "—"

    private val OCTAL = Regex("[0-7]{3,4}")
}

/** 分析页一行（大文件 / 目录占用共用；path 为绝对路径，点击跳到其父目录）。 */
internal data class AnalyzerRow(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val isDir: Boolean,
)

/** 分析页档位（C2-4：最小体积 chips）。 */
internal object FmAnalyzer {
    /** 大文件 Top N（与契约 `largeFiles` 的 limit 参数同值）。 */
    const val LARGE_LIMIT = 50

    /** 目录占用 Top N。 */
    const val DIR_LIMIT = 30

    /** 本应用目录遍历的节点上限（防巨型目录卡死，与 scanQuickEnv 同口径）。 */
    const val LOCAL_NODE_CAP = 20000

    const val DEFAULT_MIN_BYTES: Long = 10L * 1024 * 1024

    val MIN_BYTES_TIERS: List<Long> = listOf(10L, 50L, 100L, 500L).map { it * 1024 * 1024 }

    fun tierLabel(bytes: Long): String {
        val mb = bytes / (1024 * 1024)
        return "$mb MB"
    }
}
