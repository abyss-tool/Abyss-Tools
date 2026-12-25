# N-SQLV-001 · SQLite 查看器

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P0** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置（新增 `:feature:sqllab` 模块 + `:app` 双壳接线 + `N-FM-001` 二级路由移交；纯 JVM 只读裁决可单测）** ｜ 基线：**v0.12.141 / versionCode 310（开发仓 main 快照 `2cf69d0e`）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SQLV-001` |
| 所属域 | 05-新增能力（系统工具域 · 数据透视） |
| 当前状态 | 已实现 · 待真机回归（工作副本 + SHA-256 指纹 + OPEN_READONLY / 表浏览 500 行分页 / 只读 SQL 裁决（多语句伪装拒收） / 显式就地编辑（源指纹复核 + 写回二次读回） / CSV 导出 / DiagnosticsLog SQL_LAB 已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P0 / M2 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2cf69d0e`；`AppInfo.kt` = `0.12.141 / 310`；`SPEC-INDEX.md` 登记 397 份（含本规格） |
| 关联规格 | `ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 内核）、`FEAT-039`（权限矩阵 · 零权限双模式）、`N-FM-001`（`.db` 二级路由移交契约）、`N-CLP-001`（会话内工作目录清理先例）、`N-ZIP-001`（解压炸弹限额纪律援引）、`N-ENG-011`（地标）、DC 数据契约纪律（fail-closed 拒绝半份数据） |
| 标签 | SQLite · 工作副本指纹 · 只读裁决 · 显式就地编辑 · WAL 伴随 · CSV 导出 · SQL_LAB 审计 |

---

## 0. 结论先行

- **一句话**：从 SAF 选档或文件管理器 `.db` 移交打开 SQLite 数据库：拷贝为**工作副本**（SHA-256 指纹登记）后 `OPEN_READONLY` 浏览表结构 / 500 行分页 / 只读 SQL 控制台；**就地编辑是显式高级模式**（编辑在工作副本 → 源指纹复核 → 写回 → 二次读回校验）。
- **诚实边界**：只读控制台非 SELECT/PRAGMA 一律拒绝（含注释与多语句伪装，单测钉死）；shell 来源（经文件管理器移交的 `/data` 库副本）为只读快照 —— 编辑写回不可用，如实提示「导出替换」路径；`-wal` 伴随文件尽力随拷（文档树可枚举父目录时），枚举不到如实提示「快照可能落后于 WAL 日志」。
- **写入纪律**：编辑模式全部发生在工作副本；写回 = 源指纹复核（数据库被目标应用更新即中止并建议冻结）→ 流式写回 → 原位二次读回哈希比对；任一失败保留工作副本供导出，绝不写半份。所有会话动作写 `DiagnosticsLog`（SQL_LAB）。
- **承载形态**：`BUILT_IN`，id `sqlite-viewer`，SYSTEM 分类，`required = NONE` 双模式（「SAF 打开」零授权 / 「只读快照」经文件管理器分块拷贝移交 —— shell 工作由 `N-FM-001` 完成，本模块零 shell 依赖）。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 打开 App 的 .db 看表结构与数据（逆向 / 调试双场景） | FR-001 / FR-002 |
| U2 | 跑只读 SELECT 查询 | FR-003 |
| U3 | 改一条数据并放回原应用 | FR-004 |
| U4 | 导出结果给同事 / 留档 | FR-005 |

### 1.2 非目标（范围外，明确不做）

1. **跨应用常驻句柄**：不持任何常驻数据库连接；会话关闭即清理工作目录（`N-CLP-001` 同款）。
2. **shell 通道复制**：本模块零 shell —— `/data` 深处的库经文件管理器分块拷贝移交（M2 边界裁决；`N-FM-001` 承担 shell 面）。
3. **数据库格式转换**：不做 db→csv 整库导出工具（单表 / 结果导出已覆盖主场景）。
4. **root 私有库直达**：不做提权；SAF 与 shell uid 可见范围外不承诺。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 工作副本 | `cacheDir/sqllab/<id>/db` 的拷贝（伴随 `db-wal`/`db-shm` 同名放置） |
| 源指纹 | 打开拷贝时对流计算的 SHA-256 —— 写回前的「数据库未被更新」凭证 |
| 只读快照 | shell 来源移交的副本：原位不可写（FileProvider 暂存位），编辑后无法写回 |
| 摘要模式 | >128 MiB 的库：控制台关闭、浏览限首 500 行（解压炸弹四道上限同款纪律） |

## 2. 现状锚点（`2cf69d0e` 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `ToolCatalog` | 45 工具（本批次）无任何 SQLite 条目 |
| `N-FM-001` | `.db` 二级路由位已建（`StructuredFileHandoff` 移交槽）；shell 分块拷贝基建（dd|base64）在 filemgr |
| `:core:preview` | `.db` 走 binary hex 兜底 —— 本规格接管结构化视图 |
| 平台 API | `android.database.sqlite.SQLiteDatabase` 系统内置，零第三方依赖 |

## 3. 能力边界

| 层 | 可达性 | 本规格的处置 |
| --- | --- | --- |
| SAF 选档 .db | 零权限读（+写授权探测） | 只读浏览全量；写授权在位时开放显式编辑 |
| 文件管理器移交 .db | SAF 文档 uri 或 shell 暂存 content uri | 前者同上；后者只读快照（编辑写回不可用，明示） |
| >128 MiB 库 | 可开但全扫卡 UI | 摘要模式：控制台关闭 + 首 500 行 |
| 损坏库 | openDatabase 抛 SQLiteException | 入口拒绝 + 人话错误（fail-closed） |

## 4. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 打开链路：SAF 选档或 `N-FM-001` 移交；分块拷贝到工作目录（拷贝中同步算源指纹）；`-wal`/`-shm` 伴随文件尽力随拷（父目录可枚举时）；随后 `OPEN_READONLY` 打开即校验（坏库入口拒绝） | `SqlLabIo.open` / `copyCompanions` |
| FR-002 | 表浏览：`sqlite_master` 表清单（内部表过滤）→ 列信息（PRAGMA table_info）→ 500 行分页（LIMIT offset, 501 探测 hasMore）；NULL 单元如实显示 | `tables` / `columnsOf` / `browsePage` |
| FR-003 | 只读 SQL 控制台：**非 SELECT/PRAGMA 一律拒绝**（`SqlVerdict`：字面量 / 引用标识符 / 行注释 / 块注释剥离后取首词；多语句守卫）—— 伪装用例单测钉死；结果 500 行截断 + 耗时毫秒展示 | `SqlVerdict.isReadOnly` / `runReadonly` |
| FR-004 | 就地编辑（显式高级模式 + 二段确认 + 冻结建议提示）：工作副本可写句柄执行任意**单条**语句（多语句拒绝）→ 「写回原位」= 源指纹复核 → 流式写回 → 原位二次读回哈希比对；失败保留副本；写回后 dirty 清零 | `executeOnCopy` / `writeBack` / `ConsoleTab` |
| FR-005 | 导出：表页 / 控制台结果导 CSV（`CreateDocument`，RFC 4180 简化口径：null 与空串同形如实标注）；表 DDL 原文展示 | `SqlCsv` / 导出回调 |
| FR-006 | 大库限额：>128 MiB 摘要模式（控制台关闭 + 浏览首 500 行，页面徽章明示） | `SUMMARY_LIMIT_BYTES` |
| FR-007 | 审计：打开（含指纹与字节）/ 超时查询 / 写回 全部写 `DiagnosticsLog`（Kind 扩展 `SQL_LAB`）；会话关闭清理工作目录 | `SqlLabIo` / `DiagnosticsLog.Kind.SQL_LAB` |

## 5. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `Session` | workDir / dbFile / displayName / originUri / originFingerprint / sizeBytes / walIncluded / originWritable / summaryMode / dirty | 会话值对象；close() 幂等清理 |
| `PageResult` | columns / rows / rowCount / hasMore | 行值 `List<String?>`，null = SQL NULL |
| `SqlVerdict` | isReadOnly / isSingleStatement / firstKeyword | 字符级扫描（引号 / 注释 / 分号），纯 JVM |
| `SqlIdentifiers.quote` | 双引号引用 + `""` 转义 | 表名拼接注入面收敛 |
| `SqlCsv` | cell / row / rows | CRLF 行尾；null 与空串同形（诚实标注） |
| `DiagnosticsLog.Kind` | +SQL_LAB("数据库查看器") | core:common 枚举 additive 扩展 |

## 6. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 只读裁决纯 JVM（ARC-008） | `SqlVerdict` / `SqlCsv` / `SqlIdentifiers` 零 Android import，13 例单测 |
| 2 | fail-closed（ADR-007） | 坏库 / 空文件入口拒绝；写回任一步失败保留副本；半份数据不上屏（UiState 三态） |
| 3 | 会话生命周期 | `DisposableEffect` 唯一持有 close（openUi 变更或离页即清工作目录） |
| 4 | 地标 | `tools/landmarks.txt` +4（id / 移交路由 / 页面 / 裁决内核 / 会话 IO） |
| 5 | 权限矩阵 | `required = NONE` 双模式；`ToolCatalogTest` 45 计数与零权限封闭集 |
| 6 | 模块零 shell | 不依赖 `:core:shell`（build.gradle 是声明性证据）—— shell 面归 `N-FM-001` |

## 7. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 只读裁决夹具全绿：SELECT/PRAGMA 放行（前导空白 / 注释 / 字面量内分号）；写动词全拒（DELETE/DROP/INSERT/UPDATE/ATTACH/VACUUM/REINDEX）；多语句拒绝（`SELECT 1; DROP TABLE t`、`SELECT 1;DELETE FROM x--`）；结尾分号放行（`SqlLabKernelTest`） |
| AC-2 | 伪装专项：`DELETE FROM x--`、注释藏动词（`/* DELETE */ SELECT 1` 放行 / `DROP -- \n SELECT` 拒绝首词）、字面量 `'DROP TABLE t'` 放行、引用标识符 `"DELETE"` 放行 |
| AC-3 | 编辑模式裁决：任意动词放行 + 多语句拒绝；「编辑放行的写语句在只读全拒」语义分层互斥断言 |
| AC-4 | 标识符引用与 CSV 转义：`ta"ble` 转义 / 空标识符拒绝；逗号 / 引号 / 换行单元转义；null 与空串同形如实标注 |
| AC-5 | 会话纪律：openUi 变更 / 离页时工作目录清理（DisposableEffect 唯一持有）；写回前指纹复核（源更新 → 中止 + 冻结建议文案） |
| AC-6 | `bash tools/local_gate.sh --jvm` 31 步全绿（N-DSG-002 起含 route_ui_lint）；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 8. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/sqllab/build.gradle.kts` | 新模块（不依赖 core:shell —— 零 shell 纪律的声明性证据） |
| `feature/sqllab/.../SqlLabKernel.kt` | 只读裁决 / 编辑裁决 / 标识符引用 / CSV（纯 JVM） |
| `feature/sqllab/.../SqlLabIo.kt` | 会话 IO（拷贝指纹 / 伴随随拷 / 只读句柄 / 分页浏览 / 编辑执行 / 指纹复核写回 / SQL_LAB 审计） |
| `feature/sqllab/.../SqlLabScreen.kt` | 功能页（表浏览 / 控制台 / 编辑模式二段确认 / 导出） |
| `feature/sqllab/src/test/.../SqlLabKernelTest.kt` | 13 例裁决与转义契约单测 |
| `core/common/.../DiagnosticsLog.kt` | Kind 枚举 +SQL_LAB（additive） |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 45 计数 / 权限矩阵 / 零权限集合 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线 + `.db`/`.sqlite` 移交路由（`StructuredFileHandoff`） |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` / `docs/深渊工具_全仓自检方案.md` | 地标 / 计数 / 登记 |

## 9. 未做事项与待真机验证

1. **shell 来源的 WAL 伴随**：`N-FM-001` shell 分块拷贝只取主库文件 —— shell 来源副本可能落后 WAL 日志，页面「只读快照」徽章如实提示；伴随随拷仅对文档树来源生效。后续批次可让 FM 移交时带 `-wal` 探测。
2. **写回后的 `-wal`/`-shm` 清理**：写回只覆写主文件；原位陈旧 WAL 理论上可能让目标应用读到混合状态 —— 写回前建议冻结目标应用的提示即为此设计（真机验证实际风险后决定是否补原位伴随删除）。
3. **SQLite 加密库（SQLCipher 形态）**：openDatabase 抛坏库异常 → 入口拒绝（当前行为）；显式「加密库不支持」文案待真实样本验证后补充。
4. **真机矩阵**：WAL 三件套库（微信类 App）合并读一致性；>128 MiB 库摘要模式耗时；写回链路（冻结 → 编辑 → 写回 → 二次读回）端到端；DocumentsProvider 各家（SAF）显示名与写授权探测差异。
5. **表间外键视图 / 索引浏览**：sqlite_master 的 index / trigger 类型行当前过滤（只留 table/view）—— 后续批次补充索引页签。

## 10. 依据

- 《深渊工具_逆向工具箱对标方案》M2 批次；「SQLite 查看器：浏览 /data 中的应用数据库并就地编辑」缺口的内置裁决（§3 迁移矩阵，写回链路按 SAF 授权重设计）。
- 仓内先例：`N-FM-001`（二级路由与 shell 分块拷贝）、`N-CLP-001`（会话工作目录生命周期）、`N-ZIP-001`（炸弹限额纪律）、`N-NET-002`（会话 IO + 断言文案范式）。
