import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    // FEAT-048 · ANUR-1：清单 / 装机状态 / 回滚票据 / 审计全部走 kotlinx.serialization
    // （与 core:common 同款版本目录坐标，非新增依赖）。
    alias(libs.plugins.kotlin.serialization)
}

// 纯 Kotlin（无 Android 依赖）：ANUR-1 模块生态的规格内核。
//  - .anur 包解析（中央目录解析 + 路径 / 炸弹 / 符号链接防护）
//  - 清单校验、哈希清单、作者 Ed25519 验签（复用 core:common 的 Ed25519Verifier）
//  - 能力标签注册表 + 能力网关（声明 / 风险 / 参数强校验 / 路由 / 审计 / 回滚票据）
//  - Rhino 沙箱（每模块独立 Scope + 指令预算 + 截止时间）
// 特权执行不在本模块：core:shell 是带 Shizuku AAR 的 Android 库，由 :feature:anur
// 桥接 ShellGateway 实现 AnurCapabilityExecutor —— 本内核只认纯 Kotlin 契约。
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:common"))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    // Rhino 1.8.1：class major 55，无 API 30+ 调用；只做同步 ES2015 子集，
    // 沙箱纪律见 AnurJsRuntime（initSafeStandardObjects + ClassShutter + 解释执行）。
    implementation(libs.rhino)

    // 测试要「造」签名来验证验签链路：签名能力只出现在测试类路径上（与 core:common 同款坐标）
    testImplementation(libs.eddsa)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
