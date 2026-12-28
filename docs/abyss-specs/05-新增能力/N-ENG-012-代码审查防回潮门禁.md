# N-ENG-012 · 代码审查防回潮门禁批次（Anti-Regression Gates）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）
> 状态：**已实现（v0.12.154 批次 · local_gate 第 33–36 步 + ci.yml pr-guard 作业）** ｜ 优先级：**P1** ｜ 里程碑：**M4** ｜ 承载形态：**新增能力** ｜ 基线：**v0.12.154 / code 323** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-ENG-012` |
| 所属域 | 新增能力 |
| 承载形态 | 新增能力 |
| 当前状态 | 已实现（五门禁：`module_registry_gate` / `file_size_gate` / `test_presence_gate` / `sync_copy_gate` / `sensitive_api_gate`，local_gate 36 步） |
| 优先级 / 里程碑 | P1 / M4 |
| 组织与基线 | abyss-tool 组织；v0.12.154 / code 323（审查快照基线 v0.12.14x / 插件索引 generatedAt 2026-12-27） |
| 标签 | 门禁 · 代码审查 · 防回潮 · 登记制 |

## 1. 背景与来源

2026-12-27 对 abyss-tool 组织 29 仓默认分支源码快照做了五维度代码审查（信任链 / 可维护性 / 测试 / 重复造轮子 / 命名结构，方法与初筛证据见 [docs/深渊工具_代码审查方案.md](../../深渊工具_代码审查方案.md)）。审查第 6 章给出「门禁化方案」：把审查发现的结构性债务变成 CI 可见的登记制红线，防同类问题回潮。本规格是该方案第 1–5 项的落库批次；第 6 项（覆盖率门槛）依赖 JaCoCo/Kover 基建，未纳入本批次（见 §7）。

2026-12-28 落库前对主仓基线（v0.12.154 / code 323）复核：9 个无测试模块、5 个 >1500 行文件、14 个跨仓同构家族的漂移簇分布均与审查快照结论一致或为其演进，初始台账按当日事实登记。

## 2. 目标与非目标

**目标**：模块登记口径、超长文件债务、无测试模块债务、跨仓同构同步义务、敏感 API 新增理由 —— 五件事从「评审自觉」变成「CI 红线」，且存量债务显式登记、零静默影响。

**非目标**：不处理存量 2,139 处吞没 / 94 处 `!!` 的逐簇复核（审查 D1-04 另行推进）；不做覆盖率门槛（依赖测试基建批次）；不裁决插件生态侧脚本（`validate_plugin.py` 等）的事实源归属（归插件中心 / app-builder 收敛，见 §4）。

## 3. 功能需求（FR）

| 编号 | 需求 | 落地 |
| --- | --- | --- |
| FR-001 | 模块登记三方一致：settings include ↔ 磁盘目录 ↔ README 总数句（审查 R-01 / D2-02） | `tools/module_registry_gate.py`，local_gate 第 33 步 |
| FR-002 | >1500 行代码文件须登记拆分计划 + 过期版本，过期即红，僵尸登记销记（R-02 / D2-04） | `tools/file_size_gate.py` + `tools/file_size_whitelist.txt`，第 34 步 |
| FR-003 | 无测试模块登记制：vendored 常驻豁免须理由，其余限时补齐，新增未登记即红（R-03 / D3-02） | `tools/test_presence_gate.py` + `tools/test_presence_registry.txt`，第 35 步 |
| FR-004 | 跨仓同构脚本同步台账：唯一事实源 + 同步目标清单 + 哈希一致，改事实源必须同批更新台账，drift 必须定性（R-09 / D4-06） | `tools/sync_copy_gate.py` + `tools/sync_copy_ledger.json`，第 36 步 |
| FR-005 | 安全路径 PR 新增行的 `!!` / `@Suppress` / 吞没族（runCatching / getOrNull）须带决策理由注释，只扫 + 行，存量零影响（R-04 / R-07 / D1-04 / D1-13 / D5-07） | `tools/sensitive_api_gate.py`，接入 ci.yml pr-guard 作业（diff 门禁与 pr_guard.py 同款，不占 manifests 36 步清单） |
| FR-006 | 五脚本全部实现 `--self-test`（坏输入必须被拒），自动纳入 `[7/36]` 门禁自测基线 | `local_gate.sh` [7/36] 自动发现机制，无硬编码清单 |

## 4. 登记与豁免口径

- **根工程口径常量**（FR-001）：README 总数句计入根工程、settings include 不计 —— 差值 = 1（`ROOT_PROJECT_ALLOWANCE`），对应审查 R-01「61 = 60 + 1」的判定。升降口径必须与本规格同批修订。
- **超长文件台账**（FR-002）：阈值 1500 行（D2-04 判定线：>800 行只需分区注释）；扫描面 .kt/.kts/.py/.sh，排除 vendor（上游快照不归本仓拆）与 build 产物；登记行必须带 `<N-ENG-012>` 编号、「拆分计划」说明与「过期:vX.Y.Z」；续期是显式动作，须在评审给出新期限理由。初始登记 5 件（`SettingsScreen.kt` 5,296 / `PluginScreens.kt` 2,489 / `AbyssRoot.kt` 2,294 / `AbyssGlassBottomBar.kt` 1,795 / `publish_release.py` 1,712），过期线 v0.13.0。
- **无测试模块台账**（FR-003）：判定 = 有 main Kotlin 而无 test / androidTest Kotlin（纯资源 / 纯 AIDL 宿主模块不在判定面）；vendored 标记常驻豁免；非 vendored 必须带过期版本。初始登记 9 个模块（`:vendor:backdrop` vendored 豁免；`:core:linux-runtime` 为 P0 契约模块，审查建议升 S1 讨论优先补齐；其余 7 个 Compose UI 层以状态机 / 导航单测补齐），过期线 v0.13.0。
- **跨仓同步台账**（FR-004）：`kind=main`（主仓持有事实源：minisign_py.py / pr_guard.py / preview_gate.py / validate_manifests.py / validate_release_notes.py）CI 离线校验本地哈希；`kind=external`（事实源在插件生态 / libmod 侧：validate_plugin.py / make_patch.py / publish_patch.py / plugin-ci.yml / patch-release.yml / sign-channel.yml / plugin-release.yml / extension_point_lint.py / android-ci.yml）主仓只登记观察台账。drift 定性四类：合理定制（minisign 中心 / 发布仓头部声明）、变体（validate_manifests 发布仓 N-SEC-001 附加面）、漏同步（pr_guard 插件仓 4 副本旧版）、模板族预期漂移（android-ci.yml 各仓参数化）。归档仓副本冻结不参与同步（治理归 `audit_archived_repos.py` / HUB-014）。远程漂移复核 `--audit-remote [--strict]` 为手动模式，不进 CI。
- **敏感 API 理由形态**（FR-005）：路径面 = `core/*/src/main`、`app/src/main`、`plugin-sdk/*/src/main` 的 .kt（审查 P0 信任链与执行内核所在地；feature UI 层不在扫描面）；理由 = 同行 `//` 注释或紧邻（≤3 行、无代码行隔断）前置注释，注释正文 ≥ 6 个非空白字符；`//` 在字符串字面量中的罕见误报属「安全路径宁可误报」的既定取舍。

## 5. 本地 / CI 接线（32 → 36 步）

- `tools/local_gate.sh`：头部与 echo 标签 `[N/32]` → `[N/36]`（历史时代标签 `[15/20]`…`[32/32]` 属叙事留痕，不重写）；新增第 33–36 步；顺手补齐历史缺登记的头部 `[31]` route_ui_lint 清单条目（echo 有、注释无的既有漂移）。
- `.github/workflows/ci.yml`：manifests 注释逐条对齐 36 步；pr-guard 作业追加 `sensitive_api_gate.py` 自测与扫描（BASE_SHA/HEAD_SHA 同款双入口）。
- 本批次 PR 触发 pr_guard R6（步号重编号删行 ≥ 20）：正文须带 `tools-rewrite:` 理由行。

## 6. 验收（AC）

| 编号 | 判据 | 结果 |
| --- | --- | --- |
| AC-001 | 五脚本 `--self-test` 全绿（每条规则「必须报 + 不许报」夹具） | 通过（8 / 10 / 10 / 11 / 10 例） |
| AC-002 | `bash tools/local_gate.sh --jvm` 36 步全绿 | 通过（本 PR 验证证据见 PR 正文） |
| AC-003 | ci.yml manifests 注释与 local_gate 逐条对齐（1..36 标签齐全） | 通过 |
| AC-004 | 存量债务显式登记且当前全绿（5 件超长 / 9 模块无测试 / 14 家族台账） | 通过（过期线 v0.13.0 之前） |
| AC-005 | 历史时代标签不漂移（local_gate 头部叙事保留 `[15/20]`…`[32/32]`） | 通过 |
| AC-006 | 合并判决以 GitHub Actions 为准（本地绿灯不构成合并依据，AGENTS.md 纪律） | 以 CI 为准 |

## 7. 非目标与后续排期

- **覆盖率门槛**（审查 §6 第 6 项）：P0 模块行覆盖 ≥80% / 分支 ≥70%，挂 `ci.yml` Unit tests 之后 —— 依赖 JaCoCo/Kover 基建（`N-ENG-003` 覆盖率门禁既有规划），另立测试基建批次，不在本 PR。
- **插件侧台账收敛**：`validate_plugin.py` 等外部家族的事实源裁决与重放同步归插件中心 / app-builder 侧；主仓台账已把漂移事实与候选动作登记为观察面。
- **敏感 API 存量治理**：2,139 处吞没 / 94 处 `!!` / 118 处 `@Suppress` 的逐簇复核按审查 D1-04 / D1-13 推进，本门禁只保证「不新增无理由写法」。

## 8. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-28 | 审查 §6 门禁化方案第 1–5 项落库：五门禁 + 三台账一清单 + local_gate 32→36 步 + ci.yml pr-guard 接线 + 地标 5 条。状态：已实现。 |
| 0.2 | 2026-12-28 | 收尾修正：`test_presence_gate` T4 销记不再被过期状态豁免（「过期登记 + 已补测试」此前静默放过，+1 回归钉自测）；`sync_copy_gate --audit-remote` 取数通道 raw 直连 → GitHub contents API（受限网络实测 raw 不可达、API 亚秒可回，65 目标 0 漂移复核通过）；README 门禁表 31→36 补 32–36 行（#389 漏更随批修正）；`verify_selfcheck.sh` 主仓步数 28→36 历史漂移修正。 |
