# RECOVERY_GUIDE · 新账号 / 新 Agent / 新会话恢复指南

> 目的：即使当前账号与会话全部消失，一个全新的 Agent 只凭 GitHub 访问即可恢复完整项目上下文并安全继续工作。
> 前提：主仓 `abyss-tool/Abyss-Tools` 为公开仓——**只读恢复不需要任何凭据**。

## 1. 恢复步骤（按序）

1. **读 [`docs/handover/AGENT_RULES.md`](AGENT_RULES.md)** —— 授权边界 + 归档义务（硬红线先入脑）；
2. **读 [`docs/handover/CURRENT_STATE.md`](CURRENT_STATE.md)** —— 仓库基线 / 开放 PR / 进度 / 未解决问题 / 授权状态；
3. **读 [`docs/handover/NEXT_STEPS.md`](NEXT_STEPS.md)** —— 当前关键路径与决策点；
4. **读 [`docs/handover/ARCHIVE_INDEX.md`](ARCHIVE_INDEX.md)** —— 全部过程文件总索引（按需跳转）；
5. 按当前任务读对应材料：
   - P2-A 相关 → `docs/decisions/pending/`（签批表恢复候选版）+ `docs/implementation/P2-A/U1-U7/` + `docs/reviews/specification/`；
   - 规格正文 → `docs/abyss-specs/`（`SPEC-INDEX.md` 登记，422 份）；
   - 已实现架构 → `docs/ARCHITECTURE.md` + 根 `AGENTS.md`；
   - 历史过程件 → `docs/archive/historical/`。

## 2. 必须实测复核（不信任任何历史结论）

```bash
git clone https://github.com/abyss-tool/Abyss-Tools.git && cd Abyss-Tools
# main SHA、开放 PR、PR #403 状态、:core:device 是否存在
grep -n 'core:device' settings.gradle.kts   # 无输出 = 编码未开始
ls docs/decisions/pending/                   # 签批表是否已签署移走
```

GitHub 状态用公开 API（无需令牌）：`https://api.github.com/repos/abyss-tool/Abyss-Tools/pulls?state=open`。

**限流回退**：未认证 API 按出口 IP 限流（60 次/小时；共享出口 IP 可能已耗尽，返回 403 `API rate limit exceeded`）。此时改用：`git clone` / `git fetch` 读取分支与提交；或网页端 `https://github.com/abyss-tool/Abyss-Tools/pulls` 查看 PR 与 CI。不要为了绕过限流而索要凭据——只读恢复不需要凭据。

## 3. 授权判定规则（不得凭聊天记录推断）

- `CURRENT_STATE.md` §授权状态 + `docs/project/DECISION_LOG.md` 是授权状态的仓库内事实源；
- 任何「负责人已批准 / 已签署 / 已授权」的说法，必须能追到：GitHub 合并记录、负责人账号的 GitHub 操作、或仓库内带签署的文件——否则一律视为**未批准**；
- 聊天记录中的历史授权不自动延续到新会话（每阶段授权独立明示）。

## 4. 各仓库恢复入口

| 仓库 | 恢复入口 |
|---|---|
| `abyss-tool/Abyss-Tools` | 本指南 + `docs/handover/`（权威） |
| `abyss-tool/Abyss-Tools-Release` | 其 `docs/handover/REPO_HANDOVER.md`（随该仓归档 PR 合并进入 main；合并前见该仓 PR 分支） |
| `abyss-tool/Abyss-Plugins` | 同上 |
| `abyss-tool/abyss-plugin-{linux,app-builder,virus-guard}` | 同上 |

## 5. 常见任务入口

- **继续 P2-A**：确认准入链四环（NEXT_STEPS 决策点 A～D）→ 全满足按 U1～U7 蓝图实施；
- **归档新成果**：AGENT_RULES §3；
- **子仓插件改动**：AGENTS.md「仓库矩阵」（先插件仓后插件中心）；
- **门禁复现**：`python3 tools/spec_lint.py` + `bash tools/local_gate.sh --jvm`（合并判决仍以 Actions 为准）。

## 6. 遗失材料现状（2026-12-29 定格）

签批表原件 / 原始 U1～U7 蓝图 / 旧准入报告**从未进入 GitHub、已不可恢复**；恢复候选版与重建版已入库（`docs/decisions/pending/`、`docs/implementation/P2-A/U1-U7/`）。若负责人本地仍存原件，覆盖入库时须保留重建版至 `docs/archive/historical/` 并注明替代关系。

## 7. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版。 |
| 0.2 | 2026-12-29 | 独立审查补充：API 限流回退方案；子仓档案生效条件。 |
