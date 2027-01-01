# FEAT-047 · Polyglot 生成器（高级实验性）

> 深渊工具 Abyss Tools · 软件规格说明书（功能）  
> 状态：**已实现（P0）** ｜ 优先级：**P2** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.67 / versionCode 236** ｜ 编制日期：**2026-12-14**

| 项 | 值 |
| --- | --- |
| 规格编号 | `FEAT-047` |
| 所属域 | 功能 |
| 承载形态 | 主壳内置 |
| 当前状态 | 已实现（P0） |
| 优先级 / 里程碑 | P2 / M2 |
| 组织与基线 | abyss-tool 组织仓库；v0.12.67 / versionCode 236 |
| 标签 | Polyglot · 分级白名单 · ZIP 偏移修正 · 双轨检测 |

## 1. 目标与范围

把一张图片 / 一份 PDF 作为宿主，把 ZIP / JAR / APK 作为附加载体，生成「宿主可正常打开、改后缀或换 ZIP 工具可解」的分层产物。核心承诺是**有严格格式兼容边界的分层工具**，不是「任意格式任意组合」。

P0 范围：可靠宿主 PNG / JPEG / GIF / PDF，附加载体 ZIP / JAR / APK；有条件宿主 BMP / WebP / WAV（用于覆盖 RIFF `ckSize` 不回写规则）。EXE / DLL / ELF 作宿主一律拦截。

## 2. 分级白名单

| 等级 | 组合 | 规则 |
| --- | --- | --- |
| 可靠 | PNG / JPEG / GIF / PDF + ZIP 类载体 | 宿主在前 + 流式追加 + 强制偏移修正；宿主结束标记在 `[0, hostLen)` 内完整 |
| 有条件 | BMP / WebP / WAV + ZIP 类载体 | 依赖接收方解析器对「声明范围外附加数据」的容忍；生成前二次确认 |
| 不推荐 | PNG + GIF、先 ZIP 后 PNG、EXE 系宿主 | 偏移 0 冲突 / 宿主不可预览不可执行 / 抬高安全软件标记概率，界面直接拦截并解释原因 |

## 3. 核心算法

### 3.1 拼接

主格式字节在前，附加格式字节在后，顺序不可交换。逐段用 64 KiB 固定缓冲顺序写入 `cacheDir/polyglot/`，记录 `hostLen` 供交叉校验与宿主区段定位使用，禁止整文件读入内存。

### 3.2 偏移修正

ZIP 从尾部倒扫 EOCD（`PK\x05\x06`），按 1 字节步进搜索并校验 `commentLen`；取中央目录偏移与实际物理位置之差 `prefix = actualCdPos - recordedCdOffset`，对每条中央目录项的 `+42` 本地头偏移与 EOCD `+16` 中央目录偏移写入 `+prefix`，再逐条跳验本地头签名。

硬约束：

- 首版检测到 ZIP64 locator、`0xFFFFFFFF` 占位字段或文件超限即中止生成，不做 extra `0x0001` 穿透修正。
- `hostLen` 只用于交叉校验（误差超过 1 MiB 判异常），实际修正量以 `prefix` 为准。
- 修正后必须无 `extra bytes at beginning` 警告，不能依赖 `ZipFile` 的读取时前缀补偿。

### 3.3 RIFF 宿主

WebP / WAV 的 `ckSize` 界定 RIFF 容器边界，必须保持宿主原值不变，禁止回写为产物总长度减 8；导入时校验 `ckSize == hostLen - 8`。严格校验器报「存在附加数据」属预期现象，写入验证环境说明。

### 3.4 双轨检测

- 宿主轨：偏移 0 魔数 + `[0, hostLen)` 区段内结束标记（PNG IEND / JPEG EOI / GIF trailer / PDF `%%EOF` / RIFF `ckSize`）。绝不读取产物末尾判定宿主。
- ZIP 轨：EOCD → 中央目录 → 逐条本地头签名 + 条目数 / 目录长度自洽。

两轨分别给结论，措辞统一为「按 X 类解析器可打开」，不承诺绝对有效。

## 4. UI 状态机

1. 选择主格式与附加格式，实时展示等级徽章（可靠 / 有条件 / 不推荐）+ 原因 + 验证环境；徽章旁提供说明气泡。
2. 选择宿主文件与附加文件（SAF，持久化读权限）。
3. 生成拆为三个 UI 状态：**拼接中 → ZIP 偏移修正中 → 有效性检测中**。
4. 失败时展示阶段与原因，提供「查看原因」与「重新选择」。
5. 成功后展示双轨结论、文件大小、验证环境与风险说明，提供「以主格式打开」与「以附加格式分享」。

## 5. 安全与合规

- 仅处理用户主动导入的文件；界面明示「产物可能被安全软件标记，请勿用于绕过检测」。
- 不提供规避校验、伪装 MIME、批量分发能力；EXE 系宿主直接拦截。
- 缓存产物在下次进入页面时清理；会话失败即删除，不长期留存原始文件。
- 分享主动设置 MIME + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION`，不依赖扩展名猜测。

## 6. 验收标准

| 用例 | 期望 |
| --- | --- |
| PNG + ZIP 生成后以 `.png` 打开 | 宿主区段 IEND 完整，图库可显示 |
| 同一产物用 `ZipFile` 打开 | 条目完整可解，偏移已修正 |
| 含注释 ZIP | 倒扫 EOCD 并按 commentLen 正确定位中央目录 |
| ZIP64 / 超大产物 | 中止生成、无产物输出 |
| WAV / WebP + ZIP | 偏移 `0x04` 的 `ckSize` 与宿主源一致 |
| 未修正偏移的产物 | 检测阶段判失败，不进入结果页 |

## 7. 实现锚点

- `feature/polyglot/src/main/kotlin/com/abyss/tools/feature/polyglot/PolyglotEngine.kt`：拼接 / 偏移修正 / 双轨检测内核（纯 JVM 可单测）。
- `feature/polyglot/src/main/kotlin/com/abyss/tools/feature/polyglot/PolyglotScreen.kt`：三段式 UI 状态机与结果页。
- `feature/polyglot/src/test/kotlin/com/abyss/tools/feature/polyglot/PolyglotEngineTest.kt`：偏移修正 / ZIP64 拒绝 / RIFF ckSize / 双轨检测用例。

## 8. 边界与未做

- 首版不支持 ZIP64 / 超过 4 GiB 的产物，检测到即中止。
- 首版不实现 IDAT 注入方案，PNG 采用「追加 + 偏移修正」。
- MP3 / MP4 / FLAC / OGG 等依赖解码器的宿主暂不开放生成入口。
- 验证环境基线（Android 版本 / 查看器 / 解压工具版本）由后续版本维护更新。
