package com.abyss.tools

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P11-C · F-4 · 归墟 daemon Root 启动冒烟（模拟器）。
 *
 * 验收口径（登记表 §4「必需回归测试」）：模拟器无 root → 引擎闭环如实
 * UNAVAILABLE 拒绝，**不伪造成功、不弹出确认对话框**（后端可用性实查先于
 * 用户确认段）；旁路销除后全仓 su 执行唯一落点 = RootShellGateway（静态
 * 门禁钉死，见 nexus_invariant_gate I-13）。
 *
 * 证据边界：模拟器通过 ≠ 真机 root 管理器弹窗链路可用（真机 UNTESTED——
 * 见 P11-C 测试报告）。
 */
@RunWith(AndroidJUnit4::class)
class NexusDaemonStartSmokeTest {

    /**
     * 带显式超时的状态等待（对齐 AppLaunchSmokeTest awaitText 纪律——不盲等）。控制器提示跨用例常驻
     * （别的用例类也会写 `lastResultHint`）：只认**相对动作之前的提示已变化**的那一条，陈旧提示不得让断言假通过。
     */
    private fun awaitResultHint(since: String?, timeoutMs: Long = 15_000): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val hint = ServiceRegistry.privilegeCenterOrNull()?.state?.value?.lastResultHint
            if (hint != null && hint != since) return hint
            Thread.sleep(200)
        }
        return null
    }

    @Test
    fun daemonStartOnNonRootEmulatorFailsClosedWithoutConfirmation() {
        // F-4 收口后唯一入口：装配层发起引擎闭环（原 Runtime.exec 旁路已销除）
        val hintBefore = ServiceRegistry.privilegeCenterOrNull()?.state?.value?.lastResultHint
        val note = ServiceRegistry.startNexus()
        // 同步返回值三态均为人话（发起 / 环境缺失 / 引擎未装配）——绝不静默
        assertTrue(
            "startNexus 返回值应为人话（实际：$note）",
            note.isNotEmpty(),
        )
        // 引擎闭环终态（模拟器无 root → BACKEND_UNAVAILABLE / 读数未就绪 →
        // INSPECTING——两态均如实拒绝；不伪造「已启动」）
        val hint = awaitResultHint(hintBefore)
        assertNotNull("引擎闭环应在超时内给出结果人话（lastResultHint）", hint)
        assertTrue(
            "非 root 模拟器上 daemon 启动必须如实拒绝（实际：$hint）",
            hint!!.contains("未完成"),
        )
        assertTrue("拒绝原因须可追溯（人话含拒绝类别）", hint.length > "未完成：".length)
    }
}
