#!/usr/bin/env python3
"""sync_copy_gate.py —— 跨仓同构脚本同步台账门禁（N-ENG-012 · 审查批次第 36 步）。

为什么需要它（代码审查 R-09 / D2-05 / D4-06）：
  同构脚本在组织多仓复制后已发生内容漂移：minisign_py.py 三簇、pr_guard.py 两簇
  （插件仓 4 副本为 compileSdk 36 时代旧版）、validate_plugin.py 活跃 4 仓 4 簇互异、
  publish_patch.py 三仓还有「根目录 + tools/」互异双副本 —— 「修一处要同步 N 仓」
  的义务从没有载体，漂移既不可见也无法裁决。本门禁把同步义务钉进台账：
  改主仓事实源不更新台账即红；台账 drift 定性缺失即红；僵尸/说谎的 drift 标记
  即红。台账本体（tools/sync_copy_ledger.json）记录 2026-12-28 全量远程审计
  事实（含逐簇定性：合理定制 / 变体 / 漏同步 / 模板族预期漂移）。

离线规则（CI 可跑，无网络依赖）：
  S1 台账可解析且字段齐全（ledger_version / audited_at / families[]；坏 JSON 即红）。
  S2 kind=main 家族：source.path 在本仓存在，且本地 sha256 == source.sha256
     —— 事实源改动而台账未更新即红（同步义务显式化，与 I-11 登记制同思路）。
  S3 kind=external 家族：source.repo 必须非本仓（事实源不在主仓才允许 external；
     事实源在本仓却标 external = 逃逸离线校验，直接红）。
  S4 drift 标记诚实：targets[].drift 必须与「target.sha256 != source.sha256」一致。
  S5 drift=true 的目标必须带 note（定性理由）。
  S6 sha256 字段一律 64 位十六进制。
  S7 (repo, path) 在全台账唯一（含 source）；file 在 families 间唯一。

远程审计（手动，非 CI 步骤）：
  --audit-remote：逐目标拉取各仓 main 分支实时内容，比对台账记录的 sha256 ——
  漂移自上次审计即可见；--strict 时任何漂移/网络失败都非零退出（fail-closed）。
  取数走 GitHub contents API（raw.githubusercontent 直连在部分受限网络不可达，
  2026-12-28 沙箱实测超时而 API 端点同环境亚秒可回）；建议带 GITHUB_TOKEN
  （只读即可）—— 无 token 公共限额 60 次/小时不够一次全量审计。
  网络抖动属预期（audit_archived_repos.py 同款边界），重跑即可。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误（含远程审计网络失败）。
用法：
  python3 tools/sync_copy_gate.py               # 离线校验（local_gate 第 36 步）
  python3 tools/sync_copy_gate.py --audit-remote [--strict]  # 远程漂移复核（手动）
  python3 tools/sync_copy_gate.py --self-test   # 门禁自测（坏输入必须被拒）
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import json
import os
import re
import sys
import tempfile
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LEDGER = ROOT / "tools" / "sync_copy_ledger.json"
THIS_REPO = "Abyss-Tools"
SUPPORTED_LEDGER_VERSION = 1
RE_SHA256 = re.compile(r"^[0-9a-f]{64}$")
RE_DATE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
ORG = "abyss-tool"


def _sha256_file(path: Path) -> str | None:
    try:
        return hashlib.sha256(path.read_bytes()).hexdigest()
    except OSError:
        return None


def check(root: Path = ROOT, ledger_path: Path = LEDGER) -> tuple[list[str], int]:
    """离线校验：返回 (违规列表, 家族数)。"""
    if not ledger_path.is_file():
        return ["S1 台账缺失：tools/sync_copy_ledger.json —— 无法核对同步义务（fail-closed）"], 0
    try:
        ledger = json.loads(ledger_path.read_text(encoding="utf-8"))
    except (json.JSONDecodeError, OSError) as e:
        return [f"S1 台账 JSON 解析失败：{e}"], 0

    violations: list[str] = []
    if ledger.get("ledger_version") != SUPPORTED_LEDGER_VERSION:
        violations.append(
            f"S1 ledger_version={ledger.get('ledger_version')!r} 不受支持"
            f"（当前支持 {SUPPORTED_LEDGER_VERSION}，升级须同批更新本门禁）"
        )
    if not RE_DATE.match(str(ledger.get("audited_at", ""))):
        violations.append("S1 audited_at 缺失或非 YYYY-MM-DD 形态")
    families = ledger.get("families")
    if not isinstance(families, list) or not families:
        return violations + ["S1 families 缺失或为空 —— 空台账拒绝当作通过"], 0

    seen_files: set[str] = set()
    seen_loc: set[tuple[str, str]] = set()

    def note_loc(repo: str, path: str, what: str) -> None:
        if (repo, path) in seen_loc:
            violations.append(f"S7 台账内 (repo, path) 重复：{repo}/{path}（{what}）")
        seen_loc.add((repo, path))

    for fam in families:
        fname = fam.get("file", "<无名>")
        if fname in seen_files:
            violations.append(f"S8 家族 file 重复：{fname}")
        seen_files.add(fname)

        kind = fam.get("kind")
        source = fam.get("source")
        if kind not in ("main", "external"):
            violations.append(f"S1 {fname}: kind={kind!r} 非法（main | external）")
            continue
        if not isinstance(source, dict):
            violations.append(f"S1 {fname}: source 缺失")
            continue
        src_repo = str(source.get("repo", ""))
        src_path = str(source.get("path", ""))
        src_sha = str(source.get("sha256", ""))
        if not src_repo or not src_path or not RE_SHA256.match(src_sha):
            violations.append(f"S6 {fname}: source 字段不完整或 sha256 非 64hex")
            continue
        note_loc(src_repo, src_path, f"{fname} source")

        if kind == "main":
            if src_repo != THIS_REPO:
                violations.append(
                    f"S3 {fname}: kind=main 但 source.repo={src_repo} —— "
                    f"main 家族的事实源必须在本仓（{THIS_REPO}）"
                )
            local = root / src_path
            local_sha = _sha256_file(local)
            if local_sha is None:
                violations.append(
                    f"S2 {fname}: 本仓事实源缺失：{src_path} —— 台账指向不存在的文件"
                )
            elif local_sha != src_sha:
                violations.append(
                    f"S2 {fname}: 本仓事实源 {src_path} 已改动而台账未更新"
                    f"（改一处须同步 N 仓并同批更新台账 + 重跑 --audit-remote）"
                )
        else:
            if src_repo == THIS_REPO:
                violations.append(
                    f"S3 {fname}: 事实源在本仓却登记为 external —— 这是逃逸离线校验的形态，"
                    f"请改 kind=main 让 CI 校验本地哈希"
                )

        targets = fam.get("targets")
        if not isinstance(targets, list) or not targets:
            violations.append(f"S1 {fname}: targets 缺失或为空")
            continue
        for t in targets:
            t_repo = str(t.get("repo", ""))
            t_path = str(t.get("path", ""))
            t_sha = str(t.get("sha256", ""))
            if not t_repo or not t_path or not RE_SHA256.match(t_sha):
                violations.append(f"S6 {fname}: 目标字段不完整或 sha256 非 64hex：{t_repo}/{t_path}")
                continue
            note_loc(t_repo, t_path, f"{fname} target")
            drift = bool(t.get("drift"))
            if drift != (t_sha != src_sha):
                violations.append(
                    f"S4 {fname}: {t_repo}/{t_path} 的 drift={drift} 与哈希比对结果"
                    f"（{'不一致' if t_sha != src_sha else '一致'}）矛盾 —— 台账不许说谎"
                )
            if drift and not str(t.get("note", "")).strip():
                violations.append(
                    f"S5 {fname}: {t_repo}/{t_path} drift=true 但缺定性 note"
                    f"（合理定制 / 变体 / 漏同步 / 模板族预期漂移）"
                )
    return violations, len(families)


def _fetch_repo_file(repo: str, path: str) -> bytes:
    """GitHub contents API 取各仓 main 实时文件内容。

    不用 raw.githubusercontent 直连：部分受限网络对该域不可达（2026-12-28
    沙箱实测超时），而 API 端点同环境亚秒可回 —— 与 audit_archived_repos.py
    同款取数通道。token 可选（GITHUB_TOKEN / GH_TOKEN，只读即可），无 token
    走公共限额（60 次/小时，不够一次全量审计）。
    """
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    headers = {"Accept": "application/vnd.github+json", "User-Agent": "abyss-sync-copy-gate"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    url = f"https://api.github.com/repos/{ORG}/{repo}/contents/{urllib.parse.quote(path)}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as r:
        data = json.load(r)
    return base64.b64decode(data["content"])


def audit_remote(root: Path = ROOT, ledger_path: Path = LEDGER, strict: bool = False) -> int:
    """远程漂移复核：拉取各仓 main 实时内容比对台账 sha256。网络失败 fail-closed。"""
    ledger = json.loads(ledger_path.read_text(encoding="utf-8"))
    print(f"[sync-copy] 远程审计：基线 {ledger.get('audited_at')}，逐仓比对 main 实时内容")
    drift = 0
    errors = 0
    for fam in ledger.get("families", []):
        src = fam.get("source", {})
        pairs = [(src.get("repo", ""), src.get("path", ""), src.get("sha256", ""))]
        for t in fam.get("targets", []):
            pairs.append((t.get("repo", ""), t.get("path", ""), t.get("sha256", "")))
        for repo, path, recorded in pairs:
            try:
                body = _fetch_repo_file(repo, path)
            except Exception as e:  # noqa: BLE001 —— 网络面任意异常都属复核失败
                errors += 1
                print(f"  ✗ {repo}/{path}: 拉取失败 {e}", file=sys.stderr)
                continue
            live = hashlib.sha256(body).hexdigest()
            if live != recorded:
                drift += 1
                print(f"  ⚠ {repo}/{path}: 与台账记录漂移（审计后该仓又改过）")
            else:
                print(f"  ✓ {repo}/{path}: 与台账一致")
    print(f"[sync-copy] 远程审计完成：漂移 {drift} 处，拉取失败 {errors} 处")
    if drift or errors:
        print(
            "[sync-copy] 漂移属「审计后仓库又推进」的正常形态 —— 更新台账须重跑审计并把新事实写入 note；"
            "网络失败重跑即可（audit_archived_repos.py 同款边界）"
        )
        if strict:
            return 2
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description="N-ENG-012 跨仓同构同步台账门禁")
    ap.add_argument("--self-test", action="store_true", help="跑内置自测（坏输入必须被拒）")
    ap.add_argument("--audit-remote", action="store_true",
                    help="远程漂移复核（手动模式：拉各仓 main 实时内容比对台账）")
    ap.add_argument("--strict", action="store_true",
                    help="配合 --audit-remote：任何漂移/失败都非零退出")
    ap.add_argument("--root", default=str(ROOT), help="仓库根目录")
    ap.add_argument("--ledger", default=str(LEDGER), help="台账路径（自测/调试）")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    root = Path(args.root).resolve()
    ledger_path = Path(args.ledger).resolve()
    if args.audit_remote:
        return audit_remote(root, ledger_path, args.strict)
    violations, families = check(root, ledger_path)
    if violations:
        print(f"[sync-copy] ✗ {len(violations)} 处同步台账问题：", file=sys.stderr)
        for v in violations:
            print(f"  - {v}", file=sys.stderr)
        return 1
    print(f"[sync-copy] ✓ 通过：{families} 个同构家族台账完整，主仓事实源哈希与台账一致")
    return 0


def self_test() -> int:
    """门禁自测：S2 事实源漂移 / S3 逃逸 / S4 说谎 / S5 缺定性 / S6 坏哈希 / S7 重复。"""
    failed = 0

    def mk_ledger(tmp: Path, body: str) -> Path:
        p = tmp / "ledger.json"
        p.write_text(body, encoding="utf-8")
        return p

    def sha_of(text: str) -> str:
        return hashlib.sha256(text.encode()).hexdigest()

    good_target = {
        "repo": "Abyss-Tools-Preview", "path": "tools/dup.py",
        "sha256": sha_of("pass"), "drift": False,
    }
    base_family = {
        "file": "dup.py", "kind": "main",
        "source": {"repo": THIS_REPO, "path": "tools/dup.py", "sha256": sha_of("pass")},
        "targets": [dict(good_target)],
        "archived_copies": 0, "note": "自测夹具",
    }

    cases: list[tuple[str, str, dict | None, list[str]]] = [
        # (说明, 台账 JSON, 本仓事实源文件内容（None=不存在）, 期望规则前缀)
        (
            "健康台账（哈希一致 + drift 诚实）",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [base_family]}, ensure_ascii=False),
            "pass", [],
        ),
        (
            "S2 事实源已改动而台账未更新",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [base_family]}, ensure_ascii=False),
            "changed!", ["S2"],
        ),
        (
            "S2 台账指向本仓不存在的文件",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [base_family]}, ensure_ascii=False),
            None, ["S2"],
        ),
        (
            "S3 事实源在本仓却登记 external（逃逸离线校验）",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [{**base_family, "kind": "external"}]}, ensure_ascii=False),
            "pass", ["S3"],
        ),
        (
            "S4 drift 标记与哈希比对矛盾（说谎）",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [{**base_family,
                                      "targets": [{**good_target, "drift": True}]}]},
                       ensure_ascii=False),
            "pass", ["S4"],
        ),
        (
            "S5 drift=true 缺定性 note",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [{**base_family, "targets": [
                            {**good_target, "sha256": sha_of("other"), "drift": True}]}]},
                       ensure_ascii=False),
            "pass", ["S5"],
        ),
        (
            "S6 sha256 非 64hex",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [{**base_family,
                                      "source": {"repo": THIS_REPO, "path": "tools/dup.py",
                                                 "sha256": "deadbeef"}}]},
                       ensure_ascii=False),
            "pass", ["S6"],
        ),
        (
            "S7 (repo, path) 重复登记",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [base_family, {**base_family, "file": "other.py"}]},
                       ensure_ascii=False),
            "pass", ["S7"],
        ),
        (
            "S8 家族 file 重复",
            json.dumps({"ledger_version": 1, "audited_at": "2026-12-28",
                        "families": [base_family, {**base_family,
                                                   "source": {"repo": "abyss-plugin-linux",
                                                              "path": "tools/dup.py",
                                                              "sha256": sha_of("pass")},
                                                   "kind": "external",
                                                   "targets": [dict(good_target, repo="abyss-plugin-linux")]}]},
                       ensure_ascii=False),
            "pass", ["S8"],
        ),
        (
            "S1 ledger_version 不受支持",
            json.dumps({"ledger_version": 99, "audited_at": "2026-12-28",
                        "families": [base_family]}, ensure_ascii=False),
            "pass", ["S1"],
        ),
        (
            "S1 台账缺失（空台账拒绝当作通过）",
            "not-json", "pass", ["S1"],
        ),
    ]

    for name, ledger_body, source_content, expect in cases:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            if source_content is not None:
                src = root / "tools" / "dup.py"
                src.parent.mkdir(parents=True, exist_ok=True)
                src.write_text(source_content, encoding="utf-8")
            if ledger_body == "not-json":
                lp = root / "ledger.json"
                # 不写文件 → 模拟台账缺失
            else:
                lp = mk_ledger(root, ledger_body)
            violations, _ = check(root, lp)
            hit = sorted({v.split()[0] for v in violations})
            want = sorted(set(expect))
            ok = (not want and not violations) or all(
                any(v.startswith(w) for v in violations) for w in want
            )
            mark = "✓" if ok else "✗"
            if not ok:
                failed += 1
                print(f"  [{mark}] {name} → 实际 {hit or '通过'}（期望 {want or '通过'}）",
                      file=sys.stderr)
            else:
                print(f"  [{mark}] {name} → {hit or '通过'}（期望 {want or '通过'}）")

    print(f"[sync-copy] 自测{'全部通过' if not failed else f'{failed} 例失败'}")
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
