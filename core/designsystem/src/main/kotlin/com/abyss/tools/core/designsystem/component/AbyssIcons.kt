package com.abyss.tools.core.designsystem.component

import androidx.compose.ui.graphics.vector.ImageVector
import com.abyss.tools.core.designsystem.component.icons.AbyssIconArt

/**
 * 图标键 → 深渊图标集画稿的单一映射。
 *
 * core:common 的 ToolDef 只带字符串 iconKey（保持纯 Kotlin 无 Compose
 * 依赖）；本对象把键落到 [AbyssIconArt] 登记的自绘向量（24 网格 / 1.75 圆头
 * 描边 / 18% 双色点缀，随 `Icon(tint)` 继承任意主题色）。未知键一律回退
 * 插件图腾，防手写漂移炸 UI。
 *
 * 底层由 Material Rounded 别名换成自绘画稿：调用点零改动，既有键名全部保持
 * 兼容，并新增工具专属键（50 个工具不再共用泛用图标）。
 */
object AbyssIcons {
    /** 未知键的回退画稿（插件图腾）。 */
    private val fallback: ImageVector get() = AbyssIconArt.icons.getValue("extension").value

    fun icon(key: String): ImageVector = AbyssIconArt.icons[key]?.value ?: fallback

    /** 键是否已登记为专属画稿（未登记即走回退）——供目录自检与单测使用。 */
    fun isRegistered(key: String): Boolean = AbyssIconArt.icons.containsKey(key)
}
