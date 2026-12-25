package com.abyss.tools.feature.netaudit

import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.shell.ActionError
import com.abyss.tools.core.shell.EffectScope
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.NetHealthVerdict
import com.abyss.tools.core.shell.NetTuneActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网络优化页的纯 UI 模型契约（N-NET-002）：预设 → 写入目标的映射、
 * 生效态 → 徽章语气的映射（Applied 之外一律不得映射出「已生效」）、
 * 以及页面文案红线（规格 §4.1：不得出现提速 / 加速类宣称）。
 */
class NetOptUiModelTest {

    // ── 私有 DNS 预设 ──────────────────────────────────────────────────

    @Test
    fun `预设映射：自动与关闭不带主机，服务商预设带固定主机`() {
        assertEquals(NetTuneActions.PrivateDnsTarget.Opportunistic, DnsPreset.AUTO.target(""))
        assertEquals(NetTuneActions.PrivateDnsTarget.Off, DnsPreset.OFF.target(""))
        assertEquals(NetTuneActions.PrivateDnsTarget.Hostname("dns.alidns.com"), DnsPreset.ALI.target(""))
        assertEquals(NetTuneActions.PrivateDnsTarget.Hostname("dot.pub"), DnsPreset.TENCENT.target(""))
    }

    @Test
    fun `自定义主机：合法域名归一化，IP 与空白一律拒绝（不发命令）`() {
        assertEquals(
            NetTuneActions.PrivateDnsTarget.Hostname("dot.pub"),
            DnsPreset.CUSTOM.target(" DOT.Pub. "),
        )
        assertNull(DnsPreset.CUSTOM.target("1.1.1.1"))
        assertNull(DnsPreset.CUSTOM.target(""))
        assertNull(DnsPreset.CUSTOM.target("localhost"))
    }

    @Test
    fun `预设标签互不重复且不含主机名细节`() {
        val labels = DnsPreset.entries.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
        assertTrue(labels.all { it.length <= 4 })
    }

    // ── uid-policy 人话 ────────────────────────────────────────────────

    @Test
    fun `uid-policy 人话：读不到如实说，未知值不冒充已知策略`() {
        assertEquals("读取失败", uidPolicyText(null))
        assertEquals("默认", uidPolicyText(NetTuneActions.UID_POLICY_NONE))
        assertEquals("拒绝后台流量", uidPolicyText(NetTuneActions.UID_POLICY_REJECT_BACKGROUND))
        assertEquals("允许后台流量", uidPolicyText(NetTuneActions.UID_POLICY_ALLOW_BACKGROUND))
        assertEquals("未知策略 7", uidPolicyText(7))
    }

    // ── 生效态映射 ─────────────────────────────────────────────────────

    private val scope = EffectScope(
        target = "测试",
        visibleTo = "测试",
        invalidatedBy = setOf("测试"),
        needsGuard = false,
        honestLabel = "测试范围",
    )

    @Test
    fun `生效态映射：仅 Applied 映射为读回一致，其余三态各自独立`() {
        val applied: EffectState<Int> = EffectState.Applied(1, 1_000L, scope)
        val reverted: EffectState<Int> = EffectState.Reverted("系统未接受", "耗时 9ms", scope)
        val blocked: EffectState<Int> = EffectState.Blocked(ActionError("E_APPLY", "命令下发失败", "exit=1"), scope)
        val profileOnly: EffectState<Int> = EffectState.ProfileOnly("仅档案", scope)

        assertEquals(EffectBadgeTone.APPLIED, applied.badgeTone())
        assertEquals(EffectBadgeTone.REVERTED, reverted.badgeTone())
        assertEquals(EffectBadgeTone.BLOCKED, blocked.badgeTone())
        assertEquals(EffectBadgeTone.PROFILE_ONLY, profileOnly.badgeTone())

        assertNull(applied.failureHeadline())
        assertEquals("系统未接受", reverted.failureHeadline())
        assertEquals("命令下发失败", blocked.failureHeadline())
        assertEquals("仅档案", profileOnly.failureHeadline())

        assertNull(applied.failureDetail())
        assertEquals("耗时 9ms", reverted.failureDetail())
        assertEquals("exit=1", blocked.failureDetail())
        assertEquals("测试范围", blocked.effectScope()?.honestLabel)
    }

    // ── 本机链路快照 ───────────────────────────────────────────────────

    @Test
    fun `本机快照 → 诊断提示输入：字段原样透传`() {
        val snapshot = LocalNetSnapshot(
            linkType = NetHealthVerdict.LinkType.CELLULAR,
            interfaceName = "rmtn_data0",
            mtu = 1500,
            metered = true,
            vpnActive = false,
            totalRxBytes = 10L,
            totalTxBytes = 20L,
            appRxBytes = null,
            appTxBytes = null,
        )
        val link = snapshot.toLink()
        assertEquals(NetHealthVerdict.LinkType.CELLULAR, link.type)
        assertEquals(true, link.metered)
        assertFalse(link.vpnActive)
    }

    // ── 文案红线 ───────────────────────────────────────────────────────

    @Test
    fun `页面文案红线：页签、预设、策略人话均无提速宣称`() {
        val forbidden = Regex("提速|加速网络|Boost|Turbo|提升网速|更快的网速|带宽分配|优先供应")
        val texts = buildList {
            addAll(NetOptTab.entries.map { it.label })
            addAll(DnsPreset.entries.map { it.label })
            addAll(listOf<Int?>(null, 0, 1, 4, 7).map(::uidPolicyText))
            addAll(NetHealthVerdict.Tone.entries.map { it.label })
        }
        val offenders = texts.filter { forbidden.containsMatchIn(it) }
        assertTrue("出现提速宣称：$offenders", offenders.isEmpty())
    }
}
