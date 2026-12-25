# N-UIA-001 · UI 层级分析

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M4** ｜ 承载形态：**主壳内置（新增 `:feature:uianalyzer` 模块 + `:app` 双壳接线；纯 JVM XML 解析内核可单测）** ｜ 基线：**v0.12.146 / versionCode 315** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-UIA-001` |
| 所属域 | 05-新增能力（系统工具域 · 智能外联批次） |
| 当前状态 | 已实现 · 待真机回归（uiautomator dump 快照 + XML 层级树解析 + 树查看页已落库） |
| 优先级 / 里程碑 | P2 / M4 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.146 / 315`；`SPEC-INDEX.md` 登记 405 份（含本规格） |
| 关联规格 | `N-ACC-001`（零 AccessibilityService —— 本规格合规依据）、`SHL-009`（零系统写通道）、`FEAT-039`（SH 权限矩阵）、`N-ENG-011`（地标） |
| 标签 | uiautomator dump · 快照语义 · XML 层级树 · 零 AccessibilityService |

---

## 0. 结论先行

- **一句话**：Shizuku shell `uiautomator dump` 一次性快照 → 纯 JVM XML 层级树解析 → 树查看页（可折叠 / 搜索 / 边界·可点击·勾选三通道标注）。**零 AccessibilityService**（避开 `N-ACC-001` 合规红线），不做实时监听。
- **诚实边界**：快照是「按刷新时前台窗口」——本应用在前台时 dump 到的常是桌面 / 上一屏（如实说明）；dump 产物拉回后立即删除设备端残留；体积超 4 MiB 拒收。

## 1. 非目标

1. **实时监听**（AccessibilityService 形态）—— 合规红线不做。
2. **截图叠加**（视觉对位）—— 后续批次。
3. **自动化操作注入**—— `N-ACC-001` 域，不做。

## 2. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | dump 编排 | `rm -f <tmp> && uiautomator dump <tmp> >/dev/null 2>&1 && cat <tmp>`（命令形态单测钉死）；页面离开尽力清理残留 |
| FR-002 | XML 解析 | javax.xml + **XXE 三项收口**（禁 doctype / 外部实体）；根非 hierarchy / 坏 XML 整体拒绝；bounds `[x1,y1][x2,y2]` 解析 + 宽高派生，坏格式 null 不猜 |
| FR-003 | 树查看 | 可折叠节点（+N 折叠提示）/ 三通道标注（可点击 / 可滚动 / 已勾选）/ 先序展平统计 |
| FR-004 | 搜索 | 文本 / content-desc / resource-id / 类名四通道（忽略大小写），节点级去重计数 |
| FR-005 | 体积闸 | stdout > 4 MiB 拒收（防巨型层级进内存） |

## 3. 测试计划（`UiaCommandsTest` 7 例）

真实形态手写样本逐字段断言 / bounds 坏格式 / 坏 XML 与非 hierarchy 拒绝 / 属性缺失 null / 空 hierarchy 空树 / 展平搜索 / 命令形态钉死。

## 4. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `feature/uianalyzer/.../UiaAnalyzer.kt` | dump 编排 + XML 解析内核（纯 JVM） |
| `feature/uianalyzer/.../UiaScreen.kt` | 树查看页 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 51 计数 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 5. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 快照时机 | 页面前台时 dump 的是别的窗口 —— 如实文案引导（无障碍辅助场景需真机验证工作流） |
| OEM dump 兼容 | 部分 ROM uiautomator 输出路径固定（/sdcard/window_dump.xml）—— v1 用固定 /data/local/tmp 路径，真机矩阵后按需适配 |
| XXE | dump 产物属不可信输入 —— 解析器三项收口（单测覆盖坏 XML 拒收） |

## 6. 真机回归清单（待排期）

1. 各 ROM `uiautomator dump` 可用性与退出码形态；权限拒绝路径实测。
2. 大型层级（长列表页）体积与解析耗时。
3. 折叠树交互在深层级下的滚动表现。
