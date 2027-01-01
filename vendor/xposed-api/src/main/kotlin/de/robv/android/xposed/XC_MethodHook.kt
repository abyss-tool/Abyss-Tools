package de.robv.android.xposed

/**
 * Xposed API 源码桩 —— **仅供编译期使用**。
 *
 * 本桩不打包进 APK：运行时由 LSPatch / LSPosed 在目标进程内提供真实的
 * `de.robv.android.xposed` 类。
 *
 * 方法 Hook 回调基类（真实 API：`XC_MethodHook`，真实类为 abstract 且带
 * 无参 / int priority 两个构造）。本仓库只用无参构造 + before / after 两个
 * 回调；真实类中这两个方法为 protected，桩声明为 public open —— 子类以
 * public 覆盖 protected 在 JVM 层合法（可见性只允许放宽）。
 */
abstract class XC_MethodHook {

    open fun beforeHookedMethod(param: MethodHookParam) {}

    open fun afterHookedMethod(param: MethodHookParam) {}

    class MethodHookParam {
        /** 被 Hook 方法的 this（真实 API 为 public 实例字段，故用 @JvmField）。 */
        @JvmField var thisObject: Any? = null

        /** 被 Hook 方法的实参数组（同上）。 */
        @JvmField var args: Array<Any?> = emptyArray()
    }
}
