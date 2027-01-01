package de.robv.android.xposed

/**
 * Xposed API 源码桩 —— **仅供编译期使用**。
 *
 * 本桩不打包进 APK：运行时由 LSPatch / LSPosed 在目标进程内提供真实的
 * `de.robv.android.xposed` 类。这里只声明本仓库模块入口用到的最小接口面，
 * 签名（名称 / 参数 / 返回类型 / 字段修饰）必须与真实 API 逐项一致。
 *
 * 所有 Xposed 模块的根标记接口（真实 API：`IXposedMod`）。
 */
interface IXposedMod
