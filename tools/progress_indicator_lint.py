#!/usr/bin/env python3
"""N-UPD-005 · P0 进度条 stop indicator 防回潮门禁（local_gate [18/18]）。

背景（material3 1.5.0 实证，源码 ProgressIndicator.kt / WavyProgressIndicator.kt）：
  确定态（带 progress）进度条默认在轨道末端绘制 stop indicator 小圆点：
    - LinearProgressIndicator：drawStopIndicator: DrawScope.() -> Unit 默认
      drawStopIndicator(stopSize = LinearTrackStopIndicatorSize, ...)；
    - LinearWavyProgressIndicator：stopSize: Dp 默认
      WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize。
  本仓全量下载类进度条经 core:designsystem 封装（AbyssProgress.kt）显式
  关闭（drawStopIndicator = {} / stopSize = 0.dp）—— 末端小点根治
  （N-UPD-005 §5.5，一处收口全仓生效）。

规则（fail-closed）：
  扫描 feature/** 与 app/** 的 .kt 源：任何**确定态**（含 progress 参数
  或首参为 lambda 字面量）的 LinearProgressIndicator / LinearWavyProgressIndicator
  裸调（未显式带 drawStopIndicator / stopSize 参数）即红 —— 必须改走
  core:designsystem 封装（AbyssWavyProgress / AbyssLoadingIndicator），
  或在封装层显式关闭 stop 参数。

  不定态调用（无 progress 参数）无 stop indicator（material3 1.5.0 不定态
  重载无 stopSize / drawStopIndicator 参数），不违约。

  豁免面：core:designsystem（组件封装层，AbyssProgress.kt 显式关闭即
  本门禁的存在前提）；行级豁免标记 `// progress-lint: allow <理由>`
  （同一行或调用块内任一行出现即豁免，理由必填）。

带 --self-test：坏输入夹具（确定态裸调两种形态 / 行级豁免 / 不定态 /
字符串与注释里的假命中）必须逐例正确判定 —— 规则失灵与规则通过可区分
（自动纳入 local_gate [7/17] 自测基线）。

用法：python3 tools/progress_indicator_lint.py（违约时 exit 1）
"""

from __future__ import annotations

import re
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# 扫描面（N-UPD-005 §5.5）：业务页与宿主壳；core:designsystem 是封装层豁免面。
SCAN_ROOTS = ("feature", "app")

SYMBOLS = ("LinearWavyProgressIndicator", "LinearProgressIndicator")
# 确定态判据：显式 progress = 参数，或首参为 lambda 字面量（determinate 重载
# 的 progress 恒为第一个位置参数）。
DETERMINISTIC_NAMED = re.compile(r"\bprogress\s*=")
EXEMPT_MARKER = "progress-lint: allow"


def fail(msg: str) -> None:
    print(f"::error file=tools/progress_indicator_lint.py::progress_indicator_lint: {msg}")
    print(f"[progress-lint] ✗ {msg}", file=sys.stderr)
    FAILURES.append(msg)


FAILURES: list[str] = []


def strip_noise(line: str) -> str:
    """剥行注释与双引号字符串（假命中防线：注释 / 文案里出现组件名不算调用）。

    三引号原始字符串按普通行处理（本门禁扫描的组件调用不会出现在原始
    字符串语义内；误剥只可能造成漏报方向，由 --self-test 的字符串夹具钉住
    常见形态）。
    """
    out = []
    in_str = False
    i, n = 0, len(line)
    while i < n:
        ch = line[i]
        if in_str:
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                in_str = False
            i += 1
            continue
        if ch == '"':
            in_str = True
            out.append(" ")
            i += 1
            continue
        if ch == "/" and i + 1 < n and line[i + 1] == "/":
            break  # 行注释：其后全部忽略（豁免标记在原文行上检查）
        out.append(ch)
        i += 1
    return "".join(out)


def extract_call(text: str, open_paren_idx: int) -> tuple[str, int]:
    """从 '(' 起提取平衡括号的调用实参文本，返回 (args_text, end_idx)。"""
    depth = 0
    i = open_paren_idx
    n = len(text)
    in_str = False
    in_raw = False
    while i < n:
        ch = text[i]
        if in_raw:
            if text.startswith('"""', i):
                in_raw = False
                i += 3
                continue
            i += 1
            continue
        if in_str:
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                in_str = False
            i += 1
            continue
        if text.startswith('"""', i):
            in_raw = True
            i += 3
            continue
        if ch == '"':
            in_str = True
            i += 1
            continue
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return text[open_paren_idx + 1 : i], i
        i += 1
    # 未闭合（词法异常）：返回剩余文本，由调用方按裸文本判定
    return text[open_paren_idx + 1 :], n


def check_file(path: Path, rel: str) -> None:
    raw = path.read_text(encoding="utf-8")
    lines = raw.splitlines()
    # 预处理：剥注释与字符串后拼接（保留换行结构 → 行号可回溯）
    stripped_lines = [strip_noise(line) for line in lines]
    stripped = "\n".join(stripped_lines)
    line_starts = [0]
    for line in stripped_lines:
        line_starts.append(line_starts[-1] + len(line) + 1)

    def line_of(offset: int) -> int:
        lo, hi = 0, len(line_starts) - 1
        while lo < hi:
            mid = (lo + hi + 1) // 2
            if line_starts[mid] <= offset:
                lo = mid
            else:
                hi = mid - 1
        return lo + 1  # 1 基行号

    for symbol in SYMBOLS:
        for m in re.finditer(re.escape(symbol) + r"\s*\(", stripped):
            call_line = line_of(m.start())
            args, _end = extract_call(stripped, m.end() - 1)
            # 确定态判据
            is_determinate = bool(DETERMINISTIC_NAMED.search(args)) or args.lstrip().startswith("{")
            if not is_determinate:
                continue  # 不定态无 stop indicator，不违约
            # 显式关闭判据
            has_stop_param = ("stopSize" in args) or ("drawStopIndicator" in args)
            if has_stop_param:
                continue
            # 行级豁免（标记可在调用起始行或调用块内任一行）
            block = "\n".join(lines[call_line - 1 : call_line - 1 + args.count("\n") + 2])
            if EXEMPT_MARKER in block:
                continue
            fail(
                f"{rel}:{call_line}: 确定态 {symbol} 未显式关闭 stop indicator"
                "（缺 drawStopIndicator / stopSize 参数）—— N-UPD-005 P0"
                "禁令：改用 core:designsystem 封装（AbyssWavyProgress / "
                "AbyssLoadingIndicator），或在封装层显式关闭；确有例外用"
                f" `// {EXEMPT_MARKER}: <理由>` 行级豁免"
            )


def scan_tree(root: Path) -> list[str]:
    global FAILURES
    FAILURES = []
    for scope in SCAN_ROOTS:
        base = root / scope
        if not base.exists():
            continue
        for path in sorted(base.rglob("*.kt")):
            rel = str(path.relative_to(root))
            check_file(path, rel)
    return FAILURES


def self_test() -> int:
    """坏输入夹具必须被拒（与主模式共用 scan_tree，杜绝「规则失灵仍绿」）。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    good_call = (
        "// 业务页：确定态裸调 → 必须红\n"
        "fun bad() {\n"
        "    LinearProgressIndicator(progress = { 0.5f }, modifier = m)\n"
        "}\n"
    )
    fixed_call = (
        "fun good() {\n"
        "    LinearWavyProgressIndicator(progress = { 0.5f }, modifier = m, stopSize = 0.dp)\n"
        "}\n"
    )
    indeterminate = (
        "fun indet() {\n"
        "    LinearWavyProgressIndicator(modifier = m)\n"
        "}\n"
    )
    exempted = (
        "fun ok2() {\n"
        "    LinearProgressIndicator(progress = p, modifier = m) // progress-lint: allow: 自定义轨道末端\n"
        "}\n"
    )
    noise = (
        "// 注释里的 LinearProgressIndicator(progress = x) 不算命中\n"
        "val s = \"LinearWavyProgressIndicator(progress = { 1f }) 文案\"\n"
        "fun fine() { use(s) }\n"
    )
    positional_lambda = (
        "fun positional() {\n"
        "    LinearProgressIndicator({ 0.5f })\n"
        "}\n"
    )
    multiline = (
        "fun multi() {\n"
        "    LinearProgressIndicator(\n"
        "        progress = { 0.5f },\n"
        "        modifier = m,\n"
        "    )\n"
        "}\n"
    )

    def run(fixtures: dict[str, str]) -> list[str]:
        global FAILURES
        FAILURES = []
        with tempfile.TemporaryDirectory(prefix="progress-lint-") as td:
            base = Path(td)
            for rel, text in fixtures.items():
                p = base / rel
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(text, encoding="utf-8")
            for scope in SCAN_ROOTS:
                sdir = base / scope
                if sdir.exists():
                    for kt in sdir.rglob("*.kt"):
                        check_file(kt, f"{scope}/{kt.relative_to(base / scope)}")
        return list(FAILURES)

    check("确定态裸调（具名 progress）必须报红", len(run({"feature/x/src/F.kt": good_call})) == 1)
    check("确定态带 stopSize 通过", run({"feature/x/src/F.kt": fixed_call}) == [])
    check("不定态调用不报红", run({"feature/x/src/F.kt": indeterminate}) == [])
    check("行级豁免标记生效", run({"feature/x/src/F.kt": exempted}) == [])
    check("注释与字符串里的组件名不算命中", run({"app/src/F.kt": noise}) == [])
    check("位置参数 lambda 形态的确定态裸调必须报红", len(run({"app/src/F.kt": positional_lambda})) == 1)
    check("多行确定态裸调必须报红", len(run({"app/src/F.kt": multiline})) == 1)
    check(
        "app 与 feature 双扫描面同时命中",
        len(run({"feature/x/src/F.kt": good_call, "app/src/F.kt": positional_lambda})) == 2,
    )

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— progress_indicator_lint 门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ progress_indicator_lint 全部夹具符合预期")
    return 0


def main() -> int:
    failures = scan_tree(REPO_ROOT)
    if failures:
        print(f"progress_indicator_lint: {len(failures)} 处违约（fail-closed）", file=sys.stderr)
        return 1
    print("progress_indicator_lint: ✓ 无确定态进度条裸调（stop indicator 收口完好）")
    return 0


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        sys.exit(self_test())
    sys.exit(main())
