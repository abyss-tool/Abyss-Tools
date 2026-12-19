package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-014 D-1 · 主题档互斥裁决单测（纯 JVM，fail-closed）。
 *
 * - legal_matrix：三合法态（默认 / Mono / 赛博）`isLegal` 恒真，
 *   `(true, true)` 非法组合必须被拒（AC：非法组合不静默成功）；
 * - toggle_matrix：任意输入态（含外部写入的非法态）经任意一次写入后
 *   必然收敛到合法态 —— 「后开者胜」语义逐值钉死；
 * - idempotence：重复开启 / 关闭不改变结论，关闭不产生连带效应。
 */
class ThemeFlagsTest {

    @Test // 三合法态 + 非法组合拒绝
    fun `三合法态通过 isLegal 非法组合被拒`() {
        assertTrue(ThemeFlags(mono = false, cyberpunk = false).isLegal) // 默认 M3E 玻璃
        assertTrue(ThemeFlags(mono = true, cyberpunk = false).isLegal) // Mono
        assertTrue(ThemeFlags(mono = false, cyberpunk = true).isLegal) // 赛博
        // (true, true) 非法 —— fail-closed：两个布尔开关理论上存在的第四
        // 种组合必须被裁决层拒绝，绝不静默放行。
        assertFalse(ThemeFlags(mono = true, cyberpunk = true).isLegal)
    }

    @Test // 后开者胜：开一档强制关另一档
    fun `开启一档自动关闭另一档（后开者胜）`() {
        // Mono 开 → 赛博关（即便赛博此前开着）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false),
            ThemeFlags(mono = false, cyberpunk = false).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false),
            ThemeFlags(mono = false, cyberpunk = true).withMono(true),
        )
        // 赛博开 → Mono 关（即便 Mono 此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true),
            ThemeFlags(mono = false, cyberpunk = false).withCyberpunk(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true),
            ThemeFlags(mono = true, cyberpunk = false).withCyberpunk(true),
        )
    }

    @Test // 关闭不产生连带效应：关一档另一档保持不动
    fun `关闭一档不动另一档`() {
        // 关 Mono：赛博态保持（互相切换的回滚路径）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true),
            ThemeFlags(mono = false, cyberpunk = true).withMono(false),
        )
        // 关赛博：Mono 态保持
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false),
            ThemeFlags(mono = true, cyberpunk = false).withCyberpunk(false),
        )
        // 默认态下关任意一档：仍默认态
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false),
            ThemeFlags(mono = false, cyberpunk = false).withMono(false),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false),
            ThemeFlags(mono = false, cyberpunk = false).withCyberpunk(false),
        )
    }

    @Test // 防御性收敛：非法输入态经任意一次写入后必然回到合法态
    fun `非法输入态经一次写入收敛到合法态`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true) // 外部写入的坏值
        // 后开者胜：mono 后开 → mono 生效
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false),
            corrupted.withMono(true),
        )
        // 后开者胜：cyberpunk 后开 → 赛博生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true),
            corrupted.withCyberpunk(true),
        )
        // 关闭 mono → 只剩赛博（确定性档位，不残留非法态）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true),
            corrupted.withMono(false),
        )
        // 全部输出态合法
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        assertTrue(corrupted.withMono(false).isLegal)
    }

    @Test // 幂等：重复开启 / 重复关闭结论不变
    fun `重复开关幂等`() {
        val monoOn = ThemeFlags(mono = false, cyberpunk = false).withMono(true)
        assertEquals(monoOn, monoOn.withMono(true))
        assertEquals(monoOn, monoOn.withCyberpunk(false))
        val cyberOn = monoOn.withCyberpunk(true)
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true),
            cyberOn,
        )
        assertEquals(cyberOn, cyberOn.withCyberpunk(true))
    }

    @Test // ARC-015 D-1：海报档互斥矩阵（后开者胜 + 关闭不连带）
    fun `海报档互斥矩阵`() {
        // 第四合法态：演出海报档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false).isLegal)
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = true).isLegal)
        // 任意两档同开为非法（含海报参与的两种组合）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, stompbox = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, stompbox = true).isLegal)
        // 开海报 → 单色 / 赛博强制关闭（即便此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false).withStompbox(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true),
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false).withStompbox(true),
        )
        // 开单色 / 赛博 → 海报强制关闭
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true).withCyberpunk(true),
        )
        // 关海报不连带：单色 / 赛博态保持（回滚路径）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false).withStompbox(false),
        )
    }

    @Test // ARC-015 D-1：三档坏值经一次写入收敛到合法态
    fun `三档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：stompbox 后开 → 海报生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true),
            corrupted.withStompbox(true),
        )
        assertTrue(corrupted.withStompbox(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val stompOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = true)
        assertEquals(stompOn, stompOn.withStompbox(true))
        assertEquals(stompOn, stompOn.withMono(false))
    }

    @Test // ARC-016 D-1：毛线计数档互斥矩阵（后开者胜 + 关闭不连带）
    fun `毛线计数档互斥矩阵`() {
        // 第五合法态：毛线计数档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true).isLegal)
        // 任意两档同开非法（毛线计数参与的三种两档组合）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = true).isLegal)
        // 开毛线计数 → 其余三档强制关闭（即便此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false).withTuft(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true),
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false).withTuft(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true).withTuft(true),
        )
        // 开其余三档 → 毛线计数强制关闭
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true).withCyberpunk(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true).withStompbox(true),
        )
        // 关毛线计数不连带：其余档态保持（回滚路径）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false).withTuft(false),
        )
    }

    @Test // ARC-016 D-1：四档坏值经一次写入收敛到合法态
    fun `四档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true, tuft = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：tuft 后开 → 毛线计数生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true),
            corrupted.withTuft(true),
        )
        assertTrue(corrupted.withTuft(true).isLegal)
        assertTrue(corrupted.withStompbox(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val tuftOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true)
        assertEquals(tuftOn, tuftOn.withTuft(true))
        assertEquals(tuftOn, tuftOn.withMono(false))
    }

    @Test // ARC-017 D-1：花环月桂档互斥矩阵（后开者胜 + 关闭不连带）
    fun `花环月桂档互斥矩阵`() {
        // 第六合法态：花环月桂档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true).isLegal)
        // 任意两档同开非法（花环月桂参与的四种两档组合）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = true).isLegal)
        // 开花环月桂 → 其余四档强制关闭（即便此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false).withPosy(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true),
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false).withPosy(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false).withPosy(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true).withPosy(true),
        )
        // 开其余四档 → 花环月桂强制关闭
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true).withCyberpunk(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true).withStompbox(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true).withTuft(true),
        )
        // 关花环月桂不连带：其余档态保持（回滚路径）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false).withPosy(false),
        )
    }

    @Test // ARC-017 D-1：五档坏值经一次写入收敛到合法态
    fun `五档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true, tuft = true, posy = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：posy 后开 → 花环月桂生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true),
            corrupted.withPosy(true),
        )
        assertTrue(corrupted.withPosy(true).isLegal)
        assertTrue(corrupted.withTuft(true).isLegal)
        assertTrue(corrupted.withStompbox(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val posyOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true)
        assertEquals(posyOn, posyOn.withPosy(true))
        assertEquals(posyOn, posyOn.withMono(false))
    }

    @Test // ARC-018 D-1：余烬缎带档互斥矩阵（后开者胜 + 关闭不连带）
    fun `余烬缎带档互斥矩阵`() {
        // 第七合法态：余烬缎带档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).isLegal)
        // 任意两档同开非法（余烬缎带参与的五种两档组合）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = true).isLegal)
        // 开余烬缎带 → 其余五档强制关闭（即便此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false).withEmber(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false).withEmber(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false).withEmber(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false).withEmber(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true).withEmber(true),
        )
        // 开其余五档 → 余烬缎带强制关闭
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).withCyberpunk(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).withStompbox(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).withTuft(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).withPosy(true),
        )
        // 关余烬缎带不连带：其余档态保持（回滚路径）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false).withEmber(false),
        )
    }

    @Test // ARC-018 D-1：六档坏值经一次写入收敛到合法态
    fun `六档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true, tuft = true, posy = true, ember = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：ember 后开 → 余烬缎带生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            corrupted.withEmber(true),
        )
        assertTrue(corrupted.withEmber(true).isLegal)
        assertTrue(corrupted.withPosy(true).isLegal)
        assertTrue(corrupted.withTuft(true).isLegal)
        assertTrue(corrupted.withStompbox(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val emberOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true)
        assertEquals(emberOn, emberOn.withEmber(true))
        assertEquals(emberOn, emberOn.withMono(false))
    }

    @Test // ARC-019 D-1：象牙潮汐档互斥矩阵（后开者胜 + 关闭不连带）
    fun `象牙潮汐档互斥矩阵`() {
        // 第八合法态：象牙潮汐档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).isLegal)
        // 任意两档同开非法（象牙潮汐参与的六种两档组合）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = false, ivory = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = false, ivory = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = false, ivory = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true, ivory = true).isLegal)
        // 开象牙潮汐 → 其余六档强制关闭（即便此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false).withIvory(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = false).withIvory(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = false).withIvory(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = false).withIvory(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = false).withIvory(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true).withIvory(true),
        )
        // 开其余六档 → 象牙潮汐强制关闭
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withCyberpunk(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withStompbox(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withTuft(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withPosy(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withEmber(true),
        )
        // 关象牙潮汐不连带：其余档态保持（回滚路径）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false).withIvory(false),
        )
    }

    @Test // ARC-019 D-1：七档坏值经一次写入收敛到合法态
    fun `七档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true, tuft = true, posy = true, ember = true, ivory = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：ivory 后开 → 象牙潮汐生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            corrupted.withIvory(true),
        )
        assertTrue(corrupted.withIvory(true).isLegal)
        assertTrue(corrupted.withEmber(true).isLegal)
        assertTrue(corrupted.withPosy(true).isLegal)
        assertTrue(corrupted.withTuft(true).isLegal)
        assertTrue(corrupted.withStompbox(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val ivoryOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true)
        assertEquals(ivoryOn, ivoryOn.withIvory(true))
        assertEquals(ivoryOn, ivoryOn.withMono(false))
    }

    @Test // ARC-020 D-1：潮灯档互斥矩阵（后开者胜 + 关闭不连带）
    fun `潮灯档互斥矩阵`() {
        // 第九合法态：潮灯档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).isLegal)
        // 任意两档同开非法（潮灯参与的七种两档组合）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = false, ivory = false, tideLamp = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = false, ivory = false, tideLamp = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true, ivory = false, tideLamp = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true, tideLamp = true).isLegal)
        // 开潮灯 → 其余七档强制关闭（即便此前开着）
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false).withTideLamp(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = false, ivory = false).withTideLamp(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = false, ivory = false).withTideLamp(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = false, ivory = false).withTideLamp(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = false, ivory = false).withTideLamp(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true, ivory = false).withTideLamp(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true).withTideLamp(true),
        )
        // 开其余七档 → 潮灯强制关闭
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withMono(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = true, stompbox = false, tuft = false, posy = false, ember = false, ivory = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withCyberpunk(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = true, tuft = false, posy = false, ember = false, ivory = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withStompbox(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = true, posy = false, ember = false, ivory = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withTuft(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = true, ember = false, ivory = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withPosy(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = true, ivory = false),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withEmber(true),
        )
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = true),
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true).withIvory(true),
        )
        // 关潮灯不连带：其余档态保持（回滚路径）
        assertEquals(
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false),
            ThemeFlags(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false).withTideLamp(false),
        )
    }

    @Test // ARC-020 D-1：八档坏值经一次写入收敛到合法态
    fun `八档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true, tuft = true, posy = true, ember = true, ivory = true, tideLamp = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：tideLamp 后开 → 潮灯生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true),
            corrupted.withTideLamp(true),
        )
        assertTrue(corrupted.withTideLamp(true).isLegal)
        assertTrue(corrupted.withIvory(true).isLegal)
        assertTrue(corrupted.withEmber(true).isLegal)
        assertTrue(corrupted.withPosy(true).isLegal)
        assertTrue(corrupted.withTuft(true).isLegal)
        assertTrue(corrupted.withStompbox(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        assertTrue(corrupted.withCyberpunk(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val lampOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = true)
        assertEquals(lampOn, lampOn.withTideLamp(true))
        assertEquals(lampOn, lampOn.withMono(false))
    }

    @Test // ARC-021 D-1：糖果转盘档互斥矩阵（后开者胜 + 关闭不连带）
    fun `糖果转盘档互斥矩阵`() {
        // 第十合法态：糖果转盘档
        assertTrue(ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = true).isLegal)
        // 任意两档同开非法（糖果转盘参与的八种两档组合：首尾 + 中间）
        assertFalse(ThemeFlags(mono = true, cyberpunk = false, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = true, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, stompbox = true, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, tuft = true, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, posy = true, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, ember = true, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, ivory = true, candyWheel = true).isLegal)
        assertFalse(ThemeFlags(mono = false, cyberpunk = false, tideLamp = true, candyWheel = true).isLegal)
        // 开糖果转盘 → 其余八档强制关闭（即便此前开着）
        val candyOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = true)
        assertEquals(candyOn, ThemeFlags(mono = true, cyberpunk = false).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = true).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = false, stompbox = true).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = false, tuft = true).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = false, posy = true).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = false, ember = true).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = false, ivory = true).withCandyWheel(true))
        assertEquals(candyOn, ThemeFlags(mono = false, cyberpunk = false, tideLamp = true).withCandyWheel(true))
        // 开其余八档 → 糖果转盘强制关闭
        assertEquals(ThemeFlags(mono = true, cyberpunk = false), ThemeFlags(mono = false, cyberpunk = false, candyWheel = true).withMono(true))
        assertEquals(ThemeFlags(mono = false, cyberpunk = true), ThemeFlags(mono = false, cyberpunk = false, candyWheel = true).withCyberpunk(true))
        assertEquals(ThemeFlags(mono = false, cyberpunk = false, tideLamp = true), ThemeFlags(mono = false, cyberpunk = false, candyWheel = true).withTideLamp(true))
        // 关糖果转盘不连带：其余档态保持（回滚路径）
        assertEquals(ThemeFlags(mono = true, cyberpunk = false), ThemeFlags(mono = true, cyberpunk = false, candyWheel = false).withCandyWheel(false))
    }

    @Test // ARC-021 D-1：九档坏值经一次写入收敛到合法态
    fun `九档坏值经一次写入收敛`() {
        val corrupted = ThemeFlags(mono = true, cyberpunk = true, stompbox = true, tuft = true, posy = true, ember = true, ivory = true, tideLamp = true, candyWheel = true)
        assertFalse(corrupted.isLegal)
        // 后开者胜：candyWheel 后开 → 糖果转盘生效
        assertEquals(
            ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = true),
            corrupted.withCandyWheel(true),
        )
        assertTrue(corrupted.withCandyWheel(true).isLegal)
        assertTrue(corrupted.withTideLamp(true).isLegal)
        assertTrue(corrupted.withIvory(true).isLegal)
        assertTrue(corrupted.withMono(true).isLegal)
        // 幂等：重复开 / 关结论不变
        val candyOn = ThemeFlags(mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = true)
        assertEquals(candyOn, candyOn.withCandyWheel(true))
        assertEquals(candyOn, candyOn.withMono(false))
    }
}
