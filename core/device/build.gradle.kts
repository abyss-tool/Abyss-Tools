import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// 纯 Kotlin（无 Android 依赖）：N-DPR-001 FR-009 要求本模块零 android.* / androidx.*
// 依赖（对齐 :core:privilege 同款 build 形态；ADR-006 / ARC-008 纯 JVM 边界）。
// Android 侧探测实现（Build.* / getprop 双通道）落 :app/.../device（P3 装配批）。
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
