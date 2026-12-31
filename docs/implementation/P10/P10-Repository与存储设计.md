# P10 Repository 与存储设计说明

> 基线：P10-A PR #432（`ea65ef7a`）/ P10-C PR #434（`a7b5e396`）已合并｜契约：`DC-028 §3 / §7 / §8`｜代码：`core/device/.../archive/DeviceArchiveRegistry.kt`、`DeviceArchiveCodec.kt`、`app/.../device/DeviceArchiveAssembly.kt`
> 本文描述**已实现**的设计。

## 1. 分层与依赖

```
:app  DeviceArchiveAssembly.registry(context)  ──实现──▶  DeviceArchiveStore（接口，:core:device）
     FileDeviceArchiveStore：filesDir/device-archive/archive-v1.json（临时文件 + 原子重命名；损坏改名隔离）
     DeviceRepository.refresh() ──探测成功──▶ DeviceArchiveRegistry.recordObservation(profile)
     AbyssApplication：装配 + load() + 事件桥（DiagnosticsLog，只记层级 / 原因 / entryId）

:core:device（纯 JVM）  DeviceArchiveRegistry（内核）· DeviceArchiveCodec（Schema / 摘要 / 迁移链）· DeviceArchiveRules（纯函数规则）
```

不引入数据库 / ORM / 新大型依赖：沿用仓库既有「`:core` 接口 + `:app` 文件实现」模式（与 `CompatArchiveStore` ↔ `FileCompatArchiveStore` 同构）。

## 2. 注册表能力

| 能力 | 实现 |
|---|---|
| 注册 | `recordObservation(profile, provenance)`：推导键 → 碰撞检测 → 解析目标档案 → 同进程去重 → 合并稳定字段 → 组装**候选文档** → 一致性自检 → 落盘。返回 `Recorded(entryId, change)` / `Rejected(code, reason)`，**永不抛异常** |
| 查询 | `find(entryId)` / `current(profile)`（全键 → 弱键 → null）/ `observations(entryId)` / `entries()` / `state: StateFlow` |
| 更新 | 只能由新观测触发；无「直接改字段」入口 |
| 版本 | entry `revision`（稳定内容变化 +1）/ `observationCount` / 文档 `storeRevision`（仅写成功时 +1） |
| 去重 | 同进程同档案同内容（最近 16 次登记指纹）→ `UNCHANGED` 不写盘；同毫秒同内容观测替换而非重复 |
| 容量 | `maxEntries = 64`（淘汰最久未观测）/ `observationsPerEntry = 8`（淘汰最早观测） |
| 一致性 | `validate()`；装载时逐记录检查并排除；落盘前候选文档自检（不过则拒收、不改内存态） |
| 迁移 | `schemaVersion` 低于当前 → 注册迁移链逐级升版；高于当前 → `SCHEMA_TOO_NEW` 只读 |
| 损坏 / 失败 | 见 §4 |

变更类型：`CREATED` / `OBSERVATION_APPENDED` / `STABLE_FIELDS_UPDATED` / `UPGRADED_FROM_WEAK` / `UNCHANGED`。拒收码：`IDENTITY_INCOMPLETE` / `KEY_COLLISION` / `EMULATOR_CLUE_REQUIRED` / `READ_ONLY` / `CONSISTENCY_CHECK_FAILED`。

## 3. 文件形态

`filesDir/device-archive/archive-v1.json`（应用私有目录，KB 级）：

```json
{ "schema": "abyss-device-archive-v1", "schemaVersion": 1, "storeRevision": 7, "updatedAtEpochMs": 0,
  "digest": "<sha256(document 规范 JSON)>",
  "document": { "entries": [ ... ], "observations": [ ... ] } }
```

- 信封摘要：写入侧对类型化文档体编码后计算；读取侧对解析后的原始 JSON 树按同一规范重编码复核——迁移之前复核。
- 记录摘要：`contentDigest` 按条目原始 JSON 树（`contentDigest` 置空）复核，条目内新增未知字段（前向兼容）不会误判损坏。
- 写入：同目录临时文件 → 删除旧文件 → `renameTo`（同一文件系统原子）；任何异常返回 `Failed`。
- 隔离：损坏文件改名为 `archive-v1.corrupt-<时间>.json`，保留证据不删除。

## 4. 损坏与失败语义

| 情形 | 处置 |
|---|---|
| JSON 结构坏 / schema 不符 / 整数字段非法 / `storeRevision` 非正 / 信封摘要不符 | `CORRUPT`：隔离原文件 → 空库启动、可写；首次成功写回后状态回 `OK` |
| `schemaVersion` 高于当前 | `SCHEMA_TOO_NEW`：只读，原文件保留（绝不以空库覆盖） |
| 单条记录解码失败（未知枚举 / 不变量破坏）/ 不一致（重算不符 / 悬空引用 / 重复 ID / 弱键与全键并存） | 记录级排除 + 事件列出问题；其余记录可用、可写 |
| 读取异常（IO） | `READ_FAILED`：本进程只读，原文件不动，重启后重试（不以空库覆写未读到的档案） |
| 写入异常 | 内存态保留本次更新，`WRITE_FAILED` 事件，`storeRevision` 不推进 |
| 注入的存储 / 事件回调抛出 | 注册表兜底为对应结果态，不向外抛 |

## 5. 一致性检查项

条目：entryId 与字段重算一致；强度与字段一致；`FieldReading` 不变量与来源钳制；`revision ≥ 1`；`observationCount ≥ 保留观测数`；时间序；`verification` 与观测计数一致；`supersededKeys` 不自引用且被并入者不再存在；同三元组弱键与全键不并存。
观测：归属档案存在；`observationId` 重算一致；`EMULATOR_CI` 要求模拟器线索为真；全部读数来源钳制。

## 6. 与既有体系的关系

- `CompatArchiveChain` / `FileCompatArchiveStore`（P5 兼容档案）：独立体系——远程签名档案按 schema 域隔离缓存与高水位；设备档案只在本机产生、零上传。二者在 `:app` 装配层相邻，互不依赖。
- `AdaptationRecord`（执行记录）：观测携带同一 `DeviceDigest`，便于审计联动。
- 放行：档案任何字段都不参与 `PrivilegeSnapshot.allows()`；权限环境观测只作记录。

## 7. 验证边界

- JVM 单测覆盖注册表全场景矩阵（`:core:device`，61 例）；`:app` 磁盘存储单测 5 例；CI 模拟器仪器化用例覆盖「真实探测器 + 真实磁盘存储」的登记 → 落盘 → 回读 → 追加链路。
- 真机：全部 UNTESTED。
