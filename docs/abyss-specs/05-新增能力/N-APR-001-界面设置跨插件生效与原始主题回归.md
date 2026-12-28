# N-APR-001 · 界面设置跨插件生效与原始主题回归

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**已实现（宿主侧 + 三插件仓镜像批次）· 待真机回归** ｜ 优先级：**P0** ｜ 里程碑：**M0（本批次一次落库）** ｜ 承载形态：**跨进程外观快照链（宿主 Provider + 插件镜像契约）** ｜ 基线：**v0.12.156 / versionCode 325** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-APR-001` |
| 所属域 | 新增能力 |
| 承载形态 | 宿主外观快照工厂 + ContentProvider + 三引擎插件仓镜像契约与主题壳 |
| 当前状态 | 已实现（宿主 PR 本批；插件仓 / 插件中心索引同批联动；真机矩阵见 `QA-014`） |
| 优先级 / 里程碑 | P0 / M0 |
| 标签 | 跨进程外观 · 单一事实源 · 签名双向鉴权 · BASE 冻结色板 · 诚实边界 · Apex Agent 冻结 |
| 关联规格 | `DC-026`（契约）、`ADR-022`（决策）、`QA-014`（验收）、`ARC-003`（手动 DI）、`ARC-007`（UiState 三态）、`ARC-008`（纯 JVM）、`DC-013`/`DC-019`（外观偏好契约）、`N-UI-008`/`N-UI-009`（HUD / 稳定主题壳）、`FEAT-037`（Apex Agent 红线）、`N-ENG-011`（地标守卫）、`N-ENG-012`（门禁台账纪律） |
| 建议落盘路径 | `docs/abyss-specs/05-新增能力/N-APR-001-界面设置跨插件生效与原始主题回归.md` |

---

## 1. 问题与根因

用户症状：「界面设置里的设置无法在插件中生效」「原始主题也不生效」。根因（v0.12.156 主线取证）：

- **R1 拉起通道零载荷**：`PluginAppLauncher.launch` 与 `PluginScreens` 扩展点分支只带 `FLAG_ACTIVITY_NEW_TASK` / `EXTRA_EXTENSION_ID`，独立 APK = 独立进程，宿主 `SharedPreferences` 与全部 `CompositionLocal` 对插件不可见。
- **R2 三插件各自主题入口**：`VirusGuardTheme` / `BuilderTheme` / 插件 `AbyssTheme` 全部默认 `dynamicColor = true`（宿主 `dynamic_color` 默认 false，双方默认态相反）。
- **R3 原始主题无跨进程表示**：`AbyssDarkColors` / `AbyssLightColors` 是宿主进程内私有常量，插件不可能重建。
- **R4 其余界面设置只在宿主进程生效**：玻璃 16 项调校、指示器、色温、背景语义等 61 个 `KEY_*` 中的外观域键无跨进程出口。
- **R5 既有跨进程机制不覆盖外观**：AIDL 桥是能力与会话通道，语义与外观无关。
- **R6 门禁不覆盖该链**：不加门禁，任一条都能被后续分支盖回。

## 2. 方案概要（ADR-022 摘要）

宿主把「已解析的有效外观快照」（Effective Appearance Snapshot）作为唯一事实源，经**签名双向鉴权的 ContentProvider** 下发给且仅下发给三个引擎级插件；插件统一经 `AbyssAppearanceTheme` 渲染；**原始主题（BASE）下沉为纯 JVM 冻结色板表**，宿主与三插件同源，任何失败回退都落 BASE（fail-closed，绝不静默当作成功）。Apex Agent 全程冻结（A1 门禁 + 接线锚点 + 整文件哈希夹具）。

## 3. 实施面（宿主侧，本 PR）

| # | 落点 | 内容 |
| --- | --- | --- |
| H1 | `core/common/.../appearance/AppearanceContract.kt` | 契约（`DC-026`）：常量 / 枚举 / DTO / BASE 冻结表 / `parseAndValidate` / `themeIdOf` / `AppearanceRevisionHub` |
| H2 | `core/common/src/test/.../AppearanceContractTest.kt` | 契约单测：回路 + revision 自洽 + 10 态 + 十二类坏输入 + 载荷预算 |
| H3 | `core/designsystem/.../theme/Theme.kt` | `AbyssDarkColors`/`AbyssLightColors` 改由冻结表构造；抽出 `resolveAbyssColorScheme` / `resolveAbyssTypography` / `resolveAbyssShapes`（`AbyssTheme` 行为零变化：`effectiveDynamic` 裁决链与 HUD 隔离红线逐字保留，`hud_global_coverage_lint` C3 锚点不动） |
| H4 | `theme/hud/HudTypography.kt` | `HudRajdhani` / `HudJetBrainsMono` / `hudTypography` internal → public（快照工厂同一实例做字族同一性比对与 HUD 派生） |
| H5 | `app/.../appearance/AppearanceSnapshotFactory.kt` | 快照工厂：设置 → 共享解析器 → 已生效外观（赛博档叠加 HUD 派生三件，与装配点真实形态一致） |
| H6 | `app/.../appearance/AppearancePublisher.kt` | 发布器：先验签后发布、revision 变化才 `notifyChange`、自检锚比对（漂移限流落诊断日志） |
| H7 | `app/.../appearance/AppearanceProvider.kt` | Provider：`Binder.getCallingUid` → 包集合恰一 ∈ 白名单 → 插件发布者签名钉死；每次查询重算（永远当下生效） |
| H8 | `app/src/main/AndroidManifest.xml` | `<provider>` 声明（无 `android:permission`，信任锚在进程内签名反查） |
| H9 | `feature/settings/.../SettingsScreen.kt` | `SettingsRepository.appearancePulse`：外观域全量组合读数（观察源，见 §5 实施修正 3） |
| H10 | `feature/plugins/.../PluginAppLauncher.kt` | `attachAppearanceHint`：仅白名单三包附加 `EXTRA_APPEARANCE_REVISION`（16 hex 提示，零主题 JSON） |
| H11 | `feature/plugins/.../PluginScreens.kt` | 扩展点分支 + 详情页「打开插件应用」同款提示；详情页新增「界面外观跟随」诚实卡片（跟随 / 不跟随双态，不冒称） |
| H12 | `core/plugin/.../PluginModels.kt` | `PluginIndexEntry.appearance` 可选字段（插件中心透传，宿主详情页消费） |
| H13 | `app/.../appearance/AppearanceSync.kt` + 四装配点 | `AppearancePublishObserver`（设置变化 → 重发布）+ `AppearanceSelfCheckAnchor`（MainActivity / PagingShellRoot / ComposeTabFragment / MpkgOpenActivity 四处，色板与快照工厂同源比对） |
| H14 | `core/designsystem/src/test/.../AbyssAppearanceResolverTest.kt` | BASE 全角色字面量钉死 + 10 态投影 + 解析器换档行为（零漂移守卫） |
| H15 | `tools/appearance_scope_gate.py` + 3 夹具 | 第 37 步门禁（A1~A10，见 `DC-026` §6）；`apex_agent_freeze.sha256` / `appearance-fonts.hash` / `appearance_contract.sha256` |

## 4. 插件侧与索引（联动批次）

三个引擎级插件仓（virus-guard / app-builder / linux）各新增 `appearance/` 包：`AppearanceContract.kt` 镜像（仅 package 行不同，规范化哈希钉死）、`AppearanceClient.kt`（Provider 查询 + 宿主 authority 归属与签名反查 + `parseAndValidate` + `ContentObserver` + 私有缓存）、`AbyssAppearanceTheme.kt`（唯一主题入口：36 角色 ColorScheme / 15 角色字阶 / 8 阶梯形状 + `shapeCut` 切角旗重建）、`AppearanceStatusChip.kt`（三态状态条）、11 个 OFL 字体子集镜像（哈希夹具钉死）；原主题入口换壳接线。`plugin.json` 增可选 `"appearance": "abyss-appearance-v1"`；插件中心 `sync_index.py` 透传 + `validate_hub.py` 形态校验。插件仓各自新增 `appearance_follow_gate.py`（零裸调 `isSystemInDarkTheme` / `dynamic*ColorScheme` / 契约镜像哈希 / 字体夹具 / 诚实文案）。

## 5. 实施修正（文档与实现不一致时的权威口径）

对齐 N-SCN-002 §15 先例，本节是落库实现与本规格早期草案（2026-12-28 提案版）差异的权威记录：

1. **HOST_API_VERSION 三仓同步到 v3 —— 本批次不做**。三插件仓各自的门禁把 `HOST_API_VERSION=2` 与 `minHost=2` 钉死（virus-guard `plugin_bridge_gate.py` B3、app-builder `validate_plugin.py` 常量、linux `HostContractActions` 已双版本并存），同步属高危低收益的独立批次；外观链经独立契约 `abyss-appearance-v1` 承载，不依赖 HOST_API 版本。主仓 `plugin-sdk` ABI 快照零 diff（原草案 H12「PluginContract 加常量」与「ABI 零 diff」自相矛盾 —— 常量落 `AppearanceContract`，`PluginContract` 不动）。
2. **发布通知不用逐 setter 回调**。原草案要求全部外观 setter 调 `notifyAppearanceChanged()`（约 40 处）；实现改为 `SettingsRepository.appearancePulse`（外观域全量组合读数）+ `AppearancePublishObserver` 组合期观察 —— 覆盖面等价（门禁 A4 断言 FOLLOW+MAPPED 全集零遗漏）、改动面从几十个 setter 收敛为 1 属性 + 1 观察者，且天然覆盖未来新增外观键（漏读即红灯）。
3. **灰度编译期 flag（`appearance_publish_v1` / `appearance_follow_host_v1`）不做**。回滚语义已由架构保证：宿主回退（或未升级）→ 插件 Provider 查询失败 → 稳定落 BASE + 状态条；插件回退 → 插件回到自带主题（旧现状）。契约只增不减；git 回退合并提交即完整回滚，无需运行时开关。
4. **A1 冻结策略分两级**。不可改文件（AgentRelease.kt / AgentReleaseTest.kt / AbyssChannels.kt / FEAT-037 规格）整文件哈希；必须改文件（AbyssApplication / AbyssRoot / PagingTabContent / PluginScreens —— 外观链与 agentRelease 接线同文件）用 agentRelease 接线字面量锚点钉块级零漂移（整文件哈希与「本批次必须改这些文件」互斥）。
5. **A6 跨仓镜像一致性由「同一夹具四处钉死」实现**。主仓 CI 无法读取插件仓源码：`tools/fixtures/appearance_contract.sha256`（契约规范化哈希 —— 去掉唯一差异位 package 行）在主仓与三插件仓各持同一值，四仓 CI 分别红灯 —— 漂移无处藏身且无需网络。
6. **A5 插件零裸调门禁落在各插件仓**（`appearance_follow_gate.py`），主仓门禁不扫插件源码（物理不可达）。
7. **契约数值勘误**：ColorScheme 全角色 = **36**（草案写 34；material3 1.4.0 / 1.5.0 实测同集）；Shapes 阶梯 = **8**（含 Expressive 三新阶，两版本同集）；BASE 显式角色 = **32（深）/ 29（浅）**（草案写 33/30）；赛博强调色第三档 wire 值为 `flux_yellow`（草案写 `acid_yellow`）；HUD 形状族经顶层 `shapeCut` 布尔精确重建（切角 vs 圆角）。
8. **双基线收敛**：v0.12.116 基线的 `GuardScreen` 劫持路径已随 #398 退役（宿主第二份 UI 下线），本规格按当前 main（v0.12.156+）单基线锚定；116 基线仅作历史取证保留在提案版。
9. **`applicability` wire 形态**：`{follow, mapped, hostOnly}` 三个 id 清单（草案为逐条 `{settingId, mode, reason}` 数组）—— 载荷从 ~7KB 收敛到 ~4.5KB，8KiB 预算留足余量；原因码保留在规格与本表，插件侧消费只需模式。

## 6. 门禁与登记（A1~A10 见 DC-026 §6）

- `tools/local_gate.sh` 36 → **37 步**（`ci.yml` 注释 / README 门禁表 / `verify_selfcheck.sh` 同批更新）；
- `tools/landmarks.txt` 增外观链地标（解析器 / 发布器 / Provider / 拉起提示 / 观察者）；
- SPEC-INDEX 登记 `N-APR-001` / `ADR-022` / `DC-026` / `QA-014` 四编号；
- `--self-test` 坏夹具自入第 7 步自测基线。

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-28 | 提案版（组织 29 仓全量克隆取证，双基线差异矩阵） |
| 0.2 | 2026-12-28 | 落库版：按当前 main（v0.12.156）单基线重锚；§5 实施修正 9 条；宿主 + 三插件 + 插件中心联动批次定稿 |
