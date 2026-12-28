# PROJECT_OVERVIEW · 深渊工具 Abyss Tools 项目总览

> 维护规则：本文件是项目级「是什么 / 为什么」的单一入口，随重大决策更新（AGENT_RULES §归档规则）。事实锚点以仓库现存文件为准（README / AGENTS.md / docs/ARCHITECTURE.md / abyss-specs）。
> 基线：main `bf221fe0`（v0.12.158 / versionCode 327，2026-12-28）｜ 本文件编制：2026-12-29

## 1. 项目定位

深渊工具（Abyss Tools）是一款**面向中文极客用户的 Android 工具箱平台**：单体主壳 + 插件生态 + 归墟统一权限引擎，免 Root 基线可用、Shizuku 增强授权、目标逐步建立自主的设备权限能力平台。

- 界面语言中文；代码标识符英文为主、关键决策点中文注释（AGENTS.md「界面语言」）。
- 工程方法：**Spec 驱动**（ADR-012）——先规格（`docs/abyss-specs/`，422 份，`spec_lint` 登记）后代码；本地门禁（`tools/local_gate.sh`，37 步）与 GitHub Actions 同构，**合并判决唯一事实源是 Actions**。

## 2. 长期目标（权限能力平台，2026-12-28 用户批复）

自主研发一套具备**广泛 Android 设备适配能力、多种权限获取路径和设备兼容性判断能力**的权限能力平台。以月虹提权助手的能力覆盖、多模式设计和设备适配理念为对标参考，但坚持自主研发。

**严禁（红线，来源：用户 Spec PART 6/8 与 ADR-023）**：

- 复制月虹的源代码、载荷、密钥或内部架构；
- 将未经验证的设备标记为兼容（诚实能力纪律，ADR-023 D-4）；
- 伪造测试结果或兼容性报告；
- 通过远程下发未经审计的提权载荷实现权限获取（`DC-027` 纯数据红线：下发物 = 声明式数据，零命令零可执行字段）。

**双轨道路线（ADR-023）**：

- **Track A · 既有 Root 接入**：设备已有 Root（Magisk / KernelSU / APatch 等）时，经用户授权调用既有 `su`，验证真实 UID 与权限能力（`ROOT_SU` 后端，P4 实施）。
- **Track B · 临时提权研究轨道**：面向未 Root 设备；本阶段只做路线登记（`RM-007`）、兼容性研究与接口占位，**不集成任何可执行提权载荷**；任何候选后端须过四关准入（G-1 公开来源 → G-2 许可证 → G-3 独立安全审查 → G-4 真机验证）+ 用户明示批准，方可独立 PR 集成。

三口径强制区分：**全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功**。

## 3. 仓库关系（abyss-tool 组织）

| 仓库 | 职责 | 状态（2026-12-29） |
|---|---|---|
| `abyss-tool/Abyss-Tools` | 开发主仓（本仓）：主壳 + core/feature 模块 + 规格体系 + 门禁工具 | 活跃 |
| `abyss-tool/Abyss-Tools-Release` | 发布仓：version.json / 渠道清单 / 差分腿 / minisign 签名 | 活跃（自动滚动） |
| `abyss-tool/Abyss-Plugins` | 插件中心索引仓（plugins.json 自动聚合 + 签名） | 活跃 |
| `abyss-tool/abyss-plugin-linux` | 引擎级插件：Linux 运行时 | 活跃 |
| `abyss-tool/abyss-plugin-app-builder` | 引擎级插件：应用构建器 | 活跃 |
| `abyss-tool/abyss-plugin-virus-guard` | 引擎级插件：病毒拦截（内置深渊护盾已退役、由其承载） | 活跃 |
| `abyss-tool/Abyss-Tools-Preview` | 预览孵化仓 | 活跃（归档范围外） |
| 其他 13 个轻量插件仓 + virtual-machine 等 | 历史插件仓 | **已归档**（v0.8.0 起分界收紧） |

流程：开发仓 → 发布仓 → 客户端；插件侧改动先改插件仓（含其 CI），再同步插件中心索引（AGENTS.md「仓库矩阵」）。

## 4. 核心模块（主仓 60 include，2026-12-28 实测）

- **纯 JVM 内核层**：`core:common`（SemVer / 目录 / 渠道）、`core:privilege`（归墟契约：能力面 / 快照 / grant / PrivilegeClient）、`core:update`（补丁引擎）、`core:plugin`（索引 / 安装器 / 插件补丁通道）、`core:appearance`、`core:anur`（ANUR-1 模块生态）、`core:statusbar`、`core:preview` 等；
- **Android 桥接层**：`core:shell`（Shizuku adb shell 网关 + 指令编排）、`core:linux-runtime`（AIDL 唯一白名单目录）、`core:wallpaper-bridge`、`core:designsystem`（M3 主题 + 液态玻璃，含 `vendor:backdrop`）；
- **feature 层**：40+ 功能页模块（仪表盘 / 归墟控制台 / 工具箱 / 文件管理 / 下载器 / 终端 / 沙箱 / 备份 …，目录见 `docs/ARCHITECTURE.md`）；
- **插件契约**：`plugin-sdk:plugin-api`（纯 Java 契约 + ABI 快照）。
- **规划中（未实施）**：`:core:device`（P2-A：设备识别 + 兼容性裁决纯 JVM 模块；详见 `docs/project/PROJECT_ROADMAP.md`）。

## 5. 权限底座（已实现）与权限引擎（规划）

- **已实现 · 归墟引擎（N-NXS 系列，ADR-020）**：`PrivilegeClient` 全 App 唯一取权入口、`HostGrantGate` 授权点唯一、`NexusGrant`/SessionGrant TTL 凭证、`PrivilegeSnapshot.allows()` 唯一放行公式、七 Provider（含 `ABYSS_NEXUS`）、`nexus_invariant_gate` 静态守卫（I-9/I-10/I-11）。实施进度见 `docs/归墟引擎_实施进度.md`。
- **规划 · 权限引擎（P2 起，ADR-023 + N-DPR-001 / N-DCP-001 / N-RTB-001 / DC-027 / QA-015 / RM-007）**：设备识别（DeviceProfile）→ 兼容性裁决（六状态 + 偏序选择）→ Root 后端 SPI（Track A）→ 权限中心 UI。当前推进到 **P2-A 编码准入待批**（见 `docs/handover/CURRENT_STATE.md`）。

## 6. 产品边界与自研原则

- 免 Root 基线 + Shizuku 增强；**不诱导解锁 Bootloader、不改 SELinux**（只读探测）；
- 净室纪律：不引上游 AAR / jar / so / 子模块，不捆绑可执行文件（AGENTS.md 归墟纪律 6）；
- fail-closed 纪律：坏输入一律拒绝并给人话错误，绝不静默降级（AGENTS.md 数据契约纪律）；
- 隐私红线：设备探测全部本地完成、零上传（N-DPR-001 FR-010、N-VIZ-001 AC-002 同款结构性保证）；
- 版本红线：targetSdk 28（ADR-003，终端引擎 SELinux 红线）；工具链整组联动（勿单独升降）。

## 7. 相关文档

- 工程纪律：[`AGENTS.md`](../../AGENTS.md)（根目录，权威）
- 架构：[`docs/ARCHITECTURE.md`](../ARCHITECTURE.md)（已实现架构权威）＋ [`docs/project/ARCHITECTURE.md`](ARCHITECTURE.md)（决策索引与规划架构）
- 规格体系：`docs/abyss-specs/`（422 份，`SPEC-INDEX.md` 登记表由维护者脚本再生）
- 决策：[`docs/project/DECISION_LOG.md`](DECISION_LOG.md) ｜ 路线图：[`PROJECT_ROADMAP.md`](PROJECT_ROADMAP.md)
- 交接：[`docs/handover/`](../handover/RECOVERY_GUIDE.md)

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版（工程档案体系建立批次，分支 `docs/project-process-archive`）。 |
