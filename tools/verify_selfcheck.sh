#!/usr/bin/env bash
#
# 全仓自检一键编排（verify_selfcheck）—— abyss-tool 组织 22 仓的克隆完整性与
# 各仓门禁的本地等价复现。方案与证据账本见 docs/深渊工具_全仓自检方案.md；
# 真机层（L6）见 docs/深渊工具_L6真机验收清单.md。
#
# 分段与自检分层的对应：
#   clone    AC-C1..C5  22 仓齐全 / origin 指向 / 工作树干净 / HEAD 与远端推送同日 /
#                       归档口径（API ↔ 治理台账 ↔ 插件索引）/ 历史完整（非浅克隆）
#   main     L1          主仓 37 步 Python 门禁 + 归档仓治理审计（离线 + 自测）；
#                       SELFCHECK_GRADLE=1 时追加 Gradle 双变体构建与单测
#   sub      L2 / L3    插件中心 / 发布仓 / 活跃引擎插件 —— 与各仓 CI 同一组命令
#   preview  L1 / L3    预览仓 18 步门禁 + 预览边界四项 + PR 守卫自测
#   product  L5          发布 APK 的 sha256 / 签名指纹 / 体积门禁
#
# 用法：
#   bash tools/verify_selfcheck.sh all                   # clone → main → sub → preview
#   bash tools/verify_selfcheck.sh clone|main|sub|preview|product
#
# 工作区布局（默认以本仓克隆的上级目录为根，SELFCHECK_WS 可覆盖）：
#   <WS>/Abyss-Tools/         主仓克隆（本脚本所在仓）
#   <WS>/abyss-org/<repo>/    组织其余 20 仓
#
# 环境变量：
#   SELFCHECK_WS      工作区根目录
#   SELFCHECK_GRADLE  =1 时 main 段追加 Gradle（需 JDK 17 与 Android SDK，缺任一项即红）
#   SELFCHECK_APK     product 段必填：已签名 release APK 路径
#   APKSIGNER         product 段可选：apksigner 路径；缺省在 $ANDROID_HOME 下按版本取最新
#   GITHUB_TOKEN      可选：git 克隆鉴权与 API 限额（只读权限即可，不写入任何 remote URL）
#
# 纪律：fail-closed —— 任一门禁命令非 0 即停并保留完整输出；不跳过、不降级、
# 不把「未执行」记作通过。Python 门禁默认会写出 __pycache__ / .pytest_cache，
# 把干净的工作树弄成脏树（AC-C2 误报），本脚本统一关闭这两类副产物。
# 本地全绿只证明静态契约与纯 JVM 内核；运行时功能保证仍以 L6 真机逐页留证为准。

set -uo pipefail

ORG="abyss-tool"
MAIN_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WS="${SELFCHECK_WS:-$(cd "$MAIN_ROOT/.." && pwd)}"
ORG_DIR="$WS/abyss-org"
export PYTHONDONTWRITEBYTECODE=1
PYTEST_QUIET=(-p no:cacheprovider -q)

# 组织全部 22 仓（主仓 + 发布仓 + 插件中心 + 模块仓库 + 预览仓 + 17 个插件仓）。
# 组织新增或归档仓库时须同步此表 —— clone 段会拿它对照 API，不一致即红。
REPOS=(
  Abyss-Tools
  Abyss-Tools-Release
  Abyss-Plugins
  Abyss-Modules
  Abyss-Tools-Preview
  abyss-plugin-app-builder
  abyss-plugin-virus-guard
  abyss-plugin-linux
  abyss-plugin-app-manager
  abyss-plugin-automation
  abyss-plugin-backup
  abyss-plugin-disguise
  abyss-plugin-island
  abyss-plugin-media-lab
  abyss-plugin-network-guard
  abyss-plugin-python-lab
  abyss-plugin-qr-craft
  abyss-plugin-sandbox
  abyss-plugin-shizuku-kit
  abyss-plugin-terminal
  abyss-plugin-virtual-machine
  abyss-plugin-wallpaper
)

fail() {
  echo "✗ verify_selfcheck：$*" >&2
  exit 1
}

repo_dir() {
  if [ "$1" = "Abyss-Tools" ]; then echo "$MAIN_ROOT"; else echo "$ORG_DIR/$1"; fi
}

# step <标题> <工作目录> <命令...>：任一非 0 即停，不吞输出。
step() {
  local title="$1" cwd="$2" rc=0
  shift 2
  echo "── $title"
  if [ ! -d "$cwd" ]; then
    fail "$title：目录不存在 $cwd（先执行 clone 段）"
  fi
  (cd "$cwd" && "$@") || rc=$?
  if [ "$rc" -ne 0 ]; then
    fail "$title：失败（rc=$rc）"
  fi
}

gh_api() {
  local auth=()
  if [ -n "${GITHUB_TOKEN:-}" ]; then auth=(-H "Authorization: Bearer $GITHUB_TOKEN"); fi
  curl -sS -m 60 "${auth[@]}" -H "Accept: application/vnd.github+json" "https://api.github.com/$1"
}

# macOS 无 timeout：缺省时不限时执行，但不得因此跳过检查本身。
with_timeout() {
  if command -v timeout >/dev/null 2>&1; then timeout "$@"; else shift 1; "$@"; fi
}

git_auth() {
  # 令牌只进本次进程的 HTTP 头，不落进 .git/config
  if [ -n "${GITHUB_TOKEN:-}" ]; then
    printf 'x-access-token:%s' "$GITHUB_TOKEN" | base64 | tr -d '\n'
  fi
}

# ── clone：AC-C1..C5 ───────────────────────────────────────────────────
section_clone() {
  echo "═══ clone 段：${#REPOS[@]} 仓克隆完整性（AC-C1..C5）"
  local b64
  b64="$(git_auth)"
  for r in "${REPOS[@]}"; do
    local d
    d="$(repo_dir "$r")"
    if [ ! -d "$d/.git" ]; then
      echo "  → 克隆 $ORG/$r"
      mkdir -p "$(dirname "$d")"
      local -a extra=()
      [ -n "$b64" ] && extra=(-c "http.extraheader=AUTHORIZATION: basic $b64")
      # shellcheck disable=SC2086  # 数组为空时不得传入空串
      git ${extra[@]+"${extra[@]}"} clone -q "https://github.com/$ORG/$r.git" "$d" \
        || fail "clone：$ORG/$r 克隆失败"
    fi
  done

  local heads
  heads="$(mktemp)"
  # 每仓一行：名称 <TAB> HEAD sha <TAB> HEAD 提交日（UTC）
  for r in "${REPOS[@]}"; do
    local d origin dirty head
    d="$(repo_dir "$r")"
    origin="$(git -C "$d" remote get-url origin 2>/dev/null | sed -E 's#(https?://)[^/@]+@#\1#')"
    case "$origin" in
      "https://github.com/$ORG/$r"|"https://github.com/$ORG/$r.git"|"git@github.com:$ORG/$r.git") ;;
      *) fail "AC-C1 $r：origin 不指向 $ORG/$r（实测 ${origin:-空}）" ;;
    esac
    dirty="$(with_timeout 120 git -C "$d" status --porcelain)" \
      || fail "AC-C2 $r：git status 执行失败"
    if [ -n "$dirty" ]; then
      fail "AC-C2 $r：工作树不干净（首个变更：$(printf '%s\n' "$dirty" | head -n 1)）"
    fi
    git -C "$d" cat-file -e 'HEAD^{tree}' 2>/dev/null || fail "AC-C2 $r：HEAD^{tree} 无法解析"
    head="$(TZ=UTC git -C "$d" log -1 --date=format-local:%Y-%m-%d --format=%cd 2>/dev/null)"
    [ -n "$head" ] || fail "AC-C2 $r：读不到 HEAD 提交日"
    printf '%s\t%s\t%s\n' "$r" "$(git -C "$d" rev-parse HEAD)" "$head" >>"$heads"
  done

  local org_json
  org_json="$(mktemp)"
  gh_api "orgs/$ORG/repos?per_page=100&type=all" >"$org_json"
  python3 -I - "$org_json" "$heads" "$MAIN_ROOT/tools/audit_archived_repos.py" \
    "$ORG_DIR/Abyss-Plugins/plugins.json" "$ORG" "${GITHUB_TOKEN:-}" "$MAIN_ROOT" "$ORG_DIR" \
    "${REPOS[@]}" <<'PY'
import importlib.util
import json
import subprocess
import sys
import urllib.request

org_json, heads_path, audit_path, plugins_path, org, token, main_root, org_dir = sys.argv[1:9]
expected = set(sys.argv[9:])
repos = json.load(open(org_json, encoding="utf-8"))
if not isinstance(repos, list):
    sys.exit(f"AC-C3 GitHub API 不可达或返回异常：{repos}")
api = {r["name"]: r for r in repos}
heads = dict((parts[0], parts[1:]) for parts in
             (line.rstrip("\n").split("\t") for line in open(heads_path, encoding="utf-8")))

errors = []
# 组织仓清单 ↔ 本脚本登记表
if set(api) != expected:
    errors.append(f"AC-C4 组织仓清单与登记表不一致：API 独有 {sorted(set(api) - expected)}，登记表独有 {sorted(expected - set(api))}")
archived = {name for name, r in api.items() if r["archived"]}
spec = importlib.util.spec_from_file_location("audit_archived_repos", audit_path)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
ledger = set(module.LEDGER)
if archived != ledger:
    errors.append(f"AC-C4 归档口径不一致：API 归档 {len(archived)} 仓，治理台账 {len(ledger)} 仓，差集 {sorted(archived ^ ledger)}")
plugins = json.load(open(plugins_path, encoding="utf-8"))["plugins"]
active = {p["id"] for p in plugins}
if active & archived:
    errors.append(f"AC-C4 插件索引含归档 id：{sorted(active & archived)}")
if not active <= set(api):
    errors.append(f"AC-C4 插件索引指向不存在的仓：{sorted(active - set(api))}")
for e in errors:
    print(f"  ✗ {e}")

# AC-C3：远端默认分支的 HEAD（API 实读）必须已包含于本地 HEAD ——
# 本地检出可以是 main 本身，也可以是基于最新 main 的功能分支；落后于远端即红。
# 不拿 pushed_at 的日期代替：任何非默认分支的推送都会刷新 pushed_at，
# 「HEAD 提交日与推送同日」会因此误报。
headers = {"Accept": "application/vnd.github+json"}
if token:
    headers["Authorization"] = f"Bearer {token}"
for name in sorted(expected):
    if name not in api:
        errors.append(f"AC-C3 {name}：API 查无此仓")
        continue
    branch = api[name]["default_branch"]
    request = urllib.request.Request(
        f"https://api.github.com/repos/{org}/{name}/commits/{branch}", headers=headers)
    with urllib.request.urlopen(request, timeout=60) as response:
        remote = json.load(response)
    remote_sha, remote_date = remote["sha"], remote["commit"]["committer"]["date"][:10]
    local_sha, local_date = heads[name]
    local_dir = main_root if name == "Abyss-Tools" else f"{org_dir}/{name}"
    contains = subprocess.run(["git", "-C", local_dir, "merge-base", "--is-ancestor", remote_sha, "HEAD"],
                              capture_output=True).returncode == 0
    print(f"  {'✓' if contains else '✗'} AC-C3 {name:<34} 本地 HEAD {local_sha[:8]}（{local_date}）"
          f"{'已包含' if contains else '未包含'}远端 {branch} {remote_sha[:8]}（{remote_date}）")
    if not contains:
        errors.append(f"AC-C3 {name}：本地 HEAD {local_sha[:8]} 未包含远端 {branch} 头 {remote_sha[:8]}（本地落后，先同步）")
print(f"  · 组织仓 {len(api)} 个 · 归档 {len(archived)} 个 · 治理台账 {len(ledger)} 仓 · 活跃引擎插件 {len(active)} 个")
if errors:
    print(f"  ✗ 共 {len(errors)} 处未通过：" + "；".join(errors), file=sys.stderr)
    sys.exit(1)
PY
  local rc=$?
  if [ "$rc" -ne 0 ]; then
    fail "clone 段：AC-C3 / AC-C4 未通过"
  fi
  rm -f "$heads" "$org_json"

  check_history
}

# ── AC-C5：历史完整 ────────────────────────────────────────────────────
# 三条同时满足才算完整：无 shallow 标记、提交数 ≥ 2、fetch refspec 为全分支。
# 「浅克隆后 fetch --unshallow」只补历史、不改单分支 refspec，仍按不完整处理。
check_history() {
  local bad=0 r d count fetch
  for r in "${REPOS[@]}"; do
    d="$(repo_dir "$r")"
    count="$(git -C "$d" rev-list --count HEAD 2>/dev/null || echo 0)"
    fetch="$(git -C "$d" config --get remote.origin.fetch 2>/dev/null)"
    if [ -f "$d/.git/shallow" ] || [ "$count" -lt 2 ] || [ "$fetch" != "+refs/heads/*:refs/remotes/origin/*" ]; then
      echo "  ✗ AC-C5 $r：历史不完整（shallow=$([ -f "$d/.git/shallow" ] && echo yes || echo no) · commits=$count · fetch=${fetch:-空}）"
      bad=1
    else
      echo "  ✓ AC-C5 $r：历史完整（commits=$count）"
    fi
  done
  if [ "$bad" -ne 0 ]; then
    fail "clone 段：AC-C5 存在不完整历史（逐仓 git fetch --unshallow 并恢复全分支 refspec 后重跑）"
  fi
}

# ── main：L1 主仓门禁 ──────────────────────────────────────────────────
section_main() {
  echo "═══ main 段：主仓门禁（N-ENG-001 · 36 步）与归档仓治理审计"
  step "主仓 37 步 Python 门禁（local_gate.sh --jvm）" "$MAIN_ROOT" bash tools/local_gate.sh --jvm
  step "归档仓治理审计（离线等价判定）" "$MAIN_ROOT" python3 tools/audit_archived_repos.py --offline
  step "归档仓治理审计（门禁自测）" "$MAIN_ROOT" python3 tools/audit_archived_repos.py --self-test
  if [ "${SELFCHECK_GRADLE:-0}" = "1" ]; then
    step "Gradle 双变体构建 + 单测（local_gate.sh --gradle）" "$MAIN_ROOT" bash tools/local_gate.sh --gradle
  else
    echo "· Gradle 构建未在本机执行（SELFCHECK_GRADLE 未置 1）—— 编译与单测验证由 GitHub Actions「Build & Test」承担"
  fi
}

# ── sub：L2 / L3 跨仓契约与活跃插件 ───────────────────────────────────
# 各活跃插件的附加门禁 = 该仓 .github/workflows/plugin-ci.yml 的 Python 步骤；
# 插件 CI 增删门禁时须同步此表（validate_plugin.py 三仓通用，不列入）。
plugin_extra_gates() {
  case "$1" in
    abyss-plugin-app-builder)
      step "  · 扩展点门禁自测" "$2" python3 tools/extension_point_lint.py --self-test
      step "  · 扩展点门禁" "$2" python3 tools/extension_point_lint.py
      ;;
    abyss-plugin-virus-guard)
      step "  · 双 APK 桥门禁自测" "$2" python3 tools/plugin_bridge_gate.py --self-test
      step "  · 双 APK 桥门禁" "$2" python3 tools/plugin_bridge_gate.py
      ;;
    abyss-plugin-linux)
      step "  · 资产清单校验" "$2" python3 tools/validate_assets.py
      step "  · 运行时净室扫描" "$2" python3 tools/scan_runtime.py
      step "  · 扩展点门禁" "$2" python3 tools/extension_point_lint.py
      step "  · 能力兼容门禁" "$2" python3 tools/capability_compat.py
      step "  · 清单 v3 迁移检查" "$2" python3 tools/migrate_v3.py --check plugin.json
      local script
      for script in extension_point_lint.py capability_compat.py migrate_v3.py apk_size_gate.py; do
        step "  · 门禁自测：$script" "$2" python3 "tools/$script" --self-test
      done
      ;;
  esac
}

section_sub() {
  echo "═══ sub 段：跨仓契约（插件中心 / 发布仓 / 活跃引擎插件）"
  python3 -c "import nacl, pytest" 2>/dev/null \
    || fail "sub 段：缺少 Python 依赖（pip install pynacl pytest）—— 验签与常驻单测无法执行"
  local hub="$ORG_DIR/Abyss-Plugins" rel="$ORG_DIR/Abyss-Tools-Release"
  step "插件中心索引验签与契约（validate_hub.py）" "$hub" python3 tools/validate_hub.py
  step "插件中心常驻单测" "$hub" python3 -m pytest tests/ "${PYTEST_QUIET[@]}"
  step "发布仓三清单验签（validate_manifests.py）" "$rel" python3 tools/validate_manifests.py
  step "发布说明门禁（version.json）" "$rel" python3 tools/validate_release_notes.py version.json
  step "发布说明门禁（changelog.json 最新条目）" "$rel" python3 tools/validate_release_notes.py changelog.json --entry-latest
  step "发布仓常驻单测" "$rel" python3 -m pytest tests/ "${PYTEST_QUIET[@]}"

  local active
  active="$(python3 -I -c 'import json,sys; print("\n".join(p["id"] for p in json.load(open(sys.argv[1], encoding="utf-8"))["plugins"]))' \
    "$hub/plugins.json")" || fail "sub 段：读取 plugins.json 失败"
  [ -n "$active" ] || fail "sub 段：plugins.json 无活跃插件"
  local id
  while IFS= read -r id; do
    [ -n "$id" ] || continue
    local d="$ORG_DIR/$id"
    if [ ! -d "$d/.git" ]; then
      fail "sub 段：活跃插件 $id 不是 git 克隆（$d）—— validate_plugin.py 需读取 .git/config 核对 origin"
    fi
    step "活跃插件清单校验：$id（validate_plugin.py）" "$d" python3 tools/validate_plugin.py
    plugin_extra_gates "$id" "$d"
  done <<<"$active"
}

# ── preview：预览仓门禁 ────────────────────────────────────────────────
section_preview() {
  echo "═══ preview 段：预览仓门禁（18 步）与预览边界"
  local pv="$ORG_DIR/Abyss-Tools-Preview"
  step "预览仓 18 步 Python 门禁（local_gate.sh --jvm）" "$pv" bash tools/local_gate.sh --jvm
  step "预览边界四项（离线 / 纯 JVM / 注册表 / 文案）" "$pv" \
    python3 tools/preview_gate.py --offline-audit --pure-jvm --registry --strings
  step "预览门禁自测（preview_gate）" "$pv" python3 tools/preview_gate.py --self-test
  step "PR 守卫自测（pr_guard）" "$pv" python3 tools/pr_guard.py --self-test
}

# ── product：L5 产物级 ─────────────────────────────────────────────────
section_product() {
  echo "═══ product 段：发布 APK 的摘要 / 签名指纹 / 体积"
  if [ -z "${SELFCHECK_APK:-}" ] || [ ! -f "${SELFCHECK_APK:-}" ]; then
    fail "product 段：须经 SELFCHECK_APK 指定已签名 release APK 的路径"
  fi
  local apk="$SELFCHECK_APK" rel="$ORG_DIR/Abyss-Tools-Release"
  step "体积门禁（对上一版 delta 取自发布仓 version.json）" "$MAIN_ROOT" \
    python3 tools/apk_size_gate.py "$apk" --baseline "$rel/version.json"
  step "sha256 与字节数对照发布仓 version.json" "$MAIN_ROOT" \
    python3 -I - "$apk" "$rel/version.json" <<'PY'
import hashlib
import json
import sys

apk, manifest = sys.argv[1], sys.argv[2]
data = open(apk, "rb").read()
want = json.load(open(manifest, encoding="utf-8"))["download"]
got = hashlib.sha256(data).hexdigest()
print(f"[product] 实测 sha256 {got} · {len(data)} B")
print(f"[product] 清单 sha256 {want['sha256']} · {want['sizeBytes']} B")
if got != want["sha256"]:
    sys.exit("✗ APK sha256 与发布仓清单 download.sha256 不符")
if len(data) != want["sizeBytes"]:
    sys.exit("✗ APK 字节数与发布仓清单 download.sizeBytes 不符")
print("[product] ✓ sha256 与字节数均与发布仓清单一致")
PY

  local signer="${APKSIGNER:-}"
  if [ -z "$signer" ]; then
    signer="$(ls "${ANDROID_HOME:-/nonexistent}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1)"
  fi
  if [ -z "$signer" ]; then
    fail "product 段：未找到 apksigner（设 APKSIGNER 或 ANDROID_HOME）—— 签名指纹不得记作通过"
  fi
  step "签名指纹对照 PublisherSignatures.PINNED_SHA256（$signer）" "$MAIN_ROOT" \
    python3 -I - "$signer" "$apk" <<'PY'
import re
import subprocess
import sys

signer, apk = sys.argv[1], sys.argv[2]
# --verbose 才输出「Number of signers」与各签名方案结论；只认首个证书指纹不够，签名者必须恰为 1
run = subprocess.run([signer, "verify", "--verbose", "--print-certs", apk], capture_output=True, text=True)
if run.returncode != 0:
    sys.exit(f"✗ apksigner verify 未通过（rc={run.returncode}）：{run.stderr.strip()}")
# apksigner 的输出行以 \r\n 结尾：行尾锚必须容忍 \r
count = re.search(r"^Number of signers: (\d+)\r?$", run.stdout, re.M)
if not count or count.group(1) != "1":
    sys.exit("✗ 签名者数量不为 1")
digest = re.search(r"^Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})\r?$", run.stdout, re.M)
if not digest:
    sys.exit("✗ 未读到签名证书 SHA-256 指纹")
actual = digest.group(1).upper()
source = open("app/src/main/kotlin/com/abyss/tools/install/PublisherSignatures.kt", encoding="utf-8").read()
pinned = re.search(r'const val PINNED_SHA256\s*:\s*String\s*=\s*"([0-9A-Fa-f:]+)"', source)
if not pinned:
    sys.exit("✗ 未读到 PublisherSignatures.PINNED_SHA256 常量")
expected = pinned.group(1).replace(":", "").upper()
print(f"[product] 实测指纹 {actual}")
print(f"[product] 钉死指纹 {expected}")
if actual != expected:
    sys.exit("✗ APK 签名指纹与发布者常量不符")
print("[product] ✓ 签名指纹与发布者常量一致（PublisherSignatures.PINNED_SHA256）")
PY
}

usage() {
  sed -n '2,30p' "${BASH_SOURCE[0]}" | sed -E 's/^# ?//'
  exit 2
}

MODE="${1:-all}"
case "$MODE" in
  -h|--help|help) usage ;;
  all|clone|main|sub|preview|product) ;;
  *) echo "未知分段：$MODE" >&2; usage ;;
esac

echo "── verify_selfcheck · 模式: $MODE · 工作区: $WS"
if [ "$MODE" = "all" ]; then
  section_clone
  section_main
  section_sub
  section_preview
  if [ -n "${SELFCHECK_APK:-}" ]; then
    section_product
  else
    echo "· product 段未执行（未提供 SELFCHECK_APK）—— 产物级验证须另行执行，不计为通过"
  fi
  echo "✓ verify_selfcheck：clone / main / sub / preview 四段全部通过"
else
  "section_$MODE"
  echo "✓ verify_selfcheck：$MODE 段全部通过"
fi
