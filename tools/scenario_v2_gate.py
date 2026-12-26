#!/usr/bin/env python3
"""scenario_v2_gate.py —— 场景引擎 v2 契约与能力边界门禁（local_gate 第 32 步）。

N-SCN-002 §11 的静态断言：把「文档说有边界、代码里没守住」变成 CI 红灯。

  S1 契约三源同值：`ScenarioContractV2` 的取值域常量与枚举、`ScenarioFieldV2`
     作用域矩阵 ↔ 本脚本镜像 ↔ `policy_contract_test.py` 镜像逐值一致；夹具
     `scenario-profiles-v2.json` 通过同一套校验（Kotlin / Python / 夹具三侧同构）。
  S2 perApp 边界：夹具条目无通配、无重复、≤ 上限，且覆盖会话覆写 / inherit /
     仅单应用字段三种形态。
  S3 命令面白名单：业务页（含 @Composable 的场景文件）零写命令字面量；
     v2 新增的写命令（待机桶 / 收编 / 游戏模式）只能由 `ScenarioCommandsV2` 持有。
  S4 冒称文案红线：代码与资源文案禁「为某应用单独设置刷新率 / 单应用分辨率 /
     画质已优化 / 内存分配 X MB」等肯定表述；诚实锚点「全局键 / 切换应用时改写 /
     退出还原」必须在 v2 界面代码里出现。
  S5 守护位一致性：存在会话式单应用覆写的夹具档位必须 needsGuard=true 且
     invalidatedBy 含 FOREGROUND_CHANGE；invalidatedBy 恒非空。
  S6 迁移桥与导出信封锚点：MigrationTicket 四字段 / fromV1List / 还原入口 /
     export-v2 schema 在位。
  S7 预览纯度（AC-001 的结构性保证）：`ScenarioPlannerV2.preview` 签名不接收
     网关，规划器文件不导入 ShellGateway。

带 `--self-test`（自动纳入第 7 步门禁自测基线）：坏档位必须被拒、冒称样文必须
命中、诚实样文不得误伤、注释里的命令字面量不算命令面、带网关参数的预览签名
必须被判红。

用法：
  python3 tools/scenario_v2_gate.py
  python3 tools/scenario_v2_gate.py --self-test
  python3 tools/scenario_v2_gate.py --root DIR

返回码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

REPO_ROOT_DEFAULT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
import policy_contract_test as pct  # noqa: E402  同目录镜像：契约常量与校验器单一来源

PKG_DIR = "feature/syspower/src/main/kotlin/com/abyss/tools/feature/syspower"
MODELS = f"{PKG_DIR}/ScenarioV2Models.kt"
COMMANDS = f"{PKG_DIR}/ScenarioCommandsV2.kt"
PLANNER = f"{PKG_DIR}/ScenarioPlannerV2.kt"
ENGINE = f"{PKG_DIR}/ScenarioEngineV2.kt"
FIXTURE = "feature/syspower/src/test/resources/scenario/scenario-profiles-v2.json"
UI_FILES = [
    f"{PKG_DIR}/ScenarioScreen.kt",
    f"{PKG_DIR}/ScenarioScreenV2.kt",
    f"{PKG_DIR}/ScenarioV2Panels.kt",
    f"{PKG_DIR}/ScenarioV2Dialogs.kt",
]
HONEST_UI_FILES = [f"{PKG_DIR}/ScenarioScreenV2.kt", f"{PKG_DIR}/ScenarioV2Dialogs.kt", f"{PKG_DIR}/ScenarioV2Panels.kt"]

# ── 镜像（与 Kotlin ScenarioContractV2 / ScenarioFieldV2 逐值同值）──────────

MIRROR_CONSTS = {
    "SCHEMA": "abyss-scenario-v2",
    "EXPORT_SCHEMA": "abyss-scenario-export-v2",
    "TITLE_MAX_LEN": 24,
    "PER_APP_LIMIT": 64,
    "COOLDOWN_DEFAULT_SEC": 60,
    "COOLDOWN_MAX_SEC": 3600,
    "DENSITY_MIN": 120,
    "DENSITY_MAX": 640,
    "RESOLUTION_MIN_EDGE": 320,
    "RESOLUTION_MAX_EDGE": 4320,
    "BRIGHTNESS_MIN": 1,
    "BRIGHTNESS_MAX": 255,
}
MIRROR_SETS = {
    "REFRESH_MODES": {"auto", "fixed", "range"},
    "PRESETS": {"standard", "sharp", "smooth", "saver", "custom"},
    "GAME_MODES": {"standard", "performance", "battery", "custom", "unchanged"},
    "APP_OPS_MODES": {"allow", "ignore", "default"},
    "NET_POLICIES": {"default", "reject"},
    "DOZE_MODES": {"add", "remove", "default"},
    "RESIDENCIES": {"active", "working_set", "frequent", "rare", "restricted", "never"},
    "TRIGGER_TYPES": {"FOREGROUND_PACKAGE", "TIME", "BATTERY_LEVEL", "CHARGING"},
    "INVALIDATORS": {"REBOOT", "ROM_REWRITE", "REAUTHORIZE", "FOREGROUND_CHANGE", "GUARD_LOST"},
}
# 依赖 PerformanceCommands / DeviceConfigCommands 既有常量的两项（单一事实源在别处）
DERIVED_CONSTS = {"REFRESH_MIN_HZ": 30, "REFRESH_MAX_HZ": 240, "CACHE_MIN": 16, "CACHE_MAX": 128}

# 键 = 组.字段（与 Kotlin ScenarioFieldV2 的 group + key 一致）
MIRROR_SCOPE = {
    "display.refreshRate": "GLOBAL_OVERRIDABLE",
    "display.resolution": "GLOBAL_OVERRIDABLE",
    "display.density": "GLOBAL_OVERRIDABLE",
    "display.animationScale": "GLOBAL_ONLY",
    "display.brightness": "GLOBAL_ONLY",
    "quality.preset": "GLOBAL_ONLY",
    "quality.gameMode": "PER_APP_NATIVE",
    "background.appOps": "PER_APP_NATIVE",
    "background.netPolicy": "PER_APP_NATIVE",
    "background.dozeWhitelist": "PER_APP_NATIVE",
    "memory.cacheProcesses": "GLOBAL_ONLY",
    "memory.residency": "PER_APP_NATIVE",
    "memory.reclaim": "PER_APP_NATIVE",
    "overlay.enabled": "ARCHIVE_ONLY",
}
# 派生常量的上游单一事实源（SysControlCommands.kt）
UPSTREAM_FILE = f"{PKG_DIR}/SysControlCommands.kt"
UPSTREAM_ALIASES = {
    "REFRESH_MIN_HZ": ("PerformanceCommands", "REFRESH_MIN_HZ"),
    "REFRESH_MAX_HZ": ("PerformanceCommands", "REFRESH_MAX_HZ"),
    "CACHE_MIN": ("DeviceConfigCommands", "CACHED_MIN"),
    "CACHE_MAX": ("DeviceConfigCommands", "CACHED_MAX"),
}

# ── S3 命令面 / S4 冒称文案 ─────────────────────────────────────────────

# 业务页禁止出现的写命令字面量（预览与执行只认 ScenarioCommandsV2 产出的串）
WRITE_LITERALS = [
    (r"settings\s+(?:put|delete)\s", "settings 写入"),
    (r"wm\s+size\s+(?!reset\b)\d", "wm size 写入"),
    (r"device_config\s+(?:put|delete)\s", "device_config 写入"),
    (r"appops\s+set\s", "appops set"),
    (r"cmd\s+netpolicy\s+set\s+uid-policy", "netpolicy set"),
    (r"dumpsys\s+deviceidle\s+whitelist\s*[+-]", "Doze 白名单写入"),
    (r"am\s+set-standby-bucket\s", "待机桶写入"),
    (r"am\s+force-stop\s", "收编"),
    (r"cmd\s+game\s+set-game-mode", "游戏模式写入"),
]
# v2 新增的写命令只允许由命令单一事实源持有
NATIVE_WRITE_FILES = {
    r"am\s+set-standby-bucket\s": COMMANDS,
    r"am\s+force-stop\s": COMMANDS,
    r"cmd\s+game\s+set-game-mode": COMMANDS,
}
FORBIDDEN_COPY = [
    (r"为(某|单个|一个)?应用(单独|独立|专门)(设置|调整|指定|分配)", "冒称系统原生单应用能力"),
    (r"(单独|独立)(设置|调整)(刷新率|分辨率|帧率)", "冒称单应用刷新率 / 分辨率"),
    (r"单应用(刷新率|分辨率)", "冒称单应用刷新率 / 分辨率"),
    (r"画质已优化|已优化画质", "画质假成功"),
    (r"(分配|释放)\s*\d+\s*(MB| 兆)", "精确内存分配承诺"),
    (r"内存分配\s*\d+", "精确内存分配承诺"),
    (r"(性能|帧率)提升\s*\d+\s*%", "性能提升百分比承诺"),
]
HONEST_ANCHORS = ["全局键", "切换应用时改写", "退出还原"]

errors: list[str] = []


def fail(msg: str) -> None:
    errors.append(msg)


def mask_comments(text: str) -> str:
    """剔除 // 与块注释（保留字符串字面量），行号不变。"""
    out = []
    i, n = 0, len(text)
    in_str = False
    while i < n:
        ch = text[i]
        if in_str:
            out.append(ch)
            if ch == "\\" and i + 1 < n:
                out.append(text[i + 1])
                i += 2
                continue
            if ch == '"':
                in_str = False
            i += 1
            continue
        if ch == '"':
            in_str = True
            out.append(ch)
            i += 1
            continue
        if text.startswith("//", i):
            j = text.find("\n", i)
            j = n if j < 0 else j
            i = j
            continue
        if text.startswith("/*", i):
            j = text.find("*/", i + 2)
            j = n if j < 0 else j + 2
            # 保留换行以维持行号
            out.append("\n" * text.count("\n", i, j))
            i = j
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def string_literals(masked: str) -> list[tuple[int, str]]:
    """掩码文本里的字符串字面量（不含三引号原始串的跨行内容）。"""
    found = []
    for lineno, line in enumerate(masked.splitlines(), 1):
        for match in re.finditer(r'"((?:[^"\\]|\\.)*)"', line):
            found.append((lineno, match.group(1)))
    return found


# ── S1 常量解析 ─────────────────────────────────────────────────────────


def parse_kotlin_consts(text: str) -> tuple[dict, dict]:
    consts: dict[str, object] = {}
    sets: dict[str, set[str]] = {}
    for match in re.finditer(r'const\s+val\s+(\w+)\s*=\s*("([^"]*)"|-?\d+(?:\.\d+)?[fFL]?)', text):
        name, raw = match.group(1), match.group(2)
        if raw.startswith('"'):
            consts[name] = raw[1:-1]
        else:
            consts[name] = int(float(raw.rstrip("fFL")))
    for match in re.finditer(r'val\s+(\w+)\s*:\s*Set<String>\s*=\s*setOf\(([^)]*)\)', text):
        sets[match.group(1)] = set(re.findall(r'"([^"]+)"', match.group(2)))
    return consts, sets


def parse_scope_matrix(text: str) -> dict[str, str]:
    matrix = {}
    pattern = re.compile(
        r'^\s+([A-Z_]+)\("([^"]+)",\s*"([^"]+)",\s*"[^"]+",\s*ScenarioScope\.(\w+)\)', re.M,
    )
    for match in pattern.finditer(text):
        group, key = match.group(2), match.group(3)
        matrix[key if "." in key else f"{group}.{key}"] = match.group(4)
    return matrix


def parse_upstream_consts(text: str) -> dict[str, int]:
    """`const val NAME = 30`（上游单一事实源的整数字面量，按 `对象.常量` 键入表）。"""
    upstream: dict[str, int] = {}
    current = None
    for line in text.splitlines():
        obj = re.match(r"\s*object\s+(\w+)", line)
        if obj:
            current = obj.group(1)
            continue
        const = re.match(r"\s*const\s+val\s+(\w+)\s*=\s*(\d+)", line)
        if const and current:
            upstream[f"{current}.{const.group(1)}"] = int(const.group(2))
    return upstream


def check_s1(root: Path) -> None:
    before = len(errors)
    models = (root / MODELS).read_text(encoding="utf-8")
    consts, sets = parse_kotlin_consts(models)
    for name, expected in MIRROR_CONSTS.items():
        if name not in consts:
            fail(f"S1: ScenarioContractV2 缺少常量 {name}")
        elif consts[name] != expected:
            fail(f"S1: 常量 {name} 三源不同值：Kotlin={consts[name]!r} 门禁镜像={expected!r}")
    # 派生常量形如 `const val X = Obj.CONST`：沿别名追到 SysControlCommands 的字面量
    upstream_path = root / UPSTREAM_FILE
    upstream = parse_upstream_consts(upstream_path.read_text(encoding="utf-8")) if upstream_path.exists() else {}
    aliases = dict(re.findall(r"const\s+val\s+(\w+)\s*=\s*(\w+\.\w+)", models))
    for name, expected in DERIVED_CONSTS.items():
        owner, member = UPSTREAM_ALIASES[name]
        if aliases.get(name) != f"{owner}.{member}":
            fail(f"S1: ScenarioContractV2.{name} 应派生自 {owner}.{member}（实测 {aliases.get(name)!r}）")
        if upstream.get(f"{owner}.{member}") != expected:
            fail(f"S1: 上游常量 {owner}.{member} 与门禁镜像不同值：Kotlin={upstream.get(f'{owner}.{member}')!r} 镜像={expected!r}")
    for name, expected in MIRROR_SETS.items():
        if sets.get(name) != expected:
            fail(f"S1: 枚举 {name} 三源不同值：Kotlin={sorted(sets.get(name, []))} 门禁镜像={sorted(expected)}")
    matrix = parse_scope_matrix(models)
    if matrix != MIRROR_SCOPE:
        diff = {k: (matrix.get(k), MIRROR_SCOPE.get(k)) for k in set(matrix) | set(MIRROR_SCOPE) if matrix.get(k) != MIRROR_SCOPE.get(k)}
        fail(f"S1: 字段作用域矩阵不同值（Kotlin, 门禁镜像）：{diff}")
    pct_scope = {f"{group}.{key}": value for (group, key), value in pct.SC2_SCOPE.items()}
    if pct_scope != MIRROR_SCOPE:
        fail("S1: policy_contract_test 的作用域镜像与本门禁不同值")
    # policy_contract_test 镜像常量同值
    for name, expected in (
        ("SC2_PER_APP_LIMIT", MIRROR_CONSTS["PER_APP_LIMIT"]),
        ("SC2_COOLDOWN_MAX", MIRROR_CONSTS["COOLDOWN_MAX_SEC"]),
        ("SC2_DENSITY_MIN", MIRROR_CONSTS["DENSITY_MIN"]),
        ("SC2_DENSITY_MAX", MIRROR_CONSTS["DENSITY_MAX"]),
        ("SC2_EDGE_MIN", MIRROR_CONSTS["RESOLUTION_MIN_EDGE"]),
        ("SC2_EDGE_MAX", MIRROR_CONSTS["RESOLUTION_MAX_EDGE"]),
        ("SC2_BRIGHTNESS_MIN", MIRROR_CONSTS["BRIGHTNESS_MIN"]),
        ("SC2_BRIGHTNESS_MAX", MIRROR_CONSTS["BRIGHTNESS_MAX"]),
        ("SC2_SCHEMA", MIRROR_CONSTS["SCHEMA"]),
    ):
        if getattr(pct, name, None) != expected:
            fail(f"S1: policy_contract_test.{name} 与本门禁镜像不同值")
    for name, attr in (
        ("PRESETS", "SC2_PRESETS"), ("GAME_MODES", "SC2_GAME_MODES"), ("APP_OPS_MODES", "SC2_APP_OPS_MODES"),
        ("NET_POLICIES", "SC2_NET_POLICIES"), ("DOZE_MODES", "SC2_DOZE_MODES"), ("RESIDENCIES", "SC2_RESIDENCIES"),
        ("INVALIDATORS", "SC2_INVALIDATORS"), ("REFRESH_MODES", "SC2_REFRESH_MODES"),
    ):
        if getattr(pct, attr, None) != MIRROR_SETS[name]:
            fail(f"S1: policy_contract_test.{attr} 与本门禁镜像不同值")
    if len(errors) == before:
        print("[scenario-v2] S1 契约常量 / 枚举 / 作用域矩阵三源同值（Kotlin · 门禁 · policy_contract_test）")


def load_fixture(root: Path):
    path = root / FIXTURE
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as e:
        fail(f"S1: 夹具读取失败 {path} → {e}")
        return None


def validate_fixture(data, where: str) -> list[str]:
    """用 policy_contract_test 的校验器跑夹具，返回新增错误（不污染其全局状态）。"""
    saved = list(pct.errors)
    pct.errors.clear()
    try:
        pct.validate_scenario_v2_profile(data, where)
        return list(pct.errors)
    finally:
        pct.errors[:] = saved


def check_s1_fixture(root: Path) -> list:
    data = load_fixture(root)
    if data is None:
        return []
    before = len(errors)
    profiles = data.get("profiles", []) if isinstance(data, dict) else []
    if not isinstance(profiles, list) or len(profiles) < 5:
        fail("S1: v2 夹具至少 5 份档位（3 内置 + ≥2 自定义）")
        return []
    seen = set()
    for t in profiles:
        tid = t.get("id", "unknown") if isinstance(t, dict) else "unknown"
        for err in validate_fixture(t, f"{FIXTURE}[{tid}]"):
            fail(f"S1: {err}")
        if tid in seen:
            fail(f"S1: 夹具档位 id 重复 → {tid}")
        seen.add(tid)
    if len(errors) == before:
        print(f"[scenario-v2] S1 夹具 {len(profiles)} 份档位通过同一套校验（DC-010 镜像）")
    return profiles


# ── S2 perApp 边界 ──────────────────────────────────────────────────────


def check_s2(profiles: list) -> None:
    before = len(errors)
    total = 0
    kinds = {"session": False, "inherit": False, "per_app_only": False}
    for t in profiles:
        entries = t.get("perApp", [])
        pkgs = [e.get("pkg", "") for e in entries]
        if len(pkgs) > MIRROR_CONSTS["PER_APP_LIMIT"]:
            fail(f"S2: {t.get('id')} perApp 超过 {MIRROR_CONSTS['PER_APP_LIMIT']} 条")
        for pkg in pkgs:
            if "*" in pkg or "?" in pkg or not pct.PACKAGE.match(pkg):
                fail(f"S2: {t.get('id')} perApp 含通配或非法包名 → {pkg!r}")
        if len(pkgs) != len(set(pkgs)):
            fail(f"S2: {t.get('id')} perApp 包名重复")
        for entry in entries:
            total += 1
            if entry.get("inherit"):
                kinds["inherit"] = True
            elif pct._sc2_has_session_override(entry):
                kinds["session"] = True
            else:
                kinds["per_app_only"] = True
    if total < 3 or not all(kinds.values()):
        fail(f"S2: 夹具应含 ≥3 条 perApp 且覆盖三种形态（实测 {kinds}）")
    if len(errors) == before:
        print(f"[scenario-v2] S2 perApp 边界：{total} 条，无通配 / 无重复 / 不超上限，三种形态齐备")


# ── S3 命令面白名单 ─────────────────────────────────────────────────────


def check_s3(root: Path) -> None:
    before = len(errors)
    for rel in UI_FILES:
        path = root / rel
        if not path.exists():
            fail(f"S3: 场景界面文件缺失 → {rel}")
            continue
        if "@Composable" not in path.read_text(encoding="utf-8"):
            fail(f"S3: {rel} 应为 Composable 界面文件（扫描面退化）")
        masked = mask_comments(path.read_text(encoding="utf-8"))
        for lineno, literal in string_literals(masked):
            for pattern, label in WRITE_LITERALS:
                if re.search(pattern, literal):
                    fail(f"S3: {rel}:{lineno} 业务页出现写命令字面量（{label}）→ {literal[:60]!r}（命令只由 ScenarioCommandsV2 产出）")
    for pattern, allowed in NATIVE_WRITE_FILES.items():
        for kt in sorted((root / PKG_DIR).glob("Scenario*.kt")):
            rel = kt.relative_to(root).as_posix()
            if rel == allowed:
                continue
            masked = mask_comments(kt.read_text(encoding="utf-8"))
            for lineno, literal in string_literals(masked):
                if re.search(pattern, literal):
                    fail(f"S3: {rel}:{lineno} 持有 v2 写命令字面量 → {literal[:60]!r}（只允许 {allowed}）")
    if len(errors) == before:
        print("[scenario-v2] S3 命令面白名单：业务页零写命令字面量，v2 写命令只在 ScenarioCommandsV2")


# ── S4 冒称文案红线 ─────────────────────────────────────────────────────


def forbidden_copy_hit(literal: str) -> str | None:
    for pattern, label in FORBIDDEN_COPY:
        if re.search(pattern, literal):
            return label
    return None


def check_s4(root: Path) -> None:
    before = len(errors)
    for kt in sorted((root / PKG_DIR).glob("Scenario*.kt")):
        rel = kt.relative_to(root).as_posix()
        masked = mask_comments(kt.read_text(encoding="utf-8"))
        for lineno, literal in string_literals(masked):
            label = forbidden_copy_hit(literal)
            if label:
                fail(f"S4: {rel}:{lineno} 冒称文案（{label}）→ {literal[:50]!r}")
    honest_blob = "\n".join(
        mask_comments((root / rel).read_text(encoding="utf-8")) for rel in HONEST_UI_FILES if (root / rel).exists()
    )
    for anchor in HONEST_ANCHORS:
        if anchor not in honest_blob:
            fail(f"S4: v2 界面代码缺少诚实锚点「{anchor}」（全局键的单应用能力必须如实标注）")
    if len(errors) == before:
        print("[scenario-v2] S4 冒称文案零命中，诚实锚点齐备（全局键 / 切换应用时改写 / 退出还原）")


# ── S5 守护位一致性 ─────────────────────────────────────────────────────


def check_s5(profiles: list) -> None:
    before = len(errors)
    for t in profiles:
        scope = t.get("effectScope", {})
        invalidated = scope.get("invalidatedBy", []) if isinstance(scope, dict) else []
        if not invalidated:
            fail(f"S5: {t.get('id')} invalidatedBy 为空（声称永不失效 = 撒谎）")
        has_override = any(pct._sc2_has_session_override(e) for e in t.get("perApp", []))
        if has_override and scope.get("needsGuard") is not True:
            fail(f"S5: {t.get('id')} 存在会话覆写但 needsGuard 不为 true")
        if has_override and "FOREGROUND_CHANGE" not in invalidated:
            fail(f"S5: {t.get('id')} 存在会话覆写但 invalidatedBy 缺 FOREGROUND_CHANGE")
    if len(errors) == before:
        print("[scenario-v2] S5 守护位一致性：会话覆写档位 needsGuard=true 且含 FOREGROUND_CHANGE")


# ── S6 迁移桥与信封锚点 ─────────────────────────────────────────────────


def check_s6(root: Path) -> None:
    before = len(errors)
    models = (root / MODELS).read_text(encoding="utf-8")
    for field in ("fromSha256", "toSha256", "migratedAtMs", "sourceSchema"):
        if f"val {field}" not in models:
            fail(f"S6: ScenarioMigrationTicket 缺字段 {field}")
    if "fun fromV1List(" not in models or "fun fromV1(" not in models:
        fail("S6: 迁移桥入口缺失（fromV1 / fromV1List）")
    if MIRROR_CONSTS["EXPORT_SCHEMA"] not in models:
        fail("S6: 导出信封 schema 缺失")
    engine = (root / ENGINE).read_text(encoding="utf-8")
    if "suspend fun restore(" not in engine:
        fail("S6: 会话还原入口缺失（ScenarioEngineV2.restore）")
    if len(errors) == before:
        print("[scenario-v2] S6 迁移票 / 迁移桥 / 导出信封 v2 / 会话还原入口锚点在位")


# ── S7 预览纯度 ─────────────────────────────────────────────────────────


def preview_signature_is_pure(source: str) -> bool:
    """`fun preview(` 的参数表里不得出现网关。"""
    match = re.search(r"fun\s+preview\s*\(", source)
    if match is None:
        return False
    depth, i = 0, match.end() - 1
    while i < len(source):
        if source[i] == "(":
            depth += 1
        elif source[i] == ")":
            depth -= 1
            if depth == 0:
                break
        i += 1
    params = source[match.end():i]
    return "gateway" not in params.lower() and "ShellGateway" not in params


def check_s7(root: Path) -> None:
    before = len(errors)
    planner = (root / PLANNER).read_text(encoding="utf-8")
    if "import com.abyss.tools.core.shell.ShellGateway" in planner:
        fail("S7: ScenarioPlannerV2 不得导入 ShellGateway（预览零下发的结构性保证）")
    if "gateway.exec" in mask_comments(planner):
        fail("S7: ScenarioPlannerV2 出现 gateway.exec 调用")
    if not preview_signature_is_pure(mask_comments(planner)):
        fail("S7: ScenarioPlannerV2.preview 的签名不得接收网关参数")
    if len(errors) == before:
        print("[scenario-v2] S7 预览纯度：preview 签名零网关（AC-001 结构性保证）")


# ── 自测 ───────────────────────────────────────────────────────────────


def self_test() -> int:
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    good = {
        "schema": "abyss-scenario-v2", "id": "demo", "version": "2.0.0", "title": "演示",
        "display": {"refreshRate": {"mode": "auto"}},
        "memory": {"cacheProcesses": "default"},
        "overlay": {"enabled": False}, "perApp": [], "triggers": [],
        "effectScope": {"invalidatedBy": ["REBOOT"], "needsGuard": False},
    }

    def with_entry(**patch):
        entry = {"pkg": "com.example.game", **patch}
        return {**good, "perApp": [entry], "effectScope": {"invalidatedBy": ["REBOOT", "FOREGROUND_CHANGE"], "needsGuard": True}}

    bad = {
        "通配包名": with_entry(display={"refreshRate": {"mode": "fixed", "peakHz": 144}}, pkg="com.*"),
        "重复包名": {**with_entry(), "perApp": [{"pkg": "com.example.game", "memory": {"residency": "active"}},
                                                 {"pkg": "com.example.game", "memory": {"reclaim": True}}]},
        "超 64 条": {**good, "perApp": [{"pkg": f"com.example.app{i}"} for i in range(65)]},
        "minHz 大于 peakHz": {**good, "display": {"refreshRate": {"mode": "range", "minHz": 144, "peakHz": 120}}},
        "全局块写单应用字段": {**good, "memory": {"residency": "active"}},
        "空 invalidatedBy": {**good, "effectScope": {"invalidatedBy": [], "needsGuard": False}},
        "未知键": {**good, "foo": 1},
    }
    for name, profile in bad.items():
        check(f"坏档位被拒：{name}", bool(validate_fixture(profile, "self-test")))
    check("合法档位不误报", not validate_fixture(good, "self-test"))

    # 冒称文案：坏样文必须命中，诚实样文不得误伤
    for sample in (
        "为某个应用单独设置刷新率", "单独调整分辨率", "单应用刷新率", "画质已优化",
        "为应用分配 512 MB", "内存分配 256", "性能提升 30%",
    ):
        check(f"冒称样文命中：{sample}", forbidden_copy_hit(sample) is not None)
    for sample in (
        "刷新率、分辨率、屏幕密度是系统全局键，切换应用时改写，退出还原",
        "不承诺精确内存分配", "已为 3 个应用单独配置", "读回是设置真值而非实际渲染帧率",
        "系统全局键，切换应用时改写，退出还原到全局档，需要前台感知守护",
    ):
        check(f"诚实样文不误伤：{sample[:16]}", forbidden_copy_hit(sample) is None, f"→ {forbidden_copy_hit(sample)}")

    # S3：注释里的写命令字面量不算命令面；字符串里的算
    sample_kt = '''// 说明：不要在页面里写 "settings put system peak_refresh_rate"
val preview = "wm size 1080x2340" // 预览串
val read = "wm size"
'''
    masked = mask_comments(sample_kt)
    hits = [lit for _, lit in string_literals(masked) if any(re.search(p, lit) for p, _ in WRITE_LITERALS)]
    check("命令面：注释里的字面量不计", "settings put system peak_refresh_rate" not in hits)
    check("命令面：字符串里的写命令计入", hits == ["wm size 1080x2340"])
    check("命令面：读命令 wm size 不算写", not any(re.search(p, "wm size") for p, _ in WRITE_LITERALS))

    # S1：常量解析
    snippet = 'const val PER_APP_LIMIT = 64\nconst val SCHEMA = "abyss-scenario-v2"\nval PRESETS: Set<String> = setOf("standard", "sharp")\n'
    consts, sets = parse_kotlin_consts(snippet)
    check("常量解析：整数", consts.get("PER_APP_LIMIT") == 64)
    check("常量解析：字符串", consts.get("SCHEMA") == "abyss-scenario-v2")
    check("枚举解析", sets.get("PRESETS") == {"standard", "sharp"})
    matrix = parse_scope_matrix(
        '    REFRESH_RATE("display", "refreshRate", "刷新率", ScenarioScope.GLOBAL_OVERRIDABLE),\n'
        '    APP_OPS("scheduler", "background.appOps", "后台", ScenarioScope.PER_APP_NATIVE),\n'
        '    OVERLAY("overlay", "enabled", "浮层效果", ScenarioScope.ARCHIVE_ONLY),\n',
    )
    check(
        "作用域矩阵解析",
        matrix == {"display.refreshRate": "GLOBAL_OVERRIDABLE", "background.appOps": "PER_APP_NATIVE", "overlay.enabled": "ARCHIVE_ONLY"},
    )
    upstream = parse_upstream_consts("object A {\n    const val MIN = 30\n}\nobject B {\n    const val MAX = 240\n")
    check("上游常量解析", upstream == {"A.MIN": 30, "B.MAX": 240})

    # S7：带网关的预览签名必须被判红
    check("预览纯度：零网关签名通过", preview_signature_is_pure("fun preview(\n    profile: ScenarioProfileV2,\n    entry: ScenarioPerAppV2? = null,\n): Preview"))
    check("预览纯度：网关参数判红", not preview_signature_is_pure("fun preview(\n    profile: ScenarioProfileV2,\n    gateway: ShellGateway,\n): Preview"))

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— scenario_v2_gate 回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ scenario_v2_gate 坏输入夹具全部符合预期")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="场景引擎 v2 契约与能力边界门禁（N-SCN-002）")
    parser.add_argument("--root", type=Path, default=REPO_ROOT_DEFAULT)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        return self_test()

    for rel in (MODELS, COMMANDS, PLANNER, ENGINE):
        if not (args.root / rel).exists():
            print(f"scenario_v2_gate: 源文件缺失 → {rel}", file=sys.stderr)
            return 2
    check_s1(args.root)
    profiles = check_s1_fixture(args.root)
    check_s2(profiles)
    check_s3(args.root)
    check_s4(args.root)
    check_s5(profiles)
    check_s6(args.root)
    check_s7(args.root)
    if errors:
        print(f"\n[scenario-v2] ✗ {len(errors)} 处违规：", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1
    print("[scenario-v2] ✓ 场景引擎 v2 契约 / 作用域 / perApp / 命令面 / 文案 / 守护位 / 迁移锚点 / 预览纯度全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
