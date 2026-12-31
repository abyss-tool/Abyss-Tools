package com.abyss.tools.core.device.archive

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.device.parse.CompatManifestParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P10-B · 档案链 schema 域隔离（DC-027 §5 C7）：高水位 / 缓存按域落键，跨域清单拒收，v1 行为零回归。 */
class CompatArchiveChainDomainTest {

    private class DomainStore : CompatArchiveStore {
        val cache = HashMap<String, CompatArchiveStore.CachedArchive>()
        val highWater = HashMap<String, Int>()
        override fun readCached(): CompatArchiveStore.CachedArchive? = readCached(CompatManifestParser.SCHEMA)
        override fun readCached(schema: String): CompatArchiveStore.CachedArchive? = cache[schema]
        override fun writeCached(json: String, revision: Int) = writeCached(json, revision, CompatManifestParser.SCHEMA)
        override fun writeCached(json: String, revision: Int, schema: String) {
            cache[schema] = CompatArchiveStore.CachedArchive(json, revision)
        }
        override fun readHighWater(): Int? = readHighWater(CompatManifestParser.SCHEMA)
        override fun readHighWater(schema: String): Int? = highWater[schema]
        override fun raiseHighWater(revision: Int) = raiseHighWater(CompatManifestParser.SCHEMA, revision)
        override fun raiseHighWater(schema: String, revision: Int) {
            highWater[schema] = maxOf(highWater[schema] ?: 0, revision)
        }
    }

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("compat/$name")!!.readBytes().decodeToString()

    private val host: () -> SemVer = { SemVer.parse("0.12.185")!! }

    private fun signed(text: String, key: MinisignTestSigner.TestKey): suspend () -> Result<CompatArchiveChain.ArchiveBytes> = {
        Result.success(CompatArchiveChain.ArchiveBytes(text.toByteArray(Charsets.UTF_8), MinisignTestSigner.sign(key, text.toByteArray(Charsets.UTF_8))))
    }

    @Test fun v1ChainRejectsSignedV2ManifestWithoutTouchingAnyDomain() = runTest {
        val store = DomainStore()
        val key = MinisignTestSigner.generate()
        val events = mutableListOf<CompatArchiveChain.ArchiveEvent>()
        val chain = CompatArchiveChain(
            fetch = signed(fixture("valid-v2.json"), key), builtin = null, store = store, hostVersion = host,
            trustedKeys = listOf(key.publicKeyText), schemaDomain = CompatManifestParser.SCHEMA, onEvent = { events += it },
        )
        chain.refresh()
        assertNull(store.highWater[CompatManifestParser.SCHEMA])
        assertNull(store.highWater[CompatManifestParser.SCHEMA_V2])
        val rejected = events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>().single()
        assertEquals("E_COMPAT_SCHEMA", rejected.code)
        assertTrue(chain.currentDataSource() == com.abyss.tools.core.device.compat.DataSource.None)
    }

    @Test fun v2ChainStoresCacheAndHighWaterInItsOwnDomain() = runTest {
        val store = DomainStore()
        val key = MinisignTestSigner.generate()
        val text = fixture("valid-v2.json")
        val chain = CompatArchiveChain(
            fetch = signed(text, key), builtin = null, store = store, hostVersion = host,
            trustedKeys = listOf(key.publicKeyText), schemaDomain = CompatManifestParser.SCHEMA_V2,
        )
        chain.refresh()
        assertEquals(11, store.highWater[CompatManifestParser.SCHEMA_V2])
        assertNull(store.highWater[CompatManifestParser.SCHEMA])
        assertEquals(11, store.cache[CompatManifestParser.SCHEMA_V2]?.revision)
        assertTrue(chain.currentDataSource() is com.abyss.tools.core.device.compat.DataSource.RemoteCurrent)
        assertEquals(2, chain.currentProfiles().size)
        // 重启装载：缓存按 v2 域回读（REMOTE_CACHED），不串到 v1 域
        val reloaded = CompatArchiveChain(
            fetch = signed(text, key), builtin = null, store = store, hostVersion = host,
            trustedKeys = listOf(key.publicKeyText), schemaDomain = CompatManifestParser.SCHEMA_V2,
        )
        reloaded.loadInitial()
        assertEquals(2, reloaded.currentProfiles().size)
        assertTrue(reloaded.currentDataSource() is com.abyss.tools.core.device.compat.DataSource.RemoteCached)
    }

    @Test fun unknownDomainIsRejectedAtConstruction() {
        try {
            CompatArchiveChain(fetch = signed("{}", MinisignTestSigner.generate()), builtin = null, store = DomainStore(), hostVersion = host, trustedKeys = emptyList(), schemaDomain = "abyss-compat-v9")
            throw AssertionError("未知域应拒")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("schema"))
        }
    }

    @Test fun defaultDomainIsV1ForExistingAssemblies() = runTest {
        val store = DomainStore()
        val key = MinisignTestSigner.generate()
        val text = fixture("valid-multi-brand.json")
        // 未指定 schemaDomain 的链 = v1 域：接收 v1 清单后高水位 / 缓存只落 v1 域
        val chain = CompatArchiveChain(fetch = signed(text, key), builtin = null, store = store, hostVersion = host, trustedKeys = listOf(key.publicKeyText))
        chain.refresh()
        assertEquals(3, store.highWater[CompatManifestParser.SCHEMA])
        assertNull(store.highWater[CompatManifestParser.SCHEMA_V2])
        assertNotNull(store.cache[CompatManifestParser.SCHEMA])
    }
}
