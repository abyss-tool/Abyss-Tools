# P8-F 技术方案与实施记录（Android Emulator Instrumented 测试基线）

> 批次：P8-F｜授权：负责人《Abyss Tools · P8-F 正式重新实施与自主交付指令》（2026-12-31，接续 P8 完整研发授权）
> 性质：**正式重新实施**，不是旧账号代码恢复——旧会话报告只作设计线索，代码全部基于 GitHub 最新 main 重新编写
> 基线：main `dd206cda48`（v0.12.178 / versionCode 347，2026-12-31 API 实查）｜分支 `feat/p8f-instrumented-baseline`｜PR #424

## 1. 问题与目标

仓库此前没有任何 androidTest 源集与 UI 测试（N-ENG-002 状态「规划中 · 待实现」）：
纯 JVM 单测与 Robolectric golden 无法证明「应用能在真实 Android 系统上从冷启动走到主界面」。
P8-F 的目标是建立可维护、可复现、CI 实际执行的仪器化测试体系，首批守住最重的链路——
ARC-009 首启引导门（UGRL 免责声明 + 八步权限门 → 主壳）。

## 2. 接管核查（编码前，全部 GitHub 实查）

| 项 | 结果 |
|---|---|
| main SHA | `dd206cda486dfd80c7be5a2bf652920148eacf07`（2026-12-30T09:55Z，README 指标卡刷新） |
| 最新正式版本 | v0.12.178 / code 347（Release 2026-12-30T09:15Z，资产 `abyss-tools-v0.12.178.apk`） |
| P8-A / D / B / E | PR #420 / #421 / #422 / #423 均 merged（合并点 `c800cd5f` / `bf568a4f` / `ef7bd011` / `d6189fa3`） |
| P8-F 既有分支 / PR | 无（`feat/p8f-instrumented-baseline` 404；任何状态的 PR 中无 P8-F） |
| main 上 androidTest / INSTRUMENTED_TESTING.md | 不存在 |
| 其他 Agent 并行修改 | 开放 PR 5 个（dependabot #397/#396 + 功能 PR #391/#390/#385），均不触碰本批文件 |
| N-ENG-002 规格 | 状态「规划中 · 待实现」，FR-001（5 条关键链路）/ FR-002 / FR-003 / FR-004，AC-001 |
| 交接文档 | `CURRENT_STATE.md` / `NEXT_STEPS.md` 滞后于 P8 合并链（基线仍写 v0.12.173） |
| 工作区 | 旧克隆 `repo/`（feat/n-ang-001，12-24）与 `clones/Abyss-Tools`（v0.12.128）均过期且干净，未复用；在 `p8f/` 独立目录从远端重新克隆 |

## 3. 方案

### 3.1 依赖与运行器

- `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"`；全部依赖走
  `androidTestImplementation`，**被测 debug / release APK 零改动**。
- AndroidX Test 稳定线（Google Maven `group-index.xml` 与 POM 实查）：`androidx.test.ext:junit`
  1.3.0（POM → core 1.7.0 / monitor 1.8.0）+ `androidx.test:runner` 1.7.0 同代配对；
  Compose `ui-test-junit4` 由既有 BOM 2026.12.00 管版本（1.13.1）。**不单独升降任何既有版本**。
- 不显式声明 Espresso（本仓 UI 为 Compose；`ui-test-junit4` 传递带入的 espresso-core 只进
  测试 APK）；不引 `ui-test-manifest`（直接拉起真实 MainActivity，debug 清单零变化）。

### 3.2 启动冒烟测试（`AppLaunchSmokeTest`，5 例）

断言基点取自当前 main 的真实启动流程：`MainActivity` 以
`registry.settings.onboardingCompleted` 决定 `OnboardingScreen`（八步门，步 0 = UGRL 免责声明
+ 同意勾选，未勾选「下一步」禁用；步 2～5 可「跳过权限设置」直达步 6）还是主壳
（`PAGING_BRIDGE_V1` 默认 false → `AbyssRoot`，仪表盘首区块 = 归墟引擎卡）。

| 用例 | 断言 |
|---|---|
| `firstLaunch_opensOnboardingWithUgrlDisclaimer` | 第 1 / 8 步 + 「首启配置」；「免责声明」卡、UGRL v1.0 许可摘要、系统能力风险告知均 `isDisplayed`；同意勾选 `IsOff`；「下一步」`IsNotEnabled`；完成标记未写入 |
| `ugrlDisclaimer_isExposedToPlatformAccessibility` | 平台无障碍树（`UiAutomation.rootInActiveWindow` 深度遍历）能查到「UGRL v1.0」—— TalkBack 可读 |
| `disclaimerGate_unlocksAdvanceOnlyAfterAcceptance` | 勾选 → `IsOn` → 「下一步」`IsEnabled` → 第 2 / 8 步「认识 Shizuku」；免责卡退场；「上一步」可用；完成标记仍未写入 |
| `onboardingFlow_completesIntoMainShell_andPersistsFlag` | 第 3 步「跳过权限设置」→ 第 7 / 8 步「主界面一览」→ 第 8 / 8 步「进入深渊工具」→ 主壳（归墟引擎卡或 Shizuku 状态片）+ 完成标记写入 |
| `relaunchAfterOnboarding_skipsOnboarding` | 完成标记置位 → 冷启动直达主壳，「首启配置」不出现 |

纪律（N-ENG-002 FR-002）：语义定位（`onNodeWithText`）、禁 sleep（仅 `waitUntil` 带显式超时等首帧）、
三态断言 + 状态接口、零业务代码改动、不删除任何安全提示。

### 3.3 隔离与稳定性

- 首启状态经 `ServiceRegistry.settings.onboardingCompleted` 既有接口在 `@Before` 归零：
  `Application` 随 instrumentation 目标进程常驻，上一个用例写入的标记会残留，不能指望进程级隔离。
- 不依赖账号 / 外部网络 / 凭据 / 人工点击；权限步全部跳过，不触发系统授权弹窗。
- 主壳判据不依赖具体权限档位（模拟器无 Shizuku / Root / Dhizuku）。

### 3.4 CI 模拟器作业（`ci.yml` → `Instrumented (emulator)`）

- 环境：GitHub 托管 `ubuntu-latest`（自带 Android SDK + KVM）；系统镜像 `system-images;android-34;default;x86_64`
  （AOSP，无 GMS，体积最小）；只用 runner 自带 `sdkmanager / avdmanager / emulator / adb` 驱动，
  **不新增第三方 Action**（checkout / setup-java / setup-gradle / upload-artifact 与本文件既有引用同版本）。
- 流程：启用 KVM → 装镜像 → `avdmanager create`（`emulator -list-avds` 交叉校验）→ 后台无头 `emulator`
  → `:app:assembleDebug :app:assembleDebugAndroidTest`（与开机并行）→ 等 `sys.boot_completed` →
  去锁屏 / 关系统动画 → `:app:connectedDebugAndroidTest` → Job Summary 汇总 → 报告恒上传、
  失败附 logcat（带超时）。
- 触发面：`pull_request` / `push main` / `workflow_dispatch`；权限沿用工作流级 `contents: read`，不触碰 secrets。
- 规格口径：N-ENG-002 FR-003 原文「可按 label 手动触发，避免每次 PR 都跑」修订为「每次 PR 必跑」
  （触发面收缩属 CI 成本决策，另行裁决）；规格版本 0.1 → 0.2。

## 4. 本地环境实证（如实登记）

- 沙箱：2 核 / 8 GB / 无 KVM / 根盘 9.9 GB。JDK 17（Temurin 17.0.13+11，sha256 与官方公布一致）、
  Gradle 9.3.1（sha256 一致）、SDK `platforms;android-37.0` + build-tools 36.0.0。
- `:app:compileDebugAndroidTestKotlin` 三次尝试全部被**内核 OOM-kill**（`dmesg`: `Out of memory: Killed
  process (java)`），与磁盘 / 代码无关：沙箱宿主工具进程在会话内增长到 ~5.5 GB 常驻，JVM RSS > 2.6 GB
  即触发。`-Xmx2560m` + Kotlin daemon、`-Xmx3072m` in-process、`-Xmx1600m` + SerialGC 单 worker 三档同样结局。
  完整日志：`p8f/gradle_run_attempt1_daemon_killed.log` / `attempt2_oom.log` / `gradle_run.log`（沙箱内，不入库）。
- 结论：本地无法完成 androidTest 编译 / APK 装配 / 模拟器运行；按仓库纪律（「编译验证走 GitHub Actions」）
  以 CI 为准。历史上「`:feature:navhub:mergeReleaseResources` 疑似磁盘不足」的失败本轮未能复现，
  不作归因。

## 5. 首次 CI 运行与修复（run `52812276434`，head `ff32cd95`）

| 作业 | 结果 |
|---|---|
| PR Title / PR Guard / Validate Manifests | ✅ success |
| Build & Test（双变体构建 + 全仓 `gradle test`） | ✅ success |
| Instrumented (emulator) | ❌ 步骤 1～10 绿（含 `assembleDebugAndroidTest`：测试源码可编译、测试 APK 装配成功），步骤 11「Wait for emulator boot」同秒失败 |

根因（作业日志实证）：`avdmanager` 把 AVD 建在 `/home/runner/.config/.android/avd/`（runner 镜像的
用户目录约定），emulator 37.3.10 只搜 `$ANDROID_AVD_HOME` / `$ANDROID_SDK_HOME/avd` / `$HOME/.android/avd`
→ `Unknown AVD name [ci-api34]` 立即退出。次要缺陷：无设备时 `adb logcat -d` 不返回（挂起 17 分钟后手动取消该 run）。
修复（commit `6dafa95a`）：作业级 `ANDROID_AVD_HOME=${{ runner.temp }}/avd`；创建后 `emulator -list-avds`
交叉校验 fail-fast；启动后 5 s 存活检查（启动器 PID 或 qemu 进程任一）；adb 诊断命令全部加 `timeout`、
诊断步 `timeout-minutes: 3`。

## 6. 独立审查（首轮，head `ff32cd95`）

| 编号 | 发现 | 处置 |
|---|---|---|
| B1 | 模拟器开机等待秒退、logcat 步挂死（见 §5） | 已修（commit `6dafa95a`） |
| S1 | `INSTRUMENTED_TESTING.md` 预先写「通过（API 34）」 | 已改：以 CI 运行为唯一依据，不预先声明 |
| S2 | 交接文档引用的实施记录 / 测试报告尚不存在 | 本文件 + `docs/qa/test-reports/2026-12-31_P8-F_…` 随批补入 |
| S3 | 「不引入 Espresso」与传递依赖事实矛盾 | 已统一：不显式声明；传递带入的 espresso-core 只进测试 APK |
| N1 | `String.format("%d")` 受 locale 影响 | 改纯字符串模板 `stepCounter()` |
| N2 | `awaitMainShell` 的 `assertDoesNotExist` 在首帧前恒真 | 移到 `waitUntil` 之后 |
| N3 | 注释称 ext junit POM「同指 runner」不准确 | 改为「core 1.7.0 / monitor 1.8.0，runner 1.7.0 与之同代」 |
| N4 | 报告路径层级疑似倒置 | 改为「connected/ 下的设备子目录」 |
| N5 | 「红灯即阻断合并」依赖分支保护 | 措辞对齐 AGENTS.md 纪律；必需检查归负责人 |

审查同时核实：选择器文案在所用页面全部存在且唯一；M3 1.5.0 `ToggleButton` 经 `Modifier.selectable`
合并子节点并带 ToggleableState（`assertIsOff/On` 成立）；步骤内容在 `verticalScroll` 内
（`performScrollTo` 可用）；`exported="false"` 不影响 `ActivityScenario` 显式拉起；所列测试 API 符号经
AAR `javap` 全部存在；TOML / YAML 有效；既有版本零改动；仓内 pr_guard / sensitive_api_gate /
lang_budget / spec_lint / ui_text_budget / ui_token_lint / ui_contrast_lint / test_presence / file_size 全绿。

## 6.5 第二次启动失败与修复（run `52816771234`，head `6dafa95a`）

修复 B1 的提交把 `ANDROID_AVD_HOME: ${{ runner.temp }}/avd` 放在了**作业级 `env`**——GitHub Actions 上下文
可用性表只允许作业级 `env` 使用 github / needs / strategy / matrix / vars / secrets / inputs / env，
`runner` 不在其中 → 工作流启动失败（无任何作业，检查集为空）。`actionlint 1.7.7` 对该版本精确指出
`ci.yml:370: context "runner" is not allowed here`。修复（commit `ff7e571e`）：改到「Create AVD」与
「Boot emulator headless」两步的步骤级 `env`；actionlint rc=0。

## 7. 边界

- 模拟器通过 ≠ 真机通过：真机项一律 UNTESTED（见 `INSTRUMENTED_TESTING.md` §10）。
- AC-001（5 条关键链路）尚未满足：已落地 1 条（首启引导门），其余 4 条与 FR-004 另立批次。
- 不触碰 Auto Release 触发策略 / `[skip release]` / 签名 / Secrets / 既有门禁脚本。
- 本批清理了沙箱旧工作树中被 git 忽略的 `build/` `.gradle/` `.kotlin/`（≈1.4 GB，`git check-ignore`
  逐个核实后才删）；源码 / 测试资料 / Git 对象未动。

## 8. 验证（按 head 登记）

| 检查 | 结果 |
|---|---|
| Instrumented 编译 + 测试 APK 装配 | ✅ CI `:app:assembleDebug :app:assembleDebugAndroidTest`（run `52812276434` 起每轮均绿） |
| 模拟器作业首次全绿 | ✅ run `52817953010`（head `ff7e571e`）：5 / 5 作业 success |
| 文档补齐后的 head `83a56ec6` | ✅ run `52821516032`：5 / 5 作业 success（含 `Instrumented (emulator)` 与 `Build & Test`） |
| 复审修正后的 head `651ecffa`（合并 head） | ✅ run `52823866489`：5 / 5 作业 success，模拟器 5 / 5 |
| main 合并提交 `588c49e4` | ✅ CI run `52826794072` success（模拟器 5 / 5）；Auto Release run `52826794155` success → v0.12.179 |
| Android Emulator 实际运行 | ✅ run `52817953010`：`emulator-5554 - 14`（Android 14 / API 34，AOSP default x86_64，KVM，emulator 37.3.10 + swiftshader）· JUnit XML `tests="5" failures="0" errors="0" skipped="0" time="18.089"` · 每用例 logcat 无 FATAL/ANR |
| CI 5 作业（Build & Test / PR Guard / PR Title / Validate Manifests / Instrumented） | ✅ 全部 success；最终 head（复审修正后）的检查集快照随合并归档批登记 |
| 全仓 JVM 回归（CI 同款 `gradlew test`，60 模块） | ✅ `Build & Test` success（本批未增删 JVM 用例） |
| 双壳双变体构建（`assembleDebug assembleRelease`） | ✅ 同上 |
| `tools/local_gate.sh --jvm` 37 步 | ✅ 本地 EXIT=0（干净检出态）；CI `Validate Manifests` 同脚本 success |
| pr_guard `--self-test` + `--diff`、actionlint | ✅ 43 例 / 通过 / rc=0 |
| 独立审查 | ✅ 首轮（`ff32cd95`）9 项全部处置（§6）；复审（`83a56ec6`）无阻断、SAFE TO MERGE，其 3 项应修 + 5 项细节在末次提交处置 |

测试报告：`docs/qa/test-reports/2026-12-31_P8-F_模拟器仪器化基线测试报告.md`。
