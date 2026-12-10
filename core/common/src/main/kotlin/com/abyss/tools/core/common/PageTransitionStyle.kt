package com.abyss.tools.core.common

/**
 * N-ANIM-003 · 换页动效样式（六选一，用户自主选择）。
 *
 * ## 语义
 *
 *  - 换页动效体系 V3（N-ANIM-003）：#229 上线、#231 下线的双动效
 *    （TAB 全景平移 / 圆形揭示）由本枚举接管 —— 六种样式全部作用于
 *    **底部导航栏 TAB 切换与拖动**（点按 / 拖动吸附 / rail 点按），
 *    PUSH/POP 二级界面保持直切（#231 语义不变）；
 *  - 全部样式经**快照覆盖层**呈现（N-ANIM-003 §3.3）：同一时刻有且
 *    只有一页活组合，旧页在提交路由前录位图、新页在提交后录位图，
 *    覆盖层只画位图 —— 双页实时组合（N-UI-003 R05 三重契约证死）
 *    与转场期半透双页透叠（#231「重影」根因）均不复发；
 *  - 系统移除动画 / Mono / SafeMode / LowRam 任一命中 → 全直切，
 *    样式偏好只存字符串、不存 ordinal / 类名。
 *
 * ## 存储口径（DC-019 同款纪律）
 *
 * key `page_transition_style`；非法值读取侧回落 [CLASSIC_SMOOTH]
 * （fail-closed，不抛、不写回覆盖用户原值）；值域小写稳定字符串。
 */
enum class PageTransitionStyle(val storage: String) {
    /** 经典平滑：新旧页 1:1 对向纯 X 平移（默认）。 */
    CLASSIC_SMOOTH("classic"),

    /** 外盒子：双页绕外侧棱对旋翻开（经典 Cube）。 */
    OUTER_BOX("outer_box"),

    /** 内盒子：双页绕共享棱向内翻合。 */
    INNER_BOX("inner_box"),

    /** 十字翻转：双页绕中央竖轴对旋交叉。 */
    CROSS_FLIP("cross_flip"),

    /** 波浪：横条错峰波浪推进。 */
    WAVE("wave"),

    /** 玻璃窗：磨砂玻璃带扫掠揭页。 */
    GLASS("glass"),
    ;

    companion object {
        /** fail-closed：未知值回落经典平滑（零打扰）。 */
        fun fromStorage(raw: String?): PageTransitionStyle =
            entries.firstOrNull { it.storage == raw } ?: CLASSIC_SMOOTH
    }
}
