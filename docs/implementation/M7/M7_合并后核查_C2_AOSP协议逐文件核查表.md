# M7 合并后核查 · C2 AOSP 协议要素逐文件核查表（2027-01-01）

> 阶段：「M7 后端合并后安全核查与生产准入验收」（DL-028）——补齐《M7_准入_安全结论.md》C2 条件
> （「AOSP 逐文件补齐（pairing_server / auth.cpp / adb_wifi.cpp / shell v2 流格式 / mDNS 服务名——本轮
> UNKNOWN 项），产出协议状态机与要素清单」）。
> 参照源（全部钉住版本，可复现）：
> - **AOSP adb 模块**：`mirror/platform_packages_modules_adb` @ `1cf2f017d312`（2025-03-26；官方 googlesource 同源镜像）
> - **BoringSSL**：`google/boringssl` @ `698c3e8957d9`（2026-12-31）
> - 抓取方式：GitHub contents API（base64 解码原始字节），逐文件人工比对；本仓实现 = main `f298911e`（#391 合并态）。
>
> **协议稳定性总证（C2/C3 关键输入）**：`pairing_connection/pairing_connection.cpp` 全历史仅 2 个提交
> （2020-02-21 创建、2020-03-26 最后修改）——自 Android 11 发布前至今（含 main）**零改动**；
> `pairing_auth/pairing_auth.cpp` 3 提交（最后 2022-10-27，仅补 `#include <string.h>`）；
> `pairing_auth/aes_128_gcm.cpp` 同上；`proto/pairing.proto` 仅 1 提交（2020-02-12）。
> 即：**配对协议自 Android 11 起字节级冻结**，仓库实现对 11~16 的协议兼容性由源码级证据直接支撑。

---

## 1. 协议要素逐文件核查表

| 协议要素 | AOSP 来源（文件:行） | 项目实现（文件:方法） | 核查结论 |
|---|---|---|---|
| 配对包帧格式：6 字节头 `{version=1, type, u32 payload 长度(htonl 大端)}`；版本必须 1；`(0, kMaxPeerInfoSize×2=16384]` | `pairing_connection.cpp:41-50,218-250`（`PairingPacketHeader`、`ReadHeader` 校验）+ `pairing_connection.h:40`（`kMaxPeerInfoSize=8192`） | `AdbPairing.kt` `header()/readFromReader()`（版本≠1 拒；长度 0 或 >16384 拒；大端拼装） | ✅ 逐字段一致 |
| 包类型枚举 `SPAKE2_MSG=0, PEER_INFO=1` | `proto/pairing.proto:22-24` | `AdbPairing.TYPE_SPAKE2_MSG=0 / TYPE_PEER_INFO=1` | ✅ |
| 配对密码 = 六位码 ASCII + **TLS 导出密钥材料 64 字节**（标签 `adb-label` **含结尾 NUL 共 10 字节**，`kExportedKeySize=64`，`use_context=false`） | `pairing_connection.cpp:190-199` + `tls/tls_connection.cpp`（EXPORTER_LABEL `sizeof` 语义） | `AdbPairing.pair()`：`code.toByteArray() + channel.exportKeyingMaterial(EXPORTER_LABEL, ByteArray(0), 64)`；`EXPORTER_LABEL = 10 字节含 NUL`；`Tls13Client.exportKeyingMaterial` 两段 HKDF-Expand-Label（RFC 8446 §7.5，`context=空 → Hash("")`） | ✅（最易错点：NUL 长度语义处理正确——双独立复核证实） |
| PAKE：BoringSSL 变体 SPAKE2；客户端 = alice（掩码 M）、服务端 = bob（掩码 N）；角色名 `adb pair client\0 / adb pair server\0`（`sizeof` 含 NUL 各 16 字节） | `pairing_auth.cpp:34-38` + `spake25519.cc:37-38` | `AdbPairing.CLIENT_NAME/SERVER_NAME`（含 NUL）；`Spake2.Role.ALICE/BOB` | ✅ |
| SPAKE2 私钥：64 字节随机经 `x25519_sc_reduce` mod L 再 ×8（清协因子） | `spake25519.cc:370-377`（`RAND_bytes(64)`→`sc_reduce`→`left_shift_3`） | `Spake2.generateMessage`：`fromLittleEndian(seed).mod(L) × 8`（seed 64 字节全量） | ✅ |
| SPAKE2 密码标量：**SHA-512(password) 完整 64 字节**经 `x25519_sc_reduce` mod L；低三位清零补丁（顺序加 L/2L/4L，逐位看更新值） | `spake25519.cc:383-431`（`SHA512`→`sc_reduce`；`disable_password_scalar_hack` 关闭态的补丁链） | `Spake2.generateMessage`：`fromLittleEndian(digest 全 64 字节).mod(L)` + 顺序低三位补丁 | ✅（本轮 P0 修复项——合并态误取前 32 字节，修复后与 BoringSSL 逐字节一致；向量重钉） |
| SPAKE2 转录：8 字节小端长度前缀 + 数据；alice 顺序 my/their 名 + my/their 消息；bob 相反；`shared`（32B 编码点）+ `password_hash`（完整 64B）；共享密钥 = 整个 SHA-512 摘要 | `spake25519.cc:464-533`（`update_with_length_prefix` + 角色分支） | `Spake2.processMessage`（同构转录 + 全 64 字节摘要输出） | ✅ |
| 对端消息解码：32 字节；非曲线点拒绝 | `spake25519.cc:484-492`（`x25519_ge_frombytes_vartime`） | `Spake2.processMessage` → `Ed25519.decode`（曲线校验 + y≥p 拒绝 + x=0&sign 拒绝） | ✅（比上游更严，安全方向） |
| AES 密钥派生：HKDF-SHA256（salt 空=零、ikm=64B 共享密钥、info=`adb pairing_auth aes-128-gcm key`（33 字节无 NUL）、L=16） | `aes_128_gcm.cpp:37-48`（`HKDF(key,16,EVP_sha256(),material,null,0,info,sizeof(info)-1)`） | `AdbPairing.pair`：`Hkdf.expand(Hkdf.extract(空, sharedKey), info 无 NUL, 16)` | ✅（空 salt 等价性双重复核） |
| AES-128-GCM：nonce 12 字节（前 8 字节 = 方向序号小端 memcpy + 4 零）；无 AAD；标签 16 附尾；两方向序号各自从 0 | `aes_128_gcm.cpp:50-80` + `aes_128_gcm.h`（`uint64_t dec/enc_sequence_ = 0`） | `AdbPairing.gcm/nonce`（同构；两方向序号 0） | ✅ 忠实镜像（跨方向 nonce 重用为 AOSP 协议继承属性，登记 C1-F4，不修保互通） |
| PeerInfo：8192 字节 `{type u8, data[8191]}`；客户端 type=0 = RSA 公钥串（Android 公钥编码的 Base64）；服务端 type=1 = 设备 GUID（16 字节） | `pairing_connection.h:41-49`（`PeerInfo` + `ADB_RSA_PUB_KEY=0 / ADB_DEVICE_GUID=1`）+ `pairing_server.cpp:369-384`（服务端回调 PeerInfo） | `AdbPairing.pair`（myInfo type=0 + 公钥串；`Result.deviceGuid` 取 [1,17) 16 字节） | ✅ |
| 配对流程状态机：`ExchangingMsgs`（客户端先发 SPAKE2_MSG → 读对端）→ `ExchangingPeerInfo`（先发己方加密 PeerInfo → 读对端加密 PeerInfo）→ 成功回调 / 任一步失败即失败 | `pairing_connection.cpp:295-405`（`DoExchangeMsgs/DoExchangePeerInfo/StartWorker`） | `AdbPairing.pair`（同序；解密失败人话化为「配对码不正确或已过期」——对端关闭通道的真实原因） | ✅ |
| 服务端防爆破：`kMaxConnections=10` 并发上限；`kMaxPairingAttempts=20` 次无效配对后**配对服务关闭**；一次成功配对即 `StopServer`（配对弹窗一次性） | `pairing_connection/internal/constants.h:13-15` + `pairing_server.cpp:352-356,369-395` | 客户端不适用（本仓=客户端） | ✅ 已核实（M7-D「六位码爆破窗口服务端策略 UNKNOWN」就此补齐：单次配对会话最多 20 次尝试，服务端随即关闭；成功一次即失效） |
| 配对通道 TLS：客户端发送 ClientHello（TLS1.3 + X25519 + 仅 AES-128-GCM-SHA256）；**配对端口 adbd 同样只开 0x1301**；配对不校验对端证书链（`SetCertVerifyCallback → 1`） | `pairing_connection.cpp:167-202`（TLS 建立 + 任意证书放行）+ `tls_connection.cpp` | `Tls13Client.handshake`（0x1301 单套件、X25519、`AcceptAnyServerCertificate` + **CV/Finished 校验**——比 adb 自家客户端更严；本轮起 CV 缺席/未知算法 fail-closed） | ✅ 一致 + 严格化（见 C1-F2 修复） |
| 连接通道 TLS：adbd TLS 服务端要求客户端证书且公钥须在 adb_keys 白名单内（`EVP_PKEY_cmp` 逐条比对；`SSL_VERIFY_PEER|FAIL_IF_NO_PEER_CERT`） | `daemon/auth.cpp`（`adbd_auth_tls.certificate` 逐条比对逻辑） | `WirelessAdb.sslContext`（同一把 RSA 密钥的客户端证书；服务端证书不校验——与 adb 客户端一致） | ✅ 安全语义成立：设备侧只认已配对公钥；未配对密钥无法建立连接 |
| ADB 传输握手：CNXN（version 0x01000001、max_payload 1MB、identity `host::features=shell_v2,cmd`）；设备回 `device::…features=shell_v2…`；容忍 A_AUTH | `adb.cpp`（CNXN 处理）+ `client/main.cpp`（host identity 构造） | `AdbConnection.handshake`（同常量同 identity；A_AUTH 跳过等待 CNXN） | ✅ |
| shell v2：OPEN 服务串 `shell,v2,raw:<cmd>`；WRTE 负载首字节 id（1=stdout, 2=stderr, 3=exit code）；CLSE 收尾；每 WRTE 回 OKAY | `daemon/services.cpp`（`shell,v2,raw:%s` 服务分支）+ `shell_protocol.h`（ID_STDOUT=1/ID_STDERR=2/ID_EXIT=3）+ `daemon/shell_service.cpp` | `AdbConnection.shell`（同协议；输出上限 1MB/流） | ✅ |
| ADB 帧校验和 = 负载字节和（`data_check`；adbd 不校验，客户端计算） | `adb.cpp`（checksum 定义） | `AdbConnection.checksum`（字节和；读取侧丢弃 data_check） | ✅ |
| mDNS 服务名：`_adb-tls-pairing._tcp`（配对）与 `_adb-tls-connect._tcp`（连接） | `daemon/mdns.h/mdns.cpp`（服务注册）+ `adb_wifi.cpp:167`（`register_adb_secure_connect_service`） | `AdbWirelessDiscovery` + `WirelessDebugGuide.PAIRING/CONNECT_SERVICE_TYPE` | ✅ |
| 端口行为：adbd TLS 服务端绑定临时端口（`socket_get_local_port` 后注册 mDNS 与上报框架）；重启/开关重开 → 端口变化，须重新发现/重连 | `daemon/adb_wifi.cpp:88-100,167-169` | UI 如实要求重输/自动发现（无静默重扫端口重连） | ✅（M7-D「端口随机化 UNKNOWN」补齐：源码证实 adbd 绑定临时端口） |
| 客户端密钥形态：RSA（与 adb 客户端一致；公钥串 = Android 公钥编码 Base64，写入设备 adb_keys） | `daemon/auth.cpp`（`GenerateUnique...`/公钥解析与 `android_pubkey_decode` 期待布局） | `AdbKey/AndroidPubkey.encode`（524 字节布局 + 指数 65537 强制） | ✅（与设备侧解码期待格式互证） |
| 设备侧密钥存储：新版 adbd 经 framework adb keystore（`auth.cpp` 与框架服务交互；`/data/misc/adb/adb_keys` 为经典形态） | `daemon/auth.cpp:98-114,320`（`IteratePublicKeys` 经 `adbd_auth_get_public_keys`；框架侧移除密钥触发断连） | 本仓**不读取设备端密钥目录**（设计排除——越权行为红线） | ✅ 边界成立 |

---

## 2. 实现差异分析（C2-C）

| 差异点 | 性质 | 影响与处置 |
|---|---|---|
| 客户端对服务端 CertificateVerify/Finished 主动校验（adb 客户端本身不验服务端身份） | 本仓严格化 | 无互通代价（adbd 发 RSA CV）；配对期防中间人除 PAKE 通道绑定外再获一层保险——本轮修复 F2 后 fail-closed |
| 非常数时间曲线运算（BigInteger 实现） | 本仓取舍（文件头声明） | 计时侧信道在应用进程威胁模型下风险低（C1-F5 登记） |
| ClientHello 不含 server_name 等 adb 亦不需要的扩展 | 无差异实质 | adbd 不要求 SNI |
| 配对包/记录长度上限分别取 16384 / 2^15 / 2MB（ADB） | 边界严格性 | 偏宽 4KB 的 TLS 上限无实际暴露面；全读路径有界（DoS 面可控，fuzz 回归钉住） |
| 协议字段零未处理错误状态 | —— | 版本≠1、类型未知、长度越界、点不在曲线、解密失败、CV 缺席——全部显式拒绝并转人话错误（fail-closed 全覆盖） |
| 连接后授权状态与协议状态不同步的风险 | 已由架构吸收 | `execAssertion` 失败 → 断言即时失效（`AdbWirelessBackend.asserted` 读取面即失效面）；「连接建立成功 ≠ 授权有效」由 verify 阶段强制（`authorize()` 必经 `id` 读回） |
| 断线后错误保留授权状态 | 已排除 | `connected=false` → `asserted=null`（无「死后复活」窗口；回归测试钉死） |

**遗留 UNKNOWN 清零情况**：M7-A §2.2/§3 登记的 5 项 UNKNOWN（pairing_server 行为 / auth.cpp 密钥细节 / adb_wifi.cpp 端口行为 / Android 11 与 main 差异 / 客户端密钥机制）——全部在本表以源码级证据补齐；唯一维持 UNKNOWN 的只剩「Settings 端六位码随机生成实现」（属设备侧 UI，不影响客户端协议正确性；服务端 20 次上限已从 pairing_server 证实）。

---

## 3. C2 结论

**PASS**：协议要素（配对帧/PAKE/派生/GCM/PeerInfo/流程/服务端策略/TLS 双通道/ADB 传输与 shell v2/mDNS/端口行为/公钥编码）逐要素与 AOSP + BoringSSL 参照源对上，实现差异全部定性与处置；`adb shell` 前缀误用（无线路线激活命令，本轮 P1 修复项）与 SPAKE2 密码标量（P0 修复项）两处与 AOSP 语义不符的缺陷已修复闭环；协议 11→main 字节级稳定性取得源码级证据。作为 C1 的输入完备。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2027-01-01 | 首版：15 项要素逐行核查 + 差异分析 + UNKNOWN 清零记录 |
