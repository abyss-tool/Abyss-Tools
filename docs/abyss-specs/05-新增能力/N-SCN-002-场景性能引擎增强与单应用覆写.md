# N-SCN-002 · 场景性能引擎增强：全维度参数与单应用覆写（FEAT-050）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 / 完整方案）  
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M4（M0~M4 同批实现，灰度开关默认关）** ｜ 承载形态：**BUILT_IN** ｜ 基线：**v0.12.150 / versionCode 319（实现落仓时的 main `183aa954`）** ｜ 编制日期：**2026-12-25（2026-12-26 实施修正）**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SCN-002` |
| 所属域 | 新增能力 |
| 承载形态 | BUILT_IN（沿用 `N-SCN-001` 先例落位 `:feature:syspower` + 独立工具页 `ScenarioScreen` + `ToolCatalog.ID_SCENARIO_ENGINE` 路由；**不新建模块**，模块数 40 已超方案上限 34） |
| 当前状态 | 已实现（`ScenarioV2Test` 34 例 + 第 32 步门禁 `scenario_v2_gate.py`；真机回归与灰度放量待排期，见 `QA-013`） |
| 优先级 / 里程碑 | P1 / M4（M0 契约 → M1 全局六轴 → M2 单应用覆写 → M3 自动套用 → M4 收口灰度；五个里程碑已在同一 PR 落地） |
| 标签 | 场景化 · 自定义帧率 · 后台 · 内存分配 · 画质 · 分辨率 · 单应用覆写 · 差异预览 · 读回断言 |
| 关联规格 | `FEAT-050`（功能域编号）、`N-SCN-001`（基线能力 / FEAT-045）、`DC-017`（v1 契约）、`DC-025`（`abyss-scenario-v2`，本方案新契约）、`FEAT-019`（性能页签，`SysControlCommands` 单一事实源）、`N-BP-002`（触发器总线）、`SHL-009`（VerifiedAction / 四态）、`N-ACC-001`（UsageStats 拉取式前台传感）、`N-BAT-001`（待机桶 / Doze 白名单 / 收编动作）、`N-NET-002`（uid-policy 生效态动作）、`N-POL-001`（条件自动切换）、`N-ENG-001`（本地门禁）、`N-ENG-008`（spec-lint）、`N-ENG-011`（地标完整性）、`QA-008`（追溯矩阵）、`QA-013`（本方案验收清单）、`QA-003`（Android 15/16 真机回归）、`QA-007`（性能回归基线）、`ARC-008`/`ADR-006`（纯 JVM）、`ADR-007`/`DC-010`（fail-closed / 夹具镜像）、`SEC-002`/`PLG-004`（URL 白名单）、`ADR-003`/`SEC-007`（targetSdk 28） |
| 建议落盘路径 | `docs/abyss-specs/05-新增能力/N-SCN-002-场景性能引擎增强与单应用覆写.md` |
| 配套交付 | `docs/abyss-specs/07-数据契约/DC-025-abyss-scenario-v2.md`、`docs/abyss-specs/08-测试与验收/QA-013-场景引擎增强验收清单.md`、`feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json`、`tools/scenario_v2_gate.py` |

---

## 1. 目标与范围

把 `N-SCN-001` 的「3 组 / 4 字段 / 3 内置档」升级为**六轴参数面板 + 单应用覆写 + 会话式自动套用**的完整场景性能引擎：每个应用都能单独配置自定义帧率、后台、内存驻留/分配、画质、分辨率，并在改前看到差异、改后看到逐字段读回断言的终态，绝不把「命令发出」当成「生效」。

### 1.1 用户诉求 → 字段 → 真实通道映射（本方案的诚实边界总表）

| 用户诉求 | 本方案字段 | 真实系统通道 | 是否支持单应用 | 诚实边界 |
| --- | --- | --- | --- | --- |
| 自定义帧率 | `display.refreshRate`（peak/min 分离） | `settings put/delete system peak_refresh_rate` / `min_refresh_rate` | **全局**；单应用走「会话式覆写」（前台切应用时改写全局键，退出回全局档） | 面板不支持的 Hz 由系统夹取；读回是 settings 真值，不是实际渲染帧率 |
| 分辨率 | `display.resolution` | `wm size WxH` / `wm size reset` | **全局**；单应用同上（覆写全局键，退出还原） | 显示驱动层 Override，重启失效；极端值可能破坏布局，取值域封顶 |
| 画质 | `quality`（组合档：分辨率 + DPI + 动画刻度 + 亮度/自动亮度 + `gameMode`） | `DisplayCommands` 既有指令 + `cmd game list-modes` / `cmd game mode <mode> <pkg>`（Android 12+，需能力探测） | `gameMode` 天然单应用；其余为全局组合项 | 不承诺 GPU/纹理/渲染分辨率直改；`cmd game` 缺失时该子项 `Blocked`，不假装成功 |
| 后台 | `scheduler.background`（appops / 后台流量 / Doze 白名单） | `appops set/get <pkg> RUN_IN_BACKGROUND`、`cmd netpolicy set uid-policy`、`dumpsys deviceidle whitelist ±pkg` | **天然单应用** | 只决定「能不能在后台跑/联网」，无速率与优先级语义 |
| 内存分配 | `memory.cacheProcesses`（全局）+ `memory.residency`（单应用待机桶 + 收编动作） | `device_config activity_manager max_cached_processes`、`am get/set-standby-bucket`、`am force-stop`（`pm path` 系统应用守卫） | 全局上限 + 单应用驻留档 | **不承诺精确 MB 分配**，不提供单应用堆上限（Android 无 adb 通道）；待机桶会被系统按使用习惯自行迁移 |
| 每个应用单独自定义操作 | `perApp[]` + `ScenarioResolver.merge` | 上述全部通道 + `UsageStatsForegroundSensor.latestForeground` 拉取式前台快照 | 是（本方案核心） | 全局键靠「前台覆写 → 退出还原」实现，必须声明 `needsGuard=true` 与失效条件，绝不冒充系统原生单应用刷新率/分辨率 |

**范围外（红线）**：不修改第三方应用进程内参数；不做超频 / 内核调度 / `setprop` 未公开项；不新增前台服务（FGS）、不新增开机自启接收器、不新增无障碍能力；不改 `targetSdk 28`；不引入 Hilt/KSP；不在业务代码硬编码远端 URL；不提供「帧率/性能提升百分比」类承诺文案。

---

## 2. 现状锚点（克隆研究实测，2026-12-25；实现落仓时按 main `183aa954` 复核）

### 2.1 克隆结果

`git clone` 在本环境因 pack 文件 I/O 失败，改用 `codeload` 的 `main` 分支 tarball 快照展开，源码树等价可读；**仓库内无 `.gitmodules`**，故「子仓库」不是 git submodule，而是 `README.md` / `AGENTS.md` 所述**组织仓库矩阵**：

- 开发仓 `Abyss-Tools`（实现落仓时 main `183aa954` / v0.12.150，`tools/` 31 步门禁族，本方案新增第 32 步）；
- 组织其余 20 仓：`Abyss-Tools-Release`、`Abyss-Plugins`、`Abyss-Tools-Preview`（孵化仓）、`abyss-plugin-app-builder` / `abyss-plugin-virus-guard` / `abyss-plugin-linux`（3 个引擎级插件仓）、14 个 `archived=true` 归档仓；
- 逐仓文件数、路径与核查结论见同批交付的《仓库克隆与矩阵核查报告.md》。

### 2.2 基线能力（`N-SCN-001` / `DC-017`，已实现 v0.12 M3）

| 现状 | 锚点 |
| --- | --- |
| 契约 `abyss-scenario-v1`：三组分层 `display` / `scheduler` / `overlay`，4 个字段（refreshRate / dpi / deviceConfigCache / overlay.enabled），内置三档（日常 / 平衡 / 省电） | `ScenarioProfile.kt`（`ScenarioDisplay` / `ScenarioScheduler` / `ScenarioOverlay` / `ScenarioTrigger` / `ScenarioEffect`） |
| 严格解析 + 校验矩阵 + 纯函数预览 + 逐字段应用引擎 + 导出信封 + 原子写存储 + 温控只读 | `ScenarioParsers` / `ScenarioValidation` / `ScenarioPlanner` / `ScenarioEngine` / `ScenarioCodec` / `ScenarioStore` / `ThermalReading` |
| UI：温控卡、档位行、差异预览对话框、四态徽章报告卡、自动套用默认关 + 二次确认、SAF 导入导出 | `ScenarioScreen.kt` |
| 15 例单测 + 夹具镜像 `feature/syspower/src/test/resources/scenario/scenario-profiles.json` | `ScenarioProfileTest.kt`、`tools/policy_contract_test.py`（local_gate 第 14 步） |
| 命令单一事实源 | `SysControlCommands.kt`（`DisplayCommands` / `DeviceConfigCommands` / `PerformanceCommands` / `AppOpsCommands` / `NetPolicyCommands` / `DeviceIdleCommands` / `PermissionAuditCommands`） |
| 生效态断言层 | `core/shell/VerifiedAction.kt`（`EffectScope` / `EffectState` 四态）、`ActionRunner.kt`（300ms 首验 + 1200ms 复验 → 回滚）、`SessionLogHub` / `RollbackRegistry` / `EffectStateStore` |
| 指令安全 | `ShizukuCommands.requireSafeToken`（`^[A-Za-z0-9._:-]+$`）/ `shellQuote`；`ShellGateway` + `ConcurrentShellGateway`（默认 4 并发）+ `ShellExecOptions` |
| 可复用的单应用通道（**本方案直接复用，不重造**） | `BatteryOptimizationCommands.kt` 的 `StandbyBucketCommands`（`am get/set-standby-bucket`，ACTIVE=10 … NEVER=50）、`BatteryDoctorCommands.forceStop` / `pmPath` / `isSystemApp`、`PackageUidIndex.listPackagesWithUid`（`pm list packages -U`）、`core/shell/NetTuneActions.kt`（uid-policy 读回断言 + 逐值还原）、`SysControlCommands.AppOpsCommands` / `NetPolicyCommands` / `DeviceIdleCommands` |
| 前台感知（已有拉取式传感器，无 FGS） | `app/src/main/kotlin/com/abyss/tools/privilege/UsageStatsForegroundSensor.kt`：`latestForeground()` 近 10s `ACTIVITY_RESUMED` 快照；**无权限/无数据 → null（当作未知，不当作桌面）** |
| 导航与登记 | `ToolCatalog.ID_SCENARIO_ENGINE`（`core/common/ToolCatalog.kt:158`）、`AbyssRoot.kt:1785` 路由、`tools/landmarks.txt:145` 地标、`SPEC-INDEX.md:307` 登记 |
| CI 与门禁 | `.github/workflows/ci.yml`（manifests 任务调用 `tools/local_gate.sh --jvm`）、`tools/local_gate.sh` 共 31 步（本方案前）、`tools/spec_lint.py`、`tools/verified_action_guard.py`、`tools/ui_state_matrix.py`、`tools/ui_text_budget.py`、`tools/ui_token_lint.py` |

### 2.3 现状缺口（本方案要补的）

1. 字段只有 4 个，`wm size`（分辨率）、动画刻度、亮度、待机桶、appops 后台、`cmd game` 画质等既有命令能力**没有进入档位契约**；
2. `display.refreshRate` 只能写同一个 Hz 到 peak 与 min，无法表达「60~120 自适应区间」；
3. 契约无 `perApp[]`，`FOREGROUND_PACKAGE` 触发器仅登记 schema、未接线（`N-BP-002` 待落地）；
4. 自动套用开关只记忆 pref，开启后不产生任何实际套用行为（UI 已诚实标注）；
5. 全局键（刷新率/DPI/分辨率）与单应用诉求天然冲突，基线没有任何「覆写 → 还原」的会话模型。

---

## 3. 总体设计

### 3.1 四层结构（沿用 `ARC-008` / `ADR-006` 纯 JVM 纪律）

```
契约层  DC-025 abyss-scenario-v2     纯 JVM：模型 / 解析 / 校验 / v1→v2 迁移桥 / 导出信封
规划层  ScenarioResolver + ScenarioProbe + ScenarioPlannerV2
        纯函数：全局档 × 单应用覆写 → 目标字段集；能力探测结果 → 差异预览行（零 gateway，AC-001）
执行层  ScenarioEngineV2             逐字段 VerifiedAction → ActionRunner 读回断言 → 四态报告
        RollbackRegistry / SessionLogHub / EffectStateStore / ConcurrentShellGateway
UI 层   ScenarioScreen（六轴面板 + 应用列表 + 单应用详情 + 差异预览 + 报告 + 自动套用）
        core:designsystem 组件体系（SegmentedButton / ModalBottomSheet / EffectBadge / …）
```

**单一事实源纪律**：命令一律由 `ScenarioCommandsV2` 显式声明并复用 `SysControlCommands` / `BatteryOptimizationCommands` / `NetDiagCommands` 的既有门禁；预览与执行共用同一 `commandPreview`；裸参数一律 `requireSafeToken`；自由文本一律 `shellQuote`；档位文件零可执行位（禁 shell 元字符标题、禁脚本字段）。

### 3.2 六轴字段模型

| 组 | 字段（新契约 key） | 作用域枚举 | 说明 |
| --- | --- | --- | --- |
| `display` | `refreshRate`、`resolution`、`density`、`animationScale`、`brightness` | `GLOBAL_ONLY`（`GLOBAL_OVERRIDABLE` 表示允许会话式单应用覆写） | 显示与刷新；`wm`/`settings` 官方通道 |
| `quality` | `gameMode`、`preset` | `PER_APP_CAPABLE` / `GLOBAL_ONLY` | 画质组合档；`preset` 是派生快捷档（不新增命令） |
| `scheduler` | `background`、`deviceConfigCache`（v1 兼容别名） | `PER_APP_CAPABLE` / `GLOBAL_ONLY` | 后台运行与缓存进程调度 |
| `memory` | `cacheProcesses`、`residency`、`reclaim` | `GLOBAL_ONLY` / `PER_APP_CAPABLE` | 全局内存分配上限 + 单应用驻留档 + 一次性收编 |
| `overlay` | `enabled` | `ARCHIVE_ONLY` | 保留 v1 语义：恒 `ProfileOnly`，无消费方，绝不显示为成功 |
| `triggers` / `effectScope` | 同 v1 扩展 | — | 触发器白名单 + 失效条件 + `needsGuard` |

**作用域三值**（`ScenarioScope`）：`GLOBAL_ONLY`（只能全局）、`PER_APP_NATIVE`（系统本来就按包名/UID 生效）、`GLOBAL_OVERRIDABLE`（全局键，靠会话式覆写提供单应用体验）。`ARCHIVE_ONLY` 保留给 `overlay`。校验层拒收「字段与作用域不匹配」的档位（例如把 `PER_APP_NATIVE` 字段写进全局块）。

### 3.3 覆盖与还原模型（本方案核心，解决「每个应用单独自定义」与全局键的矛盾）

```
全局档 G（一次下发，长期生效）
  └─ perApp[P] 覆写集（仅当前前台包 P 生效）
       前台切换 P→Q：先「撤销 P 的 GLOBAL_OVERRIDABLE 覆写」→ 再套用 Q 的覆写集
       退出到桌面 / 权限丢失 / 重启 / 重新授权 / cooldown 到期：一律回全局档 G
       PER_APP_NATIVE 字段（appops / 待机桶 / uid-policy / Doze / gameMode）不做还原，按包持续生效
```

- `ScenarioResolver.merge(global, perApp, foregroundPkg, capability)` 为**纯函数**，输出 `List<TargetField>`（含 `scope`、`priorValueToken`、`command`、`verifyCommand`、`expect` 规则名、`honestLabel`、`invalidatedBy`）；
- 每次会话覆写都带 `EffectScope(needsGuard = true)`，UI 明示「需前台感知与连续核验，当前系统版本可能不保活」；
- 还原动作用 `RollbackRegistry` 登记的 `VerifiedAction`，读回断言目标 = 全局档该字段值，读不到 → `Blocked` 并保留「未还原」告警，绝不静默；
- 全局键的「单应用」是**会话语义**，UI 文案必须写「前台切换时改写系统全局键，退出即还原」，禁止写「为某应用单独设置刷新率」（`N-SBAR-001` 同款冒称红线）。

### 3.4 能力探测（`ScenarioProbe`）

每字段一份探测表，启动时/首次进入应用详情时以只读命令探测一次，结果 `SUPPORTED` / `UNSUPPORTED` / `UNKNOWN`（`UNKNOWN` 保守按 `UNSUPPORTED` 处理），缓存于内存并随 `UiState` 三态渲染：

| 字段 | 探测命令 | 判定 |
| --- | --- | --- |
| refreshRate / density / animationScale / brightness | 对应 `settings get …` | 有回显且可解析 → SUPPORTED |
| resolution | `wm size` | `DisplayCommands.parseSize` 非空 → SUPPORTED |
| cacheProcesses | `device_config get activity_manager max_cached_processes` | 命令可达（`"null"` 为合法默认）→ SUPPORTED |
| residency | `am get-standby-bucket <pkg>` | `StandbyBucketCommands.parse` 非空 → SUPPORTED |
| background.appops | `appops get <pkg> RUN_IN_BACKGROUND` | `AppOpsCommands.parseMode` 非空 → SUPPORTED |
| background.netPolicy | `cmd netpolicy get uid-policy <uid>` | `NetPolicyCommands.parseUidPolicy` 非空 → SUPPORTED |
| background.doze | `dumpsys deviceidle whitelist` | 输出可读 → SUPPORTED |
| quality.gameMode | `cmd game list-modes <pkg>` | 命令存在且回显属于 `{standard, performance, battery, custom, unsupported}` → SUPPORTED；`Unknown command` / `Error` → UNSUPPORTED |

探测失败只在**预览 / 报告**里把该字段标 `Blocked`（人话原因 + 建议），其余字段独立继续；绝不整档拒绝、绝不整档假成功（`N-SCN-001` 失败语义不变）。

---

## 4. 字段全表与命令映射（逐字段可验证）

> 记号：`R` = 读回命令，`P` = 纯 JVM 解析函数，`E` = 一致性断言。所有写入封装为 `VerifiedAction`（apply → 300ms/1200ms 两次读回 → 不一致自动 rollback → `Reverted`）。

### 4.1 `display`（全局 / 会话覆写）

| 字段 | 取值域 | 写命令 | R / P / E |
| --- | --- | --- | --- |
| `refreshRate` | `{ "mode": "auto" \| "fixed" \| "range", "peakHz": 30..240, "minHz": 30..240 }`；`fixed` 时 min=peak；`range` 要求 `minHz <= peakHz` | `auto` → `PerformanceCommands.resetRefreshRates()`；`fixed/range` → `settings put system peak_refresh_rate <peak>.0 && settings put system min_refresh_rate <min>.0` | `PerformanceCommands.readPeakRefreshRate()` / `readMinRefreshRate()`；`parseRefreshRate()`；`E` = 两键回读值分别等于目标浮点值，`auto` 时两键均为 `"null"` |
| `resolution` | `"reset"` 或 `"WxH"`；`320 <= W,H <= 4320`，面积 ≤ 物理分辨率 1.5 倍，且 `W/H` 与物理长宽比偏差 ≤ 25%（防布局破坏） | `DisplayCommands.setSize(w,h)` / `resetSize()` | `DisplayCommands.readSize()` / `parseSize()`；`E` = Override 优先值等于目标，`reset` 时无 Override 行 |
| `density` | `null`（不触碰）或 `120..640` | `DisplayCommands.setDensity(d)` / `resetDensity()` | `readDensity()` / `parseDensity()`；`E` = 值相等 |
| `animationScale` | `0 / 0.5 / 1.0 / 1.5 / 2.0` | `DisplayCommands.setAnimationScale(scale)`（三表链式 `&&`） | `readAnimationScale()` / `parseAnimationScale()`；`E` = 相等 |
| `brightness` | `null` / `1..255` / `"auto"`；`"auto"` → `setAutoBrightness(true)` | `DisplayCommands.setBrightness` / `setAutoBrightness` | `readBrightness()` / `readAutoBrightness()` + 对应 `parse*`；`E` = 对应键一致 |

`honestLabel` 例：`"settings 官方键，重启保持，ROM 可能回写"`、`"wm size 显示驱动层覆写，重启失效需重下"`、`"回读是设置真值，不是实际渲染帧率；面板不支持的 Hz 会被系统夹取"`。失效条件：`REBOOT` / `ROM_REWRITE` / `REAUTHORIZE` / `FOREGROUND_CHANGE`（会话覆写专属）。

### 4.2 `quality`（画质组合档）

| 字段 | 取值 | 写 / 读回 |
| --- | --- | --- |
| `preset` | `standard` / `sharp` / `smooth` / `saver` / `custom` | **派生档，不新增命令**：编译期展开为 `display.resolution` + `density` + `animationScale` + `refreshRate` 的组合目标（展开表为纯常量，单测锁死）；`custom` 表示逐项取自定义值 |
| `gameMode` | `standard` / `performance` / `battery` / `custom` / `unchanged` | `cmd game mode <mode> <pkg>` / `cmd game list-modes <pkg>`；`E` = 回显小写匹配目标；`unchanged` = 不产生命令（不进报告成功计数） |

诚实边界：`preset` 是「组合快捷档」，UI 必须列出它展开后的每一条命令；`gameMode` 只在探测通过且系统为 Android 12+ 时可用，其余情况 `Blocked("该设备无 GameManager 通道")`，**不得**退化为「画质已优化」。`quality` 不承诺纹理/GPU/超分改动。

### 4.3 `scheduler`（后台，天然单应用）

| 字段 | 取值 | 写 / 读回 |
| --- | --- | --- |
| `background.appOps` | `allow` / `ignore` / `default`（`RUN_IN_BACKGROUND`，可选 `RUN_ANY_IN_BACKGROUND` 同态镜像） | `AppOpsCommands.state(pkg, op, mode)` / `query` / `parseMode`；`E` = 回显 mode 相等 |
| `background.netPolicy` | `default`(0) / `reject`(1) / `explicitAllow`(4，仅在旧态为 4 时允许逐值还原，不主动新写 4) | `NetPolicyCommands.setUidPolicy(uid, …)` / `getUidPolicy` / `parseUidPolicy`；UID 取 `PackageManager.getApplicationInfo(pkg,0).uid`，取不到 → `Blocked`；`E` = 整数相等 |
| `background.dozeWhitelist` | `add` / `remove` / `default` | `DeviceIdleCommands.add(pkg)` / `remove(pkg)` / `whitelist()`；`E` = `parseWhitelist` 结果包含/不包含目标包；系统内置条目移除被拒 → 原样报错，不吞 |
| `background.deviceConfigCache` | v1 兼容别名，语义迁移到 `memory.cacheProcesses` | 迁移桥把 v1 值搬运到 v2 的 `memory.cacheProcesses`，不改命令 |

`honestLabel`：`"只决定后台能不能跑/联网，无速率与优先级语义"`（与 `NetTuneActions.UID_POLICY_SCOPE` 口径一致）。

### 4.4 `memory`（内存分配）

| 字段 | 取值 | 写 / 读回 |
| --- | --- | --- |
| `cacheProcesses` | `"default"` 或 `16..128` | `DeviceConfigCommands.setMaxCachedProcesses` / `resetMaxCachedProcesses` / `readMaxCachedProcesses` / `parseMaxCachedProcesses`；`E` = 相等或 `"null"` |
| `residency` | `active` / `working_set` / `frequent` / `rare` / `restricted` / `never` | `StandbyBucketCommands.set(pkg, bucket)` / `get(pkg)` / `parse`；`E` = 桶值/名相等；撤销 = 恢复下发前桶值 |
| `reclaim` | `true` = 一次性 `am force-stop <pkg>`（先 `pm path` 系统应用守卫，系统应用拒绝并原样报错）/ `false` = 不产生命令 | 读回 = `pidof <pkg>`：exit 0 且有 PID = 运行中，exit 1 且零输出 = 已停止；其余（命令缺失 / 报错 / 超时）→ `Blocked`，绝不把「命令成功」算作「内存已释放」 |

诚实边界：**不承诺精确 MB 分配**；`residency` 的官方语义是「后台调度分档，系统按使用习惯自行迁移」，不构成长效保活承诺；无单应用堆上限通道的诉求在 UI 明示「当前 Android 无 adb 通道」，不提供假滑杆。

### 4.5 `overlay` / `triggers` / `effectScope`

- `overlay.enabled=true` 保持 v1 行为：显式 `EffectState.ProfileOnly`，不计入成功计数，无 FGS；
- `triggers` 白名单扩为 `{FOREGROUND_PACKAGE, TIME, BATTERY_LEVEL, CHARGING}`，新增 `value` 形态规则（`FOREGROUND_PACKAGE` 值必须过与包名一致的正则，禁通配）；`cooldownSec` 默认 60、上限 3600；
- `effectScope.invalidatedBy` 必非空，新增可选 `FOREGROUND_CHANGE` / `GUARD_LOST`；`needsGuard` 在存在 `GLOBAL_OVERRIDABLE` 会话覆写或开启自动套用时**强制为 true**（校验层自动提升并在预览中提示）。

---

## 5. 数据契约 `DC-025 abyss-scenario-v2`（摘要，完整版见配套文件）

```json
{
  "schema": "abyss-scenario-v2",
  "id": "balanced",
  "version": "2.0.0",
  "title": "平衡",
  "display": {
    "refreshRate": { "mode": "range", "minHz": 60, "peakHz": 120 },
    "resolution": "reset",
    "density": null,
    "animationScale": 1.0,
    "brightness": "auto"
  },
  "quality": { "preset": "custom", "gameMode": "unchanged" },
  "scheduler": {
    "background": { "appOps": "default", "netPolicy": "default", "dozeWhitelist": "default" }
  },
  "memory": { "cacheProcesses": "default", "residency": "frequent", "reclaim": false },
  "overlay": { "enabled": false },
  "perApp": [
    {
      "pkg": "com.example.game",
      "inherit": false,
      "display": { "refreshRate": { "mode": "fixed", "peakHz": 144, "minHz": 144 }, "resolution": "reset", "density": 400 },
      "quality": { "preset": "custom", "gameMode": "performance" },
      "scheduler": { "background": { "appOps": "allow", "netPolicy": "default", "dozeWhitelist": "add" } },
      "memory": { "residency": "active", "reclaim": false },
      "triggers": [ { "type": "FOREGROUND_PACKAGE", "value": "com.example.game", "cooldownSec": 120 } ]
    }
  ],
  "triggers": [],
  "effectScope": { "invalidatedBy": ["REBOOT", "ROM_REWRITE", "REAUTHORIZE", "FOREGROUND_CHANGE"], "needsGuard": true }
}
```

**契约纪律**

- `schema` 必须精确等于 `abyss-scenario-v2`；v1 档位由 `ScenarioMigration.fromV1()` 显式升级，**未知字段 / 坏 JSON / 非法 SemVer / 路径穿越 / 元字符标题一律拒收**，绝不静默降级成 v1 或「当作成功」；
- `perApp[].pkg` 精确包名（`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`），禁通配、禁重复、最多 64 条（防档案膨胀）；`inherit=false` 时未给出的字段视为「不触碰」而非「清零」；
- 所有字段为枚举 / 数值 / 限长标题 / 包名，**零可执行位**；导出信封 `abyss-scenario-export-v2` = `{schema, generatedAtMs, contentSha256, profile}`，摘要为 profile 段 JSON 的 SHA-256，导入重算比对，一字节不符即拒收；往返字节一致（除 `generatedAtMs`）；
- 夹具镜像：`feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json`（`DC-010` 纪律），与 Kotlin `ScenarioValidationV2`、`tools/policy_contract_test.py` 扩面、`tools/scenario_v2_gate.py` 三侧同构校验；契约变更必须同步三处；
- 存储：`ScenarioStore` 目录升级为 `filesDir/scenario-v2/`，v1 旧档**只读迁移一次**（迁移前后各算一次摘要并写迁移票，失败保留旧档不动），原子写 `tmp → rename`，坏档 fail-closed 保留旧档。

---

## 6. 界面与操作选项（完整交互 spec）

### 6.1 页面结构（沿用 `ScenarioScreen`，五个区）

1. **页头 / 状态条 / Shizuku 门卡**：保留 v1；状态条新增「能力探测 X/Y 可用」只读 chip（`UiState` 三态，Loading 不显示假数据）。
2. **温控（只读）**：保留 v1（`BatteryManager` + 12 个热区节点，5s 刷新；不可读显示「不可用」而非 0）；新增「温度阈值自动回全局档」开关（默认关，二次确认，阈值 35~55℃，仅触发还原动作，不做温控写入）。
3. **全局参数面板**（六轴，分组 `SectionHeader` + `SectionCard`，全部用 M3 组件体系：`SegmentedButton` 选档、`Slider`/`InputChip` 数值、`Switch` 开关、`ModalBottomSheet` 高级项、`Tooltip` 解释 `honestLabel`）：
   - 帧率：模式三选（自适应 / 固定 / 区间）+ peak/min 两个滑杆（30~240，步长 1，`minHz <= peakHz` 实时钳位）+ 当前读回值；
   - 分辨率：`reset` / 自定义 W×H 输入 + 物理分辨率提示 + 取值域校验人话错误；
   - 密度 / 动画刻度 / 亮度：各自三档或滑杆；
   - 画质：`preset` 五选 + 展开后的命令清单（只读）+ `gameMode` 提示（探测不可用即灰化并显示原因）；
   - 后台：appops 三态、后台流量 0/1、Doze 白名单 add/remove/default；
   - 内存：全局缓存进程 16~128（或 default）、单应用驻留桶六档示例、一次性收编开关（带系统应用守卫提示）。
4. **应用列表 + 单应用详情**（本方案新增）：
   - 列表数据源 = `PackageManager.getInstalledApplications`（本进程可读，零新权限），按应用名排序 + `SearchBar` 过滤；每行显示「继承全局 / 已自定义 N 项 / 会话覆写生效中」`LabeledStatusChip`；
   - 详情 = 全屏页（返回栈复用 `ARC-004`），每个轴一个「继承 / 自定义 / 禁用」`SegmentedButton`；选「自定义」才展开该轴控件；页脚常驻 `honestLabel`：「刷新率/分辨率/DPI 为系统全局键，切换应用时改写、离开时还原」；
   - 详情页提供「仅预览此应用」「下发此应用覆写」「还原到全局」「导出此应用覆写」四个动作；未授权时只能预览。
5. **差异预览 / 应用报告 / 自动套用 / 档位导入导出**：见 6.2~6.4。

### 6.2 差异预览（`ScenarioPlannerV2.preview`，纯函数零 gateway）

对话框按 `ScenarioResolver.merge` 的 `TargetField` 逐行渲染：`字段 → 目标值人话`、`将下发的命令`（等宽字体，预览与执行同源）、`生效范围`、`失效条件`、`诚实标注`；`ProfileOnly` 与 `Blocked`（探测未过）分组显式列出；`needsGuard` 与会话覆写用警示色文案；确认按钮仅在 `authorized && !busy && 存在可执行字段` 时可用。**AC-001：预览态零 `gateway.exec` 调用**（结构性保证：预览函数不接收 gateway 参数）。

### 6.3 应用与报告

`ScenarioEngineV2.apply` → `ScenarioApplyReportV2`（`profileId` / `pkg` / `outcomes` / `appliedAtMs` / `sessionId`）；报告卡沿用 `EffectBadge` 四态四通道（`ui_state_matrix.py` 门禁保证颜色/图标/形状/文案齐备），`alreadyOk` 显式标注「已是目标态，本次未下发」，`ProfileOnly`/`Blocked`/`Reverted` 不计入「已生效 X/Y」。撤销链：`SessionLogHub.declare` + `RollbackRegistry.register`，按 `sessionId + pkg + field` 定位，单应用撤销不影响其他应用。

### 6.4 自动套用（默认关 + 二次确认 + 拉取式 + 配额友好）

- 开启需二次确认，确认页明示「需使用情况访问权限；无权限/无数据时不会套用，也不会猜测前台应用」；
- 触发源：`UsageStatsForegroundSensor.latestForeground(context)`（拉取式快照，近 10s `ACTIVITY_RESUMED`），与 `N-BP-002` 触发器总线的 `FOREGROUND_PACKAGE` 事件对齐；**不常驻轮询线程、不新增 FGS、不新增开机自启**；
- 调度：前台变化时先 `cooldownSec` 去重 → 生成还原计划（上一应用 `GLOBAL_OVERRIDABLE` 字段）→ 生成套用计划（当前应用覆写集）→ 顺序执行（还原先于套用，全局字段先于单应用字段，全部经 `ConcurrentShellGateway` 4 并发闸门）；连续核验走 WorkManager（≥15min，Android 16 配额友好），只做「读回不一致 → 重新还原到全局档」的兜底，不重复狂按写命令；
- `latestForeground` 为 null（权限缺失/无数据）→ 保持不变 + 状态条显示「前台未知，自动套用未动作」；权限被撤销 / Shizuku 重授权 / 重启 → 立即回全局档（失效条件 `REAUTHORIZE` / `REBOOT` / `GUARD_LOST`）；
- 编排内核（`ScenarioAutoApplyPlanner`：冷却裁决、还原/套用顺序、闸门步数、失效事件）为**纯 JVM 可单测**，Android 薄壳只负责取前台快照与提交 WorkManager 任务。

### 6.5 文案与门禁适配

UI 文案中文、走 `ui_text_budget.py`（新增文案须登记预算例外或压缩）；颜色/形状/动效走主题 token（`ui_token_lint.py`）；承载信息的 `Text` 显式取色（`ui_contrast_lint.py`）；`EffectBadge` 四通道（`ui_state_matrix.py`）；HUD 装饰串不进 `strings.xml`；业务页禁止直调 Shizuku（`verified_action_guard.py` V3）。

---

## 7. 执行引擎与失败语义

1. **规划**：`ScenarioValidationV2.validate` → `ScenarioResolver.merge`（纯 JVM）→ `ScenarioProbe` 结果注入 → `ScenarioPlannerV2.preview`；
2. **下发**：对每个 `TargetField` 构造 `VerifiedAction<String>`（id = `syspower.scenario.v2.<profileId>.<pkg|global>.<field>`；`scope` 含 target / visibleTo / invalidatedBy / needsGuard / honestLabel）；`apply` 只认 `ScenarioCommandsV2`；`verify` 只读；`rollback` 恢复 `priorValueToken`；`expect` 用字段解析函数判定；
3. **裁决**：`ActionRunner.run`（300ms + 1200ms 两次读回）→ `Applied` / `Reverted` / `Blocked`；`overlay` 与「无消费方」字段 → `ProfileOnly`；每字段独立判定，OEM 不支持/探测不过只 `Blocked` 该项，**不整档回滚也不整档假成功**；
4. **读当前值失败 / 输出不可解析** → 该字段 `Blocked`（`E_SCN_READ`），不下发、不猜测；
5. **回滚失败** 也要记录并显式提示「可能残留未还原的全局键」，绝不掩盖读回失败；
6. **会话覆写**：`needsGuard=true` 时提示「需要前台守护，当前系统版本可能不保活」；失去前台感知 → 触发还原计划，读回不一致 → `Blocked` 并保留告警条；
7. **撤销**：`RollbackRegistry` 的 undo 动作同样是 `VerifiedAction`（读回断言还原值），禁止裸命令撤销；
8. **并发与配额**：全部 exec 经 `ConcurrentShellGateway`；批量应用（64 条 perApp × 多字段）分批执行，单批 ≤ 8 个字段动作，批间可取消；`ShellExecOptions` 对 `dumpsys` 类读命令单独放宽流上限；
9. **安全**：包名/权限名/appop 名/设置项名一律 `requireSafeToken`；标题禁 shell 元字符；运行时无 URL；档位导入走 SAF + 摘要自校验；不新增 FGS、不新增权限申请（`PACKAGE_USAGE_STATS` 为既有 `N-ACC-001` 能力面内的可选授权，缺失按 fail-closed 处理）。

---

## 8. 文件落盘清单与登记（实现 PR 的 DoD）

| 类型 | 路径 | 职责 |
| --- | --- | --- |
| 新增 | `docs/abyss-specs/05-新增能力/N-SCN-002-场景性能引擎增强与单应用覆写.md` | 本规格 |
| 新增 | `docs/abyss-specs/07-数据契约/DC-025-abyss-scenario-v2.md` | 契约全表 / 校验矩阵 / 迁移桥 |
| 新增 | `docs/abyss-specs/08-测试与验收/QA-013-场景引擎增强验收清单.md` | 自动化证据 + 真机验收清单 |
| 修改 | `docs/abyss-specs/SPEC-INDEX.md` | 登记 `N-SCN-002` / `DC-025` / `QA-013`（407 → 410 份，目录计数同步） |
| 修改 | `docs/abyss-specs/08-测试与验收/QA-008-需求追溯矩阵.md` | 追加 FR → 用例 / 门禁 → AC 行 |
| 修改 | `docs/abyss-specs/07-数据契约/DC-017-abyss-scenario-v1.md` | 变更记录：转为只读历史契约 |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioV2Models.kt` | v2 模型 / 取值域常量 / 作用域矩阵 / 校验 / 迁移桥 / 导出信封（纯 JVM） |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioCommandsV2.kt` | 字段 ↔ 命令 ↔ 读回 ↔ 旧态 token 的单一事实源（复用既有 `*Commands`） |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioResolver.kt` | 合并纯函数 + 目标值人话 |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioPlannerV2.kt` | 预览纯函数（签名零网关） |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioProbe.kt` | 能力探测（只读） |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioEngineV2.kt` | 逐字段执行 / 会话还原 / 周期核验读回（纯 JVM） |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioAutoApply.kt` | 自动套用编排内核（纯 JVM）+ 偏好 / 前台源 / 周期核验 Worker 薄壳 |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioStoreV2.kt` | v2 存储 + v1 一次性迁移 + 内置档 |
| 新增 | `feature/syspower/src/main/kotlin/.../ScenarioScreenV2.kt`、`ScenarioV2Panels.kt`、`ScenarioV2Dialogs.kt` | v2 页：六轴面板 / 单应用列表与详情 / 预览 / 报告 / 自动套用 |
| 修改 | `feature/syspower/src/main/kotlin/.../ScenarioScreen.kt` | 入口按灰度开关选择 v2 页或 v1 页；v1 页底部增加灰度开关行（v1 链路零改动） |
| 修改 | `feature/syspower/build.gradle.kts` | WorkManager 依赖（周期核验） |
| 修改 | `app/.../ui/AbyssRoot.kt`、`app/.../ui/paging/PagingTabContent.kt` | 双壳注入前台快照源（`UsageStatsForegroundSensor.latestForeground`） |
| 修改 | `app/.../AbyssApplication.kt` | 装配周期核验网关挂点（冷启动零作业） |
| 新增 | `feature/syspower/src/test/kotlin/.../ScenarioV2Test.kt`（34 例） | 见 §10 追溯矩阵 |
| 新增 | `feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json` | 夹具镜像（3 内置 + 2 自定义 + 3 条 perApp） |
| 新增 | `tools/scenario_v2_gate.py` | local_gate 第 32 步：v2 契约 / 作用域 / perApp / 命令面 / 冒称文案 / 守护位 / 迁移锚点 / 预览纯度（`--self-test` 自入第 7 步基线） |
| 修改 | `tools/local_gate.sh`（31 → 32 步）、`.github/workflows/ci.yml`（manifests 注释逐条对齐） | N-ENG-001 同源门禁，CI 仍为唯一合并判决 |
| 修改 | `tools/policy_contract_test.py` | v2 夹具校验 + 32 条坏输入自测 |
| 修改 | `tools/landmarks.txt`、`README.md` 能力全景行 | 地标 +10 / 能力行同步 |

发布说明由合并后的 auto-release（`tools/gen_release_note.py`）自动生成，不在本 PR 手写；`CORE-002` AppInfo ↔ README 一致性由 `validate_appinfo.py` 守。

**提交纪律**：Conventional commits + 中文描述，小步自洽；CI 红灯不合并。

---

## 9. 功能需求（FR，原子可验证）

| 编号 | 需求描述 |
| --- | --- |
| FR-001 | `abyss-scenario-v2` 契约含六轴字段表、`perApp[]`、`ScenarioScope` 三值作用域、`effectScope` 扩展，且 `schema` 精确校验。 |
| FR-002 | `ScenarioMigration.fromV1` 把 v1 三内置档与用户档升级为 v2 且 `deviceConfigCache → memory.cacheProcesses`，坏档拒收并保留旧档。 |
| FR-003 | 帧率支持 `auto` / `fixed` / `range` 三态，peak/min 独立 30-240 且 `minHz <= peakHz`，`auto` 删除两键。 |
| FR-004 | 分辨率 `wm size WxH` / `reset`，取值域与长宽比/面积封顶，`parseSize` Override 优先读回断言。 |
| FR-005 | 画质 `preset` 为纯常量展开表（五档 → display 组合），`gameMode` 必须经 `cmd game` 能力探测，探测不过为 `Blocked`。 |
| FR-006 | 后台三通道（appops / uid-policy / Doze 白名单）按包名或 UID 独立读写，UID 取不到即 `Blocked`。 |
| FR-007 | 内存：全局 `cacheProcesses` 16-128 或 default；单应用 `residency` 六档待机桶；`reclaim` 先过 `pm path` 系统应用守卫。 |
| FR-008 | `perApp[]` 精确包名、禁通配/重复、≤64 条；`inherit=false` 时缺省字段为「不触碰」。 |
| FR-009 | `ScenarioResolver.merge` 为纯函数，输出字段含 scope / 命令 / 读回 / honestLabel / invalidatedBy。 |
| FR-010 | 会话覆写模型：切换前台先还原上一应用 `GLOBAL_OVERRIDABLE` 字段再套用下一应用；`PER_APP_NATIVE` 字段不做还原。 |
| FR-011 | 预览纯函数零 gateway，逐行渲染目标值 / 命令 / 生效范围 / 失效条件 / 诚实标注，`ProfileOnly` 与 `Blocked` 分组显式列出。 |
| FR-012 | 每个下发字段为 `VerifiedAction`，读回两次不一致自动回滚 `Reverted`；`alreadyOk` 与四态分别显式标注。 |
| FR-013 | 能力探测结果 `SUPPORTED`/`UNSUPPORTED`/`UNKNOWN`（UNKNOWN 按 UNSUPPORTED），失败只 `Blocked` 该字段。 |
| FR-014 | 自动套用默认关闭 + 二次确认；用 `UsageStatsForegroundSensor.latestForeground` 拉取式快照，null = 未知即不动作。 |
| FR-015 | 不新增 FGS / 开机自启接收器 / 无障碍能力；连续核验走 WorkManager（≥15min，配额友好）。 |
| FR-016 | `cooldownSec` 去重（默认 60、上限 3600）；失效事件 `REBOOT`/`REAUTHORIZE`/`GUARD_LOST` 触发回全局档。 |
| FR-017 | 全局键的单应用能力在 UI 明示为「前台切换时改写系统全局键，退出即还原」，禁止冒称「为某应用单独设置刷新率/分辨率」。 |
| FR-018 | 导出/导入信封 v2 摘要自校验，一字节不符拒收；档位零可执行位（标题禁 shell 元字符、无脚本字段）。 |
| FR-019 | 存储目录 `scenario-v2` 原子写，v1 只读迁移一次并写迁移票，坏档 fail-closed 保留旧档。 |
| FR-020 | 所有裸参数经 `requireSafeToken`；自由文本经 `shellQuote`；命令只由 `ScenarioCommandsV2` 声明并复用既有门禁。 |
| FR-021 | 新增 32 步门禁 `tools/scenario_v2_gate.py`（含 `--self-test`），与 `policy_contract_test.py` / Kotlin 校验三侧同构。 |
| FR-022 | `SPEC-INDEX` / `QA-008` / `landmarks.txt` / `ci.yml` / `local_gate.sh` / release note 同步登记。 |
| FR-023 | 温控只读语义不变；温度阈值自动回全局档默认关 + 二次确认，不做温控写入。 |
| FR-024 | 编排内核（合并 / 预览 / 自动套用裁决 / 迁移桥）零 Android 依赖，纯 JVM 单测覆盖；Android 侧仅薄壳。 |

> 纪律：每条 FR 至少一条 AC 或一个自动化用例覆盖；完整覆盖关系由 `QA-008 需求追溯矩阵` 与 spec-lint 登记校验；需求变更需同步更新本文件与夹具镜像。

---

## 10. 验收标准与追溯矩阵

| AC | 验收条件 | 覆盖 FR | 自动化用例 / 门禁 |
| --- | --- | --- | --- |
| AC-001 | 预览态零 `gateway.exec` 调用（结构性：预览不收 gateway） | FR-011 | `ScenarioV2Test` · `预览零下发`（假网关计数为 0）、`verified_action_guard.py` |
| AC-002 | 六轴全字段读回断言覆盖率 100%，每字段独立 `Applied`/`Reverted`/`Blocked`/`ProfileOnly` | FR-003~007/012 | `ScenarioV2Test` · 逐字段回放（假网关） |
| AC-003 | 模拟 ROM 回写后显示 `Reverted`/「已回滚」而非「已生效」 | FR-012 | `ScenarioV2Test` · 回写回放用例 |
| AC-004 | v1 → v2 迁移字节与摘要票一致；坏 v1 拒收且旧档不变 | FR-002/019 | `ScenarioV2Test` · `TemporaryFolder` 迁移用例 |
| AC-005 | 导出导入往返字节一致（除 `generatedAtMs`）+ 摘要篡改拒收 | FR-018 | `ScenarioV2Test` · 信封用例 |
| AC-006 | 坏档逐条拒收且理由人话：非法 schema / SemVer / 通配包名 / 超域 Hz / `minHz>peakHz` / 重复 pkg / >64 条 / 空 `invalidatedBy` / 元字符标题 | FR-001/008/018 | `ScenarioV2Test` + `policy_contract_test.py` 扩面 + `scenario_v2_gate.py --self-test` |
| AC-007 | 夹具 `scenario-profiles-v2.json` 三侧（Kotlin / policy_contract_test / scenario_v2_gate）校验通过 | FR-021/022 | local_gate 第 14、32 步 + `./gradlew test` |
| AC-008 | `merge` 合并与继承语义：未给字段不触碰、`inherit=false` 不覆盖全局档 | FR-008/009 | `ScenarioV2Test` · 合并矩阵（≥12 组合） |
| AC-009 | 会话覆写顺序：P→Q 先还原 P 再套用 Q；`PER_APP_NATIVE` 不还原；还原读回不一致显式 `Blocked` | FR-010/016 | `ScenarioAutoApplyPlannerTest` · 顺序/冷却/失效用例 |
| AC-010 | `latestForeground` 为 null 时不产生任何写命令与后台作业；冷启动不产生后台作业 | FR-014/015 | `ScenarioAutoApplyPlannerTest` + `statusbar_scope_gate.py` 同款静态断言扩面 |
| AC-011 | 自动套用默认关闭，开启需二次确认；无 FGS / 无开机自启 / 无无障碍新声明 | FR-014/015 | `N-CMP-002` 既有 FGS 治理门禁 + `verified_action_guard.py` V4 + manifest 静态检查 |
| AC-012 | `quality.gameMode` 探测不过 → `Blocked` 且文案无「已优化」字样 | FR-005/013/017 | `scenario_v2_gate.py`（冒称文案扫描）+ 探测回放用例 |
| AC-013 | 全局键单应用文案无冒称，且 `honestLabel` 含「全局键 / 切换应用时改写 / 退出还原」 | FR-017 | `scenario_v2_gate.py` + `ui_text_budget.py` |
| AC-014 | 所有裸参数经 `requireSafeToken`；命令只来自 `ScenarioCommandsV2` | FR-020 | `verified_action_guard.py` + `scenario_v2_gate.py` 命令面白名单 |
| AC-015 | 编排内核零 Android 依赖（`:feature:syspower` 纯 JVM 单测可跑，CI 无需设备） | FR-024 | `./gradlew test` + `nexus_invariant_gate.py` 同款依赖图检查扩面 |
| AC-016 | local_gate 32 步与 CI manifests 注释逐条对齐，`--jvm` 与 CI 同入口 | FR-021/022 | `tools/local_gate.sh --jvm` |
| AC-017 | 真机回归（Android 15 / 16 各一台）：六轴下发 + 单应用覆写 + 前台切换还原 + 重启失效 + 撤销链 | FR-003~016 | `QA-013` 清单 + `QA-003` 回归清单扩面 |
| AC-018 | 性能回归：批量 64 条 perApp 应用耗时与内存不超过 `QA-007` 基线，且无 FGS 常驻 | FR-015/024 | `QA-007` 基线用例扩面 |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 真机回归清单（Android 15 与 16 各一台）/ 通道清单校验，按单元性质择一或组合。实际单测增量 **34 例**（契约与迁移 9 / 合并与预览 6 / 引擎回放 11 / 自动套用编排 5 / 能力探测 1 / 探测合并 2），与既有 15 例并存；真机部分见 `QA-013`。

---

## 11. 门禁与 CI（31 → 32 步）

- `tools/local_gate.sh` 头部注释步数改为 32、新增 `echo "── [32/32] 场景引擎 v2 契约与能力边界门禁（N-SCN-002 scenario_v2_gate.py）"`；`.github/workflows/ci.yml` 的 manifests 注释同步第 32 条（N-ENG-001 同源入口，合并判决仍是 GitHub Actions）；
- `tools/scenario_v2_gate.py` 静态断言（带 `--self-test`，自动纳入第 7 步门禁自测基线）：
  - **S1** 契约三源同值：`ScenarioContractV2` 取值域常量与枚举、`ScenarioFieldV2` 作用域矩阵 ↔ 门禁镜像 ↔ `policy_contract_test.py` 镜像逐值一致；夹具经同一套校验；
  - **S2** `perApp[].pkg` 无通配、无重复、≤64，且夹具覆盖会话覆写 / `inherit` / 仅单应用字段三种形态；
  - **S3** 命令面白名单：含 `@Composable` 的场景文件零写命令字面量；待机桶 / 收编 / 游戏模式写命令只能由 `ScenarioCommandsV2` 持有；
  - **S4** 冒称文案红线：代码与资源文案禁「为某应用单独设置刷新率 / 单应用分辨率 / 画质已优化 / 内存分配 X MB / 性能提升百分比」等肯定表述，v2 界面必须出现「全局键 / 切换应用时改写 / 退出还原」诚实锚点；
  - **S5** `needsGuard=true` 与会话覆写一致性；`invalidatedBy` 非空且只含登记项；
  - **S6** 迁移桥（`fromV1` / `fromV1List`）与迁移票四字段、导出信封 v2 schema、会话还原入口在位；
  - **S7** 预览纯度：`ScenarioPlannerV2.preview` 签名不接收网关，规划器不导入 `ShellGateway`（AC-001 的结构性保证）。
- `tools/policy_contract_test.py`（第 14 步）扩面：v2 夹具校验 + 32 条坏输入自测，与 Kotlin `ScenarioValidationV2` 逐条同构。
- 既有门禁不降级：`validate_manifests.py` / `validate_appinfo.py` / `spec_lint.py` / `ui_text_budget.py` / `verified_action_guard.py` / `ui_token_lint.py` / `ui_state_matrix.py` / `ui_contrast_lint.py` / `policy_contract_test.py` / `landmark_check.py` / `nexus_invariant_gate.py` 全部照常执行。

---

## 12. 实施拆解与里程碑

> 落地状态（2026-12-26）：M0 ~ M4 已在同一 PR 落地并通过本地 `:feature:syspower` 单测与 `local_gate.sh --jvm` 32 步；合并判决以 GitHub Actions 为准，真机回归（`QA-013` §3）与灰度放量待排期。

| 阶段 | 交付 | DoD / 退出判据 |
| --- | --- | --- |
| **M0 契约与门禁** | `DC-025`、`ScenarioV2Models.kt`（模型/解析/校验/迁移桥/信封）、v2 夹具、`scenario_v2_gate.py` + local_gate/ci 第 32 步、SPEC-INDEX / QA-008 / landmarks 登记 | AC-004/005/006/007/016；`local_gate.sh --jvm` 32 步全绿；v1 档位零丢失 |
| **M1 全局六轴** | `ScenarioCommandsV2`、`ScenarioResolver`（仅全局）、`ScenarioPlannerV2`、`ScenarioEngineV2` 全局路径、六轴参数面板、差异预览/报告卡 | AC-001/002/003/012/014/020；真机 Android 15/16 各一轮六轴下发与读回 |
| **M2 单应用覆写** | `perApp[]` 合并、`ScenarioProbe`、`ScenarioStoreV2` 迁移、应用列表 + 详情页、会话式覆写与还原、单应用撤销链 | AC-008/009/013/017/018；前台切换还原真机回归通过 |
| **M3 自动套用** | `ScenarioAutoApplyPlanner`、`ScenarioForegroundBridge`（UsageStats 拉取式 + WorkManager 连续核验）、触发器总线 `FOREGROUND_PACKAGE` 接线、默认关 + 二次确认、温度阈值回全局档 | AC-010/011/015/016；无 FGS / 无开机自启 / 配额友好核验证据 |
| **M4 收口与灰度** | `QA-013` 清单、`QA-003`/`QA-007` 扩面、release note / README / ARCHITECTURE 同步、灰度开关 `scenario_v2_enabled` 默认关（可回滚到 v1 全链路） | AC-017/018 + 全部 18 条 AC；灰度期 v1/v2 双链路可切，回滚零残留 |

灰度纪律：`scenario_v2_enabled` 默认关；开启时 v1 链路保持可读可回退；任何门禁红灯按 `N-ENG-001` 不合并；合并判决唯一事实源为 GitHub Actions。

---

## 13. 失败语义与边界（汇总）

- 坏 JSON / 坏版本号 / 非法包名 / 超域数值 / 路径穿越 / 摘要不符 / 通配包名 / 空失效条件 → fail-closed 拒收并给人话错误；
- 读当前值失败 / 输出不可解析 / 能力探测 UNKNOWN → 该字段 `Blocked`，其余字段独立判定；
- 读回两次不一致 → 自动回滚 `Reverted`；回滚失败也记录并提示可能残留；
- `overlay` 与无消费方字段 → `ProfileOnly`，绝不显示为成功；
- 无使用情况访问权限 / 前台快照为 null → 自动套用不动作并明示「前台未知」，绝不回退无障碍、绝不猜桌面；
- 温控节点不可读 → `UiState.Error`「不可用」，绝不显示 0 或假数据；
- 全局键未还原 → 保留显式告警条，直到读回断言显示已回全局档；
- 批量应用可取消，取消（`CancellationException`）穿透，绝不吞成 `Blocked`/`Reverted`。

---

## 14. 依赖与风险

**依赖**：`N-SCN-001`/`DC-017`（基线）、`FEAT-019`/`SysControlCommands`、`N-BAT-001`（待机桶 / 收编 / UID 索引）、`N-NET-002`（uid-policy 生效态动作）、`N-ACC-001`/`UsageStatsForegroundSensor`、`N-BP-002`（触发器总线）、`SHL-009`（ActionRunner 四态）、`N-CMP-002`（FGS 治理）、`N-ENG-001`/`008`/`011`、`QA-003`/`007`/`008`、`DC-010`。

| 风险 | 缓解 |
| --- | --- |
| 不同 ROM 的「性能预设 / 刷新率 / 待机桶」语义漂移 | 每字段能力探测 + `honestLabel` + 读回断言；`Reverted` 与自动回滚兜底 |
| 全局键会话覆写污染其他应用（最大风险） | 还原先于套用；失效事件立即回全局档；未还原显式告警；UI 冒称文案静态门禁 |
| `wm size` 极端值破坏布局 / 系统 UI | 短边/面积/长宽比三重封顶 + `reset` 一键还原 + 预览展示物理分辨率 |
| `cmd game` 在部分设备不存在或参数形态不同 | 探测不过即 `Blocked` 并灰化控件；不提供「画质已优化」假成功 |
| 待机桶被系统按使用习惯迁移 | 明示「单次显式设置，不构成长效保活承诺」；连续核验只做回全局档兜底，不反复写 |
| Android 16 后台配额 / WorkManager 限额 | ≥15min 周期、无 FGS、无开机自启；配额友好语义写入 `QA-013` |
| v1 → v2 契约破坏性升级 | 迁移桥 + 摘要票 + 旧档只读保留 + 灰度开关可退回 v1 全链路 |
| 档位膨胀（64 条 perApp × 多字段）导致命令风暴 | 64 条上限、单批 ≤8 动作、并发闸门 4、可取消、`QA-007` 性能基线 |
| 门禁脚本自身失灵 | 第 32 步带 `--self-test` 并自动纳入第 7 步自测基线（`N-ENG-001` 纪律） |

---

## 15. 实施记录与契约修正（2026-12-26）

实现与方案正文不一致处一律以本节为准，`DC-025` 变更记录 0.2 同步：

| 编号 | 修正 | 原因 |
| --- | --- | --- |
| I-1 | **null = 不触碰**推广到刷新率 / 分辨率 / 动画速度 / 缓存进程（可空字段缺省即不下发） | v1 档位迁移后不得引入 v1 从未做过的写入；与 `density` / `brightness` 既有语义一致 |
| I-2 | 全局块对单应用字段只收空操作值；条目内 `preset` 只收 `custom` | 全局块没有目标包，单应用字段写进全局块无法执行 |
| I-3 | 组合档与显式显示字段冲突即拒收 | 展开表与显式值同时存在时语义不确定，fail-closed 优于静默取其一 |
| I-4 | 严格 JSON：未知键一律拒收（弃用别名给改名提示） | 契约零可执行位，防止夹带未登记字段 |
| I-5 | 收编读回改用 `pidof <pkg>` 的退出码与输出判定 | 比 dumpsys 解析更精确、输出更小；不可判定一律 `Blocked` |
| I-6 | 自动套用在场景页前台期间拉取前台快照（页面暂停即停止），离开页面后由 WorkManager 周期核验兜底 | `N-BP-002` 触发器总线未落地，且红线禁止常驻线程 / FGS |
| I-7 | 自动套用只下发会话覆写字段（刷新率 / 分辨率 / 屏幕密度）；按包生效的字段由「下发此应用覆写」显式下发 | 按包字段天然持续生效，无需随前台切换重复写入 |
| I-8 | 手动亮度同时关闭自动亮度并读回两键 | 自动亮度开启时手动值会被系统立即覆盖，只写亮度值是假生效 |
| I-9 | `RUN_ANY_IN_BACKGROUND` 同态镜像未纳入字段表 | 保持单 op 语义，避免双写不一致 |
| I-10 | 门禁步数按落仓时 main 取 31 → 32（方案编制时为 28 → 29） | main 在方案编制后新增了 3 步门禁 |
| I-11 | `SessionDeclaration` / `RollbackRegistry` 撤销链按 `动作 id + sessionId` 登记 | 单应用撤销不影响其他应用的全局键覆写 |

---

## 16. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-25 | 基于 `abyss-tool` 组织 21 仓克隆研究（主仓 v0.12.138 / versionCode 307 快照）与 `N-SCN-001`/`DC-017` 实测代码创建完整方案：六轴参数面板、`abyss-scenario-v2` 契约、单应用覆写与会话还原模型、自动套用拉取式接线、32 步门禁、18 条 AC、M0~M4 实施拆解。状态：规划中 · 待实现。 |
| 0.2 | 2026-12-26 | 实现落仓（基线 v0.12.150 / code 319）：`ScenarioV2Test` 34 例、`policy_contract_test.py` v2 扩面、第 32 步 `scenario_v2_gate.py`、v1/v2 灰度开关；§15 登记 11 条实施修正。状态：已实现 · 待真机回归。 |
