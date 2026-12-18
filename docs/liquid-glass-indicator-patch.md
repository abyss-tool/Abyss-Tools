# 液态玻璃指示器补丁说明（v2：材质校正 + 壁纸透传采样修复）

## 需求演进

- v1：修复「指示器滑到仪表盘时图标直接错位」→ 图标零位移 + 触碰反馈；
  长按按压形变 + 回弹；四项设置持久化。用户验收：错位修好了，但**液态玻璃效果做得不对**。
- v2（本补丁）：按官方材质规范重做效果；修复**「壁纸映射后液态玻璃没有了」**。

## 一、效果为什么不对（根因）

调研结论（详见同批《液态玻璃材质与壁纸采样研究报告》）：Apple 公开的
是**材质行为**而非可照抄的折射常数。WWDC25 Session 219 把 Liquid Glass
定义为「实时动态地折射、塑造和聚集光线」，高光响应几何与光源、阴影感知
背后内容、「视觉效果和动态表现从一开始就是作为整体设计的」；HIG《Materials》
的 regular/clear 是易读性策略，SwiftUI `interactive(_:)` / `GlassEffectContainer`
表达的是材质身份与容器合并语义。官方没有「按下等轴放大 X%、长按横向拉伸 Y%」
的数值规范。

v1 的「等轴膨胀 + 横向拉伸 + 径向光晕 / 侧边短弧光」是**发光贴纸**：
- 光心随手指移动，但玻璃边缘曲率不变；高光与 shape SDF 无因果关系；
- 本应保清的中心被发光盖住；
- 长按拉伸改变包围盒，内部采样位移场却没变；
- 形变发生在 `graphicsLayer` 的 scale 而非 shape / 材质本身。

## 二、v2 效果重做（FR-MATERIAL-001）

**一条原则：press / 长按 / 触碰只作为材质参数在绘制阶段消费，不新建 Draw 光斑节点。**

| 位置 | 改动 |
| --- | --- |
| `GlassMaterialParams.kt`（新增） | 纯函数模型：`lensPressGain` / `highlightPressGain` / `highlightAngle` / `dropletCornerPercent` / `lensAllowed`；全部系数标注为 Abyss 工程起始值，非 Apple 常数 |
| `Glass.kt` `AbyssGlassSurface` | 新增 `motion` / `touchProximity` / `shapeProvider` 三个可选参数（缺省零回归）；effects 阶段把 press 与触碰接近度连续调制进 `lens` 的折射高度/位移、`depthEffect`（长按确认）、`chromaticAberration`；highlight 阶段调制 `HighlightStyle.Default` 的 angle / falloff / alpha / width；`onDrawSurface` 的膜浓度随 press 微增。**blur 半径保持常量**（动画期间绝不重建 RenderEffect） |
| `AbyssGlassSurface` 动态形状 | `shapeBlock` 支持 provider，`graphicsLayer.clip` 与轮廓描边共用同一形状，lambda 只在绘制阶段调用（读 motion 不触发重组） |
| `AbyssGlassBottomBar` 液滴 | 长按演化 `RoundedCornerShape(percent)` 本身（lens / highlight / clip 共用），删除 `graphicsLayer` 的 `scaleX/scaleY` 形变，只留 2% 等轴「提起」；4a 透镜接 `motion` 与 `touchProximity`；**删除 4d-2 径向光晕层** |
| `AbyssLiquidRim.kt` | AGSL 新增 `uPress` uniform，specular/rim 沿同一 SDF 轮廓连续增强；渐变降级档同款按压增益（纯 paint 参数，零 GPU 管线） |
| `AbyssTouchRim.kt` | 不再产生 Draw 节点，只输出 0..1 触碰接近度（`touchProximityOf`）供材质层消费；图标零位移与静止零 invalidate 不变 |
| 设置页文案 | 「触碰边缘高光」→「触碰材质响应」；「长按形变」→「长按形状演化」（键与值域不变） |

低版本按能力级联：API 33+ 完整 lens + 动态高光；31–32 只有 blur + 方向高光；
更低与 SAFE 档走 tint + 描边。GPU/RuntimeShader 失败沿用既有 runCatching 单项守卫。

## 三、壁纸映射后液态玻璃消失（根因与修复，FR-MATERIAL-002）

**根因链**：`FLAG_SHOW_WALLPAPER` 只请求 WMS 把壁纸窗口合成在应用窗口
之后；窗口必须有透明区域才看得见。壁纸由 WallpaperService 在独立 Surface
绘制，不在应用 Compose/View 树内。Compose `graphicsLayer` / vendored
`layerBackdrop` 录制的是同一场景的绘制指令，`RenderEffect` 输入也是其所在
RenderNode —— **公开 API 不能读取最终窗口合成像素**。透明录制经过 blur /
lens 只会得到更透明、黑边或占位色，主观即「玻璃整个没有了」。

本仓 v0.12 已有 T2 位图镜像（`rememberSystemWallpaperMirror`），但
`effectiveBackdrop = if (transparencyLive && bridgeMirror == null) null else backdrop`
在三种情形下把玻璃链**整条置 null**（`AbyssGlassSurface` 落 M3 卡面档）：
动态壁纸无快照 / OEM 拒读 / 镜像首帧异步未返回（开桥必经窗口）。

**修复（视觉透明、录制不透明）**：
1. `effectiveBackdrop` 恒保持活源，不再因镜像不可得而关掉玻璃链；
2. 扩展 `rememberAbyssBackdrop(proxyColor: State<Color?>?)`：利用 vendored
   `LayerBackdropNode` 的 `recordLayer { onDraw }` 钩子，在**录制层第一笔**
   铺不透明语义色底色。它只在玻璃采样 pass 出现，屏幕上看不见，因此 T0
   真透传观感零变化，但 blur / tint / 方向高光有稳定输入；
3. 镜像不可得时 `LocalGlassSampleFidelity = SEMANTIC_PROXY`：`lensAllowed()`
   为 false（纯色折射只会放大黑边），保留 blur / tint / 方向高光作为
   **兼容玻璃**诚实降级，不冒充实时折射，也不退化成 M3 卡面；
4. 镜像可得时维持上游 T2 行为（壁纸位图画进底栏采样区、模糊后与实况
   不可辨）；代理色取 T1 语义色（`primaryColor`，零权限零像素读取），
   无快照回落 M3 表面色。

`RenderEffect.createBlurEffect` / `createRuntimeShaderEffect` 的输入是目标
RenderNode 内容，不能跨窗口采系统壁纸 —— 本补丁不把「给窗口背景加
RenderEffect」当作解法。

## 四、可持久化参数（键与默认不变）

| 设置键 | 默认 | 范围 | v2 语义 |
| --- | --- | --- | --- |
| `glass_zero_displacement` | true | — | 图标零位移 |
| `glass_touch_rim` | 0.75 | 0~1 | 触碰**材质响应**强度 |
| `glass_press_deform` | 0.10 | 0~0.25 | 长按**形状演化**幅度（圆角） |
| `glass_rebound_damping` | 0.5 | 0.3~1 | 回弹 spring 阻尼比 |

## 五、应用与验证

```bash
git apply --check liquid-glass-v2-full.patch   # 或 incremental（已应用 v1 时用）
git apply liquid-glass-v2-full.patch
bash tools/local_gate.sh --jvm                # 24 步 Python 门禁（与 CI 同源）
./gradlew test                                # 含 GlassMaterialParamsTest / AbyssTouchRimTest
```

验收契约：
- 按下 / 长按 / 滑动前后，图标节点 `getBoundsInRoot()` 完全相等；布局、命中区、文本基线稳定；
- 中心保持可读，边缘出现受 shape 约束的折射与 specular，**树中不存在独立径向发光贴纸**；
- T0 开或关都能明确报告采样源；镜像不可得时玻璃仍可见（兼容玻璃档）而非整条消失；
- 静止零 invalidate；任何能力不满足时进 SAFE 档而不是黑边 / 纯色块 / shader 崩溃。

A/B 对照建议：① 关 T0 + 应用内壁纸（真玻璃基线）；② 开 T0 + 强制镜像不可得
（兼容玻璃档）；③ 开 T0 + 镜像可得（折射壁纸镜像）。

## 六、资料分级

- 官方规范：Apple HIG《Materials》、WWDC25 Session 219、SwiftUI `Glass.interactive(_:)`
  / `GlassEffectContainer` 文档；Android Developers `WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER`、
  `RenderEffect`、`WallpaperManager`、Compose graphicsLayer / draw modifiers 文档；AOSP 壁纸窗口层级。
- 库实现：Kyant0/AndroidLiquidGlass（vendored `:vendor:backdrop`）的 `rememberLayerBackdrop` /
  `layerBackdrop` / `drawBackdrop` / `lens` / `Highlight` / `recordLayer` 源码，本次**零改动**。
- 社区经验：Compose Internals AGSL 液态玻璃实践、Liquid Glass 交互复盘
  （recorded layer 必须不透明、采样边界受 backdrop 约束、能力级联降级）。
- 工程推断：本补丁全部系数、代理层实现与分档策略（官方未公开任何 spring/折射/模糊常数）。
