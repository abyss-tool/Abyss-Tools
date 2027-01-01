# M7 合并后核查 · C5 配对与授权 UX 完整规格（2027-01-01）

> 阶段：「M7 后端合并后安全核查与生产准入验收」（DL-028）——补齐《M7_准入_安全结论.md》C5 条件。
> 规格对象：main `f298911e`（PR #391 合并态 + 本轮修复后）的实际 UI 与状态机。
> 红线（授权书明示）：配对必须由用户主动发起并明确授权；严禁自动扫描静默配对、隐藏配对状态、
> 绕过用户确认的自动授权、未经确认复用其它设备配对凭据。

---

## 0. 规格对象定位（实际代码，非设计稿）

| 界面/状态面 | 代码位置 |
|---|---|
| 配对向导（底部弹层） | `feature/shizukukit/NexusPrivilegeCenter.kt` `WirelessPairingSheet` |
| 向导纯逻辑（地址/配对码校验、电脑命令） | `NexusConsoleLogic.kt` `WirelessDebugGuide` |
| 自动发现（mDNS） | `AdbWirelessDiscovery.kt`（`_adb-tls-pairing._tcp` / `_adb-tls-connect._tcp`） |
| 内置特权授权卡（路线选择/连接/断开/撤销配对） | `NexusBuiltinAuthorization.kt` `NexusBuiltinAuthorizationCard` |
| 通道事实扇出与授权动作 | `app/backend/PrivilegeCenterController.kt`（authorizeWireless / disconnectWireless / revokeWirelessPairing） |
| 后端授权闭环 | `core/privilege/backend/adbwireless/AdbWirelessBackend.kt`（authorize / verifyGrantedCapabilities / revokeAuthorization / revokePairing） |
| 无线激活（拉起常驻服务） | `AbyssApplication.startViaWirelessResult` + `NexusDaemonBackend`（WIRELESS_ADB 路线） |

---

## 1. C5-A 首次配对规格

| 要求 | 实际行为（代码证据） | 结论 |
|---|---|---|
| 用户主动进入配对界面 | 配对向导仅由两个显式入口打开：授权卡「配对…」按钮（`onOpenPairing`）或通道总览「配对向导」；无任何自动弹出路径 | ✅ |
| 清楚说明需要完成的系统操作 | 向导步骤文案：①「打开开发者选项，进入无线调试，点按使用配对码配对设备，记下地址与 6 位配对码」②「回到无线调试主页，记下主页显示的连接地址（与配对地址不同）」③ 电脑备用命令说明 | ✅ |
| 显示配对状态 | `busy`（配对中）、`paired`（已配对）、`pairNote`（结果人话：成功含设备配对标识；失败含原因——配对码不正确 / 已过期 / 通道超时各自可区分） | ✅ |
| 用户明确输入配对信息 | 配对码输入框过滤为数字且限 6 位（`filter { '0'..'9' }.take(6)`）；`WirelessDebugGuide.validCode`（恰 6 位数字）不满足则「在应用内配对」按钮禁用 | ✅ |
| 成功/失败状态可区分 | 成功 = 「配对成功，设备的配对标识是 <GUID 十六进制>，现在可以连接并启动归墟」；失败 = 「配对没有成功：<人话原因>」——`AbyssApplication.pairWireless` | ✅ |
| 展示目标设备身份 | ① 配对成功显示设备 GUID（十六进制）；② 自动发现时显示 mDNS 服务名与地址（已发现的配对地址直接填入输入框，用户可见可改）；③ 连接前显示「已配对（配对密钥在位）」状态 | ✅（配对前身份显示依赖 mDNS 服务名 + 地址，见 §5 残留） |

**「自动发现 ≠ 自动配对」纪律核验**（授权书红线）：`AdbWirelessDiscovery` 仅把发现的地址**填进输入框**（用户可见、可改、可不用）；配对本身**恒需用户输入六位码 + 点按「在应用内配对」**（`onPairWireless` 仅由该按钮触发）；无任何「发现即连」「发现即配对」路径（代码零静默配对入口——grep 证实 `pair()` 调用链唯一来自用户按钮）。发现失败仅回退手动输入，不影响其余功能。✅

## 2. C5-B 已配对连接规格

| 要求 | 实际行为 | 结论 |
|---|---|---|
| 显示已配对设备 | 授权卡：「已配对过，填写无线调试主界面的 IP 与端口后连接并启动」/「还没有配对：先点配对」（`pairedKeyPresent` 快照，零推断） | ✅ |
| 显示连接状态 | 「已连接 <host:port>」（endpoint 快照）；busy 态「连接并启动中…」 | ✅ |
| 显示身份和能力范围 | 断言后「身份：ADB Shell（shell 域）」；通道范围说明文案：「仅限 shell 域命令面（uid 2000）；本后端只做配对/连接/身份断言，工具命令经归墟常驻服务执行」 | ✅ |
| 连接状态 ≠ 全部权限 | 相位标签区分「已就绪 · 待断言」与「已授权」；授权卡顶部相位（AUTHORIZED/VERIFYING/失败态等 `builtinPhaseLabel` 全集人话） | ✅ |
| 身份验证未完成前不允许执行操作 | 后端层强制：`authorize()` 返回句柄前必经 `verifyGrantedCapabilities()`（`id` 读回 + 判级）；`requestAuthorization()` 无参入口对已配对未连接/未配对均 fail-closed 人话 | ✅ |

## 3. C5-C 断线与重连规格

| 场景 | 处理逻辑（代码证据） | 结论 |
|---|---|---|
| 网络变化 | 每命令新建 TCP+TLS（无长连接状态残留）；失败 → `verifyGrantedCapabilities` 失败 → 断言失效 + 人话错误（「连接超时：请确认无线调试已开启、地址与端口正确」等） | ✅ |
| 设备休眠 | 同上（通道不可达即失败；无重试风暴——单次超时 20s / 断言超时按 `READBACK_TIMEOUT_MS`） | ✅ |
| 连接超时 | `WirelessAdb.describe`（SocketTimeout → 人话指引）；超时不计为成功 | ✅ |
| 用户撤销授权（系统侧「忘记此设备/撤销调试授权」） | 设备删除本机公钥 → 下次 TLS 连接被设备拒绝 → 断言失败 → 断言失效、人话失败（不复活授权） | ✅ |
| 配对失效 / 端口变化 | adbd 端口随机化（源码证实）→ 旧地址不可达 → 人话失败；用户重发现/重输地址后重连 | ✅ |
| 凭据错误 | 连接时证书被拒 → TLS 失败人话；`corruptKeyFileIsTreatedAsAbsentAndRegenerated`（损坏密钥按缺失重新生成） | ✅ |
| **重连成功 ≠ 授权有效** | 每次重新 `authorize()` 都重跑 `id` 断言；`asserted` 缓存在断开/失败时即时作废（「读取面即失效面」——`AdbWirelessBackend.asserted` getter）；`disconnectClearsAssertionButKeepsPairingKey` 回归钉死 | ✅ |

## 4. C5-D 凭据与撤销规格

| 要求 | 实际行为 | 结论 |
|---|---|---|
| 凭据安全保存 | PKCS#8 → `filesDir/wireless-adb/adbkey.pk8`（应用私有目录；本轮修复：先收紧权限（owner-only）再写内容；配对码与密钥零日志输出点） | ✅（应用私有目录形态；AndroidKeyStore 迁移为登记残留，见 §5） |
| 不暴露配对密钥 | 公钥串仅用于协议交换（PeerInfo）；私钥/公钥串无任何 UI 展示点；审计行不含密钥/配对码/地址以外的敏感值 | ✅ |
| 用户可主动撤销配对 | 本轮补齐「撤销配对」按钮（`revokePairing`：断开 + 删除配对密钥 + 断言失效）；原「断开」保留（忘地址留密钥） | ✅（本轮新增） |
| 撤销后旧会话失效 | 断言即时作废 + endpoint 清除 + 密钥删除——`revokePairingClearsKeyEndpointAndAssertion` 回归 | ✅ |
| 重新配对需重新授权 | 删钥后 `requestAuthorization` 走「未配对」人话；重配对须用户再输新六位码（系统侧弹窗出码）；新密钥 = 新身份 | ✅ |
| UI 准确反映撤销结果 | `pairedKeyPresent=false` → 授权卡文案回到「还没有配对：先点配对」；撤销动作入 DiagnosticsLog（NEXUS subject=wireless-channel） | ✅ |
| 配对事件审计形态 | 配对/断开/撤销三动作均入 DiagnosticsLog（无命令明文、无配对码）；结果经 lastResultHint 回显 | ✅（本轮补齐） |

## 5. 状态转换图（配对与授权通道状态机）

```
[未配对] ──用户点「配对向导」→ 输入地址+6位码 → pair()
   │                                  │成功（设备 GUID 回显）            │失败（码错/超时/通道异常 → 人话）
   ▼                                  ▼                                  │（留在未配对）
[已配对未连接] ──用户输连接地址 → connect()（握手+id 读回=0 才记地址）
   │                                  │成功                              │失败（TLS 拒/超时 → 人话；断言不落）
   ▼                                  ▼
[已连接·已断言 ADB_SHELL] ──可「连接并启动归墟」（无线路线激活常驻服务）
   │  断开（disconnect：忘地址留密钥）→ 回[已配对未连接]
   │  撤销配对（revokePairing：断开+删钥）→ 回[未配对]（断言失效，不复活）
   │  通道失败 / 设备侧撤销 → 断言失效 → 回[已配对未连接]（须重连重断言）
```

不变式：**任何从「已断言」离开的边都清除断言**；断言只在「连接 + id 读回成功」这一条路径上建立。

## 6. C5 结论与残留

**PASS（流程面全过）**：用户主动配对（六位码必经、无静默路径）、状态可见、成功/失败可区分、目标设备身份回显（GUID）、连接≠授权（断言强制）、断线/超时/撤销/失效五类场景 fail-closed、三级撤销齐备（App 断开 / App 撤销配对 / 系统侧忘记）、审计形态落地。

**登记残留（不阻断流程安全，属强化项）**：
1. **密钥存储形态**：现为应用私有目录 + owner-only 权限（对齐桌面 adb `~/.android/adbkey` 惯例）；《M7_准入》C5 原文提及的 AndroidKeyStore 硬件级形态未采用（迁移需自定义 X509KeyManager 适配 JDK SSLContext + 自实现 TLS 签名路径，工程量与回归面较大）——**归负责人裁决是否立项后续批**。
2. **配对前目标设备身份**：依赖 mDNS 服务名 + 地址与配对后 GUID；不解析服务名中的设备型号信息（如需增强可后续展示服务名全称）。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2027-01-01 | 首版：四段规格逐项核验 + 状态机 + 撤销配对闭环（本轮新增）+ 残留登记 |
