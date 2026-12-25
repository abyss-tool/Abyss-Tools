# N-DSG-002 · 伪装策略 UI 接线与六态可视化

| 字段 | 值 |
| --- | --- |
| 规格编号 | `N-DSG-002` |
| 当前状态 | 已实现（纯 JVM 呈现内核 + Compose 接线 + 六态徽章扩展 + 静态门禁；真机验收待补） |
| 优先级 / 里程碑 | P1 / M3 |
| 依赖 | `N-DSG-001`、`ARC-006`、`N-UI-002`、`SHL-009`、`QA-003` |
| 关联报告 | 研究报告第十二章「伪装策略选择 UI 的 M3 / M3 Expressive 设计」 |

## 1. 背景与裁决

`N-DSG-001` 已把路由选路、四层判定、会话账本做成纯 JVM 内核，其规格 §8 两版变更记录均登记「**未做**：Android UI 接线与会话账本界面呈现」。研究报告第十二章补齐的正是这套界面设计。本规格把它落成代码，并给出一条明确边界：

- UI 只呈现内核事实，不自行选路、不下发命令、不写持久化配置；
- 执行仍由 `VerifiedAction` / `RouteSession` 与网关层承担；
- 六态 = `EffectVerdict` 五类 + 既有 `EffectState.ProfileOnly`，只有 `APPLIED` 允许成功主色。

## 2. 交付范围

| 层 | 文件 | 职责 |
| --- | --- | --- |
| core:common（纯 JVM） | `core/common/.../disguise/EffectPresentation.kt` | `EffectTone` 六态语气、`EffectPresentation` 短文案、四层证据时间线行、决定性层、计划摘要 |
| core:designsystem | `component/EffectBadge.kt` | 四态扩六态：颜色 role / 图标 / 形状 / 文案四通道各补两分支 |
| feature:disguise | `EffectStateTexts.kt` | `EffectVerdict.badgeTone()` / `honestLabel()` 接线 |
| feature:disguise | `DisguiseRouteUi.kt` | 三档选择卡、主路与降级链、四层证据时间线、六态徽章、逆序恢复入口 |
| 门禁 | `tools/ui_state_matrix.py` | 四态矩阵扩六态，新增「非成功态不进主色系」红线 |
| 门禁 | `tools/route_ui_lint.py` | UI 接线五锚点 / 映射穷尽 / 零命令下发 / 语气枚举（含自测） |
| 门禁入口 | `tools/local_gate.sh`、`.github/workflows/ci.yml` | 步数 30→31，新增 `[31/31] route_ui_lint.py` |
| 单测 | `EffectPresentationTest.kt`、`EffectVerdictBadgeTest.kt` | 纯 JVM 回归 |

## 3. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-001 | `EffectPresentations.of` 必须为五类 `EffectVerdict` 各给出非空状态词与诚实标注；只有 `APPLIED` 映射到 `EffectTone.APPLIED`。 |
| FR-002 | 四层证据时间线行顺序固定为「命令下发 / 配置回读 / 像素证据 / App 读数」，缺证据写「未取得」，不得显示缓存值或推断值。 |
| FR-003 | `decisiveLayer` 按路由宣称层给出决定性证据名；P 层只到「像素证据」，UI 不得暗示 App 读数改变。 |
| FR-004 | `EffectBadge` 六态四通道完备：`UNVERIFIED`→secondaryContainer + Info + largeIncreased；`CONFIG_WRITTEN_ONLY`→surfaceContainerHighest + Save + large；两态均禁用 primary 系 role 与对勾类图标。 |
| FR-005 | `DisguiseRouteUi.kt` 必须消费五锚点：四层证据、决定性层、三档选择、会话账本逆序恢复、`EffectBadge`；间距走 `AbyssSpacing`，文案短句，Text 显式取色。 |
| FR-006 | UI 文件零命令下发：不出现 `Shizuku.` 或 `VerifiedAction(`；执行与状态写入留在既有网关与 `RouteSession`。 |
| FR-007 | 恢复入口展示 `SessionLedger.restorePlan(entries)` 的条数与「后开先关」顺序，按钮把计划回调给调用方，不自行执行恢复。 |
| FR-008 | `route_ui_lint.py` 与扩态后的 `ui_state_matrix.py` 均带 `--self-test`，自动纳入 `local_gate.sh` 第 7 步自测基线。 |

## 4. 设计取舍

- 不引入新依赖、不动既有四态调用点语义；`EffectBadgeTone` 追加两个枚举值，`when` 表达式在既有调用点若非穷尽可能需补分支，故 `verdict.badgeTone()` 只在新增接线处使用，既有 `badgeTone()` 对 `EffectState` 的映射保持四态不变。
- 不接 `SegmentedButton` / `ButtonGroup`：三档与逐条锁定复用 `SelectableChip`，与 `N-UI-002` 工具型界面口径一致。
- 面板以 `DisguiseRouteStrategyUi` 单页骨架交付，**不改动四件套现有页面入口**（不改 ToolCatalog、不动导航地标）；后续接入具体页面时由该页传入 `RoutePlan` / `EffectEvidence` / `SessionEntry` 即可。
- 动效零新增：本批次不写 `tween(` / `spring(`，颜色过渡沿用 `EffectBadge` 既有 `motionScheme.defaultEffectsSpec()`；reduced motion 与 Mono 降级沿用主题总闸。

## 5. 验收标准

| 编号 | 条件 |
| --- | --- |
| AC-001 | `EffectPresentationTest` / `EffectVerdictBadgeTest` 全绿（六态语气、四层顺序、决定性层、计划摘要、映射不串味）。 |
| AC-002 | `python3 tools/ui_state_matrix.py` 报「六态 × 四通道矩阵完备」，`--self-test` 全绿。 |
| AC-003 | `python3 tools/route_ui_lint.py` 五锚点 / 映射 / 零下发 / 语气枚举全通过，`--self-test` 坏夹具全部被拒。 |
| AC-004 | `bash tools/local_gate.sh --jvm` 31 步全绿（本环境仅验证 Python 门禁；Gradle 构建与单测由 CI 的 JDK 17 + Android SDK 37 环境裁决）。 |
| AC-005 | 三档主题（深浅 / 动态取色 / Mono 与赛博档）、TalkBack 朗读、48dp 命中、RTL、reduced motion、Android 8/12/16 真机对比度与截图核验：待真机验收。 |

## 6. 风险与边界

- 本规格只交付「可嵌入的 UI 骨架 + 静态门禁」，四件套现有页面尚未挂载该面板，功能入口零变化；把面板挂到具体伪装页属于下一批次。
- 六态徽章扩了枚举值，若既有代码存在对 `EffectBadgeTone` 的穷尽 `when`，需由 Gradle 编译暴露并补齐（CI build 为唯一判决）。
- `EFFECT` 呈现文案为短句，完整解释留在规格与研究报告；不进 UI-001 长文案预算，不进 strings.xml 装饰串治理面。
- 真机层面仍未验证：各 OEM 私有 SystemUI 的 Demo 接收器、玻璃半透卡对比度、material3 锁定版本的 Expressive API 实际集合。

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-19 | 创建：研究报告第十二章与 `N-DSG-001` §8「未做」项的代码化落地 —— `EffectPresentation` 纯 JVM 内核、`EffectBadge` 六态扩展、`DisguiseRouteUi` Compose 接线、`ui_state_matrix` 扩态、`route_ui_lint` 新门禁（第 31 步）、两份规格与门禁入口同步。**未做**：四件套页面挂载该面板、真机验收。 |
