package com.abyss.tools.core.designsystem.glass

import com.kyant.backdrop.Backdrop

/**
 * U10 · 玻璃背景采样值的设计系统门面类型（N-ENG-012 拆分批 R4 收口）。
 *
 * 业务模块（feature 各模块）不得直接引用 vendored 玻璃库类型（AGENTS.md 模块纪律 1：
 * 底层库替换时只改 glass 包）——一律经本别名声明 `backdrop` 形参；typealias 对
 * 调用方透明（宿主壳传入的 [Backdrop] 实例零改动直达 [AbyssGlassSurface]）。
 *
 * 存量直引已按「触碰即收口」全部收敛到本门面（plugins / dashboard / app 壳 /
 * designsystem theme-hud）；新增直引由 PR Guard R4 按差分拦截。
 */
public typealias GlassBackdrop = Backdrop

/**
 * 具体型玻璃背景源的设计系统门面别名（同上收口）：宿主壳的背景平面需要把
 * 采样源挂回 `Modifier.abyssBackdropSource`（vendored API 钉具体类型
 * [com.kyant.backdrop.backdrops.LayerBackdrop]）——别名保持具体类型直达，
 * 壳层零 vendored 直引。
 */
public typealias GlassLayerBackdrop = com.kyant.backdrop.backdrops.LayerBackdrop
