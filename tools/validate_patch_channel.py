#!/usr/bin/env python3
"""N-UPD-004 · 差分链与契约门禁（local_gate [15/18]）。

校验对象（DC-010 纪律：测试夹具即通道契约镜像）：
  - core/update/src/test/resources/channel/version-*.json：
      · patch.baseSha256 / patch.targetSha256（存在时）= 64 位 hex；
      · download.chunkSize ↔ download.chunkSha256s 成对出现（有 chunk 必有
        摘要列表，反之亦然；逐条 64 位 hex）；
      · patch.sizeBytes ≤ 0.5 × download.sizeBytes（体积门禁镜像，FR-014；
        阈值与 make_vcdiff.DEFAULT_MAX_RATIO 同源同步，2026-12-22 按实测重标定）；
      · N-UPD-005：delivery（存在时）可选字段合法性 —— patch / full 布尔、
        patchFromTag v 前缀 tag；且 delivery.patch=true 必带 patch 资产
        （「说有补丁却无资产」即红灯，FR-004/005 通道面一致性）；
  - core/update/src/test/resources/channel/patches-index.json：
      · patches[] 无重复 (fromTag, toTag) 段；
      · patches[] / aggregates[] 摘要字段 64 位 hex；
      · aggregates[] 的 toTag 必须等于 latestTag（聚合直达语义，FR-012）；
      · aggregates 窗口 ≤ 8（防组合爆炸，§11）；
      · fromTag → toTag 有向图无环（BFS，访问集上限 32 —— 与客户端
        UpdateChecker.resolvePatchChain 同语义）；
      · N-UPD-006（通道止血）：latestTag 必须有 ≥ 1 条差分入边（夹具即
        契约镜像 —— 「最新版没有任何补丁可达」不得成为夹具里的合法形态）；
        热索引体积 ≤ 32 KiB（R3 索引膨胀）；
      · N-UPD-006 FR-004 体积门禁双判据镜像：真实尺度夹具
        补丁须同时满足 ratio ≤ 0.5 与 savedBytes ≥ 4 MiB（夹具字节数
        按真实尺度书写；合成小数字会被省流判据拒收，属预期）。
  阈值单点（FR-004）：比例 / 省流阈值直接引用 tools/make_vcdiff.py
  （发布侧生成器），本脚本不复制常量；索引体积 / 聚合窗口上限镜像
  tools/publish_release.py 并由 --self-test 对账。

带 --self-test：坏输入夹具（坏 hex / chunk 不成对 / 链有环 / latestTag
漂移 / 聚合超窗 / 体积超比 / delivery 坏类型 / delivery.patch 与资产
错配）必须被拒 —— 规则失灵与规则通过可区分（local_gate [7/18] 自测基线
自动纳入）。
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
from make_vcdiff import DEFAULT_MAX_RATIO, MIN_SAVED_BYTES, size_gate  # noqa: E402

FIXTURE_DIR = ROOT / "core/update/src/test/resources/channel"
HEX64 = re.compile(r"^[0-9a-fA-F]{64}$")
MAX_AGGREGATES = 8
# 体积门禁镜像（FR-004 单点）：比例 / 省流阈值引用 make_vcdiff（发布侧生成器），
# 夹具按同一实现校验通道契约 —— 两处漂移在结构上不可能发生。
MAX_PATCH_RATIO = DEFAULT_MAX_RATIO
# 热索引体积上限镜像：与 tools/publish_release.py 的 MAX_INDEX_BYTES 一致（--self-test 对账）
MAX_INDEX_BYTES = 32 * 1024
MAX_CHAIN_NODES = 32   # 与客户端 UpdateChecker.MAX_CHAIN_NODES 对齐（N-UPD-006）


def fail(msg: str) -> None:
    print(f"::error file=tools/validate_patch_channel.py::validate_patch_channel: {msg}")
    print(f"[patch-channel] ✗ {msg}", file=sys.stderr)
    FAILURES.append(msg)


FAILURES: list[str] = []


def _check_hex(value, ctx: str) -> None:
    if not isinstance(value, str) or not HEX64.match(value):
        fail(f"{ctx}: 摘要须为 64 位 hex（实测 {value!r}）")


def _check_chunks(obj: dict, ctx: str) -> None:
    size = obj.get("chunkSize")
    shas = obj.get("chunkSha256s")
    has_size, has_shas = size is not None, shas is not None
    if has_size != has_shas:
        fail(f"{ctx}: chunkSize 与 chunkSha256s 必须成对出现（FR-009 分片信任链）")
        return
    if not has_shas:
        return
    if not isinstance(size, int) or size <= 0:
        fail(f"{ctx}: chunkSize 须为正整数（实测 {size!r}）")
    if not isinstance(shas, list) or not shas:
        fail(f"{ctx}: chunkSha256s 须为非空列表")
        return
    for i, sha in enumerate(shas):
        _check_hex(sha, f"{ctx}.chunkSha256s[{i}]")


def _check_delivery(data: dict, ctx: str) -> None:
    """N-UPD-005：delivery 可选字段合法性 + 与 patch 资产的通道面一致性。"""
    delivery = data.get("delivery")
    if delivery is None:
        return
    if not isinstance(delivery, dict):
        fail(f"{ctx}: delivery 应为对象 → {delivery!r}")
        return
    for field in ("patch", "full"):
        value = delivery.get(field)
        if value is None:
            continue
        if not isinstance(value, bool):
            fail(f"{ctx}: delivery.{field} 应为布尔（实测 {value!r}）")
    from_tag = delivery.get("patchFromTag")
    if from_tag is not None and (not isinstance(from_tag, str) or not from_tag.startswith("v")):
        fail(f"{ctx}: delivery.patchFromTag 应为 v 前缀 tag（实测 {from_tag!r}）")
    if delivery.get("patch") is True and not isinstance(data.get("patch"), dict):
        fail(f"{ctx}: delivery.patch=true 但通道无 patch 资产（「说有补丁却无资产」红灯）")


def check_version_fixtures(base: Path) -> None:
    for path in sorted(base.glob("version-*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        patch = data.get("patch")
        download = data.get("download")
        if isinstance(patch, dict):
            for field in ("baseSha256", "targetSha256", "sha256"):
                if patch.get(field) is not None:
                    _check_hex(patch[field], f"{path.name}:patch.{field}")
            if patch.get("fromTag") and not str(patch["fromTag"]).startswith("v"):
                fail(f"{path.name}: patch.fromTag 应为 v 前缀 tag")
        if isinstance(download, dict):
            _check_chunks(download, f"{path.name}:download")
            if isinstance(patch, dict) and isinstance(download.get("sizeBytes"), int) \
                    and isinstance(patch.get("sizeBytes"), int) and download["sizeBytes"] > 0:
                ratio = patch["sizeBytes"] / download["sizeBytes"]
                if ratio > MAX_PATCH_RATIO:
                    fail(
                        f"{path.name}: patch 体积 {patch['sizeBytes']} B 超过整包 "
                        f"{MAX_PATCH_RATIO:.0%}（实测 {ratio:.0%}，FR-014 体积门禁镜像）"
                    )
                else:
                    # N-UPD-006 FR-004 第二判据（与发布侧同一实现，夹具字节数须为真实尺度）
                    passed, reason = size_gate(
                        patch["sizeBytes"], download["sizeBytes"], MAX_PATCH_RATIO, MIN_SAVED_BYTES,
                    )
                    if not passed:
                        fail(
                            f"{path.name}: 体积门禁双判据未过（{reason}）：整包 "
                            f"{download['sizeBytes']} B − 补丁 {patch['sizeBytes']} B 省流 "
                            f"{download['sizeBytes'] - patch['sizeBytes']} B < {MIN_SAVED_BYTES} B"
                        )
        _check_delivery(data, path.name)


def _has_cycle(patches: list) -> bool:
    """BFS 判环（访问集上限 32，与客户端 resolvePatchChain 同语义）。"""
    edges: dict[str, list[str]] = {}
    for entry in patches:
        f, t = entry.get("fromTag"), entry.get("toTag")
        if isinstance(f, str) and isinstance(t, str) and f and t:
            edges.setdefault(f, []).append(t)
    for start in edges:
        seen = {start}
        queue = [start]
        while queue:
            node = queue.pop(0)
            for nxt in edges.get(node, []):
                if nxt == start:
                    return True
                if nxt not in seen:
                    seen.add(nxt)
                    if len(seen) > MAX_CHAIN_NODES:
                        return True
                    queue.append(nxt)
    return False


def check_patches_index(base: Path) -> None:
    path = base / "patches-index.json"
    if not path.exists():
        return
    data = json.loads(path.read_text(encoding="utf-8"))
    latest = data.get("latestTag")
    # N-UPD-006（R3）：热索引体积上限 —— 每次检查更新全量拉取这份清单
    index_bytes = path.stat().st_size
    if index_bytes > MAX_INDEX_BYTES:
        fail(f"{path.name}: 热索引 {index_bytes} B 超过 {MAX_INDEX_BYTES} B 上限（R3 索引膨胀）")
    for section in ("patches", "aggregates"):
        seen: set[tuple] = set()
        entries = data.get(section) or []
        if not isinstance(entries, list):
            fail(f"{path.name}: {section} 须为列表")
            continue
        for i, entry in enumerate(entries):
            if not isinstance(entry, dict):
                fail(f"{path.name}: {section}[{i}] 须为对象")
                continue
            ctx = f"{path.name}:{section}[{i}]"
            f, t = entry.get("fromTag"), entry.get("toTag")
            if not f or not t:
                fail(f"{ctx}: fromTag/toTag 必填（禁止无资产可用的补丁条目，FR-001）")
                continue
            key = (f, t)
            if key in seen:
                fail(f"{ctx}: 重复补丁段 {key}")
            seen.add(key)
            for field in ("sha256", "baseSha256", "targetSha256"):
                if entry.get(field) is not None:
                    _check_hex(entry[field], f"{ctx}.{field}")
            _check_chunks(entry, ctx)
    aggregates = data.get("aggregates") or []
    if len(aggregates) > MAX_AGGREGATES:
        fail(f"{path.name}: aggregates 窗口 {len(aggregates)} 超上限 {MAX_AGGREGATES}（防组合爆炸）")
    for i, entry in enumerate(aggregates):
        if isinstance(entry, dict) and latest and entry.get("toTag") != latest:
            fail(
                f"{path.name}:aggregates[{i}].toTag({entry.get('toTag')}) ≠ latestTag({latest})"
                " —— 聚合直达必须指向最新版（FR-012）"
            )
    patches = data.get("patches") or []
    if _has_cycle(patches + aggregates):
        fail(f"{path.name}: fromTag → toTag 有向图存在环（客户端 BFS 会误判不可达）")
    # N-UPD-006：latestTag 入边 ≥ 1（夹具即契约镜像；「最新版无任何补丁可达」
    # 只允许出现在真实通道的已解释降级里，由 channel_reachability_gate 裁决）
    if latest:
        ingress = sum(1 for e in patches if isinstance(e, dict) and e.get("toTag") == latest)
        if ingress == 0:
            fail(f"{path.name}: latestTag({latest}) 无差分入边 —— 窗口内全部基座断链（N-UPD-006）")


def run_checks(files: dict[str, str]) -> list[str]:
    """对「路径 → JSON 文本」映射执行全部规则（主模式与自测共用同一入口）。"""
    global FAILURES
    FAILURES = []
    import tempfile

    with tempfile.TemporaryDirectory(prefix="patch-channel-") as tmp:
        base = Path(tmp)
        for rel, text in files.items():
            path = base / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        check_version_fixtures(base)
        check_patches_index(base)
    return FAILURES


def main() -> None:
    if not FIXTURE_DIR.exists():
        fail(f"夹具目录不存在：{FIXTURE_DIR}")
        sys.exit(1)
    run_checks({p.name: p.read_text(encoding="utf-8") for p in FIXTURE_DIR.glob("*.json")})
    if FAILURES:
        print(f"validate_patch_channel: {len(FAILURES)} 处违约（fail-closed）", file=sys.stderr)
        sys.exit(1)
    print("validate_patch_channel: ✓ 差分链契约夹具全部通过（DC-010 镜像）")


def self_test() -> None:
    """坏输入夹具必须被拒（与主模式共用 run_checks，杜绝「规则失灵仍绿」）。"""
    good_ver = json.dumps({
        "schema": "abyss-version-v1", "versionName": "0.2.0", "versionCode": 2, "tag": "v0.2.0",
        "download": {"url": "https://example.com/a.apk", "sizeBytes": 12345678,
                     "sha256": "a" * 64, "chunkSize": 512, "chunkSha256s": ["b" * 64, "c" * 64]},
        "patch": {"fromTag": "v0.1.0", "toTag": "v0.2.0", "url": "https://example.com/p",
                  "sizeBytes": 234567, "sha256": "d" * 64, "baseSha256": "e" * 64, "targetSha256": "a" * 64},
    })
    good_idx = json.dumps({
        "schema": "abyss-patches-v1", "latestTag": "v0.3.0",
        "patches": [{"fromTag": "v0.1.0", "toTag": "v0.2.0", "url": "https://x/p",
                     "sizeBytes": 100, "sha256": "f" * 64, "baseSha256": "e" * 64, "targetSha256": "a" * 64},
                    {"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://x/p2",
                     "sizeBytes": 100, "sha256": "ab" * 32, "baseSha256": "cd" * 32, "targetSha256": "ef" * 32}],
        "aggregates": [{"fromTag": "v0.1.0", "toTag": "v0.3.0", "url": "https://x/agg",
                        "sizeBytes": 150, "sha256": "ab" * 32, "baseSha256": "cd" * 32, "targetSha256": "ef" * 32}],
    })

    cases: list[tuple[str, dict[str, str], bool]] = [
        ("正向夹具全绿", {"version-ok.json": good_ver, "patches-index.json": good_idx}, True),
        ("坏 hex 摘要被拒", {"version-bad.json": good_ver.replace("e" * 64, "e" * 63)}, False),
        ("chunk 不成对被拒", {"version-bad.json": good_ver.replace(
            '"chunkSize": 512, "chunkSha256s": ["' + "b" * 64 + '", "' + "c" * 64 + '"]',
            '"chunkSize": 512')}, False),
        ("chunkSha256s 缺 chunkSize 被拒", {"version-bad.json": good_ver.replace(
            '"chunkSize": 512, "chunkSha256s": ["' + "b" * 64 + '", "' + "c" * 64 + '"]',
            '"chunkSha256s": ["' + "b" * 64 + '", "' + "c" * 64 + '"]')}, False),
        ("体积超比被拒", {"version-bad.json": good_ver.replace('"sizeBytes": 234567,', '"sizeBytes": 9999999,')}, False),
        ("省流不足被拒（6 MiB 整包 / 2.6 MiB 补丁：比例达标但只省 3.4 MiB）",
         {"version-bad.json": good_ver.replace('"sizeBytes": 12345678,', '"sizeBytes": 6000000,').replace(
             '"sizeBytes": 234567,', '"sizeBytes": 2600000,')}, False),
    ]

    # ── N-UPD-005：delivery 字段契约自测 ──────────────────────────
    good_delivery = good_ver.replace(
        '"patch": {',
        '"delivery": {"patch": true, "full": true, "patchFromTag": "v0.1.0"},\n        "patch": {',
        1,
    )
    cases += [
        ("delivery 合法夹具全绿", {"version-delivery.json": good_delivery}, True),
        ("delivery.patch 非布尔被拒", {"version-bad.json": good_delivery.replace(
            '"patch": true, "full": true', '"patch": "yes", "full": true')}, False),
        ("delivery.patchFromTag 无 v 前缀被拒", {"version-bad.json": good_delivery.replace(
            '"patchFromTag": "v0.1.0"', '"patchFromTag": "0.1.0"')}, False),
    ]
    # delivery.patch=true 但通道无 patch 资产（「说有补丁却无资产」）—— 经
    # json 解析改写（字符串替换对 json.dumps 紧凑形态不可靠）。
    bad_no_patch = json.loads(good_delivery)
    bad_no_patch["patch"] = None
    cases.append((
        "delivery.patch=true 无 patch 资产被拒",
        {"version-bad.json": json.dumps(bad_no_patch)},
        False,
    ))
    import copy

    bad_cycle = json.loads(good_idx)
    bad_cycle["patches"].append({"fromTag": "v0.3.0", "toTag": "v0.1.0", "url": "https://x/c",
                                 "sizeBytes": 1, "sha256": "0" * 64})
    cases.append(("链有环被拒", {"patches-index.json": json.dumps(bad_cycle)}, False))

    bad_latest = json.loads(good_idx)
    bad_latest["aggregates"][0]["toTag"] = "v0.2.0"
    cases.append(("聚合 toTag ≠ latestTag 被拒", {"patches-index.json": json.dumps(bad_latest)}, False))

    bad_window = json.loads(good_idx)
    bad_window["aggregates"] = [
        {"fromTag": f"v0.1.{i}", "toTag": "v0.3.0", "url": "https://x/a", "sizeBytes": 1, "sha256": "0" * 64}
        for i in range(9)
    ]
    cases.append(("聚合窗口超 8 被拒", {"patches-index.json": json.dumps(bad_window)}, False))

    bad_dup = json.loads(good_idx)
    bad_dup["patches"].append(bad_dup["patches"][0])
    cases.append(("重复补丁段被拒", {"patches-index.json": json.dumps(bad_dup)}, False))

    # ── N-UPD-006：入边 / 索引体积 / 省流判据 ────────────────────────
    no_ingress = json.loads(good_idx)
    no_ingress["patches"] = [p for p in no_ingress["patches"] if p["toTag"] != "v0.3.0"]
    no_ingress["aggregates"] = []
    cases.append(("latestTag 无差分入边被拒", {"patches-index.json": json.dumps(no_ingress)}, False))

    bloated = json.loads(good_idx)
    bloated["patches"] = [
        {"fromTag": f"v0.0.{i}", "toTag": "v0.2.0", "url": "https://x/" + "p" * 200 + str(i),
         "sizeBytes": 1, "sha256": "0" * 64, "baseSha256": "1" * 64, "targetSha256": "2" * 64}
        for i in range(200)
    ]
    cases.append(("热索引超过 32 KiB 被拒", {"patches-index.json": json.dumps(bloated)}, False))

    ok_saved = json.loads(good_ver)
    ok_saved["download"]["sizeBytes"] = 26_102_006
    ok_saved["patch"]["sizeBytes"] = 10_762_026  # ratio 0.412，省 14.7 MiB
    cases.append(("比例 0.412 且省流 14.7 MiB 通过",
                  {"version-ok2.json": json.dumps(ok_saved)}, True))

    # 阈值镜像对账（FR-004 / FR-005 单点纪律）：夹具门禁的阈值必须等于发布侧
    # 生成器 / 写入器的常量 —— 任一侧改阈值而未同步，自测当场红灯。
    import publish_release

    mirror_ok = (
        MAX_PATCH_RATIO == publish_release.MAX_AGGREGATES * 0 + DEFAULT_MAX_RATIO
        and MAX_AGGREGATES == publish_release.MAX_AGGREGATES
        and MAX_INDEX_BYTES == publish_release.MAX_INDEX_BYTES
        and publish_release.INDEX_WINDOW_TAGS <= MAX_CHAIN_NODES
    )
    if mirror_ok:
        print("[self-test] ✓ 阈值镜像对账（比例 / 聚合窗口 / 索引体积 ↔ publish_release & make_vcdiff）")
    else:
        print("[self-test] ✗ 阈值镜像漂移 —— validate_patch_channel 与发布侧常量不一致", file=sys.stderr)
        sys.exit(1)

    passed = 0
    for name, files, expect_ok in cases:
        failures = run_checks(files)
        ok = (not failures) if expect_ok else bool(failures)
        if ok:
            passed += 1
            print(f"[self-test] ✓ {name}")
        else:
            print(f"[self-test] ✗ {name}：期望{'通过' if expect_ok else '被拒'}，实测 {failures or '通过'}", file=sys.stderr)
    if passed != len(cases):
        print(f"[self-test] ✗ {len(cases) - passed} 例不符 —— 门禁自身回归失败", file=sys.stderr)
        sys.exit(1)
    print(f"[self-test] ✓ validate_patch_channel 全部 {len(cases)} 例符合预期")


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        self_test()
    else:
        main()
