# ADR-022 · 外观跨进程快照与 BASE 冻结色板

> 深渊工具 Abyss Tools · 软件规格说明书（架构决策记录）  
> 状态：**已接受（代码已落库）** ｜ 优先级：**P0** ｜ 里程碑：**M0（N-APR-001 批次）** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `ADR-022` |
| 所属域 | 架构决策记录 |
| 当前状态 | 已接受（代码已落库，随 `N-APR-001` 批次） |
| 优先级 / 里程碑 | P0 / M0 |
| 关联规格 | `N-APR-001`（能力）、`DC-026`（契约）、`QA-014`（验收）、`ADR-020`（AIDL 唯一白名单不受影响）、`ARC-003`（手动 DI）、`ARC-008`（纯 JVM 模块边界） |
| 建议落盘路径 | `docs/abyss-specs/10-架构决策记录/ADR-022-外观跨进程快照与BASE冻结色板.md` |

---

## 决策

| # | 决策 |
| --- | --- |
| D-1 | **单一事实源**：宿主「已解析的有效外观快照」为唯一权威；插件只消费，不解析 `ThemeFlags`、不自行判 `isSystemInDarkTheme()`、不自行调 `dynamic*ColorScheme()`。 |
| D-2 | **双通道**：`ContentProvider.query` 为内容唯一来源（每次查询重算 + `ContentObserver` 实时刷新 + `onStart` 兜底）；拉起 Intent 只带 16 hex `EXTRA_APPEARANCE_REVISION` 作为私有缓存索引提示，绝不携带主题 JSON。修订号经 `core:common` 的 `AppearanceRevisionHub` 进程内广播（feature 模块零反向依赖 app）。 |
| D-3 | **双向签名锚**：宿主侧 uid → 包集合恰一 ∈ 白名单 → 插件发布者证书指纹钉死；插件侧反查 authority 归属 + 宿主指纹。不用自定义 signature 权限（防 squatting），不新增 `android:permission`。 |
| D-4 | **原始主题下沉**：`AbyssDarkColors`/`AbyssLightColors` 抽成 `core:common` 纯 JVM 冻结表，宿主 `Theme.kt` 由该表构造、三插件镜像持有同一表；任何失败回退都 = 原始主题，不再落插件自带动态取色。 |
| D-5 | **主题解析器共享**：`Theme.kt` 抽出 `resolveAbyssColorScheme` / `resolveAbyssTypography` / `resolveAbyssShapes`（`effectiveDynamic` 裁决链与 C3 门禁锚点逐字保留）；快照工厂与 `AbyssTheme` 共用同一裁决 —— 杜绝「宿主一套、快照另一套」。赛博档按装配点真实形态叠加 HUD 派生三件（`hudColorScheme` / `hudTypography` / `HudNoRoundShapes`）。 |
| D-6 | **诚实生效边界**：每个外观键在 `applicability` 矩阵标注 FOLLOW / MAPPED / HOST_ONLY；HOST_ONLY 项不宣称在插件生效，插件详情页「界面外观跟随」卡片如实双态展示。 |
| D-7 | **契约独立版本**：`abyss-appearance-v1` 独立 schema（`HOST_API_VERSION` 保持 3 不动，`plugin-sdk` ABI 快照零 diff）；`plugin.json` 可选字段 `appearance`（只增不减，旧宿主忽略）。 |
| D-8 | **镜像纪律**：三插件仓各持 `AppearanceContract` 逐字镜像（仅 package 行不同）；规范化哈希夹具（`tools/fixtures/appearance_contract.sha256`）在主仓与三插件仓持有同一值，四仓 CI 分别钉死。 |
| D-9 | **回滚语义**：不设运行时灰度开关 —— 宿主缺失/回退 → 插件稳定落 BASE + 状态条；插件回退 → 回到自带主题（旧现状）。git 回退合并提交即完整回滚（N-APR-001 §5 实施修正 3）。 |
| D-10 | **门禁内建**：`appearance_scope_gate.py` 为 local_gate 第 37 步（A1~A10），`--self-test` 自入第 7 步基线；`landmarks.txt` 增外观链地标；SPEC-INDEX 登记 4 编号。 |

## 备选方案与否决理由

- **把插件 UI 收回宿主进程渲染**：推翻 v0.12.154「插件自带 M3 页面」分界，回到宿主内置第二份 UI 的老路 —— 否决。
- **共享 SharedPreferences / 跨进程 URI 位图授权**：破坏进程边界与既有点击流纪律，且背景像素出进程违反零位图红线 —— 否决。
- **AIDL 扩展外观接口**：`ADR-020` AIDL 唯一白名单（`core/linux-runtime/src/main/aidl`）是归墟契约红线；外观是只读快照语义，Provider + 观察者已足 —— 否决。
- **HOST_API v4**：ABI 破坏性变更纪律要求旧插件 fail-closed，与「只增不减」的兼容目标矛盾 —— 否决（D-7）。

## 影响

- 主仓：+6 新文件（契约 / 工厂 / 发布器 / Provider / Sync / 门禁）+ 3 夹具；Theme.kt 零行为重构；4 装配点各 +1 自检锚；Manifest +1 provider；门禁 36→37 步。
- 插件仓：+appearance 包（4 文件 + 11 字体）+ 主题壳换接线 + plugin.json appearance 字段 + 各自门禁。
- Apex Agent：零改动（A1 冻结 + 接线锚点钉死）。

## 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-28 | 落库版（提案版 D-8 的「HOST_API 三仓同步」与 D-9 的「编译期灰度 flag」经 N-APR-001 §5 实施修正 1/3 修订） |
