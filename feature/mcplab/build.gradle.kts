// MCP 设备能力服务（N-MCP-001）—— 把设备只读读数以 MCP（JSON-RPC 2.0 over
//   HTTP）受控外联给局域网 AI 客户端：三重闸门 = L0/L1 只读白名单工具表
//   （硬编码，L2+ 一律不进 tools/list）+ 配对码→会话 token（TTL 300s）+
//   速率限制（10 次/分）+ 全量审计（DiagnosticsLog MCP）。默认关闭；开启需
//   确认（免责说明）；页面可见才运行离开即停；仅绑 wlan 接口。协议内核纯
//   JVM 可单测（kotlinx.serialization）；工具执行经 McpTools 抽象注入
//   （平台读数 + ShellGateway L1 白名单命令）。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.abyss.tools.feature.mcplab"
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
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
