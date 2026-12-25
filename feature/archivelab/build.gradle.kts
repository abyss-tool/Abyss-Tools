// N-ZIP-001 · 压缩档实验室（第 50 个 Gradle 模块）：纯 JVM 内核（魔数嗅探 /
// 条目安全闸 / 解压预算账本 / 读写编排）+ 功能页（SAF 选档，零权限，双壳接线
// AbyssRoot / PagingTabContent）。
//
// 依赖纪律：
//  1) 第三方只引两个 Apache-2.0 纯 Java 库（commons-compress / zip4j），许可与
//     选型理由登记在 gradle/libs.versions.toml；不引 junrar / 7-Zip-JBinding /
//     zstd-jni（RAR 与 zstd 明示不支持）；
//  2) xz 解码复用仓库既有 org.tukaani:xz（core:update 已在用），零新坐标；
//  3) 零 Shizuku / 零 shell：纯本地文件操作，不依赖 core:shell；
//  4) SDK 整组红线（ADR-003）：minSdk 26 / compileSdk 37，不单独升降；
//  5) 图标只用 material-icons-core 已有图标，不引 extended。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
        alias(libs.plugins.kotlin.compose)
        alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.abyss.tools.feature.archivelab"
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
    // 纪律：只用 material-icons-core 已有图标（ArrowBack/Share/Add/Close/Lock 等），不引 extended。
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json) // N-PWV-001：密码库 vault.bin JSON 契约

    // N-ZIP-001：两个 Apache-2.0 压缩库 + 既有 xz 解码器（理由见版本目录注释）
    implementation(libs.commons.compress)
    implementation(libs.zip4j)
    implementation(libs.xz)

    testImplementation(libs.junit)
}
