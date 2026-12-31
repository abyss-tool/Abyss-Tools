# N-DSG-004 · 伪装策略入口四件套挂载

| 字段 | 值 |
| --- | --- |
| 规格编号 | `N-DSG-004` |
| 当前状态 | 已实现（四件套策略预览入口 + 内核实时选路 + 入口契约单测；真机与 CI 裁决待补） |
| 优先级 / 里程碑 | P1 / M3 |
| 依赖 | `N-DSG-001`、`N-DSG-002`、`N-DSG-003` |
| 关联报告 | 研究报告第六章「策略路由设计」与第十二章「伪装策略选择 UI」 |

> 基线：当前 `main`（`757f2610` / v0.12.196），门禁 38 步（本批次不新增步骤）。

## 1. 背景与裁决

`N-DSG-002` 交付了 `DisguiseRouteStrategyUi` 单页骨架，`N-DSG-003` 补齐了全路由清单与多路命令编排，但两份规格均明确标注「未接入四件套现有页面入口」—— 面板尚不可达。本规格把面板挂进电量 / 机型 / 信号 / 定位四个现有页面的 LazyColumn，让策略路由从内部骨架变成用户可点可用的入口。

裁决边界：

- **只挂入口，不新增导航地标、不改 `ToolCatalog`**：每个套件页按自身 `DisguiseSuite` 展开对应策略预览，四个页面复用同一个 `DisguiseStrategyEntry`。
- **预览与执行分离**：入口只画内核事实（三档、计划、全 14 路由清单、四层证据、恢复计划），零命令下发、零持久化写入；证据为全 false、会话账本为空，因此不显示生效徽章，恢复按钮不渲染。
- **能力真实、OEM 真实**：`capabilities` 取自页面已有的 `PrivilegeSnapshot.capabilities`，`oemTag` 取自 `Build.MANUFACTURER.lowercase()`；禁用路由置灰而非隐藏。

## 2. 交付范围

| 层 | 文件 | 内容 |
| --- | --- | --- |
| `feature:disguise` | `DisguiseStrategyEntry.kt`（新增） | 可展开「策略路由」入口：`RouteContext` + `RoutePlanner.plan` 实时驱动 `DisguiseRouteStrategyUi` |
| `feature:disguise` | `DisguiseRouteUi.kt`（修改） | `DisguiseRouteStrategyUi` 增加 `scrollable` / `screenPadding` / 可空 `onRestore`；`RestorePlanCard` 无回调或无待恢复项时如实显示「无需恢复」 |
| `feature:disguise` | `BatterySpoofScreen.kt` / `ModelSpoofScreen.kt` / `SignalSpoofScreen.kt` / `LocationSpoofScreen.kt`（修改） | 各在能力守卫横幅之后挂 `DisguiseStrategyEntry`，传入本套件枚举与权限快照能力 |
| `feature:disguise` | `DisguiseStrategyEntryTest.kt`（新增） | 四套件入口契约：能力不足不虚标、有能力出主路、档位与 OEM 黑名单生效 |

## 3. 功能需求

| ID | 需求 |
| --- | --- |
| FR-001 | 四个伪装页面均须在 LazyColumn 内提供「策略路由」可展开入口，分别绑定 `DisguiseSuite.BATTERY` / `MODEL` / `SIGNAL` / `LOCATION`。 |
| FR-002 | 入口能力必须取自 `privilegeSnapshot.capabilities`（null 时取 `PrivilegeSnapshot().capabilities`，即空集），不得硬编码全能力。 |
| FR-003 | 展开态主路与降级链必须由 `RoutePlanner.plan(suite, RouteContext(capabilities, oemTag), tier, locked)` 实时计算；三档选择与逐条锁定经 Compose 状态驱动重算。 |
| FR-004 | 嵌入 LazyColumn 时关闭 `DisguiseRouteStrategyUi` 内层 `verticalScroll` 与屏边距，避免嵌套滚动无限高度约束与双重缩进。 |
| FR-005 | 预览态证据固定 `EffectEvidence(commandOk = false)`、`verdict = null`、`entries = emptyList()`、`onRestore = null`；UI 不得显示「已生效」徽章或可触发的恢复按钮。 |
| FR-006 | 入口零 `Shizuku.`、零 `VerifiedAction(`，与 `route_ui_lint.py` U3 纪律一致。 |

## 4. 设计取舍

- 用可展开 chip 而非常驻全清单：四件套页面本身已有模式卡与动作区，常驻 14 条路由清单会喧宾夺主；折叠态只占一个 chip 高度。
- 不给预览入口接 `RouteSession` 执行器：四件套现有执行路径仍是各页的 `VerifiedAction`，在预览入口另起一条执行链会造成双写与恢复账本分裂；执行接线留待独立批次。
- `onRestore` 设为可空回调（而非空体 lambda）：没有真实会话账本时从渲染层消除恢复动作，避免「按钮在但点了没用」的死点击。

## 5. 验收标准

| 编号 | 条件 |
| --- | --- |
| AC-001 | `DisguiseStrategyEntryTest` 全绿（四套件映射、能力不足、档位与 OEM 置灰）。 |
| AC-002 | `python3 tools/route_ui_lint.py` 与 `ui_state_matrix.py` 全通过；`--self-test` 全绿。 |
| AC-003 | `bash tools/local_gate.sh --jvm` 38 步全绿（合并判决以 CI 为唯一事实源）。 |
| AC-004 | 四个伪装页展开「策略路由」后可见主路 / 全路由清单，能力不足项置灰，无生效徽章与恢复按钮；真机截图核验待补。 |

## 6. 风险与边界

- 预览入口不改变任何系统真值；锁定路由只影响 `RoutePlan` 展示，不会自动触发伪装执行，用户仍需在既有页面点对应动作。
- `Build.MANUFACTURER` 为 OEM 黑名单的唯一判据；私有 ROM 的二次标识差异属真机验收项。
- `DisguiseRouteStrategyUi` 的可空 `onRestore` 是源码内唯一调用方的契约变更；若将来另页面复用并传入真实会话账本，须同时提供恢复回调。

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-25 | 创建：把 `N-DSG-002` 骨架挂进伪装四件套现有页面入口，能力取自权限快照，预览与执行分离；未做执行链接线与真机验收。 |
