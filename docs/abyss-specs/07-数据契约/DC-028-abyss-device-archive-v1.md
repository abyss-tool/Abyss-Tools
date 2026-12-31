# DC-028 · 设备档案契约（abyss-device-archive-v1）

> 深渊工具 Abyss Tools · 软件规格说明书（数据契约）  
> 状态：**已登记 · 实施中（P10 批次）** ｜ 优先级：**P1** ｜ 里程碑：**M7** ｜ 承载形态：**本地私有目录 JSON 单文件（随 APK 客户端读写，零上传）** ｜ 基线：**v0.12.185 / versionCode 354（main 7fcb568f）** ｜ 编制日期：**2026-12-31**

| 项 | 值 |
| --- | --- |
| 规格编号 | `DC-028` |
| 所属域 | 数据契约 |
| 承载形态 | `abyss-device-archive-v1` JSON 信封（`filesDir/device-archive/archive-v1.json`；信封摘要 SHA-256；临时文件 + 原子重命名写入） |
| 当前状态 | 已登记 · 实施中（P10；DL-019） |
| 优先级 / 里程碑 | P1 / M7 |
| 标签 | 纯数据 · 零命令 · 零上传 · 两层模型 · 版本化 · 防误合并 · fail-closed |
| 关联规格 | `N-DPR-001`（识别输入 `DeviceIdentity` / `identityKey`）、`N-DCP-001` / `DC-027`（兼容档案消费方）、`QA-015`；实施设计 `docs/implementation/P10/P10技术方案与实施规格.md` |

## 1. 红线（本契约的存在理由）

- **纯数据**：档案字段集合封闭，只描述「设备是什么 / 观测到什么 / 证据从哪来」，**没有任何字段能承载命令、脚本、URL 或可执行内容**。
- **零上传**：档案只存在于应用私有目录；客户端不提供任何导出 / 同步 / 上传本契约的通道。
- **不参与放行**：档案任何字段（含权限环境观测）都不是执行许可；放行唯一走 `PrivilegeSnapshot.allows()`（AGENTS.md 归墟纪律 2）。
- **不编造**：没有真实观测证据的字段一律 `UNKNOWN`；无观测支持的档案为 `UNVERIFIED`；推断值永不改标为实测。

## 2. 两层模型

| 层 | 类型 | 内容 | 稳定性 |
| --- | --- | --- | --- |
| 型号档案 | `entries[]`（`DeviceArchiveEntry`） | 识别键与强度、厂商 / 品牌 / 型号 / 设备代号 / 产品、SoC 家族与声明、CPU 架构级特征、GPU 家族与渲染器、来源、验证级别、内容版本、观测计数与首末时间、字段冲突、被合并键、内容摘要 | 跨 OTA、跨同型号个体稳定 |
| 运行时观测 | `observations[]`（`DeviceObservation`） | Android 版本 / API / 构建、启动环境、权限环境、内核、SELinux、CPU 核心数、模拟器线索、App 版本、设备摘要、观测时间、来源 | 随系统更新 / 用户设置 / 会话变化 |

**权限环境（ROOT / Shizuku / ADB）与 Android 版本只出现在观测层**，永不写入型号档案（动态状态不得固化为型号永久属性）。

## 3. 信封与顶层字段

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `schema` | string | 精确 `abyss-device-archive-v1`；不符即 `CORRUPT`（隔离原文件、空库启动） |
| `schemaVersion` | int | 当前 `1`；`< 1` → 迁移链（v1 为首个版本，无生产迁移步；无可迁移路径即 `CORRUPT`）；`> 1` → `SCHEMA_TOO_NEW` 只读，**不得用空库覆盖** |
| `storeRevision` | int | 文档版本；每次成功写入 +1，单调不减；非正 → `CORRUPT` |
| `updatedAtEpochMs` | long | 最近一次写入时间 |
| `digest` | string | `document` 规范 JSON（`encodeDefaults`，字段声明序）的 SHA-256 十六进制；不符 → `CORRUPT`。**只保证完整性（损坏可检出），不是对私有目录写权限攻击者的防护** |
| `document.entries` | array | 型号档案；空数组合法（尚无观测） |
| `document.observations` | array | 运行时观测；空数组合法 |

未知字段：`ignoreUnknownKeys`（前向兼容，`DC-026` §5 同款）；已知字段值域违规 → 记录级排除（§6）。

## 4. 字段读数形态（`FieldReading<T>`）

每个业务字段持久化为 P9 `FieldReading` 原形：`value`（类型化：string / int / bool / enum 名 / 字符串列表 / 复合值）、`source`（`MEASURED` / `DECLARED` / `INFERRED` / `UNKNOWN`）、`channel`、`confidence`（`HIGH` / `MEDIUM` / `LOW` / `NONE`）、`evidence?`、`note?`。

不变量（违反 → 记录级排除）：

- `source == UNKNOWN ⇔ value == null`；
- `DECLARED` / `INFERRED` 的 `confidence` 不得为 `HIGH`；`UNKNOWN` 的 `confidence` 恒为 `NONE`；
- `source` / `channel` / `confidence` 取值必须在枚举内。

## 5. 型号档案条目（`entries[]`）

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `entryId` | string | `FULL`：等于 `identityKey`（16 位十六进制）；`WEAK`：`weak-` + SHA-256(manufacturer\|model\|device) 前 16 位；与字段重算不一致 → 排除 |
| `identityKey` | `FieldReading<String>` | `FULL` 时已知且等于 `entryId`；`WEAK` 时 `UNKNOWN` |
| `strength` | enum | `FULL` / `WEAK`；`WEAK` ⇒ `socFamily` 未知 |
| `manufacturer` / `brand` / `model` / `device` / `product` | `FieldReading<String>` | 系统声明值（`DECLARED`）；`manufacturer` / `model` / `device` 在任何档案中必已知（否则不可归档） |
| `socFamily` | `FieldReading<SocFamily>` | `INFERRED`（P9 家族识别） |
| `socManufacturer` / `socModel` / `socHardware` / `socBoard` / `socPlatform` | `FieldReading<String>` | 声明值 |
| `cpuArchitecture` / `cpuImplementer` / `cpuVendorId` / `cpuClusterSummary` | `FieldReading<String>` | 架构 / 分簇摘要等稳定 CPU 特征 |
| `gpuFamily` | `FieldReading<GpuFamily>` | `INFERRED` |
| `gpuVendor` / `gpuRenderer` | `FieldReading<String>` | GL 驱动实测 |
| `provenance` | enum | `LOCAL_OBSERVED` / `EMULATOR_CI`（首条观测的来源） |
| `verification` | enum | `UNVERIFIED` / `SINGLE_OBSERVATION` / `REPEATED_OBSERVATION` |
| `revision` | int | 内容版本，≥ 1；稳定字段变化或升键时 +1 |
| `observationCount` | int | 历累计数（含已淘汰观测），≥ 保留观测数 |
| `firstObservedAtEpochMs` / `lastObservedAtEpochMs` / `updatedAtEpochMs` | long | 首 ≤ 末 ≤ 更新 |
| `fieldConflicts` | array | `{field, keptValue, rejectedValue, atEpochMs}`（§7 更新规则拒收的异值） |
| `history` | array | `{field, oldValue, oldSource, newValue, newSource, atEpochMs}`（被更高可信读数替换的记录） |
| `supersededKeys` | array<string> | 升键并入的弱键 entryId；不得指向仍存在的档案 |
| `contentDigest` | string | 条目其余字段规范 JSON 的 SHA-256；不符 → 排除 |

## 6. 运行时观测条目（`observations[]`）

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `observationId` | string | SHA-256(entryId\|deviceDigest\|observedAtEpochMs\|apiLevel\|provenance) 前 16 位（含归属，跨档案不碰撞；重绑归属时重算）；重算不一致 → 排除 |
| `entryId` | string | 必须指向存在的档案条目 |
| `provenance` | enum | `LOCAL_OBSERVED` / `EMULATOR_CI`；`EMULATOR_CI` 要求 `emulator` 读数已知为真 |
| `observedAtEpochMs` | long | 观测时间 |
| `appVersion` | string | 观测时宿主版本（展示用） |
| `deviceDigest` | string | `DeviceDigest.of(profile)` 16 位摘要（执行记录联动）；**不持久化完整构建指纹** |
| `emulator` | `FieldReading<Boolean>` | P9 模拟器线索 |
| `androidBuild` | object | P9 `AndroidBuildIdentity`（apiLevel / release / buildId / display / incremental / baseOs / type / tags / securityPatch / trebleEnabled） |
| `boot` | object | P9 `BootEnvironment` |
| `privilege` | object | P9 `PrivilegeEnvironment`（adb / 开发者选项 / su 路径 / root 管理器家族 / shell 身份） |
| `kernel` / `selinux` / `cpuCoreCount` | `FieldReading<…>` | 复用 P9 读数 |

来源 `REMOTE_SIGNED` 为 v2 预留：v1 解析器按未知枚举拒收（当前未实现远程设备档案拉取，不虚构）。

## 7. 更新规则（客户端 `DeviceArchiveRegistry`）

1. **识别键**：`FULL`（P9 `identityKey`）→ `WEAK`（厂商 / 型号 / 代号已知但 SoC 家族未知）→ 不可归档（任一缺失，拒收 `IDENTITY_INCOMPLETE`）。弱键与全键命名空间隔离；全键观测到达时同三元组弱键档案升键并入；同 entryId 而身份元组不同 → 拒收 `KEY_COLLISION`。
2. **稳定字段**：现值 `UNKNOWN` → 采纳；同值 → 保持；异值且新读数可信序更高 → 替换并记 `history`；否则保持并记 `fieldConflicts`。**不存在单独提升来源 / 可信度的操作**。
3. **观测**：每次登记追加一条（同进程同档案同内容重复登记 → `UNCHANGED` 不写盘；按每档案最近 16 次登记的内容指纹判定）；同毫秒同内容视为同一事件（替换而非重复）；每档案保留最新 8 条（按观测时间淘汰），总量计入 `observationCount`。
4. **容量**：最多 64 条档案，超出淘汰最久未观测者（事件留痕）。
5. **验证级别**：观测数 0 / 1 / ≥2（且无字段冲突）→ `UNVERIFIED` / `SINGLE_OBSERVATION` / `REPEATED_OBSERVATION`。

## 8. fail-closed 矩阵

| 坏输入 | 处置 |
| --- | --- |
| JSON 结构坏 / `schema` 不符 / `schemaVersion` 非法 / `storeRevision` 非正 / 信封摘要不符 | `CORRUPT`：原文件改名隔离（保留证据）→ 空库启动、可写 |
| `schemaVersion` 高于当前 | `SCHEMA_TOO_NEW`：只读，文件原样保留 |
| 信封整数字段非法（溢出 / null / 布尔） | `CORRUPT`（同首行处置） |
| 条目 / 观测记录级解码失败（未知枚举 / 读数不变量破坏 / 结构不符）、违反 §5 / §6 重算规则、引用悬空、ID 重复、同三元组弱键与全键档案并存 | 记录级排除 + 一致性问题事件；其余记录可用 |
| 登记时候选文档未通过一致性自检 | 拒收（`CONSISTENCY_CHECK_FAILED`），不写盘、不改内存态 |
| 注册时身份不完整 / 键碰撞 / `EMULATOR_CI` 无模拟器线索 / 只读态写入 | 拒收（`Rejected(code, reason)`），既有档案不改 |
| 读文件 IO 异常 | `READ_FAILED`：本进程只读（未能读到既有档案时绝不以空库覆写），原文件不动，重启后重试 |
| 写文件 IO 异常 | 内存态保留本次更新，`WRITE_FAILED` 事件；下次启动回到上次成功落盘状态 |

## 9. 测试夹具（通道契约镜像）

`core/device/src/test/resources/device-archive/`：合法 v1 全量档案、弱键档案、含冲突 / 历史档案、信封摘要不符、schema 过新、结构坏 JSON、记录级不一致（不变量破坏 / 悬空引用 / 重复 ID）。夹具由 `DeviceArchiveCodecTest` 与 `DeviceArchiveRegistryTest` 消费（JVM 测试矩阵即校验面，与 `DC-027` §7 同口径）。

## 10. 版本演进

契约只增不减：破坏性变更新开 `schemaVersion` 并在迁移链登记「上一版 → 本版」纯函数迁移步；旧版本文件逐级升版后重算信封摘要；新版本文件在旧客户端只读（绝不覆盖）。

## 11. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-31 | 落库版（DL-019 P10-0）：两层模型 / 信封 / 字段形态 / 更新规则 / fail-closed 矩阵 / 夹具口径。 |
| 0.2 | 2026-12-31 | P10-A 实施批（独立审查处置）：`observationId` 纳入归属；记录级解码失败只排除该条；读失败改本进程只读；候选文档落盘前一致性自检；同毫秒观测替换；条目摘要按原始 JSON 树复核（条目内新增字段前向兼容）。 |
