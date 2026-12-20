package com.abyss.tools.feature.statusbar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.RemoteViews
import com.abyss.tools.core.statusbar.BarContent
import com.abyss.tools.core.statusbar.BarContentBuilder
import com.abyss.tools.core.statusbar.StatusBarContract

/**
 * 桌面小组件（N-SBAR-001 启动方式 · LAUNCHER_WIDGET）。
 *
 * 状态条在启动器上的数据面：主行 + 次行，与覆盖层 / 通知行同一份 [BarContent]。
 * 刷新来源两条：引擎在跑时每分钟推送（受系统小组件限流，不保证精确）；引擎不在时
 * 系统每 30 分钟 `onUpdate` 兜底拉一次（进程被杀后读不到缓存就如实写「未开启」）。
 *
 * 诚实边界：小组件**不能**由应用自行添加到桌面（用户手动添加，`hasInstances` 是
 * 「小组件面已生效」的读回依据）；像素属于启动器，不是系统状态栏。
 */
class StatusBarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        push(context, null, null, enabled = StatusBarPrefs.enabled(context))
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        push(context, null, null, enabled = StatusBarPrefs.enabled(context))
    }

    companion object {

        private const val PUSH_MIN_INTERVAL_MS = 60_000L
        private const val OPEN_REQUEST_CODE = 4311

        @Volatile
        private var lastPushAt = 0L

        fun hasInstances(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            val ids = manager.getAppWidgetIds(ComponentName(context, StatusBarWidgetProvider::class.java))
            return ids != null && ids.isNotEmpty()
        }

        /**
         * 推送内容：`force` 置真绕过节流（启动 / 配置变更时的首帧）；系统每 30 分钟
         * `onUpdate` 兜底拉起时 `content` 为 null，由最近快照重建（进程被杀后如实写「未运行」）。
         *
         * @return 读回结论：没有小组件实例 / 推送失败 = false（启动控制器的读回断言据此判定）。
         */
        fun push(
            context: Context,
            contract: StatusBarContract?,
            content: BarContent?,
            enabled: Boolean,
            force: Boolean = false,
        ): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            val component = ComponentName(context, StatusBarWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids == null || ids.isEmpty()) return false
            val now = System.currentTimeMillis()
            if (!force && now - lastPushAt < PUSH_MIN_INTERVAL_MS) return true
            lastPushAt = now
            val state = StatusBarPrefs.read(context)
            val spec = contract ?: state.contract
            val data = content ?: spec?.let { current ->
                BarContentCache.last?.let { BarContentBuilder.build(current, it) }
            }
            val views = build(context, spec, data, enabled)
            val pushed = runCatching { manager.updateAppWidget(component, views) }
            pushed.onFailure { BarDiagnostics.warn("小组件推送失败：${it.javaClass.simpleName}") }
            return pushed.isSuccess
        }

        private fun build(context: Context, contract: StatusBarContract?, content: BarContent?, enabled: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.statusbar_widget)
            val night =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val colors = BarColors.resolve(contract ?: StatusBarContract(), night)
            val (headline, detail) = when {
                content != null && enabled -> content.headline.ifBlank { " " } to content.detail
                enabled -> "状态栏调整引擎未运行" to "点按重新启动"
                else -> "状态栏调整未开启" to "点按打开功能页"
            }
            views.setTextViewText(R.id.statusbar_widget_headline, headline)
            views.setTextViewText(R.id.statusbar_widget_detail, detail)
            views.setTextColor(R.id.statusbar_widget_headline, colors.text)
            views.setTextColor(R.id.statusbar_widget_detail, colors.text)
            views.setOnClickPendingIntent(R.id.statusbar_widget_root, openIntent(context))
            return views
        }

        private fun openIntent(context: Context): PendingIntent {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            return PendingIntent.getActivity(
                context, OPEN_REQUEST_CODE, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
