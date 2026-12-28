#!/usr/bin/env python3
"""test_presence_gate.py —— 无测试模块登记制门禁（N-ENG-012 · 审查批次第 35 步）。

为什么需要它（代码审查 R-03 / D3-02）：
  60 个模块中 9 个零测试，其中 :core:linux-runtime 是 P0 契约模块（AIDL
  契约与会话签发的唯一宿主侧实现）—— 契约模块无单测意味着「客户端实际解析
  逻辑」无人钉死。审查不要求一口吃成覆盖率门禁（那需要 JaCoCo/Kover 基建，
  另立批次），而是先把债务锁进登记制：新增无测试模块不登记即红；登记项到期
  未补即红；模块补上测试后登记行必须销记（僵尸登记）—— 对齐
  nexus_invariant_gate.py I-11 的登记制思路，债务只在台账上滚动、不允许无声。

规则：
  T1 扫描面 —— settings.gradle.kts 全部 include 模块（解析口径与
     module_registry_gate.py 一致，脚本各自内联同一份解析器 —— 门禁间不做
     运行时 import，坏一个不能连坐另一个）。
  T2 判定 —— 有 src/main Kotlin 而无 src/test / src/androidTest Kotlin
     的模块 = 无测试模块；模块无 main Kotlin（纯资源/纯 AIDL 宿主）不在此列。
  T3 登记制 —— 无测试模块必须在 tools/test_presence_registry.txt 登记：
     · vendored 模块（上游快照，不归我们测）标记 vendored，常驻豁免须理由；
     · 其余模块必须带「过期:vX.Y.Z」（AppInfo.VERSION_NAME 单一事实源），
       到期未补即红（F4 同款：补齐后删行，或续期并给新排期理由）。
  T4 僵尸登记 —— 已登记模块后来补上测试：销记；模块本身从 settings 消失：
     登记行同样销记。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
用法：
  python3 tools/test_presence_gate.py             # 校验（local_gate 第 35 步）
  python3 tools/test_presence_gate.py --self-test # 门禁自测（坏输入必须被拒）
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REGISTRY = ROOT / "tools" / "test_presence_registry.txt"
SETTINGS = ROOT / "settings.gradle.kts"
APPINFO = (
    ROOT / "core" / "common" / "src" / "main" / "kotlin" / "com" / "abyss"
    / "tools" / "core" / "common" / "AppInfo.kt"
)
APPINFO_VERSION_RE = re.compile(r'VERSION_NAME\s*:\s*String\s*=\s*"([^"]+)"')
EXPIRY_RE = re.compile(r"过期[:：]\s*v(\d+)\.(\d+)\.(\d+)")
TAG = "<N-ENG-012>"

# 与 module_registry_gate.py 同口径（M1）：单模块 include 行，行尾注释允许。
RE_INCLUDE = re.compile(r'^include\("(:[^":]+(?::[^":]+)*)"\)(\s*//.*)?$')


def module_to_dir(module: str) -> str:
    return module.lstrip(":").replace(":", "/")


def parse_modules(settings_text: str) -> list[str]:
    modules: list[str] = []
    for raw in settings_text.splitlines():
        line = raw.strip()
        if not line or line.startswith("//") or "include(" not in line:
            continue
        m = RE_INCLUDE.match(line)
        if m:
            modules.append(m.group(1))
    return modules


def _current_version() -> tuple[int, int, int] | None:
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


def count_kt(directory: Path) -> int:
    if not directory.is_dir():
        return 0
    return sum(1 for _ in directory.rglob("*.kt"))


def load_registry(path: Path = REGISTRY,
                  version: tuple[int, int, int] | None = None) -> dict[str, dict]:
    """读登记表：模块 → {reason, vendored, expires, expired}（fail-closed）。"""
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
        module, reason = line.split("#", 1)
        module = module.strip()
        reason = reason.strip()
        if not module.startswith(":") or not reason:
            raise ValueError(f"登记行不完整（第 {no} 行，模块须 :group:name 形态）：{line}")
        if TAG not in reason:
            raise ValueError(f"登记行缺 {TAG} 关联编号（第 {no} 行）：{line}")
        vendored = "vendored" in reason.lower()
        m = EXPIRY_RE.search(reason)
        expires = (int(m.group(1)), int(m.group(2)), int(m.group(3))) if m else None
        if not vendored and expires is None:
            raise ValueError(
                f"非 vendored 模块的登记必须带过期版本（过期:vX.Y.Z，T3 纪律）第 {no} 行：{line}"
            )
        entries[module] = {
            "reason": reason,
            "vendored": vendored,
            "expires": expires,
            "expired": bool(expires) and version >= expires,  # type: ignore[operator]
        }
    return entries


def check(root: Path = ROOT, registry_path: Path = REGISTRY,
          version: tuple[int, int, int] | None = None) -> tuple[list[str], int]:
    """纯函数：返回 (违规列表, 无测试模块数)。"""
    try:
        entries = load_registry(registry_path, version)
    except ValueError as e:
        return [f"T3 登记表不合法：{e}"], 0
    settings_path = root / "settings.gradle.kts"
    if not settings_path.is_file():
        return ["T1 settings.gradle.kts 不存在 —— 无法枚举模块（fail-closed）"], 0
    modules = parse_modules(settings_path.read_text(encoding="utf-8"))
    violations: list[str] = []
    no_test: set[str] = set()

    for module in modules:
        mod_dir = root / module_to_dir(module)
        if not mod_dir.is_dir():
            continue  # 目录缺失由 module_registry_gate 第 33 步报，此处不重复
        main_kt = count_kt(mod_dir / "src" / "main")
        if main_kt == 0:
            continue  # 纯资源 / 纯 AIDL 宿主模块不在此门禁范围（T2）
        test_kt = count_kt(mod_dir / "src" / "test") + count_kt(mod_dir / "src" / "androidTest")
        if test_kt > 0:
            continue
        no_test.add(module)
        entry = entries.get(module)
        if entry is None:
            violations.append(
                f"T3 无测试模块未登记：{module}（main Kotlin {main_kt} 个文件、零测试）—— "
                f"请在 tools/test_presence_registry.txt 登记并给出理由与过期版本"
            )
        elif entry["expired"]:
            ver = ".".join(str(p) for p in entry["expires"])  # type: ignore[str-format]
            violations.append(
                f"T3 {module} 补测试登记已过过期版本 v{ver} —— 补齐测试后删登记行，"
                f"或续期并在评审给出新排期理由"
            )

    for module, entry in sorted(entries.items()):
        if module not in modules:
            violations.append(f"T4 僵尸登记：{module} 已不在 settings.gradle.kts —— 请销记")
        elif module not in no_test:
            # 销记义务不被过期状态豁免：否则「登记过期 + 模块后来补上测试」的行
            # 会永远静默留存（过期与僵尸两段都不报）—— 债务已清就必须销记。
            violations.append(
                f"T4 僵尸登记：{module} 已不在无测试判定面（已补测试 / 转纯资源）—— "
                f"债务已清，请销记；过期状态不豁免销记义务"
            )
    return violations, len(no_test)


def main() -> int:
    ap = argparse.ArgumentParser(description="N-ENG-012 无测试模块登记制门禁")
    ap.add_argument("--self-test", action="store_true", help="跑内置自测（坏输入必须被拒）")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    violations, no_test_count = check()
    if violations:
        print(f"[test-presence] ✗ {len(violations)} 处测试登记问题：", file=sys.stderr)
        for v in violations:
            print(f"  - {v}", file=sys.stderr)
        return 1
    print(
        f"[test-presence] ✓ 通过：{no_test_count} 个无测试模块全部在登记台账内（vendored 豁免 / 限时补齐）"
    )
    return 0


def self_test() -> int:
    """门禁自测：未登记 / 缺过期 / 过期 / 僵尸 / vendored 豁免五族夹具。"""
    failed = 0

    def run(desc: str, expect: list[str], *, modules: dict[str, tuple[int, int, int]],
            registry: str, version: tuple[int, int, int] = (0, 13, 0)) -> None:
        nonlocal failed
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            includes = []
            for module, (main_kt, test_kt, at_kt) in modules.items():
                includes.append(f'include("{module}")\n')
                mod_dir = root / module_to_dir(module)
                (mod_dir / "src" / "main").mkdir(parents=True, exist_ok=True)
                (mod_dir / "src" / "main" / "Main.kt").write_text("class A\n", encoding="utf-8")
                if main_kt == 0:
                    (mod_dir / "src" / "main" / "Main.kt").unlink()
                for sub, n in (("test", test_kt), ("androidTest", at_kt)):
                    if n > 0:
                        d = mod_dir / "src" / sub
                        d.mkdir(parents=True, exist_ok=True)
                        (d / "A_Test.kt").write_text("class ATest\n", encoding="utf-8")
            (root / "settings.gradle.kts").write_text("".join(includes), encoding="utf-8")
            reg = root / "tools" / "test_presence_registry.txt"
            reg.parent.mkdir(parents=True, exist_ok=True)
            reg.write_text(registry, encoding="utf-8")
            violations, _ = check(root, reg, version)
            hit = sorted({v.split()[0] for v in violations})
            want = sorted(set(expect))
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

    # 未登记的无测试模块 → 红
    run("T3 未登记无测试模块 → 红", ["T3"], modules={":core:demo": (1, 0, 0)}, registry="")
    # 登记齐全未过期 → 通过
    run("T3 登记齐全未过期 → 通过", [],
        modules={":core:demo": (1, 0, 0)},
        registry=":core:demo    # <N-ENG-012> 契约单测待补 过期:v9.9.9\n")
    # 非 vendored 登记缺过期版本 → 红
    run("T3 登记缺过期版本 → 红", ["T3"],
        modules={":core:demo": (1, 0, 0)},
        registry=":core:demo    # <N-ENG-012> 契约单测待补\n")
    # vendored 常驻豁免（无过期版本合法）→ 通过
    run("T3 vendored 常驻豁免 → 通过", [],
        modules={":vendor:lib": (1, 0, 0)},
        registry=":vendor:lib    # <N-ENG-012> vendored 上游快照（Apache-2.0），豁免\n")
    # 过期线已到 → 红
    run("T3 登记已过期 → 红", ["T3"],
        modules={":core:demo": (1, 0, 0)},
        registry=":core:demo    # <N-ENG-012> 契约单测待补 过期:v0.12.0\n")
    # 模块已补测试 → 僵尸登记
    run("T4 已补测试 → 僵尸销记", ["T4"],
        modules={":core:demo": (1, 1, 0)},
        registry=":core:demo    # <N-ENG-012> 契约单测待补 过期:v9.9.9\n")
    # 回归钉：登记已过期 + 模块已补测试 —— 销记义务不被过期豁免（历史静默放过缺陷）
    run("T4 过期登记遇已补测试 → 销记", ["T4"],
        modules={":core:demo": (1, 1, 0)},
        registry=":core:demo    # <N-ENG-012> 契约单测待补 过期:v0.12.0\n")
    # 登记的模块已从 settings 消失 → 僵尸（demo 正常登记，隔离出单一 T4 信号）
    run("T4 模块下线 → 僵尸销记", ["T4"],
        modules={":core:demo": (1, 0, 0)},
        registry=":core:demo    # <N-ENG-012> 契约单测待补 过期:v9.9.9\n"
                 ":core:gone    # <N-ENG-012> 契约单测待补 过期:v9.9.9\n")
    # 纯资源模块（main 无 kt）不进判定面
    run("T2 纯资源模块不在判定面 → 通过", [],
        modules={":core:assets": (0, 0, 0)}, registry="")
    # androidTest 也算测试
    run("T2 androidTest 计入测试 → 通过", [],
        modules={":core:demo": (1, 0, 1)}, registry="")

    print(f"[test-presence] 自测{'全部通过' if not failed else f'{failed} 例失败'}")
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
