# P8-A 技术方案与实施记录（AbyssRoot.kt 拆分 · N-ENG-012 台账销记）

> 批次：P8-A｜ 授权：负责人《Abyss Tools · P8 全阶段自主研发与合并授权书》（2026-12-30）
> 基线：main `971d6dd4`（v0.12.173，P8 启动核实时）；分支 `feat/p8a-abyssroot-split`（已合入 v0.12.174 bump `acbe9a62`）
> 登记计划（file_size_whitelist 原条目）：壳层按职责拆分（导航装配 / 弹层宿主 / 返回栈接线）

## 1. 拆分产物

| 文件 | 行数 | 职责 |
|---|---|---|
| `app/src/main/kotlin/com/abyss/tools/ui/AbyssRoot.kt` | 2,308 → **1,269** | 主壳骨架：背景/壁纸管线、恢复与深链 effect、外层 when 派发（根页 + 详情页）、合成局部接线 |
| `ui/AbyssNav.kt` | 358 | 返回栈接线：`Screen` / `stateKey` / `NavAction` / `AbyssBackStack`（含序列化恢复）/ pager 常量 |
| `ui/AbyssToolRoutes.kt` | 518 | 工具页路由（原 `else when (screen.toolId)` 整体迁出；门禁裁决与受限进入分支留 AbyssRoot） |
| `ui/AbyssScreenHost.kt` | 122 | 弹层宿主：AnimatedContent 派发（壳键 / 画布外屏幕 / 详情页不透明底色）+ `isDetailOpaqueScreen` 纯函数 |
| `ui/AbyssChromeLayout.kt` | 256 | 导航装配：赛博舰轨/舰坞派发（`AbyssChromeDispatch`）+ HUD 覆盖层与玻璃底栏（`BoxScope.AbyssChromeOverlayBar`） |
| `ui/AbyssRootSupport.kt` | 44 | 支持函数：`toShizukuUi` / `clearWindowStalePixels` / `StructuredFileHandoff` |

## 2. 设计决策

| # | 裁决 | 依据 |
|---|---|---|
| D-P8A-1 | **先钉行为基线再拆分**：拆分前在原文件上补 `AbyssBackStackTest` 14 例（栈操作 / 门禁标记生命周期 / tabIndex / tabDirection / stateKey 同源），全绿后才动文件 | 授权书第四节「先建立行为基线」；返回栈是回归面最重的部分 |
| D-P8A-2 | **提取式拆分，代码逐字迁移**：唯一系统性变更 = 可见性最小放宽（`bottomItems` / `NavPagerRootScreens` / `AbyssNavPagerShellKey` / `toShizukuUi` / `clearWindowStalePixels` private→internal）+ 4 处等价改写（`} else when`→`} else AbyssToolRoute(`；`detailOpaqueScreen` 四行判定→纯函数调用；`settings.navIndicatorStyle`→形参；壳层调用包装） | 与 P7 同方法；「不得顺手改变导航业务逻辑」 |
| D-P8A-3 | **`isDetailOpaqueScreen` 提取为纯函数**并补 2 例测试 | 弹层宿主的可测核心（N-WP-003 0.4 / N-UI-008 M5 语义逐字保留） |
| D-P8A-4 | **`AbyssChromeOverlayBar` 声明为 `BoxScope.` 扩展**：`Modifier.align()` 是 BoxScope 扩展，提取后必须以接收者形态保持对齐语义等价（调用点仍在根 Box 内） | 不用 `align` 重写为 padding 之类（那是行为改动） |
| D-P8A-5 | **门禁事实源同批迁移**：`hud_global_coverage_lint` 的 PATH_ROOT 消费锚点按新落点重钉（hudBackdrop→AbyssScreenHost；HudOverlay/NavRail→AbyssChromeLayout）+ 夹具同批；`ui_token_lint` / `motion_transition_lint` 换页链路扫描面补 `AbyssScreenHost.kt` | 守卫的是契约不是文件名；三个门禁 `--self-test` 全绿 |
| D-P8A-6 | **30 处地标同批迁移 22 处**（14 工具路由→AbyssToolRoutes；4 派发→AbyssScreenHost；3 壳层→AbyssChromeLayout；1 Screen→AbyssNav；8 处留在 AbyssRoot）；`file_size_whitelist` 销记 AbyssRoot.kt | N-ENG-011 / N-ENG-012 纪律 |

## 3. 实施记录（坑与修复）

| 步 | 内容 | 结果 |
|---|---|---|
| 1 | 拆分前行为基线：`AbyssBackStackTest` 14 例（首版 1 例断言按错误假设设计——`replace` 只丢被替换页自身的键，修正测试而非代码） | ✅ 全绿（钉住真实语义） |
| 2 | 提取式拆分脚本（内容锚点定位 + 括号配对，逐块断言） | 首版两处边界错误：①壳层块横跨「采样源 Box」边界（布局派发在 Box 内、覆盖层/底栏在 Box 外）→ 拆为两段提取；②`if/else-if/else` 链只配到第一个 `}` → 补链式配对。均为脚本缺陷，未污染仓库 |
| 3 | 编译修复轮：3 个类型导入缺失（`ResolvedBackground` 实际在 core:common.background） | ✅ |
| 4 | 地标 22 处迁移 + 台账销记 | ✅ landmark 450 全在位；file_size 台账剩 publish_release.py 1 件 |
| 5 | 门禁同批迁移 | ✅ 三门禁自测全绿 |
| 6 | 全量验证 | 见测试报告 |

## 4. 提取保真度证据（独立核对）

逐行对照（排除 import 与空行）原文件 1,852 有效行 vs 新 6 文件集合 1,961 行：

- **缺失 11 行**全部为已记录的最小改动：3 行可见性放宽、1 行 `} else when` → 调用改写、4+1 行 `detailOpaqueScreen` 判定 → 纯函数（等价改写）、2 行签名（private→internal）、1 行形参替换。
- **新增 109 行**全部为：包声明、KDoc、函数签名、4 处等价调用包装。
- **零未解释丢失**——不存在任何未归类的行为改动。

## 5. 边界与 UNTESTED

零行为拆分；双壳 I-10 纪律核对（`ui/` 下 `registry.shellGateway` = 0）。UNTESTED：仅既有 L6 真机清单既有登记（含 App 壳实机布局观感），本批零新增真机项，不以模拟冒充。
