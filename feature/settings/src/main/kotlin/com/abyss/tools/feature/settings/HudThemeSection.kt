package com.abyss.tools.feature.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.designsystem.theme.hud.HudDecor
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens

/**
 * N-UI-008 · 深渊 HUD 独立主题控制器（SharedPreferences + Compose 状态
 * 直读直写，与 [SettingsRepository] 同范式 —— 手动 DI，app 壳构造单例注入
 * ServiceRegistry）。
 *
 * 隔离裁决（§0 / AC-10）：**独立 pref 文件 + 独立 key** —— 与既有
 * `abyss_settings` 物理隔离，不参与既有配置迁移 / 重置 / 互斥裁决逻辑；
 * 开关翻转对既有配置区（图标 / 指示器 / 玻璃 / 动态取色 / M3 字阶形状）
 * 零字节写入。旧版本升级后默认关闭，无需数据迁移。
 */
class HudThemeController(context: Context) {

    /** 独立 pref 文件（不与 abyss_settings 共存储，§0「不写共享存储」）。 */
    private val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    private var _hudEnabled by mutableStateOf(prefs.getBoolean(KEY_HUD_ENABLED, false))

    private var _hudMotion by mutableStateOf(HudMotion.parse(prefs.getString(KEY_HUD_MOTION, null)))

    /** 深渊 HUD 独立开关（默认 false —— 附录 B 未决项 1 裁决）。 */
    var hudEnabled: Boolean
        get() = _hudEnabled
        set(value) {
            _hudEnabled = value
            prefs.edit().putBoolean(KEY_HUD_ENABLED, value).apply()
        }

    /** 动效四档（独立 pref；fail-closed 解析回落 FULL）。 */
    var hudMotion: HudMotion
        get() = _hudMotion
        set(value) {
            _hudMotion = value
            prefs.edit().putString(KEY_HUD_MOTION, value.key).apply()
        }

    companion object {
        private const val PREFS_FILE = "abyss_hud_theme"
        const val KEY_HUD_ENABLED = "theme_hud_enabled"
        const val KEY_HUD_MOTION = "theme_hud_motion"
    }
}

/**
 * N-UI-008 §4 · 设置页「外观」分区独立条目：深渊 HUD 开关 + 动效四档 +
 * 内嵌小预览卡（附录 B 未决项 2 裁决：条目内嵌预览，不新增页面、不读写
 * 其它选项）。
 *
 * 与「单色界面 / 赛博朋克2077」并列且**不互斥、不联动、不重置**（§4）：
 * 本卡只读写 [HudThemeController] 自有键，对既有设计选项零触碰；预览色
 * 消费 core:designsystem 的 HudTokens 冻结令牌（调色板层静态语义色，
 * ui_token_lint T1 豁免面），非硬编码色值。
 */
@Composable
fun HudThemeCard(controller: HudThemeController) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "深渊 HUD",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "独立旁路皮肤 · 红黑战术观感 · 不联动既有选项",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = controller.hudEnabled,
                onCheckedChange = { controller.hudEnabled = it },
            )
        }
        if (controller.hudEnabled) {
            Spacer(Modifier.size(12.dp))
            Text(
                text = "动效 // MOTION",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HudMotion.entries.forEach { motion ->
                    FilterChip(
                        selected = controller.hudMotion == motion,
                        onClick = { controller.hudMotion = motion },
                        label = {
                            Text(
                                text = motion.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            HudPreviewPanel(controller.hudMotion)
        }
    }
}

/**
 * 内嵌小预览卡：hud 底色 + 切角描边 + 栅格纹理 + 等宽战术微码 —— 预览即
 * 所得（令牌同源）；装饰微码不进 strings.xml、不参与朗读（§2.3）。
 */
@Composable
private fun HudPreviewPanel(motion: HudMotion) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(HudShapes.cutMediumShape())
            .background(HudTokens.Bg)
            .border(1.dp, HudTokens.Stroke, HudShapes.cutMediumShape())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = HudDecor.MICROCODE,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                color = HudTokens.TextDim,
            )
            Text(
                text = HudDecor.ZONE_ACTIVE,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                color = HudTokens.Amber,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${HudDecor.LINK} · ${HudDecor.READOUT}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                color = HudTokens.Cyan,
            )
            Text(
                text = motion.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                color = HudTokens.Text,
            )
        }
    }
}
