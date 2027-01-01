package com.abyss.tools.core.update

import com.abyss.tools.core.common.UpdateMode
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UpdateModeResolver 决策矩阵单测（N-UPD-005 FR-002/003 · AC-002，纯 JVM）。
 *
 * 15 夹具 = 3 模式 × 5 链状态（可用 / 空链 / 缺摘要 / 链尾漂移 / baseApk
 * 不可得）—— 结果与规格 §4.2 矩阵逐格对照；allowSilentFallback 仅 AUTO
 * 为真（R7：PATCH 静默改走整包违背「可选」语义）。另含 AUTO 成本守卫
 * 夹具（0.3）：链合计 ≥ 整包改走整包，PATCH 档不受守卫影响。
 */
class UpdateModeResolverTest {

    private val goodHop = PatchInfo(
        url = "https://example.com/p.vcdiff",
        fromTag = "v0.11.0",
        toTag = "v0.12.0",
        sizeBytes = 234567,
        sha256 = "1cea8d657b7140a540576b0dcb959eed46abe6917d39feba49ab3e27d49f9eb6",
        baseSha256 = "c4177ca28907a273d3d0c410a2d3ecd2d082a70c4e54d60fc9a44d9c67a67c7b",
        targetSha256 = "7be6b2b7353c6e58a0123c3506e4e4c39254a938504c4154762409d60b760931",
    )

    private fun available(
        chain: List<PatchInfo>,
        withFull: Boolean = true,
        delivery: DeliveryInfo? = null,
    ): UpdateCheckResult.Available = UpdateCheckResult.Available(
        manifest = VersionManifest(
            versionName = "0.12.0",
            versionCode = 12,
            tag = "v0.12.0",
            download = if (withFull) DownloadInfo(
                url = "https://example.com/a.apk",
                sizeBytes = 12345678,
                sha256 = "7be6b2b7353c6e58a0123c3506e4e4c39254a938504c4154762409d60b760931",
            ) else null,
            delivery = delivery,
        ),
        latest = com.abyss.tools.core.common.SemVer.parse("0.12.0")!!,
        patchApplicable = chain.isNotEmpty(),
        patch = chain.firstOrNull(),
        patchChain = chain,
    )

    // ── AUTO 档（默认，等价基线）──────────────────────────────────────

    @Test
    fun `AUTO 链可用 → PATCH_CHAIN 且允许静默回退`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(listOf(goodHop)))
        assertEquals(UpdatePlanKind.PATCH_CHAIN, plan.kind)
        assertEquals(listOf(goodHop), plan.chain)
        assertTrue(plan.allowSilentFallback)
    }

    @Test
    fun `AUTO 空链 → FULL_APK 且允许静默回退`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(emptyList()))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
        assertTrue(plan.allowSilentFallback)
    }

    @Test
    fun `AUTO 缺摘要链 → FULL_APK（盲合成必拒）`() {
        val hop = goodHop.copy(baseSha256 = null)
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(listOf(hop)))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
    }

    @Test
    fun `AUTO 链尾漂移 → FULL_APK（防清单漂移）`() {
        val hop = goodHop.copy(toTag = "v0.11.99")
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(listOf(hop)))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
    }

    @Test
    fun `AUTO baseApk 不可得 → FULL_APK（合成无基线）`() {
        val plan = UpdateModeResolver.resolve(
            UpdateMode.AUTO, available(listOf(goodHop)), baseApkAvailable = false,
        )
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
    }

    // ── AUTO 成本守卫（0.3）：链合计字节 ≥ 整包 → FULL_APK ─────────────
    // 夹具整包 download.sizeBytes = 12_345_678；差分体积 ≈ 变化 dex 压缩流
    // 之和（N-UPD-004 0.7），多跳链两跳即可超过整包，AUTO 不得比整包更费流量。

    @Test
    fun `AUTO 多跳链合计 ≥ 整包 → FULL_APK（reason 说明有链却走整包）`() {
        val hops = listOf(goodHop.copy(sizeBytes = 7_000_000), goodHop.copy(sizeBytes = 6_000_000))
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(hops))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
        assertEquals(UpdateModeResolver.REASON_CHAIN_COSTLIER_THAN_FULL, plan.reason)
        // 链本身可用：归因不变，诊断靠 reason 区分「无链」与「链更贵」。
        assertEquals(ChainVerdict.USABLE, plan.chainVerdict)
        assertEquals(2, plan.chainHops)
        assertTrue(plan.allowSilentFallback)
        assertEquals(12_345_678L, plan.sizeBytes)
    }

    @Test
    fun `AUTO 链合计小于整包 → 仍走 PATCH_CHAIN（守卫只拦更贵的链）`() {
        val hops = listOf(goodHop.copy(sizeBytes = 6_000_000), goodHop.copy(sizeBytes = 6_000_000))
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(hops))
        assertEquals(UpdatePlanKind.PATCH_CHAIN, plan.kind)
        assertNull(plan.reason)
        assertEquals(listOf(hops[0], hops[1]), plan.chain)
        assertEquals(12_000_000L, plan.sizeBytes)
    }

    @Test
    fun `AUTO 链合计恰等于整包 → FULL_APK（相等也不走链）`() {
        val plan = UpdateModeResolver.resolve(
            UpdateMode.AUTO, available(listOf(goodHop.copy(sizeBytes = 12_345_678))),
        )
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
        assertEquals(UpdateModeResolver.REASON_CHAIN_COSTLIER_THAN_FULL, plan.reason)
    }

    @Test
    fun `AUTO 通道无整包资产 → 成本守卫不生效（链是唯一出路）`() {
        val plan = UpdateModeResolver.resolve(
            UpdateMode.AUTO, available(listOf(goodHop.copy(sizeBytes = 99_000_000)), withFull = false),
        )
        assertEquals(UpdatePlanKind.PATCH_CHAIN, plan.kind)
    }

    @Test
    fun `PATCH 档链合计 ≥ 整包仍走 PATCH_CHAIN（尊重显式偏好，不设守卫）`() {
        val plan = UpdateModeResolver.resolve(
            UpdateMode.PATCH, available(listOf(goodHop.copy(sizeBytes = 99_000_000))),
        )
        assertEquals(UpdatePlanKind.PATCH_CHAIN, plan.kind)
        assertFalse(plan.allowSilentFallback)
        assertNull(plan.reason)
    }

    @Test
    fun `isChainCostlierThanFull —— 整包字节未知不守卫，等于即更贵`() {
        assertFalse(UpdateModeResolver.isChainCostlierThanFull(listOf(goodHop.copy(sizeBytes = 99)), 0))
        assertFalse(UpdateModeResolver.isChainCostlierThanFull(listOf(goodHop.copy(sizeBytes = 99)), 100))
        assertTrue(UpdateModeResolver.isChainCostlierThanFull(listOf(goodHop.copy(sizeBytes = 100)), 100))
        assertTrue(UpdateModeResolver.isChainCostlierThanFull(
            listOf(goodHop.copy(sizeBytes = 60), goodHop.copy(sizeBytes = 60)), 100,
        ))
    }

    // ── PATCH 档（优先补丁，失败不静默回退）──────────────────────────

    @Test
    fun `PATCH 链可用 → PATCH_CHAIN 且不允许静默回退`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, available(listOf(goodHop)))
        assertEquals(UpdatePlanKind.PATCH_CHAIN, plan.kind)
        assertFalse(plan.allowSilentFallback)
    }

    @Test
    fun `PATCH 空链 → UNAVAILABLE 人话原因（禁用主按钮）`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, available(emptyList()))
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
        assertNotNull(plan.reason)
        assertEquals("通道暂无增量补丁资产", plan.reason)
    }

    @Test
    fun `PATCH 缺摘要链 → UNAVAILABLE（不盲合成）`() {
        val hop = goodHop.copy(targetSha256 = null)
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, available(listOf(hop)))
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
        assertEquals("补丁链校验未过（缺摘要或链尾漂移）", plan.reason)
    }

    @Test
    fun `PATCH 链尾漂移 → UNAVAILABLE（防清单漂移）`() {
        val hop = goodHop.copy(toTag = "v0.11.99")
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, available(listOf(hop)))
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
    }

    @Test
    fun `PATCH baseApk 不可得 → UNAVAILABLE（人话原因含基线）`() {
        val plan = UpdateModeResolver.resolve(
            UpdateMode.PATCH, available(listOf(goodHop)), baseApkAvailable = false,
        )
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
        assertEquals("无法定位本机安装包基线", plan.reason)
    }

    // ── FULL 档（完整包覆盖，不碰补丁资产）──────────────────────────

    @Test
    fun `FULL 链可用 → FULL_APK（不解析不下载补丁）`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.FULL, available(listOf(goodHop)))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
        assertTrue(plan.chain.isEmpty())
    }

    @Test
    fun `FULL 空链 → FULL_APK`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.FULL, available(emptyList()))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
    }

    @Test
    fun `FULL 缺摘要链 → FULL_APK（链状态与 FULL 档无关）`() {
        val hop = goodHop.copy(baseSha256 = null)
        val plan = UpdateModeResolver.resolve(UpdateMode.FULL, available(listOf(hop)))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
    }

    @Test
    fun `FULL 链尾漂移 → FULL_APK（链状态与 FULL 档无关）`() {
        val hop = goodHop.copy(toTag = "v0.11.99")
        val plan = UpdateModeResolver.resolve(UpdateMode.FULL, available(listOf(hop)))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
    }

    @Test
    fun `FULL 无整包资产 → UNAVAILABLE 人话原因`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.FULL, available(listOf(goodHop), withFull = false))
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
        assertEquals("通道未发布整包资产", plan.reason)
    }

    // ── AUTO 兜底 / delivery 元数据 / plan 派生量 ──────────────────

    @Test
    fun `AUTO 链与整包全无 → UNAVAILABLE 人话原因`() {
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(emptyList(), withFull = false))
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
        assertEquals("通道暂无可用更新资产", plan.reason)
    }

    @Test
    fun `旧清单无 delivery → 解析为 null 且矩阵不变（前向兼容）`() {
        val result = available(listOf(goodHop), delivery = null)
        assertNull(result.manifest.delivery)
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, result)
        assertEquals(UpdatePlanKind.PATCH_CHAIN, plan.kind)
    }

    @Test
    fun `delivery patch=false 时 PATCH 空链原因如实声明整包交付`() {
        val plan = UpdateModeResolver.resolve(
            UpdateMode.PATCH,
            available(emptyList(), delivery = DeliveryInfo(patch = false, full = true)),
        )
        assertEquals(UpdatePlanKind.UNAVAILABLE, plan.kind)
        assertEquals("通道声明本版为整包交付", plan.reason)
    }

    @Test
    fun `plan sizeBytes 补丁链 = 各跳之和，整包 = download sizeBytes`() {
        val twoHops = listOf(goodHop, goodHop.copy(fromTag = "v0.12.0"))
        val patchPlan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(twoHops))
        assertEquals(goodHop.sizeBytes * 2, patchPlan.sizeBytes)
        val fullPlan = UpdateModeResolver.resolve(UpdateMode.FULL, available(twoHops))
        assertEquals(12345678L, fullPlan.sizeBytes)
    }

    // ── 链四判据归因（N-UPD-005 诊断）──────────────────────────────

    @Test
    fun `chainVerdict —— 四判据按优先级归因`() {
        val ok = available(listOf(goodHop))
        assertEquals(ChainVerdict.USABLE, UpdateModeResolver.evaluateChain(ok))
        assertEquals(
            ChainVerdict.EMPTY,
            UpdateModeResolver.evaluateChain(available(emptyList())),
        )
        assertEquals(
            ChainVerdict.MISSING_DIGEST,
            UpdateModeResolver.evaluateChain(available(listOf(goodHop.copy(baseSha256 = null)))),
        )
        assertEquals(
            ChainVerdict.TAIL_DRIFT,
            UpdateModeResolver.evaluateChain(available(listOf(goodHop.copy(toTag = "v0.11.99")))),
        )
        assertEquals(
            ChainVerdict.BASE_UNAVAILABLE,
            UpdateModeResolver.evaluateChain(ok, baseApkAvailable = false),
        )
    }

    @Test
    fun `plan 携带 chainVerdict 与 chainHops —— AUTO 缺摘要仍归因`() {
        val hop = goodHop.copy(targetSha256 = null)
        val plan = UpdateModeResolver.resolve(UpdateMode.AUTO, available(listOf(hop)))
        assertEquals(UpdatePlanKind.FULL_APK, plan.kind)
        assertEquals(ChainVerdict.MISSING_DIGEST, plan.chainVerdict)
        assertEquals(1, plan.chainHops)
    }

    @Test
    fun `FULL 档也计算 chainVerdict —— 解释 deliveryPatch=true 却走整包`() {
        val usable = UpdateModeResolver.resolve(UpdateMode.FULL, available(listOf(goodHop)))
        assertEquals(ChainVerdict.USABLE, usable.chainVerdict)
        assertEquals(1, usable.chainHops)

        val drifted = UpdateModeResolver.resolve(
            UpdateMode.FULL,
            available(listOf(goodHop.copy(toTag = "v0.11.99"))),
        )
        assertEquals(ChainVerdict.TAIL_DRIFT, drifted.chainVerdict)
        assertEquals(1, drifted.chainHops)
    }

    @Test
    fun `UpdateManager plan 组合检查与裁决（fixture 通道）`() = runTest {
        val raw = javaClass.classLoader!!.getResourceAsStream("channel/version-available-patch.json")!!
            .use { it.readBytes() }.decodeToString()
        val transport = object : HttpTransport {
            override fun get(url: String): String = raw
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {}
        }
        val manager = UpdateManager(
            transport = transport,
            versionJsonUrl = "https://x/version.json",
            cacheDir = File(System.getProperty("java.io.tmpdir"), "resolver-test"),
        )
        val current = com.abyss.tools.core.common.SemVer.parse("0.1.0")!!
        // AUTO：fixture 直达链可用（fromTag=v0.1.0 命中）→ PATCH_CHAIN
        val planned = manager.plan(current, UpdateMode.AUTO, baseApkAvailable = true)
        assertTrue(planned.check is UpdateCheckResult.Available)
        assertEquals(UpdatePlanKind.PATCH_CHAIN, planned.plan!!.kind)
        // PATCH：同链可用；baseApk 不可得 → UNAVAILABLE + 基线人话原因
        val noBase = manager.plan(current, UpdateMode.PATCH, baseApkAvailable = false)
        assertEquals(UpdatePlanKind.UNAVAILABLE, noBase.plan!!.kind)
        assertEquals("无法定位本机安装包基线", noBase.plan!!.reason)
        // FULL：恒整包（fixture 带整包资产）
        val full = manager.plan(current, UpdateMode.FULL, baseApkAvailable = true)
        assertEquals(UpdatePlanKind.FULL_APK, full.plan!!.kind)
    }

    // ── N-UPD-006：窗口外基座的人话归因 ────────────────────────────────

    @Test
    fun `PATCH 档链空且带窗口外归因 → 原因取归因而非笼统的通道暂无补丁`() {
        val base = available(emptyList())
        val noted = base.copy(chainNote = "当前版本不在增量补丁窗口内（版本跨度过大），请使用整包更新")
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, noted)
        assertTrue(plan.isUnavailable)
        assertEquals(noted.chainNote, plan.reason)
        // 无归因时维持既有文案（基线不变）
        assertEquals("通道暂无增量补丁资产", UpdateModeResolver.resolve(UpdateMode.PATCH, base).reason)
    }
}
