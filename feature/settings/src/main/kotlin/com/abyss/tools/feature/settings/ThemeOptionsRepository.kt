// 主题可玩选项仓库（主题完全隔离批）：独立 prefs 文件 abyss_theme_options。
// key → choiceId 整表 Compose 快照；读取侧只认主题规格声明过的 key / choiceId
//（坏值丢弃回默认，不猜测）。
package com.abyss.tools.feature.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abyss.tools.core.designsystem.theme.AbyssThemeRegistry
import com.abyss.tools.core.designsystem.theme.ThemeOptionSpec
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues

class ThemeOptionsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("abyss_theme_options", Context.MODE_PRIVATE)

    /** 规格声明的合法域（key → choiceId 集合），fail-closed 过滤存量脏值。 */
    private val known: Map<String, Set<String>> = AbyssThemeRegistry.ALL
        .flatMap { it.options }
        .associate { spec -> spec.key to spec.choices.map { it.id }.toSet() }

    private var _snapshot by mutableStateOf(load())

    /** 当前全部选项值（装配点传给 AbyssTheme；任一键变化即整表替换触发重组）。 */
    val snapshot: ThemeOptionValues
        get() = _snapshot

    private fun load(): ThemeOptionValues {
        val values = HashMap<String, String>()
        known.forEach { (key, ids) ->
            val stored = prefs.getString(key, null)
            if (stored != null && stored in ids) values[key] = stored
        }
        return ThemeOptionValues(values)
    }

    fun choiceOf(spec: ThemeOptionSpec): String = _snapshot.values[spec.key] ?: spec.defaultChoiceId

    fun set(spec: ThemeOptionSpec, choiceId: String) {
        if (spec.choices.none { it.id == choiceId }) return
        prefs.edit().putString(spec.key, choiceId).apply()
        _snapshot = load()
    }

    fun reset(spec: ThemeOptionSpec) {
        prefs.edit().remove(spec.key).apply()
        _snapshot = load()
    }
}
