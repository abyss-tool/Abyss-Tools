# FG-2 · 全量字节扫描报告（M7-PROD-GATE，2027-01-02）

> 阶段：《M7-PROD-GATE 生产准入剩余条件关闭阶段》——工作包 C（FG-2）。
> **状态：技术判定 PASS；FG-2 闸门整体仍为 PENDING**（签字归安全侧 + 发布侧，见文末签署栏与
> 《FG-2_GPL字节扫描签署材料.md》v1.3）。本报告是技术证据，不是法务或签署结论。
> 基线：GitHub main `1fa720d5` = **v0.12.250 / versionCode 419**（API 实查，2027-01-02）。

---

## 1. 本报告取代什么

DL-029 工作包 C 的 `cleanroom-bytescan.json`（schema v1）以 `gradlew :app:dependencies` 的
依赖声明为依据做**构造性判定**（「闭包 144 构件全部非 GPL ⇒ gplBytes = 0」），没有对构建产物
本身做字节归属，也没有可复跑的扫描工具入库。本阶段按授权书要求把它升级为**基于实际构建产物与
完整依赖数据**的证据：

| 项 | v1（DL-029） | v2（本阶段） |
|---|---|---|
| 扫描对象 | 依赖声明文本 | **实际发布产物** `abyss-tools-v0.12.250.apk`（30,029,529 字节，GitHub Release 资产 digest 与本地 SHA-256 一致：`8a10324b…4ddd1`） |
| 依赖图 | `--configuration releaseRuntimeClasspath` 文本 | `resolutionResult` 图解析：**221 模块构件 / 1,900 条边 / 61 个项目内模块**，实际解析出的 **152 个 AAR/JAR 文件逐个登记 SHA-256** |
| 字节归属 | 无 | 6 个 dex 共 **55,515 个类**逐类归属；1,232 个 zip 条目逐条归属；**0 未归属、0 歧义** |
| 许可证据 | POM + 人工补判 | init script 向仓库逐模块取得的 **223 份 POM**（152 份自身 + 9 父 POM + 62 KMP 根 POM；每份登记 SHA-256，读取前校验 SHA-256 与路径，被拒即 FAIL 且不回退缓存）；缺段按构件内嵌 LICENSE → 证据表；仍不明计风险字节（fail-closed） |
| 工具 | 无（一次性脚本） | `tools/cleanroom_bytescan.py`（归属与判定）+ `tools/cleanroom_license.py`（许可判定与证据解析；自测 + 变异验证）+ CI 作业 `Cleanroom bytescan (FG-2)` |
| 漂移防护 | 无 | 许可基线 `tools/cleanroom_bytescan_baseline.json`（152 构件）；新增构件 / 家族变化即 CI 红灯 |

## 2. 判定式（不变）

```
FG-2(技术) = PASS ⇔ GPL 家族构件字节 = 0
                ∧ 无许可未分类构件
                ∧ dex 类与 zip 条目归属覆盖 100%（无未归属 / 无歧义）
                ∧ 禁入类前缀（compileOnly 桩）0 命中
                ∧ 许可基线无漂移
```

GPL 家族 = GPL-2.0 / GPL-3.0 / LGPL-2.0 / LGPL-2.1 / LGPL-3.0 / AGPL-1.0 / AGPL-3.0（含 or-later 变体）。
弱著佐权（MPL 2.0 等）不计入 GPL 字节，但必须如实列出供负责人裁决。

## 3. 结果

| 判据 | 结果 |
|---|---|
| GPL 家族构件 | **0** |
| GPL 字节数 | **0** |
| 许可未分类构件 | **0**（152/152 均有证据：143 个自身 POM `<licenses>`，9 个经父 POM 继承——Apache Commons ×4 经 `org.apache:apache:35`，Guava ×3 经 `guava-parent`，ZXing 经 `zxing-parent`，Auto Service 经 `auto-service-aggregator`） |
| 弱著佐权构件 | **1**：`org.mozilla:rhino:1.9.3`（MPL 2.0） |
| dex 类归属 | 55,515 / 55,515（**0 未归属**） |
| zip 条目归属 | 1,232 / 1,232（**0 未归属、0 歧义**） |
| 禁入类前缀 `de/robv/android/xposed/` | 0 命中（compileOnly 桩未进发行包，实证） |
| 许可基线漂移 | 0 |
| **技术判定** | **PASS** |

### 3.1 字节归属（按许可家族；dex 共享表按自有字节比例摊分）

| 来源 | 许可家族 | 类数 | dex 自有字节 | dex 共享摊分 | 资源 / XML / 原生库 | APK 内估算总字节 |
|---|---|---|---|---|---|---|
| 第三方构件（宽松） | Apache-2.0 / MIT / CC0 / 0BSD | 39,928 | 32,612,275 | 29,824,630 | 1,140,281 | 63,577,186 |
| 第三方构件（弱著佐权） | MPL 2.0（Rhino） | 1,308 | 870,527 | 543,137 | 75,747 | 1,489,411 |
| 本仓自研（61 模块） | UGRL v1.0 | 14,031 | 10,574,892 | 8,682,842 | 1,259,491 | 20,517,225 |
| vendored `vendor:backdrop` | Apache-2.0 | 76 | 50,741 | 37,914 | 0 | 88,655 |
| 构建生成（R 类 170 / KSP 2） | AGP / androidx.appfunctions 编译器生成（其余 96 个库包名下的 R 类已归入对应构件） | 172 | 80,831 | 66,791 | — | 147,622 |
| 构建生成（非类） | `resources.arsc` 1,726,916 + `AndroidManifest.xml` 36,400 + AGP 元数据 23,530 | — | — | — | 1,786,846 | 1,786,846 |
| **合计** | | **55,515** | | | | **87,606,945 = APK 原始字节总量（精确恒等）** |

字节口径：dex 自有字节 = `class_def` + `class_data` + `code_item` + 静态值 + 注解的**估算值**；共享表（字符串 /
类型 / 原型 / id 表 / 头 / map）= 文件大小 − Σ自有，按各类自有字节比例摊分——因此**同一 dex 内各来源之和恒等于
文件大小**（已校验：83,344,580 字节，6 个 dex 全部成立）。D8 脱糖生成的 7,294 个合成类（`$$ExternalSyntheticLambda*`、
`-IA`、`-CC`）按基类归属并单独计数。

**方法学限制（如实声明，独立复审 P2-8 / P3-9）**：
1. 逐类自有字节是估算：带 `tries` 的 `code_item` 多计约 8 字节、共享注解项按引用重复计、`catch_handler_list` 漏计——
   独立复审按 dex `map_list` 估算自有段上界约低 2%；**精确恒等只对各来源合计与文件大小成立**，单来源数字请按 ±2% 读。
2. 「本仓自研」按包名前缀（`com.abyss.tools.*` / `com.abyss.plugin.*`，与 53 个模块 namespace 一致）归属：
   **被复制进自有包名的第三方源码会被记为自研**——本扫描证明的是**产物的来源构成**（哪些字节来自哪个构件文件），
   不是源码相似度；源码级净室核查仍由净室台账（FG-5）与代码审查承担。
3. 许可按构件（非按文件）判定；同一构件内多许可文件（如 Rhino 内含的 MPL 与其它许可文件）只反映构件级声明。
4. **许可证据首选 init script 向仓库取得的 POM，而不是某台机器的 Gradle 缓存目录。** CI 首跑（run 53273804749）在
   runner 上 152/152 模块都查不到缓存里的 POM，扫描器退到构件内嵌 LICENSE 文本——同一基线、同版本产物（CI 构建的
   `app-release.apk` SHA `ccd0d2cc…` 与发布资产 `8a10324b…` 字节数 / 条目数 / 逐构件归属数字相同，字节不同），
   本地 PASS、CI 却报 152 条「许可漂移」+ 59 个未分类。这是证据定位缺陷，不是许可变化。根因已在后续 CI 运行的
   runner 诊断中闭合：**Gradle 默认只取 `.module` 元数据，不会主动下载 POM**——runner 缓存里的 223 份 POM 正是
   init script 用 `<坐标>@pom` 取下来的（本地缓存之所以有 POM，是别的工具早先取过），与 HOME / 缓存布局无关。
   修正：init script 用分离配置逐模块向仓库取 `<坐标>@pom`，沿 `<parent>` 链（≤3 级）与 KMP 根模块（`-android` /
   `-jvm` / `-java8`）补取，落在导出 JSON 同目录的 `poms/<sha256>.xml`（v0.12.250：223 份 = 152 自身 + 9 父 POM +
   62 KMP 根 POM；1 份根 POM `org.jetbrains.kotlinx:kotlinx-coroutines:1.11.0` 仓库不提供独立 POM 工件，如实登记于
   `auxPomsWithoutEvidence`，不影响任何构件分类）。扫描器对索引逐条校验 SHA-256 与路径（必须为 `poms/` 下的相对路径、
   非符号链接）；**被拒条目不回退 Gradle 缓存、列入 `pomEvidenceRejected` 并使判定 FAIL**（独立复审 R1）；只有索引里
   没有记录的坐标才允许回退缓存，并单独计为 `*-cache`。输出 `licenseSources` 分布（本次：自身 POM 143、父 POM 9、
   缓存 / 内嵌 / 证据表 0）。POM 文件不入库（CI 每次作为工件上传），入库的是证据集合指纹 `pomEvidenceSha256`
   （见摘要 JSON）；该指纹钉住的是「JSON 记录 ↔ 证据文件」的自洽，POM 内容本身的真实性由许可基线漂移与 GPL 家族
   判定兜底（同时改文件与 JSON 的 SHA 会表现为漂移 → FAIL）。

### 3.2 唯一的弱著佐权构件：Rhino

`org.mozilla:rhino:1.9.3`（`:core:anur` 的 anurjs 脚本引擎）为 **MPL 2.0 文件级弱著佐权**——不触发 FG-2 的
GPL 字节判据；是否接受其内置由负责人裁决（DL-029 FG-2 材料 v1.1 既有口径）。MPL 2.0 §3.2 要求告知接收者
如何获取源码：本仓以未修改的官方 jar 分发，源码指针已登记于 `docs/THIRD_PARTY_NOTICES.md`。
另有一项**数据**随 OkHttp 分发：`okhttp3/internal/publicsuffix/publicsuffixes.gz`（Mozilla Public Suffix
List，MPL 2.0）——非代码，同页登记。

### 3.3 原生库

APK 仅含一个原生库 `libandroidx.graphics.path.so`（4 个 ABI，共 35,592 字节），内容哈希回溯到
`androidx.graphics:graphics-path:1.1.0` 的 `jni/<abi>/` 条目（Apache-2.0）。无其他 `.so`。

## 4. 可复现与可复核

```bash
# 1) 导出 release 运行时闭包（Gradle init script，零编译，不改任何构建脚本；同时取得许可证据 POM → poms/）
ABYSS_CLASSPATH_OUT=build/cleanroom/classpath.json \
  ./gradlew --init-script tools/cleanroom/runtime_classpath_dump.init.gradle \
            -q :app:abyssDumpReleaseRuntimeClasspath
# 2) 扫描 + 许可基线比对
python3 tools/cleanroom_bytescan.py \
  --apk app/build/outputs/apk/release/app-release.apk \
  --classpath build/cleanroom/classpath.json \
  --baseline tools/cleanroom_bytescan_baseline.json --check
# 3) 自测
python3 tools/cleanroom_bytescan.py --self-test
```

- 机器可读产物（验收产物名不变）：`docs/implementation/M7/DL-029_FG签署材料/cleanroom-bytescan.json`
  （schema `abyss-cleanroom-bytescan-v2`，每条含构件坐标 / 文件 SHA-256 / 许可 / 许可证据 / dex 类数 / 估算字节）。
- 依赖图摘要：`releaseRuntimeClasspath-summary.json`（同目录；221 模块 + 152 文件 SHA-256 + 边表 SHA-256 + POM 证据集合 SHA-256）。
- 机器生成报告：`FG-2_全量字节扫描报告_机器生成.md`（同目录，逐构件表；完整依赖图 `releaseRuntimeClasspath.json` 不入库，由 CI 每次重算，入库件为其摘要）。
- 扫描器退出码为 fail-closed：判定不是 PASS 一律退出 1（含仅 dex 类未归属、风险字节 > 0、许可证据被拒）；`--check` 只是显式写法（给出 `--baseline` 即比对基线）。

## 5. 工具有效性验证（证明扫描不是空转）

| 验证 | 构造 | 期望 | 实测 |
|---|---|---|---|
| 自测 | 许可分类（含 CC-BY-SA / NC / ND、BSD-4-Clause、MIT+GPL 双许可均 fail-closed）/ 极小 dex 解析 / arsc 容错 / 基线漂移（家族 + 许可名）/ 归属函数 / 判定式（纯类缺席、风险字节）/ POM 证据索引（SHA-256 不符、文件缺失、`..`、绝对路径、符号链接、缺 SHA 一律被拒且不回退缓存；无记录坐标回退缓存并标 `pom-cache`；父 POM 经索引）| 全过 | PASS（0 failures） |
| 变异 M1 | 在依赖图中注入一个 POM 声明 GPL-3.0 的构件 | FAIL，gplBytes > 0 | **FAIL，gpl=1，gplBytes=63,729** |
| 变异 M2 | 从依赖图抽走 OkHttp（带资源文件） | 其 320 个类无法归属 → FAIL | **FAIL，未归属类 320** |
| 变异 M2b（复审 P1-2 回归钉） | 从依赖图抽走 `guava:failureaccess`（**纯类 jar，无资源文件**） | 仅 dex 类未归属也必须 FAIL、退出码 1 | **FAIL，未归属类 2，退出码 1** |
| 变异 M3 | 把 `okhttp3/` 加入禁入前缀 | 禁入命中 → FAIL | **FAIL** |
| 对照 | 原始输入 | PASS，退出码 0 | **PASS** |
| 基线负例 | 基线删一构件 + 把 Rhino 改记宽松 | 漂移 2 条 → 退出码 1 | **漂移 2，退出码 1** |
| 证据缺席（CI 首跑回归钉） | `--gradle-cache` 指向不存在的目录（复现 runner 上无缓存 POM 的形态） | 许可证据来自 init script 取得的 POM → 仍 PASS、漂移 0 | **PASS，漂移 0，pomEvidence 223/223，licenseSource = {pom 143, parent-pom 9}，cacheSourced 0** |
| 证据被拒（独立复审 R1） | 篡改索引中 Rhino 的 POM 文件（追加 1 行），**且 Gradle 缓存里保留同坐标 POM 副本** | 不得用缓存副本「续命」→ FAIL | **FAIL，pomEvidence 222/223，rejected 1（sha256 mismatch），退出码 1** |
| 证据目录整体缺失 | 删除 `poms/` 且缓存目录不存在 | 退到内嵌 LICENSE → 未分类 / 漂移 → FAIL | **FAIL（独立复审复现：unclassified 59、漂移 152，与 CI 首跑一致）** |

## 6. CI 自动复查

`ci.yml` 新增作业 **`Cleanroom bytescan (FG-2)`**（`needs: build`；**按仓库铁律以独立门禁 PR 交付**，合并与首次运行结果见《自动化条件关闭报告.md》）：下载 Build & Test 产出的 release APK →
自测 → 导出运行时闭包 → 扫描 + 基线比对（`--check`）→ 报告写入作业摘要、JSON / Markdown 作为
`abyss-cleanroom-bytescan` 工件上传（含当次使用的 POM 证据 `poms/`）。任一判据不满足或基线漂移即红。
**新引入依赖须先审阅许可再更新基线**（基线文件本身是评审面）。本作业只读产物，不触碰任何签名 secret。
作业判定行附带 `licenseSource` 分布与 `pomEvidence n/declared rejected cacheSourced`：rejected > 0 = 证据被改（FAIL）；
pomEvidence = 0 = 证据没拿到——都不能读作许可变化；扫描器会同时打印 WARNING。首次运行（红，证据定位缺陷）、修正后
复跑、以及**门禁首次真实检出**（并入 main 后报 `io.github.iamr0s:Dhizuku-API` 2.8.0 → 2.9.0 漂移——负责人 #514
Dependabot 递增；审阅 2.9.0 的 POM 许可仍为 MIT 后更新基线，run 53286329053 → 53288836970）均见
《自动化条件关闭报告.md》§2。许可基线 `tools/cleanroom_bytescan_baseline.json` 现登记 Dhizuku-API 2.9.0；本报告
§3 的数字仍对应 v0.12.250 发布资产（Dhizuku 2.8.0），不是当前 main 构建。

## 7. 运行时「下载后再执行」面（闸门判据第二分句）

对 APK 字节的扫描不能覆盖「运行时下载再 exec」路径，该面维持既有静态门禁 `tools/dcl_guard.py`
（R1～R6：DexClassLoader/PathClassLoader 构造点只许出现在 `core/plugin/**` 且必须带摘要 + 签名校验、
禁外部存储、禁远程 URL 直接加载、内部存储断言；本地门禁第 7 步）与通道签名校验（更新通道 / 插件通道 /
模块仓库各自验签）。本阶段新增一项**须在 FG-1 解释中覆盖**的事实：FEAT-037「深渊agent 置顶直达」在运行时
从上游 `Ultra-Guru/Android-Guru-Agent-Release` 的官方 Releases（经第三方镜像 ghfast / ghproxy / gh-proxy）
下载姊妹项目 APK 并经 `ApkInstallGateway` 安装（sha256 与清单强校验）。该路径**不把任何上游字节并入本仓
产物**（字节扫描 0 上游类），但它是一条「运行时获取上游发行物」的通道——FG-1 草稿已把「该通道是否落入
§3(a) 的转发 / 镜像」列为第二个待解释问题。

## 8. 与既有材料的事实出入（本阶段更正）

| 既有表述（DL-029 FG-2 材料 v1.1） | 实查 | 处置 |
|---|---|---|
| 「144 构件全量逐条分类」 | 221 模块构件 / 152 文件（KMP 根模块与 `-android` 变体、BOM 平台件口径不同） | 材料升级 v1.2，引用 v2 产物 |
| 「Shizuku api / provider；Dhizuku-API：Apache 系宽松许可」 | 两者 POM 均为 **MIT License** | 材料更正；`THIRD_PARTY_NOTICES.md` 登记 MIT |
| 「POM 无许可段（9 项）按官方仓库补判」 | 9 项全部经 **Maven 父 POM** 继承取得 Apache-2.0 声明（机器可核） | 证据升级为父 POM 路径 |

## 9. 签署栏（FG-2 = PENDING）

- 扫描产物核对：`cleanroom-bytescan.json`（schema v2，APK `8a10324b…4ddd1`，基线 0 漂移）：
  ☐ 一致　☐ 有出入（__________）
- 弱著佐权清单处置：☐ 接受 Rhino（MPL 2.0）内置　☐ 不接受（处置：__________）
- 裁决：☐ **FG-2 PASS**　☐ **FG-2 FAIL**（处置方案：__________）
- 安全侧签署：____________________　日期：__________
- 发布侧签署：____________________　日期：__________

> 未签署前 FG-2 = **PENDING**。技术判定 PASS 不是闸门通过。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.4 | 2027-01-02 | 根因闭合（Gradle 默认不下载 POM）；登记门禁首次真实漂移检出（Dhizuku-API 2.9.0，MIT 不变，基线已审阅更新）；§3 数字对应 v0.12.250 资产的口径说明 |
| 1.3 | 2027-01-02 | 独立复审（PASS WITH CONDITIONS）修正：被拒证据不回退缓存并 FAIL、路径 / 符号链接校验、`-ktx` 不再当 KMP 变体、抓取失败如实登记、工具拆出 `cleanroom_license.py`；措辞更正（产物 SHA 不同、钉住范围）；数字不变 |
| 1.2 | 2027-01-02 | CI 首跑红灯根因修正：许可证据改为 init script 向仓库取得的 POM（223 份，SHA-256 钉住），不再依赖 Gradle 缓存布局；补「证据缺席」回归钉；数字不变 |
| 1.1 | 2027-01-02 | 独立复审（PASS WITH CONDITIONS）修正：R 类按库包名归属刷新数字、补方法学限制、M2b 回归钉、CI 作业改为「独立门禁 PR」表述 |
| 1.0 | 2027-01-02 | M7-PROD-GATE：v2 实产物字节扫描（v0.12.250）+ 工具 + 基线 + 变异验证；FG-2 维持 PENDING |
