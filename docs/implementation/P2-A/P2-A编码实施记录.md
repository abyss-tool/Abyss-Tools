# P2-A 编码实施记录（`:core:device`）

> 批次：P2-A 纯 JVM 内核 ｜ 授权：DL-007 / DL-010 / DL-011（负责人预先授权 · Agent 代行）｜ 分支：`feat/p2a-core-device` ｜ 基线：main `48d343ae`（含 #405 签批包）
> 实施依据：N-DPR-001 / N-DCP-001 / DC-027 **0.3**（PR #403 合并 `6dd1f099`）+ QA-015 B 组 / C-1 组 + U1～U7 蓝图（已确认）+《编码启动准备》§6 顺序

## 1. 用例 ↔ FR ↔ 规格 ↔ 实现 映射表

| QA 用例 | 规格 FR / 章节 | 实现 / 测试 | 状态 |
|---|---|---|---|
| B-001 解析内核（getprop/uname/坏输入/重复键） | N-DPR-001 FR-003/004/007 | `PropParsers` + `PropParsersTest`（16 例） | ✅ 单测绿（以 Actions 为准） |
| B-002 特权字段 null + 人话原因（模型侧） | FR-002 | `DeviceProfile.fieldNotes`（装配层 P3 补 UI 截图） | 模型面完成 |
| B-005 bootloaderLocked {true,null} | FR-005（P1 裁决 P2A-D-6(b)/D-9） | `parseVerifiedBootState` + 4 例（neverProducesFalse 全组合枚举） | ✅ |
| B-004 零上传 | FR-010 | `:core:device` 零网络依赖（结构性保证）；nexus_invariant_gate 扫描 | ✅ 结构性 |
| C-001a 六状态全矩阵 ≥20 | N-DCP-001 §3/§3.6 | `CompatAdjudicatorTest`（含输出域不含 UNTESTED 探查） | ✅ 9 组 |
| C-001b 契约 fail-closed 拒整档 | DC-027 §4（七错误码 + C4 闭合） | `CompatManifestParserTest`（24 例逐类错误码 + 前向兼容） | ✅ |
| C-002 未知机型 UNKNOWN + 人话原因 | FR-003 | UNKNOWN_REASON 证据 | ✅ |
| C-003 兜底来源 VERIFIED 不具资格 | FR-005 / §4.1 | A-010 参数化（REMOTE_CACHED/LOCAL_BUILTIN/NONE 全 false，status 不降级） | ✅（真机 TC-01 部分 P5） |
| C-004 revision 防降级 | DC-027 §2 | E_COMPAT_DOWNGRADE + 等于/高于放行 | ✅ |
| C-006 null 双语义矩阵 | FR-004（N4″/S2） | 五维设备侧缺失 → 作用域 UNKNOWN + apiLevel 恒可读 | ✅ 7 例 |
| C-007 PATCHED 边界（含当日/覆盖/UNSUPPORTED 先判） | §3 / §3.6（N7/D-5） | 6 例 | ✅ |
| C-008 指纹语法（C1 方案 i 后缀完整匹配；model AND） | DC-027 §3 / FR-004 | 4 例 + 非法正则拒整档（解析侧） | ✅ |
| C-009 偏序 / 并列 / 排列不变性 / CE-1～4 / 混合档案 | FR-010 / R-5a / R-5b / R-5c | 11 例（24 置换恒等断言） | ✅ |
| C-010 PATCHED 入口关闭无强制放行 | §3.5 注(b)（N8 预留） | allowsHighPrivilege 恒 false 断言 | ✅ |
| C-014 UNTESTED 产生路径 | §3.6 步骤 5（D-8） | **B-1 裁决：随 P3 组合层**（P2-A 不实现；裁决器输出域断言不含 UNTESTED 已落） | ➡️ P3 |
| A-010 六状态×四来源仅 1 true | FR-005 / §4.1 | 参数化（24 组合 trueCount==1 断言） | ✅ |

## 2. 实施单元与提交

| 单元 | 内容 | 提交 |
|---|---|---|
| U1/U2/U4/U5/U3 | 模块 + 模型 + 解析 + 裁决（21 文件 +1466 行） | `feat(core:device): P2-A 纯 JVM 内核——设备识别、契约校验与兼容性裁决` |
| U7 接线 | settings / README 61→62 / landmarks×2 / nexus_invariant_gate I-4 扩展 | 同上提交内 |

B-4 裁决落地的说明：local_gate `--jvm` 为 Python 门禁序列（无 Gradle），Gradle 单测经 CI `Build & Test` Job 的 `./gradlew test` 自动覆盖新模块——故「单独加步」落地为 nexus_invariant_gate I-4 扫描面扩展（静态）+ Actions 全量 test（动态），未在 local_gate 中加 Python 步（无可加内容）；此为对 B-4 字面选择的实现性澄清，未扩大范围。

## 3. 与规格的一致性声明（逐条）

- 输出域不含 UNTESTED（N1）：`adjudicateScoped` 任何分支不产出；测试 `c001a_9` 探查。
- 偏序 P ⊐ Q（FR-010）：维度覆盖 ∧ 共同维度区域不宽 ∧ 至少一处严格；apiLevel 区间整数包含（null 端点 = 无界）；kernelBuild 数值段精度前缀；model / fingerprintPattern / patchedAfter 值不可比（双方在场即阻断严格序）；manufacturer 恒在场不参与。CE-2 / CE-3 / CE-4 由此自然通过。
- PATCHED ≥ 含当日：字符串字典序（YYYY-MM-DD 形态由解析层保证）。
- 证据按 profileId 字典序仅为呈现序：作用域内遍历 `sortedBy { profileId }`；结果与顺序无关（排列不变性测试）。
- 多作用域聚合（FR-010「跨作用域不比较」的单入口读法）：取最保守（严重度序 UNKNOWN>UNSUPPORTED>PATCHED>THEORETICAL>VERIFIED，平局 profileId 字典序）——确定性、fail-closed；此为 FR-003 单 verdict 签名下的实现定义，已在代码注释说明。
- `PropReadings.conflictingKeys` 为 N-DPR-001 §4 聚合视图三字段之外的补充面（FR-007 fieldNotes「重复键值冲突」的载体）——定义性补全，已在 KDoc 声明。

## 4. 回归与门禁

- `spec_lint` 422/422；`local_gate.sh --jvm` 37 步；`nexus_invariant_gate`（含 I-4 扩展）/ `module_registry_gate`（61 include 三方一致）/ `landmark_check`（427 地标）/ `test_presence_gate` 全绿（本地实测）。
- Gradle 编译与单测以 **GitHub Actions Build & Test 为唯一事实源**——PR #407 最终 HEAD `10365f0c` 四 Job 全绿，`:core:device:test` 全部通过（详见 `docs/qa/test-reports/2026-12-29_P2-A纯JVM内核测试报告.md`）。

## 5. 未实现 / 留后续批次（如实登记）

| 项 | 去向 |
|---|---|
| C-014 组合层部分（UNTESTED 产生 / D-8 穿透） | P3（B-1 裁决） |
| B-002/B-003/C-005/C-007 UI 截图、E 组 | P3 UI |
| C-011～C-013 高水位 / 内置事故 / 装配四项 | P5 装配层 |
| DeviceProbe :app 实现（双通道探测） | P3 装配 |
| minApp 宿主版本比较与 E_COMPAT_HOST_TOO_OLD | P5（DC-027 §2 C6） |

## 6. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版（随编码 PR 归档）。 |
| 0.2 | 2026-12-29 | CI 终态回填：PR #407 合并 `dc5b0120`；四轮修复记录与复审 13 项见测试报告。 |
| 0.3 | 2026-12-29 | 计数勘误（独立验收批次）：`PropParsersTest` 12→16 例、`CompatManifestParserTest` 18→24 例（与合并后实测一致）。 |
