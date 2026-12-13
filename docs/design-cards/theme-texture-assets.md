# 主题纹理位图补强 · 素材切图需求清单

> 精修批次（v0.12.x）· 适用档位：演出海报（Stompbox Gig）/ 毛线计数（Tuft Tally）。
> 代码侧接口已就位：`Modifier.stompboxTexture(slot)` 与 `Modifier.tuftTexture(slot)`
> （占位程序纹理已生效；位图到位后经 `LocalStompboxTextureAssets` /
> `LocalTuftTallyTextureAssets` 注入 Painter 即自动替换，业务面零改动）。

## 一、纹理位图需求（6 张）

出图总纪律：**平铺（tileable）优先**；WebP 无损（`cwebp -lossless`）为
主格式，含半透明渐变的卡纸类若压缩收益 < 10% 可用 PNG-8/24；深浅双档
各一张（深色档按各自 Night 色板重出，不做代码染色 —— 两档「黑」的
语义不同：Stompbox 深档墨墙 / Tuft 深档奶白剪影）。

| # | 资产 ID（槽位） | 建议规格 | 格式 | 使用位置（代码消费位） | 平铺/拉伸 | 精度要求 |
|---|---|---|---|---|---|---|
| 1 | `stompbox_canvas_paper`（CANVAS_PAPER） | 384×384dp 平铺块（1×/2×/3× → 384/768/1152px） | WebP 无损 | 奶油画布整屏底（`StompboxTextures` 占位 = 6pt 墨色点阵，α 0.05） | 平铺 | 颗粒可感不可读；α ≤ 0.06 |
| 2 | `stompbox_poster_field`（POSTER_FIELD） | 512×512dp 平铺块 | WebP 无损 | 钴蓝海报场（设置页 `StompboxPosterPreview` + 未来海报位） | 平铺 | 丝印网点 / 微渐变；禁模糊（风格卡 §7） |
| 3 | `stompbox_sticker_stock`（STICKER_STOCK） | 256×256dp 平铺块 | WebP 无损 | 方格贴纸 / 底栏格卡纸 | 平铺 | 顶部 35% 微渐变示意带（α ≤ 0.04） |
| 4 | `tuft_canvas_paper`（CANVAS_PAPER） | 384×384dp 平铺块 | WebP 无损 | 奶油画布整屏底（暖纸颗粒；占位 = 7pt 墨点，α 0.05） | 平铺 | α ≤ 0.06 |
| 5 | `tuft_sticker_sheen`（STICKER_SHEEN） | 512×512dp（上缘 30% 渐变带） | WebP 无损 | 贴纸卡 / 主按钮 / 底栏胶囊卡面高光 | 拉伸（垂直） | Surface→透明微渐变；α ≤ 0.10 |
| 6 | `tuft_knit_fabric`（KNIT_FABRIC） | 256×256dp 平铺块 | WebP 无损 | 大面积卡面针织底纹（swatch 逐针绘制的低保真替代） | 平铺 | V 形人字针，针距 8dp；α ≤ 0.06 |

### 出图参数同源（占位与位图共用令牌）

- Stompbox：`StompboxTextureTokens`（PaperGrainSpacing 6dp / α 0.05；
  FieldHatchSpacing 5dp / α 0.07；Sheen 带 35% / α 0.04）。
- Tuft：`TuftTallyTextureTokens`（PaperGrainSpacing 7dp / α 0.05；
  Sheen 带 30% / α 0.10；KnitStitchSpacing 8dp / α 0.06）。
- 色值：出图请用各 `*Colors` 令牌的档位原值（如 Tuft 深档 ink 为奶白
  `#FBE9E1`，非浅档牛血红）。

### 替换步骤（UI 同学只需三步）

1. 出图放入 `core/designsystem/src/main/res/drawable-nodpi/`（命名 =
   资产 ID + 档位后缀，如 `stompbox_canvas_paper_light.webp`）。
2. 在装配点构造 `StompboxTextureAssets(canvasPaper = painterResource(...), ...)`
   并 `CompositionLocalProvider(LocalStompboxTextureAssets provides assets)`。
3. 验收：占位纹理消失、位图无缝平铺、深浅档各自正确 —— 无需改任何
   业务 Composable（`Modifier.*Texture` 调用位不动）。

## 二、字体资产（本批次已完成引入，此处留档）

| 字体 | 用途 | 资产 | 授权 |
|---|---|---|---|
| Archivo Black | Stompbox 大标题 / 标签字族（`StompboxDisplayFont`） | `res/font/archivo_black.ttf`（Latin 子集 47KB） | OFL-1.1，见 `font-licenses/Archivo-Black-OFL.txt` |
| Baloo 2（600/700/800） | Tuft 大标题 + 圆润行文（`TuftTallyDisplayFont` / `TuftTallyTextFont`） | `res/font/baloo2_{semibold,bold,extrabold}.ttf`（各约 44KB，含 tnum 表格数字） | OFL-1.1，见 `font-licenses/Baloo-2-OFL.txt` |

- 均可商用、可再分发（OFL-1.1）；子集化仅裁剪字形（Latin + 全部排版
  特性保留），未改字体文件本体，授权条款持续满足。
- 中文回退：两族均不含 CJK 字形，中文经系统缺省回退链渲染（海报/毛线
  语汇的大字位本就是拉丁字符与数字，落位正确；正文中文观感不受影响）。

## 三、遗留位图位（暂缓，非本清单义务）

- 波浪头真实针织布纹理（当前 Canvas S 曲线 + 虚线针迹已达标，若后续
  要「实拍质感」再立项）；
- 吉祥物（线轴）位图版（当前全 Canvas 平涂，风格卡 §4 原义即「画出来」）。
