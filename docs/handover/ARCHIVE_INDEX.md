# ARCHIVE_INDEX · 工程过程文件总索引

> 定位：**全项目过程文件的唯一总索引**（主仓统一索引；各子仓详细材料在各自 `docs/handover/REPO_HANDOVER.md`）。
> 维护规则：任何新归档文件必须同步登记本索引（AGENT_RULES §3.1）；索引行含路径 / 类别 / 状态 / 关联。
> 建立：2026-12-29（工程档案批次）

## 1. 目录树与用途

```text
docs/
├── project/            项目级核心文档（总览 / 路线图 / 架构索引 / 决策日志）
├── decisions/          决策文件：approved/（已批准）· pending/（待批）· superseded/（被替代）
├── specifications/     规格体系说明（规格正文权威在 docs/abyss-specs/，不在此复制）
├── implementation/     实施准备蓝图（P2-A/U1-U7/；后续阶段按需扩展）
├── reviews/            审查记录：PR/ · specification/ · security/ · quality/
├── qa/                 测试计划 / 测试报告 / 兼容性报告
├── releases/           发布历史索引与检查单（逐版说明在 docs/release-notes/）
├── handover/           交接体系（本目录）+ sessions/（会话交接记录，随用随建）
└── archive/historical/ 历史过程件存档（只增不删）
```

## 2. 主索引（本批次入库文件）

### 2.1 project/

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`PROJECT_OVERVIEW.md`](../project/PROJECT_OVERVIEW.md) | 项目核心 | ACTIVE | AGENTS.md / docs/ARCHITECTURE.md |
| [`PROJECT_ROADMAP.md`](../project/PROJECT_ROADMAP.md) | 项目核心 | ACTIVE | ADR-023 §6 / N-RTB-001 §6 |
| [`ARCHITECTURE.md`](../project/ARCHITECTURE.md) | 项目核心（决策索引 + 规划架构） | ACTIVE | docs/ARCHITECTURE.md（已实现权威） |
| [`DECISION_LOG.md`](../project/DECISION_LOG.md) | 决策日志 | ACTIVE（DL-001～007） | 各 PR / 签批表恢复候选版 |

### 2.2 decisions/

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`approved/P2-A签批表_代行裁决记录.md`](../decisions/approved/P2-A签批表_代行裁决记录.md) | 决策（代行裁决正式记录：10 项结论 / 理由 / 放弃方案 / 风险） | APPROVED | DL-007 / DL-010 / DL-011 |

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`pending/P2-A签批包/`](../decisions/approved/P2-A签批包/README.md)（9 文件：完整恢复候选版 / 关联矩阵 / 六处重构专项审查 / 命名空间最终方案 / 准入核验报告 / U1～U7 确认版 / 最终签署与授权页 / 编码启动前检查清单 / README） | 决策（签批包） | **APPROVED（DL-010 代行裁决 · 2026-12-29）** | PR #403（已合并）/ DL-004 / DL-009 / DL-010 |
| ↳ [`完整恢复候选版`](../decisions/approved/P2-A签批包/P2-A最终负责人逐项签批表_完整恢复候选版.md) | 签批表（39 栏位） | PENDING_APPROVAL |
| ↳ [`16项主裁决与G-1至G-11关联矩阵`](../decisions/approved/P2-A签批包/P2-A16项主裁决与G-1至G-11关联矩阵.md) | 关联矩阵 | 参考 |
| ↳ [`六处历史规格重构专项审查`](../decisions/approved/P2-A签批包/P2-A六处历史规格重构专项审查.md) | 专项审查（C1 三选一） | PENDING_APPROVAL |
| ↳ [`编号命名空间冲突最终处理方案`](../decisions/approved/P2-A签批包/P2-A编号命名空间冲突最终处理方案.md) | 方案 | PENDING_APPROVAL |
| ↳ [`编码准入核验报告`](../decisions/approved/P2-A签批包/P2-A编码准入核验报告.md) | 准入核验（PASS 8 / PENDING 7） | 参考 |
| ↳ [`U1～U7负责人确认版`](../decisions/approved/P2-A签批包/P2-A-U1～U7负责人确认版.md) | 蓝图确认 | PENDING_APPROVAL |
| ↳ [`负责人最终签署与授权页`](../decisions/approved/P2-A签批包/P2-A负责人最终签署与授权页.md) | 签署与授权 | PENDING_APPROVAL |
| ↳ [`编码启动前最终检查清单`](../decisions/approved/P2-A签批包/P2-A编码启动前最终检查清单.md) | 清单 | 参考 |
| [`pending/P2-A最终负责人签批表_恢复候选版.md`](../decisions/pending/P2-A最终负责人签批表_恢复候选版.md) | 决策（恢复候选 v0.1） | 历史版本（被签批包替代，保留） | —— |
| [`approved/README.md`](../decisions/approved/README.md) · [`superseded/README.md`](../decisions/superseded/README.md) · [`README.md`](../decisions/README.md) | 目录规则 | ACTIVE | AGENT_RULES §3.2/§3.3 |

### 2.3 implementation/P2-A/U1-U7/（重建蓝图）

| 文件 | 状态 | 关联规格 |
|---|---|---|
| [`README.md`](../implementation/P2-A/U1-U7/README.md)（总索引 + 重建声明） | 待负责人确认 | 全套 |
| [`U1-设备身份与DeviceProfile模型.md`](../implementation/P2-A/U1-U7/U1-设备身份与DeviceProfile模型.md) | 同上 | N-DPR-001 §3/§4 |
| [`U2-设备兼容档案与数据来源模型.md`](../implementation/P2-A/U1-U7/U2-设备兼容档案与数据来源模型.md) | 同上 | DC-027 §2/§3 + N-DCP-001 §4.1/§5 |
| [`U3-兼容性裁决模型.md`](../implementation/P2-A/U1-U7/U3-兼容性裁决模型.md) | 同上 | N-DCP-001 FR-003/004/010 + §3.6 |
| [`U4-状态与证据模型.md`](../implementation/P2-A/U1-U7/U4-状态与证据模型.md) | 同上 | N-DCP-001 §3/§3.5/§3.6/§5 |
| [`U5-规则解析与校验边界.md`](../implementation/P2-A/U1-U7/U5-规则解析与校验边界.md) | 同上 | N-DPR-001 FR-003~007 + DC-027 §4 |
| [`U6-QA测试覆盖.md`](../implementation/P2-A/U1-U7/U6-QA测试覆盖.md) | 同上 | QA-015 B 组 + C-1 组 |
| [`U7-模块集成与实施准备.md`](../implementation/P2-A/U1-U7/U7-模块集成与实施准备.md) | 同上（含编码准入链） | N-DPR-001 FR-009/011 + 门禁体系 |
| [`../implementation/P2-A/P2-A编码启动准备.md`](../implementation/P2-A/P2-A编码启动准备.md) | 编码准备（只读调查） | 待负责人确认（B-7 工具链事实源） | 模块模板 / 测试基座 / 门禁登记面 / 实施顺序 |

### 2.4 reviews/

| 文件 | 类别 | 状态 |
|---|---|---|
| [`PR/2026-12-29_PR403_合并核验.md`](../reviews/PR/2026-12-29_PR403_合并核验.md) | PR 审查 | 完结（随 PR #403 待批） |
| [`specification/P2-A六处历史重构项核验.md`](../reviews/specification/P2-A六处历史重构项核验.md) | 规格审查 | 历史版本（被签批包专项审查替代，保留） |
| [`specification/P2-A编号命名空间冲突审查.md`](../reviews/specification/P2-A编号命名空间冲突审查.md) | 规格审查 | 历史版本（被签批包最终方案替代，保留） |
| `PR/README.md` · `security/README.md` · `quality/README.md` | 目录规则 | ACTIVE |

### 2.5 handover/

| 文件 | 状态 |
|---|---|
| [`CURRENT_STATE.md`](CURRENT_STATE.md) / [`NEXT_STEPS.md`](NEXT_STEPS.md) | ACTIVE（每批次更新） |
| [`AGENT_RULES.md`](AGENT_RULES.md) / [`SESSION_HANDOVER_TEMPLATE.md`](SESSION_HANDOVER_TEMPLATE.md) / [`RECOVERY_GUIDE.md`](RECOVERY_GUIDE.md) | ACTIVE |
| [`ARCHIVE_COMPLETION_REPORT.md`](ARCHIVE_COMPLETION_REPORT.md) | 本批次完结报告 |
| [`sessions/2026-12-29_工程档案批次.md`](sessions/2026-12-29_工程档案批次.md) · [`sessions/2026-12-29_自主收尾与签批包批次.md`](sessions/2026-12-29_自主收尾与签批包批次.md) · [`sessions/2026-12-29_全自主签批与编码批次.md`](sessions/2026-12-29_全自主签批与编码批次.md) | 会话交接记录（AGENT_RULES §3.4） | 存档 | · [`sessions/2026-12-31_P8收尾与P9交付.md`](sessions/2026-12-31_P8收尾与P9交付.md)

### 2.6 qa/ · releases/ · specifications/ · archive/

| 文件 | 状态 |
|---|---|
| `qa/test-plans/README.md`（指针：权威 = QA-015 等 abyss-specs）· `test-reports/README.md`（空，待 P2-A 批次）· `compatibility/README.md`（空，待 P5/P6） | ACTIVE |
| [`releases/release-history.md`](../releases/release-history.md) · `releases/release-checklists/README.md` | ACTIVE |
| `specifications/README.md`（指针：权威 = docs/abyss-specs/） | ACTIVE |
| [`archive/historical/2026-12-29_会话过程件_接手基线核验.md`](../archive/historical/2026-12-29_会话过程件_接手基线核验.md) · [`archive/historical/2026-12-29_会话过程件_负责人决策材料包.md`](../archive/historical/2026-12-29_会话过程件_负责人决策材料包.md) · `archive/historical/README.md` | 存档（只增不删） |

### 2.7 P3～P9 批次补登（2026-12-29～31；本索引此前只登记到 P2-A）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`project/P8-P15研发路线图.md`](../project/P8-P15研发路线图.md) | 项目路线（七阶段 + 跨阶段检查） | ACTIVE | DL-018 |
| [`reviews/PR/2026-12-31_P8阶段正式收尾报告.md`](../reviews/PR/2026-12-31_P8阶段正式收尾报告.md) | 阶段收尾报告 | 终态 | PR #420～#425；DL-016 / DL-017 / DL-018 |
| [`reviews/PR/2026-12-31_P8-F完整研发与验收报告.md`](../reviews/PR/2026-12-31_P8-F完整研发与验收报告.md) | 研发与验收报告 | 终态 | PR #424 / #425 |
| [`reviews/quality/2026-12-31_P9代码基线审计报告.md`](../reviews/quality/2026-12-31_P9代码基线审计报告.md) | 代码基线审计 | ACTIVE | DL-018 第三项 |
| [`implementation/P9/P9技术方案与实施规格.md`](../implementation/P9/P9技术方案与实施规格.md) | 技术方案 / 实施规格 | 终态（0.3，实施状态指针） | N-DPR-001 0.5 / 0.6 |
| [`implementation/P9/P9实施记录.md`](../implementation/P9/P9实施记录.md) | 实施记录（P9-1～P9-4，独立审查处置，CI 往返） | 终态 | PR #427 / #428 / #429 |
| [`implementation/P9/P9设备识别矩阵.md`](../implementation/P9/P9设备识别矩阵.md) | 识别矩阵（14 行：11 合成夹具 + 1 模拟器通过 + 2 真机 UNTESTED） | ACTIVE（真机回填时更新） | N-DPR-001 FR-016 |
| [`qa/test-reports/2026-12-31_P9_设备识别体系测试报告.md`](../qa/test-reports/2026-12-31_P9_设备识别体系测试报告.md) | 测试报告 | 终态 | PR #427 / #428 / #429 |
| [`reviews/security/2026-12-31_P9安全审查报告.md`](../reviews/security/2026-12-31_P9安全审查报告.md) | 安全审查（十六项红线） | 终态 | DL-018 |
| `implementation/P3 … P8/`（各批技术方案与实施记录）· `qa/test-reports/2026-12-29_P3*…2026-12-31_P8-*`（索引见 [`qa/test-reports/README.md`](../qa/test-reports/README.md)）· `reviews/security/2026-12-29_P2-B…P7安全审查报告.md` | 实施记录 / 测试报告 / 安全审查 | 终态 | DL-012～DL-017 |
| [`project/DECISION_LOG.md`](../project/DECISION_LOG.md)（DL-001～DL-019） | 决策日志 | ACTIVE | 各 PR |

### 2.8 P10 批次补登（2026-12-31；DL-019 设备档案体系）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`reviews/quality/2026-12-31_P10代码基线审计报告.md`](../reviews/quality/2026-12-31_P10代码基线审计报告.md) | 代码基线审计 | 终态 | DL-019 |
| [`implementation/P10/P10技术方案与实施规格.md`](../implementation/P10/P10技术方案与实施规格.md) | 技术方案 / 实施规格（0.2） | 终态 | DL-019 / DC-028 |
| [`implementation/P10/P10设备档案模型说明.md`](../implementation/P10/P10设备档案模型说明.md) | 模型说明 | 终态 | DC-028 |
| [`implementation/P10/P10-Repository与存储设计.md`](../implementation/P10/P10-Repository与存储设计.md) | 仓库 / 存储设计 | 终态 | DC-028 |
| [`implementation/P10/P10实施记录.md`](../implementation/P10/P10实施记录.md) | 实施记录（P10-0～E，两轮独立审查处置） | 终态 | DL-019 |
| [`implementation/P10/P10档案覆盖与证据矩阵.md`](../implementation/P10/P10档案覆盖与证据矩阵.md) | 覆盖 / 证据矩阵（JVM / 模拟器 / 真机 UNTESTED） | 终态 | DC-028 |
| [`qa/test-reports/2026-12-31_P10_设备档案体系测试报告.md`](../qa/test-reports/2026-12-31_P10_设备档案体系测试报告.md) | 测试报告 | 终态 | DL-019 |
| [`reviews/security/2026-12-31_P10安全审查报告.md`](../reviews/security/2026-12-31_P10安全审查报告.md) | 安全审查（红线逐项 + 审查处置） | 终态 | DL-019 |
| [`reviews/PR/2026-12-31_P10完整研发与验收报告.md`](../reviews/PR/2026-12-31_P10完整研发与验收报告.md) | 正式验收报告 | 终态 | DL-019 |
| [`abyss-specs/07-数据契约/DC-028-abyss-device-archive-v1.md`](../abyss-specs/07-数据契约/DC-028-abyss-device-archive-v1.md) · [`abyss-specs/07-数据契约/DC-027-abyss-compat-v1.md`](../abyss-specs/07-数据契约/DC-027-abyss-compat-v1.md)（0.5 §8.1） | 契约 | 已实施 | DC-028 / DC-027 |

### 2.9 UI 批次补登（2027-01-01；深渊图标集与组件层动效，PR #496）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/UI/2027-01-01_深渊图标集与组件层动效_实施记录.md`](../implementation/UI/2027-01-01_深渊图标集与组件层动效_实施记录.md) | 实施记录（图标集几何 / 生成管线 / 动效规则 / CI 往返 / 真机验收清单） | 待真机验收 | PR #496（2027-01-01 已合并）；ARC-006 / N-UI-002 / N-ANIM-002 / ARC-012 |
| [`sessions/2027-01-01_深渊图标集与组件层动效.md`](sessions/2027-01-01_深渊图标集与组件层动效.md) | 会话交接记录（AGENT_RULES §3.4） | 存档 | PR #496 |

### 2.10 FEAT-048 批次补登（2027-01-01；anurjs 模块仓库在线接入，PR #500 / #507 / #509 / #510）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/FEAT-048/2027-01-01_anurjs模块仓库_实施记录.md`](../implementation/FEAT-048/2027-01-01_anurjs模块仓库_实施记录.md) | 实施记录（模块仓库设计 / 签名机制 / 信任边界 / 宿主接入 / 验证） | 已合并；页签待真机验收 | PR #509；FEAT-048 / DC-022 §9 / SEC-012；子仓 abyss-tool/Abyss-Modules |
| [`sessions/2027-01-01_anurjs模块仓库与main编译修复.md`](sessions/2027-01-01_anurjs模块仓库与main编译修复.md) | 会话交接记录（AGENT_RULES §3.4） | 存档 | PR #500 / #507 / #509 / #510 |

### 2.10a FEAT-048 批次补登（2027-01-02；模块仓库页签完善 + 随包自选官方模块，PR #519）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/FEAT-048/2027-01-02_模块仓库页签完善与随包自选模块_实施记录.md`](../implementation/FEAT-048/2027-01-02_模块仓库页签完善与随包自选模块_实施记录.md) | 实施记录（商店页签 / 包↔条目校验 / 免网络安装 / 四个新模块 / 模块仓库登记 / 验证） | 已合并；真机待验收 | PR #519；FEAT-048 §7–§9 / DC-022 §9 / QA-010；DL-030 |
| [`sessions/2027-01-02_anurjs模块仓库页签完善与随包自选模块.md`](sessions/2027-01-02_anurjs模块仓库页签完善与随包自选模块.md) | 会话交接记录（AGENT_RULES §3.4） | 存档 | PR #519 |

### 2.10b FEAT-048 批次补登（2027-01-02；anurjs 生态落地 + 第二批官方模块，PR #528）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/FEAT-048/2027-01-02_anurjs生态落地与第二批官方模块_实施记录.md`](../implementation/FEAT-048/2027-01-02_anurjs生态落地与第二批官方模块_实施记录.md) | 实施记录（纯 GitHub 生态架构 / 作者侧基础设施 / 投稿机器人两种模式 / 第二批四个模块 / 一次红着合并的失误与修正 / 组织主页 / 验证 / 红线） | 已合并；真机待验收 | PR #528 / #531；FEAT-048 §9 / QA-010 §3；DL-031；子仓 abyss-tool/Abyss-Modules PR #2–#9、abyss-tool/Abyss-Plugins PR #14 |
| [`sessions/2027-01-02_anurjs生态落地与第二批官方模块.md`](sessions/2027-01-02_anurjs生态落地与第二批官方模块.md) | 会话交接记录（AGENT_RULES §3.4） | 存档 | PR #528 |

### 2.10c FEAT-048 批次补登（2027-01-02；生态产品化：机器人直开 PR / 第三批官方模块 / 开发者入口，PR #534 / #535）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/FEAT-048/2027-01-02_anurjs生态产品化_第三批模块与开发者入口_实施记录.md`](../implementation/FEAT-048/2027-01-02_anurjs生态产品化_第三批模块与开发者入口_实施记录.md) | 实施记录（机器人直开 PR 验证 / 六个新模块 / 语言预算 D-4 / 开发者入口 / 仓库配套 / 红线） | 已合并；真机待验收 | PR #534 / #535；FEAT-048 §9 / QA-010 §3 / N-LANG-001 §9；DL-032；子仓 abyss-tool/Abyss-Modules PR #12–#14 / #20 |
| [`sessions/2027-01-02_anurjs生态产品化与第三批模块.md`](sessions/2027-01-02_anurjs生态产品化与第三批模块.md) | 会话交接记录（AGENT_RULES §3.4） | 存档 | PR #534 / #535 |

### 2.11 UI 批次补登（2027-01-01；液态玻璃导航栏实验版 LG-NAV-001，PR #501）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/UI/2027-01-01_液态玻璃导航栏实验版_设计方案.md`](../implementation/UI/2027-01-01_液态玻璃导航栏实验版_设计方案.md) | 设计方案（问题 / 原则 / 材质与令牌 / 三层结构 / 交互动效 / 渲染档 / 设置开关 / 有意不变 / 未决；非 abyss-specs 规格，令牌事实源在代码 `LiquidGlassTokens`） | 实验版（CI 5/5 绿 · PR 2027-01-01 已由负责人账号合并 · 真机未验收） | PR #501（merge `7548eea3`）；ARC-006 / N-ANIM-002 / N-ANIM-003 / DC-026 / ADR-022 / N-APR-001 / CORE-006 |
| [`implementation/UI/2027-01-01_液态玻璃导航栏实验版_实施记录.md`](../implementation/UI/2027-01-01_液态玻璃导航栏实验版_实施记录.md) | 实施记录（变更清单 / 门禁裁决 / 测试 / CI 证据（已回填）/ 真机验收清单 / 局限 / 代行决定） | 实验版（PR 2027-01-01 已由负责人账号合并，merge `7548eea3` · 真机未验收） | PR #501；LG-NAV-001 |
| [`sessions/2027-01-01_液态玻璃导航栏实验版.md`](sessions/2027-01-01_液态玻璃导航栏实验版.md) | 会话交接记录（AGENT_RULES §3.4 + 沙箱恢复提示） | 存档 | PR #501 |

### 2.12 UI 批次补登（2027-01-02；透传态显示与功能页一致性，LG-WP-001 / LG-UI-002，PR #520）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/UI/2027-01-02_透传态显示与功能页一致性_实施记录.md`](../implementation/UI/2027-01-02_透传态显示与功能页一致性_实施记录.md) | 实施记录（排查结论 P1–P3 + 功能页审计摘要 / 方案 / 变更清单 / 门禁裁决与测试 / CI 证据（已回填）/ 真机验收清单 / 局限 / 代行决定） | **已合并**（PR #520 于 2027-01-02T07:17Z 由负责人合并，merge `56ff4769` · 真机未验收） | PR #520；N-WP-008 / CORE-006 / ARC-006 / N-UI-002 |
| [`sessions/2027-01-02_透传态显示与功能页一致性.md`](sessions/2027-01-02_透传态显示与功能页一致性.md) | 会话交接记录（AGENT_RULES §3.4 + 沙箱恢复提示：Git Data API 重放后核对 PR 计数；图标生成器不在仓库） | 存档（正文撰写时 PR #520 未合并；已随 2027-01-02 合并，以本行为准） | PR #520；LG-WP-001 / LG-UI-002 |

### 2.13 UI 批次补登（2027-01-02；液态玻璃导航栏光学重设计 + 初始主题强调色，LG-NAV-002 / LG-ACC-001，PR #527）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/UI/2027-01-02_液态玻璃导航栏光学重设计与初始主题强调色_实施记录.md`](../implementation/UI/2027-01-02_液态玻璃导航栏光学重设计与初始主题强调色_实施记录.md) | 实施记录（负责人反馈逐条根因 / 资料学习结论 / 光学算法与数值表 / 双质点液滴动效 / 图标透镜 / 外观档与设置分离 / OKLCH 强调色 / 变更清单 / 门禁裁决与测试 / CI 证据 / 真机验收清单 / 局限 / 代行决定） | **已合并**（PR #527 squash 合并 `2dcfa855` → v0.12.264；DL-033；真机未验收） | PR #527；LG-NAV-001 / DC-026 / N-ANIM-002 / CORE-006 / N-APR-001 |
| [`sessions/2027-01-02_液态玻璃导航栏光学重设计.md`](sessions/2027-01-02_液态玻璃导航栏光学重设计.md) | 会话交接记录（AGENT_RULES §3.4 + 沙箱恢复提示：本地门禁不报编译错，首轮 CI 红灯照实记） | 存档 | PR #527；LG-NAV-002 / LG-ACC-001 |
| [`reviews/PR/2027-01-02_PR527独立审查.md`](../reviews/PR/2027-01-02_PR527独立审查.md) | 独立只读审查记录（范围 / 独立复算 / 2 MAJOR + 4 MINOR + 2 NOTE 发现与处置 / 合并前九项核实） | 终态（修正已入 PR #527） | PR #527；DL-033 |
### 2.13a UI 批次补登（2027-01-02；液态玻璃导航栏更多设置与新特性，LG-NAV-003，PR #542）

| 文件 | 类别 | 状态 | 关联 |
|---|---|---|---|
| [`implementation/UI/2027-01-02_液态玻璃导航栏更多设置与新特性_实施记录.md`](../implementation/UI/2027-01-02_液态玻璃导航栏更多设置与新特性_实施记录.md) | 实施记录（指令拆解 / 方案与映射表 / 设置页 / 测试 / CI 证据 / 真机验收清单 / 局限 / 代行决定） | PR 开启未合并（**第二轮 CI 全绿 run `53305150967`**；真机未验收；未获合并授权） | PR #542；DL-034 ①；LG-NAV-002 / N-ANIM-002 / N-ENG-012 / N-APR-001 |
| [`sessions/2027-01-02_液态玻璃导航栏更多设置与新特性.md`](sessions/2027-01-02_液态玻璃导航栏更多设置与新特性.md) | 会话交接记录（AGENT_RULES §3.4 + 沙箱恢复提示） | 存档 | PR #542（#527 已合并 / #540 同批未合并） |


## 3. 存量过程文档编目（本批次前已在库，纳入索引）

| 文件 | 类别 | 说明 |
|---|---|---|
| `docs/归墟引擎_实施进度.md` | 实施进度（归墟引擎单一事实源） | 基线 v0.12.100 时期，随批次更新 |
| `docs/深渊工具_代码审查方案.md` | 审查方案 | 2026-12-28 落档（N-ENG-012 前身）；持久化落地物 = tools/ 五门禁 |
| `docs/深渊工具_全仓自检方案.md` | 自检方案 v4 | 基线 v0.12.136；编排工具 tools/verify_selfcheck.sh |
| `docs/深渊工具_L6真机验收清单.md` | 验收清单 | 40 工具逐页生效态断言；待真机执行 |
| `docs/EXTERNAL-CONTRIBUTION-RETRO.md` | 外部贡献复盘 | #55 事故复盘 |
| `docs/ANDROID_COMPAT.md` / `docs/PLUGIN_SDK.md` / `docs/UPDATE_CHANNEL.md` / `docs/SECURITY.md` / `docs/LINUX_RUNTIME_HOST.md` / `docs/DESIGN.md` | 专题文档 | 各自主题权威 |
| `docs/release-notes/`（322 份） | 逐版发布说明 | 发布历史权威 |
| `docs/abyss-specs/`（422 份） | 规格正文 | spec_lint 登记，唯一权威 |

## 4. 子仓索引

> 下列子仓交接档案已随各自 PR 合并进入该仓 main（2026-12-29）。

| 仓库 | 入口 | 状态 |
|---|---|---|
| `abyss-tool/Abyss-Tools-Release` | 其 `docs/handover/REPO_HANDOVER.md`（[PR #5](https://github.com/abyss-tool/Abyss-Tools-Release/pull/5)） | 已合并（`5de4986d`） |
| `abyss-tool/Abyss-Plugins` | 同上（[PR #13](https://github.com/abyss-tool/Abyss-Plugins/pull/13)） | 已合并（2026-12-29） |
| `abyss-tool/abyss-plugin-linux` | 同上（[PR #18](https://github.com/abyss-tool/abyss-plugin-linux/pull/18)） | 已合并（2026-12-29） |
| `abyss-tool/abyss-plugin-app-builder` | 同上（[PR #15](https://github.com/abyss-tool/abyss-plugin-app-builder/pull/15)） | 已合并（2026-12-29） |
| `abyss-tool/abyss-plugin-virus-guard` | 同上（[PR #12](https://github.com/abyss-tool/abyss-plugin-virus-guard/pull/12)） | 已合并（2026-12-29） |

## 5. 状态图例

ACTIVE（在维护）｜PENDING_APPROVAL（待负责人）｜待确认（蓝图类，待负责人）｜存档（历史过程件，只增不删）｜空（目录就绪待内容）。

## 6. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版：目录树 + 本批次 35 文件 + 存量过程文档编目 + 子仓索引。 |
| 0.2 | 2026-12-29 | 子仓表回填 PR 链接（Release #5 / Plugins #13 / linux #18 / app-builder #15 / virus-guard #12；主仓 #404）。 |
| 0.3 | 2026-12-29 | 独立审查修正：补 sessions 索引行；归墟错字；子仓档案生效条件说明。 |
| 0.6 | 2026-12-29 | P2-A 完成批次：测试报告入索引；实施记录 / ROADMAP / 状态同步。 |
| 0.7 | 2026-12-31 | P8 收尾批（DL-018）：新增 §2.7 P3～P9 批次补登（路线图 / P8 收尾报告 / P8-F 报告 / P9 审计 / P9 设计 / 决策日志）。 |
| 0.8 | 2026-12-31 | P9 完成态：§2.7 补登 P9 实施记录 / 识别矩阵 / 测试报告 / 安全审查；设计文档状态改终态；会话交接补 `2026-12-31_P8收尾与P9交付`。 |
| 0.9 | 2026-12-31 | P10 完成态（DL-019 执行完毕）：新增 §2.8 P10 批次补登（审计 / 设计 / 模型 / 存储 / 实施记录 / 证据矩阵 / 测试报告 / 安全审查 / 验收报告 / 契约）。 |
| 0.10 | 2027-01-01 | UI 批次补登（PR #496）：新增 §2.9（深渊图标集与组件层动效实施记录 / 会话交接）。
| 0.11 | 2027-01-01 | UI 批次补登（PR #501，LG-NAV-001）：新增 §2.11（液态玻璃导航栏实验版设计方案 / 实施记录 / 会话交接）；§2.9 关联列标注 PR #496 已于 2027-01-01 合并。 |
| 0.12 | 2027-01-01 | PR #501 CI 证据回填：§2.11 三行状态更新为 CI 五作业全绿（run 53162811247）。 |
| 0.13 | 2027-01-02 | UI 批次补登（PR #520，LG-WP-001 / LG-UI-002）：新增 §2.12（透传态显示与功能页一致性实施记录 / 会话交接；CI 5/5 绿、未合并）；§2.11 两行状态标注 PR #501 已于 2027-01-01 由负责人账号合并（merge `7548eea3`）——该批文档正文仍写「未合并」，以本行为准。 |
| 0.14 | 2027-01-02 | PR #520 CI 证据回填：§2.12 状态更新为五作业全绿（run 53180800422）。 |
| 0.15 | 2027-01-02 | UI 批次补登（PR #527，LG-NAV-002 / LG-ACC-001）：新增 §2.13（液态玻璃导航栏光学重设计与初始主题强调色实施记录 / 会话交接）；§2.12 两行状态标注 PR #520 已于 2027-01-02 由负责人合并（merge `56ff4769`）——该批文档正文仍写「未合并」，以本行为准。 |
| 0.16 | 2027-01-02 | PR #527 续：§2.13 补独立只读审查记录行；实施记录状态改为「基线 `12b148786f` · 第九轮 CI 全绿 · 独立审查修正后重放 · 合并授权 DL-033」。 |
| 0.17 | 2027-01-02 | UI 批次补登（PR #542，LG-NAV-003）：新增 §2.13a（液态玻璃导航栏更多设置与新特性实施记录 / 会话交接）；§2.13 实施记录状态标注 PR #527 已合并（squash `2dcfa855` → v0.12.264，DL-033）。 |
| 0.18 | 2027-01-02 | PR #542 CI 证据回填：§2.13a 状态更新为第二轮全绿（run `53305150967`，基线 `4d28a363b8`）。 |
| 0.5 | 2026-12-29 | 签批包移入 approved（DL-010 代行裁决）；新增代行裁决记录行。 |
| 0.4 | 2026-12-29 | 签批包 9 文件 + 编码启动准备 + 新会话记录入索引；旧版三文档标历史版本；子仓状态改为已合并。 |
