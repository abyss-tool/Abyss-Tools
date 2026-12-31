# U1 · 设备身份与基础信息模型（DeviceProfile）

> **依据现存规格重建，非历史原始蓝图。** ｜ 授权状态：**未获编码授权** ｜ 重建：2026-12-29
> 主规格：`N-DPR-001`（v0.2 on main；v0.3 修订随 PR #403 待合并，本蓝图以 0.3 文本为准并标注差异点）

## 1. 目标

在 `:core:device` 落地统一设备身份数据模型，作为 N-DCP-001 裁决与 N-RTB-001 状态机前置段的唯一输入；本单元只建**纯 JVM 数据模型**（探测实现、解析器分别属 :app 装配与 U5）。

## 2. 对应规格文件与章节

| 规格 | 章节 / FR | 内容 |
|---|---|---|
| `N-DPR-001` | §3 FR-001 | `DeviceProfile` 字段清单 |
| `N-DPR-001` | §4 契约与接口 | `KernelVersion` / `SelinuxState` / `DeviceProfile` / `DeviceProbe` 签名 |
| `N-DPR-001` | §2.2 非目标 | 不做机型伪装 / 不做指纹上报 / 不做裁决 |

## 3. 数据结构与接口约束

```kotlin
data class KernelVersion(val major: Int, val minor: Int, val patch: Int, val raw: String)
enum class SelinuxState { ENFORCING, PERMISSIVE, DISABLED, UNKNOWN }

data class DeviceProfile(
    val manufacturer: String?, val model: String?, val device: String?, val product: String?,
    val brand: String?, val socManufacturer: String?, val socModel: String?,
    val abis: List<String>, val apiLevel: Int, val releaseVersion: String?,
    val fingerprint: String?, val kernelVersion: KernelVersion?,
    val securityPatch: String?, val selinux: SelinuxState,
    val bootloaderLocked: Boolean?,          // null = 读数缺失·不可判（fail-closed）
    val probedAtEpochMs: Long,
    val fieldNotes: Map<String, String>,     // 每字段来源通道 / 降级原因（人话）
)
```

约束：

- `apiLevel` 为**非空 Int**（本地通道 `Build.VERSION.SDK_INT` 恒可读——QA-015 C-006 据此不设该维缺失用例）；
- 设备侧 null = **读数缺失**，与档案侧显式通配 null 语义严格区分（`N-DCP-001` FR-004 null 双语义）；
- `bootloaderLocked` 取值域 **{true, null}**（P1 裁决 / D-9，0.3）：不产出 false；纯展示线索，不参与任何权限判定；
- `DeviceProbe` 接口本单元仅签名占位，实现落 :app（P3）。

## 4. 相关 QA 用例

- `QA-015` B-002（特权通道不可用 → 特权字段全 null + 人话原因）——模型层以 fieldNotes 支撑；
- `QA-015` B-005（bootloaderLocked 取值域）——字段约束的测试落 U5 解析器，模型层落类型不变式；
- `QA-015` C-006（null 双语义矩阵）——本模型是设备侧 null 的来源。

## 5. 依赖关系

- 上游：无（首单元）；
- 下游：U3 裁决（DeviceProfile 为输入）、U5（解析内核产出本模型字段值）、U6（测试）。

## 6. 验收条件

- 数据类编译通过且零 Android import（`nexus_invariant_gate` 扩展扫描面覆盖，U7）；
- 字段与 `N-DPR-001` §4 逐字段一致（评审核对表）；
- `apiLevel` 非空、`bootloaderLocked` 类型 Boolean? 且语义注释在位。

## 7. 未解决问题

- 【待确认】`PropReadings`（0.3 新增，getprop 解析结果）归属 U5 解析内核（本蓝图划分），是否与原蓝图一致待负责人确认；
- `SoC` 字段（`socManufacturer/socModel`）在 DC-027 v1 档案无对应维度（ABI 维度延期，D-3）——仅展示用途，不参与裁决。

## 8. 实施前置条件

PR #403 合并（0.3 文本生效）＋ 编码授权 ＋ 本蓝图经负责人确认。

## 9. 当前授权状态

**未授权编码。** 本文件仅为实施准备材料。

## 10. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 重建首版。 |
