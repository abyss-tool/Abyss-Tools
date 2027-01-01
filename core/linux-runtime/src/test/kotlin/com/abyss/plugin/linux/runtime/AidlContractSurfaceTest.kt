package com.abyss.plugin.linux.runtime

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * U10 · AIDL 契约面钉死测试（N-ENG-012 补测试批次）。
 *
 * 守卫对象：本模块三个契约包的 **接口方法集与 Parcelable 声明集**。
 * 契约纪律（各 .aidl 头注释）：新增方法保持 v1 兼容；删除 / 改语义必须新开
 * v2 契约 —— 本测试让任何「悄悄动契约」的改动立即红灯，逼改动显式过评审
 * （与 tools/nexus_aidl_gate.py 的「唯一落点」守卫互补：门禁管位置，本测
 * 管形状）。
 *
 * 实现说明：直接读 src/main/aidl 源文件断言方法名集（Gradle 单测工作目录
 * = 模块目录，与既有通道夹具校验「读源断言」同构）；不构造 Stub 类（Binder
 * 生成类在纯 JVM 不可实例化）。
 */
class AidlContractSurfaceTest {

    private fun aidlDir(pkg: String) = File("src/main/aidl/$pkg")

    /** 从 interface .aidl 文本提取方法名集（形如 `Ret name(...);` 的行）。 */
    private fun methodsOf(pkg: String, fileName: String): Set<String> {
        val text = File(aidlDir(pkg), fileName).readText()
        val method = Regex("""^\s*[\w.<>\[\] ,]+?\s+(\w+)\s*\(""", RegexOption.MULTILINE)
        return method.findAll(text).map { it.groupValues[1] }.toSet()
    }

    /** 收集目录内全部 `parcelable X;` / `oneway` 之外的声明名。 */
    private fun parcelablesOf(pkg: String): Set<String> {
        val decl = Regex("""^\s*parcelable\s+(\w+)\s*;""", RegexOption.MULTILINE)
        return aidlDir(pkg).listFiles { f -> f.extension == "aidl" }.orEmpty()
            .flatMap { f -> decl.findAll(f.readText()).map { it.groupValues[1] } }
            .toSet()
    }

    // ── 归墟契约（N-NXS-003 §6 / ADR-020 D-6）─────────────────────────

    @Test
    fun `INexusRuntime v1 方法集冻结 —— 取权入口四方法与执行通道两方法`() {
        // v1 兼容新增（PR #391）：exec / readExecOutput 是归墟的执行通道，只认有效 grant
        assertEquals(
            setOf("getRuntimeInfo", "issueGrant", "revokeGrant", "isAlive", "exec", "readExecOutput", "shutdown"),
            methodsOf("com/abyss/tools/nexus", "INexusRuntime.aidl"),
        )
    }

    @Test
    fun `归墟 Parcelable 声明集 —— 凭证五件套与执行结果一件`() {
        assertEquals(
            setOf(
                "CallerIdentityData", "NexusCapabilityData", "NexusRuntimeInfoData", "NexusSessionGrantData",
                "NexusExecResultData",
            ),
            parcelablesOf("com/abyss/tools/nexus"),
        )
    }

    // ── Linux 插件运行时契约（DC-101 §4 / ARC-102 §5）────────────────

    @Test
    fun `ILinuxRuntime v1 方法集冻结 —— 运行时入口三方法`() {
        assertEquals(
            setOf("getRuntimeInfo", "openSession", "ping"),
            methodsOf("com/abyss/plugin/linux/runtime", "ILinuxRuntime.aidl"),
        )
    }

    @Test
    fun `ILinuxSession v1 方法集冻结 —— 会话句柄九方法`() {
        assertEquals(
            setOf(
                "getState", "exec", "openPtyFd", "resizePty", "closePty",
                "writeFile", "readFile", "registerCallback", "close",
            ),
            methodsOf("com/abyss/plugin/linux/runtime", "ILinuxSession.aidl"),
        )
    }

    @Test
    fun `ILinuxSessionCallback v1 方法集冻结 —— 状态推送两方法`() {
        assertEquals(
            setOf("onStateChanged", "onClosed"),
            methodsOf("com/abyss/plugin/linux/runtime", "ILinuxSessionCallback.aidl"),
        )
    }

    @Test
    fun `IOutputSink v1 方法集冻结 —— 输出回流两方法`() {
        assertEquals(
            setOf("onChunk", "onResult"),
            methodsOf("com/abyss/plugin/linux/runtime", "IOutputSink.aidl"),
        )
    }

    @Test
    fun `Linux 揥件 Parcelable 声明集 —— 九个跨进程数据类`() {
        assertEquals(
            setOf(
                "MountSpecData", "SessionSpecData", "SessionGrantData", "DiagnosticData",
                "RuntimeInfoData", "RuntimeSessionData", "ExecCommandData", "ExecResultData",
                "PtyHandleData",
            ),
            parcelablesOf("com/abyss/plugin/linux/runtime"),
        )
    }

    // ── 中介服务契约（ARC-102 FR-004 消费方通道）─────────────────────

    @Test
    fun `ILinuxRuntimeBroker v1 方法集冻结 —— 消费方中介五方法`() {
        assertEquals(
            setOf("getRuntimeInfo", "openSession", "refreshGrant", "close", "registerCallback"),
            methodsOf("com/abyss/tools/plugin/broker", "ILinuxRuntimeBroker.aidl"),
        )
    }

    @Test
    fun `中介 Parcelable 声明集 —— 会话包一件`() {
        assertEquals(
            setOf("LinuxSessionBundleData"),
            parcelablesOf("com/abyss/tools/plugin/broker"),
        )
    }
}
