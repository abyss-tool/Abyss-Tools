# DL-029 · AndroidKeyStore 迁移实施报告（2027-01-01）

> **交付拓扑说明（2027-01-02 补记，历史事实保留不改写）**：本文所引 PR #497 / #498 为 DL-029 执行期间的载体：#497 曾显示 closed+merged，随后负责人重建 main、其内容只在分支栈中保留；#498 **已关闭且未合并**。无线通道 + 矩阵 + AndroidKeyStore 的最终入库载体是负责人重建的 **PR #518**（合并提交 `3ca944b35e8992f0947ff94a0a82c6cc6591efb1`，最终 head `8743f88d`，Run 1613 = `53191760239` 六腿全绿 → v0.12.248 / 417）；合并后协议安全收尾见 PR #522（合并 `72638241` → v0.12.249 / 418）。文中分支栈提交 SHA 仍可在远端分支 `feat/dl029-a1-keystore-core` / `feat/dl029-b-emulator-matrix` 查到。文中「待合并 / 待推送 / 以 #498 终裁为准」等表述为撰写当时的操作指引，**已不适用**，以 CURRENT_STATE / DECISION_LOG DL-029 为准。


> 阶段：《Abyss Tools · M7 CONDITIONAL 残留条件关闭与生产准入终裁》（DL-029）——工作包 A
> 实施记录。设计依据：《DL-029_AndroidKeyStore迁移设计报告.md》v1.1（独立设计审查收编后）。
> 代码载体：PR #497（分支 `feat/dl029-a1-keystore-core`，基线 main `cd51c059` / v0.12.234）。
> 状态口径：GitHub Actions 终态为准；真机恒 UNTESTED。

---

## 1. 变更总览（10 提交，全在本轮授权范围内）

| 层 | 文件 | 变更 |
|---|---|---|
| `:core:shell`（纯 JVM 纪律不破） | `AdbKey.kt` | 接口演进 `save()`→`createNew()`（生成位置内聚到存储——不可导出密钥只能在安全库内就地生成）；`fromCertificateEntry` 工厂（公钥取自证书——keystore RSA 私钥仅 `RSAKey` 无 CRT 参数，AOSP 源码证实）；`FileAdbKeyStore.delete` 删除失败必抛 |
| | `WirelessAdb.kt` | `current()` 入 try（密钥库故障人话化）；`sslContext` 弃内存 PKCS12 → `SingleKeyX509KeyManager`（不可导出私钥装不进 PKCS12；软件/keystore 同一路径）；`describe` 增补 keystore 异常族映射 |
| | `SingleKeyX509KeyManager.kt`（新） | 单证书单别名 `X509ExtendedKeyManager`（Socket + SSLEngine 两面） |
| | `MigratingAdbKeyStore.kt`（新） | 迁移桥：**擦除而非导入**；存储级异常上抛（F-4）；擦除未收口阻断 `createNew`（F-5）；一次性幂等（并发单次）；事件 `LegacyWiped`/`LegacyWipeFailed` |
| | `Tls13Client.kt` | **签名路由（审查 F-1 P1）**：`clientSignatureFor` 按密钥后端分派（不透明密钥 → 平台专名 `SHA256withRSA/PSS`；软件密钥维持 `RSASSA-PSS`+参数）；`negotiateClientSignatureAlgorithm` 不透明密钥收敛授权集（F-2） |
| `:app` | `SecureAdbKeyStore.kt`（新） | AndroidKeyStore 实现：RSA-2048/F4（65537 硬要求）+ SHA-256 + PKCS1/PSS + PURPOSE_SIGN\|VERIFY + 系统自签证书（subject/serial）+ 生成后回读校验；load 异常分类学（干净缺失/条目损坏/存储级——F-4）；KeyFactory 限定 AndroidKeyStore 提供者（F-6） |
| | `WirelessKeyStoreAssembly.kt`（新） | 全 App 单一密钥事实源（收口两处独立构造）；迁移事件 → 「须重新配对」提示持久化（首配对成功清除）+ DiagnosticsLog（`NEXUS/wireless-channel`，安全等级如实） |
| | `MultiBackendAssembly.kt` / `AbyssApplication.kt` | 装配收口至共享迁移桥；配对成功审计含安全等级 |
| | `PrivilegeCenterController.kt` / `NexusConsoleMapper.kt` / `NexusBuiltinAuthorization.kt` | 迁移提示经注入口（控制器零 Android 依赖，JVM 可测）→ mapper 直译 → 授权卡如实解释「为何变回未配对」 |
| 文案 | `AdbWirelessBackend.kt` 元数据等三处 | 「配对密钥存应用私有目录」→ AndroidKeyStore 口径（F-10） |
| androidTest | `SecureAdbKeyStoreEmulatorTest.kt`（新，7 例） | 真实 AndroidKeyStore：生成/身份稳定/指数 65537；**平台专名 PSS + 通用名负例**；PKCS1 双路径；**keystore 密钥 × Conscrypt 服务端配对通道握手**（needClientAuth 严格校验方——裁决平台 PSS 参数的 TLS 1.3 合规性）；撤销→新身份；安全等级如实 |

## 2. 设计裁决落地对照（十二问 → 实现）

| 裁决 | 实现锚点 |
|---|---|
| 唯一迁入对象 = adb 客户端 RSA 密钥（会话密钥零持久化不迁） | `SecureAdbKeyStore` 单别名 `abyss-adb-wireless-key` |
| 不导入、不保留：擦除 + 一次性重配对 | `MigratingAdbKeyStore.wipeLegacyOnce`；无任何路径读 `legacy.load()` 返回给取钥方（全路径 grep 在案） |
| keystore 不可用 → 能力不可用，无文件回退 | `createNew` 上抛 → `WirelessAdb.describe` 人话；`snapshot` fail-closed |
| 读侧异常分类学 | `SecureAdbKeyStore.load`（干净缺失 null / 条目损坏删后 null / 存储级上抛） |
| 擦除未收口阻断 | `MigratingAdbKeyStore.createNew` + 测试 `createNewIsBlockedWhileLegacyWipeIsUnsettled` |
| 删除要么删掉要么抛 | `FileAdbKeyStore.delete`（防损坏残留被误判收口） |
| 提示与审计 | `WirelessKeyStoreAssembly`（偏好持久化 + DiagnosticsLog；文案「配对暂不可用」与阻断行为一致——F-5 收口后零矛盾） |
| 别名隔离（测试） | androidTest 用 `test-abyss-adb-wireless`；自连矩阵测试 assumeTrue 模拟器守卫 |

## 3. 独立审查与修复闭环

- **独立设计审查**（独立上下文：只拿源码 + 官方源，无实施者结论输入）：**终裁「须修改后实施」**——
  关键发现 **F-1（P1）**：AndroidKeyStore 提供者族不注册通用 `RSASSA-PSS`（审查者自行核验
  AOSP android-11.0.0_r1 与 master/keystore2 双树：仅摘要专名 `SHA256withRSA/PSS`、参数平台固定、
  无 PSSParameterSpec 表面）——「Tls13Client 零改动」主张被平台注册表否定，不修即配对功能整体击杀。
  另 F-2（授权集与偏好链不对齐）、F-3（keystore PSS salt 语义源码级未决）、F-4（load 吞存储级异常
  → createNew 误删健康条目）、F-5（擦除失败态语义矛盾）、F-6（KeyInfo 工厂不限定 provider → 安全
  等级登记整体失效）五项 P2 与十项 P3。
- **全部收编**：设计报告 v1.1（§8 收编表）+ 代码修复 4 提交 + 测试钉死（路由/协商/迁移新语义/
  平台专名负例）；`Key.getProvider()` 不存在等两处编译错由本地 :app 编译 + CI 双源抓出并修复。
- **密码学独立复审**（第二个独立上下文，仅源码 + 审查单 + 官方源）：**PASS with conditions**
  ——生产密码学实现本体无 P0（签名路由与 AOSP 注册表逐名相符、迁移桥「永不回退」全路径
  grep 证实、私钥零泄漏面、授权集无漂移、软件路径零回归、allowBackup=false 佐证）；发现
  集中在**测试面**：P1 = 服务端装配误用恒 null server-alias 的客户端 KeyManager（Conscrypt
  对 null alias 不配置证书 → 握手必败，该测试是 F-3 的指定裁决器）；P2×3 = 误删 4 例
  on-device 测试 / 9 提交末端编译错（0934800c 修复须入合并单元）/ **撤销配对删除失败被静默**。
  全部条件项已闭环（见 §3.1）。
- **F-3 未决项的裁决路径**：修复后的 Conscrypt 严格校验方握手先行（模拟器即裁）→
  真实 adbd 六版本矩阵（PR #498）终裁；红灯即该版本配对能力如实不可用。

### 3.1 复审条件项闭环对照

| 复审发现 | 级别 | 闭环 |
|---|---|---|
| F-A 服务端 KeyManager 误装（Conscrypt null alias 无证书必败） | **P1** | 测试服务端全部改走 KeyManagerFactory（PKCS12）——修复后该测试才具备 F-3 裁决资格 |
| F-B 误删 4 例 on-device 测试 + 90 行死代码 | P2 | 4 例全恢复（连接通道往返 / 未授权拒绝 / 撤销新身份 / 安全等级如实），androidTest 回到 **7 例** |
| F-C 9 提交末端不编译（编译修复须入合并单元） | P2 | 编译修复三提交全部在 PR #497 合并单元内（本地 :app 编译绿） |
| F-D 撤销配对删除失败被三层吞咽 → 虚标已撤销 | P2 | `deleteEntryVerified`（删除后验证 containsAlias）+ 迁移桥传播失败 → forgetPairing → Result.failure → 界面如实失败 |
| F-E `android.security.KeyStoreException`（直承 java.lang.Exception）不命中定向人话 | P3 | SecureAdbKeyStore 边界统一翻译为 `java.security.KeyStoreException` |
| F-F 迁移闩锁复活态死锁（旧文件复活 → createNew 永久阻断） | P3 | 闩锁条件改 `wiped && !legacyPending()`——复活即重擦，重试语义成立 |
| F-G KeyManager 陌生 alias 返回空数组（JCA 契约应为 null） | P3 | 返回 null |
| F-H 条目级损坏捕获面缺第四类（证书 blob 损坏 CertificateException） | P3 | readEntry 捕获归入自愈路径 |
| F-I PURPOSE_VERIFY 装饰性过授权 | P3 | 收掉（授权集 = 使用面 = 仅 SIGN） |
| F-J 不透明钥协商集含 rsa_pkcs1_sha256（RFC 8446 §4.3.2 禁止） | P3 | 协商集仅 rsa_pss_rsae_sha256；JVM 测试同步更新 |
| F-L 迁移事件 commit() 在主线程（StrictMode 面） | P3 | apply() |
| F-M 注释/报告事实性偏差 | P3 | KeyFactory 注册注释纠正；本报告 androidTest 口径修正为 7 例 |
| F-K ClientHello 签名算法超集声明（协商门控兜底） | P3 登记 | 可选项——登记接受，后续如需按密钥后端裁剪 ClientHello 另行批 |
| F-N current() load-then-create 竞态（迁移前既有形态） | P3 登记 | 非本次回归；在案（后续可选 createNew 内条目存在性终检） |
| 平台 PSS salt 语义（开列项） | 未决 | 修复后的 Conscrypt 握手测试 + 六版本矩阵终裁（本报告 §4 表） |

## 4. 测试结果

| 层 | 结果 |
|---|---|
| JVM `:core:shell:testDebugUnitTest`（本地 + CI） | 本地 **325/325 绿**（迁移前 303 + 新增 22）；CI 见 PR #497 |
| androidTest（CI 模拟器） | **7 例**（PR #497；含 keystore × Conscrypt 配对通道握手[F-3 第一裁决器] 与连接通道往返）；六版本矩阵腿 = 专项类（PR #498）——结果见《DL-029_Android11-16模拟器矩阵报告》 |
| 纪律门禁 | pr_guard + sensitive_api_gate 本地双绿（分支全量 diff）；既有 38 步 local_gate 面零触碰 |
| 真机 | **恒 UNTESTED**（M7-T9 迁移确认入真机执行包——升级路径/keystore 持久/安全等级 TEE 实证） |

## 5. 红线自检（本轮全部保持）

`allows()` / `PrivilegeClient` / `HostGrantGate` / SPI / 命令白名单 / 引擎相位零改动（nexus_invariant_gate
既有面）；不新增提权方式；keystore 密钥 = 设备本地配对凭据（非生产信任根——不触碰 DL-026 决策）；
配对流不变（六位码用户必经、无自动扫描）；SELinux 只读；不读设备端密钥目录；审计零密钥/配对码明文。

## 6. 残留与移交

1. F-3（keystore PSS salt 语义）：以 PR #498 矩阵终裁为准——红灯版本如实登记「配对不可用」。
2. 真机迁移确认（M7-T9）恒 UNTESTED，入 DL-029 真机执行包。
3. keystore 条目跨 OTA 系统升级的持久性：平台保证项，CI 不可模拟——真机项登记（执行包 M7-T9 附带）。

## 7. 矩阵首轮红灯：根因与修复记录（2027-01-01，v1.1）

首轮六腿矩阵（PR #498 head 454bf48f）= 配对/连接通道在 Android 的**首次真实执行**。
三根因（全部六腿一致）→ 修复（PR-A 分支 63df7a32 + 8d03c22d / PR-B 分支 isEmulator
判据）→ 第三轮矩阵重跑裁决：

| # | 失败面 | 根因（源码级取证闭环） | 修复提交 | 层级定性 |
|---|---|---|---|---|
| ① | 配对通道测试 `NoSuchAlgorithmException: RSASSA-PSS`（六腿全红） | 验签路径 `signatureVerifier→pssSignature` 硬编码通用名——F-1 路由修复只覆盖签名路径，验签漏网；Android 全版本注册表无该名（六腿实证）；JVM 因 OpenJDK 有此名长期掩盖 | `63df7a32`：验签同构路由（平台专名优先/JVM 回退通用名+salt32）+ JVM 钉死测试（签名×验签互证/篡改必拒/算法码 fail-closed） | **存量潜伏缺陷**（迁移前同样存在，与密钥后端无关——设计报告 §9.1） |
| ② | 连接通道测试 `error:04000044 RSA internal error`（六腿全红） | JSSE/Conscrypt 对不透明密钥的 TLS 1.3 PSS 签名走 ENGINE 委托链：BoringSSL 库内 PSS 填充→`sign_raw(RSA_NO_PADDING)`→`CryptoUpcalls`→`Cipher "RSA/ECB/NoPadding"+ENCRYPT_MODE`→AndroidKeyStore 覆写 purpose=SIGN+PAD_NONE+DIGEST_NONE→授权集缺 NONE→keymaster 拒→上行 null→0x40 | `8d03c22d`：保持 PURPOSE_SIGN 单授权（IND-CPA/谕示面双重理由），补 `DIGEST_NONE + ENCRYPTION_PADDING_NONE`（设计报告 §9.2 取证表与安全评估） | **平台委托机制事实**（非缺陷——Chromium 平台密钥同款生产通道；本密钥授权面按最小补面恢复 授权集=使用面） |
| ③ | 自连测试六腿全 SKIPPED | `isEmulator()` 判据不足：新模拟器镜像 FINGERPRINT/MODEL 均无 generic/Emulator 字样；同批镜像上 DeviceOwnerPathTest 的完整五条件判据通过 | PR-B `29e7dd43`：对齐 DeviceOwnerPathTest（PRODUCT `sdk_gphone` / HARDWARE `goldfish`\|`ranchu`） | **测试基建**（守卫缺陷，非产品缺陷） |

**关键依赖链**：自连测试的连接阶段走 JSSE+keystore 密钥 → ② 是它跑通的硬前提；
配对阶段走自实现栈（直连 JCA 签名）不受 Conscrypt 委托影响。同轮的直连 JCA 测试
（平台专名 PSS 签名/验签、身份稳定、删除撤销、安全等级）六腿**全绿**——F-1 路由
本身与 keystore 密钥功能性已在全部六个 API 版本先行证实。

**独立复审口径**：②③两项提交（连同 ①）属密码学复审（PASS with conditions，
条件项闭环于 6232680d）**之后**的新改动——按授权「此前 C1 PASS 不覆盖本轮新改动」
纪律，已启动聚焦独立复审（验签路由正确性 + 授权面安全评估 + 守卫误判风险），
结论入《DL-029_密码学独立复审报告》（含复审后增量章节）。

## 8. 连接协议链修复记录（r7–r11 取证，2027-01-02，v1.2）

§7 的三根因裁决后，自连矩阵继续推进，又暴露连接通道协议的**四个连续地层**（编号接续
①②③⑤⑥⑦；④ 会话过程未分配）。三根因同属一条「连上 adbd 并建立 TLS」的协议链，每修
好一层才暴露下一层；Android 11（android-11.0.0_r1）与 mainline 钉版涉事代码**逐字同款**，
六腿无须按版本分别归因。完整轮次过程与 logcat 证据见《DL-029 Android11-16 模拟器矩阵
报告》§5。

| # | 根因 | 源码定位（两版本同款） | 修复提交 |
|---|---|---|---|
| ⑧ | 连上即 TLS：ClientHello 当首字节发出，被 adbd 当明文 ADB 包解析失败后即断 | 真实序 = 明文 CNXN → `handle_new_connection`（use_tls）`send_tls_request` 回 STLS → 同连接 TLS → 握手后 `adbd_wifi_secure_connect → send_connect` 先发 CNXN。r8/r9 双对照探针（带证书/无证书裸 TLS）失败形状相同 → 证书因素排除 | `08592ca9`：stlsPrelude（fail-closed：非 STLS 即抛）+ `open()` 改为等设备 TLS 内 CNXN；配对通道独立（TLS-first）不受影响——r7 六腿配对成功为对照证据 |
| ⑨ | 帧头第 6 字域 magic（= command ^ 0xffffffff）漏写：24 字节缓冲只填 20，magic 恒 0 | `check_header` 校验失败只 VLOG+return false，读线程忽略 HandleRead 返回值 → **静默丢包、连接不断、无 INFO 日志**（20s 空转形状）；对照 r8/r9 秒断由 `FdConnection::Read` 的 data_length>MAX_PAYLOAD 拦截解释 | `5f6b0ddd`：生产 writePacket 补 `command.inv()`（与 C 侧逐字节一致）；readPacket 加同构 fail-closed 校验（adbd 出帧恒经 send_packet 补 magic → 严格读无误拒） |
| ⑩ | 收到 STLS 未回 A_STLS echo：adbd 读线程缺停止信号，把握手 ClientHello 当明文 ADB 帧解析（data_length=TLS 随机数越界）→ 毫秒级拆连接 | `handle_packet` case A_STLS：ADB_HOST 侧 `send_tls_request`（echo）+ `adb_auth_tls_handshake`；读线程读到 A_STLS 才退线程（`StartReadThread` got_stls_cmd 分支）。r11 logcat 逐行实证（`already offline`=CNXN 已接受；`read failed: Success`=errno0 拦截签名） | `af4a0cdd`：stlsPrelude 校验通过后回发 `A_STLS(arg0=A_STLS_VERSION=0x01000000)`；两个假设备对原始流精确读 24 字节 echo 再包 TLS（防缓冲流预读吞 ClientHello）。复审 P1/P3 收口 `072886cb` |
| ⑪ | shell v2 子帧按 `[id][data]` 解析——真实格式 `[id:1][len:4 LE][data]`（shell_protocol.h kHeaderSize=1+4）：长度域被吞进数据（r13 实测 stdout 前缀 `[0xC8,0,0,0]`=200 字节 LE32）、exit 帧长度字节被当退出码（实测 1，真码 0） | `ShellProtocol::Write` 先 id 后 memcpy LE32；`Read` 仅在无待续数据时读头（流位置续段语义——任何 WRTE 对齐皆须正确）。修复中复审第三增量又抓到写回守卫缺陷：`offset>0` 在「零完整帧消费且有半帧」（子帧头/数据段被 WRTE 劈开）时丢待重组字节→续段误当新头（矩阵规模触发概率≈0、假设备同盲区——第四次） | `38585a72`：累积缓冲增量解析器（长度越界 fail-closed、exit 取 data[0]）+ 两假设备 shellV2Frame 真实线格式；`c1b0c435`：写回去守卫（无条件写回=流位置语义）+ 钉子测试 `shellV2SubframeReassemblyAcrossWrteBoundaries`（数据段劈开/头 3+2 劈开/单 WRTE 多子帧——旧代码上劈数据路径必红）+ 长度非法消息无符号化（复审 P3） |

**聚焦复审联动**（详见复审报告 §7）：第三轮聚焦复审在未见 r11 证据的情况下从源码盲测
推出 ⑩（判定 FAIL，P0），与 r11 真机矩阵实测同点收敛；同轮证实 ⑨ 的修复正确安全、
配对通道独立、信任面零扩大。**绿灯证明力边界**（复审原文「当前所有绿灯对该缺陷零证明
力」）：三个假设备曾与生产代码同型漏错，JVM 326/326 与模拟器绿灯对真机协议缺陷零
防护——收口后假设备协议序列与真 adbd 同构（echo 精确读 + magic/长度双断言 + 前奏
不变量注释）。

**场景④ 语义修正**：r11 及以前「未授权连接被拒」在协议层错误下通过（未授权证书从未
被检查到）；echo 修复后拒绝应发生在 TLS 层证书校验——r12 起的通过才构成该场景的真实
证据（矩阵报告 §5.4 同口径）。

**平台事实（r13 起）**：CI google_apis 镜像 adbd `auth not required`（ro.adb.secure=0，
`adbd_tls_verify_cert` 直接放行、`auth_key=` 空）——④/⑧⑨ 的设备侧拒绝语义在模拟器层
**不可验证**；矩阵测试以 getprop 姿态证实后如实记 N/A（非通过），拒绝语义由本地假服务端
测试覆盖，真机恒 UNTESTED。**已知 teardown 噪音**：会话完成后 adbd 侧
`SSL_read failed [invalid library (0)]` 为对端日志格式化占位（JSSE close_notify 不压
BoringSSL 错误队列；裸关亦然）——复审判定与实现正确性无关，仅记录。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2027-01-01 | 首版（DL-029 工作包 A 实施记录：变更总览 + 裁决对照 + 审查闭环 + 测试 + 红线自检） |
| 1.1 | 2027-01-01 | 矩阵首轮红灯根因与修复记录（§7）：① 验签路径存量缺陷 ② JSSE 委托授权面（均设计报告 §9 同源裁决）③ 模拟器判据——三修复已推送，第三轮矩阵裁决中 |
| 1.2 | 2027-01-02 | 连接协议链修复记录（§8）：⑧ 协议时序 ⑨ magic 字段 ⑩ A_STLS echo——双版本源码闭环 + 聚焦复审盲测收敛 + 绿灯证明力边界收口；r12 六腿矩阵裁决中 |
| 1.3 | 2027-01-02 | §8 补 ⑪（shell v2 子帧格式 + 复审第三增量写回守卫 P0 + 钉子测试）+ 平台事实（auth not required 姿态分账）+ teardown 噪音判定；r15 六腿矩阵裁决中 |
