package com.abyss.tools.core.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F-6（P11-C）· Shizuku 变体注册表——Sui 模块形态语义回归测试。
 *
 * P11-A 官方取证结论（RikkaApps/Sui README + Shizuku-API Sui.java）：
 *  - Sui 为 Magisk 模块形态，**不安装管理器应用**——不存在可被 PackageManager
 *    探测的 applicationId；
 *  - `rikka.sui` 是 Shizuku-API 的 Java 包名（非 applicationId）；
 *  - Sui 的真实检测方式 = `Sui.init()` / `Sui.isSui()` bridge 事务。
 */
class ShizukuVariantF6Test {

    @Test
    fun `模块形态变体集合恰为 SUI（唯一不可包探测项）`() {
        assertEquals(
            setOf(ShizukuVariant.SUI),
            ShizukuVariant.entries.filter { it.moduleForm }.toSet(),
        )
    }

    @Test
    fun `常规变体全部可包探测（moduleForm=false）`() {
        val normal = ShizukuVariant.entries.filter { it !== ShizukuVariant.SUI }
        assertTrue(normal.isNotEmpty())
        assertTrue(normal.all { !it.moduleForm })
    }

    @Test
    fun `Sui 语义标注在案（模块形态 + 不可包探测人话）`() {
        assertTrue(ShizukuVariant.SUI.detail.contains("不可经包名探测"))
        assertTrue(ShizukuVariant.SUI.detail.contains("Magisk 模块"))
    }

    @Test
    fun `Dhizuku 提供端白名单不受 F-6 影响（回归护栏）`() {
        assertEquals(
            listOf("com.rosan.dhizuku", ShizukuVariant.SHEVERY.packageName),
            ShizukuVariants.DEVICE_OWNER_PROVIDERS,
        )
    }
}
