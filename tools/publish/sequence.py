import base64
import json
from datetime import datetime, timezone

import minisign_py  # noqa: E402  (N-SEC-001 清单签名)
import validate_release_notes as notes_gate  # noqa: E402  (N-ENG-010 共用同一门禁，B-05)

from .constants import RELEASE_REPO, TOKEN, MAX_AGGREGATES, MAX_INDEX_BYTES
from .channel_model import (apply_index_window, _roll_changelog, archive_path, merge_archive,
                             build_channel_health)
from .github_io import die, api, get_contents, put_contents, verify_uploaded_asset
from .notes_model import release_body_lines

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


