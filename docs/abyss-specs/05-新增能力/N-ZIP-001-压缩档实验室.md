# N-ZIP-001 · 压缩档实验室

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:archivelab` 模块 + `:app` 装配，纯 JVM 安全闸与读写内核可单测）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `2ad4b491`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-ZIP-001` |
| 所属域 | 05-新增能力（数据与备份域 · 压缩档解压与压缩） |
| 当前状态 | 已实现 · 待真机回归（安全闸 / 读写内核 / 功能页 / 双壳接线 / 工具目录登记已落库，55 例 JVM 单测通过；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `05862bb0`；`AppInfo.kt` = `0.12.125 / 294`；`SPEC-INDEX.md` 登记 383 份（含本规格） |
| 关联规格 | `ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 边界）、`FEAT-039`（权限矩阵 · 本工具零能力门槛）、`SHL-009`（V2 禁静默吞错）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退）、`ARC-006`（业务页零硬编码色彩）、`FEAT-047`（Polyglot 生成器 · 同域的本地文件工具先例） |
| 标签 | zip · 7z · tar · tar.gz · tar.xz · gzip · Zip Slip · 解压炸弹 · 密码 zip · SAF |

---

## 0. 结论先行

- **一句话**：把「在手机上安全地解压与压缩」做成深渊工具的第 50 个 Gradle 模块 `:feature:archivelab`：纯 JVM 内核（魔数嗅探 / 条目安全闸 / 解压预算账本 / 六种格式的读写编排）+ 功能页（SAF 选档，零权限，解压与压缩两个页签），注册进工具目录「数据与备份」域，零能力门槛。
- **安全是契约而不是附加项（fail-closed）**：解压前对整份条目清单做一次判定，任一条目名含 `..` 路径段、以 `/` 开头、含反斜杠或规范化后落在解压目录之外，**整档拒绝**（不是跳过该条目）；条目数、单条目解压体积、解压总体积、压缩比四道上限任一超限即拒绝；压缩包头部声明的大小不可信，真正写盘的每个字节另由预算账本在运行期兜底；任何失败都清空半成品，绝不留部分结果。
- **依赖只有两个 Apache-2.0 纯 Java 库**：`org.apache.commons:commons-compress` 1.28.0（tar / tar.gz / tar.xz / 7z / gzip 读写）与 `net.lingala.zip4j:zip4j` 2.11.5（带密码的 zip 读写）；xz 解码复用仓库既有的 `org.tukaani:xz`。不引 junrar / 7-Zip-JBinding / zstd-jni，RAR 与 zstd 明示不支持。
- **诚实边界**：加密 7z、分卷、RAR、zstd 不支持，嗅探阶段就给人话原因；解压结果只在本次停留期间有效（临时文件）；密码 zip 使用 AES-256，系统自带的简易解压工具未必打得开；本规格落地只有 JVM 单测与编译验证，**尚未经真机回归**。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 不装第三方解压软件也能打开 zip / 7z / tar 包 | FR-001 / FR-004 |
| U2 | 解压前先看清里面有什么、多大，再决定解不解 | FR-002 |
| U3 | 带密码的 zip 能解 | FR-003 |
| U4 | 从聊天工具收到的压缩包不可信，恶意包不能写坏应用数据 | FR-005 / FR-006 |
| U5 | 解出来的单个文件能直接转发出去 | FR-004 |
| U6 | 把若干文件或整个目录打包成 zip 或 tar.gz，zip 可加密码 | FR-008 / FR-009 |
| U7 | 失败时如实告知原因，不留下半截结果 | FR-011 / §4 |

### 1.2 非目标（范围外，明确不做）

1. **RAR 不支持**：解码需要独立的 RAR 解码栈（junrar）或捆绑原生库的 7-Zip-JBinding（LGPL，体积与 ABI 兼容面成本高）；按本规格的范围裁定不引入。对标对象 ZipXtract 的应用壳是 GPL，不可并入本仓，其 RAR 能力也不随壳继承。嗅探阶段识别 RAR 魔数并说明原因，给出转成 zip 或 7z 的建议；
2. **zstd 不支持**：commons-compress 没有纯 Java 的 zstd 解码器，必须引入 zstd-jni（各 ABI 的原生库，依赖体积大），不引入；同样在嗅探阶段说明原因；
3. **分卷压缩包不支持**（`.z01` / `.part1.rar` 等）：分卷 zip 由 zip4j 如实上报并拒绝；其余分卷形态在嗅探阶段即被拒绝；
4. **加密 7z 不支持**：本规格只承诺带密码的 zip。加密 7z 在读取阶段被拒绝并说明原因，不尝试解密；
5. **裸 xz / bz2 单文件不支持**：只支持 tar.xz；xz 单文件在嗅探阶段说明原因；
6. **不做压缩包编辑**（增删条目 / 重命名 / 浏览内打开）：只做整包解压与整包创建；
7. **不保留权限位、时间戳与稀疏文件语义**：解出的是普通文件；
8. **不申请任何新权限**：SAF（`OpenDocument` / `OpenMultipleDocuments` / `OpenDocumentTree` / `CreateDocument`）+ 应用专属目录 + 统一 `FileProvider`。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 魔数 | 文件开头的签名字节，用于识别真实格式（扩展名可伪造，魔数不可） |
| 条目 | 压缩包内的一个文件 / 目录 / 链接 / 特殊节点 |
| 清单 | 解压前读出的条目列表（名 / 原始大小 / 压缩后大小 / 形态 / 是否加密） |
| 安全闸 | 解压前对整份清单的判定：路径安全 + 四道上限，任一不过即整档拒绝 |
| 预算账本 | 解压过程中对「实际写盘字节」的累计，越界即停 |
| 整档拒绝 | 一个条目不安全即整个压缩包不解压（与「跳过坏条目」相对） |
| 暂存 | 把 SAF 选中的压缩包整包复制到应用专属目录后再解析 |

### 1.4 承载形态裁定

| 候选形态 | 裁定 | 理由 |
| --- | --- | --- |
| 主壳内置（`:feature:archivelab`） | **本规格落地** | 两个宽松许可的纯 Java 库即可覆盖全部诉求，无「自带引擎」要素，`ToolStatus.BUILT_IN` |
| 引擎级插件 | 不采用 | 没有特征库 / 原生引擎，做成插件只增加安装与签名链路成本 |
| 并入「备份迁移」 | 不采用 | 备份迁移是「应用 + 数据」的整包备份，压缩档实验室是通用的压缩档读写与安全闸，交互范式与边界都不同 |

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `core/common/.../background/MpkgContract.kt` | 仓内已有的解压炸弹防护先例（`.mpkg` 解包：条目数 ≤64、单条压缩比、解压总量、路径穿越，一律拒绝）—— 本规格的安全闸与它同向，但上限按通用压缩档放宽到 2000 条目 / 512 MB / 2 GB |
| `feature/polyglot/.../PolyglotIo.kt` | 零权限本地文件工具的 SAF 先例（流式拷贝、显示名查询、`FileProvider` 分享三件套：MIME + `ClipData` + 读权限授予）—— 本规格沿用同一写法 |
| `feature/logcat/.../LogcatScreen.kt` | 零 / 低门槛功能页的注册链与纪律先例（UiState 三态、横幅不静默、双壳接线） |
| `gradle/libs.versions.toml` | 既有 `org.tukaani:xz` 1.12（`core:update` 的 VCDIFF xz 段解码）—— 本规格的 tar.xz 解码复用它，不引新坐标；新增 `commons-compress` 与 `zip4j` 两个条目 |
| `app/src/main/res/xml/file_paths.xml` | 统一 `FileProvider`（authority `com.abyss.tools.fileprovider`）的路径登记处 —— 本规格新增 `files-path archivelab/extract/` |
| `core/common/.../ToolCatalog.kt` | 「数据与备份」域现有「备份迁移」一项，均为零能力门槛 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | SAF 选档与格式识别 | `ActivityResultContracts.OpenDocument()`（`*/*`）；选中的文档先整包暂存到 `filesDir/archivelab/inbox/<批次>/`，再读文件头做魔数判定（zip / 7z / tar / tar.gz / tar.xz / gzip 单文件）；认不出即拒绝，不按扩展名猜 |
| FR-002 | 条目清单 | 解压前列出全部条目的名字 / 原始大小 / 压缩后大小 / 形态 / 是否加密，并汇总条目数与解压总量；读不出大小的条目如实标「大小未知」 |
| FR-003 | 带密码的 zip | 清单阶段不需要密码；存在加密条目时出现密码输入框，解压时交给 zip4j（AES 与 ZipCrypto 都支持）；密码错误整次失败并提示重输 |
| FR-004 | 解压与分享 | 解压到 `filesDir/archivelab/extract/<批次>/`，完成后条目行内出现分享按钮，单个文件经统一 `FileProvider` 以 `ACTION_SEND` 分享 |
| FR-005 | Zip Slip 防护 | 条目名含 `..` 路径段 / 以 `/` 开头 / 含反斜杠 / 含空字符 / 规范化后落在解压目录之外 / 空名 → 整档拒绝并给出带条目名的人话原因 |
| FR-006 | 解压炸弹防护 | 条目数 ≤2000、单条目解压 ≤512 MB、解压总量 ≤2 GB、压缩比 ≤100 倍；任一超限即拒绝；真正写盘时由预算账本按实际字节再判一次 |
| FR-007 | 链接与特殊条目 | 符号链接 / 硬链接 / 设备节点 / FIFO 不写出，如实计数并在结果卡展示 |
| FR-008 | 压缩的来源 | `OpenMultipleDocuments()` 多选文件，或 `OpenDocumentTree()` 选目录（遍历其下全部文件，按文档 id 防环，文件数上限 2000） |
| FR-009 | 压缩格式 | zip（可选 AES-256 密码）或 tar.gz（流式直写，无加密能力）；`CreateDocument` 由用户选择保存位置 |
| FR-010 | 进度与成品体积 | 暂存 / 解压 / 压缩均显示进度与当前文件名；创建完成后显示成品名、体积与文件数 |
| FR-011 | 取消与半成品清理 | 运行中可取消；离开页面即请求停止；任何失败或取消都清空本次解压目录 / 未写完的成品 |
| FR-012 | 工具目录登记与双壳接线 | `ToolCatalog.ID_ARCHIVE_LAB`（零能力门槛）；`AbyssRoot` 与 `PagingTabContent` 的 `when(toolId)` 分支同批接线 |

## 4. 数据契约与 fail-closed

1. **格式判定只认魔数**：zip `50 4B 03 04`（另认空包 `50 4B 05 06` 与跨段 `50 4B 07 08`）、7z `37 7A BC AF 27 1C`、gzip `1F 8B`、xz `FD 37 7A 58 5A 00`、tar 的 `ustar` 在偏移 257；gzip 与 xz 外壳先解出首个 512 字节头块，再区分 tar.gz / tar.xz 与单文件；
2. **条目名判定**（任一命中即整档拒绝，返回结构化原因 `ArchiveEntryGuard.ZipSlipKind`）：`..` 独立路径段 / 以 `/` 开头 / 含反斜杠 / 含空字符 / 规范化后逃出目标目录 / 空名的文件条目；`a/..` 这类规范化后仍在目录内的名字也按规则拒绝，不做化简放行；`./` 这类指向目录自身的目录条目视为空操作；
3. **四道上限**（按清单里的声明值预检）：条目数（含目录）≤2000；单个普通文件 ≤512 MB；普通文件解压总量 ≤2 GB；压缩比（解压后 ÷ 压缩后）≤100 倍。压缩比只对解压后不小于「总量上限 ÷ 条目上限」（约 1.02 MiB）的条目判定：小于该值的条目即使全部入档也撑不破总量上限，下限不削弱防护，只避免误伤小体积高压缩比文件；压缩后体积为 0 的大条目同样按疑似炸弹拒绝；
4. **运行期预算**：清单里的声明大小可以造假，解压时对实际写盘的每个字节记账（单条目与总量两本账），越界的那一批字节不落盘，立即停止并清空解压目录；gzip 单文件没有声明大小，只靠这一道兜底；读清单时必须解出的数据（tar / 7z / gzip 是顺序流）同样记账，超限的压缩包在清单阶段就被拦住；
5. **两遍一致**：读清单与解压是两遍遍历，解压阶段读到的条目必须与判定结果逐条同名，对不上即判为坏档；
6. **写出路径二次断言**：写出前对目标文件取规范化真实路径，不在解压目录内即停止（独立于名字规则的第二道防线）；
7. **链接条目**：tar 的符号链接与硬链接、zip 的 Unix 符号链接条目不写出，计入「已跳过链接」；7z 读取器不解析 Unix 属性位，7z 内的链接条目按普通文件写出（内容是链接目标路径的文本），不会建出链接；
8. **解码内存上限**：xz 与 7z 的解码字典内存上限随运行时堆收紧（不超过最大堆的四分之一，封顶 256 MiB），超出即拒绝，防「声明超大字典」的内存放大；
9. **错误全部上屏**：解析失败、密码错误、超限、空间不足、分享失败、清理失败一律落 `UiState.Error` 或横幅（SHL-009 V2），不存在空 `catch` 与空 `onFailure`；密码只存在于组合态内存（不落盘、不记日志），交给压缩库的字符数组副本在任务结束后抹除。

## 5. 页面结构

```
ArchiveLabHeader（标题 + HUD 返回键右舷镜像）
└─ LazyColumn
   ├─ TabChips（解压 / 压缩）
   ├─ BoundaryCard（能力边界：可解压格式 / 不支持项 / 四道上限 / 临时文件声明）
   ├─ Banner（清理 / 分享等非致命失败的横幅）
   ├─ 解压页签
   │  ├─ SourceCard（压缩包名与体积 + 选择 / 重选）
   │  ├─ UiState 三态：Loading（暂存进度）/ Error / Data
   │  └─ Data
   │     ├─ ArchiveSummaryCard（格式、是否加密、条目数、解压总量、压缩后体积）
   │     ├─ 安全闸未通过 → Banner「已拒绝解压」+ 人话原因（无解压按钮）
   │     ├─ 安全闸通过 → PasswordField（仅加密包）+ ExtractActionCard
   │     │     （解压按钮 / 进度与取消 / 失败与重试 / 完成摘要）
   │     └─ 条目清单（名字、大小、加密标记；解压完成后行内分享按钮）
   └─ 压缩页签
      ├─ CompressSourceCard（已选数量与合计体积 + 选择文件 / 选择目录 / 清空）
      ├─ CompressOptionsCard（zip / tar.gz、密码保护开关与密码框）
      ├─ CreateActionCard（创建按钮 / 进度与取消 / 失败与重试 / 完成摘要）
      └─ 待打包文件清单（可逐个移除）
```

取色与文案纪律：颜色全部走 `MaterialTheme.colorScheme.*`，形状走 `MaterialTheme.shapes.*`；每个 `Text` 显式取色；进度条经 `core:designsystem` 的 `AbyssWavyProgress` / `AbyssLoadingIndicator`；文案用短句与 `，` 分隔，不用长文本标点。

## 6. 测试计划（纯 JVM 单测，55 例）

- `ArchiveFormatSnifferTest`（9 例）：zip 三种签名、7z、`ustar` 偏移（POSIX 与 GNU 两种写法）、gzip 单文件与 tar.gz 的区分、tar.xz 与裸 xz、认不出的文件头、RAR 与 zstd 的专门说明、过短或截断的文件头、扩展名不参与判定；
- `ArchiveEntryGuardTest`（17 例）：正常名字、`..` 路径段、绝对路径、反斜杠、空字符与空名、目录自身空操作、通过判定的名字都落在目标目录内、人话原因与超长名截断、链接条目计数、加密标记、四道上限的越界与恰好边界、小体积高压缩比不误伤、未知大小留给运行期、路径不安全的优先级高于数量超限；
- `ExtractBudgetTest`（6 例）：预算内累计、单条目越界不前进、总量越界、默认上限与规格一致、字节人话化、压缩比人话化；
- `ArchiveLabRoundTripTest`（23 例）：zip / tar / tar.gz / tar.xz / 7z / gzip 的清单与解压往返（含中文条目名与内容）；带密码的 zip（无密码、错密码、正确密码）；gzip 头部文件名沿用与头部文件名含穿越的整档拒绝；加密 7z 的拒绝原因；tar 与 zip 内符号链接条目的跳过与计数；路径穿越压缩包整档拒绝且不留半成品；清单与解压阶段不一致视为坏档；声明大小未知时运行期账本兜底并清理；读清单阶段解出的数据同样过预算账本；取消；进度上报；创建 zip（含密码）与 tar.gz 后可被本工具原样解压；重名加序号；显示名净化；不安全的包内条目名拒绝创建；tar.gz 遇到未知大小直接拒绝。

夹具由 commons-compress 与 zip4j 在临时目录现场生成（与生产代码同一套库），嗅探用的文件头内嵌在测试里。页面组合层按仓库惯例不写 UI 测试；真机回归清单见 §9。

## 7. 落地登记清单（本批次全量改动面）

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:archivelab")`（第 50 个模块） |
| `gradle/libs.versions.toml` | 新增 `commons-compress` 1.28.0 与 `zip4j` 2.11.5（许可与选型理由写在注释里） |
| `feature/archivelab/build.gradle.kts` | 新模块（与 logcat 同构；不依赖 `core:shell`，零 Shizuku） |
| `feature/archivelab/.../ArchiveLabException.kt` | fail-closed 错误载体：稳定 `Code` + 人话原因 + 三方异常翻译 |
| `feature/archivelab/.../ArchiveFormat.kt` | 格式与条目模型 |
| `feature/archivelab/.../ArchiveFormatSniffer.kt` | 魔数嗅探内核 |
| `feature/archivelab/.../ArchiveEntryGuard.kt` | Zip Slip 与四道上限的安全闸 |
| `feature/archivelab/.../ExtractBudget.kt` | 运行期字节账本 |
| `feature/archivelab/.../ByteFormat.kt` | 字节与压缩比人话化 |
| `feature/archivelab/.../ArchiveInspector.kt` | 条目源与清单读取 |
| `feature/archivelab/.../ArchiveExtractor.kt` | 解压编排与半成品清理 |
| `feature/archivelab/.../ArchiveCreator.kt` | zip / tar.gz 创建编排 |
| `feature/archivelab/.../ArchiveLabIo.kt` | Android 侧 IO：SAF 暂存、目录树遍历、`FileProvider` 分享 |
| `feature/archivelab/.../ArchiveLabScreen.kt` | 功能页 |
| `feature/archivelab/src/test/.../` | 4 个测试类 + 夹具，共 55 例 |
| `app/build.gradle.kts` | 依赖登记 |
| `app/src/main/AndroidManifest.xml` | 未动（零新权限、零新组件） |
| `app/src/main/res/xml/file_paths.xml` | `files-path` 新增 `archivelab/extract/` |
| `app/.../AbyssRoot.kt` / `paging/PagingTabContent.kt` | 双壳 when 分支接线 |
| `core/common/.../ToolCatalog.kt` | `ID_ARCHIVE_LAB` + `ToolDef`（数据与备份域，零能力门槛） |
| `core/common/src/test/.../ToolCatalogTest.kt` | 39 计数 + 权限矩阵 map + 零权限封闭集同步 |
| `core/designsystem/.../AbyssIcons.kt` | 未动（复用既有 `folder_zip` 键） |
| `tools/landmarks.txt` | 4 条地标（页面入口 / 嗅探内核 / 安全闸 / 解压编排） |
| `README.md` | 能力全景 + 模块地图 + 计数同步（39 工具 / 47 模块 / 35 功能页） |
| `docs/abyss-specs/SPEC-INDEX.md` | 本规格登记（383 份） |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 尚未经真机验证 | 本批次只有 JVM 单测与编译验证；SAF 在各厂商文件管理器上的行为、分享面板的接收情况、HUD 主题下的排版都待 §9 回归 |
| 暂存复制 | zip4j 与 7z 读取器需要可随机访问的本地文件，SAF 选中的文档会先整包复制到应用专属目录（复制期间显示进度）；空间不足时在复制前拒绝。代价是大包多占一份存储与一次拷贝时间 |
| 解压结果是临时文件 | 解压目录只在本次停留期间有效，离开页面后下次进入时清理；需要保留的文件应当分享或另存 |
| 条目数上限 | 超过 2000 个条目的压缩包与超过 2000 个文件的目录会被拒绝，这是防炸弹的有意取舍 |
| 7z 的压缩比 | 7z 读取器拿不到逐条目的压缩后体积，7z 不做压缩比判定，由单条目与总量上限（含运行期账本）兜底 |
| 7z 内的符号链接 | 无法识别，按普通文件写出（内容是链接目标路径的文本），不会建出链接 |
| 非 UTF-8 文件名的旧 zip | 未置 UTF-8 旗标的旧包按系统默认字符集解码（Android 上是 UTF-8），GBK 等编码的旧包条目名可能乱码；名字仍要过安全闸，不影响路径安全 |
| 同名条目 | zip 允许重名，后者覆盖前者，与多数解压工具一致 |
| 权限位与时间戳 | 解压不保留 Unix 权限位与修改时间；tar.gz 创建时的修改时间取创建时刻 |
| 密码 zip 的兼容性 | 密码 zip 使用 AES-256（WinZip AES），系统自带的简易解压工具未必打得开，需要支持 WinZip AES 的工具（7-Zip 等）；tar.gz 没有加密能力，密码开关如实关闭 |
| 字典内存 | 超大字典的 xz / 7z 在上限处被拒绝，提示所需字典与上限；单次解码的内存占用不超过最大堆的四分之一 |
| 密码输入框的废弃 API | 密码遮罩沿用带 `VisualTransformation` 的输入框写法（Compose 1.13 已列为废弃，替代的新重载尚未在本仓真机验证），在调用点显式说明并登记迁移意向 |
| 依赖体积 | 两个库及其传导依赖（commons-io / commons-codec / commons-lang3，均为 Apache-2.0）的未压缩 jar 合计约 3.0 MB；经 dex 化与压缩后的 APK 增量未实测。此前仓内只有 Android 构建工具链（AGP 的 `sdk-common`）在构建期使用 commons-compress 1.27.1，它不在应用运行时类路径上，本规格是首次把它带进运行时 |

## 9. 真机回归清单（待排期）

1. 六种格式各解一个真实压缩包（zip / 7z / tar / tar.gz / tar.xz / gzip 单文件），核对清单数字与解压内容；
2. 带密码的 zip：AES 与 ZipCrypto 各一，验证无密码、错密码、正确密码三种路径的提示；
3. 恶意样本：含 `../` 条目的 zip 与 tar.gz（整档拒绝、无逃逸文件、解压目录为空）、超 2000 条目的包、高压缩比大文件包；
4. 分享链路：解压后逐个文件分享到微信 / 文件管理器，核对 MIME 与文件名；
5. 压缩：多选文件、选目录（含多级子目录与中文文件名）分别创建 zip 与 tar.gz，再用本工具解回核对；
6. 密码 zip 的创建与在电脑端（7-Zip）用同一密码解开的交叉验证；
7. 进程中取消与解压中途退出页面：确认半成品被清理、再次进入可正常选档；
8. RAR / zstd / 分卷 / 加密 7z 各一个样本，确认给出人话原因且不崩溃；
9. 存储空间不足时的提示（小容量模拟或大包）；
10. HUD 主题（右舷返回键镜像）与 Mono 档下的取色对比度；深色模式下密码框与横幅可读性。
