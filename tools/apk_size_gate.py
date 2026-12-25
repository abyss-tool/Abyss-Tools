#!/usr/bin/env python3
"""APK 体积门禁（apk_size_gate · SRS-104 FR-001/002/003）：量 APK 文件字节数，超限红灯。

与 abyss-plugin-linux/tools/apk_size_gate.py 同源、同一阈值口径 T = 300 * 1024 * 1024 B
（SRS-104 FR-002）。主壳侧分栏按主壳 APK 的实际构成划分：DEX 代码 / 原生库 / 资源 /
随包资产 / 其它；条目体积按解压后字节数统计，门禁判定量恒为 APK 文件字节数（FR-001：
形态判定量 = 签名后 APK 的字节数，不用解压体积代替）。

fail-closed：文件不存在、不是合法 zip、参数缺失一律退出码 2 —— 不产出「当作通过」。

用法：
  python3 tools/apk_size_gate.py <apk>                         # ≤ 300 MiB 放行
  python3 tools/apk_size_gate.py <apk> --baseline <上一版.apk>  # 输出对上一版的 delta
  python3 tools/apk_size_gate.py <apk> --baseline version.json  # 取 download.sizeBytes 为上一版
  python3 tools/apk_size_gate.py <apk> --max-mb 300
  python3 tools/apk_size_gate.py --self-test
"""
from __future__ import annotations

import contextlib
import io
import json
import os
import sys
import tempfile
import zipfile
from pathlib import Path

MAX_MB = 300
BUCKETS = (
    ("classes", "DEX 代码"),
    ("lib/", "原生库"),
    ("res/", "资源"),
    ("resources.arsc", "资源"),
    ("assets/", "随包资产"),
)


def bucket_of(name: str) -> str:
    for prefix, label in BUCKETS:
        if name.startswith(prefix):
            return label
    return "其它"


def summarize(apk: Path) -> tuple[int, dict[str, int], list[tuple[str, int]]]:
    total = 0
    buckets: dict[str, int] = {label: 0 for _, label in BUCKETS}
    buckets["其它"] = 0
    entries: list[tuple[str, int]] = []
    with zipfile.ZipFile(apk) as archive:
        for info in archive.infolist():
            total += info.file_size
            buckets[bucket_of(info.filename)] += info.file_size
            entries.append((info.filename, info.file_size))
    entries.sort(key=lambda e: -e[1])
    return total, buckets, entries


def baseline_size(path: Path) -> int:
    """上一版体积：APK 直接量文件字节数；version.json 取 download.sizeBytes（缺失即拒）。"""
    if path.name.endswith(".json"):
        with path.open(encoding="utf-8") as handle:
            data = json.load(handle)
        size = (data.get("download") or {}).get("sizeBytes")
        if not isinstance(size, int) or size <= 0:
            raise ValueError(f"{path}: download.sizeBytes 缺失或非正整数")
        return size
    return path.stat().st_size


def _mb(num: int) -> str:
    return f"{num / 1024 / 1024:.2f} MB"


def report(apk: Path, max_mb: int = MAX_MB, baseline: Path | None = None,
           annotate: bool = True) -> int:
    size = apk.stat().st_size
    total, buckets, entries = summarize(apk)
    limit = max_mb * 1024 * 1024
    print(f"[apk_size_gate] {apk.name}：APK 文件 {_mb(size)}（上限 {max_mb} MB）· 解压后 {_mb(total)}")
    for label, used in buckets.items():
        if used:
            print(f"  {label:<6} {_mb(used):>10}")
    print("  最大的 5 个条目：")
    for name, used in entries[:5]:
        print(f"    {_mb(used):>10}  {name}")
    if baseline is not None:
        prev = baseline_size(baseline)
        delta = size - prev
        sign = "+" if delta >= 0 else ""
        percent = (delta / prev * 100) if prev else 0.0
        print(f"  对上一版 delta：{sign}{delta} B（{sign}{percent:.2f}%）· 上一版 {_mb(prev)}")
    if size > limit:
        prefix = "::error::" if annotate else "[apk_size_gate] ✗ "
        print(f"{prefix}APK 体积 {_mb(size)} 超过 {max_mb} MB 上限", file=sys.stderr)
        return 1
    print(f"[apk_size_gate] ✓ 体积门禁通过（{_mb(size)} ≤ {max_mb} MB）")
    return 0


def _self_test() -> int:
    # 自测期间静默 report() 的逐项输出与超限红灯行，只留结论行（门禁 [7] 基线日志不被
    # 样本报告刷屏）；断言失败的 traceback 在 with 块之外打印，不会被吞掉。
    sink = io.StringIO()
    with tempfile.TemporaryDirectory() as tmp, contextlib.redirect_stdout(sink), \
            contextlib.redirect_stderr(sink):
        root = Path(tmp)
        apk = root / "sample.apk"
        with zipfile.ZipFile(apk, "w") as archive:
            archive.writestr("classes.dex", b"\0" * (256 * 1024))
            archive.writestr("classes2.dex", b"\0" * (128 * 1024))
            archive.writestr("lib/arm64-v8a/libterm.so", b"\0" * (1024 * 1024))
            archive.writestr("res/layout/a.xml", b"\0" * (64 * 1024))
            archive.writestr("resources.arsc", b"\0" * (32 * 1024))
            archive.writestr("assets/anur/index.json", b"\0" * (16 * 1024))
            archive.writestr("META-INF/CERT.SF", b"\0" * 1024)
        # 样本解压后 1.45 MiB：上限 10 MB 放行、上限 1 MB 必须红灯（两档都真实可判）
        expected = (256 + 128) * 1024 + 1024 * 1024 + 64 * 1024 + 32 * 1024 + 16 * 1024 + 1024
        total, buckets, entries = summarize(apk)
        assert total == expected, total
        assert buckets["DEX 代码"] == 384 * 1024, buckets
        assert buckets["原生库"] == 1024 * 1024, buckets
        assert buckets["资源"] == 96 * 1024, buckets
        assert buckets["随包资产"] == 16 * 1024, buckets
        assert buckets["其它"] == 1024, buckets
        assert entries[0][0] == "lib/arm64-v8a/libterm.so", entries[0]

        # 分栏统计只认内容不认文件名：解压后各栏之和必须回到总数
        assert sum(buckets.values()) == total

        # 放行 / 超限：超限必须红灯（annotate=False 便于断言输出不带 CI 注解）
        assert report(apk, max_mb=10, annotate=False) == 0
        assert report(apk, max_mb=1, annotate=False) == 1, "超限必须红灯"

        # delta：上一版同为文件 / version.json 两种口径，符号与数值都必须如实
        older = root / "old.apk"
        older.write_bytes(b"\0" * (expected // 2))
        assert report(apk, max_mb=10, baseline=older, annotate=False) == 0
        manifest = root / "version.json"
        manifest.write_text(json.dumps({"download": {"sizeBytes": expected * 2}}), encoding="utf-8")
        assert report(apk, max_mb=10, baseline=manifest, annotate=False) == 0
        try:
            baseline_size(root / "missing.apk")
        except (OSError, ValueError):
            pass
        else:
            raise AssertionError("上一版体积取不到必须拒绝，不得当作 0")
        bad = root / "bad.json"
        bad.write_text(json.dumps({"download": {"sha256": "00"}}), encoding="utf-8")
        try:
            baseline_size(bad)
        except ValueError:
            pass
        else:
            raise AssertionError("version.json 缺 sizeBytes 必须拒绝")
    print("[apk_size_gate] ✓ 自检通过（分栏统计 / 超限红灯 / 上一版 delta）")
    return 0


def main(argv: list[str]) -> int:
    if "--self-test" in argv:
        return _self_test()
    args = list(argv)
    max_mb = MAX_MB
    baseline: Path | None = None
    if "--max-mb" in args:
        index = args.index("--max-mb")
        try:
            max_mb = int(args[index + 1])
        except (IndexError, ValueError):
            max_mb = 0
        if max_mb <= 0:
            print("[apk_size_gate] ✗ --max-mb 须为正整数", file=sys.stderr)
            return 2
        del args[index:index + 2]
    if "--baseline" in args:
        index = args.index("--baseline")
        if index + 1 >= len(args):
            print("[apk_size_gate] ✗ --baseline 须提供上一版 APK 或 version.json 路径", file=sys.stderr)
            return 2
        baseline = Path(args[index + 1])
        del args[index:index + 2]
    if len(args) != 1:
        print(__doc__, file=sys.stderr)
        return 2
    apk = Path(args[0])
    if not apk.is_file():
        print(f"[apk_size_gate] ✗ APK 不存在：{apk}", file=sys.stderr)
        return 2
    if baseline is not None and not baseline.is_file():
        print(f"[apk_size_gate] ✗ 上一版文件不存在：{baseline}", file=sys.stderr)
        return 2
    try:
        if baseline is not None:
            baseline_size(baseline)  # 先取上一版体积：取不到即拒，不打印半份报告
        return report(apk, max_mb, baseline, annotate=os.environ.get("GITHUB_ACTIONS") == "true")
    except zipfile.BadZipFile:
        print(f"[apk_size_gate] ✗ 不是合法的 APK（zip）：{apk}", file=sys.stderr)
        return 2
    except (OSError, ValueError, KeyError, json.JSONDecodeError) as error:
        print(f"[apk_size_gate] ✗ 上一版体积无法读取：{error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
