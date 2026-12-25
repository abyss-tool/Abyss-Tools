# N-ELF-001 · ELF 静态检查器（Native 逆向工程）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P0** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置（新增 `:feature:elflab` 模块 + `:app` 双壳接线；纯 JVM 解析内核可单测）** ｜ 基线：**v0.12.141 / versionCode 310（开发仓 main 快照 `2cf69d0e`）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-ELF-001` |
| 所属域 | 05-新增能力（开发与构建域 · 数据透视） |
| 当前状态 | 已实现 · 待真机回归（ELF32/64 解析内核 · 概览 / 头表 / 符号 / 重定位四页签 · xref 双证据 · 报告导出 · 合成夹具单测已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P0 / M2 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2cf69d0e`；`AppInfo.kt` = `0.12.141 / 310`；`SPEC-INDEX.md` 登记 394 份（含本规格） |
| 关联规格 | `SHL-009`（本工具零写通道，不涉 VerifiedAction——只读工具红线声明）、`ARC-008`（纯 JVM 模块边界）、`FEAT-039`（权限矩阵 · 零权限）、`N-FM-001`（浏览面 .so 二级路由移交）、`N-ENG-011`（地标防静默回退）、`SEC-009`（能力边界 —— 本规格只做检查分析，不做脱壳） |
| 标签 | ELF · 静态解析 · 符号 · 重定位 · 交叉引用 · 零权限零网络零 shell · 净室自研 |

---

## 0. 结论先行

- **一句话**：补齐「逆向」定位的最后一块纯检查能力 —— ELF32/ELF64 静态结构查看器：概览 / 头表 / 符号 / 重定位四页签 + 交叉引用（重定位引用 + 字面地址启发式双证据分列）。**不做反汇编、不做动态 trace、不做任何脱壳行为**（`SEC-009` 红线）。
- **诚实边界**：RELR / ANDROID_REL(A) / SHF_COMPRESSED 如实标注不解析（不猜）；截断文件解析到截断点前完整结构并置 truncated；节名表越界该节名显示 `<invalid>` 不中止；启发式扫描明示「非反汇编」。
- **写入纪律**：本工具**零写通道** —— 全程只读随机访问（SAF ParcelFileDescriptor + Os.lseek 定位），不落盘暂存、零权限零网络零 shell；不涉 `VerifiedAction`（只读工具红线如实声明）。
- **承载形态**：`BUILT_IN`，id `elf-inspector`，DEV 分类，零权限单模式「静态解析」。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 看 .so / .o 的结构与符号（NDK 库排障 / 逆向分析） | FR-002 ~ FR-004 |
| U2 | 给定符号找出谁引用它 | FR-006 |
| U3 | 看 Native 库的依赖（DT_NEEDED）与 NDK 来源 | FR-008 |
| U4 | 不装 IDA / Ghidra 也能拿到一手结构信息 | 全规格 |

### 1.2 非目标（范围外，明确不做）

1. **反汇编**：不实现指令解码；字面地址扫描只是「启发式，非反汇编」。
2. **动态 trace**：不加载、不执行、不注入。
3. **脱壳 / 去混淆**：`SEC-009` 红线 —— 与 UGRL-1.0 冲突的能力一律不做。
4. **第三方 ELF 库**：不引任何外部解析依赖（净室自研，对齐 polyglot 范式）。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 节区 / 程序头 | ELF 静态布局的两张表（链接视图 / 加载视图） |
| dynsym / symtab | 动态 / 静态符号表（SHT_DYNSYM / SHT_SYMTAB） |
| xref | 交叉引用：重定位引用（确定性）+ 字面地址命中（启发式）双证据 |
| 合成夹具 | 测试内构造的已知字段 ELF 样本（不引入第三方样本，净室纪律） |

### 1.4 承载形态裁定

| 候选形态 | 裁定 | 理由 |
| --- | --- | --- |
| `BUILT_IN` | ✅ | 纯 JVM 解析零依赖，能力可被主壳直接实现（SRS-004 判据） |
| PLUGIN | ❌ | 无引擎诉求；「逆向工具箱对标方案」裁决为内置（§3 迁移矩阵） |

## 2. 现状锚点（`2cf69d0e` 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `ToolCatalog` | 41 工具无任何 ELF / Native 分析条目（本规格 +1 → 45 批次） |
| `feature/polyglot` | 纯 JVM 二进制结构解析与偏移修正的成熟范式（本规格同构照抄其纪律） |
| `:core:preview` | 无 ELF 路由位（`.so` 走 binary 兜底 hex）—— 本规格经 `N-FM-001` FR-008 二级路由接入 |

## 3. 能力边界

| 层 | 可达性 | 本规格的处置 |
| --- | --- | --- |
| ELF 头 / 节区 / 程序头 / 符号 / 重定位 | 解析器全覆盖 | 结构化展示 + 报告导出 |
| 动态段 DT_NEEDED / DT_SONAME | 需 PT_LOAD vaddr→offset 映射 | 列表展示 |
| SHT_RELR / ANDROID_REL(A) | Android 压缩重定位（新规范） | v1 如实标注不解析 |
| SHF_COMPRESSED 节 | 内容压缩 | 存在性标注，不解压 |
| 指令级分析 | 反汇编领域 | 不做（红线） |

## 4. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 打开链路：SAF 选档或文件管理器 `.so` 移交；魔数 `\x7fELF` 校验失败 → 整体拒绝并报实际魔数（fail-closed） | `ElfLabIo.open` / `ElfParser.parseOrThrow` |
| FR-002 | 概览页：class（32/64）/ 字节序 / ABI（EI_OSABI）/ 机器类型 / 类型（EXEC/DYN/REL）/ 入口地址 / 节区数 / 程序头数 / truncated 与节名越界警示徽章 | `OverviewTab` |
| FR-003 | 头表页：节区头表（名 / 类型 / off / size / flags）与程序头表（类型 / off / vaddr / filesz / memsz），全部可滚读 | `HeadersTab` |
| FR-004 | 符号页：dynsym + symtab 全量（名 / 表 / 绑定 / 类型 / 值 / 大小 / 定义节）；「仅函数」过滤（STT_FUNC）；名称搜索；列表截断 1000 行如实标注 | `SymbolsTab` |
| FR-005 | 重定位页：REL / RELA 全解析（偏移 / 类型 / 符号名 / 附加数）；类型名登记 AArch64 / ARM / x86-64 常见值，未登记如实给编号；搜索 | `RelocsTab` / `relocName` |
| FR-006 | xref：给定符号 → 定义节 + 全部重定位引用（确定性证据）+ 可执行节内 8/4 字节字面地址命中（启发式证据，明示「非反汇编」，单节 8 MiB 封顶、命中 200 条封顶）；双证据分列展示 | `ElfXref.find` / 符号行点击对话框 |
| FR-007 | 大文件纪律：全程偏移读取（ParcelFileDescriptor + Os.lseek），**不落盘暂存不整文件入内存**；报告导出限节区 / 符号 / 重定位前 500 项并如实标注截断 | `ElfSession.readAt` / `buildReport` |
| FR-008 | Android 专域：DT_NEEDED 依赖列表 / DT_SONAME / EI_OSABI / `.note.android.ident` 节存在性与版本字 | `OverviewTab` / `readAndroidIdentNote` |

## 5. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `ElfReader` | length / readAt(offset, size) | 只读随机访问抽象（SAF / 字节数组双实现）；越界按截断语义返回实得 |
| `ElfFile` | is64 / littleEndian / osabi / type / machine / entry / sections / programs / symbols / relocations / needed / soname / androidIdent / truncated / invalidSectionNames / unsupportedRelocations / compressedSections | 解析快照全量值对象 |
| `Section` | index / name / nameOffset / typeCode / typeName / flags / address / offset / size / link / info / entrySize / compressed | 节名越界 → `<invalid>` |
| `Symbol` | table / index / name / bind / type / typeCode / value / size / sectionIndex / sectionName | table 区分 dynsym/symtab；sectionIndex 特殊值 UND/ABS/COMMON |
| `Reloc` | sectionName / table / offset / typeCode / typeName / symbolIndex / symbolName / addend? | RELA 才有 addend |

## 6. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 纯 JVM 内核（ARC-008） | `ElfParser` / `ElfXref` 零 Android import，`ElfReader` 抽象隔离 IO |
| 2 | 失败语义 fail-closed | 坏魔数 / class 与字节序非法 / 空结构整体拒绝；局部降级（节名 / 截断）需明示徽章 |
| 3 | 地标防静默回退 | `tools/landmarks.txt` +4（稳定 id / 路由 / 页面入口 / 解析内核 / xref） |
| 4 | UiState 三态（ARC-007） | 打开流程 Loading / Error / Data 全量 |
| 5 | 权限矩阵（FEAT-039） | `required = NONE` 单模式「静态解析」；`ToolCatalogTest` 45 计数同步 |
| 6 | 规格登记 | `SPEC-INDEX.md` 登记 +4 批次；`spec_lint.py` 双向校验 |

## 7. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 合成夹具逐字段断言：ELF64 样本的头 / 9 节区 / 2 程序头 / 3 符号（GLOBAL·FUNC·.text / UND）/ RELA+REL 重定位（类型名 / 符号名 / addend）/ DT_NEEDED / DT_SONAME 全部与构造值一致（`ElfParserTest`） |
| AC-2 | 坏输入拒绝：坏魔数（报实际魔数）/ class 非法 / 节数与程序头数均为零 / 零长度输入整体拒绝；截断文件置 truncated 且完整结构仍正确；shstrndx 越界全部节名 `<invalid>` 不中止（`ElfParserTest`） |
| AC-3 | xref 与夹具预置引用表一致：func_a 的重定位引用 1 条（R_AARCH64_ABS64）+ 字面命中恰为构造偏移；无值符号（UND）不做启发式扫描 |
| AC-4 | 解析器纯 JVM：模块零 Android import（包结构隔离，`ElfReader` 抽象为界） |
| AC-5 | 大文件纪律：偏移读取不落盘不整载（`ElfSession` 随机访问实现）；报告导出截断如实标注 |
| AC-6 | `bash tools/local_gate.sh --jvm` 31 步全绿（N-DSG-002 起含 route_ui_lint）；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 8. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/elflab/build.gradle.kts` | 新模块（不依赖 core:shell —— 零 shell 纪律的声明性证据） |
| `feature/elflab/.../ElfParser.kt` | ELF32/64 解析内核（纯 JVM） |
| `feature/elflab/.../ElfXref.kt` | 交叉引用查询（纯 JVM，双证据） |
| `feature/elflab/.../ElfLabIo.kt` | Android IO 收口（SAF 随机访问会话 / 报告生成） |
| `feature/elflab/.../ElfLabScreen.kt` | 功能页（四页签 + xref 对话框 + 导出） |
| `feature/elflab/src/test/.../ElfParserTest.kt` | 合成夹具 10 例契约单测 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 45 计数与零权限集合 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线 + `.so` 移交路由 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` / `docs/深渊工具_全仓自检方案.md` | 地标 / 计数 / 登记 |

## 9. 未做事项与待真机验证

1. **ELF32 独立夹具**未做（解析路径与 64 位共享全部分支逻辑；32 位字段偏移已实现，测试覆盖待补一条 32 位合成样本——诚实登记，不虚报覆盖）。
2. **静态符号表 symtab 剥离形态**（strip 后 .so 无 symtab）真机矩阵：只出 dynsym 是常态而非缺陷，页面如实展示两表计数。
3. **真实 .so 样本**：真机上以 `/system/lib64/*.so` 与 App APK 内 `lib/*.so` 验证（大文件 / RELR / 压缩节标注 / dumpsys 时间）。
4. **报告导出真机回归**：CreateDocument 落位与中文名。

## 10. 依据

- 《深渊工具_逆向工具箱对标方案》：M2「数据透视」批次拆单来源；「Native 逆向工程」缺口的内置裁决（§3 迁移矩阵）。
- 仓内先例：`feature/polyglot`（纯 JVM 二进制解析纪律）、`feature/archivelab`（魔数识别 fail-closed）、`N-FM-001`（`.so` 二级路由移交契约）。
