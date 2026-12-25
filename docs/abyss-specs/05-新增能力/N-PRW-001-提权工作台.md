# N-PRW-001 · 提权工作台

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M5** ｜ 承载形态：**零新模块 —— `core:common` 纯 JVM 派生态 + `core:designsystem` 卡件复用 + `feature:settings` 权限分区挂卡 + `:app` 双壳接线** ｜ 基线：**v0.12.148 / versionCode 317** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-PRW-001` |
| 所属域 | 05-新增能力（权限域 · 设置 → 权限分区） |
| 当前状态 | 已实现 · 待真机回归（工作台卡 / 四态 / 阶梯计数 / ULTRA 生效修正已落库） |
| 优先级 / 里程碑 | P1 / M5 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.148 / 317`；`SPEC-INDEX.md` 登记 407 份（含本规格） |
| 关联规格 | `ARC-011`（档位模型单一事实源）、`N-UI-003` R06（首屏档位话术黑名单边界）、`N-DO-001`（设备管理器页）、`N-NXS-003`（不自带提权）、`N-ENG-011`（地标） |
| 标签 | 五档阶梯 · 下一档缺失 · 解锁计数 · Shizuku 四态 · 零新权限 |

---

## 0. 结论先行

- **一句话**：把「提权感觉」做成可见的爬升引导台 —— 设置 → 权限分区、归墟卡之后的**可折叠卡**：当前档 / 下一档缺失一键去授权 / 五档阶梯点 / 已解锁 N / 51 工具运行时计数 / Shizuku 四态行（T0 去安装 → T3 已授权）/ 系统事实折叠区 / 授权与回滚诚实边界。
- **承载定位**：项目自身把 Shizuku 定位为「免 Root 提权」（LICENSE 高危声明 / 归档仓 README），本工作台名正言顺；**到顶是 `ABYSS_ULTRA`（uid 2000 shell + 官方 DPM 策略），不是 uid 0**，全卡如实呈现。
- **诚实边界**：不自带提权（不 exec 激活命令、不打包服务端、无障碍零代点）；计数不写死（`tools.size` 为唯一口径）；未达 ULTRA 的设备策略动作如实灰显说明，不摆点了没用的按钮。

## 1. 非目标

1. **真 root / 自提权 / 服务端自启动** —— 鸡生蛋（启动服务需 adb shell 身份）+ `N-NXS-003` §4 / FR-007 红线。
2. **无障碍代点**（开开发者选项 / 无线调试）—— `N-ACC-001` V4 红线。
3. **首屏档位展示回流** —— N-UI-003 R06 黑名单不破，首屏 `PermissionManagementCard` 像素级零改动。（2026-12-26 标注：首屏卡其后随 N-NXS-001 M4 升格为 `NexusEngineCard`，五项系统授权行仍逐字复用 `CenterCapabilityRow`，本条「不回流档位话术」的边界不变。）
4. **新增 Gradle 模块 / 新权限 / 新依赖** —— 全部复用既有件。

## 2. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 工作台挂卡 | `feature:settings` `PermissionSectionPage` 归墟卡之后新增可折叠卡（`entranceStagger` 顺延），零新增 tab / 首屏卡 / 模块 |
| FR-002 | 档位阶梯 | 当前档 + `TierCalculator.ladder` 五点 + 下一档缺失（`toNextTier`，引导优先级序，一键去授权） |
| FR-003 | 解锁计数 | `tools.count { snapshot.allows(it.access.required) } / tools.size` 运行时计算，单调不减可单测 |
| FR-004 | Shizuku 四态 | T0 去安装（下载页兜底）/ T1 去启动（变体管理器 + 展示 ADB 启动命令）/ T2 一键授权（既有 NB-SH-001 链路）/ T3 已开启；行组件复用 `CenterCapabilityRow`（覆盖参数带默认值，首屏零漂移） |
| FR-005 | 系统事实 | `showSystemFacts` 同款折叠区：三项事实能力 + Sui 通道 / 变体 hint + 探测时间，零操作按钮；ShizukuFacet 只读（禁止本地 `id -u` 推断身份，ARC-011 FR-005） |
| FR-006 | 授权与回滚 | 逐次确认 · 回滚票 · 撤销停用说明行；未达 ULTRA 如实标注「达 abyss-ultra 后开放」 |
| FR-007 | 双壳接线 | `AbyssRoot` / `PagingTabContent` 同构注入（`rememberPrivilegeWorkbenchState` 装配位与 `rememberNexusPermissionSummary` 同款） |
| FR-008 | ULTRA 生效修正 | `DisguiseModes` ULTRA `PROFILE_ONLY → EFFECTIVE`（N-DO-001 v0.10.19 已落地 device-admin 页 + `AndroidDevicePolicyGateway`）；同步 `EXTRA_ADD_EXPLANATION` 滞后文案 |

## 3. 技术裁决

| # | 裁决 | 理由 |
| --- | --- | --- |
| D-1 | 派生态进 `core:common` 纯 JVM | `WorkbenchState.compute(snapshot, tools, shizukuRunning, shizukuInstalled)` 全入参派生，5 档 × 三态 × 计数单调性可参数化单测；后两项通道事实快照里没有（SHIZUKU_SHELL = 运行 ∧ 已授权，区分不了 T1/T2），由 app 壳现取注入 |
| D-2 | 卡件进 `core:designsystem` 与权限卡同文件 | `CenterCapabilityRow` / `CENTER_CAPABILITIES` / 折叠范式直接复用，不新建设计体系；designsystem 不依赖 core:shell，ADB 命令常量放 `core:common` |
| D-3 | 阶梯画离散点不画进度条 | 与 8 段能力条同理：档位是偏序派生，连续条会被读成「升级到 50%」；contentDescription 只播报当前档 |
| D-4 | Shizuku 行动作统一 `onOpenCapability(SHIZUKU_SHELL)` | 与首屏同一单点派发（`CapabilityGuideIntents.open` → T2 请求授权 / T0·T1 走 SHIZUKU_ACTIVATION 分支），四态只覆盖文案不另起动作通道 |
| D-5 | 激活命令仅展示 | `SHIZUKU_ADB_START_COMMAND` 常量（官方 Shizuku stub 包名路径），`openShizukuActivation` 只发 Intent、零 `Runtime.getRuntime()` / 零 exec |

## 4. 验收标准

| 编号 | 验收条件 |
| --- | --- |
| AC-001 | `WorkbenchStateTest`（`:core:common`）：五档阶梯派生 / 缺失项优先级序 / 计数单调不减且满能力 = totalTools / 四态派生（能力位优先）/ 行三态如实（≥ 8 例）。 |
| AC-002 | `DisguiseModeEffectTest` 更新：ULTRA 三项齐全为 EFFECTIVE 且 note 指向设备管理器页，`highestEffective` 到 ULTRA。 |
| AC-003 | `:core:common:test` / `:core:designsystem:testDebugUnitTest` / `:feature:settings:compileDebugKotlin` / `:app:compileDebugKotlin` 全绿，零 Android 依赖回流 core:common。 |
| AC-004 | 真机（T0→T1→T2→T3 + 无障碍 / 设备管理员逐项）：每次回前台档位 / 计数 / 能力明细 / Shizuku 行文案一次重组内同步变化。 |
| AC-005 | `spec_lint` / `landmark_check` / `ui_text_budget` / `verified_action_guard` / 31 步本地门禁 + CI `Build & Test` 全绿；首屏权限卡零改动。 |

## 5. 诚实边界与风险

- 设备管理员 ≠ root（`AndroidPrivilegeProbe`：「Device Admin，非 Device Owner」）；不承诺过 Play Integrity / 银行检测。
- 开发者选项 / 无线调试页 Intent 在 targetSdk 28 与 Android 15/16 的可达性待真机（不可达则 T1 文案仍指路变体 App，行为不坏）。
- 变体「跳管理器」Intent 可解析性以 `isInstalled` 探测为准（只判安装不保证可启动，失败回退既有 `onOpenShizuku` 链路）。
- README「30 个工具」为文档滞后；计数一律以 `ToolCatalog.tools` 运行时为准。

## 6. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-25 | 创建（v0.12.148）：工作台卡 + 四态 + 阶梯计数 + ULTRA 生效修正同批落库；真机矩阵（AC-004）待排期，如实标注。 |
