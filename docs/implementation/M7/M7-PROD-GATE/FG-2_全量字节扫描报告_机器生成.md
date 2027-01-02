# FG-2 全量字节扫描报告（机器生成）

- 扫描时间：2027-01-02T00:00:00Z　工具：`tools/cleanroom_bytescan.py@1.2`
- 产物：`abyss-tools-v0.12.250.apk`（30,029,529 字节；SHA-256 `8a10324be29c016fb80785717d73b1363aa8b0c85424ebdec02c26ccf444ddd1`；versionName 0.12.250 / versionCode 419）
- 依赖图：`releaseRuntimeClasspath`（Gradle 9.3.1）：221 个模块构件 / 152 个实际文件 / 61 个项目内模块 / 1900 条依赖边；来源 `releaseRuntimeClasspath.json（CI 每次重算；入库件为其摘要 releaseRuntimeClasspath-summary.json）`
- 许可来源：init script 向仓库取得的 POM `223` 份（声明 223，被拒 0；证据集合 SHA-256 `22a645b1422ec46b17e03c58b1d5ff2b9c4b3715059460078ac2675876adee91`）；分布 {'parent-pom': 9, 'pom': 143}；缺段按构件内嵌 LICENSE → `tools/cleanroom_license_fallback.json` 证据表；仍不明 = UNCLASSIFIED

## 1. 判定

| 判据 | 结果 |
|---|---|
| GPL 家族构件数 | **0** |
| GPL 字节数（估算，含共享表摊分） | **0** |
| 许可未分类构件 | **0** |
| 未归属条目 | **0**（0 字节） |
| 未归属 dex 类 | **0** |
| 归属歧义（同名资源在多个构件） | **0** 条 |
| 禁入类前缀命中 | **0** |
| 基线漂移 | **0** |
| **技术判定** | **PASS** |

> 技术判定 ≠ 法务签署。FG-2 的最终状态由安全侧 + 发布侧在签署材料上签字后另行记录。

## 2. 字节归属（按许可家族）

| 许可家族 | 构件数 | dex 类数 | dex 自有字节 | dex 共享摊分 | 资源 / XML / 原生库字节 | APK 内估算总字节 |
|---|---|---|---|---|---|---|
| WEAK_COPYLEFT | 1 | 1,308 | 870,527 | 543,137 | 75,747 | 1,489,411 |
| PERMISSIVE | 151 | 39,928 | 32,612,275 | 29,824,630 | 1,140,281 | 63,577,186 |
| OWN（本仓，UGRL v1.0（本仓 LICENSE；非 GPL 家族）） | 61 模块 | 14,031 | 10,574,892 | 8,682,842 | 1,259,491 | 20,517,225 |

字节口径说明：dex 自有字节 = class_def + class_data + code_item + 静态值 + 注解；共享表（字符串 / 类型 / 原型 / id 表 / 头 / map）按各类自有字节比例摊分——同一 dex 内各来源的**自有字节之和 + 共享表 = 该 dex 文件大小**（精确恒等）。

## 3. 弱著佐权构件（非 GPL，如实列出供负责人裁决）

| 构件 | 许可 | 证据 | APK 内估算字节 |
|---|---|---|---|
| `org.mozilla:rhino:1.9.3` | Mozilla Public License, Version 2.0 | POM <licenses> (7ed5ed112af767d5f52f50d2c35cb9650856bbb7618223bdc814dd174b3deaf2.xml) | 1,489,411 |

## 4. 未归属 / 歧义明细

（无未归属条目）

## 5. 构件清单（逐条可追溯）

| 构件 | 文件（SHA-256 前 12） | 许可 | 家族 | 许可证据 | dex 类 | 估算字节 |
|---|---|---|---|---|---|---|
| `androidx.compose.material:material-icons-extended-android:1.7.8` | `material-icons-extended-release.aar` (64e86269f110) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (e1582bfe84d5df59487c3ed2d3399601dc2a16241708ecb6721a25809df8558e.xml) | 11,105 | 22,872,013 |
| `androidx.compose.material3:material3-android:1.5.0` | `material3.aar` (dd1754064381) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (7657336a442c4965a3ce575c484544d2a91b3380afea2bb1213d122275ef6070.xml) | 3,184 | 5,394,275 |
| `androidx.compose.foundation:foundation-android:1.13.1` | `foundation.aar` (e591e63ca950) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5425d933be0341581225620dfbd4a582f4b0fe7a8dabd6d412bfc5efc45b3adf.xml) | 3,192 | 4,025,499 |
| `com.google.guava:guava:32.0.1-android` | `guava-32.0.1-android.jar` (12429ff9ac33) | Apache License, Version 2.0 | PERMISSIVE | POM <parent> com.google.guava:guava-parent:32.0.1-android <licenses> (cddb3a941d71be5e871f39a239ba3bb8883c88c7763d8a3d2d342b09a1d5da30.xml) | 2,006 | 2,778,120 |
| `androidx.compose.ui:ui-android:1.13.1` | `ui.aar` (f87941751555) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (3113c85a95419678d4322a1753ea9f151d68573e41ae9cf9d7e5c2ed6616eef8.xml) | 1,816 | 2,536,921 |
| `org.jetbrains.kotlin:kotlin-stdlib:2.5.0` | `kotlin-stdlib-2.5.0.jar` (6163cdd7e635) | Apache-2.0 | PERMISSIVE | POM <licenses> (973b92508b62cc1571f5aad582a8e1c0702b7fc327ff06c40ba488e0272cb292.xml) | 1,116 | 2,142,629 |
| `com.google.android.material:material:1.14.0` | `material-1.14.0.aar` (19e8fab43df6) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (b8d90c94f010f0205e49074321aa449e663ed2e818f8494e1264b2f2f85c08c8.xml) | 1,405 | 2,094,668 |
| `androidx.compose.runtime:runtime-android:1.13.1` | `runtime.aar` (245e70e0f13d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (bf9cde48e18ac05a3d066a19f7320d5942d14c292d6743b2359a4c7c97ca209c.xml) | 926 | 1,638,209 |
| `org.mozilla:rhino:1.9.3` | `rhino-1.9.3.jar` (9c10e8b14d3b) | Mozilla Public License, Version 2.0 | WEAK_COPYLEFT | POM <licenses> (7ed5ed112af767d5f52f50d2c35cb9650856bbb7618223bdc814dd174b3deaf2.xml) | 1,308 | 1,489,411 |
| `androidx.core:core:1.20.0` | `core-1.20.0.aar` (b1444c654bc7) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (40ea41d18447f53584d9cef62b7ad1e7331563e4703cf61009a104277e270b34.xml) | 1,210 | 1,200,367 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0` | `kotlinx-coroutines-core-jvm-1.11.0.jar` (d1d75aa01dff) | Apache-2.0 | PERMISSIVE | POM <licenses> (dd54b97aa3fab91fc24f5df2916c22be9429a339d2f45b7ff092332f6c19dc39.xml) | 916 | 1,087,441 |
| `org.apache.commons:commons-compress:1.28.0` | `commons-compress-1.28.0.jar` (e15229452184) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (ea297dcd114136e8b8e8b630230d52a76c2fc69f6c5db25d672b1857000728b8.xml) | 756 | 1,031,534 |
| `androidx.collection:collection-jvm:1.6.0` | `collection-jvm-1.6.0.jar` (839fcec14770) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (87a94bb3e8b6a1472f3b0ddc177a9f121ef71aa01e1e30491d1a065b57d70712.xml) | 162 | 847,075 |
| `androidx.appcompat:appcompat:1.7.0` | `appcompat-1.7.0.aar` (67189713b30a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (a57b428f428a9337d7b483a2162a570d4e672bceff411a6465e53e8747506ac3.xml) | 410 | 803,363 |
| `androidx.compose.ui:ui-text-android:1.13.1` | `ui-text.aar` (95c7bf8dfbf5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (23a3a72b1ccfc14ae1f1607f22f3aba03f69f4bff77726de60931421859f61e4.xml) | 544 | 746,179 |
| `androidx.constraintlayout:constraintlayout-core:1.1.1` | `constraintlayout-core-1.1.1.jar` (3c2054328328) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (d0e8276f39aa41ec1f24d357fd6ace2c76723ca0e0711ed6e884e686d6fc86e9.xml) | 258 | 692,650 |
| `org.apache.commons:commons-lang3:3.18.0` | `commons-lang3-3.18.0.jar` (4eeeae8d20c0) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (ea297dcd114136e8b8e8b630230d52a76c2fc69f6c5db25d672b1857000728b8.xml) | 767 | 687,844 |
| `dev.chrisbanes.haze:haze-glass-android:2.3.0` | `haze-glass.aar` (23264d309da8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (79cc2acaf5183cd5d8ff843385626677f47262d8f794a25ab12a147dfbf0cc38.xml) | 386 | 687,675 |
| `androidx.compose.ui:ui-graphics-android:1.13.1` | `ui-graphics.aar` (9e0831152712) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (504ec05b245f5b507249bacd52c4ac63acf3da48c7f1e4eacb4a65b3280715e1.xml) | 397 | 666,238 |
| `com.squareup.okhttp3:okhttp:4.12.1` | `okhttp-4.12.1.jar` (86706f20171c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (d38ed8f1a69f36dd0338a0565c2c26474ee100c9f83d8d9e01af4df77847c339.xml) | 320 | 631,942 |
| `androidx.work:work-runtime:2.12.0` | `work-runtime-2.12.0.aar` (a967c776d2c2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (68544d4ed7062252edc5cbc2540b3e071a31ab045baea017c6684c150d357379.xml) | 594 | 629,656 |
| `com.google.zxing:core:3.6.0` | `core-3.6.0.jar` (79f35eddfe9d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <parent> com.google.zxing:zxing-parent:3.6.0 <licenses> (8042c2adf93fa4e729798fedb444ec1c8bbf37a8054f6d6abb42e1fb86e091a1.xml) | 291 | 588,179 |
| `androidx.compose.foundation:foundation-layout-android:1.13.1` | `foundation-layout.aar` (db923ea4ed38) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (4f7d9b9a8e2c5666af1121708f50761635d68452f184ee9faaea841b618a3bb9.xml) | 478 | 564,687 |
| `androidx.constraintlayout:constraintlayout:2.2.1` | `constraintlayout-2.2.1.aar` (30f8d79b782d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ccccaa27e5658da4734f7e9cd345c1fc4d495bad49c0821279ddba0503dffb91.xml) | 169 | 562,929 |
| `commons-io:commons-io:2.20.0` | `commons-io-2.20.0.jar` (df90bba0fe3c) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (ea297dcd114136e8b8e8b630230d52a76c2fc69f6c5db25d672b1857000728b8.xml) | 732 | 507,372 |
| `commons-codec:commons-codec:1.19.0` | `commons-codec-1.19.0.jar` (5c3881e4f556) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (ea297dcd114136e8b8e8b630230d52a76c2fc69f6c5db25d672b1857000728b8.xml) | 139 | 465,069 |
| `androidx.compose.animation:animation-android:1.13.1` | `animation.aar` (c2e72e00cc93) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (2801354097334dd3af0ab382cbf938ffb9dec5df289fbacb3ee7a616fd029fba.xml) | 355 | 450,222 |
| `androidx.appfunctions:appfunctions:1.0.0` | `appfunctions-1.0.0.aar` (ff27cfb70260) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (8e1607b9b72427acaf2493dc65b029aca8124431f1f60e43e9b8a6da7deb76a7.xml) | 315 | 444,683 |
| `androidx.compose.material:material-icons-core-android:1.7.8` | `material-icons-core-release.aar` (332c06b25e66) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (df671e1144120b43f83464e1e94ff828d0ded8132b3b15b86de07f1b82d0d932.xml) | 294 | 432,736 |
| `androidx.room:room-runtime-android:2.7.0` | `room-runtime-release.aar` (8310b9ba1016) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (f592f541a9c19e506ab2b033d589a6124887aff58156ceb747db4cae4f1e83b0.xml) | 358 | 432,509 |
| `androidx.recyclerview:recyclerview:1.3.1` | `recyclerview-1.3.1.aar` (4cfed42bdcc1) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (795aa601fe4cad4ea04833e376a7fb4a006598cff7c1f3574453e5b58d5ce980.xml) | 203 | 367,665 |
| `androidx.window:window:1.5.0` | `window-1.5.0.aar` (5de2d48aa578) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (d4f22b991a69600e2ffc36b42ac199626fd96d5f1648c3beeccd35de06fcc351.xml) | 398 | 364,958 |
| `androidx.compose.animation:animation-core-android:1.13.1` | `animation-core.aar` (dae396005069) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (4f5a96b8172d1bca31573f782d72391aaa583282b6d373ff1d5259e8ba20172c.xml) | 246 | 344,763 |
| `androidx.fragment:fragment:1.9.2` | `fragment-1.9.2.aar` (a1dfaa6c95cc) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (364c3b2935d54b7b29e7fe9d44c882443a5418e15e431b0d11c59155f0867dad.xml) | 231 | 321,644 |
| `com.squareup.okio:okio-jvm:3.6.0` | `okio-jvm-3.6.0.jar` (67543f0736fc) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (61b4d7c515a0894ffad925fd7052620c1425a86433fd35113b5fab0de890a57f.xml) | 107 | 311,557 |
| `dev.chrisbanes.haze:haze-android:2.3.0` | `haze.aar` (e2d97c778c59) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5190cf1d84570b1b8157d0a8826c00fd3b4db2c48a381c718a10236618bc1900.xml) | 266 | 294,858 |
| `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.13.0` | `kotlinx-serialization-core-jvm-1.13.0.jar` (db2eb98f585a) | Apache-2.0 | PERMISSIVE | POM <licenses> (2145edca7a506739e416622a87e886499ac7ee02af913382968643e4a47be059.xml) | 261 | 279,792 |
| `androidx.appsearch:appsearch:1.1.0` | `appsearch-1.1.0.aar` (4fe4effbbc71) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (be61cfca43404000791d136e90f53e9e325e8352214bd9e587e762a4999f9638.xml) | 254 | 271,547 |
| `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.13.0` | `kotlinx-serialization-json-jvm-1.13.0.jar` (389b0dd9b4b9) | Apache-2.0 | PERMISSIVE | POM <licenses> (cb769e5c57727986cbe30042ba3496dea24a120e61909e43dea9d5f892bb590e.xml) | 149 | 211,569 |
| `androidx.savedstate:savedstate-android:1.5.0` | `savedstate.aar` (c191b2b0d3ed) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (1b270ea1272838d496583dab77791f4706a3098f153e116eb23e919eeae33bfd.xml) | 159 | 193,999 |
| `net.lingala.zip4j:zip4j:2.12.0` | `zip4j-2.12.0.jar` (952cb751cd8e) | Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (c29a154f34b8bb3bc7e58ef3333528c70a41dfc335a675744845c911dedb4699.xml) | 117 | 189,255 |
| `androidx.activity:activity:1.13.0` | `activity-1.13.0.aar` (bd4f19a5f00e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (a5c53e074754835d30621618616e783b5b71875c2e7988ab06082348152e314e.xml) | 165 | 144,954 |
| `androidx.transition:transition:1.5.0` | `transition-1.5.0.aar` (0aa66a0ea406) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (db6c7497f0f094ff2eecfb329e1700658f0d6c56fb088482f7e9b774de9ad53f.xml) | 145 | 142,527 |
| `androidx.activity:activity-compose:1.13.0` | `activity-compose-1.13.0.aar` (2b5da3033d49) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (cb6a8ff89ffb7f107f214050e9fb32b0d0b0f665d8de7c9e4e2a4d5fea9951e9.xml) | 65 | 129,962 |
| `androidx.emoji2:emoji2:1.7.0` | `emoji2-1.7.0.aar` (121738bd6006) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ae1844ff8beaf74ae953346d5e3cc1581fda05372f3a267a3469b2276932465e.xml) | 119 | 124,288 |
| `org.tukaani:xz:1.13` | `xz-1.13.jar` (f70ae2e4063c) | 0BSD | PERMISSIVE | POM <licenses> (f4c8ce373a5d90c69345864888c7b7f9f09b48a64c79a9f1dff8a3e1478e0401.xml) | 123 | 123,799 |
| `androidx.graphics:graphics-shapes-android:1.1.0` | `graphics-shapes.aar` (1c959206c3c9) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (488c33dd2b8f99d8de7c3d6e3752bf9194179095f6467fbe2d371b0aba58b1bc.xml) | 61 | 102,917 |
| `androidx.tracing:tracing-android:2.0.5` | `tracing.aar` (2466e420a2d7) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (e3d5e0f4d67a92eee2792e7fad92e103e0776a5bf166d9c2aabd85c72aa23c18.xml) | 83 | 98,373 |
| `androidx.compose.material3:material3-adaptive-navigation-suite-android:1.5.0` | `material3-adaptive-navigation-suite.aar` (55270aefacca) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (4c771991ccfb7d029ecdb395f3ad8cb7a4ed848326fdba3e3907fadd77289009.xml) | 72 | 98,367 |
| `androidx.compose.ui:ui-unit-android:1.13.1` | `ui-unit.aar` (10fbc628a400) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (0b46cca48c5e1c0da6514e163b0409996384c64e597985ed166e62b1a9c8ef6e.xml) | 51 | 86,216 |
| `androidx.compose.material3:material3-ripple-android:1.5.0` | `material3-ripple.aar` (8d947b02b21f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5743fbae96014746c439ed73ccf1106e8f4c6c7fb30d24eda7585407ae15d87d.xml) | 67 | 76,991 |
| `org.checkerframework:checker-qual:3.33.0` | `checker-qual-3.33.0.jar` (e316255bbfcd) | The MIT License | PERMISSIVE | POM <licenses> (f55a922027a78fdd8b3ea15a0d8bfe3fec6a5ceac30c86aa8afa4a5b9b0df603.xml) | 358 | 69,486 |
| `net.i2p.crypto:eddsa:0.3.0` | `eddsa-0.3.0.jar` (4dda1120db85) | CC0 1.0 Universal | PERMISSIVE | POM <licenses> (b6b13878e4bae8b768d7ea5732cb4d66ab2f5e9fe707c0a1a776cde9de52051b.xml) | 33 | 63,729 |
| `androidx.compose.material:material-ripple-android:1.13.1` | `material-ripple.aar` (06c56428fbcd) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (552da05aecf16306a1926f555040e570b1cc11d4b4644952f86b0a2dbf3ee7eb.xml) | 48 | 63,053 |
| `androidx.appsearch:appsearch-platform-storage:1.1.0` | `appsearch-platform-storage-1.1.0.aar` (bedcf7adefa4) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (43ff3cb9ed68eb4bcd077bfcc5c3aeb558b35a36df41315a55e40110bb571562.xml) | 72 | 59,849 |
| `androidx.appcompat:appcompat-resources:1.7.0` | `appcompat-resources-1.7.0.aar` (55b677860268) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (bbf2a5b9ac78904c9da792e16731793274f95fb4a61230719140b3e0ef736baa.xml) | 38 | 57,628 |
| `androidx.graphics:graphics-path:1.1.0` | `graphics-path-1.1.0.aar` (d031370d45ba) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5f190798b00fe8fd49887962f2f9b7aab4315491f9087d8935449399bedbd3de.xml) | 17 | 56,488 |
| `androidx.compose.ui:ui-geometry-android:1.13.1` | `ui-geometry.aar` (1037ce0bf611) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (d38d680d896b4db133881dac57ab64762413fe6d71de09c447b16dfb86a25f6f.xml) | 20 | 51,286 |
| `androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.11.0` | `lifecycle-viewmodel-savedstate.aar` (1761707c1dde) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (658d326b66a0768ccd35df85c7487494569c63951e090c3a1b019b97bb8a0110.xml) | 39 | 49,489 |
| `androidx.viewpager2:viewpager2:1.1.0` | `viewpager2-1.1.0.aar` (1934b5eff05c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (b623eca90462870fd05d7ec042412dffd5f1abdf90b341f712a6af73b51dd5c5.xml) | 50 | 47,641 |
| `androidx.viewpager:viewpager:1.0.0` | `viewpager-1.0.0.aar` (147af4e14a19) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (1f72f836339d03c6eb013f65075e76ca87075a577578eb4f95f74a3a5d253128.xml) | 24 | 47,259 |
| `androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0` | `lifecycle-runtime-compose.aar` (7b31489e6e16) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (006872b13e979a262c15b40e1422eaebce90bab240b1a08ac9fd7f6020fcca8e.xml) | 47 | 43,046 |
| `androidx.lifecycle:lifecycle-runtime-android:2.11.0` | `lifecycle-runtime.aar` (8711865f8d36) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (1dfd1f739d71957166a0511a6fb2cbfc8da766c1840d5664063898ed6dac8aa6.xml) | 35 | 42,322 |
| `androidx.compose.runtime:runtime-saveable-android:1.13.1` | `runtime-saveable.aar` (ed6bab1da36a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (eff83aa9b0c06f4086acd5b0a8ae79b141d916a5f8a4e8fce5befbbbc598affd.xml) | 44 | 41,902 |
| `io.github.iamr0s:Dhizuku-API:2.8.0` | `Dhizuku-API-2.8.0.aar` (f8948ff228b1) | MIT License | PERMISSIVE | POM <licenses> (7f8cade87c5be0ffecd7e7ad5025ee1c322a72b69c05db66930c95696945fd92.xml) | 51 | 40,436 |
| `androidx.lifecycle:lifecycle-viewmodel-android:2.11.0` | `lifecycle-viewmodel.aar` (509aa5c0711e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c6d78741c43ccf10d5da5f0e040dedfffda20b9748caa038dc58be25d35c90a3.xml) | 52 | 40,301 |
| `androidx.coordinatorlayout:coordinatorlayout:1.1.0` | `coordinatorlayout-1.1.0.aar` (44a9e30abf56) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (a67c52c9ddfaff2ffb2fd4b97cd94fa382e837ea8a5874d029e0a04fa63e5caf.xml) | 14 | 40,137 |
| `androidx.lifecycle:lifecycle-common-jvm:2.11.0` | `lifecycle-common-jvm-2.11.0.jar` (e6a66e67b9f6) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (421918e01dd8508b0c376207a9e98159ef77fed11eb1d9098294344ed67750c7.xml) | 46 | 39,869 |
| `androidx.lifecycle:lifecycle-livedata:2.11.0` | `lifecycle-livedata-2.11.0.aar` (1bc28e40e06f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ec47faea1d2f68625ac49ad260f5f5233d9b40da922253b57aa153d49b5f5ca8.xml) | 41 | 38,922 |
| `androidx.profileinstaller:profileinstaller:1.4.0` | `profileinstaller-1.4.0.aar` (d502141fcce9) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (d5fe39981a3b4b7c39585130da0bfc93835054c834a438d3e63e065e5f78be55.xml) | 34 | 36,898 |
| `androidx.navigationevent:navigationevent-android:1.1.0` | `navigationevent.aar` (ea7943bc61d5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (b0cf4fc58c165b9d1ee4836e6e21d512afebf8841746a9e2bd5fddf5d3a7714e.xml) | 34 | 35,370 |
| `androidx.room:room-common-jvm:2.7.0` | `room-common-jvm-2.7.0.jar` (b2a00b88c8b8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (8ea01b5d78a7eee5697975ab5d0ef5b8aad1f9566dc915b1807858f6b9270be8.xml) | 64 | 35,108 |
| `androidx.compose.runtime:runtime-retain-android:1.13.1` | `runtime-retain.aar` (aaa94e4f3edc) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (fda55c877da5add56f3dc42b163e9ee0c3f71c6ffb15685869ab38f595c7b2f5.xml) | 37 | 34,884 |
| `androidx.sqlite:sqlite-framework-android:2.5.0` | `sqlite-framework-release.aar` (850de703d95b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (8d1f2657347e05d7145990bdc84d091a296a2ce1eccc007c25e71ebaef02ceec.xml) | 34 | 33,800 |
| `androidx.annotation:annotation-jvm:1.10.0` | `annotation-jvm-1.10.0.jar` (ddd072ddbb55) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5eece0903b4810aa1da85414dc4c2746046d878a543aa12dd4f1fe74171f7506.xml) | 77 | 31,698 |
| `androidx.customview:customview:1.2.0` | `customview-1.2.0.aar` (40e98bb388cd) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (b12f9f315bfe9d9741eef558ec38efc472d8d88469d09897a02c6beb100c51f2.xml) | 17 | 31,128 |
| `androidx.versionedparcelable:versionedparcelable:1.1.1` | `versionedparcelable-1.1.1.aar` (57e8d93260d1) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5f51e65873ca612de3838fa90d2ee95b8d040efd31b9c390a19bf94d615cdb2f.xml) | 16 | 30,900 |
| `androidx.dynamicanimation:dynamicanimation:1.1.0` | `dynamicanimation-1.1.0.aar` (9062cc663713) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (caecb7b379585d8e4070ebafae3974a137c6689de8077f9165935b3605784a93.xml) | 39 | 28,298 |
| `androidx.vectordrawable:vectordrawable:1.1.0` | `vectordrawable-1.1.0.aar` (46fd633ac01b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5b0e2d5b2179e54804785cbc21ce5f473b5e1ddd55a57da482e94dcd39492bb2.xml) | 12 | 28,214 |
| `androidx.loader:loader:1.0.0` | `loader-1.0.0.aar` (11f735cb3b55) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c978d550808b47434aa49a63164110a50b55b0bcc6160a93a2e37d5110df8c5e.xml) | 23 | 27,883 |
| `androidx.drawerlayout:drawerlayout:1.1.1` | `drawerlayout-1.1.1.aar` (2c5f0dca378e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c12fa903ba53005962a72405f37896608718f41673fc4a62312e4536132f6f45.xml) | 12 | 26,895 |
| `dev.chrisbanes.haze:haze-utils-android:2.3.0` | `haze-utils.aar` (3d1ef0bb963d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (7e9a711a95cd0376cf9e7a5f66a3945b246482d9c636bdced5ae8aa8cb5b3820.xml) | 31 | 26,563 |
| `androidx.navigationevent:navigationevent-compose-android:1.1.0` | `navigationevent-compose.aar` (487fd4347933) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (3528fc88ebfcaa55b4573015483ae555a3e1378ed6ab3005bab9131afea8ea69.xml) | 38 | 26,082 |
| `dev.rikka.shizuku:aidl:13.1.5` | `aidl-13.1.5.aar` (33fe7191cdd6) | MIT License | PERMISSIVE | POM <licenses> (068afe284102d3629562e6807423f6d1c8a4eb3dfa62fe241c7163633daaef3a.xml) | 16 | 24,520 |
| `androidx.vectordrawable:vectordrawable-animated:1.1.0` | `vectordrawable-animated-1.1.0.aar` (76da2c502371) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (276a20116b705fb75b9003ee9496c56f6fd3b32375fb232472811eba60a040bd.xml) | 13 | 24,398 |
| `androidx.concurrent:concurrent-futures:1.1.0` | `concurrent-futures-1.1.0.jar` (0ce067c514a0) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (748a34eb5d13d19d187adecaea82667fded5f1b0b98a655e13ed2e4a8b3d8ae6.xml) | 20 | 20,936 |
| `dev.rikka.shizuku:api:13.1.5` | `api-13.1.5.aar` (4def9bde498e) | MIT License | PERMISSIVE | POM <licenses> (1e9d3b6f3a9b95580433f0486f3debb84c42f250e1fdc43a9fdcf121e14bd751.xml) | 27 | 20,375 |
| `androidx.sqlite:sqlite-android:2.5.0` | `sqlite-release.aar` (2b02be3aed8d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (e5dc07ce1a335bcd127c3d04b594dd2a83f61887a5e933327373866cc4edbf30.xml) | 28 | 19,130 |
| `androidx.compose.material3.adaptive:adaptive-android:1.3.0` | `adaptive.aar` (a5eb40a72cc8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (fba180e031aeb5bb1f9dfbcc9b27107df7fac293b53d5aeb7a7bd66feabf7287.xml) | 16 | 18,934 |
| `androidx.cardview:cardview:1.0.0` | `cardview-1.0.0.aar` (1193c04c22a3) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (e64ef4e08b58358fe27b599e6fe80a1b153db014c644beee630ab271061c3e6c.xml) | 12 | 17,850 |
| `androidx.compose.ui:ui-util-android:1.13.1` | `ui-util.aar` (130b04cb4476) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (64f9abb85f3c3699f2331c251d33504d612a7ec65f4ccab34d81baa99b2024c9.xml) | 9 | 16,227 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0` | `kotlinx-coroutines-guava-1.11.0.jar` (82d3993130a4) | Apache-2.0 | PERMISSIVE | POM <licenses> (8c87fe6cc8b3278f2162ee0451dbda9835bedd7cfb8dae555dfe92f77debbeef.xml) | 10 | 11,830 |
| `androidx.emoji2:emoji2-views-helper:1.7.0` | `emoji2-views-helper-1.7.0.aar` (351637d4ac71) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (949cb499059080b58a450b9494560324cf5b81adb38bea3c23476593a30b3a7d.xml) | 16 | 11,408 |
| `androidx.compose.ui:ui-tooling-preview-android:1.13.1` | `ui-tooling-preview.aar` (0c8bb8179553) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (54eaab087ebeca992d641dac8fc93bdeba13f5f915e1ea0f30edf8d9d0f768fd.xml) | 24 | 11,323 |
| `androidx.window:window-core-android:1.5.0` | `window-core.aar` (d0d50db07561) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (463c50b22a969c6274ebdb7b5f56ba1ea1dde352e9679f0a0ba90f3971dbcd57.xml) | 9 | 9,840 |
| `androidx.arch.core:core-common:2.2.0` | `core-common-2.2.0.jar` (65308a06b1c0) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (1e17d4af8d6425be2a69f8af4d654a87e0456259a9eef1542869bcb023547e28.xml) | 9 | 9,609 |
| `org.jetbrains:annotations:23.0.0` | `annotations-23.0.0.jar` (7b0f19724082) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c9490f655132328df2cfbcfdf743f53fc3916d6c1d10437175a6ca6e3a67771c.xml) | 57 | 9,164 |
| `androidx.savedstate:savedstate-compose-android:1.5.0` | `savedstate-compose.aar` (01682c0de679) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (e854c31eefbf8de709a1026fbdf6d07aed0f0c40adef0a178c3ca4bc9c23d1d3.xml) | 11 | 8,277 |
| `androidx.lifecycle:lifecycle-process:2.11.0` | `lifecycle-process-2.11.0.aar` (9743f0c7baf2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (63f3303cb0f0ece424fedaba55cd3984e44422e7dd5071debca4a4423216c420.xml) | 11 | 7,972 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0` | `kotlinx-coroutines-android-1.11.0.jar` (c2cb206d2701) | Apache-2.0 | PERMISSIVE | POM <licenses> (224567420d3e0ed5fef40f789fded45dfd51b162319e28d77d3c9a8dec4821b8.xml) | 10 | 7,894 |
| `androidx.lifecycle:lifecycle-livedata-core:2.11.0` | `lifecycle-livedata-core-2.11.0.aar` (39b26ef1e081) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (bedbe8c2230f207c7b27c15a67fa85aff7df681b145a45fd4fd9d6ccedafb2d4.xml) | 9 | 7,894 |
| `org.jetbrains.kotlin:kotlin-parcelize-runtime:2.5.0` | `kotlin-parcelize-runtime-2.5.0.jar` (aab828624082) | Apache-2.0 | PERMISSIVE | POM <licenses> (d3d2608e595ac082c4d2011bae7d3a4634103bc39f96e1d0d411fe188717735a.xml) | 22 | 7,420 |
| `com.google.code.findbugs:jsr305:3.0.2` | `jsr305-3.0.2.jar` (766ad2a0783f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (19889dbdf1b254b2601a5ee645b8147a974644882297684c798afe5d63d78dfe.xml) | 35 | 7,144 |
| `androidx.cursoradapter:cursoradapter:1.0.0` | `cursoradapter-1.0.0.aar` (a81c8fe78815) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (62d95c89850af21030b19f14d5f7ecd6d8bcc9a3014c59002ec99624caac8100.xml) | 9 | 6,921 |
| `androidx.autofill:autofill:1.0.0` | `autofill-1.0.0.aar` (c9468f56e050) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (3677abead5d4e06cf76cbacb954151e051779c2274494451fb424e375aa9e450.xml) | 12 | 6,128 |
| `androidx.interpolator:interpolator:1.0.0` | `interpolator-1.0.0.aar` (33193135a64f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (0ddc07cc39699f48ecd9ec894b5830c0f09e22e82959294edf37217224c88b7b.xml) | 4 | 5,791 |
| `com.google.errorprone:error_prone_annotations:2.30.0` | `error_prone_annotations-2.30.0.jar` (144f3aefbd6e) | Apache 2.0 | PERMISSIVE | POM <licenses> (f713849c23b34953e854565dce8aa795cae0c1416611b720c21461322c795f86.xml) | 27 | 5,327 |
| `androidx.startup:startup-runtime:1.1.1` | `startup-runtime-1.1.1.aar` (e0a6329a3712) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (f4114b5c6859bb1bc3caf281cb6d6f25998fa7f7292c64ceaea74a93210e746b.xml) | 7 | 4,683 |
| `androidx.annotation:annotation-experimental:1.5.1` | `annotation-experimental-1.5.1.aar` (323a119b32e9) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (534bd4b12cf52032643163e14fb896b4b6b9adc44012c8876aeaa76dfc4398c4.xml) | 7 | 4,026 |
| `androidx.arch.core:core-runtime:2.2.0` | `core-runtime-2.2.0.aar` (a1be5e0caa2b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (0f953706598140d9d8735cdd5aeb1fa35933f4e2f31c0bf3eb81a053a4c8c1a5.xml) | 7 | 3,491 |
| `dev.rikka.shizuku:provider:13.1.5` | `provider-13.1.5.aar` (b0f18cd98124) | MIT License | PERMISSIVE | POM <licenses> (3413e9812ea3c3842212aa6eb04b8a785dfc25a2e114a972a0cead1ca003cd46.xml) | 4 | 3,428 |
| `androidx.customview:customview-poolingcontainer:1.0.0` | `customview-poolingcontainer-1.0.0.aar` (3584102fc49b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (9fa62196c4c4e79b6a58dbb38a8c022bef8db21989d7dae2da0f6f5b66289a9c.xml) | 5 | 2,826 |
| `com.google.j2objc:j2objc-annotations:2.8` | `j2objc-annotations-2.8.jar` (f02a95fa1a5e) | Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (37f87798b18385113c918bfa9e1276fe50735ef8fa849b5800c519d54dbf11f8.xml) | 13 | 2,804 |
| `androidx.concurrent:concurrent-futures-ktx:1.1.0` | `concurrent-futures-ktx-1.1.0.jar` (1968bf52039e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c903f8f51e3f4ea5e7e1f0a6fe3be873c357221227d103d08d7fd042f4b7570c.xml) | 3 | 2,679 |
| `androidx.lifecycle:lifecycle-service:2.11.0` | `lifecycle-service-2.11.0.aar` (262c24e5218c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ade67ab3ef85ba4a18f28a6eaf558c2128b01021cd0ca20c3999a566f1a29454.xml) | 3 | 2,451 |
| `androidx.compose.runtime:runtime-annotation-android:1.13.1` | `runtime-annotation.aar` (3084d96cdbf2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (fbe42ff1179cfe5cfe84462b7c7133c58ed91b32f8614f597b6a84f203d63d5c.xml) | 7 | 2,070 |
| `androidx.core:core-viewtree:1.0.0` | `core-viewtree-1.0.0.aar` (dc1b678d58eb) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (d4f2ed1176fa8c5612b80f74c952a8799142a9ed36022a1a238fde5b140580d9.xml) | 3 | 849 |
| `androidx.resourceinspection:resourceinspection-annotation:1.0.1` | `resourceinspection-annotation-1.0.1.jar` (8cff870ec6fb) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (b8eb4938ed95d7fcdaa2712ebca363e46a0f9228b8be7f23154def56846815dc.xml) | 3 | 598 |
| `dev.rikka.shizuku:shared:13.1.5` | `shared-13.1.5.aar` (4659642c9339) | MIT License | PERMISSIVE | POM <licenses> (90a416caf523964cec3e533c0f2e9a96ecd5edc0f66888758fd80c285a2f1f7e.xml) | 3 | 565 |
| `org.jspecify:jspecify:1.0.0` | `jspecify-1.0.0.jar` (1fad6e6be755) | The Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (cdab929a3b95211f43d2090c5e2d0dfe8465960e378bc32b35841dab324433a6.xml) | 4 | 516 |
| `com.google.guava:failureaccess:1.0.1` | `failureaccess-1.0.1.jar` (a171ee4c734d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <parent> com.google.guava:guava-parent:26.0-android <licenses> (f8698ab46ca996ce889c1afc8ca4f25eb8ac6b034dc898d4583742360016cc04.xml) | 2 | 311 |
| `com.google.auto.service:auto-service-annotations:1.0-rc6` | `auto-service-annotations-1.0-rc6.jar` (f55aee753b45) | Apache 2.0 | PERMISSIVE | POM <parent> com.google.auto.service:auto-service-aggregator:1.0-rc6 <licenses> (d72eaf009ae2a269edb78b119c5ee8b140aab0678b1f2bddb26f38d7499a9bb7.xml) | 1 | 206 |
| `androidx.lifecycle:lifecycle-livedata-core-ktx:2.11.0` | `lifecycle-livedata-core-ktx-2.11.0.aar` (408fac99b61a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (cf5d8651182e43675968e4bff5b018a7b5d9ad75d777ded594ffc7c2d8c0948a.xml) | 0 | 77 |
| `androidx.core:core-ktx:1.20.0` | `core-ktx-1.20.0.aar` (9b37dab1d25a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (0c4681a78031650c0f6efbd6a9cee01902c537e3a98f41c606a9f250bc600992.xml) | 0 | 14 |
| `androidx.work:work-runtime-ktx:2.12.0` | `work-runtime-ktx-2.12.0.aar` (3289cd418c15) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (f19d2d7fceb36ce076f9777e9924cc0643da62918bfbb8e4aa71a72f799a289a.xml) | 0 | 14 |
| `androidx.fragment:fragment-ktx:1.9.2` | `fragment-ktx-1.9.2.aar` (03370a3d17d7) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c1fb298c04cf0b7b4e0f7d01905a706698e326609617742bab6e51ea9e4e9e1d.xml) | 0 | 12 |
| `androidx.activity:activity-ktx:1.13.0` | `activity-ktx-1.13.0.aar` (b5541dc5f74e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (79d63d7b13c43f92faf63ade9fc6a4ab45e8e42493dbaa138c7a736184a4c775.xml) | 0 | 0 |
| `androidx.collection:collection-ktx:1.6.0` | `collection-ktx-1.6.0.jar` (939b4a869764) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (3ab4624b71ed2294dedca050ac68437799d1ec3c901b7345942c27db014f6258.xml) | 0 | 0 |
| `androidx.lifecycle:lifecycle-common-java8:2.11.0` | `lifecycle-common-java8-2.11.0.jar` (895e71679cd3) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (3d02f40af88dba161d4be407ed07723d7131ac464193ffe05c96bc9cb72e9034.xml) | 0 | 0 |
| `androidx.lifecycle:lifecycle-runtime-ktx-android:2.11.0` | `lifecycle-runtime-ktx.aar` (1fead96607f8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (a5e598838f5ce314cff3b7b5cd4ed53119ae7a307a51a9a519fef9f1fe95d57f.xml) | 0 | 0 |
| `androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0` | `lifecycle-viewmodel-ktx-2.11.0.aar` (230af6c86607) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (98cee40062344063eef3f71f9d66032d69e6304ba0858561fc823d73c61b63b4.xml) | 0 | 0 |
| `androidx.lifecycle:lifecycle-viewmodel:2.11.0` | `lifecycle-viewmodel-2.11.0.aar` (4b809cf9eb73) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (e22ea0fca36eed3f649120fdadcf1d96f7f9a47d58472059d234b0cc62c9f570.xml) | 0 | 0 |
| `androidx.savedstate:savedstate-ktx:1.5.0` | `savedstate-ktx-1.5.0.aar` (1de99f31e90d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ea6df978e1dccaff1d96c95a3942fca040a2d6ed6060fdddeab2f4bb7d8e6d72.xml) | 0 | 0 |
| `androidx.tracing:tracing-ktx:2.0.5` | `tracing-ktx-2.0.5.aar` (a332a8e38a11) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (6b6fa75ba43c41cfee74dae18b6ff69fab197f5376bb9d9574686147bdccfe9f.xml) | 0 | 0 |
| `com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava` | `listenablefuture-9999.0-empty-to-avoid-conflict-with-guava.jar` (b372a037d423) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <parent> com.google.guava:guava-parent:26.0-android <licenses> (f8698ab46ca996ce889c1afc8ca4f25eb8ac6b034dc898d4583742360016cc04.xml) | 0 | 0 |
| `org.jetbrains.androidx.lifecycle:lifecycle-common-jvm:2.11.0` | `lifecycle-common-jvm-2.11.0.jar` (50a826ef0d1b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (0fb681b0cbf0df024f7815bc107a878be8bcbdc3521085878245cda05ea9497d.xml) | 0 | 0 |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime-android:2.11.0` | `lifecycle-runtime.aar` (add9ef2b1874) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (4fad20a8369710a04bf449f4d2cf81bee947e05a8c8a6680f93dd322d5d465e4.xml) | 0 | 0 |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0` | `lifecycle-runtime-compose.aar` (101ca4dc4e93) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (fe42777cf62cf3e5fe506b88f523aa032ca49e4609f06a8e81096c1f3206233d.xml) | 0 | 0 |
| `org.jetbrains.compose.animation:animation-android:1.13.0` | `animation.aar` (0642aff4e12e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (7d578f0d8fb817e4c4494f08aadfe57a2123557453bef2dc6102eafede7db1cc.xml) | 0 | 0 |
| `org.jetbrains.compose.animation:animation-core-android:1.13.0` | `animation-core.aar` (b82d7323d656) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (62dffd88f57e7b4b6bbca4bdf5c10c648bb7413c5f409d7d81347fc7c75e3895.xml) | 0 | 0 |
| `org.jetbrains.compose.foundation:foundation-android:1.13.0` | `foundation.aar` (3be773458cf5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (3199067e0dc2328d427dcd503761c2ff632656dcc80b8fab30a0546a1dc81890.xml) | 0 | 0 |
| `org.jetbrains.compose.foundation:foundation-layout-android:1.13.0` | `foundation-layout.aar` (ae2301283de4) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (572611d54e240cc77099aef56b0ca51f2ab4979d42278af6a906a89fe70d5688.xml) | 0 | 0 |
| `org.jetbrains.compose.runtime:runtime-android:1.13.0` | `runtime.aar` (296fbd792a4c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (5ef4bfce5478da1a116371a3c91586f8f5dd95598f7595eea0854f88cef0efd6.xml) | 0 | 0 |
| `org.jetbrains.compose.runtime:runtime-saveable-android:1.13.0` | `runtime-saveable.aar` (8ebe7274b0e2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (18009210cbe1d2b190a7835f03da271ebce90703f8ad443e001de6671ece4fcb.xml) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-android:1.13.0` | `ui.aar` (38bc9f09a0a5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (f5c503d74928306c75c14b50aad684a391c523708ac572ec53e3098bb317bbbe.xml) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-geometry-android:1.13.0` | `ui-geometry.aar` (2a561476e922) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (2b7a7f83165dbd2e6e0073f3bc76a0ffbcc36d9545d09175c3d8fb2fe1b72ac0.xml) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-graphics-android:1.13.0` | `ui-graphics.aar` (ba509d329aef) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (be9d32b94aba4bc3ae4837c72031f836674b6a41d2c014297e561a84f47acc1f.xml) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-text-android:1.13.0` | `ui-text.aar` (bc5e32ea3fde) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (549588db4c9c0b4b237035a3e10fb0d1fa3f854f6847b977ea69f2438def6d19.xml) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-unit-android:1.13.0` | `ui-unit.aar` (8d1add3b5744) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (1b3be9cbc4428136aa71c7bcfa842d5879dcce5695f04e466fd74eeef5ca2485.xml) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-util-android:1.13.0` | `ui-util.aar` (7718689d929f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (c14cf510f52fcea12e30ee6ed4e52c844d5e90f406d4051369c75e9f9bbca76e.xml) | 0 | 0 |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.9.10` | `kotlin-stdlib-jdk7-1.9.10.jar` (ac6361bf9ad1) | The Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (c7fa67c7961320b89d85a3ca59a2e18c2c65850845595dcae4b46af6945edcd5.xml) | 0 | 0 |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.10` | `kotlin-stdlib-jdk8-1.9.10.jar` (a4c74d94d64c) | The Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (5f4b94dd3065a7764c37fa15de2ad6d81f40d59f8cb33f17d181c6384fb7a72e.xml) | 0 | 0 |

## 6. 自检

- 跨构件重复类：0（前 50 见 JSON）
- 禁入前缀命中：无

> 本报告由 `tools/cleanroom_bytescan.py` 生成；机器可读产物见同名 `.json`。
