// 剪贴板历史（N-CLP-001）—— 纯 JVM 历史内核（环形上限 200 / 连续去重 /
//   置顶排序 / fail-closed JSON 契约）+ 两档捕获（前台 ClipboardManager 监听 /
//   Shizuku 用户服务 shell uid 后台监听）+ 功能页（双壳接线）。
// 与 :feature:shizukukit 同构，差异：
//  1) plugins 增加 kotlin.serialization（history.json 持久化）；
//  2) 依赖增加 kotlinx-serialization-json（version catalog 已有条目，
//     不新增第三方坐标）；
//  3) 用户服务类（ClipboardUserService）由 Shizuku 服务端按类名反射实例化，
//     清单零组件、零新权限。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
        alias(libs.plugins.kotlin.compose)
        alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.abyss.tools.feature.clipboard"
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

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 纪律：只用 material-icons-core 已有图标（ArrowBack / Search / Delete / KeyboardArrowUp / Close），
    // 不引 extended。
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    // 历史持久化（filesDir/clipboard/history.json）
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    // 协调器（ClipboardHub）的串行化与并发事件用虚拟时钟单测。
    testImplementation(libs.kotlinx.coroutines.test)
}
