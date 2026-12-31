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


import argparse
import json
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))  # 兄弟模块（minisign_py / publish 包）以 tools/ 为根

import minisign_py

from publish.constants import (API, RELEASE_REPO, TOKEN, REASON_DELIVERY_FULL,
                              HONEST_SKIP_REASONS, INDEX_WINDOW_TAGS, MAX_INDEX_BYTES,
                              INDEX_ARCHIVE_DIR, TAG_RE, CHUNK_SIZE, MAX_AGGREGATES)
from publish.channel_model import (_tag_version, apply_index_window, _roll_changelog,
                                   archive_path, merge_archive, build_channel_health,
                                   normalize_aggregate_skips, normalize_skip_reason)
from publish.github_io import (die, api, get_contents, put_contents, sha256_of,
                               chunk_digests, asset_sha256_from_digest, download_asset_bytes,
                               verify_uploaded_asset)
from publish.notes_model import (HEADING_LINE, BULLET_MARK, PROVENANCE_PREFIX,
                                 enforce_delivery_mode, channel_notes, channel_title,
                                 release_body_lines)
from publish.sequence import _main_publish, ensure_release_with_apk
from publish.self_test import self_test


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

if __name__ == "__main__":
    main()
