# N-SBAR-002 · 状态栏调整与原状态栏重叠冲突消解（SBAR-OVL）· 设计方案

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 / 缺陷根治）  
> 状态：**已实现（M0–M3 落库；真机回归 T-14~T-20 待执行，见 `QA-011`）** ｜ 优先级：**P0** ｜ 里程碑：**M3.1** ｜ 承载形态：**主壳内置 `BUILT_IN` 修订** ｜ 基线：**v0.12.128 / versionCode 297（main a99f8412）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SBAR-002` |
| 所属域 | 05-新增能力 |
| 当前状态 | 已实现（`:core:statusbar` 裁决内核与契约 v1.1.0 + `:feature:statusbar` / `:feature:disguise` Android 落地；第 28 步静态门禁已随独立门禁 PR 落地；真机回归未执行） |
| 优先级 / 里程碑 | P0 / M3.1（缺陷根治，先于 `N-SBAR-001` 真机矩阵放量） |
| 影响规格 | `N-SBAR-001`、`FEAT-049`、`ADR-021`、`DC-023`（升 v1.1.0）、`QA-011`（补 T-14~T-20）、`SHL-009`、`ARC-011`、`SEC-009`、`N-ACC-001`、`N-CMP-002`、`FEAT-030` |
| 依赖 | `ADR-001`（大内置化）、`ADR-003`（targetSdk 28）、`ADR-006`（纯 JVM 边界）、`ADR-007`（fail-closed）、`ADR-021`（诚实边界）、`SHL-009`（生效态断言） |
| 替代/修订 | 修订 `N-SBAR-001` §5.2 / §5.12 / §8.5、`ADR-021` 决策 10、`DC-023` §2/§3/§6、`FEAT-049` §2/§3、`QA-011` C 组；取代 2026-12-23 完整修复方案稿（基线 v0.12.116），差异见 §10「实施修订」；不推翻既有架构 |
| 标签 | 状态栏 · 重叠冲突 · 几何避让 · 单活所有权 · 遮罩精确化 · 读回断言 · fail-closed |

## 0. 结论先行

**根因一句话**：`FEAT-049` 的「状态栏调整」是在 `TYPE_APPLICATION_OVERLAY` 上再画一条「类状态栏」，窗口几何（`MATCH_PARENT × status_bar_height`，`y=0`）与系统状态栏**完全同区域**；修复前只靠「默认关掉时钟 / 电量」和「按常见 ROM 估算槽位画遮罩」回避，没有运行时几何裁决、没有系统图标占用区真值、没有无重叠读回断言、契约里也没有避让策略。用户一开复刻项、导入主题包、换 ROM、旋转 / 挖孔、或与 `FEAT-030` 信号伪装覆盖层同开，重叠必然复现。

**修复总纲（三层防线，缺一不可）**：

1. **不双份**：状态栏覆盖层窗口实行「单活所有权」（`OverlayOwnerGate`，进程内唯一真值，`overlap.maxOverlayOwners` 恒 1），与 `SignalOverlayService` 互斥；复刻项（时钟 / 电量 / 信号 / Wi-Fi）只有在对应系统图标被**可信隐藏**（校准遮罩或 `icon_blacklist` 读回覆盖）时才允许画。
2. **不重叠**：新增纯 JVM 几何内核 `BarGeometry`：把原状态栏占用区 `O`（左通知图标区 / 居中挖孔与时钟区 / 右系统图标区）作为禁区，「安全空档」`S` 是唯一可绘区；`BarLayout.planWithZones` 逐项剔除放不进 `S` 的内容。几何可信度分 L0–L3，**越不确定画得越少**，L2（估算）一律按 L3（未知）处理：只显示系统没有的加法项。
3. **不误判**：`OVERLAY_BAR` 的 `VerifiedAction` 换成「几何读回断言」（300 ms / 1 200 ms 两次）：挂载 + 所有权仍归本功能 + 指纹未变 + 落位不压禁区且被裁项没被画 + 遮罩只落在占用区内 + 黑名单读回覆盖。任一不满足即摘窗回滚，并自动兜底到通知行 / 小组件 / 应用内条。任何裁剪、降级、摘窗都进 `LaunchLedger` 与功能页「重叠裁决」卡，逐条人话，**绝不静默**。

**边界不变（`ADR-021`）**：不改 SystemUI、不 Root / Xposed / 系统签名、不读屏截图、不新增无障碍依赖、不新增前台服务、不新增 `BOOT_COMPLETED` 自启、不新增权限、不升 targetSdk、不引 Hilt/KSP。`:core:statusbar` 保持纯 JVM 可单测。

**验收口径**：`QA-011` 原有 T-13 只写「三个窗口互不覆盖」而无机制；本方案补上机制与 T-14~T-20 真机判据。CI 绿灯是唯一合并判决。

## 1. 问题定义与现状证据（修复前，基线 v0.12.116 实测）

### 1.1 现象与复现路径

| # | 复现 | 现象 |
| --- | --- | --- |
| P-1 | 授予悬浮窗授权 → 开「时钟」「电量」→ 一键启动 | 系统状态栏原本就有时钟 / 电量图标，覆盖层再画一份 → 同位置双重叠影 |
| P-2 | 导入一份 `1.0.0` 主题包（`features.clock/battery = true`） | 默认关闭策略被契约导入绕过，重叠立刻出现 |
| P-3 | 开「图标隐藏 → 覆盖层遮罩」 | `MASK_SLOTS` 按「常见 ROM 右侧排布」估算槽位画遮罩，ROM 图标顺序 / 间距不同 → 遮罩盖错位置、漏盖，形成色块 |
| P-4 | `color.mode = AUTO` 且未设 `tintHex` | `BarColors.resolve` 返回 `mask = null`，遮罩静默不画，UI 却显示「图标隐藏已开启」（静默降级） |
| P-5 | 居中挖孔机 / 仿 iOS 预设（时钟居中骑挖孔） | 不感知 `DisplayCutout` 与系统居中时钟，骑孔文字与硬件孔 / 系统时钟重叠 |
| P-6 | 旋转 / 分屏 / 折叠屏 / 字体密度切换 / RTL | 配置变化只重取高度重绘，几何真值未重算，落位沿用旧宽度与旧禁区 |
| P-7 | 同时开启 `FEAT-030` 信号显示伪装 | `SignalOverlayService` 与 `StatusBarOverlayService` 使用同款窗口参数，两个覆盖层窗口在同一区域叠加 |
| P-8 | 开「深渊图标」且通知小图标面也生效 | 系统小图标位与覆盖层自绘深渊图标双份 |

### 1.2 冲突分类（本方案的求解域）

| 编号 | 类别 | 说明 |
| --- | --- | --- |
| C1 | **内容重叠** | 复刻项与系统真图标同坐标双份（P-1 / P-2 / P-8） |
| C2 | **遮罩错配** | 估算遮罩与真实图标排布不符 / 遮罩色不可信（P-3 / P-4） |
| C3 | **硬件与系统区** | 挖孔、居中时钟、RTL、多窗口、折叠屏（P-5 / P-6） |
| C4 | **双覆盖层** | 两个 `TYPE_APPLICATION_OVERLAY` 窗口同区域叠加（P-7） |
| C5 | **Z 序 / 底色** | 覆盖层 Z 序在系统状态栏之下（`ADR-021` §4），OEM 不透明底色盖住覆盖层；覆盖层底色又可能盖住系统图标 |
| C6 | **契约绕过** | 导入 / 回滚 / 上一份契约把复刻项重新打开 |
| C7 | **误判成功** | `addView` 不抛异常即记「已生效」，实际重叠 |

**不在求解域**：系统状态栏本身的图标排布、SystemUI 渲染逻辑、锁屏与下拉面板头部、其它 App 看到的状态栏（`ADR-021` 已否决）。

## 2. 目标 / 非目标 / 硬约束

**目标**

- G-1 任何 ROM、任何契约来源（默认值 / 导入 / 回滚 / 上一份）下，覆盖层落位与原状态栏占用区**零相交**（可证明、可读回）。
- G-2 双覆盖层**单活**，互斥与交接有台账与人话。
- G-3 所有裁剪 / 降级 / 摘窗对用户可见、可解释，符合 `ADR-007` / `SHL-009`。
- G-4 几何与裁决是纯 JVM 可单测的；契约可导入导出、可回滚、fail-closed。
- G-5 保持既有五显示面同源、启动方式注册表、`START_STICKY` 磁盘真相源、1 个引擎 FGS 不变。

**非目标（明确不做）**

- 不修改 SystemUI、不 Root / Xposed / LSPatch / 系统签名、不使用 OEM 私有资源、不打包厂商素材。
- 不通过截图 / `MediaProjection` / 无障碍读窗口内容去「识别」系统图标区（`N-ACC-001` V4、`SEC-009`）。
- 不把覆盖层窗口层级抬到系统状态栏之上；不用 immersive 隐藏原状态栏。
- 不新增权限、不新增 FGS、不注册 `BOOT_COMPLETED`、不改 `targetSdk 28`、不引 Hilt/KSP。

**硬约束**：`AGENTS.md` 全部纪律；`:core:statusbar` 纯 JVM（禁 `Context` / `PackageManager` / Shizuku 直调）；SemVer 只走 `:core:common`；Conventional commits 中文；UI 文案中文、关键决策中文注释；`ui_token_lint` / `ui_contrast_lint` / `ui_text_budget` / `verified_action_guard` / `statusbar_scope_gate` / `pr_guard` 无新增豁免。

## 3. 坐标模型与信任分级

### 3.1 坐标系与区域定义

- **坐标原点**：覆盖层窗口左上角（`gravity TOP|START`，x / y = 0）；宽 `W`（显示宽度），高 `H`（平台状态栏高度）；单位 px，契约里的校准区用 dp。几何按**显示级事实**探测，与功能页校准标尺同一口径（两处算出同一个指纹，校准不会因 View 实测尺寸的细微差异而失效）；View 画布尺寸只参与条内排布。
- **原状态栏占用区 `O`**：由若干 `BarZone` 矩形组成，属**禁绘区**：
  - `LEADING_NOTIFICATION_ICON`：左侧通知小图标区；
  - `CENTER_CUTOUT`：`DisplayCutout` 包围矩形（API 28+ 平台真值）；
  - `CENTER_CLOCK`：居中时钟区（无挖孔真值时按估算留出）；
  - `TRAILING_SYSTEM_ICON`：右侧系统图标区（信号 / Wi-Fi / 电池 / 蓝牙 / 闹钟…）；
  - `USER_CALIBRATED`：保留值，用户校准区在契约里以上述三种 `kind` 表达、`source` 记为 `USER_CALIBRATED`。
- **安全空档 `S`**：`[0,W]×[0,H]` 减去 `O`、左右内边距（`tokens.cutout.sidePaddingDp`）与图标间距（`tokens.icons.gapDp`），得到若干贯穿整高的矩形；**全部落位只许落在 `S` 内**。
- **Z 序事实**：`TYPE_APPLICATION_OVERLAY` 覆盖层 Z 序在系统状态栏窗口**之下**（`ADR-021` §4），覆盖层像素只在系统状态栏底色透明 / 半透明处可见；重叠冲突是「视觉叠加」而非「窗口遮挡」。本方案**不做 Z 序绕过**，只保证「若可见则不重叠」。

### 3.2 几何真值信任等级（L0–L3）

| 等级 | 来源 | 允许做什么 | 采集方式（Android 侧） |
| --- | --- | --- | --- |
| **L0** 校准真值 | `USER_CALIBRATED`，用户显式确认 + 指纹全匹配 + 左右两侧齐全 | 精确避让 + 精确遮罩 | 功能页「校准状态栏占用区」拖边界，落 `overlap.calibratedZones` |
| **L1** 平台真值 | `DISPLAY_CUTOUT`（API 28+，`DisplayCutout` 包围矩形） | 精确避让；居中区由挖孔承担；**遮罩只认 L0** | `StatusBarGeometryProbe.cutoutRects()` |
| **L2** 估算 | `ESTIMATED_ROM`（无挖孔真值：API < 28 或读取失败） | **按 L3 保守处理**：只显示加法项；禁遮罩、禁复刻项 | 左 88 dp / 右 96 dp / 居中 ±28 dp（窄屏按比例收敛，两侧各 ≤ 30% 宽、居中 ≤ 15% 宽） |
| **L3** 未知 | 探测失败（`BarGeometry.unknown`） | 只显示加法项；占用区取最宽保守口径（左 112 dp / 右 120 dp） | fail-closed：不猜、不硬画、给「几何不可用」人话 |

> 设计取舍：**L2 一律按 L3 处理**。估算图标区曾被 `N-SBAR-001` FR-HID-002 明写「尽力而为，位置可能与本机不符」，把它当真值正是 P-3 的根因。平台没有公开「左右系统图标位置」的真值，所以**避让可以估算（偏保守），遮罩必须校准**。

### 3.3 几何指纹与有效期

`fingerprint = sha256(W | H | statusBarHeight | density×1000 | rotation | rtl | cutoutRects)`，**不含设备标识、不落日志**；校准区不带任何估算 / 校准成分（否则循环依赖）。`overlap.geometryTtlMs`（默认 1 500 ms，0–10 000，0 = 永不过期）到期或窗口尺寸 / 配置 / 契约变化即重探并重裁决；重探后触发一次读回断言。

## 4. 修复总架构

### 4.1 模块与依赖方向

```
:app ──► :feature:statusbar ──► :core:statusbar ──► :core:common（纯 JVM）
                 │                      ▲
                 ├──► :core:shell（VerifiedAction / ActionRunner / ShellGateway）
                 ├──► :core:designsystem（组件 / 语义色）
                 └──► （单活所有权）:feature:disguise ──► :core:statusbar
```

裁决内核全部落 `:core:statusbar`（纯 JVM）；`:feature:disguise` 为登记所有权**新增对 `:core:statusbar` 的依赖**（只依赖内核模块，feature 之间不互相依赖，零新增第三方依赖）；Android 侧只做「探测 / 挂窗口 / 读回」。

### 4.2 新增 / 改动文件清单（已落地）

| 文件 | 动作 | 职责 |
| --- | --- | --- |
| `core/statusbar/.../BarGeometry.kt` | **新增** | `RectPx` / `ZoneKind` / `GeometrySource` / `TrustLevel` / `BarZone` / `StatusBarGeometry` / `ZoneSpec` / `PlatformFacts`；`BarGeometry`：指纹、合成、禁区、安全空档、估算占用区 |
| `core/statusbar/.../OverlapResolver.kt` | **新增** | `OverlapAction` / `OverlapReason` / `OverlapDecision` / `OverlapItems`；`OverlayOwnerGate`（进程内单活闸门）；`OverlapResolver.resolve` 决策纯函数（唯一裁决出口） |
| `core/statusbar/.../StatusBarContract.kt` | 改 | v1.1.0：`OverlapMode` / `ZoneSpec` / `OverlapConfig` 与顶层 `overlap` 键；迁移桥；跨字段校验；`validateStatusBarContract(contract, geometryFingerprint)` |
| `core/statusbar/.../BarLayout.kt` | 改 | `planWithZones(..., forbidden)`：只在安全空档排布，放不下的项进 `blocked` |
| `core/statusbar/.../BarContent.kt` | 改 | `BarContentBuilder.buildEffective(contract, snapshot, decision)`：按裁决后的开关构建 |
| `core/statusbar/.../IconBlacklist.kt` | 改 | `requiredIconFor` / `requiredIconForKey`；`IconBlacklistReadback.coversOf` |
| `core/statusbar/.../LaunchMethods.kt` | 改 | `ProbeKind.OVERLAY_GEOMETRY` / `OVERLAY_OWNER_FREE`；`SCOPE_OVERLAY.invalidatedBy` 增「几何与重叠裁决失效」「覆盖层所有权被占用」；`ProbeReasons.OVERLAY_OWNER_BUSY` |
| `core/statusbar/.../LaunchLedger.kt` / `LaunchOrchestrator.kt` | 改 | `LaunchSummary.overlap` / `recordOverlap`；`OverlayGateProbe` + `planLaunch` ⓪ 所有权与几何闸门 |
| `feature/statusbar/.../StatusBarGeometryProbe.kt` | **新增** | Android 侧几何探测（状态栏高度 / 显示宽度 / 密度 / RTL / 旋转 / `DisplayCutout`） |
| `feature/statusbar/.../StatusBarOverlapGuard.kt` | **新增** | 单活所有权登记、几何 TTL / 指纹重探、裁决缓存、`beginAttach` / `verifyOverlap` / `endAttach`、显式交接 |
| `feature/statusbar/.../StatusBarOverlayService.kt` | 改 | 挂窗前过闸门；DROP 即摘窗兜底；配置变化重探重裁决；300 / 1 200 ms 读回 |
| `feature/statusbar/.../BarRenderer.kt` | 改 | `draw(...)` 接 `OverlapDecision`：遮罩只画可信矩形、落位只进安全空档；删除 `MASK_SLOTS` 估算直画；`minimalItems` 最小占用量测 |
| `feature/statusbar/.../StatusBarLaunchController.kt` | 改 | `OVERLAY_BAR` 改为独立 `VerifiedAction`（几何读回 + 摘窗回滚）；`planLaunch` 传闸门探测；探测卡同口径 |
| `feature/statusbar/.../StatusBarPrefs.kt` | 改 | `overlay_owner` / `geometry_cache` / `overlap_reasons`（非契约）；迁移结果落盘并回显 |
| `feature/statusbar/.../StatusBarTuningScreen.kt` / `StatusBarCalibration.kt` | 改 / **新增** | 「重叠裁决」卡（逐条人话 + 去校准 / 清除校准 / 交接）；校准对话框；避让策略随图标隐藏模式 |
| `feature/statusbar/.../StatusBarTuningWidgets.kt` | 改 | 应用内实时条走同一渲染入口（传「无占用区」裁决） |
| `feature/disguise/.../SignalOverlayService.kt` + `build.gradle.kts` | 改 | 挂窗前抢占所有权（状态栏覆盖层同步让贤）、摘窗释放、在屏事实位 |
| `tools/statusbar_overlap_gate.py` / `local_gate.sh` | **新增** / 改（独立门禁 PR） | 第 28 步静态门禁 O1–O6 + 自测 |

### 4.3 数据流（裁决插入点）

```
StatusBarGeometryProbe（Android） ──► StatusBarGeometry（zones / trust / fingerprint）
契约 v1.1.0（overlap 节）────────────┐
OverlayOwnerGate / icon_blacklist 读回 ┴─► OverlapResolver.resolve(...)   ← 纯 JVM，唯一裁决出口
                                                 │
                 OverlapDecision（action / effectiveFeatures / blocked /
                                 maskRects / drawSkin / reasons / forbidden）
                        │
        ┌───────────────┼────────────────┬──────────────────┐
        ▼               ▼                ▼                  ▼
 BarContentBuilder  BarRenderer     StatusBarOverlapGuard   LaunchLedger
 （裁决后内容）     （遮罩 / 落位） （读回断言 / 摘窗回滚）   （人话进台账与功能页）
```

**关键纪律**：裁决在 `addView` **之前**、在 `BarContentBuilder` **之前**；渲染器不再直接读 `contract.features` / `contract.iconHiding` 决定「画不画」，只消费 `OverlapDecision`。通知行 / 小组件不在状态栏区域，仍按契约全量构建（只读裁决给出的 `drawSkin` 等标志位，不裁项）。

## 5. 冲突消解决策表 ★核心

### 5.1 输入 / 输出

**输入**：`StatusBarContract`（含 `overlap`）、`StatusBarGeometry`、`OverlayOwnerState`（`NONE / SBAR_TUNING / SIGNAL_DISGUISE`）、`IconBlacklistReadback`、信号显示伪装在屏事实位、落位输入 `OverlapItems`（null = 只做功能级裁决）。

**输出**：`OverlapDecision`

```
data class OverlapDecision(
    val action: OverlapAction,              // KEEP_OVERLAY / DEGRADE_TO_SAFE / DROP_OVERLAY
    val effectiveFeatures: FeatureFlags,    // 裁剪后的功能开关（只影响本帧绘制，不回写契约）
    val allowedPlacements: List<BarPlacement>,
    val blocked: List<Pair<BarItemKey, OverlapReason>>,
    val maskRects: List<RectPx>,            // 仅 MASK + L0 校准区 + 颜色可信时非空
    val drawSkin: Boolean,                   // R5：皮肤底色许可位
    val reasons: List<OverlapReason>,       // 人话 + 技术 detail
    val geometryFingerprint: String,
    val forbidden: List<RectPx>,            // 本帧禁区（渲染器排布的唯一依据）
    val trust: TrustLevel,
)
```

> `effectiveFeatures` 是**帧内裁决**，不写回 `contract_json`：契约是用户配置真相源，裁决是运行时事实；二者分开才能「回滚上一份」与如实展示。

### 5.2 规则（按优先级，fail-closed）

| 规则 | 内容 |
| --- | --- |
| **R0 单活所有权** | 信号显示伪装占用所有权（或在屏）→ `DROP_OVERLAY`「信号显示伪装已占用状态栏覆盖层，已改用其它显示面」；覆盖层不进尝试序列，其余显示面照常。提供显式「交接」：先请信号伪装让贤，读回所有权为空且其覆盖层不在屏后才挂本功能（任何一步不成立即不挂） |
| **R1 几何可信度闸门** | L2 强制按 L3 处理；L2 / L3 → 禁复刻项、禁遮罩、禁皮肤底色，只留加法项并逐条说明「已按最保守方式只显示加法项」；几何不可用直接 `DROP_OVERLAY` |
| **R2 严格避让（默认）** | `forbidden = BarGeometry.forbidden(geometry)`；`BarLayout.planWithZones` 只在安全空档排布，放不下的项进 `blocked` 并逐条记「安全空档过窄（合计约 N dp），放不下「网速」」 |
| **R3 复刻项许可** | 复刻项 `CLOCK / BATTERY / SIGNAL / WIFI` 仅当对应系统图标被可信隐藏才允许：① `MASK` 且校准遮罩盖住了对应占用区（时钟认居中区，无居中区才认左侧区；其余认右侧区）；② `BLACKLIST` 且 `icon_blacklist` 读回**覆盖**契约点名的全部图标。否则一律裁掉，逐条人话「系统状态栏右侧已有信号图标，已不画自绘「信号格」」 |
| **R4 遮罩精确化** | 遮罩只能画 `OverlapDecision.maskRects`（来自 L0 校准区）；删除 `MASK_SLOTS` 估算直画。无 `tintHex` 或未校准 → 不画遮罩并给人话（修 P-4 静默）；`allowMaskFallback` 只改变人话（「已改为严格避让」/「本次不画遮罩与复刻项」），不自动切换模式 |
| **R5 皮肤底色** | `drawSkin` 仅在 L0 / L1 且 `overlap.skinOnUnsafeZone = false`（默认）时为真；请求在非安全区画底色一律拒绝并给人话。**本仓渲染器没有「整条底色」**（皮肤 = 图标样式，落在各自落位里，天然受 R2 约束），所以该位目前无绘制消费点，保留为裁决输出与读回依据（见 §10 修订 8） |
| **R6 通知小图标 / 自绘图标** | 通知小图标位正在显示深渊图标时，覆盖层自绘 `ABYSS_ICON` 默认裁掉；`AbyssIconSlot.BOTH` 是显式两处，保留并标注「是你的显式选择」 |
| **R7 指纹 / TTL 变化** | 窗口尺寸 / 配置 / 契约变化或 TTL 到期 → 作废当前裁决 → 重探 → 重裁决 → 触发读回；读回不一致即摘窗回滚（不硬画旧帧） |
| **R8 无可用安全区** | 安全空档放不下任何内容 → `DROP_OVERLAY` → 沿用 `planLaunch` 自动兜底到通知行 / 小组件 / 应用内条；摘窗走回滚，人话「全部内容都放不进安全空档（合计约 N dp），覆盖层未启动」 |
| **R9 人话与审计** | 每条裁剪 / 降级 / 摘窗都有 `OverlapReason(message, detail)`：全部进诊断（不含设备标识）并落 `overlap_reasons` 供功能页回显；`verify = { true }` 与空 `onFailure` 由 `verified_action_guard` 禁止 |

### 5.3 决策表（信任 × 模式）

| `trust` | `STRICT_AVOID`（默认） | `MASK` | `BLACKLIST` |
| --- | --- | --- | --- |
| **L0** | 复刻项全裁；加法项落 `S` | 遮罩 = 校准区；遮罩色可信 → 允许对应复刻项落在 `S` | 读回覆盖 → 允许对应复刻项落在 `S` |
| **L1** | 复刻项全裁；加法项落 `S`（居中区由挖孔承担） | 无校准区 → 不画遮罩，人话提示先校准 | 读回覆盖 → 允许对应复刻项落在 `S`（系统设置读回与几何无关） |
| **L2（视为 L3）** | 只留加法项 | 拒绝遮罩，人话「几何不足信」 | 复刻项仍不放行（几何不足信时不画自绘图标） |
| **L3** | 同上 | 拒绝 | 同上 |

**动作映射**：`KEEP_OVERLAY` = 无裁剪无降级；`DEGRADE_TO_SAFE` = 保留窗口但有裁项 / 几何不足信 / 遮罩降级；`DROP_OVERLAY` = R0 / R7 不一致 / R8 → 摘窗 + 兜底。

### 5.4 功能项 → 复刻 / 加法分类

| 功能 | 类别 | 对应 `SystemIconId` | 说明 |
| --- | --- | --- | --- |
| `CLOCK` | 复刻 | `CLOCK` | 日历 / 第二时区作为附随文本同样落 `S` |
| `BATTERY` | 复刻 | `BATTERY` | `BatteryStyle.HIDDEN` 不算复刻 |
| `IconSlot.SIGNAL` / `IconSlot.WIFI` | 复刻 | `MOBILE` / `WIFI` | 装饰信号格 / Wi-Fi 弧（修复前无条件绘制，是 P-1 之外的第二个重叠源） |
| `ABYSS_ICON` | 半复刻 | 通知小图标面 | 受 R6 约束 |
| `NET_SPEED` / `LYRICS` / `CUSTOM_TEXT` / `METRICS` | 加法 | 无 | 系统没有，落 `S` |
| `BAR_SKIN` | 装饰 | 无 | 受 R5 约束 |
| `ICON_HIDING` | 裁决输入 | `iconHiding.systemIcons` | 不再是「画遮罩」的直连开关，而是 `OverlapResolver` 的输入 |

### 5.5 双覆盖层所有权协议

- `OverlayOwnerGate`：进程内 CAS（`tryClaim` / `release` / `revoke`），`NONE / SBAR_TUNING / SIGNAL_DISGUISE` 三态；`observe` 把变化落到 pref `overlay_owner`（跨进程读回）；`noteSignalDisguise` 另记信号伪装在屏事实位（双重读回）。
- **优先级**：信号显示伪装优先。信号伪装挂窗时 `revoke()`，状态栏覆盖层在同步回调里先释放所有权再摘窗（信号伪装随后登记，两个窗口永不叠加）；状态栏覆盖层**不能抢**，只能走显式交接。
- 状态栏覆盖层申请顺序：所有权 CAS → 探测 → 功能级裁决 → 最小占用量测 → 落位级裁决 → `addView` → 300 / 1 200 ms 读回；失败即 `endAttach`（摘窗、清所有权、落原因）。
- **预留**：进程重建后 pref 仍写着信号显示伪装、记录在 10 s 内且进程内无人持有 → 不抢占，2 s 后复核（避免重启瞬间双窗口叠加）。记录带落盘时刻、到期自愈：信号伪装的摘窗在引擎不在屏时无人落盘，旧值若不过期会永久拦住覆盖层。预判失误也不会双窗口 —— 信号伪装回来时先请本功能让贤。
- 「交接」是显式用户动作：功能页「切换到状态栏调整覆盖层」→ `handoffFromSignalDisguise()` → 再走本功能启动；任一步失败即提示，不叠加。

### 5.6 遮罩与黑名单精确化

- `drawMask` 只消费 `decision.maskRects`；`MASK_SLOTS` / `ICON_MASK_DP` 估算逻辑已删除。`BarColors.resolve` 的「AUTO 且无 `tintHex` → `mask = null`」语义保留，但由 R4 转成**显式人话**，不再出现「开关开了但没画」。
- `IconBlacklistReadback.coversOf(raw, required)`：覆盖层口径只要求契约点名的图标都在读回值里；黑名单显示面自身仍要求读回与期望**完全相等**（`matches`）。`icon_blacklist_previous` 恢复链不变。

## 6. 数据契约修订（DC-023 → v1.1.0）

### 6.1 新增顶层键 `overlap`（第 11 个，必填）

```json
"overlap": {
  "mode": "STRICT_AVOID",
  "allowMaskFallback": false,
  "skinOnUnsafeZone": false,
  "geometryTtlMs": 1500,
  "maxOverlayOwners": 1,
  "calibratedZones": []
}
```

| 字段 | 类型 | 边界 / 默认 | 说明 |
| --- | --- | --- | --- |
| `mode` | enum | `STRICT_AVOID`（默认）/ `MASK` / `BLACKLIST` | 避让策略；功能页里随「图标隐藏」的模式，不单独可选 |
| `allowMaskFallback` | bool | `false` | 遮罩不可用时的人话口径（「已改为严格避让」/「本次不画」），不改变行为 |
| `skinOnUnsafeZone` | bool | `false` | 是否请求在非安全区画整条皮肤底色（默认否；请求即被 R5 拒绝并说明） |
| `geometryTtlMs` | long | 0–10 000，默认 1 500 | 几何缓存有效期；到期必须重探 |
| `maxOverlayOwners` | int | **恒 1** | 状态栏覆盖层窗口单活所有权 |
| `calibratedZones` | `[ZoneSpec]` | 默认空 | `{ kind, startDp, endDp, geometryFingerprint }`；须同时含左侧区与右侧区，居中区可选 |

### 6.2 兼容与迁移（fail-closed）

- 版本号 `1.0.0 → 1.1.0`，主版本仍为 1（`STATUS_BAR_CONTRACT_MAJOR` 不变）。
- **旧文档（1.0.x）**：预检到 10 个旧键齐全且无 `overlap` 时走迁移桥 —— 补 `OverlapConfig` 再严格反序列化，`mode` **随原图标隐藏模式派生**（遮罩 → `MASK`、黑名单 → `BLACKLIST`、其余 → `STRICT_AVOID`），返回 `ContractDecode.Ok(contract, migrated = true)`；`StatusBarPrefs.read` 把迁移结果落盘并在功能页回显一次「已从旧版配置补齐避让策略」（原 1.0.x 进「上一份」槽位可回滚）。
- **迁移不是静默降级**：未知键、坏 JSON、坏版本、未知枚举照旧拒绝；`overlap` 节里出现未知子键同样拒绝。
- `geometry_cache` / `overlay_owner` / `overlap_reasons` 不进导入导出、不进回滚。

### 6.3 新增跨字段校验（`validateStatusBarContract`）

1. `maxOverlayOwners != 1` → 拒绝「状态栏覆盖层只能单活」。
2. `geometryTtlMs` 越界 → 拒绝。
3. `mode = MASK` 但 `iconHiding.mode != OVERLAY_MASK`、`mode = BLACKLIST` 但 `iconHiding.mode != SHIZUKU_BLACKLIST` → 拒绝；`BLACKLIST` 未选图标 → 拒绝。
4. `MASK` 且 `tokens.color.tintHex == null` → 拒绝（沿用既有「遮罩模式必须有染色」）。
5. `calibratedZones`：`startDp < endDp`、不越界（`CALIBRATED_ZONE_MAX_DP = 4096`）、互不重叠（相接合法）、指纹为 64 位十六进制、种类限于左 / 中 / 右、**须同时含左侧区与右侧区**。
6. `validateStatusBarContract(contract, geometryFingerprint)`：功能页写契约时传入当前指纹，任一校准区对不上即拒绝「校准区与当前显示几何不匹配，请重新校准」；导入 / 回滚拿不到指纹时只做结构校验，运行时 `BarGeometry.compose` 对指纹不符的校准区一律不采用。

### 6.4 存储槽位（`StatusBarPrefs`）

| 槽位 | 键 | 说明 |
| --- | --- | --- |
| 覆盖层所有权 | `overlay_owner` | 单活 CAS 的持久化读回；停止 / 回滚即清 |
| 几何缓存 | `geometry_cache` | 仅最近一次探测结果（指纹 / 可信度 / 尺寸），**非契约**，重启重探 |
| 裁决人话 | `overlap_reasons` | 最近一次裁决的人话（≤ 24 条），供功能页 `ON_RESUME` 回显 |
| 既有 | `contract_json` / `previous_json` / `enabled` / `active_surfaces` / `tile_added` / `icon_blacklist_previous` | 语义不变 |

## 7. Android 落地实现要点

### 7.1 `StatusBarGeometryProbe.kt`

- 状态栏高度取平台 `status_bar_height`（取不到按 24 dp，与覆盖层窗口参数同源）；显示宽度 API 30+ 取 `maximumWindowMetrics`，之前取显示度量。不取 View 实测尺寸（理由见 §3.1）。
- `DisplayCutout` 包围矩形（API < 28 或读取失败 → null = 未知，无挖孔 → 空表 = 已知没有，二者语义不同）；RTL、旋转、密度进指纹。
- 任何一步抛错 → L3，附注「几何探测失败」，**不猜尺寸**。不读屏、不读通知内容、不申请新权限。

### 7.2 `StatusBarOverlapGuard.kt`

- `beginAttach`：预留复核 → 所有权 CAS → 探测 → 裁决 → `BarRenderer.minimalItems`（与瞬时读数无关的最小占用量测：网速取最小典型行、监控取占位）→ 落位级裁决 → `DROP` 即不挂窗。
  > R8 用最小占用量测而不是「此刻的内容」：空闲时网速恰好无读数不该把覆盖层判死。
- `verifyOverlap`：① 窗口已挂载 ② 所有权归本功能且信号伪装不在屏 ③ 指纹未变（TTL 内沿用快照，过期就地重探比对）④ 落位不压禁区且被裁项没被画（渲染器每帧 `noteFrame` 回报）⑤ 遮罩 ⊆ 占用区且染色可信 ⑥ 黑名单读回覆盖。任一不满足返回 null（绝不猜）。
- `revalidate`：重探重裁决；`DROP` 时摘窗并回调引擎兜底。`endAttach`：释放所有权、落「裁决全貌 + 回滚原因」。

### 7.3 `StatusBarOverlayService.kt` / `SignalOverlayService.kt`

- 挂窗前闸门：`Settings.canDrawOverlays` → `beginAttach`；`DROP_OVERLAY` 即 `fallbackAfterDrop`（摘覆盖层 → 通知行 → 小组件 → 都没有则总开关关闭并落回滚说明）。
- 配置变化 / 窗口尺寸变化：`updateViewLayout` + `revalidate`；绘制前 `decisionForDraw`（未持有所有权或未裁决 = 不画）；采样节拍驱动 `refreshIfExpired`。
- `addView` 成功后 300 / 1 200 ms 读回（磁贴入口 / 进程重建没有启动控制器，这次断言是它们唯一的生效态证据）；不一致即摘窗回滚。
- `SignalOverlayService`：挂窗前 `revoke()` 再 `tryClaim(SIGNAL_DISGUISE)`（被占且不让 → 不启动并说明）；摘窗释放所有权。

### 7.4 `BarRenderer.kt` / `BarLayout.kt`

- `BarLayout.planWithZones`：无禁区时与 `plan()` 逐位一致；有禁区时 trailing 从最右安全空档右缘起排、leading 从最左安全空档左缘起排、居中时钟取包含条中心的最宽空档（否则最宽）、跑马灯取剩余跨度；放不下的项进 `blocked`。
- `BarRenderer.draw(…, decision)`：`layout` 只认 `decision.effectiveFeatures` / `blockedKeys` / `forbidden`；`drawMask` 只画 `decision.maskRects`。应用内实时条传 `OverlapDecision.unrestricted(contract)`（无占用区，全量放行）。

### 7.5 `StatusBarLaunchController.kt`

- `planLaunch` ⓪：`OverlayGateProbe(ownerFree, geometryReady)` 作为独立前置检查（不抢在权限 / 探测之前短路其它能力检查）；未探测即「状态栏覆盖层所有权未探测」。
- `OVERLAY_BAR`：`apply = 挂窗`、`verify = StatusBarOverlapGuard.verifyOverlap`、`rollback = endAttach + 清显示面标记 + 必要时停引擎`；回滚人话取裁决卡最后一条原因。

### 7.6 功能页（`FEAT-049` §2 区块 4 之后）

- 「重叠裁决」卡：几何可信度 + 指纹前 8 位、最近一次裁决逐条人话（摘窗类错误色 / 裁项类警告色）、「去校准」「清除校准」；所有权被信号显示伪装占用时出现「切换到状态栏调整覆盖层」。
- 「校准状态栏占用区」对话框：全屏 Dialog 只占状态栏以下，真实状态栏可见；贴着状态栏铺一把标尺，拖 4 条边界对齐系统图标；中间区可开关；窗口比显示窄时提示标尺只按比例示意。打开前若引擎在跑先「全部关闭」。
- 诚实边界声明补一句「与原状态栏图标重叠时避让或改用其它显示面」（并入既有 `keep-text` 声明，不新增豁免）。

## 8. 生效态断言、回滚与零残留（SHL-009）

`OVERLAY_BAR` 的 `VerifiedAction` 三段：

| 段 | 内容 |
| --- | --- |
| `apply` | `markSurface` + `ensureEngine`（引擎在 `attachOverlay` 里走 `beginAttach`：所有权 → 探测 → 裁决 → `addView`） |
| `verify`（300 ms / 1 200 ms 两次） | `verifyOverlap` 六项（§7.2）；任一不满足 → 判失败 |
| `rollback` | `endAttach`（摘窗 → 清所有权 → 落原因）→ 清显示面标记 → 无显示面时停引擎；`planLaunch` 自动兜底到非覆盖层显示面 |

**零残留**：窗口、所有权、系统 secure 设置、契约、通知 / 小组件 / 磁贴终态都必须可追溯。「命令没报错」与「addView 不抛」永远不算成功。

## 9. 门禁 / 测试 / 验收

### 9.1 纯 JVM 单测

退出判据：`:core:statusbar:test` 156 例 + `:feature:statusbar:testDebugUnitTest` 6 例全绿；任何「已生效」在单测层来自显式读回值，禁 `verify = { true }`。

| 测试类 | 增量 | 断言要点 |
| --- | --- | --- |
| `BarGeometryTest`（新） | 49 | 矩形相交（边相接不算）/ 安全空档切割 / RTL / 旋转与密度指纹 / L0–L3 × 三模式 × 有无黑名单读回 / R0 单活 / R7 指纹漂移 / R8 无安全区 / `OverlayReason` 人话 |
| `OverlapResolverTest`（新） | 14 | 复刻项许可、遮罩色不可信、无 tint 不再静默、`effectiveFeatures` 不回写契约、读回覆盖口径 |
| `StatusBarContractTest` | +5（26 → 31） | 1.0.x 迁移桥（含 `migrated` 标志与模式派生）/ 未知 `overlap` 子键拒绝 / 跨字段校验 / 校准区越界与指纹不匹配 / 1.1.0 往返 |
| `LaunchOrchestratorTest` | +7（15 → 22） | 所有权占用与几何不可用进过滤顺序、`DROP_OVERLAY` 走兜底、台账人话 |
| `KernelMathTest` | +6（27 → 33） | `planWithZones` 剔除、跑马灯收窄、落位 |
| `CalibrationDraftTest`（`:feature:statusbar`，新） | 6 | 校准草稿任意输入归一后合法（400 组随机）、取整只宽不窄、旧校准沿用 |

### 9.2 静态门禁（`tools/statusbar_overlap_gate.py`，第 28 步，独立门禁 PR）

| 规则 | 守什么 |
| --- | --- |
| O1 诚实文案 | 复用 S1 词表扩到 `feature/disguise`：不得出现「修改 / 接管 / 替换系统状态栏」肯定表述 |
| O2 单活登记 | 全仓 `TYPE_APPLICATION_OVERLAY` 构造点必须经 `OverlayOwnerGate` 登记 |
| O3 裁决归口 | `BarRenderer` / `BarContentBuilder` 不得直接读 `contract.features` / `contract.iconHiding` 决定绘制 |
| O4 几何读回 | `OVERLAY_BAR` 的 `VerifiedAction` 引用 `StatusBarOverlapGuard.verifyOverlap` |
| O5 常量同源 | `STATUS_BAR_CONTRACT_MAJOR == 1`、`maxOverlayOwners == 1`、`geometryTtlMs` 边界与 `TokenBounds` 同源；`geometry_cache` 不进导入导出路径 |
| O6 自测 | `--self-test` 33 例（要求 ≥ 12），登记进 `local_gate.sh` 自测基线 |

`tools/local_gate.sh` 27 → 28 步已随独立门禁 PR 落地（业务 PR 不夹带门禁改动，与 `N-SBAR-001` §8.2 同款做法）。自测 33 例之外另做五类真实回退的变异验证，逐一被拦：渲染器直读契约开关（O3）、伪装侧不登记所有权（O2）、单活所有者数被改（O5）、覆盖层读回换成常量真（O4）、伪装模块文案冒称（O1）。

### 9.3 真机验收（`QA-011` C 组补 T-14~T-20）

| 编号 | 场景 | 通过判据 |
| --- | --- | --- |
| T-14 | 默认契约 + 悬浮窗授权启动 | 右侧无双份电池 / 信号 / Wi-Fi；网速只出现在安全空档；功能页「重叠裁决」逐条人话 |
| T-15 | 导入 1.0.x 主题（`clock/battery = true`） | 迁移提示可见；复刻项被裁并标注原因；不重叠，当前配置不被静默改写 |
| T-16 | `MASK` + `tintHex` + 校准；再切 `AUTO` 无 tint | 遮罩矩形与实际系统图标区一致（人工核对）；无 tint 时有「不画遮罩」人话，无静默 |
| T-17 | `BLACKLIST` + Shizuku；再制造读回不一致 | 读回覆盖才画复刻项；不一致自动回滚、不画、台账「已回滚」 |
| T-18 | 旋转 / 分屏 / 折叠 / RTL / 字体密度切换 | 指纹变化触发重探 + 读回；全程无重叠、无旧帧闪现；校准失效提示 |
| T-19 | 与 `FEAT-030` 信号显示伪装同开 + 显式交接 | 单活所有权生效，另一路走通知 / 小组件；交接后零双窗口；`T-13` 回填为通过 |
| T-20 | OEM 不透明底色 ROM | 覆盖层被盖住时如实标注，不出现「已修改系统状态栏」类文案，且不做 Z 序绕过 |

## 10. 实施修订（与 2026-12-23 方案稿的差异）

方案稿先于实现，落地时按实测收敛。以下差异均已落代码并写进本规格，方案稿原口径不再有效：

| # | 方案稿口径 | 实施口径 | 理由 |
| --- | --- | --- | --- |
| 1 | `H = max(status_bar_height, statusBars.top)`，读 `WindowInsets` | 宽取显示宽度、高取平台 `status_bar_height`，不依赖 View 实测尺寸；**未接 `WindowInsets`** | 覆盖层窗口的 insets 口径与宿主窗口是否一致尚无真机证据（方案稿风险登记第一条）；未验证前不拿它当真值。T-18 验证后再接 |
| 2 | 指纹含 `topInset` / `multiWindow` / `scaledDensity` / 估算与校准区 | `W | H | 状态栏高度 | 密度 | 旋转 | RTL | 挖孔矩形` | 校准区自身的指纹依赖指纹（含进去即循环依赖）；多窗口由窗宽直接体现 |
| 3 | L0 = 校准区指纹匹配 | L0 还须**左右两侧齐全**且全部指纹一致；居中区可选 | 只校准一侧无法保证另一侧不重叠 |
| 4 | 遮罩：`MASK + L0/L1` | 遮罩只认 L0 校准区；L1 挖孔真值只用于避让 | 挖孔矩形是「孔在哪」，不是「时钟 / 图标在哪」；拿它当遮罩仍是估算当真值 |
| 5 | L2 / L3「只画加法项且限制在中间空档」 | 加法项落在全部安全空档（左中缝、中右缝） | 居中区两侧都是空档，不必只留一条 |
| 6 | R8 按「全部 placement 被裁」判定 | 用**最小占用量测**（与瞬时读数无关）判定 | 空闲时网速恰好无读数不该把覆盖层判死 |
| 7 | `allowMaskFallback=false` 时不做自动降级到别的模式 | 两种取值行为相同（不画遮罩），只改变人话 | 行为本就没有「切模式」，差别只在怎么说 |
| 8 | `drawSkin` 受裁决 → 渲染器画 / 不画底色 | 本仓渲染器没有整条底色；`drawSkin` 由裁决产出并受 R5 拒绝约束，**无绘制消费点** | 皮肤 = 图标样式，落在各自落位里，天然受 R2 约束；不为此凭空造一条底色 |
| 9 | 覆盖层与黑名单面都用 `matches` 完全相等 | 覆盖层用 `coversOf`（点名图标都在读回值里）；黑名单面仍 `matches` | ROM 可能往 `icon_blacklist` 追加系统项，完全相等会把「其实已隐藏」误判成「未隐藏」而多裁 |
| 10 | `STATUS_BAR_SKIN` 装饰项不在复刻表 | `SIGNAL` / `WIFI` 装饰格列入复刻表 | 修复前信号格 / Wi-Fi 弧无条件绘制，是独立的重叠源 |
| 11 | 校准 = 手动框选；避让策略独立可选 | 校准 = 在标尺上拖 4 条边界；`overlap.mode` 随「图标隐藏」模式联动 | 契约校验要求两者一致，不该让用户在两处各选一遍 |
| 12 | 迁移桥补默认 `OverlapConfig()` | 迁移时 `mode` 随原图标隐藏模式派生 | 旧版遮罩 / 黑名单用户升级后不被降成严格避让 |
| 13 | `:feature:disguise` 不改依赖 | 新增 `implementation(project(":core:statusbar"))` | 单活闸门须是进程内唯一真值，只能放纯 JVM 内核里共享 |

## 11. 里程碑与提交拆分

| 阶段 | 内容 | 状态 |
| --- | --- | --- |
| **M0 契约与纯 JVM 内核** | `DC-023` v1.1.0 + `BarGeometry.kt` + `OverlapResolver.kt` + `planWithZones` + `covers` + 单测 | 已完成 |
| **M1 严格避让 + 单活所有权** | `StatusBarGeometryProbe` / `StatusBarOverlapGuard` / 两个 OverlayService 所有权登记 / `OVERLAY_BAR` 几何读回 / `planLaunch` ⓪ | 已完成 |
| **M2 遮罩与黑名单精确化 + 校准** | `maskRects` 认校准区、`coversOf`、L0 用户校准、功能页「重叠裁决」卡 | 已完成 |
| **M3 门禁 / 真机 / 文档** | 第 28 步 `statusbar_overlap_gate.py`（独立门禁 PR）、`QA-011` T-14~T-20、`SPEC-INDEX` / `FEAT-049` / `ADR-021` 联动 | 门禁与文档已完成；真机待执行 |

**提交纪律**：Conventional commits + 中文描述；完成一部分即写入仓库；CI 红灯不合并；「业务 PR 未改门禁」由独立的门禁 PR 承担。

## 12. 风险登记与被否决方案

| 风险 | 等级 | 处置 |
| --- | --- | --- |
| 覆盖层窗口的 `WindowInsets` 口径未验证 | 高 | 暂不采信 insets（修订 1）；T-18 / T-20 真机验证后再接 |
| OEM 状态栏图标排布不公开 | 高 | L2 强制按 L3；L0 校准由用户显式确认并绑定指纹，指纹不符即作废 |
| 估算占用区偏宽导致默认网速行放不下 | 中 | 如实降级到通知行 / 小组件并给人话；校准后按实际空档排布 |
| 遮罩底色取样 | 中 | 只信 `tintHex`；禁止读屏 / 截图；盖错即不画 + 人话 |
| 契约兼容（1.0.x 存量主题） | 中 | 显式迁移桥 + `migrated` 回显；未知键仍拒绝；`previous_json` 可回滚 |
| 双窗口交接空窗 | 低 | 先撤后挂 + 读回窗口内不画复刻项；交接失败回退原状 |
| 功耗 | 低 | 几何重探只在指纹 / 配置变化或 TTL 到期（由既有采样节拍驱动，不额外轮询） |

| 被否决方案 | 原因 |
| --- | --- |
| 截图 / `MediaProjection` / 无障碍识别系统图标区 | `N-ACC-001` V4 红线、`SEC-009` 数据最小化 |
| 抬高 overlay 层级到系统状态栏之上 | 需系统签名 / 私有 API，撞 `ADR-021` 能力边界 |
| immersive 隐藏原状态栏 | 影响全局其它 App，不属于「本应用像素」 |
| 第二个 FGS / `BOOT_COMPLETED` 自启守护几何 | `N-CMP-002` 治理口径 |
| 容忍重叠并宣称「已生效」 | `SHL-009` / `ADR-007` / `verified_action_guard` 三重红线 |
| 把 `MASK_SLOTS` 估算结果升级为真值 | 正是 P-3 根因 |

## 13. 证据索引

- 内核：`core/statusbar/.../BarGeometry.kt`、`OverlapResolver.kt`、`StatusBarContract.kt`、`BarLayout.kt`、`BarContent.kt`、`IconBlacklist.kt`、`LaunchMethods.kt`、`LaunchOrchestrator.kt`、`LaunchLedger.kt`。
- Android：`feature/statusbar/.../StatusBarGeometryProbe.kt`、`StatusBarOverlapGuard.kt`、`StatusBarOverlayService.kt`、`BarRenderer.kt`、`StatusBarLaunchController.kt`、`StatusBarPrefs.kt`、`StatusBarTuningScreen.kt`、`StatusBarCalibration.kt`；`feature/disguise/.../SignalOverlayService.kt`。
- 规格：`N-SBAR-001` §5.2 / §5.12 / §8.5、`FEAT-049`、`ADR-021` 决策 10、`DC-023` v1.1.0、`QA-011` C 组、`SPEC-INDEX.md`、`tools/statusbar_scope_gate.py`、`AGENTS.md`。
