// 文件管理器（N-FM-001）—— 三通道文件中枢：SAF 共享存储（零权限）+ Shizuku shell
//   全域（只读为主，白名单前缀可写，写路径红名单 WriteGuard 拒绝 /proc /sys 等）+
//   本应用目录直达；双栏自适应、面包屑导航；快速环境（N-QENV-001）与回收站
//   （N-RECV-001）为本模块子功能。与 cleaner 同构（Shizuku 型工具），SAF 遍历
//   纪律对齐 archivelab（裸 DocumentsContract，不引 androidx.documentfile）。
// 仓库纪律注意：kotlin.serialization 插件 + kotlinx-serialization-json 仅为回收站
//   meta.json 持久化（clipboard 的 history.json 同款先例）。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.abyss.tools.feature.filemgr"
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
    // 纪律：只用 material-icons-core 已有图标（ArrowBack/Refresh/Search 等），不引 extended。
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // 文件管理器引擎层：zip 读写用 zip4j（加密 zip 的 ZipCrypto / AES 读取），
    // tar / tar.gz / tar.bz2 / tar.xz / 7z 读取用 commons-compress，xz 解码复用
    // 仓库既有的 org.tukaani:xz（与 archivelab 同一套坐标与版本，理由见版本目录注释）。
    implementation(libs.zip4j)
    implementation(libs.commons.compress)
    implementation(libs.xz)

    testImplementation(libs.junit)
}
