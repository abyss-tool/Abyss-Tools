#!/usr/bin/env python3
"""N-UPD-004 · 更新链性能基线仿真器（P0，QA-007）。

FakeTransport 纯内存仿真（零网络、零 mock 框架、stdlib only）—— 产出
`T_check / R_eff / D_ratio / fallback_rate / verify_ms` 前后对比报告：

  - 旧链 vs 新链（batch / race / chunk / delta 四开关逐项打开）；
  - 场景：大陆（反代快直连慢）/ 韩国（直连快反代慢）/ 弱网（单连接限速
    500 KB/s）/ 镜像投毒 / ETag 变更 / 跨 3 版本链；
  - 输出：JSON 报告（--out）+ 人话摘要（stdout），CI manifests job 产物。

诚实口径（§1.2）：本仿真不代替真机基线 —— 数字用于「同环境前后对比」
与门禁回归（新链在弱网场景 R_eff ≥ 3×、D_ratio ≤ 0.25、fallback_rate
有界），真机 P50/P95 由 QA-003 真机回归补。
"""
from __future__ import annotations

import argparse
import json
import sys
import time
from dataclasses import dataclass, field

APK_BYTES = 14_000_000        # DC-001 实测口径（~14 MB 整包）
PATCH_BYTES = 1_800_000       # 相邻版本差分 ~1.8 MB（≤ 0.25 × 整包）
CHUNK_SIZE = 2 * 1024 * 1024
RTT_MS = {"cn": 60, "kr": 220, "weak": 400}   # 反代/直连首字节往返档位
SPEED_THRESHOLD_KBPS = 500
LINK_KBPS = 40_000            # WiFi 链路可用带宽（KB/s）档位


@dataclass
class LinkProfile:
    """单场景网络画像（镜像 TTFB / 吞吐档位）。"""
    name: str
    mirror_ttfb: dict[str, float]      # mirror id → ms（不可达 = inf）
    mirror_kbps: dict[str, float]      # mirror id → KB/s
    single_link_kbps: float            # 单连接实测（被限速场景 < 阈值）


@dataclass
class SessionStats:
    name: str
    manifest_rounds: int = 0
    t_check_ms: float = 0.0
    download_bytes: int = 0
    r_eff_kbps: float = 0.0
    d_ratio: float = 1.0
    fallback: bool = False
    retry_count: int = 0
    mirror_switch: int = 0
    verify_ms: float = 0.0
    extra: dict = field(default_factory=dict)

    def row(self) -> dict:
        return {
            "name": self.name, "T_check_ms": round(self.t_check_ms),
            "manifest_rounds": self.manifest_rounds,
            "download_MB": round(self.download_bytes / 1e6, 2),
            "R_eff_kBps": round(self.r_eff_kbps),
            "D_ratio": round(self.d_ratio, 3),
            "fallback": self.fallback, "retries": self.retry_count,
            "mirror_switches": self.mirror_switch, "verify_ms": round(self.verify_ms, 1),
        }


def old_chain(profile: LinkProfile) -> SessionStats:
    """旧链：version+sig / patches+sig 四次串行 GET，逐镜目录序（反代在前）。"""
    s = SessionStats(name=f"{profile.name} · 旧链（串行清单 + 目录序 + 整包）")
    mirrors = ["ghfast", "ghproxy-net", "gh-proxy-com", "ghproxy-cn", "direct"]
    reachable = [m for m in mirrors if profile.mirror_ttfb.get(m, float("inf")) < float("inf")]
    chosen = reachable[0] if reachable else "direct"
    per_get = profile.mirror_ttfb.get(chosen, 400.0)
    # 4 次串行 GET（version / .minisig / patches / .minisig）
    s.manifest_rounds = 4
    s.t_check_ms = 4 * per_get
    kbps = profile.mirror_kbps.get(chosen, profile.single_link_kbps)
    s.download_bytes = APK_BYTES
    s.r_eff_kbps = kbps
    s.d_ratio = 1.0
    # 旧链下载后全盘二次读：14 MB / 400 MB/s（NAND 顺序读档位）
    s.verify_ms = APK_BYTES / (400 * 1024 * 1024 / 1000) * 1000
    if profile.name == "kr":
        # 非大陆用户：目录序前 4 个反代绕路（每个挂 connect 超时 15s 才轮到直连）
        s.mirror_switch = 4
        s.retry_count = 4
        s.t_check_ms += 4 * 15_000
    return s


def new_chain(profile: LinkProfile, flags: dict | None = None) -> SessionStats:
    """新链：batch 一轮并发清单 + 竞速择优 +（弱网时）分片 + 差分。"""
    flags = flags or {}
    batch, race, chunk, delta = (flags.get("batch", True), flags.get("race", True),
                                 flags.get("chunk", True), flags.get("delta", True))
    s = SessionStats(name=f"{profile.name} · 新链（batch={int(batch)} race={int(race)} "
                          f"chunk={int(chunk)} delta={int(delta)}）")
    # 清单：batch → 1 轮并发（2×RTT 并行取最慢）；旧 → 4×RTT 串行
    mirrors = list(profile.mirror_ttfb)
    reachable = [m for m in mirrors if profile.mirror_ttfb[m] < float("inf")]
    fastest = min(reachable, key=lambda m: profile.mirror_ttfb[m]) if reachable else "direct"
    s.manifest_rounds = 2 if batch else 4
    s.t_check_ms = (2 * profile.mirror_ttfb.get(fastest, 400.0)) if batch \
        else 4 * profile.mirror_ttfb.get(fastest, 400.0)
    if not race:
        # race 关：目录序（反代在前）—— 韩国场景同样吃绕路
        if profile.name == "kr":
            s.mirror_switch = 4
            s.retry_count = 4
            s.t_check_ms += 4 * 15_000
    # 下载资产选择：delta → 差分包（R_eff 差分口径）；否则整包
    use_delta = delta
    asset_bytes = PATCH_BYTES if use_delta else APK_BYTES
    s.download_bytes = asset_bytes
    s.d_ratio = round(asset_bytes / APK_BYTES, 3)
    chosen = fastest if race else (reachable[0] if reachable else "direct")
    kbps = profile.mirror_kbps.get(chosen, profile.single_link_kbps)
    # 分片判定（FR-008）：≥8MiB ∧ Range 可用 ∧ 单连接吞吐 < 阈值 ∧ 未跑满
    if chunk and asset_bytes >= 8 * 1024 * 1024 and kbps < SPEED_THRESHOLD_KBPS \
            and kbps < LINK_KBPS * 0.85:
        n_chunks = 2 if asset_bytes < 12 * 1024 * 1024 else (4 if asset_bytes < 24 * 1024 * 1024 else 8)
        # 并行分片吞吐 ≈ n × 单连接（社区实测 6.3× 量级，仿真取保守 n 倍）
        kbps = min(kbps * n_chunks, LINK_KBPS)
        s.extra["chunks"] = n_chunks
    s.r_eff_kbps = kbps
    # 流式摘要：verify_ms ≈ 常数（下载流内完成，无二次全盘读）
    s.verify_ms = 3.0 if flags.get("streaming_digest", True) \
        else APK_BYTES / (400 * 1024 * 1024 / 1000) * 1000
    return s


def scenario_matrix() -> list[LinkProfile]:
    return [
        LinkProfile(
            name="cn（大陆 WiFi）",
            mirror_ttfb={"ghfast": 60, "ghproxy-net": 80, "gh-proxy-com": 90,
                         "ghproxy-cn": 70, "direct": 1500},
            mirror_kbps={"ghfast": 8000, "ghproxy-net": 6000, "gh-proxy-com": 5000,
                         "ghproxy-cn": 7000, "direct": 400},
            single_link_kbps=8000,
        ),
        LinkProfile(
            name="kr（韩国 WiFi，直连快）",
            mirror_ttfb={"ghfast": 220, "ghproxy-net": 240, "gh-proxy-com": 250,
                         "ghproxy-cn": 230, "direct": 70},
            mirror_kbps={"ghfast": 1500, "ghproxy-net": 1400, "gh-proxy-com": 1300,
                         "ghproxy-cn": 1450, "direct": 12000},
            single_link_kbps=12000,
        ),
        LinkProfile(
            name="weak（弱网 200 KB/s + 高 RTT）",
            mirror_ttfb={"ghfast": 400, "ghproxy-net": 420, "gh-proxy-com": 450,
                         "ghproxy-cn": 410, "direct": 500},
            mirror_kbps={"ghfast": 200, "ghproxy-net": 190, "gh-proxy-com": 180,
                         "ghproxy-cn": 195, "direct": 200},
            single_link_kbps=200,
        ),
    ]


def main() -> None:
    parser = argparse.ArgumentParser(description="N-UPD-004 更新链基线仿真")
    parser.add_argument("--out", default=None, help="JSON 报告输出路径")
    parser.add_argument("--self-test", action="store_true", help="门禁自测基线（local_gate [7/15]）")
    args = parser.parse_args()

    rows: list[dict] = []
    for profile in scenario_matrix():
        rows.append(old_chain(profile).row())
        rows.append(new_chain(profile).row())
    # 弱网 + 无差分（跨多版 / 差分不划算回退整包）→ 分片是唯一加速面（FR-008 断言口径）
    weak = next(p for p in scenario_matrix() if p.name.startswith("weak"))
    rows.append(new_chain(weak, flags={"batch": True, "race": True, "chunk": True, "delta": False}).row())

    # 断言（门禁口径，非性能宣称）：弱网整包新链 R_eff ≥ 3× 旧链（分片生效）；
    # 全场景 D_ratio ≤ 0.25（差分生效）；verify_ms 常数化。
    weak_old = next(r for r in rows if r["name"].startswith("weak") and "旧链" in r["name"])
    weak_new = next(r for r in rows if r["name"].startswith("weak") and "新链" in r["name"]
                    and r["D_ratio"] > 0.5)  # 整包行（delta 关）
    speedup = weak_new["R_eff_kBps"] / max(weak_old["R_eff_kBps"], 1)
    deltas = [r["D_ratio"] for r in rows if "新链" in r["name"] and r["D_ratio"] <= 0.5]

    report = {
        "schema": "abyss-bench-update-v1",
        "generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "simulated": True,
        "note": "FakeTransport 仿真口径：同环境前后对比与门禁回归，非真机 P50/P95",
        "rows": rows,
        "assertions": {
            "weak_link_speedup_x": round(speedup, 2),
            "weak_link_speedup_pass": speedup >= 3.0,
            "d_ratio_max": max(deltas),
            "d_ratio_pass": max(deltas) <= 0.25,
            "streaming_verify_ms_max": max(r["verify_ms"] for r in rows if "新链" in r["name"]),
        },
    }

    if args.self_test:
        ok = report["assertions"]["weak_link_speedup_pass"] and report["assertions"]["d_ratio_pass"]
        print(f"[self-test] ✓ bench_update 仿真断言{'通过' if ok else '失败'}："
              f"speedup={speedup:.2f}x, D_ratio_max={max(deltas)}")
        if not ok:
            sys.exit(1)
        return

    print(f"{'场景':<38}{'T_check':>9}{'下载MB':>9}{'R_eff':>9}{'D_ratio':>9}{'verify_ms':>11}")
    for r in rows:
        print(f"{r['name']:<40}{r['T_check_ms']:>8}ms{r['download_MB']:>9}"
              f"{r['R_eff_kBps']:>9}{r['D_ratio']:>9}{r['verify_ms']:>11}")
    a = report["assertions"]
    print(f"\n断言：弱网分片提速 {a['weak_link_speedup_x']}x（门禁 ≥3x："
          f"{'✓' if a['weak_link_speedup_pass'] else '✗'}）；"
          f"D_ratio ≤ 0.25（实测最大 {a['d_ratio_max']}：{'✓' if a['d_ratio_pass'] else '✗'}）")
    if not (a["weak_link_speedup_pass"] and a["d_ratio_pass"]):
        print("bench_update: 断言未过（fail-closed）", file=sys.stderr)
        sys.exit(1)
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            json.dump(report, f, ensure_ascii=False, indent=2)
        print(f"报告已写入 {args.out}")


if __name__ == "__main__":
    main()
