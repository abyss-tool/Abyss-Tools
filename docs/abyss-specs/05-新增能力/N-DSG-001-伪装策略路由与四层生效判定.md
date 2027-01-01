# N-DSG-001 · 伪装策略路由与四层生效判定（DisguiseRoute / RoutePlanner / EffectJudgement）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）
> 来源：《深渊工具 · 伪装四件套多路方案与 Android 8~16 兼容矩阵研究报告》第六章「策略路由设计」与第五章「生效探测：四层判定不可混用」的代码化落地。

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-DSG-001` |
| 所属域 | 新增能力（cross-cutting：伪装四件套之上的策略层） |
| 承载形态 | 纯 JVM（零 Android 依赖，可单测） |
| 当前状态 | 已实现（纯 JVM 内核：路由 / 选路 / 判定 / 账本 / 会话编排 + 静态门禁 `route_metadata_lint.py`） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | 报告第六章（策略路由设计）· 第五章（四层判定）· 第十一章（落地优先级第四项） |
| 标签 | 策略路由 · 四层判定 · fail-closed · 元数据完整性 · 纯 JVM |

## 1. 目标与范围

把「每件套多路」从散落在注释与分支里的隐含知识，升级为**可枚举、可排序、可静态校验**的纯内核：

- **路由设计**（报告第六章）：`DisguiseRoute` 枚举按套件分组，每条路由自报 `maxLayer`（可达层 R/C/P）、`requires`（所需能力）、`persistent`（持久性）、`recovery`（恢复代价）、`oemBlacklist`；`RoutePlanner` 纯函数按能力快照与用户偏好选出主路 + 有界降级链。
- **四层判定**（报告第五章 / 第十一章）：`EffectJudgement` 把命令下发态、配置回读、像素证据、App 读数四个通道的证据裁决为 `EffectVerdict`，把「配置回读自洽 ≠ 已生效」钉死为代码。
- **会话编排**（报告第六章「失败自动降级与降级可见性」）：`RouteSession` 把主路 + 降级链逐条交给执行器取证、用 `EffectJudgement` 裁决、留痕入账本，产出「有序、有界、可解释」的执行轨迹；需当次确认的路由（真断网）不进自动降级链，Overlay 一族失败即转手动引导。

本规格**不含** Android UI 接线与会话账本的界面呈现（见 §8 变更记录与「落地下一步」），仅落地纯 JVM 内核与其单测、静态门禁。

## 2. 现状锚点

- `core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/DisguiseRoute.kt`（套件 / 可达层 / 恢复代价 / 路由元数据表）
- `core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/RoutePlanner.kt`（三档呈现 + 选择纯函数 + 降级链 + 模式放行真值）
- `core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/EffectJudgement.kt`（四层证据 → 判定）
- `core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/SessionLedger.kt`（会话账本逆序恢复计划）
- `core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/RouteSession.kt`（会话编排 + 有界降级 + 结构化失败码）
- 静态门禁：`tools/route_metadata_lint.py`（local_gate 第 19 步，含 11 例自测：9 例坏输入拒收 + 2 例合法零误报）
- 复用既有事实源：`DisguiseMode` / `Capability` / `PrivilegeSnapshot`（不改）；执行仍走既有 `VerifiedAction` / `ActionRunner`（不动）

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
| --- | --- |
| FR-001 | `DisguiseRoute` 每条路由必须声明五元元数据（suite / maxLayer / requires / persistent / recovery），缺一即静态门禁红。 |
| FR-002 | 可达层三分且有序：R（真实系统态）> C（配置写入）> P（仅像素 / 档案）；路由的 `requires ⊆ capabilities` 为放行超集判定（与功能放行同一公式）。 |
| FR-003 | `RoutePlanner.plan` 为纯函数：输入能力快照 + 探测事实 + 本地历史 + OEM，同输入必得同输出；排序键固定为「锁定优先 > 已验证层 > 可达层 > 失败率 > 恢复对称性 > 枚举 ordinal」。 |
| FR-004 | 可达层只在有验证证据时计分：未取证的 R 路由不得压过已验证的 P 路由（防「自洽即满分」重演）。 |
| FR-005 | 降级链有界（≤ `MAX_CHAIN`=3）；锁定路由仅在属于本套件、能力足够、未被 OEM / 档位排除时生效，否则忽略并回落自动选择。 |
| FR-006 | 三档呈现固定：省电 / 最稳（排除持久与手动交还）、最像（全部参与）、只看截图（只允许 P 层）。 |
| FR-007 | `EffectJudgement.judge` 按路由宣称层取唯一决定性证据：层 R 决定性证据是 App 读数，仅配置回读只能给 `CONFIG_WRITTEN_ONLY`；层 C 看配置回读；层 P 看像素证据；证据不足一律 `UNVERIFIED`，命令失败 `BLOCKED`，已回滚 `REVERTED`。 |
| FR-008 | 模式放行真值 `RouteModeTruth`：LOW / MEDIUM 只放行零系统写入的 P 层路由，HIGH 起放行全部。 |
| FR-009 | `SessionLedger.restorePlan` 逆序恢复：后开先关，同一路由只取最后一次，被拦截 / 已回滚 / 会话级 / 手动交还动作不进计划。 |
| FR-010 | 需当次确认的路由（`DisguiseRoute.needsConfirm`，如实断网）不进自动降级链，只能被用户显式锁定后执行；静态门禁哨兵钉住该标记的登记与误标。 |
| FR-011 | `RouteSession.run` 严格按 `RoutePlan.chain` 顺序执行，首次 `APPLIED` 即停并写账本；每步带结构化 `RouteFailure` 原因码（实现侧未给时按判定兜底推导）；Overlay 一族（`RecoveryKind.REMOVE_VIEW`）失败即停止降级并转手动引导。 |

## 4. 契约与接口

- `DisguiseSuite`：BATTERY / MODEL / SIGNAL / LOCATION；`EffectLayer`：P/C/R；`RecoveryKind`：REVERSIBLE_WRITE / SESSION_ONLY / REMOVE_VIEW / MANUAL_HANDOFF。
- `RouteContext(capabilities, verifiedLayers, failureRates, oemTag)` → `RoutePlan(suite, primary, chain, reason)`。
- `EffectEvidence(commandOk, configOk, pixelOk, appReadOk)` → `EffectVerdict`（APPLIED / CONFIG_WRITTEN_ONLY / UNVERIFIED / REVERTED / BLOCKED）。
- `SessionEntry(route, seq, startedAtEpochMs, verdict)` → `List<DisguiseRoute>`。
- `DisguiseRoute` 元数据六元：`suite / maxLayer / requires / persistent / recovery / oemBlacklist`，外加 `needsConfirm`（是否需当次确认）。
- `RouteExecutor.execute(route) → RouteExecution(evidence, failure?, rolledBack)` → `RouteSessionOutcome(steps, applied, handedOff, ledger)`；`RouteFailure` 为结构化原因码（`E_CONFIRM` / `E_SHELL_DENIED` / `E_NO_SUB` / `E_READBACK` / `E_APP_READ` / `E_PIXEL` / `E_CAPABILITY` / `E_TIMEOUT` / `E_EXEC`）。

## 5. 失败语义与边界

- 证据不足一律 `UNVERIFIED`，绝不静默升级为 `APPLIED`（fail-closed）。
- 无可用路由时返回 `primary = null` 的空计划，不猜测、不硬塞一条不可用路由。
- 诚实边界：本内核只做「选路」与「判据」的纯计算，不声称任何路由在具体机型上必然生效；真机可达层以 `verifiedLayers` 回读证据为准。

## 6. 验收标准

| 编号 | 验收条件 |
| --- | --- |
| AC-001 | 纯 JVM 单测：`DisguiseRouteTest` / `RoutePlannerTest` / `EffectJudgementTest` / `SessionLedgerTest` / `RouteSessionTest` 全绿（含确定性、降级链有界、未验证层不计分、四层判定矩阵、逆序恢复、有序降级与结构化原因码）。 |
| AC-002 | 静态门禁：`tools/route_metadata_lint.py` 元数据完整性 + 需确认标记哨兵 + 判定内核 fail-closed 哨兵，接入 `local_gate.sh` 第 19 步并带自测基线（9 例坏输入拒收 + 2 例零误报）。 |
| AC-003 | `spec_lint` 通过：本规格已登记 `SPEC-INDEX.md`，头字段齐全，编号唯一。 |
| AC-004 | 会话编排纪律：`RouteSession` 严格按链有序执行、首次生效即停并写账本；需确认路由不进自动降级链（显式锁定除外）；Overlay 失败转手动引导。 |

## 7. 依赖与风险

**依赖**

- 报告第六章 / 第五章 / 第十一章；既有 `DisguiseMode` / `Capability` / `PrivilegeSnapshot` / `VerifiedAction`。

**风险**

- 路由元数据与厂商真实可用性之间可能漂移：以 `oemBlacklist` 与 `verifiedLayers` 显式表达，真机数据回填后再收紧白 / 黑名单。
- 未验证层不计分会让「从未取证的新路」排序靠后：这是刻意的 fail-closed，取证（回读）后自然回到高位。

## 8. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-11 | 创建：报告第六章「策略路由设计」与第五章「四层判定」的代码化落地 —— `DisguiseRoute` / `RoutePlanner` / `EffectJudgement` / `SessionLedger` 四个纯 JVM 内核 + 40 例单测 + `tools/route_metadata_lint.py` 静态门禁接入 `local_gate.sh`（第 18 步）。**未做**：Android UI 接线与会话账本界面呈现。 |
| 0.2 | 2026-12-12 | 增补会话编排内核 `RouteSession`（有序 / 有界 / 可解释降级 + 结构化失败码 + 账本留痕）与 `DisguiseRoute.needsConfirm` 元数据（真断网路由不进自动降级链，只能显式锁定）；`route_metadata_lint.py` 新增「需确认标记」哨兵并接入 `local_gate.sh` 第 19 步（自测 9 例拒收 + 2 例零误报）。**未做**：Android UI 接线与会话账本界面呈现。 |
| 0.3 | 2026-12-19 | Android UI 接线与会话账本界面呈现由 `N-DSG-002` 承接：`EffectPresentation` 呈现内核、`EffectBadge` 六态扩展、`DisguiseRouteUi` Compose 骨架、`route_ui_lint.py` 第 25 步门禁；本规格的纯 JVM 内核与元数据门禁零改动。 |
