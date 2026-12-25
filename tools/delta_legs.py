#!/usr/bin/env python3
"""N-UPD-006 · 差分腿编排器（发布流水线 L0，R1 / R2 收口）。

取代 auto-release.yml / release.yml 里内联的「直达腿 + 聚合腿循环」shell：
逐腿调用 tools/make_vcdiff.py，按其退出码分流，产出一份结构化报告。

设计要点（全部对应 2026-12-25 v0.12.138 事故实证）：
  1. **直达腿失败不再短路聚合腿** —— 旧流水线直达腿 exit 3 即整步退出，
     聚合腿循环从未执行 → latest 入边为 0、全部历史基座断链。本编排器
     每条腿独立执行，互不阻断。
  2. **诚实跳过与未解释失败分流** —— make_vcdiff 退出码 3（体积门禁 /
     无基线，确定性结论）与 4（网络 / API / 编码失败）严格区分：后者自动
     重试一次，仍失败则标记 `unexplained`，**不写 skipReason** —— 发布后
     可达性门禁据此红灯，绝不把「网络挂了」冒充成「体积不划算」。
  3. **基座窗口 N=8** —— 相邻直达腿（N-1）+ 最近 7 个历史基座（N-2…N-8）
     的聚合腿，任一近八版基座到 latestTag 都有单跳直达路径（多跳 BFS 链
     两跳即接近整包体积，AUTO 成本守卫下实际只有单跳腿有价值）。
     aggregates[] 窗口上限 8（validate_patch_channel / publish_release 写后
     自检镜像）= 直达 + 7 条聚合腿，故 --bases 上限即 8。
  4. **基 APK 期望摘要来源** —— 通道 patches.json 历史腿 targetSha256（已
     验签清单，首选）；滚动窗口已归档的更老基座退回 GitHub Release 资产
     digest（发布仓资产真实字节摘要）。查不到则不传 --base-sha256，
     make_vcdiff 按下载实测摘要登记（客户端合成侧仍有双重校验）。

用法（发布流水线）：
  python3 tools/delta_legs.py --target app-release.apk --to-tag v0.12.139 \
      --out-dir "$RUNNER_TEMP/abyss-delta" --delivery-mode auto \
      --github-output "$GITHUB_OUTPUT"

产出（--out-dir）：
  patch.vcdiff / patch-meta.json      直达腿（就绪时）
  extra-<fromTag>.vcdiff / -meta.json 聚合腿（逐条就绪时）
  extras.list                         聚合腿清单（TAB 分隔 <patch>\\t<meta>）
  skip-reason.json                    直达腿未就绪时的结构化原因
  delta-report.json                   全部腿的状态 / 比例 / 原因

退出码：0 = 编排完成（腿的就绪状态见报告与 outputs）；1 = 环境错误，或
delivery_mode=patch 且直达腿未就绪（红灯拒发，绝不静默整包，N-UPD-005）。
只用 Python stdlib。--self-test 零网络 / 零 xdelta3。
"""
from __future__ import annotations

import argparse
import concurrent.futures
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT))
import make_vcdiff  # noqa: E402  (体积门禁阈值单点引用，不复制常量)

API = "https://api.github.com"
DEFAULT_REPO = os.environ.get("ABYSS_RELEASE_REPO", "abyss-tool/Abyss-Tools-Release")
MAX_BASES = 8            # aggregates[] 窗口上限（直达 + 7 聚合腿）
DEFAULT_BASES = 8
RETRY_DELAY_SECONDS = 8  # 瞬时失败重试前的退避（API 限流 / 抖动窗口）
TAG_RE = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)$")

STATUS_OK = "ok"
STATUS_SKIPPED = "skipped"            # 诚实跳过（体积门禁 / 无基线）
STATUS_FAILED = "failed"              # 未解释失败（重试后仍失败）


def parse_tag(tag: str) -> tuple[int, int, int] | None:
    """v0.12.139 → (0, 12, 139)；非法 tag → None（fail-closed，绝不猜序）。"""
    m = TAG_RE.match(tag or "")
    return tuple(int(p) for p in m.groups()) if m else None  # type: ignore[return-value]


def select_bases(
    channel_tag: str | None,
    release_tags: list[str],
    to_tag: str,
    bases: int = DEFAULT_BASES,
) -> list[str]:
    """基座选择（纯函数）：[通道上一版] + 发布仓更早的 Release tag，按版本降序。

  - 剔除本次 to_tag、非法 tag、比 to_tag 新或相等的 tag（防回滚误选）；
  - 去重保序；总数 ≤ min(bases, MAX_BASES)；通道无上一版（首次发布）→ 空表。
    """
    to_ver = parse_tag(to_tag)
    limit = max(1, min(bases, MAX_BASES))
    picked: list[str] = []
    seen: set[str] = set()

    def consider(tag: str | None) -> None:
        if not tag or tag in seen or tag == to_tag:
            return
        ver = parse_tag(tag)
        if ver is None or to_ver is None or ver >= to_ver:
            return
        seen.add(tag)
        picked.append(tag)

    consider(channel_tag)
    older = sorted(
        (t for t in release_tags if parse_tag(t) is not None),
        key=parse_tag,
        reverse=True,
    )
    for tag in older:
        consider(tag)
    return picked[:limit]


def classify_exit(code: int) -> str:
    """make_vcdiff 退出码 → 腿状态分类（退出码语义见 make_vcdiff 模块头）。"""
    if code == 0:
        return STATUS_OK
    if code == 3:
        return STATUS_SKIPPED
    return STATUS_FAILED  # 4 未解释失败 / 1 环境错误 / 其它


def should_retry(code: int, attempt: int, max_retries: int = 1) -> bool:
    """仅「未解释失败」（exit 4）重试；诚实跳过（3）是确定性结论，重试无意义。"""
    return code == 4 and attempt < max_retries


def build_report(
    to_tag: str,
    direct: dict,
    aggregates: list[dict],
    delivery_mode: str = "auto",
) -> dict:
    """汇总报告（纯函数）：skipReason 仅取直达腿的**诚实**原因；未解释失败计数。"""
    unexplained = sum(1 for leg in [direct, *aggregates] if leg.get("status") == STATUS_FAILED)
    skip_reason = None
    if direct.get("status") == STATUS_SKIPPED and direct.get("honest"):
        skip_reason = direct.get("reason")
    # 聚合腿的诚实跳过也要可解释（v0.12.139 首跑实证：直达腿就绪、7 条聚合腿
    # 全部被体积门禁拒发 —— 只登记直达腿原因时门禁只能提示「聚合腿生成失败？」）
    aggregate_skips: dict[str, int] = {}
    for leg in aggregates:
        if leg.get("status") == STATUS_SKIPPED and leg.get("honest") and leg.get("reason"):
            aggregate_skips[leg["reason"]] = aggregate_skips.get(leg["reason"], 0) + 1
    return {
        "schema": "abyss-delta-report-v1",
        "toTag": to_tag,
        "deliveryMode": delivery_mode,
        "direct": direct,
        "aggregates": aggregates,
        "legsOk": sum(1 for leg in [direct, *aggregates] if leg.get("status") == STATUS_OK),
        "unexplainedFailures": unexplained,
        # 通道 channelHealth.skipReason：只有诚实原因才登记（门禁据此判「已解释降级」）
        "skipReason": skip_reason,
        # 聚合腿诚实跳过汇总 {原因: 条数}（未解释失败不计入）
        "aggregateSkips": aggregate_skips,
    }


def api_json(path: str, token: str) -> dict | list:
    req = urllib.request.Request(
        f"{API}{path}",
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "User-Agent": "abyss-delta-legs/1.0",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.loads(resp.read().decode())


def fetch_channel(repo: str, token: str) -> tuple[dict | None, dict, dict[str, str]]:
    """读发布仓通道：version.json（已发布最新版）、patches.json、tag → APK 资产摘要。"""
    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github.raw",
        "User-Agent": "abyss-delta-legs/1.0",
    }
    version: dict | None = None
    patches: dict = {}
    for name in ("version.json", "patches.json"):
        req = urllib.request.Request(f"{API}/repos/{repo}/contents/{name}?ref=main", headers=headers)
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                data = json.loads(resp.read().decode())
        except urllib.error.HTTPError as e:
            if e.code == 404:
                data = None
            else:
                raise
        if name == "version.json":
            version = data
        else:
            patches = data or {}
    apk_digests: dict[str, str] = {}
    for page in (1, 2):
        releases = api_json(f"/repos/{repo}/releases?per_page={MAX_BASES + 2}&page={page}", token)
        for release in releases:
            tag = release.get("tag_name")
            if release.get("draft") or not tag:
                continue
            for asset in release.get("assets", []):
                if asset.get("name", "").endswith(".apk") and asset.get("digest"):
                    apk_digests[tag] = asset["digest"].removeprefix("sha256:").lower()
        if len(releases) < MAX_BASES + 2:
            break
    return version, patches, apk_digests


def index_base_sha256(patches: dict, tag: str) -> str | None:
    """通道历史腿里 toTag == tag 的 targetSha256（已验签清单，首选来源）。"""
    for section in ("patches", "aggregates"):
        for entry in patches.get(section) or []:
            if isinstance(entry, dict) and entry.get("toTag") == tag and entry.get("targetSha256"):
                return entry["targetSha256"]
    return None


def run_leg(spec: dict, args: argparse.Namespace) -> dict:
    """执行单条腿：调用 make_vcdiff（瞬时失败重试一次），返回腿结果。"""
    out = Path(args.out_dir) / spec["patch"]
    meta_out = Path(args.out_dir) / spec["meta"]
    skip_out = Path(args.out_dir) / f"skip-{spec['kind']}-{spec['fromTag']}.json"
    cmd = [
        sys.executable, str(ROOT / "make_vcdiff.py"),
        "--target", args.target,
        "--from-tag", spec["fromTag"],
        "--to-tag", args.to_tag,
        "--out", str(out),
        "--meta-out", str(meta_out),
        "--skip-reason-out", str(skip_out),
        "--max-ratio", str(args.max_ratio),
    ]
    if spec.get("baseSha256"):
        cmd += ["--base-sha256", spec["baseSha256"]]
    attempt = 0
    while True:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=1800)
        code = proc.returncode
        status = classify_exit(code)
        if should_retry(code, attempt, args.retries):
            attempt += 1
            print(f"[delta-legs] ⚠ {spec['fromTag']} → {args.to_tag} 未解释失败（exit {code}），"
                  f"{RETRY_DELAY_SECONDS}s 后重试（第 {attempt} 次）", flush=True)
            time.sleep(RETRY_DELAY_SECONDS)
            continue
        break
    tail = (proc.stderr or proc.stdout).strip().splitlines()
    result = {
        "kind": spec["kind"],
        "fromTag": spec["fromTag"],
        "toTag": args.to_tag,
        "status": status,
        "exitCode": code,
        "retries": attempt,
    }
    if status == STATUS_OK and out.is_file() and meta_out.is_file():
        try:
            leg_meta = json.loads(meta_out.read_text(encoding="utf-8"))
            result["sizeBytes"] = leg_meta.get("sizeBytes")
            result["ratio"] = round(
                leg_meta["sizeBytes"] / leg_meta["targetSizeBytes"], 4,
            ) if leg_meta.get("targetSizeBytes") else None
        except (OSError, ValueError):
            result["status"] = STATUS_FAILED
            result["detail"] = "元数据缺失或损坏"
    elif skip_out.is_file():
        try:
            reason = json.loads(skip_out.read_text(encoding="utf-8"))
        except ValueError:
            reason = {}
        result["reason"] = reason.get("reason")
        result["honest"] = bool(reason.get("honest"))
        result["ratio"] = reason.get("ratio")
        result["savedBytes"] = reason.get("savedBytes")
        result["detail"] = reason.get("detail")
    else:
        # 无结构化原因（环境错误 exit 1 等）—— 保底记录输出尾部，便于排查
        result["reason"] = "env-error" if code == 1 else "unknown"
        result["honest"] = False
        result["detail"] = " | ".join(tail[-3:])[-600:]
    if status != STATUS_OK:
        for leftover in (out, meta_out):
            run_catching_unlink(leftover)
    print(
        f"[delta-legs] {'✓' if status == STATUS_OK else '⏭' if status == STATUS_SKIPPED else '✗'}"
        f" {spec['kind']} {spec['fromTag']} → {args.to_tag}：{status}"
        + (f"（{result.get('ratio'):.1%}）" if status == STATUS_OK and result.get("ratio") is not None else "")
        + (f" reason={result.get('reason')}" if status != STATUS_OK else ""),
        flush=True,
    )
    return result


def format_skips(skips: dict[str, int]) -> str:
    """{原因: 条数} → "reason:count[,reason:count]"（稳定按原因名排序，空表 → 空串）。"""
    return ",".join(f"{reason}:{count}" for reason, count in sorted(skips.items()))


def parse_skips(text: str) -> dict[str, int]:
    """format_skips 的逆解析（publish_release 消费）；任何畸形片段 → ValueError。"""
    skips: dict[str, int] = {}
    for part in filter(None, (p.strip() for p in (text or "").split(","))):
        reason, sep, count = part.partition(":")
        if not sep or not reason or not count.isdigit() or int(count) <= 0:
            raise ValueError(f"聚合腿跳过汇总片段非法：{part!r}")
        skips[reason] = skips.get(reason, 0) + int(count)
    return skips


def run_catching_unlink(path: Path) -> None:
    try:
        path.unlink()
    except OSError:
        pass


def main() -> int:
    if "--self-test" in sys.argv[1:]:
        return self_test()
    parser = argparse.ArgumentParser(description="N-UPD-006 差分腿编排器")
    parser.add_argument("--target", required=True, help="本次 release APK 路径")
    parser.add_argument("--to-tag", required=True, help="目标版本 tag（如 v0.12.139）")
    parser.add_argument("--out-dir", required=True, help="产物目录（RUNNER_TEMP/abyss-delta）")
    parser.add_argument("--repo", default=DEFAULT_REPO)
    parser.add_argument("--token", default=os.environ.get("RELEASE_TOKEN", ""))
    parser.add_argument("--delivery-mode", choices=["auto", "patch", "full"], default="auto")
    parser.add_argument("--bases", type=int, default=DEFAULT_BASES,
                        help=f"基座窗口（1 = 仅直达腿；上限 {MAX_BASES}）")
    parser.add_argument("--workers", type=int, default=4, help="并发腿数（各自独立下载基 APK）")
    parser.add_argument("--retries", type=int, default=1, help="未解释失败的重试次数")
    parser.add_argument("--max-ratio", default=None, help="透传 make_vcdiff --max-ratio（缺省用其默认）")
    parser.add_argument("--github-output", default=None, help="GITHUB_OUTPUT 路径（产出 step outputs）")
    args = parser.parse_args()

    if args.max_ratio is None:
        # 阈值单点（FR-004）：编排器不复制常量，直接引用 make_vcdiff 模块默认值
        args.max_ratio = make_vcdiff.DEFAULT_MAX_RATIO
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    extras_list = out_dir / "extras.list"
    extras_list.write_text("", encoding="utf-8")

    def emit(key: str, value: str) -> None:
        if args.github_output:
            with open(args.github_output, "a", encoding="utf-8") as fh:
                fh.write(f"{key}={value}\n")

    if args.delivery_mode == "full":
        print("[delta-legs] delivery_mode=full —— 显式整包交付，跳过全部差分腿")
        report = build_report(args.to_tag, {"kind": "direct", "status": STATUS_SKIPPED,
                                            "reason": "delivery-mode-full", "honest": True}, [], "full")
        (out_dir / "delta-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n",
                                                   encoding="utf-8")
        emit("skip", "1")
        emit("skip_reason", "")
        emit("transient", "0")
        return 0

    if not args.token:
        print("[delta-legs] ✗ RELEASE_TOKEN 未设置（读通道 / 下载基 APK 需要）", file=sys.stderr)
        return 1
    version, patches, apk_digests = fetch_channel(args.repo, args.token)
    channel_tag = (version or {}).get("tag")
    if not channel_tag:
        if args.delivery_mode == "patch":
            print("[delta-legs] ✗ delivery_mode=patch 但通道无上一版基线 —— 红灯拒发（N-UPD-005）",
                  file=sys.stderr)
            return 1
        print("[delta-legs] ⚠ 通道无上一版基线（首次发布？）—— 跳过差分，整包发布")
        report = build_report(args.to_tag, {"kind": "direct", "status": STATUS_SKIPPED,
                                            "reason": "no-previous-baseline", "honest": True}, [], args.delivery_mode)
        (out_dir / "delta-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n",
                                                   encoding="utf-8")
        emit("skip", "1")
        emit("skip_reason", "no-previous-baseline")
        emit("transient", "0")
        return 0

    release_tags = list(apk_digests.keys())
    bases = select_bases(channel_tag, release_tags, args.to_tag, args.bases)
    specs = []
    for index, base in enumerate(bases):
        if index == 0:
            spec = {"kind": "direct", "fromTag": base, "patch": "patch.vcdiff", "meta": "patch-meta.json"}
        else:
            spec = {"kind": "aggregate", "fromTag": base,
                    "patch": f"extra-{base}.vcdiff", "meta": f"extra-{base}-meta.json"}
        spec["baseSha256"] = index_base_sha256(patches, base) or apk_digests.get(base)
        specs.append(spec)
    print(f"[delta-legs] 基座窗口：{len(specs)} 条腿（直达 1 + 聚合 {max(0, len(specs) - 1)}），"
          f"并发 {args.workers}", flush=True)

    with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, args.workers)) as pool:
        results = list(pool.map(lambda spec: run_leg(spec, args), specs))
    direct = results[0] if results else {"kind": "direct", "status": STATUS_SKIPPED,
                                         "reason": "no-previous-baseline", "honest": True}
    aggregates = results[1:]
    for leg in aggregates:
        if leg.get("status") == STATUS_OK:
            with open(extras_list, "a", encoding="utf-8") as fh:
                fh.write(f"{out_dir / f'extra-{leg['fromTag']}.vcdiff'}\t"
                         f"{out_dir / f'extra-{leg['fromTag']}-meta.json'}\n")
    report = build_report(args.to_tag, direct, aggregates, args.delivery_mode)
    (out_dir / "delta-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n",
                                               encoding="utf-8")
    print(f"[delta-legs] 汇总：就绪 {report['legsOk']} 条 / 未解释失败 {report['unexplainedFailures']} 条"
          f" / 直达腿 {direct.get('status')}"
          + (f"（skipReason={report['skipReason']}）" if report["skipReason"] else ""))

    if direct.get("status") == STATUS_OK:
        emit("patch_file", str(out_dir / "patch.vcdiff"))
        emit("patch_meta", str(out_dir / "patch-meta.json"))
        emit("skip", "0")
        emit("skip_reason", "")
    else:
        emit("skip", "1")
        emit("skip_reason", report["skipReason"] or "")
    emit("extra_bundle", str(extras_list))
    emit("aggregate_count", str(sum(1 for leg in aggregates if leg.get("status") == STATUS_OK)))
    # 聚合腿诚实跳过汇总（"ratio-over-gate:7" 形态；空 = 无）
    emit("aggregate_skips", format_skips(report["aggregateSkips"]))
    emit("transient", "1" if report["unexplainedFailures"] > 0 else "0")

    if args.delivery_mode == "patch" and direct.get("status") != STATUS_OK:
        print(
            "[delta-legs] ✗ delivery_mode=patch 差分生成失败"
            f"（{direct.get('reason')}：{direct.get('detail')}）—— 红灯拒发，绝不静默整包（N-UPD-005）",
            file=sys.stderr,
        )
        return 1
    return 0


def self_test() -> int:
    """编排器纯函数自测（--self-test；零网络 / 零 xdelta3）。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    releases = [f"v0.12.{n}" for n in range(130, 140)] + ["v0.11.99", "not-a-tag", "v0.13.0"]
    bases = select_bases("v0.12.138", releases, "v0.12.139", 8)
    check("基座 = 通道上一版 + 最近 7 个更早 Release（版本降序）",
          bases == ["v0.12.138", "v0.12.137", "v0.12.136", "v0.12.135",
                    "v0.12.134", "v0.12.133", "v0.12.132", "v0.12.131"], f"→ {bases}")
    check("上限 8：直达 + 7 聚合腿（aggregates 窗口上限）", len(bases) == MAX_BASES)
    check("剔除本次 tag / 更新的 tag / 非法 tag",
          "v0.12.139" not in bases and "v0.13.0" not in bases and "not-a-tag" not in bases)
    check("通道上一版不在 Release 列表时仍作为直达基座",
          select_bases("v0.12.99", ["v0.12.98"], "v0.12.100", 8)[:2] == ["v0.12.99", "v0.12.98"])
    check("bases=1 仅直达腿", select_bases("v0.12.138", releases, "v0.12.139", 1) == ["v0.12.138"])
    check("bases 超上限被钳制", len(select_bases("v0.12.138", releases, "v0.12.139", 99)) == MAX_BASES)
    check("首次发布（无上一版）→ 空表", select_bases(None, [], "v0.1.0") == [])
    check("通道上一版比本次新（回滚发布）→ 不选", select_bases("v0.12.140", [], "v0.12.139") == [])

    check("退出码 0 → ok", classify_exit(0) == STATUS_OK)
    check("退出码 3 → 诚实跳过", classify_exit(3) == STATUS_SKIPPED)
    check("退出码 4 → 未解释失败", classify_exit(4) == STATUS_FAILED)
    check("退出码 1（环境错误）→ 未解释失败", classify_exit(1) == STATUS_FAILED)
    check("仅 exit 4 首次失败才重试", should_retry(4, 0) and not should_retry(4, 1) and not should_retry(3, 0))

    direct_ok = {"kind": "direct", "status": STATUS_OK, "ratio": 0.34}
    agg_ok = {"kind": "aggregate", "status": STATUS_OK, "ratio": 0.41}
    report = build_report("v0.12.139", direct_ok, [agg_ok])
    check("全就绪：legsOk=2、skipReason 为空", report["legsOk"] == 2 and report["skipReason"] is None)

    direct_skip = {"kind": "direct", "status": STATUS_SKIPPED, "honest": True,
                   "reason": "ratio-over-gate", "ratio": 0.608}
    report = build_report("v0.12.139", direct_skip, [agg_ok])
    check("直达腿被门禁拒：skipReason 登记、聚合腿仍就绪（不再短路）",
          report["skipReason"] == "ratio-over-gate" and report["legsOk"] == 1
          and report["unexplainedFailures"] == 0)

    direct_fail = {"kind": "direct", "status": STATUS_FAILED, "honest": False, "reason": "transient-fetch-failed"}
    report = build_report("v0.12.139", direct_fail, [])
    check("直达腿瞬时失败：不登记 skipReason、未解释失败计数为 1（门禁应红灯）",
          report["skipReason"] is None and report["unexplainedFailures"] == 1)

    fake_honest = {"kind": "direct", "status": STATUS_SKIPPED, "honest": False,
                   "reason": "base-apk-unavailable"}
    report = build_report("v0.12.139", fake_honest, [])
    check("资产不可得不是诚实跳过（skipReason 不登记）", report["skipReason"] is None)

    # v0.12.139 首跑形态：直达腿就绪、7 条聚合腿被体积门禁拒发
    gate_skips = [{"kind": "aggregate", "status": STATUS_SKIPPED, "honest": True,
                   "reason": "ratio-over-gate", "ratio": 0.609} for _ in range(7)]
    report = build_report("v0.12.139", direct_ok, gate_skips)
    check("聚合腿诚实跳过进 aggregateSkips 汇总、直达腿 skipReason 保持为空",
          report["aggregateSkips"] == {"ratio-over-gate": 7} and report["skipReason"] is None)
    failed_agg = [{"kind": "aggregate", "status": STATUS_FAILED, "honest": False, "reason": "transient-fetch-failed"}]
    check("未解释失败的聚合腿不进 aggregateSkips",
          build_report("v0.12.139", direct_ok, failed_agg)["aggregateSkips"] == {})
    check("汇总序列化与解析互逆",
          parse_skips(format_skips({"ratio-over-gate": 7, "saved-bytes-below-min": 1}))
          == {"ratio-over-gate": 7, "saved-bytes-below-min": 1} and format_skips({}) == "")
    bad_parse = False
    try:
        parse_skips("ratio-over-gate")
    except ValueError:
        bad_parse = True
    check("畸形汇总片段被拒", bad_parse)

    patches = {"patches": [{"fromTag": "v0.12.136", "toTag": "v0.12.137", "targetSha256": "a" * 64}]}
    check("基摘要取通道历史腿 targetSha256", index_base_sha256(patches, "v0.12.137") == "a" * 64)
    check("窗口外基座通道无摘要 → None（调用方回退资产 digest）",
          index_base_sha256(patches, "v0.12.130") is None)

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— delta_legs 编排器回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ delta_legs 基座选择 / 退出码分流 / 报告汇总夹具全部符合预期")
    return 0


if __name__ == "__main__":
    sys.exit(main())
