#!/usr/bin/env python3
"""N-UPD-004 · vcdiff 差分包生成器（发布流水线 L0，R1 收口）。

职责（§5.1，全部 fail-closed）：
  1. 下载上一版已发布 APK（GitHub Release 资产），校验其 sha256 必须
     等于当前通道 version.json 的 download.sha256 —— 不符即跳过差分
     （exit 3），绝不现场重建基包（NB-24：同源码重构建字节可能不同）；
  2. 用 xdelta3 生成与客户端 VcdiffDecoder 兼容的差分包（`-S lzma`，
     与 VcdiffDecoderTest 夹具同工艺 —— 兼容性由「夹具同源」保证）；
  3. 自验：xdelta3 -d 回读解码 → 产物 sha256 必须等于目标 APK sha256
     （参考实现 = 同一工具的解码器，最权威的自证路径）；
  4. 体积门禁（FR-004 双判据，N-UPD-006）：ratio ≤ DEFAULT_MAX_RATIO ∧
     savedBytes ≥ MIN_SAVED_BYTES，任一不过不发补丁（exit 3，结构化
     skipReason —— 整包发布照常；阈值依据见 DEFAULT_MAX_RATIO 注释）；
  5. 输出元数据 JSON（fromTag/toTag/sizeBytes/sha256/baseSha256/
     targetSha256/compression/chunkSize/chunkSha256s）供 publish 消费。

退出码（N-UPD-006 · 发布侧静默降级收口）：
  0 = 差分就绪；
  3 = 诚实跳过 —— 体积门禁未过 / 通道无上一版基线（**确定性**结论，重试
      无意义；skipReason 落通道 channelHealth，门禁据此判「已解释降级」）；
  4 = **未解释失败** —— 基 APK 拉取的网络 / API 瞬时错误、编码或自验失败
      （调用方 delta_legs.py 自动重试一次；仍失败 → 不写 skipReason →
      发布后可达性门禁红灯，绝不冒充「体积不划算」）；
  1 = 环境或参数错误（xdelta3 缺失、文件不存在等）。

历史事故（v0.12.138，2026-12-25 Actions 日志实证）：直达腿被体积门禁拒发
（15.9 MB / 26.1 MB = 60.8%）后，旧流水线整步 exit 3 短路 —— 聚合腿循环
根本没执行，latest 入边为 0、全部历史基座断链；且「网络失败」与「门禁
拒绝」同为 exit 3，发布日志只有一行 warning。N-UPD-006 起由
tools/delta_legs.py 逐腿编排（直达腿失败不再短路聚合腿）并按退出码分流。

只用 Python stdlib（urllib/hashlib/lzma 不引入运行时依赖 —— ADR-011 语义，
本脚本只活在发布流水线，不进 Android 运行时）。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

API = "https://api.github.com"
DEFAULT_REPO = os.environ.get("ABYSS_RELEASE_REPO", "abyss-tool/Abyss-Tools-Release")
DEFAULT_CHUNK_SIZE = 2 * 1024 * 1024  # 2 MiB 分片口径常量（v3 客户端实验下线后停读）
# 体积门禁阈值（N-UPD-004 FR-014 / D_ratio）。0.25 是设计初值，规格 §12.1
# 约定「由真实基线标定」。2026-12-22 按发布仓实测重标定为 0.5：
#   · APK 的 classes*.dex 走 deflate（minSdk 26 < 28，AGP 默认压缩），压缩流内
#     任一字节变化都会让其后整段失配 —— 差分体积 ≈ 发生变化的 dex 文件压缩流
#     之和，而非真实改动量；
#   · v0.12.93 起并入文件预览库后，D8 的 dex 切分边界随版本漂移，日常发布固定
#     有 2 个 dex 变化：v0.12.109→110 差分 8.80 MB / 24.11 MB = 36.5%，
#     v0.12.108→109 = 37.0%，跨两版聚合腿 108→110 = 37.1% —— 全部被 0.25 拒发，
#     v0.12.93～v0.12.110 连续 18 版只发整包，热补丁通道事实停摆；
#   · 0.5 的语义 = 「补丁至少省一半流量」：覆盖上述 2-dex 日常发布（36%～37%），
#     3 个及以上 dex 变化（约 58%+，库升级类发布）仍诚实回退整包。
DEFAULT_MAX_RATIO = 0.5
# FR-004 第二判据（N-UPD-006）：补丁至少省下 4 MiB 才值得走合成链路
# （基 APK 全盘摘要 + vcdiff 解码 + 目标摘要复核的固定开销）。初值按
# 发布仓实测差分中位 4.26 MiB 标定（2026-12-25 快照：416 腿 / 中位
# ratio 0.171）；整包 26 MB 级发布上比例判据先于本判据生效，本判据主要
# 兜住小体积产物「比例达标但省不了多少」的情形。
MIN_SAVED_BYTES = 4 * 1024 * 1024

EXIT_OK = 0
EXIT_ENV_ERROR = 1
EXIT_HONEST_SKIP = 3
EXIT_UNEXPLAINED = 4

# 诚实跳过原因（可落通道 channelHealth.skipReason —— 门禁视为「已解释降级」）
REASON_RATIO = "ratio-over-gate"
REASON_SAVED_BYTES = "saved-bytes-below-min"
REASON_NO_BASELINE = "no-previous-baseline"
# 未解释失败原因（不落 skipReason —— 门禁红灯）
REASON_BASE_UNAVAILABLE = "base-apk-unavailable"
REASON_BASE_DIGEST_MISMATCH = "base-digest-mismatch"
REASON_TRANSIENT = "transient-fetch-failed"
REASON_ENCODE_FAILED = "encode-failed"
REASON_SELF_VERIFY_FAILED = "self-verify-failed"

HONEST_REASONS = frozenset({REASON_RATIO, REASON_SAVED_BYTES, REASON_NO_BASELINE})

# --skip-reason-out 路径（main() 注入；skip() 写结构化 JSON 供 delta_legs /
# publish_release 消费 —— 发布日志不再只有一行人话）。
_SKIP_REASON_OUT: str | None = None
_TARGET_SIZE = 0


def die(msg: str, code: int = 1) -> None:
    print(f"[make_vcdiff] ✗ {msg}", file=sys.stderr)
    sys.exit(code)


def size_gate(
    patch_size: int,
    target_size: int,
    max_ratio: float = DEFAULT_MAX_RATIO,
    min_saved_bytes: int = MIN_SAVED_BYTES,
) -> tuple[bool, str | None]:
    """体积门禁双判据（FR-004）：ratio ≤ max_ratio ∧ savedBytes ≥ min_saved_bytes。

    返回 (通过?, 未过原因)。纯函数 —— validate_patch_channel.py 夹具校验与
    --self-test 共用同一实现（阈值单点定义于此，调用方镜像引用不复制）。
    """
    if target_size <= 0:
        return False, REASON_RATIO
    if patch_size > max_ratio * target_size:
        return False, REASON_RATIO
    if target_size - patch_size < min_saved_bytes:
        return False, REASON_SAVED_BYTES
    return True, None


def classify_base_error(exc: BaseException) -> str:
    """基 APK 获取失败的归因：瞬时（可重试）/ 资产不可得（确定性）。

    403 / 429 / 5xx / 超时 / 连接失败 → 瞬时（exit 4，调用方重试一次）；
    404 / Release 无 .apk 资产 → 资产不可得（确定性，但不属于「门禁诚实
    跳过」—— 发布仓资产缺失是通道完整性问题，门禁应红灯而非放行）。
    """
    if isinstance(exc, urllib.error.HTTPError):
        return REASON_BASE_UNAVAILABLE if exc.code == 404 else REASON_TRANSIENT
    if isinstance(exc, (urllib.error.URLError, TimeoutError, OSError)):
        return REASON_TRANSIENT
    return REASON_BASE_UNAVAILABLE


def write_skip_reason(reason: str, detail: str, **extra) -> None:
    """结构化 skipReason（JSON 单行）：--skip-reason-out 文件 + stdout 机读行。"""
    import time

    payload = {
        "schema": "abyss-delta-skip-v1",
        "reason": reason,
        "honest": reason in HONEST_REASONS,
        "detail": detail,
        "targetSizeBytes": _TARGET_SIZE,
        "generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
    }
    payload.update(extra)
    line = json.dumps(payload, ensure_ascii=False)
    print(f"[make_vcdiff] SKIP-REASON {line}")
    if _SKIP_REASON_OUT:
        Path(_SKIP_REASON_OUT).parent.mkdir(parents=True, exist_ok=True)
        Path(_SKIP_REASON_OUT).write_text(line + "\n", encoding="utf-8")


def skip(msg: str, reason: str, code: int = EXIT_HONEST_SKIP, **extra) -> None:
    """差分未产出：诚实跳过（exit 3）或未解释失败（exit 4）—— 整包发布不受影响。

    [reason] 取 REASON_* 常量；只有 HONEST_REASONS 内的原因才会被发布侧登记为
    channelHealth.skipReason，其余原因由发布后可达性门禁红灯接管。
    """
    print(f"[make_vcdiff] ⏭ {msg}", file=sys.stderr if code != EXIT_HONEST_SKIP else sys.stdout)
    write_skip_reason(reason, msg, **extra)
    sys.exit(code)


def sha256_of(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def chunk_digests(path: str, chunk_size: int) -> list[str]:
    """按 chunk_size 切片逐段 SHA-256（N-UPD-004 §5.5 分片摘要，进已验签清单）。"""
    digests: list[str] = []
    with open(path, "rb") as f:
        while True:
            blob = f.read(chunk_size)
            if not blob:
                break
            digests.append(hashlib.sha256(blob).hexdigest())
    return digests


def ensure_xdelta3() -> str:
    which = shutil.which("xdelta3")
    if not which:
        die("xdelta3 不可用 —— 发布流水线需先安装（workflow 已带 apt-get install xdelta3）")
    return which


def api_json(path: str, token: str) -> dict:
    req = urllib.request.Request(f"{API}{path}")
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Accept", "application/vnd.github+json")
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.loads(resp.read().decode())


def download_asset_bytes(asset_api_url: str, token: str) -> bytes:
    req = urllib.request.Request(asset_api_url)
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Accept", "application/octet-stream")
    with urllib.request.urlopen(req, timeout=300) as resp:
        return resp.read()


def fetch_prev_base_apk(repo: str, prev_tag: str, token: str, out: Path) -> str:
    """按 tag 取上一版 Release 的首个 .apk 资产（已发布资产，绝不现场重建）。"""
    release = api_json(f"/repos/{repo}/releases/tags/{prev_tag}", token)
    assets = [a for a in release.get("assets", []) if a["name"].endswith(".apk")]
    if not assets:
        raise RuntimeError(f"{repo} {prev_tag} 无 .apk 资产")
    payload = download_asset_bytes(assets[0]["url"], token)
    out.write_bytes(payload)
    return sha256_of(str(out))


def run_xdelta3_encode(xdelta3: str, base: str, target: str, out: str) -> None:
    """-S lzma：与 VcdiffDecoderTest 夹具（Ubuntu 发行版 CI 默认行为）同工艺。"""
    proc = subprocess.run(
        [xdelta3, "-e", "-S", "lzma", "-s", base, target, out],
        capture_output=True, text=True, timeout=600,
    )
    if proc.returncode != 0 or not os.path.isfile(out) or os.path.getsize(out) == 0:
        raise RuntimeError(f"xdelta3 编码失败（exit {proc.returncode}）：{proc.stderr.strip()[:300]}")


def run_xdelta3_decode(xdelta3: str, base: str, patch: str, out: str) -> None:
    """自验（§5.1 步骤 3）：参考实现解码回读，产物必须逐字节等于目标 APK。"""
    proc = subprocess.run(
        [xdelta3, "-d", "-s", base, patch, out],
        capture_output=True, text=True, timeout=600,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"xdelta3 解码自验失败（exit {proc.returncode}）：{proc.stderr.strip()[:300]}")


def main() -> None:
    parser = argparse.ArgumentParser(description="N-UPD-004 vcdiff 差分包生成器")
    parser.add_argument("--target", required=True, help="本次 release APK 路径")
    parser.add_argument("--from-tag", required=True, help="基版本 tag（如 v0.11.48）")
    parser.add_argument("--to-tag", required=True, help="目标版本 tag（如 v0.11.49）")
    parser.add_argument("--out", required=True, help="差分产物输出路径（.vcdiff）")
    parser.add_argument("--meta-out", required=True, help="元数据 JSON 输出路径")
    parser.add_argument("--base", default=None, help="本地基 APK 路径（缺省 = 从发布仓下载）")
    parser.add_argument("--base-sha256", default=None, help="基 APK 期望摘要（通道 version.json.download.sha256）")
    parser.add_argument("--repo", default=DEFAULT_REPO)
    parser.add_argument("--token", default=os.environ.get("RELEASE_TOKEN", ""))
    parser.add_argument("--max-ratio", type=float, default=DEFAULT_MAX_RATIO)
    parser.add_argument("--min-saved-bytes", type=int, default=MIN_SAVED_BYTES,
                        help="FR-004 第二判据：补丁至少省下的字节数（默认 MIN_SAVED_BYTES）")
    parser.add_argument("--chunk-size", type=int, default=DEFAULT_CHUNK_SIZE)
    parser.add_argument("--skip-reason-out", default=None,
                        help="结构化 skipReason JSON 输出路径（delta_legs.py 消费；"
                             "缺省只打印机读行 [make_vcdiff] SKIP-REASON {json}）")
    args = parser.parse_args()

    if not os.path.isfile(args.target):
        die(f"目标 APK 不存在：{args.target}")
    xdelta3 = ensure_xdelta3()

    target_sha = sha256_of(args.target)
    target_size = os.path.getsize(args.target)
    global _SKIP_REASON_OUT, _TARGET_SIZE
    _SKIP_REASON_OUT = args.skip_reason_out
    _TARGET_SIZE = target_size

    def drop_output() -> None:
        """未产出的差分绝不留半成品（防下游误把被拒的补丁当资产上传）。"""
        run = Path(args.out)
        if run.is_file():
            run.unlink()

    # ── 1. 基 APK（已发布资产 + 摘要门禁）────────────────────────────
    tmpdir = Path(tempfile.mkdtemp(prefix="abyss-vcdiff-"))
    try:
        if args.base:
            base_path = args.base
            if not os.path.isfile(base_path):
                die(f"基 APK 不存在：{base_path}")
            base_sha = sha256_of(base_path)
        else:
            if not args.token:
                die("远程取基包需要 RELEASE_TOKEN（或改用 --base 本地基）")
            base_path = str(tmpdir / f"base-{args.from_tag}.apk")
            try:
                base_sha = fetch_prev_base_apk(args.repo, args.from_tag, args.token, Path(base_path))
            except Exception as e:  # noqa: BLE001
                reason = classify_base_error(e)
                skip(
                    f"基 APK 获取失败（{args.from_tag}）：{e}",
                    reason=reason,
                    code=EXIT_UNEXPLAINED,
                    fromTag=args.from_tag,
                    toTag=args.to_tag,
                )
                return
        if args.base_sha256 and base_sha != args.base_sha256.lower():
            # 发布仓资产字节 ≠ 通道登记摘要：通道完整性问题（非门禁裁决），
            # 不登记为诚实跳过 —— 发布后可达性门禁必须红灯。
            skip(
                f"基 APK 摘要与通道不符（实际 {base_sha[:12]}… ≠ 期望 {args.base_sha256[:12]}…）"
                "—— NB-24：绝不基于未确认基线发差分",
                reason=REASON_BASE_DIGEST_MISMATCH,
                code=EXIT_UNEXPLAINED,
                fromTag=args.from_tag,
                toTag=args.to_tag,
            )
            return

        # ── 2. 编码 + 自验 ─────────────────────────────────────────
        out_dir = Path(args.out).parent
        out_dir.mkdir(parents=True, exist_ok=True)
        try:
            run_xdelta3_encode(xdelta3, base_path, args.target, args.out)
            decoded = str(tmpdir / "decoded.apk")
            run_xdelta3_decode(xdelta3, base_path, args.out, decoded)
        except Exception as e:  # noqa: BLE001
            drop_output()
            skip(
                f"差分生成/自验失败：{e}",
                reason=REASON_ENCODE_FAILED,
                code=EXIT_UNEXPLAINED,
                fromTag=args.from_tag,
                toTag=args.to_tag,
            )
            return
        if sha256_of(decoded) != target_sha:
            drop_output()
            skip(
                "自验产物摘要 ≠ 目标 APK 摘要 —— 拒绝该差分包",
                reason=REASON_SELF_VERIFY_FAILED,
                code=EXIT_UNEXPLAINED,
                fromTag=args.from_tag,
                toTag=args.to_tag,
            )
            return

        # ── 3. 体积门禁（FR-004 双判据）────────────────────────────
        patch_size = os.path.getsize(args.out)
        patch_sha = sha256_of(args.out)
        passed, gate_reason = size_gate(patch_size, target_size, args.max_ratio, args.min_saved_bytes)
        if not passed:
            drop_output()
            if gate_reason == REASON_RATIO:
                detail = (
                    f"体积门禁未过：差分 {patch_size} B > {args.max_ratio:.0%} × 整包 "
                    f"{target_size} B —— 只发整包（D_ratio 诚实回退）"
                )
            else:
                detail = (
                    f"省流判据未过：整包 {target_size} B − 差分 {patch_size} B = "
                    f"{target_size - patch_size} B < {args.min_saved_bytes} B —— 只发整包"
                )
            skip(
                detail,
                reason=gate_reason,
                fromTag=args.from_tag,
                toTag=args.to_tag,
                patchSizeBytes=patch_size,
                ratio=round(patch_size / target_size, 4) if target_size else None,
                savedBytes=target_size - patch_size,
            )
            return

        # ── 4. 元数据（含分片摘要，进已验签清单）────────────────────
        meta = {
            "schema": "abyss-patch-asset-v1",
            "fromTag": args.from_tag,
            "toTag": args.to_tag,
            "url": None,  # 由 publish_release.py 上传后回填资产 URL
            "sizeBytes": patch_size,
            "sha256": patch_sha,
            "baseSha256": base_sha,
            "targetSha256": target_sha,
            "targetSizeBytes": target_size,
            "compression": "xdelta3-lzma",
            "chunkSize": args.chunk_size,
            "chunkSha256s": chunk_digests(args.out, args.chunk_size),
        }
        Path(args.meta_out).parent.mkdir(parents=True, exist_ok=True)
        Path(args.meta_out).write_text(
            json.dumps(meta, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
        )
        print(f"[make_vcdiff] ✓ 差分就绪：{args.from_tag} → {args.to_tag}")
        print(
            f"[make_vcdiff]   patch {patch_size} B / target {target_size} B "
            f"= {patch_size / target_size:.1%}（门禁 ≤ {args.max_ratio:.0%}，"
            f"省流 ≥ {args.min_saved_bytes} B）"
        )
        print(f"[make_vcdiff]   sha256={patch_sha}  meta → {args.meta_out}")
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)


def self_test() -> int:
    """门禁纯函数自测（--self-test，零 xdelta3 / 零网络；自动纳入 local_gate [7] 基线）。"""
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    mib = 1024 * 1024
    # AC-003：ratio 0.45 且省流 3 MiB 被拒；ratio 0.412 且省流 15 MiB 通过。
    check("比例超限被拒（ratio 0.608，v0.12.138 实测形态）",
          size_gate(15_879_054, 26_102_006) == (False, REASON_RATIO))
    check("比例达标（0.486）但省流 3.6 MiB < 4 MiB 被拒",
          size_gate(3_400_000, 7_000_000) == (False, REASON_SAVED_BYTES))
    check("比例 0.412 且省流 15 MiB 通过", size_gate(0.412 * 26_102_006, 26_102_006)[0])
    check("比例恰好等于阈值通过（≤ 语义）", size_gate(5 * mib, 10 * mib, 0.5, 0)[0])
    check("比例超出 1 字节被拒", size_gate(5 * mib + 1, 10 * mib, 0.5, 0) == (False, REASON_RATIO))
    check("整包体积为 0 视为不通过（防除零 / 空产物）", size_gate(1, 0) == (False, REASON_RATIO))
    check("阈值单点：默认参数即模块常量",
          size_gate(1, 10**9) == size_gate(1, 10**9, DEFAULT_MAX_RATIO, MIN_SAVED_BYTES))

    # 基包失败归因：403/429/5xx/网络 → 瞬时；404 / 无资产 → 不可得（均非诚实跳过）。
    import urllib.error

    def http_err(code: int) -> urllib.error.HTTPError:
        return urllib.error.HTTPError("https://api.github.com/x", code, "err", {}, None)

    check("HTTP 403 → 瞬时（exit 4，可重试）", classify_base_error(http_err(403)) == REASON_TRANSIENT)
    check("HTTP 502 → 瞬时", classify_base_error(http_err(502)) == REASON_TRANSIENT)
    check("HTTP 404 → 资产不可得", classify_base_error(http_err(404)) == REASON_BASE_UNAVAILABLE)
    check("连接超时 → 瞬时", classify_base_error(TimeoutError("timed out")) == REASON_TRANSIENT)
    check("URLError → 瞬时",
          classify_base_error(urllib.error.URLError("connection reset")) == REASON_TRANSIENT)
    check("Release 无 .apk 资产 → 资产不可得",
          classify_base_error(RuntimeError("repo tag 无 .apk 资产")) == REASON_BASE_UNAVAILABLE)
    check("诚实原因集不含任何未解释失败",
          not (HONEST_REASONS & {REASON_TRANSIENT, REASON_BASE_UNAVAILABLE,
                                 REASON_BASE_DIGEST_MISMATCH, REASON_ENCODE_FAILED,
                                 REASON_SELF_VERIFY_FAILED}))
    check("瞬时失败与诚实跳过退出码可区分", EXIT_UNEXPLAINED != EXIT_HONEST_SKIP)

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— make_vcdiff 门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ make_vcdiff 体积门禁 / 失败归因夹具全部符合预期")
    return 0


if __name__ == "__main__":
    if "--self-test" in sys.argv[1:]:
        sys.exit(self_test())
    main()
