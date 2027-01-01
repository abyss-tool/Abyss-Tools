pluginManagement {
    repositories {
        // NIA（android/nowinandroid）同款纪律原本在此对 google() 做 group
        // 过滤；AGP 9.1.1（M3E 改版 U0）的插件类路径含 Google Maven 独有的
        // 再分发构件（org.ow2.asm:asm 9.9 / org.jetbrains.kotlin:kotlin-stdlib
        // 2.2.21 / org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm 1.9.0，
        // CI run #427 实证 Central / Plugin Portal 均无），过滤导致插件解析
        // 失败 —— 故插件解析层放开 google()；下方 dependencyResolutionManagement
        // 的项目依赖纪律保持不动（业务依赖仍只认 Google 系 group）。
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

// NIA 同款前置检查：JDK 不满足直接给人话报错，而不是等 AGP 在配置中期
// 抛晦涩异常（本仓 JDK 17 起步，与 CI setup-java 对齐）。
check(JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_17)) {
    "Abyss Tools requires JDK 17+ (current: ${JavaVersion.current()}). " +
        "Set JAVA_HOME to a JDK 17+ installation. CI reference: .github/workflows/ci.yml (setup-java temurin 17)."
}

rootProject.name = "abyss-tools"

// ── 模块地图 ─────────────────────────────────────────────────────────────
// :app                     主壳：导航图、液态玻璃底栏、服务装配（手动 DI）
// :vendor:backdrop         液态玻璃底层（Kyant0/AndroidLiquidGlass vendored，Apache-2.0）
// :vendor:xposed-api       Xposed API 源码桩（N-SBX-001 机型伪装注入模块的编译期类路径，纯 JVM，不进 APK）
// :core:common             纯 Kotlin：SemVer / UiState / 工具目录 / 渠道常量
// :core:designsystem       M3 主题 + 液态玻璃组件库（GlassSurface / 玻璃底栏）
// :core:appearance         外观背景层（ARC-013：契约 / StackBlurKernel 纯 JVM 内核 + 解码缓存 / AppearanceBackdrop）
// :core:update             补丁更新引擎（version.json/patches.json 客户端 + 补丁应用）
// :core:plugin             插件框架（仓库索引拉取 / 安装器 / 插件补丁通道）
// :core:shell              Shizuku 执行层（伪装四件套 / 内置工具的 adb shell 通道）
// :core:privilege          归墟契约（N-NXS-002：能力面 / 快照 / grant 纯 JVM，零 Android 依赖）
// :plugin-sdk:plugin-api   插件契约（宿主 ↔ 插件共享，含 manifest schema）
// :feature:dashboard       仪表盘
// :feature:navhub          导航（分类工具目录，第一类 = 插件）
// :feature:plugins         插件中心 + 插件详情（安装 AP 框架）
// :feature:disguise        伪装四件套（机型 / 电量 / 信号 / 定位，Shizuku 免 Root）
// :feature:onboarding      首启新手引导（权限申请一站式）
// :feature:settings        设置（含补丁更新入口）
include(":app")
include(":vendor:backdrop")
include(":vendor:xposed-api") // N-SBX-001：Xposed API 源码桩（compileOnly，运行时由 LSPatch / LSPosed 提供真实类）
include(":core:common")
include(":core:github")
include(":core:designsystem")
include(":core:appearance") // ARC-013：外观背景层（自定义背景 + 静态预模糊，纯 JVM 内核 + Android 薄实现）
include(":core:wallpaper-bridge") // N-WP-008 M0：系统壁纸层映射（T0 透传 + T1 语义色；T2 待探针 + ADR-019，M1）
include(":core:update")
include(":core:plugin")
include(":core:shell")
include(":core:privilege")
include(":core:device")      // P2-A：设备识别 + 兼容性裁决纯 JVM 内核（N-DPR-001 / N-DCP-001 / DC-027）
include(":core:anur")      // FEAT-048：ANUR-1 模块生态内核（纯 JVM + Rhino，app 装配 anurRegistry）
include(":core:linux-runtime")
include(":plugin-sdk:plugin-api")
include(":feature:dashboard")
include(":feature:navhub")
include(":feature:plugins")
include(":feature:disguise")
include(":feature:onboarding")
include(":feature:settings")
include(":feature:appmgr")      // 应用管理器（列表 / 冻结 / 隐藏 / 提取 APK / 强停）
include(":feature:shizukukit")  // Shizuku 工具箱（appops / settings / dumpsys 指令面板）
include(":feature:qrcraft")     // 二维码工坊（ZXing 生成 / 相册解析）
include(":feature:polyglot")    // FEAT-047：Polyglot 生成器（高级实验性 · 分级白名单 · 流式拼接 · ZIP 偏移修正 · 双轨检测）
include(":feature:blueprint")   // 任务蓝图 + 自动化编排（JSON 步骤链 + 定时调度）
include(":feature:island")      // 灵动岛与悬浮球（WindowManager overlay）
include(":feature:wallpaper")   // 动态壁纸（WallpaperService 液态玻璃光斑引擎）
// ── v0.8.0 大内置化：原六个重型插件 + 新能力全部内置主壳 ──────────────
include(":feature:terminal")    // 内置终端（Shizuku adb shell 真实执行 + 指令历史）
include(":feature:sandbox")     // 隔离空间（多用户引擎：免 Root 双开 / pm install --user）
include(":feature:media")       // 媒体实验室（MediaExtractor/MediaMuxer 无重编码处理）
include(":feature:netaudit")    // 网络优化（N-NET-002：诊断 / 流量审计 / 优化策略三页签）
include(":feature:backup")      // 备份迁移（APK 库 + zip 导出 + 防护恢复）
include(":feature:syspower")    // 系统控制中心（授权总管 AppOps + pm grant/revoke + 显示/电源）
include(":feature:widgets")     // 组件工坊（黑洞动态时钟桌面组件 + 实时预览）
include(":feature:privacyguard") // 隐私守卫（N-PRV-001：FLAG_SECURE 防截屏 + appops 时序监控）
include(":feature:battery")        // 电池与性能（N-BAT-001：耗电排行 / 后台收编 / 内存信息）
// N-BG-001 §3.2（第 33 / 34 个模块）：自定义动态背景族 ——
//   background = SAF 导入 / DC-014 清单 / poster / 播放面 / 采样面 / 系统壁纸桥
//   interactive = .mpkg 本地解包（N-BG-005）+ 四类轻量互动（TOUCH / GYRO / TIME / POWER）
include(":feature:background")     // 动态背景（N-BG-001~004：双平面播放 / 采样解耦 / 系统壁纸）
include(":feature:interactive")    // 互动壁纸（N-BG-005：.mpkg 解包 + 轻量互动引擎）
// N-DL-001（第 35 个模块）：多线程下载器 —— 纯 JVM 引擎内核（探测 / 块表 /
//   控制文件 / 分级重试 / 三级校验）+ HttpURLConnection 传输 + 前台服务 + 任务页
include(":feature:downloader")     // 多线程下载器（N-DL-001：Range 分块 / 双文件持久化 / 完成断言）

// N-LOG-001（第 44 个模块）：Logcat 查看器 —— 纯 JVM 行级解析内核（-v time
//   形态结构化 + 未识别行原样保留）+ dump 窗口查询编排（零用户输入拼接面）
//   + 功能页（双壳接线：AbyssRoot / PagingTabContent）。
include(":feature:logcat")         // Logcat 查看器（N-LOG-001：dump 窗口 / 级别过滤 / 导出分享）

// N-DBL-001（第 45 个模块）：预装应用清理 —— 纯 JVM 指令编排（pm uninstall -k
//   --user 0 / install-existing，包名白名单 + 核心保护名单）+ 功能页（双壳接线）。
include(":feature:debloat")         // 预装应用清理（N-DBL-001：保留数据移除 / 原样恢复 / 读回验证）

// N-CLN-001（第 46 个模块）：存储清理 —— 纯 JVM 指令编排（ls / find / du / rm / rmdir，
//   路径与包名白名单校验）+ 功能页（双壳接线）。
include(":feature:cleaner")        // 存储清理（N-CLN-001：残留清理 / 空目录 / 占用排行 / 读回验证）
// N-IMG-001（第 47 个模块）：图像实验室 —— 纯 JVM 编排内核（降采样分母 / 目标
//   尺寸换算 / 裁剪几何 / EXIF 摘要 / 体积估算）+ 纯平台 API 位图管线
//   （解码 / 转正 / 裁剪 / 缩放 / 编码，零第三方库、零权限）+ 功能页（双壳接线）。
include(":feature:imagelab")       // 图像实验室（N-IMG-001：缩放 / 格式 / 裁剪 / EXIF / 导出分享）
// N-LSND-001（第 49 个模块）：局域网互传 —— LocalSend Protocol v2.2 兼容收发端。
//   纯 JVM 内核（协议编解码 / 文件名净化 / 自签名身份与指纹固定 / HTTP 收发 /
//   接收落盘 / 多播发现）+ Android 薄层（生命周期绑定控制器 / MulticastLock /
//   Compose 页面）。仅监听局域网地址，页面离开或退后台即停。
include(":feature:lantransfer")    // 局域网互传（N-LSND-001：LocalSend v2 收发 / 分享链接 / 二维码）

// N-FPV-010（第 40 个模块）：文件预览库 —— 以 git subtree 自
//   abyss-tool/Abyss-Tools-Preview（split -P core/preview）合入。
// 契约 / 路由 / 解析三层纯 Kotlin 可 JVM 单测；零网络权限、零第三方解析库。
include(":core:preview")          // 文件预览（N-FPV-001~008 + 010：五层架构 + 四级降级链）

// FEAT-048 anurjs：Android 落地层（安装仓库 / 平台能力执行器 / 回滚心跳 / WorkManager 间隔触发；UI 液态玻璃入口在 :app 接线）
include(":feature:anur")

// N-SBAR-001（状态栏调整控制，ADR-021）：两个模块 —— 决策内核纯 JVM（契约 fail-closed /
//   启动方式注册表 + 兜底状态机 / 网速差分 / 电池几何 / 时钟农历 / LRC 解析），
//   Android 落地层在 :feature:statusbar（覆盖层 / 通知 / 小组件 / 磁贴 / 功能页）。
include(":core:statusbar")
include(":feature:statusbar")

// N-AUPD-001（第 48 个模块）：侧载应用更新跟踪器 —— 纯 JVM 内核（GitHub Release
//   解析 / SemVer 版本裁决 / 资产择优 / sources.json 编解码 / URL 白名单与归属校验 /
//   HttpURLConnection 传输）+ 功能页（签名证书比对后经 ApkInstallGateway 安装）。
include(":feature:appupdate")     // 应用更新跟踪器（N-AUPD-001：GitHub Releases 源 · 签名一致才装）
// N-ZIP-001（第 50 个模块）：压缩档实验室 —— 纯 JVM 内核（魔数嗅探 / Zip Slip
//   与解压炸弹安全闸 / 解压预算账本 / zip·tar·tar.gz·tar.xz·7z·gzip 读写编排）
//   + 功能页（SAF 选档，零权限，双壳接线：AbyssRoot / PagingTabContent）。
//   依赖只有 commons-compress 与 zip4j 两个 Apache-2.0 库（RAR / zstd 不支持）。
include(":feature:archivelab")  // 压缩档实验室（N-ZIP-001：魔数识别 / fail-closed 解压闸 / 密码 zip / 压缩导出）
// N-CLP-001（第 51 个模块）：剪贴板历史 —— 纯 JVM 历史内核（环形上限 200 /
//   连续去重 / 置顶排序 / fail-closed JSON 契约）+ 两档捕获（页面可见时的前台
//   ClipboardManager 监听 / Shizuku 用户服务 shell uid 后台监听，Messenger 通信）
//   + 功能页（双壳接线：AbyssRoot / PagingTabContent）。
include(":feature:clipboard")      // 剪贴板历史（N-CLP-001：前台记录 / 后台记录 / 关键字过滤 / 置顶）
// N-FM-001（第 52 个模块）：文件管理器 —— 三通道文件中枢（SAF 共享存储零权限 +
//   Shizuku shell 全域只读为主 / 白名单前缀可写 + 本应用目录直达），双栏自适应、
//   面包屑导航；纯 JVM 指令编排 / ls·stat·df·find 多 ROM 解析器 / 写路径红名单
//   WriteGuard / 回收站（N-RECV-001，7 天自动清理）+ 快速环境（N-QENV-001，
//   cacheDir 工作区明示系统可清理）；shell 写操作全部走 VerifiedAction 读回断言；
//   功能页（双壳接线：AbyssRoot / PagingTabContent）。
include(":feature:filemgr")        // 文件管理器（N-FM-001：双栏浏览 / 快速环境 / 回收站）
// N-ELF-001（第 53 个模块）：ELF 静态检查器 —— 纯 JVM 解析内核（ELF32/ELF64：
//   ELF 头 / 节区 / 程序头 / 动态依赖 / 符号表 / 重定位 / 交叉引用），零外部
//   依赖净室自研；fail-closed（坏魔数 / class 非法 / 空结构整体拒绝，节名越
//   界局部降级明示）；RELR / ANDROID_REL(A) / SHF_COMPRESSED 如实标注不解析；
//   全程只读随机访问（SAF ParcelFileDescriptor，不落盘暂存）；启发式字面地
//   址扫描明示「非反汇编」。零权限零网络零 shell。
include(":feature:elflab")         // ELF 检查器（N-ELF-001：静态解析 / 符号 / 重定位 / xref）
// N-PMON-001（第 54 个模块）：进程监视器 —— dump 快照语义（页面离开即停，不驻
//   留服务不后台轮询）；ps -A 按表头定位解析 + dumpsys meminfo 分项解析 +
//   /proc/meminfo 总览，坏行跳过计数如实上报；强停走 apply + pidof 读回断言
//   （不可逆动作对齐 N-CLN-001 断言范式，无回滚语义）。
include(":feature:sysprobe")       // 进程监视器（N-PMON-001：列表 / 内存详情 / 强停）
// N-SETE-001（第 55 个模块）：SetEdit 系统设置编辑器 —— system / global / secure
//   三命名空间结构化键值编辑：类型推断 + 差异预览 + VerifiedAction 读回断言与
//   自动回滚（null → delete 回滚语义）；危险键红名单追加确认；哨兵键路由到
//   对应功能页；收藏落 SharedPreferences；纯 JVM 指令面可单测。
include(":feature:setedit")        // 设置编辑器（N-SETE-001：三命名空间 / 断言回滚 / 历史）
// N-SQLV-001（第 56 个模块）：SQLite 查看器 —— .db/.sqlite 拷贝为工作副本
//   （SHA-256 指纹登记）后 OPEN_READONLY 浏览：表结构 / 500 行分页 / 只读 SQL
//   控制台（非 SELECT/PRAGMA 一律拒绝，含注释与多语句伪装）；就地编辑为显式
//   高级模式（工作副本执行 → 源指纹复核 → 写回 → 二次读回校验）；>128 MiB
//   摘要模式；CSV 导出；会话动作写 DiagnosticsLog（SQL_LAB）。纯 JVM 只读
//   裁决可单测；零 shell 零网络（shell 来源经文件管理器分块拷贝后移交）。
include(":feature:sqllab")         // SQLite 查看器（N-SQLV-001：表浏览 / 控制台 / 就地编辑）
// N-WPV-001 + N-HFS-001（第 57 个模块）：网页预览工作室 + HTTP 文件服务器
//   （开发者工作台域，共模块实施期裁决）。WPV：WebView 零网络红线（http(s)
//   一律拦截并留痕）、JS 控制台、响应式尺寸档、FileObserver 实时重载 1s
//   debounce、cacheDir 工作区明示系统可清理。HFS：纯 JVM 最小 HTTP/1.1 内核
//   （lantransfer 同源纪律自研）token 鉴权 / Range 分块 / 路径穿越拒绝 /
//   目录极简 HTML 转义 / 上传默认关二段确认 / 页面可见才运行离开即停。
include(":feature:weblab")          // 网页预览工作室（N-WPV-001）+ HTTP 文件服务器（N-HFS-001）
// N-ENCR-001（第 58 个模块）：文件加密与解密 —— AES-256-GCM 流式加密 +
//   PBKDF2WithHmacSHA256 派生（210k 迭代 OWASP 口径）+ abyssenc-v1 魔数容器
//   （salt / iv / 版本 / 探针块）；错密码在探针块即拒（不解完整份才知错）；
//   密码不落盘；SAF 进出；纯 JVM 内核可单测；零 shell 零网络。
include(":feature:filecrypt")       // 文件加密（N-ENCR-001：abyssenc-v1 容器 / GCM 流式）
// N-UIA-001（第 59 个模块）：UI 层级分析 —— uiautomator dump 快照语义（零
//   AccessibilityService，避开 N-ACC-001 红线）：dump 拉回 + 立即清理 + 纯 JVM
//   XML 层级树解析（javax.xml + XXE 收口）+ 树查看页（可折叠 / 搜索 / 三通道
//   标注）。不做实时监听。
include(":feature:uianalyzer")      // UI 层级分析（N-UIA-001：dump 快照 / 树查看）
// N-COLP-001（第 60 个模块）：取色器 —— SAF 选图 + 拖动十字准星读位图像素 +
//   HEX/RGB/INT 三态文本复制 + 20 条保序历史；两段解码按 2048 边预算下采样
//   防巨型图 OOM；不申请 MediaProjection（v1 图片取色，屏幕实时取色 backlog）。
include(":feature:picklab")         // 取色器（N-COLP-001：图片取色 / HEX RGB 复制 / 历史）
// N-MCP-001（第 61 个模块）：MCP 设备能力服务 —— 把设备只读读数以 MCP
//   （JSON-RPC 2.0 over HTTP）受控外联给局域网 AI 客户端。三重闸门：
//   L0/L1 只读白名单工具表（硬编码，L2+ 一律不进 tools/list；tools/call 无
//   任何自由 shell 文本形态——L1 command 是枚举值）+ 配对码→会话 token
//   （TTL 300s 活跃续期，连错 10 次自动关停）+ 速率限制 10 次/分 + 全量
//   审计（DiagnosticsLog MCP）。默认关闭，开启需二段确认；页面可见才运行
//   离开即停；仅绑 wlan 接口；协议内核纯 JVM 可单测。
include(":feature:mcplab")           // MCP 能力服务（N-MCP-001：白名单只读 / 配对鉴权 / 限速 / 审计）
