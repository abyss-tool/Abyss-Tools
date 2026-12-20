import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// N-SBAR-001 M0 · :core:statusbar —— 状态栏调整控制的纯 JVM 决策内核。
// 纪律（ARC-008 / ADR-006 / ADR-021）：
//  1) 纯 JVM：零 Android 依赖，`./gradlew :core:statusbar:test` 可在无 SDK 环境直测；
//  2) 只依赖 :core:common（SemVer / Capability）—— 契约版本比较只用 SemVer，
//     禁手写 split(".")；启动方式的权限位复用 Capability 单一事实源；
//  3) 不依赖 :core:shell（Android library，纯 JVM 模块不可消费）—— 生效范围
//     以本模块的 LaunchScope 表达，Android 侧再映射到 SHL-009 的 EffectScope。
// JSON 沿用仓内既有解析方式（kotlinx.serialization，与 core:common 同款
// 版本目录坐标，非新增依赖）：DC-023 · abyss-statusbar-v1 契约。
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
