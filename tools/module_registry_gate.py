#!/usr/bin/env python3
"""module_registry_gate.py —— 模块登记三方一致门禁（N-ENG-012 · 审查批次第 33 步）。

为什么需要它（代码审查 R-01 / D2-02 的口径化收口）：
  模块清单有三处事实表达 —— settings.gradle.kts 的 include、README「模块地图」
  的总数句、以及磁盘上的模块目录。审查发现历史快照间已出现过 40 ↔ 61 的口径
  漂移（网页旧 README vs 本地 main），虽然当轮判定「无漂移」，但口径核对靠人肉
  —— 本门禁把它变成 CI 断言：三处不一致即红，README 加一句「N 个 Gradle 模块」
  却忘了 include（或反之）从此不可能静默发生。

规则（fail-closed）：
  M1 include 行形态 —— 每行恰一个模块：include(":g:name")，可带行尾注释。
     多模块同括号（include(":a", ":b")）等异形一律拒 —— 不是刁难，是让本门禁
     的解析口径可判定（登记口径写进 N-ENG-012）。
  M2 编号唯一 —— 同一模块重复 include 即红。
  M3 目录存在 —— 每个映射目录（:a:b → a/b）必须存在且有 build.gradle.kts。
  M4 README 总数句 —— README.md 必须恰出现一次「N 个 Gradle 模块」，且
     N == include 数 + ROOT_PROJECT_ALLOWANCE（根工程不计 include 的显式口径，
     审查 R-01 判定「61 = 60 include + 1 根工程」即此常量的出处）。
     找不到总数句同样红 —— 无法核对就是失败，不静默放行。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
用法：
  python3 tools/module_registry_gate.py             # 校验（local_gate 第 33 步）
  python3 tools/module_registry_gate.py --self-test # 门禁自测（坏输入必须被拒）
  python3 tools/module_registry_gate.py --root DIR  # 指定其它仓库根（自测/调试）
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SETTINGS_REL = "settings.gradle.kts"
README_REL = "README.md"

# R-01 口径：README 总数把根工程计入、settings.gradle.kts 不计 —— 差值 1 是
# 显式登记的口径常量，不是魔法数字。升降口径必须与 N-ENG-012 §4 同批。
ROOT_PROJECT_ALLOWANCE = 1

# M1：include 行唯一合法形态（行尾 // 职责注释允许，与现有 60 行全量一致）。
RE_INCLUDE = re.compile(r'^include\("(:[^":]+(?::[^":]+)*)"\)(\s*//.*)?$')
# M4：README 模块地图的总数句（「61 个 Gradle 模块（settings.gradle.kts 单一登记处）」）。
RE_README_COUNT = re.compile(r"(\d+)\s*个 Gradle 模块")


def module_to_dir(module: str) -> str:
    """:group:name → group/name（settings 登记形态 → 磁盘目录形态）。"""
    return module.lstrip(":").replace(":", "/")


def parse_settings(text: str) -> tuple[list[str], list[str]]:
    """解析 settings.gradle.kts → (模块列表, 错误列表)。fail-closed：异形即错。"""
    modules: list[str] = []
    errors: list[str] = []
    for no, raw in enumerate(text.splitlines(), 1):
        line = raw.strip()
        if not line or line.startswith("//"):
            continue
        if "include(" not in line:
            continue
        m = RE_INCLUDE.match(line)
        if not m:
            hint = 'include(":g:name")'
            errors.append(
                f"M1 settings.gradle.kts:{no} include 行形态不合法"
                f"（须为单模块 {hint}，可带行尾注释）：{line[:80]}"
            )
            continue
        modules.append(m.group(1))
    return modules, errors


def check(root: Path) -> tuple[list[str], int]:
    """纯函数：返回 (违规列表, 模块数)。空列表 = 通过。"""
    violations: list[str] = []
    settings_path = root / SETTINGS_REL
    readme_path = root / README_REL
    if not settings_path.is_file():
        return [f"M3 {SETTINGS_REL} 不存在 —— 无法核对模块登记（fail-closed）"], 0
    modules, errors = parse_settings(settings_path.read_text(encoding="utf-8"))
    violations.extend(errors)

    seen: set[str] = set()
    for module in modules:
        if module in seen:
            violations.append(f"M2 模块重复 include：{module}")
            continue
        seen.add(module)
        mod_dir = root / module_to_dir(module)
        if not mod_dir.is_dir():
            violations.append(f"M3 模块目录不存在：{module} → {module_to_dir(module)}/")
        elif not (mod_dir / "build.gradle.kts").is_file():
            violations.append(f"M3 模块缺 build.gradle.kts：{module_to_dir(module)}/build.gradle.kts")

    if not readme_path.is_file():
        violations.append(f"M4 {README_REL} 不存在 —— 模块总数句无法核对（fail-closed）")
        return violations, len(modules)
    readme_text = readme_path.read_text(encoding="utf-8")
    counts = RE_README_COUNT.findall(readme_text)
    if not counts:
        violations.append("M4 README 未出现「N 个 Gradle 模块」总数句 —— 口径无法核对（fail-closed）")
    else:
        if len(counts) > 1:
            violations.append(f"M4 README 总数句出现 {len(counts)} 次 —— 口径唯一事实源要求恰一处")
        expected = len(modules) + ROOT_PROJECT_ALLOWANCE
        got = int(counts[0])
        if got != expected:
            violations.append(
                f"M4 README 总数 {got} ≠ include {len(modules)} + 根工程 {ROOT_PROJECT_ALLOWANCE}"
                f"（口径：总数句计入根工程，settings 不计 —— 见 N-ENG-012 §4）"
            )
    return violations, len(modules)


def main() -> int:
    ap = argparse.ArgumentParser(description="N-ENG-012 模块登记三方一致门禁")
    ap.add_argument("--self-test", action="store_true", help="跑内置自测（坏输入必须被拒）")
    ap.add_argument("--root", default=str(ROOT), help="仓库根目录")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    violations, module_count = check(Path(args.root).resolve())
    if violations:
        print(f"[module-registry] ✗ {len(violations)} 处模块登记不一致：", file=sys.stderr)
        for v in violations:
            print(f"  - {v}", file=sys.stderr)
        return 1
    print(
        f"[module-registry] ✓ 通过：{module_count} 个 include 与磁盘目录一致，"
        f"README 总数 = {module_count} + {ROOT_PROJECT_ALLOWANCE}（根工程口径）"
    )
    return 0


def self_test() -> int:
    """门禁自测：每条规则一个「必须报」+ 一个「不许报」夹具（N-ENG-012 纪律）。"""
    failed = 0

    def build(td: str, settings: str, readme: str, dirs: list[str]) -> Path:
        root = Path(td)
        (root / SETTINGS_REL).write_text(settings, encoding="utf-8")
        if readme is not None:
            (root / README_REL).write_text(readme, encoding="utf-8")
        for d in dirs:
            (root / d).mkdir(parents=True, exist_ok=True)
            (root / d / "build.gradle.kts").write_text("// stub\n", encoding="utf-8")
        return root

    cases: list[tuple[str, str, str | None, list[str], list[str]]] = [
        # (说明, settings, readme, 目录, 期望命中的规则前缀)
        (
            "三方一致（1 include + 根工程口径 = 2）",
            'include(":core:common") // 纯 Kotlin\n',
            "## 模块地图\n\n2 个 Gradle 模块（`settings.gradle.kts` 单一登记处）：\n",
            ["core/common"],
            [],
        ),
        (
            "M4 总数漂移（README 少计）",
            'include(":core:common")\n',
            "1 个 Gradle 模块：\n",
            ["core/common"],
            ["M4"],
        ),
        (
            "M4 缺总数句（无法核对 → fail-closed）",
            'include(":core:common")\n',
            "## 模块地图\n",
            ["core/common"],
            ["M4"],
        ),
        (
            "M4 总数句多处出现（口径不唯一）",
            'include(":core:common")\n',
            "2 个 Gradle 模块\n另文提到 2 个 Gradle 模块\n",
            ["core/common"],
            ["M4"],
        ),
        (
            "M2 重复 include",
            'include(":core:common")\ninclude(":core:common")\n',
            "3 个 Gradle 模块：\n",
            ["core/common"],
            ["M2"],
        ),
        (
            "M3 目录缺失",
            'include(":core:update")\n',
            "2 个 Gradle 模块：\n",
            [],
            ["M3"],
        ),
        (
            "M1 多模块同括号（异形 include）",
            'include(":core:common", ":core:update")\n',
            "3 个 Gradle 模块：\n",
            ["core/common", "core/update"],
            ["M1"],
        ),
        (
            "settings 缺失（无法核对即失败）",
            'include(":core:common")\n',
            "2 个 Gradle 模块：\n",
            ["core/common"],
            ["M3"],
        ),
    ]
    for name, settings, readme, dirs, expect in cases:
        with tempfile.TemporaryDirectory() as td:
            root = build(td, settings, readme, dirs)
            if name.startswith("settings 缺失"):
                (root / SETTINGS_REL).unlink()
            violations, _ = check(root)
            hit = sorted({v.split()[0] for v in violations})
            want = sorted(set(expect))
            ok = (not want and not violations) or all(
                any(v.startswith(w) for v in violations) for w in want
            )
            mark = "✓" if ok else "✗"
            if not ok:
                failed += 1
            print(f"  [{mark}] {name} → {hit or '通过'}（期望 {want or '通过'}）")

    print(f"[module-registry] 自测{'全部通过' if not failed else f'{failed} 例失败'}")
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
