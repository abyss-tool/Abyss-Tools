package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurCardFile
import com.abyss.tools.core.anur.AnurCardFiles
import com.abyss.tools.core.anur.AnurInstallResult
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 外部打开请求：anur:// 深链 / .anurcard 卡带的解析、对照装机记录的裁决与投递认领。 */
class AnurOpenRequestsTest {

    private val tmp: File = Files.createTempDirectory("anur-open").toFile()

    @After
    fun tearDown() {
        AnurRuntimeHub.clearOpen()
        AnurRuntimeHub.claimInstall()
        tmp.deleteRecursively()
    }

    private val request = AnurOpenRequest(
        moduleId = AnurFeaturePkg.ID,
        faceId = "main",
        params = emptyMap(),
        versionLock = null,
        cardName = null,
        note = null,
        source = AnurOpenSource.DEEP_LINK,
    )

    private fun described(rig: AnurRepositoryTestRig): Pair<com.abyss.tools.core.anur.AnurModuleRecord, com.abyss.tools.core.anur.AnurManifest>? {
        val result = rig.repository.install(
            AnurFeaturePkg.build(
                AnurFeaturePkg.manifest(params = AnurFeaturePkg.PARAMS),
                mapOf("main.js" to AnurFeaturePkg.PARAM_MAIN_JS.toByteArray()),
            ),
        )
        check(result is AnurInstallResult.Installed) { "夹具应当能装上：$result" }
        return rig.repository.describe(AnurFeaturePkg.ID)
    }

    private class AnurRepositoryTestRig(temp: File) {
        val bus = com.abyss.tools.core.anur.AnurBus()
        val executor = object : com.abyss.tools.core.anur.AnurCapabilityExecutor {
            override val availability = com.abyss.tools.core.anur.AnurAvailability(shizuku = true, sdkInt = 34)

            override suspend fun shell(
                command: String,
                provider: com.abyss.tools.core.anur.AnurProvider,
                ctx: com.abyss.tools.core.anur.AnurCallContext,
            ): com.abyss.tools.core.anur.AnurExecResult = com.abyss.tools.core.anur.AnurExecResult(ok = true)

            override suspend fun host(
                spec: com.abyss.tools.core.anur.AnurCapabilitySpec,
                args: Map<String, String>,
                ctx: com.abyss.tools.core.anur.AnurCallContext,
            ): com.abyss.tools.core.anur.AnurExecResult = com.abyss.tools.core.anur.AnurExecResult(ok = true)
        }
        val gateway = com.abyss.tools.core.anur.AnurCapabilityGateway(
            executor = executor,
            consent = com.abyss.tools.core.anur.AnurL2Consent.DENY_ALL,
            reverts = com.abyss.tools.core.anur.AnurRevertBook { 0L },
            audit = com.abyss.tools.core.anur.AnurAuditLog(),
            selfPackageName = "com.abyss.tools",
        )
        val repository = AnurModuleRepository(
            store = com.abyss.tools.core.anur.AnurModuleStore(File(temp, "modules")) { 0L },
            gateway = gateway,
            executor = executor,
            reverts = com.abyss.tools.core.anur.AnurRevertBook { 0L },
            crashGuard = com.abyss.tools.core.anur.AnurCrashGuard { 0L },
            bus = bus,
        )
    }

    @Test
    fun `深链解析为打开请求`() {
        val parsed = AnurOpenRequests.fromLink("anur://s?m=${AnurFeaturePkg.ID}&p=level:2,mode:性能&f=main")
        assertTrue(parsed is AnurOpenParse.Ok)
        val open = (parsed as AnurOpenParse.Ok).request
        assertEquals(AnurFeaturePkg.ID, open.moduleId)
        assertEquals("main", open.faceId)
        assertEquals(mapOf("level" to "2", "mode" to "性能"), open.params)
        assertEquals(AnurOpenSource.DEEP_LINK, open.source)
        assertNull(open.versionLock)
        assertNull(open.cardName)
    }

    @Test
    fun `坏链接与坏卡带给人话原因`() {
        assertTrue((AnurOpenRequests.fromLink("https://example.com") as AnurOpenParse.Bad).reason.contains("anur://"))
        assertTrue(AnurOpenRequests.fromLink("anur://s") is AnurOpenParse.Bad)
        assertTrue(AnurOpenRequests.fromLink("anur://s?m=..bad..") is AnurOpenParse.Bad)
        assertTrue(AnurOpenRequests.fromCard("{") is AnurOpenParse.Bad)
        assertTrue(AnurOpenRequests.fromCard("""{"spec":2,"module":"a.b"}""") is AnurOpenParse.Bad)
        assertTrue("卡带文件超限在解析前就拒掉", AnurOpenRequests.fromCard("x".repeat(AnurOpenRequests.MAX_CARD_BYTES + 1)) is AnurOpenParse.Bad)
    }

    @Test
    fun `卡带解析带版本锁与显示名`() {
        val card = AnurCardFile(
            module = AnurFeaturePkg.ID,
            version = "1.0.0",
            name = "演示卡带",
            face = "main",
            params = mapOf("level" to "2"),
            note = "给同事",
        )
        val parsed = AnurOpenRequests.fromCard(AnurCardFiles.encode(card))
        assertTrue(parsed is AnurOpenParse.Ok)
        val open = (parsed as AnurOpenParse.Ok).request
        assertEquals(AnurFeaturePkg.ID, open.moduleId)
        assertEquals("1.0.0", open.versionLock)
        assertEquals("演示卡带", open.cardName)
        assertEquals("给同事", open.note)
        assertEquals(mapOf("level" to "2"), open.params)
        assertEquals(AnurOpenSource.CARD_FILE, open.source)
    }

    @Test
    fun `裁决：未安装、停用、版本不符、入口不存在`() {
        val rig = AnurRepositoryTestRig(tmp)
        val missing = AnurOpenRequests.resolve(request, described = null)
        assertTrue(missing is AnurOpenResolution.Missing)
        assertTrue(missing.userMessage().contains(AnurFeaturePkg.ID))

        val pair = described(rig)
        assertNotNull(pair)
        assertTrue(AnurOpenRequests.resolve(request, pair) is AnurOpenResolution.Ready)

        val wrongFace = AnurOpenRequests.resolve(request.copy(faceId = "ghost"), pair)
        assertTrue(wrongFace is AnurOpenResolution.NoFace)
        assertTrue(wrongFace.userMessage().contains("ghost"))

        val old = AnurOpenRequests.resolve(request.copy(versionLock = "0.9.0"), pair)
        assertTrue(old is AnurOpenResolution.VersionMismatch)
        assertTrue(old.userMessage().contains("0.9.0"))
        assertTrue(old.userMessage().contains("1.0.0"))
        assertEquals(
            "版本锁只比语义化版本，构建元数据不算",
            AnurOpenResolution.Ready::class,
            AnurOpenRequests.resolve(request.copy(versionLock = "1.0.0+build.7"), pair)::class,
        )

        // 停用后要重新读一次装机记录：裁决吃的是调用方给的快照，不是仓库的实时状态
        rig.repository.enable(AnurFeaturePkg.ID, false)
        val disabled = AnurOpenRequests.resolve(request, described(rig))
        assertTrue(disabled is AnurOpenResolution.Disabled)
        assertTrue(disabled.userMessage().contains("已停用"))
    }

    @Test
    fun `裁决通过时参数按清单清洗，入口省略取会话入口`() {
        val rig = AnurRepositoryTestRig(tmp)
        val pair = described(rig)
        val resolution = AnurOpenRequests.resolve(
            request.copy(
                faceId = null,
                params = mapOf("level" to "9", "mode" to "性能", "nope" to "x"),
            ),
            pair,
        )
        assertTrue(resolution is AnurOpenResolution.Ready)
        resolution as AnurOpenResolution.Ready
        assertEquals("main", resolution.faceId)
        assertEquals(mapOf("mode" to "性能"), resolution.params)
    }

    @Test
    fun `待打开请求的投递与认领`() {
        AnurRuntimeHub.clearOpen()
        assertNull(AnurRuntimeHub.claimOpen(AnurFeaturePkg.ID))
        AnurRuntimeHub.requestOpen(request)
        assertEquals(request, AnurRuntimeHub.pendingOpen.value)
        assertNull("别的模块认不走", AnurRuntimeHub.claimOpen("com.example.other"))
        assertEquals(request, AnurRuntimeHub.pendingOpen.value)
        assertEquals(request, AnurRuntimeHub.claimOpen(AnurFeaturePkg.ID))
        assertNull("认走即清空，同一请求只开一次", AnurRuntimeHub.pendingOpen.value)
        assertNull(AnurRuntimeHub.claimOpen(AnurFeaturePkg.ID))
        AnurRuntimeHub.requestOpen(request)
        AnurRuntimeHub.clearOpen()
        assertNull(AnurRuntimeHub.pendingOpen.value)
    }

    private fun installRequest(capabilities: List<String> = listOf("ui.toast", "ui.haptic")): AnurInstallRequest =
        (AnurOpenRequests.fromPackage(AnurFeaturePkg.build(AnurFeaturePkg.manifest(capabilities = capabilities))) as AnurInstallParse.Ok).request

    @Test
    fun `模块包解析出确认页要显示的清单摘要`() {
        val install = installRequest(capabilities = listOf("ui.toast", "settings.global.write"))
        assertEquals(AnurFeaturePkg.ID, install.moduleId)
        assertEquals("演示模块", install.name)
        assertEquals("1.0.0", install.version)
        assertEquals("测试作者", install.author)
        assertEquals(listOf("ui.toast", "settings.global.write"), install.capabilities)
        assertTrue("包字节原样带走，交给安装流程验签", install.bytes.size > 0)
    }

    @Test
    fun `坏包与超限的包给人话原因`() {
        val garbage = AnurOpenRequests.fromPackage("not a zip".toByteArray()) as AnurInstallParse.Bad
        assertTrue(garbage.reason, garbage.reason.contains("不是有效的 anurjs 模块包"))
        val tooBig = (com.abyss.tools.core.anur.AnurSpec.MAX_PACKAGE_BYTES + 1).toInt()
        val huge = AnurOpenRequests.fromPackage(ByteArray(tooBig)) as AnurInstallParse.Bad
        assertEquals("模块包超过 8 MiB 上限", huge.reason)
    }

    @Test
    fun `待安装请求的投递与一次性认领`() {
        val install = installRequest()
        AnurRuntimeHub.claimInstall()
        assertNull(AnurRuntimeHub.pendingInstall.value)
        AnurRuntimeHub.requestInstall(install)
        assertSame(install, AnurRuntimeHub.pendingInstall.value)
        assertSame(install, AnurRuntimeHub.claimInstall())
        assertNull("认走即清空，同一个包只装一次", AnurRuntimeHub.claimInstall())
    }

    @Test
    fun `通知令牌只认签给该模块、未过期、没核销过的那枚`() {
        val first = AnurRuntimeHub.issueNotificationToken(AnurFeaturePkg.ID, now = 1_000)
        assertEquals("128 位随机数，十六进制 32 位", 32, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
        assertFalse("别的模块核销不了", AnurRuntimeHub.consumeNotificationToken(first, "com.example.other", now = 1_000))
        assertFalse("核销尝试过一次就作废", AnurRuntimeHub.consumeNotificationToken(first, AnurFeaturePkg.ID, now = 1_000))

        val expiring = AnurRuntimeHub.issueNotificationToken(AnurFeaturePkg.ID, now = 2_000)
        assertFalse("没带令牌", AnurRuntimeHub.consumeNotificationToken(null, AnurFeaturePkg.ID, now = 2_000))
        assertFalse("乱写的令牌", AnurRuntimeHub.consumeNotificationToken("deadbeef", AnurFeaturePkg.ID, now = 2_000))
        assertFalse("过期不认", AnurRuntimeHub.consumeNotificationToken(expiring, AnurFeaturePkg.ID, now = 2_000 + AnurRuntimeHub.NOTIFICATION_TOKEN_TTL_MS))

        val live = AnurRuntimeHub.issueNotificationToken(AnurFeaturePkg.ID, now = 3_000)
        assertNotEquals("同一模块两枚令牌互不相同", live, AnurRuntimeHub.issueNotificationToken(AnurFeaturePkg.ID, now = 3_000))
        assertTrue(AnurRuntimeHub.consumeNotificationToken(live, AnurFeaturePkg.ID, now = 3_000))
        assertFalse("一次性：核销过的不能再用来免确认", AnurRuntimeHub.consumeNotificationToken(live, AnurFeaturePkg.ID, now = 3_000))
    }
}
