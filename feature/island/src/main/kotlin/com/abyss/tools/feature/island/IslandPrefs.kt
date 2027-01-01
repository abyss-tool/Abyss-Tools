package com.abyss.tools.feature.island

import android.content.Context
import android.content.Intent
import com.abyss.tools.core.designsystem.theme.PresetSwatches
import android.content.SharedPreferences
import android.os.BatteryManager
import androidx.compose.ui.graphics.Color

/**
 * 灵动岛共享值类型与持久化：
 *  - [IslandPrefs] 配置（外观：球大小 / 透明度 / 主题色；行为：三个手势动作 /
 *    显示内容 / 贴边半隐藏），SharedPreferences "island_prefs" 单一数据源 ——
 *    功能页写入、Service 监听同源实时重绘；
 *  - [BallAction] 手势可绑定的动作；[BallContent] 球体可显示的内容模式；
 *  - [IslandPrefsCodec] 配置 ↔ 键值表的纯 Kotlin 编解码（JVM 可测：旧版本
 *    缺键、坏类型、越界值全部兜底，不崩溃、不带入渲染）；
 *  - [IslandColorPreset] 预设主题色（避开蓝紫：深渊青 / 暖橙 / 绯红 / 墨绿）；
 *  - [BatteryInfo] 真实电量读数（系统电池广播解析，禁止假数据）。
 */
internal data class IslandPrefs(
    /** 球直径（dp），44..72。 */
    val ballSizeDp: Int,
    /** 球体不透明度，0.5..1.0。 */
    val ballAlpha: Float,
    /** 球体主题色预设。 */
    val ballColor: IslandColorPreset,
    /** 单击动作。 */
    val tapAction: BallAction = BallAction.OPEN_PANEL,
    /** 双击动作。 */
    val doubleTapAction: BallAction = BallAction.TOGGLE_CONTENT,
    /** 长按动作。 */
    val longPressAction: BallAction = BallAction.OPEN_APP,
    /** 球体显示内容。 */
    val contentMode: BallContent = BallContent.NET_SPEED,
    /** 松手吸边后是否滑出屏幕一半。 */
    val edgeHide: Boolean = true,
) {
    /** 球体实际渲染色（预设色 × 用户透明度）。 */
    fun ballRenderColor(): Color = ballColor.color.copy(alpha = ballAlpha)

    /** 球直径（px），Service 侧窗口定位 / 吸边计算用。 */
    fun ballSizePx(density: Float): Int = (ballSizeDp * density + 0.5f).toInt().coerceAtLeast(1)

    companion object {
        const val PREFS_NAME = "island_prefs"
        const val KEY_BALL_SIZE = "ball_size"
        const val KEY_BALL_ALPHA = "ball_alpha"
        const val KEY_BALL_COLOR = "ball_color"
        const val KEY_TAP_ACTION = "tap_action"
        const val KEY_DOUBLE_TAP_ACTION = "double_tap_action"
        const val KEY_LONG_PRESS_ACTION = "long_press_action"
        const val KEY_CONTENT_MODE = "content_mode"
        const val KEY_EDGE_HIDE = "edge_hide"

        const val SIZE_MIN_DP = 44
        const val SIZE_MAX_DP = 72
        const val ALPHA_MIN = 0.5f
        const val ALPHA_MAX = 1.0f

        /** 默认配置（Service 字段初始化期的哨兵值 —— Service 构造时 baseContext
         *  尚未 attach，不能在字段初始化器里做 SharedPreferences IO，onCreate 再读真值）。 */
        internal val DEFAULT = IslandPrefs(
            ballSizeDp = 56,
            ballAlpha = 0.92f,
            ballColor = IslandColorPreset.ABYSS_TEAL,
        )

        private fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        /** 读取并兜底（旧版本缺键 / 坏类型 / 越界值一律回落默认或夹取，不崩溃）。 */
        fun read(context: Context): IslandPrefs {
            val all = prefs(context).all
            return IslandPrefsCodec.decode { key -> all[key] }
        }

        /** 写回完整配置（新键与旧键一次写齐，旧版本读不到的键会被忽略）。 */
        fun write(context: Context, prefs: IslandPrefs) {
            val editor = prefs(context).edit()
            IslandPrefsCodec.encode(prefs).forEach { (key, value) ->
                when (value) {
                    is Int -> editor.putInt(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is String -> editor.putString(key, value)
                }
            }
            editor.apply()
        }
    }
}

/**
 * 手势可绑定的动作（单击 / 双击 / 长按共用一张表）。
 * [key] 是持久化键值；未知 key 读取时回落默认（枚举改名不崩）。
 */
internal enum class BallAction(val key: String, val label: String) {
    /** 展开 / 收起快捷面板。 */
    OPEN_PANEL("open_panel", "打开面板"),
    /** 拉起宿主应用。 */
    OPEN_APP("open_app", "打开应用"),
    /** 循环切换球体显示内容。 */
    TOGGLE_CONTENT("toggle_content", "切换内容"),
    /** 停止悬浮球服务（在功能页重新打开）。 */
    HIDE_BALL("hide_ball", "隐藏悬浮球"),
    /** 不做任何事。 */
    NONE("none", "无动作"),
}

/** 球体显示内容模式；[next] 供「切换内容」动作循环。 */
internal enum class BallContent(val key: String, val label: String) {
    NET_SPEED("net_speed", "网速"),
    BATTERY("battery", "电量"),
    TIME("time", "时间"),
    MEDIA("media", "媒体"),
    ;

    fun next(): BallContent = entries[(ordinal + 1) % entries.size]
}

/**
 * 配置编解码（纯 Kotlin）：键名是持久化契约，值类型按 [IslandPrefs.write] 写入。
 *
 * decode 的兜底纪律（fail-safe 而非 fail-closed：偏好坏值只影响外观，不该
 * 让悬浮球起不来）：
 *  - 缺键 → 默认值（旧版本 prefs 没有手势 / 内容键）；
 *  - 类型不符（降级安装 / 手工改写）→ 该键回落默认值，其余键照常；
 *  - 数值越界 → 夹取到合法区间；未知枚举 key → 默认项。
 */
internal object IslandPrefsCodec {

    fun encode(prefs: IslandPrefs): Map<String, Any> = mapOf(
        IslandPrefs.KEY_BALL_SIZE to prefs.ballSizeDp.coerceIn(IslandPrefs.SIZE_MIN_DP, IslandPrefs.SIZE_MAX_DP),
        IslandPrefs.KEY_BALL_ALPHA to prefs.ballAlpha.coerceIn(IslandPrefs.ALPHA_MIN, IslandPrefs.ALPHA_MAX),
        IslandPrefs.KEY_BALL_COLOR to prefs.ballColor.key,
        IslandPrefs.KEY_TAP_ACTION to prefs.tapAction.key,
        IslandPrefs.KEY_DOUBLE_TAP_ACTION to prefs.doubleTapAction.key,
        IslandPrefs.KEY_LONG_PRESS_ACTION to prefs.longPressAction.key,
        IslandPrefs.KEY_CONTENT_MODE to prefs.contentMode.key,
        IslandPrefs.KEY_EDGE_HIDE to prefs.edgeHide,
    )

    /** [raw] 按键取原始值（SharedPreferences.all 或测试用的 Map），取不到返回 null。 */
    fun decode(raw: (String) -> Any?): IslandPrefs {
        val d = IslandPrefs.DEFAULT
        return IslandPrefs(
            ballSizeDp = ((raw(IslandPrefs.KEY_BALL_SIZE) as? Number)?.toInt() ?: d.ballSizeDp)
                .coerceIn(IslandPrefs.SIZE_MIN_DP, IslandPrefs.SIZE_MAX_DP),
            ballAlpha = ((raw(IslandPrefs.KEY_BALL_ALPHA) as? Number)?.toFloat() ?: d.ballAlpha)
                .coerceIn(IslandPrefs.ALPHA_MIN, IslandPrefs.ALPHA_MAX),
            ballColor = enumOf(raw(IslandPrefs.KEY_BALL_COLOR), IslandColorPreset.entries) { it.key } ?: d.ballColor,
            tapAction = enumOf(raw(IslandPrefs.KEY_TAP_ACTION), BallAction.entries) { it.key } ?: d.tapAction,
            doubleTapAction = enumOf(raw(IslandPrefs.KEY_DOUBLE_TAP_ACTION), BallAction.entries) { it.key }
                ?: d.doubleTapAction,
            longPressAction = enumOf(raw(IslandPrefs.KEY_LONG_PRESS_ACTION), BallAction.entries) { it.key }
                ?: d.longPressAction,
            contentMode = enumOf(raw(IslandPrefs.KEY_CONTENT_MODE), BallContent.entries) { it.key } ?: d.contentMode,
            edgeHide = raw(IslandPrefs.KEY_EDGE_HIDE) as? Boolean ?: d.edgeHide,
        )
    }

    private fun <E : Enum<E>> enumOf(raw: Any?, entries: List<E>, keyOf: (E) -> String): E? =
        (raw as? String)?.let { key -> entries.firstOrNull { keyOf(it) == key } }
}

/**
 * 预设主题色（4 色，全部避开蓝紫系）。
 *
 * N-UI-002 FR-004：字面色收敛到 core:designsystem 调色板层
 * （PresetSwatches —— 业务页零 hex），本枚举只留 key / label / 引用。
 */
internal enum class IslandColorPreset(val key: String, val label: String, val color: Color) {
    ABYSS_TEAL("abyss_teal", "深渊青", PresetSwatches.IslandAbyssTeal),
    WARM_ORANGE("warm_orange", "暖橙", PresetSwatches.IslandWarmOrange),
    CRIMSON("crimson", "绯红", PresetSwatches.IslandCrimson),
    INK_GREEN("ink_green", "墨绿", PresetSwatches.IslandInkGreen),
}

/**
 * 真实电量读数（ACTION_BATTERY_CHANGED 解析）。
 *
 * @param percent 0..100；-1 = 广播未携带有效 level/scale（诚实显示 "--"，不猜）
 * @param charging 充电中或已充满（BATTERY_STATUS_CHARGING / FULL）
 */
internal data class BatteryInfo(val percent: Int, val charging: Boolean) {

    companion object {
        fun unknown(): BatteryInfo = BatteryInfo(percent = -1, charging = false)

        fun from(intent: Intent): BatteryInfo {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            return BatteryInfo(percent, charging)
        }
    }
}
