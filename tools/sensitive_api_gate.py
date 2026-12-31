#!/usr/bin/env python3
"""sensitive_api_gate.py —— 安全路径新增行敏感 API 理由门禁（N-ENG-012 · 审查批次第 5 项）。

为什么需要它（代码审查 R-04 / R-07 / D1-04 / D1-13 / D5-07）：
  主源码 runCatching/getOrNull 2,139 处、!! 94 处、@Suppress 118 处 —— 存量按
  审查逐簇复核，不在本门禁范围（存量零影响）；本门禁只拦「新增」：安全路径上
  新写一个非空断言 / 抑制 / 吞没，必须当场留下「为什么」的注释 —— 理由缺失
  即红灯。与 pr_guard.py 同为 PR-diff 红线扫描（只看 + 行），坏输入不会被存量
  债务淹没，好写法（带决策注释）零摩擦。

规则（新增行、.kt、以下安全路径）：
  路径面 —— core/*/src/main / app/src/main / plugin-sdk/*/src/main（审查 P0
     信任链与执行内核所在地；feature UI 层不在扫描面，避免把 Compose 常规
     写法全部拦下）。
  SA-1 非空断言  —— `!!`（不含 !== / != / <= / >= 形态）：契约前置必须在注释里
     说清（D1-13「靠 !! 掩盖可空契约」是审查点名的反模式）。
  SA-2 编译抑制  —— `@Suppress(`：DEPRECATION 须带 API 级别理由等（D1-13）。
  SA-3 吞没族    —— `runCatching(` / `.getOrNull()`：坏输入静默降级成成功与
     fail-closed 纪律冲突（D1-04），仅「可选能力探测失败」类允许，且需注释。
  理由形态 —— 新增行同行 `//` 注释，或紧邻（≤3 行内、无代码行隔开）的前置
     注释行，注释内容 ≥ 6 个非空白字符 —— 「// ok」不算理由。

边界（诚实声明）：
  · 只扫 PR 新增行，存量 2,139 处吞没 / 94 处 !! 不受影响（审查另行逐簇复核）；
  · 字符串字面量里的 "!!" 会被要求注释 —— 安全路径上宁可误报，注释一行即可豁免；
  · 本脚本自身可被 PR 修改，属仓库侧纪律工具边界（与 pr_guard.py 同款）。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
用法（与 pr_guard.py 同款双入口）：
  BASE_SHA=... HEAD_SHA=... python3 tools/sensitive_api_gate.py   # CI（PR 事件）
  git diff --unified=0 main...HEAD | python3 tools/sensitive_api_gate.py --diff
  python3 tools/sensitive_api_gate.py --self-test
"""

from __future__ import annotations

import os
import re
import subprocess
import sys

# ── 路径面与模式 ───────────────────────────────────────────────────────────
RE_SECURITY_PATH = re.compile(
    r"^(?:core/[^/]+|app|plugin-sdk/[^/]+)/src/main/.*\.kt$"
)
# `!!` 但排除 !== / != / <= / >= 家族（(?<!…) 负向后顾 + (?!=) 负向前顾）
RE_BANG = re.compile(r"(?<![!=<>])!!(?![=])")
RE_SUPPRESS = re.compile(r"@Suppress\s*\(")
RE_SWALLOW = re.compile(r"\brunCatching\s*\(|\.\s*getOrNull\s*\(")
RE_LINE_COMMENT = re.compile(r"//")

RULES = [
    ("SA-1", RE_BANG, "非空断言 !! 需理由注释（D1-13：禁止靠 !! 掩盖可空契约 —— 前置不变量请写明）"),
    ("SA-2", RE_SUPPRESS, "@Suppress 需理由注释（D1-13：DEPRECATION 须带 API 级别原因等）"),
    ("SA-3", RE_SWALLOW, "runCatching / getOrNull 需理由注释（D1-04：仅「可选能力探测失败」类允许吞没，且须说明为什么安全）"),
]

REASON_MIN_CHARS = 6


def is_comment(code: str) -> bool:
    s = code.lstrip()
    return s.startswith(("//", "/*", "*", "*/"))


def comment_weight(text: str) -> int:
    """注释正文的非空白字符数（< 6 视为没有说出理由）。"""
    return len(re.sub(r"\s", "", text))


def same_line_reason(code: str) -> bool:
    m = RE_LINE_COMMENT.search(code)
    if not m:
        return False
    return comment_weight(code[m.end():]) >= REASON_MIN_CHARS


def lookback_reason(added: list[tuple[str, int, str]], idx: int) -> bool:
    """紧邻前置注释（≤3 行、同一 hunk 连续新增行、代码行隔断即失效）。"""
    path, ln, _ = added[idx]
    for j in range(idx - 1, max(idx - 4, -1), -1):
        p2, ln2, c2 = added[j]
        if p2 != path or ln2 != ln - (idx - j):
            break  # 跨文件 / 跨 hunk：不猜
        s = c2.strip()
        if not s:
            continue
        if is_comment(c2):
            if comment_weight(s.lstrip("/")) >= REASON_MIN_CHARS:
                return True
            return False  # 注释行在但没说出理由 —— 不再向更早行外推
        return False  # 代码行挡在注释与敏感行之间：理由不成立
    return False


def scan_added_lines(diff_text: str) -> list[tuple[str, str]]:
    """unified diff → 违规列表 [(annotation, 说明)]（与 pr_guard 同款解析器）。"""
    added: list[tuple[str, int, str]] = []
    path = None
    new_line = 0
    for line in diff_text.splitlines():
        if line.startswith("diff --git "):
            rest = line[len("diff --git "):]
            idx = rest.rfind(" b/")
            path = rest[idx + 3:] if idx != -1 else None
        elif line.startswith("@@"):
            m = re.match(r"@@ -\d+(?:,\d+)? \+(\d+)", line)
            new_line = int(m.group(1)) if m else 0
        elif line.startswith("\\"):
            continue
        elif path is None:
            continue
        elif line.startswith("+") and not line.startswith("+++"):
            added.append((path, new_line, line[1:]))
            new_line += 1
        elif line.startswith("-") and not line.startswith("---"):
            continue
        else:
            new_line += 1

    violations: list[tuple[str, str]] = []
    for i, (p, ln, code) in enumerate(added):
        if not RE_SECURITY_PATH.match(p) or is_comment(code):
            continue
        for rule_id, pat, hint in RULES:
            if not pat.search(code):
                continue
            if same_line_reason(code) or lookback_reason(added, i):
                continue
            sample = code.strip()[:80]
            violations.append(
                (f"::error file={p},line={ln}::[sensitive-api {rule_id}] {hint} 样例:{sample}")
            )
    return violations


def self_test() -> int:
    """规则回归：每条「必须报」+「不许报」，含路径面与紧邻注释边界。"""
    diff_good = (
        "diff --git a/core/common/src/main/kotlin/com/abyss/tools/core/common/A.kt"
        " b/core/common/src/main/kotlin/com/abyss/tools/core/common/A.kt\n"
        "@@ -1,3 +1,8 @@\n"
        " context\n"
        "+// 理由：可选能力探测失败不影响主流程，走降级文案\n"
        "+val probe = runCatching { readFlag() }.getOrNull()\n"
        "+// 理由：Flags 形态 API 33+ 才有，全版本可用故抑制\n"
        "+@Suppress(\"DEPRECATION\")\n"
        "+val pinned = channel.route!! // 理由：ChannelPolicy 校验后非空（DC-010 契约）\n"
        "+val other = runCatching { x }.getOrNull() // 理由：探测面，失败走默认\n"
        " context\n"
    )
    diff_bad = (
        "diff --git a/core/anur/src/main/kotlin/com/abyss/tools/core/anur/B.kt"
        " b/core/anur/src/main/kotlin/com/abyss/tools/core/anur/B.kt\n"
        "@@ -1,2 +1,6 @@\n"
        " context\n"
        "+val pinned = manifest.route!!\n"
        "+@Suppress(\"DEPRECATION\")\n"
        "+val v = runCatching { probe() }.getOrNull()\n"
        "+// ok\n"
        "+val w = runCatching { probe2() }.getOrNull()\n"
        "+// 理由：解释的是上面的语句\n"
        "+val a = 1\n"
        "+val u = read()!!\n"
        " context\n"
    )
    diff_outside = (
        "diff --git a/feature/settings/src/main/kotlin/com/abyss/tools/feature/settings/S.kt"
        " b/feature/settings/src/main/kotlin/com/abyss/tools/feature/settings/S.kt\n"
        "@@ -1,2 +1,4 @@\n"
        " context\n"
        "+val x = foo!!\n"
        "+val y = runCatching { bar }.getOrNull()\n"
        "+@Suppress(\"DEPRECATION\")\n"
        " context\n"
    )
    diff_test = (
        "diff --git a/core/update/src/test/kotlin/T.kt b/core/update/src/test/kotlin/T.kt\n"
        "@@ -1,2 +1,4 @@\n"
        " context\n"
        "+val entry = manifest.sessionFace()!!.entry\n"
        "+val load = rt.load(ready.pkg.text(entry)!!, entry)\n"
        " context\n"
    )
    cases = [
        ("安全路径带理由（同行 + 紧邻前置）→ 放行", diff_good, 0),
        ("安全路径无理由（裸 !! / 裸 @Suppress / 裸吞没 / //ok 不算 / 代码行隔断）→ 5 处报", diff_bad, 5),
        ("feature 路径不在扫描面 → 放行", diff_outside, 0),
        ("测试源集不在扫描面 → 放行", diff_test, 0),
    ]
    failed = 0
    for name, diff_text, expect in cases:
        got = scan_added_lines(diff_text)
        ok = len(got) == expect and all(
            (expect == 0) or v.startswith("::error file=") for v in got
        )
        mark = "✓" if ok else "✗"
        if not ok:
            failed += 1
            print(f"  [{mark}] {name} → 实际 {len(got)} 处（期望 {expect}）", file=sys.stderr)
            for v in got:
                print(f"      {v}", file=sys.stderr)
        else:
            print(f"  [{mark}] {name} → {len(got)} 处（期望 {expect}）")

    # 模式级微夹具：只测「命中 / 不命中」，理由逻辑由上面 diff 级用例覆盖
    micro = [
        ("if (a != b) return", None),
        ("if (a !== b) return", None),
        ("if (a <= b) return", None),
        ("x!!", "SA-1"),
        ("@Suppress(\"DEPRECATION\")", "SA-2"),
        ("runCatching { probe() }.getOrNull()", "SA-3"),
    ]
    for code, expect in micro:
        hits = [rid for rid, pat, _ in RULES if pat.search(code)]
        ok = (expect in hits) if expect else not hits
        mark = "✓" if ok else "✗"
        if not ok:
            failed += 1
            print(f"  [{mark}] 微夹具 {code!r} → 实际 {hits}（期望 {expect}）", file=sys.stderr)
        else:
            print(f"  [{mark}] 微夹具 {code!r} → {hits or '无命中'}")

    print(f"[sensitive-api] 自测{'全部通过' if not failed else f'{failed} 例失败'}")
    return 0 if not failed else 1


def main(argv: list[str]) -> int:
    if "--self-test" in argv:
        return self_test()

    base, head = os.environ.get("BASE_SHA", ""), os.environ.get("HEAD_SHA", "")
    if "--diff" in argv:
        diff_text = sys.stdin.read()
    elif base and head:
        r = subprocess.run(["git", "diff", "--unified=0", base, head],
                            capture_output=True, text=True)
        if r.returncode != 0:
            print(f"::error::git diff 失败：{r.stderr[:200]}", file=sys.stderr)
            return 2
        diff_text = r.stdout
    else:
        print(__doc__)
        return 2

    violations = scan_added_lines(diff_text)
    if violations:
        print(f"[sensitive-api] ✗ {len(violations)} 处安全路径新增行缺理由：", file=sys.stderr)
        for v in violations:
            print(v)
        return 1
    print("[sensitive-api] ✓ PR 新增行敏感 API 扫描通过（安全路径新增 !! / @Suppress / 吞没均带理由）")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
