package com.abyss.tools.core.common.disguise

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-DSG-001 四层生效判定（纯 JVM）。
 *
 * 重点钉死核心纠偏：层 R 上「配置回读相等」只能给 CONFIG_WRITTEN_ONLY，
 * 绝不升级为 APPLIED —— 这正是 SHL-007「Settings 回读自洽即满分」的反面。
 */
class EffectJudgementTest {

    @Test
    fun `真实层拿到 App 读数才判已生效`() {
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(
                EffectLayer.R,
                EffectEvidence(commandOk = true, appReadOk = true),
            ),
        )
    }

    @Test
    fun `真实层仅配置回读相等一律降级为配置已写入`() {
        assertEquals(
            "Settings 回读相等 ≠ 生效（SHL-007 纠偏）",
            EffectVerdict.CONFIG_WRITTEN_ONLY,
            EffectJudgement.judge(
                EffectLayer.R,
                EffectEvidence(commandOk = true, configOk = true),
            ),
        )
    }

    @Test
    fun `真实层无任何决定性证据即未验证`() {
        assertEquals(
            EffectVerdict.UNVERIFIED,
            EffectJudgement.judge(EffectLayer.R, EffectEvidence(commandOk = true)),
        )
    }

    @Test
    fun `配置层配置回读相等即该层已生效`() {
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(
                EffectLayer.C,
                EffectEvidence(commandOk = true, configOk = true),
            ),
        )
    }

    @Test
    fun `配置层未回读即未验证`() {
        assertEquals(
            EffectVerdict.UNVERIFIED,
            EffectJudgement.judge(EffectLayer.C, EffectEvidence(commandOk = true)),
        )
    }

    @Test
    fun `像素层像素证据齐全即已生效`() {
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(
                EffectLayer.P,
                EffectEvidence(commandOk = true, pixelOk = true),
            ),
        )
    }

    @Test
    fun `像素层仅命令成功即未验证`() {
        assertEquals(
            EffectVerdict.UNVERIFIED,
            EffectJudgement.judge(EffectLayer.P, EffectEvidence(commandOk = true)),
        )
    }

    @Test
    fun `命令未成功一律被拦截`() {
        for (layer in EffectLayer.entries) {
            assertEquals(
                "层 ${layer.code} 命令失败应判被拦截",
                EffectVerdict.BLOCKED,
                EffectJudgement.judge(
                    layer,
                    EffectEvidence(commandOk = false, configOk = true, pixelOk = true, appReadOk = true),
                ),
            )
        }
    }

    @Test
    fun `已回滚优先于一切证据`() {
        assertEquals(
            EffectVerdict.REVERTED,
            EffectJudgement.judge(
                EffectLayer.R,
                EffectEvidence(commandOk = true, appReadOk = true),
                rolledBack = true,
            ),
        )
    }

    @Test
    fun `按路由宣称的可达层判定`() {
        assertEquals(
            "CarrierConfig 路由宣称 R 层，仅配置证据不能算生效",
            EffectVerdict.CONFIG_WRITTEN_ONLY,
            EffectJudgement.judge(
                DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL,
                EffectEvidence(commandOk = true, configOk = true),
            ),
        )
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(
                DisguiseRoute.BATTERY_DEMO,
                EffectEvidence(commandOk = true, pixelOk = true),
            ),
        )
    }
}
