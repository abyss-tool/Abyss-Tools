// 插件页公共件（InfoCard / 分类标签 / 名称显示）。N-ENG-012 拆分批自 PluginScreens.kt 迁出。
package com.abyss.tools.feature.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun InfoCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(8.dp))
        content()
    }
}

internal fun categoryLabel(id: String): String = when (id) {
    "terminal" -> "终端"
    "system" -> "系统"
    "sandbox" -> "沙箱"
    "disguise" -> "伪装"
    "media" -> "媒体"
    "automation" -> "自动化"
    "desktop" -> "桌面"
    "network" -> "网络"
    "data" -> "数据"
    "tools" -> "工具"
    else -> id
}

/**
 * 插件展示名覆写（v0.11.22）：病毒拦截插件已更名「深渊守护」，但插件中心
 * 索引由远端仓库聚合，name 字段仍是旧名 —— 宿主侧按 id 做一次展示名映射，
 * 不改动通道数据契约（远端更新后自动一致）。
 */
internal fun pluginDisplayName(pluginId: String, name: String): String =
    if (pluginId == "abyss-plugin-virus-guard") "深渊守护" else name
