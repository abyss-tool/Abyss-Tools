package com.abyss.tools.feature.sqllab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SQLite 查看器纯 JVM 内核契约测试（N-SQLV-001）。
 *
 * 只读裁决是本模块的安全闸（AC-006）：伪装用例（注释藏动词 / 多语句 / 字面量
 * 里的分号）逐项钉死；CSV 转义与标识符引用对齐 RFC 4180 简化口径。
 */
class SqlLabKernelTest {

    // ── 只读裁决（AC-006）──────────────────────────────────────────

    @Test
    fun `只读裁决·SELECT 与 PRAGMA 放行`() {
        assertTrue(SqlVerdict.isReadOnly("SELECT * FROM t"))
        assertTrue(SqlVerdict.isReadOnly("select 1"))
        assertTrue(SqlVerdict.isReadOnly("  SELECT 1"))          // 前导空白
        assertTrue(SqlVerdict.isReadOnly("PRAGMA journal_mode")) // readonly 句柄上自会失败
        assertTrue(SqlVerdict.isReadOnly("PRAGMA table_info('x')"))
    }

    @Test
    fun `只读裁决·写动词全部拒绝`() {
        assertFalse(SqlVerdict.isReadOnly("DELETE FROM x--"))
        assertFalse(SqlVerdict.isReadOnly("DROP TABLE t"))
        assertFalse(SqlVerdict.isReadOnly("INSERT INTO t VALUES (1)"))
        assertFalse(SqlVerdict.isReadOnly("UPDATE t SET a=1"))
        assertFalse(SqlVerdict.isReadOnly("ATTACH DATABASE 'x' AS y"))
        assertFalse(SqlVerdict.isReadOnly("VACUUM"))
        assertFalse(SqlVerdict.isReadOnly("REINDEX"))
    }

    @Test
    fun `只读裁决·多语句拒绝（含伪装）`() {
        assertFalse(SqlVerdict.isReadOnly("SELECT 1; DROP TABLE t"))
        assertFalse(SqlVerdict.isReadOnly("SELECT 1;DELETE FROM t--"))
        assertFalse(SqlVerdict.isReadOnly("PRAGMA x; SELECT 1"))
        // 结尾分号 + 空白不算多语句
        assertTrue(SqlVerdict.isReadOnly("SELECT 1;"))
        assertTrue(SqlVerdict.isReadOnly("SELECT 1 ;  "))
    }

    @Test
    fun `只读裁决·字面量与注释里的语义不算伪装`() {
        // 字面量里的分号是数据
        assertTrue(SqlVerdict.isReadOnly("SELECT ';' FROM t"))
        assertTrue(SqlVerdict.isReadOnly("SELECT 'DROP TABLE t' FROM t"))
        // 注释里的动词被剥除，真实首词是 SELECT
        assertTrue(SqlVerdict.isReadOnly("/* DELETE FROM x */ SELECT 1"))
        assertTrue(SqlVerdict.isReadOnly("DROP -- this is a comment\nSELECT 1".let {
            // 首词是 DROP → 拒绝（注释剥除不改首词）
            it
        }) == false)
        assertTrue(SqlVerdict.isReadOnly("-- DELETE FROM x\nSELECT 1"))
        // 引用标识符里的伪动词
        assertTrue(SqlVerdict.isReadOnly("SELECT \"DELETE\" FROM t"))
    }

    @Test
    fun `只读裁决·首词大小写与空白形态`() {
        assertEquals("select", SqlVerdict.firstKeyword("SeLeCt 1"))
        assertEquals("pragma", SqlVerdict.firstKeyword("  \n PRAGMA x"))
        assertNull(SqlVerdict.firstKeyword("   "))
        assertNull(SqlVerdict.firstKeyword("-- only a comment"))
        assertFalse(SqlVerdict.isReadOnly(""))
        assertFalse(SqlVerdict.isReadOnly("   \n -- x\n"))
    }

    @Test
    fun `编辑模式裁决·任意动词但拒绝多语句`() {
        assertTrue(SqlVerdict.isSingleStatement("DELETE FROM t WHERE id=1"))
        assertTrue(SqlVerdict.isSingleStatement("UPDATE t SET a=1"))
        assertFalse(SqlVerdict.isSingleStatement("DELETE FROM t; DROP TABLE t"))
        assertFalse(SqlVerdict.isSingleStatement(""))
    }

    @Test
    fun `编辑模式放行的写语句在只读裁决全部被拒（语义分层互斥）`() {
        val writeStatements = listOf(
            "DELETE FROM t",
            "UPDATE t SET a=1",
            "INSERT INTO t VALUES (1)",
            "CREATE TABLE x (a INTEGER)",
        )
        writeStatements.forEach { sql ->
            assertTrue("编辑模式应放行：$sql", SqlVerdict.isSingleStatement(sql))
            assertFalse("只读模式应拒绝：$sql", SqlVerdict.isReadOnly(sql))
        }
    }

    // ── 标识符引用（注入面收敛）────────────────────────────────────

    @Test
    fun `表名双引号引用与转义`() {
        assertEquals("\"table\"", SqlIdentifiers.quote("table"))
        assertEquals("\"ta\"\"ble\"", SqlIdentifiers.quote("ta\"ble"))
        assertEquals("\"my table\"", SqlIdentifiers.quote("my table"))
        try {
            SqlIdentifiers.quote("")
            org.junit.Assert.fail("空标识符必须拒绝")
        } catch (expected: IllegalArgumentException) {
        }
    }

    @Test
    fun `内部表过滤判定`() {
        assertTrue(SqlIdentifiers.likeSqliteInternal("sqlite_sequence"))
        assertTrue(SqlIdentifiers.likeSqliteInternal("SQLITE_MASTER"))
        assertFalse(SqlIdentifiers.likeSqliteInternal("user_table"))
    }

    // ── CSV 转义（FR-005）─────────────────────────────────────────

    @Test
    fun `CSV 单元转义`() {
        assertEquals("plain", SqlCsv.cell("plain"))
        assertEquals("", SqlCsv.cell(null))
        assertEquals("\"a,b\"", SqlCsv.cell("a,b"))
        assertEquals("\"a\"\"b\"", SqlCsv.cell("a\"b"))
        assertEquals("\"a\nb\"", SqlCsv.cell("a\nb"))
        assertEquals("2026-12-25", SqlCsv.cell("2026-12-25"))
    }

    @Test
    fun `CSV 行与多行输出（CRLF）`() {
        assertEquals("a,b\r\n", SqlCsv.row(listOf("a", "b")))
        assertEquals("x,\"y,z\"\r\n", SqlCsv.row(listOf("x", "y,z")))
        assertEquals("a\r\nb\r\n", SqlCsv.rows(listOf(listOf("a"), listOf("b"))))
    }

    @Test
    fun `NULL 与空串在 CSV 口径同形（如实不可区分）`() {
        // CSV 单元无法区分 NULL 与空串（RFC 4180 简化口径；SQLite .mode csv 同款）
        assertEquals("a,,c\r\n", SqlCsv.row(listOf("a", null, "c")))
        assertEquals("a,,c\r\n", SqlCsv.row(listOf("a", "", "c")))
    }
}
