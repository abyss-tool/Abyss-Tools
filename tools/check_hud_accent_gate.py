#!/usr/bin/env python3
"""check_hud_accent_gate.py —— 合并批次（赛博朋克2077 = 深渊HUD主线）·
HUD 强调色线族门禁（第 19 步；由 FEAT-046 check_nightcity_similarity.py
随夜之城整档替换路线退役更名重写）。

用户指令「合并赛博朋克2077和深渊HUD为赛博朋克2077，以深渊HUD为主，
将强调色切换改为随机界面随机触发」后的静态可验收部分 —— 六类断言，
漂移即红：

  [S1] 三色冻结表（§26 三色制）：HudAccentLineFamilies 三档（义眼红 /
       霓虹青 / 荧光黄）每档恰三 token（primary 主色调 / secondary 副色调
       / white 白色过渡）逐值与规格表相等，且**不得出现冻结表外第四色**
       （漂移 / 第四色回潮 = 契约失守，fail-closed）；暗阶（容器 / 描边 /
       反线）必须经 lerp(HudTokens.Bg, …) 派生，零手写暗阶 hex；
  [S2] WCAG 对比度红线：信息层 ≥4.5:1（主 / 副色调 on Bg / Surface；
       白色过渡 on Bg / Surface / 派生容器 —— 派生暗阶由本门禁镜像
       lerp 公式计算；骨架与 HudThemeTest 双锚同源）；
  [S3] fail-closed 解析：CyberpunkAccent.parse 未知 / 损坏值必须回落
       EYE_RED（合并后强调色即整档唯一变体维度，绝不猜测）；
  [S3b] 皮肤档回潮红线：`CyberpunkSkin` / `LocalCyberpunkSkin` /
       `cyberpunkSkin` 在全部 main 源集零出现（v0.12.33 合并裁决守卫延续）；
  [S3c] 退役路线守卫（含 §26 增补）：`NightCity` / `NCITY` /
       `LocalCyberpunkTheme` / glitch 宿主 / 夜之城背景修饰符在 main
       源集零出现（含注释）；§26 三色制起 `rollTextAccent`（§15 随机
       字色裁决）一并入退役清单 —— 正文恒白色过渡，再入仓即红。
       N-UI-009 修订：Rajdhani 字体资产经规格评审恢复（§4.1 三字重
       OFL 1.1 拉丁子集），移出退役清单；仅保留夜之城整档替换路线的
       其余 token 退役。
  [S4] 关闭态零漂移与接线锚点：AbyssTheme 强调色参数缺省 EYE_RED、
       LocalCyberpunkAccent 缺省与 provides、HudTheme wrapper 单点消费
       （hudActive = enabled && !mono + hudColorScheme(accent) 单入参
       三色分发 + animateHudScheme 过渡）、四装配点 accent 接线、
       App 壳随机触发接线（CyberpunkAccentRandomizer.roll）。

职责边界：装饰串冻结由第 21 步 hud_decoration_lint.py 承担；九处消费
锚点 / 四装配点 wrapper 由第 22 步 hud_global_coverage_lint.py 承担；
本脚本钉「强调色线族契约 / 对比度 / 退役红线 / 换装链路」。

用法：
  python3 tools/check_hud_accent_gate.py             # CI / 本地门禁
  python3 tools/check_hud_accent_gate.py --self-test # 门禁自测（自动
                                                     # 纳入 [7/19] 基线）
"""

from __future__ import annotations

import re
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# ── [S1] 三色冻结表（§26 三色制规格表，与 HudAccentSchemeTest 三源同值）──
# 键 = <family>.<field>；值 = 6 位 RGB hex 或 HudTokens.<token> 引用。
# 每档恰三 token：primary 主色调 / secondary 副色调 / white 白色过渡 ——
# 解析出的字段集与冻结表严格相等，多出的字段即「第四色回潮」（S1 报红）。
FROZEN_LINE_FAMILIES: dict[str, str] = {
    "EYE_RED.primary": "HudTokens.Red",
    "EYE_RED.secondary": "HudTokens.Cyan",
    "EYE_RED.white": "HudTokens.White",
    "NEON_CYAN.primary": "HudTokens.Cyan",
    "NEON_CYAN.secondary": "HudTokens.Red",
    "NEON_CYAN.white": "HudTokens.White",
    "FLUX_YELLOW.primary": "FCEE0A",
    "FLUX_YELLOW.secondary": "HudTokens.Cyan",
    "FLUX_YELLOW.white": "HudTokens.White",
}

# 暗阶派生比例（与 HudLineFamily companion 常量同源；改值须两处同批）。
# §27 观感校准（2026-12-19 用户指令「黑色太多了，红色太暗了」）：
# 四比例整体上调 —— 容器红味 +57% / 描边提亮一档，近黑面积收缩。
# §30 高对比霓虹重构（2026-12-24）：四比例随「霓虹实色」批次重定标 ——
# 容器 0.28 / 描边 0.72 / 描边变体 0.36 / 反线 0.56（HudColorScheme.kt
# 同批；White on 三档容器 15.54 / 10.80 / 9.52:1 全绿）。
PREMIX_FRACTIONS: dict[str, float] = {
    "ContainerFraction": 0.28,
    "OutlineFraction": 0.72,
    "OutlineVariantFraction": 0.36,
    "InverseFraction": 0.56,
}

# HudTokens 骨架冻结（HudThemeTest 同源；供 HudTokens.* 引用解析与 [S2]）。
# §26 三色制：White #FFFFFF 入表（每主题第三色「白色过渡」，承接 §15
# 退役的随机字色 —— 正文恒白）；Amber 保留为语义级 ChipTone.WARN 色，
# 不属主题三色射程。
# §16 红艳：Red #FF2B3D→#FF0A3C / RedDim #B31E2C→#E01238（用户指令
# 「让红色部分更加鲜艳，现在有点糊」；提纯提亮后 Red 仍 ≥4.5:1 信息层）。
# §30 高对比霓虹重构（2026-12-24）：Bg #0A0A0F→#06060B（骨架压暗）/
# Surface #14070B→#0C080E（暖红相 → 中性冷黑且更暗）/ TextDim
# #9A8589→#A9B4C0（暖灰 5.73:1 → 冷中性 9.61:1，+68%）—— 三源同批。
HUD_TOKENS_FROZEN: dict[str, str] = {
    "Bg": "06060B",
    "Surface": "0C080E",
    "Red": "FF0A3C",
    "RedDim": "E01238",
    "Cyan": "00E5FF",
    "Amber": "FF8A00",
    "White": "FFFFFF",
    "TextDim": "A9B4C0",
}

# ── [S2] 对比度红线（前景, 背景, 下限, 说明；前景 / 背景均为冻结表键）────
CONTRACT_FLOOR_INFO, CONTRACT_FLOOR_GRAPHIC = 4.5, 3.0
CONTRAST_RULES: list[tuple[str, str, float, str]] = [
    # §26 三色制：主 / 副色调为信息层线色（§16 红艳后 5.04 / 12.84 /
    # 16.34 on Bg，on Surface 只高不低）；白色过渡承接全部正文 role。
    ("Red", "Bg", 4.5, "义眼红（主 / 副色调候选）on 近黑主底"),
    ("Red", "Surface", 4.5, "义眼红（主 / 副色调候选）on 面板底"),
    ("Cyan", "Bg", 4.5, "霓虹青（主 / 副色调候选）on 近黑主底"),
    ("Cyan", "Surface", 4.5, "霓虹青（主 / 副色调候选）on 面板底"),
    ("White", "Bg", 4.5, "白色过渡 on 近黑主底"),
    ("White", "Surface", 4.5, "白色过渡 on 面板底"),
    # §30 高对比重构：TextDim 次要信息层红线由 4.5 收紧至 7.0（实测
    # on Bg 9.61 / on Surface 9.44:1）—— 高对比次要信息一经落库即
    # 钉死，回降即红（HudThemeTest 同批收紧）。
    ("TextDim", "Bg", 7.0, "次要文字 on 近黑主底（§30 高对比红线）"),
    ("TextDim", "Surface", 7.0, "次要文字 on 面板底（§30 高对比红线）"),
    # 语义级 ChipTone 色（不属主题三色射程，对比度红线延续）。
    ("Amber", "Bg", 4.5, "告警琥珀（语义级）on 近黑主底"),
]

# 线族对比度（§26 三色制：按档钉主 / 副色调信息层 + 白色 on 派生容器；
# 派生暗阶由本门禁镜像 HudLineFamily.premix（lerp 线性插值）计算）。
LINE_FAMILY_CONTRAST_RULES: list[tuple[str, str, str, str, float, str]] = [
    # (family, fg 字段, bg 字段或骨架 token 或 premix: 派生, 下限, 说明)
    ("EYE_RED", "primary", "token:Bg", 4.5, "义眼红主色调 on Bg"),
    ("EYE_RED", "primary", "token:Surface", 4.5, "义眼红主色调 on Surface"),
    ("EYE_RED", "secondary", "token:Bg", 4.5, "义眼红档副色调（青）on Bg"),
    ("EYE_RED", "white", "premix:primary:ContainerFraction", 4.5, "白色过渡 on 主色调容器"),
    ("EYE_RED", "white", "premix:secondary:ContainerFraction", 4.5, "白色过渡 on 副色调容器"),
    ("NEON_CYAN", "primary", "token:Bg", 4.5, "霓虹青主色调 on Bg"),
    ("NEON_CYAN", "primary", "token:Surface", 4.5, "霓虹青主色调 on Surface"),
    ("NEON_CYAN", "secondary", "token:Bg", 4.5, "霓虹青档副色调（红）on Bg"),
    ("NEON_CYAN", "white", "premix:primary:ContainerFraction", 4.5, "白色过渡 on 主色调容器"),
    ("NEON_CYAN", "white", "premix:secondary:ContainerFraction", 4.5, "白色过渡 on 副色调容器"),
    ("FLUX_YELLOW", "primary", "token:Bg", 4.5, "荧光黄主色调 on Bg"),
    ("FLUX_YELLOW", "primary", "token:Surface", 4.5, "荧光黄主色调 on Surface"),
    ("FLUX_YELLOW", "secondary", "token:Bg", 4.5, "荧光黄档副色调（青）on Bg"),
    ("FLUX_YELLOW", "white", "premix:primary:ContainerFraction", 4.5, "白色过渡 on 主色调容器"),
    ("FLUX_YELLOW", "white", "premix:secondary:ContainerFraction", 4.5, "白色过渡 on 副色调容器"),
]

# ── [S3c] 夜之城整档替换路线退役守卫 ─────────────────────────────────────
RETIRED_TOKENS = (
    "NightCity",
    "NCITY",
    # §26 三色制：§15 随机字色裁决整体退役 —— 正文恒白色过渡，
    # main 源集（含注释）零出现，再入仓即红。
    "rollTextAccent",
    # N-UI-009：新增 LocalCyberpunkThemeRequester（主题切换请求通道）经
    # 评审入仓 —— 负向断言放行；夜之城整档替换主题通道本体仍零出现
    #（本表自 N-UI-009 起按正则匹配，其余为普通子串）。
    r"LocalCyberpunkTheme(?!Requester)",
    "CyberpunkGlitchHost",
    "CyberpunkHudOverlay",
    "nightCityBackdrop",
    "nightCityColorScheme",
    "animateNightCityScheme",
)
# 皮肤档回潮红线（v0.12.33 合并裁决守卫延续）
SKIN_REGRESSION_TOKENS = ("CyberpunkSkin", "LocalCyberpunkSkin", "cyberpunkSkin")
# N-UI-009 §4.1：rajdhani_*.ttf 三字重经规格评审恢复（OFL 1.1 拉丁子集，
# 预算 ≤200KB）—— 字体退役清单清空；res/font 内 Rajdhani 存在属预期。

# main 源集扫描面（docs / tools / release-notes / 测试夹具为历史记录，不在
# 扫描面 —— 语义为「源码不得再消费退役路线」）。
REGRESSION_GLOBS = [
    "core/*/src/main/**/*.kt",
    "feature/*/src/main/**/*.kt",
    "app/src/main/**/*.kt",
    "plugin-sdk/**/*.kt",
    "vendor/**/*.kt",
]
FONT_DIR = "core/designsystem/src/main/res/font"

# ── 路径契约 ─────────────────────────────────────────────────────────────
DS = "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem"
PATH_SCHEME = f"{DS}/theme/hud/HudColorScheme.kt"
PATH_TOKENS = f"{DS}/theme/hud/HudTokens.kt"
PATH_ACCENT = f"{DS}/theme/CyberpunkColors.kt"
PATH_RANDOMIZER = f"{DS}/theme/CyberpunkAccentRandomizer.kt"
PATH_THEME = f"{DS}/theme/Theme.kt"
PATH_WRAPPER = f"{DS}/theme/hud/HudTheme.kt"
PATH_ROOT = "app/src/main/kotlin/com/abyss/tools/ui/AbyssRoot.kt"
ASSEMBLY_POINTS = [
    "app/src/main/kotlin/com/abyss/tools/MainActivity.kt",
    "app/src/main/kotlin/com/abyss/tools/ui/paging/PagingShellRoot.kt",
    "app/src/main/kotlin/com/abyss/tools/ui/paging/ComposeTabFragment.kt",
    "app/src/main/kotlin/com/abyss/tools/MpkgOpenActivity.kt",
]
ASSEMBLY_WIRE_MARK = "cyberpunkAccent = "

# [S4] 关闭态零漂移结构锚点（改动这些形态 = 破坏关闭态契约，须过评审）
ANCHOR_DEFAULT_PARAM = "cyberpunkAccent: CyberpunkAccent = CyberpunkAccent.EYE_RED"
ANCHOR_LOCAL_DEFAULT = "compositionLocalOf { CyberpunkAccent.EYE_RED }"
ANCHOR_LOCAL_PROVIDES = "LocalCyberpunkAccent provides"
ANCHOR_HUD_ACTIVE = "val hudActive = enabled && !mono"
# §26 三色制：HUD 派生色板单入参（accent）单点分发 —— 正文 = 白色过渡
# 为线族内常量（无 textAccent 第二数据链）；稳定壳内两态共用同一派生链；
# animateHudScheme 随 snapScheme 裁决（主题转场直落位 / 随机换装 420ms 渐变）。
ANCHOR_HUD_DISPATCH = "hudColorScheme(accent)"
ANCHOR_RANDOMIZER_WIRE = "CyberpunkAccentRandomizer.roll("

FAMILY_BLOCK_RE = re.compile(r"val\s+(EYE_RED|NEON_CYAN|FLUX_YELLOW)\s*=\s*HudLineFamily\((.*?)\n\s*\)", re.S)
FIELD_RE = re.compile(r"(\w+)\s*=\s*(HudTokens\.\w+|Color\(0x([0-9A-Fa-f]{8})\))")
TOKEN_VAL_RE = re.compile(r"val\s+(\w+)\s*=\s*Color\(0x([0-9A-Fa-f]{8})\)")


# ═════════════════════════════ 校验实现 ═════════════════════════════════

def _read(root: Path, rel: str) -> str | None:
    p = root / rel
    if not p.is_file():
        return None
    return p.read_text(encoding="utf-8", errors="replace")


def _resolve_tokens(root: Path) -> tuple[dict[str, str], list[str]]:
    """解析 HudTokens.kt 骨架冻结表（hex 口径），供线族引用解析。"""
    errors: list[str] = []
    tokens: dict[str, str] = {}
    text = _read(root, PATH_TOKENS)
    if text is None:
        return tokens, [f"  · [S1] 找不到 HudTokens 冻结表 {PATH_TOKENS}"]
    for name, hexs in TOKEN_VAL_RE.findall(text):
        tokens[name] = hexs[-6:]
    for name, hexs in HUD_TOKENS_FROZEN.items():
        actual = tokens.get(name)
        if actual is None:
            errors.append(f"  · [S1] HudTokens 冻结 token `{name}` 缺失")
        elif actual.upper() != hexs.upper():
            errors.append(
                f"  · [S1] HudTokens 冻结 token `{name}` 漂移："
                f"#{hexs.upper()} → #{actual.upper()}"
            )
    return tokens, errors


def check_frozen_families(root: Path) -> list[str]:
    """[S1] §26 三色制：三线族每档恰三 token 逐值相等 + 第四色回潮即红。"""
    errors: list[str] = []
    tokens, token_errors = _resolve_tokens(root)
    errors += token_errors
    text = _read(root, PATH_SCHEME)
    if text is None:
        return errors + [f"  · [S1] 找不到线族文件 {PATH_SCHEME}"]
    scoped: dict[str, str] = {}
    for m in FAMILY_BLOCK_RE.finditer(text):
        family, body = m.group(1), m.group(2)
        for field, raw, hexs in FIELD_RE.findall(body):
            value = hexs[-6:] if hexs else raw  # HudTokens.* 引用原样登记
            scoped[f"{family}.{field}"] = value
    for qualified, expect in FROZEN_LINE_FAMILIES.items():
        actual = scoped.get(qualified)
        # HudTokens 引用解析到 hex 后比对
        def to_hex(v: str) -> str | None:
            if v.startswith("HudTokens."):
                return tokens.get(v.split(".", 1)[1])
            return v
        actual_hex, expect_hex = to_hex(actual or ""), to_hex(expect)
        if actual is None:
            errors.append(f"  · [S1] 线族 token `{qualified}` 缺失（三色冻结表不得删项）")
        elif actual_hex is None:
            errors.append(f"  · [S1] 线族 token `{qualified}` 引用了未冻结的 {actual}")
        elif expect_hex is not None and actual_hex.upper() != expect_hex.upper():
            errors.append(
                f"  · [S1] 线族 token `{qualified}` 漂移："
                f"#{(expect_hex or '').upper()} → #{actual_hex.upper()}"
                "（三色冻结，改动须过规格评审并同步三源）"
            )
    # §26 三色制红线：解析出的字段集与冻结表严格相等 —— 多出的字段即
    # 第四色回潮（每主题仅 primary / secondary / white 三 token）。
    extras = sorted(set(scoped) - set(FROZEN_LINE_FAMILIES))
    if extras:
        errors.append(
            "  · [S1] 线族出现三色冻结表外 token："
            + ", ".join(extras)
            + "（§26 三色制：每主题仅主色调 / 副色调 / 白色过渡，第四色回潮即红）"
        )
    # 暗阶派生锚点：容器 / 描边 / 反线必须经 lerp(HudTokens.Bg, …) 派生
    #（§26 三色制：零手写暗阶 hex —— 手写暗阶 = 事实上的第四色入口）。
    if "lerp(HudTokens.Bg" not in text:
        errors.append(
            "  · [S1b] 线族暗阶必须经 `lerp(HudTokens.Bg, …)` 派生"
            "（§26 三色制：容器 / 描边 / 反线零手写暗阶 hex）"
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


def check_contrast(
    root: Path,
    families: dict[str, str] | None = None,
) -> list[str]:
    """[S2] 冻结表上的 WCAG 对比度红线（纯计算，以冻结表为源）。"""
    errors: list[str] = []
    families = families if families is not None else FROZEN_LINE_FAMILIES
    # 骨架规则
    for fg, bg, floor, what in CONTRAST_RULES:
        f, b = HUD_TOKENS_FROZEN.get(fg), HUD_TOKENS_FROZEN.get(bg)
        if f is None or b is None:
            errors.append(f"  · [S2] 对比度断言缺源色：{fg} / {bg}")
            continue
        ratio = contrast_ratio(f, b)
        if ratio + 1e-9 < floor:
            errors.append(
                f"  · [S2] {what} 对比度 {ratio:.2f}:1 低于红线 {floor}:1"
                "（正文恒 Text，结构线只用于非文本装饰）"
            )
    # 线族规则（HudTokens 引用先解析）
    tokens, _ = _resolve_tokens(root)
    resolved: dict[str, str] = {}
    for qualified, value in families.items():
        if value.startswith("HudTokens."):
            resolved[qualified] = tokens.get(value.split(".", 1)[1], "")
        else:
            resolved[qualified] = value

    def _premix(bg_hex: str, fg_hex: str, fraction: float) -> str:
        """镜像 HudLineFamily.premix：lerp(Bg, color, fraction) 通道线性插值。"""
        if not bg_hex or not fg_hex:
            return ""
        ch = []
        for i in (0, 2, 4):
            b = int(bg_hex[i : i + 2], 16)
            f = int(fg_hex[i : i + 2], 16)
            ch.append(round(b + (f - b) * fraction))
        return "".join(f"{c:02X}" for c in ch)

    def _resolve_bg(family: str, bg_field: str) -> str:
        if bg_field.startswith("token:"):
            return HUD_TOKENS_FROZEN.get(bg_field.split(":", 1)[1], "")
        if bg_field.startswith("premix:"):
            # premix:<source-field>:<fraction-name> —— 派生暗阶容器底
            _, src, frac_name = bg_field.split(":", 2)
            src_hex = resolved.get(f"{family}.{src}", "")
            return _premix(HUD_TOKENS_FROZEN.get("Bg", ""), src_hex, PREMIX_FRACTIONS[frac_name])
        return resolved.get(f"{family}.{bg_field}", "")

    for family, fg_field, bg_field, floor, what in LINE_FAMILY_CONTRAST_RULES:
        fg = resolved.get(f"{family}.{fg_field}", "")
        bg = _resolve_bg(family, bg_field)
        if not fg or not bg:
            errors.append(f"  · [S2] 线族对比度断言缺源色：{family}.{fg_field} / {bg_field}")
            continue
        ratio = contrast_ratio(fg, bg)
        if ratio + 1e-9 < floor:
            errors.append(
                f"  · [S2] {what} 对比度 {ratio:.2f}:1 低于红线 {floor}:1"
                "（§26 三色制：线族随强调色换装，信息层红线不变）"
            )
    return errors


def check_fail_closed(root: Path) -> list[str]:
    """[S3] CyberpunkAccent.parse fail-closed 解析锚点。"""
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


def check_retired_regression(root: Path) -> list[str]:
    """[S3b / S3c] 皮肤档回潮 + 夜之城整档替换路线退役守卫（main 源集零出现）。"""
    errors: list[str] = []
    for pattern in REGRESSION_GLOBS:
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
                        "（v0.12.33 合并裁决：皮肤档必须保持删除态）"
                    )
                    break
            else:
                for token in RETIRED_TOKENS:
                    # N-UI-009 起本表按正则匹配（LocalCyberpunkTheme 带
                    # (?!Requester) 负向断言放行新请求通道）。
                    if re.search(token, text):
                        errors.append(
                            f"  · [S3c] 夜之城路线回潮：{rel} 出现 `{token}`"
                            "（合并批次：赛博朋克2077 = 深渊HUD主线，"
                            "整档替换路线必须保持退役删除态，再入仓即红）"
                        )
                        break
    # N-UI-009 §4.1：Rajdhani 三字重经规格评审恢复 —— 字体资产退役检查
    # 整体移除（res/font 内 rajdhani_*.ttf 存在属预期，预算 ≤200KB 由
    # 规格验收而非本门禁承担）。
    return errors


def check_zero_drift(root: Path) -> list[str]:
    """[S4] 关闭态零漂移结构锚点 + 换装链路接线。"""
    errors: list[str] = []
    theme = _read(root, PATH_THEME)
    if theme is None:
        errors.append(f"  · [S4] 找不到主题装配文件 {PATH_THEME}")
    else:
        for anchor, why in (
            (ANCHOR_DEFAULT_PARAM, "AbyssTheme 强调色参数缺省必须 EYE_RED（关闭态契约）"),
            (ANCHOR_LOCAL_DEFAULT, "LocalCyberpunkAccent 缺省必须 EYE_RED（档外无消费面）"),
            (ANCHOR_LOCAL_PROVIDES, "AbyssTheme 必须下发 LocalCyberpunkAccent"),
        ):
            if anchor not in theme:
                errors.append(f"  · [S4] 主题装配缺结构锚点：{why}（`{anchor}`）")
    wrapper = _read(root, PATH_WRAPPER)
    if wrapper is None:
        errors.append(f"  · [S4] 找不到 HudTheme wrapper {PATH_WRAPPER}")
    else:
        for anchor, why in (
            (ANCHOR_HUD_ACTIVE, "HudTheme 档位裁决必须 `enabled && !mono`（mono 早退，合并批次口径）"),
            (ANCHOR_HUD_DISPATCH, "HUD 作用域色板必须 `hudColorScheme(accent)` 单入参三色分发（§26 三色制 + N-UI-009 稳定壳）"),
        ):
            if anchor not in wrapper:
                errors.append(f"  · [S4] HudTheme wrapper 缺结构锚点：{why}（`{anchor}`）")
    # 四装配点 accent 接线（壳与 tab / 背景宿主同档）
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
        errors.append(
            f"  · [S4] 四装配点仅 {wired}/{len(ASSEMBLY_POINTS)} 接线（壳与 tab / 背景宿主必须同档）"
        )
    # App 壳随机触发接线（随机界面随机触发）
    rootkt = _read(root, PATH_ROOT)
    if rootkt is None:
        errors.append(f"  · [S4] 找不到 App 壳 {PATH_ROOT}")
    elif ANCHOR_RANDOMIZER_WIRE not in rootkt:
        errors.append(
            "  · [S4] App 壳缺随机触发接线 `CyberpunkAccentRandomizer.roll(`"
            "（合并批次：强调色随界面导航随机换装）"
        )
    # 随机裁决纯函数在位
    if _read(root, PATH_RANDOMIZER) is None:
        errors.append(f"  · [S4] 找不到随机裁决纯函数 {PATH_RANDOMIZER}")
    return errors


def check_tree(root: Path) -> list[str]:
    """全部六类断言；返回错误清单（空 = 通过）。root 可注入（--self-test 夹具）。"""
    errors: list[str] = []
    errors += check_frozen_families(root)
    errors += check_contrast(root)
    errors += check_fail_closed(root)
    errors += check_retired_regression(root)
    errors += check_zero_drift(root)
    return errors


# ═════════════════════════════ 自测基线 ═════════════════════════════════

def _write(root: Path, rel: str, text: str) -> None:
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


def _fixture_tree(root: Path) -> None:
    """最小合法夹具（与真实仓同构布局，供坏输入逐项破坏）。"""
    tokens_src = "object HudTokens {\n" + "".join(
        f"    val {n} = Color(0xFF{h})\n" for n, h in HUD_TOKENS_FROZEN.items()
    ) + "}\n"
    _write(root, PATH_TOKENS, tokens_src)
    families = []
    for family in ("EYE_RED", "NEON_CYAN", "FLUX_YELLOW"):
        body = []
        for qualified, value in FROZEN_LINE_FAMILIES.items():
            if qualified.startswith(f"{family}."):
                v = f"Color(0xFF{value})" if not value.startswith("HudTokens.") else value
                body.append(f"    {qualified.split('.', 1)[1]} = {v}")
        families.append(
            f"    val {family} = HudLineFamily(\n" + "\n".join(f"{b}," for b in body) + "\n    )"
        )
    # §26 三色制：暗阶派生锚点必须随夹具在位（lerp(HudTokens.Bg, …)）。
    _write(
        root,
        PATH_SCHEME,
        "object HudAccentLineFamilies {\n" + "\n".join(families) + "\n}\n"
        "internal fun premix(c: Color, f: Float) = lerp(HudTokens.Bg, c, f)\n",
    )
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
    _write(root, PATH_RANDOMIZER, "object CyberpunkAccentRandomizer { fun roll() {} }\n")
    _write(
        root,
        PATH_THEME,
        "val LocalCyberpunkAccent = compositionLocalOf { CyberpunkAccent.EYE_RED }\n"
        "fun AbyssTheme(\n"
        f"    {ANCHOR_DEFAULT_PARAM},\n"
        ") {\n"
        f"    {ANCHOR_LOCAL_PROVIDES} if (cyberpunk) cyberpunkAccent else CyberpunkAccent.EYE_RED,\n"
        "}\n",
    )
    _write(
        root,
        PATH_WRAPPER,
        "fun HudTheme() {\n"
        f"    {ANCHOR_HUD_ACTIVE}\n"
        f"    {ANCHOR_HUD_DISPATCH}\n"
        "}\n",
    )
    _write(root, PATH_ROOT, f"val wire = \"{ANCHOR_RANDOMIZER_WIRE}x)\"\n")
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

    # 夹具 1：线族漂移必须被点名（token + 新旧值）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_SCHEME
        p.write_text(p.read_text(encoding="utf-8").replace("FCEE0A", "999999"), encoding="utf-8")
        errs = check_tree(root)
        check("线族漂移被拒并点名 token 与色值",
              any("[S1]" in e and "FLUX_YELLOW.primary" in e and "999999" in e for e in errs),
              f"→ {errs[:2]}")

    # 夹具 1b（§26 三色制）：第四色 token 入线族表必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_SCHEME
        p.write_text(
            p.read_text(encoding="utf-8").replace(
                "    white = HudTokens.White,\n    )",
                "    white = HudTokens.White,\n    warn = HudTokens.Amber,\n    )",
                1,
            ),
            encoding="utf-8",
        )
        errs = check_tree(root)
        check(
            "第四色 token 回潮被拒并点名（§26 三色制）",
            any("[S1]" in e and "EYE_RED.warn" in e for e in errs),
            f"→ {errs[:2]}",
        )

    # 夹具 1c（§26 三色制）：暗阶派生锚点被删必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_SCHEME
        p.write_text(
            p.read_text(encoding="utf-8").replace("lerp(HudTokens.Bg", "handMix(HudTokens.Bg"),
            encoding="utf-8",
        )
        errs = check_tree(root)
        check(
            "暗阶手写（派生锚点缺失）被拒（§26 三色制）",
            any("[S1b]" in e for e in errs),
            f"→ {errs[:2]}",
        )

    # 夹具 2：低对比线族必须被拒（荧光黄线换近黑 → 图形档红线失守）
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        drifted = dict(FROZEN_LINE_FAMILIES)
        drifted["FLUX_YELLOW.primary"] = "2A2408"
        check(
            "低对比线族被拒并点名对比度",
            any("[S2]" in e and "对比度" in e for e in check_contrast(root, drifted)),
        )

    # 夹具 3：fail-closed 回落被删必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / PATH_ACCENT
        p.write_text(p.read_text(encoding="utf-8").replace("?: EYE_RED", "?: entries.last()"),
                     encoding="utf-8")
        check("fail-closed 回落缺失被拒", any("[S3]" in e for e in check_tree(root)))

    # 夹具 4：夜之城路线回潮必须被拒（main 源集；N-UI-009 起 Rajdhani
    # 字体资产经规格评审恢复，不再属坏输入 —— 同批补正向夹具防误伤）。
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, "feature/settings/src/main/kotlin/x/Leak.kt",
               "val leak = LocalCyberpunkTheme.current\n")
        _write(root, "core/update/src/main/kotlin/x/Engine.kt",
               "val night = nightCityBackdrop()\n")
        errs = check_tree(root)
        check("main 源集退役 token 回潮被拒",
              any("[S3c]" in e and "Leak.kt" in e for e in errs))
        check("引擎层退役 token 回潮被拒",
              any("[S3c]" in e and "Engine.kt" in e for e in errs))

    # 夹具 4b（N-UI-009 正向）：Rajdhani 字族引用 + 字体资产必须放行
    #（评审恢复裁决 —— 恢复后误拒即门禁回归）。
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, "core/designsystem/src/main/kotlin/x/Fonts.kt",
               "val hudRajdhani = FontFamily(Font(R.font.rajdhani_regular))\n")
        _write(root, f"{FONT_DIR}/rajdhani_regular.ttf", "fake")
        check("Rajdhani 字族与字体资产恢复后不再被误拒",
              not any("[S3c]" in e for e in check_tree(root)))

    # 夹具 5：装配点接线被删必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        p = root / ASSEMBLY_POINTS[0]
        p.write_text("val wire = \"mono only\"\n", encoding="utf-8")
        check("装配点未接线被拒并点名文件",
              any("[S4]" in e and ASSEMBLY_POINTS[0] in e for e in check_tree(root)))

    # 夹具 6：随机触发接线被删必须被拒
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        _fixture_tree(root)
        _write(root, PATH_ROOT, "val wire = \"mono only\"\n")
        check("随机触发接线缺失被拒",
              any("[S4]" in e and "随机触发" in e for e in check_tree(root)))

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— HUD 强调色门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ check_hud_accent_gate 全部夹具符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    errors = check_tree(REPO_ROOT)
    if errors:
        print("✗ HUD 强调色门禁未通过（合并批次 · 第 19 步）：")
        print("\n".join(errors))
        return 1
    print("✓ HUD 强调色门禁通过（合并批次：线族冻结 / 对比度 / 退役守卫 / 换装链路）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
