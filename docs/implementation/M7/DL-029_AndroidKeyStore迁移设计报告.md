# DL-029 · AndroidKeyStore 迁移设计报告（2027-01-01）

> **交付拓扑说明（2027-01-02 补记，历史事实保留不改写）**：本文所引 PR #497 / #498 为 DL-029 执行期间的载体：#497 曾显示 closed+merged，随后负责人重建 main、其内容只在分支栈中保留；#498 **已关闭且未合并**。无线通道 + 矩阵 + AndroidKeyStore 的最终入库载体是负责人重建的 **PR #518**（合并提交 `3ca944b35e8992f0947ff94a0a82c6cc6591efb1`，最终 head `8743f88d`，Run 1613 = `53191760239` 六腿全绿 → v0.12.248 / 417）；合并后协议安全收尾见 PR #522（合并 `72638241` → v0.12.249 / 418）。文中分支栈提交 SHA 仍可在远端分支 `feat/dl029-a1-keystore-core` / `feat/dl029-b-emulator-matrix` 查到。文中「待合并 / 待推送 / 以 #498 终裁为准」等表述为撰写当时的操作指引，**已不适用**，以 CURRENT_STATE / DECISION_LOG DL-029 为准。


> 阶段：《Abyss Tools · M7 CONDITIONAL 残留条件关闭与生产准入终裁》（DL-029）——工作包 A。
> 目标：关闭 DL-028 §7 残留条件 2（C5 §6 残留 1）：`adb-wireless-local` 后端的配对密钥
> 由「应用私有目录 PKCS#8 文件」迁移至 **AndroidKeyStore**（系统安全密钥库，密钥材料不可导出）。
> 设计对象：main `cd51c059`（v0.12.234 / 403）——与 PR #491 合并态逐字节一致（git diff 核验，
> 见 DL-028 §0 漂移口径延续）。
> 红线：不降低密钥保护标准换表面完成；不支持安全要求的设备形态如实标记不可用；
> 旧凭据无法安全迁移时要求重新配对，不冒险保留。

---

## 1. 现状审查（A1：调用链与数据流）

### 1.1 密钥全生命周期（现状）

| 环节 | 现状实现 | 风险口径 |
|---|---|---|
| 生成 | `AdbKey.generate`：`KeyPairGenerator("RSA")` 2048 位，进程内生成 | 私钥材料以 PKCS#8 明文形态进入应用进程与落盘 |
| 自签证书 | `X509SelfSigned.build`（SHA256withRSA PKCS#1 v1.5，CN=AbyssTools，10 年期） | 随私钥进程内使用 |
| 落盘 | `FileAdbKeyStore.save`：PKCS#8 → Base64 → `filesDir/wireless-adb/adbkey.pk8`（owner-only 权限，M7-F3 修复后先收紧后写） | 应用私有目录：防其它 App（沙盒）不防 root / 物理提取（`allowBackup=false` 已关云备份面——F-8 修正口径：迁移的真实增益 = root/物理提取面的消除） |
| 读取 | `FileAdbKeyStore.load` → `AdbKey.fromPkcs8`；损坏按无钥处理（fail-closed，回归钉死） | 同上 |
| 复用 | `AdbKeyManager.current()` = load ?: generate+save（设备授权的是公钥，换钥 = 重新配对） | —— |
| 使用 ① | **配对通道**：`Tls13Client.buildClientCertificateVerify` 用私钥签 TLS 1.3 CertificateVerify（偏好链含 SHA-256/384/512 的 PSS 与 PKCS1；经 `Signature.getInstance("RSASSA-PSS")` + PSSParameterSpec / `SHAxxxwithRSA`） | ⚠ 审查 F-1：**签名 API 并不透明**——AndroidKeyStore 提供者族不注册通用 "RSASSA-PSS"（AOSP 双树证实，仅摘要专名 "SHA256withRSA/PSS"、参数平台固定）→ 必须密钥后端感知路由（§3.3） |
| 使用 ② | **连接通道**：`WirelessAdb.sslContext` —— 私钥+证书装入内存 PKCS12 KeyStore → `KeyManagerFactory` → JSSE TLS 1.3 客户端证书 | **PKCS12 `setKeyEntry` 要求私钥可编码——不可导出密钥进不去**，此路对 AndroidKeyStore 密钥不可用；且 "PKCS12" KeyStore 类型在 Android 运行时的可用性未被任何在机证据证实（连接通道全链此前从未在真实 Android 运行时执行过——DL-028 残留①「模拟器本机自连往返未建」的直接后果） |
| 使用 ③ | `X509SelfSigned.build` 签证书（仅软件密钥生成期一次） | Keystore 生成密钥时由系统自签，不需要 |
| 会话密钥 | 配对/连接每次握手全新 X25519 + HKDF + AES-128-GCM，**零持久化**（C1 §2 源码级核验） | 不属迁移面 |
| 撤销配对 | `AdbWirelessBackend.revokePairing` → `WirelessChannelImpl.forgetPairing` → `keyStore.delete()`（断开 + 删钥 + 断言失效） | 接口不变则零改动 |
| 断线重连 | 每命令新建 TCP+TLS；断言缓存读取面即失效面 | 与密钥存储形态无关 |
| 异常恢复 | 密钥损坏 → 按无钥 → 重新生成 + 重新配对（fail-closed） | 沿用同一不变式 |
| 旧迁移机制 | **无**（PKCS#8 文件形态自诞生即定型） | 本轮新增 |
| 取钥异常路径缺陷 | `WirelessAdb.pair/shell` 中 `keyManager.current()` 位于 try 块**之外**——存储层异常（keystore 不可用等）会裸抛，不经 `Outcome.Failed` 人话化 | 本轮一并收口 |

### 1.2 数据流图（迁移前 → 迁移后）

```
迁移前：
  [进程内生成 RSA 私钥明文] → PKCS#8 Base64 → filesDir/wireless-adb/adbkey.pk8（owner-only）
        ↓ load（每次配对/连接）
  [AdbKey(keyPair, 自签证书)] → ① Tls13Client CV 签名  ② PKCS12 → JSSE  ③ 自签（生成期）

迁移后：
  [AndroidKeyStore 进程内生成（KeyMint/Keymaster）] —— 密钥材料永不出安全硬件/keystore 守护进程
        ↓ load（只取 PrivateKey 句柄 + 证书）
  [AdbKey(句柄, 系统自签证书)] → ① 签名实例按密钥后端路由（F-1：不透明密钥用平台专名
                                   "SHA256withRSA/PSS"，软件密钥维持 RSASSA-PSS+参数）
                              → ② 自定义 X509ExtendedKeyManager（不再经 PKCS12 编码）
  [旧文件密钥] → 首次触达无线密钥路径即安全擦除 + 提示重新配对（不导入、不保留）
```

### 1.3 不是所有密钥都该进 AndroidKeyStore（授权书 A2 前置纪律）

| 密钥 | 判定 | 依据 |
|---|---|---|
| **RSA-2048 adb 客户端密钥**（配对凭据） | ✅ 迁入 AndroidKeyStore | 长生命周期凭据；「不可导出」直接消除「文件提取/备份泄露」这一最大暴露面；仅签名用途，keystore 原生支持 |
| TLS 会话密钥（X25519 / HKDF / AES-GCM） | ⛔ 不迁 | 每握手新造、进程内存短生命周期、零持久化——无可迁对象；迁入反而把短命会话材料写进系统密钥库 |
| SPAKE2 一次性随机数 / 六位码 | ⛔ 不迁 | 协议消息级瞬时值 |

---

## 2. 迁移设计十二问（A2 强制项逐答）

| # | 问题 | 设计裁决 | 依据 |
|---|---|---|---|
| 1 | 哪些密钥由 AndroidKeyStore 管理 | 唯一迁入对象 = adb 客户端 RSA 密钥（别名 `abyss-adb-wireless-key`，uid 域内私有） | §1.3 |
| 2 | 是否需要硬件支持 | **要求 = AndroidKeyStore 本身**（系统 keystore 守护进程持有密钥材料、应用进程永不可见——真机默认 TEE/StrongBox 硬件背书；模拟器为软件 KeyMint）。**不启用 StrongBox**（官方：多数应用不必要、更慢、并发受限），**不按 TEE 存在与否门禁**（无已知 API 30+ 真机无 TEE；若遇病理设备 keystore 不可用 → 走第 12 条 fail-closed，不降级） | developer.android.com/privacy-and-security/keystore（Key material can be bound to TEE/SE；StrongBox 谨慎建议原文） |
| 3 | 不支持硬件保护的设备如何处理 | keystore **可用**即用（软件 KeyMint 同样保证「密钥材料不进应用进程」这一安全底线——模拟器即此形态，如实按「软件密钥库」记录，**不宣称硬件安全模块**）；keystore **不可用**（生成/读取异常）→ 无线配对能力显式不可用（人话失败 + 审计），**绝不回退文件明文存储** | 同上 + 本报告 §4.3 fail-closed 状态机 |
| 4 | Android 版本差异 | 门槛 = 无线调试 MIN_SDK 30（`WirelessDebugGuide.MIN_SDK`）：KeyGenParameterSpec / `SIGNATURE_PADDING_RSA_PSS` / `DIGEST_SHA256` / `setCertificateSubject` / `setCertificateSerial` 均 API 23+ 面（参考注解口径，正文未能现场抓页——审查 F-15 如实标注，对门槛 ≥30 不敏感）。**KeyStore2（31+）/Keymaster（30）对使用方并非全透明**：签名提供者注册面在两代恒缺通用 "RSASSA-PSS"（F-1，AOSP 双树证实）——此即最不透明处，已由路由方案吸收；数据清除后的密钥生命周期见第 11 条，两形态收敛到「按未配对处理」 | AOSP 源码锚点（审查者独立核验）+ developer.android.com |
| 5 | 密钥不可导出要求 | 官方语义：「Once keys are in the keystore, … key material remaining non-exportable」「Key material never enters the application process」——生成即封存；应用只持有句柄；`Key.getEncoded()` 对 AndroidKeyStore 密钥按契约**返回 null**（不抛——审查 F-7 修正）；`WirelessAdb.sslContext` 与 `Tls13Client` 均不消费 `.encoded`（连接通道句柄直供、配对通道 initSign 即可） | keystore 官方文档原文 |
| 6 | 密钥访问权限 | keystore 条目按 uid 域隔离（KeyStore2 严格 per-uid namespace）；不设 `setUserAuthenticationRequired(true)`（TLS 签名随配对/连接即时发生，强绑生物识别将破坏无头重连且不匹配威胁模型——威胁 = 凭据**提取**，非设备解锁后滥用）；不设有效期（配对凭据生命周期由撤销配对显式管理） | 设计裁决 + C5 三级撤销 |
| 7 | 密钥失效处理 | `deleteEntry`（撤销配对 / 生成前清旧）；读侧按**异常分类学**（审查 F-4）：条目干净不存在 → null（可重建）；条目级损坏（别名在而钥/证书不可用）→ 删损坏条目 → null（配对必失，重建唯一出路）；**存储级异常（keystore 不可用/瞬时故障）→ 上抛人话化，不触发销毁式重建**（否则瞬时故障误删健康条目） | §4.3 + SecureAdbKeyStore.load 实现 |
| 8 | 旧凭据迁移策略 | **不导入、不保留：安全擦除 + 一次性重新配对。** 依据：官方文档明示 `setKeyEntry` 仅支持**替换证书**，外部私钥**无导入通道**（唯一 WrappedKeyEntry 是企业密钥封装通道，需预置包装密钥与 Keymaster 4+ 硬件，为一次性迁移引入企业基建 = 新攻击面，否决）；且旧钥材料历史上曾以明文存于文件，即使强行导入也把「曾经可提取」的历史暴露带进 keystore | developer.android.com/privacy-and-security/keystore（setKeyEntry 语义原文） |
| 9 | 用户重新配对的必要条件 | ① 升级后首次触达无线路径且检测到旧文件密钥（擦除后）；② 撤销配对后；③ keystore 条目读取失败（损坏/系统清除）后；④ 应用卸载重装（keystore 随卸载清除——多源一致：卸载即删除）；⑤ 新配对本身 | §4.3 状态机 |
| 10 | 凭据撤销和彻底删除 | `revokePairing` 语义不变：断开 + `deleteEntry` + 断言失效；旧文件密钥若仍存在一并擦除（迁移擦除幂等）；无副本保留（文件形态删除后不再有软件副本） | C5-D 既有闭环 |
| 11 | 应用数据清除后的行为 | 平台版本而异（社区证据：卸载必删 keystore 条目；`pm clear` 在旧版本不清、新 KeyStore2 版本趋同清除）——**两种形态在设计上收敛到同一处理**：load()=null → 重新生成 → 必须重新配对；不做任何「跨清除恢复」尝试 | 多源社区证据（jbp.io / flutter_secure_storage #238 等）+ fail-closed 不变式 |
| 12 | 迁移失败时的安全状态 | 任何失败（keystore 不可用 / 旧文件擦除失败）→ 无线配对能力不可用（人话 + DiagnosticsLog 审计），**旧文件密钥不得作为回退复活**；**旧文件擦除未收口（仍可读）时阻断新钥生成**（审查 F-5 裁决 = 与提示文案一致：「配对暂不可用、重试清除」——不允许「新配对完成而旧明文钥仍在盘上」） | §4.3 状态机 + MigratingAdbKeyStore.createNew |

---

## 3. 架构方案（模块边界与红线适配）

### 3.1 接口演进（`:core:shell` 纯 JVM，保持零 Android 依赖）

```kotlin
interface AdbKeyStore {
    fun load(): AdbKey?
    /** 在本存储内生成新密钥（KeyStore 实现：生成即入安全库，永不离开；文件实现：进程内生成后落盘）。 */
    fun createNew(): AdbKey
    fun delete()
}
```

- `save(key)` 从接口移除（`AdbKeyManager.current()` 改为 `load() ?: createNew()`）——「生成位置」内聚到存储实现是 keystore 迁移的**必要**接口变化（keystore 密钥只能就地在库内生成，进程内生成再 save 的旧语义对不可导出密钥物理不可行）。
- `FileAdbKeyStore` 保留（**仅**作为迁移读取源与 JVM 测试替身；生产路径不再构造它落新钥）。
- `AdbKey` 新增工厂 `fromKeystoreEntry(privateKey, certificate)`：不重建自签证书（用系统生成证书），`certificateDer = certificate.encoded`，`certificatePem = toPem(...)`；`AndroidPubkey.encode(publicKey)` 对 keystore 公钥透明（模数/指数可读）。

### 3.2 `SecureAdbKeyStore`（`:app` 落地，AndroidKeyStore 实现）

- 别名 `abyss-adb-wireless-key`；`KeyGenParameterSpec`：
  `PURPOSE_SIGN or PURPOSE_VERIFY`、`setKeySize(2048)` + `RSAKeyGenParameterSpec(2048, F4)`（**指数 65537 硬要求由 `AndroidPubkey.encode` 校验，生成侧钉死**）、`setDigests(DIGEST_SHA256)`、`setSignaturePaddings(SIGNATURE_PADDING_RSA_PKCS1, SIGNATURE_PADDING_RSA_PSS)`（PKCS1 = 自签/x509 兼容与回退；PSS = TLS 1.3 CV 主路径）、`setCertificateSubject(CN=AbyssTools)`、`setCertificateSerial(随机正数)`、`setUserAuthenticationRequired(false)`（第 6 条裁决）。
- `createNew()`：先 `deleteEntry`（若有残留）→ 生成 → **回读校验**（`load()` 非空）→ 失败即抛（不静默）。
- `load()`（异常分类学，F-4）：`containsAlias==false` → null；条目级损坏（钥/证书不可用）→ 删损坏条目 → null；
  存储级异常 → **上抛**（上层人话化——迁移桥与快照调用点各有 fail-closed，不会裸抛到界面）。
- 公钥必须取自**证书**（`KeyPair(certificate.publicKey, privateKey)`——keystore RSA 私钥仅实现 `RSAKey`、
  不含 CRT 参数，F-10 相关；`fromCertificateEntry` 钉死此构造防回归）。
- `delete()`：`deleteEntry`（幂等，runCatching 不抛）。
- 记录 `KeyInfo` 安全等级进 DiagnosticsLog：**必须用密钥所属 provider 限定工厂**
  （`KeyFactory.getInstance(key.algorithm, key.provider)`——官方 attestation 文档模式；不限定会解析到
  Conscrypt 工厂，对 keystore 密钥抛 InvalidKeySpecException，登记整体静默失效——审查 F-6）。
  真机 TEE / 模拟器软件如实登记，**模拟器不得写成硬件安全模块**（A4 突破纪律——矩阵含「日志出现
  TEE/SOFTWARE 字样」断言）。

### 3.3 签名路径适配（独立设计审查 F-1/F-2/F-3 的核心修正）

**配对通道（自实现 `Tls13Client`）——密钥后端感知路由**（原「零改动」主张被平台注册表否定）：

- **事实**（AOSP android-11.0.0_r1 与 master/keystore2 双树核实）：AndroidKeyStore 提供者族
  不注册通用 `"RSASSA-PSS"`；PSS 仅以摘要专名 `"SHA256withRSA/PSS"` 等注册，且
  `AndroidKeyStoreRSASignatureSpi` **无 PSSParameterSpec 处理**（参数平台固定，应用侧不可调）。
  通用名会路由到需要密钥材料的实现 → `initSign(不可导出密钥)` 抛 InvalidKeyException →
  迁移后配对功能整体击杀。
- **路由方案**（已实现，`clientSignatureFor`）：不透明密钥（`getEncoded()==null` 契约判据）用平台
  专名（PSS → `SHAxxxwithRSA/PSS`；PKCS1 → `SHAxxxwithRSA`，专名两类提供者均已注册）；软件密钥
  维持通用名 + 显式 PSS 参数（既有 JVM 互通测试不破坏）。
- **协商收敛**（F-2）：不透明密钥的候选算法收敛到生成侧授权集 {rsa_pss_rsae_sha256,
  rsa_pkcs1_sha256}；服务端列表与授权集无交集 → fail-closed 人话异常（真机 adbd 恒提供
  SHA-256 RSA 族，正常路径不受影响）；软件密钥维持既有行为。
- **PSS 参数（salt）语义未决**（F-3 如实登记）：平台侧 PSS 参数不暴露、源码级 `SALT_LENGTH_BYTES=20`
  的实际语义（20 还是摘要长）未能从可达源完全定案；**RFC 8446 合规性以真实 adbd（BoringSSL 严格
  校验方）矩阵裁决**——Conscrypt 服务端在机握手测试先行（模拟器即裁），矩阵终裁。红灯时的回退面
  = rsa_pkcs1_sha256（已授权、专名已注册）——但 TLS 1.3 CV 正式上不接受 PKCS1，回退仅用于隔离
  定位，不构成合规形态；若矩阵红灯且无合规回退，**该版本维持配对能力不可用并如实登记**。

**连接通道（`WirelessAdb.sslContext`）**

- 弃用「内存 PKCS12 + KeyManagerFactory」（不可导出私钥无法 `setKeyEntry`；且 PKCS12 KeyStore 类型在 Android 运行时无在机证据）。
- 换 `SingleKeyX509KeyManager`（`:core:shell` 纯 JVM 实现 `X509ExtendedKeyManager`，单证书单别名直供 `getPrivateKey`）——**软件密钥与 keystore 密钥同一条路径**（消除双路径漂移；JVM 既有 JDK 互通测试继续覆盖软件面，模拟器矩阵覆盖 keystore 面）。
- JSSE 路径的算法选择由服务端 CertificateRequest 主导（官方背书 Conscrypt 尊重该列表选择签名密钥；
  官方原文「Opaque signing keys, such as those from Android Keystore, can be used with RSA-PSS
  signatures in TLS」——其背书对象为 **TLS 栈内部签名路径**，不背书应用层 JCA 名——F-1 教训，
  亦即官方句不适用于配对通道）；残余风险（个别版本 Conscrypt 选 384/512 超授权集）与 F-2 同根、
  由矩阵兜底（F-16，接受）。

### 3.4 迁移桥 `MigratingAdbKeyStore`（`:core:shell` 纯 JVM 装饰器）

```
load()      → 首次触达即评估：secure.load() ?: 触发一次性擦除 legacy（若存在）→ null
createNew() → 擦除 legacy（若未擦）→ secure.createNew()
delete()    → secure.delete() + 擦除 legacy（幂等）
事件回调     → LEGACY_WIPED / LEGACY_WIPE_FAILED / SECURE_STORE_UNAVAILABLE / KEY_REGENERATED → :app 落 DiagnosticsLog
```

- **擦除而非导入**（第 8 条裁决）；擦除失败 → 状态保持「未配对 + 人话提示 + 审计」，不静默。
- UI 面：授权卡沿用 `pairedKeyPresent` 快照（迁移后 = keystore 有钥）；`pairNote` 增补「密钥已升级为系统安全密钥库（AndroidKeyStore），需要重新配对一次」的人话（仅迁移窗口期出现）。
- 装配点收口：`MultiBackendAssembly.createAdbWirelessBackend` 与 `AbyssApplication.wirelessAdb` 两处统一换 `MigratingAdbKeyStore(legacy=FileAdbKeyStore(...), secure=SecureAdbKeyStore(...))`——**单一密钥事实源**，消除当前两处各自构造的隐性双实例。

### 3.5 异常路径收口

- `WirelessAdb.pair/shell`：`keyManager.current()` 移入 try 块；`describe()` 增补 keystore 异常族映射（「设备安全密钥库不可用，无法生成/读取配对密钥」）——存储层故障一律人话 `Outcome.Failed`，不裸抛。

---

## 4. 迁移状态机与 fail-closed 语义

```
[升级首次触达]
   ├─ keystore 可用 + 无旧文件钥 → 直接可配对（createNew 入库）→ [已配对]（新钥）
   ├─ keystore 可用 + 有旧文件钥 → 擦除旧钥（审计 LEGACY_WIPED）→ [未配对·提示重新配对]
   │      └─ 擦除失败 → [未配对·擦除失败提示]（重试擦除；不回退、不静默）
   └─ keystore 不可用 → [能力不可用·人话失败]（生成/读取均失败即到；无文件回退）
[已配对] ── 撤销配对/系统侧清除/条目损坏/卸载重装/clear data → load()=null → [未配对]（重新生成须重新配对）
```

不变式（回归钉死）：① `pairedKeyPresent ⇔ keystore 条目存在`；② 任何离开「已配对」的边都清除断言（既有）；③ 旧文件密钥在迁移完成后于文件系统**不存在**；④ keystore 异常永不产生 `Success` 结果。

---

## 5. 测试计划（A4：软件模拟 / 模拟器 / 真机三层分列）

| 场景（A4 清单） | 层 | 测试 |
|---|---|---|
| 正常创建 / 读取 | JVM（替身）+ **模拟器**（真实 keystore） | `AdbKeyManager` 新接口用例 + androidTest `SecureAdbKeyStoreTest`（生成→读取→AndroidPubkey 编码→签名自验） |
| 密钥不可用 / 失效 | JVM + 模拟器 | 删条目 → load=null → 重新生成 → 须重配对 |
| 密钥损坏 | JVM | 旧文件损坏（既有回归）+ keystore 条目半缺失（getKey 有/getCertificate 无 → null） |
| 撤销 / 删除 | JVM + 模拟器 | `revokePairingClearsKeyEndpointAndAssertion`（既有，随接口更新）+ keystore deleteEntry 幂等 |
| 不支持硬件保护 | JVM | 替身 keystore 抛异常 → 配对人话失败、无文件回退、状态不可用 |
| 迁移成功 / 失败 | JVM | `MigratingAdbKeyStore` 全矩阵（有无旧钥 × 擦除成败 × keystore 健康） |
| 异常中断 | JVM | 既有 fuzz/中断族回归不降级 |
| **系统升级后访问** | ⛔ 模拟器不可模拟 | **UNTESTED**（登记：平台保证 keystore 条目跨 OTA；真机项 M7-T 台账化） |
| **应用升级后访问** | 🔶 部分 | 逻辑层回归（别名稳定 + 读取幂等）可测；「跨版本真实升级」不可在 CI 模拟 → UNTESTED 登记，真机项入台账 |
| **设备重启** | 🔶 计划 | 模拟器矩阵作业含重启腿（如 CI 时长允许）：重启前后 keystore 条目与配对端口行为；不可行则 UNTESTED + 理由 |
| RSA-PSS keystore 签名 × TLS 1.3 | 模拟器 | **自连往返矩阵**（工作包 B）逐版本实证：keystore 密钥完成真实配对 + 连接 + id 读回 |

**三层纪律**：JVM = 替身逻辑；模拟器 = 真实 keystore（**软件 KeyMint，不得写成硬件安全模块验证**）；真机 = 恒 UNTESTED（入工作包 D 执行包）。
**别名隔离（F-13，硬性）**：keystore 单测一律用独立测试别名（`test-abyss-adb-wireless`）——instrumentation 与 App 同 uid 共享同一 keystore，误用生产别名会在开发者的真机上销毁真实配对；矩阵自连测试在 CI 全新模拟器上才允许使用生产别名（其行为本身即生产路径验证）。

---

## 6. 安全红线核对（本设计不触碰项）

`allows()` / `PrivilegeClient` / `HostGrantGate` / SPI 零改动；命令白名单零变化；不新增提权方式；不生成生产信任根/私钥/签名档案（keystore 密钥是**设备本地配对凭据**，非发布信任根，语义与 DL-026 前一致，仅存储形态升级）；配对流不变（六位码用户必经，无自动扫描）；不读取设备端密钥目录；审计不含密钥/配对码明文。

## 7. 官方依据清单

1. Android Keystore system（developer.android.com/privacy-and-security/keystore）：不可导出语义、TEE/StrongBox、setKeyEntry 仅替换证书、WrappedKeyEntry 企业通道、KeyInfo 安全等级。
2. Security with network protocols（developer.android.com/privacy-and-security/security-ssl）：「Opaque signing keys, such as those from Android Keystore, can be used with RSA-PSS signatures in TLS」——连接通道 keystore 密钥可用性的官方直接背书。
3. KeyGenParameterSpec / KeyProperties API 参考（PURPOSE_SIGN / SIGNATURE_PADDING_RSA_PSS / DIGEST_SHA256 / setCertificateSubject / setCertificateSerial，API 23+ 面）。
4. 卸载/清除行为：Stack Overflow #48322042、flutter_secure_storage #238、jbp.io（多源一致：卸载即删；clear data 版本差异）——设计按「收敛到 load()=null」处理，不依赖单一社区结论。

## 8. 独立设计审查收编记录（2027-01-01，v1.1）

审查者：独立安全与架构审查上下文（与设计者无共享结论；自行核验源码与 developer.android.com /
AOSP 双树源码）。**终裁：须修改后实施**——架构骨架成立（擦除不导入、fail-closed、接口演进、
单一事实源、三层测试全核实为真），但 F-1（P1）等发现须并入后方可实施。本版已全部收编：

| 发现 | 级别 | 收编 |
|---|---|---|
| F-1 通用 "RSASSA-PSS" 不为 AndroidKeyStore 提供者注册（AOSP 双树证实）| **P1** | §3.3 路由方案（已实现 `clientSignatureFor`） |
| F-2 偏好链 SHA-384/512 分支超授权集 | P2 | §3.3 协商收敛（已实现 `negotiateClientSignatureAlgorithm` + JVM 测试） |
| F-3 keystore PSS salt 语义未决（SALT_LENGTH_BYTES=20 的真实含义未能定案） | P2 | §3.3 如实登记 + Conscrypt 在机测试 + 真实 adbd 矩阵终裁 |
| F-4 load 吞存储级异常 → createNew 误删健康条目 | P2 | §2 Q7 / §3.2 异常分类学（已实现） |
| F-5 擦除失败态 createNew 语义未定义（提示与行为矛盾） | P2 | §2 Q12 阻断裁决（已实现 + 测试钉死） |
| F-6 KeyInfo 工厂未限定 provider → 安全等级登记整体失效 | P2 | §3.2 provider 限定工厂（已实现） |
| F-7 `.encoded` 返回 null 而非抛 | P3 | §2 Q5 措辞修正 |
| F-8 allowBackup=false 已关备份面——风险口径夸大 | P3 | §1.1 修正 |
| F-9 迁移提示插线未设计 | P3 | §3.4 补记（实现 = 装配单例 + 事件 → 偏好持久化 + 控制器注入口 → mapper → 卡片） |
| F-10 文案/KDoc「私有目录」清扫 + 公钥取自证书钉死 | P3 | 已实施（AdbKey/AdbWirelessBackend/MultiBackendAssembly 三处文案 + `fromCertificateEntry` 构造） |
| F-11 设备侧孤儿公钥未提及 | P3 | 撤销/擦除后设备 adb_keys 残留旧公钥直至用户系统侧清除——无害、不复活授权（私钥已亡）；提示文案与执行包已含解释口径 |
| F-12 证书有效期 + deleteEntry 与在途签名并发 | P3 | 平台自签证书有效期长且客户端不验己方证书、adbd 按公钥放行——功能无碍；撤销与在途配对并发最坏使设备侧授权了已删公钥，下次配对自愈——窗口登记接受 |
| F-13 androidTest 别名隔离 | P3 | §5 硬性要求（已实现独立测试别名） |
| F-14 单一事实源的落地方式 | P3 | §3.4 补记（实现 = `WirelessKeyStoreAssembly.store()` 单例 + 装配签名变更） |
| F-15 KeyGenParameterSpec API 级别未能现场抓页复核 | P3 | §2 Q4 如实标注（对门槛 ≥30 不敏感） |
| F-16 连接通道残余算法选择风险 | P3 | §3.3 F-16 接受 + 矩阵兜底 |

## 9. 矩阵实证反馈与设计修订（2027-01-01，v1.2）

首轮六腿矩阵（PR #498，API 30/31/33/34/35/36 模拟器）是配对/连接通道**首次在 Android
上真实执行**——两处此前不可见的平台事实被暴露，设计据此修订如下（均经源码级取证闭环）：

### 9.1 修订一：验签路径补平台可用性路由（存量潜伏缺陷，非 v1.1 设计覆盖面）

**失败面**：六腿配对通道测试全部 `NoSuchAlgorithmException: RSASSA-PSS`——
`verifyServerCertificateVerify → signatureVerifier → pssSignature` 仍硬编码通用名。
F-1 的路由方案（§3.3）只覆盖了**签名**路径；**验签**路径漏网。JVM 既有单测因
OpenJDK 注册通用名而长期掩盖——存量潜伏缺陷定性：迁移前配对通道从未在 Android
真实执行过，此缺陷在旧文件钥时代同样存在（与密钥后端无关，属自实现栈缺陷）。

**修订**：验签与签名同构路由——平台摘要专名优先（`SHA256withRSA/PSS` 等；验签
只需名称存在，`initVerify` 持公钥跨提供者通用，与密钥后端无关）；专名不注册的平台
（JVM）回退通用名 + 显式 `PSSParameterSpec(salt=摘要长)`（TLS 1.3 §4.3.2 语义）。
JVM 钉死测试覆盖回退面参数、签名×验签互证、篡改必拒、算法码 fail-closed。

### 9.2 修订二：授权集补 JSSE 委托通道的裸操作面（`DIGEST_NONE` + `ENCRYPTION_PADDING_NONE`）

**失败面**：六腿连接通道测试全部 `error:04000044 RSA internal error`。逐环源码取证
（实施报告 §7 同链，此处只列裁决）：

| 环节 | 事实 | 源码锚点 |
|---|---|---|
| BoringSSL | `RSA_sign_pss_mgf1` 库内完成 PSS 填充后以 `RSA_NO_PADDING` 调 `sign_raw`（不向自定义方法传 PSS padding） | google/boringssl `crypto/fipsmodule/rsa/rsa.cc.inc` |
| Conscrypt | `RsaMethodSignRaw` 守卫只放行 PKCS1/NO_PADDING → Java 上行 `CryptoUpcalls` → `Cipher "RSA/ECB/NoPadding"` + `ENCRYPT_MODE`（显式排除 Conscrypt 自身提供者）；上行失败统一映射 `ERR_R_INTERNAL_ERROR`（=0x40 区 04000044） | 上游 master + API 30 平台版（LineageOS lineage-18.1 镜像）同构实证 |
| AndroidKeyStore | `RSACipherSpi.NoPadding` 收私钥 + ENCRYPT_MODE 时覆写 purpose=`KM_PURPOSE_SIGN` + `KM_PAD_NONE` + `KM_DIGEST_NONE`（平台裸签名通道，注释明言为 JCA 无裸签名名称时的替代路径；Chromium 平台密钥生产同款） | AOSP frameworks/base keystore（keystore1 树核实；keystore2 树同语义） |
| 本密钥缺口 | 授权集仅 {SHA-256}×{PKCS1,PSS} → keymaster `begin` 拒绝裸操作 → 上行 null → 04000044 | 六腿 CI 日志 + 上述链 |

**裁决**：授权集补 `DIGEST_NONE` + `ENCRYPTION_PADDING_NONE`（"NoPadding" →
`KM_PAD_NONE`；keystore1/keystore2 两树中签名 padding 与加密 padding **同灌
`KM_TAG_PADDING`**，且均无 sign-only 键的拒绝校验；框架 legacy 路径对 RSA 显式授权
`DIGEST_NONE` 的先例在案）。**不引入 `PURPOSE_ENCRYPT`**：其一，IND-CPA 校验仅当
`PURPOSE_ENCRYPT` 在场时对 NoPadding 拒绝（keystore2 树核实）；其二，ENCRYPT 会引入
加密语义谕示面。**与 F-I（授权集=使用面）的关系**：JSSE 连接通道签名是真实使用面，
其平台委托机制所需的最小授权 = 本次补面——授权集与使用面恢复相等。

**安全评估**（并入 §6 红线口径）：裸操作（PURPOSE_SIGN + PAD_NONE + DIGEST_NONE）
= 对 ≤N 任意块做教科书 RSA 私钥操作。暴露面：仅本进程内经 JCA `Cipher` 可达——
与 `PURPOSE_SIGN` 本身（可对任意数据做 PSS/PKCS1 签名）同信任域，无跨进程/跨应用
放大；密钥不可导出性与硬件绑定不变；解密谕示语义（`PURPOSE_DECRYPT`）未引入。
登记接受。

### 9.3 F-3（keystore PSS salt 语义）裁决路径更新

修订一落地后，Conscrypt 严格校验方配对通道测试（模拟器）→ 真实 adbd 六腿自连
矩阵终裁的裁决链恢复有效（此前被验签路径存量缺陷先行击杀，无法抵达裁决点）。

| 版本 | 日期 | 说明 |
|---|---|---|
|---|---|---|
| 1.0 | 2027-01-01 | 首版（DL-029 工作包 A：现状审查 + 十二问裁决 + 架构方案 + 状态机 + 测试分层） |
| 1.1 | 2027-01-01 | 独立设计审查收编：F-1（P1）签名路由方案 + F-2～F-16 全项处置（§3.3 重写 / §2 四问修订 / §3.2 异常分类学与 provider 工厂 / §5 别名隔离 / §8 收编表）——实施代码与设计同步落地 |
### 9.4 协议链修复后的 F-3 裁决链状态（r7–r11）

§9.3 所述裁决链在配对/连接两条通道上的实际推进：

- **配对通道**：r7 六腿（API 30–36）真机 adbd 配对成功——BoringSSL 配对服务端在全部
  六个版本接受 keystore 密钥的 TLS 1.3 客户端证书（PSS CV 签名经 JSSE→Conscrypt 委托
  链由 keystore 后端完成）。**F-3 配对通道实裁完成**。
- **连接通道**：r7–r11 依次暴露并修复三个协议地层（⑧ 连上即 TLS / ⑨ 帧头 magic /
  ⑩ A_STLS echo——均为连接通道实现缺陷，与 keystore 密钥后端无关；取证与修复见
  实施报告 §8），修复后 r12 六腿裁决连接通道（含 keystore 密钥经 `adbd_tls_verify_cert`
  对照已配对公钥白名单的证书校验路径）。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2027-01-01 | 首版（DL-029 工作包 A：现状审查 + 十二问裁决 + 架构方案 + 状态机 + 测试分层） |
| 1.1 | 2027-01-01 | 独立设计审查收编：F-1（P1）签名路由方案 + F-2～F-16 全项处置（§3.3 重写 / §2 四问修订 / §3.2 异常分类学与 provider 工厂 / §5 别名隔离 / §8 收编表）——实施代码与设计同步落地 |
| 1.2 | 2027-01-01 | 矩阵实证反馈收编（§9）：9.1 验签路径补平台可用性路由（存量潜伏缺陷——F-1 路由原则的对称面）；9.2 授权集补 JSSE 委托裸操作面（DIGEST_NONE + ENCRYPTION_PADDING_NONE，保持 PURPOSE_SIGN 单授权——逐环源码取证表 + 安全评估）；9.3 F-3 裁决路径更新 |
| 1.3 | 2027-01-02 | §9.4 F-3 裁决链状态：配对通道 r7 六腿实裁完成；连接通道经协议链 ⑧⑨⑩ 修复（与密钥后端无关）后 r12 裁决 | |
