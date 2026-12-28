# P2-A 编码启动前最终检查清单

> 用途：负责人在《最终签署与授权页》勾选编码授权后，Agent 开工前的最后一道自检。任何一项不满足即停，不得「先写着等批准」。
> 基线：main `6dd1f099` ｜ 编制：2026-12-29

## 1. 授权与裁决核实（全部为 ☐ 才可开工）

- ☐ 《最终签署与授权页》§D 已勾选并签名、注明日期（签名非空）
- ☐ §A 技术裁决 A-1～A-8 每项有且仅有一个勾选
- ☐ 《完整恢复候选版》§8 已签名；表 2B / 3B / 4B 无空白裁决栏（待补录栏位已按选项处置）
- ☐ 《U1～U7 负责人确认版》§3 已签名
- ☐ 上述文件已移入 `docs/decisions/approved/`，`DECISION_LOG` DL-007 已由「未发生」改为带证据的 APPROVED

## 2. 基线核实（GitHub 实测，不沿用文档）

- ☐ main SHA 已读取并记录；六份规格 0.3 与 `QA-015` 0.3 在 main
- ☐ `core/device` 不存在；`settings.gradle.kts` 无 `:core:device`
- ☐ 若 A-1 选 (ii)/(iii) 或任一裁决为「改写」：对应规格修订 PR 已合并（否则停）

## 3. 开工前环境核实

- ☐ `gradle/libs.versions.toml` 工具链读取（kotlin / serialization / junit 版本）；B-7 已确认事实源
- ☐ `:core:privilege/build.gradle.kts` 作为模板复核
- ☐ `nexus_invariant_gate.py` I-4 扫描面扩展点已定位（`PRIVILEGE_SRC` 常量）
- ☐ C-014 时机（B-1）已确定，U3/U6 范围据此调整

## 4. 实施步骤（按 `P2-A编码启动准备.md` §6）

- ☐ 步 1 模块骨架（含空测试）→ `./gradlew :core:device:test` 空跑通过
- ☐ 步 2 U1 + U5-a → B-001 / B-005 绿
- ☐ 步 3 U2 + U5-b → C-001b / C-004 绿
- ☐ 步 4 U3 + U4 → C-001a / C-002 / C-006～C-010 / A-010 / CE-1～CE-4 / 排列不变性 绿
- ☐ 步 5 U7-b 门禁接线 → 全部门禁绿
- ☐ 步 6 映射表 + 编码 PR → Actions 四 Job 绿 → 审查清单（准备材料 §8）逐项通过 → 依 DL-008 合并

## 5. 每单元完成后

- ☐ 编译 / 单测 / 规格一致性 / 回归四项全过；失败已修复并重测
- ☐ `CURRENT_STATE` / `NEXT_STEPS` / `ARCHIVE_INDEX` / `DECISION_LOG` 已更新
- ☐ 未修改 `:core:device` 以外的产品代码；未触及 P2-B 及以后范围

## 6. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版。 |
