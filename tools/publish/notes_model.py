import re
import sys

def die(msg: str) -> None:
    print(f"[publish] ✗ {msg}", file=sys.stderr)
    sys.exit(1)

HEADING_LINE = re.compile(r"^\s*#{1,6}\s")
BULLET_MARK = re.compile(r"^\s*(?:[-*+]|\d+[.)])\s+")
# 生成器溯源行（gen_release_note.py 产出的固定开头）—— 文件结构，不是要点
PROVENANCE_PREFIX = "本文件由 tools/gen_release_note.py 自动生成"


def enforce_delivery_mode(mode: str, require_patch: bool, patch_meta: dict | None) -> dict | None:
    """N-UPD-005（FR-005）：交付模式裁决（纯函数，先于任何网络写）。

    - full  → 显式丢弃差分产物（通道不写 patch，交付声明 patch:false）；
    - patch → 差分资产缺失即 die() 红灯拒发（绝不「静默整包」；模式开关
              必须与 --require-patch 成对，防误用）；
    - auto  → 按实际产物如实声明（现状语义，诚实降级）。
    返回裁决后的 patch_meta（full 模式恒 None）。
    """
    if mode == "full" and patch_meta is not None:
        print("[publish] delivery_mode=full：显式整包交付 —— 差分产物不上传、通道不写 patch")
        return None
    if mode == "patch":
        if patch_meta is None:
            die(
                "delivery_mode=patch 但差分资产不可用（--patch-file/--patch-meta 缺失、"
                "损坏或校验不过）—— 红灯拒发（N-UPD-005 FR-005：绝不「静默整包」）"
            )
        if not require_patch:
            die("delivery_mode=patch 必须与 --require-patch 同用（模式开关与门禁成对，防误用）")
    if mode == "auto" and patch_meta is None:
        print("[publish] delivery_mode=auto：无差分产物 —— 诚实整包交付（delivery.patch=false）")
    return patch_meta


def channel_notes(raw_notes: list[str]) -> list[str]:
    """剥掉结构行（Markdown 标题 / 空行 / 生成器溯源行），其余原样保序。"""
    return [
        n for n in raw_notes
        if n.strip() and not HEADING_LINE.match(n) and not n.lstrip().startswith(PROVENANCE_PREFIX)
    ]


def channel_title(tag: str, notes: list[str], fallback: str = "例行发布") -> str:
    """「tag —— 首条要点」；要点自带的列表前缀剥除，无要点时用 fallback。"""
    first = notes[0] if notes else ""
    return f"{tag} —— {BULLET_MARK.sub('', first).strip() or fallback}"


def release_body_lines(notes: list[str]) -> list[str]:
    """Release 正文行：统一加 "- " 前缀，已带列表前缀的先剥掉（不双前缀）。"""
    return [f"- {BULLET_MARK.sub('', n).strip()}" for n in notes]


