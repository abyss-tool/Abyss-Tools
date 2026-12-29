package com.abyss.tools.core.device.compose

import com.abyss.tools.core.device.compat.CompatibilityStatus as CS
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA-015 C-002 / C-005 / C-014 UI 文案部分：人话文案逐字钉死（防漂移与越界承诺）。 */
class VerdictTextsTest {

    @Test fun statusLabels_coverAllSixStatesWithoutOverpromising() {
        assertEquals("已验证（他机实测）", VerdictTexts.statusLabel(CS.VERIFIED))
        assertEquals("理论适配（未实测）", VerdictTexts.statusLabel(CS.THEORETICAL))
        assertEquals("未测试", VerdictTexts.statusLabel(CS.UNTESTED))
        assertEquals("已修补（按补丁级推断）", VerdictTexts.statusLabel(CS.PATCHED))
        assertEquals("不支持（声明排除）", VerdictTexts.statusLabel(CS.UNSUPPORTED))
        assertEquals("未知（默认拒绝）", VerdictTexts.statusLabel(CS.UNKNOWN))
    }

    @Test fun unknownReasonTexts_areHumanReadable() {
        assertEquals("暂无兼容性档案——档案链随后续版本提供", VerdictTexts.unknownReasonText("NO_PROFILE"))
        assertEquals("读数不足以判定（部分字段需授权后可读）", VerdictTexts.unknownReasonText("S2"))
        assertEquals("多条档案冲突，无法唯一定位", VerdictTexts.unknownReasonText("CONFLICT"))
        assertEquals("本机不在任何已知档案范围内", VerdictTexts.unknownReasonText("NO_MATCH_IN_SCOPE"))
    }

    @Test fun unknownCodesFallBackToLiteral() {
        // 未知代码如实回落原码（不猜），不产生虚构解释
        assertEquals("SOMETHING_NEW", VerdictTexts.unknownReasonText("SOMETHING_NEW"))
        assertEquals("SOMETHING_NEW", VerdictTexts.evidenceRuleLabel("SOMETHING_NEW"))
        assertEquals("SOMETHING_NEW", VerdictTexts.fieldLabel("SOMETHING_NEW"))
    }

    @Test fun unregisteredAnnotation_isVerbatimWithActualAdapterId() {
        // C-014：标注文本逐字校验（含实际 adapterId 值）
        assertEquals("后端未注册（adapterId=root-su）", VerdictTexts.unregisteredAnnotation("root-su"))
        assertEquals("后端未注册（adapterId=apatch-alpha）", VerdictTexts.unregisteredAnnotation("apatch-alpha"))
    }

    @Test fun theoreticalAnnotation_isVerbatim() {
        assertEquals("理论适配，未实测", VerdictTexts.THEORETICAL_ANNOTATION)
    }

    @Test fun motto_distinguishesThreeScopes() {
        // ADR-023 D-7：三口径强制区分
        assertEquals("全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功", VerdictTexts.MOTTO)
    }

    @Test fun deviceDigest_isStableAndTruncated() {
        val p = DeviceProfile(
            manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
            brand = "google", socManufacturer = null, socModel = null,
            abis = emptyList(), apiLevel = 33, releaseVersion = "13",
            fingerprint = "google/redfin/redfin:13/T:user/release-keys",
            kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
            securityPatch = "2026-10-05", selinux = SelinuxState.UNKNOWN,
            bootloaderLocked = null, probedAtEpochMs = 0L, fieldNotes = emptyMap(),
        )
        val d1 = DeviceDigest.of(p)
        assertEquals(16, d1.length) // SHA-256 前 16 位 hex
        assertEquals(d1, DeviceDigest.of(p)) // 稳定
        assertTrue(d1.all { it.isDigit() || it in 'a'..'f' }) // 十六进制
        // 不同设备不同摘要（区分度存在）
        val d2 = DeviceDigest.of(p.copy(model = "barbet"))
        assertTrue(d1 != d2)
    }
}
