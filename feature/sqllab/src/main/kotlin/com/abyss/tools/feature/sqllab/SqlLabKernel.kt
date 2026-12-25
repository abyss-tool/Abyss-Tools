package com.abyss.tools.feature.sqllab

/**
 * SQLite 查看器的纯 JVM 内核（N-SQLV-001，零 Android 依赖 —— 可单测）。
 *
 * 只读裁决（FR-003，AC-006）：**非 SELECT / PRAGMA 一律拒绝** —— 含注释与多语句
 * 伪装用例（`DELETE FROM x--`、`SELECT 1; DROP TABLE t`、字面量里的分号不算）；
 * 就地编辑模式的控制台走同一套扫描，但放开动词白名单（只保留多语句守卫 ——
 * 编辑在工作副本执行，失控面已被副本隔离）。
 */
object SqlVerdict {

    /** 只读控制台裁决：true = 放行（首动词 SELECT/PRAGMA 且无多语句）。 */
    fun isReadOnly(input: String): Boolean {
        val probe = probe(input) ?: return false
        if (probe.restSemis) return false
        val first = probe.firstWord
        return first == "select" || first == "pragma"
    }

    /**
     * 编辑模式控制台裁决：任意动词放行（工作副本隔离），但**拒绝多语句**
     * （一次一条，执行结果可归因）。
     */
    fun isSingleStatement(input: String): Boolean {
        val probe = probe(input) ?: return false
        return !probe.restSemis
    }

    /** 首个有效词（去注释 / 空白后），null = 空语句。 */
    fun firstKeyword(input: String): String? = probe(input)?.firstWord

    private data class Probe(val firstWord: String, val restSemis: Boolean)

    /**
     * 字符级扫描：剥离字符串字面量（'…'，'' 转义）/ 引用标识符（"…"）/ 行注释
     * （--）/ 块注释（…）；统计**语义层**分号（后半段仍有内容的 = 多语句）。
     */
    private fun probe(input: String): Probe? {
        var i = 0
        val n = input.length
        var firstWord: String? = null
        var semis = 0
        var sawContentAfterSemi = false
        var pendingWord = StringBuilder()
        fun flushWord() {
            if (firstWord == null && pendingWord.isNotEmpty()) {
                firstWord = pendingWord.toString().lowercase()
            }
            pendingWord = StringBuilder()
        }
        while (i < n) {
            val c = input[i]
            when {
                // 字符串字面量：'…'（内部 '' 为转义）
                c == '\'' -> {
                    flushWord()
                    i++
                    while (i < n) {
                        if (input[i] == '\'') {
                            if (i + 1 < n && input[i + 1] == '\'') i += 2 else break
                        } else i++
                    }
                    if (i < n) i++ // 吃掉闭合引号
                }
                // 引用标识符 "…"
                c == '"' -> {
                    flushWord()
                    i++
                    while (i < n && input[i] != '"') i++
                    if (i < n) i++
                }
                // 行注释
                c == '-' && i + 1 < n && input[i + 1] == '-' -> {
                    flushWord()
                    while (i < n && input[i] != '\n') i++
                }
                // 块注释
                c == '/' && i + 1 < n && input[i + 1] == '*' -> {
                    flushWord()
                    i += 2
                    while (i + 1 < n && !(input[i] == '*' && input[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(n)
                }
                c == ';' -> {
                    flushWord()
                    semis++
                    i++
                }
                c.isWhitespace() -> {
                    flushWord()
                    i++
                }
                else -> {
                    if (semis > 0) sawContentAfterSemi = true
                    if (c.isLetterOrDigit() || c == '_') pendingWord.append(c)
                    else flushWord()
                    i++
                }
            }
        }
        flushWord()
        // 去掉首词后若一个语义分号都没有 → 单语句（结尾可有分号）
        return Probe(firstWord ?: return null, restSemis = sawContentAfterSemi)
    }
}

/** 表名 / 列名的双引号安全引用（注入面收敛；`"` 转义为 `""`）。 */
object SqlIdentifiers {
    fun quote(identifier: String): String {
        require(identifier.isNotEmpty() && !identifier.contains('\u0000')) { "非法标识符" }
        return "\"" + identifier.replace("\"", "\"\"") + "\""
    }

    fun likeSqliteInternal(name: String): Boolean =
        name.startsWith("sqlite_", ignoreCase = true)
}

/** CSV 导出内核（RFC 4180 简化口径：引号包裹含 , " \n 的单元；CRLF 行尾）。 */
object SqlCsv {
    fun cell(value: String?): String {
        val raw = value ?: return ""
        val needsQuote = raw.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuote) "\"" + raw.replace("\"", "\"\"") + "\"" else raw
    }

    fun row(cells: List<String?>): String =
        cells.joinToString(",") { cell(it) } + "\r\n"

    fun rows(rows: List<List<String?>>): String = buildString {
        rows.forEach { append(row(it)) }
    }
}
