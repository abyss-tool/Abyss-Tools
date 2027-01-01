# N-DSG-005 · 策略执行与恢复链首路接线

| 字段 | 值 |
| --- | --- |
| 规格编号 | `N-DSG-005` |
| 当前状态 | 已实现（首路 `BATTERY_DUMPSYS` 真实执行 / 四层证据 / 账本 / 逆序恢复闭环 + 单测；其余路由 fail-closed，真机验收待补） |
| 优先级 / 里程碑 | P1 / M3 |
| 依赖 | `N-DSG-001`、`N-DSG-002`、`N-DSG-003`、`N-DSG-004`、`SHL-009` |
| 关联报告 | 研究报告第五章「四层判定」与第六章「一键恢复与状态事实位」 |

> 基线：当前 `main`（`38f61ba2` / v0.12.204），门禁 38 步（本批次不新增步骤）。

## 1. 背景与裁决

`N-DSG-004` 把策略面板挂进了四件套页面，但仍只做预览与选路：按钮不触发执行、账本恒空、恢复回调为 null。本批次把「选路 → 执行 → 证据 → 判定 → 账本 → 恢复」全链打通，但**只接已具备完整可断言闭环的首路**，其余 13 条路由诚实 fail-closed。

首路选 `DisguiseRoute.BATTERY_DUMPSYS`（R 层）的理由：

- 复用 `VerifiedShellActions.batterySpoof` 的官方 `dumpsys battery` 通道与逐字段读回断言（`batteryMatchesExpected`），是全仓唯一能拿到真实消费方读数证据的动作；
- 恢复走 `VerifiedShellActions.batteryReset`，`expect = { !it.updatesStopped }` 验证系统更新流已重启；
- `ActionRunner` 自带 apply→wait→verify→失败回滚语义，与 `EffectJudgement` / `SessionLedger` 的裁决口径正交且互补。

裁决边界：

- **不扩大白名单**：仅 `BATTERY_DUMPSYS` 可点「执行主路」；其余路由返回 `RouteFailure.CAPABILITY_MISSING` + `EffectEvidence(commandOk = false)`，绝把「未接执行器」说成「系统拒绝」或「已生效」。
- **不自动执行**：用户显式点击才下发命令；`needsConfirm` 等纪律仍由既有动作与页面承担。
- **不触碰像素证据**：`pixelOk` 恒为 false，UI 如实呈现「未取得」。

## 2. 交付范围

| 层 | 文件 | 内容 |
| --- | --- | --- |
| `feature:disguise` | `DisguiseStrategyCoordinator.kt`（新增） | 路由→`VerifiedAction` 白名单映射、`EffectState`→`EffectEvidence` 转换、逆序恢复与未支持项分列 |
| `feature:disguise` | `DisguiseStrategyEntry.kt`（修改） | 接入 `ShellGateway` / `ActionRunner` / 目标等级；「执行主路」按 `EffectJudgement` 回填四层证据、六态徽章与 `SessionEntry`；「一键恢复」真实回滚并清空账本 |
| `feature:disguise` | 四个 `*SpoofScreen.kt`（修改） | 传 `gateway` / `runner`，电量页另传 `settings.batteryLevel`；定位页补 `rememberVerifiedRunner()` |
| `feature:disguise` | `DisguiseStrategyCoordinatorTest.kt`（新增） | 假网关验证 APPLIED / REVERTED / BLOCKED / 账本逆序恢复 / 未支持项分列 |
| 规格 / 文档 | `N-DSG-005` 规格、`SPEC-INDEX`、README 路线图 | 登记新增规格与能力 |

## 3. 功能需求

| ID | 需求 |
| --- | --- |
| FR-001 | `DisguiseStrategyCoordinator.supportedRoutes` 只能包含 `BATTERY_DUMPSYS`；其余路由 `execute` 必须零命令下发且 `commandOk = false`。 |
| FR-002 | `EffectState.Applied` → `EffectEvidence(commandOk = true, configOk = true, pixelOk = false, appReadOk = true)`；`Reverted` 必须置 `rolledBack = true` 且 `configOk = false`；`Blocked` 必须 `commandOk = false`。 |
| FR-003 | UI 只消费协调器返回的证据并经 `EffectJudgement.judge` 裁决；`BLOCKED` / `REVERTED` 不写入 `SessionEntry`。 |
| FR-004 | 「执行主路」按钮仅在 `plan.primary in supportedRoutes` 且非忙碌时启用；其余套件保持禁用，不制造死点击。 |
| FR-005 | `onRestore` 按 `SessionLedger.restorePlan` 逆序调用 `coordinator.restore`，恢复后清空账本与上次证据，反馈「已恢复」或「部分未恢复」。 |
| FR-006 | `DisguiseRouteUi.kt` 与 `DisguiseStrategyEntry.kt` 零 `Shizuku.`、零 `VerifiedAction(`；所有系统动作经 `ActionRunner` + `VerifiedShellActions` 下发。 |

## 4. 设计取舍

- 首路而不是全 14 路：Demo Mode 缺像素取证、CarrierConfig delegate 未实现、Overlay 与开发者交还各有独立服务；若一次性把无证据路由都接进来，只会产出大量 `UNVERIFIED` 假动作。宁可白名单只有一条真实闭环。
- 协调器留在 `feature:disguise` 而非 `core:shell`：`core:shell` 不依赖 `core:common`（`RouteExecution` / `EffectJudgement` 在 common），跨层适配放在 feature 层最自然，且可直接纯 JVM 单测。
- 目标电量等级由电量页 `settings.batteryLevel` 传入，避免策略入口另造一套与既有页面冲突的电量设定。

## 5. 验收标准

| 编号 | 条件 |
| --- | --- |
| AC-001 | `DisguiseStrategyCoordinatorTest` 全绿（5 例：fail-closed、APPLIED 四层证据、ROM 回写 REVERTED、下发被拒 BLOCKED、恢复分列）。 |
| AC-002 | `python3 tools/route_ui_lint.py` / `verified_action_guard.py` / `ui_text_budget.py` / `spec_lint.py` 全通过；38 步门禁以 CI 为唯一事实源。 |
| AC-003 | 电量页展开「策略路由」，有 Shizuku 且主路为 `BATTERY_DUMPSYS` 时可点「执行主路」，显示四层证据与六态徽章，点「一键恢复」后系统电量恢复；其余套件按钮禁用。真机验收待补。 |

## 6. 风险与边界

- `BATTERY_DUMPSYS` 与电量页既有的「伪装模式」按钮共用同一 `dumpsys battery` 通道；从策略入口执行会改变同一系统状态，两者不是独立的双份伪装。
- 无像素证据与 App 级截图校验，本批次不宣称任何 P 层路由生效；`pixelOk` 恒 false。
- 其余 13 条路由的执行与恢复需各自的真实取证闭环（像素证据、instrumentation 委托、Overlay 服务对接）后再逐条扩白名单。

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-31 | 创建：打通 `BATTERY_DUMPSYS` 单路执行 / 证据 / 判定 / 账本 / 逆序恢复闭环；其余路由保持 fail-closed；未做其余路由执行器与真机验收。 |
