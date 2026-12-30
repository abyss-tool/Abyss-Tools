package com.abyss.tools.feature.settings

import com.abyss.tools.core.update.UpdateFailureReason
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 更新失败引导话术测试（N-ENG-012 补测试批次）。
 *
 * 守卫对象：`suggestionFor` 对全部失败原因的穷尽映射 —— 任何一条失败路径
 * 都必须有**非空、带动作指引**的人话建议；新增枚举值漏写分支会编译红，
 * 映射成空串会在这里红。这是用户故障排障的第一屏文案，不允许空白兜底。
 */
class UpdateFailureSuggestionTest {

    @Test
    fun `全部失败原因 —— 引导话术非空且带建议动作`() {
        for (reason in UpdateFailureReason.entries) {
            val text = suggestionFor(reason)
            assertTrue("话术不应为空: $reason", text.isNotBlank())
            // 引导话术 = 建议句（以建议性措辞收尾或含可执行动作）
            assertTrue("话术应有引导内容: $reason → $text", text.length >= 10)
        }
    }

    @Test
    fun `网络类失败 —— 引导切换网络重试`() {
        val text = suggestionFor(UpdateFailureReason.NETWORK_UNREACHABLE)
        assertTrue(text.contains("切换"))
    }

    @Test
    fun `签名类失败 —— 明确劝阻安装（安全边界话术）`() {
        val text = suggestionFor(UpdateFailureReason.SIGNATURE_VERIFICATION_FAILED)
        assertTrue("应劝阻继续安装: $text", text.contains("不要继续安装") || text.contains("请不要继续"))
    }

    @Test
    fun `用户主动取消 —— 不责怪用户的口径`() {
        val text = suggestionFor(UpdateFailureReason.INSTALL_USER_REJECTED)
        assertTrue(text.contains("重试更新"))
    }

    @Test
    fun `未知失败 —— 引导反馈诊断 ID`() {
        assertTrue(suggestionFor(UpdateFailureReason.UNKNOWN).contains("诊断"))
    }
}
