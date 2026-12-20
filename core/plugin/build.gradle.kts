import org.jetbrains.kotlin.gradle.dsl.JvmTarget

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
    api(project(":core:common"))
    api(project(":core:update"))
    api(project(":plugin-sdk:plugin-api"))
    // ADR-020 D-4：会话令牌签发前经归墟授权点裁决（HostGrantGate / SessionAuthMode）。
    // 两侧都是纯 JVM 模块，不引入 Android 依赖（AGENTS.md 模块纪律 5）。
    api(project(":core:privilege"))

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
}
