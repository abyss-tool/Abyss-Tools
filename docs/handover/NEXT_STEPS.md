# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。
> 基线：main `49fb2fe7`（v0.12.170 / code 339）｜ 更新：2026-12-29（P4 Track A 批次）

## 1. 当前状态：P4 独立验收 PASS + P5 完成验收 PASS——两 PR 均保持开启未合并，合并 / 发布决策归负责人

| 里程碑 | 证据 |
|---|---|
| **P4 独立最终审查** | `docs/reviews/PR/2026-12-29_PR415_独立最终审查与修复.md`（F1/F2 修复 + 回归；PR #415 head `ae587eaf` CI 4/4） |
| **P5 全流程** | **PR #416**（stacked，head `64a13a10`，**CI 4/4 绿 · mergeable clean**）：链矩阵 18 例 + 122 回归 + 安全审查十二项 PASS + 37 步门禁全绿（A1 冻结 / PR Guard getOrNull / ci.yml stacked 触发三处修复闭环） |
| **整体集成验收** | `docs/qa/test-reports/2026-12-29_P4-P5整体交付与集成验收报告.md`（889/889 全绿；阶段接口逐项核对 PASS） |
| **规格 / 决策** | N-DCP-001 0.6（G-11 定案）· DC-027 0.4 · N-RTB-001 0.5 · DL-015 |

P4 全流程（实施 → 测试 → 安全审查 → PR）已依 DL-014 完成：

| 里程碑 | 证据 |
|---|---|
| **P4 编码** | **PR #415**（分支 `feat/p4-rootsu-backend`，5 commits，25 文件 +2836/-6）：ROOT_SU 后端接入 SPI / PrivilegeExecutionEngine 16 阶段闭环 / RootOperation 白名单 / FileExecutionSessionStore JSONL 会话 / BackendPanel UI + 授权确认对话框 + 双壳接线 |
| **P4 测试** | `docs/qa/test-reports/2026-12-29_P4_ROOT_SU后端与执行闭环测试报告.md`（58 例全绿 + 任务书 §10.2 场景矩阵 11/11 Mock 覆盖 + UNTESTED 5 项登记） |
| **P4 安全审查** | `docs/reviews/security/2026-12-29_P4安全审查报告.md`（十二项红线全 PASS；runCatching 新增 14 处全带理由） |
| **P4 验收** | `docs/qa/test-reports/2026-12-29_P4最终验收报告.md`（DoD 20 项全过） |
| **P4 文档** | N-RTB-001 0.5 + DL-014 + 实施记录（`docs/implementation/P4/P4技术方案与实施记录.md`）+ 地标 8 处（447 在位） |

**不合并原因（任务书明令）**：`auto-release.yml` 在每次 main push 自动签发 APK 正式发布（v0.12.170 已发 27MB APK 可证）；合并 P4 PR = 触发未经授权的正式发布。负责人合并前请知悉：合并即发布（或先指示 `[skip release]` 标记路径再合并）。

## 2. 候选下一阶段（供负责人决策）

| 阶段 | 内容 | 前置 | 就绪度 |
|---|---|---|---|
| **P4 PR #415 合并** | 负责人审阅后合并（合并即触发 auto-release 正式发布——知情决策）或指示 `[skip release]` 路径 | 负责人决策 | PR CI 全绿后随时可合并 |
| **P4 真机验收** | P4-TA-01~05（su 进程面 / 管理器差异 / 包可见性 / UI 实机 / 受限域清单——验证计划见测试报告 §3） | 具备已 Root 真机的维护者 | 全 UNTESTED 登记（无真机依赖原则；不是合并前置） |
| **P5** | 远程签名档案链 + 装配四项（C-011~C-013）+ minApp 比较 + 「会话」定义（G-11） | 负责人授权 | P4 依赖已就绪（RootSuBackend 注册 + adapterId 命名空间 + 资格门消费面）；档案源接入前组合层如实 UNKNOWN(NO_PROFILE) |
| 真机批次 | TB / TC / TA 系列合并核验 | 具备设备的维护者 | 全 UNTESTED 登记 |
| 非关键 | dependabot #397 / #396；#391 / #390 / #385 功能 PR | 负责人 | 与权限引擎无关 |

## 3. 接手须知（P4 交接要点）

- P4 PR #415（分支 `feat/p4-rootsu-backend`，未合并）：全部验收材料就绪；本地复跑命令 = 37 步 `bash tools/local_gate.sh --jvm`（JDK 17 / Gradle 9.3.1；`local.properties` 指向沙箱 SDK，CI 无此依赖）。
- P4 后运行时语义：ROOT_SU 已注册但**无档案**（P5 前）→ 引擎资格门对身份验证如实拒入（UNKNOWN_DEVICE / NO_PROFILE——诚实态非缺陷）；UI「验证 Root 身份」按钮可用性只反映 su 探测，点击后将被资格门如实拒绝并附人话。
- 操作白名单扩表纪律：后续业务操作须逐个评审进 `RootOperation`（类型面零任意命令）；`RootShellGateway` 永不注册 `ServiceRegistry.shellGateway`（内部通道红线）。
- 双撤销口径：`SESSION_REVOKED`（内部会话）× `SUPERUSER_GRANT_REVOKED`（管理器侧外部事实）分账——UI 文案不得把关闭内部会话说成「已撤销 Root 授权」。
- 修订链：N-RTB-001 0.5（P4 实施定稿 + 纯 JVM 边界修订——探测内核落 `:core:privilege` rootsu 包而非 core:shell）、N-DCP-001 0.5、N-DPR-001 0.4——后续批次引用注意版本。
- 三口径持续有效：全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功；发现 su ≠ 后端可调用 ≠ 授权获批 ≠ 取得身份 ≠ 操作成功（五面分离）。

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
| 0.9 | 2026-12-29 | 第二授权书批：P6 最终独立审查 PASS（复审发现 D-R1 修正 + PR #417 终态 CI 4/4）；P7 拆分批完成（UI 三件，PR #418 开启未合并；publish_release.py / AbyssRoot 延后理由在册）；候选表更新。 |
