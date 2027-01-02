package com.abyss.tools.feature.plugins

import android.content.Context
import android.content.Intent
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceRevisionHub
import com.abyss.tools.plugin.api.PluginContract

/**
 * 独立 APK 插件的拉起入口（统一病毒拦截 v0.12.154 起，插件自带 Material 3 页面，宿主不再内置第二份 UI）。
 *
 * 只认 `getLaunchIntentForPackage`（插件声明的 LAUNCHER 入口）；未安装 / 无入口返回 false，
 * 调用方据此回落到插件承载说明页，绝不谎报已打开。
 *
 * N-APR-001 / D-2：拉起 Intent 只带不透明 `EXTRA_APPEARANCE_REVISION`（16 hex
 * 修订号，AppearanceRevisionHub 进程内广播）作为插件**私有缓存索引提示** ——
 * 绝不携带主题 JSON（防伪造 extra 注入色板）；仅对白名单三引擎插件附加，
 * 其他包名零外观载荷。
 */
object PluginAppLauncher {

    /** 病毒拦截插件包名（与 abyss-plugin-virus-guard 的 plugin.json packageName 一致）。 */
    const val VIRUS_GUARD_PACKAGE = "com.abyss.plugin.virusguard"

    /**
     * 打开插件页面的 Intent：优先用插件声明的扩展入口动作（`ACTION_EXTENSION_OPEN`）—— 插件
     * 是装进宿主里用的，不是桌面应用，可以不声明 LAUNCHER 入口；没有扩展入口的旧插件退回
     * 它的启动入口。两者都没有 → null。
     */
    fun openIntent(context: Context, packageName: String): Intent? {
        val targeted = Intent(PluginContract.ACTION_EXTENSION_OPEN).setPackage(packageName)
        val resolves = runCatching {
            context.packageManager.resolveActivity(Intent(targeted.action).setPackage(packageName), 0)
        }.getOrNull() != null
        return (if (resolves) targeted else null)
            ?: runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
    }

    fun launch(context: Context, packageName: String): Boolean {
        val intent: Intent = openIntent(context, packageName) ?: return false
        attachAppearanceHint(intent, packageName)
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    /**
     * N-APR-001 · 外观提示附加（白名单恰三包，A2 门禁锚点）：
     * 修订号为空（宿主尚未发布）时不附加 —— 插件侧按无提示处理（缓存 /
     * BASE 回退），与 Provider 查询语义一致。
     */
    fun attachAppearanceHint(intent: Intent, packageName: String) {
        if (packageName !in AppearanceContract.ALLOWED_PLUGIN_PACKAGES) return
        val revision = AppearanceRevisionHub.revision
        if (revision.isNotEmpty()) {
            intent.putExtra(AppearanceContract.EXTRA_APPEARANCE_REVISION, revision)
        }
    }
}
