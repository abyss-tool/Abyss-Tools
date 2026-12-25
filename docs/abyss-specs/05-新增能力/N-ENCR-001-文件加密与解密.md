# N-ENCR-001 · 文件加密与解密

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:filecrypt` 模块 + `:app` 双壳接线；纯 JVM 加密内核可单测）** ｜ 基线：**v0.12.144 / versionCode 313（开发仓 main 快照）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-ENCR-001` |
| 所属域 | 05-新增能力（数据与备份域 · 开发者工作台） |
| 当前状态 | 已实现 · 待真机回归（abyssenc-v1 容器 / AES-256-GCM 流式 / PBKDF2 21 万迭代 / 探针快拒已落库） |
| 优先级 / 里程碑 | P2 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.144 / 313`；`SPEC-INDEX.md` 登记 402 份（含本规格） |
| 关联规格 | `ARC-008`（纯 JVM 内核）、`FEAT-039`（零权限）、`SHL-009`（无系统写通道——只向用户 SAF 目标写）、`N-ZIP-001`（容器魔数纪律援引）、`N-ENG-011`（地标） |
| 标签 | AES-256-GCM · PBKDF2 · abyssenc-v1 容器 · 探针快拒 · 密码不落盘 |

---

## 0. 结论先行

- **一句话**：SAF 进出的文件级加密 / 解密 —— AES-256-GCM 流式加密，PBKDF2WithHmacSHA256 派生（210,000 迭代，OWASP 口径），`abyssenc-v1` 魔数容器（salt / iv / 版本 / 探针块）；**错密码在探针块即拒**（不解完整份才知错）；密码不落盘不进日志。

## 1. 问题定义

### 1.1 非目标（范围外，明确不做）

1. **文件夹整树加密**：v1 单文件（整树打包属压缩档实验室 + 本工具组合工作流）。
2. **密钥托管 / 密码找回**：不保存任何可恢复副本（忘记密码 = 数据不可解，页面如实陈述）。
3. **非深渊容器解密**：不猜其他格式（魔数不符整体拒绝）。

## 2. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | abyssenc-v1 容器 | magic `ABYS` + version + salt(16) + probeIv(12) + probeCt(17+16) + payIv(12) + 载荷密文 + tag(16) |
| FR-002 | 探针快拒 | 独立 GCM 上下文的探针块先验：错密码 / 探针内容不符 → 拒并人话提示（不解载荷） |
| FR-003 | 流式与进度 | 64 KiB 分块流式（任意大小不整载）；进度回调单调递增（单测钉死） |
| FR-004 | 密码纪律 | `PBEKeySpec.clearPassword()` + char[] 抹零；≥6 位校验 + 两次一致校验；密码不落盘 |
| FR-005 | fail-closed | 魔数 / 版本 / 头截断拒绝；载荷篡改 → 末尾 tag 校验拒绝且半成品不落目标位置 |
| FR-006 | SAF 进出 | OpenDocument 选档 + CreateDocument 保存（`name.abyssenc` / 去后缀原名）；解密前 `verifyPassword` 轻量预检 |

## 3. 数据契约与 fail-closed

1. 探针与载荷**同钥异 IV**（一次 PBKDF2 派生，双向独立 GCM 上下文）。
2. `verifyPassword` 只读探针（「是不是正确密码」预检，不启动载荷流）。
3. 进度分母未知时（SAF 无 SIZE）不显示百分比，只有已处理字节（不冒充）。

## 4. 测试计划（纯 JVM 单测，`FileCryptKernelTest` 10 例）

往返一致（20 万字节 + 中文）/ 容器头结构 / 错密码探针快拒 / verifyPassword 双态 / 魔数与版本拒绝 / 载荷篡改 tag 拒 / 空文件往返 / 头截断拒绝 / 进度单调。

## 5. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `feature/filecrypt/.../FileCryptKernel.kt` | 加密内核（纯 JVM） |
| `feature/filecrypt/.../FileCryptScreen.kt` | 功能页（SAF 进出 / 双密确认 / 进度） |
| `feature/filecrypt/src/test/.../FileCryptKernelTest.kt` | 10 例契约单测 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 48 计数 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 6. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 忘记密码 | 无找回 —— AES-GCM 无后门，页面在加密前明示 |
| 210k 迭代耗时 | 每文件约 0.2~0.5 秒派生（中端机实测前不做「瞬时」宣称）；真机矩阵采样后更新文案 |
| 半成品 | 目标 SAF 位置的失败输出属用户文件域 —— v1 如实提示用户删除；写前原子替换待后续批次 |

## 7. 真机回归清单（待排期）

1. 大文件（1 GiB 级）流式加密耗时与内存驻留（应恒定 ~几 MiB）。
2. 解密成功的输出文件在第三方文件管理器可读性（MIME 归一）。
3. 进度条在 SAF 无 SIZE 声明时的表现（隐藏而非假百分比）。
