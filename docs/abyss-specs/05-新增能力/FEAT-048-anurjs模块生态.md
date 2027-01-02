# FEAT-048 · anurjs 模块生态（ANUR-1）

> 状态：**已实现（v1 · 2026-12-13）** ｜ 优先级：**P1** ｜ 里程碑：**M-anur** ｜ 编制日期：**2026-12-13** ｜ 取代已下线的 `FEAT-014` 脚本实验室 ｜ 关联：`DC-022` / `SEC-012` / `QA-010`

| 规格编号 | `FEAT-048` |
| --- | --- |
| 当前状态 | 已实现（v1 · 2026-12-13） |
| 优先级 / 里程碑 | P1 / M-anur |


## 1. 目标

把「Android 端脚本生态」做成工具箱的主功能：用户安装 `.anur` 模块包，在宿主托管的容器里运行，
免 Root、特权操作经 Shizuku，模块的 bug 不能变成宿主的 bug。

## 2. 包格式（`.anur`，详见 DC-022）

纯 ZIP（无魔数），ZIP 注释 `ANUR/1`；`manifest.json` 必须是首条目且 STORED；
`META-INF/hashes.sha256`（sha256sum 格式，按路径排序，覆盖全部非 META-INF 文件）+
`META-INF/sig.ed25519`（对 `manifest || 0x00 || hashes` 的原始字节签名）。
MIME：`application/vnd.anur.module+zip`。

## 3. 清单（manifest.json）

- FROZEN：`spec=1`、`id`（小写点分 ≥3 字符）、`name`、`version`（语义化）、`kind`、
  `runtime`（`rhino` | `blueprint`）、`entry`、`capabilities[]`（唯一权限来源，禁 `*`）、
  `triggers[]`（`manual` 必含；`interval:<n>[smhd]` ≥60s；`broadcast:ACTION[:category]`；`boot`）、
  `author{name,key}`（`ed25519:` + 43 字符 Base64）。
- OPEN：`params{}`（int/enum/bool，schema 校验）、`faces[]`（session 恰一 / action ≤4 /
  tile·share·widget 预留）、`instances[]`（≤8 组参数预设）、`autoRevert`（写状态能力必填，秒）、
  `ephemeral`、`selftest`、`fallback{on,do,params}`、`ui{panel,icon,card,fullscreen}`。
- 能力标签语法：点分小写、2–4 段、≤32 字符（`settings.global.write` 这类三段合法）。

## 4. 能力模型

- 注册表 24 标签：L0 ×15（宿主 8 + 只读 7）/ L1 ×7（写系统状态，自动回滚）/ L2 ×2（每次确认）/ L3 ×0（禁用）。
- SHELL 类标签只有命令模板与参数 schema，无任意 shell；受保护设置键与系统应用拒写。
- 网关裁决顺序：限速（120/10s）→ 声明 → 认识 → 后台仅 L0 → 自检仅 L0 → 瞬态禁写 →
  参数校验 → 路由 → 风险策略（L1 需同意 / L2 逐次确认 / L3 拒）→ 执行（先读旧值，读不到不写）。
- 写前读旧值、登记回滚票（同目标合并取最早旧值、顺延时限）；到期恢复由 5–60s 心跳执行，落盘跨进程重启。
- 降级链（2026-12-18 接线）：打开会话与后台运行前先按本机能力可用性定运行方案。清单 `fallback`
  声明 `degrade` 的模块在缺核心能力时照常打开会话，脚本读到 `anur.self.degraded = true`、
  `missing`（缺的标签）与 `degradeReason`（原因），由脚本自己改走演示分支；`switch` 改从备用
  入口运行；`abort` 明确失败并写审计，不计入崩溃隔离。没有声明 `fallback` 的模块不定方案。

## 5. 脚本运行时（Rhino 1.8.1）

- 沙箱：`initSafeStandardObjects` + `ClassShutter` 全拒 + 解释模式 + `VERSION_ES6`（子集：let/const/箭头/模板串）。
- 预算：指令 10M（`observeInstructionCount` 抛 `Error` —— JS 的 catch/finally 拦不住）；
  动作 3s / 自检 5s / 单条能力 8s 截止时间。
- 宿主 API：`anur.cap/log/on/emit/action/self/store.get|set|del/ui.toast|render|state/notify/http.get`；
  值转换注意 Rhino 拼接串是 `ConsString`（一律按 `CharSequence` 收）。
- 崩溃隔离：10 分钟 3 次自动停用（窗口从首次出错算起），一次成功清零。

## 6. 容器与总线

- 卡片 DSL 十控件：`status/slider/switch/select/button/row/divider/note/progress/text`
  （不认识的一律拒装）；`bind` 模板绑定 `anur.ui.state()` 状态变量。
- 卡片交互（2026-12-18 接线）：`slider/switch/select` 按 `param` 回写——值先过清单 schema
  （类型、范围、步长、枚举项），存入该入口已保存的参数，再重开会话生效；`button` 触发
  `action` 指向的动作，结果走动作区。回写串行执行；参数未在清单声明或值不合法时拒绝并给出原因。
- 总线：事件全名 `<moduleId>:<short>`，payload JSON ≤4KiB，30 条/10s，订阅 ≤16/模块，
  订阅不跨运行存活；接线台可视化（发布方 → 订阅方，虚线 = 缺一端）。
- 实时刷新（2026-12-18 接线）：审计页与接线台跟着数据版本重绘——审计日志、总线连线图
  （新订阅 / 新发布方 / 撤销才加一）、回滚票各有一个版本号，页面收集它刷新，不做定时轮询。

## 7. 安装与信任（详见 SEC-012）

安装链：ZIP 结构 → 清单校验 → 引用存在 → 图标 PNG → 哈希 → 签名 → 信任裁决（固定表命中 =
内置；否则必须作者签名，**没有免签例外**）。声明 selftest 的模块装完即实测（只读沙箱）。

固定哈希表在应用装配时接入（`AnurBuiltinPins` → `AnurRegistry(pins = …)`，2026-12-18）：随 APK
分发的两个示例按内置信任装机；应用升级带来更高版本的示例时自动升级——旧版本同意过、新版本仍
声明的 L1 能力与停用状态保留，新加的 L1 能力要重新征得同意；同版本、用户自己装了更新版本、
装机记录的版本号读不懂三种情况都不动。安装与「打开方式」的文件读取都在 IO 线程执行，不占主线程。

随包自选模块（2027-01-02）：固定表新增四个官方模块（音量预设 / 临时不息屏 / 连通性检测 / 电量伪装），
字节随 APK 分发、哈希进 `PINS`，但列在 `AnurBuiltinPins.OPT_IN_IDS` 而不是 `IDS` —— 首启不自动装，
要用户在「模块仓库」页签里点「安装（无需下载）」；三个带 L1 写能力的模块自选才装是刻意的。
第二批（2027-01-02 晚）：再增四个全 L0 的随包自选模块（提示音与震动试听 / 猜数字 / 开发者状态速查 / 应用版本速查），
固定表 `PINS` 与 `OPT_IN_IDS` 同步为 10 项。
第三批（2027-01-02 晚）：再增六个随包自选模块（充电常亮 L1 / 显示密度 L1 / 应用统计 / 通知测试 / 久坐提醒 `interval:60m` /
公网 IP 查询，全部 L0 或自动回滚的 L1），固定表 16 项。宿主语言预算的 JavaScript 上限随之由 2% 调到 5%（N-LANG-001 §9 D-4，
目录白名单不变）。「模块仓库」页签搜索框下方有开发者入口（写一个模块 / 投稿我的模块，`AnurDeveloperLinks`）。
`validate_anur.py` 门禁对十六个包一视同仁（签名 / 资产字节 / 固定表三者不漂移）。

在线模块仓库（2027-01-01）：官方注册表 [`abyss-tool/Abyss-Modules`](https://github.com/abyss-tool/Abyss-Modules)
（对标 MCP 官方 registry + servers）的 `registry.json`（`anur-registry-v1`，DC-022 §9）是「模块仓库」页签的
唯一数据源。索引经 `.minisig` 验签（N-SEC-001 同一把官方钥，`AbyssChannels.ANUR_REGISTRY_JSON`）后解析，每条
条目再过 `AnurRegistryPolicy` 运行时白名单（id / 能力标签必须是宿主认识的 24 个之一 / 风险等级按宿主能力表
重算 / `minApp` 门槛 / 资产只认 GitHub Release 的 `.anur` 路径 / `abyss.*` 只允许官方条目），不合规条目进
「已拒收」点名，不展示、不可装。安装先下载到缓存目录并核对字节数与整包 SHA-256，再走与侧载完全相同的安装链
（固定哈希表 → 作者签名 → 信任裁决）；已装模块有更高版本时显示「更新到 x.y.z」，升级判定只用 `SemVer`。
下载后、安装前宿主再读包内清单与条目逐项比对（id / 版本 / 作者公钥逐字相等、清单能力不得多于条目登记 ——
仓库侧 CI 的 P3 / P4 在宿主侧重做一遍，`AnurRegistryPolicy.packageMismatch`）；错配的包不进安装链。
随包内置模块（整包哈希命中固定表）从仓库页签重装时直接读 APK 内的资产，不经网络；资产字节数与 SHA-256
必须与条目登记一致，否则仍按普通条目下载（`AnurScreens.bundledBytes` / `acceptBundled`）。

备份与迁移（`FEAT-018`，2026-12-18）：配置备份包的 `anur/` 分区带上已装模块的安装包原文与模块
存储。恢复时安装包不直接落盘，逐个交给上面的安装链重装（信任重新校验，被拒绝的逐个点名），
高风险能力的授权与停用状态不随备份迁移；装机索引与回滚票不入包。卸载模块会连同它的存储一起清除。
仓库目录按 `DC-022` 落在 `filesDir/anur/`；早期构建多接的一层（`anur/modules/index.json`）在启动时
自动上提（`AnurStoreLayout`），已装模块、同意与回滚票不丢。

## 8. 宿主入口

液态玻璃导航栏第 5 个标签「脚本」：模块库（「已安装」：启停 / 卸载 / SAF 安装；「模块仓库」：在线浏览 /
安装 / 更新）→ 模块详情 → 审计与接线台。

模块仓库页签（2027-01-02 完善）：搜索框（名称 / 简介 / 说明 / id / 作者 / 分类中文名 / 能力标签及其人话说明，
多词全命中，大小写不敏感）+ 分类下拉（只列当前目录里有的分类，单选用弹层不摆 FilterChip —— #395 口径）；
点卡片弹详情（说明全文、每项能力的人话解释与风险等级、作者、包体、发布日期、所需宿主版本、本机版本、
源码 / 主页链接），安装前看清「是谁签的、能做什么、从哪来」；有两个及以上可更新项时章节头给「全部更新」
（逐个下载 → 安装，结束汇报成功数）；章节头显示仓库更新日期；可安装集合为空与搜索无结果各有空态。
检索与分类是纯函数（`AnurStoreFilter`），界面只渲染结果。

模块详情（2026-12-18 完善）：授权后即时刷新；列出每项能力在本机是否可用与本次的运行方案
（正常 / 降级及原因）；清单里的参数预设一键套用并重开会话；显示包内模块图标；有待恢复的系统
修改时列出回滚票，可「立即恢复」而不必等到期。

审计页（2026-12-18 完善）：实时刷新；按裁决过滤（全部 / 拒绝 / 放行）；导出为 TSV；清空
（二次确认）；回滚票可「全部恢复」。

后台触发（2026-12-18 接线）：间隔模块出现才排队 WorkManager（15 分钟下限，按各模块声明的
周期判到期）；`broadcast` 触发器随模块启停 / 卸载按 `(action, category)` 动态注册与注销接收器
（`RECEIVER_NOT_EXPORTED`，同一模块 1 秒内不重复）；`boot` 触发器在 `BOOT_COMPLETED` 后延迟
10 秒以一次性 Work 执行，声明了 L1 及以上能力的模块在权限源不可用时跳过并写审计。后台运行
统一为 DAEMON 模式（网关只放行 L0），会话打开或上一次后台运行未结束时让行，不排队重入。

外部入口三条，均需用户在确认对话框里确认：`anur://s?m=<id>&p=key:val[&f=<face>]` 深链与
`.anurcard` 卡带文件（MIME `application/vnd.anur.card+json`，≤16 KiB，可带版本锁）点「打开」后
进入会话；`.anur` 模块包（MIME `application/vnd.anur.module+zip` 或 `.anur` 扩展名，≤8 MiB）
在文件管理器里用「打开方式」交给本应用，确认页列出名称 / id / 版本 / 作者 / 能力，点「安装」
走正常安装链。三者都由导出的 `AnurOpenActivity` 解析。深链与卡带的参数按清单清洗后交给该模块
的会话入口重开，不会自动触发动作；模块未安装 / 已停用 / 版本不符 / 入口不存在时提示原因并停在
模块库。详情页「分享」可复制当前参数的深链或导出卡带。

模块通知（2026-12-18）：模块经 `ui.notify` 发出的通知带一枚一次性令牌（仅内存、30 分钟有效、
绑定模块 id），点开直达该模块详情，不再二次确认；令牌核销一次即失效，换一个模块或过期都不认。

## 9. 工具与示例

`tools/anur_tool.py`（keygen/build/verify，纯标准库 RFC 8032 Ed25519，可复现构建）；
`samples/anur/` 十六个官方模块随 APK 内置（固定哈希表）。首启自动装的两个（v1.2.0）：一键提速 = L1 + 回滚，
卡片带档位下拉与按钮、三组参数预设（柔和 0.75 / 均衡 0.5 / 急速 0.25），清单声明 `fallback` ——
没有 Shizuku / Root 时脚本读到降级标记改走演示分支，一条设置都不写；电量播报 = L0 + 间隔，
卡片带播报按钮。随包自选的四个（v1.0.0，2027-01-02）：音量预设（`media.volume` ×3 路 + 预设 + 降级）、
临时不息屏（`settings.system.write screen_off_timeout`，1 小时恢复）、连通性检测（`net.fetch`，
每个按钮只测一个站点 —— 动作 3 秒预算）、电量伪装（`device.battery` 五形态）。第二批四个（v1.0.0，2027-01-02，
全部 L0）：提示音与震动试听（`media.tone` / `ui.haptic`，`kind: toy`）、猜数字（`ui.toast` + `anur.store`，`kind: game`）、
开发者状态速查（`settings.*.read` 七项分两个按钮）、应用版本速查（`pkg.info` + `fallback`）；前三者 v1.0.1
（参数名与动作名按宿主装载规则只用小写字母 / 数字 / `_`，v1.0.0 的包无法装载），应用版本速查 v1.0.0。
作者侧基础设施（模板仓库 / 可复用发布工作流 / Issue 投稿机器人 / 教程与宿主 API 速查）见模块仓库
`abyss-tool/Abyss-Modules` 的 `docs/` 与 `.github/`；实施记录 `docs/implementation/FEAT-048/2027-01-02_anurjs生态落地与第二批官方模块_实施记录.md`。
全部带包内 `icon.png`，由 `tools/anur_icons.py` 生成并自检（`--check`）。
门禁 `validate_anur.py`（第 25 步）保证示例、内置资产与固定表三者不漂移。

## 10. 实现索引

模块：`core:anur`（纯 JVM，134 测试）+ `feature:anur`（Android，50 测试）+ `app`（入口清单
过滤器 4 测试）；装配 `ServiceRegistry.anurRegistry`；shell 能力经归墟门面（PrivilegeClient 唯一取权入口）。
入口与触发实现在 `feature:anur` 的 `AnurOpenRequests.kt` / `AnurTriggers.kt` 与 `app` 的 `AnurOpenActivity.kt`；
内置示例的固定表与装机编排在 `AnurBuiltinPins.kt`，仓库目录布局与迁移在 `AnurStoreLayout.kt`；
备份分区经 `BackupEngine.anurBridge` 在应用装配时接入。
验收见 `QA-010`；安全模型见 `SEC-012`；二进制契约见 `DC-022`。
