// 图像实验室（N-IMG-001）—— 纯平台 API 的本地图片处理：选图（SAF）/ 缩放 /
// 格式与质量 / 裁剪 / EXIF 摘要与去除 / 导出分享。与 :feature:netaudit 同构
// （UiState 三态 + 页头复刻 + FileProvider 分享），差异：
//  1) 不依赖 core:shell —— 零 Shizuku、零权限，图片全程不出本机；
//  2) 额外声明 androidx.activity:activity-compose（既有 version catalog 条目，
//     media / qrcraft / polyglot 同款）—— SAF 选图 launcher
//     （rememberLauncherForActivityResult）需要；
//  3) 零第三方库：解码 / 编码 / EXIF 全走 android.graphics 与 android.media，
//     不引 ML Kit、不引任何闭源 SDK（对标 Image Toolbox 的纯 Android API 子集）。
//  testImplementation junit —— 纯 JVM 内核单测（ImageOpsPlanner / ExifSummary /
//  ImageFormats）；Bitmap / ExifInterface 的 Android 部分由真机肉眼验收，不进单测。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
        alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.imagelab"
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
    // UiState 三态（源图加载 / 处理结果 / 导出均走 Loading / Error / Data）
    implementation(project(":core:common"))
    // 共享组件（SectionHeader / InfoRow / LoadingState / ErrorState / EmptyState / LabeledStatusChip）
    implementation(project(":core:designsystem"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 纪律：只用 material-icons-core 已有图标（ArrowBack / Add / Check / Share / Refresh），不引 extended。
    implementation(libs.compose.material.icons.core)
    // SAF 选图（ActivityResultContracts.OpenDocument）
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
