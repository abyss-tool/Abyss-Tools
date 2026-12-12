> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）
> 状态：**M0 契约 + M1 首发 + M2 切片一（设置条目与四档动效）已实现 · 待合并 CI** ｜ 优先级：**P2** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.38 / versionCode 207** ｜ 编制日期：**2026-12-12**
> 来源提案：用户提供的《N-UI-002「深渊 HUD」独立主题规格（v3 · 隔离版）》—— 入库编号占位与落库路径按仓库实际 SPEC-INDEX / spec-lint 约定校准（`N-UI-002` 已被「M3 风格全量界面优化」占用，本规格按 N-UI 序列顺延为 `N-UI-008`）。

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-UI-008` |
| 所属域 | 新增能力（界面 / 主题） |
| 承载形态 | 主壳内置（仅应用内；不触系统状态栏 / 桌面组件 / 锁屏） |
| 当前状态 | M0 契约层已实现（theme/hud/ 旁路包 + 单测）；M1 首发面已实现（HudBackdrop/HudOverlay + 底栏外观变体 + 终端 ANSI 映射 + 四装配点接线）；M2 切片一已实现（设置独立条目 + 四档动效 + 内嵌预览）。M2 全量（四 tab 全组件逐项换肤 + 全局状态视图 + M3 组件快照）与 M3 主题包（abyss-patch-v1 切片）待排期 |
| 优先级 / 里程碑 | P2 / M2 |
| 标签 | 外观 · 主题 · 深渊 HUD · 旁路皮肤 · 赛博朋克 2077 · 隔离性 |
| 关联规格 | `N-ENG-001`（本地可复现门禁）、`N-ENG-008`（Spec 驱动）、`N-ENG-010`（发布说明门禁）、`N-SEC-001`（清单 detached 签名）、`N-TERM-001`（VT/ANSI 伪终端）、`FEAT-046`（夜之城皮肤 —— 整档替换路线，与本旁路路线互不干扰）、`ARC-006`（M3 设计系统规范）、`ARC-014`（赛博主题档） |
| 建议落盘路径 | `docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md` |

---

## 0. 决策摘要

**这是第 N+1 套皮肤，不是对现有皮肤的改造。** 之前不理想的根因有两个：一是应用内只做局部换色，没把整套组件体系纳入同一套令牌；二是把主题做成「覆盖现有设计系统」，一动色板就把液态玻璃、动态取色、图标与指示器选项全带偏，于是既有观感被破坏、评审时又得回退（本仓库 FEAT-046 夜之城皮肤走的是**整档替换 colorScheme** 路线 —— 与本规格的**旁路**路线是两条并行路线，互不修改、互不否定）。

本规格的核心不是「怎么画得红黑」，而是**怎么画得红黑且别人的东西一点不变**：

| 原则 | 实现 |
|---|---|
| 不覆盖 | 新增 `LocalHudTheme` 旁路 `CompositionLocal`，**不改写**既有 `LocalColorScheme` / `LocalAbyssGlassPalette` / M3 `Typography` / 形状阶梯（HudThemeIsolationTest 运行时锚点） |
| 不联动 | 设置项增一个**独立开关 + 四档动效**，与「图标 / 指示器 / 玻璃 / 动态取色 / 单色 / 赛博」并列，不互斥、不重置、不读写对方的值 |
| 不写共享存储 | 独立 pref 文件 `abyss_hud_theme`（key：`theme_hud_enabled` / `theme_hud_motion`），与 `abyss_settings` 物理隔离 |
| 不污染命名空间 | 全部令牌以 `hud.*` 语义独立（`HudTokens` / `HudShapes` 冻结对象），`HudShapes` 独立令牌表，不注册进 M3 |
| 不删玻璃 | 玻璃**开关**保持用户原值；HUD 只在自己作用域内提供一份「玻璃长什么样」的变体参数（`HudGlassSpec`，件级 `copy` 派生新实例） |

一句话判据：**开启/关闭深渊 HUD，除 HUD 自身渲染层外，所有既有设置项的值、既有组件树、既有单测与门禁结果逐字节一致。**

落库口径校准（原提案 → 本仓实际）：

- 规格编号 `N-UI-002` → **`N-UI-008`**（`N-UI-002` 已被占用；原提案 §7 已声明「落库前以仓库实际定义核对编号占位」）；
- pref key `pref.theme.hud_enabled` / `pref.theme.hud_motion` → **`theme_hud_enabled` / `theme_hud_motion`**（对齐 `theme_mono` / `theme_cyberpunk` 既有命名法；存独立文件 `abyss_hud_theme`）；
- 落盘路径 `docs/abyss-specs/N-UI-002_深渊HUD独立主题.md` → **`docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md`**（对齐 05 目录与命名惯例）；
- 依赖引用 `N-UI-001（文案精简）` → 仓库实际为 `N-UI-002`（M3 风格全量界面优化）与 UI-001 文案预算门禁。

## 1. 背景与问题定义

参考三图（快手「糖果城主题」展示视频帧，完整 OCR 见 `图片结构化描述.json`）逐页拆解，**只取视觉语言，不取页面归属**：

| 图 | 参考页 | 可迁移的视觉要素 |
|---|---|---|
| 1 | 全屏音乐播放器 | 顶部红 HUD 条、圆形封面框、等宽小字混排、青色进度条、六边形控制盘（中心读数 `14`） |
| 2 | 极简锁屏/桌面 | 大面积纯黑留白、红色迷你卡、圆形图标行、分页点、红色手势条 → 应用内**稀疏页/空态** |
| 3 | 主题主控制面板 | 来电卡、左右双栏信息模块（`11°C` 读数 / 状态条目 / 快捷按钮）、三枚青色描边模式按钮 → **仪表盘总览卡 + 设置分区** |

**「做不出来」的五条根因（独立主题视角）：**

1. **只做局部换色** —— 底栏还是 M3 玻璃、卡片还是圆角、弹窗还是默认色，风格断裂，不像一整套主题；
2. **做成覆盖而非旁路** —— 改 `ColorScheme` 会连带影响玻璃取色、动态取色、图标着色，既有皮肤被破坏，等价于「加一套主题，坏三套配置」；
3. **只抄颜色，没抄信息密度** —— 灵魂是「红色栅格 + 切角边框 + 警示三角 + 等宽小字 + 六边形控件」，不是红黑渐变加霓虹字；
4. **装饰小字撑爆文案预算** —— `ZONE ACTIVE / NO TELEMETRY` 若进 `strings.xml`，命中 UI-001 文案预算门禁；
5. **动效与性能失控** —— 扫描线 / 噪点每帧重绘，144Hz 设备掉帧；无限闪烁对动效敏感用户不可用。

**边界声明：**

- 仅应用内；不改状态栏、不接 Shizuku 状态栏覆盖层、不碰「信号显示伪装」；
- 不改桌面组件 / 动态壁纸 / 锁屏 / 第三方 Launcher；
- 不新增 `:feature:*` 模块、不动 `ServiceRegistry` 之外的 DI 结构（`hudTheme` 为手动 DI 新增独立实例）；
- 不改 `AppInfo.kt` 版本号语义与发布流水线；
- **不修改任何既有设计选项的默认值、存储值、开关状态与渲染参数**（`ThemeFlags` 互斥矩阵零改动 —— 深渊 HUD 不参与 mono / cyberpunk 互斥）。

## 2. 架构设计：旁路皮肤通道

```
┌─ :app / ServiceRegistry ─────────────────────────────────────┐
│  hudTheme: HudThemeController（lateinit，init() 装配）        │
│    prefs 文件：abyss_hud_theme（独立，不与 abyss_settings 共存）│
│    hudEnabled ← theme_hud_enabled（默认 false）              │
│    hudMotion  ← theme_hud_motion（FULL/REDUCED/STATIC/HIGH）  │
│  ⚠ 不持有、不读写任何既有 Theme/Appearance/Glass 配置           │
└──────────────┬───────────────────────────────────────────────┘
               │ 四 AbyssTheme 装配点各外包一层 HudTheme { }（一行）
┌──────────────▼───────────────────────────────────────────────┐
│ :core:designsystem / theme/hud/  【新增独立目录，既有文件仅一处接入】│
│  HudThemeContract.kt  契约 + LocalHudTheme（新 Local）+       │
│                        HudMotion 四档 + resolveHudMotion 纯函数 │
│  HudTokens.kt         冻结色板（hud.* 语义，11 token）          │
│  HudShapes.kt         切角三档 + 六边形顶点（纯函数）            │
│  HudGlass.kt          HudGlassSpec（外观变体）+ HudGlassBottomBar│
│  HudBackground.kt     hudBackdrop()（根底色位）+ HudOverlay()   │
│  HudDecoration.kt     装饰串冻结表（不进 strings.xml）          │
│  HudTheme.kt          wrapper：仅在本子树 Provide 新 Local      │
│  HudThemeResolver.kt  只读解析（hud 令牌 or 原令牌二选一）        │
└──────────────┬───────────────────────────────────────────────┘
               │ 与现有 Local 并存，读取方二选一
   LocalColorScheme / LocalAbyssGlassPalette / Typography / Shapes ← 原样不动
   LocalHudTheme                                                       ← 新增，可选
               │
   AbyssGlassBottomBar → HUD 旁路分支（mono/cyberpunk 早退分支之后）
   TerminalScreen → AnsiHudColorTable（仅 UI 取色层换表）
   AbyssRoot → hudBackdrop() 底色位 + HudOverlay() 装饰层
```

### 2.1 `HudThemeContract`（旁路，不是覆盖）

**硬约束（隔离性的技术保证）：**

1. `LocalHudTheme` 是**新增的** `compositionLocalOf<HudThemeContract?>`，缺省 `null`；与现有 `LocalColorScheme` / `LocalAbyssGlassPalette` / `Typography` / `Shapes` 并存；**禁止**对现有 Local 做 `provides` 覆盖或对全局单例赋值（`HudThemeIsolationTest` 运行时断言 colorScheme 在 wrapper 内外同实例）。
2. `HudTheme { }` wrapper 只在本子树内提供 `LocalHudTheme`；子树内组件通过 `HudThemeResolver` 决定「读 HUD 令牌还是读原令牌」，解析器是**只读**的，不回写。
3. `enabled=false` 时 `LocalHudTheme` 提供 `null`，所有组件走原路径 —— **默认路径的代码与落地前逐字节相同**（AC-1）。
4. M3 十五级字阶、形状阶梯、`ColorScheme` 语义角色与组件契约全部保留，组件树结构零改动。
5. 既有 `designsystem` 文件接入改动两处（均为旁路分支，不改签名与既有实现）：`AbyssGlassBottomBar` 增 HUD 早退委托分支（与 mono / cyberpunk 分支同构）；`AbyssTheme` 本体**零改动**。

**装配点（四 AbyssTheme 宿主 + 壳层挂载，§5 同档纪律）：**

- `MainActivity`（主壳根 Composable，一行外包）、`PagingShellRoot`（背景宿主独立 composition）、`ComposeTabFragment`（分页 tab 宿主独立 composition）、`MpkgOpenActivity`（mpkg 打开页，`ready` 竞态门控）各外包 `HudTheme { }`；
- `AbyssRoot`：根底色位增 HUD 旁路分支（`hudBackdrop()`）+ 内容层挂载 `HudOverlay()`（与既有 HUD 覆盖层同 z 序：内容之上、底栏之下）。

**渲染共存裁决（提案未决项的落库裁定）：** mono / cyberpunk 档为整档替换、其早退分支在前 —— 两档开启时由其接管渲染，深渊 HUD 仅在默认 M3 玻璃档上生效（底色位与底栏分支均在既有分支**之后**）。该裁决只影响**渲染优先级**，任何档位值本身零读写（AC-10 不受影响）。

### 2.2 玻璃：开关不变，外观可选

| 概念 | 归属 | HUD 是否触碰 |
|---|---|---|
| 「是否启用液态玻璃 / 采样源是否在位」**开关及参数** | 既有设计选项（`effectiveBackdrop` / GlassProfile / 精调三参） | ❌ 不读、不写、不覆盖 |
| 「启用玻璃时，玻璃长什么样」**外观变体** | `HudGlassSpec`（HUD 自有） | ✅ 仅在 HUD 作用域内被选用 |

`HudGlassSpec` 冻结参数（`toBarStyle()` 以底栏既有光学基线 `resolveBarGlassStyle()` 做**乘性 copy 派生**，基线实例零改动 —— AC-11）：

| 参数 | HUD 外观变体 |
|---|---|
| 底色 | `hud.surface` @ 82% |
| blur 感知 | 更硬（×0.6 → 8.4dp） |
| lens 折射 | 开启，失真幅度 ×0.4（1dp / 4.8dp，仍复用 vendor/backdrop 真实折射管线） |
| 描边 | `hud.red` @ 55%，1dp，切角（HIGH_CONTRAST 档 2dp） |
| 叠加 | 6% 红色栅格 + 4% 扫描线（drawBehind 静态纹理） |

**动态取色的正确隔离方式（提案 v2 错误的修正）：** 不把 `dynamicColor` 强制写成 `false`。`HudTokens` **自身不消费** Material You 取色结果，HUD 作用域内固定色板；`dynamicColor` 开关保持用户原值（四装配点照常把它传给 AbyssTheme）。关闭 HUD 后动态取色立即按原值生效，无需恢复逻辑。

### 2.3 装饰文案治理（UI-001 文案预算对齐）

| 类别 | 例子 | 存放 | 进 `strings.xml` | 参与朗读 |
|---|---|---|---|---|
| 语义文案 | 「深渊 HUD」「全量动效」设置卡文案 | Kotlin 硬编码（仓内既例外观卡同款） | ❌（仓内外观文案全部硬编码） | ✅ |
| HUD 装饰 | `ZONE ACTIVE` `LINK` `NO TELEMETRY` `84 40` | `HudDecor` 冻结表 → Canvas/Compose 绘制 | ❌ | ❌ |
| 用户数据 | 温度 / 时间 / 真实任务名 | 正常数据绑定 | — | ✅ |

装饰层统一 `clearAndSetSemantics { }`、无 `contentDescription`（AC-5）。**门禁新增一条（第 21 步）**：`tools/hud_decoration_lint.py` 扫描确认 HUD 装饰串未出现在任何 `strings.xml`，且 `HudDecoration.kt` 内 `clearAndSetSemantics` 在位（与 FEAT-046 第 19 步门禁同构的三源冻结纪律）。

### 2.4 主题资产包（M3 可选，暂缓）

复用 `:core:update` 的 `abyss-patch-v1` 通道、`N-SEC-001` detached 清单签名与 fail-closed 回滚语义；写入 App 自身独立主题资源目录。**本批次按提案附录 B 未决项 3 裁决暂缓**（先内置全部资源，不发热补丁）；`HudThemeController` 的键位已预留版本语义空间。

### 2.5 参考图元素 → 应用内落点

| 参考图元素 | 应用内落点 | 本批次状态 |
|---|---|---|
| 顶部红 HUD 条 / 警示三角 | `HudOverlay` 页顶装饰条（微码 + ZONE 状态 + 警示三角 + 结构分隔线） | ✅ M1 |
| 图 1 六边形控制盘 | `HudShapes.hexagonVertices`（契约级顶点函数，绘制层消费） | ✅ 契约（组件消费随 M2） |
| 图 3 双栏信息模块 / 模式按钮 | 仪表盘 / 设置分区换肤 | ⏳ M2 全量 |
| 图 3 读数卡（`11°C`） | 仪表盘数据卡（绑定真实数据） | ⏳ M2 全量 |
| 图 2 黑留白 + 圆形图标行 | 空态 / 稀疏页换肤 | ⏳ M2 全量 |
| ANSI 终端红/青 | `N-TERM-001` VT 色板 → `AnsiHudColorTable` HUD 映射 | ✅ M1 首发页 |
| 底栏 | `HudGlassBottomBar`（低透深红 + 红描边切角 + 青指示器） | ✅ M1 |

## 3. 设计令牌规范（独立命名空间）

### 3.1 色板（`HudTokens`，仅 HUD 作用域内生效；WCAG 实测值由 HudThemeTest 钉死）

| Token | 值 | 用途 | 实测对比度 on Bg |
|---|---|---|---|
| `hud.bg` | `#0A0A0F` | 应用内全屏底 | — |
| `hud.surface` | `#14070B` | 卡片/玻璃底 | — |
| `hud.red` | `#FF2B3D` | 主强调、描边、警示 | 5.33:1（图形档） |
| `hud.redDim` | `#B31E2C` | 次级红（**仅装饰，禁承载信息**） | 2.95:1 |
| `hud.cyan` | `#00E5FF` | 进度条、选中态、数据读数 | 12.84:1 |
| `hud.amber` | `#FF8A00` | 警示三角 | 8.36:1 |
| `hud.text` | `#F2E9EA` | 正文（暖近白，非纯白） | 16.57:1 |
| `hud.textDim` | `#9A8589` | 次要信息 | 5.73:1 |
| `hud.gridLine` | `hud.red @ 6%` | 背景栅格 | — |
| `hud.scanLine` | `hud.red @ 4%` | 扫描线 | — |
| `hud.stroke` | `hud.red @ 55%` | 切角描边 | — |

**可读性硬规则：** `hud.red` 仅用于描边 / 图标 / 强调，**禁止作为正文文字色叠在红底上**；正文一律 `hud.text` on `hud.bg`（16.57:1）；`hud.cyan` / `hud.amber` 均 ≥ 4.5:1（信息层）；`hud.red` ≥ 3:1（图形档）；`hud.redDim` 仅装饰。

### 3.2 形状（独立令牌表，不注册进 M3）

- `HudShapes`：`CutSmall = 6dp`、`CutMedium = 12dp`、`CutLarge = 20dp` + 三档 `CutCornerShape` 工厂；六边形为 `hexagonVertices` 纯函数顶点（绘制层喂 Path）。
- **分工规则**：切角用于「仪表 / 控制 / 卡片 / 底栏」，M3 圆角保留给「输入 / 表单 / 弹窗」（`ModalBottomSheet` / `SegmentedButton` / `TimePicker`）。混用是刻意的，不是没做完。
- 既有 M3 形状阶梯的值**一个都不改**（M3 组件契约零改动）。

### 3.3 字阶

- 现有十五级字阶**不动**；HUD 装饰微码在绘制处用 `labelSmall` 基础上覆写 9sp + `FontFamily.Monospace`（等宽三层 micro/label/readout 的 micro 档先行落库；label 11sp / readout 14sp 随 M2 组件批次）。
- 中/英混排按「同一行不混排」处理：装饰内容走固定微码，语义内容走正常文本。

### 3.4 动效（四档，独立 pref `theme_hud_motion`）

| 档位 | 扫描线 | 警示闪 | 折射 | 重绘 |
|---|---|---|---|---|
| `FULL` | 2000ms 线性扫掠带 | 3 次 × 900ms 后停 | 开 | ≤1 invalidation/帧 |
| `REDUCED_MOTION` | 静态纹理 | 关 | 开 | 同上 |
| `STATIC` | 关 | 关 | 关 | **0 持续重绘** |
| `HIGH_CONTRAST` | 关 | 关 | 关 | 0；描边加粗至 2dp，栅格关 |

**禁止**正文区域 `infiniteRepeatable` alpha 动画；系统「减少动态效果」开启时 FULL 自动落 `REDUCED_MOTION`（`rememberReducedMotion()` 只读探测，fail-open）。解析矩阵为 `resolveHudMotion` 纯函数（单测钉死）。

## 4. 应用内页面级规格（本批次范围 + 后续批次）

| 页面 / 组件 | 主题化要求 | 状态 |
|---|---|---|
| 装配链 | 四 AbyssTheme 宿主外包 `HudTheme`；壳与 tab / 背景宿主同档 | ✅ |
| 底栏 | 玻璃开关为开（活源在位）时取 `HudGlassSpec` 外观变体（低透深红 + 红描边切角）；无活源走实底不激活玻璃；四 tab 结构不变；选中态用 `hud.cyan` 指示器（FROSTED 实心 / CLEAR 描边 —— **指示器选项本身的值不被改写**） | ✅ |
| 页面底色 / 顶条 | `hudBackdrop()`（近黑底 + 栅格 + 扫描线，单 drawBehind）+ `HudOverlay()`（微码 / ZONE / 警示三角 / 分隔线，不进无障碍树） | ✅ |
| 终端 | **首发页**：ANSI 16 色 HUD 映射（红→`hud.red`、绿→`hud.cyan`、黄→`hud.amber`、青→`hud.cyan`、黑→`hud.bg`、白→`hud.text`；亮色族同构；16-255 回落 `VtPalette` 原值），仅 UI 取色层换表，`N-TERM-001` 状态机与单元格矩阵零改动 | ✅ |
| 设置 | 「外观」分区**独立条目**：开关 + 四档动效 + 内嵌小预览卡（预览即所得，令牌同源）。与「单色 / 赛博」并列，**不互斥、不联动、不重置** | ✅ |
| M3 组件体系 | SearchBar / TimePicker / PullToRefreshBox / InputChip / TooltipBox / SegmentedButton / ModalBottomSheet / ListItem / Badge / SnackbarHost 逐一换肤 + 主题快照：`theme/hud/HudM3.kt` 归口包装（早退委托，null 路径逐参直传零漂移）；HUD 态仅注入 colors / border（形状全保 M3 —— ListItem 1.5.0 经典重载无 shape 参数，容器固定 M3 形状）；AC-9 快照 = HudM3SnapshotTest（五色板工厂冻结 + 同屏组合语义锚） | ✅ M2 全量 |
| 全局状态视图 | 加载 / 空 / 错误：Components.kt 三件套 HUD 早退分支 → `HudStateViews.kt` 切角卡（cutMedium + Surface + 1dp Stroke，feature 侧 16 处消费方零改动）；免责声明 + 新手引导：OnboardingScreen PermissionCard HUD 切角卡分支 + 30 处标题/正文 resolver 取色（hudHeadingColor / hudBodyColor）；设置页 UGRL 复读弹窗不重设（引导页为免责声明主面） | ✅ M2 全量 |
| 其他 `:feature:*` | 由 `HudThemeResolver` 统一继承；自绘图形按 `hud.*` 取色；十组件 68 处调用点（43 文件）路由至 HudM3 归口（含 Badge 语义色透传：显式传入的状态色优先于 HUD 默认） | ✅ M2 全量 |

**偏差登记：** 提案「光标改青色块」—— 仓库终端页为滚动回看式控制台（无块状光标渲染），本批次不做光标改动（保持 `N-TERM-001` 零改动红线）；后续若做行内 PTY 输入区，随 M2 批次补。

## 5. 状态与降级（独立状态机）

```
【既有配置区】—— 完全不受以下状态机影响 ——
  单色 / 赛博（ThemeFlags 互斥矩阵零改动）/ 图标 / 指示器 / 玻璃参数 /
  动态取色开关 / M3 字阶与形状阶梯

【HUD 独立区】
  theme_hud_enabled = false ──(用户打开独立开关)──> true [FULL 默认档]
        │
   ┌────┴─────────────────────────────────┐
   │ 四档动效独立切换（theme_hud_motion）    │
   │ 系统减少动态效果开启 → FULL 自动落       │
   │ REDUCED_MOTION（只读系统设置）          │
   └───────────────────────────────────────┘
   主题包校验失败/验签不过（M3 暂缓批次）──> 仅回滚 HUD 自身开关 + 提示
                              （不触碰任何既有配置）
```

**隔离判据（AC-10）：** 上述任一状态迁移后，读取既有配置区全部 key，值必须与迁移前逐字节一致。全程不请求系统级权限、不弹 Shizuku 授权。开关默认 `false`（附录 B 未决项 1 裁决），旧版本升级后无需数据迁移；未知动效值 fail-closed 回落 `FULL`（与 `CyberpunkAccent.parse` 同构）。

## 6. 性能预算

- HUD 背景层走单个 `Modifier.drawBehind` Canvas，**每屏只画一次**，不 per-item 绘制；线条 `drawLine` 直画（无 Path 重建）；静态档（STATIC / HIGH_CONTRAST）**结构性不组合** infiniteTransition —— 0 持续 invalidation（AC-4）；
- `HudOverlay` 警示闪为 LaunchedEffect 一次性 3 闪后停驻（非 infiniteRepeatable）；M1 页面装饰不含持续动画；
- 主题切换不重建 Activity，仅 `LocalHudTheme` 重组（动态 compositionLocalOf）；
- `enabled=false` 时 wrapper 为空实现，`HudOverlay`/底栏/终端映射全部 if 早退 —— **零额外绘制、零额外重组**；
- 主题包（M3 批次）解压后体积 ≤ 200KB，全矢量。

## 7. 工程门禁与验收判据

**门禁（与 CI 同源，CI 绿才合并）：**

```bash
bash tools/local_gate.sh --jvm   # 21 步 Python 门禁（本规格新增第 21 步）
bash tools/local_gate.sh         # 全量：assembleDebug + assembleRelease + test + Python 门禁
```

新增第 21 步：`tools/hud_decoration_lint.py`（HUD 装饰串零 strings.xml + 冻结表三源同值 + 装饰层语义清空在位断言；带 `--self-test` 自动入 [7] 自测基线）。

**可勾选判据（本批次已覆盖项 ✅，待排期项 ⏳）：**

- [x] `AC-1` Given `hudEnabled=false`，When 全量测试运行，Then 所有既有单测与门禁结果与本规格落地前**逐字节一致**（零回归 —— 既有路径代码零改动，`HudThemeIsolationTest` 关闭态锚点）
- [x] `AC-2` Given `hudEnabled=true`，When 读取 `HudTokens`，Then 色值与 §3.1 快照一致，且既有 `ColorScheme` / `dynamicColor` 开关值未发生任何写入（HudThemeTest 冻结快照）
- [x] `AC-3` When 扫描 `strings.xml`，Then §2.3 装饰串出现次数为 **0**，且不参与 UI 文案预算计数（第 21 步门禁 + HudThemeTest 冻结表）
- [x] `AC-4` Given `STATIC`/`HIGH_CONTRAST`，Then HUD 层结构性 0 持续 invalidation（infiniteTransition 不组合，resolveHudMotion 矩阵单测）
- [x] `AC-5` Given `HIGH_CONTRAST`，Then 对比度满足 §3.1 红线（信息层 ≥4.5:1、图形 ≥3:1），装饰层 `semantics` 树为空（`clearAndSetSemantics` + HudThemeTest 对比度矩阵）
- [ ] `AC-6`（M3 批次）Given 主题包 SHA-256 不符 / 签名校验失败，Then 仅回滚 HUD 自身开关、无部分应用、无崩溃
- [x] `AC-7` Given 应用未获任何系统级权限 / 未授权 Shizuku，When 切换主题，Then 全部应用内页面正常渲染、无权限请求弹窗（仅应用内渲染层）
- [x] `AC-8` Given `N-TERM-001` 全量单测（VtKernelTest），When 切换 `hudEnabled`，Then 全部原样全绿、单元格矩阵与状态机零改动（映射仅在 UI 取色层；AnsiHudColorTableTest 钉映射表）
- [x] `AC-9`（M2 全量）When 遍历 M3 组件清单，Then 每个组件在 HUD 下均有主题快照且无默认色残留（HudM3SnapshotTest：五色板工厂逐 val 断言 == HudTokens 冻结表 + hex 镜像；十包装件同屏组合语义锚齐全；另五组件直接 Color 注入，冻结责任在 HudTokens 冻结表 + HudThemeTest）
- [x] `AC-10`（隔离核心）When 对既有配置区做「切换前 → 切换 HUD → 切回后」快照，Then 值逐字节一致，且 `LocalColorScheme` 未被 `provides` 覆盖（独立 pref 文件物理隔离 + HudThemeIsolationTest 运行时断言）
- [x] `AC-11` Given 玻璃开关为关（无活源），Then 开启 HUD 不激活任何玻璃渲染（实底路径）；Given 玻璃开关为开（活源在位），Then HUD 仅改变外观参数（乘性 copy 派生），不改变开关值与 `AbyssGlassStyle` 既有实例（HudThemeTest 基线零改动断言）
- [x] `AC-12` When `tools/local_gate.sh` 与 CI 执行，Then 两者结果一致（同入口脚本）
- [x] `AC-13`（随发布流水线）release-notes 由发布链生成，版本号只改 `AppInfo.kt`

## 8. 合规与风险

| 项 | 处理 |
|---|---|
| **IP / 版权** | 「受赛博朋克视觉语言启发的原创 HUD」—— 不内置游戏 Logo、角色形象、原声、原 UI 截图、专辑封面、角色名。装饰串用通用战术术语（替换表见 §2.3 / `HudDecor`） |
| **第三方主题署名** | 三张参考图为快手「糖果城主题」作者展示帧，仅作配色/栅格/控件密度参考，不复制其图标与像素布局；本规格即来源说明存档 |
| **UGRL v1.0** | 主题资产随主壳分发，仍受「仅供个人学习与安全研究、禁止再分发与商业使用」约束；免责声明不因换肤改变 |
| **读数真实性** | HUD 装饰读数（`84 40`）在预览卡与装饰层明示为视觉装饰（固定微码，不绑定数据），避免与真实遥测混淆 |
| **配置迁移风险** | 独立 pref 文件 + 独立 key，不参与既有配置迁移/重置逻辑；旧版本升级后默认 `false`，无需数据迁移 |
| **与 FEAT-046 的关系** | 夜之城皮肤（整档替换）与深渊 HUD（旁路）为并行路线：渲染共存裁决见 §2.1（既有档位优先）；两者代码互不引用（S5 SkinGuard 红线双向成立） |

**装饰串替换落库值（IP 规避 + 规避文案预算）：** `ZONE ACTIVE` / `LINK` / `NODE-07` / `HANDSHAKE` / `NO TELEMETRY` / `BUFFER EMPTY` / `//SYS.ABYSS_HUD_V1` / `84 40`（全部 < 18 字符且无长文案标点 —— UI-001 预算口径下天然合规）。

## 9. 交付拆解

| 切片 | 内容 | 产出 | 验收 | 状态 |
|---|---|---|---|---|
| **M0 契约** | `theme/hud/` 八文件（契约 / 令牌 / 形状 / 装饰 / wrapper / 解析器 / 玻璃外观）+ 单测 | 纯 Kotlin + 单测（令牌快照 / 动效矩阵 / 隔离断言） | `AC-2 AC-3 AC-10`，`--jvm` 绿 | ✅ |
| **M1 首发** | `hudBackdrop` / `HudOverlay` / `HudGlassSpec` + 底栏外观变体 + 终端 ANSI 映射 + 四装配点接线 | 打开独立开关即见 2077 观感 | `AC-1 AC-4 AC-8 AC-11`，`N-TERM-001` 全绿 | ✅ |
| **M2 切片一** | 设置独立条目（开关 + 四档动效 + 内嵌预览） | 独立 pref + 设置卡 | `AC-7`；附录 B 未决项 1/2 裁决落地 | ✅ |
| **M2 全量** | 四 tab 全组件逐项换肤（十组件 68 处调用点归口 HudM3）+ 全局状态视图（三件套切角卡 + 引导页）+ M3 组件快照（AC-9）+ 等宽 label/readout 字阶（HudMono 三档 + hudMonoStyle 归口，预览卡分层消费） | 全 App 一致、无默认色残留 | `AC-5 AC-9` | ✅ |
| **M3 可选** | `theme-pack` 经 `abyss-patch-v1` 下发 / 验签 / 回滚 | 不发 APK 即可更新本套主题 | `AC-6`，CI 绿 | ⏳ 暂缓（附录 B 未决项 3） |

只做应用内独立主题的话，M0→M2 即完整交付；M2 全量批次 = 十组件归口 + 状态视图 + 引导页 + 字阶收口，版本号仍只由发布流水线改 `AppInfo.kt`。

## 附录 A 落库文件清单（本批次实际）

```
docs/abyss-specs/05-新增能力/N-UI-008-深渊HUD独立主题.md        # 本文（唯一有效版本）
core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem/theme/hud/
  HudThemeContract.kt   HudTokens.kt    HudShapes.kt
  HudBackground.kt      HudGlass.kt     HudDecoration.kt
  HudTheme.kt           HudThemeResolver.kt
core/designsystem/src/test/kotlin/com/abyss/tools/core/designsystem/theme/hud/
  HudThemeTest.kt                       # 令牌快照 / 对比度 / 动效矩阵 / 玻璃外观冻结
  HudThemeIsolationTest.kt               # AC-10 隔离运行时锚点（Robolectric + Compose）
core/designsystem/.../glass/AbyssGlassBottomBar.kt  # 仅一处接入：HUD 早退委托分支
feature/terminal/src/main/kotlin/.../terminal/AnsiHudColorTable.kt   # N-TERM-001 色表映射
feature/terminal/src/main/kotlin/.../terminal/TerminalScreen.kt     # 取色层一处换表接线
feature/terminal/src/test/kotlin/.../terminal/AnsiHudColorTableTest.kt
feature/settings/src/main/kotlin/.../settings/HudThemeSection.kt     # 控制器 + 设置卡
feature/settings/src/main/kotlin/.../settings/SettingsScreen.kt     # 外观分区独立条目接线
app/src/main/kotlin/com/abyss/tools/AbyssApplication.kt             # ServiceRegistry 装配
app/src/main/kotlin/com/abyss/tools/MainActivity.kt                 # 根 Composable 一行外包
app/src/main/kotlin/com/abyss/tools/MpkgOpenActivity.kt             # ready 门控接线
app/src/main/kotlin/com/abyss/tools/ui/AbyssRoot.kt                 # 底色位 + 挂载 + 参数
app/src/main/kotlin/com/abyss/tools/ui/paging/PagingShellRoot.kt    # 背景宿主接线
app/src/main/kotlin/com/abyss/tools/ui/paging/ComposeTabFragment.kt # tab 宿主接线
app/src/main/kotlin/com/abyss/tools/ui/paging/PagingTabContent.kt   # 双壳同构接线
tools/hud_decoration_lint.py           # 第 21 步门禁（--self-test 自入 [7] 基线）
tools/local_gate.sh                     # 20 → 21 步
.github/workflows/ci.yml                # manifests 注释对齐（同一组命令）
tools/landmarks.txt                     # 新增地标（合并静默回退守卫）
docs/abyss-specs/SPEC-INDEX.md          # 登记（规格计数 327 → 328）
```

> 既有 designsystem 文件接入改动仅一处：`AbyssGlassBottomBar` 增旁路早退分支（不改签名与既有实现）；`Theme.kt` 本体零 diff。

**M2 全量批次新增（在其上顺延）：**

```
core/designsystem/.../theme/hud/
  HudM3.kt             # M3 十组件 HUD 归口包装（早退委托 + hud*Colors 色板工厂）
  HudStateViews.kt     # 状态视图三件套 HUD 切角卡（internal）
  HudTokens.kt         # 增 HudMono 等宽三档（micro 9sp / label 11sp / readout 14sp）
  HudBackground.kt     # 增 hudMonoStyle() 公开组装器（M0 既有组装收口，视觉零变化）
core/designsystem/.../component/Components.kt
                       # 三件套（Loading/Error/Empty）HUD 早退分支（+4 import）
core/designsystem/src/test/.../theme/hud/
  HudM3SnapshotTest.kt # AC-9 主题快照（五色板工厂冻结 + 同屏组合语义锚，Robolectric）
  HudThemeTest.kt      # 增 HudMono 三档冻结断言
feature/**（43 文件）  # 十组件 68 处调用点路由 HudXxx 归口（import 换装 + 调用改名）
feature/onboarding/.../OnboardingScreen.kt
                       # PermissionCard HUD 切角卡分支 + hudHeadingColor/hudBodyColor（30 处）
feature/settings/.../HudThemeSection.kt
                       # 预览卡四处字阶分层归口（micro/label/readout 令牌同源）
```

## 附录 B 未决项（提案遗留 → 落库裁决）

1. 独立开关是否默认关闭？→ **默认 `false`**（旧版本升级无需迁移数据）。
2. 是否需要「主题预览」？→ **设置条目内嵌小预览卡**（令牌同源，不新增页面、不读写其它选项）。
3. `theme-pack` 是否允许第三方主题包？→ **暂缓整个 M3 批次**（通道白名单沿用 `ChannelPolicy` 的前置结论）。
4. 是否保留参考图里的日文装饰行？→ **不保留**（等宽英文战术术语更接近 HUD 质感，规避字体资产与版权）。
5. 切角/圆角分工（§3.2）是否接受？→ **接受**（「像不像 2077」与「M3 组件不变形」的关键取舍）。
6. 玻璃外观变体（§2.2）是否接受「开关不变、只换外观」？→ **接受**（液态玻璃选项零影响的核心约束，不放宽）。
