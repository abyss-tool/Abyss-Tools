package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · BackendOperationSpec 构造期校验（FR-019：目录数据模型的数据校验机制）。
 * 敌意 / 缺项 / 越权组合必须构造即拒——坏 spec 进不了目录（fail-closed）。
 */
class BackendOperationSpecTest {

    /** 最小合法 spec（矩阵基线——缺项矩阵的对照原点）。 */
    private fun spec(
        operationId: String = "probe-x",
        displayName: String = "测试操作",
        riskNote: String = "只读测试",
        channelType: ChannelType = ChannelType.ROOT_SU,
        minElevation: PrivilegeElevation = PrivilegeElevation.NORMAL_APP,
        archiveGate: ArchiveGate = ArchiveGate.REQUIRED,
        idempotency: Idempotency = Idempotency.READ_ONLY,
        userConfirmationRequired: Boolean = true,
        commands: List<BackendOperationSpec.FixedCommand> = listOf(
            BackendOperationSpec.FixedCommand("id", "读回身份"),
        ),
        rollback: RollbackSpec? = null,
        assertion: AssertionSpec = AssertionSpec(
            protocol = AssertionProtocol.SU_THREE_SEGMENT,
            requiredElevation = PrivilegeElevation.ROOT_UID,
        ),
    ) = BackendOperationSpec(
        operationId = operationId,
        displayName = displayName,
        riskNote = riskNote,
        category = OperationCategory.IDENTITY_DIAGNOSIS,
        channelType = channelType,
        minElevation = minElevation,
        requiredNexusCaps = emptySet(),
        archiveGate = archiveGate,
        idempotency = idempotency,
        userConfirmationRequired = userConfirmationRequired,
        params = OperationParamsSchema.EMPTY,
        commands = commands,
        assertion = assertion,
        verify = VerifySpec(VerifySpec.VerifyKind.IDENTITY_READBACK, "读回验证"),
        rollback = rollback,
    )

    // ---- 稳定操作标识（目录键形态）----

    @Test fun kebabCaseIdAccepted() {
        assertEquals("probe-x", spec(operationId = "probe-x").operationId)
        assertEquals("appops-set", spec(operationId = "appops-set").operationId)
    }

    @Test fun badOperationIdRejected() {
        for (bad in listOf("ProbeX", "probe_x", "probe-", "-probe", "", "probe x", "PROBE", "probe.x")) {
            assertThrows(IllegalArgumentException::class.java) { spec(operationId = bad) }
        }
    }

    // ---- 名称 / 说明 / 风险缺项 ----

    @Test fun blankDisplayNameRejected() {
        assertThrows(IllegalArgumentException::class.java) { spec(displayName = " ") }
    }

    @Test fun blankRiskNoteRejected() {
        assertThrows(IllegalArgumentException::class.java) { spec(riskNote = "") }
    }

    // ---- 身份轴与进程轴正交（策略类通道恒 NORMAL_APP）----

    @Test fun policyChannelMustStayNormalApp() {
        for (channel in listOf(ChannelType.DPM, ChannelType.POLICY)) {
            assertThrows(IllegalArgumentException::class.java) {
                spec(channelType = channel, minElevation = PrivilegeElevation.ROOT_UID)
            }
            // NORMAL_APP 合法
            spec(channelType = channel, minElevation = PrivilegeElevation.NORMAL_APP)
        }
    }

    // ---- OPEN-3 裁决（DL-023）：G-7 构造期不变式——EXEMPT 废止、Root 轨恒 REQUIRED ----

    @Test fun rootTrackCannotOptOutOfArchiveGate() {
        // ROOT_SU / SHELL / NEXUS 通道操作不得为 N_A（G-7：Root 轨 L1 资格门不设例外）
        for (channel in listOf(ChannelType.ROOT_SU, ChannelType.SHELL, ChannelType.NEXUS)) {
            val e = assertThrows(IllegalArgumentException::class.java) {
                spec(channelType = channel, archiveGate = ArchiveGate.N_A)
            }
            assertTrue("须点名 DL-023/G-7：${e.message}", e.message!!.contains("G-7"))
        }
    }

    @Test fun policyChannelMayBeNotApplicable() {
        // N_A 仅限策略类通道（两轴正交）
        spec(channelType = ChannelType.POLICY, minElevation = PrivilegeElevation.NORMAL_APP, archiveGate = ArchiveGate.N_A)
        spec(channelType = ChannelType.DPM, minElevation = PrivilegeElevation.NORMAL_APP, archiveGate = ArchiveGate.N_A)
    }

    @Test fun exemptIsNotAConstructibleGateValue() {
        // 类型系统层面 EXEMPT 不存在（P11-B 的 EXEMPT 登记随 OPEN-3 裁决移除）
        assertThrows(IllegalArgumentException::class.java) { ArchiveGate.valueOf("EXEMPT") }
        assertEquals(listOf("REQUIRED", "N_A"), ArchiveGate.entries.map { it.name })
    }

    // ---- 副作用属性与确认门（红线 14 前置：非幂等写必须过确认）----

    @Test fun nonIdempotentWriteRequiresConfirmation() {
        assertThrows(IllegalArgumentException::class.java) {
            spec(idempotency = Idempotency.NON_IDEMPOTENT_WRITE, userConfirmationRequired = false)
        }
    }

    @Test fun idempotentWriteWithConfirmationAccepted() {
        spec(
            idempotency = Idempotency.IDEMPOTENT_WRITE,
            userConfirmationRequired = true,
            archiveGate = ArchiveGate.REQUIRED,
        )
    }

    @Test fun readOnlyRejectsRollback() {
        assertThrows(IllegalArgumentException::class.java) {
            spec(idempotency = Idempotency.READ_ONLY, rollback = RollbackSpec("不应存在的回滚"))
        }
    }

    @Test fun nonReadOnlyCannotSkipConfirmation() {
        assertThrows(IllegalArgumentException::class.java) {
            spec(idempotency = Idempotency.IDEMPOTENT_WRITE, userConfirmationRequired = false)
        }
    }

    // ---- 固定命令模板（零运行时拼串的构造期面——敌意命令矩阵）----

    @Test fun emptyCommandsRejected() {
        assertThrows(IllegalArgumentException::class.java) { spec(commands = emptyList()) }
    }

    @Test fun duplicateCommandsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            spec(
                commands = listOf(
                    BackendOperationSpec.FixedCommand("id", "一"),
                    BackendOperationSpec.FixedCommand("id", "二"),
                ),
            )
        }
    }

    @Test fun blankPurposeRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            spec(commands = listOf(BackendOperationSpec.FixedCommand("id", " ")))
        }
    }

    @Test fun hostileCommandTemplatesRejected() {
        val hostile = listOf(
            "id;rm -rf /", "id && whoami", "id | sh", "`id`", "\$(id)", "id\${X}",
            "id > /data/x", "id < x", "id\"x", "id'x", "id\nwhoami", " id", "id; ",
            "id &", "id\u0000", "id\u001b", "id #注释", "id\\x", "su -c id",
        )
        for (cmd in hostile) {
            assertThrows(IllegalArgumentException::class.java) {
                spec(commands = listOf(BackendOperationSpec.FixedCommand(cmd, "敌意样本")))
            }
        }
    }

    @Test fun legitimateFixedCommandsAccepted() {
        // 既有命令工厂产物形态（设备探测 / 身份断言 / getprop 白名单）
        for (cmd in listOf(
            "id", "id -Z", "grep CapEff /proc/self/status", "getprop", "getenforce",
            "uname -r", "which su", "cat /proc/cpuinfo", "settings get secure icon_blacklist",
        )) {
            spec(commands = listOf(BackendOperationSpec.FixedCommand(cmd, "合法固定命令")))
        }
    }

    // ---- 断言协议一致性 ----

    @Test fun suAssertionMustRequireRootTier() {
        assertThrows(IllegalArgumentException::class.java) {
            spec(
                assertion = AssertionSpec(
                    protocol = AssertionProtocol.SU_THREE_SEGMENT,
                    requiredElevation = PrivilegeElevation.NORMAL_APP,
                ),
            )
        }
    }

    @Test fun shellAssertionAtShellTierAccepted() {
        spec(
            assertion = AssertionSpec(
                protocol = AssertionProtocol.SHELL_ID_READBACK,
                requiredElevation = PrivilegeElevation.ADB_SHELL,
            ),
        )
    }

    // ---- grant 轴能力位声明（合法集合可携带）----

    @Test fun nexusCapsCarried() {
        val s = spec().copy(requiredNexusCaps = setOf(NexusCapability.REMOTE_BINDER))
        assertEquals(setOf(NexusCapability.REMOTE_BINDER), s.requiredNexusCaps)
    }

    @Test fun categoryIsCarriedAndNotPrivilegeRelevant() {
        val s = spec()
        assertEquals(OperationCategory.IDENTITY_DIAGNOSIS, s.category)
        assertTrue(s.userConfirmationRequired)
    }
}
