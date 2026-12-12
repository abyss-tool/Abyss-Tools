import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// 纯 Kotlin（无 Android 依赖）：N-NXS-002 FR-011 要求本模块零 android.* 依赖、
// 零 AIDL 生成物 —— Android 侧装配一律在 :app/.../nexus 与 :core:shell 的
// 接口后面（ARC-008 / ADR-006 纯 JVM 边界）。
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
