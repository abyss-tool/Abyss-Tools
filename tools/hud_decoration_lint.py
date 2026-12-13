#!/usr/bin/env python3
"""hud_decoration_lint.py —— N-UI-008 深渊 HUD 装饰串门禁（第 21 步）。

N-UI-008 §2.3 装饰文案治理的静态防线（漂移即红，fail-closed）：

  [H1] 装饰串零 strings.xml：HUD 装饰串（ZONE ACTIVE / LINK / NO TELEMETRY
       等通用战术术语，含 §17 双语章节微标签英文值）只允许 Canvas /
       Compose 绘制层持有 —— 出现在任何
       main 源集的 strings.xml 即红（不进资源文案、不参与 UI-001 文案
       预算计数、不参与朗读，AC-3）；
  [H2] 冻结表三源同值：HudDecoration.kt 的 `HudDecor` 常量表与本门禁的
       FROZEN_MARKERS、HudThemeTest.kt 的冻结快照逐串相等（改串须三处
       同批，与 FEAT-046 夜之城冻结色板门禁同构的镜像纪律）；[H2b] §17
       双语章节微标签 SECTION_EN 映射值同构三源冻结；
  [H3] 语义清空在位：装饰层 HudBackground.kt 必须持有
       `clearAndSetSemantics`（T07 / AC-5：HUD 装饰不进无障碍树 ——
       anchor 消失即红，防止装饰文案悄悄变成可朗读文案）。

职责边界：色板冻结 / 对比度矩阵 / 动效矩阵由 HudThemeTest 单测与
HudThemeIsolationTest 承担（JVM 侧）；本脚本只钉「装饰串不进资源文案
+ 冻结镜像 + 语义清空锚点」三件事。

用法：
  python3 tools/hud_decoration_lint.py              # CI / 本地门禁
  python3 tools/hud_decoration_lint.py --self-test  # 门禁自测（自动纳入
                                                    # local_gate [7] 基线）
"""

from __future__ import annotations

import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# ── [H2] 冻结装饰串表（与 HudDecor.ALL_MARKERS / HudThemeTest 三源同值）────
FROZEN_MARKERS: tuple[str, ...] = (
    "//SYS.ABYSS_HUD_V1",
    "ZONE ACTIVE",
    "LINK",
    "NODE-07",
    "HANDSHAKE",
    "NO TELEMETRY",
    "BUFFER EMPTY",
    "84 40",
    # N-UI-009 §4.4：主题转场状态串（THEME ONLINE / THEME OFFLINE）入表
    #（三源同批冻结：本表 / HudDecor / HudThemeTest）。
    "THEME ONLINE",
    "THEME OFFLINE",
)

# ── [H2b] N-UI-008 §17 双语章节微标签冻结映射值（HudDecoration.SECTION_EN /\n#    本表 / HudThemeTest 三源同值；键为中文标题字面量，仅镜像英文值 ——
#    中文键是既有 SectionHeader 调用面文案，不属装饰串扫描面）────────
FROZEN_SECTION_EN: tuple[str, ...] = (
    "QUICK TOOLS",
    "PATCH UPDATE",
    "DISGUISE MODE",
    "LIVE PREVIEW",
    "SESSION LOG",
    "TASK LIST",
    "TASK QUEUE",
    "SEARCH RESULTS",
    "MEMORY USAGE",
    "POWER RANKING",
    "BATTERY TREND",
    "POWER & PERFORMANCE",
    "AUTO GUARD",
    "DEEP SWEEP",
    "USER SPACE",
    "MY PLUGINS",
    "PLUGIN ECOSYSTEM",
    "CONFIG BACKUP",
    "SCRIPT LIBRARY",
    "APK LIBRARY",
    "ASSET AUDIT",
    "DIAGNOSTICS",
    "DISPLAY & APPEARANCE",
    "PRIVACY & CONTROL",
)

# ── 路径契约 ─────────────────────────────────────────────────────────────
DS = "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem/theme/hud"
PATH_DECOR = f"{DS}/HudDecoration.kt"
PATH_BACKGROUND = f"{DS}/HudBackground.kt"
PATH_TEST = (
    "core/designsystem/src/test/kotlin/com/abyss/tools/core/designsystem"
    "/theme/hud/HudThemeTest.kt"
)

# [H1] 扫描面：全部 main 源集的 strings.xml（限定符目录 values-*/ 一并扫）
STRINGS_GLOBS = (
    "app/src/main/res/values*/strings.xml",
    "core/*/src/main/res/values*/strings.xml",
    "feature/*/src/main/res/values*/strings.xml",
    "plugin-sdk/*/src/main/res/values*/strings.xml",
)


def _read(root: Path, rel: str) -> str | None:
    p = root / rel
    if not p.is_file():
        return None
    return p.read_text(encoding="utf-8")


def check_strings_files(root: Path) -> list[str]:
    """[H1] HUD 装饰串零 strings.xml（冻结串 + §17 双语微标签值）。"""
    errors: list[str] = []
    seen = 0
    markers = FROZEN_MARKERS + FROZEN_SECTION_EN
    for pattern in STRINGS_GLOBS:
        for p in sorted(root.glob(pattern)):
            seen += 1
            rel = p.relative_to(root).as_posix()
            text = p.read_text(encoding="utf-8", errors="replace")
            for marker in markers:
                if marker in text:
                    errors.append(
                        f"  · [H1] {rel} 出现 HUD 装饰串 {marker!r}"
                        "（N-UI-008 §2.3 / §17：装饰串只允许绘制层持有，不进资源文案）"
                    )
    if seen == 0:
        errors.append("  · [H1] 未找到任何 strings.xml（目录结构漂移？fail-closed 拒绝空跑）")
    return errors


def check_frozen_mirror(root: Path) -> list[str]:
    """[H2] 冻结表三源同值（HudDecoration.kt / 本门禁 / HudThemeTest）。"""
    errors: list[str] = []
    decor = _read(root, PATH_DECOR)
    if decor is None:
        errors.append(f"  · [H2] 找不到冻结装饰串文件 {PATH_DECOR}")
    else:
        for marker in FROZEN_MARKERS:
            if marker not in decor:
                errors.append(
                    f"  · [H2] 冻结装饰串 {marker!r} 缺失于 HudDecoration.kt"
                    "（改串须三处同批：HudDecor / 本门禁 / HudThemeTest）"
                )
        # [H2b] §17 双语章节微标签：英文值必须落在 HudDecoration.kt
        #（SECTION_EN 冻结映射）—— 缺失即门禁红。
        for value in FROZEN_SECTION_EN:
            if value not in decor:
                errors.append(
                    f"  · [H2b] 双语章节微标签 {value!r} 缺失于 HudDecoration.kt"
                    "（§17 三源同批：SECTION_EN 映射 / 本门禁 / HudThemeTest）"
                )
    test = _read(root, PATH_TEST)
    if test is None:
        errors.append(f"  · [H2] 找不到冻结快照测试 {PATH_TEST}")
    else:
        for marker in FROZEN_MARKERS:
            if f'"{marker}"' not in test:
                errors.append(
                    f"  · [H2] 冻结快照 HudThemeTest 未登记装饰串 {marker!r}"
                    "（三源同值纪律，防门禁与实现各自漂移）"
                )
        for value in FROZEN_SECTION_EN:
            if f'"{value}"' not in test:
                errors.append(
                    f"  · [H2b] 冻结快照 HudThemeTest 未登记双语微标签 {value!r}"
                    "（§17 三源同值纪律，防门禁与实现各自漂移）"
                )
    return errors


def check_semantics_cleared(root: Path) -> list[str]:
    """[H3] 装饰层语义清空锚点（T07 / AC-5）。"""
    background = _read(root, PATH_BACKGROUND)
    if background is None:
        return [f"  · [H3] 找不到装饰层文件 {PATH_BACKGROUND}"]
    if "clearAndSetSemantics" not in background:
        return [
            "  · [H3] HUD 装饰层未清空语义（T07 / AC-5：装饰串不得进无障碍树 ——"
            " `clearAndSetSemantics` 锚点缺失）"
        ]
    return []


def check_tree(root: Path) -> list[str]:
    """全部三类断言；返回错误清单（空 = 通过）。root 可注入（--self-test 夹具）。"""
    errors: list[str] = []
    errors += check_strings_files(root)
    errors += check_frozen_mirror(root)
    errors += check_semantics_cleared(root)
    return errors


# ═════════════════════════════ 自测基线 ═════════════════════════════════

def _write(root: Path, rel: str, text: str) -> None:
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


def _fixture_root(td: Path) -> Path:
    """最小合规夹具：冻结表齐全（含 §17 双语微标签）+ 装饰层锚点在位 + strings.xml 干净。"""
    markers_block = "\n".join(
        f'    const val M{i} = "{m}",' for i, m in enumerate(FROZEN_MARKERS)
    )
    section_block = "\n".join(
        f'    "章节{i}" to "{v}",' for i, v in enumerate(FROZEN_SECTION_EN)
    )
    _write(
        root=td,
        rel=PATH_DECOR,
        text=(
            f"object HudDecor {{\n{markers_block}\n}}\n"
            f"val SECTION_EN = mapOf(\n{section_block}\n)\n"
        ),
    )
    _write(
        root=td,
        rel=PATH_BACKGROUND,
        text="@Composable\nfun HudOverlay() {\n    Box(Modifier.clearAndSetSemantics { })\n}\n",
    )
    test_markers = "\n".join(f'                "{m}",' for m in FROZEN_MARKERS)
    test_sections = "\n".join(f'                "{v}",' for v in FROZEN_SECTION_EN)
    _write(
        root=td,
        rel=PATH_TEST,
        text=(
            "class HudThemeTest {\n"
            "    val frozen = listOf(\n"
            f"{test_markers}\n"
            "    )\n"
            "    val sections = listOf(\n"
            f"{test_sections}\n"
            "    )\n"
            "}\n"
        ),
    )
    _write(
        root=td,
        rel="app/src/main/res/values/strings.xml",
        text='<resources>\n    <string name="app_name">深渊工具</string>\n</resources>\n',
    )
    return td


def self_test() -> int:
    """门禁自身回归自检（--self-test）：坏输入必须被拒，好输入不许误报。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    # 夹具 1：合规夹具必须全绿（不许误报）
    with tempfile.TemporaryDirectory() as td:
        errors = check_tree(_fixture_root(Path(td)))
        check("合规夹具零违例（不误报）", errors == [], f"→ {errors}")

    # 夹具 2：strings.xml 出现装饰串 → [H1] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        _write(
            root=root,
            rel="feature/settings/src/main/res/values/strings.xml",
            text=f'<resources>\n    <string name="hud_zone">{FROZEN_MARKERS[1]}</string>\n</resources>\n',
        )
        errors = check_tree(root)
        check(
            "装饰串进 strings.xml 必须被拒（[H1]）",
            any("[H1]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 3：HudDecoration.kt 丢串 → [H2] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        decor_path = root / PATH_DECOR
        decor_path.write_text(
            decor_path.read_text(encoding="utf-8").replace(
                f'"{FROZEN_MARKERS[2]}"', '"GONE"', 1
            ),
            encoding="utf-8",
        )
        errors = check_tree(root)
        check(
            "冻结表丢串必须被拒（[H2]）",
            any("[H2]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 4：语义清空锚点消失 → [H3] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        bg_path = root / PATH_BACKGROUND
        bg_path.write_text(
            bg_path.read_text(encoding="utf-8").replace("clearAndSetSemantics", "boxScope", 1),
            encoding="utf-8",
        )
        errors = check_tree(root)
        check(
            "语义清空锚点缺失必须被拒（[H3]）",
            any("[H3]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 5：空扫描面（无 strings.xml）→ fail-closed 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        (root / "app/src/main/res/values/strings.xml").unlink()
        errors = check_tree(root)
        check(
            "扫描面为空必须 fail-closed（[H1]）",
            any("[H1]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 6：§17 双语微标签丢值（SECTION_EN 少一个英文值）→ [H2b] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        decor_path = root / PATH_DECOR
        decor_path.write_text(
            decor_path.read_text(encoding="utf-8").replace(
                f'"{FROZEN_SECTION_EN[0]}",', "", 1
            ),
            encoding="utf-8",
        )
        errors = check_tree(root)
        check(
            "双语微标签丢值必须被拒（[H2b]）",
            any("[H2b]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 7：双语微标签进 strings.xml → [H1] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        _write(
            root=root,
            rel="feature/settings/src/main/res/values/strings.xml",
            text=(
                '<resources>\n'
                f'    <string name="hud_section">{FROZEN_SECTION_EN[1]}</string>\n'
                '</resources>\n'
            ),
        )
        errors = check_tree(root)
        check(
            "双语微标签进 strings.xml 必须被拒（[H1]）",
            any("[H1]" in e for e in errors),
            f"→ {errors}",
        )

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— hud_decoration_lint 门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ hud_decoration_lint 全部夹具符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    errors = check_tree(REPO_ROOT)
    if errors:
        print("::error::hud_decoration_lint 发现以下问题：", file=sys.stderr)
        for e in errors:
            print(e, file=sys.stderr)
        return 1
    print(
        f"✅ hud_decoration_lint 通过：{len(FROZEN_MARKERS)} 个装饰串 + "
        f"{len(FROZEN_SECTION_EN)} 个双语章节微标签零 strings.xml，"
        "冻结表三源同值，语义清空锚点在位"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
