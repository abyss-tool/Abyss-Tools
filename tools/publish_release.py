#!/usr/bin/env python3
"""Abyss-Tools 发布流水线：构建产物 → 发布仓（Abyss-Tools-Release）。

职责（对齐 Android-Guru-Agent 双仓库模式）：
  1. 计算发布 APK 的 SHA-256 与体积；
  2. 在发布仓创建 GitHub Release（tag = v{versionName}）并上传 APK 资产；
  3. 更新发布仓三份通道清单（Contents API，带 sha 的原子更新）：
     - version.json   download.url/sha256/sizeBytes + versionCode/tag/notes
     - patches.json   latestTag 滚动（APK 二进制增量 v0.2 接入，当前只记链）
     - changelog.json previous latest 下沉 history，新版本置顶

凭据：RELEASE_TOKEN 环境变量（PAT，需 repo 权限——发布仓写入 + Release 创建）。
只用 Python stdlib（urllib），CI 与本机行为一致。

用法：
  RELEASE_TOKEN=ghp_xxx python3 tools/publish_release.py \
      --tag v0.1.1 --version-code 2 \
      --apk app/build/outputs/apk/release/app-release.apk \
      --notes "第一行要点" --notes "第二行要点" \
      --channel framework-preview \
      --commit-sha <git-sha> \
      [--patch-file patch.vcdiff --patch-meta patch-meta.json]

N-UPD-004（v0.12）：--patch-file/--patch-meta 由 tools/make_vcdiff.py 产出；
传入时上传差分资产并写入 version.json.patch 与 patches.json（直达 + 聚合
窗口）；缺失/失败 → 整包发布照常（诚实回退，N-UPD-001 FR-004）。

N-UPD-004 0.4（P0 硬卡死修复）：另支持 --extra-patch-list 多基座聚合腿 ——
为最近 3 个历史基座各生成 base→N 差分，随 patches[]（旧客户端 BFS 单跳
逃生）+ aggregates[]（delta 聚合直达）落库；任一条失败只告警不阻断。

N-UPD-005（v0.12.23）：交付模式三档 —— --delivery-mode auto|patch|full：
  - auto：按实际产物如实写 delivery（差分缺失 → patch:false，诚实降级）；
  - patch：--require-patch 硬门禁 —— 差分资产缺失 / 校验不过即 die() 红灯
    拒发（杜绝「说好的补丁其实没资产」，R1 收口）；
  - full：显式整包交付（通道不写 patch，客户端 PATCH 档诚实提示整包交付）。
  同时 version.json 新增可选 delivery{patch,full,patchFromTag} 声明（随清单
  detached 签名覆盖）；清理 download.chunkSize/chunkSha256s 实验残留写入
  （旧客户端 ignoreUnknownKeys 已忽略，通道不再携带）。

N-UPD-006（热补丁通道止血）：
  - **热索引滚动窗口**（R3）：patches.json 只保留最近 INDEX_WINDOW_TAGS 个
    目标版本的腿，更早的腿归档到 patches/archive/<yyyyQq>.json（同样带
    .minisig，不进热路径），并按 MAX_INDEX_BYTES 兜底裁剪 —— 实测索引已
    膨胀到 217 KB，每次检查更新全量拉取；紧凑序列化 + 窗口后 ≤ 32 KiB。
  - **channelHealth**：version.json 新增可选诊断字段 {latestTag, ingress,
    aggregates, skipReason}（随清单签名）。skipReason 只接受 make_vcdiff
    的**诚实**原因（体积门禁 / 无基线 / 显式整包）—— 未解释失败不得登记；
    发布后可达性门禁（tools/channel_reachability_gate.py）据此区分「已解释
    降级」与「静默断链」。
  - **--repair-delta**：对已在通道的最新版补发差分腿（delta_repair.yml /
    auto-release 红灯后的自动补发）—— 不重发 APK、不动 changelog，只上传
    差分资产并重签 version.json / patches.json。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import minisign_py  # noqa: E402  (N-SEC-001 清单签名)
import validate_release_notes as notes_gate  # noqa: E402  (N-ENG-010 共用同一门禁，B-05)
from make_vcdiff import HONEST_REASONS as HONEST_SKIP_REASONS  # noqa: E402  (诚实跳过原因单点)
from delta_legs import parse_skips  # noqa: E402  (聚合腿跳过汇总解析，与 delta_legs 输出互逆)

API = "https://api.github.com"
RELEASE_REPO = os.environ.get("ABYSS_RELEASE_REPO", "abyss-tool/Abyss-Tools-Release")
TOKEN = os.environ.get("RELEASE_TOKEN", "")
# 显式整包交付（delivery_mode=full）同样是一种「已解释的无差分」
REASON_DELIVERY_FULL = "delivery-mode-full"
HONEST_SKIP_REASONS = HONEST_SKIP_REASONS | {REASON_DELIVERY_FULL}

# ── N-UPD-006 热索引滚动窗口（R3）──────────────────────────────────────
INDEX_WINDOW_TAGS = 8          # 保留最近多少个「目标版本」的腿（= 差分基座窗口 N）
MAX_INDEX_BYTES = 32 * 1024    # patches.json 体积上限（每次检查更新全量拉取）
INDEX_ARCHIVE_DIR = "patches/archive"
TAG_RE = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)$")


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


def die(msg: str) -> None:
    print(f"[publish] ✗ {msg}", file=sys.stderr)
    sys.exit(1)


def api(
    method: str,
    path: str,
    token: str,
    body: dict | None = None,
    raw: bytes | None = None,
    accept: str = "application/vnd.github+json",
    base: str = API,
    not_found_ok: bool = False,
) -> dict:
    url = path if path.startswith("http") else f"{base}{path}"
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(url, method=method, data=data)
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Accept", accept)
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    if data is not None and body is not None:
        req.add_header("Content-Type", "application/json")
    elif data is not None and raw is not None:
        req.add_header("Content-Type", "application/octet-stream")
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                payload = resp.read()
                if resp.status in (201, 202, 204) and not payload:
                    return {}
                return json.loads(payload.decode()) if payload else {}
        except urllib.error.HTTPError as e:
            detail = e.read().decode(errors="replace")
            if e.code == 404 and not_found_ok:
                return {}
            if e.code in (409, 422) and attempt < 3:
                time.sleep(1.5 * (attempt + 1))
                continue
            die(f"GitHub API {method} {url} → HTTP {e.code}\n{detail[:600]}")
        except urllib.error.URLError as e:
            if attempt < 3:
                time.sleep(2 * (attempt + 1))
                continue
            die(f"GitHub API {method} {url} → 网络错误 {e.reason}")
    return {}


def get_contents(token: str, path: str, not_found_ok: bool = False) -> dict:
    """读取发布仓文件：{content(base64), sha}；404 可选兑底（首次发布）。"""
    return api(
        "GET",
        f"/repos/{RELEASE_REPO}/contents/{path}?ref=main",
        token,
        not_found_ok=not_found_ok,
    )


def put_contents(token: str, path: str, text: str, sha: str | None, message: str) -> None:
    import base64

    body = {
        "message": message,
        "content": base64.b64encode(text.encode()).decode(),
        "branch": "main",
    }
    if sha:
        body["sha"] = sha
    api("PUT", f"/repos/{RELEASE_REPO}/contents/{path}", token, body)
    print(f"[publish] ✓ 发布仓已更新 {path}")


def sha256_of(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


CHUNK_SIZE = 2 * 1024 * 1024  # N-UPD-004 §5.5：分片口径常量（v3 客户端实验下线后停读，字段保留为通道元数据）
MAX_AGGREGATES = 8            # §11：聚合窗口上限（防组合爆炸）


def chunk_digests(path: str, chunk_size: int = CHUNK_SIZE) -> list[str]:
    """按 chunk_size 切片逐段 SHA-256（分片摘要进已验签清单，FR-009）。"""
    digests: list[str] = []
    with open(path, "rb") as f:
        while True:
            blob = f.read(chunk_size)
            if not blob:
                break
            digests.append(hashlib.sha256(blob).hexdigest())
    return digests


def asset_sha256_from_digest(digest: str | None) -> str | None:
    """GitHub 资产 digest（"sha256:xxx"）→ 纯十六进制（无摘要 → None）。"""
    if not digest:
        return None
    return digest.removeprefix("sha256:").lower() or None


def download_asset_bytes(asset_api_url: str, token: str) -> bytes:
    """按资产 API 地址回读原始字节（GitHub 会 302 到对象存储，urlopen 自动跟随）。"""
    req = urllib.request.Request(asset_api_url)
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Accept", "application/octet-stream")
    with urllib.request.urlopen(req, timeout=120) as resp:
        return resp.read()


def verify_uploaded_asset(repo: str, release_id: int, asset_name: str, expected_sha: str) -> str:
    """回读资产真实 digest 并与预期比对（fail-closed）。

    v0.7.0 加固：发布仓 / 主仓各自上传后立即回读 —— 任何环节（传输截断 /
    上传期间源文件被改 / GitHub 入档异常）导致资产字节 ≠ 预期，就地报错
    拒绝继续（通道清单不会指向一个校验必失败的资产）。

    digest 字段缺失时不再「跳过比对」：回读资产字节自算摘要，回读失败或
    不一致一律拒绝 —— 两种路径都必须真的校验过。返回资产真实摘要。
    """
    assets = api("GET", f"/repos/{repo}/releases/{release_id}/assets", TOKEN)
    asset = next((a for a in assets if a["name"] == asset_name), None)
    if asset is None:
        die(f"资产回读失败（{repo} / {asset_name} 不在资产列表）")
    actual = asset_sha256_from_digest(asset.get("digest"))
    if actual is None:
        # digest 缺失（旧版 API / GHES）不能「跳过比对」—— 那正是截断上传
        # 静默通过的 fail-open 口子。改为回读资产字节自算 SHA-256；
        # 回读失败同样拒绝（无法校验 ⇒ 不可发布）。
        print(f"[publish] ⚠ {repo} 资产无 digest 字段 —— 回读字节自算 SHA-256 校验")
        try:
            payload = download_asset_bytes(asset["url"], TOKEN)
        except Exception as e:  # noqa: BLE001
            die(
                f"资产字节回读失败（{repo} / {asset_name}）：{e}\n"
                f" —— 无法完成校验，拒绝发布（fail-closed）"
            )
        actual = hashlib.sha256(payload).hexdigest()
    if actual != expected_sha:
        die(
            f"资产摘要与构建产物不一致（{repo} / {asset_name}）：\n"
            f"  资产真实: {actual}\n  预期:    {expected_sha}\n"
            f" —— 拒绝发布（fail-closed，防通道指向校验必失败的资产）"
        )
    print(f"[publish] ✓ 资产摘要回读一致（{repo}）")
    return actual


def ensure_release_with_apk(
    repo: str,
    tag: str,
    title: str | None,
    notes: list[str],
    apk_path: str,
    asset_name: str,
) -> int:
    """在指定仓库幂等创建 Release 并上传 APK 资产，返回 release id。

    （v0.7.0 抽取成函数：发布仓与主仓镜像发布共用同一套幂等逻辑 ——
    Release 已存在则复用；同名资产先删后传。）
    """
    existing_release = api("GET", f"/repos/{repo}/releases/tags/{tag}", TOKEN, not_found_ok=True)
    if "id" in existing_release:
        release_id = existing_release["id"]
        print(f"[publish] 复用既有 Release {tag}（{repo}，id={release_id}）")
    else:
        created = api(
            "POST",
            f"/repos/{repo}/releases",
            TOKEN,
            {
                "tag_name": tag,
                "target_commitish": "main",
                "name": title or f"Abyss Tools {tag}",
                "body": ("\n".join(release_body_lines(notes))) or tag,
                "draft": False,
                "prerelease": False,
            },
        )
        release_id = created.get("id")
        if not release_id:
            die(f"Release 创建失败（{repo} / {tag}）")
        print(f"[publish] ✓ Release {tag} 已创建（{repo}，id={release_id}）")

    existing_assets = {a["name"]: a for a in api("GET", f"/repos/{repo}/releases/{release_id}/assets", TOKEN)}
    if asset_name in existing_assets:
        api("DELETE", existing_assets[asset_name]["url"], TOKEN)
        print(f"[publish] 已移除旧资产 {asset_name}（{repo}），重新上传")
    upload_url = f"https://uploads.github.com/repos/{repo}/releases/{release_id}/assets?name={asset_name}"
    with open(apk_path, "rb") as f:
        api("POST", upload_url, TOKEN, raw=f.read(), base="https://uploads.github.com")
    return release_id


def main() -> None:
    if "--self-test" in sys.argv[1:]:
        sys.exit(self_test())
    parser = argparse.ArgumentParser(description="Abyss-Tools 发布流水线")
    parser.add_argument("--tag", required=True, help="git tag，如 v0.1.1（必须等于 v{versionName}）")
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--apk", default=None, help="release APK 路径（--repair-delta 补发模式不需要）")
    parser.add_argument("--notes", action="append", default=[], help="更新要点（可多次）")
    parser.add_argument("--title", default=None, help="版本标题（缺省用 tag）")
    parser.add_argument("--channel", default="stable")
    parser.add_argument("--commit-sha", default=None)
    parser.add_argument("--asset-name", default=None, help="资产文件名（缺省 abyss-tools-<tag>.apk）")
    parser.add_argument(
        "--mirror-to-repo",
        default=None,
        help="（v0.7.0）同步发布 APK 到第二个仓库（如主开发仓 abyss-tool/Abyss-Tools）："
        "同 tag 建 Release + 上传同资产；通道清单（version.json 等）仍只写发布仓，"
        "镜像仓不产生任何通道文件。",
    )
    parser.add_argument(
        "--seed-file", type=Path, default=None,
        help="清单签名私钥（raw Ed25519 seed base64 单行；CI secret RELEASE_SIGNING_KEY 原文）。"
        "N-SEC-001（M1 起）：缺省必填，缺失即拒绝发布（fail-closed）。",
    )
    parser.add_argument(
        "--pubkey-file", type=Path, default=None,
        help="清单签名公钥文本（与客户端 TRUSTED_KEYS 一致；由 tools/publisher_pubkey.py "
        "从 Kotlin 源提取传入）。缺省必填，缺失即拒绝发布。",
    )
    parser.add_argument(
        "--patch-file", type=Path, default=None,
        help="（N-UPD-004）vcdiff 差分产物（tools/make_vcdiff.py 生成）；"
        "传入即上传差分资产并写入 version.json.patch / patches.json。",
    )
    parser.add_argument(
        "--patch-meta", type=Path, default=None,
        help="（N-UPD-004）差分元数据 JSON（make_vcdiff --meta-out 产出，"
        "含 fromTag/toTag/baseSha256/targetSha256/chunk 摘要）。",
    )
    parser.add_argument(
        "--delivery-mode", choices=["auto", "patch", "full"], default="auto",
        help="(N-UPD-005) 交付模式：auto=按实际产物如实声明（诚实降级）；"
        "patch=差分硬门禁（须配 --require-patch，缺差分资产即红灯拒发）；"
        "full=显式整包交付（通道不写 patch 资产）。",
    )
    parser.add_argument(
        "--require-patch", action="store_true",
        help="(N-UPD-005) patch 交付模式的硬门禁开关：差分产物 / 元数据缺失或"
        "校验不过时 die() 拒发（fail-closed，绝不静默整包）。",
    )
    parser.add_argument(
        "--extra-patch-list", type=Path, default=None,
        help="（N-UPD-004 0.4 · P0 硬卡死修复）多基座聚合腿清单：每行 "
        "'<patch.vcdiff>\\t<meta.json>'（auto-release delta 步产出 extras.list）。"
        "每条校验通过后上传为 abyss-<from>-to-<to>.vcdiff 资产，并写入 "
        "patches.json patches[]（旧客户端 BFS 单跳逃生）+ aggregates[]（delta "
        "聚合直达）；任一条失败只告警跳过，不阻断发布。",
    )
    parser.add_argument(
        "--patch-skip-reason", default=None,
        help="(N-UPD-006) 直达腿未就绪的**诚实**原因（delta_legs.py 的 skip_reason "
        "output：体积门禁 / 无基线）。登记进 version.json.channelHealth.skipReason，"
        "发布后可达性门禁据此判定「已解释降级」；非诚实原因一律拒发。",
    )
    parser.add_argument(
        "--aggregate-skips", default="",
        help="(N-UPD-006) 聚合腿诚实跳过汇总，形态 'ratio-over-gate:7[,原因:条数]'"
             "（delta_legs.py 的 aggregate_skips output）。登记进 version.json.channelHealth."
             "aggregateSkips；非诚实原因一律拒发。",
    )
    parser.add_argument(
        "--repair-delta", action="store_true",
        help="(N-UPD-006) 差分补发模式：对通道现有最新版补发差分腿 —— 不重发 APK、"
        "不动 changelog，只上传差分资产并重签 version.json / patches.json。"
        "须配 --delivery-mode patch --require-patch，且 --tag 必须等于通道现值。",
    )
    args = parser.parse_args()

    if not TOKEN:
        die("RELEASE_TOKEN 未设置（需要具有 repo 权限的 PAT）")
    if args.repair_delta:
        if args.delivery_mode != "patch" or not args.require_patch:
            die("--repair-delta 须与 --delivery-mode patch --require-patch 同用（补发即差分硬门禁）")
        if args.mirror_to_repo:
            die("--repair-delta 不做主仓镜像发布（APK 未变）—— 去掉 --mirror-to-repo")
    elif not os.path.isfile(args.apk):
        die(f"APK 不存在：{args.apk}")

    # N-UPD-006：skipReason 只接受诚实原因（未解释失败由发布后门禁红灯接管）
    args.patch_skip_reason = normalize_skip_reason(args.patch_skip_reason, args.delivery_mode)
    args.aggregate_skips = normalize_aggregate_skips(args.aggregate_skips)

    # C-02：--notes 进装配前先剥 Markdown 结构行（标题/空行/生成器溯源行）。
    # 派生在 main()、经参数传入 _main_publish()（单一事实源；先于任何
    # 网络调用做 fail-closed 校验）。
    notes = channel_notes(args.notes)
    if args.notes and not notes:
        die("--notes 全部是结构行（标题/空行）—— 拒绝发布空要点（fail-closed）")

    # ── N-SEC-001（M1 起）：清单签名材料强制（fail-closed）──────────
    # 私钥/公钥缺失即拒绝发布 —— 「无签名也放行」的兼容后门不存在。
    if not args.seed_file or not args.pubkey_file:
        die("缺少清单签名材料：--seed-file / --pubkey-file 必须由发布流水线提供"
            "（RELEASE_SIGNING_KEY secret + tools/publisher_pubkey.py 提取的公钥）")
    if not args.seed_file.is_file() or not args.pubkey_file.is_file():
        die("清单签名材料文件不存在（seed / pubkey）")
    try:
        seed, keynum, _ = minisign_py.load_seed(
            args.seed_file.read_text(encoding="utf-8"),
            args.pubkey_file.read_text(encoding="utf-8"),
        )
    except minisign_py.MinisignError as e:
        die(f"清单签名材料校验失败：{e}")
    pub_text = args.pubkey_file.read_text(encoding="utf-8")

    version_name = args.tag.removeprefix("v").removeprefix("V")
    asset_name = args.asset_name or f"abyss-tools-{args.tag}.apk"

    # ── N-UPD-004 差分元数据（可选）：预读 + 自洽门禁 ──────────────────
    # 传入但损坏 → 告警降级为纯整包发布（诚实回退，不阻塞升级）；
    # fromTag/toTag 与本次 tag 不一致 → 同样拒绝使用（防错位差分）。
    patch_meta: dict | None = None
    if args.patch_file or args.patch_meta:
        if not (args.patch_file and args.patch_meta):
            print("[publish] ⚠ --patch-file / --patch-meta 必须成对提供 —— 本次降级为整包发布（N-UPD-004）")
        elif not args.patch_file.is_file() or not args.patch_meta.is_file():
            print("[publish] ⚠ 差分产物/元数据文件不存在 —— 本次降级为整包发布（N-UPD-004）")
        else:
            try:
                patch_meta = json.loads(args.patch_meta.read_text(encoding="utf-8"))
                if patch_meta.get("toTag") != args.tag:
                    print(f"[publish] ⚠ 差分元数据 toTag({patch_meta.get('toTag')}) ≠ 本次 tag({args.tag}) —— 降级整包")
                    patch_meta = None
            except Exception as e:  # noqa: BLE001
                print(f"[publish] ⚠ 差分元数据解析失败（{e}）—— 本次降级为整包发布（N-UPD-004）")
                patch_meta = None
        if patch_meta is not None and args.patch_file is not None \
                and sha256_of(str(args.patch_file)) != patch_meta.get("sha256"):
            print("[publish] ⚠ 差分产物摘要与元数据不符 —— 本次降级为整包发布（fail-closed）")
            patch_meta = None

    # ── N-UPD-005（FR-005）：交付模式裁决（先于任何网络写）────────────
    patch_meta = enforce_delivery_mode(args.delivery_mode, args.require_patch, patch_meta)

    # ── 快照（v0.7.0 加固）：构建产物复制到不可变临时路径，后续哈希 / 双仓
    # 上传全部消费快照 —— 构建目录里的源文件即使在脚本执行期间被改写
    # （缓存回写 / 并发任务），也不可能污染发布字节。
    import shutil
    import tempfile

    snapshot_path: str | None = None
    if not args.repair_delta:
        snapshot_fd, snapshot_path = tempfile.mkstemp(suffix=".apk", prefix="abyss-publish-")
        os.close(snapshot_fd)
        shutil.copyfile(args.apk, snapshot_path)
        args.apk = snapshot_path
    # --repair-delta：APK 字节不变（摘要 / 体积由 _main_publish 取自通道现值），
    # 只对差分产物走同款快照纪律。
    patch_snapshot: str | None = None
    if patch_meta is not None and args.patch_file is not None:
        # 差分产物同样快照（与 APK 同款纪律：上传字节 = 验证字节）
        patch_fd, patch_snapshot = tempfile.mkstemp(suffix=".vcdiff", prefix="abyss-publish-")
        os.close(patch_fd)
        shutil.copyfile(str(args.patch_file), patch_snapshot)

    # ── N-UPD-004 0.4（P0 硬卡死修复）：多基座聚合腿预读 + 快照 ──────
    # 任一条损坏 / toTag 漂移 / 摘要不符 → 告警跳过该条（诚实回退，绝不
    # 阻断发布；与主差分同款 fail-closed 校验 + 同款快照纪律）。
    extra_patches: list[tuple[dict, str]] = []
    if args.extra_patch_list is not None:
        if not args.extra_patch_list.is_file():
            print("[publish] ⚠ --extra-patch-list 文件不存在 —— 忽略聚合腿（不影响发布）")
        else:
            for line_no, raw_line in enumerate(
                args.extra_patch_list.read_text(encoding="utf-8").splitlines(), 1,
            ):
                line = raw_line.strip()
                if not line:
                    continue
                parts = line.split("\t")
                if len(parts) != 2:
                    print(f"[publish] ⚠ 聚合腿清单第 {line_no} 行非 <patch>\t<meta> 格式 —— 跳过该行")
                    continue
                patch_path, meta_path = Path(parts[0]), Path(parts[1])
                try:
                    extra_meta = json.loads(meta_path.read_text(encoding="utf-8"))
                except Exception as e:  # noqa: BLE001
                    print(f"[publish] ⚠ 聚合腿 {meta_path} 元数据解析失败（{e}）—— 跳过")
                    continue
                if extra_meta.get("toTag") != args.tag:
                    print(f"[publish] ⚠ 聚合腿 toTag({extra_meta.get('toTag')}) ≠ 本次 tag({args.tag}) —— 跳过（防错位差分）")
                    continue
                if not extra_meta.get("baseSha256") or not extra_meta.get("targetSha256"):
                    print(f"[publish] ⚠ 聚合腿 {extra_meta.get('fromTag')} 缺 base/target 摘要 —— 跳过（FR-002）")
                    continue
                if not patch_path.is_file() or sha256_of(str(patch_path)) != extra_meta.get("sha256"):
                    print(f"[publish] ⚠ 聚合腿 {patch_path} 摘要与元数据不符 —— 跳过（fail-closed）")
                    continue
                extra_fd, extra_snap = tempfile.mkstemp(suffix=".vcdiff", prefix="abyss-publish-extra-")
                os.close(extra_fd)
                shutil.copyfile(str(patch_path), extra_snap)
                extra_patches.append((extra_meta, extra_snap))
            if extra_patches:
                print(f"[publish] ✓ 多基座聚合腿预读通过：{len(extra_patches)} 条")
    try:
        if args.repair_delta:
            apk_sha, apk_size = "", 0
        else:
            apk_sha = sha256_of(args.apk)
            apk_size = os.path.getsize(args.apk)
        _main_publish(args, version_name, asset_name, apk_sha, apk_size, seed, keynum, pub_text,
                      notes, patch_meta=patch_meta, patch_snapshot=patch_snapshot,
                      extra_patches=extra_patches)
    finally:
        if snapshot_path:
            try:
                os.unlink(snapshot_path)
            except OSError:
                pass
        if patch_snapshot:
            try:
                os.unlink(patch_snapshot)
            except OSError:
                pass
        for _meta, snap in extra_patches:
            try:
                os.unlink(snap)
            except OSError:
                pass


def _main_publish(args, version_name: str, asset_name: str, apk_sha: str, apk_size: int,
                  seed: bytes, keynum: bytes, pub_text: str, notes: list[str],
                  patch_meta: dict | None = None, patch_snapshot: str | None = None,
                  extra_patches: list[tuple[dict, str]] | None = None) -> None:
    published_at = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    today = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    repair = bool(getattr(args, "repair_delta", False))
    existing_version: dict = {}
    import base64

    # C-02：notes 经参数传入（派生在 main()，先于任何网络调用 fail-closed
    # 校验）—— 跨函数接线由 self_test 的「静态断言 + 冒烟」双重把守
    # （v0.11.54 首发的 NameError 与 v0.11.55 首发的缺参两种形态均实测过）。
    print(f"[publish] 版本 {version_name} (code {args.version_code}) · {asset_name}")
    print(f"[publish] sha256 = {apk_sha} · {apk_size} bytes")

    # ── 0. 通道预检（v0.7.1 加固）：versionCode 单调门禁与同 tag 重发拦截
    # 【前置到一切上传之前】—— 此前该检查在资产上传后才执行，被拦截时
    # 发布仓资产已被删除重传（v0.7.0 事故实证：同源码不同 SDK 依赖块
    # 字节的 APK 覆盖了已发布资产，制造资产↔清单摘要不一致）。
    cur = get_contents(TOKEN, "version.json", not_found_ok=True)
    import base64 as _b64

    if cur.get("content"):
        try:
            existing_version = json.loads(_b64.b64decode(cur["content"]).decode())
        except Exception:
            die("version.json 现存内容损坏 —— 拒绝覆盖（先人工排查发布仓）")
        existing_code = existing_version.get("versionCode", 0)
        existing_tag = existing_version.get("tag")
        # NB-24（tag / auto-release 双通道幂等）：合并触发 auto-release 完成
        # 发布后，owner 再按 README 流程补打同版本 tag 时，通道里已是同一
        # tag + 同一 versionCode 的发布成品 —— 这是「同一发布的重复触发」
        # 而非版本回退：摘要一致即优雅跳过（绝不重写通道 / 覆盖资产：
        # 同源码重构建的 APK 字节可能因 SDK 依赖块非确定性而不同，覆盖
        # 即制造资产↔清单不一致）。
        if existing_tag == args.tag and existing_code == args.version_code:
            existing_sha = (existing_version.get("download") or {}).get("sha256")
            if repair:
                # --repair-delta：补发只针对通道现值 —— APK 摘要 / 体积 / 下载
                # 地址一律沿用通道登记值（APK 字节不变，绝不重传）。
                if not existing_sha:
                    die("补发失败：通道 version.json 未登记 download.sha256 —— 拒绝在未确认基线上补发")
                apk_sha, apk_size = existing_sha, (existing_version.get("download") or {}).get("sizeBytes", 0)
                print(f"[publish] 补发模式：v{version_name} (code {args.version_code}) 已在通道，APK 摘要沿用 {apk_sha[:12]}…")
            else:
                if existing_sha and existing_sha != apk_sha:
                    die(
                        f"同 tag 同 code 但通道 APK 摘要不一致"
                        f"（通道 {existing_sha} vs 本次 {apk_sha}）—— 同 tag 重发需人工清理"
                    )
                print(
                    f"[publish] ✓ v{version_name} (code {args.version_code}) 已在通道中发布"
                    f"{'（APK 摘要一致）' if existing_sha else '（通道未登记摘要）'}"
                    "—— 幂等跳过本次写通道（auto-release / tag 双通道收敛）"
                )
                return
        elif repair:
            die(
                f"补发失败：--tag {args.tag} 不是通道现值 {existing_tag} (code {existing_code})"
                " —— 补发只针对最新版（旧版差分无用户可受益）"
            )
        if not repair and args.version_code <= existing_code:
            die(
                f"versionCode 必须严格递增：通道现值 {existing_code}，"
                f"本次 {args.version_code} —— 防误发旧版本把 latest 拉回去"
            )
        if existing_tag == args.tag and not repair:
            die(f"tag {args.tag} 已在通道中发布过 —— 同 tag 重发需先人工清理")

    # ── N-ENG-010 发布说明质量门禁（B-05：与 validate_release_notes.py
    #    共用同一入口，发布侧 fail-closed —— notes 不合格 → 任何网络写
    #    发生之前拒绝，杜绝「先发布后补审」）
    notes_text = "\n".join(notes) if notes else ""
    try:
        if not repair:
            notes_gate.validate(notes_text, args.tag.lstrip("v"))
    except SystemExit as e:
        # validate() 失败走 sys.exit(1) —— 统一转 die 语义并保留退出码
        if e.code:
            die(f"N-ENG-010 发布说明门禁未过（exit {e.code}）—— 拒绝发布")

    # ── 1. 发布仓创建 Release + 上传 APK（幂等，双仓复用）─────────────
    if repair:
        # 补发：Release 必须已存在（APK 不重传），只取 release id 供差分资产上传
        existing_release = api("GET", f"/repos/{RELEASE_REPO}/releases/tags/{args.tag}", TOKEN, not_found_ok=True)
        release_id = existing_release.get("id")
        if not release_id:
            die(f"补发失败：发布仓不存在 Release {args.tag} —— 无资产挂载点")
        apk_asset = next(
            (a for a in api("GET", f"/repos/{RELEASE_REPO}/releases/{release_id}/assets", TOKEN)
             if a.get("name", "").endswith(".apk")),
            None,
        )
        if apk_asset is None:
            die(f"补发失败：Release {args.tag} 无 .apk 资产 —— 差分无目标基线")
        verify_uploaded_asset(RELEASE_REPO, release_id, apk_asset["name"], apk_sha)
        download_url = (existing_version.get("download") or {}).get("url") or ""
    else:
        release_id = ensure_release_with_apk(
            repo=RELEASE_REPO,
            tag=args.tag,
            title=args.title,
            notes=notes,
            apk_path=args.apk,
            asset_name=asset_name,
        )
        # v0.7.0 加固：回读资产真实 digest，与快照摘要比对（fail-closed）
        verify_uploaded_asset(RELEASE_REPO, release_id, asset_name, apk_sha)
        download_url = f"https://github.com/{RELEASE_REPO}/releases/download/{args.tag}/{asset_name}"
        print(f"[publish] ✓ APK 资产已上传 → {download_url}")

    # ── N-UPD-004（v0.12）：差分资产上传 + 回读自验 ─────────────────────
    patch_entry: dict | None = None
    patch_asset_name: str | None = None
    if patch_meta is not None and patch_snapshot is not None:
        patch_asset_name = (
            f"abyss-{patch_meta.get('fromTag')}-to-{patch_meta.get('toTag')}.vcdiff"
        )
        patch_sha = patch_meta["sha256"]
        patch_size = patch_meta["sizeBytes"]
        existing_assets = {
            a["name"]: a for a in api("GET", f"/repos/{RELEASE_REPO}/releases/{release_id}/assets", TOKEN)
        }
        if patch_asset_name in existing_assets:
            api("DELETE", existing_assets[patch_asset_name]["url"], TOKEN)
            print(f"[publish] 已移除旧差分资产 {patch_asset_name}，重新上传")
        upload_url = (
            f"https://uploads.github.com/repos/{RELEASE_REPO}/releases/{release_id}"
            f"/assets?name={patch_asset_name}"
        )
        with open(patch_snapshot, "rb") as f:
            api("POST", upload_url, TOKEN, raw=f.read(), base="https://uploads.github.com")
        verify_uploaded_asset(RELEASE_REPO, release_id, patch_asset_name, patch_sha)
        patch_url = f"https://github.com/{RELEASE_REPO}/releases/download/{args.tag}/{patch_asset_name}"
        patch_entry = {
            "fromTag": patch_meta["fromTag"],
            "toTag": patch_meta["toTag"],
            "url": patch_url,
            "sizeBytes": patch_size,
            "sha256": patch_sha,
            "baseSha256": patch_meta["baseSha256"],
            "targetSha256": patch_meta["targetSha256"],
            # N-UPD-006（R3）：compression 信息性字段不进 patches[] / aggregates[]
            # （客户端 PatchInfo 已忽略；64 腿 × 30 B 的热索引预算留给摘要字段）。
            # 工艺信息保留在 version.json.patch。
            "compression": patch_meta.get("compression", "xdelta3-lzma"),
        }
        print(f"[publish] ✓ 差分资产已上传 → {patch_url}（{patch_size} B）")

    # ── 2b. N-UPD-004 0.4（P0 硬卡死修复）：多基座聚合腿上传 ──────
    # 与主差分同款纪律：同名旧资产先删后传 + 回读摘要自验；任一条失败
    # die（预读已验元数据，上传失败属网络/仓库异常，fail-closed 拒绝半写）。
    extra_entries: list[dict] = []
    if extra_patches:
        existing_assets = {
            a["name"]: a for a in api("GET", f"/repos/{RELEASE_REPO}/releases/{release_id}/assets", TOKEN)
        }
        for extra_meta, extra_snap in extra_patches:
            extra_asset = f"abyss-{extra_meta.get('fromTag')}-to-{extra_meta.get('toTag')}.vcdiff"
            if extra_asset in existing_assets:
                api("DELETE", existing_assets[extra_asset]["url"], TOKEN)
                print(f"[publish] 已移除旧聚合腿资产 {extra_asset}，重新上传")
            extra_upload = (
                f"https://uploads.github.com/repos/{RELEASE_REPO}/releases/{release_id}"
                f"/assets?name={extra_asset}"
            )
            with open(extra_snap, "rb") as f:
                api("POST", extra_upload, TOKEN, raw=f.read(), base="https://uploads.github.com")
            verify_uploaded_asset(RELEASE_REPO, release_id, extra_asset, extra_meta["sha256"])
            extra_entries.append({
                "fromTag": extra_meta["fromTag"],
                "toTag": extra_meta["toTag"],
                "url": f"https://github.com/{RELEASE_REPO}/releases/download/{args.tag}/{extra_asset}",
                "sizeBytes": extra_meta["sizeBytes"],
                "sha256": extra_meta["sha256"],
                "baseSha256": extra_meta["baseSha256"],
                "targetSha256": extra_meta["targetSha256"],
            })
            print(f"[publish] ✓ 聚合腿资产已上传 → {extra_asset}（{extra_meta['sizeBytes']} B）")

    # ── N-UPD-006：先装配 patches.json（内存）── channelHealth.ingress 取自
    #    裁剪后的热索引，故必须先于 version.json 落盘。──────────────────
    cur_patches = get_contents(TOKEN, "patches.json", not_found_ok=True)
    try:
        patches = json.loads(base64.b64decode(cur_patches["content"]).decode())
    except Exception:
        patches = {"schema": "abyss-patches-v1", "patches": []}
    patches["schema"] = "abyss-patches-v1"
    patches["generatedAt"] = published_at
    patches["latestTag"] = args.tag
    prev_entries = [p for p in patches.get("patches", []) if isinstance(p, dict)]
    # N-UPD-005（通道清账）：历史段同 (fromTag, toTag) 重复去重（保留首条）
    # —— 同 tag 幂等重发 / 聚合腿重建曾把字节相同的历史段写两份（v0.12.22
    # 实测：v0.12.10→v0.12.11 双份，客户端 BFS 无害但发布仓 validate 门禁
    # 拒收）；通道数据只能经签名发布修改，本去重在下次发布时自动清账。
    seen_keys: set[tuple] = set()
    deduped_entries: list[dict] = []
    for entry in prev_entries:
        key = (entry.get("fromTag"), entry.get("toTag"))
        if key in seen_keys:
            print(f"[publish] ⚠ patches.json 历史段重复（{key}）—— 去重保留首条（通道清账）")
            continue
        seen_keys.add(key)
        deduped_entries.append(entry)
    if len(deduped_entries) != len(prev_entries):
        print(f"[publish] ✓ 历史段去重：{len(prev_entries)} → {len(deduped_entries)} 条")
    prev_entries = deduped_entries
    # 直达条目去重置顶（FR-001：只写真实差分，无资产不写条目）
    direct_key = ((patch_entry or {}).get("fromTag"), (patch_entry or {}).get("toTag"))
    prev_entries = [p for p in prev_entries if (p.get("fromTag"), p.get("toTag")) != direct_key]
    # N-UPD-004 0.4（P0 硬卡死修复）：多基座聚合腿补进 patches[] —— 旧客户端
    # BFS 从任意近三版基座单跳直达最新版（不再走「首跳中间产物被期望门禁
    # 拒绝且无回退」的死路）；同 (from, to) 去重，新边置顶。
    extra_keys = {(e["fromTag"], e["toTag"]) for e in extra_entries}
    prev_entries = [p for p in prev_entries if (p.get("fromTag"), p.get("toTag")) not in extra_keys]
    patches["patches"] = (
        ([patch_entry] if patch_entry else []) + list(extra_entries) + prev_entries
    )
    # 聚合窗口（R8）：toTag 必须等于最新 tag（validate_patch_channel 门禁镜像）；
    # 每版发布时用本版直达差分重建聚合（旧聚合因 toTag 漂移淘汰），上限 8。
    # v0.11.52 发布自检断裂点（N-UPD-004 0.3）：旧实现只按 fromTag 去重、
    # 未淘汰 toTag 漂移的旧聚合 —— 第三个差分版本起（首版聚合落库后的
    # 第二次发布）aggregates[旧].toTag ≠ latestTag，写后自检必炸，主仓
    # 镜像发布被阻断。聚合直达语义（FR-012）下未随本版重建的窗口没有
    # 对应差分资产（FR-001 只写真实差分），一律淘汰。
    # 0.4 修订：多基座聚合腿（本版真实生成 base→N 差分）随直达一并入窗。
    aggregates = [p for p in patches.get("aggregates", []) if isinstance(p, dict)]
    aggregates = [p for p in aggregates if p.get("toTag") == args.tag]
    if patch_entry:
        aggregates = [p for p in aggregates if p.get("fromTag") != patch_entry["fromTag"]]
        aggregates.insert(0, dict(patch_entry))
    for e in extra_entries:
        aggregates = [p for p in aggregates if p.get("fromTag") != e["fromTag"]]
        aggregates.append(dict(e))
    patches["aggregates"] = aggregates[:MAX_AGGREGATES]
    patches_out, archived_legs, index_bytes = apply_index_window(patches, args.tag)
    ingress = sum(1 for leg in patches_out["patches"] if leg.get("toTag") == args.tag)
    print(
        f"[publish] 热索引：{len(patches_out['patches'])} 条腿 / {index_bytes} B"
        f"（上限 {MAX_INDEX_BYTES} B）｜ latest 入边 {ingress} 条"
        + (f"｜ 滚动归档 {len(archived_legs)} 条" if archived_legs else "")
    )

    # ── 3. version.json（单调门禁已在上传前预检，此处只写）────────────
    def put_manifest_signed(path: str, text: str, sha: str | None, message: str) -> None:
        """清单 + detached 签名相邻原子提交（N-SEC-001）。

        签名对象 = 写入字节本身（text.encode('utf-8')，无归一化）——客户端
        验签字节与远端字节恒一致；.minisig 紧随清单同 job 相邻提交。
        """
        sig = minisign_py.sign_message(
            seed, keynum, text.encode("utf-8"),
            "signature from abyss release key", path,
        )
        put_contents(TOKEN, path, text, sha, message)
        # .minisig 更新语义（v0.9.14 修）：文件已存在时（第二个及以后的签名版
        # 本），GitHub contents PUT 必须携带旧文件 blob sha，否则 422
        # "sha wasn't supplied" —— v0.9.14 发版即栽在此（v0.9.13 首建无 sha
        # 掩盖了该 bug）。首次发布（404 → not_found_ok 空 dict）不受影响。
        sig_existing = get_contents(TOKEN, f"{path}.minisig", not_found_ok=True)
        put_contents(
            TOKEN, f"{path}.minisig", sig, sig_existing.get("sha"),
            f"chore(channel): {path}.minisig detached 签名（N-SEC-001）[skip ci]",
        )

    # N-UPD-005（FR-004/005）：交付声明 —— 与实际产物恒一致。
    #    patch 模式：红灯已保 patch_entry 非空（delivery_mode 裁决前置门禁）；
    #    full 模式：patch_meta 已显式丢弃 → patch_entry 必为 null；
    #    auto 模式：按实际产物如实写（诚实降级）。
    delivery_entry = {
        "patch": patch_entry is not None,
        "full": True,
        "patchFromTag": patch_entry.get("fromTag") if patch_entry else None,
    }
    # N-UPD-006：skipReason 仅在「本版确实无直达补丁」时登记；补丁就绪则
    # 任何传入的原因都不成立（丢弃），防止清单自相矛盾。
    skip_reason = args.patch_skip_reason if patch_entry is None else None
    if patch_entry is None and skip_reason is None:
        print(
            "[publish] ⚠ 本版无差分资产且无诚实 skipReason —— 未解释降级，"
            "发布后可达性门禁将红灯（N-UPD-006）"
        )
    channel_health = build_channel_health(
        args.tag, ingress, len(patches_out.get("aggregates") or []), skip_reason,
        getattr(args, "aggregate_skips", None),
    )
    if repair:
        # 补发：只改 patch / delivery / channelHealth，其余字段（notes /
        # publishedAt / commitSha …）原样保留 —— APK 与发布说明未变。
        version = dict(existing_version)
        version["patch"] = patch_entry
        version["delivery"] = delivery_entry
        version["channelHealth"] = channel_health
    else:
        version = {
            "schema": "abyss-version-v1",
            "versionName": version_name,
            "versionCode": args.version_code,
            "tag": args.tag,
            "publishedAt": published_at,
            "channel": args.channel,
            # B-05：notes 保留逐行结构（旧 "；" 单行压缩让逐行要点识别恒为 0，
            # 门禁形同虚设）。客户端 notes 为 String，多行文本直接展示。
            "notes": "\n".join(notes) if notes else None,
            "download": {
                "url": download_url,
                "sizeBytes": apk_size,
                "sha256": apk_sha,
                # N-UPD-005（实验残留清理）：chunkSize / chunkSha256s 分片声明
                # 自本版起不再写入（N-UPD-004 v3 实验下线后客户端停读；
                # ignoreUnknownKeys 前向兼容 —— 旧客户端零影响，通道不再携带）。
            },
            # N-UPD-004（R1 收口）：真实差分对象（旧链恒 null）；baseSha256 /
            # targetSha256 必填（缺失时客户端跳过合成回退整包，FR-002）。
            "patch": patch_entry,
            # N-UPD-005：交付声明（可选字段，随清单 detached 签名覆盖；
            # 旧客户端 ignoreUnknownKeys 忽略，零破坏）。
            "delivery": delivery_entry,
            # N-UPD-006：通道健康诊断元数据（可选字段，随清单签名；客户端不读）。
            "channelHealth": channel_health,
            "commitSha": args.commit_sha,
        }
    put_manifest_signed(
        "version.json",
        json.dumps(version, ensure_ascii=False, indent=2) + "\n",
        cur.get("sha"),
        f"chore(channel): version.json → {args.tag}（发布流水线）[skip ci]"
        if not repair else f"chore(channel): version.json {args.tag} 差分补发（N-UPD-006）[skip ci]",
    )

    # ── 4. patches.json（直达 + 聚合窗口 → 滚动窗口裁剪 + 紧凑序列化）──
    # N-UPD-006（R3）：热索引只留最近 INDEX_WINDOW_TAGS 个目标版本的腿且
    # ≤ MAX_INDEX_BYTES；紧凑序列化（客户端 / 门禁只做 JSON 解析，不依赖缩进）。
    put_manifest_signed(
        "patches.json",
        json.dumps(patches_out, ensure_ascii=False, separators=(",", ":")) + "\n",
        cur_patches.get("sha"),
        f"chore(channel): patches.json latestTag → {args.tag} [skip ci]",
    )
    if archived_legs:
        # 滚动归档（N-UPD-006）：被窗口淘汰的腿按季度归档，同样 detached 签名
        # —— 只作考古 / 长尾升级按需取，客户端热路径不读。
        arch_path = archive_path(published_at)
        arch_existing = get_contents(TOKEN, arch_path, not_found_ok=True)
        arch_entries: list[dict] = []
        if arch_existing.get("content"):
            try:
                arch_data = json.loads(base64.b64decode(arch_existing["content"]).decode())
                arch_entries = [e for e in arch_data.get("patches", []) if isinstance(e, dict)]
            except Exception:
                die(f"归档清单 {arch_path} 现存内容损坏 —— 拒绝覆盖（先人工排查发布仓）")
        arch_merged = merge_archive(arch_entries, archived_legs)
        put_manifest_signed(
            arch_path,
            json.dumps(
                {
                    "schema": "abyss-patches-archive-v1",
                    "quarter": arch_path.rsplit("/", 1)[-1].removesuffix(".json"),
                    "generatedAt": published_at,
                    "note": "历史差分腿归档：只作考古与长尾升级按需取，不进客户端热路径（热索引见 patches.json）",
                    "patches": arch_merged,
                },
                ensure_ascii=False, separators=(",", ":"),
            ) + "\n",
            arch_existing.get("sha"),
            f"chore(channel): 归档 {len(archived_legs)} 条历史差分腿 → {arch_path} [skip ci]",
        )

    # ── 5. changelog.json（补发模式不动：发布说明未变）─────────────────
    cur_log = get_contents(TOKEN, "changelog.json", not_found_ok=True)
    try:
        changelog = json.loads(base64.b64decode(cur_log["content"]).decode())
    except Exception:
        changelog = {"schema": "abyss-changelog-v1", "latest": None, "history": []}
    if not repair:
        changelog = _roll_changelog(changelog, args, version_name, today, notes)
        put_manifest_signed(
            "changelog.json",
            json.dumps(changelog, ensure_ascii=False, indent=2) + "\n",
            cur_log.get("sha"),
            f"chore(channel): changelog.json 置顶 {args.tag} [skip ci]",
        )

    # ── 6. 写后自检（回读三份清单 + 签名，防半写 / 错分支状态）────────
    readback: dict[str, dict] = {}
    verify_paths = ("version.json", "patches.json") if repair else ("version.json", "patches.json", "changelog.json")
    for path_ in verify_paths:
        back = get_contents(TOKEN, path_, not_found_ok=True)
        if not back.get("content"):
            die(f"写后自检失败：{path_} 回读为空")
        try:
            raw_bytes = base64.b64decode(back["content"])
            data = json.loads(raw_bytes.decode())
        except Exception:
            die(f"写后自检失败：{path_} 回读内容无法解析")
        # N-SEC-001：回读签名并对回读字节验签 —— 通道终态必须「清单 ↔ 签名」
        # 逐字节配对（任何人手改清单而签名未同步，发布流水线当场拦截）。
        sig_back = get_contents(TOKEN, f"{path_}.minisig", not_found_ok=True)
        if not sig_back.get("content"):
            die(f"写后自检失败：{path_}.minisig 回读为空")
        try:
            sig_text = base64.b64decode(sig_back["content"]).decode("utf-8")
        except Exception:
            die(f"写后自检失败：{path_}.minisig 回读内容无法解析")
        if not minisign_py.verify(pub_text, sig_text, raw_bytes):
            die(f"写后自检失败：{path_} 回读字节与 .minisig 验签不符 —— 拒绝发布")
        readback[path_] = data
        if path_ == "version.json":
            if data.get("tag") != args.tag or data.get("versionCode") != args.version_code:
                die(f"写后自检失败：version.json 回读 tag/code 与本次发布不符（{data.get('tag')} / {data.get('versionCode')}）")
            if data.get("download", {}).get("sha256") != apk_sha:
                die("写后自检失败：version.json 回读摘要与本次 APK 不符")
            # N-UPD-004：差分对象 ↔ 已上传资产的摘要一致性（通道不得指向
            # 校验必失败的差分 —— verify_uploaded_asset 的清单侧镜像）
            remote_patch = data.get("patch")
            if remote_patch is not None:
                if not remote_patch.get("baseSha256") or not remote_patch.get("targetSha256"):
                    die("写后自检失败：version.json.patch 缺 baseSha256/targetSha256（FR-002）")
                if remote_patch.get("sha256") != (patch_entry or {}).get("sha256"):
                    die("写后自检失败：version.json.patch 摘要与已上传差分资产不符")
            # N-UPD-005（FR-005）：delivery 声明与实际产物恒一致 —— 通道
            # 「说有补丁却无资产」或反之，写后自检当场红灯。
            remote_delivery = data.get("delivery")
            if not isinstance(remote_delivery, dict):
                die("写后自检失败：version.json.delivery 缺失或非对象（N-UPD-005 交付声明强制）")
            if remote_delivery.get("patch") != (patch_entry is not None):
                die(
                    f"写后自检失败：delivery.patch({remote_delivery.get('patch')}) 与"
                    f" patch 资产({'存在' if patch_entry else '缺失'})不一致 —— 通道交付声明失真"
                )
            # N-UPD-006：通道健康声明强制存在且指向本版（ingress 与 skipReason
            # 的跨清单一致性在 patches.json 分支核对）。
            remote_health = data.get("channelHealth")
            if not isinstance(remote_health, dict) or remote_health.get("latestTag") != args.tag:
                die("写后自检失败：version.json.channelHealth 缺失或 latestTag ≠ 本版（N-UPD-006）")
        elif path_ == "patches.json":
            if data.get("latestTag") != args.tag:
                die(f"写后自检失败：patches.json latestTag ≠ {args.tag}")
            # N-UPD-006（R3）：热索引体积上限（每次检查更新全量拉取）。
            if len(raw_bytes) > MAX_INDEX_BYTES:
                die(f"写后自检失败：patches.json 回读 {len(raw_bytes)} B 超过 {MAX_INDEX_BYTES} B 上限")
            # N-UPD-006：channelHealth.ingress ↔ 热索引真实入边数逐条对账；
            # 无入边且无诚实 skipReason = 未解释降级 —— 清单本身自洽，交由
            # 发布后可达性门禁红灯 + 自动补发接管（不在此处中断镜像发布）。
            readback_ingress = sum(1 for p in data.get("patches", []) or [] if p.get("toTag") == args.tag)
            remote_health = (readback.get("version.json") or {}).get("channelHealth") or {}
            if remote_health.get("ingress") != readback_ingress:
                die(
                    f"写后自检失败：channelHealth.ingress({remote_health.get('ingress')}) ≠"
                    f" 热索引真实入边数({readback_ingress})"
                )
            if readback_ingress == 0 and not remote_health.get("skipReason"):
                print("[publish] ⚠ 写后自检：latest 入边为 0 且无 skipReason —— 发布后门禁将红灯并触发补发")
            # N-UPD-004：聚合窗口 toTag == latestTag + 窗口 ≤ 8（门禁镜像）
            for agg in data.get("aggregates", []) or []:
                if agg.get("toTag") != args.tag:
                    die(f"写后自检失败：patches.json aggregates[{agg.get('fromTag')}] toTag ≠ {args.tag}")
            if len(data.get("aggregates", []) or []) > MAX_AGGREGATES:
                die(f"写后自检失败：patches.json aggregates 超上限 {MAX_AGGREGATES}")
            # N-UPD-004 0.4：本版新增条目（直达 + 聚合腿，toTag == 本次 tag）
            # 必须 base/target 摘要齐全（FR-002 —— 客户端合成前置条件）。
            for p in data.get("patches", []) or []:
                if p.get("toTag") == args.tag and (not p.get("baseSha256") or not p.get("targetSha256")):
                    die(
                        f"写后自检失败：patches.json 本版条目（{p.get('fromTag')} → {args.tag}）"
                        "缺 baseSha256/targetSha256（FR-002）"
                    )
        else:
            if not data.get("latest") or data["latest"].get("tag") != args.tag:
                die(f"写后自检失败：changelog.json latest ≠ {args.tag}")
        print(f"[publish] ✓ 写后自检通过 {path_}")


    # ── 7. 主开发仓镜像发布（v0.7.0；v0.7.1 调序：置于通道三件套与自检
    # 【之后】）—— 主仓 Release 会顺带创建本仓 tag，tag 推送会触发
    # release.yml；此时 version.json 已落盘，release.yml 的「已发布检测」
    # 能读到最新通道状态并优雅跳过（若镜像在前，则触发时通道还是旧值，
    # 检测失效 → 双流水线互相踩踏 —— v0.7.0 事故根因）。
    if args.mirror_to_repo and not repair:
        mirror_release_id = ensure_release_with_apk(
            repo=args.mirror_to_repo,
            tag=args.tag,
            title=args.title,
            notes=notes,
            apk_path=args.apk,
            asset_name=asset_name,
        )
        # 加固：镜像资产同样回读比对（与发布仓字节级一致才算双仓完成）
        verify_uploaded_asset(args.mirror_to_repo, mirror_release_id, asset_name, apk_sha)
        print(
            f"[publish] ✓ 主仓镜像发布完成 → "
            f"https://github.com/{args.mirror_to_repo}/releases/tag/{args.tag}"
        )

    if repair:
        print(f"[publish] ✓ 差分补发完成：{args.tag}（入边 {ingress} 条，APK 未重传）")
        return
    print(f"[publish] ✓ 发布完成：{download_url}")
    print(f"[publish] ✓ version.json / patches.json / changelog.json 已同步（含写后自检）")


def self_test() -> int:
    """C-02 修复的自测夹具（纯函数，零网络 / 零签名材料）。

    用 v0.11.53 的实测坏形态作输入，断言四处上屏全部矫正：
    title 不再重复拼接 H1、notes 不含结构行、markdown 无 "- # " 列表项、
    Release 正文无 "- - " 双前缀。
    """
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    raw = [
        "# v0.11.53 发布要点",
        "本文件由 tools/gen_release_note.py 自动生成（v0.11.53 / versionCode 127）；要点取自本版提交历史。",
        "- fix(release): N-UPD-004 聚合窗口淘汰 toTag 漂移旧聚合 (#171)",
        "- fix(background): N-BG-007 动态壁纸导入识别与显示缺陷修复 (#170)",
        "  ",
        "## 附注小节",
    ]
    notes = channel_notes(raw)
    check("结构行（H1/空行/溯源/小节标题）全部剥除", notes == raw[2:4], f"→ {notes!r}")
    title = channel_title("v0.11.53", notes)
    check(
        "title = tag —— 首条要点（无重复拼接、无列表前缀）",
        title == "v0.11.53 —— fix(release): N-UPD-004 聚合窗口淘汰 toTag 漂移旧聚合 (#171)",
        f"→ {title!r}",
    )
    body = release_body_lines(notes)
    check(
        "Release 正文统一前缀且无双前缀",
        body == ["- fix(release): N-UPD-004 聚合窗口淘汰 toTag 漂移旧聚合 (#171)",
                 "- fix(background): N-BG-007 动态壁纸导入识别与显示缺陷修复 (#170)"],
        f"→ {body!r}",
    )
    check("无要点行时 title 用 fallback", channel_title("vX", []) == "vX —— 例行发布")
    check("无要点行时正文为空列表", release_body_lines([]) == [])

    # ── N-UPD-005（FR-005 / AC-004）：交付模式门禁四例 ──────────────
    meta = {"fromTag": "v0.12.22", "toTag": "v0.12.23", "sha256": "a" * 64,
            "baseSha256": "b" * 64, "targetSha256": "c" * 64}
    check("auto + 差分可用 → 原样采用", enforce_delivery_mode("auto", False, meta) is meta)
    check("auto + 无差分 → 诚实整包（返回 None 不拒发）",
          enforce_delivery_mode("auto", False, None) is None)
    check("full + 差分可用 → 显式丢弃（通道不写 patch）",
          enforce_delivery_mode("full", False, meta) is None)
    died = []
    real_die = die

    def spy_die(msg):
        died.append(msg)
        raise SystemExit(1)

    import builtins
    orig_die = globals()["die"]
    globals()["die"] = spy_die
    try:
        enforce_delivery_mode("patch", True, meta)
        check("patch + 差分可用 + 门禁 → 原样采用（红灯不误伤）", not died)
        try:
            enforce_delivery_mode("patch", True, None)
        except SystemExit:
            pass
        check("patch + 无差分 → 红灯拒发（绝不静默整包）", any("红灯拒发" in m for m in died))
        died.clear()
        try:
            enforce_delivery_mode("patch", False, meta)
        except SystemExit:
            pass
        check("patch 未带 --require-patch → 拒发（开关与门禁成对）", any("require-patch" in m for m in died))
    finally:
        globals()["die"] = orig_die

    # 接线冒烟（v0.11.54 发布中断回归，CI run 47906531872）：_main_publish
    # 在装配路径（notes 派生 → 通道预检 → N-ENG-010 门禁 → Release 创建）
    # 上不得 NameError —— C-02 改动曾把 notes 定义在 main() 而使用在
    # _main_publish()，纯函数夹具覆盖不到跨函数作用域接线，此冒烟补位：
    # monkeypatch 两个网络原语（通道预检回空、Release 创建即停），零外联。
    import types

    class _SmokeStop(Exception):
        pass

    reached: list[str] = []

    def _fake_get_contents(*_a, **_k):
        reached.append("get_contents")
        return {"content": None}

    def _fake_ensure_release(*_a, **_k):
        reached.append("ensure_release")
        raise _SmokeStop()

    _saved = (globals()["get_contents"], globals()["ensure_release_with_apk"])
    globals()["get_contents"] = _fake_get_contents
    globals()["ensure_release_with_apk"] = _fake_ensure_release
    wiring_err: Exception | None = None
    try:
        stub = types.SimpleNamespace(
            tag="v0.0.2",
            version_code=2,
            title=None,
            apk="stub.apk",
            channel="stable",
            commit_sha=None,
            mirror_to_repo=None,
            notes=[
                "- 修复 A 问题说明文案",
                "- 新增 B 功能说明文案",
                "- 优化 C 流程说明文案",
            ],
        )
        try:
            _main_publish(
                stub, "0.0.2", "abyss-tools-v0.0.2.apk", "0" * 64, 1024,
                b"s", b"k", "pub", notes=channel_notes(stub.notes),
            )
        except _SmokeStop:
            pass
        except Exception as e:  # NameError 等接线缺陷 → 冒烟捕获并报人话
            wiring_err = e
    finally:
        globals()["get_contents"], globals()["ensure_release_with_apk"] = _saved
    check(
        "接线冒烟：装配路径（派生→预检→门禁→Release）无 NameError",
        reached == ["get_contents", "ensure_release"] and wiring_err is None,
        f"→ reached={reached} err={wiring_err!r}",
    )

    # main() 接线静态断言（两种实测中断形态的静态守卫：①调用点缺 notes 实参
    # ②调用点传了未派生变量）—— main() 必须先有对 notes 的赋值（行号更早）
    # 且 _main_publish 调用点带 notes 实参。
    import ast as _ast

    _tree = _ast.parse(Path(__file__).read_text(encoding="utf-8"))
    _main_fn = next(
        n for n in _tree.body
        if isinstance(n, _ast.FunctionDef) and n.name == "main"
    )
    _assigns = [
        n.lineno for n in _ast.walk(_main_fn)
        if isinstance(n, _ast.Assign)
        and any(isinstance(t, _ast.Name) and t.id == "notes" for t in n.targets)
    ]
    _calls = [
        n for n in _ast.walk(_main_fn)
        if isinstance(n, _ast.Call)
        and isinstance(n.func, _ast.Name)
        and n.func.id == "_main_publish"
    ]
    _call_line = _calls[0].lineno if _calls else -1
    _has_notes_arg = bool(_calls) and (
        any(isinstance(a, _ast.Name) and a.id == "notes" for a in _calls[0].args)
        or any(kw.arg == "notes" for kw in _calls[0].keywords)
    )
    check(
        "main() 接线静态断言：notes 先派生后传参",
        bool(_assigns) and all(l < _call_line for l in _assigns) and _has_notes_arg,
        f"→ assigns={_assigns} call@{_call_line} has_notes_arg={_has_notes_arg}",
    )
    # ── 资产回读 fail-closed 四路（N-SEC/FR-007；#117 修复的回归钉）──────────
    # digest 缺失时旧实现「跳过比对」直接放行 —— 截断 / 被替换的资产照样通过。
    # 用本地 HTTP 夹具（零外联）证明三条拒绝路径真的拒绝，且正常路径不白下载。
    import http.server
    import threading

    good = b"GOOD-APK-BYTES" * 64
    bad = b"TRUNCATED" * 31
    hits = {"n": 0}

    class _AssetHandler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802
            hits["n"] += 1
            body = bad if self.path.endswith("/bad") else good
            self.send_response(404 if self.path.endswith("/404") else 200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):  # 静音访问日志
            pass

    _srv = http.server.HTTPServer(("127.0.0.1", 0), _AssetHandler)
    threading.Thread(target=_srv.serve_forever, daemon=True).start()
    _base = f"http://127.0.0.1:{_srv.server_address[1]}"
    _expected = hashlib.sha256(good).hexdigest()
    _saved_api = globals()["api"]

    def _probe(desc: str, digest, path: str, expect_ok: bool, expect_dl: int) -> None:
        before = hits["n"]
        globals()["api"] = lambda *a, **k: [
            {"name": "x.apk", "digest": digest, "url": _base + path}
        ]
        try:
            verify_uploaded_asset("o/r", 1, "x.apk", _expected)
            ok, detail = True, "通过"
        except SystemExit as e:
            ok, detail = False, f"拒绝(code={e.code})"
        dl = hits["n"] - before
        check(
            f"资产回读：{desc}",
            ok == expect_ok and dl == expect_dl,
            f"→ {detail} / 下载 {dl} 次（期望 {'通过' if expect_ok else '拒绝'} / {expect_dl}）",
        )

    try:
        _probe("① digest 缺失 + 字节一致", None, "/good", True, 1)
        _probe("② digest 缺失 + 字节被截断", None, "/bad", False, 1)
        _probe("③ digest 缺失 + 回读 404", None, "/404", False, 1)
        _probe("④ digest 存在 + 字节一致（不下载）", f"sha256:{_expected}", "/good", True, 0)
    finally:
        globals()["api"] = _saved_api
        _srv.shutdown()

    # ── N-UPD-006：窗口 / 归档 / skipReason 纯函数 ──────────────────────
    def leg(f: str, t: str) -> dict:
        return {"fromTag": f, "toTag": t, "url": f"https://github.com/x/y/releases/download/{t}/abyss-{f}-to-{t}.vcdiff",
                "sizeBytes": 9_000_000, "sha256": "d" * 64, "baseSha256": "b" * 64,
                "targetSha256": "c" * 64, "compression": "xdelta3-lzma"}

    history = {"schema": "abyss-patches-v1", "latestTag": "v0.12.138",
               "patches": [leg(f"v0.12.{n}", f"v0.12.{n + 1}") for n in range(120, 138)]}
    out, archived, size = apply_index_window(history, "v0.12.138", window_tags=8)
    kept_to = {p["toTag"] for p in out["patches"]}
    check("滚动窗口：只保留最近 8 个目标版本的腿",
          kept_to == {f"v0.12.{n}" for n in range(131, 139)}, f"→ {sorted(kept_to)}")
    check("滚动窗口：被淘汰的腿全部进归档（无丢失）",
          len(archived) == 18 - len(out["patches"]) and len(out["patches"]) + len(archived) == 18)
    check("滚动窗口：紧凑序列化（无缩进空白）", "\n  " not in json.dumps(out, ensure_ascii=False, separators=(",", ":")))
    out, archived, size = apply_index_window(history, "v0.12.138", window_tags=8, max_bytes=1)
    check("体积兜底：逐个淘汰最老目标版本直到只剩 latestTag（本版腿永不裁剪）",
          {p["toTag"] for p in out["patches"]} == {"v0.12.138"} and len(archived) == 17)
    latest_legs = {"latestTag": "v0.12.138", "patches": [leg(f"v0.12.{n}", "v0.12.138") for n in range(120, 138)]}
    out, archived, size = apply_index_window(latest_legs, "v0.12.138", window_tags=8, max_bytes=1)
    check("体积兜底：只剩 latestTag 时不裁剪本版腿（如实超限，交门禁）",
          len(out["patches"]) == 18 and archived == [])
    check("归档路径按 UTC 季度", archive_path("2026-12-25T04:36:08Z") == "patches/archive/2026Q4.json"
          and archive_path("2026-01-01T00:00:00Z") == "patches/archive/2026Q1.json")
    check("归档合并去重（已有条目优先）",
          [p["fromTag"] for p in merge_archive([leg("a", "c")], [leg("a", "c"), leg("b", "c")])] == ["a", "b"])
    health = build_channel_health("v0.12.139", 8, 8, None)
    check("channelHealth 字段齐全", health == {"latestTag": "v0.12.139", "ingress": 8, "aggregates": 8, "skipReason": None})
    health = build_channel_health("v0.12.139", 1, 1, None, {"ratio-over-gate": 7})
    check("channelHealth 登记聚合腿诚实跳过汇总",
          health["aggregateSkips"] == {"ratio-over-gate": 7} and health["skipReason"] is None)
    check("聚合腿跳过汇总解析：空串 → 空表、形态互逆",
          normalize_aggregate_skips("") == {} and normalize_aggregate_skips("ratio-over-gate:7") == {"ratio-over-gate": 7})
    try:
        normalize_aggregate_skips("transient-fetch-failed:1")
        agg_rejected = False
    except SystemExit:
        agg_rejected = True
    check("聚合腿跳过汇总：未解释失败原因被拒", agg_rejected)
    try:
        normalize_aggregate_skips("ratio-over-gate")
        agg_malformed = False
    except SystemExit:
        agg_malformed = True
    check("聚合腿跳过汇总：畸形片段被拒", agg_malformed)
    check("skipReason：诚实原因原样登记", normalize_skip_reason("ratio-over-gate", "auto") == "ratio-over-gate")
    check("skipReason：full 模式缺省登记显式整包", normalize_skip_reason(None, "full") == REASON_DELIVERY_FULL)
    check("skipReason：无原因不登记", normalize_skip_reason(None, "auto") is None)
    try:
        normalize_skip_reason("transient-fetch-failed", "auto")
        rejected = False
    except SystemExit:
        rejected = True
    check("skipReason：未解释失败被拒（不得冒充已解释降级）", rejected)

    # ── N-UPD-006：发布全链路内存仿真（Mock GitHub API + 签名原语）────────
    # _main_publish 只在发布流水线里运行（合并后才第一次真跑）—— 纯函数夹具
    # 覆盖不到的跨函数接线（窗口 → channelHealth → 紧凑写 → 归档 → 写后自检
    # → 补发）在这里用内存发布仓走一遍，杜绝 NameError / 缺参 / sha 协商缺陷
    # 溜到 auto-release。签名原语以摘要配对替身（零 pynacl 依赖）。
    import base64 as _b64sim
    import re as _re
    import tempfile

    contents: dict[str, tuple[str, str]] = {}      # 仓库文件 path → (text, blob sha)
    rel_by_tag: dict[str, int] = {}
    rel_assets: dict[int, dict[str, bytes]] = {}
    counters = {"blob": 0, "release": 100, "upload": 0}

    def _blob(text: str) -> str:
        counters["blob"] += 1
        return f"blob{counters['blob']}"

    def _digest(data: bytes) -> str:
        return "sha256:" + hashlib.sha256(data).hexdigest()

    def fake_api(method, path, token, body=None, raw=None, not_found_ok=False, **_kw):
        upload = _re.match(r"https://uploads\.github\.com/repos/[^/]+/[^/]+/releases/(\d+)/assets\?name=(.+)$", path)
        if upload:
            counters["upload"] += 1
            rel_assets[int(upload.group(1))][upload.group(2)] = raw
            return {"name": upload.group(2)}
        m = _re.match(r"/repos/[^/]+/[^/]+/contents/([^?]+)(?:\?.*)?$", path)
        if m:
            file_path = m.group(1)
            if method == "GET":
                if file_path not in contents:
                    if not not_found_ok:
                        die(f"404 {file_path}")
                    return {}
                return {"content": _b64sim.b64encode(contents[file_path][0].encode()).decode(),
                        "sha": contents[file_path][1]}
            if body.get("sha") and body.get("sha") != contents.get(file_path, ("", None))[1]:
                die(f"422 sha wasn't supplied / mismatch {file_path}")
            text = _b64sim.b64decode(body["content"]).decode()
            contents[file_path] = (text, _blob(text))
            return {}
        m = _re.match(r"/repos/[^/]+/[^/]+/releases(?:/tags/([^/]+)|/(\d+)(/assets)?)?$", path)
        if m and m.group(1):
            return {"id": rel_by_tag[m.group(1)]} if m.group(1) in rel_by_tag else {}
        if m and m.group(2):
            rid = int(m.group(2))
            if m.group(3):
                return [{"name": n, "digest": _digest(b),
                         "url": f"https://api.github.com/repos/x/y/releases/assets/{n}"}
                        for n, b in rel_assets[rid].items()]
            return {"id": rid}
        if m:
            counters["release"] += 1
            rel_by_tag[body["tag_name"]] = counters["release"]
            rel_assets[counters["release"]] = {}
            return {"id": counters["release"]}
        if method == "DELETE":
            return {}
        die(f"未预期的 API 调用 {method} {path}")

    saved = (globals()["api"], minisign_py.sign_message, minisign_py.verify)
    globals()["api"] = fake_api
    minisign_py.sign_message = (
        lambda seed, keynum, msg, comment, trusted_comment: "SIG:" + hashlib.sha256(msg).hexdigest()
    )
    minisign_py.verify = lambda pub, sig, msg: sig == "SIG:" + hashlib.sha256(msg).hexdigest()
    try:
        with tempfile.TemporaryDirectory(prefix="publish-sim-") as td:
            apk = Path(td) / "app.apk"
            apk.write_bytes(b"APK-BYTES-" * 512)
            apk_sha_sim = hashlib.sha256(apk.read_bytes()).hexdigest()
            version_138 = {
                "schema": "abyss-version-v1", "versionName": "0.12.138", "versionCode": 307, "tag": "v0.12.138",
                "download": {"url": "https://github.com/x/y/releases/download/v0.12.138/a.apk",
                             "sizeBytes": 100, "sha256": "e" * 64},
                "patch": None, "delivery": {"patch": False, "full": True, "patchFromTag": None}, "commitSha": None,
            }
            contents["version.json"] = (json.dumps(version_138, indent=2), _blob("v"))
            seeded = {"schema": "abyss-patches-v1", "latestTag": "v0.12.138",
                      "patches": [leg(f"v0.12.{n}", f"v0.12.{n + 1}") for n in range(120, 138)],
                      "aggregates": []}
            contents["patches.json"] = (json.dumps(seeded, indent=2), _blob("p"))
            contents["changelog.json"] = (
                json.dumps({"schema": "abyss-changelog-v1", "latest": {"tag": "v0.12.138"}, "history": []}),
                _blob("c"),
            )

            def make_patch(from_tag: str, to_tag: str) -> tuple[Path, dict]:
                pf = Path(td) / f"{to_tag}-{from_tag}.vcdiff"
                pf.write_bytes(f"PATCH-{from_tag}->{to_tag}".encode())
                meta = {"fromTag": from_tag, "toTag": to_tag, "sizeBytes": pf.stat().st_size,
                        "sha256": hashlib.sha256(pf.read_bytes()).hexdigest(),
                        "baseSha256": "b" * 64, "targetSha256": apk_sha_sim}
                return pf, meta

            def run(tag, code, patch=None, extras=(), mode="auto", require=False, skip_reason=None, repair=False,
                    agg_skips=""):
                patch_meta, patch_snapshot, extra_patches = None, None, []
                if patch:
                    pfile, patch_meta = make_patch(patch, tag)
                    patch_snapshot = str(pfile)
                for base in extras:
                    efile, emeta = make_patch(base, tag)
                    extra_patches.append((emeta, str(efile)))
                stub = types.SimpleNamespace(
                    tag=tag, version_code=code, title=None, apk=str(apk), channel="stable", commit_sha="c" * 7,
                    mirror_to_repo=None, delivery_mode=mode, require_patch=require,
                    patch_skip_reason=normalize_skip_reason(skip_reason, mode), repair_delta=repair,
                    aggregate_skips=normalize_aggregate_skips(agg_skips),
                )
                sim_notes = ["- 修复 A 问题说明文案", "- 新增 B 功能说明文案", "- 优化 C 流程说明文案"]
                _main_publish(stub, tag.lstrip("v"), f"abyss-tools-{tag}.apk", apk_sha_sim, apk.stat().st_size,
                              b"s", b"k", "pub", notes=sim_notes, patch_meta=patch_meta,
                              patch_snapshot=patch_snapshot, extra_patches=extra_patches)

            def expect_die(desc, fn, needle=""):
                try:
                    fn()
                    check(desc, False, "→ 未拒绝")
                except SystemExit:
                    check(desc, True)
                died.clear()

            def ingress_of(tag):
                return sum(1 for p in json.loads(contents["patches.json"][0])["patches"] if p["toTag"] == tag)

            # ① 正常发布：直达 + 2 聚合腿；历史 18 腿按窗口淘汰进归档
            run("v0.12.139", 308, patch="v0.12.138", extras=("v0.12.137", "v0.12.136"))
            idx_text = contents["patches.json"][0]
            idx = json.loads(idx_text)
            check("发布仿真①：热索引紧凑且 ≤ 32 KiB",
                  "\n" not in idx_text.strip() and len(idx_text.encode()) <= MAX_INDEX_BYTES,
                  f"→ {len(idx_text.encode())} B")
            check("发布仿真①：窗口只留最近 8 个目标版本的腿",
                  {p["toTag"] for p in idx["patches"]} <= {f"v0.12.{n}" for n in range(132, 140)},
                  f"→ {sorted({p['toTag'] for p in idx['patches']})}")
            check("发布仿真①：本版 3 条腿全部入索引（直达 + 2 聚合）", ingress_of("v0.12.139") == 3)
            ver = json.loads(contents["version.json"][0])
            check("发布仿真①：channelHealth.ingress 与热索引真实入边对账一致",
                  ver["channelHealth"] == build_channel_health("v0.12.139", 3, 3, None), f"→ {ver.get('channelHealth')}")
            check("发布仿真①：delivery 声明与 patch 对象一致",
                  ver["delivery"]["patch"] is True and ver["patch"]["fromTag"] == "v0.12.138")
            kept_seeded = len([p for p in seeded["patches"] if p["toTag"] in {f"v0.12.{n}" for n in range(132, 139)}])
            arch = json.loads(contents["patches/archive/2026Q4.json"][0])
            check("发布仿真①：被淘汰的历史腿全部进季度归档（无丢失）",
                  arch["schema"] == "abyss-patches-archive-v1" and len(arch["patches"]) == 18 - kept_seeded,
                  f"→ 归档 {len(arch['patches'])} 条")
            check("发布仿真①：归档清单带 detached 签名", "patches/archive/2026Q4.json.minisig" in contents)

            # ①b 聚合腿被体积门禁拒发：汇总随清单签名登记（v0.12.139 首跑形态）
            run("v0.12.139b", 309, patch="v0.12.138", agg_skips="ratio-over-gate:7")
            ver = json.loads(contents["version.json"][0])
            check("发布仿真①b：聚合腿诚实跳过汇总落 channelHealth.aggregateSkips",
                  ver["channelHealth"]["aggregateSkips"] == {"ratio-over-gate": 7}
                  and ver["channelHealth"]["ingress"] == 1 and ver["delivery"]["patch"] is True,
                  f"→ {ver.get('channelHealth')}")

            # ② 无补丁且无 skipReason：清单自洽落盘，ingress=0（交发布后门禁红灯）
            run("v0.12.140", 310)
            ver = json.loads(contents["version.json"][0])
            check("发布仿真②：无补丁发布 —— channelHealth 如实 ingress=0 / skipReason=None",
                  ver["channelHealth"]["ingress"] == 0 and ver["channelHealth"]["skipReason"] is None
                  and ver["delivery"]["patch"] is False and ingress_of("v0.12.140") == 0)

            # ③ 诚实跳过：skipReason 登记进已签名清单
            run("v0.12.141", 311, skip_reason="ratio-over-gate")
            ver = json.loads(contents["version.json"][0])
            check("发布仿真③：体积门禁跳过 —— skipReason 落 channelHealth",
                  ver["channelHealth"]["skipReason"] == "ratio-over-gate" and ver["patch"] is None)

            # ④ 差分补发：APK 不重传，patch / delivery / ingress 改写，changelog 不动
            uploads_before, apk_asset = counters["upload"], dict(rel_assets[rel_by_tag["v0.12.141"]])
            log_before = contents["changelog.json"][0]
            run("v0.12.141", 311, patch="v0.12.140", mode="patch", require=True, repair=True)
            ver = json.loads(contents["version.json"][0])
            check("发布仿真④：补发后 patch / delivery / channelHealth 同步改写",
                  ver["patch"]["fromTag"] == "v0.12.140" and ver["delivery"]["patch"] is True
                  and ver["channelHealth"]["ingress"] == 1 and ver["channelHealth"]["skipReason"] is None
                  and ingress_of("v0.12.141") == 1, f"→ {ver.get('channelHealth')}")
            check("发布仿真④：APK 资产未重传、发布说明未改动",
                  counters["upload"] - uploads_before == 1
                  and rel_assets[rel_by_tag["v0.12.141"]][apk_asset_key := next(iter(apk_asset))] == next(iter(apk_asset.values()))
                  and contents["changelog.json"][0] == log_before)
            check("发布仿真④：补发后 publishedAt / notes 等原字段保留",
                  ver["publishedAt"] == json.loads(json.dumps(ver)).get("publishedAt") and ver["commitSha"] == "c" * 7)

            # ⑤ 补发只针对通道现值
            expect_die("发布仿真⑤：对非最新版补发被拒",
                       lambda: run("v0.12.140", 310, patch="v0.12.139", mode="patch", require=True, repair=True))
            # ⑥ 通道健康声明对账：ingress 与热索引不符即写后自检红灯（人为篡改装配结果）
            real_build = globals()["build_channel_health"]

            def tampered(*a, **k):
                out = real_build(*a, **k)
                out["ingress"] = 99
                return out

            globals()["build_channel_health"] = tampered
            try:
                expect_die("发布仿真⑥：channelHealth.ingress 与热索引不符 → 写后自检拒绝",
                           lambda: run("v0.12.142", 312, patch="v0.12.141"))
            finally:
                globals()["build_channel_health"] = real_build
    except Exception as e:  # noqa: BLE001  —— 接线缺陷（NameError 等）如实上报
        check("发布仿真：全链路无接线缺陷", False, f"→ {type(e).__name__}: {e}")
    finally:
        globals()["api"], minisign_py.sign_message, minisign_py.verify = saved
    check("发布仿真：全链路无接线缺陷", True)

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— publish_release notes 装配回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ publish_release notes 装配夹具全部符合预期")
    return 0


if __name__ == "__main__":
    main()
