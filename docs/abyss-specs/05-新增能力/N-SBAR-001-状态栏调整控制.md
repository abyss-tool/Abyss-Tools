# N-SBAR-001 · 状态栏调整控制（Status Bar Tuning）· 设计方案 v2（补充改进稿）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**已实现（M0–M3 落库；真机验收待执行，见 `QA-011`）** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置 `BUILT_IN`** ｜ 基线：**v0.12.104 / versionCode 273（main 0eed3d9b）** ｜ 编制日期：**2026-12-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SBAR-001` |
| 所属域 | 05-新增能力 |
| 当前状态 | 已实现（`:core:statusbar` 68 例单测 + `:feature:statusbar` Android 落地；真机矩阵与 Shizuku 实验方式待真机验收） |
| 优先级 / 里程碑 | P1 / M3 |
| 影响规格 | `FEAT-049`、`ADR-021`、`DC-023`、`QA-011`、`SHL-009`、`ARC-011` |
| 依赖 | `ADR-001`（大内置化）、`ADR-003`（targetSdk 28）、`ADR-006`（纯 JVM 边界）、`ADR-007`（fail-closed）、`N-ACC-001`（无障碍红线）、`N-CMP-002`（FGS 治理） |
| 替代/修订 | 取代 2026-12-20 设计初稿（v1）：功能 5 项 → 10 项，启动方式 9 种 → 17 种，事实核对修正 D-3 / D-4 / D-5 |
| 标签 | 状态栏 · 覆盖层 · 多启动方式兜底 · 生效态断言 · 诚实标注 · 农历 · 歌词 |

## 0. 结论先行

- **能做什么（可达）**：本应用在自己的像素上画一条「类状态栏」——覆盖层（悬浮窗）、通知行、应用内实时条、桌面小组件、快捷磁贴副标题五个显示面**同源**一份内容（`BarContent`）。十项调优功能（§5）：网速、电量、歌词、深渊图标、整体皮肤、时钟、日历与农历、实时监控、自定义文字与倒计时、图标隐藏。
- **不能做什么（不可达，诚实声明）**：改系统状态栏本身的图标排布、系统电池样式、SystemUI 渲染逻辑；锁屏与下拉面板头部；其它 App 看到的系统状态栏。这些需要 Root / Xposed / 系统签名，本方案**一律不做**（`ADR-021`）。
- **一句话结论**：落地的是「应用内自绘状态栏 + 多显示面 + 多启动方式兜底」，不是「修改系统状态栏」；全部显示面只落在覆盖层像素 / 本应用通知 / 本应用窗口 / 启动器小组件 / 快捷设置磁贴。
- **v2 相对 v1 的补充改进**（本稿的全部增量，均已在代码中落地）：
  1. **启动方式 9 → 17 种**（§5.5 注册表）：新增通知内容行、应用内实时条、桌面小组件、本地歌词增强源、电池广播 / 流量计数两个零权限数据源、Shizuku 授予悬浮窗、Shizuku 流量增强、Shizuku 系统图标黑名单（实验）、设备所有者隐藏状态栏（规划）、周期刷新（规划）；每项功能登记的**已接线**显示面 ≥ 3 种。
  2. **功能 5 → 10 项**（§5.8–5.12）：新增时钟（对齐 / 12 小时制 / 秒 / 闪烁冒号 / 第二时区）、日历与农历（官方对照表派生年表）、实时监控（可用内存 / 开机流量 / 电池温度 / 电压）、自定义文字与倒计时、图标隐藏（覆盖层遮罩 / Shizuku 黑名单）。
  3. **三档策略 + 排序**：`MANUAL` / `AUTO_FALLBACK` / `ONLY_SPECIFIED`，自动兜底档可上下调整尝试顺序，每条方式给出可用性原因（「规划中」「缺少悬浮窗授权」「尚未在桌面添加小组件」……）。
  4. **诚实标注成为代码常量**：`LaunchScope`（target / visibleTo / invalidatedBy / honestLabel）不随契约导入导出，主题包无法篡改生效声明（`effectScope` 从契约中移除）。
  5. **全失败零残留**：逐方式 apply → verify → rollback（`ActionRunner`），终态进 `LaunchLedger`；全部失败自动整体回滚并逐条展示人话原因。
  6. **契约闭环**：一份 JSON 即一份配置（`DC-023`），导入 / 导出 / 持久化 / 回滚走同一 Codec，fail-closed。

## 1. 研究口径与事实核对

### 1.1 证据来源

| 来源 | 类型 | 可信度 | 用法 |
|---|---|---|---|
| Android SDK 37 本地 `sources`、`api-versions.xml`、`android.jar` stubs | 官方一手 | 极高 | API 等级与可用性硬约束（`Tile.setSubtitle` 29、`startActivityAndCollapse(PendingIntent)` 34、`ChineseCalendar` 24 等） |
| Android Developers（通知小图标 / 渠道、`NotificationListenerService`、`MediaSession` / `MediaMetadata`、`TYPE_APPLICATION_OVERLAY`） | 官方一手 | 极高 | FR / AC 硬约束来源 |
| Google Play 政策（无障碍、敏感权限） | 官方一手 | 极高 | 无障碍红线、通知监听合规口径 |
| 香港天文台《公历与农历日期对照表》逐日文本（1901–2100） | 官方一手 | 极高 | 农历年表的**唯一**派生来源（D-5） |
| Shizuku 官方文档；`settings put secure icon_blacklist` 社区实证 | 官方 + 社区实证 | 中高 | 能力边界与 shell 面；实验性方式落代码前须真机复核 |
| OriginOS / ColorOS / iOS 公开可见特征 | OEM 公开资料（非文档化 API） | 中低 | **只取视觉语言**，不引用为内部实现依据，不打包厂商素材 |

### 1.2 事实核对（v1 初稿中与本稿不一致之处）

| # | v1 初稿口径 | 核对结论 | 对本稿的影响 |
|---|---|---|---|
| D-1 | `local_gate.sh` 25 步、`ToolCatalog` 30 条 | 实测 26 步（echo 标签 `[25/26]`、`[26/26]`），`ToolCatalog` 本批次前 31 条、后 32 条 | 门禁步数以 echo 标签为准；文件头注释漂移记录在案 |
| D-2 | `cmd statusbar` 作为皮肤方式之一 | AOSP shell 已无 `cmd statusbar` 的修改子命令（仅 expand / collapse / add-tile / remove-tile） | **删除**该方式，不进注册表 |
| D-3 | 歌词 `mediaSession` 免权限、`notification` 源为备选 | `MediaSessionManager.getActiveSessions` 要求签名级 `MEDIA_CONTENT_CONTROL` **或**「用户已启用的通知监听组件」；`notification` 源与 `mediaSession` 源其实是**同一个**前提 | 歌词不是零权限：`MEDIA_SESSION` 登记为需「通知访问」的数据源；删除独立的 `notification` 源 |
| D-4 | 歌词本体可从 `MediaMetadata` 歌词键取得 **[推断]** | 公开 `MediaMetadata` 没有歌词键（`EXTRA_METADATA_KEY_LYRICS` 非公开常量） | 歌词正文只能来自**本地 `.lrc`**（`LOCAL_LRC` 增强源）；会话只提供标题与播放进度，无歌词时如实「只滚动标题」 |
| D-5 | 农历可用平台 ICU 换算 | ICU4J 79.1 对 5592 个采样日有 34 日与官方表不符，含 2027-02-06（春节）；网上流行的「十六进制年表」自 1946 年起即错；GPLv2 衍生表与本仓 UGRL 许可不兼容 | 农历**唯一**来源：由香港天文台逐日表**机械派生**的年表（`tools/gen_lunar_table.py` 可复现，73 049 天全量自检 + 1 372 条黄金样本单测） |
| D-6 | `:core:statusbar` 可直接复用 `EffectScope` | `EffectScope` 在 `:core:shell`（Android library），纯 JVM 模块不可依赖 | 纯 JVM 内核自定义同构的 `LaunchScope`（同样 fail-closed：`invalidatedBy` 不得为空）；Android 侧再映射到 `EffectScope` |
| D-7 | `effectScope` 随契约导入导出 | 主题包可篡改生效声明、冒称「修改了系统状态栏」 | 从契约中**移除**，改为代码常量 |

> 凡标 **[推断]** 的结论（如 `icon_blacklist` 在各 ROM 的实际效果），落代码前必须以官方页面或真机复测复核；本稿对这类方式一律标「实验性」并要求读回断言。

## 2. 仓库现状快照（实测，基线 v0.12.104）

- **模块**：`settings.gradle.kts` 本批次后 43 行 `include`（新增 `:core:statusbar`、`:feature:statusbar`）；依赖方向单向：`:app → :feature:statusbar → :core:statusbar → :core:common`，`:feature:statusbar` 另依赖 `:core:shell` / `:core:designsystem`。
- **工具目录**：`ToolCatalog` 32 条 `ToolDef`（新增 `ID_STATUS_BAR_TUNING = "status-bar-tuning"`，`required = NONE`，四模式：预览与配置 / 覆盖层皮肤 / 通知与小组件 / Shizuku 增强）。
- **能力模型**：`Capability` 8 项正交能力；放行唯一公式 `PrivilegeSnapshot.allows(required)`；本功能**零** `ACCESSIBILITY` 依赖。
- **生效态**：`VerifiedAction(apply / verify / rollback)` + `EffectScope` + `EffectState` + `ActionRunner`（300 ms / 1 200 ms 两次读回）+ `EffectStateStore`（SHL-009）。
- **覆盖层范式**：`SignalOverlayService` = `TYPE_APPLICATION_OVERLAY` + `MATCH_PARENT × status_bar_height` + 不拦触摸；本功能沿用同款窗口参数（一个前台服务 `StatusBarOverlayService`，不新增第二个 FGS）。
- **门禁**：`local_gate.sh --jvm` 26 步；约束本功能的静态门禁：`ui_token_lint`（零硬编码色值 / 圆角 / 动效原语）、`ui_contrast_lint`（`Text` 显式取色或托管容器）、`ui_text_budget`（长文案 `keep-text`）、`verified_action_guard`（禁 `verify = { true }`、禁空 `catch` / 空 `onFailure`、Composable 内禁 `Shizuku.` 直调、禁 `dispatchGesture` / `performAction`）、`nexus_invariant_gate`（取权入口唯一）、`landmark_check`、`spec_lint`。

## 3. 承载形态与边界

**承载形态**：按 ADR-001 三分法，本功能无「自带完整引擎 / 独立授权」特征 → **主壳内置 `BUILT_IN`**，不建仓、不做插件、不进插件补丁通道。

| 既有能力 | 关系 | 边界 / 复用 |
|---|---|---|
| `FEAT-030` 信号显示伪装 | 同用状态栏区域覆盖层 | 复用覆盖层范式与 `ic_stat_*.xml`；信号伪装改「信号格」，本功能画网速 / 电量 / 时钟等加法项，窗口各自独立 |
| `FEAT-028` 电量伪装 | 改系统真值 | 本功能只改**显示样式**，读 `ACTION_BATTERY_CHANGED`（伪装生效则读到伪装值，UI 明示）；`VerifiedAction.id` 互不相干 |
| `FEAT-017` 流量审计 | `dumpsys netstats` | 本功能主数据源是零权限 `TrafficStats`；`dumpsys netstats` 登记为「Shizuku 流量增强」（规划中） |
| `N-ICON-001/002` | Launcher 图标 | 本功能「深渊图标」是通知小图标 + 覆盖层自绘标志，pref 物理隔离 |
| `N-UI-008` HUD 旁路 | 皮肤旁路范式 | 复用「旁路不覆盖」思路；`LocalHudTheme` 不接管覆盖层绘制 |
| `N-CMP-002` FGS 治理 | 前台服务 | **零新增 BOOT_COMPLETED 自启**；仅新增 1 个前台服务，通知行 / 小组件 / 磁贴刷新全部复用它 |

## 4. 架构设计

### 4.1 模块与依赖方向

```
:app ──► :feature:statusbar ──► :core:statusbar ──► :core:common（纯 JVM）
                 │
                 ├──► :core:shell（VerifiedAction / ActionRunner / ShellGateway）
                 └──► :core:designsystem（调色板层 / 组件）
```

| 模块 | 职责 | 关键文件 |
|---|---|---|
| `:core:statusbar`（纯 JVM，JDK 17 + kotlinx.serialization） | 契约 `DC-023` 模型 / 校验 / 编解码、启动方式注册表、决策纯函数 `planLaunch`、并发闸门、台账、网速差分、电池几何、时钟与农历、`.lrc` 解析、内容构建、布局、黑名单计划 | `StatusBarContract.kt`、`LaunchMethods.kt`、`LaunchOrchestrator.kt`、`LaunchLedger.kt`、`NetSpeed.kt`、`BatteryArt.kt`、`ClockCalendar.kt`、`Lrc.kt`、`BarContent.kt`、`BarLayout.kt`、`IconBlacklist.kt`、`Presets.kt` |
| `:feature:statusbar`（Android library + Compose） | 引擎前台服务、通知行、磁贴、小组件、通知监听、启动控制器（VerifiedAction 逐方式断言）、功能页 | `StatusBarOverlayService.kt`、`StatusBarLaunchController.kt`、`StatusBarNotifications.kt`、`StatusBarTileService.kt`、`StatusBarWidgetProvider.kt`、`StatusBarListenerService.kt`、`BarRenderer.kt`、`StatusBarFeeds.kt`、`LyricsStore.kt`、`StatusBarTuningScreen.kt` |

### 4.2 装配点（已落地）

| 落点 | 改动 |
|---|---|
| `settings.gradle.kts` | `include(":core:statusbar")`、`include(":feature:statusbar")` |
| `app/build.gradle.kts` | `implementation(project(":feature:statusbar"))` |
| `core/common/.../ToolCatalog.kt` | `ID_STATUS_BAR_TUNING` + 一条 `ToolDef`（`DESKTOP` 分类，`iconKey = "status_bar"`，`guide = OVERLAY`） |
| `core/designsystem/.../AbyssIcons.kt` | `"status_bar" -> Icons.Rounded.WebAsset`（零新增图标依赖） |
| `core/designsystem/.../theme/StatusBarPalette.kt` | 调色板层：墨色 / 纸白 / 低电量 / 充电 / 遮罩色（业务层零硬编码色值） |
| `app/.../ui/AbyssRoot.kt` | `when (screen.toolId)` 增 `ID_STATUS_BAR_TUNING` 分支 → `StatusBarTuningScreen(gateway, shizukuStatus, privilegeSnapshot, onOpenCapability, onBack)` |
| `feature/statusbar/src/main/AndroidManifest.xml` | 经 manifest merger 并入：`StatusBarOverlayService`、`StatusBarTileService`（`BIND_QUICK_SETTINGS_TILE`）、`StatusBarWidgetProvider`、`StatusBarListenerService`（`BIND_NOTIFICATION_LISTENER_SERVICE`）；**不注册** `BOOT_COMPLETED` |
| `core/common` 单测 | `ToolCatalogTest`：31 → 32 条，零权限集合新增 `"status-bar-tuning"` |

### 4.3 数据流（单一事实源）

```
功能页编辑 ──validate──► StatusBarPrefs（abyss_statusbar_theme / contract_json）   ◄── 导入 JSON（同 Codec）
                                   │ SharedPreferences 监听
                                   ▼
                 StatusBarOverlayService（引擎，START_STICKY）
                   ├─ BarFeeds 采样（电池粘性广播 / TrafficStats / 内存 / 农历）
                   ├─ LyricsBus（通知监听写入）+ LyricsStore（.lrc）
                   ▼
               BarContentBuilder.build(contract, snapshot) ──► BarContent（一份内容）
                   ├─ 覆盖层 View.onDraw（BarRenderer，1 s 采样，跑马灯逐帧）
                   ├─ 通知行（前台服务通知本体，60 s / 歌词 5 s 节流）
                   ├─ 桌面小组件（RemoteViews，≥ 60 s 节流）
                   ├─ 磁贴副标题（API 29+，在屏即时刷新）
                   └─ 应用内实时条（功能页自带一份采样，引擎关着也能预览）
```

## 5. 逐项功能实现方案

### 5.1 要求 1 — 流量 / 网络显示

**取数**：`TrafficStats.getTotalRxBytes / TxBytes` 差分（零权限），`NetSpeedSampler.onTick` 纯 JVM；不支持时读数为 -1，显示「—」不猜 0。本次开机累计流量由同一数据源给出（重启归零，诚实口径）。

| FR | 描述 | 状态 |
|---|---|---|
| FR-NET-001 | 主数据源 `TrafficStats`（零权限）；`dumpsys netstats` 登记为 Shizoku 流量增强（实验，规划中） | 已实现 / 规划 |
| FR-NET-002 | `tokens.netSpeed`：对齐 / 字号 / 单位（自动、KB/s、MB/s）/ 小数位 / 箭头样式 / 空闲隐藏与阈值 | 已实现 |
| FR-NET-003 | 差分与单位换算在 `:core:statusbar` 纯 JVM，可单测（进位、负值钳位、KB/s 整数口径） | 已实现 |
| FR-NET-004 | 覆盖层 `onDraw` 直读当前契约（volatile 字段 + `postInvalidate`），热更新零窗口重挂 | 已实现 |
| FR-NET-005 | 采样节拍：覆盖层在屏 1 s；仅通知 / 小组件时放宽到 15 s（自降频，不新增常驻服务） | 已实现 |

**失败语义**：`TrafficStats` 读到 -1 → 该项不显示（`hideWhenIdle` 之外再加一层「读不到不猜」）。

### 5.2 要求 2 — 电量

| FR | 描述 | 状态 |
|---|---|---|
| FR-BAT-001 | 五档样式（胶囊 / 环形 / iOS 胶囊 / 仅百分比 / 隐藏）+ 百分比内外置 + 低电量阈值 + 充电闪电 + 温度，全部落 `tokens.battery` | 已实现 |
| FR-BAT-002 | 取数零权限：`ACTION_BATTERY_CHANGED` 粘性广播（`RECEIVER_NOT_EXPORTED`），禁止为取电量申请新权限 | 已实现 |
| FR-BAT-003 | 与电量伪装（`FEAT-028`）正交：只改显示样式，`VerifiedAction.id` 独立 | 已实现 |
| FR-BAT-004 | `BatteryArt.geometry` 纯函数可单测（胶囊 / iOS 胶囊百分比在内外、环形槽位高度） | 已实现 |

**默认口径**：系统状态栏**已有**电量与时钟图标，覆盖层再画一份会与之重叠 —— `battery` / `clock` **默认关闭**；默认开启的是系统没有的加法项（网速）。

> **修订（`N-SBAR-002`，2026-12-24）**：「默认关闭」之上还有运行时裁决 —— 开启时钟 / 电量后，对应系统图标未被可信隐藏（校准遮罩或黑名单读回覆盖）时覆盖层**不画**该复刻项，并在功能页「重叠裁决」卡说明；本节原口径「先开启覆盖层遮罩腾出位置」已由 `N-SBAR-002` §5.2 R3 / R4 取代。

### 5.3 要求 3 — 状态栏歌词

| FR | 描述 | 状态 |
|---|---|---|
| FR-LYR-001 | 时间轴来源 `MEDIA_SESSION`（标题 / 艺术家 / 进度，需「通知访问」授权，D-3）；歌词正文来源 `LOCAL_LRC`（本地 `.lrc`，D-4）；未导入歌词时如实「无歌词，滚动标题」 | 已实现 |
| FR-LYR-002 | 订阅 `PlaybackState`，暂停即停滚、恢复即续；每 10 s 回读一次进度纠正漂移 | 已实现 |
| FR-LYR-003 | `.lrc` 解析纯 JVM（`[mm:ss]` / `[mm:ss.xx]` / 多时间戳 / `[offset:]` / 逐字标记剥离），没有任何带时间戳的行即拒绝 | 已实现 |
| FR-LYR-004 | 歌词文本**零网络、零外传、零日志正文**；导入限 SAF + 内部存储 + SHA-256 指纹；文件名只取 basename、禁止分隔符与隐藏文件；读入上限 1 MiB | 已实现 |
| FR-LYR-005 | 跑马灯 / 逐字 / 静态三档渲染；遵守系统「减少动态效果」；放得下不滚动、不需要滚动不逐帧重绘 | 已实现 |
| FR-LYR-006 | 零 `AccessibilityService`：不读窗口内容、不代点（`verified_action_guard` V4 静态断言） | 已实现 |

**隐私**：`NotificationListenerService` 的 `onNotificationPosted` 只触发「重扫会话」，不读通知内容；标题 / 歌词不落盘、不写日志、不出端，仅在本进程 `LyricsBus` 流转。

### 5.4 要求 4 — 深渊图标

| FR | 描述 | 状态 |
|---|---|---|
| FR-ICO-001 | `ic_stat_abyss.xml`（evenOdd「深渊之眼」几何，纯 alpha 蒙版，零硬编码色值） | 已实现 |
| FR-ICO-002 | 双落点：通知小图标 / 覆盖层自绘 / 两处（`icon.slot`） | 已实现 |
| FR-ICO-003 | 与 `N-ICON-002` pref 隔离，不复用 Launcher 图标资源 | 已实现 |
| FR-ICO-004 | 通知小图标作为启动方式时读回断言：已发布通知的 `icon` 必须是 `ic_stat_abyss` | 已实现 |

### 5.5 要求 5 — 每种功能的多种启动方式 ★核心（v2：9 → 17 种）

**结构**：启动方式注册表（`LaunchRegistry`，纯 JVM 单一事实源）+ 三档策略（`LaunchPolicy`）+ 决策纯函数（`planLaunch`）+ 并发闸门（`LaunchGate`）+ 台账（`LaunchLedger`）+ Android 落地（`StatusBarLaunchController`：每显示面一条 `VerifiedAction`）。

**过滤顺序（任一不满足即跳过并记原因，不静默丢弃）**：① 未登记为该功能的显示面 → ② 实验性方式不进自动兜底（须手动指定）→ ③ 本批次未接线 → ④ 能力不足（`caps ⊇ required`）→ ⑤ 探测不通过（未探测一律按不可用处理）。

**状态机**

```
IDLE → 探测（权限 / 能力 / 组件是否存在）→ APPLY（VerifiedAction.apply）
     → VERIFY（系统读回：窗口已挂载 / 通知已发布 / 小组件已更新 / 设置值读回）
  读回一致 → Applied（台账登记，写 EffectStateStore / 会话日志）
  读回不一致或下发失败 → ROLLBACK（本方式回滚）→ 取下一方式（冷却 cooldownMs，重试 ≤ maxRetries）
  该功能全部方式耗尽 → 记录人话原因；全部功能都失败 → 整体回滚（零残留）
并发闸门 gateConcurrency = 1：已有启动在进行即拒绝（Outcome.Busy），不叠加窗口
```

**启动方式注册表（17 种；★ = 本批次已接线）**

| # | 方式 | 类别 | 所需能力 | 探测 | 失效条件 | 诚实标注 | 状态 |
|---|---|---|---|---|---|---|---|
| 1 | 自绘覆盖层 `OVERLAY_BAR` | 显示面 | `OVERLAY` | `Settings.canDrawOverlays` | 进程被杀 / 悬浮窗撤销 / 锁屏与下拉面板不显示 | 仅本应用覆盖层，非系统状态栏修改 | ★ |
| 2 | 通知内容行 `NOTIFICATION_ROW` | 显示面 | 无 | 通知渠道开启且未被屏蔽 | 渠道关闭 / 划掉 / 进程被杀 | 仅本应用通知，非系统状态栏修改 | ★ |
| 3 | 通知小图标 `NOTIFICATION_SMALL_ICON` | 显示面 | 无 | 同上 | 同上 | 状态栏小图标位（系统真图标位，但由本应用通知承载） | ★ |
| 4 | 应用内实时条 `IN_APP_BAR` | 显示面 | 无 | 随时可用 | 离开功能页 | 仅本应用页面内可见 | ★ |
| 5 | 桌面小组件 `LAUNCHER_WIDGET` | 显示面 | 无 | 桌面已有小组件实例 | 小组件被移除 / 桌面替换 / 进程被杀 | 仅桌面小组件 | ★ |
| 6 | 快捷磁贴 `QS_TILE` | 触发入口 | 无 | `onTileAdded` 回调落盘 | 磁贴被移除 / 系统限制后台监听 | 仅下拉面板可见；副标题 API 29+ | ★ |
| 7 | 深链入口 `DEEP_LINK` | 触发入口 | 无 | 入口可解析 | 入口被移除 | 仅入口 | 规划中 |
| 8 | 桌面快捷方式 `PINNED_SHORTCUT` | 触发入口 | 无 | 桌面支持固定 | 入口被移除 | 仅入口 | 规划中 |
| 9 | 媒体会话 `MEDIA_SESSION` | 数据源 | 通知访问 | 已启用的通知监听组件 | 授权撤销 / 会话结束 | 数据源，不直接显示 | ★ |
| 10 | 本地歌词 `LOCAL_LRC` | 数据源（增强） | 无 | 指纹校验通过的 `.lrc` | 文件删除 / 解析失败 | 数据源，不直接显示 | ★ |
| 11 | 电池广播 `BATTERY_BROADCAST` | 数据源 | 无 | 粘性广播可读 | 无广播（台式设备） | 数据源，不直接显示 | ★ |
| 12 | 流量计数 `TRAFFIC_STATS` | 数据源 | 无 | 读数非 -1 | 本机不支持 | 数据源，不直接显示 | ★ |
| 13 | Shizuku 授予悬浮窗 `SHIZUKU_APPOPS_OVERLAY` | 授权辅助 | `SHIZUKU_SHELL` | binder 存活且已授权 | Shizuku 掉线 | 授权态，非显示面 | 规划中 |
| 14 | Shizuku 流量增强 `SHIZUKU_NETSTATS` | 数据源 | `SHIZUKU_SHELL` | 同上 | Shizuku 掉线 | 数据源 | 规划中 |
| 15 | 系统图标隐藏 `SHIZUKU_ICON_BLACKLIST` | 显示面（实验） | `SHIZUKU_SHELL` | 同上 | OEM 回写 / 重启 / Shizuku 掉线 | 写系统配置项，部分机型无效或重启失效 | ★ 实验 |
| 16 | 设备所有者隐藏状态栏 `DEVICE_OWNER_HIDE_BAR` | 显示面（实验） | `DHIZUKU_ACTIVE` + `DEVICE_ADMIN_ACTIVE` | 本应用是设备所有者 | 策略被撤销 | 写系统策略 | 规划中 |
| 17 | 周期刷新 `WORKMANAGER_REFRESH` | 显示面 | 无 | 随时可用 | 配额限制 | 仅通知区 | 规划中 |

**各功能登记的显示面（默认顺序即自动兜底顺序；每项已接线 ≥ 3 种）**

| 功能 | 显示面（默认序） | 数据源 | 已接线 |
|---|---|---|---|
| 网速 | 覆盖层 → 通知内容行 → 应用内条 → 小组件 → 周期刷新（规划） | 流量计数（流量增强，规划） | 4 |
| 电量 | 覆盖层 → 通知内容行 → 应用内条 → 小组件 | 电池广播 | 4 |
| 歌词 | 覆盖层 → 通知内容行 → 应用内条 → 小组件 | 媒体会话；增强：本地歌词 | 4 |
| 深渊图标 | 通知小图标 → 覆盖层 → 应用内条 → 小组件 | — | 4 |
| 整体皮肤 | 覆盖层 → 应用内条 → 小组件 → 通知内容行 | — | 4 |
| 时钟 | 覆盖层 → 应用内条 → 小组件 → 通知内容行 → 磁贴 | — | 5 |
| 日历 | 覆盖层 → 应用内条 → 小组件 → 通知内容行 | — | 4 |
| 实时监控 | 覆盖层 → 通知内容行 → 应用内条 → 小组件 → 磁贴 | 电池广播 + 流量计数 | 5 |
| 自定义文字 | 覆盖层 → 通知内容行 → 应用内条 → 小组件 → 磁贴 | — | 5 |
| 图标隐藏 | 系统图标隐藏（实验）→ 设备所有者（规划）→ 覆盖层 | — | 2（实验 1 + 覆盖层） |

**图标隐藏的特殊裁决**：模式即显式选择 —— 选「系统图标黑名单」= 用户点名实验性方式，只试它、不兜底到覆盖层；未选它 = 黑名单方式绝不进尝试序列（否则会把遮罩模式写成系统设置）。黑名单读回要求与期望**完全相等**（`IconBlacklistPlan.matches`），原值记录在 pref，关闭 / 无 shell 时保留原值，拿到 shell 后自动恢复（零残留）。

| FR | 描述 | 状态 |
|---|---|---|
| FR-LCH-001 | 注册表单一事实源，每项功能登记的**已接线**显示面 ≥ 3 种（`ICON_HIDING` 因实验 / 规划口径为 2 + 实验性 1，init 期断言 `MIN_METHODS_PER_FEATURE = 3` 按登记总数计） | 已实现 |
| FR-LCH-002 | 三档策略：`MANUAL`（每项已开启功能必须指定一种）/ `AUTO_FALLBACK`（默认，按序尝试成功即停）/ `ONLY_SPECIFIED`（所选全部同开）；自动兜底档可上移 / 下移调整顺序 | 已实现 |
| FR-LCH-003 | `planLaunch` 纯 JVM 决策，`./gradlew :core:statusbar:test` 直测（零权限 / 仅悬浮窗 / 仅 Shizuku / 全权限 / 悬浮窗被撤销五类快照决策表） | 已实现 |
| FR-LCH-004 | 并发闸门单活；冷却 `cooldownMs`（0–60 000）；重试 ≤ `maxRetries`（0–3） | 已实现 |
| FR-LCH-005 | 每方式失败原因人话登记（`PlanReason` / `MethodAttempt`），功能页逐条展示 | 已实现 |
| FR-LCH-006 | 全失败 → 整体回滚并标注「全部显示面均未生效，已整体回滚」 | 已实现 |
| FR-LCH-007 | 终态经 `ActionRunner` 写 `EffectStateStore` / 会话日志（SHL-009） | 已实现 |
| FR-LCH-008 | 探测不通过的方式 UI 置灰并标原因，不进尝试序列 | 已实现 |
| FR-LCH-009 | 未接线方式如实显示「本批次未接线（规划中）」，**绝不**冒充可用 | 已实现（v2 新增） |

### 5.6 要求 6 — 每项功能标注所需权限

| 功能 | 零权限可达路径 | 需授权路径 | 引导去向 |
|---|---|---|---|
| 网速 / 电量 / 日历 / 自定义文字 / 整体皮肤 | 通知内容行、应用内条、小组件（电池 / 流量广播零权限） | 覆盖层 → `OVERLAY` | `CapabilityGuideIntents`（`ToolGuide.OVERLAY`，经 `onOpenCapability`） |
| 时钟 / 实时监控 | 同上 | 覆盖层 → `OVERLAY` | 同上 |
| 歌词 | 应用内条 / 小组件显示标题滚动 | 媒体会话 → **通知访问**（`ACTION_NOTIFICATION_LISTENER_SETTINGS`）；覆盖层 → `OVERLAY` | 功能页「去授权」 |
| 深渊图标 | 通知小图标（零权限） | 覆盖层自绘 → `OVERLAY` | 同上 |
| 图标隐藏 | 覆盖层遮罩 → `OVERLAY` + 需设置遮罩染色 | 系统黑名单 → `SHIZUKU_SHELL`（实验，读回断言） | Shizuku 引导 |

**与既有模型对齐**：`ToolAccess.required = NONE`（页面零门槛：应用内条预览 + 通知行 / 小组件），覆盖层 / Shizuku 按启动方式逐个取权（`modes` 四条如实登记）；放行唯一公式 `PrivilegeSnapshot.allows(required)`；**不新增** `ACCESSIBILITY` 依赖、**不新增** `BOOT_COMPLETED` 自启。

### 5.7 要求 7 — 仿 iOS / 仿 vivo / 仿 OPPO 三套皮肤

| 维度 | 仿 iOS | 仿 vivo | 仿 OPPO | 深渊原生（默认） |
|---|---|---|---|---|
| 时钟位置 | 居中（骑挖孔，两侧留白） | 左对齐 | 左对齐 | 左对齐 |
| 信号 / Wi-Fi | 圆点信号 + 弧形 Wi-Fi | 阶梯条信号 + 圆角 Wi-Fi | 梯形条信号 + 圆角 Wi-Fi | 原生样式 |
| 电池 | 横向胶囊，百分比在内 | 胶囊 + 百分比外置 | 胶囊 + 百分比外置 | 胶囊 |
| 网速 | 时钟右贴、上下箭头 | 单箭头 | 单箭头、紧凑 | 上下箭头 |
| 歌词动效 | 渐隐 | 跑马灯 | 跑马灯 | 跑马灯 |

全部 token 化落 `DC-023`，零硬编码色值 / 尺寸；**只取视觉语言**，不使用 OEM 私有资源、不修改 SystemUI、不打包厂商素材。

| FR | 描述 | 状态 |
|---|---|---|
| FR-THM-001 | 四套预设（含原生）全部 token 化（`StatusBarPresets`） | 已实现 |
| FR-THM-002 | 预览即应用内实时条，与覆盖层同一渲染器（`BarRenderer`），不挂窗口、不产生副作用 | 已实现 |
| FR-THM-003 | 切换即时热更新（SharedPreferences 监听 → volatile 契约 + `postInvalidate`），零窗口重挂 | 已实现 |
| FR-THM-004 | 导入 / 导出走 `DC-023`（与持久化同一 Codec）；远程主题包验签（`.minisig`）**暂不做** | 部分实现 |
| FR-THM-005 | 回滚：上一份契约自动进 `previous_json` 槽位，功能页「回滚上一份 / 恢复默认」 | 已实现 |
| FR-THM-006 | 不使用 OEM 私有资源、不打包厂商素材 | 已实现 |

### 5.8 时钟（v2 新增）

| FR | 描述 | 状态 |
|---|---|---|
| FR-CLK-001 | `tokens.clock`：对齐（自动 / 左 / 中 / 右）、12 小时制、显示秒、冒号闪烁、字重三档、字号 8–20 sp、第二时区（`java.time` 时区 id） | 已实现 |
| FR-CLK-002 | 整秒 / 整分边界驱动重绘（`nextBoundaryMs`），不逐秒空转 | 已实现 |
| FR-CLK-003 | 挖孔避让：两侧留白 0–48 dp（`cutout.sidePaddingDp`） | 已实现 |

### 5.9 日历与农历（v2 新增）

| FR | 描述 | 状态 |
|---|---|---|
| FR-CAL-001 | `tokens.calendar`：显示日期 / 星期 / 农历、日期样式（月日 / 日月 / 年月日）；行内合成 `calendarSegments` | 已实现 |
| FR-CAL-002 | 农历换算：香港天文台官方逐日表**机械派生**的 16 位年表（1900–2099，每农历年一项；bit 0–3 闰月，bit 4–15 各月大小，bit 16 闰月大小），`BASE_DATE = 1901-02-19` | 已实现 |
| FR-CAL-003 | 可复现：`tools/gen_lunar_table.py` 重新拉取官方表 → 全量重放 73 049 天自检 → 写回年表与黄金样本（1 372 条，每 53 天一采样） | 已实现 |
| FR-CAL-004 | 许可纪律：不引入 GPLv2 衍生年表（与本仓 UGRL 许可不兼容）；农历朔日是客观事实，年表由官方表机械换算，无第三方代码 | 已实现 |
| FR-CAL-005 | 超出范围（1901-01-01 前 / 2099-12-31 后）→ `LunarDate = null`，显示「—」不猜 | 已实现 |

### 5.10 实时监控（v2 新增）

| FR | 描述 | 状态 |
|---|---|---|
| FR-MTR-001 | `tokens.metrics.items` 多选：可用内存 / 本次开机流量 / 电池温度 / 电池电压；采样间隔 2–60 s | 已实现 |
| FR-MTR-002 | 读不到的值显示「—」（内存 / 流量 / 温度 / 电压各自独立「读不到不猜」） | 已实现 |
| FR-MTR-003 | 与网速共用 `TrafficStats` 读数，不重复采样；内存经 `ActivityManager.getMemoryInfo` | 已实现 |

### 5.11 自定义文字与倒计时（v2 新增）

| FR | 描述 | 状态 |
|---|---|---|
| FR-CUS-001 | `customText.text`（≤ 64 字）+ 三档滚动速度；清空文字且无倒计时 = 功能自动关闭（校验拦「开了但没内容」） | 已实现 |
| FR-CUS-002 | 倒计时：名（≤ 8 字）+ 目标日期（`YYYY-MM-DD`），行内显示剩余天数 | 已实现 |
| FR-CUS-003 | 输入防抖落盘（400 ms），不逐键写盘 | 已实现 |

### 5.12 图标隐藏（v2 新增）

| FR | 描述 | 状态 |
|---|---|---|
| FR-HID-001 | 模式：不隐藏 / 覆盖层遮罩 / 系统图标黑名单；可隐藏项 17 种（Wi-Fi、蓝牙、飞行模式、闹钟、耳机、免打扰、音量、移动信号、电池、时钟、定位、NFC、投屏、热点、同步…） | 已实现 |
| FR-HID-002 | 覆盖层遮罩：按常见 ROM 右侧图标排布**估算**槽位画遮罩（尽力而为，位置可能与本机不符）；遮罩染色须与状态栏底色一致（校验：遮罩模式必须有 `tintHex`） | 已实现，**经 `N-SBAR-002` 修订**：估算槽位直画已删除，遮罩只画用户校准的占用区（未校准 / 无染色 → 不画并给人话，不再「尽力而为」） |
| FR-HID-003 | 系统黑名单：经 `ShellGateway` 下发 `settings put secure icon_blacklist` → 读回必须与期望**完全相等** → 失败自动回滚；原值跨进程保留，关闭时恢复 | 已实现（实验） |
| FR-HID-004 | 不在磁贴入口下发黑名单（磁贴无 ShellGateway），实验性方式只能从功能页启动 | 已实现 |

## 6. 与现有全局主题兼容

| 既有主题域 | 裁决 |
|---|---|
| 九档主题（`ThemeFlags`） | 状态栏主题**不是**第十档，不进互斥矩阵；独立 pref `abyss_statusbar_theme`，`Theme.kt` 零 diff |
| Mono / HUD | `color.mode = HUD_DERIVED / MONO_DERIVED` 只取宿主前景色派生墨色，不写回任何主题开关 |
| 液态玻璃 `glass` | 覆盖层不走 `AbyssGlassSurface`（系统状态栏无玻璃语义），玻璃开关保持原值 |
| `AbyssSystemBars` | 只管应用内系统栏图标明暗，与覆盖层互不影响 |
| 色值纪律 | 业务层全部经 `StatusBarPalette`（designsystem 调色板层），`ui_token_lint` 零硬编码 |
| 动效 | 走 `motion` token；跑马灯仅在文字超宽且未关滚动时逐帧；遵守「减少动态效果」 |

**灰度与回滚**：总开关默认关（`enabled = false`）；关闭态：工具卡可见、覆盖层不挂、通知不发、小组件显示「未开启」、磁盘偏好保留；契约被拒时引擎停、功能页给「恢复默认」，绝不静默回落默认值冒充正常。

## 7. 权限说明与合规边界

- **不改 SystemUI、不 Root、不 Xposed、不系统签名、不使用 OEM 私有资源**；`targetSdk` 钉 28（`ADR-003`）。
- **无障碍红线（`N-ACC-001`）**：零 `AccessibilityService` 依赖；`verified_action_guard` V4 断言 `dispatchGesture` / `performAction` 调用点为 0。
- **通知监听是敏感权限**：仅服务歌词取数，UI 明示读取范围（仅媒体元数据标题与进度，不读正文），可随时撤销，撤销即无媒体会话（如实降级）。
- **数据最小化**：歌词 / 标题 / 读数不出端、不上传、不写日志正文；`.lrc` 仅存 `filesDir/lyrics/<sha256>.lrc`。
- **fail-closed（`ADR-007`）**：坏 JSON / 坏版本 / 未知枚举 / 未知启动方式 / 路径穿越 / 越界数值一律拒绝并给人话错误。
- **实验性系统写入**：`icon_blacklist` 写系统 secure 设置（高危），需 `SHIZUKU_SHELL` 且读回断言，不进自动兜底；通知访问与悬浮窗取权均经 app 层 `CapabilityGuideIntents`（取权入口唯一，`nexus_invariant_gate`）。

## 8. 门禁 / 测试 / 落地清单

### 8.1 单元测试（已落库）

| 测试类 | 例数 | 覆盖 |
|---|---|---|
| `StatusBarContractTest` | 26 | 编解码往返、fail-closed（坏 schema / 版本 / 未知键 / 未知枚举 / 路径穿越 / 越界）、`effectScope` 禁止入契约、农历黄金样本 1 372 条（含 2027-02-06 春节）、注册表自洽、黑名单计划 |
| `LaunchOrchestratorTest` | 15 | 五类能力快照决策表、实验性方式不进自动兜底、未接线报「规划中」、闸门 / 冷却 / 重试预算、台账 |
| `KernelMathTest` | 27 | 网速差分与进位、电池几何、时钟边界与第二时区、倒计时、布局、歌词解析与时间轴、内容构建 |
| `ToolCatalogTest`（`core:common`） | 更新 | 32 条工具；`status-bar-tuning` 零权限 |

### 8.2 静态门禁

**本批次沿用既有 26 步**（不夹带门禁改动，`CONTRIBUTING`「业务 PR 未改门禁」）：

`verified_action_guard`（V1 构造完整性 / V2 静默吞错 / V3 Composable 内 Shizuku / V4 无障碍）、`ui_token_lint`（业务层零硬编码色值 / 圆角 / 动效原语）、`ui_contrast_lint`（`Text` 显式取色或托管容器）、`ui_text_budget`（长文案仅两处 `keep-text`）、`nexus_invariant_gate`（取权入口唯一）、`landmark_check`（新增 5 条地标）、`spec_lint`（本批次 +5 份规格）、`pr_guard`（R1 无空 `onClick`；`tools/` 无净删）。

**配套门禁（独立门禁 PR，落地后 `local_gate.sh` 为 27 步）** `tools/statusbar_scope_gate.py`：

| 规则 | 守什么 |
|---|---|
| S1 诚实文案 | `core/statusbar` 与 `feature/statusbar` 的代码与字符串行不得出现「修改 / 接管 / 定制系统状态栏」肯定表述（「非系统状态栏修改」等否定声明放行；整行注释不扫） |
| S2 零厂商素材 | `feature/statusbar/src/main/res` 文件名与文本不得含 OEM / 厂商特征串（仿制只取视觉语言） |
| S3 红线组件 | 功能清单不得出现开机自启接收器（`N-CMP-002`）与无障碍服务绑定（`N-ACC-001`） |

初稿建议的两支脚本（`statusbar_token_lint` / `statusbar_launch_guard`）合并为这一支：token 化已由 `ui_token_lint` 覆盖、注册表完备性由 `:core:statusbar` 的 init 断言与单测覆盖，不重复造门禁。

数据表生成器 `tools/gen_lunar_table.py` 随仓入库（非门禁，缺省只校验不写回；`tools/**` 是 `lang_budget` 的 Python 白名单目录）。

### 8.3 里程碑状态

| 阶段 | 内容 | 状态 |
|---|---|---|
| M0 契约与内核 | `DC-023` + `:core:statusbar` 全量纯 JVM 单测 | 已完成 |
| M1 覆盖层与零权限路径 | `StatusBarOverlayService` + 通知行 / 小组件 / 磁贴 / 应用内条 | 已完成（真机待验） |
| M2 歌词与皮肤 | 通知监听取数 + `.lrc` 导入 + 四套预设 + 实时预览 | 已完成（真机待验） |
| M3 多启动方式兜底 | 三档策略 + 排序 + 闸门 + 逐方式断言 + 实验性黑名单 | 已完成（黑名单真机待验） |
| M4 收口 | 规格五份 + `SPEC-INDEX` + 地标；真机矩阵 `QA-011` | 文档已完成；真机待执行 |

### 8.4 明确未做事项（诚实台账）

| 项 | 原因 | 后续 |
|---|---|---|
| 深链 / 桌面快捷方式 / Shizuku 授予悬浮窗 / Shizuku 流量增强 / 设备所有者隐藏 / 周期刷新 | 登记为「规划中」，注册表如实置灰 | 下一批次逐个接线，接一个改一个 `wired` 标志 |
| 开机自启恢复 | `N-CMP-002`：不注册 `BOOT_COMPLETED` 自启 FGS | 需显式 opt-in 设计后另行评审 |
| 远程主题包验签 | 无远程索引需求，白名单纪律未开 | 若开放，走 `FetchHostPolicy` + `.minisig` |
| 逐字歌词渲染 | 公开 `MediaMetadata` 无逐字数据（D-4） | 仅本地 `.lrc` 的 `<mm:ss.xx>` 逐字标记已剥离 |
| 覆盖层在状态栏底色不透明的 ROM 上被盖住 | 窗口 Z 序在系统状态栏之下，平台事实 | UI 如实标注；不做绕过 |

### 8.5 风险登记

| 风险 | 等级 | 处置 |
|---|---|---|
| 覆盖层在部分 ROM 被系统状态栏底色盖住 / 被限制 | 高 | UI 明示「非系统状态栏修改；锁屏与下拉面板不显示」；真机矩阵验证 |
| 把覆盖层宣称为系统修改 | 高 | `ADR-021` 成文；`LaunchScope` 代码常量；文案不出现「修改系统状态栏」 |
| 通知访问被撤销 | 中 | 无媒体会话 → 歌词面如实降级为无内容 |
| `icon_blacklist` 在部分 ROM 无效 | 中 | 实验性、读回断言、失败回滚、不进自动兜底 |
| 功耗 | 中 | 仅通知 / 小组件时采样放宽到 15 s；小组件推送 ≥ 60 s 节流；跑马灯按需逐帧 |
| 与信号伪装层级 | 高 | **修订（`N-SBAR-002` R0）**：两个覆盖层同区域会叠加 —— 状态栏覆盖层单活所有权，信号显示伪装优先，被占一方摘窗并改用其它显示面；原口径「窗口各自独立」不成立 |

## 9. 引用来源

[1] Android SDK 37 `sources` / `api-versions.xml`：`Tile.setSubtitle` since 29；`TileService.requestListeningState` since 24；`Context.RECEIVER_NOT_EXPORTED` since 33；`ChineseCalendar` since 24。
[2] `MediaSessionManager.getActiveSessions` 官方注释：需要 `MEDIA_CONTENT_CONTROL` 或「已启用的通知监听服务」（`NotificationListenerService`）。
[3] 香港天文台《公历与农历日期对照表》文本文件 `T<year>e.txt`（1901–2100）：`https://www.hko.gov.hk/en/gts/time/calendar/text/files/`。
[4] `core/shell/.../VerifiedAction.kt`：三层状态模型（L1 授权态 / L2 下发态 / L3 生效态）与 `EffectState` 四态。
[5] `feature/disguise/.../SignalOverlayService.kt`：覆盖层而非改 SystemUI 的免 Root 通道。
[6] `N-UI-008`：独立 pref、不写共享存储、不参与 `ThemeFlags` 互斥矩阵。
[7] `N-CMP-002`：零新增 BOOT 注册的前台服务治理口径。
