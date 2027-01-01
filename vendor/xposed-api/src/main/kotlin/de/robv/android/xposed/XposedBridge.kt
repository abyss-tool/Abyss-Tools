package de.robv.android.xposed

/**
 * Xposed API 源码桩 —— **仅供编译期使用**。
 *
 * 本桩不打包进 APK：运行时由 LSPatch / LSPosed 在目标进程内提供真实的
 * `de.robv.android.xposed.XposedBridge`。
 *
 * 二进制兼容要点（桩与真实 API 必须逐项一致，否则模块在目标进程内链接期即崩）：
 *  - 真实 API 的两个方法都是 **public static**，所以这里加 `@JvmStatic`：
 *    Kotlin `object` 的普通方法会被编译成 `XposedBridge.INSTANCE.xxx(...)`
 *    实例调用，而真实类没有 INSTANCE 字段 —— 会抛 NoSuchFieldError。
 *  - `hookAllMethods` 返回 `java.util.Set`（Kotlin `Set` 的 JVM 映射），
 *    方法描述符与真实 API 相同。
 *  - 桩方法体一律抛异常：本 APK 自身进程绝不应当调用到它们（模块代码只在
 *    目标进程内、由框架提供的真实类驱动）。
 */
object XposedBridge {

    @JvmStatic
    fun hookAllMethods(
        hookClass: Class<*>,
        methodName: String,
        callback: XC_MethodHook,
    ): Set<java.lang.reflect.Method> = throw RuntimeException("Xposed API stub")

    @JvmStatic
    fun log(text: String): Unit = throw RuntimeException("Xposed API stub")
}
