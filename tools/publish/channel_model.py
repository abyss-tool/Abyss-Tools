import json
from datetime import datetime, timezone

from delta_legs import parse_skips  # 聚合腿跳过汇总解析（与 delta_legs 输出互逆）

from .constants import (API, RELEASE_REPO, REASON_DELIVERY_FULL, HONEST_SKIP_REASONS,
                         INDEX_WINDOW_TAGS, MAX_INDEX_BYTES, INDEX_ARCHIVE_DIR, TAG_RE,
                         CHUNK_SIZE, MAX_AGGREGATES)
from .notes_model import channel_title, die, release_body_lines

def _tag_version(tag):
    """'v0.12.139' → (0, 12, 139)；非法 → None（排序时沉底，最先被窗口淘汰）。"""
    m = TAG_RE.match(tag or "")
    return tuple(int(p) for p in m.groups()) if m else None


def apply_index_window(patches: dict, latest_tag: str, window_tags: int = INDEX_WINDOW_TAGS,
                       max_bytes: int = MAX_INDEX_BYTES) -> tuple[dict, list[dict], int]:
    """热索引滚动窗口（纯函数）：返回 (裁剪后的 patches 字典, 归档腿, 序列化字节数)。

    规则：
      1. 目标版本（toTag）按 SemVer 降序，保留最近 window_tags 个（latestTag
         恒在保留集内 —— 本版腿绝不因窗口被淘汰）；
      2. 紧凑序列化（ separators=(",", ":")，客户端 / 门禁只做 JSON 解析，
         不依赖缩进）后仍超过 max_bytes → 继续淘汰最老的目标版本，直到
         达标或只剩 latestTag（本版腿永不裁剪，此时如实超限，由门禁红灯）。
    归档腿 = 被窗口淘汰的腿（调用方写入季度归档清单）。
    """
    legs = [p for p in patches.get("patches", []) if isinstance(p, dict)]
    to_tags = {p.get("toTag") for p in legs if p.get("toTag")}
    to_tags.add(latest_tag)
    ordered = sorted(to_tags, key=lambda t: (_tag_version(t) is None, _tag_version(t) or (0, 0, 0)),
                     reverse=True)
    keep = set(ordered[: max(1, window_tags)])
    other = {k: v for k, v in patches.items() if k != "patches"}

    def assemble(kept: list[dict]) -> tuple[dict, int]:
        out = dict(other)
        out["patches"] = kept
        return out, len(json.dumps(out, ensure_ascii=False, separators=(",", ":")).encode("utf-8"))

    while True:
        kept = [p for p in legs if p.get("toTag") in keep]
        out, size = assemble(kept)
        droppable = keep - {latest_tag}
        if size <= max_bytes or not droppable:
            break
        oldest = min(droppable, key=lambda t: (_tag_version(t) is None, _tag_version(t) or (0, 0, 0)))
        keep.discard(oldest)
        print(f"[publish] ⚠ 热索引超限（{size} B > {max_bytes} B）—— 再淘汰最老目标版本 {oldest}")
    archived = [p for p in legs if p.get("toTag") not in keep]
    return out, archived, size


def _roll_changelog(changelog: dict, args, version_name: str, today: str, notes: list[str]) -> dict:
    """changelog 滚动（原内联逻辑原样抽出）：旧 latest 下沉 history，新版本置顶。"""
    changelog["schema"] = "abyss-changelog-v1"
    changelog["generatedAt"] = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    if changelog.get("latest"):
        changelog.setdefault("history", []).insert(0, changelog["latest"])
    changelog["latest"] = {
        "versionName": version_name,
        "versionCode": args.version_code,
        "tag": args.tag,
        "date": today,
        # C-02：title 不再重复拼接 H1；notes 只含要点行；markdown 前缀统一
        # （已带列表前缀的先剥再加，杜绝 "- - " 双前缀与 "- # 标题" 列表项）。
        "title": args.title or channel_title(args.tag, notes),
        "notes": notes,
        "markdown": ("\n".join(release_body_lines(notes))) if notes else None,
        "releaseUrl": f"https://github.com/{RELEASE_REPO}/releases/tag/{args.tag}",
    }
    changelog["history"] = changelog.get("history", [])[:20]
    return changelog


def archive_path(published_at: str) -> str:
    """归档清单路径：按归档时刻（UTC）所在季度分文件。"""
    moment = datetime.fromisoformat(published_at.replace("Z", "+00:00"))
    return f"{INDEX_ARCHIVE_DIR}/{moment.year}Q{(moment.month - 1) // 3 + 1}.json"


def merge_archive(existing: list[dict], archived: list[dict]) -> list[dict]:
    """归档合并（纯函数）：已有条目优先，(fromTag, toTag) 去重，新归档腿追加保序。"""
    seen = {(e.get("fromTag"), e.get("toTag")) for e in existing if isinstance(e, dict)}
    merged = [e for e in existing if isinstance(e, dict)]
    for leg in archived:
        key = (leg.get("fromTag"), leg.get("toTag"))
        if key not in seen:
            seen.add(key)
            merged.append(leg)
    return merged


def build_channel_health(
    latest_tag: str,
    ingress: int,
    aggregates: int,
    skip_reason: str | None,
    aggregate_skips: dict[str, int] | None = None,
) -> dict:
    """version.json.channelHealth（诊断元数据，随清单签名；客户端不据此决策）。

    [aggregate_skips]：聚合腿诚实跳过汇总 {原因: 条数}（无则不写字段）——
    窗口内基座不可达时，门禁据此区分「被体积门禁拒发」与「未解释失败」。
    """
    health = {
        "latestTag": latest_tag,
        "ingress": ingress,
        "aggregates": aggregates,
        "skipReason": skip_reason,
    }
    if aggregate_skips:
        health["aggregateSkips"] = dict(sorted(aggregate_skips.items()))
    return health


def normalize_aggregate_skips(text: str | None) -> dict[str, int]:
    """--aggregate-skips 解析与校验（fail-closed）：只接受诚实原因与正整数条数。"""
    if not text or not text.strip():
        return {}
    try:
        skips = parse_skips(text)
    except ValueError as e:
        die(f"--aggregate-skips 非法（{e}）—— 拒绝发布")
    for reason in skips:
        if reason not in HONEST_SKIP_REASONS:
            die(
                f"聚合腿跳过原因「{reason}」不是诚实原因（{sorted(HONEST_SKIP_REASONS)}）"
                " —— 未解释失败不得登记为已解释降级（N-UPD-006）"
            )
    return skips


def normalize_skip_reason(reason: str | None, delivery_mode: str) -> str | None:
    """只接受诚实原因（fail-closed）：未解释失败不得登记为 skipReason。

    delivery_mode=full 无原因参数时自动登记显式整包；其余情况原样校验。
    """
    if delivery_mode == "full":
        return reason or REASON_DELIVERY_FULL
    if reason is None:
        return None
    if reason not in HONEST_SKIP_REASONS:
        die(
            f"patch skipReason「{reason}」不是诚实原因（{sorted(HONEST_SKIP_REASONS)}）"
            " —— 未解释失败不得登记为已解释降级（N-UPD-006）"
        )
    return reason


# ── C-02 修复（2026-12-08）：changelog 结构降级的发布侧兜底 ──────────────
# 旧链路 auto-release.yml 把说明文件逐行喂进 --notes（含首行 H1 与生成器
# 溯源行），四处上屏全部失真（v0.11.53 实测）：
#   · changelog title 拼成 "v0.11.53 —— # v0.11.53 发布要点"（标题重复拼接）；
#   · changelog notes[0] 是 Markdown H1 文本；
#   · changelog markdown 给 H1 加 "- " 前缀，标题变成列表项；
#   · Release 正文要点行双前缀 "- - fix(...)"。
# 发布侧装配前剥掉「结构行」：Markdown 标题行是文件结构不是要点；要点
# 自带的列表前缀在拼 title / Release 正文时剥除。工作流侧已同步只喂要点
# 行（auto-release / release 同改），此处是最后一道防线 —— 手工 --notes
# 误带标题行也不再上屏。
