package de.robv.android.xposed

/**
 * Xposed API 源码桩 —— **仅供编译期使用**。
 *
 * 本桩不打包进 APK：运行时由 LSPatch / LSPosed 在目标进程内提供真实的
 * `de.robv.android.xposed` 类。
 *
 * 加载包参数（真实 API：`XC_LoadPackage.LoadPackageParam`）。真实类还有
 * isFirstApplication / appInfo / isEnabled 等字段，本仓库只用下面三个，
 * 其余省略 —— 运行时按字段名直接读取，不受省略影响。
 */
class XC_LoadPackage {

    class LoadPackageParam {
        /** 被加载的包名（真实 API 为 public 实例字段，故用 @JvmField）。 */
        @JvmField var packageName: String = ""

        /** 进程名（同上）。 */
        @JvmField var processName: String = ""

        /** 目标应用的 ClassLoader（同上）。 */
        @JvmField var classLoader: ClassLoader? = null
    }
}
