package com.abyss.tools.device

import com.abyss.tools.core.device.parse.CompatManifestParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** P10-B · 磁盘缓存 / 高水位按 schema 域隔离（DC-027 §5 C7）：v1 沿用既有文件名，v2 独立落键。 */
class FileCompatArchiveStoreTest {

    private fun newStore(): Pair<FileCompatArchiveStore, java.io.File> {
        val dir = Files.createTempDirectory("compat-store-test").toFile()
        return FileCompatArchiveStore(dir) to dir
    }

    @Test fun v1KeepsLegacyFileNames() {
        val (store, dir) = newStore()
        store.writeCached("""{"revision":3}""", 3)
        store.raiseHighWater(3)
        assertTrue(java.io.File(dir, "compat-v1.json").isFile)
        assertTrue(java.io.File(dir, "compat-v1.highwater").isFile)
        assertEquals(3, store.readCached()?.revision)
        assertEquals(3, store.readHighWater())
    }

    @Test fun v2DomainIsStoredSeparatelyFromV1() {
        val (store, dir) = newStore()
        val v2 = CompatManifestParser.SCHEMA_V2
        store.writeCached("""{"revision":11}""", 11, v2)
        store.raiseHighWater(v2, 11)
        assertTrue(java.io.File(dir, "compat-abyss-compat-v2.json").isFile)
        assertTrue(java.io.File(dir, "compat-abyss-compat-v2.highwater").isFile)
        assertFalse(java.io.File(dir, "compat-v1.json").exists())
        assertNull(store.readHighWater(CompatManifestParser.SCHEMA))
        assertEquals(11, store.readHighWater(v2))
        assertEquals(11, store.readCached(v2)?.revision)
        // 高水位只增不减
        store.raiseHighWater(v2, 4)
        assertEquals(11, store.readHighWater(v2))
    }

    @Test fun missingFilesReadAsNull() {
        val (store, _) = newStore()
        assertNull(store.readCached())
        assertNull(store.readCached(CompatManifestParser.SCHEMA_V2))
        assertNull(store.readHighWater(CompatManifestParser.SCHEMA_V2))
    }
}
