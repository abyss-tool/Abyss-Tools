import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
        alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.disguise"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:shell"))
    // N-SBAR-002：信号伪装覆盖层与状态栏调整覆盖层同区域，共用纯 JVM 的
    // OverlayOwnerGate 做单活所有权（只依赖内核模块，feature 之间不互相依赖）；
    // 零新增第三方依赖坐标。
    implementation(project(":core:statusbar"))

    // N-SBX-001（B1/B3）：机型伪装注入模块入口（ModelSpoofModule）的编译期类路径。
    // compileOnly —— Xposed API 只是源码桩，不进 APK；真实类由 LSPatch / LSPosed
    // 在目标进程内提供。本模块同时承载宿主侧 UI 与注入引擎，注入引擎三个文件
    // （BuildFieldOverride / ModelInjectPlan / ModelSpoofModule）不得引用 Compose。
    compileOnly(project(":vendor:xposed-api"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    // v0.11.0：DisguiseBootPolicy 决策内核纯 JVM 单测（模块首个测试源集）。
    testImplementation(libs.junit)
    // SHL-008：ThresholdReplayCoordinator 挂起函数单测（runTest 虚拟时钟）。
    testImplementation(libs.kotlinx.coroutines.test)
}
