import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// FEAT-047 · Polyglot 生成器：与 feature:qrcraft 模板同构。
// 差异：
//  1) 无第三方依赖 —— ZIP 解析 / 偏移修正 / 双轨检测全部自研（纯 JVM 内核），
//     不引 commons-compress，避免把「解析器容错」误当成产物合法；
//  2) 不依赖 core:common —— 无远端数据 / UiState 诉求，工具目录由宿主登记；
//  3) 不依赖 core:shell —— 纯本地文件操作，零 Shizuku。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.polyglot"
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
    // 共享组件（SectionHeader / AbyssCard / InfoRow / StatusChip），色彩由 AbyssTheme 派生
    implementation(project(":core:designsystem"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
