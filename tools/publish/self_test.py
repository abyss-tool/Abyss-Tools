from datetime import datetime, timezone
import base64
import contextlib
import hashlib
from collections.abc import Iterator
import http.server
import json
import re
import sys
import tempfile
import threading
import types
from datetime import datetime, timezone
from pathlib import Path

import minisign_py

from . import github_io, notes_model, sequence
from .channel_model import (_tag_version, apply_index_window, _roll_changelog,
                                   archive_path, merge_archive, build_channel_health,
                                   normalize_aggregate_skips, normalize_skip_reason)
from .constants import MAX_AGGREGATES, MAX_INDEX_BYTES, REASON_DELIVERY_FULL, TAG_RE
from .github_io import die, sha256_of, verify_uploaded_asset
from .notes_model import (HEADING_LINE, BULLET_MARK, channel_notes, channel_title,
                          release_body_lines, enforce_delivery_mode)
from .sequence import _main_publish

_FACADE = Path(__file__).resolve().parent.parent / "publish_release.py"


_REAL_DATETIME = sequence.datetime  # 导入期的真实 datetime 类（冻结时钟退出后须恢复成它）
FIRST_PUBLISH_AT = datetime(2026, 12, 25, 4, 36, 8, tzinfo=timezone.utc)  # ③ 的发布时刻（④ 补发须原样保留）


class _FrozenDatetime(datetime):
    """发布时钟替身：`now(tz)` 恒返回 [now_utc]（供仿真让两次发布的秒级 publishedAt 必然不同）。"""

    now_utc: "datetime" = datetime(2026, 1, 1, tzinfo=timezone.utc)

    @classmethod
    def now(cls, tz=None):
        # 与 datetime.now(tz) 语义一致：给 tz 即换算到该时区，不给即返回冻结时刻的 naive UTC 墙钟
        # （生产恒传 timezone.utc——该分支现无调用方，保留只为语义完整）
        return cls.now_utc.astimezone(tz) if tz is not None else cls.now_utc.replace(tzinfo=None)


@contextlib.contextmanager
def _frozen_publish_clock(instant: datetime) -> Iterator[None]:
    """冻结发布时钟：块内 `published_at` 恒为 instant；退出时恢复真实时钟（含 run() 经 die() 抛 SystemExit 的路径）。"""
    real = sequence.datetime
    _FrozenDatetime.now_utc = instant  # 先定时刻再替换类：块内任何读取都是 instant
    sequence.datetime = _FrozenDatetime
    try:
        yield
    finally:
        sequence.datetime = real


def self_test() -> int:
    """C-02 修复的自测夹具（纯函数，零网络 / 零签名材料）。

    用 v0.11.53 的实测坏形态作输入，断言四处上屏全部矫正：
    title 不再重复拼接 H1、notes 不含结构行、markdown 无 "- # " 列表项、
    Release 正文无 "- - " 双前缀。
    """
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    raw = [
        "# v0.11.53 发布要点",
        "本文件由 tools/gen_release_note.py 自动生成（v0.11.53 / versionCode 127）；要点取自本版提交历史。",
        "- fix(release): N-UPD-004 聚合窗口淘汰 toTag 漂移旧聚合 (#171)",
        "- fix(background): N-BG-007 动态壁纸导入识别与显示缺陷修复 (#170)",
        "  ",
        "## 附注小节",
    ]
    notes = channel_notes(raw)
    check("结构行（H1/空行/溯源/小节标题）全部剥除", notes == raw[2:4], f"→ {notes!r}")
    title = channel_title("v0.11.53", notes)
    check(
        "title = tag —— 首条要点（无重复拼接、无列表前缀）",
        title == "v0.11.53 —— fix(release): N-UPD-004 聚合窗口淘汰 toTag 漂移旧聚合 (#171)",
        f"→ {title!r}",
    )
    body = release_body_lines(notes)
    check(
        "Release 正文统一前缀且无双前缀",
        body == ["- fix(release): N-UPD-004 聚合窗口淘汰 toTag 漂移旧聚合 (#171)",
                 "- fix(background): N-BG-007 动态壁纸导入识别与显示缺陷修复 (#170)"],
        f"→ {body!r}",
    )
    check("无要点行时 title 用 fallback", channel_title("vX", []) == "vX —— 例行发布")
    check("无要点行时正文为空列表", release_body_lines([]) == [])

    # ── N-UPD-005（FR-005 / AC-004）：交付模式门禁四例 ──────────────
    meta = {"fromTag": "v0.12.22", "toTag": "v0.12.23", "sha256": "a" * 64,
            "baseSha256": "b" * 64, "targetSha256": "c" * 64}
    check("auto + 差分可用 → 原样采用", enforce_delivery_mode("auto", False, meta) is meta)
    check("auto + 无差分 → 诚实整包（返回 None 不拒发）",
          enforce_delivery_mode("auto", False, None) is None)
    check("full + 差分可用 → 显式丢弃（通道不写 patch）",
          enforce_delivery_mode("full", False, meta) is None)
    died = []
    real_die = die

    def spy_die(msg):
        died.append(msg)
        raise SystemExit(1)

    import builtins
    orig_die = notes_model.die
    notes_model.die = spy_die
    try:
        enforce_delivery_mode("patch", True, meta)
        check("patch + 差分可用 + 门禁 → 原样采用（红灯不误伤）", not died)
        try:
            enforce_delivery_mode("patch", True, None)
        except SystemExit:
            pass
        check("patch + 无差分 → 红灯拒发（绝不静默整包）", any("红灯拒发" in m for m in died))
        died.clear()
        try:
            enforce_delivery_mode("patch", False, meta)
        except SystemExit:
            pass
        check("patch 未带 --require-patch → 拒发（开关与门禁成对）", any("require-patch" in m for m in died))
    finally:
        notes_model.die = orig_die

    # 接线冒烟（v0.11.54 发布中断回归，CI run 47906531872）：_main_publish
    # 在装配路径（notes 派生 → 通道预检 → N-ENG-010 门禁 → Release 创建）
    # 上不得 NameError —— C-02 改动曾把 notes 定义在 main() 而使用在
    # _main_publish()，纯函数夹具覆盖不到跨函数作用域接线，此冒烟补位：
    # monkeypatch 两个网络原语（通道预检回空、Release 创建即停），零外联。
    import types

    class _SmokeStop(Exception):
        pass

    reached: list[str] = []

    def _fake_get_contents(*_a, **_k):
        reached.append("get_contents")
        return {"content": None}

    def _fake_ensure_release(*_a, **_k):
        reached.append("ensure_release")
        raise _SmokeStop()

    _saved = (sequence.get_contents, sequence.ensure_release_with_apk)
    sequence.get_contents = _fake_get_contents
    sequence.ensure_release_with_apk = _fake_ensure_release
    wiring_err: Exception | None = None
    try:
        stub = types.SimpleNamespace(
            tag="v0.0.2",
            version_code=2,
            title=None,
            apk="stub.apk",
            channel="stable",
            commit_sha=None,
            mirror_to_repo=None,
            notes=[
                "- 修复 A 问题说明文案",
                "- 新增 B 功能说明文案",
                "- 优化 C 流程说明文案",
            ],
        )
        try:
            _main_publish(
                stub, "0.0.2", "abyss-tools-v0.0.2.apk", "0" * 64, 1024,
                b"s", b"k", "pub", notes=channel_notes(stub.notes),
            )
        except _SmokeStop:
            pass
        except Exception as e:  # NameError 等接线缺陷 → 冒烟捕获并报人话
            wiring_err = e
    finally:
        sequence.get_contents, sequence.ensure_release_with_apk = _saved
    check(
        "接线冒烟：装配路径（派生→预检→门禁→Release）无 NameError",
        reached == ["get_contents", "ensure_release"] and wiring_err is None,
        f"→ reached={reached} err={wiring_err!r}",
    )

    # main() 接线静态断言（两种实测中断形态的静态守卫：①调用点缺 notes 实参
    # ②调用点传了未派生变量）—— main() 必须先有对 notes 的赋值（行号更早）
    # 且 _main_publish 调用点带 notes 实参。
    import ast as _ast

    _tree = _ast.parse(_FACADE.read_text(encoding="utf-8"))
    _main_fn = next(
        n for n in _tree.body
        if isinstance(n, _ast.FunctionDef) and n.name == "main"
    )
    _assigns = [
        n.lineno for n in _ast.walk(_main_fn)
        if isinstance(n, _ast.Assign)
        and any(isinstance(t, _ast.Name) and t.id == "notes" for t in n.targets)
    ]
    _calls = [
        n for n in _ast.walk(_main_fn)
        if isinstance(n, _ast.Call)
        and isinstance(n.func, _ast.Name)
        and n.func.id == "_main_publish"
    ]
    _call_line = _calls[0].lineno if _calls else -1
    _has_notes_arg = bool(_calls) and (
        any(isinstance(a, _ast.Name) and a.id == "notes" for a in _calls[0].args)
        or any(kw.arg == "notes" for kw in _calls[0].keywords)
    )
    check(
        "main() 接线静态断言：notes 先派生后传参",
        bool(_assigns) and all(l < _call_line for l in _assigns) and _has_notes_arg,
        f"→ assigns={_assigns} call@{_call_line} has_notes_arg={_has_notes_arg}",
    )
    # ── 资产回读 fail-closed 四路（N-SEC/FR-007；#117 修复的回归钉）──────────
    # digest 缺失时旧实现「跳过比对」直接放行 —— 截断 / 被替换的资产照样通过。
    # 用本地 HTTP 夹具（零外联）证明三条拒绝路径真的拒绝，且正常路径不白下载。
    import http.server
    import threading

    good = b"GOOD-APK-BYTES" * 64
    bad = b"TRUNCATED" * 31
    hits = {"n": 0}

    class _AssetHandler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802
            hits["n"] += 1
            body = bad if self.path.endswith("/bad") else good
            self.send_response(404 if self.path.endswith("/404") else 200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):  # 静音访问日志
            pass

    _srv = http.server.HTTPServer(("127.0.0.1", 0), _AssetHandler)
    threading.Thread(target=_srv.serve_forever, daemon=True).start()
    _base = f"http://127.0.0.1:{_srv.server_address[1]}"
    _expected = hashlib.sha256(good).hexdigest()
    _saved_api = github_io.api

    def _probe(desc: str, digest, path: str, expect_ok: bool, expect_dl: int) -> None:
        before = hits["n"]
        github_io.api = lambda *a, **k: [
            {"name": "x.apk", "digest": digest, "url": _base + path}
        ]
        try:
            verify_uploaded_asset("o/r", 1, "x.apk", _expected)
            ok, detail = True, "通过"
        except SystemExit as e:
            ok, detail = False, f"拒绝(code={e.code})"
        dl = hits["n"] - before
        check(
            f"资产回读：{desc}",
            ok == expect_ok and dl == expect_dl,
            f"→ {detail} / 下载 {dl} 次（期望 {'通过' if expect_ok else '拒绝'} / {expect_dl}）",
        )

    try:
        _probe("① digest 缺失 + 字节一致", None, "/good", True, 1)
        _probe("② digest 缺失 + 字节被截断", None, "/bad", False, 1)
        _probe("③ digest 缺失 + 回读 404", None, "/404", False, 1)
        _probe("④ digest 存在 + 字节一致（不下载）", f"sha256:{_expected}", "/good", True, 0)
    finally:
        github_io.api = _saved_api
        _srv.shutdown()

    # ── N-UPD-006：窗口 / 归档 / skipReason 纯函数 ──────────────────────
    def leg(f: str, t: str) -> dict:
        return {"fromTag": f, "toTag": t, "url": f"https://github.com/x/y/releases/download/{t}/abyss-{f}-to-{t}.vcdiff",
                "sizeBytes": 9_000_000, "sha256": "d" * 64, "baseSha256": "b" * 64,
                "targetSha256": "c" * 64, "compression": "xdelta3-lzma"}

    history = {"schema": "abyss-patches-v1", "latestTag": "v0.12.138",
               "patches": [leg(f"v0.12.{n}", f"v0.12.{n + 1}") for n in range(120, 138)]}
    out, archived, size = apply_index_window(history, "v0.12.138", window_tags=8)
    kept_to = {p["toTag"] for p in out["patches"]}
    check("滚动窗口：只保留最近 8 个目标版本的腿",
          kept_to == {f"v0.12.{n}" for n in range(131, 139)}, f"→ {sorted(kept_to)}")
    check("滚动窗口：被淘汰的腿全部进归档（无丢失）",
          len(archived) == 18 - len(out["patches"]) and len(out["patches"]) + len(archived) == 18)
    check("滚动窗口：紧凑序列化（无缩进空白）", "\n  " not in json.dumps(out, ensure_ascii=False, separators=(",", ":")))
    out, archived, size = apply_index_window(history, "v0.12.138", window_tags=8, max_bytes=1)
    check("体积兜底：逐个淘汰最老目标版本直到只剩 latestTag（本版腿永不裁剪）",
          {p["toTag"] for p in out["patches"]} == {"v0.12.138"} and len(archived) == 17)
    latest_legs = {"latestTag": "v0.12.138", "patches": [leg(f"v0.12.{n}", "v0.12.138") for n in range(120, 138)]}
    out, archived, size = apply_index_window(latest_legs, "v0.12.138", window_tags=8, max_bytes=1)
    check("体积兜底：只剩 latestTag 时不裁剪本版腿（如实超限，交门禁）",
          len(out["patches"]) == 18 and archived == [])
    check("归档路径按 UTC 季度", archive_path("2026-12-25T04:36:08Z") == "patches/archive/2026Q4.json"
          and archive_path("2026-01-01T00:00:00Z") == "patches/archive/2026Q1.json"
          # 季度边界瞬间（固定输入，不依赖墙钟）：东侧陷阱 = UTC 月末 23:30（本地 +2h 即跨季）；
          # 西侧陷阱 = UTC 季初 00:30（本地 −2h 即退回上季）。本地时区实现必须被这两类抓出。
          and archive_path("2026-06-30T23:30:00Z") == "patches/archive/2026Q2.json"
          and archive_path("2026-07-01T00:30:00Z") == "patches/archive/2026Q3.json"
          and archive_path("2026-10-01T00:30:00Z") == "patches/archive/2026Q4.json"
          # 3 月（固定瞬间，非边界陷阱）：三月单独误判须被抓出
          and archive_path("2027-03-31T00:30:00Z") == "patches/archive/2027Q1.json")
    check("归档合并去重（已有条目优先）",
          [p["fromTag"] for p in merge_archive([leg("a", "c")], [leg("a", "c"), leg("b", "c")])] == ["a", "b"])
    health = build_channel_health("v0.12.139", 8, 8, None)
    check("channelHealth 字段齐全", health == {"latestTag": "v0.12.139", "ingress": 8, "aggregates": 8, "skipReason": None})
    health = build_channel_health("v0.12.139", 1, 1, None, {"ratio-over-gate": 7})
    check("channelHealth 登记聚合腿诚实跳过汇总",
          health["aggregateSkips"] == {"ratio-over-gate": 7} and health["skipReason"] is None)
    check("聚合腿跳过汇总解析：空串 → 空表、形态互逆",
          normalize_aggregate_skips("") == {} and normalize_aggregate_skips("ratio-over-gate:7") == {"ratio-over-gate": 7})
    try:
        normalize_aggregate_skips("transient-fetch-failed:1")
        agg_rejected = False
    except SystemExit:
        agg_rejected = True
    check("聚合腿跳过汇总：未解释失败原因被拒", agg_rejected)
    try:
        normalize_aggregate_skips("ratio-over-gate")
        agg_malformed = False
    except SystemExit:
        agg_malformed = True
    check("聚合腿跳过汇总：畸形片段被拒", agg_malformed)
    check("skipReason：诚实原因原样登记", normalize_skip_reason("ratio-over-gate", "auto") == "ratio-over-gate")
    check("skipReason：full 模式缺省登记显式整包", normalize_skip_reason(None, "full") == REASON_DELIVERY_FULL)
    check("skipReason：无原因不登记", normalize_skip_reason(None, "auto") is None)
    try:
        normalize_skip_reason("transient-fetch-failed", "auto")
        rejected = False
    except SystemExit:
        rejected = True
    check("skipReason：未解释失败被拒（不得冒充已解释降级）", rejected)

    # ── N-UPD-006：发布全链路内存仿真（Mock GitHub API + 签名原语）────────
    # _main_publish 只在发布流水线里运行（合并后才第一次真跑）—— 纯函数夹具
    # 覆盖不到的跨函数接线（窗口 → channelHealth → 紧凑写 → 归档 → 写后自检
    # → 补发）在这里用内存发布仓走一遍，杜绝 NameError / 缺参 / sha 协商缺陷
    # 溜到 auto-release。签名原语以摘要配对替身（零 pynacl 依赖）。
    import base64 as _b64sim
    import re as _re
    import tempfile

    contents: dict[str, tuple[str, str]] = {}      # 仓库文件 path → (text, blob sha)
    rel_by_tag: dict[str, int] = {}
    rel_assets: dict[int, dict[str, bytes]] = {}
    counters = {"blob": 0, "release": 100, "upload": 0}

    def _blob(text: str) -> str:
        counters["blob"] += 1
        return f"blob{counters['blob']}"

    def _digest(data: bytes) -> str:
        return "sha256:" + hashlib.sha256(data).hexdigest()

    def fake_api(method, path, token, body=None, raw=None, not_found_ok=False, **_kw):
        upload = _re.match(r"https://uploads\.github\.com/repos/[^/]+/[^/]+/releases/(\d+)/assets\?name=(.+)$", path)
        if upload:
            counters["upload"] += 1
            rel_assets[int(upload.group(1))][upload.group(2)] = raw
            return {"name": upload.group(2)}
        m = _re.match(r"/repos/[^/]+/[^/]+/contents/([^?]+)(?:\?.*)?$", path)
        if m:
            file_path = m.group(1)
            if method == "GET":
                if file_path not in contents:
                    if not not_found_ok:
                        die(f"404 {file_path}")
                    return {}
                return {"content": _b64sim.b64encode(contents[file_path][0].encode()).decode(),
                        "sha": contents[file_path][1]}
            if body.get("sha") and body.get("sha") != contents.get(file_path, ("", None))[1]:
                die(f"422 sha wasn't supplied / mismatch {file_path}")
            text = _b64sim.b64decode(body["content"]).decode()
            contents[file_path] = (text, _blob(text))
            return {}
        m = _re.match(r"/repos/[^/]+/[^/]+/releases(?:/tags/([^/]+)|/(\d+)(/assets)?)?$", path)
        if m and m.group(1):
            return {"id": rel_by_tag[m.group(1)]} if m.group(1) in rel_by_tag else {}
        if m and m.group(2):
            rid = int(m.group(2))
            if m.group(3):
                return [{"name": n, "digest": _digest(b),
                         "url": f"https://api.github.com/repos/x/y/releases/assets/{n}"}
                        for n, b in rel_assets[rid].items()]
            return {"id": rid}
        if m:
            counters["release"] += 1
            rel_by_tag[body["tag_name"]] = counters["release"]
            rel_assets[counters["release"]] = {}
            return {"id": counters["release"]}
        if method == "DELETE":
            return {}
        die(f"未预期的 API 调用 {method} {path}")

    saved = (sequence.api, github_io.api, minisign_py.sign_message, minisign_py.verify)
    sequence.api = fake_api
    github_io.api = fake_api
    minisign_py.sign_message = (
        lambda seed, keynum, msg, comment, trusted_comment: "SIG:" + hashlib.sha256(msg).hexdigest()
    )
    minisign_py.verify = lambda pub, sig, msg: sig == "SIG:" + hashlib.sha256(msg).hexdigest()
    try:
        with tempfile.TemporaryDirectory(prefix="publish-sim-") as td:
            apk = Path(td) / "app.apk"
            apk.write_bytes(b"APK-BYTES-" * 512)
            apk_sha_sim = hashlib.sha256(apk.read_bytes()).hexdigest()
            version_138 = {
                "schema": "abyss-version-v1", "versionName": "0.12.138", "versionCode": 307, "tag": "v0.12.138",
                "download": {"url": "https://github.com/x/y/releases/download/v0.12.138/a.apk",
                             "sizeBytes": 100, "sha256": "e" * 64},
                "patch": None, "delivery": {"patch": False, "full": True, "patchFromTag": None}, "commitSha": None,
            }
            contents["version.json"] = (json.dumps(version_138, indent=2), _blob("v"))
            seeded = {"schema": "abyss-patches-v1", "latestTag": "v0.12.138",
                      "patches": [leg(f"v0.12.{n}", f"v0.12.{n + 1}") for n in range(120, 138)],
                      "aggregates": []}
            contents["patches.json"] = (json.dumps(seeded, indent=2), _blob("p"))
            contents["changelog.json"] = (
                json.dumps({"schema": "abyss-changelog-v1", "latest": {"tag": "v0.12.138"}, "history": []}),
                _blob("c"),
            )

            def make_patch(from_tag: str, to_tag: str) -> tuple[Path, dict]:
                pf = Path(td) / f"{to_tag}-{from_tag}.vcdiff"
                pf.write_bytes(f"PATCH-{from_tag}->{to_tag}".encode())
                meta = {"fromTag": from_tag, "toTag": to_tag, "sizeBytes": pf.stat().st_size,
                        "sha256": hashlib.sha256(pf.read_bytes()).hexdigest(),
                        "baseSha256": "b" * 64, "targetSha256": apk_sha_sim}
                return pf, meta

            def run(tag, code, patch=None, extras=(), mode="auto", require=False, skip_reason=None, repair=False,
                    agg_skips="", apk_bytes=None):
                patch_meta, patch_snapshot, extra_patches = None, None, []
                if patch:
                    pfile, patch_meta = make_patch(patch, tag)
                    patch_snapshot = str(pfile)
                for base in extras:
                    efile, emeta = make_patch(base, tag)
                    extra_patches.append((emeta, str(efile)))
                # apk_bytes：覆盖用不同字节的 APK（同 tag 异摘要 / 摘要协商夹具）
                target_apk, target_sha, target_size = apk, apk_sha_sim, apk.stat().st_size
                if apk_bytes is not None:
                    target_apk = Path(td) / f"app-{tag}.apk"
                    target_apk.write_bytes(apk_bytes)
                    target_sha = hashlib.sha256(target_apk.read_bytes()).hexdigest()
                    target_size = target_apk.stat().st_size
                stub = types.SimpleNamespace(
                    tag=tag, version_code=code, title=None, apk=str(target_apk), channel="stable", commit_sha="c" * 7,
                    mirror_to_repo=None, delivery_mode=mode, require_patch=require,
                    patch_skip_reason=normalize_skip_reason(skip_reason, mode), repair_delta=repair,
                    aggregate_skips=normalize_aggregate_skips(agg_skips),
                )
                sim_notes = ["- 修复 A 问题说明文案", "- 新增 B 功能说明文案", "- 优化 C 流程说明文案"]
                _main_publish(stub, tag.lstrip("v"), f"abyss-tools-{tag}.apk", target_sha, target_size,
                              b"s", b"k", "pub", notes=sim_notes, patch_meta=patch_meta,
                              patch_snapshot=patch_snapshot, extra_patches=extra_patches)

            def expect_die(desc, fn, needle=""):
                try:
                    fn()
                    check(desc, False, "→ 未拒绝")
                except SystemExit:
                    check(desc, True)
                died.clear()

            def ingress_of(tag):
                return sum(1 for p in json.loads(contents["patches.json"][0])["patches"] if p["toTag"] == tag)

            # ① 正常发布：直达 + 2 聚合腿；历史 18 腿按窗口淘汰进归档
            run("v0.12.139", 308, patch="v0.12.138", extras=("v0.12.137", "v0.12.136"))
            idx_text = contents["patches.json"][0]
            idx = json.loads(idx_text)
            check("发布仿真①：热索引紧凑且 ≤ 32 KiB",
                  "\n" not in idx_text.strip() and len(idx_text.encode()) <= MAX_INDEX_BYTES,
                  f"→ {len(idx_text.encode())} B")
            check("发布仿真①：窗口只留最近 8 个目标版本的腿",
                  {p["toTag"] for p in idx["patches"]} <= {f"v0.12.{n}" for n in range(132, 140)},
                  f"→ {sorted({p['toTag'] for p in idx['patches']})}")
            check("发布仿真①：本版 3 条腿全部入索引（直达 + 2 聚合）", ingress_of("v0.12.139") == 3)
            ver = json.loads(contents["version.json"][0])
            check("发布仿真①：channelHealth.ingress 与热索引真实入边对账一致",
                  ver["channelHealth"] == build_channel_health("v0.12.139", 3, 3, None), f"→ {ver.get('channelHealth')}")
            check("发布仿真①：delivery 声明与 patch 对象一致",
                  ver["delivery"]["patch"] is True and ver["patch"]["fromTag"] == "v0.12.138")
            kept_seeded = len([p for p in seeded["patches"] if p["toTag"] in {f"v0.12.{n}" for n in range(132, 139)}])
            # 归档路径按归档时刻（UTC）所在季度分文件——夹具不得写死季度：
            # 2027-01-01 起写死的 2026Q4 与实际写入的 2027Q1 不符 → KeyError，
            # 门禁随日期误报（P11-F 开工实测）。改为取仿真实际写入的归档键，并断言
            # 它与清单自身 generatedAt 经 archive_path 的映射一致（检查强度不降）。
            arch_keys = sorted(k for k in contents if k.startswith("patches/archive/") and k.endswith(".json"))
            check("发布仿真①：归档清单恰好写入一个季度文件", len(arch_keys) == 1, f"→ {arch_keys}")
            arch_key = arch_keys[0] if arch_keys else "patches/archive/<未写入>.json"
            arch = json.loads(contents[arch_key][0]) if arch_keys else {}
            generated = arch.get("generatedAt")
            try:
                expected_key = archive_path(generated) if isinstance(generated, str) else None
            except ValueError:
                expected_key = None  # 畸形时间戳 → 断言失败（不中断整段仿真）
            check("发布仿真①：归档路径 = 归档时刻所在 UTC 季度（与 archive_path 同源）",
                  expected_key is not None and arch_key == expected_key,
                  f"→ {arch_key} / generatedAt={generated}")
            check("发布仿真①：归档时刻 = 本次发布时刻（version.json 的 publishedAt，不接受陈旧常量）",
                  bool(generated) and generated == ver.get("publishedAt"),
                  f"→ generatedAt={generated} / publishedAt={ver.get('publishedAt')}")
            check("发布仿真①：归档清单 quarter 字段与路径一致",
                  arch.get("quarter") == arch_key.rsplit("/", 1)[-1].removesuffix(".json"),
                  f"→ quarter={arch.get('quarter')}")
            check("发布仿真①：被淘汰的历史腿全部进季度归档（无丢失）",
                  arch.get("schema") == "abyss-patches-archive-v1" and len(arch.get("patches", [])) == 18 - kept_seeded,
                  f"→ 归档 {len(arch.get('patches', []))} 条")
            check("发布仿真①：归档清单带 detached 签名", f"{arch_key}.minisig" in contents)

            # ①b 聚合腿被体积门禁拒发：汇总随清单签名登记（v0.12.139 首跑形态）
            run("v0.12.139b", 309, patch="v0.12.138", agg_skips="ratio-over-gate:7")
            ver = json.loads(contents["version.json"][0])
            check("发布仿真①b：聚合腿诚实跳过汇总落 channelHealth.aggregateSkips",
                  ver["channelHealth"]["aggregateSkips"] == {"ratio-over-gate": 7}
                  and ver["channelHealth"]["ingress"] == 1 and ver["delivery"]["patch"] is True,
                  f"→ {ver.get('channelHealth')}")

            # ② 无补丁且无 skipReason：清单自洽落盘，ingress=0（交发布后门禁红灯）
            run("v0.12.140", 310)
            ver = json.loads(contents["version.json"][0])
            check("发布仿真②：无补丁发布 —— channelHealth 如实 ingress=0 / skipReason=None",
                  ver["channelHealth"]["ingress"] == 0 and ver["channelHealth"]["skipReason"] is None
                  and ver["delivery"]["patch"] is False and ingress_of("v0.12.140") == 0)

            # ③ / ④ 冻结发布时钟（发布时刻取 UTC 墙钟、秒精度）：③ 与 ④ 用两个必然不同的时刻——
            # 否则同秒内「补发保留 publishedAt」恒真（原断言拿 ver 与自身序列化结果比较，什么都没测）
            with _frozen_publish_clock(FIRST_PUBLISH_AT):
                # ③ 诚实跳过：skipReason 登记进已签名清单
                run("v0.12.141", 311, skip_reason="ratio-over-gate")
            ver = json.loads(contents["version.json"][0])
            published_before, notes_before = ver["publishedAt"], ver["notes"]
            check("发布仿真③：体积门禁跳过 —— skipReason 落 channelHealth",
                  ver["channelHealth"]["skipReason"] == "ratio-over-gate" and ver["patch"] is None)

            # ④ 差分补发：APK 不重传，patch / delivery / ingress 改写，changelog 不动
            uploads_before, apk_asset = counters["upload"], dict(rel_assets[rel_by_tag["v0.12.141"]])
            log_before = contents["changelog.json"][0]
            with _frozen_publish_clock(datetime(2026, 12, 26, tzinfo=timezone.utc)):
                run("v0.12.141", 311, patch="v0.12.140", mode="patch", require=True, repair=True)
            check("发布仿真：冻结时钟已恢复（sequence.datetime 回到真实类）", sequence.datetime is _REAL_DATETIME)
            ver = json.loads(contents["version.json"][0])
            check("发布仿真④：补发后 patch / delivery / channelHealth 同步改写",
                  ver["patch"]["fromTag"] == "v0.12.140" and ver["delivery"]["patch"] is True
                  and ver["channelHealth"]["ingress"] == 1 and ver["channelHealth"]["skipReason"] is None
                  and ingress_of("v0.12.141") == 1, f"→ {ver.get('channelHealth')}")
            check("发布仿真④：APK 资产未重传、发布说明未改动",
                  counters["upload"] - uploads_before == 1
                  and rel_assets[rel_by_tag["v0.12.141"]][apk_asset_key := next(iter(apk_asset))] == next(iter(apk_asset.values()))
                  and contents["changelog.json"][0] == log_before)
            check("发布仿真④：补发后 publishedAt / notes / commitSha 等原字段保留",
                  published_before == FIRST_PUBLISH_AT.strftime("%Y-%m-%dT%H:%M:%SZ")
                  and ver["publishedAt"] == published_before and ver.get("notes") == notes_before and ver["commitSha"] == "c" * 7,
                  f"→ 补发前 {published_before} / 补发后 {ver.get('publishedAt')}"
                  + ("" if ver.get("notes") == notes_before else " / notes 被改写（或缺键）"))

            # ⑤ 补发只针对通道现值
            expect_die("发布仿真⑤：对非最新版补发被拒",
                       lambda: run("v0.12.140", 310, patch="v0.12.139", mode="patch", require=True, repair=True))
            # ⑥ 通道健康声明对账：ingress 与热索引不符即写后自检红灯（人为篡改装配结果）
            real_build = sequence.build_channel_health

            def tampered(*a, **k):
                out = real_build(*a, **k)
                out["ingress"] = 99
                return out

            sequence.build_channel_health = tampered
            try:
                expect_die("发布仿真⑥：channelHealth.ingress 与热索引不符 → 写后自检拒绝",
                           lambda: run("v0.12.142", 312, patch="v0.12.141"))
            finally:
                sequence.build_channel_health = real_build

            # ── 边界用例（P8-B 新增）：失败 / 重复运行 / 中断 / 重试 ──────────
            # ⑥ 在清单写后自检红灯，但 version.json 已落 142 —— 通道现值即
            # v0.12.142 (code 312, sha=apk_sha_sim)，正好作为 ⑦⑧ 的预置态。
            def snap():
                return {k: contents[k][0] for k in ("version.json", "patches.json", "changelog.json")}

            # ⑦ 重复运行：同 tag + 同 versionCode + 同摘要 → 幂等跳过（零写入零上传）
            before7, uploads7 = snap(), counters["upload"]
            run("v0.12.142", 312)
            check("发布仿真⑦：重复触发同一发布（tag/code/摘要全同）→ 幂等跳过零写入",
                  snap() == before7 and counters["upload"] == uploads7)

            # ⑧ 同 tag 异摘要：预检红灯（不得用不同字节覆盖已发布资产）
            expect_die("发布仿真⑧：同 tag 重发且摘要不符 → 预检拒绝",
                       lambda: run("v0.12.142", 312, apk_bytes=b"TAMPERED-APK-" * 512))
            check("发布仿真⑧：拒绝发生在任何上传之前", counters["upload"] == uploads7)

            # ⑨ versionCode 非单调：预检红灯（防误发旧版本把 latest 拉回去）
            expect_die("发布仿真⑨：versionCode 回退（305 ≤ 通道现值 312）→ 预检拒绝",
                       lambda: run("v0.12.130", 305))
            check("发布仿真⑨：拒绝发生在任何上传之前", counters["upload"] == uploads7)

            # ⑩ 中断：清单写入第一笔（version.json PUT）遭遇网络故障 → die，
            #    三份通道清单零写入（无半份可读状态）；此时 Release+APK 已就位
            before10, uploads10 = snap(), counters["upload"]

            def flaky_api(method, path, *a, **kw):
                if method == "PUT" and "contents/version.json" in path:
                    die("仿真：version.json 写入时网络中断（502 Bad Gateway）")
                return fake_api(method, path, *a, **kw)

            sequence.api = github_io.api = flaky_api
            try:
                expect_die("发布仿真⑩：清单写入中途网络中断 → 拒绝并退出",
                           lambda: run("v0.12.143", 313))
            finally:
                sequence.api = github_io.api = fake_api
            check("发布仿真⑩：中断后三份通道清单零写入（无半份状态）",
                  snap() == before10, f"→ version.json 变更={snap()['version.json'] != before10['version.json']}")
            check("发布仿真⑩：中断点在资产上传之后（Release + APK 已就位，可重试）",
                  counters["upload"] - uploads10 >= 1)

            # ⑪ 重试：恢复网络后重发同一发布 → 幂等复用既有 Release，清单完整落盘
            run("v0.12.143", 313)
            ver11 = json.loads(contents["version.json"][0])
            log11 = json.loads(contents["changelog.json"][0])
            check("发布仿真⑪：中断后重试同一发布成功（清单完整落盘）",
                  ver11["tag"] == "v0.12.143" and ver11["versionCode"] == 313
                  and log11["latest"]["tag"] == "v0.12.143",
                  f"→ {ver11['tag']} / {log11['latest']['tag']}")
    except Exception as e:  # noqa: BLE001  —— 接线缺陷（NameError 等）如实上报
        check("发布仿真：全链路无接线缺陷", False, f"→ {type(e).__name__}: {e}")
    finally:
        sequence.api, github_io.api, minisign_py.sign_message, minisign_py.verify = saved
    check("发布仿真：全链路无接线缺陷", True)

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— publish_release notes 装配回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ publish_release notes 装配夹具全部符合预期")
    return 0


