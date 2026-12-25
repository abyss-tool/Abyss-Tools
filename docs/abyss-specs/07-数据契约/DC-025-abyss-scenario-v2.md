# DC-025 · 场景配置档契约 v2（abyss-scenario-v2）

> 深渊工具 Abyss Tools · 软件规格说明书（数据契约）  
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M4（M0 落契约）** ｜ 承载形态：**本地档位契约（v1 破坏性升级）** ｜ 基线：**v0.12.150 / versionCode 319** ｜ 编制日期：**2026-12-25（2026-12-26 实施修正）**

| 项 | 值 |
| --- | --- |
| 规格编号 | `DC-025` |
| 所属域 | 数据契约 |
| 承载形态 | 本地档位契约（新 schema；`DC-017` 保留为只读历史契约） |
| 当前状态 | 已实现（`ScenarioValidationV2` / `policy_contract_test.py` / `scenario_v2_gate.py` 三侧同值；真机回归见 `QA-013`） |
| 优先级 / 里程碑 | P1 / M4（M0 交付） |
| 标签 | 数据契约 · 六轴字段 · 单应用覆写 · 作用域 · 迁移桥 · 摘要信封 |
| 关联规格 | `N-SCN-002`（能力规格与消费方 / FEAT-050）、`DC-017`（v1 契约）、`DC-010`（夹具镜像）、`DC-016`（同批校验同构先例）、`SHL-009`（读回断言）、`N-BP-002`（触发器总线）、`N-ENG-008`（spec-lint） |
| 建议落盘路径 | `docs/abyss-specs/07-数据契约/DC-025-abyss-scenario-v2.md` |

---

## 1. 目标与范围

定义 `abyss-scenario-v2` 场景配置档：把 `DC-017` 的 3 组 4 字段扩展为**六轴字段 + 单应用覆写 + 作用域枚举 + v1 迁移桥 + 摘要信封 v2**，支撑 `N-SCN-002` 的自定义帧率 / 分辨率 / 画质 / 后台 / 内存驻留与「每个应用单独自定义操作」。

范围外：预览渲染、下发执行、会话还原与撤销语义见 `N-SCN-002`；运行时前台接线见 `N-BP-002`；命令语法门禁由 `SysControlCommands` 等既有单一事实源承担。

## 2. 现状锚点

- `feature/syspower/.../ScenarioV2Models.kt`：`ScenarioProfileV2` 数据模型 / `ScenarioContractV2` 取值域常量 / `ScenarioFieldV2` 作用域矩阵 / `ScenarioValidationV2` 校验 / `ScenarioMigration` 迁移桥 / `ScenarioCodecV2` 导出信封；
- `feature/syspower/.../ScenarioCommandsV2.kt`：字段 ↔ 命令 ↔ 读回 ↔ 旧态 token 的单一事实源；
- 夹具镜像：`feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json`；
- 门禁：`tools/policy_contract_test.py`（local_gate 第 14 步）、`tools/scenario_v2_gate.py`（第 32 步）。

## 3. 顶层字段全表

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `schema` | string | 精确 `abyss-scenario-v2`；不符即拒收（不回落 v1） |
| `id` | string | `^[a-z0-9][a-z0-9-]{0,63}$` |
| `version` | string | SemVer（`core:common.SemVer`，禁手写 split 比较） |
| `title` | string | ≤24 字符，禁 `[;&\|`$"'\\<>]` 等 shell 元字符 |
| `display` | object | 见 §4.1 |
| `quality` | object | 见 §4.2 |
| `scheduler` | object | 见 §4.3 |
| `memory` | object | 见 §4.4 |
| `overlay` | object | `{ "enabled": boolean }`，恒 `ProfileOnly` |
| `perApp` | array | 见 §5，≤64 条 |
| `triggers` | array | 见 §6 |
| `effectScope` | object | 见 §7 |

**通则（实施修正，见变更记录 0.2）**

- **严格 JSON**：出现上表与各分组表之外的任何键一律拒收（`deviceConfigCache` 给出改名提示），绝不静默忽略；
- **null = 不触碰**：除 `schema` / `id` / `version` / `overlay.enabled` 外，任一字段缺省或为 `null` 即表示「本档 / 本条目不下发该字段」，绝不把缺省当作清零或重置；
- **作用域枚举 `ScenarioScope`**：`GLOBAL_ONLY`（只能全局）、`GLOBAL_OVERRIDABLE`（全局键，允许会话式单应用覆写）、`PER_APP_NATIVE`（系统按包名 / UID 生效）、`ARCHIVE_ONLY`（仅档案）。字段与作用域的合法组合由 `ScenarioFieldV2` 静态矩阵裁定。

**全局块与单应用条目的越界规则**

| 位置 | 允许的字段 | 越界处理 |
| --- | --- | --- |
| 全局块（顶层 `display` / `quality` / `scheduler` / `memory`） | `GLOBAL_ONLY`、`GLOBAL_OVERRIDABLE`；`PER_APP_NATIVE` 字段只允许空操作值（`gameMode=unchanged`、`appOps` / `netPolicy` / `dozeWhitelist=default`、`reclaim=false`；`residency` 必须为空） | 其余取值拒收并提示「请放进 perApp 条目」 |
| `perApp[]` 条目 | `PER_APP_NATIVE`、`GLOBAL_OVERRIDABLE`；`preset` 只允许空或 `custom` | `GLOBAL_ONLY` / `ARCHIVE_ONLY` 字段出现即拒收 |

## 4. 六轴字段表与校验矩阵

### 4.1 `display`

| key | 形态 | 取值域 / 规则 | 作用域 |
| --- | --- | --- | --- |
| `refreshRate` | `{ mode, minHz?, peakHz? }` 或 `null` | `mode ∈ {auto, fixed, range}`；`fixed` 要求 `peakHz` 且 `minHz == peakHz`（`minHz` 缺省视为同值）；`range` 要求 `minHz <= peakHz`；两值均 30..240；`auto` 不得携带两值 | `GLOBAL_OVERRIDABLE` |
| `resolution` | `"reset"`、`"WxH"` 或 `null` | `320 <= W,H <= 4320`；下发时另按物理分辨率校验面积 ≤ 1.5 倍、长宽比偏差 ≤ 25% | `GLOBAL_OVERRIDABLE` |
| `density` | int 或 `null` | 120..640 | `GLOBAL_OVERRIDABLE` |
| `animationScale` | float 或 `null` | `{0, 0.5, 1.0, 1.5, 2.0}` | `GLOBAL_ONLY` |
| `brightness` | `"auto"`、int 或 `null` | int ∈ 1..255；`"auto"` = 系统接管；int = 手动档（下发时同时关闭自动亮度） | `GLOBAL_ONLY` |

校验失败理由示例：`refreshRate.range 要求 minHz <= peakHz：min=144 peak=120`、`resolution 超出取值域 320-4320：200x1080`。

### 4.2 `quality`

| key | 形态 | 规则 | 作用域 |
| --- | --- | --- | --- |
| `preset` | enum 或 `null` | `{standard, sharp, smooth, saver, custom}`；纯常量展开为刷新率 / 分辨率 / 动画速度目标，禁自由命令 | `GLOBAL_ONLY` |
| `gameMode` | enum 或 `null` | `{standard, performance, battery, custom, unchanged}`；`unchanged` 不产生命令；全局块只允许 `unchanged`；能力探测不过 → 应用时 `Blocked` | `PER_APP_NATIVE` |

`preset` 展开表（编译期常量，单测锁死；`custom` 与空值不展开，逐项取自定义值）：

| preset | refreshRate | resolution | animationScale |
| --- | --- | --- | --- |
| `standard` | auto | reset | 1.0 |
| `sharp` | fixed 120 | reset | 1.0 |
| `smooth` | range 60~120 | reset | 0.5 |
| `saver` | fixed 60 | reset | 0.5 |

**冲突规则**：`preset` 不是 `custom` 时，`display.refreshRate` / `display.resolution` / `display.animationScale` 不得同时显式给出（已由组合档展开），同时给出即拒收并提示改用 `custom`。

### 4.3 `scheduler`

| key | 形态 | 规则 | 作用域 |
| --- | --- | --- | --- |
| `background.appOps` | enum 或 `null` | `{allow, ignore, default}`，op = `RUN_IN_BACKGROUND` | `PER_APP_NATIVE` |
| `background.netPolicy` | enum 或 `null` | `{default, reject}`；`explicitAllow`（旧态 4）仅用于逐值还原，作为档位目标出现即拒收 | `PER_APP_NATIVE` |
| `background.dozeWhitelist` | enum 或 `null` | `{add, remove, default}`；`default` 为空操作 | `PER_APP_NATIVE` |

`RUN_ANY_IN_BACKGROUND` 同态镜像未纳入本版字段表（保持单 op 语义，见 `N-SCN-002` §15）。

### 4.4 `memory`

| key | 形态 | 规则 | 作用域 |
| --- | --- | --- | --- |
| `cacheProcesses` | `"default"`、int 字符串或 `null` | 16..128；`default` = delete 回系统默认 | `GLOBAL_ONLY` |
| `residency` | enum 或 `null` | `{active, working_set, frequent, rare, restricted, never}`（AOSP 桶 10/20/30/40/45/50） | `PER_APP_NATIVE` |
| `reclaim` | boolean 或 `null` | `true` = 一次性 `am force-stop`（先 `pm path` 系统应用守卫）；`false` / `null` 不产生命令 | `PER_APP_NATIVE` |

**语义声明（契约级诚实边界）**：`cacheProcesses` 与 `residency` 表达的是「后台进程缓存上限 / 后台调度分档（内存驻留倾向）」，**不承诺精确 MB 分配**，不提供单应用堆上限。任何把该组渲染为「为某应用分配 X MB」的 UI 文案属于冒称，由 `scenario_v2_gate.py` S4 静态拒绝。

## 5. `perApp[]` 单应用覆写

```json
{
  "pkg": "com.example.game",
  "inherit": false,
  "display": { "refreshRate": { "mode": "fixed", "minHz": 144, "peakHz": 144 }, "density": 400 },
  "quality": { "gameMode": "performance" },
  "scheduler": { "background": { "appOps": "allow", "netPolicy": "default", "dozeWhitelist": "add" } },
  "memory": { "residency": "active", "reclaim": false },
  "triggers": [ { "type": "FOREGROUND_PACKAGE", "value": "com.example.game", "cooldownSec": 120 } ]
}
```

| 规则 | 内容 |
| --- | --- |
| P-1 | `pkg` 精确匹配 `^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`（与 `DeviceIdleCommands.looksLikePackageName` 同源），禁通配、禁 `../`、禁 shell 元字符 |
| P-2 | 数组 ≤64 条、`pkg` 不重复；超限 / 重复拒收 |
| P-3 | `inherit=false`（或缺省）时**未给出的字段 = 不触碰**（不生成命令、不进报告成功计数）；`inherit=true` 时该条目只能携带 `triggers`（随全局档自动套用） |
| P-4 | 条目内只允许 `PER_APP_NATIVE` 与 `GLOBAL_OVERRIDABLE` 字段；`GLOBAL_ONLY` / `ARCHIVE_ONLY` 字段出现在条目内即拒收；`preset` 只允许空或 `custom` |
| P-5 | 任一条目携带 `GLOBAL_OVERRIDABLE` 字段时，顶层 `effectScope.needsGuard` 必须为 `true` 且 `invalidatedBy` 必须含 `FOREGROUND_CHANGE`；加载 / 导入时不一致即拒收，编辑保存时由 `ScenarioValidationV2.normalizeGuard` 自动提升 |
| P-6 | 条目 `triggers` 的 `FOREGROUND_PACKAGE.value` 必须等于该条 `pkg` |

## 6. `triggers[]`

| 规则 | 内容 |
| --- | --- |
| T-1 | `type ∈ {FOREGROUND_PACKAGE, TIME, BATTERY_LEVEL, CHARGING}`（沿用 `DC-017` 白名单） |
| T-2 | `value` 非空；`FOREGROUND_PACKAGE` 值须满足 P-1 包名正则，禁通配 |
| T-3 | `cooldownSec` 默认 60、0..3600；为负或超限拒收 |
| T-4 | 触发器仅登记意图；运行行为由 `N-SCN-002` 自动套用（场景页前台期间拉取前台快照 + WorkManager 周期核验）与 `N-BP-002` 总线承担；自动套用默认关闭 |

## 7. `effectScope`

`{ "invalidatedBy": [...], "needsGuard": boolean }`；`invalidatedBy` 必非空（声称永不失效 = 撒谎），允许值 `REBOOT` / `ROM_REWRITE` / `REAUTHORIZE` / `FOREGROUND_CHANGE` / `GUARD_LOST`，其余拒收；`needsGuard=true` 时 UI 提示「需要前台守护，当前系统版本可能不保活」。

## 8. 迁移桥（v1 → v2）

`ScenarioMigration.fromV1(v1)`（纯映射）与 `ScenarioMigration.fromV1List(raw)`（v1 存储文件，裸 JSON 数组）：

1. 严格解析 `abyss-scenario-v1`（未知键同样拒收）；`schema` 不符拒收，不回退、不猜测；
2. `display.refreshRate`：`auto` → `{mode:auto}`；整数字符串 `n` → `{mode:fixed, minHz:n, peakHz:n}`；`display.dpi` → `display.density`；
3. `scheduler.deviceConfigCache` → `memory.cacheProcesses`（`default` 原样保留）；
4. v1 没有的轴（分辨率 / 动画速度 / 亮度 / 单应用字段）保持「不触碰」—— 迁移不引入 v1 从未做过的写入；
5. `overlay` / `triggers` / `effectScope` / `id` / `title` 原样搬运；`version` 主版本 +1（`1.x.y` → `2.0.0`，写入迁移票，不假装原版）；
6. 生成 `MigrationTicket { fromSha256, toSha256, migratedAtMs, sourceSchema }`，与 v2 档位一同落盘（先落档位再落票）；v1 旧目录只读保留；
7. 迁移产物必须再过一次 `ScenarioValidationV2.validate`；任一坏档整体拒收且**旧档不变**（fail-closed）；
8. 迁移只执行一次：v2 档位文件已存在即返回既有迁移票（幂等），不重复写票。

v1 三内置档的迁移产物与 v2 内置档逐字段一致（`ScenarioV2Test` 锁死）。

## 9. 导出信封与夹具镜像

- `abyss-scenario-export-v2`：`{schema, generatedAtMs, contentSha256, profile}`；`contentSha256` = profile 段稳定字段序 JSON 的 SHA-256（小写 64hex）；导入重算比对，一字节不符即拒收；
- 往返字节一致（除 `generatedAtMs`），由 kotlinx-serialization 稳定字段序保证；
- 夹具镜像 `feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json` = `{"profiles": [...]}`，恰含 5 份：3 个内置档（daily / balanced / power-saver，与代码逐字段一致）+ 2 个自定义档（`game-custom` 全字段示例、`sharp-demo` 组合档示例）；`perApp` 共 3 条，覆盖「会话覆写」「`inherit=true` 仅触发器」「仅单应用字段」三种形态；
- 三侧同构：Kotlin `ScenarioValidationV2`、`tools/policy_contract_test.py`（v2 夹具校验 + 32 条坏输入自测）、`tools/scenario_v2_gate.py`（S1 取值域 / 枚举 / 作用域矩阵三源逐值比对，S2 perApp 边界）；契约变更须同步三处与夹具（`DC-010`）。

### 夹具样例（节选，含单应用覆写）

```json
{
  "schema": "abyss-scenario-v2",
  "id": "game-custom",
  "version": "2.0.0",
  "title": "游戏自定义示例",
  "display": { "refreshRate": { "mode": "fixed", "minHz": 144, "peakHz": 144 }, "density": 400 },
  "quality": { "preset": "custom", "gameMode": "unchanged" },
  "scheduler": { "background": { "appOps": "default", "netPolicy": "default", "dozeWhitelist": "default" } },
  "memory": { "cacheProcesses": "64", "reclaim": false },
  "overlay": { "enabled": true },
  "perApp": [
    {
      "pkg": "com.example.game",
      "inherit": false,
      "display": { "refreshRate": { "mode": "fixed", "minHz": 144, "peakHz": 144 }, "density": 400 },
      "quality": { "gameMode": "performance" },
      "scheduler": { "background": { "appOps": "allow", "netPolicy": "default", "dozeWhitelist": "add" } },
      "memory": { "residency": "active", "reclaim": false },
      "triggers": [ { "type": "FOREGROUND_PACKAGE", "value": "com.example.game", "cooldownSec": 120 } ]
    },
    { "pkg": "com.example.chat", "inherit": true,
      "triggers": [ { "type": "FOREGROUND_PACKAGE", "value": "com.example.chat", "cooldownSec": 60 } ] }
  ],
  "triggers": [],
  "effectScope": { "invalidatedBy": ["REBOOT", "ROM_REWRITE", "REAUTHORIZE", "FOREGROUND_CHANGE"], "needsGuard": true }
}
```

## 10. 失败语义与边界

- `schema` 不符 / 未知键 / SemVer 非法 / `id` 形态非法 / 标题超长或含元字符 / 任一字段超域 / 作用域组合非法 / `perApp` 通配或重复或超限 / `invalidatedBy` 空或含未登记项 / `needsGuard` 不一致 → 拒收并给人话错误（fail-closed）；
- 导入信封摘要不符 → 拒收（内容被改动或截断）；
- 迁移坏 v1 → 拒收且旧档不变；
- 读当前值失败 / 输出不可解析 / 能力探测未通过 → 应用侧该字段 `Blocked`（语义在 `N-SCN-002`），契约侧不猜测；
- 档位字段全为枚举 / 数值 / 限长标题 / 精确包名，**零可执行位**，禁携带脚本、命令字符串、URL。

## 11. 验收标准

| 编号 | 验收条件 | 状态 |
| --- | --- | --- |
| AC-001 | 坏档逐条拒收且理由人话可达（非法枚举 / 超域 / `minHz>peakHz` / 通配 pkg / 重复 pkg / >64 条 / 元字符标题 / 空 `invalidatedBy`）。 | 通过（`ScenarioV2Test` 校验矩阵 + `policy_contract_test.py --self-test`） |
| AC-002 | v1 → v2 迁移往返与迁移票摘要一致；坏 v1 拒收且旧档不变；重复迁移幂等。 | 通过（`ScenarioV2Test` 迁移用例） |
| AC-003 | 导出导入往返字节一致（除 `generatedAtMs`）+ 摘要篡改拒收。 | 通过（`ScenarioV2Test` 信封用例） |
| AC-004 | 夹具镜像经 `policy_contract_test.py`、`scenario_v2_gate.py`、`ScenarioV2Test` 三侧校验通过。 | 通过（local_gate 第 14、32 步） |
| AC-005 | 校验矩阵与 `ScenarioValidationV2` 逐条同构（字段表 / 作用域矩阵 / 取值域常量三源同值）。 | 通过（`scenario_v2_gate.py` S1） |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 夹具镜像校验。

## 12. 依赖与风险

**依赖**：`SemVer`、`SysControlCommands` 取值域常量、`SHL-009`（读回断言）、`DC-010`（夹具镜像）、`N-ENG-001`（门禁入口）。

**风险**：v2 为破坏性升级 → 迁移桥 + 摘要票 + 旧档只读 + `scenario_v2_enabled` 灰度可回退；字段「内存分配」易被误读为精确 MB → 契约级语义声明 + 静态文案门禁。

## 13. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-25 | 基于 `DC-017` 与组织 21 仓克隆研究创建：六轴字段表 / 作用域枚举 / `perApp[]` / 迁移桥 / 导出信封 v2 / 夹具镜像三侧同构。 |
| 0.2 | 2026-12-26 | 实施修正（随 `N-SCN-002` 实现落仓）：① 通则「null = 不触碰」推广到刷新率 / 分辨率 / 动画速度 / 缓存进程，迁移不引入 v1 未做过的写入；② 严格 JSON，未知键一律拒收；③ 明确全局块对单应用字段只收空操作值、条目内 `preset` 只收 `custom`；④ 组合档与显式显示字段冲突即拒收；⑤ `inherit=true` 条目只携带触发器；⑥ 迁移版本号规则改为主版本 +1。状态：已实现 · 待真机回归。 |
