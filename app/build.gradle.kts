import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
        alias(libs.plugins.kotlin.compose)
    // ADR-026：AppFunctions（Android MCP）元数据由 KSP 生成——本仓唯一的 KSP 使用点，见 AGENTS.md 模块纪律 5 的例外说明
    alias(libs.plugins.ksp)
}

// ── 版本单一事实源：AppInfo.kt（评审 #13）────────────────────────────
// build.gradle.kts 不再持有版本字面量 —— 从 core/common 的 AppInfo.kt 推导
// （正则解析 const），升版只改 AppInfo 一处；发布流水线与
// tools/validate_manifests.py 同源校验，彻底消灭「三处同步」。
val appInfoFile = rootProject.file("core/common/src/main/kotlin/com/abyss/tools/core/common/AppInfo.kt")
val appInfoVersionName = Regex("""VERSION_NAME:\s*String\s*=\s*\"([^\"]+)\"""")
    .find(appInfoFile.readText())?.groupValues?.getOrNull(1)
    ?: throw GradleException("AppInfo.kt 解析失败：VERSION_NAME 缺失（$appInfoFile）")
val appInfoVersionCode = Regex("""VERSION_CODE:\s*Int\s*=\s*(\d+)""")
    .find(appInfoFile.readText())?.groupValues?.getOrNull(1)?.toInt()
    ?: throw GradleException("AppInfo.kt 解析失败：VERSION_CODE 缺失（$appInfoFile）")

android {
    namespace = "com.abyss.tools"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.abyss.tools"
        minSdk = 26
        // ── targetSdk 钉 28：深渊工具的内核是终端/脚本执行（Termux 血统）────
        // targetSdk ≥ 29 的 app 运行在 SELinux untrusted_app_29+ 域，Android 10
        // 起该域禁止执行 app_data_file（W^X 强制），内置终端与 Python 引擎
        // 将不可用。Termux 至今钉 targetSdk 28 正是同因。本项目经 GitHub
        // Releases 侧载分发，不受 Play targetSdk 政策约束。
        targetSdk = 28
        versionCode = appInfoVersionCode
        versionName = appInfoVersionName

        // ── N-ENG-002（P8-F）：仪器化测试基线 —— AndroidX Test 运行器 ──────
        // androidTest 源集（app/src/androidTest）由此获得 srcDir 与测试 APK
        // 装配（assembleDebugAndroidTest）；connectedDebugAndroidTest 在真实
        // 设备 / 模拟器上执行。被测 debug / release APK 零改动：测试依赖全部
        // 以 androidTestImplementation 落入测试 APK，不进发行包。
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 转义反斜杠与引号，防止 Secret 内容破坏字面量（#506）
        val oauthClientId = (System.getenv("GITHUB_OAUTH_CLIENT_ID") ?: "").replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "GITHUB_OAUTH_CLIENT_ID", "\"$oauthClientId\"")
    }

    // ── 发布签名（v0.6.0 起口令与 keystore 出库，经机密注入）────────────
    // 供给链：CI 由 GitHub Actions secrets（ABYSS_KEYSTORE_B64 解码到临时
    // 文件 + ABYSS_KEYSTORE_PASSWORD / ABYSS_KEY_ALIAS / ABYSS_KEY_PASSWORD
    // 环境变量）；本地构建用 local.properties 的 abyssKeystoreFile /
    // abyssKeystorePassword / abyssKeyAlias / abyssKeyPassword 或同名环境变量。
    //
    // ⚠ 诚实声明（历史风险，有意取舍）：v0.5.0 期间 jks 与口令曾入库公开，
    //   理论上应视为已泄露并轮换 —— 但轮换会破坏「指纹恒定 → 覆盖安装 /
    //   补丁更新链」导致存量用户卸载重装。当前决策：保持 meng411722 身份
    //   不轮换（指纹硬校验见 install/PublisherSignatures.PINNED_SHA256），
    //   未来若轮换走 docs/SECURITY.md 迁移路径。
    val releaseKeystoreFile = (project.findProperty("abyssKeystoreFile") as String?)
        ?: System.getenv("ABYSS_KEYSTORE_FILE")
    val releaseStorePassword = (project.findProperty("abyssKeystorePassword") as String?)
        ?: System.getenv("ABYSS_KEYSTORE_PASSWORD")
    val releaseKeyAlias = (project.findProperty("abyssKeyAlias") as String?)
        ?: System.getenv("ABYSS_KEY_ALIAS") ?: "meng411722"
    val releaseKeyPassword = (project.findProperty("abyssKeyPassword") as String?)
        ?: System.getenv("ABYSS_KEY_PASSWORD")

    // 材料缺失（fork PR / 未配机密）：release 构建降级为未签名产物 ——
    // 编译门禁照常生效，发布门禁由 release.yml 的指纹校验兜底（主仓必有机密）。
    val releaseSigningReady = releaseKeystoreFile != null && file(releaseKeystoreFile).exists() &&
        !releaseStorePassword.isNullOrBlank() && !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(releaseKeystoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                // minSdk 26：v2/v3 全覆盖，v1 仅为 < Nougat 老系统（评审 #14）
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (releaseSigningReady) signingConfigs.getByName("release") else null
            // R8 混淆收编留待 v0.2 发布流水线（先保证签名通道可验证）
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        // targetSdk=28 是刻意工程决策（Termux 同款：untrusted_app_29+ 域的
        // W^X 强制会击杀终端 / Python 引擎的 execve）。本项目经 GitHub
        // Releases 侧载分发，不受 Play targetSdk 政策约束 —— 该检查项
        // 对本渠道语义不适用，显式关闭（其余 lint 门禁照常生效）。
        disable += "ExpiredTargetSdkVersion"
    }

    // ── Android 15/16 适配声明 ────────────────────────────────────────────
    // 16KB page size（Android 15 起部分设备强制）：本仓主壳无任何 native
    // 库（纯 Kotlin/Compose，依赖链亦无 .so），自动满足 16KB 对齐要求；
    // 显式声明 useLegacyPackaging=false 前向兼容（未来引入 .so 时，AGP
    // 会按 16KB 对齐标准打包，见 docs/ANDROID_COMPAT.md 适配矩阵）。
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // GitHub OAuth Client ID（公开信息）：CI 从仓库 Secret 注入；本地 / 未配置回落常量
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // ADR-026 AppFunctions（Android MCP）：把深渊工具登记为设备上的代理工具提供者；
    // 元数据由 KSP 处理器从 @AppFunctionDeclaration 生成（编译期，不引入运行时反射）
    implementation(libs.androidx.appfunctions)
    ksp(libs.androidx.appfunctions.compiler)

    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:device")) // N-DPR-001 FR-008：设备读数模型 + 组合层（P3）
    implementation(project(":core:preview")) // N-FPV-010：预览入口（分享面板）
    implementation(project(":core:appearance")) // ARC-013：AbyssRoot 背景层 + LocalAppearanceSettings 注入
    implementation(project(":core:wallpaper-bridge")) // N-WP-008 M0：T0 透传（FLAG_SHOW_WALLPAPER）+ T1 语义色接线
    implementation(project(":core:update"))
    implementation(project(":core:github")) // GitHub 登录 / 反馈（ServiceRegistry 装配）
    implementation(libs.okhttp) // GitHub OAuth 客户端
    implementation(project(":core:plugin"))
    implementation(project(":core:shell"))
    implementation(project(":core:privilege"))
    implementation(project(":core:linux-runtime"))
    implementation(project(":plugin-sdk:plugin-api"))
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:navhub"))
    implementation(project(":feature:plugins"))
    implementation(project(":feature:disguise"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:appmgr"))
    implementation(project(":feature:shizukukit"))
    implementation(project(":feature:qrcraft"))
    implementation(project(":feature:polyglot")) // FEAT-048：Polyglot 生成器（高级实验性）
    implementation(project(":feature:blueprint"))
    implementation(project(":feature:island"))
    implementation(project(":feature:statusbar")) // N-SBAR-001：状态栏调整控制
    implementation(project(":feature:wallpaper"))
    // ── v0.8.0 大内置化模块群 ──────────────────────────────────────────
    implementation(project(":feature:terminal"))
    implementation(project(":feature:sandbox"))
    implementation(project(":feature:media"))
    implementation(project(":feature:netaudit"))
    implementation(project(":feature:logcat")) // N-LOG-001：Logcat 查看器
    implementation(project(":feature:debloat")) // N-DBL-001：预装应用清理
    implementation(project(":feature:cleaner")) // N-CLN-001：存储清理
    implementation(project(":feature:imagelab")) // N-IMG-001：图像实验室
    implementation(project(":feature:appupdate")) // N-AUPD-001：应用更新跟踪器
    implementation(project(":feature:lantransfer")) // N-LSND-001：局域网互传（LocalSend v2 兼容）
    implementation(project(":feature:archivelab")) // N-ZIP-001：压缩档实验室
    implementation(project(":feature:clipboard")) // N-CLP-001：剪贴板历史
    implementation(project(":feature:filemgr")) // N-FM-001：文件管理器（双通道 · 快速环境 · 回收站）
    implementation(project(":feature:elflab")) // N-ELF-001：ELF 静态检查器
    implementation(project(":feature:sysprobe")) // N-PMON-001：进程监视器
    implementation(project(":feature:setedit")) // N-SETE-001：SetEdit 系统设置编辑器
    implementation(project(":feature:sqllab")) // N-SQLV-001：SQLite 查看器
    implementation(project(":feature:weblab")) // N-WPV-001 + N-HFS-001：网页预览工作室 / HTTP 文件服务器
    implementation(project(":feature:filecrypt")) // N-ENCR-001：文件加密
    implementation(project(":feature:uianalyzer")) // N-UIA-001：UI 层级分析
    implementation(project(":feature:picklab")) // N-COLP-001：取色器
    implementation(project(":feature:mcplab")) // N-MCP-001：MCP 能力服务
    implementation(project(":feature:backup"))
    implementation(project(":feature:syspower"))
    implementation(project(":feature:widgets"))
    implementation(project(":feature:privacyguard")) // N-PRV-001：隐私守卫
    implementation(project(":feature:battery")) // N-BAT-001：电池与性能
    // N-BG-001 §3.2（第 33 / 34 个模块）：动态背景族 —— 双平面播放 / 采样解耦、
    // SAF 导入 / DC-014 清单、.mpkg 解包与轻量互动（零新增第三方依赖坐标）。
    implementation(project(":feature:background")) // N-BG-001~004：动态背景与系统壁纸桥
    implementation(project(":feature:interactive")) // N-BG-005：.mpkg 解包 + 轻量互动
    // N-DL-001（第 35 个模块）：多线程下载器（Range 分块 / 双文件持久化 / 完成断言）
    implementation(project(":feature:downloader"))
    // FEAT-048 anurjs 模块生态（ANUR-1）：仓库 / 平台执行器 / 回滚心跳 / 间隔触发，
    // UI 入口在液态玻璃导航栏第 5 个标签「脚本」（AnurScreen / AnurRegistry 装配见 ServiceRegistry）。
    implementation(project(":feature:anur"))
    implementation(project(":core:anur")) // AnurAvailability 直接引用（能力可用性探测）

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    // U2 收口③（M3E 改版 §5 导航壳行）：中/宽屏自适应导航（BOM 管版本）
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    // ARC-011（v0.10.2）：Dhizuku 公开 API —— 仅 app/privilege/DhizukuBridge 一处调用
    implementation(libs.dhizuku.api)

    // ── N-UI-004 P1：分页过渡壳桥接层三坐标（D6 裁决）──────────────────────
    // 仅 :app 消费；26 个 feature 模块零引用（接口隔离：PagerTabContract /
    // NavLinkController 不暴露 View 类型）。flag（PAGING_BRIDGE_V1）默认关
    // 时 View 树不 inflate、三坐标不参与运行期；删依赖即回退（ADR-018 §7）。
    implementation(libs.androidx.viewpager2) // VP2 + FragmentStateAdapter
    implementation(libs.androidx.fragment.ktx) // FragmentActivity 宿主 + ViewTree*Owner 接线
    implementation(libs.google.material) // BottomNavigationView + Theme.Abyss.Paging 母体

    // N-UI-009 §9.1：app 模块首个 JVM 单测源集（AbyssNavigationStateTest ——
    // 返回栈序列化 / 恢复 / 主题切换前后 token 一致性纯函数验收）。仅 JUnit，
    // 不引 Robolectric（compose runtime snapshot 在 JVM 上原样可用）。
    testImplementation(libs.junit)

    // ── N-ENG-002（P8-F）：仪器化测试（androidTest 源集）──────────────────
    // AppLaunchSmokeTest 等真机 / 模拟器用例：启动冒烟 + 首启引导门。版本全部
    // 经 libs.versions.toml 登记（AndroidX Test 稳定线 + BOM 管辖的 Compose
    // ui-test），与 AGP 9.1.1 / Kotlin 2.5.0 / compileSdk 37 现有约束兼容，
    // 不触碰任何既有依赖版本。不显式声明 Espresso（本仓 UI 为 Compose，语义断言走
    // Compose ui-test，其传递带入的 espresso-core 只进测试 APK；平台无障碍树复核经
    // UiAutomation）与 ui-test-manifest（用例直接拉起真实 MainActivity，不需要测试
    // 专用空 Activity，debug APK 清单零变化）。
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
        // DL-029 工作包 B：无线调试设置页 UI 自动化（本机自连矩阵——读配对码/开关；仅测试 APK）
        androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.junit)
}
