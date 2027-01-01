package com.abyss.tools.feature.disguise

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_LoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

/**
 * Xposed 模块入口（N-SBX-001 · B3）—— 本应用作为 Xposed 模块被加载进目标 App 进程时的
 * 唯一入口类（assets/xposed_init 指向本类全名；启用方式：LSPatch 把本 APK 嵌入目标
 * APK，或 LSPosed 启用本模块并勾选作用域）。
 *
 * 运行环境纪律：
 *  - 本文件会被加载进**第三方 App 进程**：只引用 android.* / org.json / Xposed API，
 *    绝不引用 Compose / AndroidX UI；
 *  - **任何异常都只写 XposedBridge.log，绝不抛出到宿主进程** —— 模块不能弄崩目标应用；
 *  - 类名与公开无参构造不得改动 / 混淆（xposed_init 按全名反射实例化）。
 *
 * 注入流程（每次 Application 绑定基础 Context 时）：
 *  1. 经宿主 ContentProvider 取当前注入档案 JSON（契约见 [ModelInjectContract]）；
 *  2. [ModelInjectPlan.parse] 决策：schema 不符 / 包名不在 targets / 无字段 → 不注入；
 *  3. [BuildFieldOverride.apply] 反射写入 → 目标进程内逐字段读回比对；
 *  4. 向宿主回报心跳（applied / failed / verified / at），宿主 UI 据此如实显示。
 *
 * 为什么 Hook ContextWrapper.attachBaseContext(Context) 而不是 Application.attach：
 *  前者是公开 SDK 方法（隐藏 API 策略不会拦截），且在 Application.onCreate 之前执行 ——
 *  此时目标应用自己的代码尚未运行，读不到任何真值；Application 是 ContextWrapper 的
 * 直接子类且未覆写该方法，所以 hook 基类方法即可拦到 Application 的绑定。
 */
class ModelSpoofModule : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            XposedBridge.hookAllMethods(
                ContextWrapper::class.java,
                "attachBaseContext",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: XC_MethodHook.MethodHookParam) {
                        injectSafely(param, lpparam.packageName)
                    }
                },
            )
        } catch (t: Throwable) {
            // 决策注释：框架层 hook 失败只记录 —— 宁可本进程不伪装，也不能影响宿主。
            log("hook ContextWrapper.attachBaseContext 失败（${lpparam.packageName}）：${describe(t)}")
        }
    }

    private fun injectSafely(param: XC_MethodHook.MethodHookParam, packageName: String) {
        try {
            // 只处理 Application：Service / Receiver 等其它 ContextWrapper 直接放行
            if (param.thisObject !is Application) return
            val ctx = param.args.getOrNull(0) as? Context ?: return
            // 为什么包名取自实参 ContextImpl：本回调是 beforeHookedMethod，此时
            // attachBaseContext 尚未执行，Application 自身的 mBase 仍为 null ——
            // 读 app.packageName 会 NPE 并被下面的 catch 吞掉，注入将永远不发生。
            if (ctx.packageName != packageName) {
                log("Application 包名 ${ctx.packageName} 与加载包名 $packageName 不符，跳过")
                return
            }
            inject(ctx, packageName)
        } catch (t: Throwable) {
            // 决策注释：注入链路任何异常都止步于此 —— 绝不抛出到目标 App 进程。
            log("机型伪装注入失败（$packageName）：${describe(t)}")
        }
    }

    private fun inject(ctx: Context, packageName: String) {
        val json = fetchProfileJson(ctx)
        if (json == null) {
            log("未取到注入档案（宿主 Provider 不可达或未下发），不注入：$packageName")
            return
        }
        val plan = ModelInjectPlan.parse(json, packageName)
        if (plan == null) {
            log("注入决策为不注入（schema / 目标白名单 / 字段为空）：$packageName")
            return
        }
        val report = BuildFieldOverride.apply(plan.fields)
        // 写入成功 ≠ 生效：在目标进程内逐字段读回，只有读回一致才计入 verified
        val verified = plan.fields.size - BuildFieldOverride.mismatches(plan.fields).size
        val failed = report.failed.size + plan.rejected.size
        log(
            "机型伪装注入完成：$packageName 字段 ${plan.fields.size} 个，" +
                "写入 ${report.applied.size} / 失败 $failed / 读回一致 $verified" +
                (if (report.failed.isNotEmpty()) "，失败明细 ${report.failed}" else ""),
        )
        sendHeartbeat(ctx, packageName, applied = report.applied.size, failed = failed, verified = verified)
    }

    private fun fetchProfileJson(ctx: Context): String? {
        val cursor = ctx.contentResolver.query(
            ModelInjectContract.ACTIVE_URI,
            arrayOf(ModelInjectContract.COLUMN_PROFILE_JSON),
            null,
            null,
            null,
        ) ?: return null
        return cursor.use { c ->
            val index = c.getColumnIndex(ModelInjectContract.COLUMN_PROFILE_JSON)
            if (c.moveToFirst() && index >= 0) c.getString(index) else null
        }
    }

    private fun sendHeartbeat(ctx: Context, packageName: String, applied: Int, failed: Int, verified: Int) {
        try {
            val extras = Bundle().apply {
                putInt(ModelInjectContract.EXTRA_APPLIED, applied)
                putInt(ModelInjectContract.EXTRA_FAILED, failed)
                putInt(ModelInjectContract.EXTRA_VERIFIED, verified)
                putLong(ModelInjectContract.EXTRA_AT, System.currentTimeMillis())
            }
            ctx.contentResolver.call(
                ModelInjectContract.ACTIVE_URI,
                ModelInjectContract.METHOD_HEARTBEAT,
                packageName,
                extras,
            )
        } catch (t: Throwable) {
            // 决策注释：心跳只是回报通道，失败不影响已完成的注入，也不抛到宿主。
            log("注入心跳回报失败（$packageName）：${describe(t)}")
        }
    }

    private fun log(message: String) {
        try {
            XposedBridge.log("[AbyssModelSpoof] $message")
        } catch (t: Throwable) {
            // 决策注释：连日志通道都不可用时无处可写，静默即可（绝不能因打日志抛异常）。
        }
    }

    private fun describe(t: Throwable): String = "${t.javaClass.name}: ${t.message ?: ""}"
}
