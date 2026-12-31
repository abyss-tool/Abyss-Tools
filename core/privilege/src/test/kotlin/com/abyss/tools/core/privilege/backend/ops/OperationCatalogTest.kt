package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · OperationCatalog 静态注册与校验（FR-019；准入规格 §1 测试要求：
 * 操作唯一标识 / 重复注册 / 未知操作 / 未实现操作）。
 */
class OperationCatalogTest {

    // ---- 首条条目：identity-probe 现役迁移（单源引用——防双源漂移）----

    @Test fun identityProbeSpecMirrorsRootOperationConstants() {
        val spec = OperationCatalog.identityProbeSpec()
        assertEquals(RootOperation.IDENTITY_PROBE.operationId, spec.operationId)
        assertEquals(RootOperation.IDENTITY_PROBE.displayName, spec.displayName)
        assertEquals(RootOperation.IDENTITY_PROBE.riskNote, spec.riskNote)
        // 命令面单源：逐条与现役 RootOperation 固定命令一致（三段只读读回）
        assertEquals(
            RootOperation.IDENTITY_PROBE.commands.map { it.command },
            spec.commands.map { it.command },
        )
        assertEquals(
            RootOperation.IDENTITY_PROBE.commands.map { it.purpose },
            spec.commands.map { it.purpose },
        )
    }

    @Test fun identityProbeSpecFieldSemantics() {
        val spec = OperationCatalog.identityProbeSpec()
        assertEquals(ChannelType.ROOT_SU, spec.channelType)
        assertEquals(ArchiveGate.REQUIRED, spec.archiveGate) // OPEN-3 裁决（DL-023）：EXEMPT 废止，Root 轨恒 REQUIRED
        assertEquals(Idempotency.READ_ONLY, spec.idempotency)
        assertTrue(spec.userConfirmationRequired)
        assertTrue(spec.requiredNexusCaps.isEmpty())
        assertTrue(spec.params.specs.isEmpty())
        assertNull(spec.rollback)
        assertEquals(AssertionProtocol.SU_THREE_SEGMENT, spec.assertion.protocol)
        assertEquals(OperationCategory.IDENTITY_DIAGNOSIS, spec.category)
    }

    // ---- 默认目录（P11-B 现役操作全集恰一条——未评审操作不预登记）----

    /** P11-D（F-4 NOTE-4）：nexus-daemon-start 目录化——字段语义与 RootOperation 白名单同源。 */
    @Test fun nexusDaemonStartSpecFieldSemantics() {
        val spec = OperationCatalog.nexusDaemonStartSpec()
        assertEquals("nexus-daemon-start", spec.operationId)
        assertEquals(RootOperation.NEXUS_DAEMON_START.operationId, spec.operationId)
        assertEquals(ChannelType.ROOT_SU, spec.channelType)
        assertEquals(ArchiveGate.REQUIRED, spec.archiveGate) // G-7：Root 轨恒 REQUIRED
        assertEquals(RootOperation.NEXUS_DAEMON_START.minElevation, spec.minElevation) // 单源派生
        assertEquals(com.abyss.tools.core.privilege.backend.PrivilegeElevation.ROOT_UID, spec.minElevation)
        assertEquals(Idempotency.NON_IDEMPOTENT_WRITE, spec.idempotency)
        assertTrue(spec.userConfirmationRequired)
        assertEquals(OperationCategory.DAEMON_LIFECYCLE, spec.category)
        assertEquals(listOf("apkPath", "mainClass", "niceName"), spec.params.specs.map { it.name })
        assertEquals(RootOperation.NEXUS_DAEMON_START.commands.map { it.command }, spec.commands.map { it.command })
        assertNull(spec.rollback)
    }

    /** 目录 ROOT_SU 条目 ≡ 引擎 RootOperation 白名单（单源纪律——StaticMatrixConsistencyTest 另证文档侧）。 */
    @Test fun rootSuCatalogEntriesMirrorEngineWhitelist() {
        val catalog = OperationCatalog.createDefault()
        val rootSuOps = catalog.all().filter { it.channelType == ChannelType.ROOT_SU }.map { it.operationId }.toSet()
        assertEquals(RootOperation.entries.map { it.operationId }.toSet(), rootSuOps)
    }

    @Test fun defaultCatalogHasExactlyIdentityProbe() {
        val catalog = OperationCatalog.createDefault()
        assertEquals(2, catalog.size)
        assertNotNull(catalog.find("identity-probe"))
        assertEquals(listOf("identity-probe", "nexus-daemon-start"), catalog.all().map { it.operationId })
    }

    // ---- 注册纪律 ----

    @Test fun duplicateRegistrationRejected() {
        val catalog = OperationCatalog.createDefault()
        assertFalse(catalog.register(OperationCatalog.identityProbeSpec()))
        assertEquals(2, catalog.size) // 不被覆盖——语义单后端性
    }

    @Test fun unknownOperationIsNullAndRequireThrows() {
        val catalog = OperationCatalog.createDefault()
        assertNull(catalog.find("not-registered-op"))
        val ex = assertThrows(IllegalArgumentException::class.java) {
            catalog.require("not-registered-op")
        }
        assertTrue(ex.message!!.contains("未知操作"))
    }

    @Test fun registerValidNewOperation() {
        val catalog = OperationCatalog.createDefault()
        val ok = catalog.register(
            BackendOperationSpec(
                operationId = "id-readback",
                displayName = "Shell 身份断言（只读）",
                riskNote = "经 shell 通道执行 id 只读读回，验证通道身份。",
                category = OperationCategory.IDENTITY_DIAGNOSIS,
                channelType = ChannelType.SHELL,
                minElevation = com.abyss.tools.core.privilege.backend.PrivilegeElevation.NORMAL_APP,
                requiredNexusCaps = emptySet(),
                archiveGate = ArchiveGate.REQUIRED,
                idempotency = Idempotency.READ_ONLY,
                commands = listOf(BackendOperationSpec.FixedCommand("id", "读回 shell 身份")),
                assertion = AssertionSpec(
                    protocol = AssertionProtocol.SHELL_ID_READBACK,
                    requiredElevation = com.abyss.tools.core.privilege.backend.PrivilegeElevation.ADB_SHELL,
                ),
                verify = VerifySpec(VerifySpec.VerifyKind.IDENTITY_READBACK, "uid 读回"),
            ),
        )
        assertTrue(ok)
        assertEquals(3, catalog.size)
        assertNotNull(catalog.find("id-readback"))
    }

    @Test fun invalidSpecCannotRegister() {
        val catalog = OperationCatalog.createDefault()
        assertThrows(IllegalArgumentException::class.java) {
            catalog.register(
                OperationCatalog.identityProbeSpec().copy(displayName = ""),
            )
        }
        assertEquals(2, catalog.size) // 坏 spec 进不了目录
    }
}
