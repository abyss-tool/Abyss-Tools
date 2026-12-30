# P8-B 技术方案与实施记录（publish_release.py 拆分 + 自测边界扩充）

> 批次：P8-B｜授权：负责人《Abyss Tools · P8 全阶段自主研发与合并授权书》（2026-12-30）
> 基线：分支 `feat/p8b-publish-split`（自 P8-D 尾 `27e0b3cb`，已入 main 历史链）｜远端 main 合并基点 `329ef674`（v0.12.176 / code 345）

## 1. 问题

`tools/publish_release.py` 单文件 1,712 行（N-ENG-012 台账登记件，过期线 v0.13.0），四类职责互相缠绕：

- 通道常量与发布说明门禁（fail-closed 裁决）；
- GitHub API 副作用（Release / 资产 / Contents 清单写）；
- 发布执行序列（预检 → 上传 → 清单装配签名 → 写后自检 → 镜像）；
- 174 例自测（纯函数夹具 + 本地 HTTP 夹具 + 全链路内存仿真）。

任一处改动的回归面 = 整个文件；auto-release 红灯时只能整文件通读定位。

## 2. 拆分设计（tools/publish/ 包 + 门面）

| 模块 | 行数 | 职责 |
|---|---|---|
| `publish/__init__.py` | 19 | 包文档 + `sys.path` 引导（兄弟模块以 tools/ 为根导入） |
| `publish/constants.py` | 22 | 通道常量（窗口 / 体积上限 / 汇总上限 / TOKEN / 仓库） |
| `publish/notes_model.py` | 57 | `die`（fail-closed 出口）+ 发布说明装配 + 交付模式裁决 |
| `publish/github_io.py` | 154 | GitHub API 副作用面：api / contents / 上传字节流 / 回读自验（mock 面） |
| `publish/channel_model.py` | 162 | 通道状态纯函数：索引窗口 / 归档 / changelog / channelHealth / skipReason |
| `publish/sequence.py` | 560 | `ensure_release_with_apk` + `_main_publish`（完整执行序列） |
| `publish/self_test.py` | 575 | 自测基线（原 165 例 + P8-B 新增 9 例边界用例） |
| 门面 `publish_release.py` | 314 | 原 docstring + `main()`（argparse 逐字未动）+ 全量再导出 |

### 2.1 层序与环依赖裁决（零行为变化的两处平移）

拆分时暴露一个真实的环：`notes_model` 需要 `die`（原在 IO 区），而 `ensure_release_with_apk`
（IO 区尾函数）需要 `notes_model.release_body_lines` 组装 Release 正文。裁决：

1. **`die` → `notes_model`**：fail-closed 出口落位 fail-closed 裁决模块，notes_model 零内部依赖；
   `github_io` 以 `from .notes_model import die` 转发再导出，既有 `publish.github_io.die` 引用路径不变。
2. **`ensure_release_with_apk` → `sequence`**：它做的是「组装 Release 载荷 + 幂等创建 + 资产上传」
   ——编排语义而非纯 IO。平移后 `github_io` 收敛为纯 api/contents/上传字节流/回读自验。

最终层序（无环，任意导入序均成立）：
`constants → notes_model → github_io → channel_model → sequence → self_test`。

### 2.2 消费面零变化

- 工作流（auto-release.yml / release.yml）：`python3 tools/publish_release.py …` 调用、全部参数、
  退出码、产物格式逐字不变（`main()` 原文迁移；`--self-test` 分支保留）。
- `validate_patch_channel.py`：`import publish_release` 读 `MAX_AGGREGATES / MAX_INDEX_BYTES /
  INDEX_WINDOW_TAGS` —— 门面再导出，自测 17 例绿。
- `bench_update.py`：`publish.apply_index_window / MAX_INDEX_BYTES / INDEX_WINDOW_TAGS` —— 同上，导入即通。
- `publish/__init__.py` 承接原文件模块级 `sys.path.insert` 引导（门面同款行原样保留）。

## 3. 自测扩充（授权书任务项：失败 / 重复运行 / 中断 / 重试）

在原「发布仿真①～⑥」之后，于同一内存发布仓夹具上新增：

| # | 边界 | 断言 |
|---|---|---|
| ⑦ | 重复运行 | 同 tag + 同 versionCode + 同摘要重发 → **幂等跳过，零写入零上传**（NB-24 auto-release/tag 双通道收敛） |
| ⑧ | 同 tag 异摘要 | 预检红灯（防不同字节覆盖已发布资产）且**拒绝发生在任何上传之前** |
| ⑨ | versionCode 回退 | 305 ≤ 通道现值 → 预检红灯且**拒绝发生在任何上传之前** |
| ⑩ | 中断 | version.json 写入第一笔 PUT 网络故障 → die；**三份通道清单零写入**（无半份可读状态）且中断点在资产上传之后（Release+APK 已就位） |
| ⑪ | 重试 | 恢复后重发同一发布 → 幂等复用既有 Release，清单完整落盘（version/changelog 同步） |

全部经内存仿真夹具（fake_api + minisign 摘要配对替身），**不触任何真实仓库 / Release / 凭据**。

## 4. 迁移保真审计

原文件 1,712 行 → 逐行对账：

- 非平凡逻辑行（含 def/class 锚）1,159 行**全数匹配**（出现于新包或门面，内容逐字一致）；
- 21 处未匹配**全部为有意改写**，逐条可解释：
  - 16 处 `globals()["…"]` 打桩点 → 模块属性打桩（`sequence.api / notes_model.die` 等，单文件全局
    补丁在多模块下须改为各模块绑定；拆分脚本对每处映射做 `count==1` 断言防漏）；
  - 1 处 AST 锚 `Path(__file__)` → `_FACADE`（自测在包内读门面文件）；
  - 3 处 `run()` 夹具扩展（`apk_bytes` 参数 / stub / `_main_publish` 调用——⑧⑪ 边界用例所需）；
  - 1 处 `sys.path.insert` 引导行 → 补回门面（带注释），语义原样。

## 5. 门禁事实源同批迁移

- `tools/landmarks.txt`：`def apply_index_window(` / `def build_channel_health(` 2 条地标 → `tools/publish/channel_model.py`（CLI 型地标 `--patch-file` / `--repair-delta` 留在门面 main()）。
- `tools/file_size_whitelist.txt`：销记 `publish_release.py` 行（314 行 < 1500）；`file_size_gate` 复跑绿（新最大件 `sequence.py` 560 行，无需登记）。
- sync_copy_ledger：publish_release.py 不属于任何跨仓同构家族（pr_guard / plugin-ci.yml 家族均不含），无台账动作。

## 6. 验证

| 检查 | 结果 |
|---|---|
| `publish_release.py --self-test` | ✅ 174 例全绿（原 165 + 新增 9） |
| `validate_patch_channel.py --self-test` | ✅ 17 例（阈值镜像对账含 publish_release 属性面） |
| `bench_update.py` 模块导入 | ✅ |
| CLI 形态 | ✅ 无参 argparse exit 2 / `--help` 逐字一致 |
| AST 未定义名扫描（6 模块） | ✅ 零未定义引用 |
| 逐行保真审计 | ✅ §4 |
| 37 步本地门禁（含步 7 自测基线：全部 tools --self-test 循环） | ✅ 全绿 |
| 全仓 JVM（CI 同款 `./gradlew test`，60 模块） | ✅ 3,513 例 / 0 失败 / 0 错误 / 0 跳过（60/60 模块有结果） |

## 7. 边界

- **未触碰** auto-release.yml / release.yml / 签名材料 / Secrets / 发布凭据（P8-C 冻结项零改动）。
- 未做任何真实发布网络操作；未上传、未创建 Release、未改真实版本（授权书 P8-B 安全条款）。
- 门面保留原 docstring 与 `main()` 原文 —— PR 的 tools/ 单文件净删 ~1,400 行，按 R6 附 `tools-rewrite:` 豁免行。
