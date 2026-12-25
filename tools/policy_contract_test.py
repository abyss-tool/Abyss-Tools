#!/usr/bin/env python3
"""policy_contract_test.py —— 新契约夹具校验 + 坏输入自测（local_gate 第 14 步）。

N-POL-001（DC-016 abyss-policy-v1）等新契约的夹具镜像校验（DC-010 纪律：
夹具即通道契约镜像，validate_manifests.py 同款思路的扩展步）；v0.12 M3
批次扩容，FEAT-048 批次移除已下线的脚本索引部分：

  1. 校验 `feature/syspower/src/test/resources/policy/policy-templates.json`：
     schema / id / SemVer / 包名精确（禁通配、须点分、不重复）/ 权限名形态 /
     appop 枚举（大写下划线 + allow/ignore/default）/ 触发器类型白名单 /
     invalidatedBy 非空 —— 与 Kotlin `PolicyValidation` 逐条同构；
  2. 校验 `feature/syspower/src/test/resources/scenario/scenario-profiles.json`
     （DC-017 abyss-scenario-v1）：字段分层三组（display / scheduler /
     overlay）/ 取值域（refresh 30-240 或 auto、dpi 120-640、cache 16-128
     或 default）/ 标题禁 shell 元字符 / 触发器白名单 / invalidatedBy
     非空 —— 与 Kotlin `ScenarioValidation` 逐条同构；
  3. 校验 `feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json`
     （DC-025 abyss-scenario-v2，N-SCN-002）：六轴字段取值域 / 作用域矩阵
     （全局块只收全局字段、单应用条目只收 PER_APP_NATIVE 与
     GLOBAL_OVERRIDABLE）/ perApp 精确包名去重与 64 条上限 / P-5 守护位
     一致性 / 未知键拒收 —— 与 Kotlin `ScenarioValidationV2` 逐条同构；
  4. 校验 `feature/battery/src/test/resources/telemetry/telemetry-samples.jsonl`
     （DC-018 abyss-telemetry-v1）：逐行 JSON（单行一样本）/ schema /
     sampledAt 正整数 / 不可读字段 null（绝不填 0）/ 夹具恰含 1 条坏行
     （坏行跳过口径的镜像断言）—— 与 Kotlin `TelemetryParsers` 同构；
  5. 遥测零网络静态断言（N-VIZ-001 AC-002）：`feature/battery` 源集与
     构建脚本零网络引用（import 层面拒 okhttp / java.net / HttpClient /
     core:update —— 模块依赖图的结构性保证升格为 CI 门禁）；
  6. `--self-test`：一组「必须被拒」的坏输入夹具（通配符包名 / 非 https
     模板字段 / 坏 appop / 空 invalidatedBy / 超域 dpi / 元字符标题……），
     规则失灵会在 CI 直接暴露（门禁自测基线纪律）。

历史：N-SCR-001（DC-015 abyss-script-index-v1）脚本索引夹具校验随 FEAT-014
脚本实验室下线一并移除 —— 脚本能力的继任者 FEAT-048 anurjs 模块生态由
`tools/validate_anur.py` 独立把关（包格式 / 摘要钉选 / 能力标签）。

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
POLICY_ID = re.compile(r"^[a-z0-9][a-z0-9-]{0,63}$")
PACKAGE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$")
PERMISSION = re.compile(r"^[a-z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$")
APP_OP = re.compile(r"^[A-Z_]+$")
APP_OP_MODES = {"allow", "ignore", "default"}
TRIGGER_TYPES = {"FOREGROUND_PACKAGE", "TIME", "BATTERY_LEVEL", "CHARGING"}
SCENARIO_SHELL_METACHARS = set(";&|`$\"'\\<>")
SCENARIO_REFRESH_MIN, SCENARIO_REFRESH_MAX = 30, 240
SCENARIO_DPI_MIN, SCENARIO_DPI_MAX = 120, 640
SCENARIO_CACHE_MIN, SCENARIO_CACHE_MAX = 16, 128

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



# ── DC-025 abyss-scenario-v2（N-SCN-002，与 Kotlin ScenarioValidationV2 同构）──

SC2_SCHEMA = "abyss-scenario-v2"
SC2_HZ_MIN, SC2_HZ_MAX = 30, 240
SC2_DENSITY_MIN, SC2_DENSITY_MAX = 120, 640
SC2_EDGE_MIN, SC2_EDGE_MAX = 320, 4320
SC2_BRIGHTNESS_MIN, SC2_BRIGHTNESS_MAX = 1, 255
SC2_PER_APP_LIMIT = 64
SC2_COOLDOWN_MAX = 3600
SC2_REFRESH_MODES = {"auto", "fixed", "range"}
SC2_ANIMATION_SCALES = {0, 0.5, 1.0, 1.5, 2.0}
SC2_PRESETS = {"standard", "sharp", "smooth", "saver", "custom"}
SC2_GAME_MODES = {"standard", "performance", "battery", "custom", "unchanged"}
SC2_APP_OPS_MODES = {"allow", "ignore", "default"}
SC2_NET_POLICIES = {"default", "reject"}
SC2_DOZE_MODES = {"add", "remove", "default"}
SC2_RESIDENCIES = {"active", "working_set", "frequent", "rare", "restricted", "never"}
SC2_INVALIDATORS = {"REBOOT", "ROM_REWRITE", "REAUTHORIZE", "FOREGROUND_CHANGE", "GUARD_LOST"}
SC2_RESOLUTION = re.compile(r"^(\d{1,5})x(\d{1,5})$")
# 严格 JSON 的镜像：未知键一律拒收（Kotlin 侧 ignoreUnknownKeys = false）
SC2_KEYS = {
    "profile": {"schema", "id", "version", "title", "display", "quality", "scheduler",
                "memory", "overlay", "perApp", "triggers", "effectScope"},
    "display": {"refreshRate", "resolution", "density", "animationScale", "brightness"},
    "refreshRate": {"mode", "minHz", "peakHz"},
    "quality": {"preset", "gameMode"},
    "scheduler": {"background"},
    "background": {"appOps", "netPolicy", "dozeWhitelist"},
    "memory": {"cacheProcesses", "residency", "reclaim"},
    "overlay": {"enabled"},
    "perApp": {"pkg", "inherit", "display", "quality", "scheduler", "memory", "triggers"},
    "effectScope": {"invalidatedBy", "needsGuard"},
    "trigger": {"type", "value", "cooldownSec"},
}
# 作用域矩阵（Kotlin ScenarioFieldV2.scope 的逐字段镜像）
SC2_SCOPE = {
    ("display", "refreshRate"): "GLOBAL_OVERRIDABLE",
    ("display", "resolution"): "GLOBAL_OVERRIDABLE",
    ("display", "density"): "GLOBAL_OVERRIDABLE",
    ("display", "animationScale"): "GLOBAL_ONLY",
    ("display", "brightness"): "GLOBAL_ONLY",
    ("quality", "preset"): "GLOBAL_ONLY",
    ("quality", "gameMode"): "PER_APP_NATIVE",
    ("background", "appOps"): "PER_APP_NATIVE",
    ("background", "netPolicy"): "PER_APP_NATIVE",
    ("background", "dozeWhitelist"): "PER_APP_NATIVE",
    ("memory", "cacheProcesses"): "GLOBAL_ONLY",
    ("memory", "residency"): "PER_APP_NATIVE",
    ("memory", "reclaim"): "PER_APP_NATIVE",
    ("overlay", "enabled"): "ARCHIVE_ONLY",
}


def _sc2_int(value) -> bool:
    return isinstance(value, int) and not isinstance(value, bool)


def _sc2_check_keys(obj, where: str, kind: str) -> None:
    if not isinstance(obj, dict):
        fail(f"{where}: 应为对象")
        return
    extra = sorted(set(obj) - SC2_KEYS[kind])
    if extra:
        hint = "（deviceConfigCache 已弃用，请改写为 memory.cacheProcesses）" if "deviceConfigCache" in extra else ""
        fail(f"{where}: 含 v2 契约未登记的字段 {extra}{hint}")


def _sc2_validate_refresh(rate, where: str) -> None:
    if rate is None:
        return
    _sc2_check_keys(rate, where, "refreshRate")
    if not isinstance(rate, dict):
        return
    mode = rate.get("mode")
    peak, low = rate.get("peakHz"), rate.get("minHz")
    if mode not in SC2_REFRESH_MODES:
        fail(f"{where}: refreshRate mode 非法 → {mode!r}")
    elif mode == "auto":
        if peak is not None or low is not None:
            fail(f"{where}: refreshRate mode=auto 不得携带 minHz / peakHz")
    elif mode == "fixed":
        if peak is None:
            fail(f"{where}: refreshRate mode=fixed 要求 peakHz")
        elif low is not None and low != peak:
            fail(f"{where}: refreshRate fixed 要求 minHz == peakHz → min={low} peak={peak}")
        elif not (_sc2_int(peak) and SC2_HZ_MIN <= peak <= SC2_HZ_MAX):
            fail(f"{where}: refreshRate 超出取值域 {SC2_HZ_MIN}-{SC2_HZ_MAX} → {peak!r}")
    elif mode == "range":
        if low is None or peak is None:
            fail(f"{where}: refreshRate mode=range 要求 minHz 与 peakHz")
        elif _sc2_int(low) and _sc2_int(peak) and low > peak:
            fail(f"{where}: refreshRate.range 要求 minHz <= peakHz → min={low} peak={peak}")
        elif not all(_sc2_int(v) and SC2_HZ_MIN <= v <= SC2_HZ_MAX for v in (low, peak)):
            fail(f"{where}: refreshRate 超出取值域 {SC2_HZ_MIN}-{SC2_HZ_MAX} → {low!r}-{peak!r}")


def _sc2_validate_resolution(token, where: str) -> None:
    if token is None:
        return
    if token == "reset":
        return
    match = SC2_RESOLUTION.match(token) if isinstance(token, str) else None
    if match is None:
        fail(f"{where}: resolution 非法（reset 或 WxH） → {token!r}")
        return
    w, h = int(match.group(1)), int(match.group(2))
    if not (SC2_EDGE_MIN <= w <= SC2_EDGE_MAX and SC2_EDGE_MIN <= h <= SC2_EDGE_MAX):
        fail(f"{where}: resolution 超出取值域 {SC2_EDGE_MIN}-{SC2_EDGE_MAX} → {token}")


def _sc2_validate_background(background, where: str, *, entry: bool) -> None:
    _sc2_check_keys(background, where, "background")
    if not isinstance(background, dict):
        return
    mode = background.get("appOps")
    if mode is not None:
        if mode not in SC2_APP_OPS_MODES:
            fail(f"{where}: background.appOps 非法 → {mode!r}")
        elif not entry and mode != "default":
            fail(f"{where}: appOps 是单应用字段（PER_APP_NATIVE），不能写在全局块")
    policy = background.get("netPolicy")
    if policy is not None:
        if policy == "explicitAllow":
            fail(f"{where}: netPolicy=explicitAllow 仅用于旧态逐值还原，禁止主动新写")
        elif policy not in SC2_NET_POLICIES:
            fail(f"{where}: background.netPolicy 非法 → {policy!r}")
        elif not entry and policy != "default":
            fail(f"{where}: netPolicy 是单应用字段（PER_APP_NATIVE），不能写在全局块")
    doze = background.get("dozeWhitelist")
    if doze is not None:
        if doze not in SC2_DOZE_MODES:
            fail(f"{where}: background.dozeWhitelist 非法 → {doze!r}")
        elif not entry and doze != "default":
            fail(f"{where}: dozeWhitelist 是单应用字段（PER_APP_NATIVE），不能写在全局块")


def _sc2_has_session_override(entry) -> bool:
    display = entry.get("display") or {}
    return any(display.get(k) is not None for k in ("refreshRate", "resolution", "density"))


def _sc2_validate_triggers(triggers, where: str, entry_pkg: str | None) -> None:
    for trig in triggers or []:
        _sc2_check_keys(trig, f"{where}.triggers[]", "trigger")
        if not isinstance(trig, dict):
            continue
        if trig.get("type") not in TRIGGER_TYPES:
            fail(f"{where}: 触发器类型非法 → {trig.get('type')!r}")
        elif not str(trig.get("value", "")).strip():
            fail(f"{where}: 触发器 value 为空 → {trig.get('type')!r}")
        cooldown = trig.get("cooldownSec", 60)
        if not _sc2_int(cooldown) or not 0 <= cooldown <= SC2_COOLDOWN_MAX:
            fail(f"{where}: 触发器 cooldownSec 超出 0-{SC2_COOLDOWN_MAX} → {cooldown!r}")
        if trig.get("type") == "FOREGROUND_PACKAGE":
            value = trig.get("value")
            if not (isinstance(value, str) and PACKAGE.match(value)):
                fail(f"{where}: FOREGROUND_PACKAGE 触发器 value 须为精确包名（禁通配） → {value!r}")
            elif entry_pkg is not None and value != entry_pkg:
                fail(f"{where}: 条目触发器 FOREGROUND_PACKAGE.value 必须等于该条 pkg → {value!r} ≠ {entry_pkg!r}")


def validate_scenario_v2_profile(t, where: str) -> None:
    """DC-025 档位校验（与 Kotlin ScenarioValidationV2.validate 逐条同构）。"""
    if not isinstance(t, dict):
        fail(f"{where}: 档位应为对象 → {t!r}")
        return
    _sc2_check_keys(t, where, "profile")
    if t.get("schema") != SC2_SCHEMA:
        fail(f"{where}: schema 应为 {SC2_SCHEMA} → {t.get('schema')!r}")
    pid = t.get("id", "")
    if not isinstance(pid, str) or not POLICY_ID.match(pid):
        fail(f"{where}: id 形态非法（仅小写字母/数字/中划线） → {pid!r}")
    check_semver(t.get("version"), f"{where}.version")
    title = t.get("title", "")
    if not isinstance(title, str) or len(title) > 24:
        fail(f"{where}: title 超长（≤24 字符） → {title!r}")
    elif any(c in SCENARIO_SHELL_METACHARS for c in title):
        fail(f"{where}: title 含命令元字符（档位禁携带可执行内容） → {title!r}")

    display = t.get("display", {})
    _sc2_check_keys(display, f"{where}.display", "display")
    if isinstance(display, dict):
        _sc2_validate_refresh(display.get("refreshRate"), f"{where}.display.refreshRate")
        _sc2_validate_resolution(display.get("resolution"), f"{where}.display.resolution")
        dpi = display.get("density")
        if dpi is not None and not (_sc2_int(dpi) and SC2_DENSITY_MIN <= dpi <= SC2_DENSITY_MAX):
            fail(f"{where}: density 超出取值域 {SC2_DENSITY_MIN}-{SC2_DENSITY_MAX} → {dpi!r}")
        scale = display.get("animationScale")
        if scale is not None and not (isinstance(scale, (int, float)) and not isinstance(scale, bool) and float(scale) in SC2_ANIMATION_SCALES):
            fail(f"{where}: animationScale 非法（0 / 0.5 / 1.0 / 1.5 / 2.0） → {scale!r}")
        brightness = display.get("brightness")
        if brightness is not None and brightness != "auto" and not (
            _sc2_int(brightness) and SC2_BRIGHTNESS_MIN <= brightness <= SC2_BRIGHTNESS_MAX
        ):
            fail(f"{where}: brightness 非法（auto 或 {SC2_BRIGHTNESS_MIN}-{SC2_BRIGHTNESS_MAX}） → {brightness!r}")

    quality = t.get("quality", {})
    _sc2_check_keys(quality, f"{where}.quality", "quality")
    preset = quality.get("preset") if isinstance(quality, dict) else None
    if preset is not None and preset not in SC2_PRESETS:
        fail(f"{where}: quality.preset 非法 → {preset!r}")
    if isinstance(preset, str) and preset != "custom" and isinstance(display, dict):
        for key in ("refreshRate", "resolution", "animationScale"):
            if display.get(key) is not None:
                fail(f"{where}: quality.preset={preset} 已展开 {key} 目标，display.{key} 不能同时指定（逐项自定义请用 preset=custom）")
    game_mode = quality.get("gameMode") if isinstance(quality, dict) else None
    if game_mode is not None:
        if game_mode not in SC2_GAME_MODES:
            fail(f"{where}: quality.gameMode 非法 → {game_mode!r}")
        elif game_mode != "unchanged":
            fail(f"{where}: gameMode 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目")

    scheduler = t.get("scheduler", {})
    _sc2_check_keys(scheduler, f"{where}.scheduler", "scheduler")
    if isinstance(scheduler, dict):
        _sc2_validate_background(scheduler.get("background", {}), f"{where}.scheduler.background", entry=False)

    memory = t.get("memory", {})
    _sc2_check_keys(memory, f"{where}.memory", "memory")
    if isinstance(memory, dict):
        cache = memory.get("cacheProcesses")
        if cache is not None:
            ok = cache == "default" or (
                isinstance(cache, str) and cache.isdigit()
                and SCENARIO_CACHE_MIN <= int(cache) <= SCENARIO_CACHE_MAX and str(int(cache)) == cache
            )
            if not ok:
                fail(f"{where}: memory.cacheProcesses 非法（default 或 {SCENARIO_CACHE_MIN}-{SCENARIO_CACHE_MAX}） → {cache!r}")
        if memory.get("residency") is not None:
            fail(f"{where}: residency 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目")
        if memory.get("reclaim") is True:
            fail(f"{where}: reclaim 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目")

    overlay = t.get("overlay", {})
    _sc2_check_keys(overlay, f"{where}.overlay", "overlay")
    if not isinstance(overlay, dict) or not isinstance(overlay.get("enabled", False), bool):
        fail(f"{where}: overlay.enabled 应为布尔")

    per_app = t.get("perApp", [])
    if not isinstance(per_app, list):
        fail(f"{where}: perApp 应为数组")
        per_app = []
    if len(per_app) > SC2_PER_APP_LIMIT:
        fail(f"{where}: perApp 超过 {SC2_PER_APP_LIMIT} 条上限 → {len(per_app)}")
    seen_pkgs: set[str] = set()
    session_override = False
    for index, entry in enumerate(per_app):
        ewhere = f"{where}.perApp[{index}]"
        if not isinstance(entry, dict):
            fail(f"{ewhere}: 条目应为对象")
            continue
        _sc2_check_keys(entry, ewhere, "perApp")
        pkg = entry.get("pkg", "")
        if not isinstance(pkg, str) or not PACKAGE.match(pkg):
            fail(f"{ewhere}: 包名形态非法（精确包名，禁通配） → {pkg!r}")
        elif pkg in seen_pkgs:
            fail(f"{ewhere}: 包名重复登记 → {pkg}")
        seen_pkgs.add(pkg)
        inherit = entry.get("inherit", False)
        if not isinstance(inherit, bool):
            fail(f"{ewhere}: inherit 应为布尔")
        edisplay = entry.get("display", {})
        _sc2_check_keys(edisplay, f"{ewhere}.display", "display")
        if isinstance(edisplay, dict):
            _sc2_validate_refresh(edisplay.get("refreshRate"), f"{ewhere}.display.refreshRate")
            _sc2_validate_resolution(edisplay.get("resolution"), f"{ewhere}.display.resolution")
            edi = edisplay.get("density")
            if edi is not None and not (_sc2_int(edi) and SC2_DENSITY_MIN <= edi <= SC2_DENSITY_MAX):
                fail(f"{ewhere}: density 超出取值域 → {edi!r}")
            # P-4：GLOBAL_ONLY 字段不得出现在单应用条目
            for key in ("animationScale", "brightness"):
                if edisplay.get(key) is not None:
                    fail(f"{ewhere}: {key} 是全局字段（GLOBAL_ONLY），不能写进单应用条目")
            if _sc2_has_session_override(entry):
                session_override = True
        equality = entry.get("quality", {})
        _sc2_check_keys(equality, f"{ewhere}.quality", "quality")
        if isinstance(equality, dict):
            epreset = equality.get("preset")
            if epreset is not None and epreset != "custom":
                fail(f"{ewhere}: preset 是全局组合档（GLOBAL_ONLY），单应用条目内只允许 custom")
            egm = equality.get("gameMode")
            if egm is not None and egm not in SC2_GAME_MODES:
                fail(f"{ewhere}: quality.gameMode 非法 → {egm!r}")
            if equality.get("gameMode") not in (None, "unchanged"):
                carry = True
            else:
                carry = False
        else:
            carry = False
        escheduler = entry.get("scheduler", {})
        _sc2_check_keys(escheduler, f"{ewhere}.scheduler", "scheduler")
        if isinstance(escheduler, dict):
            _sc2_validate_background(escheduler.get("background", {}), f"{ewhere}.scheduler.background", entry=True)
        ememory = entry.get("memory", {})
        _sc2_check_keys(ememory, f"{ewhere}.memory", "memory")
        if isinstance(ememory, dict):
            if ememory.get("cacheProcesses") is not None:
                fail(f"{ewhere}: cacheProcesses 是全局字段（GLOBAL_ONLY），不能写进单应用条目")
            residency = ememory.get("residency")
            if residency is not None and residency not in SC2_RESIDENCIES:
                fail(f"{ewhere}: residency 非法 → {residency!r}")
            if ememory.get("reclaim") is not None and not isinstance(ememory.get("reclaim"), bool):
                fail(f"{ewhere}: reclaim 应为布尔")
        # P-3：inherit=true 的条目只能携带 triggers
        if inherit:
            carries = _sc2_has_session_override(entry) or carry
            if isinstance(edisplay, dict):
                carries = carries or any(edisplay.get(k) is not None for k in SC2_KEYS["display"])
            if isinstance(escheduler, dict) and isinstance(escheduler.get("background"), dict):
                carries = carries or any(v is not None for v in escheduler["background"].values())
            if isinstance(ememory, dict):
                carries = carries or any(v is not None for v in ememory.values())
            if isinstance(equality, dict):
                carries = carries or equality.get("preset") is not None
            if carries:
                fail(f"{ewhere}: inherit=true 的条目只能携带 triggers → {pkg}")
        _sc2_validate_triggers(entry.get("triggers", []), ewhere, pkg)

    _sc2_validate_triggers(t.get("triggers", []), where, None)

    scope = t.get("effectScope", {})
    _sc2_check_keys(scope, f"{where}.effectScope", "effectScope")
    invalidated = scope.get("invalidatedBy", []) if isinstance(scope, dict) else []
    if not invalidated:
        fail(f"{where}: effectScope.invalidatedBy 不能为空（声称永不失效 = 撒谎）")
    elif any(item not in SC2_INVALIDATORS for item in invalidated):
        fail(f"{where}: effectScope.invalidatedBy 含未登记失效条件 → {sorted(set(invalidated) - SC2_INVALIDATORS)}")
    if session_override:
        if not (isinstance(scope, dict) and scope.get("needsGuard") is True):
            fail(f"{where}: 存在会话式单应用覆写，effectScope.needsGuard 必须为 true（DC-025 P-5）")
        elif "FOREGROUND_CHANGE" not in invalidated:
            fail(f"{where}: 存在会话式单应用覆写，effectScope.invalidatedBy 必须含 FOREGROUND_CHANGE（DC-025 P-5）")


# ── DC-017 abyss-scenario-v1（N-SCN-001，与 Kotlin ScenarioValidation 同构）──


def validate_scenario_profile(t, where: str) -> None:
    if not isinstance(t, dict):
        fail(f"{where}: 档位应为对象 → {t!r}")
        return
    if t.get("schema") != "abyss-scenario-v1":
        fail(f"{where}: schema 应为 abyss-scenario-v1 → {t.get('schema')!r}")
    pid = t.get("id", "")
    if not isinstance(pid, str) or not POLICY_ID.match(pid):
        fail(f"{where}: id 形态非法（仅小写字母/数字/中划线） → {pid!r}")
    check_semver(t.get("version"), f"{where}.version")
    title = t.get("title", "")
    if not isinstance(title, str) or len(title) > 24:
        fail(f"{where}: title 超长（≤24 字符） → {title!r}")
    elif any(c in SCENARIO_SHELL_METACHARS for c in title):
        fail(f"{where}: title 含命令元字符（档位禁携带可执行内容） → {title!r}")
    # display 组
    display = t.get("display", {})
    if not isinstance(display, dict):
        fail(f"{where}: display 应为对象")
    else:
        refresh = display.get("refreshRate", "auto")
        if refresh != "auto" and not (
            isinstance(refresh, str) and refresh.isdigit()
            and SCENARIO_REFRESH_MIN <= int(refresh) <= SCENARIO_REFRESH_MAX
        ):
            fail(f"{where}: refreshRate 非法（auto 或 30-240 整数） → {refresh!r}")
        dpi = display.get("dpi")
        if dpi is not None and (not isinstance(dpi, int) or not SCENARIO_DPI_MIN <= dpi <= SCENARIO_DPI_MAX):
            fail(f"{where}: dpi 超出取值域 120-640 → {dpi!r}")
    # scheduler 组
    scheduler = t.get("scheduler", {})
    if not isinstance(scheduler, dict):
        fail(f"{where}: scheduler 应为对象")
    else:
        cache = scheduler.get("deviceConfigCache", "default")
        if cache != "default" and not (
            isinstance(cache, str) and cache.isdigit()
            and SCENARIO_CACHE_MIN <= int(cache) <= SCENARIO_CACHE_MAX
        ):
            fail(f"{where}: deviceConfigCache 非法（default 或 16-128 整数） → {cache!r}")
    # overlay 组：enabled 允许 True（应用侧显式 ProfileOnly，见 N-SCN-001 FR-003）
    overlay = t.get("overlay", {})
    if not isinstance(overlay, dict) or not isinstance(overlay.get("enabled", False), bool):
        fail(f"{where}: overlay.enabled 应为布尔")
    # triggers：与策略模板同一白名单口径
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


def check_scenario_fixture(root: Path) -> None:
    path = root / "feature/syspower/src/test/resources/scenario/scenario-profiles.json"
    data = read_json(path)
    if data is None:
        return
    before = len(errors)
    profiles = data.get("profiles", [])
    if not isinstance(profiles, list) or len(profiles) < 4:
        fail(f"{path}: 档位夹具至少 4 份（三内置 + 自定义全字段示例，FR-001）")
        return
    seen = set()
    for t in profiles:
        tid = t.get("id", "unknown") if isinstance(t, dict) else "unknown"
        validate_scenario_profile(t, f"{path}[{tid}]")
        if isinstance(t, dict) and t.get("id") in seen:
            fail(f"{path}: 档位 id 重复登记 → {t.get('id')}")
        if isinstance(t, dict):
            seen.add(t.get("id"))
    if len(errors) == before:
        print(f"[policy-contract] 场景档位夹具：{len(profiles)} 份档位校验通过")


def check_scenario_v2_fixture(root: Path) -> None:
    """DC-025 夹具镜像：≥3 内置档 + ≥2 自定义档 + ≥3 条 perApp（会话覆写 / inherit 仅触发器 / 仅单应用字段）。"""
    path = root / "feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json"
    data = read_json(path)
    if data is None:
        return
    before = len(errors)
    profiles = data.get("profiles", [])
    built_in_ids = {"daily", "balanced", "power-saver"}
    ids = [t.get("id") for t in profiles if isinstance(t, dict)] if isinstance(profiles, list) else []
    if not isinstance(profiles, list) or len(profiles) < 5 or not built_in_ids <= set(ids):
        fail(f"{path}: v2 夹具至少 5 份档位且含 daily / balanced / power-saver 三个内置档（FR-001）")
        return
    seen = set()
    total_entries = 0
    kinds = {"session": False, "inherit": False, "per_app_only": False}
    for t in profiles:
        tid = t.get("id", "unknown")
        validate_scenario_v2_profile(t, f"{path}[{tid}]")
        if tid in seen:
            fail(f"{path}: 档位 id 重复登记 → {tid}")
        seen.add(tid)
        for entry in t.get("perApp", []):
            total_entries += 1
            if entry.get("inherit"):
                kinds["inherit"] = True
            elif _sc2_has_session_override(entry):
                kinds["session"] = True
            else:
                kinds["per_app_only"] = True
    if total_entries < 3 or not all(kinds.values()):
        fail(f"{path}: 夹具应含 ≥3 条 perApp，且覆盖会话覆写 / inherit 仅触发器 / 仅单应用字段三种形态（实测 {kinds}）")
    if len(errors) == before:
        print(f"[policy-contract] 场景 v2 档位夹具：{len(profiles)} 份档位 / {total_entries} 条 perApp 校验通过（DC-025）")


# ── DC-018 abyss-telemetry-v1（N-VIZ-001，与 Kotlin TelemetryParsers 同构）──


def validate_telemetry_line(line: str, where: str) -> None:
    try:
        sample = json.loads(line)
    except (json.JSONDecodeError, TypeError):
        fail(f"{where}: 坏行（非法 JSON） → {line[:60]!r}")
        return
    if not isinstance(sample, dict):
        fail(f"{where}: 样本应为对象 → {line[:60]!r}")
        return
    if sample.get("schema") != "abyss-telemetry-v1":
        fail(f"{where}: schema 应为 abyss-telemetry-v1 → {sample.get('schema')!r}")
    sampled_at = sample.get("sampledAt")
    if not isinstance(sampled_at, int) or isinstance(sampled_at, bool) or sampled_at <= 0:
        fail(f"{where}: sampledAt 应为正整数 → {sampled_at!r}")
    battery = sample.get("battery")
    if battery is not None:
        if not isinstance(battery, dict):
            fail(f"{where}: battery 应为对象或 null")
        else:
            pct = battery.get("pct")
            if pct is not None and (not isinstance(pct, int) or not 0 <= pct <= 100):
                fail(f"{where}: battery.pct 超出 0-100 → {pct!r}")
    net = sample.get("netByApp", [])
    if not isinstance(net, list):
        fail(f"{where}: netByApp 应为数组")
    else:
        for entry in net:
            if not isinstance(entry, dict):
                fail(f"{where}: netByApp 项应为对象 → {entry!r}")
                continue
            if not isinstance(entry.get("pkg"), str) or not entry.get("pkg"):
                fail(f"{where}: netByApp.pkg 应为非空字符串 → {entry.get('pkg')!r}")
            for key in ("rxBytes", "txBytes"):
                v = entry.get(key)
                if not isinstance(v, int) or isinstance(v, bool) or v < 0:
                    fail(f"{where}: netByApp.{key} 应为非负整数 → {v!r}")


def check_telemetry_fixture(root: Path) -> None:
    path = root / "feature/battery/src/test/resources/telemetry/telemetry-samples.jsonl"
    if not path.exists():
        fail(f"{path}: 夹具文件缺失")
        return
    before = len(errors)
    lines = [l.strip() for l in path.read_text(encoding="utf-8").splitlines() if l.strip()]
    # 夹具纪律：恰 1 条非 JSON 坏行（坏行跳过口径的镜像断言，Kotlin 侧 badLines 断言同源）
    bad = [l for l in lines if not (l.startswith("{") and l.endswith("}"))]
    if len(bad) != 1:
        fail(f"{path}: 夹具应恰含 1 条非 JSON 坏行（实测 {len(bad)}）")
    good = 0
    for i, line in enumerate(lines, 1):
        if line in bad:
            continue
        before_line = len(errors)
        validate_telemetry_line(line, f"{path}:{i}")
        if len(errors) == before_line:
            good += 1
    if len(errors) == before:
        print(f"[policy-contract] 遥测样本夹具：{good} 条好行 + 1 条坏行（跳过口径）校验通过")


# ── 遥测零网络静态断言（N-VIZ-001 AC-002）─────────────────────────────

ZERO_NET_FORBIDDEN_IMPORTS = (
    "okhttp3.",
    "java.net.URL",
    "java.net.HttpURLConnection",
    "java.net.URI",
    "HttpClient",
    "com.abyss.tools.core.update",
)


def check_telemetry_zero_network(root: Path) -> None:
    """feature:battery 源集 import 层零网络引用（AC-002 结构性保证的 CI 化）。

    只扫 import / package 行与构建脚本依赖：注释里出现「okhttp」等说明词
    不误伤（与 ui_text_budget 的词法口径同理，门禁不猜语义）。"""
    before = len(errors)
    src_root = root / "feature/battery/src/main/kotlin"
    for kt in sorted(src_root.rglob("*.kt")):
        rel = kt.relative_to(root)
        for lineno, line in enumerate(kt.read_text(encoding="utf-8").splitlines(), 1):
            stripped = line.strip()
            if not (stripped.startswith("import ") or stripped.startswith("package ")):
                continue
            for token in ZERO_NET_FORBIDDEN_IMPORTS:
                if token in stripped:
                    fail(f"{rel}:{lineno}: 遥测零网络红线 → 引用 {token}（N-VIZ-001 AC-002）")
    gradle = root / "feature/battery/build.gradle.kts"
    if gradle.exists():
        text = gradle.read_text(encoding="utf-8")
        for token in ("okhttp", "core:update", "core:plugin"):
            if token in text:
                fail(f"{gradle.relative_to(root)}: 遥测模块依赖红线 → {token}")
    if len(errors) == before:
        print("[policy-contract] 遥测零网络静态断言：feature:battery 零网络引用")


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

        # 坏场景档位逐一被拒（DC-017）
        base_scenario = {
            "schema": "abyss-scenario-v1",
            "id": "balanced",
            "version": "1.0.0",
            "title": "平衡",
            "display": {"refreshRate": "120", "dpi": None},
            "scheduler": {"deviceConfigCache": "default"},
            "overlay": {"enabled": False},
            "triggers": [],
            "effectScope": {"invalidatedBy": ["REBOOT"], "needsGuard": False},
        }
        bad_scenarios = {
            "坏 schema": {"schema": "abyss-scenario-v2"},
            "坏 id": {"id": "../x"},
            "坏 SemVer": {"version": "1.0"},
            "超域 refreshRate": {"display": {"refreshRate": "300", "dpi": None}},
            "非数字 refreshRate": {"display": {"refreshRate": "fast", "dpi": None}},
            "超域 dpi": {"display": {"refreshRate": "auto", "dpi": 700}},
            "超域 cache": {"scheduler": {"deviceConfigCache": "8"}},
            "元字符 title": {"title": "bad;title"},
            "超长 title": {"title": "x" * 25},
            "坏触发器": {"triggers": [{"type": "SHAKE", "value": "x", "cooldownSec": 1}]},
            "空 invalidatedBy": {"effectScope": {"invalidatedBy": [], "needsGuard": False}},
        }
        for name, patch in bad_scenarios.items():
            t = {**base_scenario, **patch}
            errors.clear()
            validate_scenario_profile(t, "self-test")
            check(f"场景档位坏输入被拒：{name}", bool(errors), f"→ {errors!r}")
        errors.clear()
        validate_scenario_profile(base_scenario, "self-test")
        check("场景档位合法输入不误报", not errors, f"→ {errors!r}")
        errors.clear()

        # 坏 v2 档位逐一被拒（DC-025）
        good_v2 = {
            "schema": "abyss-scenario-v2", "id": "game-custom", "version": "2.0.0", "title": "游戏",
            "display": {"refreshRate": {"mode": "range", "minHz": 60, "peakHz": 120}, "density": None},
            "quality": {"preset": "custom", "gameMode": "unchanged"},
            "scheduler": {"background": {"appOps": "default", "netPolicy": "default", "dozeWhitelist": "default"}},
            "memory": {"cacheProcesses": "default", "reclaim": False},
            "overlay": {"enabled": False},
            "perApp": [
                {"pkg": "com.example.game",
                 "display": {"refreshRate": {"mode": "fixed", "minHz": 144, "peakHz": 144}, "density": 400},
                 "quality": {"gameMode": "performance"},
                 "scheduler": {"background": {"appOps": "allow", "netPolicy": "default", "dozeWhitelist": "add"}},
                 "memory": {"residency": "active", "reclaim": True},
                 "triggers": [{"type": "FOREGROUND_PACKAGE", "value": "com.example.game", "cooldownSec": 120}]},
                {"pkg": "com.example.chat", "inherit": True,
                 "triggers": [{"type": "FOREGROUND_PACKAGE", "value": "com.example.chat", "cooldownSec": 60}]},
                {"pkg": "com.example.reader",
                 "scheduler": {"background": {"appOps": "ignore", "netPolicy": "reject", "dozeWhitelist": "remove"}},
                 "memory": {"residency": "rare"}},
            ],
            "triggers": [],
            "effectScope": {"invalidatedBy": ["REBOOT", "FOREGROUND_CHANGE"], "needsGuard": True},
        }

        def with_entry(**patch):
            entry = {**good_v2["perApp"][0], **patch}
            return {**good_v2, "perApp": [entry] + good_v2["perApp"][1:]}

        bad_v2 = {
            "坏 schema": {"schema": "abyss-scenario-v1"},
            "未知键": {"scheduler": {"deviceConfigCache": "32"}},
            "minHz 大于 peakHz": {"display": {"refreshRate": {"mode": "range", "minHz": 144, "peakHz": 120}}},
            "auto 携带 peakHz": {"display": {"refreshRate": {"mode": "auto", "peakHz": 120}}},
            "fixed minHz 不等 peakHz": {"display": {"refreshRate": {"mode": "fixed", "minHz": 60, "peakHz": 120}}},
            "超域 density": {"display": {"density": 700}},
            "非法 resolution": {"display": {"resolution": "200x1080"}},
            "非法 animationScale": {"display": {"animationScale": 0.3}},
            "非法 brightness": {"display": {"brightness": 300}},
            "非法 preset": {"quality": {"preset": "ultra"}},
            "preset 与显式字段冲突": {"quality": {"preset": "sharp"}, "display": {"refreshRate": {"mode": "auto"}}},
            "全局块写 gameMode": {"quality": {"gameMode": "performance"}},
            "全局块写 residency": {"memory": {"residency": "active"}},
            "全局块写 reclaim": {"memory": {"reclaim": True}},
            "全局块写 appOps": {"scheduler": {"background": {"appOps": "allow"}}},
            "空 invalidatedBy": {"effectScope": {"invalidatedBy": [], "needsGuard": True}},
            "未登记失效条件": {"effectScope": {"invalidatedBy": ["NEVER"], "needsGuard": True}},
            "needsGuard 不一致": {"effectScope": {"invalidatedBy": ["REBOOT", "FOREGROUND_CHANGE"], "needsGuard": False}},
            "缺 FOREGROUND_CHANGE": {"effectScope": {"invalidatedBy": ["REBOOT"], "needsGuard": True}},
            "超 64 条": {"perApp": [{"pkg": f"com.example.app{i}"} for i in range(65)]},
            "通配包名": with_entry(pkg="com.*"),
            "重复包名": {**good_v2, "perApp": good_v2["perApp"] + [good_v2["perApp"][0]]},
            "条目内 GLOBAL_ONLY 字段": with_entry(display={"animationScale": 1.0}),
            "条目内 brightness": with_entry(display={"brightness": "auto"}),
            "条目内 cacheProcesses": with_entry(memory={"cacheProcesses": "32"}),
            "条目内非 custom preset": with_entry(quality={"preset": "sharp"}),
            "explicitAllow 新写": with_entry(scheduler={"background": {"netPolicy": "explicitAllow"}}),
            "条目触发器包名不一致": with_entry(triggers=[{"type": "FOREGROUND_PACKAGE", "value": "com.example.chat"}]),
            "inherit 却携带字段": with_entry(inherit=True),
            "坏触发器类型": {"triggers": [{"type": "SHAKE", "value": "x"}]},
            "通配触发器": {"triggers": [{"type": "FOREGROUND_PACKAGE", "value": "com.*"}]},
            "cooldown 超限": {"triggers": [{"type": "TIME", "value": "12:00", "cooldownSec": 3601}]},
        }
        for name, patch in bad_v2.items():
            t = {**good_v2, **patch}
            errors.clear()
            validate_scenario_v2_profile(t, "self-test-v2")
            check(f"场景 v2 档位坏输入被拒：{name}", bool(errors), f"→ {errors!r}")
        errors.clear()
        validate_scenario_v2_profile(good_v2, "self-test-v2")
        check("场景 v2 档位合法输入不误报", not errors, f"→ {errors!r}")
        errors.clear()
        for scope_key, expected in SC2_SCOPE.items():
            check(f"作用域矩阵镜像登记：{scope_key[1]}", SC2_SCOPE[scope_key] == expected)

        # 坏遥测行逐一被拒（DC-018）
        good_line = json.dumps({
            "schema": "abyss-telemetry-v1", "sampledAt": 1796421600000,
            "battery": {"pct": 88, "charging": False, "tempDeciC": 310},
            "memory": {"availMb": 2048, "totalMb": 8192},
            "storage": None, "netByApp": [], "foregroundCategory": None,
        })
        validate_telemetry_line(good_line, "self-test")
        check("遥测好行不误报", not errors, f"→ {errors!r}")
        for name, line in {
            "坏 JSON": "{broken",
            "坏 schema": json.dumps({"schema": "abyss-telemetry-v2", "sampledAt": 1}),
            "坏 sampledAt": json.dumps({"schema": "abyss-telemetry-v1", "sampledAt": 0}),
            "pct 超界": json.dumps({"schema": "abyss-telemetry-v1", "sampledAt": 1, "battery": {"pct": 150}}),
            "坏 netByApp": json.dumps({"schema": "abyss-telemetry-v1", "sampledAt": 1, "netByApp": {"x": 1}}),
        }.items():
            errors.clear()
            validate_telemetry_line(line, "self-test")
            check(f"遥测坏行被拒：{name}", bool(errors), f"→ {errors!r}")
        errors.clear()
    errors.clear()

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— policy_contract_test 回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ policy_contract_test 坏输入夹具全部符合预期")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="新契约夹具校验 + 坏输入自测（N-POL-001 / N-SCN-001 / N-SCN-002 / N-VIZ-001）")
    parser.add_argument("--root", type=Path, default=REPO_ROOT_DEFAULT)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()

    if args.self_test:
        return self_test()

    check_policy_fixture(args.root)
    check_scenario_fixture(args.root)
    check_scenario_v2_fixture(args.root)
    check_telemetry_fixture(args.root)
    check_telemetry_zero_network(args.root)
    if errors:
        print(f"\n[policy-contract] ✗ {len(errors)} 处校验失败：", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1
    print("[policy-contract] ✓ 策略模板 / 场景档位（v1 + v2）/ 遥测样本夹具全部通过（DC-016/017/018/025 镜像 + 零网络断言）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
