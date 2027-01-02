# DL-029 · Android 11–16 模拟器矩阵报告（2027-01-01）

> 阶段：《Abyss Tools · M7 CONDITIONAL 残留条件关闭与生产准入终裁》（DL-029）——工作包 B
> 矩阵目标（B1 残留原文）：Android 11–16 逐版本验证 + 本机自连全链往返 CI 自动化——
> 「逐版本给出：API 级别、镜像来源、配对/连接/认证/会话/凭据结果、日志、CI 运行链接、结论」；
> 「不得从某个 API 版本的结果推断另一个 API 版本」；「无法复现的如实 UNTESTED」。
> 证据口径（A4 三层纪律）：本报告全部结果来自 **CI 模拟器（软件 KeyMint）**——
> ≠ 硬件安全模块验证（安全等级经 `SecureAdbKeyStore.securityLevelDescription` 如实登记）；
> 真机恒 UNTESTED（台账 M7-T1～T-9 另行覆盖）。状态口径：GitHub Actions 终态为准。

> **交付拓扑说明（2027-01-02 补记，历史事实保留不改写）**：本报告 §3～§5 记录的 PR #497 / #498 是
> DL-029 执行期间的载体：#497 曾显示 closed+merged，随后负责人重建 main、其内容只在分支栈中保留；
> #498 **已关闭且未合并**。无线通道 + 矩阵的最终入库载体是负责人重建的 **PR #518**
> （分支 `feat/wireless-self-connect-matrix`，合并提交 `3ca944b35e8992f0947ff94a0a82c6cc6591efb1`，
> 最终 head `8743f88d269fff6a2383ba259d3a22889c7f5a46`，合并于 2027-01-01T20:18:40Z）。文中出现的
> 分支栈提交 SHA（`08592ca9` / `5f6b0ddd` / `af4a0cdd` / `38585a72` / `c1b0c435` 等）仍可在远端分支
> `feat/dl029-a1-keystore-core`、`feat/dl029-b-emulator-matrix` 上查到，对应 #518 内的压缩提交
> （`b44917c5` 根因⑨⑩ / `9b0af871` 根因⑪ / `8bd5f3a7` 假设备补 STLS 回包与 shell v2 长度字段 /
> `8743f88d` 前奏无缓冲读）。终态证据见 §5.6 / §6。

---

## 1. 矩阵设计（B3：自动化，不点鼠标）

| 维度 | 实现 |
|---|---|
| CI 矩阵 | `ci.yml` instrumented 作业 `strategy.matrix.api = [30, 31, 33, 34, 35, 36]`，`fail-fast: false`（单腿失败不连坐其余腿）；工件按腿命名 `abyss-tools-instrumented-report-api<N>` |
| 每腿测试面 | API 34 腿 = `:app:connectedDebugAndroidTest` **全量**（46 例，含非无线面——门禁不降）；其余五腿 = 专项类 `SecureAdbKeyStoreEmulatorTest`（7 例）+ `WirelessSelfConnectMatrixTest`（1 例全链） |
| 镜像 | `system-images;android-<N>;default;x86_64`（`ci.yml` 的 `EMU_TAG: default`；执行早期轮次曾用 google_apis 镜像，两种镜像的 adbd 均观察到 `auth not required`；KVM 加速） |
| 基建 vs 代码分账 | 基建失败（模拟器起不来/网络/镜像缺失）与代码失败（断言红）分开记录，不得以基建失败掩盖代码问题，也不得以代码红推断平台不支持 |
| 真机守卫 | `WirelessSelfConnectMatrixTest` 全链会销毁并重建设备无线配对状态——`isEmulator()` 五条件守卫（DeviceOwnerPathTest 同源）+ `assumeTrue`；真机恒 SKIP，行为入台账 M7-T1～T-9 |

## 2. 十场景覆盖映射（B2 → 自连全链测试）

| B2 场景 | 自连测试中的锚点 |
|---|---|
| ① 正常配对 | 场景①（真实六位码 → Paired + GUID 回显）+ 重新配对段（撤销后新码再配） |
| ② 正常连接 | 场景②⑩（连接 + `id` 读回 uid=2000） |
| ③ 错误配对码 | 场景③（首位 +1 的必然错码 → Failed + 身份稳定断言） |
| ④ 未授权连接 | 场景④⑤（未配对直连 → 设备拒绝） |
| ⑤ 认证失败 | 同④⑤（设备只认已配对公钥——TLS 层客户端证书拒斥） |
| ⑥ 断线 | 场景⑥（系统侧关无线调试 → 命令必须失败） |
| ⑦ 重连 | 场景⑦（重开 → 新端口 → 再连接） |
| ⑧ 撤销配对 | 场景⑧⑨（删 keystore 条目 → 旧钥不可用 → 须重新配对） |
| ⑨ 凭据失效 | 同⑧⑨ + 重配对恢复 |
| ⑩ 能力边界 | 场景②⑩（`id` = shell 域 uid=2000，断言恒非 root） |

（B2 原文十场景第 ⑨ 为「凭据失效」、其余按授权顺序对应；全部落进单一全链用例，逐场景
断言失败即整轮红——不允许跳过失败场景继续跑。）

## 3. 首轮矩阵结果与根因分账（PR #498 head `454bf48f`，首轮）

**首轮定性：这是配对/连接通道在 Android 上的首次真实执行——暴露的全是实现侧问题，
未获得任何「某版本平台不可用」的证据。**

| 腿 | 结果 | 分账 |
|---|---|---|
| API 30/31/33/34/35/36 六腿 | `keystoreKeyCompletesPairingChannelHandshakeAgainstConscryptServer` 红 | **代码**（存量潜伏缺陷：验签路径硬编码通用名 `RSASSA-PSS`，Android 全版本注册表无此名——设计报告 §9.1） |
| 同上六腿 | `keystoreKeyCompletesConnectionChannelTlsRoundTrip` 红（`error:04000044`） | **代码/授权面**（JSSE/Conscrypt 对不透明密钥的 ENGINE 委托链要求裸操作授权——设计报告 §9.2 取证表） |
| 同上六腿 | 直连 JCA 四例（平台专名 PSS 双 padding 签名/验签、身份稳定、删除撤销、安全等级）**全绿** | —（F-1 路由与 keystore 密钥功能性在全部六版本先行证实） |
| 同上六腿 | `WirelessSelfConnectMatrixTest` SKIP ×6 | **测试基建**（`isEmulator()` 判据不足，新版镜像 FINGERPRINT/MODEL 无 generic/Emulator 字样——对齐 DeviceOwnerPathTest 五条件判据修复） |
| 另 | 场景③ 原断言「配对失败后无钥」与 `current()` 首次用钥设计矛盾（未跑即被代码审读发现，未消耗 CI 轮次） | **测试语义**（改钉身份稳定不变式） |

首轮修复提交（PR-A：`63df7a32` 验签路由 + `8d03c22d` 授权集补裸操作面；PR-B：
isEmulator 判据 + 断言修正）→ **第三轮矩阵 = 本报告 §4 的证据来源**。

## 4. 第三轮矩阵结果（head `a459d0fd`）——工作包 A 模拟器验证完成

**核心结果：`SecureAdbKeyStoreEmulatorTest` 7 例在六腿（API 30/31/33/34/35/36）全部通过**：

| 例 | 六腿结果 | 裁决意义 |
|---|---|---|
| keystoreKeyGeneratesLoadsAndKeepsStableIdentity | ✅×6 | 生成/回读/身份稳定 + 指数 65537 全版本成立 |
| keystoreKeySignsWithPlatformPssNameAndPkcs1 | ✅×6 | F-1 平台专名路由 + 通用名负例全版本成立 |
| keystoreKeyCompletesPairingChannelHandshakeAgainstConscryptServer | ✅×6 | **F-3 首裁**：Conscrypt/BoringSSL 严格校验方六腿接受 keystore PSS 签名（验签路由修复生效；平台默认 PSS 参数 TLS 1.3 合规） |
| keystoreKeyCompletesConnectionChannelTlsRoundTrip | ✅×6 | **JSSE/Conscrypt 委托链授权修复六腿生效**（裸操作面授权恰覆盖，端到端） |
| untrustedClientCertificateIsRejectedOnConnectionChannel | ✅×6 | 未配对拒绝语义全版本成立 |
| deleteClearsEntryAndRegenerationCreatesNewIdentity | ✅×6 | 撤销→新身份全版本成立 |
| securityLevelDescriptionIsReportedHonestly | ✅×6 | 安全等级如实登记（API 30 UNKNOWN 口径在内） |

**即工作包 A 的模拟器层验证全部完成**（模拟器 = 软件 KeyMint，非硬件安全模块验证；
安全等级经实现如实登记；真机恒 UNTESTED——M7-T9 台账）。

**唯一残余红：自连测试六腿同死于第一前置**（`[UI] 无线调试应可开启`）——独立复审 P1-1
+ 本轮取证定性为**纯测试基建**（非协议、非产品代码），三个新根因全部源码级闭环：

| # | 根因 | 证据 |
|---|---|---|
| ⑤ 观测层结构性失明 | `service.adb.tls.port` 属 `adbd_prop` SELinux 上下文，shell 域 getprop 被硬拒 | 六腿 logcat `avc: denied { read } … scontext=u:r:shell:s0 tcontext=u:object_r:adbd_prop:s0` |
| ⑥ 导航双失效 | `WIRELESS_DEBUGGING_SETTINGS` 深链动作在 Settings 清单不存在；开发者选项真身 activity 默认 `enabled="false"`（仅「7 次点版本号」旅程翻转） | API 30 Settings AndroidManifest.xml 逐行；CI 日志深链 INTENT_FAILED / 解析到 `DevelopmentSettingsDisabledActivity` |
| ⑦ secure 网络信任闸 | secure 镜像使能经 `AdbDebuggingManager`：未连 WiFi **静默回写设置 0**；未信任网络弹「允许在此网络进行无线调试？」并同样回写 0 等用户允许 | `AdbService.setAdbEnabled`（secure 分支延迟）+ `AdbDebuggingManager` MSG_ADBDWIFI_ENABLE/verifyWifiNetwork 源码；模拟器 wifi 已连 AndroidWifi（logcat 实证） |

修复（`247bac2a`，协议断言零改动）：观测改无线调试界面地址行 UI 文本解析；导航改
`pm enable` 组件 + 开发者选项深链 + 列表导航；使能 = 设置直写（官方信号）+ 真实用户
旅程兜底（子页主开关/行内开关双形态 + 网络确认对话框）；tearDown 恢复（复审 P3-3）。

## 5. 第 4–11 轮矩阵过程（r4–r11）——UI 引导收口与连接协议三层取证

### 5.1 轮次总表

B 分支经历多次 rebase（force-with-lease），各轮 head 为**当时世代**的 SHA；「修复提交」列为现行谱系中可查的对应提交。分账口径：**代码**（生产缺陷）/ **测试基建**（测试自身无法引导或观测）/ **平台行为**（user 构建合法限制，测试须绕行而非对抗）。

| 轮 | head（当时） | 本轮变化 → 发现 | 结果 | 分账 |
|---|---|---|---|---|
| r4 | `247bac2a` | 观测/使能/导航重做（§4 修复 ⑤⑥⑦）后首跑 → 暴露无线调试确认对话框时序（销毁时自动回绝）与 `pm enable` 被 `Runtime.exec` 无壳展开打哑（UiAutomationConnection 不经 shell） | 自连死于新 UI 前置 | 测试基建 ×2（→ `f4923679`） |
| r5 | f4923679 世代 | 对话框契约修复：勾选 `alwaysUse` 复选框 + 点 `button1`（正按钮），「Always allow」文本点击会误中复选框且 `?:` 短路真按钮 → 销毁自动回绝；CI 侧真壳预置组件 | 使能层前进，开发者选项启用仍死 | 测试基建（→ `3fddf066`） |
| r6 | 3fddf066 世代 | 双路（shell / 用户旅程）实证：user 构建 PMS 拒绝 shell 域改系统组件状态（`SecurityException: Shell cannot change component state`）——组件启用**无 shell 路** | 开发者选项只能走真实旅程 | 平台行为（→ `1b062b63` 版本号 7 击旅程，Settings 自启组件） |
| r7 | 1b062b63 世代 | 7 击旅程落地 | **六腿真机配对成功**（F-3 实裁证据：BoringSSL 配对服务端六版本接受 keystore 密钥 TLS 客户端证书）；连接死于把配对弹窗端口误读为连接端口（弹窗标题命中在屏判据） | 测试基建（→ `386f18ce` 读端口前先退弹窗） |
| r8–r9 | 386f18ce→34e118dd 世代 | 连接失败取证：加**双对照探针**（带证书/无证书裸 TLS，`34e118dd`，不参与判定） | 两探针失败形状**相同** → 证书因素排除 → **根因⑧**：连接通道协议时序错误（连上即 TLS；真实 = 明文 CNXN→STLS→TLS） | **代码**（A=`08592ca9` 生产重构；探针随后清理 `4a4925f7`） |
| r10 | `cb0dd1d3`（run 53166580329） | 正确协议首跑 | 两处连接（场景④未授权 + 场景⑤配对后）均 20s 超时，adbd 全程沉默（读写线程 spawning 后无任何日志，客户端超时关连接才 EOF）→ **根因⑨**：帧头 magic 漏写被 adbd 静默丢包 | **代码**（A=`5f6b0ddd`）+ 测试 log 模板字面量 bug（→ `0154ec5f`） |
| r11 | `bdb2a237`（run 53170398420） | magic 修复后 | keystore 7/7 × 5 腿全绿；自连毫秒级拆连接（`connection closed`）→ **根因⑩**：收到 STLS 未回 A_STLS echo，adbd 读线程吞 ClientHello；**聚焦独立复审在未见本轮证据情况下从源码盲测推出同一 P0**（判定 FAIL） | **代码**（A=`af4a0cdd` echo + `072886cb` 复审 P1/P3 收口） |
| r12 | `0154ec5f` | echo + 复审收口后 | **六腿全灭于 androidTest 编译**（单错误：复审 P1 断言在模拟器测试误用短名 `AdbConnection`，该文件全文风格为全限定名）——协议修复一次未被执行；腿日志「AVD 未识别/5s 退出」经查为 workflow 脚本源文本回显，非真实基建失败 | 测试基建（→ `540eacd5`；教训：androidTest 权威本地门禁 = `:app:compileDebugAndroidTestKotlin`） |
| r13 | `4f5bcb0a`（run 53175373736） | 编译修复后 | **协议链端到端全通**（adbd logcat：`Received STLS packet. Stopping read thread.` → `Handshake succeeded.` → `adbd_wifi_secure_connect: connected` → `id` 真实执行回传）；两新发现：**根因⑪** shell v2 子帧实为 `[id:1][len:4 LE][data]`（旧实现按 `[id][data]` 解析——stdout 头 4 字节为长度域 `[C8,0,0,0]`、exitCode=1 为长度字节）+ **平台事实**：CI google_apis 镜像 `adbd_tls_verify_cert: auth not required`（不强制鉴权，ro.adb.secure=0） | **代码**（⑪ → `38585a72` 增量解析器）+ **平台**（④⑧⑨ 设备侧拒绝在模拟器层不可验证 → 姿态分账 N/A） |
| r14 | `86d741a9`（run 53178957851） | 解析器 + 姿态分账后 | **API 30 腿 8/8 全绿（本系列首个完整绿腿）**；API 34 全套件腿 44 绿 1 挂；31/33/35/36 keystore 7/7 + 矩阵推进至场景⑥——五腿同点挂「[UI] 无线调试应可关闭」；x33 logcat 证明系统层关闭同帧生效（`adb wifi stopped`），挂的是 **UI 观察层**（地址行仅 API 30 关闭后消失）。stdout 逐字节干净 = 解析器修复生效实证 | **测试观察层**（⑥ 门禁改连接层信号 → `f8ae5709`）+ **代码**（复审第三增量 P0：解析器写回守卫 `offset>0` 在零完整帧消费且有半帧时丢待重组字节——矩阵规模触发概率≈0、假设备同盲区（第四次）→ `c1b0c435` 去守卫 + 三个跨 WRTE 钉子测试） |
| r15 | `467aed43` | ⑥ 连接层门禁 + P0 修复 + 钉子测试 | 见 §5.5 | — |

（API 34 全套件腿在 r5 起 CI 编排改为六腿两例 + API 34 全量；r11 时 API 34 腿未完即被 r12 取代，不计终态。）

### 5.2 连接协议链根因 ⑧⑨⑩——源码级闭环（Android 11 与 mainline 双版本对账）

三个根因是**同一连接通道协议的三个连续地层**，每一层修好才暴露下一层；Android 11
（android-11.0.0_r1）与 mainline 钉版（platform/packages/modules/adb @ 1cf2f017d312）
的涉事代码逐字同款，六条腿无须按版本分别归因。

| # | 根因 | 源码定位（两版本同款） | 失败形状 | 修复 |
|---|---|---|---|---|
| ⑧ | 连上即 TLS（把 ClientHello 当首字节发出） | 真实序：明文 CNXN → adbd `handle_new_connection`（use_tls 分支）`send_tls_request` 回 STLS → 同连接 TLS → 握手后 adbd 先发 CNXN（`adbd_wifi_secure_connect → send_connect`） | 秒断 `connection closed`（r7–r9 六腿一致） | `08592ca9`：stlsPrelude + TLS 内等设备 CNXN；配对通道独立（TLS-first）不受影响——r7 六腿配对成功为对照证据 |
| ⑨ | 帧头第 6 字域 magic（= command ^ 0xffffffff）漏写，24 字节缓冲只填 20 | `check_header`（mainline transport.cpp:1692 / a11 :1490）校验失败只 VLOG+return false；读线程（StartReadThread）**忽略 HandleRead 返回值** → 坏帧静默丢弃、连接不断、无 INFO 日志 | **20s 空转**（adbd 全程沉默；r8/r9 的秒断由 `FdConnection::Read` 的 data_length>MAX_PAYLOAD 拦截解释——两种形状同一校验体系的两个分支） | `5f6b0ddd`：生产 writePacket 补 `command.inv()`；readPacket 加同构 fail-closed 校验（adbd 出帧恒经 send_packet 补 magic，严格读无误拒） |
| ⑩ | 收到 STLS 未回 A_STLS echo——adbd 读线程缺停止信号 | `handle_packet` case A_STLS：ADB_HOST 侧 `send_tls_request`（echo）+ `adb_auth_tls_handshake`；adbd 读线程读到 A_STLS 才退线程转入握手（StartReadThread `got_stls_cmd` 分支） | **毫秒级拆连接**：CNXN 已被处理（logcat `already offline` = handle_new_connection 证据）→ ClientHello 被当明文 ADB 帧解析（data_length=TLS 随机数越界）→ `read failed: Success`（errno=0 拦截签名）→ 客户端握手撞关闭 | `af4a0cdd`：stlsPrelude 校验 STLS 后回发 `A_STLS(arg0=A_STLS_VERSION=0x01000000)`；两个假设备对原始流**精确读 24 字节** echo 再包 TLS（缓冲流预读会吞 ClientHello；真 adbd 是 ReadFdExactly 无预读） |

### 5.3 方法论记录：绿灯的证明力边界（本矩阵最重要的教训之一）

r10/r11 两轮各暴露一层协议缺陷，而期间 **JVM 326/326 与模拟器假设备测试始终全绿**——
因为三个假设备与生产代码**同型漏错**（假设备不等 echo 就包 TLS、读侧不校验 magic），
恰好对缺陷宽容。聚焦独立复审对此有明确表述：「当前所有绿灯对该缺陷无证明力」。
收口措施（`af4a0cdd` + `072886cb`）：

1. 假设备协议序列与真 adbd 同构（明文 CNXN → STLS → **读 echo** → TLS 服务端 → TLS 内先发 CNXN → shell v2）；
2. 假设备读侧镜像真实 adbd 双重校验（magic + data_length 上限）——根因⑨类复发获得回归钉子（复审 P1）；
3. echo 读侧绕开缓冲流精确读——防预读吞 TLS 字节（真 adbd ReadFdExactly 同型）；
4. 前奏「恰好消费 STLS 帧即止、禁止 read ahead」不变量以注释钉死（复审 P3）。

### 5.4 场景④ 语义修正（诚实记录）

r11 及以前，场景④「未授权连接被拒」的断言（结果非 Shell）在**协议层错误**下通过——
拒绝发生在 ADB 帧解析层，未授权证书从未被检查到。echo 修复后（r12 起），拒绝应发生在
TLS 层证书校验（`adbd_tls_verify_cert` 对照已配对公钥白名单）——这才是该场景设计的
验证点。断言两形态下都成立，但**证据含义不同**：r12 起的通过才构成「未授权证书在
TLS 层被拒」的真实证据；此前轮次的「通过」不得计入该场景的版本证据。

### 5.5 r12–r15：编译事故轮、根因⑪轮、首绿轮与终态

r12（`0154ec5f`）：六腿全部死于 `:app:compileDebugAndroidTestKotlin` 同一错误（复审 P1
断言误用短名 `AdbConnection`——该文件风格为全限定名），协议修复零执行。腿日志中
「未识别到 AVD / 模拟器 5s 退出」为 workflow 脚本 `echo "::error::…"` 语句本体的源文本
回显，非真实基建失败（r4 轮曾真实出现过该类失败，本轮以日志位置区分排除）。

r13（`4f5bcb0a`）：**连接协议链六腿端到端全通**——adbd logcat 完整链
`Received STLS packet. Stopping read thread`（echo 生效）→ `Handshake succeeded.` →
`adbd_wifi_secure_connect: connected` → shell 真实执行、`id` 完整回传。同轮两发现：

- **根因⑪（shell v2 子帧格式）**：AOSP shell_protocol.h 定案子帧 = `[id:1][len:4 LE][data]`
  （kHeaderSize=1+4）；旧实现按 `[id][data]` 解析——r13 字节实证：stdout 头 4 字节
  `[0xC8,0,0,0]` = id 输出（200 字节）的 LE32 长度域（UTF-8 不可解码成 U+FFFD、NUL 被
  报告器渲染为 `< >` 文本）；exitCode=1 实为 exit 帧长度字节（真码 0）。修复 =
  累积缓冲增量解析器（`38585a72`；一帧 WRTE 可含多子帧、子帧可跨 WRTE——ShellProtocol::Read
  流位置续段语义）。**假设备与生产共享同一错误子协议模型——本系列第三次「绿灯零证明力」**。
- **平台事实（auth not required）**：`adbd_tls_verify_cert: auth not required` +
  `auth_key=`（空）——CI 模拟器镜像（google_apis 与 default 两种）adbd 不强制鉴权（`adbd_tls_verify_cert: auth not required`）。场景④
  （未配对拒）与⑧⑨（撤销后旧钥拒）的**设备侧语义在模拟器层不可验证**；r11 的「④被拒」
  确认为协议层假通过（从未到达证书校验）。处置：测试加姿态分支——连接若成功，经
  `getprop ro.adb.secure=="0"` 证实镜像姿态后**如实记 N/A（非通过）**；镜像声称 secure
  却成功 → error 人工排查。拒绝语义的自动化覆盖仍由本地假服务端测试
  （untrustedClientCertificateIsRejected… / PinnedClientTrustManager）承担，真机恒 UNTESTED。

r14（`86d741a9`）：**API 30 腿 8/8 全绿——本系列首个完整绿腿**（keystore 7 例 + 矩阵全
场景端到端）；API 34 全套件腿 44 绿 1 挂；31/33/35/36 的 keystore 7/7 全绿、矩阵推进至
场景⑥。五腿同点挂「[UI] 无线调试应可关闭」——x33 logcat 证明设置直写后 adbd
`persist.adb.tls_server.enable changed to 0` + `adb wifi stopped` **同帧生效**（系统层关闭
成功），失败的是 UI 观察层：设置界面地址行仅 API 30 在关闭后消失、31+ 呈现不同/滞后。
分账 = 测试观察层；修复 = 场景⑥门禁改**连接层信号**（关闭后轮询连接至 Failed——场景⑥
设计验证点本身，版本无关），UI 地址行降级为注释记录。同轮复审第三增量抓到解析器写回
守卫 P0（`offset>0` 在零完整帧消费且有半帧时丢待重组字节——矩阵规模触发概率≈0、假设备
同盲区，**第四次**）——`c1b0c435` 去守卫 + 钉子测试
`shellV2SubframeReassemblyAcrossWrteBoundaries`（数据段劈开/头 3+2 劈开/单 WRTE 多子帧；
旧代码上①必红）。

已知 teardown 噪音（复审判定，仅记录不排查）：会话完成后 adbd 侧
`[server]: SSL_read failed [invalid library (0)]`——JSSE close_notify → BoringSSL
SSL_ERROR_ZERO_RETURN 不压错误队列 → `ERR_peek_last_error()==0` → 占位字符串；即便
学真实 adb 裸关 fd（SSL_ERROR_SYSCALL）同样留空队列，该行不可避免，与实现正确性无关。

### 5.6 r15–r19 与终态（PR #498 分支栈；负责人接管后由 #518 入库）

| 轮 | head（当时） | CI run | 结果 | 分账 |
|---|---|---|---|---|
| r15 | `467aed43` | 53181198517 | 五腿 8/8 全绿（30/31/33/35）+ API 34 全套件 45/45；仅 API 36 挂在最后一步「重新配对后连接端口读到 0」（配对弹窗自动关闭、地址行重渲染竞态） | 测试 UI 观察层（→ `f9bbd31a` 端口读取改轮询） |
| r16 | `f9bbd31a` | 53183231799 | 30/31/34 绿；33/35/36 同点挂「重配对后 port=0」——dump 实证：配对弹窗结算把子页弹回开发者选项列表，About 7 击旅程在结算窗口内失败后立即返回 0（导航失败路径在轮询之外） | 测试 UI 引导层（→ `5f957c7f` 复合探测整体轮询） |
| r17 | `5f957c7f` | 53184993739 | 30/31/34 前段绿；31/35/36 挂回测试最开头「无线调试应可开启」——**r16 修复引入的回归**（首次调用时开发者选项为禁用态，`am start` 打在禁用组件上留下占位 Activity） | 测试 UI 引导层（我方事故，如实分账；→ `6672146c` 按 `development_settings_enabled` 分流） |
| r18 | `6672146c` | 53186380492 | 30/31 绿；33/35/36 挂「无线调试应可开启」——dump 标签 wireless-screen-not-opened：入口已找到已点击，固定 1.2s 睡眠后子页未就绪（纯 UI 时序 flake） | 测试 UI 观察层（→ `f13b709f` 点击后轮询 + 超时补击） |
| r19 | `f13b709f` | 无 | 未运行 CI：负责人已关闭 #498、改以自建分支 `feat/wireless-self-connect-matrix` 交付 PR #518 | — |

**规律（如实记录）**：r14→r18 五轮失败全部落在**测试自身的 UI 引导 / 观察层**（⑥ 观察、端口单读、导航顺序、
启用态分流、点击后等待）；连接协议链自 r13 起零缺陷零改动；`SecureAdbKeyStoreEmulatorTest` 自 r3 起
在全部已跑腿次稳定通过。

**负责人 #518 系列（run 1569–1613，共 13 轮；本报告只对有取证证据的轮次作形状描述，其余按 API 事实列出）**：

| run # | run id | head | 结论 | 备注 |
|---|---|---|---|---|
| 1569 | 53170432960 | `b44917c5` | failure | 六腿 Instrumented 红，Build & Test 绿（形状未逐腿取证） |
| 1574 | 53173144269 | `bc375650` | cancelled | 被后续推送取代 |
| 1575 | 53173266884 | `bafd532e` | failure | 六腿 + Build & Test 红 |
| 1587 | 53175779033 | `131562c1` | failure | PR Guard / Build & Test / 六腿红 |
| 1591 | 53178260301 | `ecfc4284` | failure | PR Guard / Build & Test / 六腿红 |
| 1595 | 53179392700 | `b19f4e8c` | failure | PR Guard / Build & Test / 六腿红 |
| 1598 | 53180749339 | `815df4bf` | cancelled | 五腿红、两腿取消 |
| 1601 | 53182084633 | `2f3bcd22` | cancelled | 五腿红、PR Guard 红 |
| 1605 | 53183490049 | `3bcc33fb` | failure | PR Guard / Build & Test / 六腿红 |
| 1610 | 53186821972 | `aacfdcaa` | failure | Build & Test / PR Guard / 快检绿；**六腿同点红** `keystoreKeyCompletesConnectionChannelTlsRoundTrip` `connection closed`——取证：生产协议链正确，模拟器假设备仍是早期版（不读客户端 STLS 回送就包 TLS；shell 输出仍为旧 `[id][data]` 拼法）；诊断见 #518 评论 issuecomment-8289381224 与修复分支 `fix/dl029-fake-echo-v2frame`（`27e6d0ac`） |
| 1611 | 53188678667 | `8bd5f3a7` | cancelled | 假设备修复提交（补 STLS 回包 + shell v2 长度字段）推送后被取代 |
| 1612 | 53188927169 | `b5873a9745` | failure | 30/33/35 腿红，34/36/31 腿绿，Build & Test 绿 |
| **1613** | **53191760239** | `8743f88d` | **success** | **10 作业全绿**：六腿 Instrumented 全部 success；XML：API 30/31/33/35/36 各 8 PASSED（keystore 7 + 自连矩阵 1），API 34 全套件 52 PASSED；工件 `abyss-tools-instrumented-report-api30/31/33/34/35/36` 六份 |

## 6. 结论与残留

**Android 11–16 模拟器矩阵层验证完成（终态 = PR #518 head `8743f88d`，Run 1613）**：

| API 级别 | 镜像来源 | 配对 | 连接 / STLS 双向 / TLS / TLS 内 CNXN | 认证与撤销 | 凭据 | `id` | 结论 |
|---|---|---|---|---|---|---|---|
| 30（Android 11） | `system-images;android-30;default;x86_64` | ✅ | ✅ | ④⑧⑨ 设备侧拒绝在模拟器层不可验证（`ro.adb.secure=0`，测试经 getprop 证实后记 N/A）；拒绝语义由本地假服务端测试覆盖 | ✅ | `uid=2000(shell)` | PASS |
| 31（Android 12） | `…;android-31;default;x86_64` | ✅ | ✅ | 同上 | ✅ | 同上 | PASS |
| 33（Android 13） | `…;android-33;default;x86_64` | ✅ | ✅ | 同上 | ✅ | 同上 | PASS |
| 34（Android 14，全量套件腿） | `…;android-34;default;x86_64` | ✅ | ✅ | 同上 | ✅ | 同上 | PASS（52 例） |
| 35（Android 15） | `…;android-35;default;x86_64` | ✅ | ✅ | 同上 | ✅ | 同上 | PASS |
| 36（Android 16） | `…;android-36;default;x86_64` | ✅ | ✅ | 同上 | ✅ | 同上 | PASS |

CI 运行链接：`https://github.com/abyss-tool/Abyss-Tools/actions/runs/53191760239`。

残留（不在模拟器层可关闭）：
1. **真机层恒 UNTESTED**——M7-T1～T-8 与 QA-009 T-01～T-08 未执行；模拟器为软件 KeyMint，不构成硬件安全模块验证；
   真机 user 构建的 adbd 强制鉴权，「未配对必须被拒」只能在真机验证。
2. **CI 模拟器镜像不强制鉴权**（`adbd_tls_verify_cert: auth not required`——Run 1613 / 1615 的 `default` 镜像工件 logcat 均可见）——场景 ④⑧⑨ 的设备侧拒绝语义在模拟器层不可验证，测试如实记 N/A（非通过）。
3. 模拟器自连测试依赖 Settings UI 引导（开发者选项启用 / 无线调试开关 / 配对弹窗），逐轮 flake 已通过轮询与启用态分流收敛；UI 改版的未来版本可能需要再次适配。

**合并后协议安全收尾**（2027-01-02，PR #522）：#518 入库的生产代码在入站帧校验上仍有缺口（`readPacket()` 不读 magic、
上限 2 MiB、服务端 STLS 字段不全、假设备只查 command）。收尾 PR 对其做最小修复并补齐负例，六版本矩阵以新代码
重跑（Run 1615 = `53252649820`，head `ac913d98`：五腿 10/10、API 34 54/54 全绿）。详见
`docs/reviews/PR/2027-01-02_DL-029合并后协议安全收尾报告.md`。

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.2 | 2027-01-01 | r1 三代码根因分账 + r3 结果锁定（keystore 7/7×6 全绿 = 工作包 A 模拟器验证完成；自连三基建根因 ⑤⑥⑦ 源码闭环）；r4 结果区待填 |
| 0.3 | 2027-01-02 | r4–r11 轮次总表 + 协议链根因 ⑧⑨⑩ 双版本源码闭环 + 绿灯证明力边界方法论 + 场景④ 语义修正；r12 终态待填 |
| 0.5 | 2027-01-02 | 交付拓扑说明（#518 入库）；§5.6 补 r15–r19 与负责人 #518 系列 13 轮；§6 终态表与残留；关联合并后协议安全收尾 PR #522 |
| 0.4 | 2027-01-02 | §5.5/§5.6：r12 编译事故轮（短名，教训=权威门禁）+ r13 根因⑪（shell v2 子帧格式）与平台事实（auth not required 姿态分账）+ r14 首绿腿（API 30 8/8）与⑥观察层修复 + 复审第三增量 P0（写回守卫）闭环 + teardown 噪音判定；r15 终态待填 |
