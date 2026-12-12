#!/usr/bin/env python3
"""check_nightcity_similarity.py —— FEAT-046 夜之城 HUD 主题门禁（第 19 步）。

v0.12.33 合并批次（用户指令「霓虹夜城与夜之城HUD合并、保留强调色选项」）
后的静态可验收部分 —— 六类断言，漂移即红：

  [S1] 冻结色板校验：NightCityColors 12 token + 合并批次青 / 黄线族
       与规格 FEAT-046 §3 冻结表逐 hex 相等（漂移 = 相似度契约失守，
       fail-closed）；
  [S2] WCAG 对比度红线：正文 / 信息层 ≥4.5:1、图形 ≥3:1（T07 无障碍
       红线 —— 正文恒 TextPrimary，暗红只用于非文本结构线）；
  [S3] fail-closed 解析：CyberpunkAccent.parse 未知 / 损坏值必须回落
       EYE_RED（合并后强调色即整档唯一变体维度，绝不猜测）；
  [S3b] 皮肤档回潮红线：`CyberpunkSkin` / `LocalCyberpunkSkin` /
       `cyberpunkSkin` 在全部 main 源集零出现（合并裁决的回归守卫 ——
       皮肤档必须保持删除态，再入仓即红）；
  [S4] 关闭态零漂移守卫：AbyssTheme 强调色参数默认 EYE_RED、
       LocalCyberpunkAccent 缺省 EYE_RED、夜之城分发仅嵌套在 cyberpunk
       分支内、四装配点全部接线 accent（壳与 tab / 背景宿主同档）；
  [S5] SkinGuard 功能层零改动红线：NightCity / NCITY 引用只允许出现在
       core/designsystem、feature/settings 皮肤卡（SettingsScreen.kt）、
       app 壳装配点、docs 与 tools；出现在 core:{common,update,plugin,
       shell,linux-runtime,wallpaper-bridge,preview,appearance} / vendor /
       plugin-sdk / 其余 feature 页即红（FEAT-046 §7 硬边界）。

职责边界：D1-D7 加权评分的 golden 截图通道（色直方图相关系数 / 近黑
占比 ≥45% / 青面积 ≤3% / SSIM）依赖三张参考图裁切基准落
core/designsystem/src/test/resources/nightcity/，随 FEAT-046 M5 验收
批次接入（NightCityGoldenTest，复用 EffectBadgeGoldenTest 基线机制）；
本脚本先行钉死静态面，与 NightCityAccentTest 单测互为双保险。

用法：
  python3 tools/check_nightcity_similarity.py             # CI / 本地门禁
  python3 tools/check_nightcity_similarity.py --self-test # 门禁自测（自动
                                                          # 纳入 [7/19] 基线）
"""

from __future__ import annotations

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

# ── [S1b] 合并批次线族冻结表（v0.12.33：骨架冻结共享，线族随强调色换装）──
# 键 = <对象>.<token>；对象内 token 名与骨架表重名（Line/LineBright…），
# 故按对象块作用域解析（不能并进 FROZEN_PALETTE 平面表）。
FROZEN_LINE_FAMILIES: dict[str, str] = {
    "NightCityCyan.Line": "25A6B4",
    "NightCityCyan.LineBright": "35E0FF",
    "NightCityCyan.LineDim": "1F5A64",
    "NightCityCyan.Focus": "D8A03A",
    "NightCityCyan.Warn": "FF4A4F",
    "NightCityCyan.PrimaryContainer": "161C20",
    "NightCityCyan.SecondaryContainer": "2C1B12",
    "NightCityCyan.TertiaryContainer": "301114",
    "NightCityYellow.Line": "D8A03A",
    "NightCityYellow.LineBright": "FCEE0A",
    "NightCityYellow.LineDim": "6B5218",
    "NightCityYellow.Focus": "25A6B4",
    "NightCityYellow.Warn": "FF4A4F",
    "NightCityYellow.PrimaryContainer": "2C1B12",
    "NightCityYellow.SecondaryContainer": "161C20",
    "NightCityYellow.TertiaryContainer": "301114",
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

# 合并批次线族对比度（键 = FROZEN_LINE_FAMILIES 同名口径；Bg = 共享骨架）
LINE_FAMILY_CONTRAST_RULES: list[tuple[str, str, float, str]] = [
    ("NightCityCyan.Line", "25A6B4", "080405", 3.0, "青主描边 on Bg（图形）"),
    ("NightCityCyan.LineBright", "35E0FF", "080405", 4.5, "亮青 on Bg"),
    ("NightCityCyan.Focus", "D8A03A", "080405", 4.5, "琥珀焦点 on Bg"),
    ("NightCityYellow.Line", "D8A03A", "080405", 3.0, "琥珀描边 on Bg（图形）"),
    ("NightCityYellow.LineBright", "FCEE0A", "080405", 4.5, "荧光黄 on Bg"),
    ("NightCityYellow.Focus", "25A6B4", "080405", 4.5, "青焦点 on Bg"),
    ("NightCityCyan.LineBright", "35E0FF", "161C20", 4.5, "亮青 on 青容器"),
    ("NightCityCyan.Focus", "D8A03A", "2C1B12", 4.5, "琥珀 on 琥珀容器"),
    ("NightCityCyan.Warn", "FF4A4F", "301114", 4.5, "告警红 on 红容器"),
    ("NightCityYellow.LineBright", "FCEE0A", "2C1B12", 4.5, "荧光黄 on 黄容器"),
    ("NightCityYellow.Focus", "25A6B4", "161C20", 4.5, "青焦点 on 青容器"),
    ("NightCityYellow.Warn", "FF4A4F", "301114", 4.5, "告警红 on 红容器"),
]

# ── 路径契约 ─────────────────────────────────────────────────────────────
DS = "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem"
PATH_COLORS = f"{DS}/theme/NightCityColors.kt"
PATH_THEME = f"{DS}/theme/Theme.kt"
PATH_ACCENT = f"{DS}/theme/CyberpunkColors.kt"
PATH_GLITCH = f"{DS}/component/CyberpunkGlitch.kt"
PATH_OVERLAY = f"{DS}/component/NightCityDecor.kt"
ASSEMBLY_POINTS = [
    "app/src/main/kotlin/com/abyss/tools/MainActivity.kt",
    "app/src/main/kotlin/com/abyss/tools/ui/paging/PagingShellRoot.kt",
    "app/src/main/kotlin/com/abyss/tools/ui/paging/ComposeTabFragment.kt",
    "app/src/main/kotlin/com/abyss/tools/MpkgOpenActivity.kt",
]
ASSEMBLY_WIRE_MARK = "cyberpunkAccent = "
# 皮肤档回潮红线扫描的 main 源集（docs / tools / release-notes / 测试夹具
# 为历史记录，不在扫描面 —— 语义为「源码不得再消费皮肤档」）。
SKIN_REGRESSION_GLOBS = [
    "core/*/src/main/**/*.kt",
    "feature/*/src/main/**/*.kt",
    "app/src/main/**/*.kt",
    "plugin-sdk/**/*.kt",
    "vendor/**/*.kt",
]
SKIN_REGRESSION_TOKENS = ("CyberpunkSkin", "LocalCyberpunkSkin", "cyberpunkSkin")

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
ANCHOR_DEFAULT_PARAM = "cyberpunkAccent: CyberpunkAccent = CyberpunkAccent.EYE_RED"
ANCHOR_LOCAL_DEFAULT = "compositionLocalOf { CyberpunkAccent.EYE_RED }"
ANCHOR_NESTED_DISPATCH = "cyberpunk -> nightCityColorScheme(cyberpunkAccent)"
ANCHOR_LOCAL_PROVIDES = "LocalCyberpunkAccent provides"
ANCHOR_GLITCH_ACCENT_FLIP = "accent != previousAccent"

COLOR_VAL_RE = re.compile(r"val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*Color\(0x([0-9A-Fa-f]{8})\)")
OBJECT_BLOCK_RE = re.compile(r"object\s+(\w+)\s*\{(.*?)\n\}", re.S)


# ═════════════════════════════ 校验实现 ═════════════════════════════════

def _read(root: Path, rel: str) -> str | None:
    p = root / rel
    if not p.is_file():
        return None
    return p.read_text(encoding="utf-8")


def check_frozen_palette(root: Path) -> list[str]:
    """[S1] NightCityColors 12 token + 线族冻结表逐 hex 相等。"""
    errors: list[str] = []
    text = _read(root, PATH_COLORS)
    if text is None:
        return [f"  · [S1] 找不到冻结色板文件 {PATH_COLORS}"]
    # 按 object 块作用域解析：骨架表与线族 token 名重名（Line/LineDim…），
    # 平面 findall 会被后定义的线族值覆写 —— 逐对象块解析后用限定名查询。
    scoped: dict[str, str] = {}
    for m in OBJECT_BLOCK_RE.finditer(text):
        obj, body = m.group(1), m.group(2)
        for token, hexs in COLOR_VAL_RE.findall(body):
            scoped[f"{obj}.{token}"] = hexs
    for token, hexs in FROZEN_PALETTE.items():
        actual = scoped.get(f"NightCityColors.{token}")
        if actual is None:
            errors.append(f"  · [S1] 冻结 token `{token}` 缺失（FEAT-046 §3 冻结表不得删项）")
        elif actual.upper()[-6:] != hexs.upper():
            # Color(0x…) 为 8 位 ARGB，冻结表口径 = RGB 后 6 位（alpha 恒 FF）
            errors.append(
                f"  · [S1] 冻结 token `{token}` 漂移：#{hexs.upper()} → #{actual.upper()[-6:]}"
                "（色值冻结，改动须过规格评审并同步三源）"
            )
    # [S1b] 线族：合并批次冻结表（对象限定名直接对齐）
    for qualified, hexs in FROZEN_LINE_FAMILIES.items():
        actual = scoped.get(qualified)
        if actual is None:
            errors.append(f"  · [S1b] 线族 token `{qualified}` 缺失（v0.12.33 合并批次冻结表）")
        elif actual.upper()[-6:] != hexs.upper():
            errors.append(
                f"  · [S1b] 线族 token `{qualified}` 漂移：#{hexs.upper()} → #{actual.upper()[-6:]}"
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
    # 合并批次线族（三族线色 on 共享骨架 / 各自容器）
    for _q, fg, bg, floor, what in LINE_FAMILY_CONTRAST_RULES:
        ratio = contrast_ratio(fg, bg)
        if ratio + 1e-9 < floor:
            errors.append(
                f"  · [S2] {what} 对比度 {ratio:.2f}:1 低于红线 {floor}:1"
                "（v0.12.33 合并批次：线族随强调色换装，信息层红线不变）"
            )
    return errors


def check_fail_closed(root: Path) -> list[str]:
    """[S3] CyberpunkAccent.parse fail-closed 解析锚点（合并后唯一变体维度）。"""
    errors: list[str] = []
    text = _read(root, PATH_ACCENT)
    if text is None:
        return [f"  · [S3] 找不到强调色枚举文件 {PATH_ACCENT}"]
    if "?: EYE_RED" not in text:
        errors.append("  · [S3] CyberpunkAccent.parse 缺 fail-closed 回落（须 `?: EYE_RED`，绝不猜测）")
    if 'EYE_RED("eye_red")' not in text:
        errors.append('  · [S3] 缺持久化键契约 `EYE_RED("eye_red")`')
    if 'NEON_CYAN("neon_cyan")' not in text:
        errors.append('  · [S3] 缺持久化键契约 `NEON_CYAN("neon_cyan")`')
    if 'FLUX_YELLOW("flux_yellow")' not in text:
        errors.append('  · [S3] 缺持久化键契约 `FLUX_YELLOW("flux_yellow")`')
    return errors


def check_skin_regression(root: Path) -> list[str]:
    """[S3b] 皮肤档回潮红线：main 源集零 `CyberpunkSkin` 引用（合并裁决守卫）。"""
    errors: list[str] = []
    for pattern in SKIN_REGRESSION_GLOBS:
        for p in sorted(root.glob(pattern)):
            rel = p.relative_to(root).as_posix()
            if "/src/test/" in rel or "/src/androidTest/" in rel:
                continue
            try:
                text = p.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            for token in SKIN_REGRESSION_TOKENS:
                if token in text:
                    errors.append(
                        f"  · [S3b] 皮肤档回潮：{rel} 出现 `{token}`"
                        "（v0.12.33 合并裁决：霓虹夜城与夜之城HUD已并档，"
                        "皮肤档必须保持删除态，再入仓即红）"
                    )
                    break
    return errors


def check_zero_drift(root: Path) -> list[str]:
    """[S4] 关闭态零漂移结构锚点 + 四装配点 accent 接线。"""
    errors: list[str] = []
    theme = _read(root, PATH_THEME)
    if theme is None:
        errors.append(f"  · [S4] 找不到主题装配文件 {PATH_THEME}")
    else:
        for anchor, why in (
            (ANCHOR_DEFAULT_PARAM, "AbyssTheme 强调色参数缺省必须 EYE_RED（T01 关闭态契约）"),
            (ANCHOR_LOCAL_DEFAULT, "LocalCyberpunkAccent 缺省必须 EYE_RED（档外无消费面）"),
            (ANCHOR_NESTED_DISPATCH, "夜之城分发必须仅嵌套在 cyberpunk 分支内（关闭态零漂移）"),
            (ANCHOR_LOCAL_PROVIDES, "AbyssTheme 必须下发 LocalCyberpunkAccent"),
        ):
            if anchor not in theme:
                errors.append(f"  · [S4] 主题装配缺结构锚点：{why}（`{anchor}`）")
    glitch = _read(root, PATH_GLITCH)
    if glitch is not None and ANCHOR_GLITCH_ACCENT_FLIP not in glitch:
        errors.append("  · [S4] glitch 换档宿主未感知强调色翻转（FEAT-046 合并批次：换装转场）")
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
            errors.append(f"  · [S4] 装配点未接线 cyberpunkAccent：{rel}")
    if wired and wired < len(ASSEMBLY_POINTS):
        errors.append(f"  · [S4] 四装配点仅 {wired}/{len(ASSEMBLY_POINTS)} 接线（壳与 tab / 背景宿主必须同档）")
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
                        "（主题消费唯一豁免面 = feature/settings/SettingsScreen.kt）"
                    )
                    break
    return errors


def check_tree(root: Path) -> list[str]:
    """全部六类断言；返回错误清单（空 = 通过）。root 可注入（--self-test 夹具）。"""
    errors: list[str] = []
    errors += check_frozen_palette(root)
    # [S2] 以冻结表为源计算（门禁钉契约表，不信任文件里的实时值绕过）
    errors += check_contrast(FROZEN_PALETTE)
    errors += check_fail_closed(root)
    errors += check_skin_regression(root)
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
    # 线族对象块（合并批次冻结表口径）
    for obj in ("NightCityCyan", "NightCityYellow"):
        body = "".join(
            f'    val {q.split(".")[1]} = Color(0xFF{h})\n'
            for q, h in FROZEN_LINE_FAMILIES.items()
            if q.startswith(f"{obj}.")
        )
        palette_src += f"object {obj} {{\n{body}}}\n"
    _write(root, PATH_COLORS, palette_src)
    _write(
        root,
        PATH_ACCENT,
        'enum class CyberpunkAccent(val key: String) {\n'
        '    EYE_RED("eye_red"),\n'
        '    NEON_CYAN("neon_cyan"),\n'
        '    FLUX_YELLOW("flux_yellow");\n'
        "    companion object {\n"
        "        fun parse(raw: String?): CyberpunkAccent =\n"
        "            entries.firstOrNull { it.key == raw } ?: EYE_RED\n"
        "    }\n"
        "}\n",
    )
    theme_src = (
        "val LocalCyberpunkAccent = compositionLocalOf { CyberpunkAccent.EYE_RED }\n"
        "fun AbyssTheme(\n"
        f"    cyberpunkAccent: CyberpunkAccent = CyberpunkAccent.EYE_RED,\n"
        ") {\n"
        "    val colorScheme = when {\n"
        f"        {ANCHOR_NESTED_DISPATCH}\n"
        "    }\n"
        f"    {ANCHOR_LOCAL_PROVIDES} if (cyberpunk) cyberpunkAccent else CyberpunkAccent.EYE_RED,\n"
        "}\n"
    )
    _write(root, PATH_THEME, theme_src)
    _write(root, PATH_GLITCH, f"val x = \"{ANCHOR_GLITCH_ACCENT_FLIP}\"\n")
    _write(root, PATH_OVERLAY, "val semantics = clearAndSetSemantics\n")
    for rel in ASSEMBLY_POINTS:
        _write(root, rel, f"val wire = \"{ASSEMBLY_WIRE_MARK}registry.settings.cyberpunkAccent\"\n")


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

    # 夹具 1b：线族漂移必须被拒（合并批次冻结表）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_COLORS
        p.write_text(p.read_text(encoding="utf-8").replace("35E0FF", "999999"), encoding="utf-8")
        errs = check_tree(root)
        check("线族漂移被拒并点名对象与色值",
              any("[S1b]" in e and "NightCityCyan.LineBright" in e for e in errs),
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
        p = root / PATH_ACCENT
        p.write_text(p.read_text(encoding="utf-8").replace("?: EYE_RED", "?: entries.last()"),
                     encoding="utf-8")
        check("fail-closed 回落缺失被拒", any("[S3]" in e for e in check_tree(root)))

    # 夹具 3b：皮肤档回潮必须被拒（main 源集出现 CyberpunkSkin）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, "feature/settings/src/main/kotlin/x/Leak.kt",
               "val skin = CyberpunkSkin.VIDEO_NEON\n")
        check("皮肤档回潮被拒（S3b 合并裁决守卫）",
              any("[S3b]" in e and "Leak.kt" in e for e in check_tree(root)))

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

    # 夹具 6：设置页是唯一 feature 豁免面（引用必须放行）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, "feature/settings/src/main/kotlin/com/abyss/tools/feature/settings/SettingsScreen.kt",
               "val card = NightCityColors.Line\n")
        check("设置页豁免放行",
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
        print("::error::FEAT-046 夜之城主题门禁发现以下问题：", file=sys.stderr)
        for e in errors:
            print(e, file=sys.stderr)
        return 1
    print("✅ 夜之城主题门禁通过：冻结色板 12+16 token / 对比度红线 24 条 / "
          "fail-closed / 皮肤档回潮守卫 / 关闭态零漂移 / SkinGuard 全绿")
    return 0


if __name__ == "__main__":
    sys.exit(main())
