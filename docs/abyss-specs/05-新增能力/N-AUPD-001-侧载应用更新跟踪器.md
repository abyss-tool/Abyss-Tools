# N-AUPD-001 · 侧载应用更新跟踪器（GitHub Releases 源）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:appupdate` 模块 + `:app` 装配，纯 JVM 内核可单测）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `2ad4b491`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-AUPD-001` |
| 所属域 | 05-新增能力（系统工具域 · 侧载应用更新） |
| 当前状态 | 已实现 · 待真机回归（内核 / 传输层 / 功能页 / 双壳接线 / 工具目录登记已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2ad4b491`；`AppInfo.kt` = `0.12.118 / 287`；`SPEC-INDEX.md` 登记 376 份（含本规格） |
| 关联规格 | `ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 边界）、`FEAT-039`（权限矩阵）、`N-SEC-001`（摘要强制）、`N-UPD-004` / `ADR-016`（拉取域白名单与新域准入）、`SHL-009`（V2 禁静默吞错）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退） |
| 标签 | 侧载更新 · GitHub Releases · Obtainium · 签名证书比对 · fail-closed |

---

## 0. 结论先行

- **一句话**：把「从源头直接获取应用更新」做成深渊工具的第 45 个 Gradle 模块 `:feature:appupdate`：用户跟踪若干 `github.com/<owner>/<repo>`，工具读取其最新 Release，把已装版本与 Release 版本并排呈现，在**包名一致且签名证书指纹完全一致**的前提下下载 APK 并交给系统安装器确认安装。注册进工具目录「系统工具」域（工具 id `app-update`，零门槛可打开）。
- **对标与取舍**：行为对标 Obtainium（GPL，只借行为不引代码），且只做它的 GitHub Releases 子集。其它源类型（GitLab / F-Droid / 网页解析兜底 / 国内商店）明确不做，理由见 §1.2。
- **三道既有机制的复用（不另起一套）**：
  1. **拉取域白名单**：运行时每一跳请求都过 `core:update` 的 `FetchHostPolicy.check`。`api.github.com` 按 `ADR-016` §2.1 的准入方式登记进 `FetchHostPolicy.ALLOWED_HOSTS`；Release 资产域（`github.com` / `objects.githubusercontent.com` / `release-assets.githubusercontent.com`）本就在白名单内，直接复用。在此之上本功能再收窄一层（§4.1）。
  2. **安装通道**：复用 `core:update` 的 `ApkInstallGateway`（`:app` 的 `PackageInstallerApkGateway` 实现），经 `ServiceRegistry.apkInstallGateway` 注入功能页；不新造安装路径，也没有引入 Shizuku `pm install`。
  3. **摘要与版本比较**：文件摘要走 `core:update` 的 `Digests`，版本比较只走 `core:common` 的 `SemVer`。
- **诚实边界**：
  - 版本先后**只在两侧都是 SemVer 时**自动判定；任一侧不是（`1.2.3.4` / `2024.01.15` / `1.0` 都常见）就不判定，页面并列两个字符串并标「需人工判断」；
  - 一键安装**只在能比对签名时**提供：跟踪源必须关联一个已装应用，否则只展示 Release 信息与发布页入口；
  - 检查更新**由用户手动触发**：GitHub 匿名接口每小时 60 次，不做后台轮询与更新通知；
  - 密钥轮换后的更新会被拒绝（只认当前签名者，不采信签名历史）。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 侧装的应用没有商店推送更新，想知道有没有新版本 | FR-001 / FR-003 |
| U2 | 不想每次去浏览器翻 Release 页找对应架构的 APK | FR-004 / FR-005 |
| U3 | 更新包必须真的是「同一个作者」发的，不能被换成别的签名的包 | FR-006 |
| U4 | 版本号不规范时不要替用户猜，把两个版本号摆出来即可 | FR-003 |
| U5 | 限流、网络失败、校验失败、签名不符都要说清楚原因 | FR-007 / §4 |

### 1.2 非目标（范围外，明确不做）

1. **只支持 GitHub Releases 源**。以下源类型不做：
   - GitLab / Gitea / Codeberg 等其它托管平台：各自的 Release 接口与资产跳转形态不同，需要逐个适配并各自登记拉取域；
   - F-Droid：它是仓库签名而非开发者签名，应用的签名证书与 F-Droid 构建不一致，本规格「签名必须与已装应用一致」的放行条件在 F-Droid 更新上天然不成立，语义需要另行设计；
   - HTML 页面解析兜底（从任意网页里抓 APK 链接）：页面结构脆弱、站点随时改版，解析结果无法稳定复核，且会把拉取域扩大到任意站点，违背 `ADR-016` 的静态白名单原则；
   - 国内应用商店：抓取商店接口通常违反其服务条款（ToS），同样不做。
2. **不做后台定时检查与更新通知**：匿名额度有限，且通知需要新增权限与常驻任务，留待独立规格。
3. **不做 Shizuku 静默安装**：仓内没有「从文件路径 `pm install`」的既有封装，新增一条特权安装路径属于新的安全面，须独立评审；本规格一律经系统安装器由用户确认。
4. **不支持拆分安装包**（`.xapk` / `.apkm` / `.apks`）：只认 `.apk` 资产，装不了的包不假装能装。
5. **不渲染 Markdown**：Release 说明按纯文本截断展示。
6. 不申请任何新权限（`INTERNET` / `REQUEST_INSTALL_PACKAGES` / `QUERY_ALL_PACKAGES` 均已在清单中）。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 跟踪源 | 一个 GitHub 仓库（`owner/repo`）加一个可选关联的已装应用包名 |
| Release | `GET /repos/<owner>/<repo>/releases/latest` 返回的最新正式发布（GitHub 保证不含草稿与预发布） |
| 资产 | Release 的附件（`assets[]`），本功能只处理 `.apk` 结尾的资产 |
| 签名基线 | 被关联的已装应用的当前签名者证书 SHA-256 集合 |
| 需人工判断 | 任一侧版本号不是 SemVer 时的判定结论：不自动比较，由用户对照两个字符串决定 |

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `core/update/.../HttpTransport.kt` | `FetchHostPolicy` 是全仓唯一的运行时拉取域白名单（https 强制 + 精确主机匹配 + 重定向落点复检）。登记前含四个 GitHub 域，不含 `api.github.com` |
| `core/update/.../ApkInstallGateway.kt` | 安装网关接口 + `InstallExpectation`（versionCode 相等 + 不降级 + 签名证书指纹硬校验）。`:app` 的 `PackageInstallerApkGateway` 是唯一实现（PackageInstaller 会话 + 系统确认页转发 + 结果广播等待） |
| `core/shell/.../ShizukuCommands.kt` | 全部指令枚举中没有安装类命令；仓内唯一的 `pm install` 用法是隔离空间的 `pm install --user N --existing PKG`（把已装包登记到另一用户），不是从文件安装 |
| `core/common/.../SemVer.kt` | `parse` / `parseTag`（剥前导 `v`）是全仓唯一的版本比较实现，`compareTo` 遵循 SemVer 2.0.0（构建元数据不参与比较） |
| `core/update/.../AgentRelease.kt` | 「第三方 Release → 下载 → 摘要校验 → 网关安装」的既有先例，其 B-06 ② 资产地址仓库归属硬校验是本规格资产校验的直接参照 |
| `feature/guard/.../GuardScanEngine.kt` | 已装应用签名证书 SHA-256 的既有读法（API 28+ `GET_SIGNING_CERTIFICATES`，26 / 27 退回 `GET_SIGNATURES`） |
| `core/common/.../ToolCatalog.kt` | 「系统工具」域现有九项；`update` 图标键已存在且未被任何工具占用，零新增图标映射 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 添加跟踪源 | 输入 `owner/repo`、`github.com/owner/repo` 或完整 https 地址；`SourceRef.parse` 做 owner / repo 字符集白名单校验（§4.2），可选关联一个已装应用 |
| FR-002 | 跟踪清单持久化 | `filesDir/appupdate/sources.json`（`abyss-appupdate-sources-v1`），原子落盘；读取失败整份拒绝并提供显式「重置」出口 |
| FR-003 | 版本判定 | `VersionJudge`：两侧都能解析成 `SemVer` 才比较（有新版本 / 已是最新 / 已装版本更新）；否则「需人工判断」，页面并列显示已装版本与 Release 标签 |
| FR-004 | 检查更新 | 匿名 `GET …/releases/latest`，解析 `tag_name` / `name` / `published_at` / `html_url` / `body` 与 `assets[]`（名称 / 大小 / 下载地址 / digest） |
| FR-005 | 安装包选择 | 多个 APK 时自动推荐：优先 `arm64-v8a`，其次 `universal`，其余保持 GitHub 原始顺序；同一架构档内 debug / unsigned 构建靠后；用户可手选 |
| FR-006 | 下载与安装 | 下载到 `cacheDir/appupdate/`（进度 + 体量核对 + 资产带 digest 时 SHA-256 强校验）→ 包名归属校验 → 签名证书指纹集合比对 → `ApkInstallGateway.install(file, InstallExpectation)` → 系统确认页 |
| FR-007 | 人话错误 | 限流（403 / 429）给出恢复时间；404 / 5xx / 白名单拒绝 / 校验失败 / 签名不符（并列展示两枚指纹）/ 版本不可判定均有对应文案 |
| FR-008 | 发布页入口 | 「在浏览器打开发布页」只接受 `https://github.com/…` 地址（`html_url` 来自远端，交给 Intent 前必须过形态校验） |
| FR-009 | 工具目录登记 | `ToolCatalog.ID_APP_UPDATE`，`required` 为空集，图标复用 `update` 键 |
| FR-010 | 双壳接线 | `AbyssRoot` 与 `PagingTabContent` 的 `when(toolId)` 分支同批接线 |

### 3.1 权限模型的登记口径（与任务书的差异说明）

任务书给出的口径是「`required` 为空集 + `shizukuDual("检查更新", "下载安装")`」。实装调研的结论是这条口径无法如实成立：

- 仓内**不存在** Shizuku 静默安装通道（§2 第 3 行），任务书同时要求「安装必须复用既有通道，不要另起一套」；
- 因此安装只能走 `ApkInstallGateway`，它依赖的是**「安装未知应用」授权**（`Capability.INSTALL_UNKNOWN`）与系统确认页，与 Shizuku 无关。

如实登记为：

| 模式 | 所需能力 | 说明 |
| --- | --- | --- |
| 检查更新 | 无 | 无需授权 |
| 下载安装 | `INSTALL_UNKNOWN` | 经系统安装器确认安装 |

`required` 仍为空集（页面零门槛可打开，工具 id 进入 `ToolCatalogTest` 的零权限封闭集）。模式名与任务书一致。如后续要提供 Shizuku 静默安装，须按非目标 3 另行评审后再登记对应模式。

## 4. 数据契约与 fail-closed

### 4.1 URL 白名单（两道闸，缺一不可）

1. **拉取域白名单（既有机制）**：`GitHubReleaseApi` 对**每一跳**请求（含重定向落点）先调用 `FetchHostPolicy.check`。不合规的地址一个字节都不会发出。`api.github.com` 的登记见 §7（`FetchHostPolicy` 与 `ADR-016` 修订记录）。
2. **本功能的收紧口径**（`GitHubReleasePolicy`，纯 JVM 可单测）：

| 对象 | 规则 | 拒绝原因示例 |
| --- | --- | --- |
| API 请求的每一跳 | https + 主机恰为 `api.github.com` + 路径恰为 `/repos/<owner>/<repo>/releases/latest` + 无查询串 / 片段 / 用户信息 / 端口 | 接口地址不符合预期形态 |
| 资产的初始地址 | https + 主机恰为 `github.com` + 路径以 `/<owner>/<repo>/releases/download/` 开头（大小写无关） | 资产地址不属于本仓库的 Release |
| 资产下载的重定向落点 | https + 主机属于 Release 资产三域（`github.com` / `objects.githubusercontent.com` / `release-assets.githubusercontent.com`） | 重定向落点不在 Release 资产域 |
| 发布页地址 | https + 主机恰为 `github.com` | 发布页地址不在 GitHub 网页域内 |

仓库归属以**最终生效的 API 地址**为准：GitHub 对改名的仓库返回 301，跟随后的新地址才是资产应当归属的仓库。

### 4.2 输入白名单

- **owner**：`^[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$`，最长 39（字母数字 + 单个连字符，不以连字符开头或结尾）；
- **repo**：`^[A-Za-z0-9](?:[A-Za-z0-9_.-]*[A-Za-z0-9])?$`，最长 100（首尾必须是字母数字）；
- **包名**：`^[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+$`。

owner / repo 会被拼进请求路径与资产归属前缀，包名会被拼进 `PackageManager` 查询，因此都只放行上述字符集，其余一律拒绝。

### 4.3 Release 数据

| 情形 | 处理 |
| --- | --- |
| 空响应 / 顶层不是对象 / 类型不符 | 整份拒绝 |
| 缺少 `tag_name` / `html_url` / `assets`，或 `tag_name` / `html_url` 为空白 | 整份拒绝（GitHub 的错误响应体正是在这里被拦下） |
| `assets` 为空数组 | 合法状态，页面提示「该 Release 没有提供 APK 附件」 |
| `name` / `body` / `published_at` 为 null | 合法，展示时退回版本标签 / 不显示 |
| 资产缺少名称 / 大小 / 下载地址 | 整份拒绝（不静默丢弃某条资产） |
| `digest` 缺省（旧资产） | 视为「无摘要」，页面如实标注「GitHub 未提供摘要」 |
| `digest` 存在但不是 `sha256:<64 位十六进制>` | 整份拒绝（无法按声明完成校验的资产不提供下载） |
| 未知字段 | 忽略（GitHub 持续加字段，保持前向兼容） |

### 4.4 跟踪清单 `sources.json`

坏 JSON / 缺字段 / `schema` 不符 / 仓库地址或包名不合白名单 / 重复仓库，一律**整份拒绝**并指出第几条有问题。不返回「部分成功」的清单：把坏清单当成空清单展示，下一次添加就会覆盖掉用户原有的数据。损坏时页面提供显式的「重置跟踪清单」入口（带确认），由用户决定是否放弃原文件。

### 4.5 下载与安装

1. 下载写入 `<文件名>.part`，完成体量核对与摘要校验后才改名为正式文件；任何一步失败都删除残留文件；
2. 体量核对：响应头 `Content-Length` 与 GitHub 声明的 `size` 不符即拒；下载完成后实际字节数必须等于声明值；
3. 摘要：资产带 `digest` 时必须相等；未提供摘要时不做摘要校验，并在页面如实说明；
4. 包名归属：APK 的包名必须等于被跟踪的应用；
5. 签名：待装 APK 与已装应用的**当前签名者指纹集合**必须完全相等（多签名者时数量与每一枚都要相同）；
6. 安装：附带 `InstallExpectation(expectedVersionCode = APK 实际版本号, expectedSigningCertSha256 = 已装应用的唯一指纹)`，网关在会话提交前再次核对不降级与指纹；
7. 安装结束（无论成败）删除缓存中的 APK。

## 5. 页面结构

```
AppUpdateHeader（标题 + HUD 返回键右舷镜像）
└─ LazyColumn
   ├─ ScopeNote（两条边界声明：只支持 GitHub Releases / 安装前核对包名与签名）
   ├─ WarnBanner（页面级错误：清单保存失败 / 无法打开发布页 / 无法打开设置页）
   ├─ InstallPermissionBanner（仅当缺少「安装未知应用」授权时：去授权 / 稍后）
   ├─ 清单 UiState 三态
   │    ├─ Loading → LoadingState
   │    ├─ Error   → ErrorState（重试）+「重置跟踪清单」（二次确认）
   │    └─ Data    → 空态 EmptyState，或 TrackedSourceCard × N
   └─ 「添加跟踪源」按钮
TrackedSourceCard
├─ 标题行（owner/repo · 检查按钮 · 移除按钮）
├─ AppAssociationRow（已关联应用与已装版本 / 未关联 / 已卸载 · 选择或更换）
├─ 检查失败横幅（已有数据时保留旧数据，失败以横幅呈现）
└─ ReleasePanel
   ├─ 标题 + 判定结论徽章（有新版本 / 已是最新 / 已装版本更新 / 需人工判断 / 未关联已装应用）
   ├─ 最新版本 · 发布时间 · 已装版本（需人工判断时附原因）
   ├─ 「在浏览器打开发布页」
   ├─ 安装包选择（APK 资产芯片，标注架构与体量）+ 所选资产摘要说明
   ├─ InstallPanel（下载并安装 / 进度与阶段文案 / 失败原因与重试 / 安装成功）
   └─ 更新说明（纯文本，超过 400 字截断）
对话框：添加跟踪源（地址即时校验 + 可选关联应用）/ 应用选择器（按名称或包名过滤，可含系统应用）/ 移除确认 / 重置确认
```

取色全部走主题 role；每个 `Text` 显式取色；进度条走 `core:designsystem` 的 `AbyssWavyProgress`。

## 6. 测试计划（纯 JVM 单测，`:feature:appupdate` 105 例）

| 测试类 | 覆盖 |
| --- | --- |
| `SourceRefTest` | 三种输入写法 / 深路径与查询串 / 大小写保留与身份键 / 非 GitHub 主机、http、ssh、非法字符、越界长度全部拒绝 / 包名白名单 |
| `GitHubReleaseParserTest` | 完整响应 / 未知字段兼容 / digest 归一与缺省 / 错误响应体被拒 / 缺字段与坏 JSON 拒绝 / 空 assets 合法 / digest 形态 / 说明截断 / 时间格式化 |
| `VersionVerdictTest` | SemVer 三种结论 / `v` 前缀 / 数值比较 / 预发布排序 / 构建元数据不参与 / 非 SemVer 两侧与单侧均需人工判断 |
| `ReleaseAssetSelectorTest` | arm64 优先其次 universal / 其余保持原序 / debug 与 unsigned 靠后 / 只认 `.apk` / 无 APK 时不推荐 / 排序稳定 / 架构识别 |
| `TrackedStoreTest` | 编解码往返 / 未知字段兼容 / 坏 JSON、schema 不符、缺字段、条目非法、重复仓库整份拒绝 / 增删改关联 / 文件读写与损坏文件读取失败 |
| `GitHubReleasePolicyTest` | API 地址拼接与解析 / 非 API 主机与不合规路径 / 资产归属校验（含前缀拼接陷阱、仿冒主机）/ 重定向落点三域 / 发布页地址 |
| `GitHubApiTest` | 规定请求头且不带令牌 / 手动重定向 / 跳转白名单外主机时拒绝且不发起请求 / 改名 301 / 重定向上限 / 限流与 404、5xx 人话 / 下载校验、摘要不符与体量不符时删除文件 / 取消不留残留 |
| `SignatureGateTest` | 一致放行 / 不一致拒绝 / 多签名者数量不同拒绝 / 任一侧读不到签名拒绝 / 指纹展示形态 |
| `AppUpdateFormatTest` | 字节换算 / 判定结论与安装阶段的屏幕用语 |

另：`FetchHostPolicyTest` 新增「官方五域放行」与「API 域只放行精确主机」两例（`:core:update`）；`ToolCatalogTest` 计数与零权限封闭集同步（`:core:common`）。

签名读取（`ApkSignatureReader`）与安装编排（`AppUpdateInstaller`）依赖 `PackageManager`，按仓库惯例不做 JVM 单测，由 §9 的真机回归覆盖；页面组合层同样不写 UI 测试。

## 7. 落地登记清单（本批次全量改动面）

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:appupdate")`（第 45 个模块） |
| `feature/appupdate/build.gradle.kts` | 新模块（依赖 `core:common` / `core:designsystem` / `core:update` 与既有的 kotlinx-serialization 坐标） |
| `feature/appupdate/.../SourceRef.kt` | 跟踪源与包名白名单 |
| `feature/appupdate/.../GitHubReleaseParser.kt` | Release 解析内核 |
| `feature/appupdate/.../VersionVerdict.kt` | 版本裁决内核 |
| `feature/appupdate/.../ReleaseAssetSelector.kt` | 安装包择优内核 |
| `feature/appupdate/.../TrackedStore.kt` | `sources.json` 编解码 |
| `feature/appupdate/.../GitHubReleasePolicy.kt` | URL 收紧口径 |
| `feature/appupdate/.../GitHubReleaseApi.kt` | 传输层（`HttpURLConnection`，逐跳白名单，限流人话，下载校验） |
| `feature/appupdate/.../SignatureGate.kt` | 签名指纹集合裁决 |
| `feature/appupdate/.../ApkSignatureReader.kt` | Android 薄层：签名证书读取 |
| `feature/appupdate/.../AppUpdateInstaller.kt` | Android 薄层：下载 → 门禁 → 安装编排 |
| `feature/appupdate/.../AppUpdateFormat.kt` | 展示用纯函数 |
| `feature/appupdate/.../AppUpdateScreen.kt` | 功能页 |
| `feature/appupdate/src/test/...` | 九个测试类共 105 例 |
| `core/update/.../HttpTransport.kt` | `FetchHostPolicy.ALLOWED_HOSTS` 登记 `api.github.com` |
| `core/update/src/test/.../UpdateEngineTest.kt` | `FetchHostPolicyTest` 同步 |
| `core/plugin/.../ChannelPolicy.kt` | 资产域集合注释与事实对齐（行为不变） |
| `core/common/.../ToolCatalog.kt` | `ID_APP_UPDATE` + `ToolDef`（系统工具域） |
| `core/common/src/test/.../ToolCatalogTest.kt` | 34 计数 + 权限矩阵 map + 零权限封闭集 |
| `app/build.gradle.kts` | 依赖登记 |
| `app/.../AbyssApplication.kt` | `ServiceRegistry.apkInstallGateway` 暴露既有安装网关 |
| `app/.../AbyssRoot.kt` / `ui/paging/PagingTabContent.kt` | 双壳 when 分支接线 |
| `app/src/main/AndroidManifest.xml` | 未动（零新组件、零新权限） |
| `app/src/main/res/xml/file_paths.xml` | 未动（安装经 PackageInstaller 会话写入，不经 FileProvider） |
| `docs/abyss-specs/10-架构决策记录/ADR-016-…md` | §2.1 追加 `api.github.com` 的准入记录 |
| `docs/ARCHITECTURE.md` | 拉取域白名单计数同步（四域 → 五域） |
| `tools/landmarks.txt` | 三条地标（页面入口 / 解析内核 / 传输层） |
| `README.md` | 能力全景 + 模块地图 + 计数同步（32 工具 / 42 模块 / 30 功能页） |
| `docs/abyss-specs/SPEC-INDEX.md` | 本规格登记（376 份） |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 匿名额度 | 每小时 60 次（按出口 IP 计）。检查由用户手动触发，不做自动批量轮询；额度用尽时给出恢复时间 |
| 版本号不规范 | 不自动判定、不补零、不截段；并列展示两个版本号由人判断。判定只是建议，安装始终由用户发起 |
| 签名读取的强度 | `getPackageArchiveInfo` 只解析签名块中的证书，不验证签名链的密码学正确性；那一步由系统安装器在提交时完成 |
| 密钥轮换 | 只认当前签名者，不采信签名历史：轮换后的更新会被拒绝并展示两枚指纹，用户可在发布页手动安装 |
| 资产无摘要 | 2025 年 6 月之前上传的资产没有 `digest`：此时不做摘要校验（页面明示），完整性只由 TLS 与随后的签名比对兜底 |
| 改名仓库 | 跟随 301 并以最终地址锚定资产归属；用户清单里保留的是旧名 |
| 大陆网络 | `api.github.com` 与资产域在部分网络下不可达：失败按网络错误如实上屏，不接入镜像（镜像会改变资产来源的归属判断） |
| 取消与离开页面 | 下载中途离开页面会取消并删除残留；已提交给系统安装器的会话不受页面生命周期影响，由系统确认页决定结果 |
| 系统确认页 | 安装始终弹出系统确认页，本工具不做也不宣称静默安装 |

## 9. 真机回归清单（待排期）

1. 添加跟踪源三种写法（`owner/repo` / `github.com/…` / 完整 https）与非法输入的即时提示；
2. 关联已装应用后检查更新：版本三态（有新版本 / 已是最新 / 需人工判断）各取一个真实仓库验证；
3. 下载进度、体量核对与带 `digest` 资产的 SHA-256 校验；
4. 签名一致的应用完成「下载并安装」并在系统确认页安装成功；
5. 签名不一致的 APK 被拒绝，页面并列展示两枚指纹；
6. 未关联应用 / 应用已卸载时安装按钮不可用且给出原因；
7. 缺少「安装未知应用」授权时的指路横幅与授权后的重试；
8. 限流（连续检查超过额度）与断网、404 仓库的人话提示；
9. 跟踪清单的持久化（杀进程后回读）与人为损坏文件后的读取失败与重置；
10. HUD 主题（右舷返回键镜像）与深色模式下的对比度。
