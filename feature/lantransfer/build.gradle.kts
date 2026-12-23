import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// 局域网互传（N-LSND-001）—— LocalSend Protocol v2.2 兼容收发端。分层：
//  1) core/ 包是纯 JVM 内核（零 Android import，JVM 可单测）：协议线格式编解码、
//     文件名净化、IPv4 子网枚举、RSA 自签名身份、HTTP/1.1 读写、HTTPS 服务端 /
//     客户端（指纹固定）、接收落盘、多播发现报文；
//  2) Android 层只有三件：生命周期绑定的控制器（页面离开 / 后台即停）、
//     MulticastLock + 网卡枚举、Compose 页面。
// 与 feature:downloader 模板同构（kotlinx-serialization-json 走版本目录）。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.abyss.tools.feature.lantransfer"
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

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 纪律：只用 material-icons-core 已有图标（ArrowBack / Refresh / Close / Add 等），
    // 动作图标经 AbyssIcons（designsystem 映射层）取用，不引 extended。
    implementation(libs.compose.material.icons.core)
    // SAF 多选文件（OpenMultipleDocuments）
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // 页面离开 / 退后台即停服务：LifecycleEventObserver（与 feature:island 同款）
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // 协议 JSON 线格式（LocalSend v2.2 报文），与 core:common 同版本目录坐标
    implementation(libs.kotlinx.serialization.json)

    // zxing core（Apache-2.0）：纯 JVM 二维码编码引擎，用于把分享地址编码成二维码。
    // 与 feature:qrcraft 同坐标同版本（不新增 APK 内的构件，已在依赖树内），
    // 跨 feature 模块不能互相依赖，故在此重复声明。
    implementation("com.google.zxing:core:3.5.4")

    testImplementation(libs.junit)
}
