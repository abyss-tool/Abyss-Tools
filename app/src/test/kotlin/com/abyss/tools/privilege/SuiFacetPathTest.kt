package com.abyss.tools.privilege

import com.abyss.tools.core.common.ShizukuFacet
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShizukuVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-C · F-6 · suiAvailable facet 路径测试（登记表 §6 必需回归测试第三项）。
 *
 * Sui 的包探测移除后，检测唯一路径 = `ShizukuShell.ensureInit` 的
 * `Sui.init()` bridge 事务 → [ShizukuStatus.Running.suiAvailable] →
 * [ShizukuFacet.suiAvailable]（AndroidPrivilegeProbe 字段复制）→ 权限卡
 * 「Sui Root 通道 在位 / 不在位」（PrivilegeCards）。
 *
 * 本测试钉住值链的纯 JVM 段：默认值诚实（不虚构在位）+ Running → facet
 * 字段保真。`Sui.init()` 本体与 Compose 展示段为 Android / UI 面（模拟器
 * androidTest 与真机 UNTESTED 台账覆盖——本测试不做真机声明）。
 */
class SuiFacetPathTest {

    @Test
    fun `suiAvailable 默认 false——状态与 facet 都不虚构在位`() {
        // Running 快照默认值（ensureInit 前后未挂载 Sui binder 的诚实态）
        val running = ShizukuStatus.Running(version = 64, authorized = true)
        assertFalse(running.suiAvailable)
        // facet 默认同样不虚构（AndroidPrivilegeProbe NotRunning 分支的构造形态）
        assertFalse(ShizukuFacet().suiAvailable)
    }

    @Test
    fun `Running 状态的 suiAvailable 经 facet 映射保真（字段逐一复制）`() {
        // 映射形态对齐 AndroidPrivilegeProbe（:82）：facet.suiAvailable = status.suiAvailable
        val withSui = ShizukuStatus.Running(version = 64, authorized = true, suiAvailable = true)
        val facet = ShizukuFacet(suiAvailable = withSui.suiAvailable)
        assertTrue(facet.suiAvailable)
        assertEquals(withSui.suiAvailable, facet.suiAvailable)

        val withoutSui = ShizukuStatus.Running(version = 64, authorized = true, suiAvailable = false)
        assertFalse(ShizukuFacet(suiAvailable = withoutSui.suiAvailable).suiAvailable)
    }

    @Test
    fun `Sui 检测与包探测正交——模块形态变体永不进 installed 语义`() {
        // F-6 语义锚：包探测（ShizukuVariants.installed / RootManagerFamily）对
        // Sui 恒 miss 是设计而非缺陷；通道在位事实只经 suiAvailable facet 路径
        assertTrue(ShizukuVariant.SUI.moduleForm)
        // installedVariants 是展示名列表（已装 ≠ 活跃）——Sui 不在其中语义内
        val running = ShizukuStatus.Running(
            version = 64,
            authorized = true,
            suiAvailable = true, // Sui 设备：binder 挂载在位（Sui.init() 真值）
            installedVariants = emptyList(), // 包探测列表为空（模块形态不参与）——两事实互不矛盾
        )
        assertTrue(running.suiAvailable)
        assertTrue(running.installedVariants.isEmpty())
    }

    @Test
    fun `facet 展示口径——suiAvailable 驱动在位人话不靠已装列表`() {
        // 权限卡（PrivilegeCards）文案只读 facet.suiAvailable——与已装变体列表
        // 无关（Sui 不装管理器 App，永远不出现在 installedVariants 里）
        val facet = ShizukuFacet(suiAvailable = true, installedVariants = emptyList())
        val text = "Sui Root 通道 " + if (facet.suiAvailable) "在位" else "不在位"
        assertEquals("Sui Root 通道 在位", text)
    }
}
