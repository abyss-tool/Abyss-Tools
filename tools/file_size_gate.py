#!/usr/bin/env python3
"""file_size_gate.py —— 超长文件拆分计划门禁（N-ENG-012 · 审查批次第 34 步）。

为什么需要它（代码审查 R-02 / D2-04）：
  初筛 >800 行文件 40 个，Top4：SettingsScreen.kt 5,296 行、PluginScreens.kt
  2,489 行、AbyssRoot.kt 2,294 行、publish_release.py 1,712 行 —— 超长文件与
  「所在模块零测试」（R-03）叠加，是可维护性最大单点风险。审查决定不搞一刀切
  禁令（拆分需要排期），而是把债务变成登记制：>1500 行的代码文件必须登记
  「拆分计划 + 过期版本」，到期未拆即红 —— 续期是显式动作，必须在评审里给出
  新期限理由，债务不允许无声滚动。

规则（复用 ui_token_lint.py 的「例外带过期版本」纪律）：
  F1 扫描面 —— .kt / .kts / .py / .sh，排除 vendor（上游快照，不归我们拆）、
     build / .gradle / .git（生成物与元数据）。
  F2 阈值 —— 行数 > 1500（D2-04 判定线：>800 只需分区注释，>1500 才须登记）。
  F3 登记制 —— 命中文件必须在 tools/file_size_whitelist.txt 登记，每行须带
     <N-ENG-012> 关联编号、「拆分计划」关键词与「过期:vX.Y.Z」过期版本
     （当前版本取 AppInfo.VERSION_NAME，CORE-002 单一事实源）。
  F4 过期即红 —— 当前版本到达/超过过期线：登记行失效并报错（拆分完成删除
     该行，或续期并在评审给出新期限理由 —— 无限续期会在评审里可见）。
  F5 僵尸登记 —— 已登记文件不再 >1500 行（或已删除）：债务已清，登记行须删。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
用法：
  python3 tools/file_size_gate.py             # 校验（local_gate 第 34 步）
  python3 tools/file_size_gate.py --self-test # 门禁自测（坏输入必须被拒）
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WHITELIST = ROOT / "tools" / "file_size_whitelist.txt"
APPINFO = (
    ROOT / "core" / "common" / "src" / "main" / "kotlin" / "com" / "abyss"
    / "tools" / "core" / "common" / "AppInfo.kt"
)
APPINFO_VERSION_RE = re.compile(r'VERSION_NAME\s*:\s*String\s*=\s*"([^"]+)"')
EXPIRY_RE = re.compile(r"过期[:：]\s*v(\d+)\.(\d+)\.(\d+)")

# D2-04 判定线：>800 行需分区注释（不在此门禁），>1500 行须登记拆分计划。
THRESHOLD = 1500
SCAN_SUFFIXES = (".kt", ".kts", ".py", ".sh")
EXCLUDED_PARTS = {"vendor", "build", ".git", ".gradle"}
TAG = "<N-ENG-012>"


def _current_version() -> tuple[int, int, int] | None:
    """读 AppInfo.VERSION_NAME → (major, minor, patch)；读不到 = None（fail-closed）。"""
    try:
        text = APPINFO.read_text(encoding="utf-8")
    except OSError:
        return None
    m = APPINFO_VERSION_RE.search(text)
    if not m:
        return None
    parts = m.group(1).split(".")
    try:
        return (int(parts[0]), int(parts[1]), int(parts[2]))
    except (IndexError, ValueError):
        return None


def _parse_expiry(reason: str) -> tuple[int, int, int] | None:
    m = EXPIRY_RE.search(reason)
    if not m:
        return None
    return (int(m.group(1)), int(m.group(2)), int(m.group(3)))


def load_whitelist(path: Path = WHITELIST, version: tuple[int, int, int] | None = None) -> dict[str, dict]:
    """读登记表：路径 → {reason, expires, expired}（fail-closed，逐行校验）。"""
    if version is None:
        version = _current_version()
        if version is None:
            raise ValueError("AppInfo.VERSION_NAME 读取失败：过期线无法判定（fail-closed）")
    entries: dict[str, dict] = {}
    if not path.exists():
        return entries
    for no, raw in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if "#" not in line:
            raise ValueError(f"登记行缺理由注释（第 {no} 行）：{line}")
        file_path, reason = line.split("#", 1)
        file_path = file_path.strip()
        reason = reason.strip()
        if not file_path or not reason:
            raise ValueError(f"登记行不完整（第 {no} 行）：{line}")
        if TAG not in reason:
            raise ValueError(f"登记行缺 {TAG} 关联编号（第 {no} 行）：{line}")
        if "拆分计划" not in reason:
            raise ValueError(f"登记行缺「拆分计划」说明（第 {no} 行）：{line}")
        expires = _parse_expiry(reason)
        if expires is None:
            raise ValueError(f"超长文件例外必须带过期版本（过期:vX.Y.Z，F3 纪律）第 {no} 行：{line}")
        entries[file_path] = {
            "reason": reason,
            "expires": expires,
            "expired": version >= expires,
        }
    return entries


def scan_oversized(root: Path = ROOT, threshold: int = THRESHOLD) -> dict[str, int]:
    """返回 {仓库相对路径: 行数}（仅 > 阈值的文件）。"""
    hits: dict[str, int] = {}
    for suffix in SCAN_SUFFIXES:
        for f in root.rglob(f"*{suffix}"):
            rel_parts = f.relative_to(root).parts
            if EXCLUDED_PARTS & set(rel_parts):
                continue
            try:
                text = f.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            lines = len(text.splitlines())
            if lines > threshold:
                hits[f.relative_to(root).as_posix()] = lines
    return hits


def check(root: Path = ROOT, whitelist_path: Path = WHITELIST,
          version: tuple[int, int, int] | None = None) -> tuple[list[str], int]:
    """纯函数：返回 (违规列表, 命中文件数)。"""
    try:
        entries = load_whitelist(whitelist_path, version)
    except ValueError as e:
        return [f"F3 登记表不合法：{e}"], 0
    hits = scan_oversized(root)
    violations: list[str] = []

    # 未登记的超长文件（F2）
    for path, lines in sorted(hits.items(), key=lambda kv: -kv[1]):
        if path not in entries:
            violations.append(
                f"F2 {path}（{lines} 行 > {THRESHOLD}）未登记拆分计划 —— "
                f"请在 tools/file_size_whitelist.txt 登记并给出过期版本（N-ENG-012 F3）"
            )

    # 登记行健康度：过期（F4，无论是否仍超长）与僵尸（F5）
    for path, entry in sorted(entries.items()):
        ver = ".".join(str(p) for p in entry["expires"])
        if entry["expired"]:
            still = f"仍 {hits[path]} 行" if path in hits else "已不再超长"
            violations.append(
                f"F4 {path} 拆分计划已过过期版本 v{ver}（{still}）—— "
                f"完成拆分后删登记行，或续期并在评审给出新期限理由"
            )
        elif path not in hits:
            why = "文件已不存在" if not (root / path).is_file() else f"已降至 {THRESHOLD} 行以内"
            violations.append(f"F5 僵尸登记：{path} {why} —— 债务已清，请删除登记行")
    return violations, len(hits)


def main() -> int:
    ap = argparse.ArgumentParser(description="N-ENG-012 超长文件拆分计划门禁")
    ap.add_argument("--self-test", action="store_true", help="跑内置自测（坏输入必须被拒）")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    violations, hits = check()
    if violations:
        print(f"[file-size-gate] ✗ {len(violations)} 处超长文件台账问题：", file=sys.stderr)
        for v in violations:
            print(f"  - {v}", file=sys.stderr)
        return 1
    print(
        f"[file-size-gate] ✓ 通过：{hits} 个 >{THRESHOLD} 行文件全部在拆分计划台账内且未过期"
    )
    return 0


def self_test() -> int:
    """门禁自测：阈值/登记/过期/僵尸四族「必须报 + 不许报」夹具。"""
    failed = 0

    def run(desc: str, expect_prefixes: list[str], *,
            files: dict[str, str] | None = None,
            whitelist: str = "", version: tuple[int, int, int] = (0, 13, 0)) -> None:
        nonlocal failed
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            files = files or {}
            for rel, body in files.items():
                p = root / rel
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(body, encoding="utf-8")
            wl = root / "tools" / "file_size_whitelist.txt"
            wl.parent.mkdir(parents=True, exist_ok=True)
            wl.write_text(whitelist, encoding="utf-8")
            violations, _ = check(root, wl, version)
            hit = sorted({v.split()[0] for v in violations})
            want = sorted(set(expect_prefixes))
            ok = (not want and not violations) or all(
                any(v.startswith(w) for v in violations) for w in want
            )
            mark = "✓" if ok else "✗"
            if not ok:
                failed += 1
                print(f"  [{mark}] {desc} → 实际 {hit or '通过'}（期望 {want or '通过'}）",
                      file=sys.stderr)
            else:
                print(f"  [{mark}] {desc} → {hit or '通过'}（期望 {want or '通过'}）")

    big = "a/big/Thing.kt"
    small = "a/small/Ok.kt"
    big_body = "\n".join(f"// line {i}" for i in range(1501))
    big_rel = "a/big/Thing.kt"

    # F2 必须报：>1500 未登记
    run("F2 超长未登记 → 红", ["F2"], files={big: big_body})
    # F2 不许报：恰好 1500 行（阈值边界，含）
    run("F2 恰 1500 行 → 通过", [], files={big: "\n".join(f"// {i}" for i in range(1500))})
    # F3 必须报：登记行缺过期版本 / 缺编号 / 缺拆分计划
    run("F3 登记缺过期版本 → 红", ["F3"],
        files={big: big_body},
        whitelist=f"{big_rel}    # <N-ENG-012> 拆分计划：按分区拆\n")
    run("F3 登记缺关联编号 → 红", ["F3"],
        files={big: big_body},
        whitelist=f"{big_rel}    # 拆分计划：按分区拆 过期:v9.9.9\n")
    run("F3 登记缺拆分计划关键词 → 红", ["F3"],
        files={big: big_body},
        whitelist=f"{big_rel}    # <N-ENG-012> 太长了 过期:v9.9.9\n")
    # F4 必须报：过期线已到（登记 v0.12.0 ≤ 当前 0.13.0）
    run("F4 过期线已到 → 红", ["F4"],
        files={big: big_body},
        whitelist=f"{big_rel}    # <N-ENG-012> 拆分计划：按分区拆 过期:v0.12.0\n")
    # 通过面：登记齐全且未过期（过期 v9.9.9 > 当前）
    run("登记齐全未过期 → 通过", [],
        files={big: big_body, small: "val ok = 1\n"},
        whitelist=f"{big_rel}    # <N-ENG-012> 拆分计划：按分区拆 过期:v9.9.9\n")
    # F5 必须报：僵尸登记（文件已变小）
    run("F5 僵尸登记 → 红", ["F5"],
        files={big: "val small = 1\n"},
        whitelist=f"{big_rel}    # <N-ENG-012> 拆分计划：按分区拆 过期:v9.9.9\n")
    # F1 不许报：vendor 内超长文件不在扫描面
    vendor_big = "vendor/backdrop/huge.kt"
    run("F1 vendor 超长不在扫描面 → 通过", [],
        files={vendor_big: big_body})
    # F5 过期 + 僵尸叠加：过期行按过期报（不再按僵尸重复报）
    run("过期且僵尸 → 按过期报一处", ["F4"],
        files={},
        whitelist=f"{big_rel}    # <N-ENG-012> 拆分计划：按分区拆 过期:v0.12.0\n")

    print(f"[file-size-gate] 自测{'全部通过' if not failed else f'{failed} 例失败'}")
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
