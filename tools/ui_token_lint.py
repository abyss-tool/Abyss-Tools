#!/usr/bin/env python3
"""ui_token_lint.py —— 业务页硬编码 UI token 门禁（M3E 改版 §10 第 1 项）。

规则（ARC-006「业务页不硬编码色值」+ M3E 改版 D-1 的落地门禁）：
  业务页（feature/** 与 app/** 的 src/main Kotlin 源集）禁止：
    T1  Color(0x…            —— 颜色一律走 MaterialTheme.colorScheme 的 role
                                （或 core:designsystem 调色板层的静态语义色对）；
    T2  RoundedCornerShape(数字…) —— 形状一律走 MaterialTheme.shapes 十级阶梯；
    T3  tween( / spring(      —— 动效一律走 MaterialTheme.motionScheme 的六个
                                spec（物理弹簧参数由主题统一供给）。

扫描面与豁免：
  - core/designsystem/**（含 glass 包）：调色板定义层，合法持有色值 /
    形状常量（Theme.kt 的 AbyssDarkColors 就是 Color(0xFF…) 的家）；
  - /src/test/ 与 /src/androidTest/：夹具不拦；
  - tools/ui_token_whitelist.txt：显式登记的存量例外（fail-closed：每条
    必须带 <M3E-U4> 关联编号与理由，未登记即红）—— 门禁只拦新增，存量
    随各页 M3E 改版迁移后删行（对已无命中的白名单行同样报错，防过期）。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
用法：
  python3 tools/ui_token_lint.py             # 人类可读报告
  python3 tools/ui_token_lint.py --self-test # 门禁自测（坏输入必须被拒）
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WHITELIST = ROOT / "tools" / "ui_token_whitelist.txt"
WHITELIST_TAG = "M3E-U4"

# 扫描面：业务模块 main 源集（core:designsystem 是 token 定义层，豁免）
SCAN_ROOTS = ("feature", "app")
SRC_MAIN = "/src/main/"

RULES = {
    "T1": (re.compile(r"Color\(0[xX]"), "硬编码色值 → MaterialTheme.colorScheme role"),
    "T2": (re.compile(r"RoundedCornerShape\(\s*\d"), "圆角字面量 → MaterialTheme.shapes 阶梯"),
    "T3a": (re.compile(r"\btween\("), "自写 tween → motionScheme spec"),
    "T3b": (re.compile(r"\bspring\("), "自写 spring → motionScheme spec"),
}


def load_whitelist() -> dict[str, str]:
    """读白名单：路径 → 理由（缺关联编号的行即红，fail-closed）。"""
    entries: dict[str, str] = {}
    if not WHITELIST.exists():
        return entries
    for raw in WHITELIST.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if "#" not in line:
            raise ValueError(f"白名单行缺理由注释：{line}")
        path, reason = line.split("#", 1)
        path = path.strip()
        reason = reason.strip()
        if not path or not reason:
            raise ValueError(f"白名单行不完整：{line}")
        if WHITELIST_TAG not in reason:
            raise ValueError(f"白名单行缺 {WHITELIST_TAG} 关联编号：{line}")
        entries[path] = reason
    return entries


def scan(whitelist: dict[str, str]) -> tuple[list[str], list[str]]:
    """返回 (违规清单, 过期白名单行清单)。"""
    violations: list[str] = []
    stale: list[str] = []
    hit_paths: set[str] = set()

    for base in SCAN_ROOTS:
        base_dir = ROOT / base
        if not base_dir.is_dir():
            continue
        for kt in base_dir.rglob("*.kt"):
            rel = kt.relative_to(ROOT).as_posix()
            if SRC_MAIN not in rel:
                continue
            text = kt.read_text(encoding="utf-8")
            for rule_id, (pat, hint) in RULES.items():
                for m in pat.finditer(text):
                    line_no = text.count("\n", 0, m.start()) + 1
                    rel_key = rel
                    if rel_key in whitelist:
                        # 登记存量：记录命中（供过期行检测），不报违规
                        hit_paths.add(rel_key)
                        break
                    violations.append(
                        f"[{rule_id}] {rel}:{line_no}  {m.group(0)!r}  → {hint}"
                    )
                    break  # 每文件每规则只报首个命中（报告可读性）

    # 过期白名单行：登记的文件已无任何命中（或文件不存在）→ 债务已清，删行
    for path in whitelist:
        if path not in hit_paths:
            stale.append(f"白名单行已过期（无命中，请删除）：{path}")
    return violations, stale


def main() -> int:
    try:
        whitelist = load_whitelist()
    except ValueError as e:
        print(f"[ui-token-lint] ✗ {e}")
        return 1
    violations, stale = scan(whitelist)
    problems = violations + stale
    if problems:
        print(f"[ui-token-lint] ✗ {len(problems)} 处问题（业务页硬编码 token / 过期白名单）：")
        for p in problems:
            print(f"  {p}")
        return 1
    print(f"[ui-token-lint] ✓ 通过：业务页零硬编码 token（存量白名单 {len(whitelist)} 文件全部仍有命中）")
    return 0


def self_test() -> int:
    """门禁自测：坏输入必须被拒、好输入不许误报（N-ENG-001 [7/9] 基线纪律）。"""
    import tempfile

    cases = [
        # (样本, 规则ID, 应拒)
        ("val c = Color(0xFF112233)", "T1", True),
        ("val c = Color(0x112233)", "T1", True),
        ("val c = MaterialTheme.colorScheme.primary", "T1", False),
        ("RoundedCornerShape(16.dp)", "T2", True),
        ("MaterialTheme.shapes.large", "T2", False),
        ("animateTo(1f, tween(260))", "T3a", True),
        ("motionScheme.fastSpatialSpec()", "T3a", False),
        ("animateFloatAsState(x, spring())", "T3b", True),
        ("val s = springtime", "T3b", False),  # 词边界：springtime 不许误报
    ]
    ok = True
    for sample, rule_id, should_reject in cases:
        pat = RULES[rule_id][0]
        rejected = pat.search(sample) is not None
        mark = "✓" if rejected == should_reject else "✗"
        if rejected != should_reject:
            ok = False
        print(f"  [{mark}] {rule_id} {sample!r} → {'拒' if rejected else '放'}（期望{'拒' if should_reject else '放'}）")

    # 白名单 fail-closed：缺关联编号的行必须被拒
    with tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False, encoding="utf-8") as f:
        f.write("some/File.kt    # 只是理由没有编号\n")
        bad_path = f.name
    try:
        original = WHITELIST.read_text(encoding="utf-8")
        WHITELIST.write_text(
            original + "\n" + Path(bad_path).read_text(encoding="utf-8"), encoding="utf-8"
        )
        try:
            load_whitelist()
            print("  [✗] 缺关联编号的白名单行未被拒（fail-closed 失灵）")
            ok = False
        except ValueError:
            print("  [✓] 缺关联编号的白名单行被拒（fail-closed 生效）")
    finally:
        WHITELIST.write_text(original, encoding="utf-8")
        Path(bad_path).unlink(missing_ok=True)

    print(f"[ui-token-lint] 自测{'全部通过' if ok else '存在失败'}")
    return 0 if ok else 1


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        sys.exit(self_test())
    sys.exit(main())
