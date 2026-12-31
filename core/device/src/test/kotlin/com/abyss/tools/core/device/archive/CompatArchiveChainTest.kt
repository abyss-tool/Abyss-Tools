package com.abyss.tools.core.device.archive

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.parse.CompatErrorCode
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * U11 · P5 档案链测试矩阵（N-DCP-001 FR-006/007 + DC-027 §5/§6；任务书 §八
 * 22 场景全 Mock 覆盖——无生产服务 / 生产密钥依赖；真机与生产分发 UNTESTED）。
 *
 * 信任面全部用**测试密钥**（运行时生成、仅测试用途）真实走 Ed25519 验签——
 * 不是打桩「假装验过」：篡改 / 错误公钥 / 未知签名者 / 轮换过渡期都经真实
 * 密码学路径裁决。
 */
class CompatArchiveChainTest {

    // ---- 夹具 ----

    private class MemStore : CompatArchiveStore {
        var cached: CompatArchiveStore.CachedArchive? = null
        var highWater: Int? = null
        override fun readCached(): CompatArchiveStore.CachedArchive? = cached
        override fun writeCached(json: String, revision: Int) {
            cached = CompatArchiveStore.CachedArchive(json, revision)
        }
        override fun readHighWater(): Int? = highWater
        override fun raiseHighWater(revision: Int) {
            highWater = maxOf(highWater ?: 0, revision)
        }
    }

    private val events = CopyOnWriteArrayList<CompatArchiveChain.ArchiveEvent>()

    private fun manifest(
        revision: Int = 1,
        minApp: String = "0.0.1",
        profiles: String =
            """{"profileId":"google-redfin-v","manufacturer":"Google","model":"redfin","adapterId":"root-su","adapterVersion":"1.0.0","compatibilityStatus":"VERIFIED","verificationDate":"2026-12-01"}""",
    ): String = """{"schema":"abyss-compat-v1","revision":$revision,"generatedAt":"2026-12-29T00:00:00Z","minApp":"$minApp","profiles":[$profiles]}"""

    private fun chain(
        store: MemStore = MemStore(),
        trusted: List<String>,
        hostVersion: String = "0.12.170",
        builtin: CompatArchiveChain.BuiltinArchive? = null,
        fetch: suspend () -> Result<CompatArchiveChain.ArchiveBytes> = { Result.failure(IllegalStateException("未配置")) },
    ) = Pair(
        CompatArchiveChain(
            fetch = fetch,
            builtin = builtin,
            store = store,
            hostVersion = { SemVer.parse(hostVersion)!! },
            trustedKeys = trusted,
            onEvent = { events += it },
        ),
        store,
    )

    private fun signed(key: MinisignTestSigner.TestKey, content: String): () -> Result<CompatArchiveChain.ArchiveBytes> = {
        Result.success(
            CompatArchiveChain.ArchiveBytes(
                content = content.toByteArray(Charsets.UTF_8),
                minisig = MinisignTestSigner.sign(key, content.toByteArray(Charsets.UTF_8)),
            ),
        )
    }

    // ---- 1/16/17/19：合法接收 / 轮换 / 重复 ----

    @Test
    fun validSignedArchiveIsAcceptedAsCurrent() = runTest {
        val key = MinisignTestSigner.generate()
        val (c, store) = chain(trusted = listOf(key.publicKeyText), fetch = signed(key, manifest(revision = 7)))
        c.loadInitial()
        c.refresh()
        val s = c.state.value
        assertEquals(DataSource.RemoteCurrent(7), s.dataSource)
        assertEquals(1, s.profiles.size)
        assertEquals("google-redfin-v", s.profiles.first().profileId)
        assertTrue(events.any { it is CompatArchiveChain.ArchiveEvent.Accepted && it.revision == 7 })
        // 接收三面：内存 CURRENT + 高水位 + 缓存落盘
        assertEquals(7, store.readHighWater())
        assertEquals(7, store.readCached()?.revision)
        assertEquals(7, c.currentDataSource().let { (it as DataSource.RemoteCurrent).revision })
    }

    @Test
    fun emptyProfileListIsLegallyAccepted() = runTest {
        // profiles 空数组合法（= 无已知档案，全部设备 UNKNOWN——不虚构兼容事实）
        val key = MinisignTestSigner.generate()
        val empty = manifest(revision = 2, profiles = "")
        val (c, _) = chain(trusted = listOf(key.publicKeyText), fetch = signed(key, empty))
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.RemoteCurrent(2), c.state.value.dataSource)
        assertTrue(c.state.value.profiles.isEmpty())
    }

    @Test
    fun duplicateRevisionReacceptIsIdempotent() = runTest {
        // 重复更新：同 revision 重收——幂等接收（高水位不退、状态一致）
        val key = MinisignTestSigner.generate()
        val (c, store) = chain(trusted = listOf(key.publicKeyText), fetch = signed(key, manifest(revision = 5)))
        c.loadInitial()
        c.refresh()
        c.refresh()
        assertEquals(5, store.readHighWater())
        assertEquals(DataSource.RemoteCurrent(5), c.state.value.dataSource)
    }

    @Test
    fun keyRotationTransitionWindowAcceptsBothKeys() = runTest {
        // 公钥轮换过渡期：信任根双键（旧 + 新）——旧键签的与 新键签的更高
        // revision 都可接收（N-SEC-003 双公钥过渡期：新增不替换）
        val oldKey = MinisignTestSigner.generate("old")
        val newKey = MinisignTestSigner.generate("new")
        var keyInUse = oldKey
        var revision = 4
        val (c, _) = chain(
            trusted = listOf(oldKey.publicKeyText, newKey.publicKeyText),
            fetch = { signed(keyInUse, manifest(revision = revision))() },
        )
        c.loadInitial()
        c.refresh() // 旧键签 revision 4 → 接收
        assertEquals(DataSource.RemoteCurrent(4), c.state.value.dataSource)
        keyInUse = newKey
        revision = 5
        c.refresh() // 新键签 revision 5 → 接收（信任根更新面）
        assertEquals(DataSource.RemoteCurrent(5), c.state.value.dataSource)
    }

    @Test
    fun retiredKeySignatureIsRejectedAfterTransition() = runTest {
        // 轮换收口：过渡期后信任根只留新键——旧键签的档案拒收
        val oldKey = MinisignTestSigner.generate("old")
        val newKey = MinisignTestSigner.generate("new")
        val (c, store) = chain(trusted = listOf(newKey.publicKeyText), fetch = signed(oldKey, manifest(revision = 4)))
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.None, c.state.value.dataSource)
        assertEquals(null, store.readHighWater()) // 拒收不抬水位
    }

    // ---- 2/3/4/5：验签失败族（真实密码学路径） ----

    @Test
    fun tamperedContentIsRejected() = runTest {
        val key = MinisignTestSigner.generate()
        val original = manifest(revision = 3)
        val sig = MinisignTestSigner.sign(key, original.toByteArray(Charsets.UTF_8))
        val tampered = original.replace("\"revision\":3", "\"revision\":9")
        val (c, _) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = { Result.success(CompatArchiveChain.ArchiveBytes(tampered.toByteArray(Charsets.UTF_8), sig)) },
        )
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.None, c.state.value.dataSource) // 未接收，保持原层
        val rej = events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>().single()
        assertTrue(rej.reason.contains("验签"))
    }

    @Test
    fun unknownSignerIsRejected() = runTest {
        val trustedKey = MinisignTestSigner.generate("trusted")
        val attackerKey = MinisignTestSigner.generate("attacker")
        val (c, _) = chain(trusted = listOf(trustedKey.publicKeyText), fetch = signed(attackerKey, manifest()))
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.None, c.state.value.dataSource)
        assertTrue(events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>().isNotEmpty())
    }

    @Test
    fun missingSignatureIsRejected() = runTest {
        // 下载中断语义：minisig 缺失 / 空白 → 验签失败拒收
        val key = MinisignTestSigner.generate()
        val (c, _) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = {
                Result.success(CompatArchiveChain.ArchiveBytes(manifest().toByteArray(Charsets.UTF_8), "  "))
            },
        )
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.None, c.state.value.dataSource)
        assertTrue(events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>().isNotEmpty())
    }

    // ---- 6/8：防回滚与撤销等价面（v1 无撤销列表——G-10 登记） ----

    @Test
    fun revisionRollbackIsRejectedAndHighWaterStays() = runTest {
        val key = MinisignTestSigner.generate()
        var revision = 5
        val (c, store) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = { signed(key, manifest(revision = revision))() },
        )
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.RemoteCurrent(5), c.state.value.dataSource)
        // 回滚：高水位 5 之下来一份 revision 3——拒收（旧档案不能重新接纳）
        revision = 3
        c.refresh()
        assertEquals(DataSource.RemoteCurrent(5), c.state.value.dataSource) // 保持新档
        assertEquals(5, store.readHighWater())
        val rej = events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>()
            .first { it.code == CompatErrorCode.E_COMPAT_DOWNGRADE.name }
        assertNotNull(rej)
    }

    // ---- 7/15：会话边界（G-11 = 进程生命周期） ----

    @Test
    fun processRestartDegradesCurrentToCached() = runTest {
        val key = MinisignTestSigner.generate()
        val store = MemStore()
        val first = CompatArchiveChain(
            fetch = signed(key, manifest(revision = 6)),
            builtin = null,
            store = store,
            hostVersion = { SemVer.parse("0.12.170")!! },
            trustedKeys = listOf(key.publicKeyText),
        )
        first.loadInitial()
        first.refresh()
        assertEquals(DataSource.RemoteCurrent(6), first.state.value.dataSource)

        // 进程重启（新链实例 + 同一持久化）→ REMOTE_CACHED（不具资格——E1）
        val second = CompatArchiveChain(
            fetch = { Result.failure(IllegalStateException("离线")) },
            builtin = null,
            store = store,
            hostVersion = { SemVer.parse("0.12.170")!! },
            trustedKeys = listOf(key.publicKeyText),
        )
        second.loadInitial()
        val ds = second.state.value.dataSource
        assertTrue(ds is DataSource.RemoteCached)
        assertTrue("缓存层不具资格", !ds.isEligible)
        assertEquals(6, (ds as DataSource.RemoteCached).revision)
    }

    // ---- 12/13/21：网络与远端异常 ----

    @Test
    fun networkFailureKeepsCurrentLayerAndHighWater() = runTest {
        val key = MinisignTestSigner.generate()
        var online = true
        val (c, store) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = {
                if (online) signed(key, manifest(revision = 8))()
                else throw java.io.IOException("网络不可达")
            },
        )
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.RemoteCurrent(8), c.state.value.dataSource)
        online = false
        c.refresh() // 离线——降级不崩溃，保持当前层
        assertEquals(DataSource.RemoteCurrent(8), c.state.value.dataSource)
        assertEquals(8, store.readHighWater())
        assertTrue(events.filterIsInstance<CompatArchiveChain.ArchiveEvent.FetchFailed>().isNotEmpty())
    }

    @Test
    fun remoteServerErrorSurfacesAsFetchFailure() = runTest {
        // 远端 404 / 5xx 语义 = 拉取失败（IOException 面）→ 降级保持
        val key = MinisignTestSigner.generate()
        val (c, _) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = { Result.failure(java.io.IOException("HTTP 404")) },
        )
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.None, c.state.value.dataSource)
        assertEquals(
            "HTTP 404",
            events.filterIsInstance<CompatArchiveChain.ArchiveEvent.FetchFailed>().single().reason,
        )
    }

    // ---- 14/22：缓存损坏 / 内置兜底 / 离线启动 ----

    @Test
    fun corruptedCacheDegradesToBuiltin() = runTest {
        val key = MinisignTestSigner.generate()
        val store = MemStore()
        store.cached = CompatArchiveStore.CachedArchive("{ not json", 9) // 缓存损坏
        val builtin = CompatArchiveChain.BuiltinArchive(manifest(revision = 1, profiles = ""), 1)
        val c = CompatArchiveChain(
            fetch = { Result.failure(java.io.IOException("离线")) },
            builtin = builtin,
            store = store,
            hostVersion = { SemVer.parse("0.12.170")!! },
            trustedKeys = listOf(key.publicKeyText),
            onEvent = { events += it },
        )
        c.loadInitial()
        assertEquals(DataSource.LocalBuiltin(1), c.state.value.dataSource)
        assertTrue(
            events.filterIsInstance<CompatArchiveChain.ArchiveEvent.LocalLayerRejected>()
                .any { it.layer == "cache" },
        )
    }

    @Test
    fun offlineStartWithoutCacheOrBuiltinIsNone() = runTest {
        val key = MinisignTestSigner.generate()
        val (c, _) = chain(trusted = listOf(key.publicKeyText), builtin = null)
        c.loadInitial()
        assertEquals(DataSource.None, c.state.value.dataSource)
        assertTrue(c.state.value.profiles.isEmpty())
    }

    @Test
    fun corruptedBuiltinYieldsNoneWithoutCrash() = runTest {
        // G-4：内置档案事故——拒档案不拒 App（NONE + 诊断事件）
        val key = MinisignTestSigner.generate()
        val store = MemStore()
        val c = CompatArchiveChain(
            fetch = { Result.failure(java.io.IOException("离线")) },
            builtin = CompatArchiveChain.BuiltinArchive("{ bad builtin", 1),
            store = store,
            hostVersion = { SemVer.parse("0.12.170")!! },
            trustedKeys = listOf(key.publicKeyText),
            onEvent = { events += it },
        )
        c.loadInitial()
        assertEquals(DataSource.None, c.state.value.dataSource)
        assertTrue(
            events.filterIsInstance<CompatArchiveChain.ArchiveEvent.LocalLayerRejected>()
                .any { it.layer == "builtin" },
        )
    }

    // ---- minApp 超标（D-7） ----

    @Test
    fun minAppAboveHostVersionIsRejectedWithUpgradeHint() = runTest {
        val key = MinisignTestSigner.generate()
        val (c, _) = chain(
            trusted = listOf(key.publicKeyText),
            hostVersion = "0.12.170",
            fetch = signed(key, manifest(revision = 9, minApp = "0.13.0")),
        )
        c.loadInitial()
        c.refresh()
        assertEquals(DataSource.None, c.state.value.dataSource)
        val rej = events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>()
            .single { it.code == "E_COMPAT_HOST_TOO_OLD" }
        assertTrue(rej.reason.contains("升级"))
    }

    // ---- 20：恶意 / 畸形档案（矩阵代表例——全矩阵见 CompatManifestParserTest） ----

    @Test
    fun malformedArchiveIsRejectedWithMatrixCode() = runTest {
        val key = MinisignTestSigner.generate()
        for ((bad, code) in listOf(
            "{ not json" to CompatErrorCode.E_COMPAT_SCHEMA,
            """{"schema":"abyss-compat-v2","revision":1,"generatedAt":"x","minApp":"0.0.1","profiles":[]}""" to CompatErrorCode.E_COMPAT_SCHEMA,
            """{"schema":"abyss-compat-v1","revision":1,"generatedAt":"x","minApp":"0.0.1","profiles":[{"profileId":"dup","manufacturer":"A","adapterId":"root-su","adapterVersion":"1.0.0","compatibilityStatus":"BOGUS"}]}""" to CompatErrorCode.E_COMPAT_ENUM,
        )) {
            events.clear()
            val (c, _) = chain(trusted = listOf(key.publicKeyText), fetch = signed(key, bad))
            c.loadInitial()
            c.refresh()
            assertEquals(DataSource.None, c.state.value.dataSource)
            assertEquals(code.name, events.filterIsInstance<CompatArchiveChain.ArchiveEvent.Rejected>().single().code)
        }
    }

    // ---- 18：并发刷新 ----

    @Test
    fun concurrentRefreshesSerializeOnHighWater() = runTest {
        val key = MinisignTestSigner.generate()
        var revision = 5
        val (c, store) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = { signed(key, manifest(revision = revision))() },
        )
        c.loadInitial()
        c.refresh() // 高水位 5
        revision = 7
        val a = async { c.refresh() }
        val b = async { c.refresh() }
        a.await()
        b.await()
        // 并发双拉 revision 7：串行化后全部按高水位裁决——最终一致、水位只增
        assertEquals(7, store.readHighWater())
        val ds = c.state.value.dataSource
        assertTrue(ds is DataSource.RemoteCurrent && ds.revision == 7)
    }

    // ---- 9/10/11：档案不匹配设备 → 组合层联动（不产生虚假结论） ----

    @Test
    fun unmatchedDeviceYieldsUnknownNotFakeCompat() = runTest {
        // 链交付合法档案（Samsung UNSUPPORTED）→ 组合层对本设备（redfin）
        // 产出 UNKNOWN(NO_MATCH)——验证失败不产生虚假兼容性结论
        val key = MinisignTestSigner.generate()
        val (c, _) = chain(
            trusted = listOf(key.publicKeyText),
            fetch = signed(
                key,
                manifest(
                    revision = 3,
                    profiles = """{"profileId":"samsung-brand-u","manufacturer":"Samsung","adapterId":"root-su","adapterVersion":"1.0.0","compatibilityStatus":"UNSUPPORTED"}""",
                ),
            ),
        )
        c.loadInitial()
        c.refresh()
        val delivered: List<CompatProfile> = c.currentProfiles()
        assertEquals(1, delivered.size)
        assertEquals("Samsung", delivered[0].manufacturer)
        // 组合层消费（N-DCP-001 §3.6 强制句②——组合层唯一消费形态）
        val verdicts = com.abyss.tools.core.device.compose.CompatComposer.compose(
            device(),
            delivered,
            c.currentDataSource(),
            com.abyss.tools.core.device.compose.AdapterRegistryQuery { it == "root-su" },
            com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false },
        ) { 1_767_052_800_000L }
        assertTrue(verdicts.isNotEmpty())
        assertTrue(verdicts.none { it.status == com.abyss.tools.core.device.compat.CompatibilityStatus.VERIFIED })
    }

    private fun device() = com.abyss.tools.core.device.model.DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = com.abyss.tools.core.device.model.KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = com.abyss.tools.core.device.model.SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = 1_767_052_800_000L, fieldNotes = emptyMap(),
    )
}
