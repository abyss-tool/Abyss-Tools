# FG-2 · GPL 字节数 = 0 · 正式签署材料（2027-01-01）

> 闸门原文（N-NXS-004 §3.1）：「主 APK 与构建依赖图中 GPL 字节数 = 0（含运行时下载再 exec 路径
> 静态扫描）」｜验收产物：`cleanroom-bytescan.json`｜责任：安全＋发布。
> **状态：PENDING**——技术证据与扫描产物随本材料入库；签字前 FG-2 维持未清（不发布归墟能力）。

---

## 1. 判定式

```
FG-2 = PASS ⇔ （主 APK 全部字节中 GPL 家族许可构件的字节数 = 0）
         ∧ （运行时下载后再 exec 的路径经静态扫描无 GPL 可执行字节）
```

- **GPL 家族**：GPL-2.0 / GPL-3.0 / LGPL-2.1 / LGPL-3.0 / AGPL-3.0（含 `or later` 变体）。
- **字节计数口径**：APK 内每个类/资源字节归属其来源构件；无许可或许可不明构件按**非零风险**登记
  （fail-closed——不得因为「大概没问题」记为 0）。
- **非 GPL 弱著佐权（如 MPL 2.0）与带 NOTICE 义务的宽松许可**：不计入 GPL 字节，但**如实列出**
  供负责人裁决是否接受（本材料不替负责人作此裁量）。

## 2. 扫描方法学（可复现）

1. **依赖图解析**：`gradlew :app:dependencies --configuration releaseRuntimeClasspath`
   得到 release 运行时闭包（test/androidTest 依赖不进 release APK，不计字节，另列观察项）。
2. **构件许可分类**：对闭包内每个构件取其 POM `<licenses>`（Gradle 缓存内文件，逐个登记）；
   POM 缺许可字段 → 以该构件官方仓库 LICENSE 实查补齐；仍不明 → 风险登记（非 0 处理）。
3. **APK 字节对账**：release APK（CI `Build & Test` 产物）按构件归字节——dex 类归属
   （Mapping via class name → 构件包名）、资源/so 归属；自研代码字节全部归属本仓（UGRL——非 GPL）。
4. **运行时下载再 exec 路径静态扫描**：全仓静态扫描「下载→落盘→exec/加载执行」链
   （`DexClassLoader` 归口门禁 dcl_guard 既有 + 可执行文件下载面），确认该面全部走
   已审计通道（更新通道 / 插件通道——产物各自经签名校验），无 GPL 可执行字节引入路径。
5. **产物**：`cleanroom-bytescan.json`（schema：逐构件 {group, artifact, version, license,
   bytesInReleaseApk, classification} + 汇总 {gplBytes, riskyBytes, weakCopyleftList}）。

## 3. 字节扫描证据（M7-PROD-GATE v1.2 口径——实际构建产物）

**扫描产物**：`cleanroom-bytescan.json`（与本文件同目录；schema `abyss-cleanroom-bytescan-v2`）。
**扫描对象**：v0.12.250 release APK（30,029,529 字节；SHA-256 `8a10324b…4ddd1`，与 GitHub Release 资产 digest 一致）。
**依赖图**：`releaseRuntimeClasspath` 图解析——**221 个模块构件 / 152 个实际 AAR·JAR 文件（逐个 SHA-256）/ 1,900 条依赖边 / 61 个项目内模块**。
**字节归属**：6 个 dex 共 55,515 个类、1,232 个 zip 条目 **100% 归属**（0 未归属、0 歧义）；各来源字节之和与文件大小精确恒等。
**结果**：GPL 家族构件 **0**、`gplBytes = 0`；许可未分类构件 **0**；风险字节 **0**。
（DL-029 v1.1 的「144 构件全量分类、构造性判定」口径已被本实产物扫描取代。）

| 分类 | 构件（主干；全表见产物） | 许可 | 判定 |
|---|---|---|---|
| 宽松（Apache 系） | AndroidX 全家族 / Compose / Material / Kotlin 标准库与协程·序列化 / OkHttp / Okio / Guava（android）/ ZXing / Apache Commons / Haze / Google Auto Service annotations | Apache-2.0 | 非 GPL |
| 宽松（MIT 系） | Shizuku api / provider / aidl / shared；Dhizuku-API（**v1.1 误记为「Apache 系」，以 POM 为准更正为 MIT**） | MIT | 非 GPL |
| 宽松（公有领域型） | net.i2p.crypto:eddsa（CC0 1.0）/ org.tukaani:xz（0BSD） | CC0 / 0BSD | 非 GPL |
| **弱著佐权（非 GPL）** | **org.mozilla:rhino 1.9.3**（估算 1,489,411 字节）；另 OkHttp 携带的 public suffix 列表（MPL 2.0 数据，41,394 字节） | **MPL 2.0** | **非 GPL——文件级弱著佐权；是否接受内置由负责人裁决** |
| POM 无许可段的构件 | Guava ×3 / ZXing / Google Auto Service / Apache Commons ×4 | 经 Maven **父 POM** 继承声明为 Apache-2.0（机器可核） | 非 GPL |
| 本仓自研 | 61 模块 | UGRL v1.0 | 非 GPL |
| vendored | vendor:backdrop | Apache-2.0（`vendor/backdrop/LICENSE`） | 非 GPL |

**M7 批增量事实（延续 DL-028 口径）**：M7 无线协议栈 + AndroidKeyStore 迁移零新增第三方代码 / AAR / jar / so。

## 4. 结论框架（签署时二选一）

- ☐ **PASS**：`cleanroom-bytescan.json`（v2）`gplBytes == 0 ∧ riskyBytes == 0`，归属覆盖 100%，许可基线无漂移，
  且弱著佐权清单（Rhino）经负责人确认接受 → FG-2 清。
- ☐ **FAIL**：任一构件 GPL 家族 / 风险字节 > 0 → 处置（替换构件 / 隔离 / 移除）后重扫重签。

> 复核命令：`python3 tools/cleanroom_bytescan.py --apk <release.apk> --classpath <classpath.json> --baseline tools/cleanroom_bytescan_baseline.json`
> （导出闭包：`./gradlew --init-script tools/cleanroom/runtime_classpath_dump.init.gradle -q :app:abyssDumpReleaseRuntimeClasspath`）。
> 详见 `../M7-PROD-GATE/FG-2_全量字节扫描报告.md`。

## 5. 签署栏

- 扫描产物核对：`cleanroom-bytescan.json`（签署时附 commit 锚点）：____________________
- 裁决：☐ PASS　☐ FAIL（处置方案：____________________）
- 安全侧签署：____________________　日期：__________
- 发布侧签署：____________________　日期：__________

> 未签署前 FG-2 = **PENDING**。若「运行时下载再 exec」面出现新增通道（新插件仓 / 新更新渠道），
> 本扫描须随批重跑（FG-2 是状态闸门，不是一次性闸门）。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2027-01-01 | 首版（DL-029 工作包 C）：判定式 + 方法学 + 依赖面清单（许可分类待机械扫描回填）+ 签署栏 |
| 1.1 | 2027-01-01 | 机械扫描完成回填：144 构件全量分类（GPL 族 0 / MPL 1 / POM 无段 9 项按官方仓库补判）→ `cleanroom-bytescan.json` 产物入库；gplBytes = 0 技术判定成立——**签字仍归安全+发布，FG-2 维持 PENDING** |
| 1.2 | 2027-01-02 | M7-PROD-GATE：**扫描升级为实际构建产物的字节级归属**（v0.12.250 release APK：55,515 dex 类 / 1,232 条目 100% 归属，GPL 家族 0，未分类 0）；`cleanroom-bytescan.json` 升级为 schema v2；构件口径更正为 221 模块 / 152 文件；Shizuku / Dhizuku 许可更正为 MIT（POM）；工具 `tools/cleanroom_bytescan.py` + 许可基线 + CI 作业入库；详见 `../M7-PROD-GATE/FG-2_全量字节扫描报告.md`；**签字仍归安全 + 发布，FG-2 维持 PENDING** |
