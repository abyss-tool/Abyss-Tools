import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// N-SBAR-001 · 状态栏调整控制 Android 落地层（与 feature:island / disguise 模板同构）。
//  依赖方向（单向，越界即门禁红）：:app → :feature:statusbar → :core:statusbar → :core:common。
//  :core:shell 只为 SHL-009 的 ActionRunner / VerifiedAction / EffectStateStore（实验性的
//  系统图标黑名单经 ShellGateway 下发 + 读回断言）；Composable 内零 Shizuku 直调（V3）。
//  零新增第三方依赖坐标（ARC-006 无新增外部依赖纪律）。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.statusbar"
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
    implementation(project(":core:statusbar"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 纪律：只用 material-icons-core 已有图标，不引 extended。
    implementation(libs.compose.material.icons.core)
    // 歌词 SAF 导入：rememberLauncherForActivityResult + OpenDocument
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
