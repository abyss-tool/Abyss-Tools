// 侧载应用更新跟踪器（N-AUPD-001）—— 从 GitHub Releases 直接获取已装应用的更新。
// 分层：纯 JVM 内核（Release 解析 / 版本裁决 / 资产择优 / 清单编解码 / URL 白名单 /
// HttpURLConnection 传输 / 签名裁决）+ Android 薄层（签名证书读取 / 功能页）。
//
// 依赖口径：
//  - core:common（SemVer / UiState / AppInfo）+ core:designsystem（UiState 纪律组件）；
//  - core:update（FetchHostPolicy 拉取域白名单 / Digests / ApkInstallGateway）——
//    白名单、摘要、安装通道全部复用既有实现，不另起一套；
//  - kotlinx-serialization：GitHub Release JSON 与 sources.json 的解析，仓内既有惯用
//    方式（与 core:update、feature:backup 同款版本目录坐标，非新增第三方库）。
//  - 不依赖 core:shell：本功能零 Shizuku 诉求（安装走系统 PackageInstaller 确认页）。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.abyss.tools.feature.appupdate"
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
    implementation(project(":core:update"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 纪律：只用 material-icons-core 已有图标（Refresh / Add / Delete / OpenInNew 等），不引 extended。
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
