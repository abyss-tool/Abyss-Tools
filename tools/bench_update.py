#!/usr/bin/env python3
"""N-UPD-006 · 通道策略基线仿真（local_gate [30/30]）。

口径与边界（诚实声明）：
  本脚本仿真的是**通道侧策略**对「一次升级要下载多少字节」的影响 ——
  热索引体积、窗口内基座的可达性、链合计字节与整包的比较。它不是客户端
  吞吐实测：R_eff / T_check / verify_ms 等时延指标由 JVM 单测
  （FakeTransport，core:update）与真机回归（QA-003）给出，这里不编造。

  v0.12.20 下线的 bench_update.py 是旧实验链（分片 / 竞速）的吞吐仿真，
  基线对象已删除；本脚本与它无继承关系，只保留「发布前后同环境对比」
  的纪律：同一份通道快照，分别按「全量历史索引」与「滚动窗口索引」
  两种策略裁决每个基座的下载字节，输出对比表。

裁决模型（镜像 UpdateModeResolver / UpdateChecker 语义，纯函数）：
  单跳或聚合直达 > BFS 多跳 > 整包；链合计字节 ≥ 整包 → 整包（AUTO 成本
  守卫）；基座无出边（窗口外 / latest 无入边）→ 整包。

用法：
  python3 tools/bench_update.py --release-dir tools/fixtures/channel-healthy
  python3 tools/bench_update.py --release-dir <发布仓快照> [--window 16]
  python3 tools/bench_update.py --self-test
只用 Python stdlib。退出码：0 = 基线达标；1 = 达标判据未过或自测失败。
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT))
import channel_reachability_gate as gate  # noqa: E402  (BFS / 窗口基座同一实现)
import publish_release as publish  # noqa: E402  (滚动窗口同一实现)

DEFAULT_FIXTURE = ROOT / "fixtures" / "channel-healthy"
REASON_CHAIN_COSTLIER = "chain-costlier-than-full"
REASON_UNREACHABLE = "channel-unreachable"


def plan_bytes(index: dict, base: str, full_size: int) -> dict:
    """单个基座升级到 latestTag 的下载裁决（不含热索引本身的字节）。"""
    latest = index.get("latestTag")
    edges: dict[str, list[tuple[str, int]]] = {}
    for leg in index.get("patches") or []:
        if isinstance(leg, dict) and leg.get("toTag"):
            size = leg.get("sizeBytes") if isinstance(leg.get("sizeBytes"), int) else 0
            edges.setdefault(leg.get("fromTag"), []).append((leg["toTag"], max(0, size)))
    found = gate.bfs(edges, base, latest) if latest else None
    if found is None:
        return {"kind": "FULL_APK", "bytes": full_size, "hops": None, "reason": REASON_UNREACHABLE}
    hops, chain_bytes = found
    if full_size > 0 and chain_bytes >= full_size:
        return {"kind": "FULL_APK", "bytes": full_size, "hops": hops, "reason": REASON_CHAIN_COSTLIER}
    return {"kind": "PATCH_CHAIN", "bytes": chain_bytes, "hops": hops, "reason": None}


def bench(version: dict, patches: dict, bases: list[str], window_tags: int) -> dict:
    """对同一快照跑两种策略，返回逐基座对比。"""
    full_size = (version.get("download") or {}).get("sizeBytes") or 0
    windowed, archived, windowed_bytes = publish.apply_index_window(patches, patches.get("latestTag", ""), window_tags)
    full_text = json.dumps(patches, ensure_ascii=False, separators=(",", ":"))
    rows = []
    for base in bases:
        before = plan_bytes(patches, base, full_size)
        after = plan_bytes(windowed, base, full_size)
        rows.append({
            "base": base,
            "before": before,
            "after": after,
            "dRatioBefore": round(before["bytes"] / full_size, 3) if full_size else None,
            "dRatioAfter": round(after["bytes"] / full_size, 3) if full_size else None,
        })
    return {
        "latestTag": patches.get("latestTag"),
        "fullSizeBytes": full_size,
        "indexBytesBefore": len(full_text.encode("utf-8")),
        "indexBytesAfter": windowed_bytes,
        "legsBefore": len(patches.get("patches") or []),
        "legsAfter": len(windowed.get("patches") or []),
        "archivedLegs": len(archived),
        "rows": rows,
    }


def render(report: dict) -> str:
    mib = 1024 * 1024

    def fmt(plan: dict) -> str:
        tag = f"{plan['kind']}" + (f" ×{plan['hops']}" if plan.get("hops") else "")
        return f"{tag:14s} {plan['bytes'] / mib:6.2f} MiB" + (f"  ({plan['reason']})" if plan.get("reason") else "")

    lines = [
        f"通道策略基线 · {report['latestTag']} · 整包 {report['fullSizeBytes'] / mib:.2f} MiB",
        f"热索引：{report['indexBytesBefore']} B → {report['indexBytesAfter']} B"
        f"（腿 {report['legsBefore']} → {report['legsAfter']}，归档 {report['archivedLegs']}）",
        f"{'基座':10s} {'全量索引策略':34s} {'窗口索引策略':34s} D_ratio(前→后)",
    ]
    for row in report["rows"]:
        lines.append(
            f"{row['base']:10s} {fmt(row['before']):34s} {fmt(row['after']):34s} "
            f"{row['dRatioBefore']} → {row['dRatioAfter']}"
        )
    return "\n".join(lines)


def self_test() -> int:
    """基线模型自测：裁决优先级 / 成本守卫 / 窗口外回退 / latest 无入边。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    base_dir = DEFAULT_FIXTURE
    version = json.loads((base_dir / "version.json").read_text(encoding="utf-8"))
    patches = json.loads((base_dir / "patches.json").read_text(encoding="utf-8"))
    full = version["download"]["sizeBytes"]
    latest = patches["latestTag"]

    direct = plan_bytes(patches, "v0.12.138", latest and full)
    check("相邻直达：单跳补丁链", direct["kind"] == "PATCH_CHAIN" and direct["hops"] == 1)
    agg = plan_bytes(patches, "v0.12.131", full)
    check("窗口内最老基座经聚合腿单跳直达", agg["kind"] == "PATCH_CHAIN" and agg["hops"] == 1)
    check("聚合腿比例低于整包（D_ratio ≤ 0.5）", agg["bytes"] / full <= 0.5)

    far = plan_bytes(patches, "v0.12.100", full)
    check("索引外基座 → 整包（人话：版本跨度过大）", far["kind"] == "FULL_APK" and far["reason"] == REASON_UNREACHABLE)

    # 成本守卫：两跳链合计 ≥ 整包 → 整包
    heavy = json.loads(json.dumps(patches))
    heavy["patches"] = [
        {"fromTag": "v0.12.100", "toTag": "v0.12.101", "sizeBytes": int(full * 0.6)},
        {"fromTag": "v0.12.101", "toTag": latest, "sizeBytes": int(full * 0.6)},
    ]
    costly = plan_bytes(heavy, "v0.12.100", full)
    check("多跳链合计 ≥ 整包 → 整包（AUTO 成本守卫）",
          costly["kind"] == "FULL_APK" and costly["reason"] == REASON_CHAIN_COSTLIER)

    # latest 无入边（v0.12.138 事故形态）：全部基座被迫整包
    broken = json.loads(json.dumps(patches))
    broken["patches"] = [p for p in broken["patches"] if p["toTag"] != latest]
    stranded = plan_bytes(broken, "v0.12.138", full)
    check("latest 无入边 → 相邻基座也只能整包（通道不可达）",
          stranded["kind"] == "FULL_APK" and stranded["reason"] == REASON_UNREACHABLE)

    report = bench(version, patches, [f"v0.12.{n}" for n in range(131, 139)], 8)
    check("基线达标：滚动窗口后热索引 ≤ 32 KiB", report["indexBytesAfter"] <= publish.MAX_INDEX_BYTES)
    check("基线达标：窗口内 8 个基座在两种策略下同为单跳补丁链",
          all(r["after"]["kind"] == "PATCH_CHAIN" and r["after"]["hops"] == 1 for r in report["rows"]))
    check("对比表可渲染", "热索引" in render(report))

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— bench_update 基线模型回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ bench_update 裁决模型夹具全部符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv[1:]:
        return self_test()
    parser = argparse.ArgumentParser(description="N-UPD-006 通道策略基线仿真")
    parser.add_argument("--release-dir", default=str(DEFAULT_FIXTURE))
    parser.add_argument("--window", type=int, default=publish.INDEX_WINDOW_TAGS)
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args()

    base = Path(args.release_dir)
    version = json.loads((base / "version.json").read_text(encoding="utf-8"))
    patches = json.loads((base / "patches.json").read_text(encoding="utf-8"))
    latest = patches.get("latestTag")
    history: list[str] = []
    log_path = base / "changelog.json"
    if log_path.is_file():
        log = json.loads(log_path.read_text(encoding="utf-8"))
        history = [e.get("tag") for e in [log.get("latest"), *(log.get("history") or [])] if isinstance(e, dict) and e.get("tag")]
    tags = {p.get("fromTag") for p in patches.get("patches") or [] if isinstance(p, dict)} | set(history)
    bases = sorted((t for t in tags if t and t != latest), key=gate._sort_key, reverse=True)[: max(args.window, 8)]
    report = bench(version, patches, bases, args.window)
    if args.json:
        print(json.dumps(report, ensure_ascii=False, indent=2))
    else:
        print(render(report))
    # 达标判据（fail-closed）：热索引必须进入 32 KiB 预算
    if report["indexBytesAfter"] > publish.MAX_INDEX_BYTES:
        print(f"::error::滚动窗口后热索引 {report['indexBytesAfter']} B 仍超过 {publish.MAX_INDEX_BYTES} B", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
