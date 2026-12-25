# N-COLP-001 · 取色器

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M4** ｜ 承载形态：**主壳内置（新增 `:feature:picklab` 模块 + `:app` 双壳接线；取色内核纯 JVM 可单测）** ｜ 基线：**v0.12.146 / versionCode 315** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-COLP-001` |
| 所属域 | 05-新增能力（媒体工具域 · 智能外联批次） |
| 当前状态 | 已实现 · 待真机回归（SAF 选图 + 拖动准星取色 + HEX/RGB/INT 复制 + 20 条保序历史已落库） |
| 优先级 / 里程碑 | P2 / M4 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.146 / 315`；`SPEC-INDEX.md` 登记 406 份（含本规格） |
| 关联规格 | `SHL-009`（零系统写通道）、`FEAT-039`（零权限）、`N-IMG-001`（图片处理工具同域）、`N-ENG-011`（地标） |
| 标签 | 图片取色 · HEX/RGB · 历史 20 条 · 不申请 MediaProjection |

---

## 0. 结论先行

- **一句话**：SAF 选图 → 图上拖动十字准星实时取色 → HEX `#RRGGBB` / RGB / INT 三态一键复制 + 20 条保序历史（SharedPreferences 逗号串存储）。
- **诚实边界**：v1 从图片取色；**不申请 MediaProjection**（每次系统弹窗的体验歧义—— 屏幕实时取色列入 backlog，页面如实说明）；alpha 不参与展示；两段解码按 2048 边预算下采样（防巨型图 OOM）。

## 1. 非目标

1. **屏幕实时取色**（MediaProjection）—— backlog。
2. **取色历史云端同步** —— 不做。

## 2. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 选图 | SAF OpenDocument；两段解码（bounds → inSampleSize）按 2048 边预算 |
| FR-002 | 取色 | Canvas 绘制（fit 居中）+ detectDragGestures 拖动准星；显示坐标 → 位图坐标换算（越界 null 不猜）；准星环按取色亮度自适应黑/白 |
| FR-003 | 复制 | HEX / RGB / INT 三态文本（内核单测钉死）；复制经系统剪贴板 |
| FR-004 | 历史 | 20 条上限 + 相邻同色合并 + 最新在队首；逗号串持久化（保序 —— StringSet 无序不可用，单测钉死） |

## 3. 测试计划（`PickColorTest` 5 例）

三态文本 / 亮度分类 / 历史入栈去重上限 / 采样预算边界 / 坐标换算与越界拒绝。

## 4. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `feature/picklab/.../PickColor.kt` | 取色内核（纯 JVM） |
| `feature/picklab/.../PickLabScreen.kt` | 取色页（准星交互 + 历史） |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 51 计数 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 5. 真机回归清单（待排期）

1. 大图（相机原图 12MP+）下采样后的取色精度与滚动流畅度。
2. 剪贴板在 ROM 定制层（内容识别弹窗）的行为。
3. alpha 通道图片（PNG 透明）的取色展示口径复核。
