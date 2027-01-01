import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// N-SBX-001（B1）：Xposed API 源码桩模块 —— 纯 JVM（无 Android 插件），写法对齐
// core/common 的 kotlin.jvm 形态。本模块只产出编译期类路径（消费方一律
// compileOnly），不打包进任何 APK：运行时由 LSPatch / LSPosed 在目标进程内
// 提供真实的 de.robv.android.xposed 类。
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // 签名钉死单测（XposedApiStubTest）：桩与真实 Xposed API 的二进制形态
    // （public 字段 / static 方法 / 返回类型）必须逐项一致，否则模块在目标
    // 进程内会在链接期抛 NoSuchFieldError / NoSuchMethodError。
    testImplementation(libs.junit)
}
