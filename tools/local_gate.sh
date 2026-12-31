#!/usr/bin/env bash
#
# N-ENG-001 · 本地可复现门禁（M1，P1）
#
# 目标：一条命令在本地跑出与 GitHub Actions CI 相同的门禁结果，
#      杜绝「CI 绿本地红 / 本地绿 CI 红」（FR-003）。CI 的 manifests
#      任务直接调用本脚本 --jvm 模式 —— 两侧共用同一入口，永不漂移；
#      合并判决仍以 GitHub Actions 为唯一事实源（AGENTS.md 纪律）。
#
# 用法：
#   bash tools/local_gate.sh            # 全量：Gradle 双变体构建 + 单测 + 全部 Python 门禁
#   bash tools/local_gate.sh --jvm      # 轻量：仅 Python 门禁（无需 JDK / Android SDK）
#   bash tools/local_gate.sh --gradle   # 仅 Gradle（assembleDebug/Release + test）
#
# Python 门禁共 38 步（与 ci.yml manifests 注释逐条对齐；D-3 修正：
# 文件头此前的 [1/9]…[9/9] 为历史残留 —— 实际步骤数以 echo 标签为准；
# N-UPD-004 起新增 [15/20] 差分链契约门禁；DC-019 第七轮起新增
# [16/20] 参考图标定常量门禁；N-ANIM-002 起新增 [17/20] 换页动效门禁；
# N-UPD-005 起新增 [18/20] 进度条 stop indicator 防回潮门禁；
# FEAT-046 起新增 [19/20] 夜之城皮肤相似度门禁；
# N-DSG-001 起新增 [20/20] 伪装策略路由元数据门禁；
# N-UI-008 起新增 [21/21] 深渊 HUD 装饰串门禁；
# N-NXS 批次顺延归墟静态不变式门禁至 [22/22]；N-NXS-003 实现批次追加归墟 AIDL 契约门禁至 [23/25]；N-DSG-002 追加 UI 接线门禁至 [31/32]；N-SCN-002 追加场景引擎 v2 门禁至 [32/32]；N-ENG-012（代码审查防回潮批次）追加 4 步至 [36/36]（审查第 5 项 sensitive_api_gate.py 为 PR-diff 门禁，接入 ci.yml pr-guard 作业，与 pr_guard.py 同款不占本清单）；N-APR-001（界面设置跨插件生效）追加外观跨进程门禁至 [37/38]；P11-B（多模式权限后端基础设施）追加操作目录与放行面冻结门禁至 [38/38]：
#   [1/38] validate_manifests.py  通道夹具 schema + 版本单一事实源
#   [2/38] validate_appinfo.py    AppInfo ↔ gradle ↔ README（CORE-002 FR-005）
#   [3/38] spec_lint.py           N-ENG-008 规格登记完整性
#   [4/38] ui_text_budget.py      UI-001 文案预算
#   [5/38] validate_release_notes.py --markdown   N-ENG-010 逐文件
#   [6/38] 语言门禁               lang_budget / Shell 模板 / Lua 策略包（N-LANG-001/003/004）
#   [7/38] 门禁自测基线           循环所有实现 --self-test 的门禁脚本（坏输入必须被拒）
#   [8/38] landmark_check.py      N-ENG-011 地标完整性（合并静默回退守卫）
#   [9/38] verified_action_guard.py  SHL-009 + N-ACC-001：verify/rollback
#                                   完整性 / 静默吞错 / Composable 直调 Shizuku /
#                                   无障碍滥用红线（dispatchGesture 等）
#   [10/38] ui_token_lint.py     M3E 改版 §10：业务页硬编码 token 门禁
#                                   （DC-020 起分页路径 /ui/paging/** 加扫
#                                   T3c/T3d：ValueAnimator.ofFloat 字面量 /
#                                   setDuration 硬编码时长；例外须带过期版本，
#                                   过期行报错）
#   [11/38] ui_state_matrix.py   M3E 改版 §10：四态控件四通道完备性门禁
#   [12/38] ui_contrast_lint.py  ARC-013 §7.2：已适配功能域 Text 显式取色门禁
#   [13/38] dcl_guard.py         N-DCL-001：DexClassLoader/PathClassLoader
#                                   构造点五类坏写法红线（归口/校验/内部存储）
#   [14/38] policy_contract_test.py  N-POL-001/N-SCN-001/N-VIZ-001
#                                   新契约夹具校验（DC-016/DC-017/DC-018
#                                   镜像 + 坏输入自测 + 遥测零网络静态
#                                   断言 N-VIZ-001 AC-002）
#   [15/38] validate_patch_channel.py  N-UPD-004 差分链契约门禁（DC-010 镜像：
#                                   摘要 64hex / chunk 成对 / 链无环 / 聚合窗口≤8 /
#                                   体积比≤0.5 + 坏输入自测）
#   [16/38] validate_blur_reference.py  DC-019 参考图标定常量门禁（未标定态
#                                   诚实 null / 已标定八字段 + 64hex hash 与夹具
#                                   一致 / 坏输入自测）
#   [17/38] motion_transition_lint.py  N-ANIM-002 换页动效链路门禁
#                                   （M1 零飞行 sharedBounds / M2 零晃动
#                                   缩放纵向视差倾斜 / M3 转场底色恒定 /
#                                   M4 参数二次断言 / M5 flag 解耦；
#                                   P0 存量 TODO 模式 → P4 转 --strict
#                                   硬失败，--self-test 自入 [7] 基线）
#   [18/38] progress_indicator_lint.py  N-UPD-005 P0 进度条 stop indicator
#                                   防回潮门禁（确定态裸调 M3 进度条且未
#                                   显式关闭 drawStopIndicator / stopSize
#                                   即红；core:designsystem 封装层为唯一
#                                   豁免面；--self-test 自入 [7] 基线）
#   [19/38] check_hud_accent_gate.py   N-UI-008 合并批次 HUD 强调色
#                                   线族门禁（三线族冻结 hex / WCAG 对比
#                                   度 / fail-closed / 夜之城整档替换路线
#                                   退役守卫含字体资产 / 换装链路与随机触发
#                                   接线锚点；--self-test 自入 [7] 基线）
#   [20/38] route_metadata_lint.py
#   [21/38] hud_decoration_lint.py   N-UI-008 HUD 装饰串零 strings.xml
#                                   + 冻结表三源同值 + 语义清空锚点
#   [22/38] hud_global_coverage_lint.py  N-UI-008 M5 全局覆盖门禁（九锚点 /
#                                   四装配点 / 隔离红线 / 零漂移 / 语义清空）
#   [23/38] nexus_invariant_gate.py  归墟静态不变式门禁（N-NXS-002 / ADR-020：
#                                   Provider 恰 7 项 + ABYSS_NEXUS 不虚标 /
#                                   PrivilegeClient 与授权动作唯一 / core:privilege
#                                   零 Android 依赖 / targetSdk 28 / 净室无上游
#                                   二进制与 XStealth / HookScope 禁止项齐备 /
#                                   授权点唯一 / I-10 功能页注入面零直连 +
#                                   取权调用图不扩散 / I-11 后台直连登记制；
#                                   --self-test 自入 [7] 基线）
#   [24/38] nexus_aidl_gate.py      归墟 AIDL 契约门禁（N-NXS-003 D-6：契约文件
#                                   唯一 / INexusRuntime 四方法齐全 /
#                                   Parcelable 字段顺序一致 / 禁反射替代；
#                                   --self-test 自入 [7] 基线）
#   [25/38] preview_share_gate.py  N-FPV-010 预览分享入口门禁（ACTION_SEND +
#                                   DEFAULT + mimeType；带 --self-test，自入 [7] 基线）
#   [26/38] validate_anur.py        ANUR-1 官方示例门禁（FEAT-048：示例包验签 /
#                                   APK 内置资产与 samples 字节一致 / 固定哈
#                                   希表新鲜度；anur_tool.py 纯标准库 Ed25519，
#                                   --self-test 自入 [7] 基线）
#   [27/38] statusbar_scope_gate.py N-SBAR-001 / ADR-021 状态栏能力边界门禁
#                                   （S1 代码与字符串行无「修改系统状态栏」肯定
#                                   表述 / S2 res 零厂商特征串 / S3 功能清单无开机
#                                   自启接收器与无障碍服务；--self-test 自入
#                                   [7] 基线）
#   [28/38] statusbar_overlap_gate.py N-SBAR-002 / ADR-021 决策 11 状态栏重叠
#                                   裁决门禁（O1 伪装模块零冒称 / O2 状态栏区域
#                                   覆盖层只两处且都过单活闸门 / O3 渲染器只认
#                                   OverlapDecision / O4 覆盖层读回是几何读回 /
#                                   O5 契约常量同源；--self-test 自入 [7] 基线）
#   [29/38] channel_reachability_gate.py  N-UPD-006 通道可达性门禁（健康通道
#                                   夹具必须判 HEALTHY：latestTag 入边 ≥ 1 /
#                                   窗口 8 基座可达 / 交付声明一致 / 热索引
#                                   ≤ 32 KiB；--self-test 自入 [7] 基线）
#   [30/38] bench_update.py         N-UPD-006 通道策略基线（同一快照按全量索引
#                                   与滚动窗口两种策略裁决逐基座下载字节；
#                                   滚动窗口后热索引必须 ≤ 32 KiB；
#                                   --self-test 自入 [7] 基线）
#   [31/38] route_ui_lint.py        N-DSG-002 伪装策略 UI 接线门禁（六态
#                                   映射 / 五锚点 / 零命令下发 / EffectTone
#                                   枚举；--self-test 自入 [7] 基线）
#   [32/38] scenario_v2_gate.py     N-SCN-002 场景引擎 v2 契约与能力边界门禁
#                                   （S1 契约常量 / 枚举 / 作用域矩阵三源同值 /
#                                   S2 perApp 无通配无重复 ≤64 / S3 命令面白名单 /
#                                   S4 冒称文案红线 + 诚实锚点 / S5 守护位一致性 /
#                                   S6 迁移桥与信封锚点 / S7 预览零网关；
#                                   --self-test 自入 [7] 基线）
#   [33/38] module_registry_gate.py N-ENG-012 模块登记三方一致门禁（settings
#                                   include ↔ 磁盘目录 ↔ README 总数句，根工程
#                                   +1 显式口径；--self-test 自入 [7] 基线）
#   [34/38] file_size_gate.py       N-ENG-012 超长文件拆分计划门禁（>1500 行
#                                   须登记拆分计划 + 过期版本，过期即红；
#                                   --self-test 自入 [7] 基线）
#   [35/38] test_presence_gate.py   N-ENG-012 无测试模块登记制门禁（vendored
#                                   常驻豁免须理由，其余限时补齐，僵尸登记
#                                   销记；--self-test 自入 [7] 基线）
#   [36/38] sync_copy_gate.py       N-ENG-012 跨仓同构同步台账门禁（唯一
#                                   事实源 + 同步目标清单 + 哈希一致，drift
#                                   必须定性；--self-test 自入 [7] 基线）
#   [37/38] appearance_scope_gate.py N-APR-001 外观跨进程生效与 Apex Agent
#                                   冻结门禁（A1 冻结哈希与接线锚 / A2 白名单
#                                   恰三包与双向鉴权 / A3 同源解析与四装配点
#                                   自检锚 / A4 BASE 冻结表 + 11 字体夹具 +
#                                   外观键全覆盖 / A6 契约镜像规范化哈希 /
#                                   A8 载荷边界零主题 JSON / A9 诚实边界 /
#                                   A10 登记；--self-test 自入 [7] 基线）
##   [38/38] operation_catalog_gate.py N-RTB-001 P11-B 操作目录与放行面冻结
#                                   门禁（P1 SPI 八方法零漂移 / P2 allows()
#                                   消费点冻结表（13 处代码调用点） / P3 目录
#                                   命令零拼串 / P4 OperationCapableBackend
#                                   执行面冻结（P11-B 零实现） / P5 daemon
#                                   解耦锚点（死锁②） / P6 目录↔静态矩阵双源；
#                                   --self-test 自入 [7] 基线）
#
# 环境要求（FR-002：版本钉死，与 AGENTS.md 工具链整组对齐，勿单独升降）：
#   - JDK 17（temurin 推荐）
#   - Android SDK：compileSdk 37 平台包（build-tools 版本由 AGP 9.1.1 自取）
#   - Gradle 无需安装：仓库 wrapper（9.3.1）自动拉取发行版
#   - Python 3.10+（stdlib 即可，无第三方依赖）
#
# 签名材料（可选，FR-004）：ABYSS_KEYSTORE_FILE / ABYSS_KEYSTORE_PASSWORD /
#   ABYSS_KEY_ALIAS / ABYSS_KEY_PASSWORD 环境变量，或 local.properties 同名项。
#   缺失时 assembleRelease 自动降级为未签名产物（app/build.gradle.kts 既有
#   语义，与 CI fork PR 同款）—— 编译门禁照常执行，发布门禁由 release.yml
#   的发布者指纹校验兜底。
#
# 退出码：0 = 全部门禁通过；非 0 = 存在失败（fail-closed，不静默降级）。

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

MODE="${1:-full}"
case "$MODE" in
  full)     RUN_GRADLE=1; RUN_PYTHON=1 ;;
  --jvm)    RUN_GRADLE=0; RUN_PYTHON=1 ;;
  --gradle) RUN_GRADLE=1; RUN_PYTHON=0 ;;
  *)
    echo "用法: bash tools/local_gate.sh [full | --jvm | --gradle]" >&2
    echo "  full      Gradle 双变体构建 + 单测 + 全部 Python 门禁（默认）" >&2
    echo "  --jvm     仅 Python 门禁（无需 JDK / Android SDK）" >&2
    echo "  --gradle  仅 Gradle 构建与单测" >&2
    exit 2
    ;;
esac

echo "── N-ENG-001 本地门禁 · 模式: $MODE ─────────────────────────────"

# ── Gradle 部分（与 ci.yml build 任务同一组任务）──────────────────────
run_gradle() {
  # FR-004：签名材料缺失 → 显著提示后照常执行（未签名降级语义在 Gradle 侧）
  if [ -z "${ABYSS_KEYSTORE_FILE:-}" ] || [ ! -f "${ABYSS_KEYSTORE_FILE:-}" ]; then
    echo "⚠ 未检测到 release 签名材料（ABYSS_KEYSTORE_FILE）—— assembleRelease 将产出未签名 APK"
    echo "  （与 CI fork PR 同语义；发布门禁由 release.yml 指纹校验兜底）"
  fi
  ./gradlew assembleDebug assembleRelease --stacktrace
  ./gradlew test --stacktrace
  echo "✓ Gradle 门禁通过：assembleDebug + assembleRelease + test"
}

# ── Python 门禁部分（与 ci.yml manifests 任务同一组脚本）──────────────
run_python_gates() {
  echo "── [1/38] 通道清单 / 夹具 / 版本单一事实源（validate_manifests.py）"
  python3 tools/validate_manifests.py

  echo "── [2/38] AppInfo 单一事实源一致性（CORE-002 FR-005：AppInfo ↔ gradle ↔ README）"
  python3 tools/validate_appinfo.py

  echo "── [3/38] Spec-Lint（N-ENG-008）"
  python3 tools/spec_lint.py

  echo "── [4/38] UI 文案预算（UI-001）"
  python3 tools/ui_text_budget.py

  echo "── [5/38] 发布说明质量门禁（N-ENG-010，逐文件）"
  shopt -s nullglob
  local_files=(docs/release-notes/v*.md)
  shopt -u nullglob
  if [ "${#local_files[@]}" -eq 0 ]; then
    echo "主仓没有任何 docs/release-notes/v*.md —— N-ENG-010 要求每版本附说明" >&2
    exit 1
  fi
  for f in "${local_files[@]}"; do
    echo "校验 $f"
    python3 tools/validate_release_notes.py --markdown "$f"
  done
  # C-01 跨版本归属断言：同一 PR 只归属首次发布版本的说明 —— 旧聚合窗口
  # 固定取最近 50 条提交，同一批 PR 重复出现在连续多版说明里（v0.11.51
  # 列了 #158–#167 旧 PR）。gen_release_note 已修窗口边界，此处守回归。
  python3 tools/validate_release_notes.py --cross-version docs/release-notes
  echo "✓ ${#local_files[@]} 份发布说明全部通过质量门禁（含跨版本归属断言）"

  # ── [6] 语言门禁（N-LANG-001 §3.3 / N-LANG-003 / N-LANG-004）─────
  # 三条门禁都先跑 --self-test：空跑通过（当前尚无 .sh/.lua 资产）无法区分
  # 「规则通过」与「规则失灵」，自检是这条门禁唯一诚实的证据。
  echo "── [6/38] 语言门禁（lang_budget + Shell 模板 + Lua 策略包）"
  python3 tools/lang_budget.py --self-test
  python3 tools/lang_budget.py
  python3 tools/validate_shell_templates.py --self-test
  python3 tools/validate_shell_templates.py
  python3 tools/validate_lua.py --self-test
  python3 tools/validate_lua.py

  # ── [7] 门禁自测基线（Gate Self-Test Baseline）────────────────────
  # 目标：把「人工一轮轮深挖才发现门禁脚本本身有缺陷」变成 CI 自动发现。
  # 做法：循环运行所有支持 --self-test 的门禁脚本，坏输入夹具必须被拒、
  #       行号必须准确 —— 规则修好与规则失灵由此可区分。
  # 自动发现而非硬编码清单：脚本只要真正实现了 --self-test（代码中以
  # 引号形式出现该参数）就会被纳入，新脚本自带自测即自动上基线。
  echo "── [7/38] 门禁自测基线（循环所有 --self-test）"
  shopt -s nullglob
  local_self_test_scripts=(tools/*.py)
  shopt -u nullglob
  local_self_test_ran=0
  for py in "${local_self_test_scripts[@]}"; do
    if grep -qE "['\"]--self-test['\"]" "$py"; then
      echo "  → $py --self-test"
      python3 "$py" --self-test
      local_self_test_ran=$((local_self_test_ran + 1))
    fi
  done
  if [ "$local_self_test_ran" -eq 0 ]; then
    echo "没有任何门禁脚本实现 --self-test —— 自测基线为空，fail-closed 拒绝通过" >&2
    exit 1
  fi
  echo "✓ $local_self_test_ran 个门禁脚本自测通过"

  # ── [8] 地标完整性（N-ENG-011）────────────────────────────────
  # 合并静默回退守卫：已合入的功能入口必须仍在代码里。PR #102 曾被并行分支
  # 在合并时整体盖回旧版本 —— 两侧 CI 全绿，功能静默消失，直到人工读代码
  # 才发现。有意删除功能时须在同一个 PR 修改 tools/landmarks.txt。
  echo "── [8/38] 地标完整性（N-ENG-011 合并静默回退守卫）"
  python3 tools/landmark_check.py

  # ── [9] 生效态断言静态门禁（SHL-009 + N-ACC-001 V4）──────────────
  # 《Abyss-Tools 功能实现调研与重写方案》附录 A 的落地门禁：
  #   V1 VerifiedAction 构造必须带 verify / rollback，禁止 verify = { true }
  #      假动作（A.5.5 退出判据：local_gate --jvm 拦得住假 action）；
  #   V2 禁止空 catch / 空 onFailure（根因六：静默吞错 = 功能不存在）；
  #   V3 禁止 Composable 内直调 Shizuku（AGENTS.md 模块纪律 5）；
  #   V4 无障碍滥用红线：dispatchGesture / performAction / 冒称
  #      isAccessibilityTool=true 一律 CI 失败（N-ACC-001 FR-005）。
  echo "── [9/38] 生效态断言静态门禁（SHL-009 / N-ACC-001 verified_action_guard.py）"
  python3 tools/verified_action_guard.py

  # ── [10] 业务页硬编码 token 门禁（M3E 改版 §10）────────────────
  #   颜色 / 形状 / 动效一律走主题 token（colorScheme / shapes /
  #   motionScheme）；存量例外显式登记在 tools/ui_token_whitelist.txt
  #   （fail-closed：缺关联编号即红；对已收敛文件的过期行同样报错）。
  echo "── [10/38] UI token 门禁（M3E 改版 ui_token_lint.py）"
  python3 tools/ui_token_lint.py

  # ── [11] 四态控件四通道完备性门禁（M3E 改版 §10 / D-2）─────────
  #   EffectBadge 四态必须同时具备 颜色 role / 图标 / 形状 / 文案 四通道，
  #   缺一即红 —— 防止后人把状态退化回「一个绿点」（色彩不得单独表意）。
  echo "── [11/38] 四态四通道矩阵门禁（M3E 改版 ui_state_matrix.py）"
  python3 tools/ui_state_matrix.py

  # ── [12] 文本显式取色门禁（ARC-013 §7.2 / N-UI-001 D-03）──────
  #   承载信息的 Text 必须显式 color =（深色 / Mono 档下 LocalContentColor
  #   缺省纯黑 —— 未取色 Text 黑底黑字近乎不可见的回归防线）；Button 族 /
  #   AlertDialog / M3 FilterChip 等组件托管容器豁免（contentColor 由组件
  #   提供）；存量例外 fail-closed 登记在 tools/ui_contrast_whitelist.txt。
  #   扫描面 = 已全量适配的功能域（feature/plugins），扩面随后续适配批次推进。
  echo "── [12/38] 文本显式取色门禁（ARC-013 ui_contrast_lint.py）"
  python3 tools/ui_contrast_lint.py

  # ── [13] DCL 构造点红线（N-DCL-001 FR-007）────────────────────
  #   DexClassLoader / PathClassLoader 构造只允许出现在 core/plugin 且
  #   必须带摘要 + 签名校验证据、内部存储断言；外部存储 / 远程 dex 一律拒 ——
  #   为 N-PLG-001 预置「先加载后补安全」的静态防线。
  echo "── [13/38] DCL 安全加固门禁（N-DCL-001 dcl_guard.py）"
  python3 tools/dcl_guard.py

  # ── [14] 新契约夹具校验（N-POL-001 / N-SCN-001 / N-VIZ-001）─────
  #   abyss-policy-v1（DC-016）等夹具镜像校验 + 坏输入自测（DC-010 纪律
  #   的扩展步）。
  echo "── [14/38] 新契约夹具校验（policy_contract_test.py）"
  python3 tools/policy_contract_test.py

  # ── [15] 差分链契约门禁（N-UPD-004）────────────────────────────
  #   通道夹具即契约镜像（DC-010）：摘要 64hex / chunkSize ↔ chunkSha256s
  #   成对 / patches 链无环 / aggregates toTag == latestTag / 窗口 ≤ 8 /
  #   体积比 ≤ 0.5；带 --self-test（自动纳入 [7/38] 自测基线）。
  echo "── [15/38] 差分链契约门禁（N-UPD-004 validate_patch_channel.py）"
  python3 tools/validate_patch_channel.py

  # ── [16] 参考图标定常量门禁（DC-019 · N-WP-007 第七轮）─────────
  #   未标定态诚实（PROFILE = null，无 reference 档 UI，FR-019 无假
  #   成功）；已标定八字段 + 64hex hash 与 tools/fixtures/reference.hash
  #   一致；带 --self-test（自动纳入 [7/38] 自测基线）。
  echo "── [16/38] 参考图标定常量门禁（DC-019 validate_blur_reference.py）"
  python3 tools/validate_blur_reference.py

  # ── [17] 换页动效链路门禁（N-ANIM-002 §5.3，P4 起硬失败）──────────
  #   零飞行（M1 sharedBounds 全链路下线）/ 零晃动（M2 缩放 / 纵向 /
  #   it÷8·÷12 视差 / rotation）/ 转场底色恒定（M3 禁 animateFloatAsState
  #   渐变）/ 参数二次断言（M4）/ 灰度 flag 解耦（M5）。
  #   P0 落库时存量命中为 TODO 警告形态；P4 收口（SharedTransition.kt 删除、
  #   换页链路全直切）起转 --strict 硬失败 —— 任何禁用符号回归即红。
  echo "── [17/38] 换页动效链路门禁（N-ANIM-002 motion_transition_lint.py --strict）"
  python3 tools/motion_transition_lint.py --strict

  # ── [18] 进度条 stop indicator 防回潮门禁（N-UPD-005 P0）──────────
  #   material3 1.5.0 确定态进度条默认在轨道末端绘制 stop indicator 小圆点
  #   （下载进度条末端常驻小点的根因）；core:designsystem 封装层显式关闭
  #   （drawStopIndicator = {} / stopSize = 0.dp）后，本门禁拦住业务页
  #   裸调回潮：任何确定态 LinearProgressIndicator / LinearWavyProgressIndicator
  #   调用未显式关闭 stop 参数即红（带 --self-test，自入 [7] 基线）。
  echo "── [18/38] 进度条 stop indicator 防回潮门禁（N-UPD-005 progress_indicator_lint.py）"
  python3 tools/progress_indicator_lint.py

  # ── [19] HUD 强调色线族门禁（N-UI-008 合并批次）────────────────────
  #   合并批次（赛博朋克2077 = 深渊HUD主线）的静态可验收部分：[S1] 三线族
  #   冻结 hex（义眼红 / 霓虹青 / 荧光黄 11 token × 3 档）/ [S2] WCAG
  #   对比度红线（信息层 ≥4.5:1、图形 ≥3:1）/ [S3] 强调色解析 fail-closed
  #   / [S3b] 皮肤档回潮守卫（CyberpunkSkin 零出现）/ [S3c] 夜之城整档
  #   替换路线退役守卫（NightCity / 赛博拉丁字体 / glitch 宿主等 token 与
  #   字体资产在 main 源集零出现）/ [S4] 关闭态零漂移 + 四装配点 accent
  #   接线 + App 壳随机触发接线锚点。与 core:designsystem
  #   HudAccentSchemeTest / CyberpunkAccentRandomizerTest 单测互为双保险；
  #   带 --self-test 自入 [7/38] 自测基线。
  echo "── [19/38] HUD 强调色线族门禁（N-UI-008 合并批次 check_hud_accent_gate.py）"
  python3 tools/check_hud_accent_gate.py

  # ── [20] 伪装策略路由元数据门禁（N-DSG-001）──────────────────────
  #   报告第六章「策略路由设计」/ 第五章「四层判定」的静态防线：
  #   每条路由五元元数据（suite / maxLayer / requires / persistent /
  #   recovery）齐全 / 套件分组完整 / 路由名与权威清单一致 / 判定内核
  #   fail-closed 哨兵在位；带 --self-test（自动纳入 [7] 自测基线）。
  echo "── [20/38] 伪装策略路由元数据门禁（N-DSG-001 route_metadata_lint.py）"
  python3 tools/route_metadata_lint.py

  # ── [21] HUD 装饰串门禁（N-UI-008 §2.3）──────────────────────
  #   装饰串治理三断言：[H1] HUD 装饰串零 strings.xml（不进资源文案 /
  #   不参与 UI-001 文案预算计数 / 不参与朗读，AC-3）；[H2] 冻结串表
  #   三源同值（HudDecor / 本门禁 / HudThemeTest，与夜之城冻结色板
  #   同构的镜像纪律）；[H3] 装饰层语义清空锚点在位（T07 / AC-5）。
  #   带 --self-test（自动纳入 [7] 自测基线）。
  echo "── [21/38] HUD 装饰串门禁（N-UI-008 hud_decoration_lint.py）"
  python3 tools/hud_decoration_lint.py

  # ── [22] 深渊 HUD 全局覆盖门禁（N-UI-008 M5）──────────────────
  #   覆盖面防回潮：[C1] 九处消费锚点（AbyssCard / Components×6 /
  #   Glass / HudBackground / HudChrome / AbyssRoot / PagingShellRoot /
  #   ComposeTabFragment / MpkgOpenActivity）；[C2] 四装配点 HudTheme
  #   wrapper；[C3] 隔离红线（Theme.kt 禁注入 + dynamic 裁决不改写）；
  #   [C4] 关闭态零漂移（enabled=false → null）；[C5] 装饰层语义清空。
  #   带 --self-test（自动纳入 [7] 自测基线）。
  echo "── [22/38] HUD 全局覆盖门禁（N-UI-008 hud_global_coverage_lint.py）"
  python3 tools/hud_global_coverage_lint.py
  # ── [23] 归墟静态不变式门禁（N-NXS-002 / ADR-020）─────────────────
  #   Provider 七变体与能力位不虚标、PrivilegeClient 与授权动作唯一、
  #   core:privilege 纯 JVM、targetSdk 28、净室无上游二进制/XStealth、
  #   HookScope 禁止项齐备、settings 单次登记。带 --self-test。
  echo "── [23/38] 归墟静态不变式门禁（nexus_invariant_gate.py）"
  python3 tools/nexus_invariant_gate.py

  # ── [23] 归墟 AIDL 契约门禁（N-NXS-003 §6 / ADR-020 D-6）────────────
  #   契约文件唯一（全仓 basename 查重）/ INexusRuntime 四方法齐全 /
  #   Parcelable 字段顺序一致 / 禁反射替代。带 --self-test。
  echo "── [24/38] 归墟 AIDL 契约门禁（nexus_aidl_gate.py）"
  python3 tools/nexus_aidl_gate.py

  # ── [25/38] N-FPV-010：预览分享入口。守 ACTION_SEND + DEFAULT + mimeType
  #    三件套（缺 DEFAULT 则隐式 intent 解析不到）、禁止只写 data.scheme、
  #    承载组件必须 exported；出站侧仅对「携带 Uri」的 ACTION_SEND 要求
  #    FLAG_GRANT_READ_URI_PERMISSION（纯文本分享不涉及，不告警）。
  echo "── [25/38] 预览分享入口门禁（N-FPV-010 preview_share_gate.py）"
  python3 tools/preview_share_gate.py \
    --manifest app/src/main/AndroidManifest.xml \
    --src app/src/main/kotlin

  # ── [26] ANUR-1 官方示例门禁（FEAT-048）─────────────────────────────
  #   samples/anur 每个包哈希清单 + 作者签名通过、APK 内置资产与 samples
  #   字节一致、AnurBuiltinPins 固定哈希表与实际文件一致（重建示例必须
  #   更新固定表）。anur_tool.py 纯标准库实现（含 RFC 8032 Ed25519），
  #   --self-test 自入 [7] 基线。
  echo "── [26/38] ANUR-1 官方示例门禁（validate_anur.py）"
  python3 tools/validate_anur.py

  # ── [27] 状态栏能力边界门禁（N-SBAR-001 / ADR-021）────────────────
  # 覆盖层被宣传成「修改了系统状态栏」是本功能最大风险：文案冒称 / 厂商素材 /
  # 开机自启与无障碍组件三条边界由脚本守，注释与文档不在扫描面。
  echo "── [27/38] 状态栏能力边界门禁（N-SBAR-001 · statusbar_scope_gate.py）"
  python3 tools/statusbar_scope_gate.py --self-test
  python3 tools/statusbar_scope_gate.py

  # ── [28] 状态栏重叠裁决门禁（N-SBAR-002 / ADR-021 决策 11）──────────
  # N-SBAR-002 把覆盖层从「挂上即画」改成「先裁决 → 只画安全空档 → 挂窗读回」；
  # 这六条不变式最容易被基于旧 main 的分支整体盖回去（N-ENG-011 同款事故面）：
  #   O1 伪装模块零冒称 / O2 状态栏区域覆盖层只两处且都过单活闸门 /
  #   O3 渲染器只认 OverlapDecision / O4 覆盖层读回是几何读回 /
  #   O5 契约常量同源。--self-test 自入 [7] 基线。
  echo "── [28/38] 状态栏重叠裁决门禁（N-SBAR-002 · statusbar_overlap_gate.py）"
  python3 tools/statusbar_overlap_gate.py

  # ── [29] 通道可达性门禁（N-UPD-006）────────────────────────────
  #   发布后对真实通道裁决 HEALTHY / DEGRADED / BROKEN 的同一套判据，这里跑在
  #   健康通道夹具上（tools/fixtures/channel-healthy）：夹具必须判 HEALTHY ——
  #   判据失灵（例如入边检查被改坏）与夹具漂移在这里可区分。
  echo "── [29/38] 通道可达性门禁（N-UPD-006 channel_reachability_gate.py）"
  python3 tools/channel_reachability_gate.py --release-dir tools/fixtures/channel-healthy

  # ── [30] 通道策略基线（N-UPD-006）──────────────────────────────
  #   同一快照按「全量历史索引」与「滚动窗口索引」两种策略裁决逐基座下载
  #   字节；滚动窗口后热索引必须 ≤ 32 KiB（R3 索引膨胀的回归钉）。
  #   时延类指标（T_check / R_eff / verify_ms）不在此仿真，见脚本头诚实声明。
  echo "── [30/38] 通道策略基线（N-UPD-006 bench_update.py）"
  python3 tools/bench_update.py --release-dir tools/fixtures/channel-healthy > /dev/null

  # ── [31] 伪装策略 UI 接线门禁（N-DSG-002）────────────────────
  #   报告第十二章的静态防线：判定→语气映射穷尽且不串味 / UI 五锚点
  #   在位 / 零命令下发 / EffectTone 六态齐全；带 --self-test 自入 [7] 基线。
  echo "── [31/38] 伪装策略 UI 接线门禁（N-DSG-002 route_ui_lint.py）"
  python3 tools/route_ui_lint.py

  # ── [32] 场景引擎 v2 契约与能力边界门禁（N-SCN-002）────────────
  #   把「文档说有边界、代码里没守住」变成红灯：契约取值域 / 枚举 / 作用域矩阵
  #   在 Kotlin、门禁镜像、policy_contract_test 三侧逐值同值；业务页零写命令
  #   字面量；「为某应用单独设置刷新率」类冒称文案零命中且诚实锚点在位；
  #   预览函数签名零网关（AC-001 的结构性保证）。--self-test 自入 [7] 基线。
  echo "── [32/38] 场景引擎 v2 契约与能力边界门禁（N-SCN-002 scenario_v2_gate.py）"
  python3 tools/scenario_v2_gate.py

  # ── [33] 模块登记三方一致（N-ENG-012 审查批次）─────────────────
  #   代码审查 R-01 / D2-02 的口径化收口：settings.gradle.kts include ↔
  #   磁盘模块目录 ↔ README「N 个 Gradle 模块」总数句三方一致（根工程 +1
  #   显式口径常量）—— 历史 40 ↔ 61 口径漂移从此 CI 可见。
  echo "── [33/38] 模块登记三方一致门禁（N-ENG-012 module_registry_gate.py）"
  python3 tools/module_registry_gate.py

  # ── [34] 超长文件拆分计划台账（N-ENG-012）────────────────────
  #   代码审查 R-02 / D2-04：>1500 行代码文件须登记拆分计划 + 过期版本
  #   （ui_token_lint 同款「例外带过期版本」纪律），到期未拆即红；
  #   降至阈值内后删登记行，防僵尸台账。
  echo "── [34/38] 超长文件拆分计划门禁（N-ENG-012 file_size_gate.py）"
  python3 tools/file_size_gate.py

  # ── [35] 无测试模块登记制（N-ENG-012）────────────────────────
  #   代码审查 R-03 / D3-02：无测试模块白名单登记（vendored 常驻豁免须
  #   理由，其余必须限时补齐），新增未登记即红；补上测试或模块下线后
  #   销记 —— 对齐 nexus_invariant_gate I-11 登记制思路。
  echo "── [35/38] 无测试模块登记制门禁（N-ENG-012 test_presence_gate.py）"
  python3 tools/test_presence_gate.py

  # ── [36] 跨仓同构同步台账（N-ENG-012）────────────────────────
  #   代码审查 R-09 / D4-06：同构脚本多仓复制已发生内容漂移 —— 唯一
  #   事实源 + 同步目标清单 + 哈希一致（改主仓事实源必须同批更新台账；
  #   drift 必须逐条定性：合理定制 / 变体 / 漏同步 / 模板族）。
  #   远程漂移复核走 --audit-remote（手动模式，不进 CI，网络抖动属预期）。
  echo "── [36/38] 跨仓同构同步台账门禁（N-ENG-012 sync_copy_gate.py）"
  python3 tools/sync_copy_gate.py

  # ── [37] 外观跨进程生效与 Apex Agent 冻结（N-APR-001）───────────────
  #   界面设置跨插件生效链（DC-026 abyss-appearance-v1）的静态防线：
  #   Apex Agent 冻结（最高红线）/ 下发白名单恰三包与签名双向鉴权 /
  #   主题解析器同源（宿主装配 = 快照工厂）/ BASE 冻结表与 11 字体夹具 /
  #   外观域设置键零遗漏 / 契约镜像规范化哈希 / 拉起 Intent 零主题载荷 /
  #   插件详情诚实文案 / 4 编号登记。--self-test 自入 [7] 基线。
  echo "── [37/38] 外观跨进程生效与 Apex Agent 冻结门禁（N-APR-001 appearance_scope_gate.py）"
  python3 tools/appearance_scope_gate.py

  # ── [38] P11 操作目录与放行面冻结门禁（N-RTB-001 FR-019/020）───────────
  #   SPI 八方法零漂移 / allows() 消费点逐文件冻结（P11-B 基线 13 处代码调用
  #   点 / 8 文件——文档口径 19 处为审计宽口径，见门禁文件头对账说明）/
  #   目录命令零运行时拼串 / OperationCapableBackend 执行面零实现（P11-D 扩
  #   表须评审）/ daemon 解耦锚点在位（死锁② D2-2）/ 目录 operationId ⊆
  #   静态能力矩阵（双源一致）。带 --self-test（自动纳入 [7] 自测基线）。
  echo "── [38/38] P11 操作目录与放行面冻结门禁（operation_catalog_gate.py）"
  python3 tools/operation_catalog_gate.py

}

if [ "$RUN_GRADLE" -eq 1 ]; then
  run_gradle
fi
if [ "$RUN_PYTHON" -eq 1 ]; then
  run_python_gates
fi

echo "── N-ENG-001 本地门禁全部通过（与 GitHub Actions CI 同一组命令，共 38 步）"
