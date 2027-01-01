package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessPlaceholderBackend
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.ops.BackendOperationSpec
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend
import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * P11 原路线图顺延项 ④（矩阵文档终版）· **矩阵事实源同源测试**。
 *
 * `docs/implementation/P11/P11_后端能力矩阵正式版.md` 的生成区由
 * `tools/gen_backend_matrix.py` 从本夹具渲染——夹具 ↔ 运行时（目录 + 后端注册元数据）
 * 由本测试钉死，文档生成区 ↔ 夹具由生成器 `--check` 钉死。三段链路（运行时 ↔ 夹具 ↔ 文档）
 * 任一漂移都有确定的红灯位置，不再靠手工同步。
 *
 * 再生成（目录 / 后端元数据变更后）：
 * ```
 * ABYSS_WRITE_MATRIX_FIXTURE=1 ./gradlew :core:privilege:test --tests '*BackendMatrixSourceOfTruthTest*'
 * python3 tools/gen_backend_matrix.py   # 重写文档生成区
 * ```
 * （本地两步提交；CI 不设环境变量——始终走比对路径。）
 */
class BackendMatrixSourceOfTruthTest {

    @Serializable
    private data class BackendRow(
        val id: String,
        val version: String,
        val track: String,
        val displayName: String,
        val verificationStatus: String,
    )

    @Serializable
    private data class CommandRow(val template: String, val purpose: String)

    @Serializable
    private data class OperationRow(
        val operationId: String,
        val displayName: String,
        val category: String,
        val channelType: String,
        val minElevation: String,
        val archiveGate: String,
        val idempotency: String,
        val userConfirmationRequired: Boolean,
        /** 参数声明形态（name=Kind；零参数为空列表）。 */
        val params: List<String>,
        val commands: List<CommandRow>,
        val assertionProtocol: String,
        val assertionRequiredElevation: String,
    )

    @Serializable
    private data class MatrixSource(
        val fixtureVersion: Int,
        /** 与 AbyssApplication 生产装配同序：研究轨四件在前，其余按注册序。 */
        val backends: List<BackendRow>,
        val operations: List<OperationRow>,
    )

    @Test
    fun `fixture mirrors runtime catalog and backend registration`() {
        val runtime = runtimeSource()
        if (System.getenv("ABYSS_WRITE_MATRIX_FIXTURE") == "1") {
            File("src/test/resources/$FIXTURE_NAME").writeText(json.encodeToString(runtime) + "\n")
            return // 再生成路径：写回后由 git diff 人工核对，本轮不比对
        }
        val fixture = Json.decodeFromString<MatrixSource>(javaClass.getResourceAsStream("/$FIXTURE_NAME")!!.readBytes().decodeToString())
        assertEquals(
            "后端注册序与元数据须与夹具一致（目录 / 后端变更后须再生成：ABYSS_WRITE_MATRIX_FIXTURE=1 跑本测试 + gen_backend_matrix.py）",
            runtime.backends,
            fixture.backends,
        )
        assertEquals(
            "目录操作须与夹具一致（扩表后须再生成，同上）",
            runtime.operations,
            fixture.operations,
        )
    }

    private fun runtimeSource(): MatrixSource = MatrixSource(
        fixtureVersion = FIXTURE_VERSION,
        backends = backendMetadataInRegistrationOrder().map { m ->
            BackendRow(
                id = m.id, version = m.version, track = m.track.name,
                displayName = m.displayName, verificationStatus = m.verificationStatus.name,
            )
        },
        operations = OperationCatalog.createDefault().all().map { s -> s.toRow() },
    )

    /** 生产注册序（AbyssApplication）：研究轨四件 → root-su → 四视图 → adb 占位。 */
    private fun backendMetadataInRegistrationOrder(): List<BackendMetadata> = listOf(
        RESEARCH_BACKENDS[0].metadata(), RESEARCH_BACKENDS[1].metadata(), RESEARCH_BACKENDS[2].metadata(), RESEARCH_BACKENDS[3].metadata(),
        RootSuBackend.METADATA,
        ShellProviderBackend.METADATA,
        DhizukuBackend.METADATA,
        DeviceAdminBackend.METADATA,
        NexusDaemonBackend.METADATA,
        AdbWirelessPlaceholderBackend.METADATA,
    )

    private fun BackendOperationSpec.toRow() = OperationRow(
        operationId = operationId,
        displayName = displayName,
        category = category.name,
        channelType = channelType.name,
        minElevation = minElevation.name,
        archiveGate = archiveGate.name,
        idempotency = idempotency.name,
        userConfirmationRequired = userConfirmationRequired,
        params = params.specs.map { "${it.name}=${it::class.simpleName}" },
        commands = commands.map { CommandRow(it.command, it.purpose) },
        assertionProtocol = assertion.protocol.name,
        assertionRequiredElevation = assertion.requiredElevation.name,
    )

    private companion object {
        const val FIXTURE_NAME = "backend-matrix-source.json"
        const val FIXTURE_VERSION = 1

        private val json = Json { prettyPrint = true; ignoreUnknownKeys = false }
    }
}
