# DECISION_LOG · 项目决策日志

> 维护规则（AGENT_RULES §决策状态管理）：每条决策必须标注状态（DRAFT / UNDER_REVIEW / PENDING_APPROVAL / APPROVED / REJECTED / SUPERSEDED）；**只有存在可靠批准证据时才能标 APPROVED**——批准证据 = GitHub 合并记录 / 负责人账号的 GitHub 操作 / 负责人在对话中的明确文字（后者须记录时间与载体）。新决策追加行，不改写历史行；被替代的决策标 SUPERSEDED 并链接后继。

## 1. 决策索引

| 编号 | 日期 | 决策 | 来源 | 批准证据 | 状态 | 关联 |
|---|---|---|---|---|---|---|
| DL-001 | 2026-12-28 | 产品愿景批复：参考月虹、自主研发权限能力平台（设备识别 / 兼容性裁决 / 临时权限获取），红线四条（见 PROJECT_OVERVIEW §2） | 用户批复（经 ADR-023 §1 转录存证） | ADR-023 落库记录（PR #402 合并 `40c2458e`） | APPROVED | ADR-023；PROJECT_OVERVIEW §2 |
| DL-002 | 2026-12-28 | ADR-023 双轨道分离 + 四关准入 + 诚实能力纪律（Track A 既有 Root 接入 / Track B 研究只登记不集成） | 权限引擎 P1 规格批次 | PR #402 合并 `40c2458e`（2026-12-28T13:15Z；GitHub review APPROVED by lINQINYNG） | APPROVED | `docs/abyss-specs/10-架构决策记录/ADR-023-*.md` |
| DL-003 | 2026-12-28 | 权限引擎 P1 规格套件七份落库（N-DPR-001 / N-DCP-001 / N-RTB-001 / DC-027 / QA-015 / RM-007 + ARC-011 修订 0.3） | 同上 | PR #402 合并（含 P1.1 `8375273f` / P1.2 `2e8fb8c2` 审计修订） | APPROVED | 六份规格 v0.2 on main |
| DL-004 | 2026-12-29 | **P2-A 规格修订 16 项主裁决 + G-1～G-11 联动 + 12 条保护规则**（原《P2-A 最终负责人逐项签批表_正式批准版》） | 负责人签批（据 PR #403 正文引用） | ⚠️ **原件遗失、从未入库；签署区空白**——裁决语义 12+8+2 项已由恢复候选版重建（`docs/decisions/pending/`） | **PENDING_APPROVAL**（待负责人逐项重新确认 + 签署） | PR #403（落地文本，open）；恢复候选版；六处重构项核验；命名空间冲突审查 |
| DL-005 | 2026-12-28 | PR #403 独立复审五项缺陷修正（FR-010 作用域 / UNTESTED 路径 / CE-2 / C-006 / C-014）+ 三条低严重性观察顺手修正 | 上一 Agent 独立复审 | 修正 commits `f48e5f86` / `464d4f9a`（在 PR #403 内，**未合并**）；2026-12-29 接手 Agent 独立复核：五项修正在最终 diff 全部在位、与裁决无矛盾 | UNDER_REVIEW（随 PR #403 待负责人审查合并） | `docs/reviews/PR/2026-12-29_PR403_合并核验.md` |
| DL-006 | 2026-12-29 | 工程档案体系建立（本批次）：GitHub 为工程过程文件权威长期存储；归档目录 + 交接规则 + 材料恢复 + U1～U7 蓝图重建 | 用户任务书（2026-12-29，一体化自主执行） | 用户对话授权（明确授权项 2.1.1～2.1.14） | UNDER_REVIEW（归档 PR 待负责人审核） | `docs/handover/ARCHIVE_COMPLETION_REPORT.md`；分支 `docs/project-process-archive` |
| DL-007 | —— | **P2-A 编码授权** | —— | **不存在**（截至 2026-12-29：无负责人文字授权、无 GitHub 记录） | **未发生**（占位跟踪行，非决策；准入链见 NEXT_STEPS） | ROADMAP §2 P2-A 行 |

## 2. 决策状态定义

DRAFT（草稿）→ UNDER_REVIEW（审查中，PR 已开）→ PENDING_APPROVAL（待负责人批准/签署）→ APPROVED（有可靠批准证据）/ REJECTED（被拒）；SUPERSEDED（被后继决策替代，保留原文）。

## 3. 编号与引用纪律

- 决策日志编号 DL-xxx；引用 ADR 用全称「ADR-0xx」；引用 P2-A 签批表裁决用限定前缀「P2A-D-x / P2A-G-x」（命名空间冲突审查 §5 方案 A）。
- 每条 APPROVED 决策必须能追到不可抵赖的批准证据；Agent 自身判断不得作为批准证据。

## 4. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版：DL-001～DL-007（含状态与证据链）。 |
