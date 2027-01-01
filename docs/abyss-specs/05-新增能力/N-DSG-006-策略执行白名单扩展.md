# N-DSG-006 · 策略执行白名单扩展

| 字段 | 值 |
| --- | --- |
| 规格编号 | `N-DSG-006` |
| 当前状态 | 已实现（白名单由 1 条扩为 3 条：`BATTERY_DUMPSYS` / `MODEL_SETTINGS_NAMES` / `SIGNAL_REAL_CONNECTIVITY`，含写前快照、显式锁定门槛与单测；其余 11 条仍 fail-closed，真机验收待补） |
| 优先级 / 里程碑 | P1 / M3 |
| 依赖 | `N-DSG-001`、`N-DSG-002`、`N-DSG-003`、`N-DSG-004`、`N-DSG-005`、`SHL-009` |
| 关联报告 | 研究报告第五章「四层判定」与第六章「一键恢复与状态事实位」 |

> 基线：当前 `main`（`e27290ab` / v0.12.227 / code 396），门禁 38 步（本批次不新增步骤）。

## 1. 背景与裁决

`N-DSG-005` 只接入 `BATTERY_DUMPSYS` 单路真实执行，四件套策略入口对其余路由保持禁用。本批次把已有 `VerifiedAction` 完整闭环的两条路由接入协调器：

- `DisguiseRoute.MODEL_SETTINGS_NAMES`（C 层）：复用 `VerifiedShellActions.deviceName`，`settings get global device_name` 逐字相等即决定性配置证据；不宣称 `Build.MODEL` 或第三方 App 读数变化（`appReadOk = false`）；
- `DisguiseRoute.SIGNAL_REAL_CONNECTIVITY`（R 层真实开关）：复用 `VerifiedShellActions.connectivity(AIRPLANE, true)`，下发官方 `cmd connectivity` 后读回 `settings get global airplane_mode_on`。决定性证据只到系统设置开关读回，未取得消费方读数证据（`appReadOk = false`），按 `EffectJudgement` 如实判为 `CONFIG_WRITTEN_ONLY`，绝不称「已生效」。

裁决边界：

- **写前快照对称恢复**：两条新增路由在执行前必须先读到写前原值；读不到即 fail-closed 拒绝执行（零下发）。设备名原值逐字写回，仅当原本未设覆写项时才 `deviceNameReset`；飞行模式按原布尔值写回。重复执行保留首次写前快照，避免把伪装态覆盖成「原值」。
- **真断网路由显式确认**：`SIGNAL_REAL_CONNECTIVITY.needsConfirm = true`，UI 层要求 `locked == route` 才允许点「执行主路」，不经自动主路或降级链触发真断网；未锁定时按钮禁用并提示「真断网路由须先锁定」。
- **不扩大到其他 11 条**：Demo Mode 缺像素证据、CarrierConfig 缺 App 读数证据、Overlay / 委托 / 档案 / 开发者交还各有独立服务，继续返回 `CAPABILITY_MISSING` + 证据全 false。

## 2. 交付范围

| 层 | 文件 | 内容 |
| --- | --- | --- |
| `feature:disguise` | `DisguiseStrategyCoordinator.kt`（修改） | 白名单扩至 3 条；设备名 / 飞行模式写前快照与逐字恢复；首次快照保护 |
| `feature:disguise` | `DisguiseStrategyEntry.kt`（修改） | 新增 `deviceName` 入参透传；`needsConfirm` 显式锁定门槛与禁用提示 |
| `feature:disguise` | `ModelSpoofScreen.kt`（修改） | 复用心智一致的页面设备名输入（留空回落当前档案名） |
| `feature:disguise` | `DisguiseStrategyCoordinatorTest.kt`（修改） | 假网关覆盖三条路由的 APPLIED / CONFIG_WRITTEN_ONLY / REVERTED / BLOCKED / 快照缺失 / 重复执行 / 逆序恢复 |
| 规格 / 文档 | `N-DSG-006` 规格、`SPEC-INDEX`、README 路线图 | 登记新增规格与能力 |

## 3. 功能需求

| ID | 需求 |
| --- | --- |
| FR-001 | `DisguiseStrategyCoordinator.supportedRoutes` 仅含 `BATTERY_DUMPSYS`、`MODEL_SETTINGS_NAMES`、`SIGNAL_REAL_CONNECTIVITY`；其余 11 条零命令下发且证据全 false。 |
| FR-002 | `MODEL_SETTINGS_NAMES` 成功产出 `EffectEvidence(commandOk = true, configOk = true, pixelOk = false, appReadOk = false)`，按 C 层判为 `APPLIED`；写前读不到原值即 `CAPABILITY_MISSING`。 |
| FR-003 | `SIGNAL_REAL_CONNECTIVITY` 成功产出同样证据，按 R 层判为 `CONFIG_WRITTEN_ONLY`；`needsConfirm` 由 UI 强制（`locked == route` 才可点执行）。 |
| FR-004 | 设备名恢复按写前快照逐字写回（原本 `"null"` 才删除覆写项），飞行模式按写前布尔值写回；重复执行不覆盖首次快照；无快照项列入 `RestoreOutcome.unsupported`。 |
| FR-005 | `EffectState.Reverted` 一律 `rolledBack = true` + `READBACK_MISMATCH` + `configOk = false`；`Blocked` 一律 `commandOk = false` + `CAPABILITY_MISSING`。 |
| FR-006 | UI 零命令下发，`DisguiseRouteUi.kt` / `DisguiseStrategyEntry.kt` 零 `Shizuku.`、零 `VerifiedAction(`；所有系统动作经 `ActionRunner` + `VerifiedShellActions`。 |

## 4. 设计取舍

- 先扩已有 `VerifiedAction` 闭环而不是接入半截动作：两条新增路由都自带 apply→wait→verify→rollback 与读回断言，协调器只负责写前快照、层证据映射与恢复分列，不另造执行语义。
- 飞行模式如实降级为 `CONFIG_WRITTEN_ONLY`：虽然它是 R 层真实开关，但证据仅到 `settings get`，不把「开关设置项读回相等」冒充「消费方读数变化」。
- 设备名恢复逐字写回而非一律删除覆写：避免把用户原本自定义的 `device_name` 抹成出厂名；只有写前本就未设时才走 `deviceNameReset`。
- `needsConfirm` 放在入口而非协调器：协调器是纯 JVM 内核，锁定属于 UI 会话状态；「自动主路永不触发真断网」由入口的 `canExecute` 与 `executePrimary` 双重守门。

## 5. 验收标准

| 编号 | 条件 |
| --- | --- |
| AC-001 | `DisguiseStrategyCoordinatorTest` 全绿（12 例：fail-closed、电量闭环、ROM 回写、下发被拒、恢复分列、设备名逐字恢复 / 未设删除 / 快照缺失、真断网 CONFIG_WRITTEN_ONLY / 原已开启保持 / 快照缺失、重复执行首次快照、读回不一致回滚）。 |
| AC-002 | `python3 tools/route_ui_lint.py` / `route_metadata_lint.py` / `verified_action_guard.py` / `ui_text_budget.py` / `spec_lint.py` 全通过；38 步门禁以 CI 为唯一事实源。 |
| AC-003 | 机型页展开「策略路由」，主路为 `MODEL_SETTINGS_NAMES` 且有 Shizuku 时可点「执行主路」，显示 C 层已生效与「一键恢复」逐字还原；信号页锁定 `SIGNAL_REAL_CONNECTIVITY` 后才可点执行，显示「配置已写入，读回未验证」，恢复后飞行模式回到写前原值。真机验收待补。 |

## 6. 风险与边界

- `MODEL_SETTINGS_NAMES` 与机型页既有「应用伪装」共用 `Settings.Global.DEVICE_NAME`，两条入口改动同一系统状态；`SIGNAL_REAL_CONNECTIVITY` 与信号页既有飞行模式开关同理，不是独立的双份伪装。
- 真断网路由一旦执行会关闭整机射频；虽然恢复走写前快照，仍可能短暂打断网络与推送，故强制显式锁定。
- 其余 11 条路由仍无执行器：Demo Mode 像素证据、CarrierConfig App `getLevel()` 证据与 instrumentation 委托、Overlay / 档案 / 开发者交还服务对接待后续批次逐条落闭环后再扩白名单。

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-31 | 创建：白名单扩至 3 条，新增写前快照对称恢复与真断网显式锁定门槛；其余 11 条路由保持 fail-closed；真机验收待补。 |
