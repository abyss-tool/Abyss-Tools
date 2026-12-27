package com.abyss.tools.feature.plugins

import android.content.Context
import android.content.Intent

/**
 * 独立 APK 插件的拉起入口（统一病毒拦截 v0.12.154 起，插件自带 Material 3 页面，宿主不再内置第二份 UI）。
 *
 * 只认 `getLaunchIntentForPackage`（插件声明的 LAUNCHER 入口）；未安装 / 无入口返回 false，
 * 调用方据此回落到插件承载说明页，绝不谎报已打开。
 */
object PluginAppLauncher {

    /** 病毒拦截插件包名（与 abyss-plugin-virus-guard 的 plugin.json packageName 一致）。 */
    const val VIRUS_GUARD_PACKAGE = "com.abyss.plugin.virusguard"

    fun launch(context: Context, packageName: String): Boolean {
        val intent: Intent = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }
            .getOrNull() ?: return false
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
