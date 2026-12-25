# N-HFS-001 · HTTP 文件服务器

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（`:feature:weblab` 与网页预览共模块 + `:app` 双壳接线；纯 JVM HTTP 内核可单测）** ｜ 基线：**v0.12.144 / versionCode 313（开发仓 main 快照）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-HFS-001` |
| 所属域 | 05-新增能力（网络守护域 · 开发者工作台） |
| 当前状态 | 已实现 · 待真机回归（纯 JVM 最小 HTTP/1.1 内核 · token 鉴权 · Range 分块 · 路径穿越拒绝 · 目录转义 · 上传默认关二段确认 · 页面可见才运行已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.144 / 313`；`SPEC-INDEX.md` 登记 401 份（含本规格） |
| 关联规格 | `N-LSND-001`（生命周期绑定即停 / 自主会话纪律范式援引）、`SHL-009`（无系统写通道——只向用户授权的 SAF 根写）、`FEAT-039`（零权限）、`N-ZIP-001`（SAF 授权树范式）、`N-ENG-011`（地标） |
| 标签 | HTTP/1.1 自研内核 · token 鉴权 · Range 分块 · 路径穿越拒绝 · 生命周期绑定即停 · 上传默认关 |

---

## 0. 结论先行

- **一句话**：局域网 HTTP 文件服务 —— 共享目录（SAF 授权树）在浏览器中浏览与下载；**页面可见才运行，离开即停**（无后台常驻 —— `N-LSND-001` 同款纪律）；**全部请求须带 128bit 随机 token**，缺失 / 不符 → 403 且不回目录结构。
- **工程裁决**：内核纯 JVM 自研最小 HTTP/1.1（lantransfer `LsHttp` 同源纪律，不引第三方 HTTP 库）；共享根经 `ShareRoot` 抽象 —— SAF 适配层（Android）与 `FileRoot`（单测）共用同一套防线。
- **诚实边界**：无 Wi-Fi / 热点地址 → 明示错误不开服务（不冒充可用）；上传默认关（开启需二段确认，≤512 MiB 落 `uploads/`）；请求日志仅会话内存。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 电脑浏览器直接拿手机文件 | FR-001 / FR-003 |
| U2 | 不装第三方 HTTP 服务 | 全规格 |
| U3 | 大文件分块续传 | FR-004 |

### 1.2 非目标（范围外，明确不做）

1. **公网暴露**：只绑 wlan 接口；无鉴权网关 / HTTPS 终止（局域网语义边界）。
2. **FTP / WebDAV**：协议族不做（对标方案 §5.9 backlog）。
3. **二维码分享**：跨模块依赖未裁决，v1 显示可复制 URL（§9 如实标注）。

## 2. 现状锚点

| 锚点 | 实测结论 |
| --- | --- |
| `feature/lantransfer` | 纯 JVM HTTP/1.1 解析内核先例（LsHttp：请求行 / 头 / 分块传输 / 413 有界读）—— 本规格同源纪律自研 |
| `N-LSND-001` | 自主会话 + 页面离开即停纪律先例 |

## 3. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 纯 JVM 最小 HTTP/1.1：`ServerSocket(0)` 随机高位端口 + daemon accept 线程；方法白名单 GET/HEAD/PUT（其余 405）；畸形请求行 / 超长头（8KiB/64KiB 上限）断连；15 秒读超时 | `HttpShareKernel.Server` |
| FR-002 | 共享根 = SAF 授权树（持久权限）；服务页显示 `http://<wlan-ip>:<port>/?t=<token>` 可复制；无 wlan 地址不开服务 | `SafShareRoot` / `localWifiAddress` |
| FR-003 | 鉴权：一切请求校验 `?t=` 128bit token；403 响应零正文（不泄露目录结构）；目录列表极简 HTML（零脚本零外链，文件名 HTML 转义 + 控制字符剔除），链接自带 token | `dispatch` / `directoryHtml` |
| FR-004 | 下载：Range 单段 206 + `Content-Range`（尾段 / 后缀 / 开区间 / 整段=200 / 越界 416 / 多段 416）；`Accept-Ranges: bytes`；64KiB 分块流式 | `serveGet` / `parseRange` |
| FR-005 | 上传（默认关 + 二段确认）：PUT 限 `uploads/` 前缀；`Content-Length` 预检 + 流式双闸 512 MiB 上限；`createDocument` 落盘 | `servePut` / `openWrite` |
| FR-006 | 路径安全：URL 解码后 `..` 段 / 反斜杠 / 空段拒绝（400/404）；`FileRoot` 单测叠加 canonical 路径断言 | `decodeSafePath` |
| FR-007 | 生命周期：`DisposableEffect` onDispose 即 `stop()`（socket close → accept 退出）；请求日志会话内存 ≤200 行；开启 / 关闭写 `DiagnosticsLog`（NETWORK） | `HttpShareScreen` |

## 4. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `ShareRoot` | stat / list / open / openWrite | 共享根抽象；SAF 与 FileRoot 双实现 |
| `Entry` | name / isDirectory / size / mimeType? | 目录列表与 stat 共用 |
| `Server` | boundPort / token / stop() | 会话句柄；port=0 由内核分配 |

## 5. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 纯 JVM 内核（ARC-008） | `HttpShareKernel` 零 Android import；16 例真实 socket 单测 |
| 2 | 生命周期绑定即停 | 无 manifest 组件；`DisposableEffect` 结构性保证 |
| 3 | fail-closed | token 缺失 403 零正文；穿越 100% 拒；坏请求断连 |
| 4 | 权限矩阵 | 零权限（SAF 用户授权 + 自服务） |

## 6. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 无 token / 错 token → 403 且正文为空（`HttpShareKernelTest`） |
| AC-2 | 路径穿越（`../`、`%2e%2e`、反斜杠、`..` 段）100% 拒（400/404），`decodeSafePath` 段级校验单测 |
| AC-3 | Range：单段 206 / 尾段 / 后缀 / 开区间 / 整段 200 / 越界与多段 416，逐形态断言 |
| AC-4 | 上传：PUT 落 `uploads/` 201；越界前缀 400 且不落盘；超限 413；关闭态 405 |
| AC-5 | 目录列表转义：`a<b>&c.txt` 渲染为实体、零 `<script>`、链接带 token |
| AC-6 | 畸形请求行 / 超长头断连不崩；方法白名单外 405 |
| AC-7 | `bash tools/local_gate.sh --jvm` 31 步全绿；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 7. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/weblab/.../HttpShareKernel.kt` | HTTP 内核（解析 / 鉴权 / Range / 转义 / FileRoot，纯 JVM） |
| `feature/weblab/.../HttpShareScreen.kt` | 功能页 + `SafShareRoot` 适配层 |
| `feature/weblab/src/test/.../HttpShareKernelTest.kt` | 16 例真实 socket 契约单测 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 48 计数 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 8. 未做事项与待真机验证

1. **二维码直达**（qrcraft 模块复用）未做 —— 跨模块依赖待裁决（§9 登记，URL 可复制兜底）。
2. **限速 / 连接数上限**未做（v1 单线程 accept + 每连接 daemon 线程；局域网双三客户端场景真机实测后再决定）。
3. **热点场景**（无 Wi-Fi AP 但有软 AP）真机验证 `wlan*` 接口枚举覆盖面。
4. **keeps-alive**：每连接 `Connection: close`（关闭语义简化，浏览器兼容性真机验证）。

## 9. 依据

- 《深渊工具_逆向工具箱对标方案》M3 批次；「HTTP 文件服务器：局域网内经浏览器浏览和下载文件」缺口的内置裁决。
- 仓内先例：`N-LSND-001`（生命周期即停 + 纯 JVM 协议内核 + LsHttp 解析纪律）。
