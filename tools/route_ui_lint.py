#!/usr/bin/env python3
"""
N-DSG-002 · 伪装策略 UI 接线完整性门禁。

把报告第十二章「把路由内核落成可看可用的界面」从设计建议升级为 CI 可执行
静态断言，防止 UI 接线静默回退或串味：

  U1  EffectStateTexts.kt 的 EffectVerdict.badgeTone() 必须穷尽判定内核五类，
      且 UNVERIFIED / CONFIG_WRITTEN_ONLY 绝不映射到 APPLIED；
  U2  DisguiseRouteUi.kt 必须消费四层证据、决定性层、三档选择、会话账本
      逆序恢复与六态徽章五个锚点（不许只画一个空壳）；
  U3  UI 文件零命令下发：不得出现 Shizuku. / VerifiedAction(；
  U4  core:common 的 EffectTone 六态齐全，与 designsystem 六态徽章同源。

退出码：0 = 通过；1 = 违规；2 = 环境错误。
自测：`python3 tools/route_ui_lint.py --self-test`（坏夹具必须被拒）。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UI = ROOT / "feature/disguise/src/main/kotlin/com/abyss/tools/feature/disguise/DisguiseRouteUi.kt"
MAPPING = ROOT / "feature/disguise/src/main/kotlin/com/abyss/tools/feature/disguise/EffectStateTexts.kt"
TONES = ROOT / "core/common/src/main/kotlin/com/abyss/tools/core/common/disguise/EffectPresentation.kt"

VERDICTS = (
    "APPLIED",
    "CONFIG_WRITTEN_ONLY",
    "UNVERIFIED",
    "REVERTED",
    "BLOCKED",
)
UI_ANCHORS = (
    "EffectPresentations.evidenceRows",
    "EffectPresentations.decisiveLayer",
    "RouteTier.entries",
    "SessionLedger.restorePlan",
    "EffectBadge(",
)
EFFECT_TONES = (
    "APPLIED",
    "REVERTED",
    "BLOCKED",
    "UNVERIFIED",
    "CONFIG_WRITTEN_ONLY",
    "PROFILE_ONLY",
)


def check(ui: str, mapping: str, tones: str) -> list[str]:
    problems: list[str] = []

    # U1 判定 → 语气映射穷尽且不串味
    if "fun EffectVerdict.badgeTone()" not in mapping:
        problems.append("[U1] EffectVerdict.badgeTone() 映射缺失（UI 未接判定内核）")
    for verdict in VERDICTS:
        m = re.search(rf"EffectVerdict\.{verdict}\s*->\s*EffectBadgeTone\.(\w+)", mapping)
        if not m:
            problems.append(f"[U1] 判定 {verdict} 未映射到徽章语气")
        elif verdict in ("UNVERIFIED", "CONFIG_WRITTEN_ONLY") and m.group(1) == "APPLIED":
            problems.append(f"[U1] {verdict} 被映射成 APPLIED（假生效从后端挪到前端）")

    # U2 五锚点
    for anchor in UI_ANCHORS:
        if anchor not in ui:
            problems.append(f"[U2] UI 缺锚点 {anchor}（策略界面退化为空壳）")

    # U3 零命令下发
    for banned, desc in (("Shizuku.", "直调 Shizuku"), ("VerifiedAction(", "越层执行动作")):
        if banned in ui:
            problems.append(f"[U3] UI 文件出现 {banned}（{desc}，执行必须留在网关层）")

    # U4 六态语气枚举
    m = re.search(r"enum class EffectTone \{(.*?)\}", tones, re.S)
    if not m:
        problems.append("[U4] EffectTone 枚举缺失")
    else:
        found = set(re.findall(r"\b([A-Z_]+)\b", m.group(1)))
        for tone in EFFECT_TONES:
            if tone not in found:
                problems.append(f"[U4] EffectTone 缺 {tone}")
    return problems


def main() -> int:
    paths = (UI, MAPPING, TONES)
    missing = [p for p in paths if not p.exists()]
    if missing:
        for p in missing:
            print(f"[route-ui-lint] ✗ 找不到 {p.relative_to(ROOT)}")
        return 2
    problems = check(*(p.read_text(encoding="utf-8") for p in paths))
    if problems:
        print(f"[route-ui-lint] ✗ {len(problems)} 处 UI 接线退化：")
        for p in problems:
            print(f"  {p}")
        return 1
    print("[route-ui-lint] ✓ 通过：六态映射 / 五锚点 / 零下发 / 语气枚举齐全")
    return 0


def self_test() -> int:
    good_ui = """
EffectPresentations.evidenceRows(evidence)
EffectPresentations.decisiveLayer(route)
RouteTier.entries.forEach { }
SessionLedger.restorePlan(entries)
EffectBadge(tone = verdict.badgeTone(), honestLabel = label)
"""
    good_mapping = """
internal fun EffectVerdict.badgeTone(): EffectBadgeTone = when (this) {
    EffectVerdict.APPLIED -> EffectBadgeTone.APPLIED
    EffectVerdict.CONFIG_WRITTEN_ONLY -> EffectBadgeTone.CONFIG_WRITTEN_ONLY
    EffectVerdict.UNVERIFIED -> EffectBadgeTone.UNVERIFIED
    EffectVerdict.REVERTED -> EffectBadgeTone.REVERTED
    EffectVerdict.BLOCKED -> EffectBadgeTone.BLOCKED
}
"""
    good_tones = "enum class EffectTone { APPLIED, REVERTED, BLOCKED, UNVERIFIED, CONFIG_WRITTEN_ONLY, PROFILE_ONLY }"
    cases = [
        (good_ui, good_mapping, good_tones, True, "合法接线零误报"),
        (good_ui.replace("EffectPresentations.evidenceRows(evidence)\n", ""), good_mapping, good_tones,
         False, "U2 缺四层证据锚点"),
        (good_ui + "\nVerifiedAction(apply = {})\n", good_mapping, good_tones, False, "U3 越层执行动作"),
        (good_ui, good_mapping.replace("EffectVerdict.UNVERIFIED -> EffectBadgeTone.UNVERIFIED",
                                      "EffectVerdict.UNVERIFIED -> EffectBadgeTone.APPLIED"), good_tones,
         False, "U1 UNVERIFIED 串成 APPLIED"),
        (good_ui, good_mapping.replace("    EffectVerdict.BLOCKED -> EffectBadgeTone.BLOCKED\n", ""),
         good_tones, False, "U1 判定未穷尽"),
        (good_ui, good_mapping, good_tones.replace("PROFILE_ONLY", ""), False, "U4 六态缺一"),
    ]
    ok = True
    for ui, mapping, tones, expect_ok, label in cases:
        probs = check(ui, mapping, tones)
        passed = (not probs) == expect_ok
        mark = "✓" if passed else "✗"
        if not passed:
            ok = False
        detail = "; ".join(probs[:1]) if probs else "零违规"
        print(f"  [{mark}] {label} → {detail}")
    print(f"[route-ui-lint] 自测{'全部通过' if ok else '存在失败'}")
    return 0 if ok else 1


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        sys.exit(self_test())
    sys.exit(main())
