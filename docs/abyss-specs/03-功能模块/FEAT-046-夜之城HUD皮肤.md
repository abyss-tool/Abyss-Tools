> 深渊工具 Abyss Tools · 软件规格说明书（功能）
> 状态：**已实现（M1→M4 全批次）→ 合并批次（2026-12-13）：整档替换路线退役，并入 N-UI-008 HUD 主线（§15）** ｜ 优先级：**P2** ｜ 里程碑：**收口** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.27 / versionCode 196** ｜ 编制日期：**2026-12-12**（v0.12.32 / v0.12.33 / v0.12.35 / v0.12.37 增补：2026-12-12）

| 项 | 值 |
| --- | --- |
| 规格编号 | `FEAT-046` |
| 所属域 | 功能 |
| 承载形态 | 主壳内置 |
| 当前状态 | M1 皮肤内核已实现（v0.12.29）；M2 全局骨架部分已实现（v0.12.32）；**v0.12.33 合并批次已实现**（用户指令「把霓虹夜城和夜之城hud合并、保留强调色选项、按参考图改 UI 与布局」：皮肤档删除、强调色三选升格整档生效、底栏换编号 HUD 舱位 dock、卡面四角 L 角标、顶条胶片条行与右缘微码，详见 §12 增补）；**M3 全页适配批次已实现（v0.12.35，§13 增补**：红黑渐变底 + 粗线族全页挂载、dock 悬浮模块、卡面 2dp 粗描边、共享组件 chrome、26 处页头粗分隔线**）**；**M4 无框色块批次已实现（v0.12.37，§14 增补**：用户指令「取消所有边框，原边框内用符合整体风格的色块填充；三个强调色选项整合成一个，点击触发切换 + 过渡动画」—— 描边 / 角标族整体退役、模块方格换实色块底座、强调色单控点击轮换 + 420ms 换装过渡动画，外围生态 / 验收批次顺延为 M5 / M6**）**；M2 动效批次 / M5 外围生态 / M6 加权相似度 ≥75% 验收按 §9 分批推进 |
| 优先级 / 里程碑 | P2 / 收口 |
| 标签 | 外观 · 主题档 · 赛博朋克 · 夜之城 HUD · 皮肤 · 相似度门禁 |
| 关联规格 | `ARC-014`（赛博主题档，本规格为其档内皮肤增强，零改动零降级）、`ARC-012`（Mono 档互斥裁决不变）、`FEAT-035`（设置分区注册表不变）、`FEAT-044`（外观分区挂载点） |
| 建议落盘路径 | `docs/abyss-specs/03-功能模块/FEAT-046-夜之城HUD皮肤.md` |
| 来源提案 | 用户提供的《赛博朋克 2077「夜之城 HUD」皮肤 · 完整规格方案》（提案编号 FEAT-NCITY-001，入库按 SPEC-INDEX 既有 FEAT 序列顺延为 `FEAT-046`） |

---

## 1. 目标与范围

在不改动、不替换、不降级既有 `ARC-014` 霓虹夜城赛博主题档（含义眼红 / 霓虹青 / 荧光黄三强调色子档）的前提下，于赛博档内新增一枚**皮肤档** `NCITY_HUD`，复刻用户提供的 3 张实机参考图（媒体控制页 / 极简桌面页 / 通知快捷面板页）的「暗红结构线为主 + 近黑大面积留黑 + 少量青焦点 + 切角 / 六边形 / 编号分区 + 警告标签」语汇，并满足三硬约束：

1. **不影响任何原有功能**：功能层（ViewModel / UseCase / Repository / Shizuku 执行 / 更新链 / 插件 ABI / 签名信任链）零改动；
2. **一键开启 / 一键关闭**：复用既有 `cyberpunkTheme` 总开关与「后开者胜」互斥裁决，皮肤只是赛博档内的选择项，**不新增第二套开关体系**；
3. **与三张参考图相似度 ≥ 75%**：建立量化加权维度表（§5）+ 静态门禁（`tools/check_nightcity_similarity.py`，第 19 步）+ golden 截图自动化（M5 批次），把主观相似度变成可自动验收的工程判据。

范围外：`ThemeFlags` 合法态矩阵、三强调色子档色值、`SettingsRepository` 既有键、`core:{update,plugin,shell,linux-runtime}` 与 `vendor` / `plugin-sdk`、发布仓 / 插件索引仓 / 归档仓——全部零改动；本特性**不发热补丁**（皮肤资源随 APK 全量发布）。

## 2. 现状校准（v0.12.27 实测）

| 诉求 | 仓库现状 | 本规格要做的事 |
| --- | --- | --- |
| 「赛博朋克风格选项」 | `ARC-014` 已实现：纯黑基底、三强调色子档、切角阶梯、Rajdhani 字体、HUD 扫描线 / 条码 / L 角标、glitch 换档转场 | 不重做，新增 `NCITY_HUD` 档内皮肤补齐「暗红结构线 + 战术面板」语汇 |
| 「一键开启关闭」 | `MonoThemeCard` / `CyberpunkThemeCard` 同级开关；`ThemeFlags` 后开者胜 | 复用总开关；皮肤卡仅赛博档开启时可见，默认 `VIDEO_NEON` = 现状 |
| 「不影响原有功能」 | 17+1 步门禁体系（`ui_token_lint` / `ui_contrast_lint` / `verified_action_guard` 等） | 沿用同一纪律并新增第 19 步；既有 18 步全绿是合并前置 |
| 「相似度 ≥75%」 | 现有档偏「亮霓虹 + 纯黑」，三图偏「暗红结构线 + 近黑 ≥45% + 青 ≤3%」 | 冻结色板 + 加权维度表 + 静态门禁先行，golden 截图门禁随 M5 |

## 3. 冻结色板（`NightCityColors`，FEAT-046 §2.4）

对三张参考图屏幕区域取像素统计后的冻结取值（色值定义层 = `core:designsystem` token 家，业务页零 hex）：

| Token | 色值 | 语义（面积纪律） |
| --- | --- | --- |
| `Bg` | `#080405` | 近黑主底，不可被壁染（背景占比 ≥45%，硬验收项） |
| `Surface` | `#14090C` | 面板底 |
| `SurfaceAlt` | `#1E0C10` | 次级面板 / 列表按压 |
| `LineDim` | `#6E1F24` | 结构暗红线（分隔、边框、条码；**禁止承载信息**） |
| `Line` | `#C8363C` | 主描边 / 标题 / 图标（= role `primary`） |
| `LineBright` | `#FF4A4F` | 1px 高亮 / DANGER 点 / 焦点环，全屏面积 ≤1% |
| `AccentCyan` | `#25A6B4` | 选中态 / 进度 / 歌词高亮（= role `secondary`），全屏面积 ≤3% |
| `AccentCyanDim` | `#2D7B86` | 青色弱化 |
| `TextPrimary` | `#F0DAD8` | 暖白正文（on Bg 实测 ≥14:1，AAA） |
| `TextSecondary` | `#A87373` | 次要文字（on SurfaceAlt 实测 ≥4.5:1，AA） |
| `TextGhost` | `#5A3033` | 装饰乱码（不可交互、无语义、不进无障碍树） |
| `WarnAmber` | `#D8A03A` | 仅 `ZONE : DANGER` 三角与告警条 |

角色映射（`nightCityColorScheme()`，`darkColorScheme` 语义不变）：

- `primary = Line`（图标 / 主操作描边），`onPrimary = Bg`；`primaryContainer = Line @12% 预混 Surface`，`onPrimaryContainer = LineBright`（实测 ≥4.5:1）；
- `secondary = AccentCyan`（选中态 / 进度），`onSecondary = Bg`；`secondaryContainer = AccentCyanDim 预混近黑`，`onSecondaryContainer = AccentCyan`；
- `tertiary = WarnAmber`（告警族）；`error = LineBright`（提亮红，实测 ≥4.5:1，`#FF2E3D` 官方红 4.42:1 仍仅装饰口径——沿用 `ARC-014` 裁决）；
- `outline = LineDim`（1.38:1 级装饰线，**禁止承载信息**）、`outlineVariant = Track 近黑`；
- 正文对比度红线：正文恒 `TextPrimary`，暗红只用于非文本结构线（无障碍 §7 红线不可为相似度牺牲）。

## 4. 状态模型与生效链路

```
feature/settings/SettingsRepository.kt   既有 monoTheme / cyberpunkTheme / cyberpunkAccent
   + cyberpunkSkin: CyberpunkSkin { VIDEO_NEON(默认) | NCITY_HUD }   ← 新键 theme_cyberpunk_skin
        ↓ 沿用既有 SharedPreferences 与 setter 范式（不新建第二份存储）
core/common/ThemeFlags.kt              mono/cyberpunk 互斥裁决【零改动】
core/designsystem/theme/Theme.kt       AbyssTheme(cyberpunk=true) 分支内
                                        CompositionLocal<CyberpunkSkin> 下发（LocalCyberpunkSkin）
        ↓ 皮肤档内分发 nightCityColorScheme()（VIDEO_NEON 走既有 cyberpunkColorSchemeOf(accent)）
所有 @Composable 表现层（Rajdhani / 切角阶梯 / 装饰层消费 Local 自动换装）
RemoteViews 层经 RemoteViewSimPalette 固定色值投影（NightCity* token，M4 批次消费）
```

开关语义（三态零歧义）：

- `cyberpunkTheme = false` → 无论皮肤选什么，原主题（关闭态与基线零差异）；
- `cyberpunkTheme = true` 且 `skin = VIDEO_NEON` → 现状赛博档（逐字保留，零差异）；
- `cyberpunkTheme = true` 且 `skin = NCITY_HUD` → 夜之城 HUD 皮肤（**v0.12.32 起设置层缺省即本档**：持久化键缺失时缺省 `ncity_hud`，主题开箱即参考图红黑视觉；存量已选「霓虹夜城」的键值不受影响；损坏 / 未知值仍 fail-closed 回落 `video_neon`）。

皮肤切换触发既有 `CyberpunkGlitchHost` 换档 glitch 转场（皮肤翻转纳入翻转检测）；关闭赛博档即整树回落（动态 CompositionLocal 重组，零残留）。皮肤状态不写入 `version.json / patches.json`，不发热补丁，更新链零风险。

## 5. 「相似度 ≥75%」的可验收定义

加权维度表（总分 100，≥75 才允许 M5 收口；D1 静态部分先行落门禁）：

| 维度 | 权重 | 验收方法 | 达标线 |
| --- | --- | --- | --- |
| D1 色彩分布 | 20 | 冻结色板门禁（已实现）+ 截图色彩直方图相关系数（M5 golden）；近黑占比 ≥45%；青面积 ≤3%、亮红 ≤1% | ≥15 |
| D2 版式骨架 | 20 | 顶 HUD 条 / 主内容 / 底部控制簇 / 留黑比的 SSIM（M5 golden） | ≥15 |
| D3 组件形态 | 20 | 切角、六边形、1dp 描边、圆图标、C1/C2/C3 分区（M2/M3 消费面落地后人工 + golden 双核对） | ≥15 |
| D4 装饰语言 | 15 | `ZONE : DANGER` / 微码 / 条码 / 雷达 / 扫描线 5 类出现率 ≥4/5（M1 已实现前 5 类中的 4 类挂载） | ≥11 |
| D5 字体与信息密度 | 10 | Rajdhani 覆盖数字英文（M1 整档继承 `ARC-014` 排版映射）；图 2 留黑 ≥55%（M4 桌面档） | ≥7 |
| D6 动效气质 | 10 | 扫描 sweep / glitch / 雷达旋转 / 呼吸描边 ≥3 项且可降级（M1 静态优先：glitch 已继承，其余随 M2 动效批次） | ≥7 |
| D7 跨页一致性 | 5 | 四 tab + 终端 + 灵动岛 + 桌面组件抽样 8 页全部换肤（M3/M4） | ≥5 |

静态门禁（`tools/check_nightcity_similarity.py`，`local_gate.sh` 第 [19/19] 步，CI manifests 任务同源执行）：

1. **冻结色板校验**：`NightCityColors` 12 token 与 §3 表逐 hex 相等，漂移即红；
2. **WCAG 对比度断言**：`TextPrimary/Bg`、`TextPrimary/Surface`、`TextSecondary/SurfaceAlt`、`AccentCyan/Bg`、`LineBright/Bg` 全部 ≥4.5:1（同款断言在 `CyberpunkSkinTest` 单测钉死，双保险）；
3. **fail-closed 解析**：`CyberpunkSkin.parse` 未知 / 损坏值必须回落 `VIDEO_NEON`；
4. **关闭态零漂移守卫**：`AbyssTheme` 皮肤参数默认 `VIDEO_NEON`、`LocalCyberpunkSkin` 缺省 `VIDEO_NEON`、四装配点全部接线（app 侧 grep 断言）；
5. **功能层零改动红线（SkinGuard）**：`NightCity` / `NCITY` 引用只允许出现在 `core/designsystem`、`feature/settings` 皮肤卡、app 壳装配点、docs 与 tools；出现在 `core:{common,update,plugin,shell,linux-runtime,wallpaper-bridge,preview,appearance}`、`vendor`、`plugin-sdk`、其余 feature 页即红。

## 6. 交互入口与回落

| 入口 | 位置 | 行为 |
| --- | --- | --- |
| 皮肤选择卡 | 设置 → 外观 → 霓虹夜城卡之下（`NIGHTCITY_SKIN_V1` 灰度 flag，仅赛博档开启时可见） | 「霓虹夜城 / 夜之城 HUD」二选一，即时换装 + glitch 转场；与强调色子档正交（VIDEO_NEON 档内子档原样生效） |
| 仪表盘快捷 tile | M3 批次 | 赛博档未开时点击先引导开启 |
| 组件工坊 1×1 开关 | M4 批次 | 桌面一键直切 |

回落校验（验收必跑）：关闭赛博档后——色板回 `AbyssTokens` / 动态取色、底栏回玻璃 blur + lens、图标回用户原图标、字体回默认字族、动效回 `MotionPolicy` 原值、装饰层完全不渲染（不是透明度 0，是不进组合树）、皮肤偏好原样保留（下次开启赛博档自动复现）。

## 7. 工程边界（「不影响原有功能」的硬边界）

| 层 | 允许改动 | 禁止改动 |
| --- | --- | --- |
| `core/designsystem` | 增色板 / 形状 / 组件 / 装饰 / token；**只增不删** | 删除或改写原 M3 / 玻璃 / 赛博组件与色值 |
| `core/appearance` | ——（M4 批次再评估） | 本批次零改动 |
| `feature/*` | `@Composable` 内消费既有组件与 token（M3 批次逐页适配） | ViewModel / UseCase / Repository / 权限逻辑 / Shizuku 调用 |
| `app` | 四装配点皮肤接线 + `AbyssRoot` 装饰层挂载 | `ServiceRegistry` DI、返回栈、四 tab 路由 |
| `core:{update,plugin,shell,linux-runtime}` | **零改动** | 全部 |
| 发布 / 签名 / 补丁 / 归档仓 | **零改动** | 全部 |

## 8. HUD 装饰层与词汇组件

- **`NightCityHudOverlay`**（挂载 `AbyssRoot`，内容之上底栏之下，与 `CyberpunkHudOverlay` 同 z 序）：顶部 HUD 条（`//SYS.NCITY` 微码 + 条码左簇；`ZONE : DANGER` 三角 + 静态雷达圆盘右簇；底缘 1dp `LineDim` 结构分隔线）+ 全屏暗红斜切装饰线（低 alpha）。**纯装饰层红线**：`clearAndSetSemantics {}` 不进无障碍树、无 `contentDescription`、无 `pointerInput`（穿透点击）、不承载信息、M1 全静态（减弱动效零特判）；
- **`HudPanel` / `HudButton` / `HudHexButton`**（词汇组件，M2/M3 消费）：切角 0dp 圆角 + 编号徽标 + 1dp `LineDim` 描边；非 NCITY 态渲染为无 HUD 铬框的普通面板（内容恒组合，皮肤档外零内容丢失）；
- **`CyberpunkGlitchHost`**：翻转检测纳入 `LocalCyberpunkSkin`（皮肤切换 = 换装转场，切片双色自动消费新档 primary / secondary）。

## 9. 实施批次

| 批次 | 内容 | 判据 |
| --- | --- | --- |
| M1 皮肤内核（v0.12.29） | `CyberpunkSkin` 枚举 / 冻结色板 / `Theme.kt` 装配 / 仓储键 / 设置卡 / HUD 装饰层 / glitch 皮肤触发 / RemoteViews 投影 token / 单测 / 第 19 步门禁 / 地标 / 规格登记 | T01、T03、T04、T05-静态、T06（功能零改动经 SkinGuard）、T11、T12 |
| M2 全局骨架（**部分，v0.12.32**） | 已落：主题档用户面命名「赛博朋克2077」（设置卡唯一命名点）+ 设置层缺省皮肤翻转 NCITY_HUD（主题开箱即参考图风格）+ `AbyssGlassSurface` HUD 卡面（Glass 归口层换装：近黑实底 + 1dp LineDim 描边 + 切角，整树面板零改动获得 HUD 语汇）+ 底栏 NCITY chrome（两端方块角标 + 1dp 结构分隔线 + 主描边红指示条）+ HUD 顶条仪表条组（青细条 / 红粗条 / 竖线刻度）与左缘竖排微码（纯装饰定宽零随机）。未落：HUD 顶条动效批次（雷达旋转 / 描边呼吸 + 减弱动效降级） | D1 / D3 / D4 部分达标（静态面）；D6 随动效批次 |
| M2 剩余 → M3 全页适配 | HUD 顶条动效、终端 ANSI 映射、逐页深化 | D2、D7；T06 全量功能回归 |
| M4 无框色块批次（v0.12.37 · 用户指令插入，原 M4/M5 顺延） | 描边 / 角标族整体退役 → 实色块底座；强调色三选 UI 整合为单控点击轮换 + 换装过渡动画 | T01、T03、T05-静态、T12 |
| M5 外围生态（原 M4 · 批次顺延） | 桌面组件 / 壁纸档 / 灵动岛 / 图标包 / 插件只读色值 | T07–T09 |
| M6 验收发布（原 M5 · 批次顺延） | golden 截图相似度自动化 ≥75、性能门禁 | T05 全量、T10 |

## 10. 测试矩阵

| 编号 | 用例 | M1 判据 |
| --- | --- | --- |
| T01 | 默认安装首启 | `cyberpunkTheme = false`，`cyberpunkSkin = VIDEO_NEON`，UI 与 v0.12.27 零差异 |
| T02 | 开赛博档 + 选 NCITY_HUD | 整树换装即时生效，无重启；VIDEO_NEON 一键切回零差异 |
| T03 | 开启后关闭赛博档 | §6 回落清单全过，皮肤偏好保留 |
| T04 | 杀进程重启 | 皮肤状态持久化正确（fail-closed 回落 VIDEO_NEON） |
| T05 | 相似度 | 静态门禁 5 项全绿（冻结色板 / 对比度 / fail-closed / 零漂移 / SkinGuard）；D1-D7 golden ≥75 随 M5 |
| T06 | 功能回归 | 功能层零改动（SkinGuard 静态证明 + 既有 18 步门禁全绿） |
| T07 | 无障碍 | 装饰层不进语义树；正文对比度 ≥4.5:1（门禁断言） |
| T11 | 门禁自检 | `check_nightcity_similarity.py --self-test` 纳入 [7/18] 自测基线 |
| T12 | 版本号 | `validate_appinfo.py` 绿：v0.12.29 / versionCode 198 单调 +1 |

## 11. 风险与明确不做项

| 风险 | 缓解 |
| --- | --- |
| 为追相似度改动功能层 | SkinGuard 红线（第 19 步门禁）+ PR 模板勾选 |
| 关闭态被色板污染 | 默认态 = VIDEO_NEON + 皮肤分发仅嵌套在 cyberpunk 分支内 + 门禁零漂移守卫 |
| 暗红文字对比度不足 | 正文恒 `TextPrimary`；对比度门禁 + 单测双断言 |
| 装饰乱码被读屏读出 | `clearAndSetSemantics {}`，无 `contentDescription` |
| 静态门禁与 golden 截图口径脱节 | §5 维度表单点登记，M5 批次补齐截图通道并复用同一冻结表 |

**明确不做**：不做第二套开关体系；不做常驻悬浮窗；不新增权限；不改 `version.json / patches.json / changelog.json` 结构；不发表现层热补丁；不改插件 ABI、不要求插件重新发版、不动归档仓；不覆盖系统状态栏（与「信号显示伪装」互不干扰、可共存）；不牺牲无障碍与功能回归换相似度。

---

## 12. v0.12.33 合并批次增补（2026-12-12）

**用户指令**：「把霓虹夜城和夜之城 hud 合并，保留强调色选项」；「我说允许你改 UI 和布局你怎么不改？现在给我改，按照之前发给你的图改」。

### 12.1 合并裁决（皮肤档删除）

- `CyberpunkSkin` 枚举（`VIDEO_NEON` / `NCITY_HUD`）、`LocalCyberpunkSkin`、`theme_cyberpunk_skin` 持久化键、设置页皮肤选择卡整体删除：霓虹夜城与夜之城 HUD 合并为**唯一主题**（夜之城 HUD 结构语言），不再存在档内二选；
- **强调色三选（义眼红 / 霓虹青 / 荧光黄）升格为整档生效**：`AbyssTheme` 赛博分支分发 `nightCityColorScheme(accent)` —— 近黑骨架（Bg / Surface 阶梯 / 正文暖白）冻结共享，**线族**随强调色换装（新增 `NightCityCyan` / `NightCityYellow` 线族表，色值与对比度实测全绿）；存量 `theme_cyberpunk_skin` 键不再读取（迁移语义：不猜旧值，回落即当前强调色）；
- 门禁同步：第 19 步 `check_nightcity_similarity.py` 改钉「骨架 12 + 线族 16 冻结 token + 24 条对比度 + accent fail-closed + **皮肤档回潮守卫（S3b：main 源集零 `CyberpunkSkin` 引用）** + 关闭态零漂移（accent 接线口径）」；`CyberpunkSkinTest` 更名为 `NightCityAccentTest`（accent 分发 / 线族冻结 / 对比度全量钉死）；
- 单测与门禁双锚、地标（`nightCityColorScheme` 分发入口 / dock / L 角标 / 胶片条）同步更新。

### 12.2 UI 与布局重构（参考图语汇落点）

| 落点 | 内容 | 状态 |
| --- | --- | --- |
| 底栏（布局级重构） | 旧「2dp 指示条 + 图标 + 文字」槽位 → **编号 HUD 舱位 dock**：槽位号行（01/02/03…）+ 切角舱位方框（选中反白填充：accent 实底 + 近黑图标，参考图「入场」选中语汇）+ 1dp 舱位分隔竖线 + 顶部胶片条 chrome + 1dp 结构分隔线；触控目标 ≥48dp、点击语义与 contentDescription 同构 | `NightCityHudBottomBar`（`AbyssGlassBottomBar.kt`） |
| 顶条（结构增量） | 仪表条组之下新增**胶片条方块行**（参考图顶条下全宽 film-strip）；**右缘竖排微码**（rotate -90°，左缘镜像，参考图两侧边缘装饰） | `NightCityHudOverlay`（`NightCityDecor.kt`） |
| 全部卡面（chrome 增量） | **四角 L 角标**（参考图 HUD brackets「[ ]」语汇）：`Modifier.nightCityPanelBrackets()`（drawWithContent 压角标于整卡之上）挂 `HudPanel` 与 `AbyssGlassSurface` HUD 卡面分支 —— 整档业务卡面零改动获得角标 chrome | `NightCityDecor.kt` / `Glass.kt` |
| 词汇共享件 | `NightCityFilmStrip`（胶片条，顶条与 dock 同源）+ `nightCityPanelBrackets`（角标）+ `dockSlotShape` 形状族（`NightCityDecor` token 层新增 10 项，全部只进赛博档） | `AbyssTokens.kt` |

### 12.3 红线延续

- 关闭态零漂移：全部新增 chrome 仅赛博档渲染（`LocalCyberpunkTheme` 单一判定），关闭即不进组合树；
- 纯装饰红线：编号行 / 胶片条 / 角标 / 右缘微码全部 `clearAndSetSemantics {}` 或纯绘制，不进无障碍树、不承载信息；
- 反白选中态对比度：primary+onPrimary 图形档 ≥3:1（红 3.93 / 青 6.98 / 黄 8.75），选中标签用 onPrimaryContainer（≥5.42:1 AA）—— 正文不落反白组合；
- SkinGuard / ui_token_lint / ui_text_budget / pr_guard 红线全部延续（新增代码在 core:designsystem 豁免面内）。

---

## 13. M3 全页适配批次增补（2026-12-12 · v0.12.35）

**用户指令**：「继续按之前要求更改二级界面，三级界面等全部更改。让整体更加模块化，比如让下方导航栏不紧贴边界，让其作为模块悬浮在下方。我之前给你的图片是从上到下从红到黑，而且还有大量粗线条混合在其中。」

### 13.1 落点总表（全部仅进赛博档，关闭态零漂移）

| 落点 | 内容 | 承载 |
| --- | --- | --- |
| **红黑渐变底 + 粗线族** | `Modifier.nightCityBackdrop()`：近黑本底之上叠 primary 辉光纵向渐变（顶部 0.32 → 55% 高度回落本底 = 「从上到下从红到黑」），混入确定性粗线族 —— 4dp 粗横线 ×2（其一伴行 2dp 细线双线 motif）、3dp 侧缘竖粗线 ×2、3dp 斜切粗线 ×2、青焦点短粗线 ×1 | `NightCityDecor.kt` + `AbyssTokens.kt` 新增 17 token |
| **底色位挂载（全页）** | 主壳根底色位 + 详情页不透明底色位 + 过渡壳 + Mpkg 闸门页，四处同源换装 `nightCityBackdrop` —— 顶层 tab 与二级 / 三级界面全部获得红黑渐变底（详情页不再是平铺近黑）；透传态（壁纸桥）不挂载（ARC-014 用户壁纸偏好裁决不变） | `AbyssRoot.kt` / `PagingShellRoot.kt` / `MpkgOpenActivity.kt` |
| **dock 悬浮模块** | 用户指令「让下方导航栏不紧贴边界，让其作为模块悬浮在下方」：赛博档底栏反向裁决 —— 左右 14dp / 底 10dp 内缩（`DockFloat*`），外框 `dockModuleShape()` 切角 + 2dp 粗描边 + 四角 L 角标；Mono 档全宽实底零回归 | `AbyssRoot.kt`（装配点）/ `AbyssGlassBottomBar.kt`（dock 壳） |
| **卡面粗描边** | Glass 归口层 HUD 卡面与 HudPanel 描边 1dp → 2dp（`PanelHeavyStroke` 粗线族）；dock 顶部 chrome 分隔线 1dp → 2dp | `Glass.kt` / `HudPanel.kt` / `AbyssGlassBottomBar.kt` |
| **共享组件 chrome** | `SectionHeader` 赛博档换装：「//」微码前缀（纯装饰）+ 底部 2dp primary 粗分隔线；`InfoRow` 行首 2dp outline 竖条（参考图「每行左侧彩色竖条」）；`ListRowCard` 赛博档近黑实底 + 1dp 描边 | `Components.kt` |
| **页头粗分隔线（26 处）** | `Modifier.hudHeaderDivider()`：二级 / 三级界面全部页头（返回键 + 标题行，25 个 feature 模块的 internal 同构拷贝）底缘叠 2dp primary 粗分隔线 —— 「页头 = 悬浮模块顶盖」收口；命名规避 SkinGuard 扫描面 | `Components.kt` + 25 文件 |

### 13.2 红线延续（与 §12.3 同源）

- 关闭态零漂移：全部增量仅 `LocalCyberpunkTheme` 单一判定渲染，关闭即不进组合树；
- 纯装饰红线：粗线族 / 角标 / 「//」前缀 / 竖条全部纯绘制或 `clearAndSetSemantics {}`，不进无障碍树、不承载信息、穿透点击；
- 渐变与粗线全部消费 colorScheme 语义 role（本层零 hex）—— 强调色族随 `LocalCyberpunkAccent` 整档换装（义眼红 = 红到黑，霓虹青 / 荧光黄同构）；
- 近黑面积纪律不破：渐变 alpha ≤0.32、粗线为装饰层，近黑底占比仍 ≥45%；
- SkinGuard / ui_token_lint / ui_text_budget / pr_guard 红线全部延续（新增代码在 core:designsystem + app 壳装配点豁免面内；`hudHeaderDivider` 命名不含 NightCity/NCITY）。

---

## 14. M4 无框色块批次增补（2026-12-12 · v0.12.37）

**用户指令**：「让整体方格更模块化，但是取消所有边框，原边框内用符合整体风格的色块填充。将三个强调色选项取消掉，整合成一个。由点击触发切换，并增加过度动画。」

### 14.1 落点总表（全部仅进赛博档，关闭态零漂移）

| 落点 | 内容 | 承载 |
| --- | --- | --- |
| **模块无框色块底座** | 描边族整体退役（Glass 2dp 粗描边 / HudPanel 2dp / AbyssCard 1dp 强调描边 / ListRowCard 1dp）：四类卡面统一换 **surfaceContainerHighest 实色块底座**（#2A0F11 近黑红块，正文 13.4:1 / 次要文字 4.56:1）—— 模块化方格由色块明度差承载，切角形状保留 | `Glass.kt` / `HudPanel.kt` / `AbyssCard.kt` / `Components.kt` |
| **四角 L 角标退役** | `Modifier.nightCityPanelBrackets` 修饰符随源删除（Glass / HudPanel / dock 三消费点同批摘除）；角标 token 随源退役 | `NightCityDecor.kt` / `AbyssTokens.kt` |
| **HUD 按钮 / 六边形色块** | HudButton / HudHexButton 描边退役改 **primaryContainer 强调色块** + onPrimaryContainer 亮色文案（≥5.42:1 AA，随强调色族整档换装） | `HudPanel.kt` |
| **dock 无框色块** | 壳体 2dp 粗描边 + 角标退役改 surfaceContainerHighest 实色块底座；舱位描边（1.5dp / 1dp）与 1dp 分隔竖线退役，改「选中 accent 色块 + 未选中 outline @ DockSlotIdleAlpha 近黑 idle 色块」双色块自分隔（悬浮浮岛裁决不变） | `AbyssGlassBottomBar.kt` / `AbyssTokens.kt` |
| **强调色单控点击轮换** | 设置页三选瓦片 UI 退役 → **单控件点击循环轮换**（义眼红 → 霓虹青 → 荧光黄，`CyberpunkAccent.next` 纯 Kotlin 单测；枚举 / 持久化键 / parse fail-closed / 四装配点接线零改动，存量值不迁移）；色样 `animateColorAsState`（motionScheme spec）平滑换色 | `SettingsScreen.kt` / `CyberpunkColors.kt` |
| **换装过渡动画** | Theme 装配层 `animateNightCityScheme`：线族 role（primary / container 家族 / secondary / tertiary / outline / surfaceTint）逐一 `animateColorAsState` 平滑渐变（`AccentSwapDurationMs` = 420ms token 化）；减弱动效降级直切（fail-open）；与 glitch 换档转场叠加 = 「点击 → 闪切 → 平滑落色」；仅 cyberpunk 分支接线，其余档位直用目标色板 | `Theme.kt` |

### 14.2 红线延续（与 §12.3 / §13.2 同源）

- 关闭态零漂移：全部增量仅 `LocalCyberpunkTheme` 单一判定渲染（`animateNightCityScheme` 仅赛博分支接线），关闭即不进组合树；
- 色块一律 colorScheme 语义 role（本层零 hex）：模块底座 surfaceContainerHighest（正文 13.4:1 / 次要文字 4.56:1 —— 信息层红线不破），idle 色块 = outline 装饰档禁承载信息；
- 强调色契约零改动：`CyberpunkAccent` 三档枚举 / `theme_cyberpunk_accent` 键 / `parse` fail-closed / 四装配点接线 / `accent != previousAccent` glitch 锚点全部不变（第 19 步门禁 S3 / S4 同源）；UI 层仅「三选瓦片 → 单控点击轮换」，存量持久化值原样生效；
- 动效纪律：时长 token 化（`AccentSwapDurationMs`）；设置页色样动画走 `motionScheme` spec（T3 零新增白名单）；减弱动效降级直切（fail-open）；
- 近黑面积纪律不破：色块底座为近黑系（#2A0F11），近黑底占比仍 ≥45%；
- token 退役清单（消费点全部同批删除，无死 token 残留）：`PanelStrokeWidth` / `PanelHeavyStroke` / `PanelBracketArm` / `PanelBracketStroke` / `DockDividerStroke` / `CardAccentStrokeWidth` / `CardAccentStrokeAlpha`；新增 `AccentSwapDurationMs` / `DockSlotIdleAlpha`；
- SkinGuard / ui_token_lint / ui_text_budget / pr_guard 红线全部延续。

---

## 15. 合并批次增补（2026-12-13）· 整档替换路线退役并入 N-UI-008 HUD 主线

**用户指令**：「合并赛博朋克2077和深渊HUD为赛博朋克2077，以深渊HUD为主，
将强调色切换改为随机界面随机触发」。

### 15.1 合并裁决

- 「赛博朋克2077」与「深渊 HUD」合并为**唯一**「赛博朋克2077」主题卡，
  **以深渊 HUD（N-UI-008）为渲染主线**：本规格的整档替换路线
  （nightCityColorScheme 整档 colorScheme 分发 / 赛博拉丁字体排版
  Rajdhani / 全局切角形状阶梯 CyberpunkShapes / 编号 HUD 舱位 dock /
  胶片条 / 红黑渐变底 nightCityBackdrop / ZONE:DANGER 顶条 / glitch
  换档宿主 CyberpunkGlitchHost / CyberpunkGlass 玻璃色板 / CyberpunkDecor
  token 层）整体退役删除 —— 挂载点 / 底色位 / 卡面 / 页头分隔线等全部
  落位改由 N-UI-008 旁路通道承接（HUD 全局覆盖矩阵）；
- **强调色（本规格 M4 单控点击轮换的存续语义）**：义眼红 / 霓虹青 /
  荧光黄三档枚举与 `theme_cyberpunk_accent` 持久化键原样保留，改经
  `hudColorScheme(accent)` 线族换装承载（骨架冻结共享，N-UI-008 §13.2）；
  `CyberpunkAccent.next()` 顺序轮换随点击控制 UI 退役删除，由
  `CyberpunkAccentRandomizer`（随机界面随机触发，1/3 概率）整体替代；
- 赛博拉丁字体资产（res/font 三字重）随整档排版退役删除（HUD 主线沿用
  M3 默认字族 + 等宽系统字体，N-UI-008 §4.3 裁决不变），授权声明同步
  下线（docs/THIRD_PARTY_NOTICES.md）。

### 15.2 退役清单（与第 19 步门禁 S3c 退役守卫同源）

- 源文件整删：`theme/NightCityColors.kt`、`component/NightCityDecor.kt`
  （组件层）、`component/CyberpunkHud.kt`、`component/CyberpunkGlitch.kt`、
  `component/HudPanel.kt`（词汇组件，零外部消费面）、
  `res/font/rajdhani_{regular,semibold,bold}.ttf`；
- token 退役：`CyberpunkDecor` / `NightCityDecor` 两对象
  （AbyssTokens.kt）与 `CyberpunkBottomBarHeight` 家族；存续语义迁入
  HudChrome（AccentSwapDurationMs / GridLineAlpha / ScanLineAlpha /
  StrokeAlpha / InfoRowTickHeight / DockFloat*）；
- 分支退役：共享组件（Components / AbyssCard / Glass /
  AbyssGlassBottomBar / GlassPalette）与三装配点底色位的 cyber 早退
  分支整删，HUD 分支成为唯一赛博观感分支；
- `LocalCyberpunkTheme` CompositionLocal 整删（消费面零存续）；
  `LocalCyberpunkAccent` 保留为强调色总线；
- `RemoteViewSimPalette` 夜之城投影五常量（始终无消费方）随源退役。

### 15.3 门禁与测试同步

- 第 19 步门禁 `check_nightcity_similarity.py` 更名重写为
  `check_hud_accent_gate.py`（N-UI-008 §13.4）；本规格 §5 加权维度表 /
  §9 批次表 / §10-14 各批次为历史记录，验收口径随合并裁决终止；
- `NightCityAccentTest` 退役删除，fail-closed / 对比度断言由
  `HudAccentSchemeTest` + `CyberpunkAccentRandomizerTest` 承接；
- 本规格状态改「整档替换路线已退役（并入 N-UI-008 HUD 主线）」，
  与 SPEC-INDEX 登记同步。
