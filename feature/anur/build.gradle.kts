import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// anurjs 模块生态的 Android 落地层（FEAT-048）。
//  - 依赖 core:anur（纯 JVM 的规范与运行时）、core:shell（特权命令通道）、
//    core:common（诊断）；
//  - 编排层（AnurModuleRepository / 宿主 API 实现）保持零 Android 依赖，可纯 JVM 单测；
//    Android 触点（Toast / 震动 / 通知 / 铃声 / WorkManager）集中在平台执行器与 Worker。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.anur"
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
    implementation(project(":core:anur"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem")) // SectionHeader / StatusChip
    implementation(project(":core:shell"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 纪律：只用 material-icons-core 已有图标（Search / ArrowDropDown），不引 extended
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose) // SAF 文件选择（rememberLauncherForActivityResult）
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.rhino)
    testImplementation(libs.eddsa)
}
