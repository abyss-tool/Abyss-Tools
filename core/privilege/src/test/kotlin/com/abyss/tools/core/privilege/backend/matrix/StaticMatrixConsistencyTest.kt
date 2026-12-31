package com.abyss.tools.core.privilege.backend.matrix

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessPlaceholderBackend
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · 矩阵双源一致（验收硬条件——架构规格 §7.4）：运行时
 * [BackendCapabilityMatrix.evaluate] 与静态文档《P11_后端能力矩阵正式版.md》
 * §2 / §3.1 的 identity-probe 行逐后端一致。
 *
 * fail-closed：文档缺失 / 行缺失 / 标记漂移都红（双源从此可审计）。
 */
class StaticMatrixConsistencyTest {

    /** 仓库根定位（测试工作目录 = 模块目录 → 向上找 settings.gradle.kts）。 */
    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile ?: return@repeat
        }
        error("未找到仓库根（settings.gradle.kts）——双源一致性测试必须读到静态矩阵文档")
    }

    private fun matrixDoc(): String {
        val f = File(repoRoot(), "docs/implementation/P11/P11_后端能力矩阵正式版.md")
        assertTrue("静态矩阵文档缺失：${f.path}", f.isFile)
        return f.readText()
    }

    /** §2 后端 × 轴总览表头：六个后端 id 必须全部在列。 */
    @Test fun staticDocListsAllSixBackends() {
        val doc = matrixDoc()
        for (id in listOf("root-su", "shizuku-shell", "dhizuku", "device-admin", "nexus-daemon", "adb-wireless-local")) {
            assertTrue("静态矩阵 §2 缺后端列：$id", doc.contains(id))
        }
    }

    /** §3.1 identity-probe 行标记 ↔ 运行时判定逐后端一致（P11-B 现役唯一目录操作）。 */
    @Test fun identityProbeRowAgreesWithRuntimeMatrix() {
        val doc = matrixDoc()
        val row = doc.lineSequence().firstOrNull { it.contains("`identity-probe`") }
            ?: error("静态矩阵 §3.1 缺 identity-probe 行——双源漂移")
        assertTrue("identity-probe 行须标注 EXEMPT（死锁① 只读诊断豁免）", row.contains("EXEMPT"))

        val catalog = OperationCatalog.createDefault()
        val op = catalog.require("identity-probe")
        val registry = AdapterRegistryQuery { true }

        // 六后端逐一：运行时六轴判定 ↔ 文档标记
        data class Expectation(val backend: com.abyss.tools.core.privilege.backend.PrivilegeBackend, val mark: String, val declared: Set<String>)

        val shellAccess = object : ShellProviderBackend.ShellChannelAccess {
            override fun snapshot() = ShellProviderBackend.ShellChannelSnapshot(true, true, true, 2000)
            override suspend fun execAssertion(command: String, timeoutMs: Long) =
                Result.success(com.abyss.tools.core.privilege.backend.ops.ChannelOutcome(0, "uid=2000(shell)", "", false, false))
        }
        val dhizukuChannel = object : DhizukuBackend.DhizukuPolicyChannel {
            override fun snapshot() = DhizukuBackend.DhizukuChannelSnapshot(true, true, true, true)
        }
        val devAdminChannel = object : DeviceAdminBackend.DeviceAdminPolicyChannel {
            override fun snapshot() = DeviceAdminBackend.DeviceAdminSnapshot(true, false, false)
        }
        val daemonAccess = object : NexusDaemonBackend.NexusDaemonChannelAccess {
            override fun snapshot() = NexusDaemonBackend.NexusDaemonSnapshot(true, true, true, 2000, "Ready")
        }
        // root-su 用测试假身份注入（真实 RootSuBackend 依赖通道——矩阵只读元数据与 status）
        val rootSu = object : com.abyss.tools.core.privilege.backend.PrivilegeBackend {
            override fun metadata() = RootSuBackend.METADATA
            override fun checkCompatibility(profile: com.abyss.tools.core.device.model.DeviceProfile, verdict: com.abyss.tools.core.device.compat.CompatVerdict) = true
            override fun requiredCapabilities(): Set<com.abyss.tools.core.privilege.NexusCapability> = emptySet()
            override fun status() = BackendStatus.AVAILABLE
            override suspend fun requestAuthorization() = Result.success(com.abyss.tools.core.privilege.backend.AuthorizationHandle(0L))
            override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.ROOT_UID)
            override suspend fun revokeAuthorization() = Result.success(Unit)
            override suspend fun closeSession() = Result.success(Unit)
        }

        val expectations = listOf(
            Expectation(rootSu, "✅", setOf("identity-probe")),
            Expectation(ShellProviderBackend(shellAccess), "🔶", emptySet()),
            Expectation(DhizukuBackend(dhizukuChannel), "⛔", emptySet()),
            Expectation(DeviceAdminBackend(devAdminChannel), "⛔", emptySet()),
            Expectation(NexusDaemonBackend(daemonAccess), "🔶", emptySet()),
            Expectation(AdbWirelessPlaceholderBackend, "📝", emptySet()),
        )

        for (e in expectations) {
            val id = e.backend.metadata().id
            val input = BackendCapabilityMatrix.MatrixInput(
                assertedElevation = if (id == "root-su") PrivilegeElevation.ROOT_UID else null,
                availableCapabilities = emptySet(),
                declaredOperations = e.declared,
                backendInFlight = false,
                budgetExceeded = false,
                deviceProfile = null, // identity-probe EXEMPT：档案轴跳过来源要求
                compatVerdicts = emptyList(),
                compatRecords = emptyList(),
                registry = registry,
            )
            val verdict = BackendCapabilityMatrix.evaluate(e.backend, op, input)
            // 文档行该后端列含对应标记（✅ / 🔶 / ⛔ / 📝）
            val backendOrder = listOf("root-su", "shizuku-shell", "dhizuku", "device-admin", "nexus-daemon", "adb-wireless-local")
            val cellIndex = backendOrder.indexOf(id)
            val cells = row.split("|").map { it.trim() }
            // 行结构（split 首元为空前缀）：| '' | op | minElevation/通道 | root-su | shizuku | dhizuku | devadmin | nexus | 验证 |
            val cell = cells.getOrNull(cellIndex + 3) ?: error("identity-probe 行列不足：$id")
            assertTrue("静态矩阵 $id 列标记漂移：期望含 ${e.mark}，实际「$cell」", cell.contains(e.mark))

            // 运行时一致性：root-su（声明 + 已断言）可执行；其余通道不匹配 / 占位不可执行
            when (id) {
                "root-su" -> assertEquals(BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE, verdict.state)
                else -> assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, verdict.state)
            }
        }
    }

    /** 目录登记面 ⊆ 静态矩阵：代码里注册的每个操作必须在文档矩阵出现（隐藏操作即红）。 */
    @Test fun catalogOperationsAllAppearInStaticDoc() {
        val doc = matrixDoc()
        val catalog = OperationCatalog.createDefault()
        for (spec in catalog.all()) {
            assertTrue("目录操作未出现在静态矩阵：${spec.operationId}", doc.contains("`${spec.operationId}`"))
        }
    }
}
