package com.abyss.tools.feature.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.hud.HudDecor
import com.abyss.tools.core.designsystem.theme.hud.HudMono
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.hudMonoStyle
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens

/**
 * N-UI-008 · HUD 主题控制器（SharedPreferences + Compose 状态直读直写，
 * 与 [SettingsRepository] 同范式 —— 手动 DI，app 壳构造单例注入
 * ServiceRegistry）。
 *
 * 合并批次（赛博朋克2077 = 深渊HUD主线）：
 *  - 主题开关不再由本控制器持有 —— 「赛博朋克2077」唯一主题卡开关 =
 *    SettingsRepository 的 `theme_cyberpunk` 键（与 mono 经 ThemeFlags
 *    「后开者胜」互斥；存量 `theme_hud_enabled` 键不再读取，迁移语义
 *    「不猜旧值」，与 theme_cyberpunk_skin 先例同构）；
 *  - 本控制器收敛为 **动效四档** 的独立存储（`theme_hud_motion`，独立
 *    pref 文件 abyss_hud_theme —— 动效档是 HUD 自有语义，继续与
 *    abyss_settings 物理隔离）；开启/关闭态零字节写入不变（AC-10）。
 */
class HudThemeController(context: Context) {

    /** 独立 pref 文件（不与 abyss_settings 共存储，§0「不写共享存储」）。 */
    private val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    private var _hudMotion by mutableStateOf(HudMotion.parse(prefs.getString(KEY_HUD_MOTION, null)))

    /** 动效四档（独立 pref；fail-closed 解析回落 FULL）。 */
    var hudMotion: HudMotion
        get() = _hudMotion
        set(value) {
            _hudMotion = value
            prefs.edit().putString(KEY_HUD_MOTION, value.key).apply()
        }

    companion object {
        private const val PREFS_FILE = "abyss_hud_theme"
        const val KEY_HUD_MOTION = "theme_hud_motion"
    }
}

/**
 * N-UI-008 §4 · 设置页「赛博朋克2077」主题卡内嵌小预览卡（合并批次：随
 * HudThemeCard 退役并入 CyberpunkThemeCard，条目内嵌预览裁决不变 —— 不
 * 新增页面、不读写其它选项）。
 *
 * 预览色消费 core:designsystem 的 HudTokens 冻结令牌（调色板层静态语义
 * 色，ui_token_lint T1 豁免面），非硬编码色值。
 */
@Composable
internal fun HudPreviewPanel(motion: HudMotion) {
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
                style = hudMonoStyle(HudMono.Micro),
                color = HudTokens.TextDim,
            )
            Text(
                text = HudDecor.ZONE_ACTIVE,
                style = hudMonoStyle(HudMono.Label),
                color = HudTokens.Amber,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${HudDecor.LINK} · ${HudDecor.READOUT}",
                style = hudMonoStyle(HudMono.Readout),
                color = HudTokens.Cyan,
            )
            Text(
                text = motion.label,
                style = hudMonoStyle(HudMono.Label),
                // §15 去白：标签 = onSurface（随机字色，HUD 作用域派生）。
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
