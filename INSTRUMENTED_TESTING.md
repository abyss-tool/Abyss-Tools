# INSTRUMENTED_TESTING · 仪器化测试（androidTest）运行与维护指南

> 深渊工具 Abyss Tools · N-ENG-002 仪器化测试基线（P8-F 落地）
> 适用：`app/src/androidTest` 源集（首批：`AppLaunchSmokeTest`）· CI 作业 `Instrumented (API <n>)`（DL-029 起六版本矩阵）
> 更新：2026-12-31

## 1. 定位与证据口径

仪器化（instrumented）测试在真实 Android 系统进程里跑：真实 Activity 生命周期、真实
Compose 渲染、真实 SharedPreferences 与无障碍树 —— 这些是 Robolectric / 纯 JVM 单测给不出的
证据。本仓用它守住「应用能否从冷启动走到主界面」这条最重链路（ARC-009 首启引导门）。

三种结果必须区分登记，不得互相冒充：

| 口径 | 含义 | 写法 |
|---|---|---|
| 模拟器通过 | GitHub 托管 runner 上的 KVM 模拟器（AOSP `default` 镜像，软件 GPU） | 「模拟器通过」+ API 级别 |
| 真机通过 | 真实厂商设备上的执行结果 | 「真机通过」+ 机型 / 系统版本 |
| UNTESTED | 没有该形态的证据 | 「UNTESTED」，禁止改写为通过 |

模拟器通过**不等于**真机通过：厂商 ROM、硬件 GPU、SELinux 域、Shizuku 通道、窗口叠加等
在模拟器上不存在或形态不同。当前真机项一律维持 UNTESTED（见 §10）。

## 2. 测试环境要求

| 组件 | 要求 |
|---|---|
| JDK | 17（与 CI `setup-java` 一致；AGENTS.md 工具链行） |
| Gradle | 9.3.1（`./gradlew` wrapper 自动拉取） |
| Android SDK | `platforms;android-37.0`（compileSdk 37）、`build-tools`、`platform-tools`、`emulator`、`cmdline-tools` |
| 系统镜像 | `system-images;android-34;default;x86_64`（CI 同款） |
| 硬件加速 | Linux / macOS / Windows 的 HAXM / Hypervisor.Framework / KVM；**无 KVM 的 Linux 用 `qemu-system-x86_64 -accel-check` 先确认** |

> 沙箱 / 容器内没有 `/dev/kvm` 时，模拟器跑不动或极慢 —— 这不是放弃模拟器测试的理由：
> 本地只做编译与测试 APK 装配，实际执行交给 CI（§7）。

## 3. 源集、运行器与依赖

- 源集：`app/src/androidTest/kotlin/`（AGP `com.android.application` 自动建源集，
  `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"` 见
  `app/build.gradle.kts`）。
- 依赖（全部 `androidTestImplementation`，只进测试 APK，被测 debug / release APK 零变化）：

| 别名（`gradle/libs.versions.toml`） | 坐标 | 版本 |
|---|---|---|
| `androidx-test-ext-junit` | `androidx.test.ext:junit` | 1.3.0 |
| `androidx-test-runner` | `androidx.test:runner` | 1.7.0 |
| `compose-ui-test-junit4` | `androidx.compose.ui:ui-test-junit4` | BOM 2026.12.00 → 1.13.1 |
| `junit` | `junit:junit` | 4.13.2 |
| （传递，不显式声明）| `androidx.test.espresso:espresso-core` | 3.7.0（经 `ui-test-junit4` 进入测试 APK） |

选型纪律：AndroidX Test 两件同一代（ext junit 1.3.0 的 POM 同指 core 1.7.0 / monitor 1.8.0，
runner 1.7.0 与之同代）；Compose ui-test 由既有 BOM 管版本 —— 不单独升降任何既有依赖。
不显式声明 Espresso：本仓 UI 为 Compose，语义断言走 Compose ui-test，平台无障碍树复核经
UiAutomation。

## 4. 启动模拟器（本地）

```bash
# 一次性：安装系统镜像并创建 AVD（名称自定义）
sdkmanager "system-images;android-34;default;x86_64"
echo no | avdmanager create avd --force --name local-api34 \
  --package "system-images;android-34;default;x86_64" --device pixel_5

# 启动（无显示器用 -no-window；CI 用 -gpu swiftshader_indirect 软件渲染）
emulator -avd local-api34 -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 2048 &

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
adb devices -l
```

Android Studio 的 Device Manager 创建的 AVD 同样可用，不要求上述配置。

## 5. 运行仪器化测试

```bash
# 全量（已连接的全部设备 / 模拟器各跑一遍）
./gradlew :app:connectedDebugAndroidTest --stacktrace

# 只跑一个类 / 一个用例（AndroidJUnitRunner 参数）
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.abyss.tools.AppLaunchSmokeTest
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.abyss.tools.AppLaunchSmokeTest#firstLaunch_opensOnboardingWithUgrlDisclaimer

# 不插设备时能做的两步（编译 + 测试 APK 装配；不等于模拟器运行通过）
./gradlew :app:compileDebugAndroidTestKotlin
./gradlew :app:assembleDebugAndroidTest     # 产物 app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

写用例的纪律（N-ENG-002 FR-002）：

- 语义定位优先：`onNodeWithText` / `contentDescription` / 既有状态接口，禁止依赖坐标；
- 禁止 `Thread.sleep` 式等待；首帧合成用带显式超时的 `compose.waitUntil`；
- 例外（P11-F）：等待**语义树之外**的状态（控制器 `StateFlow`、审计文件、偏好落盘）时允许带显式超时的短周期轮询
  （`Thread.sleep(100)` + 截止时间，如 `PrivilegeCenterEmulatorTest.awaitHint / awaitJournalSize`）——这类状态不会触发
  Compose 空闲，`waitUntil` 的谓词也无法观测它们；轮询必须带截止时间并在超时时给出可诊断信息；
- 控制器提示（`lastResultHint`）跨用例常驻：等待必须以「动作之前取的快照」为基准比较（或改用轨迹 / 审计行的唯一性判据），
  不得只判「非空」——否则上一用例的同类提示会让等待假通过；
- 断言三态真值（`assertIsDisplayed` / `assertIsEnabled` / `assertIsOff`）+ 状态接口
  （`ServiceRegistry.settings`），不能「拉起 Activity 就算通过」；
- 隔离：不依赖账号、外部网络服务、凭据、人工点击。`Application` 随 instrumentation
  目标进程常驻，**每个用例必须自己把首启状态归零**（见 `AppLaunchSmokeTest.@Before`）。

## 6. 查看测试报告

| 产物 | 路径 |
|---|---|
| JUnit XML（CI 汇总读它） | `app/build/outputs/androidTest-results/connected/debug/TEST-*.xml` |
| HTML 报告（逐用例） | `app/build/reports/androidTests/connected/debug/index.html` |
| 设备侧附加输出（每用例 logcat / cpuinfo / testlog） | `app/build/outputs/androidTest-results/connected/debug/<device>/` |
| 测试 APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |

失败时先看 HTML 报告的断言栈，再看 CI 的 `abyss-tools-instrumented-report` artifact
（含 `emulator.log` 与失败时的 `logcat.txt`）。

## 7. CI 执行方式（`.github/workflows/ci.yml` → `Instrumented (API <n>)` 六版本矩阵）

- 触发：`pull_request`（`main` / `feat/**`）、`push main`、`workflow_dispatch` —— 与
  `Build & Test` 同一事件面，并行执行，结果进检查集；红灯即按 AGENTS.md「CI 红灯不合并」
  纪律停止合并（是否设为分支保护的必需检查归负责人决定，本仓 main 当前无分支保护）。
- 环境：GitHub 托管 `ubuntu-latest`（自带 Android SDK 与 KVM），只读权限
  （`permissions.contents: read`），不触碰任何 secrets，不新增第三方 Action。
- 步骤：启用 KVM → `sdkmanager` 安装 `default` 镜像 → `avdmanager create` → 后台
  `emulator` 无头启动 → `:app:assembleDebug :app:assembleDebugAndroidTest`（与开机并行）
  → 等 `sys.boot_completed` → 去锁屏 / 关系统动画 → `:app:connectedDebugAndroidTest`
  → 结果汇总写入 Job Summary（0 用例即 fail-closed 红灯）→ 失败时捕获 logcat（带超时）→
  上传报告（恒执行）→ 停止模拟器。作业内所有 adb 调用都带 `timeout`。
- 耗时预算：`timeout-minutes: 40`（镜像下载约 1 GB + 开机 + 装配 + 执行）。

**DL-029 工作包 B · 六版本矩阵（2027-01-01 起）**：作业升为 `strategy.matrix`
API {30, 31, 33, 34, 35, 36}（Android 11/12/13/14/15/16）六腿并行，`fail-fast: false`
（逐版本证据各自落档，一腿红灯不取消其余）。分腿策略（门禁不降）：
 - **API 34 腿 = 既有全量套件**（原门禁零变化，检查集不缩水）；
 - **其余五腿 = 矩阵专项类** `SecureAdbKeyStoreEmulatorTest`（keystore 平台签名面——
   隔离信号）+ `WirelessSelfConnectMatrixTest`（真实 adbd 本机自连全链——配对/连接/
   断言/撤销，C3 残留②的载体）；矩阵报告按腿分账基础设施问题与代码问题（B3）。
 新增用例默认只进 API 34 腿的全量面；要进其余五腿须显式登记（矩阵面 = 无线调试 +
 keystore 的版本行为证据，不是全量回归的复制品）。`assumeTrue` 模拟器守卫用例
 （如自连矩阵）在真机本地执行时跳过属**环境守卫**而非门禁跳过（DeviceOwnerPathTest
 同款纪律），CI 模拟器上恒全跑。

新增用例只需放进 `app/src/androidTest`，无需改工作流；扩到其他模块时在该模块
`build.gradle.kts` 加 `testInstrumentationRunner` 与 `androidTestImplementation`，
工作流的任务名按模块改。

## 8. 当前覆盖范围（43 例：`AppLaunchSmokeTest` 5 + `DeviceIdentificationEmulatorTest` 1 + `DeviceArchiveEmulatorTest` 1 + `NexusDaemonStartSmokeTest` 1 + `BackendPanelUiTest` 16 + `PrivilegeCenterEmulatorTest` 5 + `ShellIdentityBaselineTest` 7 + `DeviceOwnerPathTest` 1 + `BuildFieldOverrideInstrumentedTest` 3 + `ModelSpoofProfileProviderInstrumentedTest` 3）

> 执行结果：用例是否通过以该提交的 CI `Instrumented (API <n>)` 运行为唯一依据（全量套件以 API 34 腿为准）；最近一次
> 实测结果登记在 `docs/qa/test-reports/2026-12-31_P8-F_模拟器仪器化基线测试报告.md`。
> 基线实证：run `52817953010`（head `ff7e571e`）5 / 5 通过，API 34，合计 18.1 s。
> 最近实测：P11-F run `53084131928`（head `b9b44158`）`Starting 25 tests … (0 skipped) (0 failed) … Finished 25 tests`，
> API 34（`emulator-5554 - 14`）；逐批结果见各批测试报告。

| 用例 | 断言基点 | 对应规格 |
|---|---|---|
| `firstLaunch_opensOnboardingWithUgrlDisclaimer` | 冷启动落第 1 / 8 步，「免责声明」卡与 UGRL v1.0 许可摘要 + 系统能力风险告知可见；同意勾选为 Off；「下一步」禁用；完成标记未写入 | N-ENG-002 FR-001 首启引导门 |
| `ugrlDisclaimer_isExposedToPlatformAccessibility` | 同一声明在平台无障碍树（`UiAutomation.rootInActiveWindow` 遍历）中可查 —— TalkBack 可读 | FR-002 |
| `disclaimerGate_unlocksAdvanceOnlyAfterAcceptance` | 勾选后「下一步」放行 → 第 2 / 8 步「认识 Shizuku」；免责卡退场；完成标记仍未写入 | FR-001 |
| `onboardingFlow_completesIntoMainShell_andPersistsFlag` | 「跳过权限设置」直达第 7 步 → 第 8 步「一切就绪」 →「进入深渊工具」→ 主壳仪表盘（归墟引擎卡 / Shizuku 状态片）+ 完成标记写入 | FR-001 |
| `relaunchAfterOnboarding_skipsOnboarding` | 完成标记已置位 → 冷启动直接进主壳，引导 chrome 不出现 | FR-001 |

尚未覆盖（N-ENG-002 FR-001 其余链路，后续批次）：返回栈旋转恢复、插件安装确认页转发、
玻璃底栏采样、桌面组件固定。规格 AC-001 要求的 5 条关键链路目前落地 1 条（首启引导门）。

### 8.1 P9 设备识别矩阵行（`DeviceIdentificationEmulatorTest`，1 例）

> N-DPR-001 0.5 FR-016 / AC-007。在真实系统进程里运行生产探测器 `AndroidDeviceProbe`：本地通道用真实实现
> （`/proc`、EGL、`Settings.Global`），特权 shell 通道用 `UiAutomation.executeShellCommand`（instrumentation 的
> shell uid 2000 身份；差异：拿不到退出码 / stderr、不经 `sh -c`）。断言只取结构检查 + 模拟器稳定事实；随镜像
> 而定的项（`Build.TYPE`、`su` 是否存在、`verifiedbootstate`）只断言「可读且为声明」，具体取值写入 logcat
> （tag `P9_DEVICE_IDENTITY`；AGP 的每用例 logcat 随 `abyss-tools-instrumented-report` artifact 留档）。
> 结果登记在 `docs/implementation/P9/P9设备识别矩阵.md` 与 P9 测试报告（P9-4）；真机行维持 UNTESTED。

### 8.3 P11-F 后续 · Shell 身份基线与 DO 路径（`ShellIdentityBaselineTest` 7 例 + `DeviceOwnerPathTest` 1 例）

- `ShellIdentityBaselineTest`：UiAutomation（uid 2000 shell 域）驱动 Shizuku 工具箱命令面 READ 命令 + 生产解析器（battery / settings 0/1 / appops / 阈值）；身份语义如实：**shell 身份 ≠ Shizuku 通道**（不经 binder、不验证授权链）；写入命令不进自动化基线（只读纪律）。
- `DeviceOwnerPathTest`：`dpm set-device-owner`（AOSP 官方 shell 通道）设置本 App 零策略接收器 → `isDeviceOwnerApp` / `isAdminActive` 检测链真实断言；**仅模拟器执行**（`assumeTrue(isEmulator)`——真机上不得由自动化测试设置 DO）；DO 已在位时按幂等前提直接走检测链（本地重跑友好）。

### 8.2 P11-F 权限中心分区与端到端（`BackendPanelUiTest` 12 例 + `PrivilegeCenterEmulatorTest` 5 例）

> **覆盖范围说明**：§8.2 标题沿用 P11-F 登记时的用例数（12 + 5）；§8 总数按 `BackendPanelUiTest` 现有 16 例计（§11 v1.4 的 12→16 随动）。

### 8.4 N-SBX-001 机型伪装应用层注入（`BuildFieldOverrideInstrumentedTest` 3 例 + `ModelSpoofProfileProviderInstrumentedTest` 3 例）

> 应用层机型伪装（让第三方 App 读到伪装的 Build 字段）的引擎级与宿主契约证据。注入本身在真实 Android 里依赖 LSPatch（免 Root，把本 APK 嵌入目标应用）或 LSPosed（Root），**模拟器不装框架**，所以这里只证明两件可在本进程内验证的事：
> - `BuildFieldOverrideInstrumentedTest`：在生产引擎 `BuildFieldOverride` 上执行 snapshot → apply → 经 `Build.MODEL` 等公开字段读回（模拟第三方 App 读法）→ restore；断言 14 / 6 个字段读写一致、`VERSION.SDK_INT` 永不被触碰、空值 / 白名单外字段被拒绝；用例结束 Build 字段必须回到真值。
> - `ModelSpoofProfileProviderInstrumentedTest`：清单合并后 `com.abyss.tools.modelspoof` Provider 可解析；下发档案后 `query` 的契约 JSON 经 `ModelInjectPlan.parse` 按目标白名单裁决（非目标包 / 坏 JSON → 不注入）；`call("heartbeat")` 落账到 `InjectHeartbeatStore`；insert / update / delete / 未知 call 全部拒绝。同进程经 ContentResolver 走的是与跨进程相同的 Provider 入口（不经 binder）。
>
> 证据口径：**模拟器通过**（CI run 53115715846，`Starting 43 tests` / `Finished 43 tests`，API 34）。「另一个 App 的进程来查询 / LSPatch 修补后的目标应用读到伪装值」属真机验证范围，模拟器不覆盖。

> P11-F（DL-025）F-03 / F-05。按稳定资源 ID（`BackendPanelTags`）定位，验证真实语义树上的状态与交互结果，不是静态字符串存在性。
>
> - **`BackendPanelUiTest`（组件级）**：宿主 = `ActivityScenario.launch(MainActivity)` 后用 `ComponentActivity.setContent`
>   **替换** Activity 内容（复用既有 `ComposeView`；规则用 `createEmptyComposeRule`）。不引入 `ui-test-manifest`、不新增
>   测试专用 Activity——debug APK 的清单与依赖零变化（与 §3「不显式声明 ui-test-manifest」一致）。state 由测试构造：
>   钉选分区呈现与如实资格 / 点击通道发出正确 `PinAction` 且不串操作 / 改为自动 / 恢复默认只在有单独钉选时出现且点击后重排 /
>   结果卡（自动回退 · 是否发出 · 副作用 · 可重试 · 审计落账 · 淘汰原因 · 失败类型 · 说明）/ 成功结果 / Partial / 未发出且可重试 /
>   空态 / 近期调度记录 / 身份验证入口按 root 可用性启停 / 确认对话框转发两种答复。
> - **`PrivilegeCenterEmulatorTest`（端到端）**：从仪表盘「归墟引擎」卡真实导航到控制台，经真实宿主接线驱动**真实控制器 +
>   真实 SharedPreferences + 真实 JSONL 审计日志**：页面如实呈现非 root 资格 / 页面钉选 → 落盘 → 恢复默认 / 损坏按操作键 →
>   显示 → 拒绝派发 → 页面恢复 / 损坏全局键 → 每行显示 → 拒绝 → 恢复 / 派发写诚实终态审计行并上屏。
> - 模拟器事实：AOSP `default` 镜像无 su → 经调度器的派发在**选择阶段**早退（`ChannelDisconnected`，未进入引擎）；
>   用例只断言结构与诚实性，不伪造成功。**模拟器通过 ≠ 真机通过**（真机 UNTESTED，台账
>   `docs/qa/test-plans/权限调度真机验证台账.md`）。

## 9. 已知限制

- 仅 `debug` 变体：`connectedReleaseAndroidTest` 未纳入（release 签名材料缺失时未签名包
  装配路径不同，且 release 与 debug 在这条链路上代码路径一致）。
- 模拟器无 Shizuku / Root / Dhizuku：权限步骤（第 3～6 步）只验证「可跳过、不阻断」，
  不验证授权后的行为；档位相关 UI 断言只取「不依赖具体档位」的锚点。
- 模拟器软件 GPU（swiftshader）：液态玻璃 / RenderEffect 的视觉效果与真机不同，
  本基线不对其做像素级断言。
- 每次运行约 10 分钟量级的 runner 时间；触发面收缩（按 label / 路径过滤）属 CI 成本决策，
  当前按「每次 PR 必跑」登记。
- 首批 5 例是**冒烟基线**，不是功能回归全集；用例数增长时按链路拆文件维护。
- 组件级 UI 测试（`BackendPanelUiTest`）依赖 `ComponentActivity.setContent` 对既有 `ComposeView` 的复用语义
  （activity-compose 1.9.x 字节码核实）；升级 activity-compose 时须复核。`performScrollTo()` 只滚**最近**的滚动祖先且按
  最小位移——目标在横向滚动行内时须先把其所在的块滚进视口（见 `PrivilegeCenterEmulatorTest.clickPinNode`）。
- 模拟器无 su：Root 执行闭环（su 弹窗 → 三段读回 → 断言、daemon 启动、Partial / UnknownState 的真实触发）**在模拟器上不可验证**。
- runner 镜像的用户目录约定（`~/.config/.android`）与 emulator 37.x 的 AVD 搜索路径不一致：CI 作业显式
  设置步骤级 `ANDROID_AVD_HOME`，并在创建后用 `emulator -list-avds` 交叉校验（首版因此直接失败）；
  无设备时 `adb logcat -d` 可能不返回，作业内所有 adb 调用都带 `timeout`。

## 10. 模拟器与真机验证的区别（UNTESTED 清单）

| 项 | 模拟器（CI：AOSP `default` API 34 x86_64 镜像） | 真机 |
|---|---|---|
| 冷启动 → 首启引导门 → 主壳 | 通过（API 34，run 52817953010） | UNTESTED |
| UGRL 免责声明展示与闸门 | 通过（Compose 语义树 + 平台无障碍树双通道，API 34） | UNTESTED（渲染 / 字形 / 真实分辨率表现） |
| 八步门「跳过权限设置」路径 | 通过（API 34） | UNTESTED（真实 Shizuku / Root / Dhizuku 授权后的步骤表现） |
| 液态玻璃底栏 / RenderEffect 视觉 | 不在断言面 | UNTESTED |
| 设备识别探测（P9：SoC 家族 / CPU / GPU / 构建 / 启动环境 / 权限环境） | 通过（API 34，`DeviceIdentificationEmulatorTest`；run 见 P9 测试报告） | UNTESTED（厂商 ROM 属性定制、真实 GPU 驱动、root 管理器隐藏行为） |
| 归墟 P6 真机矩阵 T-01～T-08 / L6 真机清单 | 不在范围 | UNTESTED（既有登记不变） |
| 权限中心钉选管理 / 恢复默认 / 损坏记录拒绝与恢复（界面 ↔ 偏好 ↔ 控制器一致） | 通过（API 34，run 53084131928，`PrivilegeCenterEmulatorTest`） | UNTESTED（台账 T-01～T-04） |
| 调度审计终态行落盘与上屏（非 root：选择阶段早退） | 通过（API 34，同上；`outcomeKind=ChannelDisconnected`、`failureKind=UNAVAILABLE`（F-POST-02 落地后选择阶段早退同样携带结构化失败类型）、无 STARTED 行） | UNTESTED（台账 T-06～T-10；不可写 / 轮转 / 强杀场景模拟器未覆盖） |
| 权限中心分区 UI（结果卡 / 回退 / Partial / UnknownState / 历史 / 确认框） | 通过（API 34，`BackendPanelUiTest`；构造 state） | UNTESTED（台账 T-11 / T-12 的真实触发） |
| Root 身份断言闭环（su 弹窗 → 读回） | **不可验证**（无 su） | UNTESTED（台账 T-05 / T-13） |
| Shizuku binder 通道链路（授权对话框 / binder 死亡重连 / UserService） | 不在范围（shell 身份基线不覆盖通道本身） | UNTESTED（台账 U-2/U-3） |
| DO 路径真机形态（Dhizuku 委托链 / 厂商 dpm 差异） | 可行性与检测链通过（`DeviceOwnerPathTest`） | UNTESTED（台账 U-4） |
| 机型伪装应用层注入：Build 字段反射写入 / 恢复 + Provider 契约（N-SBX-001） | 引擎级与宿主契约已覆盖（`BuildFieldOverrideInstrumentedTest` / `ModelSpoofProfileProviderInstrumentedTest`，模拟器通过：CI run 53115715846，43 / 43） | UNTESTED（引擎本身与设备无关，仍按口径不写「真机通过」） |
| 机型伪装真实注入：LSPatch 修补后的目标应用 / LSPosed 作用域内的目标进程读到伪装 Build 字段 | **不可验证**（模拟器无 LSPatch / LSPosed，且不代为修补任何应用） | UNTESTED（需维护者用 LSPatch 或 LSPosed 手动验证；页面「注入状态」以模块心跳为准） |

真机验证由具备设备的维护者按 `docs/abyss-specs/08-测试与验收/QA-003-Android15-16真机回归清单.md`
执行并回填；任何模拟器结果不得写进「真机通过」列。

## 11. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2026-12-31 | P8-F 首版：androidTest 源集 / 依赖 / 运行器；`AppLaunchSmokeTest` 5 例；CI `Instrumented (emulator)` 作业；证据口径与 UNTESTED 清单。 |
| 1.1 | 2026-12-31 | 模拟器实证回填：run 52817953010 5 / 5 通过（API 34）；AVD 搜索路径修复与 adb 超时纪律；报告路径按 AGP 实际布局更正。 |
| 1.2 | 2026-12-31 | P9：新增 §8.1 设备识别矩阵行（`DeviceIdentificationEmulatorTest`，UiAutomation shell 网关）。 |
| 1.3 | 2027-01-01 | P11-F：§8 覆盖 25 例（新增 §8.2 权限中心分区 12 + 端到端 5）；§5 补「语义树之外状态的轮询例外」与「提示跨用例常驻」纪律；§9 补内容替换宿主方式与滚动语义限制；§10 补权限调度四行；实证 run 53084131928。 |
| 1.4 | 2027-01-01 | 「P11-F 后续遗留收尾」批：§8 覆盖 25→37（新增 §8.3 Shell 身份基线 7 + DO 路径 1；`BackendPanelUiTest` 12→16——多后端总览行 / Track B 研究分区 / 审计存储提示）；§10 补 Shell 通道与 DO 路径两行、调度审计行 failureKind 语义随动。 |
| 1.5 | 2027-01-01 | 勘误（PR #484 独立事实核对发现）：§8 标题计数 33 更正为 37——分项合计 5+1+1+1+16+5+7+1=37（1.4 行的「25→33」同步更正，源头 = 漏加 `BackendPanelUiTest` 扩例 +4；CI 日志 `Starting 37 tests` 与 @Test 全量计数双重确证）。 |
| 1.6 | 2027-01-01 | N-SBX-001 机型伪装应用层注入：§8 覆盖 37→43（新增 §8.4 `BuildFieldOverrideInstrumentedTest` 3 + `ModelSpoofProfileProviderInstrumentedTest` 3）；结果登记为待 CI 首跑回填；§8.2 补覆盖范围说明（标题沿用 P11-F 登记数）。 |
| 1.7 | 2027-01-01 | N-SBX-001 模拟器实证回填：CI run 53115715846（head 5d6d7987）`Instrumented (emulator)` 通过，Starting / Finished 43 tests（API 34）；§10 该行「待 CI 首跑回填」改为「模拟器通过」，真机口径仍为 UNTESTED。 |
