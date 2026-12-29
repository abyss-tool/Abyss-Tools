# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。
> 基线：main `98425bb7`（v0.12.169 / code 338）｜ 更新：2026-12-29（P2-B 完成收尾批次）

## 1. 当前状态：P2-B 已完成并验收通过——下一阶段（P4 / P5）待负责人授权

P2-B 全流程（核实 → 编码 → 测试 → 复审 → 合并 → 验收）已依 DL-013 完成：

| 里程碑 | 证据 |
|---|---|
| P2-A 独立验收 + P3 全流程 | PR #409~#412（详见 CURRENT_STATE §4 与 P3 最终验收报告） |
| **P2-B 编码** | **PR #413 `24f984df`**（PrivilegeBackend SPI 八方法 + BackendRegistry + ElevationJudge 六级判定内核 + PrivilegeEnginePhase 16 相位状态机 + PreFlight 资格门 + Track B 四占位 + I-12 门禁 + 49 新测试；23 文件 +1892 行，全纯 JVM） |
| **P2-B 验收** | `docs/qa/test-reports/2026-12-29_P2-B最终验收报告.md`（§4 五点 + §7 12 项验证全 PASS + UNTESTED 三项带边界登记） |

**下一阶段（P4 / P5 / Release / 新功能）不在 DL-013 授权内**——须负责人另行明示授权。

## 2. 候选下一阶段（供负责人决策）

| 阶段 | 内容 | 前置 | 就绪度 |
|---|---|---|---|
| **P4** | Track A `ROOT_SU`：RootAvailabilityProbe + RootShellGateway + 授权流执行面（断言动作 / 会话回收链 / 双撤销审计）+ AdaptationRecord 写入点 + 权限中心后端分区 UI | 负责人授权（**P2-B 依赖已全部就绪**） | 可执行清单七步见 P2-B 最终验收报告 §6（SPI 注册 / 授权段相位 / 资格门 / 断言读回契约四件已备） |
| **P5** | 远程签名档案链 + 装配四项（C-011~C-013）+ minApp 比较 + 「会话」定义（G-11） | 负责人授权 | 档案源接入后组合层才有非 UNKNOWN 运行时输出（P3 预留 dataSource 面） |
| 真机批次 | TB / TC / TA 系列（断言动作 / 五项核对 / 后端真机） | 具备设备的维护者 | 全 UNTESTED 登记（DL-013 验证策略：不以真机为研发前置） |
| 非关键 | dependabot #397 / #396；#391 / #390 / #385 功能 PR | 负责人 | 与权限引擎无关 |

## 3. 接手须知（P2-B 交接要点）

- 六级判定与状态机全纯函数可本地单测（`bash scripts/gradle_work.sh :core:privilege:test :core:device:test`——240 合计）；合并判决唯一事实源仍是 GitHub Actions。
- P2-B 后运行时语义：注册表含 Track B 四占位（零可执行）+ 无 Track A——`PreFlight` 资格门对一切后端如实拒入授权段（无档案时 NO_PROFILE）；这不是缺陷，是 P4/P5 落地前的诚实态。
- 后端实现纪律（I-12 门禁）：实现类只许 `core/privilege/.../backend/`；feature 层禁直连（类型 + 成员双形态）；`backend/research/` 零可执行（Runtime.exec / ProcessBuilder / 载荷路径即红）。
- 修订链：N-RTB-001 0.4（前置态名 / BackendStatus / §5 落地）、N-DCP-001 0.5（SCOPE_ADAPTER 协议）、N-DPR-001 0.4——后续批次引用注意版本。
- 组合层 UNKNOWN 输出携带 `SCOPE_ADAPTER` 归属标注（多作用域解析——`PreFlight` 消费面）。
- 三口径持续有效：全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功。

### （历史）P3 编码实施六步——全部完成（PR #411）

| 步 | 内容 | 状态 |
|---|---|---|
| 1 | `:core:device` compose 子包（CompatComposer + AdaptationRecord + 查询接口 + C-014 单测） | ✅ PR #411 |
| 2 | VerdictTexts 人话文案 + 单测 | ✅ PR #411 |
| 3 | core:common DeviceFacet + PrivilegeSnapshot 字段 + 单测 | ✅ PR #411 |
| 4 | `:app` device 包（DeviceShellCommands + AndroidDeviceProbe + 单测） | ✅ PR #411 |
| 5 | DeviceRepository + CompatController 空档案装配 + facet 注入 + Mapper | ✅ PR #411 |
| 6 | feature:shizukukit 两面板 + NexusConsole 分区 + 地标 + 文案审查 | ✅ PR #411 |

### （历史）P2-A 编码实施六步——全部完成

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

**当前 Agent 状态：P2-B 完成、验收归档（PR #413 合并 `24f984df`，CI 四 Job 绿）；DL-013 授权范围已全部执行完毕。等待负责人对 P4 / P5 / Release 的下一阶段授权决策。**

## 5. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版：决策点 A～D。 |
| 0.2 | 2026-12-29 | 重写：签批包五步填写路径 + 授权后动作 + 暂停点状态 A。 |
| 0.3 | 2026-12-29 | 关键路径改为编码实施（已授权）；原填写路径标历史。 |
| 0.4 | 2026-12-29 | P2-A 完成收尾：里程碑表 + 下一阶段等待新授权。 |
| 0.5 | 2026-12-29 | P2-A 独立验收批次：基线更正 + P3 授权登记。 |
| 0.6 | 2026-12-29 | P3 完成收尾：基线 v0.12.167 / `9b76a3f3`；里程碑表更新 P3 终态；候选下一阶段表；P2-A 历史节收拢；暂停点更新。 |
| 0.7 | 2026-12-29 | P2-B 完成收尾：基线 v0.12.169 / `98425bb7`；里程碑表更新 P2-B 终态；P4 依赖就绪 + 七步可执行清单指针；历史六步表标题消歧（P3 / P2-A）；暂停点更新。 |
