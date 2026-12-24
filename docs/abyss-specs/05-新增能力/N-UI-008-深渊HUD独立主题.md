> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 最终收口版）
> 规格编号：`N-UI-008` ｜ 状态：**M0→M2 + M5 已实现 · 合并批次（赛博朋克2077 = 深渊HUD主线 + 强调色随机界面随机触发）已实现 · §19 融合动效批次已实现 · §20 无边框批次已实现 · §21 背景单件批次（2026-12-14）已实现 · §22 按键右手位批次（2026-12-14）已实现 · §23 按键右手位全量收口批次（2026-12-14）已实现 · §24 Row 宿主键回收批次（2026-12-15）已实现待 CI · §25 按键右手位深度自检批次（2026-12-15）已实现待 CI** ｜ 优先级：**P2** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置** ｜ 基线：`v0.12.49 / versionCode 218 / main` ｜ 收口日期：**2026-12-12**（合并批次增补：2026-12-13；融合动效增补：2026-12-14；无边框增补：2026-12-14；背景单件增补：2026-12-14；按键右手位增补：2026-12-14；按键右手位全量收口增补：2026-12-14；Row 宿主键回收增补：2026-12-15；按键右手位深度自检增补：2026-12-15）
> **本文件为整个对话的唯一最终裁决稿。** 落库动作 = 原地修订 `docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md` 并同步 `SPEC-INDEX.md`；**不新增规格编号、不新增落库 .md 文件、不改规格计数**。

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-UI-008` |
| 当前状态 | M0 契约 / M1 首发 / M2 全量 / M5 全局覆盖已实现（仓库既有）；**合并批次已实现：赛博朋克2077 与深渊 HUD 两主题卡合并为唯一「赛博朋克2077」卡（HUD 渲染主线），强调色线族随强调色换装 + 随机界面随机触发，夜之城整档替换路线退役（§13）**；**§19 融合动效批次已实现：四档动效收敛为唯一「融合动效」入口 + 四档随机池 + 随机界面随机触发换档；§20 无边框批次已实现：赛博朋克2077 开启态取消全部边框（锁定框 / 侧竖轨 / 发丝线 / ZONE 牌 / 状态卡 / M3 组件描边族 / 按钮描边），布局零变动；§21 背景单件批次（2026-12-14）已实现待 CI：舰轨不透明结构底退役，全屏背景由根底 hudBackdrop（左舷栅格底观感）连续铺满，背景整体一块；§22 按键右手位批次（2026-12-14）已实现：开启态全部按键（六族 + HUD 状态键）迁容器行尾右舷（Row 推挤 / 容器修饰符双落点，单点裁决 HudHandedness），关闭态零漂移；§23 按键右手位全量收口批次（2026-12-14）已实现待 CI：修复 §22 三大盲区（字符串插值 `${}` 污染栈致插值后容器失联 / core:designsystem 扫描面缺失 / 全宽判定连坐）后全仓复扫收口 —— 仪表盘「检查更新」、门禁 CapabilityGuardCard「去授权」、引导页授权键、无容器宿主键（函数体 / 自定义卡内容直挂键）与自定义键簇（ActionButton 行）共 28 处补齐，两个无镜页头（蓝图编辑器 / 包浏览器）补 §16 同款镜像，快捷工具表尾行中段推挤改簇内定宽；§24 Row 宿主键回收批次（2026-12-15）已实现待 CI：诊断页巨型胶囊遮挡根治 —— §22/§23 错挂 Row 作用域（含组件库 trailing 槽与悬浮工具栏内容槽）的 15 处 hudRightHand 摘除复位，工具栏右手位改由容器锚点（BottomEnd）承载，开启态右舷口径不变、关闭态零漂移；§25 按键右手位深度自检批次（2026-12-15）已实现待 CI：全功能面复扫（全仓 489 kt / 自定义键组件调用点 / §24 回潮检测三层）109 处待裁逐条人工裁决 —— 6 处真实左舷收口（自更新卡两支安装键 / AppOps 两键 / 设置面板常用键快填键 / 引导页档位徽章行键簇双落点），其余 103 处为结构右舷 / 既有豁免；关闭态零漂移；M3 主题包暂缓；M6 Glitch 标志性瞬间维持未实现 |
| 优先级 / 里程碑 | P2 / M2 |
| 所属域 | 新增能力（界面 / 主题） |
| 承载形态 | 主壳内置（**仅应用内**；不触系统状态栏 / 桌面组件 / 锁屏 / 动态壁纸） |
| 标签 | 外观 · 主题 · 深渊 HUD · 旁路皮肤 · 赛博朋克 2077 · 隔离性 · 全局覆盖 |
| 关联规格 | `N-ENG-001`（本地可复现门禁）、`N-ENG-008`（Spec 驱动）、`N-ENG-010`（发布说明门禁）、`N-ENG-011`（地标完整性）、`N-SEC-001`（清单 detached 签名）、`N-TERM-001`（VT/ANSI 伪终端）、`N-UI-002`（M3 风格全量界面优化）、`FEAT-046`（夜之城皮肤 · 整档替换路线）、`ARC-006`（M3 设计系统规范）、`ARC-012`（Mono）、`ARC-014`（赛博主题档） |
| 建议落盘路径 | 原地修订 `docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md` |

---

## 0. 对话溯源与版本裁决

用户目标（全程未变）：**为 Abyss-Tools 增加一套赛博朋克 2077 风格主题，做成三张参考图里那个样子**。全程六轮澄清/交付，演进如下：

| 轮次 | 交付 | 裁决 |
|---|---|---|
| 1 | 三张图 → `图片结构化描述.json`（UTF-8 JSON，OCR 带 lang/confidence） | 视觉事实源，保留 |
| 2 | v1 规格：误判为「系统壳层主题」（状态栏覆盖层 / 锁屏 / 桌面组件银河 / Shizuku 联动） | **作废**（用户澄清「不是更改手机系统，是更改应用内」） |
| 3 | v2 应用内版：仍有两处串扰（强制 `dynamicColor=false`、覆盖玻璃参数） | **作废**（用户澄清「独立的一套主题，不要影响之前液态玻璃等其他主题或设计选项」） |
| 4 | v3 独立隔离版：旁路皮肤通道 `LocalHudTheme` | **有效**，且仓库已自行收口落库为 `N-UI-008` |
| 5 | 克隆 `a8a6f10`，定位「没有全局覆盖」真实根因，产出 M5 补丁（12 文件 +720/−69）+ 第 22 步门禁 | **有效**，本文件核心增补 |
| 6 | 智谱清言 AgentMore《赛博朋克 2077 / Netrunner HUD 主题 · 完整设计 Spec》→ 参数取舍与提示词改写 | 视觉参数吸收，技术前提重写 |

**关键事实校准（此前各版留白，现由克隆仓库坐实）：**

- `N-UI-002` 已被「M3 风格全量界面优化」占用 → 本规格编号 **`N-UI-008`**，`SPEC-INDEX.md` 第 153 行已登记，规格总数 **328 份**；
- 独立 pref → `theme_hud_enabled` / `theme_hud_motion`，独立文件 **`abyss_hud_theme`**（与 `abyss_settings` 物理隔离）；
- 落库路径 → `docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md`；
- 门禁 → 由 21 步升为 **22 步**（新增 `hud_global_coverage_lint.py`）；
- 文案依赖 → `UI-001` 文案预算门禁（仓库无 `N-UI-001` 文案精简规格，`N-UI-001` 是单色全量适配）；
- 仓库**已实现** `theme/hud/` 全套、`HudM3.kt` 十组件归口（68 处调用点 / 43 文件）、`HudStateViews.kt`、引导页换肤、`HudMono` 三档字阶、`HudThemeIsolationTest` / `HudM3SnapshotTest` / `HudThemeTest`，M0→M2 全量完成，**仅 M3 主题包暂缓**。

⚠ **落库红线**：`tools/spec_lint.py` 会做「同编号两个文件 → 重复登记」检测，且孤儿检测要求每个 .md 在 SPEC-INDEX 有登记。因此**禁止**把本文件另存为 `N-UI-008-*.md` 放进 `docs/abyss-specs/`，只能原地修订既有文件。

---

## 1. 决策摘要

**这是与既有皮肤并列的第 N+1 套独立皮肤，不是对任何现有皮肤的改造，更不是系统壳层换肤。** 之前「做出来不理想」有两个阶段性的根因：

- **设计层**（前四轮）：只做局部换色、把主题做成覆盖现有设计系统，一动色板就把液态玻璃 / 动态取色 / 图标 / 指示器全带偏 → 等价「加一套主题，坏三套配置」；
- **实现层**（第五轮克隆后发现，即用户所说「没有全局覆盖」）：`N-UI-008` 的令牌、包装件、装配链都齐了，但**通用组件与三个独立 composition 的底色位/装饰层没有接 HUD 旁路分支**——底栏、终端、设置卡已是 2077 观感，一进二级页、卡片、章节头、状态视图就退回 M3 默认圆角与 `surfaceContainerLow`，风格断裂。

本规格的核心不是「怎么画得红黑」，而是**怎么让整套应用内界面都呈现红黑 HUD、且别人的东西一点不变**：

| 原则 | 实现 |
|---|---|
| 不覆盖 | `LocalHudTheme` 旁路 `CompositionLocal`，与 `LocalColorScheme` / `LocalAbyssGlassPalette` / `Typography` / `Shapes` / `LocalMonoTheme` / `LocalCyberpunkTheme` 并存；禁止对既有 Local 做 `provides` 覆盖 |
| 不联动 | 独立开关 + 融合动效（四档随机池，§19），与「图标五选一 / 指示器 / 玻璃 / 动态取色 / 单色 / 赛博」并列，不互斥、不重置、不读写对方值 |
| 不写共享存储 | 独立 pref 文件 `abyss_hud_theme`；不参与 `ThemeFlags` 互斥矩阵 |
| 不污染命名空间 | 全部令牌 `hud.*` 前缀，`HudShapes` 独立令牌表，不注册进 M3 |
| 不删玻璃 | 玻璃**开关**保持用户原值；HUD 只在自身作用域内提供「玻璃长什么样」的外观变体 `HudGlassSpec` |
| **全覆盖**（M5 增补） | 9 处消费锚点 + 4 个独立 composition 装配点，全部接同一裁决顺序；由第 22 步门禁钉死防回潮 |

**一句话判据**：开启/关闭深渊 HUD，除 HUD 自身渲染层外，所有既有设置项的值、既有组件树、既有单测与门禁结果逐字节一致；且开启时**应用内没有任何一处默认色残留**。

---

## 2. 背景与问题定义

### 2.1 视觉事实源

三张参考帧（快手「糖果城主题」展示视频帧，完整 OCR 与置信度见 `图片结构化描述.json`），**只取视觉语言，不取页面归属**：

| 图 | 参考页 | 可迁移的视觉要素 |
|---|---|---|
| 1 | 全屏音乐播放器 | 顶部红 HUD 条、圆形/切角封面框、等宽小字混排、青色进度条、六边形控制盘（中心读数 `14`）、`I Really Want To Stay At Your House` 歌名滚动 |
| 2 | 极简锁屏/桌面 | 大面积纯黑留白、红色迷你卡、圆形图标行、分页点、红色手势条 → 应用内**稀疏页/空态** |
| 3 | 主题主控制面板 | `CALL / FLATLINED` 来电卡、左右双栏信息模块（`11°C` 读数 / 状态条目 / 快捷按钮）、三枚青色描边模式按钮、`A Pocket of Moss and Magic` 媒体行 → **仪表盘总览卡 + 设置分区** |

### 2.2 五条设计层根因

1. 只做局部换色 → 风格断裂，不像一整套主题；
2. 做成覆盖而非旁路 → 既有皮肤被破坏（本仓库 `FEAT-046` 走的是**整档替换 colorScheme** 路线，与本规格**旁路**路线并行、互不否定）；
3. 只抄颜色没抄信息密度 → 灵魂是「红色栅格 + 切角边框 + 警示三角 + 等宽小字 + 六边形控件 + 电路走线」，不是红黑渐变加霓虹字；
4. 装饰小字撑爆文案预算 → 装饰串必须走绘制层，零 `strings.xml`；
5. 动效性能失控 → 扫描线/噪点每帧重绘，144Hz 掉帧；无限闪烁对动效敏感用户不可用。

### 2.3 「没有全局覆盖」的实现层根因（M5 克隆定位，逐处核对）

| 类别 | 缺位点 | 后果 |
|---|---|---|
| 通用组件 | `AbyssCard.kt` 只有 mono / cyber 两档分支 | 全 App 卡片仍是 M3 圆角 + `surfaceContainerLow` |
| 通用组件 | `Components.kt` 的 `SectionHeader` / `hudHeaderDivider` / `warnStatic` / `maxStatic` / `InfoRow` / `ListRowCard` 只有赛博档分支 | 章节头、页头分隔线、语义色对、信息行竖条、行卡底座全部默认态 |
| 玻璃 | `Glass.kt` M3 卡面档只有赛博档实色块分支 | 无活源时 HUD 档落回标准 M3 卡面 |
| 底色位 | `AbyssRoot` 二级/三级详情页不透明底色位只给赛博档换装 | 一层 `colorScheme.background` 把根 Box 的 HUD 栅格**整层盖住** |
| 底色位 | `PagingShellRoot` 背景宿主、`MpkgOpenActivity` 识别态 | 独立 composition 内无 HUD 底色 |
| 装饰层 | `PagingShellRoot` / `ComposeTabFragment` / `MpkgOpenActivity` | 三个独立 composition 有 `HudTheme` wrapper，但页顶 `HudOverlay` 缺位 |

四装配点（`MainActivity` / `MpkgOpenActivity` / `ComposeTabFragment` / `PagingShellRoot`）的 `HudTheme` wrapper 接线本身是齐的——**问题不在装配链，在消费面与底色位**。

### 2.3b M5.1 页面级适配修复（用户实测反馈）

M5 九处锚点改造后，一级 / 二级 / 三级页面仍出现「底栏红黑、页面蓝黑」的断裂：页面里大量 `Surface` / `Scaffold` / `ListItem` 直接消费 `MaterialTheme.colorScheme`，未逐个接入 HUD 分支。M5.1 的修复：

- `HudTheme` 在 HUD 作用域内以 `hudColorScheme()` 派生一层**新的** `MaterialTheme`，让全部 M3 组件自动获得红黑战术色；
- 四装配点统一移到 `AbyssTheme` 内侧，读取 mono / cyber 档位；`enabled && !mono && !cyber` 才派生，mono / cyber 档优先不变；
- 派生实例不回写 AbyssTheme 原色板、不写任何既有 pref；关闭态 `LocalHudTheme = null` 且不包 `MaterialTheme`，默认路径逐字不变；
- `HudThemeIsolationTest` 同步改为「关闭态零漂移 + mono 档不接管 + HUD 作用域派生色板」三断言。

### 2.4 边界声明

- 仅应用内；不改状态栏、不接 Shizuku 状态栏覆盖层、不碰「信号显示伪装」；
- 不改桌面组件 / 动态壁纸 / 锁屏 / 第三方 Launcher；**不做 Glance / KWGT 小组件**；
- 不新增 `:feature:*` 模块、不动 `ServiceRegistry` 之外的 DI 结构；不新增 3 页 Pager、不改 `AbyssBackStack` 路由；
- 不改 `AppInfo.kt` 版本号语义与发布流水线；不发新版 APK；
- **不修改任何既有设计选项的默认值、存储值、开关状态与渲染参数**（`ThemeFlags` 互斥矩阵零改动）；
- `Theme.kt`（`AbyssTheme`）本体**零 diff**。

---

## 3. 架构设计：旁路皮肤通道 + 全局覆盖层

```
┌─ :app / ServiceRegistry ─────────────────────────────────────────┐
│  hudTheme: HudThemeController（独立实例）                          │
│    prefs 文件：abyss_hud_theme（不与 abyss_settings 共存）          │
│    hudEnabled ← theme_hud_enabled（默认 false）                   │
│    hudMotion  ← theme_hud_motion（FULL/REDUCED/STATIC/HIGH）      │
│  ⚠ 不持有、不读写任何既有 Theme/Appearance/Glass 配置               │
└──────────────┬──────────────────────────────────────────────────┘
               │ 四 AbyssTheme 宿主各外包一层 HudTheme { }（一行）
┌──────────────▼──────────────────────────────────────────────────┐
│ :core:designsystem / theme/hud/  【独立目录】                     │
│  HudThemeContract.kt  契约 + LocalHudTheme + HudMotion 四档        │
│                       + resolveHudMotion 纯函数                    │
│  HudTokens.kt         冻结色板 11 token + HudMono 等宽三档          │
│  HudShapes.kt         切角三档 + hexagonVertices 纯函数             │
│  HudGlass.kt          HudGlassSpec + HudGlassBottomBar             │
│  HudBackground.kt     hudBackdrop() + HudOverlay() + hudMonoStyle()│
│  HudDecoration.kt     8 个装饰串冻结表                              │
│  HudTheme.kt          wrapper（仅 Provide 新 Local）                │
│  HudThemeResolver.kt  只读解析（hud 令牌 or 原令牌）                 │
│  HudM3.kt             M3 十组件 HUD 归口包装                        │
│  HudStateViews.kt     三态切角卡                                    │
│  HudChrome.kt  ★M5    辉光 / 粗横带 / 侧竖轨 / 四角角标 / 六边形雷达 │
└──────────────┬──────────────────────────────────────────────────┘
               │ 只读消费，与现有 Local 并存
   LocalColorScheme / LocalAbyssGlassPalette / Typography / Shapes ← 原样不动
   LocalHudTheme                                                    ← 新增，可选
               │
   ┌───────────┴─────────────── 全局覆盖矩阵（§5）──────────────┐
   AbyssCard / Components.kt ×6 / Glass.kt / AbyssRoot ×2 /
   PagingShellRoot / ComposeTabFragment / MpkgOpenActivity /
   AbyssGlassBottomBar / TerminalScreen / feature:** (43 文件)
```

### 3.1 `HudThemeContract` 硬约束（隔离性技术保证）

1. `LocalHudTheme = compositionLocalOf<HudThemeContract?> { null }` 是**新增的**旁路 Local；**禁止**对现有 Local 做 `provides` 覆盖或对全局单例赋值（`HudThemeIsolationTest` 断言 wrapper 内外 `MaterialTheme.colorScheme` 同实例）。
2. `HudTheme { }` wrapper 只在本子树内提供 `LocalHudTheme`；消费方经 `HudThemeResolver` 只读决定「读 HUD 令牌还是原令牌」，**不回写**。
3. `enabled=false` → Local 提供 `null`，wrapper 为空实现；默认路径代码与落地前逐字节相同（AC-1）。
4. M3 十五级字阶、形状阶梯、`ColorScheme` 语义角色与十组件契约全部保留，组件树结构零改动。
5. **渲染共存裁决**：mono / cyberpunk 档为整档替换，其早退分支在前；两档开启时由其接管渲染，深渊 HUD **仅在默认 M3 玻璃档上生效**。该裁决只影响渲染优先级，任何档位值本身零读写。
6. 既有 `designsystem` 文件允许加 HUD 旁路分支，但**不改签名与既有实现**；`AbyssTheme(Theme.kt)` 零 diff。

### 3.2 玻璃：开关不变，外观可选（AC-11）

| 概念 | 归属 | HUD 是否触碰 |
|---|---|---|
| 「是否启用液态玻璃 / 采样源是否在位」**开关及参数** | 既有设计选项（`effectiveBackdrop` / GlassProfile / 精调三参） | ❌ 不读、不写、不覆盖 |
| 「启用玻璃时，玻璃长什么样」**外观变体** | `HudGlassSpec`（HUD 自有） | ✅ 仅在 HUD 作用域内被选用 |

`HudGlassSpec` 冻结参数（`toBarStyle()` 以 `resolveBarGlassStyle()` 基线做**乘性 copy 派生**，基线实例零改动）：底色 `hud.surface` @82%；blur ×0.6（→8.4dp）；lens ×0.4（→1dp / 4.8dp，仍复用 vendor/backdrop 真实折射）；描边 `hud.red`@55% 1dp 切角（HIGH_CONTRAST 2dp）；叠加 6% 红栅格 + 4% 扫描线静态纹理。

**动态取色隔离（v2 错误的最终修正）**：不把 `dynamicColor` 强制写成 `false`。`HudTokens` **自身不消费** Material You 取色结果，HUD 作用域内固定色板；开关保持用户原值（四装配点照常传给 `AbyssTheme`，`effectiveDynamic = dynamicColor && !mono && !cyberpunk` 裁决零改动）。关闭 HUD 后动态取色立即按原值生效，无需恢复逻辑。

### 3.3 装饰文案治理（UI-001 预算对齐）

| 类别 | 存放 | 进 `strings.xml` | 参与朗读 |
|---|---|---|---|
| 语义文案（设置卡「深渊 HUD」「全量动效」等） | Kotlin 硬编码（仓内外观卡同款） | ❌ | ✅ |
| HUD 装饰 8 串 | `HudDecor` 冻结表 → Canvas/Compose 绘制 | ❌ | ❌ |
| 用户数据（温度 / 时间 / 真实任务名 / 媒体标题） | 正常数据绑定 | — | ✅ |

冻结装饰串：`//SYS.ABYSS_HUD_V1`、`ZONE ACTIVE`、`LINK`、`NODE-07`、`HANDSHAKE`、`NO TELEMETRY`、`BUFFER EMPTY`、`84 40`。装饰层统一 `clearAndSetSemantics { }`、无 `contentDescription`、无 `pointerInput`（穿透点击）。三源同值纪律：`HudDecoration.kt` / `tools/hud_decoration_lint.py` 的 `FROZEN_MARKERS` / `HudThemeTest.kt` 快照。

### 3.4 主题资产包（M3 暂缓，最终维持）

复用 `:core:update` 的 `abyss-patch-v1`、`N-SEC-001` detached 签名与 fail-closed 回滚；写入 App 自身独立主题资源目录。**最终裁决：维持暂缓**（先内置全部资源，不发热补丁）；`HudThemeController` 键位已预留版本语义空间。

---

## 4. 设计令牌规范（独立命名空间）

### 4.1 冻结色板（`HudTokens`，仅 HUD 作用域内生效）

| Token | 值 | 用途 | 实测对比度 on Bg |
|---|---|---|---|
| `hud.bg` | `#0A0A0F` | 应用内全屏底 | — |
| `hud.surface` | `#14070B` | 卡片/玻璃底 | — |
| `hud.red` | `#FF0A3C`（§16 红艳） | 主强调、描边、警示 | 5.04:1（图形档） |
| `hud.redDim` | `#E01238`（§16 红艳） | 次级红（**仅装饰，禁承载信息**） | 4.06:1（仍处装饰档 <4.5:1） |
| `hud.cyan` | `#00E5FF` | 进度条、选中态、数据读数 | 12.84:1 |
| `hud.amber` | `#FF8A00` | 警示三角 | 8.36:1 |
| `hud.text` | `#F2E9EA` | 正文（暖近白） | 16.57:1 |
| `hud.textDim` | `#9A8589` | 次要信息 | 5.73:1 |
| `hud.gridLine` | `hud.red @ 6%` | 背景栅格 | — |
| `hud.scanLine` | `hud.red @ 4%` | 扫描线 | — |
| `hud.stroke` | `hud.red @ 95%`（§16 红艳） | 切角描边 | — |

**语义规则**：红色 = 结构（边框/标题/图标），青色 = 状态/进度/选中态/读数，琥珀 = 告警；**青色面积 <15%**，否则画面会脏。`hud.red` 仅用于描边/图标/强调，**禁止作为正文文字色叠在红底上**；正文一律 `hud.text` on `hud.bg`；信息层 ≥4.5:1、图形层 ≥3:1；`hud.redDim` 仅装饰。对比度矩阵由 `HudThemeTest` 钉死，改色须同批改快照与门禁。

### 4.2 形状（独立令牌表，不注册进 M3）

- `HudShapes`：`CutSmall = 6dp` / `CutMedium = 12dp` / `CutLarge = 20dp` + 三档 `CutCornerShape` 工厂；`hexagonVertices(center, radius, startAngleDeg)` 为纯函数顶点（绘制层喂 `Path`）。
- **分工规则（关键取舍）**：切角给「仪表 / 控制 / 卡片 / 底栏 / 状态视图」，M3 圆角保留给「输入 / 表单 / 弹窗」（`ModalBottomSheet` / `SegmentedButton` / `TimePicker` / `SearchBar`）。混用是刻意的，不是没做完。
- 既有 M3 形状阶梯**一个值都不改**。
- 面板语汇：左上/右下 45° 切 12dp、1dp `hud.stroke` 描边、内侧 1px 青色暗线、左上角 `0x01` 类编号、`//` 注释小字、全屏 4 边 1dp 走线 + 端点圆点（电路感）。

### 4.3 字阶

- 现有十五级字阶**不动**；不新增字体资产（规避 OFL 授权与 APK 体积）。
- 既有 `Rajdhani` 三字重拉丁子集属赛博档，**不被 HUD 档联动**；HUD 装饰用 `hudMonoStyle()` 以 M3 `labelSmall` 为基座组装等宽三档：`micro 9sp` / `label 11sp` / `readout 14sp`（`FontFamily.Monospace`），不注册进 `Typography`。
- 英文标签大写；中文回落系统字体；同一行不混排（装饰走 Canvas，语义走正常文本）。

### 4.4 动效（四档随机池 → 融合档，独立 pref `theme_hud_motion`）

> §19（2026-12-14）：四档用户面选择器收敛为唯一「融合动效」；四档成为随机池 `HudMotionFusion.pool`，由 App 壳在界面导航时以 1/3 概率随机换档（结果经 `theme_hud_fusion_motion` 持久化）；下表四档投影矩阵零改动。

| 档位 | 扫描线 | 警示闪 | 折射 | 重绘 |
|---|---|---|---|---|
| `FULL` | 2000ms 线性单条扫掠带 | 3 次 × 900ms 后停 | 开 | ≤1 invalidation/帧 |
| `REDUCED_MOTION` | 静态纹理 | 关 | 开 | 同上 |
| `STATIC` | 关 | 关 | 关 | **0 持续重绘** |
| `HIGH_CONTRAST` | 关 | 关 | 关 | 0；描边加粗至 2dp，栅格关 |

系统「减少动态效果」开启时 `FULL` 自动落 `REDUCED_MOTION`（`rememberReducedMotion()` 只读探测，fail-open）。解析矩阵为 `resolveHudMotion` 纯函数（单测钉死）。**禁止**正文区域 `infiniteRepeatable` alpha 动画；噪点用静态矢量纹理，不逐帧随机。未知持久化值 `HudMotion.parse` fail-closed 回落 `FULL`。

### 4.5 样貌升级 chrome（★M5 新增 `HudChrome.kt`）

全部为**静态几何绘制**，零持续 invalidation、无 `pointerInput`：

| 常量 / 件 | 值 | 用途 |
|---|---|---|
| `GlowEndFraction` | 0.42 | 顶部红→黑纵向辉光终点高度占比 |
| `GlowTopAlpha` | 0.28 | 辉光顶 alpha |
| `BandHeight` | 3dp | 页顶/章节头/页头粗横带 |
| `BandAlpha` | 0.55 | 粗横带 alpha |
| `SideRailWidth` | 2dp | 左右侧竖轨 / 信息行行首竖条 |
| `CornerArm` | 10dp | 四角 L 角标臂长 |
| `HexRadius` | 14dp | 六边形雷达外接圆半径 |
| `StrokeWidth` / `StrokeThick` | 1dp / 2dp | 常规 / HIGH_CONTRAST 描边 |
| `hudPanelChrome(shape, thick)` | — | 切角描边 + 四角角标（`drawWithContent`） |
| `drawHudGlobalChrome(profile)` | — | 全屏辉光 + 粗横带 + 侧竖轨 + 角标 |
| `HudHexRadar()` | — | 六边形雷达盘（复用 `hexagonVertices`，青色内环 + 指针） |

布局语汇取样（**只用于主题化现有卡片/章节头/状态视图/仪表盘数据卡，不新建页面**）：32dp 状态条、44dp 事件条、左右双列 48% + 2dp 红中缝、64dp 六边形按钮、72dp 读数旋钮（中心 `14`）、128dp 切角封面 + 青色 4dp 进度条 + 双行歌词、60dp/s 跑马灯。

---

## 5. 全局覆盖矩阵（★ 本对话核心技术裁决）

**统一分支范式**（既有档优先，HUD 只在默认档旁路生效）：

```kotlin
// 组件层
if (mono) { ... } else if (cyber) { ... } else if (LocalHudTheme.current != null) { ...HUD... }
// 底色位
when {
    transparencyLive -> 透传态
    LocalCyberpunkTheme.current -> Modifier.nightCityBackdrop()
    LocalHudTheme.current != null -> Modifier.hudBackdrop()
    else -> Modifier.background(MaterialTheme.colorScheme.background)
}
```

### 5.1 九处消费锚点（第 22 步门禁 `[C1]` 逐个钉死）

| # | 文件 | 增补内容 |
|---|---|---|
| 1 | `AbyssCard.kt` | 非 mono/非 cyber 且 HUD 生效 → `HudShapes.cutMediumShape()` + `HudTokens.Surface` + `hudPanelChrome`，`contentPadding` 不变 |
| 2 | `Components.kt` | `SectionHeader` 微码前缀 + 3dp 粗横带；`hudHeaderDivider` 页头底缘粗横带；`warnStatic` → `hud.amber`、`maxStatic` → `hud.cyan`；`InfoRow` 行首红竖条；`ListRowCard` 切角色块底座 + `hudPanelChrome` |
| 3 | `Glass.kt` | M3 卡面档（无活源）增 HUD 切角深红卡面分支；**不触碰 `canSampleLive` 判定**——有活源仍走原玻璃管线（AC-11） |
| 4 | `HudBackground.kt` | `drawBehind` 内 `drawHudGlobalChrome(profile)`；`HudOverlay` 右簇增 `HudHexRadar()`；条底分隔线升为 3dp 粗横带 |
| 5 | `HudChrome.kt` | 新增 chrome 单件（§4.5） |
| 6 | `AbyssRoot.kt` | 详情页不透明底色位 `when{}` 增 `LocalHudTheme.current != null -> Modifier.hudBackdrop()`；既有 `HudOverlay()` 保留 |
| 7 | `PagingShellRoot.kt` | 背景宿主底色位增 `m.hudBackdrop()`；内容之上挂 `HudOverlay()` |
| 8 | `ComposeTabFragment.kt` | tab 宿主内容层挂 `HudOverlay()` |
| 9 | `MpkgOpenActivity.kt` | 识别态底色位增 `LocalHudTheme.current != null -> m.hudBackdrop()`；`GateSurface` 外包 `Box` 挂 `HudOverlay()` |

### 5.2 四个装配点（第 22 步门禁 `[C2]`）

`MainActivity` / `MpkgOpenActivity` / `ComposeTabFragment` / `PagingShellRoot` 各外包一层 `HudTheme(enabled, motion) { }`；`MpkgOpenActivity` 带 `ready` 竞态门控。壳、tab 宿主、背景宿主、mpkg 打开页**同档**。

### 5.3 隔离红线（第 22 步门禁 `[C3]`）

- `Theme.kt` 不得出现 `LocalHudTheme provides`；
- `effectiveDynamic = dynamicColor && !mono && !cyberpunk` 裁决不得改写；
- `HudTheme.kt` 必须由 wrapper 单一通道 `LocalHudTheme provides contract` 下发，且 `enabled=false → null`（`[C4]`）；
- `HudBackground.kt` 装饰层语义清空锚点在位（`[C5]`）。

---

## 6. 应用内页面级规格（最终态）

| 页面 / 组件 | 主题化要求 | 状态 |
|---|---|---|
| 装配链 | 四宿主外包 `HudTheme`；壳与 tab / 背景宿主同档 | ✅ |
| 底栏 | 有活源取 `HudGlassSpec` 外观变体；无活源实底不激活玻璃；四 tab 结构不变；`hud.cyan` 指示器（FROSTED/CLEAR **选项值不改写**） | ✅ |
| 页面底色 / 顶条 | `hudBackdrop()` 单 `drawBehind`（近黑底 + 辉光 + 粗横带 + 栅格 + 侧轨 + 角标 + 扫掠带）；`HudOverlay()` 微码 / ZONE / 警示三角 / 雷达盘，不进无障碍树；**四个 composition 全覆盖** | ✅ M5 |
| 卡片 / 面板 | `AbyssCard` / `ListRowCard` / `Glass.kt` 卡面档切角色块 + 描边角标；M3 形状阶梯零改动 | ✅ M5 |
| 章节头 / 页头 / 信息行 | 微码前缀 + 粗横带 + 行首竖条 | ✅ M5 |
| 语义状态色 | `warnStatic` → `hud.amber`；`maxStatic` → `hud.cyan`；四通道表意（颜色/图标/形状/文案）不退化 | ✅ M5 |
| 终端 | **首发页**：`AnsiHudColorTable` 16 色 HUD 映射，仅 UI 取色层换表，`N-TERM-001` 状态机与单元格矩阵零改动 | ✅ |
| 设置 | 「外观」分区独立条目：开关 + 四档动效 + 内嵌预览卡；与「单色 / 赛博」并列，不互斥、不联动、不重置 | ✅ |
| M3 组件体系 | `HudM3.kt` 十组件归口包装（早退委托，null 路径逐参直传零漂移）；68 处调用点 / 43 文件；HUD 态仅注入 colors / border，形状全保 M3 | ✅ |
| 全局状态视图 | 加载/空/错误 → `HudStateViews.kt` 切角卡（feature 侧 16 处零改动）；免责声明 + 新手引导 `PermissionCard` 切角卡 + 30 处 resolver 取色 | ✅ |
| 其他 `:feature:*` | `HudThemeResolver` 统一继承；自绘图形按 `hud.*` 取色 | ✅ |

**偏差登记**：提案「光标改青色块」——仓库终端为滚动回看式控制台（无块状光标渲染），不做光标改动；后续若做行内 PTY 输入区再补。

---

## 7. 状态与降级（独立状态机）

```
【既有配置区】—— 完全不受以下状态机影响 ——
  单色 / 赛博（ThemeFlags 互斥矩阵零改动）/ 图标五选一 / 指示器 /
  玻璃开关与精调参数 / 动态取色开关 / M3 字阶与形状阶梯

【HUD 独立区】
  theme_hud_enabled = false ──(用户打开独立开关)──> true [FULL 默认]
        │
   ┌────┴──────────────────────────────────────────┐
   │ 四档动效独立切换（theme_hud_motion）             │
   │ 系统减少动态效果开启 → FULL 自动落 REDUCED_MOTION │
   │ （只读系统设置，不改系统、不改既有 pref）          │
   └───────────────────────────────────────────────┘
   主题包校验失败（M3 暂缓）──> 仅回滚 HUD 自身开关 + 提示
```

**隔离判据（AC-10）**：任一状态迁移后读取既有配置区全部 key，值必须与迁移前逐字节一致。全程不请求系统级权限、不弹 Shizuku 授权。开关默认 `false`，旧版本升级无需数据迁移。

---

## 8. 性能预算

- HUD 背景层单个 `Modifier.drawBehind` Canvas 承载全部背景层，**每屏只画一次**，不 per-item 绘制；线条 `drawLine` 直画（无 Path 重建）；
- `HudChrome` 全部静态几何：**不引入任何新动画状态**；`STATIC` / `HIGH_CONTRAST` 档结构性不组合 `infiniteTransition` → 0 持续 invalidation（AC-4）；
- `FULL` 档仅一条 2000ms 线性扫掠带（≤1 invalidation/帧，GPU ≤1.5ms/帧 @144Hz）；
- `HudOverlay` 警示闪为 `LaunchedEffect` 一次性 3 闪后停驻；六边形雷达盘 `Canvas` 静态绘制；
- 主题切换不重建 Activity，仅 `LocalHudTheme` 重组；冷启动额外耗时 ≤30ms；
- `enabled=false` 时 wrapper 为空实现，所有装饰/映射/分支 if 早退 —— **零额外绘制、零额外重组**；
- 主题包（若启用 M3）解压后 ≤200KB，全矢量，无位图专辑封面。

---

## 9. 工程门禁与验收判据

```bash
bash tools/local_gate.sh --jvm   # 22 步 Python 门禁（与 CI manifests 同源）
bash tools/local_gate.sh         # 全量：assembleDebug + assembleRelease + test + Python 门禁
```

第 21 步 `hud_decoration_lint.py`（装饰串零 strings.xml / 冻结表三源同值 / 语义清空锚点）；**第 22 步 `hud_global_coverage_lint.py`（M5 新增）**：`[C1]` 9 处消费锚点、`[C2]` 4 装配点、`[C3]` 隔离红线、`[C4]` 关闭态零漂移、`[C5]` 装饰层语义清空；带 `--self-test` 六夹具，自动纳入 `[7]` 门禁自测基线。`tools/local_gate.sh` 与 `.github/workflows/ci.yml` 步数标注同步到 22。

| 判据 | 内容 | 状态 |
|---|---|---|
| `AC-1` | 关闭态全量测试与落地前逐字节一致 | ✅ |
| `AC-2` | 开启态令牌快照一致，既有 `ColorScheme` / `dynamicColor` 无写入 | ✅ |
| `AC-3` | 8 个装饰串零 `strings.xml`，不参与文案预算 | ✅ |
| `AC-4` | `STATIC` 静置 5s invalidation = 0 | ✅ |
| `AC-5` | `HIGH_CONTRAST` 对比度红线 + 装饰层 semantics 树为空 | ✅ |
| `AC-6` | 主题包验签失败仅回滚 HUD 自身（M3 暂缓） | ⏳ |
| `AC-7` | 无系统级权限 / 未授权 Shizuku 时全页面正常渲染 | ✅ |
| `AC-8` | `N-TERM-001` 全量单测全绿，状态机与单元格矩阵零改动 | ✅ |
| `AC-9` | M3 十组件均有主题快照且无默认色残留 | ✅ |
| `AC-10` | **隔离核心**：既有配置三次快照逐字节一致，`LocalColorScheme` 未被覆盖 | ✅ |
| `AC-11` | 玻璃开关 false 不激活玻璃；true 仅换外观、不改既有实例 | ✅ |
| `AC-12` | `local_gate.sh` 与 `ci.yml` 结果一致 | ✅ |
| `AC-13` | release-notes 由发布链生成，版本号只改 `AppInfo.kt` | ✅ |
| **`AC-14`** | 第 22 步门禁绿：9 锚点 / 4 装配点 / 隔离红线 / 零漂移 / 语义清空五类断言 + `--self-test` 六夹具 | ✅ M5 |
| **`AC-15`** | 开启 HUD 后遍历 §5.1 九处消费面，**无 M3 默认色 / 圆角残留**；详情页不出现 `colorScheme.background` 盖住 HUD 栅格 | ✅ 静态锚点（golden 截图待真机） |
| **`AC-16`** | 四个独立 composition 均有 `hudBackdrop()` 与 `HudOverlay()` 同档装配 | ✅ M5 |
| **`AC-17`** | `HudChrome` 静态几何零持续 invalidation；`FULL` 档 GPU ≤1.5ms/帧 | ✅ 结构性保证（真机帧分析待补） |
| **`AC-18`** | 视觉验收：缩略图可辨「红+青+扫描线」三要素；青色面积 ≤15%；可点元素 ≥48dp；TalkBack 可读 | ⏳ 真机验收 |

**M6 可选增强（未实现，不得放宽 C1–C8）**：Glitch 标志性瞬间仅在**深渊 HUD 独立开关翻转**时播放，总 700ms：0–80ms RGB 分离 ±6px + 3 条切片 ±24dp；80–300ms 6–12 条水平切片错位 + 随机黑块；300–500ms 噪点 0.35 + 一帧黑闪；500–700ms 色相 350°→186° 插值 + 切片归位 + 单帧青残影。`REDUCED_MOTION` / `STATIC` / `HIGH_CONTRAST` **降级直切**；帧时间 <16ms。⚠ **不引入红/青/琥珀三套换色，不联动 `LocalCyberpunkAccent`，不做长按 Logo 切档**——那是赛博档既有子档，属 C2 禁区。低电量 <15% 转琥珀告警同理：仅限 HUD 作用域内只读 `BatteryManager`，不改既有档位。

---

## 10. 合规与风险

| 项 | 处理 |
|---|---|
| **IP / 版权** | 「受赛博朋克视觉语言启发的原创 HUD」—— 不内置游戏 Logo、角色形象、原声、原 UI 截图、专辑封面、角色名；参考帧中的 `David` / `FLATLINED` / 歌名仅作视觉密度参考，装饰串改通用战术术语 |
| **第三方主题署名** | 三张图为快手「糖果城主题」作者展示帧，仅作配色/栅格/控件密度参考，不复制图标与像素布局；本规格为来源说明存档 |
| **UGRL v1.0** | 主题资产随主壳分发，仍受「仅供个人学习与安全研究、禁止再分发与商业使用」约束；免责声明不因换肤改变 |
| **读数真实性** | `84 40` 等装饰读数明示为视觉装饰（Canvas 固定微码、不绑定数据），不与真实遥测混淆 |
| **配置迁移风险** | 独立 pref 文件 + key，不参与既有配置迁移/重置；旧版本升级默认 `false` |
| **与 FEAT-046 关系** | 夜之城（整档替换）与本规格（旁路）并行；渲染共存裁决见 §3.1；代码互不引用（SkinGuard 双向成立） |
| **口径差登记** | README 正文写 v0.10.0 / code 46，Releases 栏 v0.10.24 Latest，实际基线 `AppInfo.kt` 为 v0.12.40 / code 209；本规格以克隆基线为准，不推定版本号 |
| **门禁漂移风险** | 新增第 22 步与 9 处锚点必须同批进 `tools/landmarks.txt`，防「合并静默回退」（N-ENG-011 同款事故守卫） |

---

## 11. 交付拆解与已验证基线

| 切片 | 内容 | 状态 |
|---|---|---|
| **M0 契约** | `theme/hud/` 八文件 + 单测（令牌快照 / 动效矩阵 / 隔离断言） | ✅ 仓库已实现 |
| **M1 首发** | `hudBackdrop` / `HudOverlay` / `HudGlassSpec` / 底栏外观变体 / 终端 ANSI 映射 / 四装配点 | ✅ 仓库已实现 |
| **M2 切片一** | 设置独立条目（开关 + 四档动效 + 内嵌预览） | ✅ 仓库已实现 |
| **M2 全量** | M3 十组件 68 处归口 / 状态视图切角卡 / 引导页 / `HudMono` 三档 / `AC-9` 快照 | ✅ 仓库已实现 |
| **M5 全局覆盖 + 样貌升级** | §5 九处锚点 + 四装配点同档 + `HudChrome.kt` + 第 22 步门禁 + `local_gate.sh`/`ci.yml` 21→22 同步 | ✅ **本对话补丁已交付**（`Abyss_HUD_全局覆盖与样貌升级.patch`，65KB / 12 文件 / +720−69） |
| **M6 可选** | 700ms Glitch 标志性瞬间（四档降级直切） | ⏳ 未实现 |
| **M3 主题包** | `theme-pack` 经 `abyss-patch-v1` 下发 / 验签 / 回滚 | ⏳ **维持暂缓** |

**已验证基线**：干净 worktree（`a8a6f10`）上 `git apply --check` 与 `git apply` 均通过；`bash tools/local_gate.sh --jvm` **22 步全绿**（含夜之城门禁第 19 步、188 个地标、28 个门禁自测、第 21/22 步 HUD 门禁）；改动文件括号平衡与 import 覆盖静态核对通过。

**诚实说明（未验证项）**：本环境为 JDK 11 且无 Android SDK，**未运行** `assembleDebug` / `assembleRelease` / `test` 的 Kotlin 编译与 JVM 单测；最终以 GitHub Actions CI 为唯一事实源。`AC-15` / `AC-17` / `AC-18` 的 golden 截图、真机帧分析与 TalkBack/热区实测待补。

---

## 12. 与参考 Spec 的最终参数取舍

智谱清言《赛博朋克 2077 / Netrunner HUD 主题 · 完整设计 Spec》12 节的**视觉定位 / 栅格语汇 / 组件清单 / Glitch 时间轴 / 验收清单**全部吸收；**技术实现前提按本仓库隔离架构重写**：

| 项 | 参考 Spec | 本规格落地 | 理由 |
|---|---|---|---|
| 前提 | `Build an Android app...` 单 Activity + 7 个全新 Kotlin 文件 | 在 `a8a6f10` 基线上做旁路 `LocalHudTheme` 增量改造 | 已有 30+ 模块成熟仓库 |
| 主题注入 | `CompositionLocal` 注入 `HudColors`，换肤即换 provide | 旁路 `LocalHudTheme`，不覆盖任何既有 Local | C3 隔离硬约束 |
| 换肤 | 长按 NC Logo 切红/青/琥珀三套 | 独立开关；M6 Glitch 仅作翻转转场，不引入三套换色 | 与 `ThemeFlags` / `LocalCyberpunkAccent` 冲突 |
| Pager | 3 页 HorizontalPager（HUD / 音乐 / 状态） | 不新增页面，保留四 tab + `AbyssBackStack` | C1 / 路由纪律 |
| 小组件 | Glance / KWGT 2×4 | **删除** | 仅应用内 |
| 主背景 | `#05070A` | `#0A0A0F` | `HudTokens` 已冻结，门禁快照锁定 |
| 主红 | `#E5273A` | `#FF0A3C`（§16 红艳） | 同上，5.04:1 |
| 琥珀 | `#FFB000` | `#FF8A00` | 同上，8.36:1 |
| 网格线 | 红 @35% | 红 @6% | @35% 盖住内容，与玻璃层叠加过脏 |
| 扫描线 | `#000`@28%，每帧下移 1px | 红 @4% 静态纹理 + FULL 档 2000ms 单条扫掠 | `STATIC` 严格 0 invalidation，144Hz 不掉帧 |
| 噪点 | 随机 8×8 tile 每 2 帧换 | 静态矢量纹理 | 禁逐帧随机 |
| 字体 | Orbitron / Share Tech Mono / Noto Sans SC 三份资产 | 既有 `Rajdhani` + `FontFamily.Monospace` 三档 | 不新增字体资产，规避授权与体积 |
| 禁忌「圆角 8dp+」 | 全档禁止 | 切角/圆角分工（§4.2） | M3 组件契约必须保留 |
| 低电量琥珀 | 全局转琥珀告警 | 仅 HUD 作用域内，只读 BatteryManager | 不改既有档位 |

---

## 附录 A 落库文件清单（最终态）

```
docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md   # 原地修订为本文（唯一有效）
docs/abyss-specs/SPEC-INDEX.md                          # 第 153 行同步 M5 状态；计数仍 328

core/designsystem/.../theme/hud/
  HudThemeContract.kt  HudTokens.kt  HudShapes.kt  HudGlass.kt
  HudBackground.kt     HudDecoration.kt  HudTheme.kt  HudThemeResolver.kt
  HudM3.kt             HudStateViews.kt
  HudChrome.kt  ★M5（辉光/粗横带/侧轨/四角角标/六边形雷达）
core/designsystem/.../component/
  AbyssCard.kt ★M5    Components.kt ★M5（六处）
core/designsystem/.../glass/Glass.kt ★M5
core/designsystem/.../glass/AbyssGlassBottomBar.kt      # HUD 早退委托分支
core/designsystem/src/test/.../theme/hud/
  HudThemeTest.kt  HudThemeIsolationTest.kt  HudM3SnapshotTest.kt

feature/terminal/.../AnsiHudColorTable.kt (+Test) / TerminalScreen.kt
feature/settings/.../HudThemeSection.kt / SettingsScreen.kt
feature/onboarding/.../OnboardingScreen.kt
feature/**（43 文件）  # 十组件 68 处调用点路由 HudM3 归口

app/.../MainActivity.kt          # 根 Composable 一行外包
app/.../MpkgOpenActivity.kt  ★M5 # ready 门控 + 底色位 + HudOverlay
app/.../ui/AbyssRoot.kt      ★M5 # 根底色位 + 详情页底色位 + HudOverlay
app/.../ui/paging/PagingShellRoot.kt    ★M5 # 底色位 + HudOverlay + wrapper
app/.../ui/paging/ComposeTabFragment.kt ★M5 # HudOverlay + wrapper

tools/hud_decoration_lint.py            # 第 21 步
tools/hud_global_coverage_lint.py  ★M5  # 第 22 步（--self-test 六夹具）
tools/local_gate.sh                ★M5  # 21 → 22 步
tools/landmarks.txt                     # 新增地标（M5 锚点防回潮）
.github/workflows/ci.yml           ★M5  # manifests 注释对齐 22 步
docs/release-notes/v<版本>.md           # 一行一条，命中 N-ENG-010
```

> ★M5 = 本对话补丁新增/修改；`Theme.kt`（`AbyssTheme`）**零 diff**。

## 附录 B 未决项最终裁决

| # | 问题 | 裁决 |
|---|---|---|
| 1 | 独立开关默认？ | **默认 `false`**，旧版本升级无需迁移 |
| 2 | 主题预览？ | **设置条目内嵌小预览卡**，不新增页面、不读写其它选项 |
| 3 | 第三方主题包？ | **M3 整批暂缓**（通道白名单沿用 `ChannelPolicy` 前置结论） |
| 4 | 保留日文装饰行？ | **不保留**（等宽英文战术术语，规避字体资产与版权） |
| 5 | 切角/圆角分工？ | **接受**（「像 2077」与「M3 组件不变形」关键取舍） |
| 6 | 玻璃「开关不变、只换外观」？ | **接受且不放宽**（液态玻璃选项零影响核心约束） |
| 7 | M6 Glitch 是否实现？ | **列为可选增强**；实现时不得引入三套换色、不得联动 `LocalCyberpunkAccent`、四档降级直切 |
| 8 | 是否新增规格编号？ | **否**——沿用 `N-UI-008` 原地修订，避免 `spec_lint` 重复登记与孤儿检测失败 |

## 附录 C 落库动作顺序

1. `git apply Abyss_HUD_全局覆盖与样貌升级.patch`（基线 `a8a6f10`）；
2. 原地修订 `docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md` 为本文内容（**不新增 .md**）；
3. 同步 `SPEC-INDEX.md` 第 153 行状态描述（**规格总数仍 328**）；
4. `tools/landmarks.txt` 补 M5 锚点地标；
5. `bash tools/local_gate.sh --jvm`（22 步）→ 提 PR → **以 GitHub Actions CI 绿为唯一合并判决**；
6. 真机补 `AC-15` / `AC-17` / `AC-18` 后，再评估 M6 Glitch。

---

## 13. 合并批次增补（2026-12-13）· 赛博朋克2077 = 深渊HUD主线

**用户指令**：「合并赛博朋克2077和深渊HUD为赛博朋克2077，以深渊HUD为主，
将强调色切换改为随机界面随机触发」。

### 13.1 合并裁决（两卡合一 · HUD 渲染主线）

- **唯一主题卡**：设置页「外观」分区的「赛博朋克2077」卡即合并后唯一主题
  入口 —— 原「深渊 HUD」独立卡（`HudThemeCard`）随卡删除，其动效四档与
  内嵌预览随卡并入「赛博朋克2077」卡；
- **开关与互斥**：`theme_cyberpunk` 键承载合并后开关（ThemeFlags 与 mono
  「后开者胜」互斥裁决零改动）；存量 `theme_hud_enabled` 键不再读取
  （迁移语义「不猜旧值」，与 `theme_cyberpunk_skin` 先例同构）；
  `HudThemeController` 收敛为动效四档存储（`theme_hud_motion`，独立
  pref 文件 `abyss_hud_theme` 物理隔离不变，AC-10 延续）；
- **装配链**：四装配点（MainActivity / MpkgOpenActivity / ComposeTabFragment /
  PagingShellRoot）的 `HudTheme(enabled = settings.cyberpunkTheme, motion =
  hudTheme.hudMotion)`；wrapper 档位裁决改 `hudActive = enabled && !mono`
  （赛博档即本主题，mono 早退优先；原 cyber 早退分支删除）；
- **渲染主线 = 本规格旁路通道**：原 FEAT-046 夜之城整档替换路线（整档
  colorScheme 分发 / 赛博拉丁字体排版 / 全局切角形状阶梯 / 编号 dock /
  胶片条 / 红黑渐变底 / glitch 换档宿主 / CyberpunkGlass 色板）整体退役
  删除 —— 退役守卫见 13.4，退役清单见 FEAT-046 §15。

### 13.2 强调色线族换装（hudColorScheme(accent)）

- **骨架冻结共享**：近黑底 / 面板阶梯 / 暖白正文 / error 恒红 —— 三档
  强调色（义眼红 / 霓虹青 / 荧光黄）共用；
- **线族随强调色换装**：`HudAccentLineFamilies` 三档 11 token 冻结表 ——
  主结构线（primary 家族）= 强调色本体；状态 / 选中（secondary 家族）随
  档位互换（霓虹青档状态位换义眼红）；告警（tertiary）恒琥珀（四通道
  表意红线不随强调色漂移）；实测对比度全绿（青线 12.84 / 黄线 16.34 /
  红线 5.33 on 近黑底，onContainer 家族全 ≥4.81:1）；
- **结构线 chrome 同步换装**：栅格 / 扫描线 / 扫掠带 / 粗横带 / 侧竖轨 /
  四角角标 / hudPanelChrome 描边 / 行首竖条 / 底栏描边与栅格 —— 全部改
  读 HUD 作用域 `colorScheme.primary`（随强调色整档换装 + 过渡）；
  HudM3 十组件微调面（拾取器 / 芯片描边等战术装饰细节）维持 HudTokens
  冻结基准（义眼红口径），不随强调色漂移；
- **换装过渡**：`animateHudScheme`（420ms 线族 role 平滑渐变，时长 token
  迁 `HudChrome.AccentSwapDurationMs`；减弱动效降级直切 fail-open）——
  替代原赛博档换装动画；glitch 切片转场退役删除。

### 13.3 强调色「随机界面随机触发」

- **裁决内核**：`CyberpunkAccentRandomizer.roll`（纯 Kotlin，core:
  designsystem theme 包）—— 每次界面变更以 `TriggerProbability = 1/3`
  概率换装，目标档在其余两档均匀随机，fail-closed（NaN / 越界一律不换）；
- **挂载点**：App 壳 `AbyssRoot` 观察返回栈页变更
  （`snapshotFlow { backStack.current }.drop(1)`，一级 tab / 二级 /
  三级页 / 闸门全覆盖），仅 `settings.cyberpunkTheme` 开启时裁决；
- **数据链单通道**：换装结果写入既有 `theme_cyberpunk_accent` 持久化键
  （与设置页展示态同源，重启保持最近档），经 `LocalCyberpunkAccent`
  下发由 HudTheme wrapper 消费 —— 无第二存储；`CyberpunkAccent.next()`
  顺序轮换（FEAT-046 M4 单控点击轮换）随点击控制 UI 退役删除，由随机
  裁决整体替代；
- **设置卡展示态**：合并卡内只读展示当前档（色样 animateColorAsState
  平滑换色 + 「随机换装中」说明），不再提供点击切换。

### 13.4 门禁与测试同步

| 项 | 变更 |
| --- | --- |
| 第 19 步门禁 | `check_nightcity_similarity.py` 随夜之城路线退役删除，更名重写为 `check_hud_accent_gate.py`：[S1] 三线族冻结 hex / [S2] WCAG 对比度 / [S3] fail-closed / [S3b] 皮肤档回潮守卫（延续）/ [S3c] 夜之城整档替换路线退役守卫（NightCity / NCITY / 赛博拉丁字体 / LocalCyberpunkTheme / glitch 宿主 / 夜之城背景修饰符等 token 与 res/font 退役资产在 main 源集零出现）/ [S4] 关闭态零漂移 + 四装配点 accent 接线 + 随机触发接线锚点；--self-test 九夹具 |
| 第 22 步门禁 | `hud_global_coverage_lint.py` [C4] 锚点随合并批次更新为 `val hudActive = enabled && !mono`（其余 C1-C5 不变） |
| 单测 | `NightCityAccentTest` 随夜之城路线退役删除；新增 `HudAccentSchemeTest`（线族冻结 hex + 对比度 + role 分发 + fail-closed）与 `CyberpunkAccentRandomizerTest`（概率边界 / 换装语义 / 均匀无偏 / fail-closed）；`HudThemeTest` / `HudThemeIsolationTest` / `HudM3SnapshotTest` 值口径不变全数保留 |
| 地标 | 退役地标随源删除；新增 `CyberpunkAccentRandomizer.roll` / `hudLineFamilyOf` / `animateHudScheme` / `LocalCyberpunkAccent` 总线 / App 壳随机触发挂载 / `AccentSwapDurationMs` token 六处 |

### 13.5 红线延续与明确不做

- 关闭态零漂移：`theme_cyberpunk = false` 时全部 HUD 分支 if 早退不进
  组合树（AC-1 口径不变）；既有配置区键值零写入（AC-10）；
- 互斥语义不变：mono / 赛博（HUD 主线）经 ThemeFlags 后开者胜；
- 装饰层红线（不进无障碍树 / 穿透点击 / 零 strings.xml）、纯 JVM 纪律、
  AC-11 玻璃隔离裁决全部延续；
- **明确不做**：不新增第二开关体系；不发热补丁；不做点击切换强调色的
  第二入口（随机触发为唯一换装通道，展示态只读）；HudM3 微调面不随
  强调色漂移（战术装饰细节冻结义眼红基准）。

## 14. 赛博布局批次增补（2026-12-13）· 开启态整体布局（左舷舰轨 → §15 右舷修订）

**用户指令**：「我允许你更改应用整体布局，不过仅限于赛博朋克2077开启时。
不开启时还是原来那样」。

### 14.1 布局裁决（开启态 = 左舷舰轨 + 内容舱）

- **授权边界**：本节为「整体布局」修改的**唯一授权面** —— 仅
  `theme_cyberpunk` 开启（HUD 作用域，`LocalHudTheme.current != null`，
  mono 早退优先口径延续）时生效；关闭态布局路径逐字保留（§2.4 边界与
  §3.1「组件树结构零改动」约束在关闭态继续成立，开启态由本节用户裁决
  显式放宽）；
- **开启态布局**：App 壳 `AbyssRoot` 导航派发改为「左舷舰轨 + 内容舱」
  `Row`—— 左侧全高 `HudGlassNavRail`（编号槽位 01-04 + 切角实色块
  底座 + 右缘发丝线），右侧内容舱 `Box(weight(1f))`；**全宽度统一**
  （不再按 600dp 断点派发 NavigationSuiteScaffold / 窄屏底栏双形态，
  expanded ≥600dp 档舰轨加宽并显示标签）；
- **详情页语义同构**：舰轨仅在顶层 tab（`showBottomBar`，stack = 1）
  组合，详情页舰轨隐藏、内容舱整屏 —— 与「导航隐藏」既有语义一致；
- **底栏退役（开启态）**：HUD 档不再组合 `AbyssGlassBottomBar` 的
  HUD 悬浮模块分支 —— 原「让下方导航栏作为模块悬浮在下方」用户指令
  的消费面（HUD 档）随导航迁移整体退役，**关闭态底栏胶囊悬浮边距
  （16/10dp）逐字保留，原指令在关闭态继续成立**；`HudChrome.DockFloat*`
  token 随之退役删除（无第二消费方，无死分支）；
- **内容净空联动**：`bottomClearance` 在开启态窄屏不再为底栏预留
  `AbyssBottomBarHeight`（与中/宽屏同口径 24dp 呼吸位）；关闭态原值。

### 14.2 舰轨组件（HudNavRail.kt）

- **`HudGlassNavRail(items, selectedIndex, onSelect, expanded)`**：关闭态
  `LocalHudTheme.current ?: return` 整层不组合（AC-1）；结构底
  `HudTokens.Surface @92%`（与底栏无活源档同口径）+ 右缘发丝线
  （强调色线族 @55%，随 `CyberpunkAccent` 整档换装）；
- **槽位语汇**：编号（`hudSlotNumber` 等宽 micro 档，负索引 fail-closed
  回落 "00"）+ 图标 24dp（compact）/ 编号 + 图标 + 标签（expanded）；选中态
  = 强调色实色块底座 @12% + `hudPanelChrome` 切角描边 + cyan 文字
  （与既有 HUD 底栏槽位同源口径）；触控目标 56dp × 轨宽（≥64dp），
  `Role.Button` + `onClickLabel` 与既有底栏同构；
- **装饰红线分层**：槽位为真实导航控件（图标 contentDescription / 标签
  承载可朗读语义）；编号微码与底部节点标识（`HudDecor.NODE` 冻结串）
  `clearAndSetSemantics { }` 不进无障碍树；零 strings.xml；顶部簇由
  `TopClearance`（48dp）让位 `HudOverlay` 页顶装饰条（穿透点击不拦截
  槽位触控）；
- **token 单点冻结**：`HudRailChrome`（轨宽 64/168dp、槽高 56dp、间距、
  透明度族）与 `HudBarChrome` 同构，杜绝散落字面量。

### 14.3 门禁与测试同步

| 项 | 变更 |
| --- | --- |
| 第 22 步门禁 | `hud_global_coverage_lint.py` [C1] 扩为十处锚点：新增 `HudNavRail.kt`（组件在位 / `hudPanelChrome` / 装饰语义清空）与 `AbyssRoot` 布局派发 `HudGlassNavRail(` 锚点；自测夹具同步 |
| 单测 | 新增 `HudNavRailTest`：编号纯函数（零填充 / fail-closed / 进位）+ 开启态槽位点击回调与 compact 图标语义 + 装饰微码零朗读 + 关闭态整层不组合零语义节点 |
| 地标 | 新增 `HudGlassNavRail` / `hudSlotNumber` / AbyssRoot 派发接线三处 |
| 退役 | `HudChrome.DockFloatHorizontal` / `DockFloatBottom` 随开启态底栏退役删除（关闭态字面量 16/10dp 于调用点保留） |

### 14.4 覆盖面边界与红线延续

- **分页桥壳不在覆盖面**：`PagingShellRoot` / `ComposeTabFragment`
  （`PAGING_BRIDGE_V1` 编译期关闭的灰度路径）维持现状 —— 后续若灰度
  开启需同批镜像舰轨布局并过本节门禁；
- 关闭态零漂移（AC-1）、互斥语义（ThemeFlags 后开者胜）、装饰层红线、
  纯 JVM 纪律、AC-10 / AC-11 全部延续；无新开关、无新 pref 键、
  无路由变更（`AbyssBackStack` 语义与 4 tab 结构零改动）；
- 布局切换一律直切（N-ANIM-003 换页动效下线裁决延续）。


## 15. 赛博收口批次增补（2026-12-13）· 右舷舰轨 / 开启态直角 / 字色随机去白

**用户指令**（三条，同批落地）：

1. 「把导航栏移到右边」；
2. 「赛博朋克2077主题开启时不允许有圆角」；
3. 「不允许出现白色，字体颜色用强调色未被启用的两个颜色中随机选择」。

### 15.1 右舷舰轨（§14 布局裁决修订）

- §14 的「左舷舰轨 + 内容舱」修订为「内容舱 + 右舷舰轨」：App 壳
  `AbyssRoot` 的开启态 `Row` 槽序对调（内容舱首槽、`HudGlassNavRail`
  尾槽靠右舷）；结构分界发丝线由舰轨右缘改**左缘**（分界随舰轨走）；
- 编号槽位 / 语义 / 触控 / TopClearance 让位口径全部不变（零行为面
  改动）；关闭态原路径逐字保留（AC-1 延续）；装饰层双侧竖轨
  （`drawHudGlobalChrome` 左右对称双轨）与右舷舰轨天然平衡，零调整。

### 15.2 开启态直角（M3 形状阶梯全零 + CornerFull 台账）

- **阶梯全零**：`HudNoRoundShapes`（八档 0dp）由 `HudTheme` wrapper 在
  HUD 作用域内整档替换 `MaterialTheme.shapes` —— 卡面 / 对话框 / 菜单 /
  文本框 / Snackbar / M3 chip / FAB / 底部弹层 / ListItem 容器等阶梯
  驱动件全部直角化（material3 1.5.0 `Shapes.fromToken` 阶梯档位 →
  `MaterialTheme.shapes.*`）；关闭态不进分支，AbyssShapes 基线逐字
  保留（AC-1）；
- **CornerFull 硬编码台账**（1.5.0 `fromToken(CornerFull) → CircleShape`
  旁路主题阶梯，Shapes 构造器无 full/none 档，1.6 起可主题化）：
  - 本批收口：`HudSearchBar`（胶囊）与 `HudSegmentedButton`（端帽）
    归口件内显式传 `RectangleShape`；`HudModalBottomSheet` 默认拖拽条
    胶囊改直角 `HudSquareDragHandle`（32×4dp，TextDim @40%）；
    `EffectBadge` 四态 HUD 一律 `cutSmall` 切角（APPLIED 胶囊退役）；
    `UpdateFailureSheet` 拖拽条经 `HudThemeResolver.shape` 收口；
  - **登记待收口**：M3 `Button` / `IconButton` / `Badge` / `Switch` /
    `Slider` 默认形（CornerFull 家族）在 1.5.0 无法经主题直角化 ——
    逐调用点迁移（370+ 处）或升 material3 ≥ 1.6（full/none 可主题化）
    后同批收口，不阻塞本节；
- **控件本体几何不在射程**：开关胶囊 / 单选圆 / 时钟表盘 / 进度圆环 /
  状态圆点（8dp）为几何原语而非「圆角」，保留（本节「圆角」= 角半径
  与全圆角容器语汇）；HUD 切角（CutCorner 45°）为直线几何非圆角，
  全量保留。

### 15.3 字色随机去白（暖白 token 退役 + rollTextAccent）

- **HudTokens.Text（#F2E9EA 暖白正文）整体退役删除**：HUD 作用域白色
  零残留；
- **字色裁决**：`CyberpunkAccentRandomizer.rollTextAccent(current, pick)`
  纯函数 —— 「未被启用的两个强调色」中均匀随机；永不返回当前档、永不
  返回白色；fail-closed（pick 越界 / NaN 回落确定性首选）；
- **挂接节拍**：`HudTheme` wrapper `remember(accent)` —— 强调色每次
  随机换装（§13 随机界面随机触发）字色同批重掷；无第二持久化键、无第
  二数据链（单一事实源纪律延续）；
- **下发通道**：`hudColorScheme(accent, textAccent)` 双入参 —— 正文族
  role（onBackground / onSurface / onError / onErrorContainer /
  onPrimaryContainer / inverseSurface）= 字色档 swatch，并入 420ms 换装
  过渡（animateHudScheme 扩集）；`HudLineFamily.onLineContainer` 字段
  随之退役（线族冻结表 11 → 10 token）；
- **语义色保留**（非白，四通道表意不动）：TextDim 次级信息 / 状态青 /
  告警琥珀；HudM3 归口件选中 / 激活槽改用 `secondary` /
  `secondaryContainer` 冻结对（线族随强调色换装，红 on 红容器 4.81:1
  不失守）；Badge 默认容器 → primary、内容 → onPrimary（近黑 on 线族）；
- **终端 ANSI 表**：白色槽位（7/15）改经 `text` 入参下发（TerminalScreen
  注入 `onSurface` 随机字色），表保持纯函数（AC-8 延续）；
- **对比度红线收紧**：线色兼任字色候选，第 19 步门禁与 HudAccentSchemeTest
  红线从「图形档 ≥3:1」收紧到「信息层 ≥4.5:1」并补 Surface 底（三档
  swatch on Bg = 5.33 / 12.84 / 16.34:1，on Surface 只高不低）。

### 15.4 门禁与测试同步

| 项 | 变更 |
| --- | --- |
| 第 19 步门禁 | `check_hud_accent_gate.py`：冻结表删 onLineContainer×3 与 HudTokens.Text；对比度规则改字色候选口径（4.5:1）；`ANCHOR_HUD_DISPATCH` 更新为双入参；新增 `ANCHOR_TEXT_ROLL`（wrapper 字色裁决锚点）；自测夹具同步 |
| 单测 | `CyberpunkAccentRandomizerTest`（rollTextAccent 永不当前档 / 候选集 / 均匀无偏 / fail-closed）；`HudAccentSchemeTest`（双入参 role 映射 + 全组合去白不变式 + 线族 4.5:1）；`HudThemeTest`（字色对比度三档 + 直角阶梯八档全零）；`HudThemeIsolationTest`（字色 ∈ 未启用两档）；`HudM3SnapshotTest`（同源 scheme 消解随机性）；`AnsiHudColorTableTest`（text 入参） |
| 地标 | 新增 `rollTextAccent` / `HudNoRoundShapes` 两处；§14 三处描述同步右舷 |
| 退役 | `HudTokens.Text` 暖白 token；`HudLineFamily.onLineContainer` 字段 |

### 15.5 覆盖面边界与红线延续

- 关闭态零漂移（AC-1）：右舷槽序仅开启态分支可达；直角阶梯与随机字色
  均由 wrapper 分支承载，关闭态逐字保留基线；
- 互斥语义（ThemeFlags 后开者胜）、装饰层红线、纯 JVM 纪律、AC-10 /
  AC-11 全部延续；无新开关、无新 pref 键、无路由变更；
- 四装配点（MainActivity / MpkgOpenActivity / ComposeTabFragment /
  PagingShellRoot）字色裁决由各自 `HudTheme` wrapper 独立掷签 —— 分属
  独立 composition 宿主（mpkg 独立窗口 / 分页桥壳编译期关闭），字色
  各自随机属预期（无跨宿主一致性契约）。


## 16. 赛博收口二批增补（2026-12-13）· 返回键右舷 / 红族鲜艳化

**用户指令**（两条，v0.12.53 真机截图反馈，同批落地）：

1. 「为什么界面的返回键还在左边，解决这个问题」；
2. 「让红色部分更加鲜艳，现在有点糊」。

### 16.1 返回键右舷（26 处页头镜像）

- **裁决**：§15 已把开启态导航迁至右舷舰轨，但各二级 / 三级页头返回键
  仍在左舷 —— 与右舷导航语汇自相矛盾。开启态（HUD 作用域）返回键镜像
  至**页头行尾右舷**，箭头改指右舷（`Icons.AutoMirrored.Filled.ArrowForward`
  —— 返回 = 回到右舷舰轨；与 RTL 语汇下 AutoMirrored.ArrowBack 自动
  右指同构）；关闭态左舷原布局**逐字保留**（AC-1 零漂移）；
- **单点裁决**：`HudBackMirror.kt` 的 `hudBackMirrored()`（读
  `LocalHudTheme`）为唯一镜像判定入口 —— 消费面覆盖全仓 26 处
  `*Header` 同构页头（settings / navhub / blueprint / widgets /
  downloader / battery×2 / sandbox / guard / privacyguard / plugins×2 /
  scriptlab / backup / shizukukit / wallpaper / media / terminal /
  disguise / syspower×3 / qrcraft / island / netaudit / appmgr），
  杜绝各页散落 `LocalHudTheme.current != null` 判定漂移；
- **形态规则**：原 IconButton 块整体包入 `if (!backOnEnd)`（调用形状
  零改动）；镜像块按各页头原调用形状复刻（TooltipBox 托管形态随迁，
  terminal）；无既有 `weight` 的页头在镜像分支内补 `Spacer(weight(1f))`
  推至行尾（关闭态不组合，零漂移）；插件仓顶层 tab 态（`onBack == null`
  无返回语义）双舷均不渲染（FEAT-034 FR-006 语义保留）；
- **无行为面改动**：`onBack` 回调、触控目标（48dp IconButton）、
  contentDescription（「返回」朗读语义）全部原样；无新 pref 键、无新
  Local、无路由变更；舷侧切换无过渡动画（N-ANIM-003 直切纪律延续）。

### 16.2 红族鲜艳化（冻结红族提纯提亮）

- **病灶**（v0.12.53 截图像素实测）：可见红（设置页预览框描边 / M3
  分隔线族）= `HudTokens.Stroke` = 红 @55% on 近黑底 ≈ RGB(145,28,40)
  —— 暗底 55% 混色发糊发暗，「糊」的根因是 alpha 而非色相本身；
- **三值修订**（冻结红族，骨架纪律延续 —— 近黑底 / 面板阶梯不动）：
  - `HudTokens.Red`：`#FF2B3D` → `#FF0A3C`（去绿相泥感，纯霓虹红；
    on Bg 5.04:1 / on Surface 5.03:1，字色候选红线 ≥4.5:1 不失守）；
  - `HudTokens.RedDim`：`#B31E2C` → `#E01238`（仍处装饰档 4.06:1
    <4.5:1，「仅装饰禁承载信息」口径不变；终端 ANSI 品红槽位随批提纯）；
  - `HudTokens.Stroke`：红 @55% → 红 @95%（暗底混色发糊根因修正，
    实渲染 ≈ RGB(243,18,58) 鲜艳霓虹红）；
- **口径分道**：`HudChrome.StrokeAlpha`（强调色线族 chrome：舰轨发丝
  线 / 切角描边 / 侧竖轨 / 角标）**仍冻结 55%** —— 黄 / 青高亮度线族
  55% 已够鲜艳（用户未裁决加浓），仅冻结红族单独提浓；两口径自此分离，
  `HudTokens.kt` / `HudChrome.kt` 注释互指防漂移；
- **同步面**：`CyberpunkAccent.EYE_RED.swatch` 同批提纯（展示态色样
  与线族 primary 同源）；`EYE_RED.line` / `NEON_CYAN.status` 经
  `HudTokens.Red` 引用自动跟随（线族冻结表结构不变）。

### 16.3 门禁与测试同步

| 项 | 变更 |
| --- | --- |
| 第 19 步门禁 | `check_hud_accent_gate.py`：`HUD_TOKENS_FROZEN` Red → `FF0A3C` / RedDim → `E01238`（§16 注释登记裁决出处）；对比度规则（Red on Bg / Surface ≥4.5:1）数值自动重算通过 |
| 单测 | `HudThemeTest`：冻结色板逐 hex（Red / RedDim）+ 派生令牌透明度族（stroke @0.95f）+ 字色对比度注释（5.33 → 5.04）三处同步；`HudAccentSchemeTest` / `HudM3SnapshotTest` 经 `HudTokens.*` 关系断言自动跟随 |
| 地标 | 新增 `HudBackMirror.kt :: fun hudBackMirrored(`（§16 返回键右舷单点裁决） |
| 文档 | §4.1 冻结色板表（red / redDim / stroke 三行）+ 参考对照表（主红行）§16 标注 |

### 16.4 覆盖面边界与红线延续

- 关闭态零漂移（AC-1）：返回键右舷仅开启态分支可达（`hudBackMirrored()`
  返回 false 时原 IconButton 块逐字组合）；红族修订为 token 层值变更，
  关闭态不消费 HudTokens（HUD 作用域外零影响）；
- 互斥语义（ThemeFlags 后开者胜）、装饰层红线、纯 JVM 纪律、AC-10 /
  AC-11 全部延续；无新开关、无新 pref 键、无路由变更；
- 分页桥壳（PagingShellRoot / ComposeTabFragment，编译期关闭灰度
  路径）不在 26 处页头覆盖面 —— 桥壳页头无独立返回键（tab 宿主语义），
  后续若灰度开启需同批镜像（与 §14.4 边界口径一致）。


## 17. 三图视觉精化批次增补（2026-12-14）· 断口锁定框 / 点阵带 / 分段数据条 / 双语微标

**用户指令**：「根据这三张图优化赛博朋克主题，我允许你对应用整体进行
重构。不过仅限于赛博朋克主题开启时，未开启是保持原样」。

**授权边界**：与 §14 同构 —— 用户裁决显式放宽开启态视觉面（「应用
整体」= 全部 HUD 作用域消费面），关闭态路径逐字保留（AC-1 零漂移
口径不变）；本批次全部改动落在 `core:designsystem` HUD 旁路体系内，
`Theme.kt` / ThemeFlags / pref 键 / 路由零触碰。

### 17.1 参考图要素 → 实现裁决（五件）

三张参考帧（快手「糖果城主题」展示帧，§2.1 视觉事实源）中尚未收口的
五组标志性语汇，本批次逐件落地：

| # | 参考图语汇 | 落地件 | 裁决 |
|---|---|---|---|
| 1 | 断口锁定框（「边框局部断口 / 加粗，目标锁定框」）| `HudChrome.hudPanelChrome` v2 | 连续描边（随切角形状走）保留 + 角标臂线宽 ×1.5 提重（`BracketArmStrokeScale`）+ 顶缘左舷实心色签（`EdgeTab*`，「实心红条压框」）+ 右上角方点（`CornerDot`，「■ 角位编号」）；全部确定性端点、小尺寸组件 `coerceAtMost` 自动降级 |
| 2 | 点阵数据流带（「点阵分隔带 / 弹匣孔」）| `HudChrome.drawHudDotStrip` + `Modifier.hudDotStrip` | 3dp 方点 × 5dp 间距横向铺满、纵向居中；装配三处 —— HudOverlay 粗横带下（+2dp）、SectionHeader 粗横带下（+2dp）、舰轨底部（节点标识上方 +8dp）；纯装饰零语义、随强调色线族换装（`DotAlpha` 0.45） |
| 3 | ZONE 警示牌（「⚠ ZONE : DANGER 描边框警示牌」）| `HudBackground.HudZoneTag` | 冻结串 `ZONE ACTIVE` 不动，警示三角 + 冻结串包入 `cutSmall` 切角描边框（告警琥珀 @0.7，`ZoneTagStrokeAlpha`）；闪烁档位接既有 `HudWarnTriangle`，外层 `clearAndSetSemantics` 延续 |
| 4 | 分段式数据条（「弹药 / 生命体征条：一格格短竖条」）| `HudBars.HudSegmentBar` | 数据绑定的确定态进度件：进度 → 16 段离散方段（满段 + 边界段按比例部分填充）+ 低透明度底槽；填充 = `colorScheme.secondary`（状态族，义眼红档 → 霓虹青，与 PullToRefresh HUD 指示器同源）；draw 阶段读值零重组、零新增动画（四档动效全兼容）；消费面唯一：`AbyssLoadingIndicator` / `AbyssWavyProgress` HUD 档确定态分支（20 个调用点自动继承），不定态不接管 |
| 5 | 双语微标签（「中文主标题 + 英文全大写副标」）| `HudDecoration.SECTION_EN` + `sectionEn()` | 24 条冻结映射（高频章节标题 → 英文全大写微标）；SectionHeader HUD 分支把命中项并入「//」前缀（`// QUICK TOOLS`），未登记 fail-closed 回落纯「//」；三源同值入第 21 步门禁（`FROZEN_SECTION_EN` + [H2b] 断言 + 自测夹具 6/7） |

**配套件**：舰轨选中槽左舷方向标（`drawHudDirectionMarker`，指向内容舱
的实心三角，纯装饰绘制层零语义，`MarkerArm` 5dp / `MarkerAlpha` 0.9）。

### 17.2 红线延续

- **仅开启态生效**：五件全部在 `LocalHudTheme.current != null` 分支内
  组合（HudSegmentBar 双保险早退），关闭态代码路径逐字保留（AC-1）；
- **零新增动画**：chrome / 点阵带 / 方向标 / 警示牌 / 分段条全部静态
  几何直画（AC-4 / §8 预算延续）；分段条进度推进由调用方状态驱动重绘；
- **装饰治理**：双语微标签值入冻结表三源同值（第 21 步 [H2b]）；零
  `strings.xml`、不参与文案预算、不进无障碍树（微码前缀
  `clearAndSetSemantics` 延续）；
- **色语义不漂移**：警示牌恒琥珀、分段条恒状态族（secondary）、
  锁定框 / 点阵带 / 方向标 = 强调色线族（primary，随整档换装 + 420ms
  过渡）—— 四通道表意与 §13.2 线族裁决零冲突；
- **既有配置区零写入**（AC-10）、玻璃隔离（AC-11）、互斥语义
  （ThemeFlags 后开者胜）、纯 JVM 纪律全部延续；无新开关、无新
  pref 键、无路由变更。

### 17.3 门禁与测试同步

| 项 | 变更 |
| --- | --- |
| 第 21 步门禁 | `hud_decoration_lint.py`：新增 `FROZEN_SECTION_EN`（24 值）镜像 + [H2b] 三源断言（HudDecoration.kt / 本门禁 / HudThemeTest 逐值登记）+ [H1] 扫描面并入双语值；自测夹具 6（丢值必须拒）/ 7（进 strings.xml 必须拒） |
| 单测 | 新增 `HudBarsTest`（满段计数 / 边界段比例 / fail-closed NaN 越界非法段数 / 段数尺寸常量冻结）；`HudThemeTest` 增双语映射冻结快照 + fail-closed 回落断言 |
| 地标 | 新增 8 处：`drawHudDotStrip` / `drawHudLockBrackets` / `HudSegmentBar` / `hudSegmentFillCount` / `SECTION_EN` / 章节头双语微码 / 进度族分段条接管 / 舰轨方向标 |
| 退役 | 无（本批全部为新增语汇，既有件零删除） |


## 18. 视觉反馈二批增补（2026-12-14）· 权限卡鲜艳化 / 装饰去遮挡 / 舰轨居中

**用户指令**（四条，v0.12.64 真机截图反馈，同批落地）：

1. 「权限管理那个颜色很难看，要更鲜艳一点」；
2. 「其他模块也改一下」；
3. 「有些装饰互相遮挡，修复问题」；
4. 「把右边导航栏移到中间」。

**授权边界**：与 §14/§17 同源 —— 仅 `theme_cyberpunk` 开启（HUD 作用域，
`LocalHudTheme.current != null`，mono 早退优先口径延续）时生效；关闭态
路径逐字保留（AC-1 零漂移）；本批次改动落在 `core:designsystem` HUD
旁路体系 + App 壳开启态分支，`Theme.kt` / ThemeFlags / pref 键 / 路由
零触碰。

### 18.1 鲜艳化（权限管理卡 + 全模块 chrome 提浓）

- **病灶**（v0.12.64 截图反馈）：权限管理卡 = M3 `surfaceContainerHigh`
  深栗底（#1C0A10）on 近黑页底（#0A0A0F）—— 底色几乎不可分、无描边无
  角标（唯一未接锁定框语汇的大卡），整卡观感「发糊的暗块」；行内按钮
  全系强调色红描边（警报色承担常规动作，语义错位）；全屏 chrome
  （描边 / 粗横带 / 点阵带）仍处 §16 之前的 55% 暗底混色发糊档；
- **权限管理卡（PermissionManagementCard）HUD 分支**：
  - 卡面 = `primaryContainer`（强调色预混容器，随整档换装）+
    `HudShapes.cutMediumShape()` 切角 + `hudPanelChrome` 锁定框（与
    AbyssCard / ListRowCard / UpdateCard 同构 —— 「其他模块也改一下」
    的统一语汇面）；
  - 状态图标 / 状态字：已开启 = `HudTokens.Green`（14.9:1）对勾与
    「已开启」；未开启 = `HudTokens.Amber`（8.36:1）空心圆；
  - 行内按钮：重新授权（异常）= `HudTokens.Magenta`（5.15:1 on
    primaryContainer）描边 + 同色字；去开启（未开启）= `HudTokens.Cyan`
    （11.6:1）描边 + 同色字 —— 与 ChipTone HUD 映射（ERROR 洋红 /
    INFO 青）同源，警报红不再承担常规动作；
- **门禁工具卡（GatedToolCard）HUD 分支**：卡面同上（primaryContainer +
  切角 + 锁定框）；图标方格 = `secondaryContainer` + 全亮青图标
  （secondary，消除随机字色图标在深栗底上的发糊观感）；锁定标 =
  `HudTokens.Amber`；
- **全模块 chrome 提浓**（§16「用户未裁决加浓」自此获用户裁决）：
  - `HudChrome.StrokeAlpha` 0.55 → **0.85**（切角描边 / 舰轨发丝线 /
    侧竖轨全线族）；
  - `HudChrome.BandAlpha` 0.55 → **0.80**（粗横带）；
  - `HudChrome.DotAlpha` 0.45 → **0.70**（点阵带）；
  - `HudChrome.EdgeTabAlpha` 0.85 → **1.0**（顶缘色签全亮）；
  - 新增 `HudChrome.BracketAlpha = 1.0`：锁定框角标与角位方点全亮 ——
    与 0.85 连续描边形成层级断离（消除「角标与描边糊成双框」观感）；
  - `HudTokens.Stroke`（冻结红族 95%）与冻结色板 hex 零改动（§16
    口径不变，两口径注释互指防漂移）。

### 18.2 装饰去遮挡（七处病灶收口）

| # | 病灶（v0.12.64 截图实测） | 收口裁决 |
|---|---|---|
| 1 | 页顶装饰条左簇微码与页面大标题（「深渊工具」）同位叠压 | 开启态内容舱顶部净空 `HudChrome.ContentTopClearance`（40dp，AbyssRoot 内容舱 / 详情页同口径挂载）—— 页面标题自此让位页顶装饰条；关闭态零消费 |
| 2 | 页顶装饰条右簇（ZONE 警示牌 + 雷达盘）与右舷舰轨顶部簇（舰轨自持雷达盘）双盘贴叠 | 舰轨自持 `HudHexRadar` 退役（`RadarGap` token 随批删除）—— 单盘归页顶装饰层 |
| 3 | 页顶装饰条粗横带 / 点阵带全屏横铺，越过舰轨分界与舰轨区互叠 | `HudOverlay` 增 `contentInsetEnd` 入参 —— App 壳顶层 tab 态传 `hudRailWidth(...)`，装饰簇收缩到内容舱内绘制；详情页 / mpkg / 分页桥壳默认 0 整宽原样 |
| 4 | 舰轨槽位角标与舰轨分界发丝线贴线三重堆叠 | 锁定框归选中态专属（§14.2 既有裁决的代码对齐：`hudPanelChrome` 仅选中槽挂载，未选槽零描边零角标）+ `RailPadding` 8 → 10dp |
| 5 | 舰轨底部点阵带与 NODE-07 节点标识贴叠 | 舰轨底部点阵带退役（`NodeGap` token 随批删除，仅留节点标识）；§17 点阵带三处装配收口为**页顶装饰条唯一装配点**（章节头装配同批退役 —— 粗横带下再叠点阵带的「双分隔线」病灶） |
| 6 | 屏幕级 y=0 顶带被状态栏压半截、与页顶装饰条粗横带叠成双横带 | `drawHudGlobalChrome` 顶带退役（页顶粗横带由 HudOverlay 在状态栏下方完整绘制） |
| 7 | 屏幕四角 L 角标：右舷两角被舰轨盖住、左舷两角与状态栏 / 手势区互叠，且与锁定框角标语汇重复 | `drawHudGlobalChrome` 四角角标退役 —— 角标语汇归 `hudPanelChrome` 锁定框专属；侧竖轨保留（无遮挡面） |
| 8 | 背景栅格 / 扫描线 / 侧竖轨从舰轨 92% 结构底透出（右舷双线观感） | `RailSurfaceAlpha` 0.92 → 1.0（舰轨分界发丝线为右舷唯一结构线） |

`drawHudGlobalChrome` 签名随角标退役收窄（`profile` 入参删除，
HudBackground 调用点同批）。

### 18.3 舰轨居中（「把右边导航栏移到中间」）

- **裁决**：舰轨槽位簇（01-04）自「顶部紧凑堆叠」（§17 截图实测：槽位
  簇占屏高上 1/4，下 3/4 为空轨）改为**上下对称 weight 让位居中** ——
  槽位簇落在舰轨纵向中位；
- 结构：`TopClearance`（让位页顶装饰条）→ `weight(1f)` → 槽位簇 →
  `weight(1f)` → NODE-07；
- 编号 / 图标 / 标签 / 触控目标（56dp × 轨宽）/ `Role.Button` /
  `onClickLabel` 朗读语义 / onSelect 回调**零改动**；expanded（≥600dp）
  形态同口径居中。

### 18.4 门禁与测试同步

| 项 | 变更 |
| --- | --- |
| 第 22 步门禁 | `hud_global_coverage_lint.py` [C1]：AbyssRoot 锚点 `HudOverlay()` → `HudOverlay(contentInsetEnd`（调用签名随 §18 参数化，锚点同批收紧）；自测夹具同步 |
| 单测 | `HudThemeTest` 增 §18 冻结两档：chrome 鲜艳化透明度族（StrokeAlpha 0.85 / BandAlpha 0.80 / DotAlpha 0.70 / EdgeTabAlpha 1.0 / BracketAlpha 1.0）+ `ContentTopClearance` 40dp；`HudNavRailTest` 增 `hudRailWidth` 访问器冻结（64/168dp） |
| 地标 | 新增 4 处：`hudRailWidth` / HudOverlay contentInsetEnd / 权限卡 HUD 锁定框分支 / AbyssRoot 舰轨避让接线；§17 既有地标描述同步（点阵带装配面收口） |
| 退役 | `HudRailChrome.RadarGap` / `NodeGap`；舰轨自持雷达盘；舰轨底部与章节头点阵带装配；`drawHudGlobalChrome` 顶带 / 四角角标与 `profile` 入参 |

### 18.5 覆盖面边界与红线延续

- 关闭态零漂移（AC-1）：权限卡 / 门禁工具卡鲜艳化分支、内容顶部净空、
  舰轨居中全部仅开启态分支可达（`LocalHudTheme.current != null`）；
  chrome 提浓为 HUD 作用域 token 值变更（关闭态不消费 HudTokens /
  HudChrome，HudGlassSpec 冻结快照零改动）；
- 互斥语义（ThemeFlags 后开者胜；mono 档整档优先早退）、装饰层红线
  （语义清空 / 穿透点击 / 零 strings.xml）、纯 JVM 纪律、AC-10 / AC-11
  全部延续；无新开关、无新 pref 键、无路由变更；
- 分页桥壳（PagingShellRoot / ComposeTabFragment，编译期关闭灰度）与
  mpkg 独立窗口不在本批覆盖面（HudOverlay 默认整宽原样）；后续灰度
  开启需同批镜像 contentInsetEnd / 顶部净空（与 §14.4 口径一致）；
- 对比度红线：新增消费色全部走 HudThemeTest 已冻结的信息层语义色
  （Green 14.9 / Cyan 12.84 / Amber 8.36 / Magenta on primaryContainer
  5.15:1，全部 ≥4.5:1），第 19 步门禁口径零改动。

---

## 19. 融合动效批次（2026-12-14）· 四档合一 · 随机界面随机触发

**用户指令**：「把四个动效融合为一个，随机触发切换」。

### 19.1 裁决（四档合一 · 唯一「融合动效」入口）

- **用户面收敛**：设置页「赛博朋克2077」卡内动效四档选择器退役 —— 原
  「全量动效 / 减弱动效 / 静态 / 高对比」四枚 `FilterChip` 收敛为唯一
  「融合动效」`FilterChip`（`HudMotion.FUSION`，key `fusion`，label
  「融合动效」）；四档投影矩阵（§4.4 表）与 `resolveHudMotion` 纯函数
  **零改动**，四档成为随机池 `HudMotionFusion.pool`（顺序冻结
  `FULL` / `REDUCED_MOTION` / `STATIC` / `HIGH_CONTRAST`）。
- **迁移语义**：`HudThemeController` 的用户面档恒初始化为 `FUSION`
  （历史 `theme_hud_motion` 不再决定可选档）；存量键仅在首次启动时作为
  「初始活动档」读取，保留升级前观感；`FUSION` 拒入随机池
  （`resolveHudMotion(FUSION)` 防御性回落 `FULL` 投影，绝不产生第三态）。
- **运行时链路**：新增独立 pref 键 `theme_hud_fusion_motion`（同
  `abyss_hud_theme` 文件，物理隔离延续）持久化当前活动档；
  `effectiveMotion` 单点下发四装配点（MainActivity ×2 / MpkgOpenActivity
  / ComposeTabFragment / PagingShellRoot），装配链与所有消费者零改动。

### 19.2 随机触发（与强调色同批同节拍）

- **随机界面**：App 壳（`AbyssRoot`）观察返回栈页变更（一级 tab /
  二级 / 三级页 / 闸门全覆盖），与 `CyberpunkAccentRandomizer` 同一
  `snapshotFlow` 节拍；
- **随机触发**：每次界面变更以 `HudMotionFusion.TriggerProbability =
  1/3` 概率换档，目标在「其余三档」中均匀随机；未命中不换档；
- **裁决纪律**：纯函数、随机值注入（`trigger` / `pick`）、**永不返回
  当前档**、fail-closed（NaN / 越界 → `null` 不换档，绝不猜测）；
- **门控**：仅「赛博朋克2077」开启且 `hudMotion == FUSION` 时裁决；
  主题关闭、单色档早退、系统减弱动效降级均不新增任何动画；
- **持久化**：换档结果经 `fusionMotion` 即时写入
  `theme_hud_fusion_motion`，重启保持最近档；`theme_hud_motion` 仍承载
  「是否融合」设置态。

### 19.3 测试与门禁

- 新增 `HudMotionFusionTest`：随机池冻结 / 1/3 概率冻结 / 触发态永不
  返回当前档 / 其余三档均匀可达 / 融合档作当前时候选为完整四档 /
  NaN 与越界 fail-closed；
- `HudThemeTest` 增 `parse("fusion") == FUSION` 与
  `resolveHudMotion(FUSION)` 防御性回落 `FULL` 投影（系统减弱动效同构）；
- 第 19 步门禁 `check_hud_accent_gate.py` 的随机触发接线锚点
  `CyberpunkAccentRandomizer.roll(` 保留（同批新增
  `HudMotionFusion.roll(` 不影响原锚点）；第 22 步门禁四装配点
  `HudTheme(` 锚点保留（`effectiveMotion` 接线不换装配点）。

### 19.4 覆盖面边界与红线延续

- **关闭态零漂移（AC-1）**：随机换档仅 HUD 作用域生效
  （`LocalHudTheme != null`）；主题关闭时 `HudTheme(enabled=false)`
  contract 为 `null`，全部消费者走原路径；
- **隔离红线（AC-10）**：两个 pref 键均在 `abyss_hud_theme`，不读写
  `abyss_settings` / `ThemeFlags`；`theme_cyberpunk` 开关语义零改动；
- **无新动画原语**：换档只改变既有四档投影（扫描线 / 警示闪 / 折射 /
  描边 / 栅格），不新增 `infiniteRepeatable` / alpha 动画；
  `STATIC` / `HIGH_CONTRAST` 仍为 0 持续重绘；
- **性能**：随机裁决仅在界面导航时发生，冷启动不换档（`drop(1)` 跳过
  首帧初值），无后台定时器、无逐帧随机。

## 20. 无边框批次（2026-12-14）· 赛博朋克2077 开启态取消全部边框

**用户指令**：「取消掉所有边框但保留原本布局」「仅限于赛博朋克2077
主题开启时」。

### 20.1 裁决（边框整族退役 · 布局零变动）

- **边框定义**：沿组件边界画线的全部结构（容器描边 / 四角 L 角标 /
  顶缘色签 / 角位方点 / 侧竖轨 / 分界发丝线 / ZONE 牌描边框 / 状态卡
  描边 / M3 组件描边族 / OutlinedButton 描边）—— 全线退役；
- **保留面**：卡底 / 舰轨结构底 / 选中实色块底座 / 方向标 / 粗横带 /
  点阵带 / 栅格 / 扫描线 / 辉光 / 雷达 / 警示三角（图标字形）/ InfoRow
  行首竖条（语汇 bullet，非容器边框）—— 均非边框，原样保留；
- **布局纪律**：所有退役均为绘制层叠加（drawWithContent / drawBehind /
  border / Colors 描边位），**零布局参与**——切角形状、内距、触控
  目标、层级、字号一概不动（「保留原本布局」逐字成立）；
- **单点收口**：`Modifier.hudPanelChrome` 改直通修饰符（签名与调用面
  零改动）—— AbyssCard / ListRowCard / Glass HUD 分支 / 舰轨选中槽 /
  权限卡 / 门禁工具卡自动随之无框化；`drawHudGlobalChrome` 仅余顶部
  辉光（侧竖轨退役）；`drawHudLockBrackets` / `drawHudCornerArms` 与
  `EdgeTab*` / `CornerDot*` / `Bracket*` token 随批删除。

### 20.2 消费面明细（HUD 作用域内）

| 位置 | 退役项 | 保留项 |
| --- | --- | --- |
| HudChrome.kt | 锁定框整族（描边/角标/色签/方点）、侧竖轨 | 顶部辉光、点阵带、雷达、粗横带常量 |
| HudNavRail.kt | 左缘分界发丝线、选中槽锁定框（hudPanelChrome 直通） | 结构底、选中实色块底座、方向标、cyan 读数 |
| HudBackground.kt | ZONE 警示牌切角描边框（ZoneTagStrokeAlpha 随批删除） | 警示三角、文字、padding（布局原样） |
| HudStateViews.kt | 状态卡 1dp 线族描边 | 切角卡底、内距 |
| HudM3.kt | SearchBar dividerColor / TimePicker periodSelectorBorderColor / InputChip 双态描边 / SegmentedButton 双态描边（全透明化） | 全部容器色 / 内容色（选中态仍由容器色对承载） |
| PrivilegeCards.kt | HUD 档 OutlinedButton 描边透明化 | 文字语义色（洋红/青）、32dp 高度、触控目标 |
| HudThemeSection.kt | 主题卡预览描边（与真实 HUD 观感同构无框） | 预览底色、微码、冻结串 |
| OnboardingScreen.kt | 引导卡 HUD 分支描边 | 切角卡底、文字色 |

### 20.3 测试与门禁

- `HudThemeTest`：§18 冻结族中 EdgeTabAlpha / BracketAlpha 两档断言
  随锁定框退役删除（StrokeAlpha / BandAlpha / DotAlpha 三值继续冻结，
  StrokeAlpha 消费面仅余底栏 HUD 外观变体的冻结代码）；
- `HudM3SnapshotTest`：SearchBar dividerColor 与 SegmentedButton
  双态 borderColor 断言改 `Color.Transparent`（几何 / 容器色断言不变）；
- 第 22 步门禁 `hud_global_coverage_lint.py`：十处消费锚点
  （`hudPanelChrome` 调用面 / `HudTokens.Surface` /
  `drawHudGlobalChrome` 等）**全部保留** —— 函数直通但锚点在位，
  防覆盖回潮红线不变；
- landmarks：`drawHudLockBrackets` 条目随代码删除显式退役
  （附恢复路径 = revert 本批次）；hudPanelChrome / drawHudGlobalChrome /
  HudStateCard / AbyssCard / PrivilegeCards 条目描述同步 §20 语义。

### 20.4 覆盖面边界与红线延续

- **关闭态零漂移（AC-1）**：全部退役仅 HUD 作用域
  （`LocalHudTheme != null` 分支 / HUD 专属绘制链）；关闭态
  M3 默认边框、非 HUD 档（mono / stompbox / tuft）卡面描边、
  底栏 droplet / 充电光环等功能性边框逐字原样；
- **功能选择器边界**：QR 色板选中描边、QR/设置页 swatch 选中描边、
  液滴球体 / 充电呼吸光环、岛面板 M3 描边为**跨主题功能性选中态 /
  实体描边**（非 HUD 主题装饰），不在「边框」裁决射程内，原样保留；
- **无新动画 / 无新 token**：纯绘制层退役，零 `infiniteRepeatable`、
  零 pref 读写、零 strings.xml；隔离红线（AC-10）延续。

## 21. 背景单件批次（2026-12-14）· 赛博朋克2077 开启态背景整体一块

**用户指令**：「背景要整体一块，按左边来改」。

### 21.1 病灶与裁决

- **病灶**：开启态屏幕背景分两块 —— 左舷内容舱为根底 `hudBackdrop`
  （近黑 #0A0A0F + 栅格 + 扫描线 + 顶部辉光），右舷舰轨另叠一块不透明
  结构底（`HudTokens.Surface` #14070B，`RailSurfaceAlpha` 1.0，
  §18 为消除双线观感所设）；§20 边框全退役后两块色差裸露，背景呈
  「左栅格 / 右实色板」割裂观感；
- **裁决**：舰轨结构底整层退役 —— 全屏背景由根底 `hudBackdrop` 单件
  连续铺满（即「按左边来改」：右舷观感向左舷栅格底看齐）；
- **保留面**：选中实色块底座 / 方向标 / cyan 读数 / 编号微码 / 底部
  节点标识均为槽位内容层（非背景块），原样保留；卡片底
  （`HudTokens.Surface` 切角卡面）为卡面语义，不在背景裁决射程内。

### 21.2 实现明细

- `HudNavRail.kt`：舰轨根 `Box` 的 `drawBehind { drawRect(Surface) }`
  整层退役；`HudRailChrome.RailSurfaceAlpha` token 随源删除
  （恢复路径 = revert 本批次）；轨宽 / 槽位布局 / 触控目标 / 选中态
  绘制零变动（布局零参与，与 §20 纪律同构）；
- 根底 `hudBackdrop` 不变（根 `Box` `fillMaxSize` 本就铺满全屏含舰轨
  区位，结构底退役后栅格 / 扫描线 / 辉光自然连续）；
- §18「结构底不透」0.92 → 1.0 裁决随本批次终结退役 —— 当时防的是
  「半透底 + 分界发丝线 + 角标」三重堆叠双线观感；§20 已退役发丝线
  与角标，本批次退役结构底，三者归零，无回潮面。

### 21.3 覆盖面边界与红线延续

- **关闭态零漂移（AC-1）**：`HudGlassNavRail` 整层仅在 HUD 作用域
  组合（关闭态不组合），本批次退役仅在开启态渲染链内；
- **无新动画 / 无新 token**：`RailSurfaceAlpha` 为纯退役删除（零新增）；
  零 pref 读写、零 strings.xml；
- 门禁：第 22 步 `hud_global_coverage_lint.py` 舰轨四锚点
  （`fun HudGlassNavRail(` / `LocalHudTheme.current` / `hudPanelChrome` /
  `clearAndSetSemantics { }`）全部在位（结构底不在锚点内，无门禁改动）；
  landmarks `HudGlassNavRail` 条目描述随批同步 §21 语义。

## 22. 按键右手位批次（2026-12-14）· 赛博朋克2077 开启态全部按键迁右舷

**用户指令**：「把所有按键全部改为右手位，不仅是图片上的，所有都要改，
仅限于赛博朋克2077主题开启时」（电池与性能页截图反馈）。

### 22.1 病灶与裁决

- **病灶**：§15 右舷舰轨、§16 返回键右舷收口后，开启态仍有大量按键
  驻留容器起始**左舷**（电池页「读取耗电排行 / 打开 Shizuku」按钮排
  即典型反馈源），右舷语汇自相矛盾，右手单手操作可达性割裂；
- **裁决**：开启态（HUD 作用域）**全部按键**（Button / OutlinedButton /
  TextButton / ElevatedButton / FilledTonalButton / IconButton，含
  HUD 变体状态键）迁至其容器**行尾右舷**；关闭态原布局逐字保留
  （AC-1 零漂移，§14~§21 同源纪律）；
- **两个落点**（与容器形态一一对应）：
  - **Row 宿主**（64 处）：首个按键语句前插
    `if (hudRightHanded()) { Spacer(Modifier.weight(1f)) }` —— §16
    页头镜像同款 weight 推挤技术：首键之前的非按键内容保持左舷，
    首键起整簇右舷；无 weight 既有页头补 Spacer 推至行尾的既有手法
    复用；
  - **Column / Box / LazyColumn 宿主**（42 处）：按键本体挂
    `modifier = Modifier.hudRightHand()` —— 布局占满容器宽 + 内容
    包裹右对齐（`fillMaxWidth + wrapContentSize(CenterEnd)`），
    同容器其余子件零感知；
- **单点裁决**：`HudHandedness.kt`（§16 HudBackMirror 同构）——
  `hudRightHanded()`（HUD 契约 + mono 双读，`hudBranchActive` 同口径）
  为唯一判定入口，`Modifier.hudRightHand()` 为唯一修饰符落点；
  消费面禁散落 `LocalHudTheme.current != null` 判定漂移（§16
  「26 处页头」同款纪律的规模化重放）。

### 22.2 覆盖面边界（勘察口径：683 处天然右舷 / 结构性右舷不在改造面）

| 类别 | 处置 | 依据 |
| --- | --- | --- |
| AlertDialog 动作槽键 | 原样 | M3 弹窗动作区自身已右舷排布 |
| 已 weight 推挤行 | 原样 | `Text(weight(1f))` 等既有推挤已把键送至右舷 |
| 全宽按键 / 全宽子件容器 | 原样 | 行宽满铺，右舷天然覆盖 |
| 分段选择器（SingleChoiceSegmentedButtonRow） | 原样 | 全宽选择器，选择语义非定位语义 |
| §16 已镜像页头（含 hudBackMirrored 行） | 原样 | 返回键右舷已由 §16 收口 |
| 横向滚动条（horizontalScroll 行） | 原样 | 滚动语义非定位语义（weight 在无界约束下无意义） |
| AssistChip / 选择 chip 族 | 原样 | 选择指示器非按键（与分段选择器同口径） |
| 基线 ErrorState / EmptyState 居中重试键 | 原样 | `HudThemeResolver.hudActive` 早退后不可达（关闭态路径） |
| HUD 变体 HudErrorState 重试键 | **改造** | HUD 分支唯一状态键，迁切角卡行尾右舷 |

### 22.3 测试与门禁

- landmarks：新增 `HudHandedness.kt :: fun hudRightHanded(` /
  `fun Modifier.hudRightHand(` 两处入口级地标（N-ENG-011 防静默回退）；
- 单测：无新增纯函数 —— 两个落点均为 @Composable 直读（与
  `hudBackMirrored()` 同构，无 JVM 单测锚点）；关闭态零漂移由
  「Spacer 不组合 / 修饰符原样返回 this」结构性保证（`Modifier.
  hudHeaderDivider` 早退模式同构）；
- 第 22 步门禁 `hud_global_coverage_lint.py`：零改动 —— 本批次
  纯新增消费面，无锚点退役；
- 幂等护栏：容器体内已含 `hudRightHanded / hudRightHand` 的站点
  跳过（批次重放安全）。

### 22.4 覆盖面边界与红线延续

- **关闭态零漂移（AC-1）**：`hudRightHanded()` 为 false 时 Spacer
  不组合、修饰符原样返回 `this`；本批次零新 pref 键、零新 Local、
  零路由变更（§16「无行为面改动」口径延续：onClick / enabled /
  触控目标 / 朗读语义全部原样，本裁决只回答「按键在哪一舷」）；
- **布局零破坏**：推挤仅开启态组合，首键前内容保持左舷原位；全宽
  键观感不变；mono 档早退（双读口径）不生效；
- 隔离红线（AC-10 / AC-11）、互斥语义（ThemeFlags 后开者胜）、
  N-ANIM-003 直切纪律（舷侧切换无过渡动画）全部延续。

## 23. 按键右手位全量收口批次（2026-12-14）· §22 盲区修复 + 无容器宿主键

**用户指令**：「为什么还在左边，除了这两张图还有很多。必须在右边」
（仪表盘「检查更新」仍左舷 + 任务蓝图「还缺：Shizuku」卡「去授权」
仍左舷，两张新截图反馈；用户明示遗漏远不止图中两处）。

### 23.1 §22 三大盲区（本批次根因修复，工程工具 hud_right_hand_transform_v2.py）

| 盲区 | 病灶 | 修复 |
| --- | --- | --- |
| 字符串插值栈污染 | §22 勘察器 mask() 只在字符串/注释区屏蔽 `([{` 不屏蔽 `}` —— `"…${AppInfo.VERSION_NAME}…"` 的 `}` 成为裸 token 逐帧吞栈，**插值之后的容器全部失联漏扫**（仪表盘版本更新卡即典型） | mask() 区内 `()[]{}` 全量置空 |
| 扫描面缺失 | §22 只扫 feature/ + app/，core:designsystem 组件（门禁 CapabilityGuardCard 等）从未入射程 | 扫描面扩至 core/designsystem |
| 全宽判定连坐 | 站内任一键 fillMaxWidth → 整站跳过，站内其余 wrap 键连坐漏改 | 逐键判定（键自带 modifier 区全宽才跳过该键） |
| weight 判定连坐 | 站内任一 weight → 整站跳过，无法区分「weight 在键前（已右舷）」与「weight 在键后（键仍左舷）」 | 位置感知：weight 在首键前 = 已右舷跳过；在键后 = MIXED 人工裁决清单 |

### 23.2 收口面（复扫后全量补齐，双落点口径与 §22 同构）

- **容器修饰符落点补齐（15 处）**：仪表盘版本更新卡「检查更新」
  （截图一反馈源）、门禁 CapabilityGuardCard「去授权」（截图二反馈源，
  core:designsystem 首入射程）、玻璃调校「恢复玻璃默认值」、应用管理
  错误卡「重试」、媒体实验室 EFAB「开始处理」、导航中枢插件缺位键、
  插件站 5 键、MPKG 扫描 2 键、系统隐私「查询」；
- **无容器宿主键（12 处，§22 勘察器结构性盲面）**：函数体直挂键
  （引导页「授权定位 / 前往通知设置 / 档位引导 entry.action」、脚本
  实验室「重新探测 / 切到 Shell / 保存脚本」、沙盒「创建隔离空间 /
  重试」、Nexus 控制台「去授权 / 复制命令」）与自定义卡内容键
  （备份「生成备份包 / 选择备份包」、复制输出按钮组件根键）——
  全部挂 `Modifier.hudRightHand()`（占满实际父容器宽 + 内容右对齐，
  关闭态原样返回）；
- **自定义键簇行（1 处）**：下载器动作行（ActionButton 自定义组件簇）
  行首插 §22 同款推挤 Spacer；
- **无镜页头补 §16 同款镜像（2 处）**：蓝图编辑器关闭键、包浏览器
  返回键（`hudBackMirrored()` 双分支，关闭态左舷逐字保留）；
- **行中段推挤改簇（1 处）**：快捷工具表尾行（恢复默认 / 完成）——
  HUD 开启态行首推挤 + 中段 weight 间隙改 8dp 簇内定宽，关闭态
  逐字保留。

### 23.3 排除面（§22 口径延续 + 本批新增两类）

| 类别 | 处置 | 依据 |
| --- | --- | --- |
| weight(1f) 平分对键行（38 处 MIXED） | 原样 | 两键平分行宽，右键右缘即行尾右舷（全宽口径延续）；例：读取/写入、允许/拒绝/默认、强制/退出 |
| 自定义卡 trailingContent / HudListItem 尾槽 | 原样 | 尾槽语义即右舷（诊断段「重置」、性能预设「应用」） |
| HelpIconButton（档位徽章旁问号） | 原样 | TierBadge 后缀型行内语义（非独立动作键），徽章右的 weight 文本已右舷 |
| GuardOverlayService 拦截浮层 Button | 原样 | 传统 View 体系系统浮窗，不在 Compose HUD 主题作用域（本批次仅应用内裁决面） |
| 其余 §22 排除面 | 原样 | AlertDialog 槽 / 已推挤 / 全宽 / 分段 / §16 页头 / 横向滚动 / 基线状态键 |

### 23.4 测试与门禁

- 复核审计（audit_disposition_v3，与改造器同栈口径）：全部按键处置
  统计 —— 已§22推挤 115 / 已MOD 47 / 已MOD-无站 15 / weight推右 47 /
  §16页头 60 / 全宽 21 / MIXED 平分对 38 / 弹窗槽 66 / 横滚 5 /
  槽位 3 / 基线 1，**零 SPACER-候选 / 零 MOD-候选残留**；
- landmarks：§22 两处 HudHandedness 地标描述随批同步 §23 语义
  （锚点 `fun hudRightHanded(` / `fun Modifier.hudRightHand(` 不变，
  无新地标）；
- 单测：无新增纯函数（落点仍为 @Composable 直读）；关闭态零漂移
  由「修饰符原样返回 this / Spacer 不组合 / 双分支镜像关闭侧逐字
  保留」结构性保证；
- 第 22 步门禁 `hud_global_coverage_lint.py` 零改动（纯消费面补齐）。

### 23.5 红线延续

关闭态零漂移（AC-1）：本批次全部落点为「开启态组合 / 关闭态原样」
结构（§22 修饰符早退 + §16 双分支镜像 + 表尾行双分支间隙）；
零新 pref、零新 Local、零路由变更；onClick / enabled / 触控目标 /
朗读语义原样（本裁决只回答「按键在哪一舷」）；mono 档早退口径
（hudRightHanded 双读）延续。

## 24. Row 宿主键回收批次（2026-12-15）· §22/§23 错挂回收 + 巨型胶囊遮挡根治

> 用户指令（2026-12-15 诊断页截图反馈「解决这个问题」）：诊断中心页
> 被巨型近黑胶囊整屏遮挡。根因 = §22/§23 把 `Modifier.hudRightHand()`
> （`fillMaxWidth + wrapContentSize(CenterEnd)`）错挂进 Row 作用域 ——
> 正是 §22 规格自书「Row 宿主勿用」红线被自家收口批次违反。

### 24.1 病灶（三类，全部同根因）

| 病灶 | 宿主形态 | 用户可见后果 |
| --- | --- | --- |
| 悬浮工具栏巨型胶囊 | AbyssFloatingToolbar 内容槽（Row 作用域）+ 宿主 Box 全约束 | **诊断页截图反馈源**：工具栏容器（CornerFull 容器形 + surfaceContainer≈Surface 底）放大成整屏胶囊遮挡页面主体，第一键 48dp 视觉悬在胶囊中心右舷，第二键被 Row 耗尽宽度后不可见 |
| 章节头 / 信息行标题压塌 | SectionHeader / InfoRow 的 trailing 槽（Row 作用域） | 非权重键先测吞满行宽，weight(1f) 标题 / 键值文本饿死 —— 仪表盘「快捷工具」标题逐字竖排（v0.12.72 截图实证） |
| 行内信息列饿死 | Row 直挂键 / Row 内 Box 包键（M3 ListItem trailingContent 先于正文测量，同属 Row 口径） | 耗电排行行 / 沙盒空间行的信息列与键簇互相挤压，布局散架 |

### 24.2 裁决（回收 ≠ 撤右手位）

- **错挂键回收**：15 处（9 文件）摘除 `Modifier.hudRightHand()` —— 这些
  落点的宿主本就右舷（weight(1f) 标题 / weight 推挤 / trailing 槽天然
  行尾），摘除后开启态依旧右舷、布局复位；关闭态修饰符本就早退，摘除
  = 零漂移（AC-1）；
- **悬浮工具栏右手位改由容器锚点承载**：诊断中心 FloatingToolbar 开启态
  `BottomEnd`（尾缘 16dp 内距）+ 关闭态 `BottomCenter` 逐字保留 ——
  容器级右舷，键本体不再挂任何修饰符（终端页工具栏 §22 落点本就是
  容器级，零改动）；
- 落点清单：诊断中心（工具栏锚点）／仪表盘·快捷工具、插件站·我的插件、
  二维工坊·历史、沙盒·用户空间（章节头 trailing 键）／插件站·Agent
  摘要（InfoRow trailing 键）／组件工坊两行「打开」（ListItem
  trailingContent 键）／授权面板、脚本库（ListItem trailingContent
  MoreVert 键）／沙盒两行（Row 内 Box MoreVert 键）／耗电排行两键
  （Row 直挂键）；
- 判定法随批写入 [HudHandedness.kt] 文件头（§24 段）：按键挂
  hudRightHand 前确认宿主不是 Row / RowScope 槽位（含组件库 trailing
  槽）；是则改用 weight 推挤或容器锚点。

### 24.3 测试与门禁

- 复核：全仓 hudRightHand() 消费面 68 → 53 处，剩余 53 处逐一人工核验
  为 Column / Box / LazyColumn / 函数体宿主（无 Row 作用域残留）；
- landmarks：HudHandedness 两处地标描述随批同步 §24 语义（锚点不变）；
- 单测：无新增纯函数（容器锚点为 @Composable 直读双分支）；关闭态
  零漂移由「摘除修饰符 = 关闭态本就早退」+ 「BottomCenter 分支逐字
  保留」结构性保证；编译验证走 GitHub Actions（本批 PR CI）。

### 24.4 红线延续

关闭态零漂移（AC-1）：摘除面 = 关闭态早退修饰符（渲染零差异）；工具栏
锚点双分支关闭侧逐字保留；零新 pref、零新 Local、零路由变更；
onClick / enabled / 触控目标 / 朗读语义原样；开启态右手位口径不变
（全部落点依旧右舷，只是承载体从错挂修饰符回到 weight / 槽位 / 容器
锚点）；mono 档早退口径（hudRightHanded 双读）延续。

---

## 25. 按键右手位深度自检批次（2026-12-15）· 全功能面复扫 + 剩余盲点收口

> 用户指令（2026-12-15「深度自检所有功能，确保不会出现这种情况」）：
> §22/§23/§24 三轮之后仍需一次**全功能面**自检 —— 不只复扫既有落点，
> 还要系统性地扫出此前三轮工具的**结构性盲面**，确保「按键左舷 /
> 巨型胶囊」两类问题不再出现。

### 25.1 深度自检工具面（比 §22/§23 勘察器更广的三层）

| 层 | 检查面 | 相对 §22/§23 工具的新增能力 |
| --- | --- | --- |
| A | M3 键族（八型，较 §22 六型增 IconButton 派生 / FAB 族）在全仓 **489 个 kt 文件**所有容器（Row / Column / Box / LazyColumn / LazyVerticalGrid / Card / FlowRow / 函数体直挂）的落位 | 扫描面从 feature + app + core:designsystem 扩到全仓；函数体直挂键入射程 |
| B | **自定义键组件**（@Composable 函数体直挂 M3 键 —— ActionButton / CopyOutputButton / HelpIconButton / GenerateSection / TierBadge 可点面）及其**调用点宿主** | §22/§23 工具只认六型字面 token，自定义包装键的调用点从未入射程 |
| C | §24 回潮检测（hudRightHand 是否被错挂进 Row 作用域 / trailing 槽 / 工具栏内容槽）+ 悬浮工具栏容器锚点（BottomEnd 双分支）复核 | 每次增补后自动复查，防 §24 根因复发 |

裁决口径不变：弹窗槽（M3 右舷）/ §16 已镜页头 / §24 已裁决 Box 包键 /
trailing 槽 / 全宽键 / 分段选择器 / 横向滚动 / LazyRow 均为结构性右舷
或既有豁免，不算违规。

### 25.2 自检结论（109 处待裁 → 逐条人工裁决）

- **6 处真实左舷违规，本批全部收口**（修复落点）：
  1. 设置 · 自更新卡「下载并安装补丁 / 下载并安装整包」两支（Column 宿主，
     同卡「改用完整包更新」§23 落点的相邻支路漏网）→ 挂 hudRightHand；
  2. Shizuku 工具箱 · AppOps 面板「手动输入包名 / 自定义 op」两键
     （KitCard ColumnScope 宿主）→ 挂 hudRightHand；
  3. Shizuku 工具箱 · 系统设置面板「常用键快填」键（同宿主）→ 挂 hudRightHand；
  4. 引导页「权限档位」徽章行（TierBadge + HelpIconButton 键簇 + 档位文案，
     原中段 weight 间隙使键簇左舷）→ §23 快捷工具表尾行同款双落点
     （行首推挤 + 中段间隙改簇内 8dp 定宽）；
- **其余 103 处为结构右舷 / 既有豁免误报**（逐条裁决记录）：弹窗
  confirm/dismiss 槽 41 / §16 已镜页头返回键 31 / trailingContent 槽 6 /
  §24 已裁决 Box 包键 4 / 工具栏锚点内容键 2 / 全宽键 9 / 横向滚动行 1 /
  TextField trailingIcon 槽 2 / HUD 早退不可达基线 1 / 复合状态徽章
  （TierBadge onClick={} 非动作面）1 等 —— 不改动。

### 25.3 测试与门禁

- 复扫：修复后全仓键落位审计 VIOLATION 全部落入豁免清单（无新增真实
  左舷）；§24 回潮检测 0 处；
- 深度自检工具落档 scripts/audit_deep_v3.py（会话工具，不入仓门禁 ——
  门禁口径仍以 CI 编译 + 既有 24 步为准，本工具为增补勘察面留档）；
- 括号平衡：4 个改动 kt 文件 paren/brace 差值对基线零漂移；
- 编译验证走 GitHub Actions（本批 PR CI）。

### 25.4 红线延续

关闭态零漂移（AC-1）：6 处落点全部为「HUD 开启态修饰符 / 推挤分支 +
关闭态原布局逐字保留」同构写法；零新 pref、零新 Local、零路由变更；
onClick / enabled / 触控目标 / 朗读语义原样；开启态右手位口径不变；
mono 档早退口径（hudRightHanded 双读）延续。

## 26. 三色制配色批次（2026-12-18）· 每主题三色：主色调 + 副色调 + 白色过渡

> 用户指令（2026-12-18「优化赛博朋克界面颜色，每个颜色主题只允许保留
> 三个颜色，一个主色调，一个副色调，再加一个白色过度」）：三档强调色
> 主题（义眼红 / 霓虹青 / 荧光黄）各自收敛为**恰三色**契约 —— 主色调
> （结构线 / 描边 / 强调 / 告警）+ 副色调（状态 / 选中 / 进度）+ 白色
> 过渡（全部正文 role 与线族间过渡）。

### 26.1 三色冻结表（HudAccentLineFamilies，与第 19 步门禁 / HudAccentSchemeTest 三源同值）

| 档位 | 主色调 primary | 副色调 secondary | 白色过渡 white |
| --- | --- | --- | --- |
| 义眼红（默认） | `hud.red` #FF0A3C | `hud.cyan` #00E5FF | `hud.white` #FFFFFF |
| 霓虹青 | `hud.cyan` #00E5FF | `hud.red` #FF0A3C | `hud.white` #FFFFFF |
| 荧光黄 | #FCEE0A | `hud.cyan` #00E5FF | `hud.white` #FFFFFF |

- **结构性三色**：`HudLineFamily` 构造器仅 `primary / secondary / white`
  三参 —— 第四色在数据结构上无处安放；门禁 [S1] 同步升格为「解析字段集
  与冻结表**严格相等**」（多出即第四色回潮，报红点名）；
- **暗阶全部派生**：容器底（primaryContainer / secondaryContainer）/
  描边（outline / outlineVariant）/ 反线（inverseLine）= 三色经近黑主底
  预混 `lerp(HudTokens.Bg, color, fraction)`（Container 0.14 / Outline
  0.52 / OutlineVariant 0.20 / Inverse 0.39），零手写暗阶 hex —— 门禁
  [S1b] 钉 `lerp(HudTokens.Bg` 派生锚点；
- **对比度矩阵**（门禁 [S2] 镜像 premix 公式计算 + HudAccentSchemeTest
  双锚）：主色调 on Bg 5.04 / 12.84 / 16.34:1（§16 红艳口径不变）；
  白色过渡 on Bg / Surface / 派生容器全部 ≥4.5:1（实测 ≥15:1）。

### 26.2 本批退役清单（回潮守卫：第 19 步门禁 [S3c]，main 源集含注释零出现）

| 退役项 | 原属 | 替代 |
| --- | --- | --- |
| `rollTextAccent`（§15 字色随机裁决） | §15 去白批次 | 正文恒白（白色过渡）；随机源只剩强调色换装 `roll` |
| 主题级告警琥珀（线族 warn = HudTokens.Amber + warnContainer） | 合并批次线族表 | 告警归主色调（tertiary = primary；tertiaryContainer = primaryContainer） |
| 线族手写暗阶 hex（lineContainer / statusContainer / onStatusContainer / warnContainer / outline / outlineVariant / inverseLine 十字面量） | 合并批次线族表 | premix 派生（26.1） |
| `hudColorScheme(accent, textAccent)` 双入参 | §15 / N-UI-009 稳定壳 | `hudColorScheme(accent)` 单入参（正文 = 线族内常量白色） |

**不动项**：语义级 ChipTone 色（Green / Amber / Magenta / Violet）与
TextDim 为骨架 / 语义层冻结 token，不属主题三色射程，原样保留
（HudThemeTest 冻结表不变）；近黑骨架（Bg / Surface / 面板阶梯 /
error 恒红）冻结共享延续；§16 红艳、§18 提浓、§20 无边框等既有多批
次口径零改动。

### 26.3 落点与测试同步

- `HudColorScheme.kt`：HudLineFamily 三色化 + premix 派生暗阶 +
  hudScheme 正文 role 全白 + animateHudScheme 收窄（正文恒白不入
  动画集，线族 role 动画不变，420ms 换装口径延续）；
- `HudTheme.kt`：wrapper 去字色掷签，`hudColorScheme(accent)` 单点
  分发（N-UI-009 稳定壳恒定 MaterialTheme 结构不变）；
- `CyberpunkAccentRandomizer.kt`：仅保留强调色随机换装 `roll`；
- `HudTokens.kt`：新增 `White` #FFFFFF（hud.white，每主题第三色）；
- 测试同批：HudAccentSchemeTest 重写（三色冻结 + premix 镜像 +
  恒白正文 + 对比度）、HudThemeTest（White 入冻结表 + 三色对比度）、
  HudThemeIsolationTest / HudM3SnapshotTest（正文恒白断言，确定性
  取代随机候选集）、CyberpunkAccentRandomizerTest（字色裁决用例
  随函数退役删除）；
- 门禁同批：check_hud_accent_gate.py（[S1] 三色严格相等 + [S1b]
  派生锚点 + [S2] premix 镜像对比度 + [S3c] rollTextAccent 回潮
  红线 + [S4] 单入参分发锚点；--self-test 夹具同批升格）。

### 26.4 红线延续

关闭态零漂移（AC-1）：全部改动限于 HUD 开启态线族与正文 role，关闭态
色板 / typography / shapes 原实例回传不变；零新 pref、零新 Local、零
路由变更；mono 档早退口径延续；换装链路（随机界面随机触发 + 420ms
渐变 + snapScheme 直落位）零回归；语义四通道表意（EffectBadge 矩阵）
与文案 / 朗读红线原样。

## 27. 观感校准批次（2026-12-19）· 方格栅格回归 + 暗阶减黑提亮

> 用户指令（2026-12-19「黑色太多了，红色太暗了，之前背景好像有方格，
> 加回去」）：§26 三色制落地后的实机观感校准 —— 三色契约（主色调 /
> 副色调 / 白色过渡）**零改动**，只校准三色的暗阶派生比例与结构层
> 透明度。

### 27.1 方格栅格回归（背景栅格 alpha 6% → 20%）

- 根因：`hudBackdrop` 的 32dp 方格栅格**绘制从未退役**（M1 起一直在
  画），但 `HudChrome.GridLineAlpha` 6% 在近黑主底 #0A0A0F 上合成
  线色仅 #190A12（亮度 ≈ 背景 1.9 倍，肉眼不可感）——「方格消失」
  是透明度口径问题，不是功能退役；
- 修订：6% → **20%**（合成线色 #3B0A18，亮度 ≈ 背景 3.8 倍，暗红
  方格清晰可感；与 §18 提浓档位哲学同源 —— §18 提浓了粗横带 / 点阵
  带 / 描边，栅格当时漏网）；32dp 步长 / HIGH_CONTRAST 档结构性
  不画 / 随强调色整档换装（义眼红暗红格 / 霓虹青暗青格 / 荧光黄
  暗黄格）三口径不变；
- 同批镜像：`HudTokens.GridLine`（红族冻结 token）、底栏玻璃外观
  变体叠加层（`HudGlassSpec.gridOverlay`）、HudThemeTest 派生令牌
  冻结断言。

### 27.2 暗阶减黑提色（premix 四比例上调）

| 比例 | 旧值 | 新值 | 观感落点（义眼红档派生色） |
| --- | --- | --- | --- |
| ContainerFraction | 0.14 | **0.22** | 主色调容器 #2C0A15 → #400A19（红味 +57%，卡片与近黑底拉开层次） |
| OutlineFraction | 0.52 | **0.62** | 描边 #890A26 → #A20A2B（结构线整体提亮一档） |
| OutlineVariantFraction | 0.20 | **0.28** | 描边变体 #3B0A18 → #4F0A1C |
| InverseFraction | 0.39 | **0.48** | 反线 #6A0A21 → #800A25 |

- 语义：用户反馈「黑色太多了」（容器近黑、卡片与背景糊成一片）与
  「红色太暗了」（暗红结构元素整体偏暗）同源 —— 暗阶派生比例过低；
- 三档强调色同批换装（青档容器 #092931 → #083A44、黄档 #2C2A0E →
  #3F3C0E），零手写暗阶 hex 纪律延续（门禁 [S1b] 派生锚点不动）；
- 对比度红线实测（门禁 [S2] premix 镜像重算）：白色过渡 on 三档
  新派生容器 11.27 ~ 16.46:1，全部 ≥4.5:1。

### 27.3 面板阶梯提亮（骨架中性近黑口径内抬一档）

| role | 旧值 | 新值 |
| --- | --- | --- |
| surfaceVariant | #1E0A10 | **#26121A** |
| surfaceBright | #2A0F14 | **#381820** |
| surfaceContainerLowest | #07070B | **#0E0D13** |
| surfaceContainerLow | #100609 | **#181014** |
| surfaceContainerHigh | #1C0A10 | **#241218** |
| surfaceContainerHighest | #241016 | **#30181F** |
| errorContainer | #3A0A10 | **#46101C** |

- 根因：旧阶梯 Lowest #07070B 比 Bg #0A0A0F **更黑**，M3 卡面 /
  菜单 / 对话框逐级糊在背景上 —— 「黑色太多」的第二来源；
- 冻结 token（Bg #0A0A0F / Surface #14070B）与「骨架冻结共享」
  裁决不动：提亮由阶梯与派生容器承载，三档强调色继续共用同一
  中性近黑骨架；
- 正文对比度实测：White on 新阶梯 15.54 ~ 19.34:1；TextDim on
  surfaceVariant 5.14:1（≥4.5:1 信息层红线）。

### 27.4 红线延续

三色冻结表（§26.1）逐值零改动；扫描线 4% / 描边 95% / 粗横带 0.80 /
点阵 0.70 等 §16–§18 既有多批次口径零改动；关闭态零漂移（AC-1）——
全部改动限于 HUD 开启态派生层；换装链路（随机触发 + 420ms 渐变）
零回归；门禁 / 测试三源同值同批同步（check_hud_accent_gate.py
PREMIX_FRACTIONS、HudThemeTest 栅格冻结断言、HudAccentSchemeTest
premix 镜像常量引用自动跟随）。

## 28. 视频贴近重构批次（2026-12-21）· 面板锁定框 / 底部舰坞 / 区域牌 / 阶梯线

> 用户指令（2026-12-21「优化赛博朋克2077主题，让其更加贴近这段视频，
> 允许完全重构结构，UI，风格，主题，文字，仅限于赛博朋克2077主题开启时」）：
> 参考视频（快手「糖果城主题」13.8s 演示，720×1280）的 HUD 桌面 ——
> 红 / 青 / 黄三档「区域状态」换色、细线描边 + 斜切面板、实色标题签 +
> `//` 微码、`《动作项》` 双语、页顶读数条 + 雷达 + `ZONE : DANGER` 区域牌、
> 底部括号页签坞。本批以视频为准重构 HUD 开启态的结构 / UI / 风格 / 文字，
> **关闭态零漂移（AC-1）延续**，门禁脚本零改动（第 19 / 21 / 22 步锚点全部在位）。

### 28.1 裁决：§20 无边框 / §14–§15 舰轨布局的适用边界

- §20「取消全部边框」与 §17 粗角框都是对**早期截图**的裁决；本批用户明确
  指令「更加贴近这段视频，允许完全重构」，恢复**细线描边**（1dp，不回潮
  §17 的粗角标 / 角位方点堆叠 —— §18「装饰互相遮挡」病灶不复发）；
- 布局：**紧凑宽度（<600dp）导航迁至底部舰坞**（参考视频底部括号页签行），
  展开宽度（≥600dp）保留 §15 右舷舰轨；§16 返回键右舷、§22 按键右手位
  裁决不受影响（舰坞页签同样整框可点、`Role.Tab`）。

### 28.2 面板语汇（HudShapes / HudChrome / HudColorScheme）

| 要素 | 实现 | 参考视频语汇 |
| --- | --- | --- |
| 面板轮廓 | [HudShapes.panelShape]（右上 / 左下 10dp 45° 切角，左上直角容纳顶缘色签） | 斜切面板 / 括号框 |
| 括号框 / 标题签 | [HudShapes.bracketShape]（6dp）/ [HudShapes.tabShape]（8dp 两端斜切平行四边形） | 页签 / 《》标题签 |
| 图标井 | [HudShapes.hexagonShape]（左右尖、上下平宽六边形）+ 1dp 线族描边、透明底、白色图标 | 六边形图标按钮 |
| 面板锁定框 | [hudPanelChrome] 恢复绘制：1dp 线族描边（内缩半线宽）+ 左上顶缘实心色签；HIGH_CONTRAST 2dp | 细线描边面板 |
| M3 形状阶梯 | [HudNoRoundShapes] 全零直角 → **切角阶梯**（extraSmall 3dp 四角 / small 6dp 四角 / medium+ 右上左下双角 6 / 12 / 20dp） | 全局切角化（圆角禁令延续：零 RoundedCornerShape） |
| 阶梯分隔线 | [drawHudSteppedRule]（左段高位 3dp → 中段 45° 跌落 → 右段低位）—— 页顶装饰条 / 章节头 / 页头三处共用 | 粗分隔线 |
| 行卡 | [ListRowCard] HUD 分支：面板切角 + 锁定框 + 行首 3dp 粗竖条 + 六边形井 + `《标题》`（括号战术装饰，朗读仍为原标题） | 《数据搜索器》动作按钮 |
| 面板底 | [HudLineFamily.panelFill] = premix(primary, **0.11**)，随强调色派生（暗酒红 / 暗青 / 暗橄榄） | 红档暗红面板 ⇄ 青档暗青面板 |
| 面板阶梯 | `surfaceVariant` / `surfaceContainer*` / `surfaceBright` 改经 premix 派生（§27 手写红族 hex 退役）并同入 420ms 换装动画集 | 换区域即整屏换色 |

- **0.11 上限的由来**：荧光黄档 lerp(Bg, 黄, f) 是三档最亮的暗阶，f = 0.11
  时 TextDim 次要文字 on 面板底 = 4.59:1（≥4.5 信息层红线），再高即破线；
  白色正文 on 面板底 ≥15.8:1（`HudThemeTest.面板底_随强调色派生…`）；
  `surfaceBright`（0.22）为仅承载白色正文的高亮面，不承载 TextDim。
- **数据线色**（`hudDataLine`）：霓虹青档取 `primary`，义眼红 / 荧光黄档取
  `secondary` —— 舰坞页签框 / 分段数据条 / 读数条共用（参考视频：红档下页签与
  电池 / 进度条均为青，青档数据线仍青）。三色线族冻结表（§26.1）逐值零改动。

### 28.3 页顶装饰条（HudOverlay）与区域牌

```
【LINK】 ▮▮▮▮▮▮▮▮▮▮▯▯▯▯  84 40        ⌖ 雷达（外环 + 六边形网格 + 准星 + 指针）
//SYS.ABYSS_HUD_V1       ⚠ ZONE : DANGER
HANDSHAKE // LINK        44 41 4E 47 45 52
━━━━━━━━━━━━━╲────────────────────────
▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪
```

- **区域牌**：`"ZONE : " + CyberpunkAccent.zoneEn`（DANGER / PUBLIC /
  RESTRICTED，与义眼红 / 霓虹青 / 荧光黄一一对应 —— 通用战术术语，§8 IP
  规避替换表口径延续，不复刻游戏专有词）；下方 `hudHexDump(zoneEn)` 取前
  8 字节（超限 ` ..` 明示）。警示三角恒琥珀语义色（闪烁档位不变）；
- **读数条**：分段数据条 84%（装饰，`NO TELEMETRY` 口径延续：明示非真实
  遥测）+ 冻结串 `READOUT` 拆为大号主读数 / 微码副读数（`hudReadoutParts`
  fail-closed）；【】括号标签为装饰词；
- **高度单源**：`HudChrome.ContentTopClearance = HudOverlayChrome.Height`
  （状态栏下 73dp，惰性求值避免类初始化环）—— App 壳内容舱净空与装饰条
  实际占位恒等，「装饰与页面标题互相遮挡」结构性根治；`density = 0` 时启动
  文本块不组合，以等高占位保持净空恒定；
- 装饰层整条 `clearAndSetSemantics { }`、穿透点击、关闭态零组合不变；
  新增装饰词（`《》` `【】` `ZONE` 等）只在本绘制层持有，不进 `strings.xml`、
  不入 `ALL_MARKERS` 冻结表（第 21 步门禁三源同值纪律零扰动）。

### 28.4 底部舰坞（HudDock.kt）

- `HudDockBar(items, selectedIndex, onSelect)`：页签等分舰坞宽，每页签 =
  编号行（`01`.. + 顶缘小签，战术装饰）+ 括号框（[bracketShape]，线族描边；
  选中实线 + 14% 填充 / 未选 55%）+ 框内「《中文标签》」+ 英文全大写微码
  （`NAV_LABEL_EN` 冻结映射，未登记不渲染）+ 底部结构基线；
- **真实导航控件**：`clickable(role = Role.Tab, onClickLabel = "切换到…")` +
  `semantics { selected }`，舰坞行 `selectableGroup()`；编号 / 括号 / 英文微码
  `clearAndSetSemantics` 不进无障碍树；徽标 = 框右上 4dp 方点（琥珀 / 红）；
- **App 壳派发**（AbyssRoot）：`showBottomBar && compactWidth` →
  `Column(内容舱(top = ContentTopClearance) + HudDockBar)`，舰坞占真实布局位
  （不遮挡内容，`navigationBarsPadding` 内置）；`showBottomBar && !compactWidth`
  → `Row(内容舱 + HudGlassNavRail)`（右舷舰轨，页顶装饰条 `contentInsetEnd`
  避让）；详情页两者皆不组合。关闭态三条原路径逐字保留；
- 舰轨（展开宽度）槽位轮廓同批改括号框，其余零改动。

### 28.5 文字体系增补

| 位置 | 实现 |
| --- | --- |
| 章节头 | 标题签 = 结构线色实底（两端斜切）+ `onPrimary` 近黑字（三档 ≥5:1）+ `//` 双语微码（§17 `SECTION_EN` 冻结映射，未登记保持纯「//」）+ 阶梯分隔线（取代 3dp 粗横带） |
| 页头 | `hudHeaderDivider` = 页头底缘阶梯分隔线（26 处页头自动继承） |
| 行卡 | 「《标题》」括号（战术装饰，朗读不变） |
| 舰坞 | 「《标签》」+ 英文微码（`DASHBOARD / FUNCTIONS / PLUGINS / SETTINGS`） |
| 区域牌 | `ZONE : DANGER` + 十六进制转储 |
| 设置卡 | 「区域 // ZONE」只读区域行（公共区 / 限制区 / 危险区，当前档括号框 + 「当前」标注）；`HudPreviewPanel` = 页顶装饰条缩影（面板切角 + 锁定框 + 阶梯线 + 区域牌）；主题卡副标改「底部舰坞 · 区域随机换装」 |

- 字阶：Rajdhani 标题 / 标签 + 等宽微码（§4 不变）；微码行高 11sp 收紧。

### 28.6 测试与门禁同步

- `HudThemeTest`：内容净空 40dp → 73dp（单源断言）；「赛博直角阶梯八档全零」
  → 「赛博切角阶梯八档全切角零圆角」；新增面板形状 / 面板底对比度 / 区域牌 /
  十六进制转储 / 读数拆分 / 顶栏微标签六组断言；
- `HudM3SnapshotTest`：InputChip / SegmentedButton 描边由透明恢复为线族
  （70% 常态 / 实线选中）；`HUD_CONTROL_BORDER_ALPHA` 内部常量；
- 新增 `HudDockTest`（页签可点 / 选中语义 / 装饰不进无障碍树 / 数据线色 /
  关闭态不组合五组）；
- 第 19 / 21 / 22 步门禁脚本**零改动**（锚点 `hudPanelChrome` /
  `HudHexRadar` / `HudOverlay(contentInsetEnd` / `HudGlassNavRail(` /
  `LocalHudTheme provides contract` 等全部在位）；landmarks 登记本批新地标
  （HudDockBar / hudDataLine / drawHudPanelFrame / drawHudSteppedRule /
  panelShape / hudPanelTint / hudHexDump / hudZoneTag / NAV_LABEL_EN / zoneEn /
  AbyssRoot 舰坞派发 / HudDockTest）。

### 28.7 覆盖面边界与红线延续

- 仅 HUD 开启态生效：关闭态 `LocalHudTheme = null` 时全部新件早退不组合，
  M3 形状阶梯 / 色板 / 既有组件逐字保留（AC-1，`HudThemeIsolationTest` /
  `HudThemeStateRetentionTest` 零改动仍绿）；
- 三色冻结表 / premix 四比例 / 冻结 token（Bg / Surface / Red / Cyan / TextDim
  等）逐值零改动；第 19 步门禁 [S1] [S2] 全绿；
- CornerFull 硬编码家族（Button / IconButton / Badge / Switch / Slider /
  SegmentedButton 端帽）在 material3 1.5.0 仍为胶囊 —— §15.2 平台约束台账
  延续（升级 ≥1.6 后收口），不在本批射程；
- 不改路由 / 返回栈 / 设置键：`theme_cyberpunk` / `theme_cyberpunk_accent` /
  融合动效 pref 读写路径零改动；强调色「随机界面随机触发」裁决延续，
  设置卡区域行为**只读展示**（不新增点击换装入口）；
- 本地像素验证：Robolectric NATIVE graphics 渲染三档 + HIGH_CONTRAST 四张
  样张逐张目检（读数条 / 区域牌 / 雷达 / 阶梯线 / 标题签 / 面板锁定框 /
  六边形井 / 《动作项》/ 舰坞页签），红 / 青 / 黄三档面板底各自带色、数据线
  恒青；黄档 `RESTRICTED` 十六进制行过长挤压左簇微码 → 8 字节截断修复。

---

## 29. 海报贴近批次增补（2026-12-23）· RAM 插槽排 / 面板霓虹辉光

用户指令：「根据这个图片继续优化赛博朋克2077主题」（参考海报：边缘行者
风格 Cyberdeck 桌面）。海报两张签名语汇与既有 HUD 的差距定位：

| 海报元素 | 既有实现 | 本批裁决 |
| --- | --- | --- |
| 顶区「CYBERDECK RAM」内存条插槽行（满槽青 / 空槽红） | 读数条中段为 §17 分段数据条（连续方段） | 中段换装**RAM 插槽排**（内存条小字形：插槽主体 + 底缘引脚） |
| 卡片「细线描边 + 微弱外发光」霓虹辉光 | §28 面板锁定框为纯平 1dp 描边 | 主描边下垫**两层低透明度宽描边**（外 3dp / 内 2dp，静态直画） |

非目标（海报元素落位裁决）：雷达盘（已有 HudHexRadar）、区域牌（§28
ZONE 牌）、括号页签（§28 舰坞）、六边形图标井（§28）、扫描线 / 栅格
（M5 hudBackdrop）均已在位零改动；条形码 / 日文装饰行不引入（§0-4
裁决延续：等宽英文战术术语，规避字体资产与版权）；RAM 读数绑定真实内存
不引入（`NO TELEMETRY` 口径：满槽为装饰档位驱动，明示非真实遥测）。

### 29.1 RAM 插槽排（HudBars.kt · HudRamSlotRow）

- **字形**：立式内存条小字形 —— 插槽主体 6×12dp（`HudRamChrome`）+
  底缘三引脚刻度（1×2dp × 3，插槽宽内等距）；行高 14dp（插槽 + 引脚），
  读数排 20dp 内垂直居中；
- **填色语义**（海报「前半青 / 后半红」口径的强调色档自适应）：满槽 =
  数据线色 `hudDataLine()`（义眼红 / 荧光黄档 → 副色调青；霓虹青档 →
  主色调青 —— 与舰坞页签 / 分段条同源）；空槽 = 结构线族 `primary`
  （红档下为暗红）@ `TrackAlpha 0.45` 细描边 + 同色暗引脚；
- **离散无边界段**：内存条以「支」为单位，满槽计数复用 §17 纯函数
  `hudSegmentFillCount`（无部分填充 —— 与弹药条「满段 + 边界段」的口径
  差异即为两件语汇差异：插槽排整支点亮 / 熄灭）；
- **消费面（唯一）**：页顶装饰条读数排中段（`HudReadoutStrip`，§28 由
  分段条换装 —— 满槽由 `DecorativeLevel 0.84` 驱动 = 13/16 支，装饰读数
  与大号读数 `84` 同口径明示非真实遥测）；[HudSegmentBar] 保留给进度族
  消费面（AbyssLoadingIndicator / AbyssWavyProgress 的 20 调用点不动）；
- **纪律延续**：`progress: () -> Float` draw 阶段读值零重组；零新增动画
  （静态直画，四档动效全兼容，AC-4）；fail-closed —— 宽度不足按槽宽
  收口可容纳支数（不截半支、不外推）；`LocalHudTheme = null` 整件不
  组合（AC-1 关闭态零漂移）；纯装饰不进无障碍树（外层 HudOverlay 整层
  `clearAndSetSemantics` 已覆盖）。

### 29.2 面板霓虹辉光（HudChrome.kt · drawHudPanelFrame 增辉光层）

- **双层辉光**：主描边（1dp @ `StrokeAlpha 0.85`）之下垫两层宽描边 ——
  外层 3dp ×（paint 原 alpha × `PanelGlowOuterAlpha 0.14`）+ 内层 2dp ×
  （paint 原 alpha × `PanelGlowInnerAlpha 0.28`）。辉光 alpha 与 paint 原
  alpha **相乘**：舰坞未选框（0.55）/ 选中框 / 面板锁定框（0.85）的辉光
  强度保持相对层级，不出现「未选比选中更亮」倒挂；
- **线心各内缩各自半宽**（`drawHudFramePass` 单层通道，辉光 / 主描边
  共用）：最宽档（3dp）也不越 bounds，切角处不出界、不被外层 clip 削边
  —— 与 §28 主描边「内缩半线宽」同纪律；
- **HIGH_CONTRAST 档关辉光**（`glow = !thick`）：炫光关闭口径延续
  （N-UI-009 D-09 同源裁决 —— 高对比档取消光效，只保留加粗主描边）；
- **性能**：每面板 +2 次 drawPath（静态、零 invalidation、无动画节点），
  `hudPanelChrome` 的 `remember` 键增 `thick`；绘制节点复用纪律不变；
- **调用面**：`hudPanelChrome`（十处消费锚点签名零改动，自动继承）+
  舰坞括号框直调点同批接 `glow = !thick`。

### 29.3 测试与门禁同步

- `HudBarsTest`：新增 RAM 插槽排字形 / 支数常量冻结（6×12 / 3 引脚 /
  行高 14 / 支距 3 / TrackAlpha 0.45）+ 满槽计数复用分段条纯函数口径
  （0.84×16 → 13 支；满档 / 零档 / NaN / 负值 fail-closed）；
- `HudThemeTest`：新增面板辉光双层冻结（外 3dp / 内 2dp / 0.14 / 0.28）；
- `HudOverlayChrome.DecorativeSegments` 退役（唯一消费点已换装 RAM 排，
  避免死常量；`DecorativeLevel` 保留为满槽驱动档位）；
- 门禁零改动：第 19 步 `hud_global_coverage_lint` 锚点（`hudPanelChrome`
  / `HudHexRadar` / `fun Modifier.hudPanelChrome`）全部在位；第 21 步
  装饰串门禁零扰动（本批零新增装饰串 —— RAM 排为纯几何绘制层）；
  landmarks 登记本批新地标（HudRamSlotRow / HudRamChrome / 辉光双层 /
  drawHudFramePass / HudReadoutStrip 换装点）。

### 29.4 边界与红线延续

- 仅 HUD 开启态生效：关闭态 `LocalHudTheme = null` 时全部新件早退不
  组合（AC-1）；三色冻结表 / 冻结 token 逐值零改动（第 19 步 [S1] [S2]
  全绿）；
- 布局零变动：RAM 排在既有读数排位（StripHeight 20dp）内置换，页顶
  装饰条总高 73dp / ContentTopClearance 单源不动；辉光为 `drawWithContent`
  叠加层（不占布局空间）；
- 不改路由 / 返回栈 / 设置键；零新增动画 / 零新增装饰串 / 零
  `strings.xml`；reduced-motion / STATIC 档零分支新增（静态件天然兼容）；
- `HudThemeIsolationTest` / `HudThemeStateRetentionTest` / `HudM3SnapshotTest`
  零改动仍绿（关色板 / 关结构 / 关动画的批次边界）。

## 30. 高对比霓虹重构批次（2026-12-24）· 骨架压暗 / 次要信息 9.6:1 / 霓虹实色 / CRT 扫描线回归

> 用户指令（2026-12-24）：「对现有的赛博朋克主题进行全面重构与优化升级。
> 设计方向：高对比、硬朗几何、霓虹实色、扫描线/故障切角。允许完全重构，
> 但必须保留全部原有软件功能，且不得破坏与其他全局主题的互斥与兼容。」

### 30.1 裁决：四方向 → 令牌层映射

| 方向 | 落点 | 实测 |
| --- | --- | --- |
| 高对比 | `HudTokens.Bg` #0A0A0F→#06060B、`Surface` #14070B→#0C080E（换中性冷黑且更暗）、`TextDim` #9A8589→#A9B4C0 | TextDim on Bg **5.73→9.61:1（+68%）**；White on Surface 16.1→19.87:1；Red on Surface 5.03→5.07:1 |
| 霓虹实色 | premix 七比例重定标（PanelFill 0.11→**0.18**、Container 0.22→0.28、Outline 0.62→0.72、OutlineVar 0.28→0.36、Inverse 0.48→0.56、阶梯 0.09/0.06/0.03→0.12/0.08/0.05）；chrome 透明度族到顶（描边 0.85→**1.0**、粗横带 0.80→0.92、点阵 0.70→0.85、顶辉光 0.28→0.32、扫掠带 0.24→0.30）；`HudTokens.Stroke` 95%→100% | White on 三档容器 15.54/10.80/9.52:1；TextDim on 三档面板 8.45/6.87/6.38:1（全部 ≥4.5） |
| 扫描线 | `ScanLineAlpha` 4%→**7%** + `ScanStep` 4dp→**3dp**（CRT 纹理回归可见档）；栅格 20%/32dp 维持（基座压暗后读感自然变硬） | FULL 扫掠带与 STATIC 纹理两形态口径不变 |
| 硬朗几何 | 形状阶梯维持 §28 切角体系（CutMini 3 / CutSmall 6 / CutMedium 12 / CutPanel 10 / CutTab 8dp，八档零圆角）—— 本批零改动，作为 §30 Design Token 表的形状面登记 | `HudNoRoundShapes` 八档断言零改动仍绿 |

### 30.2 换相根因（Surface / TextDim 由暖转中性）

- 旧 `Surface` #14070B（R 0x14 主导）与旧 `TextDim` #9A8589（暖灰）均带
  红系暖相 —— 源自红族独占时代；§26 三色制起三档强调色共用骨架，暖红
  面在霓虹青 / 荧光黄档下色相失谐。本批换中性冷黑 / 冷中性灰，三档
  通用，且均更暗 / 更亮（对 Red 与 White 的对比度只升不降）；
- `SurfaceBright` 维持 0.22 全族唯一冻结比例：TextDim 亮度翻倍后若再抬
  本面，黄档 TextDim on Bright 即破「仅承载白色正文」纪律（§28）；
- 全部暗阶仍经 `HudLineFamily.premix` 派生（§26 零手写暗阶 hex 红线
  不变）；`animateHudScheme` 420ms 换装动画集与派生链零改动。

### 30.3 测试与门禁同步（三源同值）

- `HudThemeTest`：冻结 hex 三值（Bg / Surface / TextDim）、派生透明度
  三值（ScanLine 0.07 / Stroke 1.0 / GridLine 0.20 不变）、chrome 四值
  （StrokeAlpha 1.0 / BandAlpha 0.92 / DotAlpha 0.85 / GlowTopAlpha
  0.32）同批换锚；`三色对比度` 用例 TextDim 红线 4.5→**7.0** 收紧；
- `HudM3SnapshotTest`：SearchBar 容器 hex 镜像 #14070B→#0C080E；
- 第 19 步 `check_hud_accent_gate.py`：`HUD_TOKENS_FROZEN` 三值 /
  `PREMIX_FRACTIONS` 四比例镜像同批；`CONTRAST_RULES` 新增
  `TextDim on Bg ≥7.0` 并收紧 `TextDim on Surface` 至 7.0 —— 高对比
  次要信息层一经落库即钉死，回降即红；
- 第 21 / 22 步门禁零扰动（零新增装饰串、零装配面变更）。

### 30.4 边界与红线延续（功能保全清单）

- **仅 HUD 开启态生效**：关闭态 `LocalHudTheme = null` 全链早退（AC-1
  零漂移）；关闭态色板 / 排版 / 形状 = AbyssTheme 基线逐字不变；
- **互斥与兼容零触碰**：`ThemeFlags` 九档「后开者胜」、mono 早退、
  `effectiveDynamic` 表达式（C3 门禁锚点）逐字不动；其余八档
  （stompbox / tuft / posy / ember / ivory / tideLamp / candyWheel /
  mono）token 层零交叉；
- **软件功能全量保留**：强调色三档 + 随机换装（CyberpunkAccentRandomizer
  1/3）、融合动效（HudMotionFusion）、主题幕布状态机
  （CyberpunkThemeRequester COVERING→SWAPPING→REVEALING→IDLE）、
  420ms 线族换装、右舷镜像 / 右手位、终端 ANSI 映射、设置卡与持久化键
  —— 全部零改动（本批只动视觉令牌层，消费面经 M3 role / HudThemeResolver
  自动跟随）；
- **新增件**：`HudSpecimenPreviews.kt`（@Preview 样张，与其他主题档
  *Previews.kt 同构；dark-only、REDUCED_MOTION 静态纹理、accent 参数
  状态提升、statusBarsPadding WindowInsets）—— 纯预览件，零运行时消费。
