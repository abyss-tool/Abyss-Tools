# FEAT-049 · 状态栏调整控制功能页

> 深渊工具 Abyss Tools · 软件规格说明书（功能模块）  
> 状态：**已实现（随 N-SBAR-001 批次落库；真机回归待执行）** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置 `BUILT_IN`** ｜ 基线：**v0.12.104 / versionCode 273（main 0eed3d9b）** ｜ 编制日期：**2026-12-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `FEAT-049` |
| 所属域 | 03-功能模块 |
| 当前状态 | 已实现（Compose 页 + 启动控制器 + 四个显示面组件；真机矩阵与实验性 Shizuku 方式待验） |
| 优先级 / 里程碑 | P1 / M3 |
| 影响规格 | `N-SBAR-001`、`ADR-021`、`DC-023`、`QA-011` |
| 依赖 | `ARC-004`（自维护返回栈）、`ARC-011`（权限能力模型）、`SHL-009`（生效态断言） |
| 替代/修订 | 新增 |
| 标签 | 状态栏调整 · 功能页 · 实时预览 · 启动方式 · 诚实标注 |

## 1. 入口与路由

| 项 | 值 |
|---|---|
| 工具 id | `ToolCatalog.ID_STATUS_BAR_TUNING = "status-bar-tuning"` |
| 标题 / 分类 | 「状态栏调整」/ `DESKTOP`（桌面美化） |
| 图标 | `iconKey = "status_bar"` → `Icons.Rounded.WebAsset`（`AbyssIcons` 映射，零新增图标依赖） |
| 门槛 | `access.required = NONE`（页面零门槛）；模式：预览与配置 / 覆盖层皮肤（`OVERLAY`）/ 通知与小组件 / Shizuku 增强（`SHIZUKU_SHELL`） |
| 路由 | `AbyssRoot.kt`：`when (screen.toolId)` 分支 `ID_STATUS_BAR_TUNING -> StatusBarTuningScreen(gateway, shizukuStatus, privilegeSnapshot, onOpenCapability, onBack)` |

**依赖方向**：`app → :feature:statusbar → :core:statusbar → :core:common`；功能页只经 `onOpenCapability`（app 层 `CapabilityGuideIntents`）取权，Composable 内零 `Shizuku.` 直调（`verified_action_guard` V3）。

## 2. 页面结构（自上而下）

| # | 区块 | 内容 | 交互与纪律 |
|---|---|---|---|
| 1 | 生效范围声明 | 「仅本应用覆盖层 / 通知 / 小组件 / 磁贴像素，非系统状态栏修改；锁屏与下拉面板不显示」 | 首屏常驻（`ADR-021` 诚实边界，`keep-text` 豁免） |
| 2 | 实时预览与应用内条 | 应用内实时条（`IN_APP_BAR` 显示面，兼作预览）+ 引擎状态章 + **一键启动 / 全部关闭** + 覆盖层挂载读回 + 已点亮显示面 | 预览与覆盖层同一渲染器 `BarRenderer`；ON_RESUME 重读真值 |
| 3 | 启动结果卡 | 已生效面 + 每项功能被拦截的人话原因 + 「已整体回滚」标注 | 每次启动后由 `LaunchLedger` 汇总，逐条展示不折叠 |
| 4 | 配置被拒卡 | 已保存契约被拒时的原因 + 恢复默认 / 回滚上一份 | fail-closed：不静默回落默认值冒充正常 |
| 5 | 实验性黑名单残留卡 | 上次关闭时无 Shizuku 连接未能恢复 → 显式「恢复系统图标」 | 零残留承诺的补全路径 |
| 6 | 整体皮肤 | 四套预设（深渊原生 / 仿 iOS / 仿 vivo / 仿 OPPO）+ 颜色模式 + 染色 + 不透明度 + 栏高 + 跟随减少动态效果 | 滑杆松手才落盘 |
| 7 | 十项功能卡 | 每张卡：标题 + 一句话说明 + 开关；开启后展开该功能配置 | 开启即补齐必需项（见 §3） |
| 8 | 启动方式 | 三档策略 + 每项已开启功能的方式列表（可用性原因 / 上移 / 下移）+ 冷却 + 重试上限 | 未接线置灰并标「规划中」 |
| 9 | 右侧图标顺序 | 六个槽位开关 + 上移 / 下移 + 间距 | 最多 6 项、不重复 |
| 10 | 导入 / 导出 | 导出（SAF `CreateDocument`）/ 导入（SAF `OpenDocument`）/ 复制 JSON | 与持久化同一 Codec |
| 11 | 恢复 | 回滚上一份 / 恢复默认 | 恢复默认同样进「上一份」槽位，可再回滚 |

## 3. 交互契约

| 场景 | 行为 |
|---|---|
| 任意编辑 | 整份契约先经 `validateStatusBarContract`，违例即不落盘并把首条人话显示在预览卡下方；通过则写入 `StatusBarPrefs`，覆盖层服务监听同一文件实时重算 |
| 文字类输入（自定义文字 / 倒计时日期） | 防抖 400 / 600 ms 落盘，不逐键写盘；自定义文字清空且无倒计时 → 功能自动关闭（校验要求「开了必须有内容」） |
| 开启图标隐藏 | 默认模式「覆盖层遮罩」+ 默认隐藏电池 + 默认深色染色（遮罩模式必须有 `tintHex`）；如已选过其它模式则保留 |
| 开启自定义文字且文字为空 | 预填「深渊工具」 |
| 切到「手动指定」策略 | 为每项已开启功能补一个默认选择（校验要求逐项指定） |
| 歌词导入 | SAF 选 `.lrc` → 内部存储 `<sha256>.lrc` → 契约登记指纹与 basename（UTF-8 优先，GB18030 兜底；上限 1 MiB；无时间戳行即拒绝） |
| 通知访问授权 | 「去授权」→ `ACTION_NOTIFICATION_LISTENER_SETTINGS`（OEM 无此页时给人话手动路径） |
| 悬浮窗授权 | 「去授权」→ `onOpenCapability(Capability.OVERLAY)` |
| 启动 | `StatusBarLaunchController.launch`（`Dispatchers.Default`）：探测 → 计划 → 逐显示面 `VerifiedAction`；并发闸门被占 → 「正在启动，请稍候再点」 |
| 全部关闭 | 总开关落盘、显示面清空、实验性黑名单恢复（有 shell 时）、引擎停止、小组件 / 磁贴回到「未开启」 |

## 4. 显示面与读回（功能页可见的「当前由 XX 方式生效」）

| 显示面 | 读回依据 | 失效条件（UI 如实标注） |
|---|---|---|
| 悬浮窗覆盖层 | 窗口已挂载（`onAttachedToWindow`） | 悬浮窗撤销 / 进程被杀 / 锁屏与下拉面板不显示 |
| 通知内容行 | 引擎通知已发布且承载内容行标题 | 渠道关闭 / 划掉 / 进程被杀 |
| 通知小图标 | 已发布通知的 `icon == ic_stat_abyss` | 同上 |
| 桌面小组件 | 有小组件实例且 `updateAppWidget` 成功 | 小组件被移除 / 桌面替换 |
| 快捷磁贴 | `onTileAdded` 回调落盘 + 刷新请求成功 | 磁贴被移除 / 系统限制后台监听 |
| 应用内实时条 | 配置读回（页面局部状态，不伪造系统断言） | 离开功能页 |
| 系统图标黑名单（实验） | `settings get secure icon_blacklist` 与期望**完全相等** | OEM 回写 / 重启 / Shizuku 掉线 |

## 5. UI 纪律落点

- `ui_contrast_lint`：所有 `Text` 显式取色（托管容器 FilterChip / Button / OutlinedTextField 内由组件供给）。
- `ui_token_lint`：零硬编码色值 / 圆角 / 动效原语，语义色全部经 `ChipTone` 与 `MaterialTheme`。
- `ui_text_budget`：仅两处长文案带 `keep-text`（诚实边界声明、系统授权页缺失手动路径）。
- `N-UI-008`：页头返回键右舷镜像（`hudBackMirrored`）。
- `pr_guard` R1：无空 `onClick`。

## 6. 验收要点（详见 `QA-011`）

- AC-UI-01 零授权打开页面即可预览并使用通知行 / 小组件路径。
- AC-UI-02 无悬浮窗授权时一键启动 → 覆盖层方式被拦并给出人话与「去授权」，其余可达方式照常生效。
- AC-UI-03 全部方式失败 → 显示「已整体回滚」，系统与磁盘零残留。
- AC-UI-04 导入坏 JSON / 坏版本 / 未知枚举 → 被拒且当前配置不变。
- AC-UI-05 未接线方式置灰并显示「本批次未接线（规划中）」，不进尝试序列。
