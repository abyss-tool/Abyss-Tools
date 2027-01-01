package com.abyss.tools.core.shell.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * DL-029 工作包 A · [MigratingAdbKeyStore] 迁移桥回归（JVM 替身层——真实 AndroidKeyStore
 * 行为由 :app androidTest 与模拟器矩阵覆盖，模拟器 ≠ 硬件安全模块验证）。
 *
 * 钉死的不变式：
 *  1. 迁移 = 擦除而非导入：任何路径都不产生「用旧钥回退」；
 *  2. 擦除一次性（幂等），失败不静默且下轮重试；
 *  3. 安全存储读不到 → 一律按未配对处理（fail-closed）；
 *  4. 事件语义准确：LegacyWiped ⇔ 曾有可用旧钥且已清除。
 */
class MigratingAdbKeyStoreTest {

    /** 可编程替身：可注入删除失败 / 「删除不清除」等异常形态。 */
    private class FakeStore : AdbKeyStore {
        var key: AdbKey? = null
        var failDelete = false
        var deleteClears = true
        var createThrows: Exception? = null
        val deletes = AtomicInteger()

        override fun load(): AdbKey? = key

        override fun createNew(): AdbKey {
            createThrows?.let { throw it }
            return AdbKey.generate().also { key = it }
        }

        override fun delete() {
            deletes.incrementAndGet()
            if (failDelete) throw IOException("模拟磁盘故障")
            if (deleteClears) key = null
        }
    }

    private class Recorder {
        val events = java.util.concurrent.CopyOnWriteArrayList<MigratingAdbKeyStore.MigrationEvent>()
        fun record(event: MigratingAdbKeyStore.MigrationEvent) {
            events.add(event)
        }

        val wiped: Int get() = events.count { it is MigratingAdbKeyStore.MigrationEvent.LegacyWiped }
        val failed: Int get() = events.count { it is MigratingAdbKeyStore.MigrationEvent.LegacyWipeFailed }
    }

    private fun secureWith(key: AdbKey?): FakeStore = FakeStore().apply { this.key = key }

    @Test
    fun loadReturnsSecureKeyAndNeverTouchesLegacy() {
        val key = AdbKey.generate()
        val secure = secureWith(key)
        val legacy = FakeStore().apply { this.key = AdbKey.generate() }
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secure, recorder::record)

        assertSame(key, store.load())
        assertEquals("安全钥在位时不触发迁移擦除", 0, legacy.deletes.get())
        assertEquals(0, recorder.events.size)
        // 旧钥仍在文件系统（未被删）——legacyPending 如实为 true；但它只作诊断，
        // 永不参与放行（load 只读 secure）
        assertTrue(store.legacyPending())
    }

    @Test
    fun firstLoadWithoutSecureKeyWipesUsableLegacyKeyExactlyOnce() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secureWith(null), recorder::record)

        assertNull(store.load())
        assertEquals(1, legacy.deletes.get())
        assertNull(legacy.key)
        assertEquals(1, recorder.wiped)
        assertEquals(0, recorder.failed)

        // 幂等：后续触达不再重复擦除/上报
        assertNull(store.load())
        assertEquals(1, legacy.deletes.get())
        assertEquals(1, recorder.wiped)
        assertFalse(store.legacyPending())
    }

    @Test
    fun loadWithoutLegacyKeyStillCleansResidueButEmitsNoEvent() {
        val legacy = FakeStore() // 无可用旧钥（含损坏残留场景——delete 仍会执行）
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secureWith(null), recorder::record)

        assertNull(store.load())
        assertEquals(1, legacy.deletes.get())
        assertEquals(0, recorder.events.size)
    }

    @Test
    fun corruptLegacyFileIsRemovedWithoutEvent() {
        val directory = Files.createTempDirectory("adb-legacy").toFile()
        try {
            val file = java.io.File(directory, FileAdbKeyStore.FILE_NAME)
            file.writeBytes(byteArrayOf(0x30, 0x01, 0x02, 0x03)) // 损坏残留：load 不可用但文件在
            val legacy = FileAdbKeyStore(directory)
            val recorder = Recorder()
            val store = MigratingAdbKeyStore(legacy, secureWith(null), recorder::record)

            assertNull(store.load())
            assertFalse("损坏的旧密钥残留文件应被清除", file.exists())
            assertEquals(0, recorder.events.size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun createNewWipesLegacyThenGeneratesInSecureStore() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val legacyPublicKey = legacy.key!!.publicKeyString
        val secure = secureWith(null)
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secure, recorder::record)

        val fresh = store.createNew()
        assertSame(fresh, secure.key)
        assertNull(legacy.key)
        assertEquals(1, recorder.wiped)
        // 新钥 ≠ 旧钥（新身份——须重新配对）
        assertFalse(fresh.publicKeyString == legacyPublicKey)
    }

    @Test
    fun deleteClearsBothStores() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val secure = secureWith(AdbKey.generate())
        val store = MigratingAdbKeyStore(legacy, secure)

        store.delete()
        assertNull(secure.key)
        assertNull(legacy.key)
        assertFalse(store.legacyPending())
    }

    /** 复审 F-D 语义：安全库删除失败 → 上抛（撤销不得静默虚标）；旧钥收口仍先行完成。 */
    @Test
    fun deleteFailureInSecureStorePropagatesAfterLegacyWipe() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val secure = FakeStore().apply {
            key = AdbKey.generate()
            failDelete = true
        }
        val store = MigratingAdbKeyStore(legacy, secure)

        try {
            store.delete()
            throw AssertionError("安全库删除失败应上抛（撤销语义不得静默）")
        } catch (expected: IOException) {
            assertNull("旧钥擦除应先于失败传播完成", legacy.key)
            assertNotNull("安全库条目仍在（如实未撤销）", secure.key)
        }
    }

    @Test
    fun wipeFailureIsReportedNotSilentAndRetriedNextTouch() {
        val legacy = FakeStore().apply {
            key = AdbKey.generate()
            failDelete = true
        }
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secureWith(null), recorder::record)

        assertNull(store.load())
        assertEquals(1, recorder.failed)
        assertTrue("擦除失败时旧钥仍挂起", store.legacyPending())

        assertNull(store.load()) // 下轮触达重试
        assertEquals(2, recorder.failed)
        assertEquals(0, recorder.wiped)

        legacy.failDelete = false
        assertNull(store.load()) // 第三轮成功收口
        assertEquals(1, recorder.wiped)
        assertEquals(2, recorder.failed)
        assertFalse(store.legacyPending())
        assertEquals("成功后不再重复擦除", 3, legacy.deletes.get())
    }

    @Test
    fun wipeNoOpFailureIsReported() {
        val legacy = FakeStore().apply {
            key = AdbKey.generate()
            deleteClears = false // delete 不生效：擦除后仍可读取
        }
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secureWith(null), recorder::record)

        assertNull(store.load())
        assertEquals(1, recorder.failed)
        assertEquals(0, recorder.wiped)
        assertTrue(store.legacyPending())
    }

    @Test
    fun secureStoreLoadFailurePropagatesWithoutDestroyingAnything() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val healthyKey = AdbKey.generate()
        val secure = object : AdbKeyStore {
            override fun load(): AdbKey? = throw java.security.KeyStoreException("keystore 暂时不可用")
            override fun createNew(): AdbKey = healthyKey.also { key = it }
            var key: AdbKey? = null
            override fun delete() = Unit
        }
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secure, recorder::record)

        // 审查 F-4：存储级异常上抛（人话化），不吞成「无钥」——也不触发旧钥收口
        try {
            store.load()
            throw AssertionError("存储级异常应上抛而非返回 null")
        } catch (expected: java.security.KeyStoreException) {
            assertEquals(0, legacy.deletes.get())
            assertEquals(0, recorder.events.size)
        }
    }

    /** 审查 F-5：旧钥擦除未收口（仍可读）时，createNew 必须阻断——不允许「新配对完成而旧明文钥仍在盘上」。 */
    @Test
    fun createNewIsBlockedWhileLegacyWipeIsUnsettled() {
        val legacy = FakeStore().apply {
            key = AdbKey.generate()
            failDelete = true
        }
        val secure = secureWith(null)
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secure, recorder::record)

        try {
            store.createNew()
            throw AssertionError("擦除未收口时 createNew 应阻断")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("清除未完成"))
        }
        assertNull("阻断期间不得在安全库生成新钥", secure.key)

        legacy.failDelete = false
        val fresh = store.createNew() // 擦除收口后放行
        assertSame(fresh, secure.key)
        assertNull(legacy.key)
        assertEquals(1, recorder.wiped)
    }

    @Test
    fun concurrentTouchesWipeExactlyOnce() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secureWith(null), recorder::record)
        val first = AtomicReference<Throwable?>()

        val threads = (1..4).map { index ->
            Thread {
                try {
                    assertNull(store.load())
                    if (index == 4) store.load() // 部分线程二次触达
                } catch (t: Throwable) {
                    first.compareAndSet(null, t)
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join(20_000) }
        first.get()?.let { throw AssertionError("并发触达不应抛错", it) }

        assertEquals(1, legacy.deletes.get())
        assertEquals(1, recorder.wiped)
    }

    /** 复审 F-D：安全库删除失败必须传播——撤销配对不得静默虚标「已撤销」。 */
    @Test
    fun secureDeleteFailurePropagatesInsteadOfSilentSuccess() {
        val legacy = FakeStore()
        val secure = FakeStore().apply {
            key = AdbKey.generate()
            failDelete = true
        }
        val store = MigratingAdbKeyStore(legacy, secure)

        try {
            store.delete()
            throw AssertionError("安全库删除失败应上抛（撤销语义不得静默）")
        } catch (expected: IOException) {
            assertNotNull("安全库条目应仍在（未误删成功态）", secure.key)
        }
    }

    /** 复审 F-F：擦除收口后旧文件「复活」→ 重擦并恢复放行（阻断不死锁）。 */
    @Test
    fun resurrectedLegacyFileIsReWipedInsteadOfDeadlocking() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val secure = secureWith(null)
        val recorder = Recorder()
        val store = MigratingAdbKeyStore(legacy, secure, recorder::record)

        assertNull(store.load()) // 首触达：擦除收口
        assertEquals(1, recorder.wiped)

        legacy.key = AdbKey.generate() // 异常态：旧文件复活
        assertTrue(store.legacyPending())
        val fresh = store.createNew() // F-F：重擦（而非永久阻断）→ 生成放行
        assertSame(fresh, secure.key)
        assertNull(legacy.key)
        assertEquals(2, recorder.wiped)
    }

    @Test
    fun legacyPendingReflectsUsableLegacyKeyOnly() {
        val legacy = FakeStore().apply { key = AdbKey.generate() }
        val store = MigratingAdbKeyStore(legacy, secureWith(AdbKey.generate()))
        assertTrue(store.legacyPending())
        store.delete()
        assertFalse(store.legacyPending())
    }
}
