#!/usr/bin/env python3
"""N-UPD-006 · 通道可达性门禁 + 通道体检（local_gate [29/30]）。

动机（R1 / R2，2026-12-25 v0.12.138 事故）：发布侧差分失败被
`continue-on-error` 静默吸收，`validate_patch_channel.py` 只校验夹具的
字段 / 环 / 窗口，**没有任何一处在发布后检查「最新版到底有没有差分入
边」**。结果：latest 入边为 0 时既无红灯也无告警，全部用户被判
FULL_APK 下载整包。本脚本在每次发布之后对**发布仓真实通道**做可达性
裁决，是差分链的发布后门禁；同一份逻辑输出通道体检报告。

判据（任一「结构性失败」即 BROKEN）：
  S1 version.json.tag == patches.json.latestTag（DC-002 FR-001）；
  S2 每条腿 fromTag / toTag 非空、sha256 / baseSha256 / targetSha256 为
     64 位 hex、(fromTag, toTag) 无重复、有向图无环；
  S3 交付声明与实际一致：delivery.patch ⇔ version.patch 为对象、
     patchFromTag 与 patch.fromTag 一致（声明失真即红，N-UPD-005）；
  S4 热索引体积 ≤ 32 KiB（R3：索引膨胀直接拖慢每次检查更新）；
  S5 资产回读：toTag == latestTag 的每条腿，Release 资产 digest 必须等于
     清单 sha256（资产 404 / 摘要不符即红；远端模式且 API 提供 digest 时）。

裁决：
  HEALTHY   入边 ≥ 1 且窗口内基座全部可达；
  DEGRADED  结构合法、入边 ≥ 1，但窗口内存在不可达基座 —— 琥珀色：作业
            不红，报告 + Summary 告警。不可达基座按 channelHealth 对账：
            直达腿 skipReason 解释 1 个、aggregateSkips 逐条解释其余；
            对不上的部分计入 unexplainedUnreachable（未解释失败 → 触发补发）；
  BROKEN    结构性失败，或 latest 无入边且**没有**诚实 skipReason
            （网络 / 编码失败被静默降级 —— 这正是本门禁要消灭的形态）。

> 为什么「无入边」不一律红灯：FR-004 的体积门禁诚实跳过与 FR-002 的
> 「latest 入边 ≥ 1」在构造上互斥（差分 > 50% 整包时按纪律就该整包交付）。
> 把已解释的降级也判红，等于每次大版本发布都制造一次假故障，红灯会
> 很快被忽视。红灯只留给「没人能解释为什么没有补丁」。

用法：
  python3 tools/channel_reachability_gate.py --release-dir <发布仓快照>
  python3 tools/channel_reachability_gate.py --remote [--token T] [--repo R]
  python3 tools/channel_reachability_gate.py --self-test
退出码：0 = HEALTHY；2 = DEGRADED；1 = BROKEN；5 = 门禁自身无法运行
（清单读取失败等瞬时错误，调用方重试而不是判通道故障）。
只用 Python stdlib。
"""
from __future__ import annotations

import argparse
import json
import os
import re
import statistics
import sys
import urllib.error
import urllib.request
from collections import deque
from pathlib import Path

API = "https://api.github.com"
DEFAULT_REPO = os.environ.get("ABYSS_RELEASE_REPO", "abyss-tool/Abyss-Tools-Release")
HEX64 = re.compile(r"^[0-9a-fA-F]{64}$")
TAG_RE = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)$")
DEFAULT_WINDOW = 8
MAX_INDEX_BYTES = 32 * 1024
MAX_CHAIN_NODES = 64
REPORT_NAME = "channel-health.json"

VERDICT_HEALTHY = "HEALTHY"
VERDICT_DEGRADED = "DEGRADED"
VERDICT_BROKEN = "BROKEN"
EXIT_CODES = {VERDICT_HEALTHY: 0, VERDICT_DEGRADED: 2, VERDICT_BROKEN: 1}
EXIT_GATE_ERROR = 5


def parse_tag(tag: str) -> tuple[int, int, int] | None:
    m = TAG_RE.match(tag or "")
    return tuple(int(p) for p in m.groups()) if m else None  # type: ignore[return-value]


def _sort_key(tag: str) -> tuple:
    ver = parse_tag(tag)
    return (0, ver) if ver is not None else (1, (0, 0, 0))


def bfs(edges: dict[str, list[tuple[str, int]]], start: str, goal: str) -> tuple[int, int] | None:
    """start → goal 最短跳数与链合计字节（与客户端 UpdateChecker.resolvePatchChain
    同为 BFS 最短路；访问集上限 64）。不可达 → None。"""
    queue: deque[tuple[str, int, int]] = deque([(start, 0, 0)])
    seen = {start}
    while queue:
        node, hops, total = queue.popleft()
        if node == goal:
            return hops, total
        for to, size in sorted(edges.get(node, []), key=lambda e: _sort_key(e[0]), reverse=True):
            if to in seen:
                continue
            seen.add(to)
            if len(seen) > MAX_CHAIN_NODES:
                return None
            queue.append((to, hops + 1, total + size))
    return None


def has_cycle(edges: dict[str, list[tuple[str, int]]]) -> bool:
    graph = {node: [to for to, _ in outs] for node, outs in edges.items()}
    state: dict[str, int] = {}

    def visit(node: str) -> bool:
        state[node] = 1
        for nxt in graph.get(node, []):
            if state.get(nxt) == 1:
                return True
            if nxt not in state and visit(nxt):
                return True
        state[node] = 2
        return False

    return any(state.get(node) is None and visit(node) for node in list(graph))


def analyze(
    version: dict,
    patches: dict,
    window: int = DEFAULT_WINDOW,
    index_bytes: int | None = None,
    asset_digests: dict[str, str] | None = None,
    known_tags: list[str] | None = None,
) -> dict:
    """对一份通道快照执行全部判据，返回报告（含 verdict / failures / warnings）。

    [known_tags]：发布历史上真实存在过的版本 tag（Release 列表 / changelog）。
    窗口基座以它为准 —— 某个版本的全部差分腿都被拒发时，它会从索引里彻底
    消失，只看索引会「看不见」这个断链基座（门禁自身的盲区）。缺省退化为
    仅索引内 tag（本地无发布历史可用时）。
    """
    failures: list[str] = []
    warnings: list[str] = []
    tag = version.get("tag")
    latest = patches.get("latestTag")
    channel_health = version.get("channelHealth") if isinstance(version.get("channelHealth"), dict) else {}
    skip_reason = channel_health.get("skipReason")
    aggregate_skips_raw = channel_health.get("aggregateSkips")
    aggregate_skips = {
        str(k): int(v) for k, v in (aggregate_skips_raw or {}).items()
        if isinstance(v, int) and not isinstance(v, bool) and v > 0
    } if isinstance(aggregate_skips_raw, dict) else {}
    # 可解释的不可达基座数：直达腿诚实跳过 1 个 + 聚合腿诚实跳过逐条
    explained_budget = (1 if isinstance(skip_reason, str) and skip_reason.strip() else 0) + sum(aggregate_skips.values())
    delivery = version.get("delivery") if isinstance(version.get("delivery"), dict) else {}
    patch_obj = version.get("patch")

    # ── S1 tag 一致 ────────────────────────────────────────────────
    if not tag or not latest:
        failures.append("version.json.tag 或 patches.json.latestTag 缺失")
    elif tag != latest:
        failures.append(f"version.json.tag({tag}) ≠ patches.json.latestTag({latest})（DC-002 FR-001）")

    # ── S2 结构：字段 / 摘要 / 重复 / 环 ───────────────────────────
    legs = [p for p in patches.get("patches") or [] if isinstance(p, dict)]
    seen: set[tuple] = set()
    edges: dict[str, list[tuple[str, int]]] = {}
    for i, leg in enumerate(legs):
        f, t = leg.get("fromTag"), leg.get("toTag")
        if not f or not t:
            failures.append(f"patches[{i}] fromTag/toTag 必填（禁止无资产可用的补丁条目）")
            continue
        if (f, t) in seen:
            failures.append(f"patches[{i}] 重复补丁段 ({f}, {t})")
            continue
        seen.add((f, t))
        for field in ("sha256", "baseSha256", "targetSha256"):
            value = leg.get(field)
            if value is not None and not (isinstance(value, str) and HEX64.match(value)):
                failures.append(f"patches[{i}].{field} 须为 64 位 hex（实测 {value!r}）")
        size = leg.get("sizeBytes")
        edges.setdefault(f, []).append((t, size if isinstance(size, int) and size > 0 else 0))
    if has_cycle(edges):
        failures.append("fromTag → toTag 有向图存在环（客户端 BFS 会误判不可达）")

    # ── S3 交付声明 ↔ 实际资产对象 ─────────────────────────────────
    if delivery:
        declared = delivery.get("patch")
        if declared is not None and declared != isinstance(patch_obj, dict):
            failures.append(
                f"delivery.patch={declared} 与 patch 资产({'存在' if isinstance(patch_obj, dict) else '缺失'})不一致"
                " —— 交付声明失真（N-UPD-005）"
            )
        from_tag = delivery.get("patchFromTag")
        if isinstance(patch_obj, dict) and from_tag is not None and from_tag != patch_obj.get("fromTag"):
            failures.append(
                f"delivery.patchFromTag({from_tag}) ≠ patch.fromTag({patch_obj.get('fromTag')})"
            )
        if isinstance(patch_obj, dict):
            if patch_obj.get("toTag") != tag:
                failures.append(f"version.json.patch.toTag({patch_obj.get('toTag')}) ≠ 本版 tag({tag})")
            for field in ("sha256", "baseSha256", "targetSha256"):
                value = patch_obj.get(field)
                if not (isinstance(value, str) and HEX64.match(value)):
                    failures.append(f"version.json.patch.{field} 缺失或非 64 位 hex（合成前置条件）")
            target = (version.get("download") or {}).get("sha256")
            if target and patch_obj.get("targetSha256") and target != patch_obj["targetSha256"]:
                failures.append("version.json.patch.targetSha256 ≠ download.sha256")

    # ── S4 热索引体积 ──────────────────────────────────────────────
    if index_bytes is not None and index_bytes > MAX_INDEX_BYTES:
        failures.append(
            f"patches.json 体积 {index_bytes} B 超过 {MAX_INDEX_BYTES} B 上限"
            "（每次检查更新全量拉取，R3 索引膨胀）"
        )

    # ── 入边 / 窗口可达性 ─────────────────────────────────────────
    ingress = sum(1 for leg in legs if leg.get("toTag") == latest)
    tags = {leg.get("fromTag") for leg in legs if leg.get("fromTag")}
    tags |= {leg.get("toTag") for leg in legs if leg.get("toTag")}
    if latest:
        tags.add(latest)
    for known in known_tags or []:
        if parse_tag(known) is not None:
            tags.add(known)
    ordered = sorted(tags, key=_sort_key)
    bases = [t for t in ordered if t != latest][-window:]
    reachability: dict[str, dict] = {}
    for base in bases:
        found = bfs(edges, base, latest) if latest else None
        reachability[base] = {
            "hops": found[0] if found else None,
            "chainBytes": found[1] if found else 0,
        }
    reachable = sum(1 for item in reachability.values() if item["hops"] is not None)
    unreachable = [b for b, item in reachability.items() if item["hops"] is None]
    full_size = (version.get("download") or {}).get("sizeBytes") or 0

    # ── S5 资产回读（latest 入边的腿必须真实存在且摘要一致）────────
    assets_verified = False
    if asset_digests is not None:
        assets_verified = True
        for i, leg in enumerate(legs):
            if leg.get("toTag") != latest:
                continue
            name = str(leg.get("url", "")).split("?")[0].rstrip("/").rsplit("/", 1)[-1]
            digest = asset_digests.get(name)
            if digest is None:
                failures.append(f"latest 入边资产不存在或无 digest：{name}（patches[{i}] {leg.get('fromTag')} → {latest}）")
            elif leg.get("sha256") and digest.lower() != leg["sha256"].lower():
                failures.append(
                    f"latest 入边资产摘要与清单不符：{name}（资产 {digest[:12]}… ≠ 清单 {str(leg['sha256'])[:12]}…）"
                )

    # ── 裁决 ───────────────────────────────────────────────────────
    verdict = VERDICT_HEALTHY
    if ingress == 0:
        if isinstance(skip_reason, str) and skip_reason.strip():
            verdict = VERDICT_DEGRADED
            unexplained_unreachable = max(0, len(unreachable) - explained_budget)
            warnings.append(
                f"latestTag {latest} 无差分入边 —— 已解释降级（skipReason={skip_reason}），本版整包交付"
            )
        else:
            unexplained_unreachable = len(unreachable)
            failures.append(
                f"latestTag {latest} 差分入边为 0 且无 channelHealth.skipReason"
                " —— 通道不可达且未解释（全部用户被迫下载整包）"
            )
    elif unreachable:
        verdict = VERDICT_DEGRADED
        unexplained_unreachable = max(0, len(unreachable) - explained_budget)
        explained_text = "; ".join(
            [f"直达腿 skipReason={skip_reason}"] * bool(skip_reason)
            + [f"聚合腿 {reason} ×{count}" for reason, count in sorted(aggregate_skips.items())]
        ) or "无已登记原因"
        warnings.append(
            f"窗口内 {len(unreachable)}/{len(bases)} 个基座不可达：{', '.join(unreachable)} —— "
            + (f"已解释（{explained_text}）" if unexplained_unreachable == 0
               else f"未解释 {unexplained_unreachable} 个（已登记：{explained_text}；聚合腿生成失败？）")
        )
    else:
        unexplained_unreachable = 0
    if failures:
        verdict = VERDICT_BROKEN

    ratios = [
        leg["sizeBytes"] / full_size
        for leg in legs
        if full_size and isinstance(leg.get("sizeBytes"), int) and leg["sizeBytes"] > 0
    ]
    return {
        "schema": "abyss-channel-health-v1",
        "verdict": verdict,
        "latestTag": latest,
        "versionCode": version.get("versionCode"),
        "publishedAt": version.get("publishedAt"),
        "fullSizeBytes": full_size,
        "delivery": delivery or None,
        "skipReason": skip_reason if isinstance(skip_reason, str) and skip_reason.strip() else None,
        "legs": len(legs),
        "aggregates": len(patches.get("aggregates") or []),
        "ingressToLatest": ingress,
        "window": window,
        "windowReachability": reachability,
        "reachableBases": reachable,
        "unreachableBases": unreachable,
        "aggregateSkips": aggregate_skips or None,
        "unexplainedUnreachable": unexplained_unreachable,
        "tagCount": len(tags),
        "indexBytes": index_bytes,
        "indexLimitBytes": MAX_INDEX_BYTES,
        "patchRatio": {
            "min": round(min(ratios), 3),
            "median": round(statistics.median(ratios), 3),
            "max": round(max(ratios), 3),
        } if ratios else None,
        "assetsVerified": assets_verified,
        "failures": failures,
        "warnings": warnings,
    }


def render(report: dict) -> str:
    """人话报告（发布日志 / Issue 正文 / Summary）。"""
    lines = [
        f"通道体检 · {report['latestTag']} (code {report['versionCode']}, {report['publishedAt']})",
        f"判定：{report['verdict']}",
        f"整包 {report['fullSizeBytes']} B ｜ delivery={report['delivery'] or '未声明'} ｜ skipReason={report['skipReason'] or '无'}",
        f"差分腿 {report['legs']} 条（aggregates {report['aggregates']}）｜ latest 入边 {report['ingressToLatest']} 条 ｜ tag 数 {report['tagCount']}",
        f"热索引 {report['indexBytes'] if report['indexBytes'] is not None else '未知'} B / 上限 {report['indexLimitBytes']} B",
        f"差分体积比 min/中位/max = {report['patchRatio'] or '无'}",
        f"窗口 {report['window']} 基座可达 {report['reachableBases']}/{len(report['windowReachability'])}"
        + (f" ｜ 不可达：{', '.join(report['unreachableBases'])}" if report["unreachableBases"] else ""),
        f"资产回读：{'已校验' if report['assetsVerified'] else '未执行（本地模式或 API 无 digest）'}",
        f"聚合腿诚实跳过：{report['aggregateSkips'] or '无'} ｜ 未解释不可达基座：{report['unexplainedUnreachable']}",
    ]
    lines += [f"✗ {f}" for f in report["failures"]]
    lines += [f"⚠ {w}" for w in report["warnings"]]
    return "\n".join(lines)


# ── 远端读取 / 报告回写 ────────────────────────────────────────────


def _api(path: str, token: str, accept: str = "application/vnd.github+json", raw: bool = False):
    req = urllib.request.Request(
        f"{API}{path}",
        headers={
            "Authorization": f"Bearer {token}" if token else "",
            "Accept": accept,
            "User-Agent": "abyss-channel-gate/1.0",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        body = resp.read()
        return body if raw else (json.loads(body.decode()) if body else {})


def load_remote(
    repo: str, token: str, verify_assets: bool, window: int = DEFAULT_WINDOW,
) -> tuple[dict, dict, int, dict[str, str] | None, list[str]]:
    raw = {
        name: _api(f"/repos/{repo}/contents/{name}?ref=main", token, "application/vnd.github.raw", raw=True)
        for name in ("version.json", "patches.json")
    }
    # 窗口基座以发布历史为准：Release 列表（非 draft）才是「真实存在过的版本」
    releases = _api(f"/repos/{repo}/releases?per_page={max(window + 1, 10)}", token)
    known_tags = [r["tag_name"] for r in releases if isinstance(r, dict) and not r.get("draft") and r.get("tag_name")]
    digests: dict[str, str] | None = None
    if verify_assets:
        latest = json.loads(raw["patches.json"].decode()).get("latestTag")
        if latest:
            release = _api(f"/repos/{repo}/releases/tags/{latest}", token)
            digests = {
                a["name"]: a["digest"].removeprefix("sha256:").lower()
                for a in release.get("assets", [])
                if a.get("name") and a.get("digest")
            }
    return (
        json.loads(raw["version.json"].decode()),
        json.loads(raw["patches.json"].decode()),
        len(raw["patches.json"]),
        digests,
        known_tags,
    )


def publish_report(report: dict, repo: str, token: str) -> None:
    """把体检报告写入发布仓 channel-health.json（诊断文件：不签名、客户端不读）。"""
    text = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    try:
        existing = _api(f"/repos/{repo}/contents/{REPORT_NAME}?ref=main", token)
    except urllib.error.HTTPError as e:
        if e.code != 404:
            raise
        existing = {}  # 首次写入（文件尚不存在，contents PUT 不带 sha）
    body = {
        "message": f"chore(channel): {REPORT_NAME} → {report['latestTag']} ({report['verdict']}) [skip ci]",
        "content": __import__("base64").b64encode(text.encode()).decode(),
        "branch": "main",
    }
    if existing.get("sha"):
        body["sha"] = existing["sha"]
    req = urllib.request.Request(
        f"{API}/repos/{repo}/contents/{REPORT_NAME}",
        data=json.dumps(body).encode(),
        method="PUT",
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "Content-Type": "application/json",
            "User-Agent": "abyss-channel-gate/1.0",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        resp.read()
    print(f"[channel-gate] ✓ 体检报告已写入发布仓 {REPORT_NAME}")


def self_test() -> int:
    """门禁自测（--self-test）：五种必须被拒的夹具 + 两种放行形态 + 资产回读。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    def leg(f: str, t: str, size: int = 100, sha: str = "d" * 64) -> dict:
        return {"fromTag": f, "toTag": t, "url": f"https://github.com/x/y/releases/download/{t}/abyss-{f}-to-{t}.vcdiff",
                "sizeBytes": size, "sha256": sha, "baseSha256": "b" * 64, "targetSha256": "c" * 64}

    latest = "v0.12.139"
    tags = [f"v0.12.{n}" for n in range(131, 139)]
    patches = {
        "schema": "abyss-patches-v1", "latestTag": latest,
        "patches": [leg(t, latest) for t in reversed(tags)],
        "aggregates": [leg(t, latest) for t in reversed(tags)],
    }
    direct = patches["patches"][0]
    version = {
        "schema": "abyss-version-v1", "versionName": "0.12.139", "versionCode": 308, "tag": latest,
        "download": {"url": "https://github.com/x/y/releases/download/v0.12.139/a.apk", "sizeBytes": 26_000_000,
                     "sha256": "c" * 64},
        "patch": dict(direct, toTag=latest),
        "delivery": {"patch": True, "full": True, "patchFromTag": direct["fromTag"]},
        "channelHealth": {"latestTag": latest, "ingress": 8, "skipReason": None},
    }

    report = analyze(version, patches, index_bytes=20_000)
    check("健康通道：HEALTHY、入边 8、窗口 8/8 可达",
          report["verdict"] == VERDICT_HEALTHY and report["ingressToLatest"] == 8
          and report["reachableBases"] == 8 and not report["failures"], f"→ {report['verdict']} {report['failures']}")

    # ① latest 无入边且无 skipReason → BROKEN
    import copy

    broken = copy.deepcopy(patches)
    broken["patches"] = [leg(f"v0.12.{n}", f"v0.12.{n + 1}") for n in range(131, 138)]
    broken["aggregates"] = []
    v = copy.deepcopy(version)
    v["patch"] = None
    v["delivery"] = {"patch": False, "full": True, "patchFromTag": None}
    v["channelHealth"] = {"latestTag": latest, "ingress": 0, "skipReason": None}
    report = analyze(v, broken)
    check("latest 无入边且无 skipReason → BROKEN", report["verdict"] == VERDICT_BROKEN, f"→ {report['verdict']}")

    # ② 同上但带诚实 skipReason → DEGRADED（v0.12.138 形态：体积门禁拒绝）
    v["channelHealth"]["skipReason"] = "ratio-over-gate"
    report = analyze(v, broken)
    check("latest 无入边 + 诚实 skipReason → DEGRADED（已解释降级）",
          report["verdict"] == VERDICT_DEGRADED and report["skipReason"] == "ratio-over-gate",
          f"→ {report['verdict']}")

    # ③ 资产 404 / 摘要不符 → BROKEN
    report = analyze(version, patches, asset_digests={})
    check("latest 入边资产全部缺失 → BROKEN", report["verdict"] == VERDICT_BROKEN
          and any("资产不存在" in f for f in report["failures"]), f"→ {report['failures'][:1]}")
    names = {str(p["url"]).rsplit("/", 1)[-1]: "e" * 64 for p in patches["patches"]}
    report = analyze(version, patches, asset_digests=names)
    check("资产摘要与清单不符 → BROKEN", report["verdict"] == VERDICT_BROKEN
          and any("摘要与清单不符" in f for f in report["failures"]), f"→ {report['failures'][:1]}")
    names_ok = {str(p["url"]).rsplit("/", 1)[-1]: p["sha256"] for p in patches["patches"]}
    report = analyze(version, patches, asset_digests=names_ok)
    check("资产回读一致 → HEALTHY 且 assetsVerified", report["verdict"] == VERDICT_HEALTHY
          and report["assetsVerified"] is True)

    # ④ 声明失真：delivery.patch=true 但无 patch 对象
    v = copy.deepcopy(version)
    v["patch"] = None
    report = analyze(v, patches)
    check("delivery.patch=true 但通道无 patch 对象 → BROKEN", report["verdict"] == VERDICT_BROKEN
          and any("交付声明失真" in f for f in report["failures"]))

    # ⑤ 重复条目 / 链有环
    dup = copy.deepcopy(patches)
    dup["patches"].append(dict(dup["patches"][0]))
    report = analyze(version, dup)
    check("重复补丁段 → BROKEN", any("重复补丁段" in f for f in report["failures"]))
    cyc = copy.deepcopy(patches)
    cyc["patches"].append(leg(latest, "v0.12.131"))
    report = analyze(version, cyc)
    check("链有环 → BROKEN", any("存在环" in f for f in report["failures"]))

    # ⑥ 索引超限 / tag 漂移 / 窗口部分不可达
    report = analyze(version, patches, index_bytes=MAX_INDEX_BYTES + 1)
    check("热索引超过 32 KiB → BROKEN", any("超过" in f for f in report["failures"]))
    drift = copy.deepcopy(patches)
    drift["latestTag"] = "v0.12.140"
    report = analyze(version, drift)
    check("latestTag 漂移 → BROKEN", any("latestTag" in f for f in report["failures"]))
    partial = copy.deepcopy(patches)
    partial["patches"] = [p for p in partial["patches"] if p["fromTag"] != "v0.12.138"]
    v = copy.deepcopy(version)
    v["patch"] = None
    v["delivery"] = {"patch": False, "full": True, "patchFromTag": None}
    # 基座来源 = 发布历史：断链基座即使从索引里消失也必须被看见
    report = analyze(v, partial, known_tags=tags + [latest])
    check("入边存在但窗口内 1 个基座不可达且未登记原因 → DEGRADED + 未解释 1 个",
          report["verdict"] == VERDICT_DEGRADED
          and report["unreachableBases"] == ["v0.12.138"] and report["unexplainedUnreachable"] == 1,
          f"→ {report['verdict']} {report['unreachableBases']} {report.get('unexplainedUnreachable')}")

    # v0.12.139 首跑形态：直达腿就绪、7 条聚合腿被体积门禁拒发并登记汇总
    v_agg = copy.deepcopy(version)
    v_agg["channelHealth"] = {"latestTag": latest, "ingress": 1, "skipReason": None,
                              "aggregateSkips": {"ratio-over-gate": 7}}
    report = analyze(v_agg, partial, known_tags=tags + [latest])
    check("聚合腿诚实跳过已登记 → DEGRADED 且未解释不可达为 0（不触发补发）",
          report["verdict"] == VERDICT_DEGRADED and report["unexplainedUnreachable"] == 0
          and any("已解释" in w and "ratio-over-gate ×7" in w for w in report["warnings"]),
          f"→ {report['verdict']} {report['unexplainedUnreachable']} {report['warnings']}")
    two_down = copy.deepcopy(partial)
    two_down["patches"] = [p for p in two_down["patches"] if p["fromTag"] not in ("v0.12.138", "v0.12.137")]
    v_short = copy.deepcopy(v_agg)
    v_short["channelHealth"] = {"latestTag": latest, "ingress": 1, "skipReason": None,
                                "aggregateSkips": {"ratio-over-gate": 1}}
    report = analyze(v_short, two_down, known_tags=tags + [latest])
    check("登记的聚合腿跳过数少于不可达基座 → 差额计为未解释（触发补发）",
          report["unexplainedUnreachable"] == 1 and report["verdict"] == VERDICT_DEGRADED
          and any("未解释 1 个" in w for w in report["warnings"]),
          f"→ {report['unexplainedUnreachable']} {report['warnings']}")
    report = analyze(v, partial)
    check("门禁自盲区守卫：不提供发布历史时该基座不可见（报告如实标注 tagCount 减少）",
          report["verdict"] == VERDICT_HEALTHY and "v0.12.138" not in report["windowReachability"])
    v_all = copy.deepcopy(v)
    report = analyze(v_all, {"latestTag": latest, "patches": []}, known_tags=tags + [latest])
    check("发布历史里最近 8 版全部断链且无 skipReason → BROKEN", report["verdict"] == VERDICT_BROKEN)

    # ⑦ 退出码映射：琥珀不红、红灯非零、门禁自身错误独立
    check("退出码：HEALTHY=0 / DEGRADED=2 / BROKEN=1 / 门禁错误=5",
          EXIT_CODES == {VERDICT_HEALTHY: 0, VERDICT_DEGRADED: 2, VERDICT_BROKEN: 1} and EXIT_GATE_ERROR == 5)

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— channel_reachability_gate 回归失败", file=sys.stderr)
        return 1
    print(f"[self-test] ✓ channel_reachability_gate 全部夹具符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv[1:]:
        return self_test()
    parser = argparse.ArgumentParser(description="N-UPD-006 通道可达性门禁 / 通道体检")
    parser.add_argument("--release-dir", default=None, help="发布仓本地快照目录（含 version.json / patches.json）")
    parser.add_argument("--remote", action="store_true", help="经 GitHub API 读取发布仓 main 分支")
    parser.add_argument("--repo", default=DEFAULT_REPO)
    parser.add_argument("--token", default=os.environ.get("RELEASE_TOKEN", ""))
    parser.add_argument("--window", type=int, default=DEFAULT_WINDOW)
    parser.add_argument("--json", action="store_true", help="只输出报告 JSON")
    parser.add_argument("--report-out", default=None, help="报告 JSON 落盘路径")
    parser.add_argument("--publish-report", action="store_true", help="把报告写入发布仓 channel-health.json（需 token）")
    parser.add_argument("--no-verify-assets", action="store_true", help="跳过资产回读（本地快照模式自动跳过）")
    parser.add_argument("--github-output", default=None, help="GITHUB_OUTPUT 路径（写出 verdict / ingress）")
    args = parser.parse_args()

    try:
        known_tags: list[str] = []
        if args.remote:
            version, patches, index_bytes, digests, known_tags = load_remote(
                args.repo, args.token, not args.no_verify_assets, args.window,
            )
        elif args.release_dir:
            base = Path(args.release_dir)
            vpath, ppath = base / "version.json", base / "patches.json"
            version = json.loads(vpath.read_text(encoding="utf-8"))
            patches = json.loads(ppath.read_text(encoding="utf-8"))
            index_bytes, digests = ppath.stat().st_size, None
            # 本地快照：changelog.json 的 latest + history 即发布历史（存在时）
            cpath = base / "changelog.json"
            if cpath.is_file():
                try:
                    log = json.loads(cpath.read_text(encoding="utf-8"))
                    known_tags = [e.get("tag") for e in [log.get("latest"), *(log.get("history") or [])] if isinstance(e, dict)]
                    known_tags = [t for t in known_tags if t]
                except ValueError:
                    known_tags = []
        else:
            parser.error("需要 --release-dir <目录> 或 --remote 之一")
    except (urllib.error.URLError, OSError, ValueError) as e:
        print(f"::error::通道读取失败 —— 门禁无法运行（不判定通道故障，请重试）：{e}", file=sys.stderr)
        return EXIT_GATE_ERROR

    report = analyze(version, patches, args.window, index_bytes, digests, known_tags)
    if args.report_out:
        out = Path(args.report_out)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if args.publish_report:
        if not args.token:
            print("::error::--publish-report 需要 token（RELEASE_TOKEN）", file=sys.stderr)
            return EXIT_GATE_ERROR
        try:
            publish_report(report, args.repo, args.token)
        except (urllib.error.URLError, OSError, ValueError) as e:
            # 报告回写是尽力而为：失败只告警，不改变门禁裁决
            print(f"::warning::体检报告回写发布仓失败（不改变裁决）：{e}", file=sys.stderr)
    if args.github_output:
        with open(args.github_output, "a", encoding="utf-8") as fh:
            fh.write(f"verdict={report['verdict']}\n")
            fh.write(f"ingress={report['ingressToLatest']}\n")
            fh.write(f"skip_reason={report['skipReason'] or ''}\n")
            fh.write(f"unexplained={report['unexplainedUnreachable']}\n")

    if args.json:
        print(json.dumps(report, ensure_ascii=False, indent=2))
    else:
        print(render(report))
    return EXIT_CODES[report["verdict"]]


if __name__ == "__main__":
    sys.exit(main())
