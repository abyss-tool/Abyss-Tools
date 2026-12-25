// SQLite 查看器（N-SQLV-001）—— 只读浏览为主：SAF 选档 / 文件管理器移交开
//   .db/.sqlite，分块拷贝到 cacheDir/sqllab/<id>/ 工作副本（SHA-256 指纹登记），
//   平台 SQLiteDatabase OPEN_READONLY 打开；SQL 控制台只读裁决（非 SELECT/PRAGMA
//   一律拒绝，含注释与多语句伪装用例）；就地编辑为显式高级模式（二段确认 +
//   源指纹校验 + 写回后二次读回）；>128MB 摘要模式；CSV 导出。纯 JVM 只读
//   裁决可单测；零 shell 零网络（shell 来源经文件管理器分块拷贝后移交）。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.sqllab"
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
    // 纪律：只用 material-icons-core 已有图标，不引 extended。
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
