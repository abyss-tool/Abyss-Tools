# FG-2 全量字节扫描报告（机器生成）

- 扫描时间：2027-01-02T00:00:00Z　工具：`tools/cleanroom_bytescan.py@1.0`
- 产物：`abyss-tools-v0.12.250.apk`（30,029,529 字节；SHA-256 `8a10324be29c016fb80785717d73b1363aa8b0c85424ebdec02c26ccf444ddd1`；versionName 0.12.250 / versionCode 419）
- 依赖图：`releaseRuntimeClasspath`（Gradle 9.3.1）：221 个模块构件 / 152 个实际文件 / 61 个项目内模块 / 1900 条依赖边；来源 `releaseRuntimeClasspath.json（CI 每次重算；入库件为其摘要 releaseRuntimeClasspath-summary.json）`
- 许可来源：POM `<licenses>` 逐文件；缺段按 `tools/cleanroom_license_fallback.json` 证据表；仍不明 = UNCLASSIFIED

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
| `org.mozilla:rhino:1.9.3` | Mozilla Public License, Version 2.0 | POM <licenses> (rhino-1.9.3.pom) | 1,489,411 |

## 4. 未归属 / 歧义明细

（无未归属条目）

## 5. 构件清单（逐条可追溯）

| 构件 | 文件（SHA-256 前 12） | 许可 | 家族 | 许可证据 | dex 类 | 估算字节 |
|---|---|---|---|---|---|---|
| `androidx.compose.material:material-icons-extended-android:1.7.8` | `material-icons-extended-release.aar` (64e86269f110) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material-icons-extended-android-1.7.8.pom) | 11,105 | 22,872,013 |
| `androidx.compose.material3:material3-android:1.5.0` | `material3.aar` (dd1754064381) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material3-android-1.5.0.pom) | 3,184 | 5,394,275 |
| `androidx.compose.foundation:foundation-android:1.13.1` | `foundation.aar` (e591e63ca950) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (foundation-android-1.13.1.pom) | 3,192 | 4,025,499 |
| `com.google.guava:guava:32.0.1-android` | `guava-32.0.1-android.jar` (12429ff9ac33) | Apache License, Version 2.0 | PERMISSIVE | POM <parent> com.google.guava:guava-parent:32.0.1-android <licenses> (guava-parent-32.0.1-android.pom) | 2,006 | 2,778,120 |
| `androidx.compose.ui:ui-android:1.13.1` | `ui.aar` (f87941751555) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-android-1.13.1.pom) | 1,816 | 2,536,921 |
| `org.jetbrains.kotlin:kotlin-stdlib:2.5.0` | `kotlin-stdlib-2.5.0.jar` (6163cdd7e635) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlin-stdlib-2.5.0.pom) | 1,116 | 2,142,629 |
| `com.google.android.material:material:1.14.0` | `material-1.14.0.aar` (19e8fab43df6) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material-1.14.0.pom) | 1,405 | 2,094,668 |
| `androidx.compose.runtime:runtime-android:1.13.1` | `runtime.aar` (245e70e0f13d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (runtime-android-1.13.1.pom) | 926 | 1,638,209 |
| `org.mozilla:rhino:1.9.3` | `rhino-1.9.3.jar` (9c10e8b14d3b) | Mozilla Public License, Version 2.0 | WEAK_COPYLEFT | POM <licenses> (rhino-1.9.3.pom) | 1,308 | 1,489,411 |
| `androidx.core:core:1.20.0` | `core-1.20.0.aar` (b1444c654bc7) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (core-1.20.0.pom) | 1,210 | 1,200,367 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0` | `kotlinx-coroutines-core-jvm-1.11.0.jar` (d1d75aa01dff) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlinx-coroutines-core-jvm-1.11.0.pom) | 916 | 1,087,441 |
| `org.apache.commons:commons-compress:1.28.0` | `commons-compress-1.28.0.jar` (e15229452184) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (apache-35.pom) | 756 | 1,031,534 |
| `androidx.collection:collection-jvm:1.6.0` | `collection-jvm-1.6.0.jar` (839fcec14770) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (collection-jvm-1.6.0.pom) | 162 | 847,075 |
| `androidx.appcompat:appcompat:1.7.0` | `appcompat-1.7.0.aar` (67189713b30a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (appcompat-1.7.0.pom) | 410 | 803,363 |
| `androidx.compose.ui:ui-text-android:1.13.1` | `ui-text.aar` (95c7bf8dfbf5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-text-android-1.13.1.pom) | 544 | 746,179 |
| `androidx.constraintlayout:constraintlayout-core:1.1.1` | `constraintlayout-core-1.1.1.jar` (3c2054328328) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (constraintlayout-core-1.1.1.pom) | 258 | 692,650 |
| `org.apache.commons:commons-lang3:3.18.0` | `commons-lang3-3.18.0.jar` (4eeeae8d20c0) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (apache-35.pom) | 767 | 687,844 |
| `dev.chrisbanes.haze:haze-glass-android:2.3.0` | `haze-glass.aar` (23264d309da8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (haze-glass-android-2.3.0.pom) | 386 | 687,675 |
| `androidx.compose.ui:ui-graphics-android:1.13.1` | `ui-graphics.aar` (9e0831152712) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-graphics-android-1.13.1.pom) | 397 | 666,238 |
| `com.squareup.okhttp3:okhttp:4.12.1` | `okhttp-4.12.1.jar` (86706f20171c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (okhttp-4.12.1.pom) | 320 | 631,942 |
| `androidx.work:work-runtime:2.12.0` | `work-runtime-2.12.0.aar` (a967c776d2c2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (work-runtime-2.12.0.pom) | 594 | 629,656 |
| `com.google.zxing:core:3.6.0` | `core-3.6.0.jar` (79f35eddfe9d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <parent> com.google.zxing:zxing-parent:3.6.0 <licenses> (zxing-parent-3.6.0.pom) | 291 | 588,179 |
| `androidx.compose.foundation:foundation-layout-android:1.13.1` | `foundation-layout.aar` (db923ea4ed38) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (foundation-layout-android-1.13.1.pom) | 478 | 564,687 |
| `androidx.constraintlayout:constraintlayout:2.2.1` | `constraintlayout-2.2.1.aar` (30f8d79b782d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (constraintlayout-2.2.1.pom) | 169 | 562,929 |
| `commons-io:commons-io:2.20.0` | `commons-io-2.20.0.jar` (df90bba0fe3c) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (apache-35.pom) | 732 | 507,372 |
| `commons-codec:commons-codec:1.19.0` | `commons-codec-1.19.0.jar` (5c3881e4f556) | Apache-2.0 | PERMISSIVE | POM <parent> org.apache:apache:35 <licenses> (apache-35.pom) | 139 | 465,069 |
| `androidx.compose.animation:animation-android:1.13.1` | `animation.aar` (c2e72e00cc93) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (animation-android-1.13.1.pom) | 355 | 450,222 |
| `androidx.appfunctions:appfunctions:1.0.0` | `appfunctions-1.0.0.aar` (ff27cfb70260) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (appfunctions-1.0.0.pom) | 315 | 444,683 |
| `androidx.compose.material:material-icons-core-android:1.7.8` | `material-icons-core-release.aar` (332c06b25e66) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material-icons-core-android-1.7.8.pom) | 294 | 432,736 |
| `androidx.room:room-runtime-android:2.7.0` | `room-runtime-release.aar` (8310b9ba1016) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (room-runtime-android-2.7.0.pom) | 358 | 432,509 |
| `androidx.recyclerview:recyclerview:1.3.1` | `recyclerview-1.3.1.aar` (4cfed42bdcc1) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (recyclerview-1.3.1.pom) | 203 | 367,665 |
| `androidx.window:window:1.5.0` | `window-1.5.0.aar` (5de2d48aa578) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (window-1.5.0.pom) | 398 | 364,958 |
| `androidx.compose.animation:animation-core-android:1.13.1` | `animation-core.aar` (dae396005069) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (animation-core-android-1.13.1.pom) | 246 | 344,763 |
| `androidx.fragment:fragment:1.9.2` | `fragment-1.9.2.aar` (a1dfaa6c95cc) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (fragment-1.9.2.pom) | 231 | 321,644 |
| `com.squareup.okio:okio-jvm:3.6.0` | `okio-jvm-3.6.0.jar` (67543f0736fc) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (okio-jvm-3.6.0.pom) | 107 | 311,557 |
| `dev.chrisbanes.haze:haze-android:2.3.0` | `haze.aar` (e2d97c778c59) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (haze-android-2.3.0.pom) | 266 | 294,858 |
| `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.13.0` | `kotlinx-serialization-core-jvm-1.13.0.jar` (db2eb98f585a) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlinx-serialization-core-jvm-1.13.0.pom) | 261 | 279,792 |
| `androidx.appsearch:appsearch:1.1.0` | `appsearch-1.1.0.aar` (4fe4effbbc71) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (appsearch-1.1.0.pom) | 254 | 271,547 |
| `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.13.0` | `kotlinx-serialization-json-jvm-1.13.0.jar` (389b0dd9b4b9) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlinx-serialization-json-jvm-1.13.0.pom) | 149 | 211,569 |
| `androidx.savedstate:savedstate-android:1.5.0` | `savedstate.aar` (c191b2b0d3ed) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (savedstate-android-1.5.0.pom) | 159 | 193,999 |
| `net.lingala.zip4j:zip4j:2.12.0` | `zip4j-2.12.0.jar` (952cb751cd8e) | Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (zip4j-2.12.0.pom) | 117 | 189,255 |
| `androidx.activity:activity:1.13.0` | `activity-1.13.0.aar` (bd4f19a5f00e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (activity-1.13.0.pom) | 165 | 144,954 |
| `androidx.transition:transition:1.5.0` | `transition-1.5.0.aar` (0aa66a0ea406) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (transition-1.5.0.pom) | 145 | 142,527 |
| `androidx.activity:activity-compose:1.13.0` | `activity-compose-1.13.0.aar` (2b5da3033d49) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (activity-compose-1.13.0.pom) | 65 | 129,962 |
| `androidx.emoji2:emoji2:1.7.0` | `emoji2-1.7.0.aar` (121738bd6006) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (emoji2-1.7.0.pom) | 119 | 124,288 |
| `org.tukaani:xz:1.13` | `xz-1.13.jar` (f70ae2e4063c) | 0BSD | PERMISSIVE | POM <licenses> (xz-1.13.pom) | 123 | 123,799 |
| `androidx.graphics:graphics-shapes-android:1.1.0` | `graphics-shapes.aar` (1c959206c3c9) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (graphics-shapes-android-1.1.0.pom) | 61 | 102,917 |
| `androidx.tracing:tracing-android:2.0.5` | `tracing.aar` (2466e420a2d7) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (tracing-android-2.0.5.pom) | 83 | 98,373 |
| `androidx.compose.material3:material3-adaptive-navigation-suite-android:1.5.0` | `material3-adaptive-navigation-suite.aar` (55270aefacca) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material3-adaptive-navigation-suite-android-1.5.0.pom) | 72 | 98,367 |
| `androidx.compose.ui:ui-unit-android:1.13.1` | `ui-unit.aar` (10fbc628a400) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-unit-android-1.13.1.pom) | 51 | 86,216 |
| `androidx.compose.material3:material3-ripple-android:1.5.0` | `material3-ripple.aar` (8d947b02b21f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material3-ripple-android-1.5.0.pom) | 67 | 76,991 |
| `org.checkerframework:checker-qual:3.33.0` | `checker-qual-3.33.0.jar` (e316255bbfcd) | The MIT License | PERMISSIVE | POM <licenses> (checker-qual-3.33.0.pom) | 358 | 69,486 |
| `net.i2p.crypto:eddsa:0.3.0` | `eddsa-0.3.0.jar` (4dda1120db85) | CC0 1.0 Universal | PERMISSIVE | POM <licenses> (eddsa-0.3.0.pom) | 33 | 63,729 |
| `androidx.compose.material:material-ripple-android:1.13.1` | `material-ripple.aar` (06c56428fbcd) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (material-ripple-android-1.13.1.pom) | 48 | 63,053 |
| `androidx.appsearch:appsearch-platform-storage:1.1.0` | `appsearch-platform-storage-1.1.0.aar` (bedcf7adefa4) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (appsearch-platform-storage-1.1.0.pom) | 72 | 59,849 |
| `androidx.appcompat:appcompat-resources:1.7.0` | `appcompat-resources-1.7.0.aar` (55b677860268) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (appcompat-resources-1.7.0.pom) | 38 | 57,628 |
| `androidx.graphics:graphics-path:1.1.0` | `graphics-path-1.1.0.aar` (d031370d45ba) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (graphics-path-1.1.0.pom) | 17 | 56,488 |
| `androidx.compose.ui:ui-geometry-android:1.13.1` | `ui-geometry.aar` (1037ce0bf611) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-geometry-android-1.13.1.pom) | 20 | 51,286 |
| `androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.11.0` | `lifecycle-viewmodel-savedstate.aar` (1761707c1dde) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-viewmodel-savedstate-android-2.11.0.pom) | 39 | 49,489 |
| `androidx.viewpager2:viewpager2:1.1.0` | `viewpager2-1.1.0.aar` (1934b5eff05c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (viewpager2-1.1.0.pom) | 50 | 47,641 |
| `androidx.viewpager:viewpager:1.0.0` | `viewpager-1.0.0.aar` (147af4e14a19) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (viewpager-1.0.0.pom) | 24 | 47,259 |
| `androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0` | `lifecycle-runtime-compose.aar` (7b31489e6e16) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-runtime-compose-android-2.11.0.pom) | 47 | 43,046 |
| `androidx.lifecycle:lifecycle-runtime-android:2.11.0` | `lifecycle-runtime.aar` (8711865f8d36) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-runtime-android-2.11.0.pom) | 35 | 42,322 |
| `androidx.compose.runtime:runtime-saveable-android:1.13.1` | `runtime-saveable.aar` (ed6bab1da36a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (runtime-saveable-android-1.13.1.pom) | 44 | 41,902 |
| `io.github.iamr0s:Dhizuku-API:2.8.0` | `Dhizuku-API-2.8.0.aar` (f8948ff228b1) | MIT License | PERMISSIVE | POM <licenses> (Dhizuku-API-2.8.0.pom) | 51 | 40,436 |
| `androidx.lifecycle:lifecycle-viewmodel-android:2.11.0` | `lifecycle-viewmodel.aar` (509aa5c0711e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-viewmodel-android-2.11.0.pom) | 52 | 40,301 |
| `androidx.coordinatorlayout:coordinatorlayout:1.1.0` | `coordinatorlayout-1.1.0.aar` (44a9e30abf56) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (coordinatorlayout-1.1.0.pom) | 14 | 40,137 |
| `androidx.lifecycle:lifecycle-common-jvm:2.11.0` | `lifecycle-common-jvm-2.11.0.jar` (e6a66e67b9f6) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-common-jvm-2.11.0.pom) | 46 | 39,869 |
| `androidx.lifecycle:lifecycle-livedata:2.11.0` | `lifecycle-livedata-2.11.0.aar` (1bc28e40e06f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-livedata-2.11.0.pom) | 41 | 38,922 |
| `androidx.profileinstaller:profileinstaller:1.4.0` | `profileinstaller-1.4.0.aar` (d502141fcce9) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (profileinstaller-1.4.0.pom) | 34 | 36,898 |
| `androidx.navigationevent:navigationevent-android:1.1.0` | `navigationevent.aar` (ea7943bc61d5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (navigationevent-android-1.1.0.pom) | 34 | 35,370 |
| `androidx.room:room-common-jvm:2.7.0` | `room-common-jvm-2.7.0.jar` (b2a00b88c8b8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (room-common-jvm-2.7.0.pom) | 64 | 35,108 |
| `androidx.compose.runtime:runtime-retain-android:1.13.1` | `runtime-retain.aar` (aaa94e4f3edc) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (runtime-retain-android-1.13.1.pom) | 37 | 34,884 |
| `androidx.sqlite:sqlite-framework-android:2.5.0` | `sqlite-framework-release.aar` (850de703d95b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (sqlite-framework-android-2.5.0.pom) | 34 | 33,800 |
| `androidx.annotation:annotation-jvm:1.10.0` | `annotation-jvm-1.10.0.jar` (ddd072ddbb55) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (annotation-jvm-1.10.0.pom) | 77 | 31,698 |
| `androidx.customview:customview:1.2.0` | `customview-1.2.0.aar` (40e98bb388cd) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (customview-1.2.0.pom) | 17 | 31,128 |
| `androidx.versionedparcelable:versionedparcelable:1.1.1` | `versionedparcelable-1.1.1.aar` (57e8d93260d1) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (versionedparcelable-1.1.1.pom) | 16 | 30,900 |
| `androidx.dynamicanimation:dynamicanimation:1.1.0` | `dynamicanimation-1.1.0.aar` (9062cc663713) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (dynamicanimation-1.1.0.pom) | 39 | 28,298 |
| `androidx.vectordrawable:vectordrawable:1.1.0` | `vectordrawable-1.1.0.aar` (46fd633ac01b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (vectordrawable-1.1.0.pom) | 12 | 28,214 |
| `androidx.loader:loader:1.0.0` | `loader-1.0.0.aar` (11f735cb3b55) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (loader-1.0.0.pom) | 23 | 27,883 |
| `androidx.drawerlayout:drawerlayout:1.1.1` | `drawerlayout-1.1.1.aar` (2c5f0dca378e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (drawerlayout-1.1.1.pom) | 12 | 26,895 |
| `dev.chrisbanes.haze:haze-utils-android:2.3.0` | `haze-utils.aar` (3d1ef0bb963d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (haze-utils-android-2.3.0.pom) | 31 | 26,563 |
| `androidx.navigationevent:navigationevent-compose-android:1.1.0` | `navigationevent-compose.aar` (487fd4347933) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (navigationevent-compose-android-1.1.0.pom) | 38 | 26,082 |
| `dev.rikka.shizuku:aidl:13.1.5` | `aidl-13.1.5.aar` (33fe7191cdd6) | MIT License | PERMISSIVE | POM <licenses> (aidl-13.1.5.pom) | 16 | 24,520 |
| `androidx.vectordrawable:vectordrawable-animated:1.1.0` | `vectordrawable-animated-1.1.0.aar` (76da2c502371) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (vectordrawable-animated-1.1.0.pom) | 13 | 24,398 |
| `androidx.concurrent:concurrent-futures:1.1.0` | `concurrent-futures-1.1.0.jar` (0ce067c514a0) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (concurrent-futures-1.1.0.pom) | 20 | 20,936 |
| `dev.rikka.shizuku:api:13.1.5` | `api-13.1.5.aar` (4def9bde498e) | MIT License | PERMISSIVE | POM <licenses> (api-13.1.5.pom) | 27 | 20,375 |
| `androidx.sqlite:sqlite-android:2.5.0` | `sqlite-release.aar` (2b02be3aed8d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (sqlite-android-2.5.0.pom) | 28 | 19,130 |
| `androidx.compose.material3.adaptive:adaptive-android:1.3.0` | `adaptive.aar` (a5eb40a72cc8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (adaptive-android-1.3.0.pom) | 16 | 18,934 |
| `androidx.cardview:cardview:1.0.0` | `cardview-1.0.0.aar` (1193c04c22a3) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (cardview-1.0.0.pom) | 12 | 17,850 |
| `androidx.compose.ui:ui-util-android:1.13.1` | `ui-util.aar` (130b04cb4476) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-util-android-1.13.1.pom) | 9 | 16,227 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0` | `kotlinx-coroutines-guava-1.11.0.jar` (82d3993130a4) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlinx-coroutines-guava-1.11.0.pom) | 10 | 11,830 |
| `androidx.emoji2:emoji2-views-helper:1.7.0` | `emoji2-views-helper-1.7.0.aar` (351637d4ac71) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (emoji2-views-helper-1.7.0.pom) | 16 | 11,408 |
| `androidx.compose.ui:ui-tooling-preview-android:1.13.1` | `ui-tooling-preview.aar` (0c8bb8179553) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-tooling-preview-android-1.13.1.pom) | 24 | 11,323 |
| `androidx.window:window-core-android:1.5.0` | `window-core.aar` (d0d50db07561) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (window-core-android-1.5.0.pom) | 9 | 9,840 |
| `androidx.arch.core:core-common:2.2.0` | `core-common-2.2.0.jar` (65308a06b1c0) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (core-common-2.2.0.pom) | 9 | 9,609 |
| `org.jetbrains:annotations:23.0.0` | `annotations-23.0.0.jar` (7b0f19724082) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (annotations-23.0.0.pom) | 57 | 9,164 |
| `androidx.savedstate:savedstate-compose-android:1.5.0` | `savedstate-compose.aar` (01682c0de679) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (savedstate-compose-android-1.5.0.pom) | 11 | 8,277 |
| `androidx.lifecycle:lifecycle-process:2.11.0` | `lifecycle-process-2.11.0.aar` (9743f0c7baf2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-process-2.11.0.pom) | 11 | 7,972 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0` | `kotlinx-coroutines-android-1.11.0.jar` (c2cb206d2701) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlinx-coroutines-android-1.11.0.pom) | 10 | 7,894 |
| `androidx.lifecycle:lifecycle-livedata-core:2.11.0` | `lifecycle-livedata-core-2.11.0.aar` (39b26ef1e081) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-livedata-core-2.11.0.pom) | 9 | 7,894 |
| `org.jetbrains.kotlin:kotlin-parcelize-runtime:2.5.0` | `kotlin-parcelize-runtime-2.5.0.jar` (aab828624082) | Apache-2.0 | PERMISSIVE | POM <licenses> (kotlin-parcelize-runtime-2.5.0.pom) | 22 | 7,420 |
| `com.google.code.findbugs:jsr305:3.0.2` | `jsr305-3.0.2.jar` (766ad2a0783f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (jsr305-3.0.2.pom) | 35 | 7,144 |
| `androidx.cursoradapter:cursoradapter:1.0.0` | `cursoradapter-1.0.0.aar` (a81c8fe78815) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (cursoradapter-1.0.0.pom) | 9 | 6,921 |
| `androidx.autofill:autofill:1.0.0` | `autofill-1.0.0.aar` (c9468f56e050) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (autofill-1.0.0.pom) | 12 | 6,128 |
| `androidx.interpolator:interpolator:1.0.0` | `interpolator-1.0.0.aar` (33193135a64f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (interpolator-1.0.0.pom) | 4 | 5,791 |
| `com.google.errorprone:error_prone_annotations:2.30.0` | `error_prone_annotations-2.30.0.jar` (144f3aefbd6e) | Apache 2.0 | PERMISSIVE | POM <licenses> (error_prone_annotations-2.30.0.pom) | 27 | 5,327 |
| `androidx.startup:startup-runtime:1.1.1` | `startup-runtime-1.1.1.aar` (e0a6329a3712) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (startup-runtime-1.1.1.pom) | 7 | 4,683 |
| `androidx.annotation:annotation-experimental:1.5.1` | `annotation-experimental-1.5.1.aar` (323a119b32e9) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (annotation-experimental-1.5.1.pom) | 7 | 4,026 |
| `androidx.arch.core:core-runtime:2.2.0` | `core-runtime-2.2.0.aar` (a1be5e0caa2b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (core-runtime-2.2.0.pom) | 7 | 3,491 |
| `dev.rikka.shizuku:provider:13.1.5` | `provider-13.1.5.aar` (b0f18cd98124) | MIT License | PERMISSIVE | POM <licenses> (provider-13.1.5.pom) | 4 | 3,428 |
| `androidx.customview:customview-poolingcontainer:1.0.0` | `customview-poolingcontainer-1.0.0.aar` (3584102fc49b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (customview-poolingcontainer-1.0.0.pom) | 5 | 2,826 |
| `com.google.j2objc:j2objc-annotations:2.8` | `j2objc-annotations-2.8.jar` (f02a95fa1a5e) | Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (j2objc-annotations-2.8.pom) | 13 | 2,804 |
| `androidx.concurrent:concurrent-futures-ktx:1.1.0` | `concurrent-futures-ktx-1.1.0.jar` (1968bf52039e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (concurrent-futures-ktx-1.1.0.pom) | 3 | 2,679 |
| `androidx.lifecycle:lifecycle-service:2.11.0` | `lifecycle-service-2.11.0.aar` (262c24e5218c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-service-2.11.0.pom) | 3 | 2,451 |
| `androidx.compose.runtime:runtime-annotation-android:1.13.1` | `runtime-annotation.aar` (3084d96cdbf2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (runtime-annotation-android-1.13.1.pom) | 7 | 2,070 |
| `androidx.core:core-viewtree:1.0.0` | `core-viewtree-1.0.0.aar` (dc1b678d58eb) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (core-viewtree-1.0.0.pom) | 3 | 849 |
| `androidx.resourceinspection:resourceinspection-annotation:1.0.1` | `resourceinspection-annotation-1.0.1.jar` (8cff870ec6fb) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (resourceinspection-annotation-1.0.1.pom) | 3 | 598 |
| `dev.rikka.shizuku:shared:13.1.5` | `shared-13.1.5.aar` (4659642c9339) | MIT License | PERMISSIVE | POM <licenses> (shared-13.1.5.pom) | 3 | 565 |
| `org.jspecify:jspecify:1.0.0` | `jspecify-1.0.0.jar` (1fad6e6be755) | The Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (jspecify-1.0.0.pom) | 4 | 516 |
| `com.google.guava:failureaccess:1.0.1` | `failureaccess-1.0.1.jar` (a171ee4c734d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <parent> com.google.guava:guava-parent:26.0-android <licenses> (guava-parent-26.0-android.pom) | 2 | 311 |
| `com.google.auto.service:auto-service-annotations:1.0-rc6` | `auto-service-annotations-1.0-rc6.jar` (f55aee753b45) | Apache 2.0 | PERMISSIVE | POM <parent> com.google.auto.service:auto-service-aggregator:1.0-rc6 <licenses> (auto-service-aggregator-1.0-rc6.pom) | 1 | 206 |
| `androidx.lifecycle:lifecycle-livedata-core-ktx:2.11.0` | `lifecycle-livedata-core-ktx-2.11.0.aar` (408fac99b61a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-livedata-core-ktx-2.11.0.pom) | 0 | 77 |
| `androidx.core:core-ktx:1.20.0` | `core-ktx-1.20.0.aar` (9b37dab1d25a) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (core-ktx-1.20.0.pom) | 0 | 14 |
| `androidx.work:work-runtime-ktx:2.12.0` | `work-runtime-ktx-2.12.0.aar` (3289cd418c15) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (work-runtime-ktx-2.12.0.pom) | 0 | 14 |
| `androidx.fragment:fragment-ktx:1.9.2` | `fragment-ktx-1.9.2.aar` (03370a3d17d7) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (fragment-ktx-1.9.2.pom) | 0 | 12 |
| `androidx.activity:activity-ktx:1.13.0` | `activity-ktx-1.13.0.aar` (b5541dc5f74e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (activity-ktx-1.13.0.pom) | 0 | 0 |
| `androidx.collection:collection-ktx:1.6.0` | `collection-ktx-1.6.0.jar` (939b4a869764) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (collection-ktx-1.6.0.pom) | 0 | 0 |
| `androidx.lifecycle:lifecycle-common-java8:2.11.0` | `lifecycle-common-java8-2.11.0.jar` (895e71679cd3) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-common-java8-2.11.0.pom) | 0 | 0 |
| `androidx.lifecycle:lifecycle-runtime-ktx-android:2.11.0` | `lifecycle-runtime-ktx.aar` (1fead96607f8) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-runtime-ktx-android-2.11.0.pom) | 0 | 0 |
| `androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0` | `lifecycle-viewmodel-ktx-2.11.0.aar` (230af6c86607) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-viewmodel-ktx-2.11.0.pom) | 0 | 0 |
| `androidx.lifecycle:lifecycle-viewmodel:2.11.0` | `lifecycle-viewmodel-2.11.0.aar` (4b809cf9eb73) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-viewmodel-2.11.0.pom) | 0 | 0 |
| `androidx.savedstate:savedstate-ktx:1.5.0` | `savedstate-ktx-1.5.0.aar` (1de99f31e90d) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (savedstate-ktx-1.5.0.pom) | 0 | 0 |
| `androidx.tracing:tracing-ktx:2.0.5` | `tracing-ktx-2.0.5.aar` (a332a8e38a11) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (tracing-ktx-2.0.5.pom) | 0 | 0 |
| `com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava` | `listenablefuture-9999.0-empty-to-avoid-conflict-with-guava.jar` (b372a037d423) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <parent> com.google.guava:guava-parent:26.0-android <licenses> (guava-parent-26.0-android.pom) | 0 | 0 |
| `org.jetbrains.androidx.lifecycle:lifecycle-common-jvm:2.11.0` | `lifecycle-common-jvm-2.11.0.jar` (50a826ef0d1b) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-common-jvm-2.11.0.pom) | 0 | 0 |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime-android:2.11.0` | `lifecycle-runtime.aar` (add9ef2b1874) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-runtime-android-2.11.0.pom) | 0 | 0 |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0` | `lifecycle-runtime-compose.aar` (101ca4dc4e93) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (lifecycle-runtime-compose-android-2.11.0.pom) | 0 | 0 |
| `org.jetbrains.compose.animation:animation-android:1.13.0` | `animation.aar` (0642aff4e12e) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (animation-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.animation:animation-core-android:1.13.0` | `animation-core.aar` (b82d7323d656) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (animation-core-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.foundation:foundation-android:1.13.0` | `foundation.aar` (3be773458cf5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (foundation-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.foundation:foundation-layout-android:1.13.0` | `foundation-layout.aar` (ae2301283de4) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (foundation-layout-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.runtime:runtime-android:1.13.0` | `runtime.aar` (296fbd792a4c) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (runtime-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.runtime:runtime-saveable-android:1.13.0` | `runtime-saveable.aar` (8ebe7274b0e2) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (runtime-saveable-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-android:1.13.0` | `ui.aar` (38bc9f09a0a5) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-geometry-android:1.13.0` | `ui-geometry.aar` (2a561476e922) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-geometry-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-graphics-android:1.13.0` | `ui-graphics.aar` (ba509d329aef) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-graphics-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-text-android:1.13.0` | `ui-text.aar` (bc5e32ea3fde) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-text-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-unit-android:1.13.0` | `ui-unit.aar` (8d1add3b5744) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-unit-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.compose.ui:ui-util-android:1.13.0` | `ui-util.aar` (7718689d929f) | The Apache Software License, Version 2.0 | PERMISSIVE | POM <licenses> (ui-util-android-1.13.0.pom) | 0 | 0 |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.9.10` | `kotlin-stdlib-jdk7-1.9.10.jar` (ac6361bf9ad1) | The Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (kotlin-stdlib-jdk7-1.9.10.pom) | 0 | 0 |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.10` | `kotlin-stdlib-jdk8-1.9.10.jar` (a4c74d94d64c) | The Apache License, Version 2.0 | PERMISSIVE | POM <licenses> (kotlin-stdlib-jdk8-1.9.10.pom) | 0 | 0 |

## 6. 自检

- 跨构件重复类：0（前 50 见 JSON）
- 禁入前缀命中：无

> 本报告由 `tools/cleanroom_bytescan.py` 生成；机器可读产物见同名 `.json`。
