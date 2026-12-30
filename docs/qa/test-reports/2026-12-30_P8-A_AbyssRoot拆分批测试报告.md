# P8-A AbyssRoot 拆分批测试报告（N-ENG-012 file_size · 台账销记）

> 批次：P8-A（P8 全阶段授权书第四节）｜ 基线：main `971d6dd4` → 分支 `feat/p8a-abyssroot-split`（合入 v0.12.174 bump 后 HEAD 见 PR）
> 结论：**零行为拆分**——拆分前先钉 16 例新测试基线；拆分后全仓 60 模块 **3,513 例 0 失败 0 跳过**、双壳双变体编译通过、37 步门禁 EXIT=0。

## 1. 拆分前行为基线（原文件上钉住，全绿后才动刀）

| 测试类 | 例数 | 覆盖 |
|---|---|---|
| `AbyssBackStackTest`（新增） | 14 | 初始栈 / push-pop 穿底保护 / lastAction / replace 栈深不变 / replace 空栈 / selectTab 合法换根 / **非法索引 fail-closed 不动栈** / tabIndex 四根映射与详情页 -1 / tabDirection 符号（含详情页入口）/ 门禁标记生命周期（pop·replace·selectTab 三路丢弃）/ stateKey 与序列化 token 同源 / stateKey 唯一性 |
| `AbyssNavShellDispatchTest`（既有） | 3 | 兜底钳制（P6 批已立） |
| `AbyssNavigationStateTest`（既有） | 5 | 序列化往返（P6 批已立） |

实施期修正 1 例测试设计错误（`replace` 的门禁标记丢弃语义是「仅被替换页自身的键」）——修正测试以钉住真实语义，未改生产代码。

## 2. 拆分后新增测试

| 测试类 | 例数 | 覆盖 |
|---|---|---|
| `AbyssScreenHostModelTest` | 2 | `isDetailOpaqueScreen`：四根 tab 透明；一切非根屏（含 Anur 栏外根、二级、三级、工具页）算二级页 |

## 3. 全仓验证（CI 同款命令）

| 检查 | 结果 |
|---|---|
| 全仓 JVM（`gradle test`，60 模块全部含测试模块，fail-closed 核对模块数） | ✅ **3,513 / 3,513，0 失败 / 0 跳过**（基线 3,499 + 本批 +14；app 38→52） |
| `:app:compileDebugKotlin` / `:app:compileReleaseKotlin`（双壳双变体） | ✅ 通过 |
| 37 步门禁 `local_gate.sh --jvm` | ✅ **EXIT=0**（spec-lint 422/422；地标 **450** 全在位；file_size 台账 1 件在册（publish_release.py，P8-B 处理）；test-presence 1 件 vendored 豁免；module-registry 61；sync-copy 14 家族；归墟不变式 I-1~I-12 与 AIDL 契约；外观 A1~A10） |
| PR Guard 差分扫描 | ✅ 通过 |
| I-10 双壳纪律（`ui/` 下 `registry.shellGateway`） | ✅ 0 命中；`nexusShellGateway` 注入面在 AbyssRoot / AbyssToolRoutes / PagingTabContent 在位 |
| 提取保真度 | ✅ 逐行对照零未解释丢失（见实施记录 §4） |

## 4. 门禁事实源迁移（同批）

`hud_global_coverage_lint`（PATH_ROOT 消费锚点重钉 + 夹具更新）、`ui_token_lint` / `motion_transition_lint`（换页链路扫描面补 `AbyssScreenHost.kt`）——三者 `--self-test` 全绿；均为主仓专属门禁，不涉及跨仓同构台账（已核对 sync_copy_ledger）。

## 5. UNTESTED 登记

零行为拆分，不新增 Android 面验证项；App 壳实机布局观感随 L6 真机清单既有登记，不冒测。
