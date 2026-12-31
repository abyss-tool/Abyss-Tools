#!/usr/bin/env python3
"""hud_global_coverage_lint.py —— N-UI-008 深渊 HUD 全局覆盖门禁（第 22 步）。

M5「全局覆盖 + 样貌升级」的静态防线（漂移即红，fail-closed）：

  [C1] 十处消费锚点在位：AbyssCard / Components×6 / Glass / HudBackground /
       HudChrome / HudNavRail / AbyssRoot / PagingShellRoot /
       ComposeTabFragment / MpkgOpenActivity 均接 HUD 旁路分支，缺一处即红
       （防「底栏红黑、二级页退回 M3 默认圆角」的覆盖回潮；
       §14 赛博布局批次：AbyssRoot 舰轨派发 + HudNavRail 零消费面
       双锚点入列）；
  [C2] 四个装配点在位：MainActivity / MpkgOpenActivity / ComposeTabFragment /
       PagingShellRoot 各自外包 `HudTheme { }`；
  [C3] 隔离红线：Theme.kt 不得出现 `LocalHudTheme provides`；
       `effectiveDynamic = dynamicColor && !mono && !cyberpunk` 裁决不得改写；
  [C4] 关闭态零漂移：HudTheme wrapper 必须由单一通道下发（合并批次：
       `val hudActive = enabled && !mono` —— 赛博档即本主题，mono 早退
       优先），关闭时 contract 为 null；
  [C5] 装饰层语义清空：HudBackground.kt 持有 `clearAndSetSemantics { }`。

职责边界：色板 / 对比度 / 动效矩阵由 HudThemeTest 承担；装饰串冻结由第 21 步
hud_decoration_lint.py 承担。本脚本只钉「覆盖面 / 装配点 / 隔离红线」。

用法：
  python3 tools/hud_global_coverage_lint.py
  python3 tools/hud_global_coverage_lint.py --self-test
"""

from __future__ import annotations

import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# ── 路径契约 ─────────────────────────────────────────────────────────────
DS = "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem"
HUD = f"{DS}/theme/hud"
COMPONENT = f"{DS}/component"
GLASS = f"{DS}/glass"
APP = "app/src/main/kotlin/com/abyss/tools"

PATH_CHROME = f"{HUD}/HudChrome.kt"
PATH_BACKGROUND = f"{HUD}/HudBackground.kt"
PATH_RAIL = f"{HUD}/HudNavRail.kt"
PATH_WRAPPER = f"{HUD}/HudTheme.kt"
PATH_THEME = f"{DS}/theme/Theme.kt"
PATH_CARD = f"{COMPONENT}/AbyssCard.kt"
PATH_COMPONENTS = f"{COMPONENT}/Components.kt"
PATH_GLASS = f"{GLASS}/Glass.kt"
PATH_ROOT = f"{APP}/ui/AbyssRoot.kt"
# P8-A 拆分（N-ENG-012 台账销记，2026-12-30）：AnimatedContent 派发迁至
# AbyssScreenHost.kt，HUD 覆盖层 / 舰轨 / 舰坞接线迁至 AbyssChromeLayout.kt
# —— 消费锚点随迁移重新钉定（语义不变：App 壳三文件合计覆盖原锚点集）。
PATH_HOST = f"{APP}/ui/AbyssScreenHost.kt"
PATH_SHELL = f"{APP}/ui/AbyssChromeLayout.kt"
PATH_PAGING = f"{APP}/ui/paging/PagingShellRoot.kt"
PATH_TAB = f"{APP}/ui/paging/ComposeTabFragment.kt"
PATH_MPKG = f"{APP}/MpkgOpenActivity.kt"
PATH_MAIN = f"{APP}/MainActivity.kt"


def _read(root: Path, rel: str) -> str | None:
    p = root / rel
    if not p.is_file():
        return None
    return p.read_text(encoding="utf-8", errors="replace")


def _require(
    errors: list[str],
    root: Path,
    rel: str,
    markers: tuple[str, ...],
    code: str,
) -> None:
    text = _read(root, rel)
    if text is None:
        errors.append(f"  · [{code}] 找不到消费锚点文件 {rel}（覆盖面回潮？）")
        return
    for marker in markers:
        if marker not in text:
            errors.append(
                f"  · [{code}] {rel} 缺少 HUD 旁路锚点 {marker!r}"
                "（M5 全局覆盖：九处消费面必须同批接线）"
            )


def check_consumer_anchors(root: Path) -> list[str]:
    """[C1] 九处消费锚点 + HudChrome 单件。"""
    errors: list[str] = []
    _require(
        errors, root, PATH_CARD,
        ("LocalHudTheme.current", "HudTokens.Surface", "hudPanelChrome"),
        "C1",
    )
    _require(
        errors, root, PATH_COMPONENTS,
        (
            "LocalHudTheme.current",
            "hudBranchActive",
            "HudTokens.Amber",
            "HudTokens.Cyan",
            "HudChrome.BandHeight",
            "hudPanelChrome",
        ),
        "C1",
    )
    components = _read(root, PATH_COMPONENTS)
    if components is not None and components.count("hudBranchActive") < 6:
        errors.append(
            "  · [C1] Components.kt 的 HUD 分支不足 6 处"
            "（SectionHeader / hudHeaderDivider / warnStatic / maxStatic / "
            "InfoRow / ListRowCard 必须逐处接线）"
        )
    _require(
        errors, root, PATH_GLASS,
        ("LocalHudTheme.current", "HudTokens.Surface", "hudPanelChrome"),
        "C1",
    )
    _require(
        errors, root, PATH_BACKGROUND,
        ("drawHudGlobalChrome", "HudHexRadar", "HudChrome.BandHeight"),
        "C1",
    )
    _require(
        errors, root, PATH_CHROME,
        (
            "GlowEndFraction",
            "BandHeight",
            "SideRailWidth",
            "CornerArm",
            "HexRadius",
            "fun Modifier.hudPanelChrome",
            "fun HudHexRadar",
        ),
        "C1",
    )
    # §14 赛博布局批次：开启态整体布局 —— 左舷舰轨双锚点（组件在位 +
    # 装饰微码语义清空）；AbyssRoot 布局派发接线。
    _require(
        errors, root, PATH_RAIL,
        (
            "fun HudGlassNavRail(",
            "LocalHudTheme.current",
            "hudPanelChrome",
            "clearAndSetSemantics { }",
        ),
        "C1",
    )
    _require(
        errors, root, PATH_ROOT,
        ("LocalHudTheme.current != null",),
        "C1",
    )
    _require(
        errors, root, PATH_HOST,
        ("Modifier.hudBackdrop()",),
        "C1",
    )
    _require(
        errors, root, PATH_SHELL,
        (
            # §18 去遮挡：App 壳 HudOverlay 携 contentInsetEnd（舰轨避让）
            # —— 锚点随调用签名同批收紧。
            "HudOverlay(contentInsetEnd",
            "HudGlassNavRail(",
        ),
        "C1",
    )
    _require(
        errors, root, PATH_PAGING,
        ("hudBackdrop()", "HudOverlay()"),
        "C1",
    )
    _require(errors, root, PATH_TAB, ("HudOverlay()",), "C1")
    _require(
        errors, root, PATH_MPKG,
        ("hudBackdrop()", "HudOverlay()"),
        "C1",
    )
    return errors


def check_assembly_points(root: Path) -> list[str]:
    """[C2] 四个独立 composition 的 HudTheme wrapper 接线。"""
    errors: list[str] = []
    for rel in (PATH_MAIN, PATH_MPKG, PATH_TAB, PATH_PAGING):
        text = _read(root, rel)
        if text is None:
            errors.append(f"  · [C2] 找不到装配点文件 {rel}")
        elif "HudTheme(" not in text:
            errors.append(
                f"  · [C2] {rel} 未外包 HudTheme {{ }}（四装配点必须同档）"
            )
    return errors


def check_isolation_redlines(root: Path) -> list[str]:
    """[C3] 隔离红线：Theme.kt 零 HUD 注入 + dynamic 裁决不改写。"""
    errors: list[str] = []
    theme = _read(root, PATH_THEME)
    if theme is None:
        errors.append(f"  · [C3] 找不到 {PATH_THEME}")
    else:
        if "LocalHudTheme provides" in theme:
            errors.append(
                "  · [C3] Theme.kt 出现 `LocalHudTheme provides`"
                "（HUD 只能经 HudTheme wrapper 单通道下发，禁止污染 AbyssTheme）"
            )
        if "effectiveDynamic = dynamicColor && !mono && !cyberpunk" not in theme:
            errors.append(
                "  · [C3] Theme.kt 的 effectiveDynamic 裁决被改写"
                "（必须保持 `dynamicColor && !mono && !cyberpunk`）"
            )
    wrapper = _read(root, PATH_WRAPPER)
    if wrapper is None:
        errors.append(f"  · [C3] 找不到 {PATH_WRAPPER}")
    elif "LocalHudTheme provides contract" not in wrapper:
        errors.append(
            "  · [C3] HudTheme.kt 未由 wrapper 单一通道下发 LocalHudTheme"
        )
    return errors


def check_disabled_zero_drift(root: Path) -> list[str]:
    """[C4] 关闭态零漂移：enabled=false → contract=null。"""
    text = _read(root, PATH_WRAPPER)
    if text is None:
        return [f"  · [C4] 找不到 {PATH_WRAPPER}"]
    errors: list[str] = []
    if "val hudActive = enabled && !mono" not in text:
        errors.append(
            "  · [C4] HudTheme wrapper 缺少 `val hudActive = enabled && !mono`"
            "（合并批次：mono 档必须早退，HUD 不接管；赛博档即本主题）"
        )
    if "val contract = if (hudActive)" not in text:
        errors.append(
            "  · [C4] HudTheme wrapper 缺少 `val contract = if (hudActive)` 单通道"
            "（关闭态必须提供 null，AC-1 零漂移）"
        )
    if "else" not in text or "null" not in text:
        errors.append(
            "  · [C4] HudTheme wrapper 关闭分支未回落 null（AC-1 零漂移）"
        )
    return errors


def check_decor_semantics(root: Path) -> list[str]:
    """[C5] 装饰层语义清空锚点。"""
    text = _read(root, PATH_BACKGROUND)
    if text is None:
        return [f"  · [C5] 找不到装饰层 {PATH_BACKGROUND}"]
    if "clearAndSetSemantics { }" not in text:
        return [
            "  · [C5] HudBackground 装饰层未清空语义"
            "（`clearAndSetSemantics { }` 锚点缺失，AC-5）"
        ]
    return []


def check_tree(root: Path) -> list[str]:
    """全部五类断言；返回错误清单（空 = 通过）。root 可注入（--self-test）。"""
    errors: list[str] = []
    errors += check_consumer_anchors(root)
    errors += check_assembly_points(root)
    errors += check_isolation_redlines(root)
    errors += check_disabled_zero_drift(root)
    errors += check_decor_semantics(root)
    return errors


# ═════════════════════════════ 自测基线 ═════════════════════════════════

def _write(root: Path, rel: str, text: str) -> None:
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


def _fixture_root(td: Path) -> Path:
    """最小合规夹具：九锚点 + 四装配点 + 隔离红线 + 关闭态 + 语义清空。"""
    _write(td, PATH_CHROME, "\n".join([
        "object HudChrome {",
        "  const val GlowEndFraction = 0.42f",
        "  val BandHeight = 3.dp",
        "  val SideRailWidth = 2.dp",
        "  val CornerArm = 10.dp",
        "  val HexRadius = 14.dp",
        "}",
        "fun Modifier.hudPanelChrome(shape: Shape) = this",
        "fun HudHexRadar() {}",
    ]) + "\n")
    _write(td, PATH_BACKGROUND, "\n".join([
        "fun Modifier.hudBackdrop() = drawBehind { drawHudGlobalChrome(tokens, profile) }",
        "fun HudOverlay() { Box(Modifier.clearAndSetSemantics { }) }",
        "fun HudHexRadar() {}",
        "val band = HudChrome.BandHeight",
    ]) + "\n")
    _write(td, PATH_WRAPPER, "\n".join([
        "fun HudTheme(enabled: Boolean) {",
        "  val hudActive = enabled && !mono",
        "  val contract = if (hudActive) DefaultHudTheme() else null",
        "  CompositionLocalProvider(LocalHudTheme provides contract) {}",
        "}",
    ]) + "\n")
    _write(td, PATH_THEME, "\n".join([
        "val effectiveDynamic = dynamicColor && !mono && !cyberpunk",
        "// HUD injection is forbidden here",
    ]) + "\n")
    _write(td, PATH_CARD, "\n".join([
        "val hud = LocalHudTheme.current",
        "color = HudTokens.Surface",
        "modifier.hudPanelChrome(shape)",
    ]) + "\n")
    components = "\n".join([
        "val hudBranchActive = LocalHudTheme.current != null",
        "HudTokens.Amber",
        "HudTokens.Cyan",
        "HudChrome.BandHeight",
        "hudPanelChrome",
    ] + ["if (hudBranchActive) {}"] * 6) + "\n"
    _write(td, PATH_COMPONENTS, components)
    _write(td, PATH_GLASS, "\n".join([
        "val hud = LocalHudTheme.current",
        "color = HudTokens.Surface",
        "modifier.hudPanelChrome(shape)",
    ]) + "\n")
    _write(td, PATH_ROOT, "LocalHudTheme.current != null\n")
    _write(td, PATH_HOST, "Modifier.hudBackdrop()\n")
    _write(td, PATH_SHELL, "HudOverlay(contentInsetEnd = 0.dp)\nHudGlassNavRail(\n")
    _write(td, PATH_PAGING, "hudBackdrop()\nHudOverlay()\nHudTheme(\n")
    _write(td, PATH_TAB, "HudOverlay()\nHudTheme(\n")
    _write(td, PATH_MPKG, "hudBackdrop()\nHudOverlay()\nHudTheme(\n")
    _write(td, PATH_MAIN, "HudTheme(\n")
    _write(td, PATH_RAIL, "\n".join([
        "fun HudGlassNavRail() {",
        "  val hud = LocalHudTheme.current",
        "  Box(Modifier.hudPanelChrome(shape))",
        "  Text(\"x\", Modifier.clearAndSetSemantics { })",
        "}",
    ]) + "\n")
    return td


def self_test() -> int:
    """门禁自身回归自检（--self-test）：六夹具，坏输入必须被拒。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    # 夹具 1：合规夹具必须全绿（不误报）
    with tempfile.TemporaryDirectory() as td:
        errors = check_tree(_fixture_root(Path(td)))
        check("合规夹具零违例（不误报）", errors == [], f"→ {errors}")

    # 夹具 2：消费锚点丢失 → [C1] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        _write(root, PATH_CARD, "val hud = LocalHudTheme.current\n")
        errors = check_tree(root)
        check(
            "消费锚点丢失必须被拒（[C1]）",
            any("[C1]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 3：装配点缺 HudTheme → [C2] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        _write(root, PATH_TAB, "HudOverlay()\n")
        errors = check_tree(root)
        check(
            "装配点缺 HudTheme 必须被拒（[C2]）",
            any("[C2]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 4：Theme.kt 出现 LocalHudTheme provides → [C3] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        theme = (root / PATH_THEME).read_text(encoding="utf-8")
        _write(
            root,
            PATH_THEME,
            theme.replace(
                "// HUD injection is forbidden here",
                "LocalHudTheme provides contract",
            ),
        )
        errors = check_tree(root)
        check(
            "Theme.kt 注入 HUD 必须被拒（[C3]）",
            any("[C3]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 5：关闭态未回落 null → [C4] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        wrapper = (root / PATH_WRAPPER).read_text(encoding="utf-8")
        _write(
            root,
            PATH_WRAPPER,
            wrapper.replace("val contract = if (hudActive) DefaultHudTheme() else null", "val contract = DefaultHudTheme()"),
        )
        errors = check_tree(root)
        check(
            "关闭态未回落 null 必须被拒（[C4]）",
            any("[C4]" in e for e in errors),
            f"→ {errors}",
        )

    # 夹具 6：装饰层语义清空消失 → [C5] 必须报
    with tempfile.TemporaryDirectory() as td:
        root = _fixture_root(Path(td))
        bg = (root / PATH_BACKGROUND).read_text(encoding="utf-8")
        _write(root, PATH_BACKGROUND, bg.replace("clearAndSetSemantics { }", "boxScope"))
        errors = check_tree(root)
        check(
            "语义清空锚点缺失必须被拒（[C5]）",
            any("[C5]" in e for e in errors),
            f"→ {errors}",
        )

    if failed:
        print(
            f"[self-test] ✗ {failed} 例不符 —— hud_global_coverage_lint 门禁回归失败",
            file=sys.stderr,
        )
        return 1
    print("[self-test] ✓ hud_global_coverage_lint 全部夹具符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    errors = check_tree(REPO_ROOT)
    if errors:
        print("::error::hud_global_coverage_lint 发现以下问题：", file=sys.stderr)
        for e in errors:
            print(e, file=sys.stderr)
        return 1
    print(
        "✅ hud_global_coverage_lint 通过：十处消费锚点 / 四装配点 / "
        "隔离红线 / 关闭态零漂移 / 语义清空五类断言全部在位"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
