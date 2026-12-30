# N-ENG-002 · 仪器化测试与 UI 测试

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**实现中 · 基线已落地（P8-F）** ｜ 优先级：**P1** ｜ 里程碑：**M2** ｜ 承载形态：**新增能力** ｜ 基线：**v0.9.5 / versionCode 28** ｜ 编制日期：**2026-11-21**（P8-F 修订 2026-12-31）

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-ENG-002` |
| 所属域 | 新增能力 |
| 承载形态 | 新增能力 |
| 当前状态 | 实现中 · 基线已落地（P8-F：androidTest 源集 + 首启引导门 1 条关键链路 + CI 模拟器作业） |
| 优先级 / 里程碑 | P1 / M2 |
| 组织与基线 | abyss-tool 组织 19 仓库克隆研究；v0.9.5 / versionCode 28 |
| 标签 | androidTest · UI 测试 |

## 1. 目标与范围

现有测试全部是纯 JVM 单测，缺 androidTest / Compose UI 测试；补齐关键链路的仪器化回归。

## 2. 现状锚点（克隆研究实测）

- `Abyss-Tools/core/update/src/test/...`
- `Abyss-Tools/app/src/main/AndroidManifest.xml`

> 研究口径：2026-11-21 对 `github.com/abyss-tool` 组织下 19 个公开仓库（主仓 / 发布仓 / 插件中心 / 13 归档插件仓 / 3 引擎级插件仓）全量拉取，共 511 个文件；主仓 296 个文件、约 22 个 feature 模块。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | 覆盖：首启引导门、返回栈旋转恢复、插件安装确认页转发、玻璃底栏采样、桌面组件固定。 |
| FR-002 | 使用 Compose test rule 与 UiState 三态断言，禁止 sleep 式等待。 |
| FR-003 | CI 增加模拟器任务：`pull_request` / `push main` / `workflow_dispatch` 自动执行 `:app:connectedDebugAndroidTest`，结果进入检查集（P8-F 修订：原「按 label 手动触发」口径改为每次 PR 必跑；触发面收缩属 CI 成本决策，另行裁决）。 |
| FR-004 | 真机回归清单（Android 15/16）脚本化并留档。 |

> 实现状态（P8-F，2026-12-31）：FR-001 五条关键链路落地 **1 条**（首启引导门：`AppLaunchSmokeTest` 5 例）；FR-002 已落实为用例纪律（语义定位 / 禁 sleep / 三态断言，见 `INSTRUMENTED_TESTING.md` §5）；FR-003 已落地（`.github/workflows/ci.yml` → `Instrumented (emulator)`）；FR-004 未启动。证据口径：模拟器通过 ≠ 真机通过，真机项维持 UNTESTED。

> 纪律：每条 FR 必须至少被一条 AC 或一个自动化用例覆盖；下表 AC 为关键验收条件，完整覆盖关系由 `QA-008 需求追溯矩阵` 与 spec-lint 登记校验。需求变更需同步更新本文件与对应的测试夹具（`src/test/resources` 为通道契约镜像）。

## 4. 契约与接口

本单元为规划新增，具体接口在实现评审时定稿；与既有系统的边界必须沿用：

- `PluginContract.HOST_API_VERSION = 1`（只增不减）与 `PluginManifest` schema。
- `AbyssChannels` 渠道常量 + `ChannelPolicy` / `FetchHostPolicy` 运行时白名单。
- `SemVer` 版本比较、`UiState` 三态、`Result.toUiState()` 统一出口。
- 资产一律 SHA-256 校验 + 备份 → 应用 → 失败回滚（`abyss-patch-v1` 纪律）。
- 纯 JVM 可测边界：指令编排 / 解析 / 排程数学 / 防护逻辑零 Android 依赖。

## 5. 失败语义与边界

- 坏数据 / 非法版本 / 路径穿越 / 签名不符一律 fail-closed 拒绝并给人话错误，不猜测、不静默降级。
- 远端数据统一走 `UiState`（Loading / Error / Data），加载中禁止展示假数据。

## 6. 验收标准

| 编号 | 验收条件 |
|---|---|
| AC-001 | 至少 5 条关键链路有可重复运行的仪器化用例。 |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 真机回归清单（Android 15 与 16 各一台）/ 通道清单校验，按单元性质择一或组合。
> 仪器化执行：`./gradlew :app:connectedDebugAndroidTest`（CI 作业 `Instrumented (emulator)`；本地需 KVM 模拟器，见 `INSTRUMENTED_TESTING.md`）。

## 6.1 已落地用例 ↔ 需求映射（P8-F）

| 用例（`app/src/androidTest/.../AppLaunchSmokeTest`） | FR | 断言基点 |
|---|---|---|
| `firstLaunch_opensOnboardingWithUgrlDisclaimer` | FR-001 首启引导门 / FR-002 | 第 1 / 8 步 + UGRL 免责声明可见 + 「下一步」禁用 + 完成标记未写入 |
| `ugrlDisclaimer_isExposedToPlatformAccessibility` | FR-002 | 平台无障碍树（UiAutomation）可查 |
| `disclaimerGate_unlocksAdvanceOnlyAfterAcceptance` | FR-001 / FR-002 | 勾选后放行至第 2 / 8 步 |
| `onboardingFlow_completesIntoMainShell_andPersistsFlag` | FR-001 | 跳过权限步 → 主壳仪表盘 + 完成标记写入 |
| `relaunchAfterOnboarding_skipsOnboarding` | FR-001 | 完成后冷启动直达主壳 |

## 7. 依赖与风险

**依赖**

- ARC-008

**风险**

- 无新增外部依赖；行为变更需回归既有单测。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-11-21 | 基于 abyss-tool 组织 19 仓库克隆研究创建；对齐 v0.9.5 基线。 |
| 0.2 | 2026-12-31 | P8-F 基线落地：状态 规划中 → 实现中（基线已落地）；FR-003 触发口径修订（每次 PR 必跑）；新增 §6.1 用例 ↔ 需求映射；运行命令与 `INSTRUMENTED_TESTING.md` 指针。AC-001 尚未满足（5 条关键链路已落地 1 条）。 |

