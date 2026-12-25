// 网页预览工作室（N-WPV-001）+ HTTP 文件服务器（N-HFS-001）—— 开发者工作台域。
//   WPV：WebView 本地工作区预览（零网络红线：shouldInterceptRequest 拦截一切
//   http(s)）、JS 控制台、响应式尺寸档、FileObserver 实时重载（debounce 1s）。
//   HFS：纯 JVM 最小 HTTP/1.1 文件服务内核（lantransfer LsHttp 同源纪律自研，
//   不引第三方 HTTP 库）：token 鉴权 / Range 分块 / 路径穿越拒绝 / 目录极简
//   HTML 转义 / 上传默认关二段确认；生命周期绑定页面可见即运行离开即停。
//   两工具共模块（N-HFS-001 实施期裁决：并入 weblab）；零 shell。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.abyss.tools.feature.weblab"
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
