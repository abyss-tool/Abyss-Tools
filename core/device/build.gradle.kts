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
    // P5 档案信任链（DC-027 §5）：minisign detached 验签消费 core:common 的
    // MinisignVerifier（纯 JVM 单向——core:common 零回依赖；ChannelSignatureVerifier
    // 信任根事实源不动，档案域信任键集独立注入）
    implementation(project(":core:common"))

    // P5 档案链：StateFlow 扇出 + 刷新互斥（suspend refresh）
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
