#!/usr/bin/env python3
"""policy_contract_test.py —— 新契约夹具校验 + 坏输入自测（local_gate 第 14 步）。

N-SCR-001（DC-015 abyss-script-index-v1）与 N-POL-001（DC-016
abyss-policy-v1）两份新契约的夹具镜像校验（DC-010 纪律：夹具即通道契约
镜像，validate_manifests.py 同款思路的扩展步）：

  1. 校验 `core/update/src/test/resources/channel/script-index.json`：
     schema / id 形态 / SemVer（无前导零、不超 Int）/ kind / riskLevel /
     capabilities 白名单 / https + 拉取域白名单 / 体积正且有界 / 64 位
     十六进制摘要 / license —— 与 Kotlin `ScriptIndexPolicy` 逐条同构；
  2. 校验 `feature/syspower/src/test/resources/policy/policy-templates.json`：
     schema / id / SemVer / 包名精确（禁通配、须点分、不重复）/ 权限名形态 /
     appop 枚举（大写下划线 + allow/ignore/default）/ 触发器类型白名单 /
     invalidatedBy 非空 —— 与 Kotlin `PolicyValidation` 逐条同构；
  3. `--self-test`：一组「必须被拒」的坏输入夹具（前导零 SemVer / 通配符
     包名 / 非 https URL / 坏 sha256 / 空 invalidatedBy……），规则失灵
     会在 CI 直接暴露（门禁自测基线纪律）。

用法：
  python3 tools/policy_contract_test.py             # 夹具校验
  python3 tools/policy_contract_test.py --self-test # 坏输入自测
  python3 tools/policy_contract_test.py --root DIR  # 指定仓库根（测试用）

返回码：0 = 通过；1 = 存在校验失败（local_gate / CI 阻断）。
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

REPO_ROOT_DEFAULT = Path(__file__).resolve().parent.parent

SEMVER = re.compile(r"^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$")
INT_MAX = 2**31 - 1
SHA256 = re.compile(r"^[0-9a-fA-F]{64}$")
SCRIPT_ID = re.compile(r"^[a-z0-9][a-z0-9-]{0,63}$")
POLICY_ID = re.compile(r"^[a-z0-9][a-z0-9-]{0,63}$")
PACKAGE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$")
PERMISSION = re.compile(r"^[a-z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$")
APP_OP = re.compile(r"^[A-Z_]+$")
SCRIPT_KINDS = {"shell", "python"}
RISK_LEVELS = {"low", "medium", "high"}
APP_OP_MODES = {"allow", "ignore", "default"}
KNOWN_CAPABILITIES = {"SHIZUKU_SHELL"}
TRIGGER_TYPES = {"FOREGROUND_PACKAGE", "TIME", "BATTERY_LEVEL", "CHARGING"}
SCRIPT_INDEX_HOSTS = {
    "raw.githubusercontent.com",
    "github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
}
MAX_ASSET_BYTES = 64 * 1024 * 1024

errors: list[str] = []


def fail(msg: str) -> None:
    errors.append(msg)


def read_json(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except FileNotFoundError:
        fail(f"{path}: 夹具文件缺失")
    except json.JSONDecodeError as e:
        fail(f"{path}: JSON 解析失败（第 {e.lineno} 行第 {e.colno} 列）→ {e.msg}")
    except OSError as e:
        fail(f"{path}: 读取失败 → {e}")
    return None


def check_semver(value, where: str) -> None:
    if not isinstance(value, str) or not SEMVER.match(value):
        fail(f"{where}: 非法 SemVer → {value!r}（须 0|[1-9] 开头，无前导零）")
        return
    oversize = [x for x in value.split(".") if int(x) > INT_MAX]
    if oversize:
        fail(f"{where}: 版本号数值段超 Int 范围 → {value!r}")


def script_url_problem(url) -> str | None:
    if not isinstance(url, str) or not url.startswith("https://"):
        return f"url 必须为 https → {url!r}"
    try:
        host = url.split("/", 3)[2].lower()
    except IndexError:
        return f"url 形态非法 → {url!r}"
    if host not in SCRIPT_INDEX_HOSTS:
        return f"拉取域不在白名单（{host}）"
    return None


def validate_script_item(item, where: str) -> None:
    if not isinstance(item, dict):
        fail(f"{where}: 条目应为对象 → {item!r}")
        return
    sid = item.get("id", "")
    if not isinstance(sid, str) or not SCRIPT_ID.match(sid):
        fail(f"{where}: id 形态非法（仅小写字母/数字/中划线，1..64 位）→ {sid!r}")
    check_semver(item.get("version"), f"{where}.version")
    check_semver(item.get("minApp"), f"{where}.minApp")
    kind = str(item.get("kind", "")).lower()
    if kind not in SCRIPT_KINDS:
        fail(f"{where}: kind 非法（仅 shell / python）→ {item.get('kind')!r}")
    risk = str(item.get("riskLevel", "")).lower()
    if risk not in RISK_LEVELS:
        fail(f"{where}: riskLevel 非法（仅 low / medium / high）→ {item.get('riskLevel')!r}")
    caps = item.get("capabilities")
    if not isinstance(caps, list) or not caps:
        fail(f"{where}: capabilities 为空（脚本必须显式声明能力面）")
    else:
        unknown = [c for c in caps if c not in KNOWN_CAPABILITIES]
        if unknown:
            fail(f"{where}: 未知能力声明 → {unknown}")
    problem = script_url_problem(item.get("url"))
    if problem:
        fail(f"{where}: {problem}")
    size = item.get("sizeBytes")
    if not isinstance(size, int) or size <= 0:
        fail(f"{where}: sizeBytes 必须为正数 → {size!r}")
    elif size > MAX_ASSET_BYTES:
        fail(f"{where}: sizeBytes 超上限（64MB）→ {size!r}")
    sha = item.get("sha256")
    if not isinstance(sha, str) or not SHA256.match(sha):
        fail(f"{where}: sha256 缺失或非 64 位十六进制 → {sha!r}")
    if not item.get("license"):
        fail(f"{where}: license 缺失")


def check_script_index_fixture(root: Path) -> None:
    path = root / "core/update/src/test/resources/channel/script-index.json"
    data = read_json(path)
    if data is None:
        return
    before = len(errors)
    if data.get("schema") != "abyss-script-index-v1":
        fail(f"{path}: schema 应为 abyss-script-index-v1")
    items = data.get("items", [])
    if not isinstance(items, list) or not items:
        fail(f"{path}: items 应为非空数组")
        return
    seen = set()
    for item in items:
        sid = item.get("id", "unknown") if isinstance(item, dict) else "unknown"
        validate_script_item(item, f"{path}[{sid}]")
        if isinstance(item, dict) and item.get("id") in seen:
            fail(f"{path}: id 重复登记 → {item.get('id')}")
        if isinstance(item, dict):
            seen.add(item.get("id"))
    if len(errors) == before:
        print(f"[policy-contract] 脚本索引夹具：{len(items)} 条目校验通过")


def validate_policy_template(t, where: str) -> None:
    if not isinstance(t, dict):
        fail(f"{where}: 模板应为对象 → {t!r}")
        return
    if t.get("schema") != "abyss-policy-v1":
        fail(f"{where}: schema 应为 abyss-policy-v1 → {t.get('schema')!r}")
    pid = t.get("id", "")
    if not isinstance(pid, str) or not POLICY_ID.match(pid):
        fail(f"{where}: id 形态非法 → {pid!r}")
    check_semver(t.get("version"), f"{where}.version")
    match = t.get("match", {})
    pkgs = match.get("packages", []) if isinstance(match, dict) else []
    if not pkgs:
        fail(f"{where}: match.packages 为空（精确匹配必须有目标包）")
    for pkg in pkgs:
        if not isinstance(pkg, str) or not PACKAGE.match(pkg):
            fail(f"{where}: 包名形态非法（禁通配符，须至少一段点分）→ {pkg!r}")
    if len(pkgs) != len(set(pkgs)):
        fail(f"{where}: match.packages 存在重复")
    perms = t.get("runtimePermissions", {})
    grant = perms.get("grant", []) if isinstance(perms, dict) else []
    revoke = perms.get("revoke", []) if isinstance(perms, dict) else []
    for perm in list(grant) + list(revoke):
        if not isinstance(perm, str) or not PERMISSION.match(perm):
            fail(f"{where}: 权限名形态非法 → {perm!r}")
    overlap = set(grant) & set(revoke)
    if overlap:
        fail(f"{where}: grant 与 revoke 重叠 → {sorted(overlap)}")
    app_ops = t.get("appOps", {})
    ops = app_ops.get("set", []) if isinstance(app_ops, dict) else []
    for spec in ops:
        if not isinstance(spec, dict):
            fail(f"{where}: appOps.set 项应为对象 → {spec!r}")
            continue
        op = spec.get("op", "")
        mode = str(spec.get("mode", ""))
        if not isinstance(op, str) or not APP_OP.match(op):
            fail(f"{where}: appop 名形态非法（大写/下划线）→ {op!r}")
        if mode.lower() not in APP_OP_MODES:
            fail(f"{where}: appop mode 非法（allow/ignore/default）→ {spec.get('mode')!r}")
    for trig in t.get("triggers", []) or []:
        if not isinstance(trig, dict) or trig.get("type") not in TRIGGER_TYPES:
            fail(f"{where}: 触发器类型非法 → {trig!r}")
        elif not str(trig.get("value", "")).strip():
            fail(f"{where}: 触发器 value 为空 → {trig.get('type')!r}")
        elif not isinstance(trig.get("cooldownSec", 60), int) or trig.get("cooldownSec", 60) < 0:
            fail(f"{where}: 触发器 cooldownSec 为负 → {trig.get('cooldownSec')!r}")
    scope = t.get("effectScope", {})
    invalidated = scope.get("invalidatedBy", []) if isinstance(scope, dict) else []
    if not invalidated:
        fail(f"{where}: effectScope.invalidatedBy 不能为空（声称永不失效 = 撒谎）")


def check_policy_fixture(root: Path) -> None:
    path = root / "feature/syspower/src/test/resources/policy/policy-templates.json"
    data = read_json(path)
    if data is None:
        return
    before = len(errors)
    templates = data.get("templates", [])
    if not isinstance(templates, list) or len(templates) < 3:
        fail(f"{path}: 内置模板至少 3 份（社交 / 支付 / 游戏，FR-002）")
        return
    seen = set()
    for t in templates:
        tid = t.get("id", "unknown") if isinstance(t, dict) else "unknown"
        validate_policy_template(t, f"{path}[{tid}]")
        if isinstance(t, dict) and t.get("id") in seen:
            fail(f"{path}: 模板 id 重复 → {t.get('id')}")
        if isinstance(t, dict):
            seen.add(t.get("id"))
    if len(errors) == before:
        print(f"[policy-contract] 策略模板夹具：{len(templates)} 份模板校验通过")


# ── 自测（坏输入必须被拒，行号 / 关键信息必须可读）──────────────────────


def self_test() -> int:
    import tempfile

    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    with tempfile.TemporaryDirectory() as td:
        # 坏脚本索引条目逐一被拒
        bad_script_items = {
            "前导零 version": {"version": "01.2.3"},
            "非 https url": {"url": "http://raw.githubusercontent.com/x"},
            "白名单外域": {"url": "https://evil.example.com/a.zip"},
            "坏 sha256": {"sha256": "deadbeef"},
            "空 capabilities": {"capabilities": []},
            "未知能力": {"capabilities": ["ROOT"]},
            "体积为零": {"sizeBytes": 0},
            "体积超限": {"sizeBytes": 128 * 1024 * 1024},
            "非法 kind": {"kind": "lua"},
            "非法 riskLevel": {"riskLevel": "extreme"},
            "缺 license": {"license": ""},
        }
        base_item = {
            "id": "clean-cache-lite",
            "version": "1.0.0",
            "minApp": "0.11.39",
            "kind": "shell",
            "riskLevel": "low",
            "capabilities": ["SHIZUKU_SHELL"],
            "url": "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/scripts/assets/a.zip",
            "sizeBytes": 4096,
            "sha256": "a" * 64,
            "license": "UGRL-1.0",
        }
        for name, patch in bad_script_items.items():
            item = {**base_item, **patch}
            errors.clear()
            validate_script_item(item, "self-test")
            check(f"脚本条目坏输入被拒：{name}", bool(errors), f"→ {errors!r}")
        errors.clear()
        validate_script_item(base_item, "self-test")
        check("脚本条目合法输入不误报", not errors, f"→ {errors!r}")

        # 坏策略模板逐一被拒
        base_policy = {
            "schema": "abyss-policy-v1",
            "id": "payment-minimal",
            "version": "1.0.0",
            "title": "x",
            "match": {"packages": ["com.example.wallet"]},
            "runtimePermissions": {"grant": [], "revoke": ["android.permission.CAMERA"]},
            "appOps": {"set": [{"op": "CAMERA", "mode": "ignore"}]},
            "triggers": [],
            "effectScope": {"invalidatedBy": ["REBOOT"], "needsGuard": False},
        }
        bad_policies = {
            "坏 schema": {"schema": "abyss-policy-v2"},
            "通配符包名": {"match": {"packages": ["com.*"]}},
            "无点分包名": {"match": {"packages": ["single"]}},
            "空包列表": {"match": {"packages": []}},
            "坏权限名": {"runtimePermissions": {"grant": ["BAD PERM"], "revoke": []}},
            "grant revoke 重叠": {"runtimePermissions": {"grant": ["a.b.C"], "revoke": ["a.b.C"]}},
            "坏 appop 名": {"appOps": {"set": [{"op": "camera", "mode": "allow"}]}},
            "坏 appop mode": {"appOps": {"set": [{"op": "CAMERA", "mode": "toggle"}]}},
            "坏触发器": {"triggers": [{"type": "SHAKE", "value": "x", "cooldownSec": 1}]},
            "空 invalidatedBy": {"effectScope": {"invalidatedBy": [], "needsGuard": False}},
        }
        for name, patch in bad_policies.items():
            t = {**base_policy, **patch}
            if "runtimePermissions" in patch or "appOps" in patch or "match" in patch:
                t.update(patch)
            errors.clear()
            validate_policy_template(t, "self-test")
            check(f"策略模板坏输入被拒：{name}", bool(errors), f"→ {errors!r}")
        errors.clear()
        validate_policy_template(base_policy, "self-test")
        check("策略模板合法输入不误报", not errors, f"→ {errors!r}")
    errors.clear()

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— policy_contract_test 回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ policy_contract_test 坏输入夹具全部符合预期")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="新契约夹具校验 + 坏输入自测（N-SCR-001 / N-POL-001）")
    parser.add_argument("--root", type=Path, default=REPO_ROOT_DEFAULT)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()

    if args.self_test:
        return self_test()

    check_script_index_fixture(args.root)
    check_policy_fixture(args.root)
    if errors:
        print(f"\n[policy-contract] ✗ {len(errors)} 处校验失败：", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1
    print("[policy-contract] ✓ 脚本索引 / 策略模板夹具全部通过（DC-015 / DC-016 镜像校验）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
