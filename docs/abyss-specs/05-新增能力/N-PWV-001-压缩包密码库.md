# N-PWV-001 · 压缩包密码库

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（`:feature:archivelab` 增强 + `:app` 双壳既有接线）** ｜ 基线：**v0.12.144 / versionCode 313（开发仓 main 快照）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-PWV-001` |
| 所属域 | 05-新增能力（数据与备份域 · 开发者工作台） |
| 当前状态 | 已实现 · 待真机回归（Keystore 加密 vault.bin + 指纹绑定 + 解压自动填充 §6.4 联动已落库） |
| 优先级 / 里程碑 | P2 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.144 / 313`；`SPEC-INDEX.md` 登记 403 份（含本规格） |
| 关联规格 | `N-ZIP-001`（宿主工具：压缩档实验室）、`SHL-009`（零系统写通道——库文件在应用私有目录）、`N-ENCR-001`（同批密码纪律：不落明文）、`N-ENG-011`（地标） |
| 标签 | 密码库 · AndroidKeyStore · 档案指纹 · 自动填充 · fail-closed 载入 |

---

## 0. 结论先行

- **一句话**：压缩档实验室的密码记忆层 —— AndroidKeyStore AES-GCM 加密的 `vault.bin`（密钥不出硬件密钥库，密码明文不落盘）；条目按**档案指纹**（SHA-256(头 64KiB ‖ 大小 ‖ 尾 64KiB)）绑定；§6.4 联动：解压时按指纹**自动填充**已存密码，解压成功后**一键记住**。
- **诚实边界**：指纹是查找键不是安全边界（页面如实声明）；Keystore 异常 → 密码库**整体禁用**（如实提示，绝不退化明文存储）；坏库文件 / 版本不符 → 拒载并保留原文件交人工处理；导出加密包与生物识别解锁不做 v1。

## 1. 问题定义

### 1.1 非目标（范围外，明确不做）

1. **跨应用密码管理**：只服务压缩档实验室（不做成通用密码管理器）。
2. **明文回显 / 导出**：条目列表只显示档案名与指纹缩写；导出加密包待后续批次（v1 本地闭环）。

## 2. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | Keystore 加密库 | `filesDir/archivelab/vault.bin`：版本字 + AES-GCM 密文（AndroidKeyStore 别名 `abyss-archive-vault`，`setRandomizedEncryptionRequired(true)`） |
| FR-002 | 指纹绑定 | `ArchiveVault.fingerprint`：SHA-256(头 64KiB + 尾 64KiB + 大小)（zip 中央目录在尾部 → 指纹对 zip 结构敏感；单测：同文件稳定 / 异内容不同 / 只改尾部即变） |
| FR-003 | §6.4 自动填充 | 载入压缩包成功且 `requiresPassword` → 后台算指纹查库 → 命中则填充 + 「已按档案指纹自动填充」标记；手改输入即撤销标记 |
| FR-004 | 一键记住 | 解压成功且带密码 → 「记住到密码库？」动作卡（成功解出即证明密码正确）→ upsert 覆盖同指纹旧条目 |
| FR-005 | 管理 | 条目列表（档案名 + 指纹缩写，明文不回显）+ 单条删除；库禁用原因如实上屏 |
| FR-006 | fail-closed 载入 | 空文件 = 全新库（合法）；非空但头不完整 / 版本不符 / 解密失败 → 拒载抛错不清库 |

## 3. 数据契约与 fail-closed

1. `VaultCrypto` 抽象隔离 Keystore（JVM 单测注入伪造实现，契约只钉指纹查找 / upsert / 删除 / 拒载路径）。
2. `VaultEntry`：fingerprint / archiveName / password / addedAtMs（kotlinx-serialization，`ignoreUnknownKeys` 前向兼容）。

## 4. 测试计划（纯 JVM 单测，`ArchiveVaultTest` 10 例）

upsert / 指纹查找 / 磁盘往返 / 同指纹覆盖 / 删除与清空 / 坏库拒载 / 版本不符拒载 / 过短拒载 / 指纹稳定性（大文件 + 小文件 + 尾敏感）。

## 5. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `feature/archivelab/.../ArchiveVault.kt` | 密码库内核（store / Keystore crypto / 指纹） |
| `feature/archivelab/.../ArchiveLabScreen.kt` | 自动填充接线 + 记住动作卡 + 管理卡 |
| `feature/archivelab/build.gradle.kts` | +kotlinx.serialization（vault.bin JSON 契约） |
| `feature/archivelab/src/test/.../ArchiveVaultTest.kt` | 10 例契约单测 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 6. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 指纹碰撞 / 改档 | 指纹只是查找键：同内容改名的档案命中（提示来源），内容变更后失配（重新输入）—— 不承诺唯一性 |
| Keystore 不可用 | 密码库禁用 + 原因上屏；自动填充与记住按钮随禁用退场，不降级明文 |
| 忘记密码 | 库只存压缩包密码（与 `N-ENCR-001` 的「忘记即不可解」同款诚实口径） |

## 7. 真机回归清单（待排期）

1. Keystore 在各 ROM 的可用性（个别厂商安全芯片裁剪）；禁用路径真机实测。
2. 大压缩包（>2 GiB）指纹计算耗时（仅头尾 128KiB，应毫秒级）。
3. 自动填充在多任务往返后的状态保持（`remember` 生命周期内）。
