package de.robv.android.xposed

/**
 * Xposed API 源码桩 —— **仅供编译期使用**。
 *
 * 本桩不打包进 APK：运行时由 LSPatch / LSPosed 在目标进程内提供真实的
 * `de.robv.android.xposed` 类。
 *
 * 「按包加载」回调（真实 API：`IXposedHookLoadPackage`）：框架在目标进程
 * 绑定应用之前回调一次，模块在此安装方法 Hook。
 */
interface IXposedHookLoadPackage : IXposedMod {

    /** 与真实 API 一致：允许抛出任意 Throwable（由框架记录，不杀宿主）。 */
    @Throws(Throwable::class)
    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam)
}
