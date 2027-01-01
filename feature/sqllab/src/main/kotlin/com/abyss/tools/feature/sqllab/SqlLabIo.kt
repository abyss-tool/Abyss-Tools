package com.abyss.tools.feature.sqllab

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * SQLite 查看器的 Android 侧 IO 收口（N-SQLV-001）。
 *
 * 工作副本纪律（FR-001 / FR-004）：
 *  - 打开 = 分块拷贝到 `cacheDir/sqllab/<id>/db`（拷贝中同步算 SHA-256 = 源指纹），
 *    伴随 `-wal`/`-shm` 尽力随拷（文档树可枚举父目录时）；随后 OPEN_READONLY
 *    打开副本 —— **不持跨应用常驻句柄**，会话关闭即清工作目录；
 *  - 就地编辑 = 工作副本上执行（显式高级模式）；写回前**重算源指纹**（数据库被
 *    目标应用更新则中止并建议冻结），写回后二次读回校验 —— 任一失败保留副本
 *    供导出，绝不写半份；
 *  - >128 MiB 摘要模式：控制台关闭（不承诺全量扫描），表浏览限首 500 行；
 *  - 全部会话动作写 DiagnosticsLog（SQL_LAB）：打开 / 编辑 / 写回 / 导出。
 */
internal object SqlLabIo {

    /** 摘要模式阈值（FR-006）。 */
    const val SUMMARY_LIMIT_BYTES: Long = 128L * 1024 * 1024

    /** 表浏览页大小。 */
    const val PAGE_SIZE = 500

    /** 一次会话的全部状态（close() 清理工作目录）。 */
    class Session internal constructor(
        val context: Context,
        val workDir: File,
        val dbFile: File,
        val displayName: String,
        val originUri: Uri,
        val originFingerprint: String,
        val sizeBytes: Long,
        val walIncluded: Boolean,
        /** 原位是否可写（文档树写授权持有）。 */
        val originWritable: Boolean,
        val summaryMode: Boolean,
        val originIsDocumentTree: Boolean,
    ) {
        internal var database: SQLiteDatabase? = null
        var dirty: Boolean = false
            internal set

        fun read(): SQLiteDatabase {
            database?.let { return it }
            val opened = openDatabase(dbFile.path, writable = false)
            database = opened
            return opened
        }

        fun writableCopy(): SQLiteDatabase {
            val opened = openDatabase(dbFile.path, writable = true)
            database = opened
            dirty = true
            return opened
        }

        fun close() {
            runCatching { database?.close() }
            database = null
            runCatching { workDir.deleteRecursively() }
            DiagnosticsLog.info(
                DiagnosticsLog.Kind.SQL_LAB,
                subject = displayName,
                message = "会话关闭，工作副本已清理",
            )
        }

        private fun openDatabase(path: String, writable: Boolean): SQLiteDatabase {
            val flags = if (writable) {
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY
            } else {
                SQLiteDatabase.OPEN_READONLY
            }
            return try {
                SQLiteDatabase.openDatabase(path, null, flags)
            } catch (error: SQLiteException) {
                throw IOException(
                    "数据库打开失败（可能损坏或魔数不符）：${error.message}",
                    error,
                )
            }
        }
    }

    // ── 打开（拷贝 → 指纹 → 只读句柄）──────────────────────────────

    fun open(context: Context, uri: Uri, displayName: String?): Session {
        val workDir = File(File(context.cacheDir, "sqllab"), System.nanoTime().toString(16))
        if (!workDir.mkdirs()) throw IOException("无法创建工作目录，请检查存储空间")
        try {
            val dbFile = File(workDir, "db")
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                java.io.FileOutputStream(dbFile).use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        size += read
                    }
                }
            } ?: throw IOException("无法读取所选文件（提供方拒绝）")
            if (size == 0L) throw IOException("文件为空，不是有效的 SQLite 数据库")
            val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }

            // 伴随 -wal / -shm 尽力随拷（文档树可枚举父目录时；失败如实降级）。
            var wal = false
            copyCompanions(context, uri, displayName ?: "db", dbFile)
            wal = File(workDir, "db-wal").isFile

            val writable = hasTakeableWrite(context, uri)

            val session = Session(
                context = context,
                workDir = workDir,
                dbFile = dbFile,
                displayName = displayName ?: queryName(context, uri) ?: "database.db",
                originUri = uri,
                originFingerprint = fingerprint,
                sizeBytes = size,
                walIncluded = wal,
                originWritable = writable,
                summaryMode = size > SUMMARY_LIMIT_BYTES,
                originIsDocumentTree = isDocumentTreeUri(context, uri),
            )
            session.read() // 只读打开即校验（坏库在入口拒绝）
            DiagnosticsLog.info(
                DiagnosticsLog.Kind.SQL_LAB,
                subject = session.displayName,
                message = "打开：源指纹 $fingerprint · ${size} 字节${if (wal) " · 含 WAL" else ""}" +
                    if (session.summaryMode) " · 摘要模式（超 128 MiB）" else "",
            )
            return session
        } catch (error: Throwable) {
            workDir.deleteRecursively()
            throw error
        }
    }

    private fun isDocumentTreeUri(context: Context, uri: Uri): Boolean =
        runCatching {
            uri.scheme == "content" &&
                DocumentsContract.getDocumentId(uri).contains('/') // path 形态 docId 可推父
        }.getOrDefault(false)

    private fun hasTakeableWrite(context: Context, uri: Uri): Boolean =
        runCatching {
            val stat = context.contentResolver.openAssetFileDescriptor(uri, "w")
            stat?.let { runCatching { it.close() } }
            stat != null
        }.getOrDefault(false)

    private fun copyCompanions(context: Context, uri: Uri, name: String, dbFile: File) {
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return
        if (!docId.contains('/')) return // 非路径形态 docId 推不出父目录，如实跳过
        val parentDocId = docId.substringBeforeLast('/')
        val childrenUri = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(uri, parentDocId)
        }.getOrNull() ?: return
        val targetNames = setOf("${'$'}{name}-wal", "${'$'}{name}-shm")
        val children = runCatching { queryChildNames(context, childrenUri) }.getOrDefault(emptyList())
        for ((childId, childName) in children) {
            if (childName !in targetNames) continue
            val childUri = runCatching {
                DocumentsContract.buildDocumentUriUsingTree(uri, childId)
            }.getOrNull() ?: continue
            runCatching {
                context.contentResolver.openInputStream(childUri)?.use { input ->
                    val suffix = childName.removePrefix(name) // "-wal" / "-shm"
                    java.io.FileOutputStream(File(dbFile.parentFile, "db${'$'}suffix")).use { sink ->
                        input.copyTo(sink, 64 * 1024)
                    }
                }
            }
        }
    }

    private fun queryChildNames(context: Context, childrenUri: Uri): List<Pair<String, String>> {
        val cursor = context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            ),
            null, null, null,
        ) ?: return emptyList()
        return cursor.use { c ->
            val result = ArrayList<Pair<String, String>>()
            val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (idIndex < 0 || nameIndex < 0) return@use emptyList()
            while (c.moveToNext()) {
                result += (c.getString(idIndex) ?: continue) to (c.getString(nameIndex) ?: continue)
            }
            result
        }
    }

    private fun queryName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }

    // ── 浏览（FR-002 / FR-006）────────────────────────────────────

    data class TableMeta(val name: String, val type: String, val ddl: String?)

    data class PageResult(
        val columns: List<String>,
        val rows: List<List<String?>>,
        val rowCount: Int,
        val hasMore: Boolean,
    )

    data class ColumnMeta(
        val name: String,
        val type: String?,
        val notNull: Boolean,
        val defaultValue: String?,
        val primaryKey: Int,
    )

    fun tables(db: SQLiteDatabase): List<TableMeta> {
        val cursor = db.rawQuery(
            "SELECT name, type, sql FROM sqlite_master WHERE type IN ('table','view') ORDER BY name",
            emptyArray(),
        )
        return cursor.use { c ->
            val result = ArrayList<TableMeta>()
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                if (name.startsWith("sqlite_", ignoreCase = true)) continue
                result += TableMeta(name = name, type = c.getString(1) ?: "table", ddl = c.getString(2))
            }
            result
        }
    }

    fun columnsOf(db: SQLiteDatabase, table: String): List<ColumnMeta> {
        val cursor = db.rawQuery("PRAGMA table_info(${SqlIdentifiers.quote(table)})", emptyArray())
        return cursor.use { c ->
            val result = ArrayList<ColumnMeta>()
            while (c.moveToNext()) {
                result += ColumnMeta(
                    name = c.getString(1) ?: "?",
                    type = c.getString(2),
                    notNull = c.getInt(3) == 1,
                    defaultValue = c.getString(4),
                    primaryKey = c.getInt(5),
                )
            }
            result
        }
    }

    fun browsePage(db: SQLiteDatabase, table: String, offset: Int): PageResult {
        val limit = if (offset > 0) PAGE_SIZE else PAGE_SIZE // 摘要模式与常态同页大小
        val cursor = db.rawQuery(
            "SELECT * FROM ${SqlIdentifiers.quote(table)} LIMIT $offset, ${limit + 1}",
            emptyArray(),
        )
        return cursor.use { c ->
            val columns = (0 until c.columnCount).map { c.getColumnName(it) }
            val rows = ArrayList<List<String?>>()
            var count = 0
            var hasMore = false
            while (c.moveToNext()) {
                if (count >= limit) {
                    hasMore = true
                    break
                }
                rows += (0 until c.columnCount).map { col ->
                    if (c.isNull(col)) null else c.getString(col)
                }
                count++
            }
            PageResult(columns = columns, rows = rows, rowCount = count, hasMore = hasMore)
        }
    }

    fun runReadonly(db: SQLiteDatabase, sql: String): PageResult {
        val started = System.nanoTime()
        val cursor = db.rawQuery(sql, emptyArray())
        val result = cursor.use { c ->
            val columns = (0 until c.columnCount).map { c.getColumnName(it) }
            val rows = ArrayList<List<String?>>()
            while (c.moveToNext() && rows.size < PAGE_SIZE) {
                rows += (0 until c.columnCount).map { col ->
                    if (c.isNull(col)) null else c.getString(col)
                }
            }
            val more = c.count > rows.size
            PageResult(columns = columns, rows = rows, rowCount = rows.size, hasMore = more)
        }
        // 耗时只在调用侧展示；这里返回结构
        if (System.nanoTime() - started > 5_000_000_000L) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.SQL_LAB,
                subject = "readonly",
                message = "只读查询超过 5 秒：$sql",
            )
        }
        return result
    }

    // ── 编辑模式与写回（FR-004）────────────────────────────────────

    /** 工作副本执行单条语句（编辑模式；SELECT 走 rawQuery 返回，其余 execSQL）。 */
    fun executeOnCopy(db: SQLiteDatabase, sql: String): PageResult? {
        val first = SqlVerdict.firstKeyword(sql) ?: throw IOException("空语句")
        return when (first) {
            "select", "pragma", "with", "explain" -> {
                val cursor = db.rawQuery(sql, emptyArray())
                cursor.use { c ->
                    val columns = (0 until c.columnCount).map { c.getColumnName(it) }
                    val rows = ArrayList<List<String?>>()
                    while (c.moveToNext() && rows.size < PAGE_SIZE) {
                        rows += (0 until c.columnCount).map { col -> if (c.isNull(col)) null else c.getString(col) }
                    }
                    PageResult(columns = columns, rows = rows, rowCount = rows.size, hasMore = false)
                }
            }
            else -> {
                db.execSQL(sql)
                null
            }
        }
    }

    /**
     * 写回原位（显式高级模式的最后一步）：源指纹复核 → 流式写回 → 原位二次
     * 读回哈希 == 工作副本哈希。任一失败抛错并保留工作副本。
     */
    fun writeBack(session: Session) {
        if (!session.originWritable) throw IOException("原位不可写（shell 来源为只读快照，导出后手动替换）")
        // ① 源指纹复核（目标应用可能已更新数据库）
        val originNow = hashOf(session.context, session.originUri)
            ?: throw IOException("读不到原位文件（可能已被移动或删除），已中止写回")
        if (originNow != session.originFingerprint) {
            throw IOException("源数据库在打开后被更新（指纹不符），已中止写回，建议先冻结目标应用再试")
        }
        session.database?.let { runCatching { it.close() } }
        session.database = null
        // ② 流式写回
        val workingFingerprint = hashOfFile(session.dbFile)
        val output = session.context.contentResolver.openOutputStream(session.originUri, "wt")
            ?: throw IOException("原位不可写（提供方拒绝），已保留工作副本")
        output.use { sink ->
            java.io.FileInputStream(session.dbFile).use { input ->
                input.copyTo(sink, 64 * 1024)
            }
        }
        // ③ 原位二次读回
        val after = hashOf(session.context, session.originUri)
        if (after != workingFingerprint) {
            throw IOException("写回后读回哈希不符（期望 $workingFingerprint，读回 $after）")
        }
        session.dirty = false
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.SQL_LAB,
            subject = session.displayName,
            message = "写回完成（指纹一致）",
        )
    }

    fun hashOfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        java.io.FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hashOf(context: Context, uri: Uri): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
