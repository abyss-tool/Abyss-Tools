package com.abyss.tools.core.privilege.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-005 六级枚举语义 + FR-008 展示红线（非 root 三级禁 Root 字样）。 */
class PrivilegeElevationTest {

    @Test fun sixLevelsInAscendingOrder() {
        // 展示与判定两用；rank 单调（「就低就实」比较的语义基础）
        val ordered = listOf(
            PrivilegeElevation.NORMAL_APP,
            PrivilegeElevation.ADB_SHELL,
            PrivilegeElevation.SHIZUKU,
            PrivilegeElevation.ROOT_UID,
            PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX,
            PrivilegeElevation.ROOT_WITH_FULL_VERIFIED_CAPABILITIES,
        )
        assertEquals(ordered, PrivilegeElevation.entries.toList())
        assertEquals(List(6) { it }, ordered.map { it.rank })
    }

    @Test fun nonRootTiersNeverCarryRootWording() {
        // FR-008 展示红线：NORMAL / ADB / SHIZUKU 三级 label 禁 Root 字样（大小写双查）
        for (e in listOf(
            PrivilegeElevation.NORMAL_APP,
            PrivilegeElevation.ADB_SHELL,
            PrivilegeElevation.SHIZUKU,
        )) {
            assertFalse("level=$e", e.label.contains("Root", ignoreCase = true))
            assertFalse("level=$e", e.label.contains("root", ignoreCase = true))
        }
    }

    @Test fun rootTierFlagOnlyAboveRootUid() {
        assertFalse(PrivilegeElevation.NORMAL_APP.isRootTier)
        assertFalse(PrivilegeElevation.ADB_SHELL.isRootTier)
        assertFalse(PrivilegeElevation.SHIZUKU.isRootTier)
        assertTrue(PrivilegeElevation.ROOT_UID.isRootTier)
        assertTrue(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX.isRootTier)
        assertTrue(PrivilegeElevation.ROOT_WITH_FULL_VERIFIED_CAPABILITIES.isRootTier)
    }

    @Test fun fullVerifiedLabelStatesVerifiedCapsNotAllSystemCapability() {
        // 红线 4 展示面：FULL 的 label 语义 = 「能力位已验证」，不是「全部系统能力」承诺
        val label = PrivilegeElevation.ROOT_WITH_FULL_VERIFIED_CAPABILITIES.label
        assertTrue(label.contains("能力位已验证"))
    }
}
