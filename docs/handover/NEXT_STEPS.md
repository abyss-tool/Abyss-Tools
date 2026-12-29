# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。
> 基线：main `9b76a3f3`（v0.12.167 / code 336）｜ 更新：2026-12-29（P3 完成收尾批次）

## 1. 当前状态：P3 已完成并验收通过——下一阶段待负责人授权

P3 全流程（准备 → 准入 → 编码 → 测试 → 合并 → 验收）已依 DL-012 完成：

| 里程碑 | 证据 |
|---|---|
| P2-A 独立验收 | PR #409 `64e0a029` + `docs/qa/test-reports/2026-12-29_P2-A独立验收报告.md` |
| P3 准备 + 规格 0.4 | PR #410 `f4af94ad`（《P3编码启动准备》15 项 + N-DCP-001 0.4 + N-DPR-001 0.4 + DL-012） |
| P3 编码准入 | 11/11 PASS（`docs/implementation/P3/P3编码准入核验报告.md`）→ 编码自动启动 |
| P3 编码 | PR #411 `611b21cd`（组合层 / DeviceFacet / 双通道探测 / 权限中心分区；26 文件 +1621 行；新增 38 测试；三模块 707 测试 0 失败） |
| P3 验收 | `docs/qa/test-reports/2026-12-29_P3最终验收报告.md`（+ 测试报告 / 安全审查报告） |

**下一阶段（P2-B / P4 / P5 / Release / 新功能）不在 DL-012 授权内**——须负责人另行明示授权。

## 2. 候选下一阶段（供负责人决策）

| 阶段 | 内容 | 前置 | 备注 |
|---|---|---|---|
| **P2-B** | `PrivilegeBackend` SPI + `BackendRegistry` + 六级模型 + 状态机前置段（全纯 JVM，`N-RTB-001` §4.1/4.2/4.4） | 负责人授权 | 组合层 `AdapterRegistryQuery` 接口届时接真注册表（当前空注册表 → 全 UNTESTED 路径②） |
| **P4** | Track A ROOT_SU 后端 + 权限中心后端分区 + `AdaptationRecord` 写入点 | P2-B | 执行记录产生路径随本批激活（路径①消费面已就绪） |
| **P5** | 远程签名档案链 + 装配四项（C-011~C-013）+ minApp 比较 | 负责人授权 | 档案源接入后组合层才有非 UNKNOWN 运行时输出 |
| 真机批次 | TB-01 五项核对 / TC 系列 / UI 截图 / E-003 | 具备设备的维护者 | 沙箱无设备，全 UNTESTED 登记（不代勾） |
| 非关键 | dependabot #397 / #396；#391 / #390 / #385 功能 PR | 负责人 | 与权限引擎无关 |

## 3. 接手须知（P3 交接要点）

- 组合层与探测的纯函数全部可本地单测（`scripts/gradle_work.sh :core:device:test :app:testDebugUnitTest`）；合并判决唯一事实源仍是 GitHub Actions。
- P3 运行时组合结果如实全部 UNKNOWN（无档案默认态）——UI 已标注「数据源：无档案（默认拒绝）」；这不是缺陷，是 P2-B/P4/P5 落地前的诚实态。
- 三口径持续有效：全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功。
- 修订链：N-DCP-001 0.4（执行记录定稿）、N-DPR-001 0.4（suspend 接口）——后续批次引用时注意版本。

### （历史）编码实施六步——全部完成

| 步 | 内容 | 状态 |
|---|---|---|
| 1 | `:core:device` compose 子包（CompatComposer + AdaptationRecord + 查询接口 + C-014 单测） | ✅ PR #411 |
| 2 | VerdictTexts 人话文案 + 单测 | ✅ PR #411 |
| 3 | core:common DeviceFacet + PrivilegeSnapshot 字段 + 单测 | ✅ PR #411 |
| 4 | `:app` device 包（DeviceShellCommands + AndroidDeviceProbe + 单测） | ✅ PR #411 |
| 5 | DeviceRepository + CompatController 空档案装配 + facet 注入 + Mapper | ✅ PR #411 |
| 6 | feature:shizukukit 两面板 + NexusConsole 分区 + 地标 + 文案审查 | ✅ PR #411 |

### （历史）编码实施六步——全部完成

> 签批与准入已由负责人特别授权 Agent 代行完成（DL-010/011，准入 15/15 PASS）。负责人复核通道：任一项可推翻（SUPERSEDED 流程 → 规格修订 PR）。

| 步 | 内容 | 状态 |
|---|---|---|
| 1 | `:core:device` 模块骨架（build / settings / README 地图 / 空测试） | 编码批次 |
| 2 | U1 + U5-a：DeviceProfile + PropParsers（B-001 / B-005） | 编码批次 |
| 3 | U2 + U5-b：CompatProfile + parseAndValidate（C-001b / C-004） | 编码批次 |
| 4 | U3 + U4：CompatAdjudicator + verdict（C-001a / C-006～C-010 / A-010 / CE-1～4） | 编码批次 |
| 5 | U7-b：门禁接线（nexus_invariant_gate 扫描面 / landmark / local_gate 步号） | 编码批次 |
| 6 | 映射表 + 编码 PR → CI 绿 → 审查 → 依 DL-011 合并 | 编码批次 |

### （历史）P2-A 签批填写路径——已由 DL-010 代行完成

签批包归档于 `docs/decisions/approved/P2-A签批包/`（9 文件）；负责人复核通道持续有效：任一代行裁决可推翻（SUPERSEDED 流程 → 规格修订 PR）。

### （历史）P2-A 签批包执行——已完成

签署材料归档 + `DECISION_LOG` DL-007/009/010/011 转 APPROVED；编码实施与验收见 §1 里程碑表（PR #407/#409）。

## 4. 暂停点

**当前 Agent 状态：P3 完成、验收归档（PR #409/#410/#411 全合并，CI 全绿）；DL-012 授权范围已全部执行完毕。等待负责人对 P2-B / P4 / P5 / Release 的下一阶段授权决策。**

## 5. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版：决策点 A～D。 |
| 0.2 | 2026-12-29 | 重写：签批包五步填写路径 + 授权后动作 + 暂停点状态 A。 |
| 0.3 | 2026-12-29 | 关键路径改为编码实施（已授权）；原填写路径标历史。 |
| 0.4 | 2026-12-29 | P2-A 完成收尾：里程碑表 + 下一阶段等待新授权。 |
| 0.5 | 2026-12-29 | P2-A 独立验收批次：基线更正 + P3 授权登记。 |
| 0.6 | 2026-12-29 | P3 完成收尾：基线 v0.12.167 / `9b76a3f3`；里程碑表更新 P3 终态；候选下一阶段表；P2-A 历史节收拢；暂停点更新。 |
