# N-LSND-001 · 局域网互传（LocalSend 协议兼容收发端）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归（与 LocalSend 客户端的互通性尚未在真机验证）** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:lantransfer` 模块 + `:app` 装配，纯 JVM 协议内核可单测）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `2ad4b491`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-LSND-001` |
| 所属域 | 05-新增能力（网络守护域 · 局域网文件互传） |
| 当前状态 | 已实现 · 待真机回归（协议内核 / 功能页 / 双壳接线 / 工具目录登记已落库；回环端到端与 TLS 自检单测通过；**与 LocalSend 客户端的互通未经真机验证**，按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `aff68035`；`AppInfo.kt` = `0.12.124 / 293`；`SPEC-INDEX.md` 登记 382 份（含本规格） |
| 关联规格 | `ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 边界）、`FEAT-039`（权限矩阵 · 本工具零权限门槛）、`SHL-009`（V2 禁静默吞错）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退）、`ARC-006`（业务页零硬编码色彩）、`N-FPV-010`（FileProvider 分享入口） |
| 对标上游 | LocalSend（`localsend/localsend`，Apache-2.0）；协议规范 `localsend/protocol` README（Protocol v2.2）。本规格只做协议级兼容，不引入上游任何代码 |
| 标签 | localsend · 局域网 · 自签名证书 · 指纹固定 · 多播发现 · 接收确认 |

---

## 0. 结论先行

- **一句话**：把「局域网内手机与电脑互传文件」做成深渊工具的第 49 个 Gradle 模块 `:feature:lantransfer`：LocalSend Protocol v2.2 兼容的 HTTPS 收发端（纯 JVM 内核：协议编解码 / 文件名净化 / 自签名身份与指纹固定 / HTTP 收发 / 接收落盘 / 多播发现）+ 生命周期绑定的 Android 薄层 + 功能页，注册进工具目录「网络守护」域（零权限门槛）。
- **档位裁定：落在 A 档（LocalSend 协议兼容收发端）**。协议是纯 HTTPS + JSON，不依赖任何外部服务器；关键难点「自签名证书」用纯 JCA 路径解决（§1.4），整条 TLS 链路可由 JVM 单测用真实握手验证。
- **互通性口径（务必如实阅读）**：**没有真机 / 模拟器，本实现没有与任何 LocalSend 客户端做过一次真实互传**。已验证的只有三件事：① 线格式与状态码逐字段对照上游源码（`packages/core/src/http/dto_v2.rs` / `server/v2.rs` / `client/v2.rs` / `crypto/cert.rs` / `multicast/mod.rs`）；② 本实现自己的客户端与服务端在 127.0.0.1 上完成「注册 → 准备上传 → 接受 → 上传落盘 → 校验」全链路；③ 自签名身份能被标准 JSSE 出示并被指纹固定的客户端握手。安卓上的 TLS 栈（Conscrypt）、多播锁、`WifiManager` 行为均**未在真机验证**。
- **身份模型**：与上游一致 —— RSA-2048 软件密钥 + 自签名证书，指纹 = 证书 DER 的 SHA-256 大写十六进制。发送时把发现阶段拿到的指纹固定进 TLS 握手（不一致则握手失败，请求字节与文件内容都不会发出）。
- **诚实边界**：服务只在页面可见时运行，离开页面或切到后台即停止（无前台服务）；只监听局域网地址；只连接启用了加密的对端；接收方点「接收」之前不写任何文件。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 手机与电脑、手机与手机在同一 Wi-Fi 下直接传文件，不经过云、不消耗流量 | FR-001 / FR-003 / FR-004 |
| U2 | 对方装的是 LocalSend 时也能互传，不要求双方都装本工具 | FR-002（A 档的核心价值） |
| U3 | 接收前看清是谁、发来什么、多大，再决定收不收 | FR-005 |
| U4 | 自动发现同网段设备，找不到时能手动输地址 | FR-006 |
| U5 | 把文件挂成一个地址，让对方用浏览器自取 | FR-007 |
| U6 | 收到的文件能直接打开 / 分享出去 | FR-008 |

### 1.2 非目标（范围外，明确不做）

1. **不做后台常驻 / 前台服务**：退到后台或离开页面即停止监听。后台收文件需要前台服务，会触发 FGS 类型化评估（`N-CMP-002` 清单），不在本规格；
2. **不实现 LocalSend v3 草案与双向 TLS**：上游 `main` 分支在 v2 之外新增了 v3（配对 / 加密信封）与客户端证书校验；本规格只实现已发布客户端普遍使用的 v2。上游 v2 服务端对未出示客户端证书的发送方按「匿名」处理，仍可上传（见其 `server/v2.rs` 注释）；
3. **不支持 PIN 码**：对端要求 PIN（HTTP 401）时如实提示「本工具暂不支持」；
4. **不连接未加密（HTTP 模式）的对端**：宿主应用未声明 `usesCleartextTraffic`，`targetSdk 28` 下 Android 9 及以上平台默认禁止明文流量（§2）。本工具的客户端只连 HTTPS，关闭加密的 LocalSend 对端在设备列表里标注「未启用加密，无法连接」；
5. **不做 UPnP / 端口映射 / 公网暴露**，不做 IPv6 与蜂窝网络；
6. **发送时不附带 sha256**：计算整文件哈希需要把文件完整再读一遍，2GB 文件代价过高。传输完整性由 TLS（AEAD）保障；接收方向仍支持对端带 sha256 时的强校验（FR-010）；
7. **不消费预览图**（`preview` 字段只在报文模型里保留，不展示）；
8. **不改明文流量口径、不新增前台服务、不申请 `ACCESS_WIFI_STATE`**（局域网地址经 `NetworkInterface` 枚举）。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| LocalSend v2.2 | 上游协议规范：UDP 多播发现 + HTTPS JSON 接口（register / info / prepare-upload / upload / cancel / prepare-download / download） |
| 指纹 | 证书 DER 的 SHA-256，大写十六进制（64 位）。HTTPS 模式下就是设备身份 |
| 指纹固定 | 客户端在 TLS 握手阶段强制比对对端证书指纹与发现阶段拿到的指纹，不一致即握手失败 |
| 首次信任（TOFU） | 对端指纹未知（手动输入地址）时接受其合法自签名证书，并把实际看到的指纹交给用户核对 |
| 接收确认 | 接收方在页面上点「接收」之后，发送方才获得令牌并开始上传文件体 |
| 分享链接 | 把选中的文件挂到本机地址上，浏览器或下载 API 按会话拉取 |

### 1.4 档位裁定

| 候选 | 裁定 | 理由 |
| --- | --- | --- |
| **A 档：LocalSend 协议兼容收发端** | **本规格落地** | 协议是纯 HTTPS + JSON，无外部依赖；自签名身份可用纯 JCA 构造并被真实 TLS 握手验证（§6）。价值最大：对方无需安装本工具 |
| B 档：HTTP 文件服务器降级 | 不采用 | 宿主应用禁止明文流量（§2），HTTP 服务端在安卓上走不通；A 档已可行，无需降级 |

**自签名证书的技术路线**：任务建议用 Android Keystore（`KeyGenParameterSpec` 自带自签名证书）给 `SSLServerSocket` 提供证书。该路线**在无真机的沙箱里无法做最小可行验证**（Keystore 提供方在 JVM 单测里不存在，「Keystore 密钥能否用于服务端 TLS」存在平台差异）。因此采用上游 LocalSend 自身的模型：软件 RSA-2048 密钥 + 自签名证书（本实现用极简 DER 编码器直接构造），经自定义 `X509KeyManager` 交给 `SSLContext`，整条链路可单测。代价见 §8。

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | 已有 `INTERNET` / `ACCESS_NETWORK_STATE`；**没有** `ACCESS_WIFI_STATE`、`CHANGE_WIFI_MULTICAST_STATE`、`usesCleartextTraffic`、network security config |
| 明文流量口径 | 未声明 `usesCleartextTraffic` + `targetSdk 28` ⇒ Android 9 及以上默认**禁止明文 HTTP**。本工具服务端纯 HTTPS，客户端只连 HTTPS，与宿主口径一致 |
| 前台服务 | 清单内已有四个前台服务（定位 / 下载 / 电量 / 护盾），本工具**不新增** |
| JSON 口径 | 仓内统一 `kotlinx.serialization` + `kotlinx-serialization-json`（版本目录 `libs.kotlinx.serialization.json`），`core:common` 为 `implementation` 依赖，feature 模块须自行声明 |
| 二维码能力 | 仅 `feature:qrcraft` 持有 zxing（`com.google.zxing:core:3.5.4`）；`core:designsystem` / `core:common` 没有可复用的二维码入口。跨 feature 不能互相依赖，故本模块重复声明同一坐标 |
| `feature/downloader/DownloaderRepository.kt` | 零权限功能的存储边界先例：`getExternalFilesDir(null)/<模块>/`，内部存储兜底，FileProvider 分享 |
| `core/common/.../ToolCatalog.kt` | 「网络守护」域现有 network-audit / downloader 两项，均为零权限门槛 |
| 上游 `packages/core/src/crypto/cert.rs` | RSA-2048 软件密钥、`CN=LocalSend User` 无 SAN、有效期 1975 至 4096、指纹 = SHA-256(DER) 大写十六进制 |
| 上游 `packages/core/src/http/client/server_cert_verifier.rs` | 客户端校验对端证书：在有效期内 + 自签名可验证 +（已知指纹时）指纹一致 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 本机作为 LocalSend 服务端 | `LsServer`：绑定局域网地址，HTTPS 提供 register / info / prepare-upload / upload / cancel 五个 v2 接口；默认端口 53317，被占用时顺延并在报文里如实告知实际端口 |
| FR-002 | 本机作为 LocalSend 客户端 | `LsClient`：register / prepare-upload / upload / cancel / info；上传为定长流式，不在内存里缓冲整个文件 |
| FR-003 | 设备发现 | UDP 多播通告（224.0.0.167:53317，`MulticastLock`）+ 逐 IP 探测兜底（对子网内每台主机 `POST /register`）；收到通告后按协议回连 register |
| FR-004 | 手动地址 | 用户输入 `IPv4[:端口]` 作为发送目标（指纹未知 = 首次信任，页面提示核对指纹） |
| FR-005 | 接收确认 | prepare-upload 到达后页面列出对方别名 / 来源地址 / 指纹与文件清单，用户勾选后点「接收」或「拒绝」；确认之前不写盘 |
| FR-006 | 发送 | 选文件 → 选目标设备 → 发送；进度按文件上报；可取消（取消时尽力通知对端作废会话） |
| FR-007 | 分享链接 | 开启后 `info.download = true`，提供 prepare-download / download 与极简下载页 `GET /`（零 JS）；关闭即下线 |
| FR-008 | 已接收文件 | 列出接收目录内的文件，可打开 / 分享（统一 FileProvider） |
| FR-009 | 身份与指纹 | 首次使用生成身份并持久化（应用私有目录），指纹跨会话稳定；页面展示完整指纹（分组）与复制按钮，可把地址编码成二维码 |
| FR-010 | 接收校验 | 实际字节数必须等于声明；对端给了 sha256 则必须一致；否则拒绝落盘并删除临时文件 |
| FR-011 | 生命周期 | 页面 `ON_START` 起服务、`ON_STOP` 即停：关监听、释放多播锁、撤下待确认请求、中止发送；启动途中被停止则收掉刚起的监听 |
| FR-012 | 工具目录与双壳 | `ToolCatalog.ID_LAN_TRANSFER`（零权限）+ `AbyssRoot` 与 `PagingTabContent` 同批接线 |

## 4. 数据契约与 fail-closed

1. **报文解码**：未知字段忽略（对端新增字段不应导致拒绝）；缺必填字段 / 类型漂移 / 坏 JSON 一律拒绝并给人话（`LsProtocolException`），绝不猜值。`deviceType` 未知值按协议回退 `desktop`；
2. **成员准入**：地址必须是严格点分 IPv4、端口 1 至 65535、别名非空且不超过 64 字符、指纹非空且不超过 128 字符，任一不合规不入成员表；
3. **文件名净化**（`LsNames.sanitize`）：拒绝空名、超过 200 字符、含 `/` 或 `\`、`.` 与 `..`、绝对路径（`/` 开头、盘符、`~` 开头）、含控制字符、Windows 保留设备名；统一 NFC 并去掉尾部句点与空格。不合规的文件**不出现在接受集合里**（对端收不到令牌），同名文件依次编号避让，落位前再做一次「目标必须是接收目录的直接子项」断言；
4. **大小上限**：单文件 2 GiB。prepare-upload 阶段超限的文件标记为不可接收；upload 阶段 `Content-Length` 与声明不符直接 400；
5. **接收落盘**（`LsInbox.receive`）：写临时文件，长度与校验全部通过后才改名落位；任何一步失败都删除临时文件；写满声明长度后多读到任何一字节都拒绝；
6. **会话**：同时只允许一个上传会话（第二个请求 409）；令牌 + 会话 id + 对端地址三者同时匹配才接受文件体，否则 403；接收方超过 10 分钟不确认按拒绝处理并释放会话槽；对端在等待确认期间断开连接时立即释放会话槽（上游客户端取消等待时不调 `/cancel`，只断连）；
7. **指纹固定**：`LsPinnedTrustManager` 三步校验（有效期内 → 自签名可验证 → 指纹一致）；主名校验器恒真，**只能**与该信任管理器配套使用（对端证书无 SAN，身份由指纹承担）。服务端不校验客户端证书（v2 不要求双向 TLS）；
8. **身份持久化**：私钥 PKCS#8 与证书 DER 两个文件原子写入；恢复时校验证书自洽、私钥与证书配对（签名 / 验签探测），不配对或文件损坏即重建并如实告知「指纹已变化」；
9. **错误不静默**：对端取消传输、多播不可用、身份重建、逐个文件接收失败等原因全部进入页面告警区；连接级异常（握手失败、对端断开）不刷屏，传输中的文件结果一律经文件级回调上报；
10. **UiState 三态**：附近设备列表走 `UiState.Loading / Error / Data`，扫描期间保留上一份真实列表，不显示占位数据。

## 5. 页面结构

```
LanTransferHeader（标题 + HUD 返回键右舷镜像）
└─ LazyColumn
   ├─ StatusCard（服务状态：已停止 / 启动中 / 运行中 / 启动失败 + 人话原因
   │             本机名称（可改）· 本机地址 + 复制 · 设备指纹（分组）+ 复制 · 二维码开关）
   ├─ WarningsCard（告警，仅在有告警时出现）
   ├─ IncomingCard（收到传输请求：对方别名 / 来源 / 指纹 · 文件清单（可勾选，不合规文件置灰并给原因）· 接收 / 拒绝）
   ├─ TransferCard（接收进度：第几个文件 · 文件名 · 波浪进度条 · 已收 / 总量）
   ├─ 已接收文件（SectionHeader + 行：文件名 · 大小 · 时间 · 打开 / 分享；空态一句话）
   ├─ SendCard（选择文件 · 已选清单（可移除）· 发送到所选设备 / 取消发送 · 发送状态与进度
   │           · 开启分享链接 / 停止分享）
   ├─ 附近的设备（SectionHeader + 扫描指示 + 重新扫描）
   │   └─ UiState 三态 → LoadingState / ErrorState（可重试）/ 成员行（单选）/ 空态一句话
   ├─ 「仅探测了邻近主机」提示（仅大子网时出现）
   └─ ManualTargetCard（手动输入对方地址）
```

常驻边界文案：「仅局域网内可达，离开页面或切到后台即停止」。分享开启时提示：「浏览器打开本机地址即可下载这些文件，需忽略证书警告」。

色彩全部走 `MaterialTheme.colorScheme.*`（`ARC-006`）；每个 `Text` 显式取色（`N-UI-002` FR-003）；进度条使用 `core:designsystem` 的 `AbyssWavyProgress`；图标经 `AbyssIcons` 既有键取用（目录项复用未占用的 `send` 键）。

## 6. 测试计划（纯 JVM 单测，37 例）

- **最小可行验证**（`LsLoopbackTest`，共 11 例）：`LsTls.selfCheck` 用自签名身份起回环 TLS 服务端，指纹固定的客户端握手成功；指纹不符时握手被拒（原因码为指纹不符）；未给期望指纹时放行并记录实际指纹；客户端在发起连接之前拒绝未启用加密的对端；
- **回环端到端**（同上，本实现客户端 ↔ 本实现服务端，127.0.0.1）：注册（对端信息 / 实际指纹 / 成员回调）→ 准备上传 → 接受 → 上传落盘（字节一致、sha256 一致）；只接收部分文件时只给被选文件发令牌，借令牌上传被 403；校验和不符返回 422 且不留任何文件；拒绝 403 / 等待期间另一会话 409 / 对端断连撤回待确认请求；无人确认超时按拒绝处理并释放会话槽；分块传输可落盘、非法文件名与超限文件不被接受、错误令牌 403、缺参数 400、未知路由 404；声明长度与请求体不符返回 400；分享链接未分享时 403、分享后可列出与下载且文件名经 HTML 转义；
- **协议线格式**（`LsProtocolTest`，9 例）：通告编码带 `announce` 且可回读；register 解码忽略未知字段；缺端口即拒绝、未知协议不入成员表；可空字段不写 `null`、`download` 缺省 false；prepare-upload 报文往返；设备类型回退与非法成员拒绝；关闭加密或地址非法的对端不可作为发送目标；坏 JSON 与超长字段给人话拒绝；非 LocalSend 数据报被忽略；
- **净化与枚举**（`LsSafetyTest`，11 例）：路径穿越与绝对路径一律拒绝；合法文件名保留并去尾部句点；NFD 归一为 NFC；Windows 保留设备名；同名避让；IPv4 严格解析；24 位子网枚举；大子网取邻近主机；31 / 32 位子网；网卡优先级；人话字节与指纹分组；
- **身份**（`LsIdentityTest`，6 例）：自签名证书可被标准证书工厂解析且签名自洽；指纹等于证书 DER 的 SHA-256 大写十六进制；落盘读回指纹不变；私钥与证书不配对时拒绝恢复；身份文件损坏时重建并如实告知；证书字段（版本 / 主题 / 有效期）可逐项读回。

页面组合层（Composable）与安卓平台路径（Conscrypt TLS 栈、`MulticastLock`、`WifiManager`、SAF 文件读取）按仓库惯例不写 UI 测试，**均未在真机验证**，列入 §9。

## 7. 落地登记清单（本 PR 全量改动面）

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:lantransfer")`（第 49 个模块） |
| `feature/lantransfer/build.gradle.kts` | 新模块：与 downloader 模板同构；`kotlinx-serialization-json`（版本目录）+ `zxing:core:3.5.4`（与 qrcraft 同坐标） |
| `feature/lantransfer/.../core/LsProtocol.kt` | 协议常量与 v2.2 线格式 DTO / 编解码 |
| `feature/lantransfer/.../core/LsModels.kt` | 成员模型、设备类型、成员准入 |
| `feature/lantransfer/.../core/LsSafety.kt` | 文件名净化、同名避让、人话字节、指纹展示 |
| `feature/lantransfer/.../core/LsNet.kt` | IPv4 工具、子网枚举、局域网地址枚举 |
| `feature/lantransfer/.../core/LsIdentity.kt` | RSA 身份、自签名证书 DER 构造、身份持久化 |
| `feature/lantransfer/.../core/LsTls.kt` | 服务端密钥管理器、指纹固定信任管理器、TLS 自检 |
| `feature/lantransfer/.../core/LsHttp.kt` | HTTP/1.1 请求解析（定长 / 分块）与响应写出 |
| `feature/lantransfer/.../core/LsInbox.kt` | 接收落盘（临时文件 → 校验 → 改名） |
| `feature/lantransfer/.../core/LsServer.kt` | v2 服务端（发现 / 上传 / 取消 / 分享下载） |
| `feature/lantransfer/.../core/LsClient.kt` | v2 客户端（指纹固定） |
| `feature/lantransfer/.../core/LsDiscovery.kt` | UDP 多播发现与通告编解码 |
| `feature/lantransfer/.../LanTransferRepository.kt` | 生命周期绑定的仓储（服务 / 发现 / 发送 / 分享状态） |
| `feature/lantransfer/.../LanTransferScreen.kt` | 功能页 |
| `feature/lantransfer/src/test/...` | 37 例契约单测（四个测试类） |
| `app/build.gradle.kts` | 依赖登记 |
| `app/src/main/AndroidManifest.xml` | 新增普通权限 `CHANGE_WIFI_MULTICAST_STATE`（带注释）；无新组件 |
| `app/src/main/res/xml/file_paths.xml` | `external-files-path` + `files-path` 新增 `lantransfer/` |
| `app/.../AbyssRoot.kt` / `paging/PagingTabContent.kt` | 双壳 when 分支接线 |
| `core/common/.../ToolCatalog.kt` | `ID_LAN_TRANSFER` + `ToolDef`（网络守护域，零权限） |
| `core/common/src/test/.../ToolCatalogTest.kt` | 38 计数 + 权限矩阵 map + 零权限封闭集同步 |
| `tools/landmarks.txt` | 3 条地标（页面入口 / 协议编解码 / 服务端） |
| `README.md` | 能力全景 + 模块地图 + 计数同步（38 工具 / 46 模块 / 34 功能页） |
| `docs/abyss-specs/SPEC-INDEX.md` | 本规格登记（382 份） |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| **互通性未验证** | 没有真机 / 模拟器，未与 LocalSend 客户端做过真实互传。线格式与状态码已对照上游源码，但安卓 TLS 栈（Conscrypt）与上游 rustls 之间的握手细节、分块上传的实际形态只能靠真机回归确认（§9）。回归不通过时按缺陷修复，不宣称兼容 |
| 软件私钥 | 私钥是软件密钥，落应用私有目录；拿到该目录即可冒充本机身份。局域网互传的身份模型本就是「指纹人工比对 + 首次信任」，与上游 LocalSend 同级 |
| 多播不可靠 | 很多路由器与省电 Wi-Fi 不转发多播；多播锁拿不到、端口被占、网卡加入失败时自动退回逐 IP 探测并在页面告警 |
| 大子网探测不全 | 超过 /24 的网段只探测离本机最近的 254 台，页面提示「仅探测了邻近主机」 |
| 分享链接的暴露面 | 分享开启期间，同网段内任何能访问本机地址的设备都可以下载被分享的文件（与上游无 PIN 时的口径一致）。不开启分享就没有任何文件可被拉取 |
| 浏览器证书警告 | 分享地址是自签名 HTTPS，浏览器会先提示证书不受信，需用户手动继续 |
| 设备别名外泄 | 服务运行期间会在局域网内通告本机名称（默认机型名）与指纹，可改成任意名称 |
| 本地网络权限 | Android 16 起，`targetSdk 36` 及以上的应用访问局域网需要运行时「本地网络」权限。本应用当前 `targetSdk 28` 不受影响，升级 target 时须重新评估 |
| 接收目录随应用卸载删除 | 文件保存在应用专属目录（`getExternalFilesDir(null)/lantransfer/`），卸载即清除；需要长期保存请用「分享」转存 |

## 9. 真机回归清单（待排期）

1. **与 LocalSend 官方客户端互传（最高优先级）**：本机接收（对方发送，本机确认）与本机发送（对方确认）两个方向各至少一次；对方平台覆盖 Android 与桌面端；
2. 握手与证书：上游客户端对自签名证书的有效期 / 密钥长度 / 签名算法无报错；本机客户端对上游证书的指纹固定生效（改错一位指纹应握手失败）；
3. 发现：同一 Wi-Fi 下双方互相出现在设备列表；关闭多播（路由器禁用）后逐 IP 探测仍能找到对方；
4. 接收确认：部分接收、拒绝、对方取消（等待期间断连）、长时间不确认（10 分钟超时）四种路径的页面状态与会话槽释放；
5. 生命周期：切到后台、锁屏、跳到其他页面再返回，服务均应停止并可在回到页面后恢复；启动途中切走不应遗留监听端口；
6. 大文件：1 GB 以上文件的发送与接收进度、取消、校验；
7. 分享链接：桌面浏览器打开本机地址（忽略证书警告）下载文件；
8. 已接收文件的打开 / 分享（FileProvider 授权）；
9. 多播锁权限：`CHANGE_WIFI_MULTICAST_STATE` 为普通权限，确认无运行时弹窗；
10. HUD 主题（右舷返回键镜像）与 M3 动态色下的对比度。
