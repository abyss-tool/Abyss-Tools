# N-DSG-003 · 伪装多路命令编排与全路由选择

| 字段 | 值 |
| --- | --- |
| 规格编号 | `N-DSG-003` |
| 当前状态 | 已实现（纯 JVM 命令编排 + VerifiedAction 动作 + 单测 + UI 全路由清单；真机与 CI 裁决待补） |
| 优先级 / 里程碑 | P1 / M3 |
| 依赖 | `N-DSG-001`、`N-DSG-002`、`SHL-009`、`SHL-002` |
| 关联报告 | 研究报告第六章「策略路由设计」与 AOSP `packages/SystemUI/docs/demo_mode.md` |

> 基线：当前 `main`（`b8f12f96` / v0.12.102），门禁 27 步（本批次不新增步骤）。

## 1. 背景与裁决

`N-DSG-001` 已落地 14 条路由的枚举 / 元数据 / 选择内核，`N-DSG-002` 已落地 UI 骨架，但研究报告第六章明确标注的两条「增强路」在仓库里仍是空白：

- **SystemUI Demo Mode**（P 层，截图级）：AOSP `packages/SystemUI/docs/demo_mode.md` 给出广播协议，但全仓无命令编排。
- **真 CarrierConfig override**（R 层）：shell / instrumentation 委托两条通道的指令与回读均未实现，现有 L1 只是 `Settings.System` 写入（SHL-007，`ConfigWrittenOnly`）。

本规格把这两条路补成**可单测的纯 JVM 命令编排 + VerifiedAction 执行动作**，并让 `DisguiseRouteUi` 的全路由清单可逐条选择与能力置灰。裁决边界：

- 只做「命令形态 + 输出解析 + 执行动作工厂」，不碰系统 I/O、不写持久化配置（与 `ShizukuCommands` 同层）。
- 生效判定沿用 `EffectJudgement`：R 层必须 `appReadOk` 才 `APPLIED`，P 层必须像素证据才 `APPLIED`；`result=0` 仅代表广播送达，绝不作为生效证据。
- 合规：全部命令仅用于自有设备的显示 / 配置自检与截图；禁止用于绕过任何 App 风控、地区限制或账号判定（报告第十章）。

## 2. 交付范围

| 层 | 文件 | 内容 |
| --- | --- | --- |
| `core:shell` | `DisguiseRouteCommands.kt`（新增） | `DemoModeCommands`（门禁位 / enter/exit / 电量 / 网络 / 状态栏图标 / 时钟 / 广播解析）、`CarrierConfigCommands`（两通道写 / 回读 / 快照恢复 / 能力探测 / key 白名单） |
| `core:shell` | `VerifiedShellActions.kt`（修改） | `demoModeEnter` / `demoModeExit` / `carrierConfigWrite` 三个 VerifiedAction 动作工厂 + 两份 EffectScope |
| `core:shell` | `DisguiseRouteCommandsTest.kt`（新增） | 命令形态 / 白名单 fail-closed / 诚实输出解析 |
| `feature:disguise` | `EffectStateTexts.kt`（修改） | `registryRow` / `EffectLayer.honestHint` / `RecoveryKind.needsRestoreHint` 纯映射 |
| `feature:disguise` | `DisguiseRouteUi.kt`（修改） | `RouteRegistryCard`：按套件列全部 14 条路由、逐条锁定、能力不足置灰 |
| `feature:disguise` | `RouteRegistryRowTest.kt`（新增测试） | 置灰 / 三通道 / 层语义 / OEM 黑名单 |

## 3. 功能需求

| ID | 需求 |
| --- | --- |
| FR-001 | `DemoModeCommands` 的 datatype / 槽位 / 音量 / 蓝牙 / bars 参数必须走枚举白名单；时钟严格 24h HHmm 校验；非法输入就地拒绝（fail-closed）。 |
| FR-002 | `DemoModeCommands.parseBroadcast` 必须把 `result=0` 判为 `DELIVERED`（送达）而非生效；`Permission Denial` 判 `DENIED`；其它判 `UNKNOWN`。 |
| FR-003 | Demo Mode 门禁位 `sysui_demo_allowed` 是持久 `Settings.Global`；`restoreGate` 必须按写前原值写回（未设则删除），不得假定 `exit` 复位。 |
| FR-004 | `CarrierConfigCommands` 的 key 必须限制在 `ALLOWED_KEYS`，值必须拒绝 shell 元字符；`setValue` / `setOverride` / `restore` 均经此门禁。 |
| FR-005 | CarrierConfig 声明 R 层：`carrierConfigWrite` 的 `verify` 取 `appReadOk`（getLevel 变化）证据，缺省 null；`expect` 仅在证据为真时才 Applied，绝不拿回读自洽当 App 读数。 |
| FR-006 | `demoModeEnter` 的像素证据由回调注入，缺省 false；任何路径都不得把 `result=0` 映射成像素证据。 |
| FR-007 | 所有新增 VerifiedAction 必须显式提供 `verify` 与 `rollback`（禁假动作），回滚用写前快照逆序恢复单 key，不调批量 `clear-values`。 |
| FR-008 | `DisguiseRouteUi` 新增全路由清单：按套件列 14 条路由，逐条锁定；能力不足 / OEM 黑名单命中置灰（disabled 而非隐藏）；UI 仍零命令下发。 |
| FR-009 | 新增命令编排与 UI 清单均为纯 JVM / Compose 声明，编译与单测由 CI（JDK 17 + Android SDK 37）裁决。 |

## 4. 设计取舍

- **不新增门禁步骤**：本批次复用现有 `verified_action_guard.py`（已覆盖所有 VerifiedAction 构造点）、`route_ui_lint.py`（五锚点）、`ui_text_budget.py`（文案预算）；不新增步骤号，避免门禁重编号噪音。
- **demo datatype 无 5G**：AOSP 钉死 `1x/3g/4g/e/g/h/lte/roam`，5G 文案仍归 Overlay 覆盖层，不伪装成 Demo 能力。
- **R 层诚实**：CarrierConfig 只改 `getLevel()` 映射，`getDbm()` 不变是预期；`appReadOk` 由实现侧注入真实读数证据，内核缺省 null = 无法判定。
- **UI 清单置灰不隐藏**：能力不足的路由仍可见可朗读（TalkBack `stateDescription` 由 chip 语义承载），保留「为何不可选」。

## 5. 验收标准

| ID | 标准 |
| --- | --- |
| AC-001 | `DisguiseRouteCommandsTest` 全绿：命令形态、白名单拒绝、result=0 诚实解析、快照恢复、能力探测。 |
| AC-002 | `RouteRegistryRowTest` 全绿：能力置灰、OEM 黑名单、三通道非空、层语义、四套件覆盖。 |
| AC-003 | `verified_action_guard.py` / `route_ui_lint.py` / `ui_state_matrix.py` / `ui_text_budget.py` / `route_metadata_lint.py` 全通过。 |
| AC-004 | `bash tools/local_gate.sh --jvm` 27 步全绿（本地代理需 `no_proxy=127.0.0.1` 以供自测本地 HTTP 服务可达）。 |
| AC-005 | CI 四项（Build & Test / PR Title / PR Guard / Validate Manifests）全绿；Kotlin 编译与单测由 CI 裁决。 |
| AC-006 | 真机待验收：Demo Mode 接收器存在性（小米私有开关与 AOSP 广播是否并存）、CarrierConfig shell 通道在三星等机型的拒绝与委托降级、三档主题对比度 / TalkBack / RTL / reduced motion。 |

## 6. 风险与边界

- Demo Mode 的 `result=0` 陷阱：送达不等于生效，门禁位关闭或 OEM 移除接收器时同样返回 0；像素证据必须真机截图比对，缺省回调 false 即 fail-closed。
- CarrierConfig 的高 fragility：shell UID 被拒需降级 instrumentation 委托（隐藏 API + HiddenApiBypass），本批次只落命令编排，委托实现属后续批次。
- 合规红线：禁止用于绕过 App 风控 / 地区限制 / 账号判定；定位与深度机型伪装的高风险用途见报告第十章。
- 编译验证不在本地（无 JDK 17 / Android SDK 37），一律以 GitHub Actions 为唯一事实源。

## 7. 变更记录

| 版本 | 日期 | 变更 |
| --- | --- | --- |
| 0.1 | 2026-12-20 | 创建：Demo Mode / CarrierConfig 命令编排 + VerifiedAction 动作 + 全路由清单 UI；复用既有门禁不新增步骤。 |
