#!/usr/bin/env python3
"""check_nightcity_similarity.py —— FEAT-046 夜之城 HUD 皮肤门禁（第 19 步）。

「相似度 ≥75%」（FEAT-046 §5）的静态可验收部分 —— 五类断言，漂移即红：

  [S1] 冻结色板校验：NightCityColors 12 token 与规格 FEAT-046 §3 冻结表
       逐 hex 相等（漂移 = 相似度契约失守，fail-closed）；
  [S2] WCAG 对比度红线：正文 / 信息层 ≥4.5:1、图形 ≥3:1（T07 无障碍
       红线 —— 正文恒 TextPrimary，暗红只用于非文本结构线）；
  [S3] fail-closed 解析：CyberpunkSkin.parse 未知 / 损坏值必须回落
       VIDEO_NEON（与 CyberpunkAccent.parse / ThemeFlags 同源纪律）；
  [S4] 关闭态零漂移守卫：AbyssTheme 皮肤参数默认 VIDEO_NEON、
       LocalCyberpunkSkin 缺省 VIDEO_NEON、皮肤分发仅嵌套在 cyberpunk
       分支内、四装配点（MainActivity / PagingShellRoot / ComposeTabFragment
       / MpkgOpenActivity）全部接线 —— 关闭态与基线零差异的结构性保证；
  [S5] SkinGuard 功能层零改动红线：NightCity / NCITY 引用只允许出现在
       core/designsystem、feature/settings 皮肤卡（SettingsScreen.kt）、
       app 壳装配点、docs 与 tools；出现在 core:{common,update,plugin,
       shell,linux-runtime,wallpaper-bridge,preview,appearance} / vendor /
       plugin-sdk / 其余 feature 页即红（FEAT-046 §7 硬边界）。

职责边界：D1-D7 加权评分的 golden 截图通道（色直方图相关系数 / 近黑
占比 ≥45% / 青面积 ≤3% / SSIM）依赖三张参考图裁切基准落
core/designsystem/src/test/resources/nightcity/，随 FEAT-046 M5 验收
批次接入（NightCityGoldenTest，复用 EffectBadgeGoldenTest 基线机制）；
本脚本先行钉死静态面，与 CyberpunkSkinTest 单测互为双保险。

用法：
  python3 tools/check_nightcity_similarity.py             # CI / 本地门禁
  python3 tools/check_nightcity_similarity.py --self-test # 门禁自测（自动
                                                          # 纳入 [7/19] 基线）
"""

from __future__ import annotations

import math
import re
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# ── [S1] 冻结色板（FEAT-046 §3 表，与规格文档 / 单测三源同值）──────────────
FROZEN_PALETTE: dict[str, str] = {
    "Bg": "080405",
    "Surface": "14090C",
    "SurfaceAlt": "1E0C10",
    "LineDim": "6E1F24",
    "Line": "C8363C",
    "LineBright": "FF4A4F",
    "AccentCyan": "25A6B4",
    "AccentCyanDim": "2D7B86",
    "TextPrimary": "F0DAD8",
    "TextSecondary": "A87373",
    "TextGhost": "5A3033",
    "WarnAmber": "D8A03A",
}

# ── [S2] 对比度红线表（前景, 背景, 下限, 说明）────────────────────────────
CONTRACT_FLOOR: tuple[float, float] = (4.5, 3.0)  # 信息层 / 图形与大字
CONTRAST_RULES: list[tuple[str, str, float, str]] = [
    ("TextPrimary", "Bg", 4.5, "正文暖白 on 近黑主底"),
    ("TextPrimary", "Surface", 4.5, "正文暖白 on 面板底"),
    ("TextPrimary", "SurfaceAlt", 4.5, "正文暖白 on 次级面板"),
    ("TextSecondary", "Bg", 4.5, "次要文字 on 近黑主底"),
    ("TextSecondary", "Surface", 4.5, "次要文字 on 面板底"),
    ("TextSecondary", "SurfaceAlt", 4.5, "次要文字 on 次级面板"),
    ("AccentCyan", "Bg", 4.5, "焦点青 on 近黑主底"),
    ("AccentCyan", "Surface", 4.5, "焦点青 on 面板底"),
    ("LineBright", "Bg", 4.5, "高亮红 on 近黑主底"),
    ("WarnAmber", "Bg", 4.5, "告警琥珀 on 近黑主底"),
    ("Line", "Bg", 3.0, "主描边红 on 近黑主底（图形）"),
    ("Bg", "Line", 3.0, "onPrimary：红底近黑字（图形）"),
]

# ── 路径契约 ─────────────────────────────────────────────────────────────
DS = "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem"
PATH_SKIN = f"{DS}/theme/CyberpunkSkin.kt"
PATH_COLORS = f"{DS}/theme/NightCityColors.kt"
PATH_THEME = f"{DS}/theme/Theme.kt"
PATH_GLITCH = f"{DS}/component/CyberpunkGlitch.kt"
PATH_OVERLAY = f"{DS}/component/NightCityDecor.kt"
ASSEMBLY_POINTS = [
    "app/src/main/kotlin/com/abyss/tools/MainActivity.kt",
    "app/src/main/kotlin/com/abyss/tools/ui/paging/PagingShellRoot.kt",
    "app/src/main/kotlin/com/abyss/tools/ui/paging/ComposeTabFragment.kt",
    "app/src/main/kotlin/com/abyss/tools/MpkgOpenActivity.kt",
]
ASSEMBLY_WIRE_MARK = "cyberpunkSkin = "

# ── [S5] SkinGuard 红线区 ────────────────────────────────────────────────
FORBIDDEN_ZONE_PREFIXES = (
    "core/common/",
    "core/update/",
    "core/plugin/",
    "core/shell/",
    "core/linux-runtime/",
    "core/wallpaper-bridge/",
    "core/preview/",
    "core/appearance/",
    "vendor/",
    "plugin-sdk/",
)
# feature 侧唯一豁免面：设置页皮肤卡（仓储与 Composable 同文件的既有格局）
FEATURE_ALLOWED_FILE_MARKS = ("feature/settings/", "SettingsScreen.kt")
GUARD_TOKENS = ("NightCity", "NCITY")

# [S4] 关闭态零漂移结构锚点（改动这些形态 = 破坏 T01 关闭态契约，须过评审）
ANCHOR_DEFAULT_PARAM = "cyberpunkSkin: CyberpunkSkin = CyberpunkSkin.VIDEO_NEON"
ANCHOR_LOCAL_DEFAULT = "compositionLocalOf { CyberpunkSkin.VIDEO_NEON }"
ANCHOR_NESTED_DISPATCH = "cyberpunk -> if (cyberpunkSkin == CyberpunkSkin.NCITY_HUD)"
ANCHOR_LOCAL_PROVIDES = "LocalCyberpunkSkin provides"
ANCHOR_GLITCH_SKIN_FLIP = "skin != previousSkin"

COLOR_VAL_RE = re.compile(r"val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*Color\(0x([0-9A-Fa-f]{8})\)")


# ═════════════════════════════ 校验实现 ═════════════════════════════════

def _read(root: Path, rel: str) -> str | None:
    p = root / rel
    if not p.is_file():
        return None
    return p.read_text(encoding="utf-8")


def check_frozen_palette(root: Path) -> list[str]:
    """[S1] NightCityColors 12 token 与冻结表逐 hex 相等。"""
    errors: list[str] = []
    text = _read(root, PATH_COLORS)
    if text is None:
        return [f"  · [S1] 找不到冻结色板文件 {PATH_COLORS}"]
    found = dict(COLOR_VAL_RE.findall(text))
    for token, hexs in FROZEN_PALETTE.items():
        actual = found.get(token)
        if actual is None:
            errors.append(f"  · [S1] 冻结 token `{token}` 缺失（FEAT-046 §3 冻结表不得删项）")
        elif actual.upper()[-6:] != hexs.upper():
            # Color(0x…) 为 8 位 ARGB，冻结表口径 = RGB 后 6 位（alpha 恒 FF）
            errors.append(
                f"  · [S1] 冻结 token `{token}` 漂移：#{hexs.upper()} → #{actual.upper()[-6:]}"
                "（色值冻结，改动须过规格评审并同步三源）"
            )
    return errors


def _wcag_luminance(hexs: str) -> float:
    def lin(c: float) -> float:
        return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4

    r, g, b = (int(hexs[i : i + 2], 16) / 255.0 for i in (0, 2, 4))
    return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)


def contrast_ratio(fg: str, bg: str) -> float:
    la, lb = _wcag_luminance(fg), _wcag_luminance(bg)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


def check_contrast(palette: dict[str, str]) -> list[str]:
    """[S2] 冻结表上的 WCAG 对比度红线（纯计算，不读文件）。"""
    errors: list[str] = []
    for fg, bg, floor, what in CONTRAST_RULES:
        f, b = palette.get(fg), palette.get(bg)
        if f is None or b is None:
            errors.append(f"  · [S2] 对比度断言缺源色：{fg}({fg!r}) / {bg}({bg!r})")
            continue
        ratio = contrast_ratio(f, b)
        if ratio + 1e-9 < floor:
            errors.append(
                f"  · [S2] {what} 对比度 {ratio:.2f}:1 低于红线 {floor}:1"
                "（FEAT-046 §3：正文恒 TextPrimary，暗红只用于非文本结构线）"
            )
    return errors


def check_fail_closed(root: Path) -> list[str]:
    """[S3] CyberpunkSkin.parse fail-closed 解析锚点。"""
    errors: list[str] = []
    text = _read(root, PATH_SKIN)
    if text is None:
        return [f"  · [S3] 找不到皮肤枚举文件 {PATH_SKIN}"]
    if "?: VIDEO_NEON" not in text:
        errors.append("  · [S3] CyberpunkSkin.parse 缺 fail-closed 回落（须 `?: VIDEO_NEON`，绝不猜测）")
    if 'VIDEO_NEON("video_neon")' not in text:
        errors.append('  · [S3] 缺持久化键契约 `VIDEO_NEON("video_neon")`')
    if 'NCITY_HUD("ncity_hud")' not in text:
        errors.append('  · [S3] 缺持久化键契约 `NCITY_HUD("ncity_hud")`')
    return errors


def check_zero_drift(root: Path) -> list[str]:
    """[S4] 关闭态零漂移结构锚点 + 四装配点接线。"""
    errors: list[str] = []
    theme = _read(root, PATH_THEME)
    if theme is None:
        errors.append(f"  · [S4] 找不到主题装配文件 {PATH_THEME}")
    else:
        for anchor, why in (
            (ANCHOR_DEFAULT_PARAM, "AbyssTheme 皮肤参数缺省必须 VIDEO_NEON（T01 关闭态契约）"),
            (ANCHOR_LOCAL_DEFAULT, "LocalCyberpunkSkin 缺省必须 VIDEO_NEON（档外无消费面）"),
            (ANCHOR_NESTED_DISPATCH, "皮肤分发必须仅嵌套在 cyberpunk 分支内（关闭态零漂移）"),
            (ANCHOR_LOCAL_PROVIDES, "AbyssTheme 必须下发 LocalCyberpunkSkin"),
        ):
            if anchor not in theme:
                errors.append(f"  · [S4] 主题装配缺结构锚点：{why}（`{anchor}`）")
    glitch = _read(root, PATH_GLITCH)
    if glitch is not None and ANCHOR_GLITCH_SKIN_FLIP not in glitch:
        errors.append("  · [S4] glitch 换档宿主未感知皮肤翻转（FEAT-046 §8：换装转场）")
    overlay = _read(root, PATH_OVERLAY)
    if overlay is not None and "clearAndSetSemantics" not in overlay:
        errors.append("  · [S4] HUD 装饰层未清空语义（T07：不进无障碍树红线）")
    wired = 0
    for rel in ASSEMBLY_POINTS:
        text = _read(root, rel)
        if text is None:
            errors.append(f"  · [S4] 装配点缺失或未接线：{rel}")
        elif ASSEMBLY_WIRE_MARK in text:
            wired += 1
        else:
            errors.append(f"  · [S4] 装配点未接线 cyberpunkSkin：{rel}")
    if wired and wired < len(ASSEMBLY_POINTS):
        errors.append(f"  · [S4] 四装配点仅 {wired}/{len(ASSEMBLY_POINTS)} 接线（壳与 tab / 背景宿主必须同皮肤）")
    return errors


def check_skin_guard(root: Path) -> list[str]:
    """[S5] NightCity / NCITY 引用红线：功能层零改动（FEAT-046 §7 硬边界）。"""
    errors: list[str] = []
    # 红线区一：core 纯 JVM / 引擎模块 + vendor + plugin-sdk（任何引用即红）
    for zone in FORBIDDEN_ZONE_PREFIXES:
        for kt in (root / zone).rglob("*.kt"):
            rel = kt.relative_to(root).as_posix()
            if "/src/test/" in rel or "/src/androidTest/" in rel:
                continue  # 夹具不拦（与 ui_token_lint 同口径）
            text = kt.read_text(encoding="utf-8", errors="replace")
            for token in GUARD_TOKENS:
                if token in text:
                    errors.append(
                        f"  · [S5] 功能层引用红线：{rel} 出现 `{token}`"
                        "（FEAT-046 §7：core 引擎层零改动，表现层归口 core:designsystem）"
                    )
                    break
    # 红线区二：feature 页 —— 唯一豁免面 = 设置页皮肤卡文件（仓储与卡同文件）
    feature_dir = root / "feature"
    if feature_dir.is_dir():
        for kt in feature_dir.rglob("*.kt"):
            rel = kt.relative_to(root).as_posix()
            if "/src/test/" in rel or "/src/androidTest/" in rel:
                continue
            allowed = all(mark in rel for mark in FEATURE_ALLOWED_FILE_MARKS)
            if allowed:
                continue
            text = kt.read_text(encoding="utf-8", errors="replace")
            for token in GUARD_TOKENS:
                if token in text:
                    errors.append(
                        f"  · [S5] feature 页越界引用：{rel} 出现 `{token}`"
                        "（皮肤消费唯一豁免面 = feature/settings/SettingsScreen.kt，"
                        "其余页面经 M3 批次统一适配）"
                    )
                    break
    return errors


def check_tree(root: Path) -> list[str]:
    """全部五类断言；返回错误清单（空 = 通过）。root 可注入（--self-test 夹具）。"""
    errors: list[str] = []
    errors += check_frozen_palette(root)
    # [S2] 以冻结表为源计算（门禁钉契约表，不信任文件里的实时值绕过）
    errors += check_contrast(FROZEN_PALETTE)
    errors += check_fail_closed(root)
    errors += check_zero_drift(root)
    errors += check_skin_guard(root)
    return errors


# ═════════════════════════════ 自测基线 ═════════════════════════════════

def _write(root: Path, rel: str, text: str) -> None:
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


def _fixture_tree(root: Path) -> None:
    """最小合法夹具（与真实仓同构布局，供坏输入逐项破坏）。"""
    palette_src = "object NightCityColors {\n" + "".join(
        f'    val {n} = Color(0xFF{h})\n' for n, h in FROZEN_PALETTE.items()
    ) + "}\n"
    _write(root, PATH_COLORS, palette_src)
    _write(
        root,
        PATH_SKIN,
        'enum class CyberpunkSkin(val key: String) {\n'
        '    VIDEO_NEON("video_neon"),\n'
        '    NCITY_HUD("ncity_hud");\n'
        "    companion object {\n"
        "        fun parse(raw: String?): CyberpunkSkin =\n"
        "            entries.firstOrNull { it.key == raw } ?: VIDEO_NEON\n"
        "    }\n"
        "}\n",
    )
    theme_src = (
        "val LocalCyberpunkSkin = compositionLocalOf { CyberpunkSkin.VIDEO_NEON }\n"
        "fun AbyssTheme(\n"
        f"    cyberpunkSkin: CyberpunkSkin = CyberpunkSkin.VIDEO_NEON,\n"
        ") {\n"
        "    val colorScheme = when {\n"
        f"        {ANCHOR_NESTED_DISPATCH} {{\n"
        "            nightCityColorScheme()\n"
        "        } else {\n"
        "            cyberpunkColorSchemeOf(cyberpunkAccent)\n"
        "        }\n"
        "    }\n"
        f"    {ANCHOR_LOCAL_PROVIDES} if (cyberpunk) cyberpunkSkin else CyberpunkSkin.VIDEO_NEON,\n"
        "}\n"
    )
    _write(root, PATH_THEME, theme_src)
    _write(root, PATH_GLITCH, f"val x = \"{ANCHOR_GLITCH_SKIN_FLIP}\"\n")
    _write(root, PATH_OVERLAY, "val semantics = clearAndSetSemantics\n")
    for rel in ASSEMBLY_POINTS:
        _write(root, rel, f"val wire = \"{ASSEMBLY_WIRE_MARK}registry.settings.cyberpunkSkin\"\n")


def self_test() -> int:
    """门禁自身回归自检（--self-test）：一组「必须被拒」的坏输入夹具。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    # 夹具 0：合法树必须全绿（防止「什么都报」的失灵形态）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        check("合法夹具零错误（空跑通过 ≠ 规则失灵）", check_tree(root) == [],
              f"→ {check_tree(root)[:2]}")

    # 夹具 1：色板漂移必须被点名（token + 新旧值）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_COLORS
        p.write_text(p.read_text(encoding="utf-8").replace("080405", "1A1A1A"), encoding="utf-8")
        errs = check_tree(root)
        check("色板漂移被拒并点名 token 与色值",
              any("[S1]" in e and "`Bg`" in e and "080405" in e for e in errs),
              f"→ {errs[:2]}")

    # 夹具 2：低对比色板必须被拒（TextSecondary 换近黑 → 4.5 红线失守）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        drifted = dict(FROZEN_PALETTE)
        drifted["TextSecondary"] = "2A2022"
        check("低对比色板被拒并点名对比度",
              any("[S2]" in e and "对比度" in e for e in check_contrast(drifted)),
              )

    # 夹具 3：fail-closed 回落被删必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_SKIN
        p.write_text(p.read_text(encoding="utf-8").replace("?: VIDEO_NEON", "?: entries.last()"),
                     encoding="utf-8")
        check("fail-closed 回落缺失被拒", any("[S3]" in e for e in check_tree(root)))

    # 夹具 4：装配点接线被删必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / ASSEMBLY_POINTS[0]
        p.write_text("val wire = \"mono only\"\n", encoding="utf-8")
        check("装配点未接线被拒并点名文件",
              any("[S4]" in e and ASSEMBLY_POINTS[0] in e for e in check_tree(root)))

    # 夹具 5：功能层越界引用必须被拒（core:update + feature 页双区）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, "core/update/src/main/kotlin/x/Engine.kt",
               "val leak = NightCityColors.Bg\n")
        _write(root, "feature/dashboard/src/main/kotlin/y/DashboardScreen.kt",
               "val leak2 = NCITY_HUD\n")
        errs = check_tree(root)
        check("core:update 越界被拒",
              any("[S5]" in e and "core/update" in e for e in errs))
        check("feature 页越界被拒（豁免面外）",
              any("[S5]" in e and "feature/dashboard" in e for e in errs))

    # 夹具 6：设置页皮肤卡是唯一 feature 豁免面（引用必须放行）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, "feature/settings/src/main/kotlin/com/abyss/tools/feature/settings/SettingsScreen.kt",
               "val card = CyberpunkSkin.NCITY_HUD\n")
        check("设置页皮肤卡豁免放行",
              not any("[S5]" in e and "SettingsScreen" in e for e in check_tree(root)))

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— 夜之城门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ check_nightcity_similarity 全部夹具符合预期")
    return 0


# ═════════════════════════════ 入口 ═════════════════════════════════════

def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    errors = check_tree(REPO_ROOT)
    if errors:
        print("::error::FEAT-046 夜之城皮肤门禁发现以下问题：", file=sys.stderr)
        for e in errors:
            print(e, file=sys.stderr)
        return 1
    print("✅ 夜之城皮肤门禁通过：冻结色板 12 token / 对比度红线 12 条 / "
          "fail-closed / 关闭态零漂移 / SkinGuard 全绿")
    return 0


if __name__ == "__main__":
    sys.exit(main())
