#!/usr/bin/env python3
"""
N-DSG-001 · 伪装策略路由元数据完整性门禁。

把「每条路由必须自报套件 / 可达层 / 所需能力 / 持久性 / 恢复代价」从
代码注释升级为 CI 可执行门禁：

  1. 解析 `DisguiseRoute.kt` 的枚举常量，逐条校验五个必填元数据字段齐全；
  2. 路由名集合必须等于本脚本内嵌的权威清单（改名 / 删除 / 新增漏登记 → 红）；
  3. 每个套件至少一条路由；可达层取值只能是 R / C / P；
  4. 需当次确认的路由（如真断网）必须标 `needsConfirm = true`，其余路由不得误标
     （报告：真断网路由不参与自动降级链，只能被显式锁定）；
  5. 判定内核 `EffectJudgement.kt` 必须保留 fail-closed 哨兵：层 R 的决定性
     证据是 appReadOk、仅配置回读给 CONFIG_WRITTEN_ONLY（防「自洽即满分」回归）。

退出码：0 = 通过；1 = 违规；2 = 运行环境或输入错误。
自测：`python3 tools/route_metadata_lint.py --self-test`（坏输入必须被拒）。
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ROUTE_REL = "core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/DisguiseRoute.kt"
JUDGE_REL = "core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/EffectJudgement.kt"

# 权威路由清单（改名 / 删除 / 新增漏登记即 fail-closed）。
EXPECTED_ROUTES = [
    "BATTERY_DUMPSYS",
    "BATTERY_DEMO",
    "BATTERY_OVERLAY",
    "MODEL_SETTINGS_NAMES",
    "MODEL_SETTINGS_DEEPLINK",
    "MODEL_PROFILE_EXPORT",
    "SIGNAL_CARRIER_CONFIG_SHELL",
    "SIGNAL_CARRIER_CONFIG_DELEGATE",
    "SIGNAL_DEMO_NETWORK",
    "SIGNAL_OVERLAY_ART",
    "SIGNAL_REAL_CONNECTIVITY",
    "LOCATION_TEST_PROVIDER",
    "LOCATION_DEVELOPER_HANDOFF",
    "LOCATION_DEMO_ICON",
]

EXPECTED_SUITES = {"BATTERY", "MODEL", "SIGNAL", "LOCATION"}
VALID_LAYERS = {"R", "C", "P"}

# 需用户当次确认、不参与自动降级链的路由（报告：真断网路由只能被显式锁定）。
CONFIRM_ROUTES = {"SIGNAL_REAL_CONNECTIVITY"}
NEEDS_CONFIRM_RE = re.compile(r"needsConfirm\s*=\s*true")

# 每条路由块必须出现的元数据字段（`<字段> =` 形态）。
REQUIRED_FIELDS = ("suite =", "maxLayer =", "requires =", "persistent =", "recovery =")

ENTRY_RE = re.compile(r"^    ([A-Z][A-Z0-9_]*)\(")
LAYER_VALUE_RE = re.compile(r"maxLayer = EffectLayer\.([A-Z]+)")
SUITE_VALUE_RE = re.compile(r"suite = DisguiseSuite\.([A-Z]+)")

# 判定内核哨兵：层 R 的决定性证据与降级标签必须仍在。
JUDGE_SENTINELS = ("appReadOk", "CONFIG_WRITTEN_ONLY", "EffectLayer.R")


def parse_entries(text: str):
    """解析 DisguiseRoute.kt 枚举常量，返回 (名→块, 错误)。"""
    lines = text.splitlines()
    start = None
    for i, ln in enumerate(lines):
        if ln.startswith("enum class DisguiseRoute("):
            for j in range(i, len(lines)):
                if lines[j].strip() == ") {":
                    start = j + 1
                    break
            break
    if start is None:
        return None, "未找到 `enum class DisguiseRoute(` 主体起始（` ) {` 标记）"

    end = None
    for k in range(start, len(lines)):
        if lines[k].rstrip() == "    ;":
            end = k
            break
    if end is None:
        return None, "未找到枚举常量终止标记 `    ;`"

    body = lines[start:end]
    starts = [i for i, ln in enumerate(body) if ENTRY_RE.match(ln)]
    if not starts:
        return None, "枚举体内未发现任何常量条目"

    entries: dict[str, str] = {}
    for idx, s in enumerate(starts):
        e = starts[idx + 1] if idx + 1 < len(starts) else len(body)
        name = ENTRY_RE.match(body[s]).group(1)
        entries[name] = "\n".join(body[s:e])
    return entries, None


def check_route_source(text: str) -> list[str]:
    problems: list[str] = []
    entries, err = parse_entries(text)
    if err:
        return [err]

    names = list(entries.keys())
    if names != EXPECTED_ROUTES:
        missing = [n for n in EXPECTED_ROUTES if n not in entries]
        extra = [n for n in names if n not in EXPECTED_ROUTES]
        if missing:
            problems.append(f"权威路由缺失（未登记或改名）：{missing}")
        if extra:
            problems.append(f"新增路由未登记到门禁权威清单：{extra}")
        if not missing and not extra:
            problems.append(f"路由顺序与权威清单不一致：{names}")

    for name, block in entries.items():
        for field in REQUIRED_FIELDS:
            if field not in block:
                problems.append(f"路由 {name} 缺元数据字段 `{field}`")
        m = LAYER_VALUE_RE.search(block)
        if not m:
            problems.append(f"路由 {name} 的 maxLayer 未写 `EffectLayer.<层>`")
        elif m.group(1) not in VALID_LAYERS:
            problems.append(f"路由 {name} 的 maxLayer 非法：{m.group(1)}")
        s = SUITE_VALUE_RE.search(block)
        if not s:
            problems.append(f"路由 {name} 缺 `suite = DisguiseSuite.<套件>`")
        elif s.group(1) not in EXPECTED_SUITES:
            problems.append(f"路由 {name} 的套件非法：{s.group(1)}")
        marked = bool(NEEDS_CONFIRM_RE.search(block))
        if name in CONFIRM_ROUTES and not marked:
            problems.append(
                f"需当次确认路由 {name} 缺 `needsConfirm = true`（真断网路由不得进自动降级链）")
        if name not in CONFIRM_ROUTES and marked:
            problems.append(f"路由 {name} 误标 `needsConfirm = true`（未登记为需确认路由）")

    for suite in EXPECTED_SUITES:
        if not any(SUITE_VALUE_RE.search(b) and SUITE_VALUE_RE.search(b).group(1) == suite
                   for b in entries.values()):
            problems.append(f"套件 {suite} 没有任何路由")
    return problems


def check_judge_source(text: str) -> list[str]:
    problems: list[str] = []
    for sentinel in JUDGE_SENTINELS:
        if sentinel not in text:
            problems.append(f"判定内核缺 fail-closed 哨兵 `{sentinel}`")
    return problems


GOOD_JUDGE = "EffectLayer.R -> evidence.appReadOk ... EffectVerdict.CONFIG_WRITTEN_ONLY"


def _good_route_source() -> str:
    """按权威清单生成一份「字段齐全」的合法样例（14 条，四套件齐）。"""
    lines = [
        "enum class DisguiseRoute(",
        "    val suite: DisguiseSuite,",
        "    val maxLayer: EffectLayer,",
        ") {",
    ]
    for name in EXPECTED_ROUTES:
        suite = name.split("_")[0]
        block = [
            f"    {name}(",
            f"        suite = DisguiseSuite.{suite},",
            "        maxLayer = EffectLayer.R,",
            "        requires = setOf(Capability.SHIZUKU_SHELL),",
            "        persistent = false,",
            "        recovery = RecoveryKind.REVERSIBLE_WRITE,",
        ]
        if name in CONFIRM_ROUTES:
            block.append("        needsConfirm = true,")
        block.append("    ),")
        lines += block
    lines += ["    ;", "}"]
    return "\n".join(lines) + "\n"


def self_test() -> int:
    print("== route_metadata_lint 自测 ==")
    ok = True

    good = _good_route_source()

    # 好输入不许误报
    if check_route_source(good):
        print(f"  [✗] 合法样例被误报：{check_route_source(good)[0]}")
        ok = False
    else:
        print("  [✓] 合法样例零误报")

    bad_cases = [
        ("缺元数据字段", check_route_source(good.replace("        maxLayer = EffectLayer.R,\n", "", 1)),
         "缺元数据字段"),
        ("非法可达层", check_route_source(good.replace("EffectLayer.R", "EffectLayer.X", 1)),
         "maxLayer 非法"),
        ("非法套件", check_route_source(good.replace("DisguiseSuite.BATTERY", "DisguiseSuite.CAMERA", 1)),
         "套件非法"),
        ("套件无路由", check_route_source(good.replace("DisguiseSuite.LOCATION", "DisguiseSuite.MODEL")),
         "没有任何路由"),
        ("路由改名未登记", check_route_source(good.replace("    LOCATION_TEST_PROVIDER(", "    LOCATION_PROBE_X(", 1)),
         "权威路由"),
        ("需确认路由漏标", check_route_source(good.replace("        needsConfirm = true,\n", "", 1)),
         "needsConfirm"),
        ("普通路由误标", check_route_source(good.replace(
            "        recovery = RecoveryKind.REVERSIBLE_WRITE,\n",
            "        recovery = RecoveryKind.REVERSIBLE_WRITE,\n        needsConfirm = true,\n", 1)),
         "误标"),
        ("判定内核缺哨兵", check_judge_source("public fun judge() {}"), "appReadOk"),
        ("空源拒收", check_route_source(""), "主体起始"),
    ]
    for label, probs, needle in bad_cases:
        hit = any(needle in p for p in probs)
        mark = "✓" if hit else "✗"
        if not hit:
            ok = False
        tip = probs[0] if probs else "未拒（规则失灵）"
        print(f"  [{mark}] {label} → 拒（{tip}…）")

    if check_judge_source(GOOD_JUDGE):
        print("  [✗] 合法判定哨兵被误报")
        ok = False
    else:
        print("  [✓] 合法判定哨兵零误报")

    print(f"[route-metadata-lint] 自测{'全部通过' if ok else '存在失败'}")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser(description="N-DSG-001 伪装策略路由元数据完整性门禁")
    ap.add_argument("--self-test", action="store_true", help="跑内置自测")
    ap.add_argument("--root", default=".", help="仓库根目录")
    args = ap.parse_args()

    if args.self_test:
        return self_test()

    root = Path(args.root).resolve()
    route_file = root / ROUTE_REL
    judge_file = root / JUDGE_REL
    problems: list[str] = []

    if not route_file.is_file():
        print(f"✗ 路由内核缺失：{ROUTE_REL} —— 门禁无法工作，fail-closed 拒绝", file=sys.stderr)
        return 2
    if not judge_file.is_file():
        print(f"✗ 判定内核缺失：{JUDGE_REL} —— 门禁无法工作，fail-closed 拒绝", file=sys.stderr)
        return 2

    problems += check_route_source(route_file.read_text(encoding="utf-8"))
    problems += check_judge_source(judge_file.read_text(encoding="utf-8"))

    if problems:
        print("[route-metadata-lint] ✗ 路由元数据 / 判定内核哨兵违规：", file=sys.stderr)
        for p in problems:
            print(f"  · {p}", file=sys.stderr)
        return 1

    print(f"[route-metadata-lint] ✓ {len(EXPECTED_ROUTES)} 条路由元数据齐全，"
          f"套件分组完整，需确认标记就位，判定内核 fail-closed 哨兵在位")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
