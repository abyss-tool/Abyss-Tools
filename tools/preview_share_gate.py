#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""N-FPV-010 · 文件预览分享入口门禁（preview_share_gate.py）

守什么：
  PS-01 AndroidManifest 可解析
  PS-02 存在 action=android.intent.action.SEND 的 intent-filter
  PS-03 该 filter 含 android.intent.category.DEFAULT
        （官方：接收隐式 intent 必须在 intent-filter 中添加 CATEGORY_DEFAULT，
         否则不会有隐式 intent 解析到该组件）
  PS-04 该 filter 的 <data> 必须带 android:mimeType；
        只写 android:scheme 视为红 —— 分享载荷在 EXTRA_STREAM / ClipData，不在 data Uri
  PS-05 承载组件 android:exported="true"（否则系统无法跨进程拉起）
  PS-06 出站分享点：**携带 Uri**（EXTRA_STREAM / ClipData / content Uri）的
        ACTION_SEND 附近需显式 FLAG_GRANT_READ_URI_PERMISSION
        （Android 18 起系统不再自动授予隐式 URI 权限）—— 默认 WARN，--strict 时 FAIL。
        纯文本分享（type=text/plain + EXTRA_TEXT，如 preview 模块的 sharePlainText）
        不涉及 URI 授权，不告警。

纪律：fail-closed。规则失灵（脚本自身跑不通 / 夹具无效）也必须 exit 1，不静默通过。

用法：
  python3 tools/preview_share_gate.py --manifest app/src/main/AndroidManifest.xml
  python3 tools/preview_share_gate.py --manifest ... --src app/src/main --strict
  python3 tools/preview_share_gate.py --self-test

退出码：0 通过｜1 失败｜2 用法错误
"""

import argparse
import os
import re
import sys
import tempfile
import xml.etree.ElementTree as ET

A = "http://schemas.android.com/apk/res/android"
SEND = "android.intent.action.SEND"
DEFAULT = "android.intent.category.DEFAULT"

CONTAINERS = ("activity", "activity-alias")


def _tag(e):
    return e.tag.rsplit("}", 1)[-1] if "}" in e.tag else e.tag


def _attr(e, name):
    return e.get("{%s}%s" % (A, name))


def collect_send_filters(root):
    """返回 [(宿主元素, filter元素)]，宿主仅 activity / activity-alias。"""
    out = []
    for host in root.iter():
        if _tag(host) not in CONTAINERS:
            continue
        for f in host:
            if _tag(f) != "intent-filter":
                continue
            actions = [_attr(x, "name") for x in f if _tag(x) == "action"]
            if SEND in actions:
                out.append((host, f))
    return out


def check_manifest(path):
    """返回 (errors, warnings)；errors 非空即失败。"""
    errs, warns = [], []
    try:
        tree = ET.parse(path)
        root = tree.getroot()
    except Exception as e:  # noqa: BLE001 - fail-closed，任何解析失败都拒绝
        return (["PS-01 manifest 无法解析：%s" % e], warns)

    filters = collect_send_filters(root)
    if not filters:
        errs.append(
            "PS-02 未发现任何 action=%s 的 intent-filter：本应用不会出现在系统分享面板"
            "（Android Sharesheet）。" % SEND
        )
        return (errs, warns)

    for host, f in filters:
        who = _attr(host, "name") or "<unnamed>"

        cats = [_attr(x, "name") for x in f if _tag(x) == "category"]
        if DEFAULT not in cats:
            errs.append(
                "PS-03 [%s] intent-filter 缺 %s：接收隐式 intent 必须在 filter 中声明该类，"
                "否则不会有隐式 intent 解析到本组件。" % (who, DEFAULT)
            )

        data = [x for x in f if _tag(x) == "data"]
        mimes = [_attr(d, "mimeType") for d in data if _attr(d, "mimeType")]
        schemes = [_attr(d, "scheme") for d in data if _attr(d, "scheme")]
        if not mimes:
            hint = "（检测到 scheme=%s）" % ",".join(schemes) if schemes else ""
            errs.append(
                "PS-04 [%s] <data> 未声明 android:mimeType%s：分享的 Uri 位于 "
                "EXTRA_STREAM / ClipData，不在 data Uri，写 scheme 等于永不匹配。"
                % (who, hint)
            )

        if (_attr(host, "exported") or "").lower() != "true":
            errs.append(
                "PS-05 [%s] 未声明 android:exported=\"true\"：跨进程无法拉起，"
                "分享面板中不可点。" % who
            )

    return (errs, warns)


SEND_CALL = re.compile(r"Intent\s*\(\s*(?:Intent\.)?ACTION_SEND")
GRANT = re.compile(r"FLAG_GRANT_READ_URI_PERMISSION|setClipData\s*\(")
# 只对「带 Uri 载荷」的分享告警：EXTRA_STREAM / clipData / content Uri 构造
URI_PAYLOAD = re.compile(r"EXTRA_STREAM|clipData\s*=|ClipData\.newUri|content://|Uri\.fromFile")


def check_sources(src_root):
    """出站分享点扫描：只对「带 Uri 载荷」的 ACTION_SEND 做邻近窗口检查。

    纯文本分享（EXTRA_TEXT + text/plain）不涉及 URI 授权，不产生告警 ——
    否则会把 preview 模块合法的 sharePlainText 误判成红线。
    """
    errs, warns = [], []
    if not src_root:
        return (errs, warns)
    if not os.path.isdir(src_root):
        # fail-closed：显式给了 --src 却不存在，说明路径写错（例如 app 用
        # src/main/kotlin 而误写 src/main/java）。静默扫空会让门禁假绿。
        errs.append("PS-06 --src 路径不存在：%s（fail-closed，检查源目录拼写）" % src_root)
        return (errs, warns)
    for dirpath, _dirnames, filenames in os.walk(src_root):
        for fn in filenames:
            if not fn.endswith((".kt", ".java")):
                continue
            p = os.path.join(dirpath, fn)
            try:
                lines = open(p, encoding="utf-8", errors="replace").read().splitlines()
            except OSError as e:
                errs.append("PS-06 读取失败 %s：%s" % (p, e))
                continue
            for i, line in enumerate(lines):
                if "ACTION_SEND" not in line or "import " in line:
                    continue
                if not SEND_CALL.search(line):
                    continue
                window = "\n".join(lines[i:i + 20])
                if not URI_PAYLOAD.search(window):
                    continue
                if not GRANT.search(window):
                    warns.append(
                        "PS-06 %s:%d 出站 ACTION_SEND 携带 Uri 但未显式授予读权限"
                        "（Android 18 起系统不再自动授予隐式 URI 权限）"
                        % (os.path.relpath(p, src_root), i + 1)
                    )
    return (errs, warns)


GOOD_MANIFEST = """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.abyss.tools">
  <application>
    <activity android:name=".PreviewOpenActivity" android:exported="true">
      <intent-filter>
        <action android:name="android.intent.action.SEND" />
        <category android:name="android.intent.category.DEFAULT" />
        <data android:mimeType="*/*" />
      </intent-filter>
    </activity>
  </application>
</manifest>
"""

NO_SEND = GOOD_MANIFEST.replace("android.intent.action.SEND", "android.intent.action.VIEW")
NO_DEFAULT = GOOD_MANIFEST.replace("<category android:name=\"android.intent.category.DEFAULT\" />", "")
SCHEME_ONLY = GOOD_MANIFEST.replace('<data android:mimeType="*/*" />',
                                    '<data android:scheme="content" />')
NOT_EXPORTED = GOOD_MANIFEST.replace('android:exported="true"', 'android:exported="false"')

BAD_KT = """
val i = Intent(Intent.ACTION_SEND)
i.type = "application/pdf"
i.putExtra(Intent.EXTRA_STREAM, uri)
startActivity(Intent.createChooser(i, null))
"""
GOOD_KT = """
val i = Intent(Intent.ACTION_SEND)
i.type = "application/pdf"
i.putExtra(Intent.EXTRA_STREAM, uri)
i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
startActivity(Intent.createChooser(i, null))
"""
PLAIN_KT = """
val i = Intent(Intent.ACTION_SEND)
i.type = "text/plain"
i.putExtra(Intent.EXTRA_TEXT, text.take(200_000))
startActivity(Intent.createChooser(i, null))
"""


def self_test():
    """每个坏夹具必须被拒；好夹具必须放行。规则失灵即失败。"""
    cases = []
    with tempfile.TemporaryDirectory() as d:
        def w(name, text):
            p = os.path.join(d, name)
            open(p, "w", encoding="utf-8").write(text)
            return p

        cases.append(("好输入必须通过", w("good.xml", GOOD_MANIFEST), [], True))
        cases.append(("缺 ACTION_SEND 必须拒", w("nosend.xml", NO_SEND), [], False))
        cases.append(("缺 CATEGORY_DEFAULT 必须拒", w("nodefault.xml", NO_DEFAULT), [], False))
        cases.append(("只写 scheme 必须拒", w("scheme.xml", SCHEME_ONLY), [], False))
        cases.append(("未导出必须拒", w("notexported.xml", NOT_EXPORTED), [], False))
        cases.append(("坏 XML 必须拒", w("broken.xml", "<manifest><application>"), [], False))

        srcdir = os.path.join(d, "src")
        os.makedirs(srcdir)
        w(os.path.join("src", "Bad.kt"), BAD_KT)
        cases.append(("出站未授权（strict）必须拒",
                      w("good.xml", GOOD_MANIFEST), [srcdir, True], False))

        srcdir2 = os.path.join(d, "src2")
        os.makedirs(srcdir2)
        w(os.path.join("src2", "Good.kt"), GOOD_KT)
        cases.append(("出站已授权必须通过", w("good2.xml", GOOD_MANIFEST), [srcdir2, True], True))

        srcdir3 = os.path.join(d, "src3")
        os.makedirs(srcdir3)
        w(os.path.join("src3", "Plain.kt"), PLAIN_KT)
        cases.append(("纯文本分享不告警（strict）通过", w("good3.xml", GOOD_MANIFEST), [srcdir3, True], True))

        ok = 0
        for label, mf, extra, expect_pass in cases:
            errs, warns = check_manifest(mf)
            if extra:
                e2, w2 = check_sources(extra[0])
                errs += e2
                warns += w2
                if extra[1] and warns:
                    errs += warns
                    warns = []
            passed = not errs
            mark = "OK " if passed == expect_pass else "BAD"
            if passed == expect_pass:
                ok += 1
            print("  [%s] %-24s 期望=%s 实际=%s errs=%d warns=%d"
                  % (mark, label, "pass" if expect_pass else "fail",
                     "pass" if passed else "fail", len(errs), len(warns)))
            if passed != expect_pass:
                for e in errs:
                    print("        ! " + e)

        print("SELF-TEST %s (%d/%d)" % ("OK" if ok == len(cases) else "FAILED", ok, len(cases)))
        return 0 if ok == len(cases) else 1


def main(argv):
    ap = argparse.ArgumentParser(add_help=True)
    ap.add_argument("--manifest")
    ap.add_argument("--src")
    ap.add_argument("--strict", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    args = ap.parse_args(argv)

    if args.self_test:
        return self_test()
    if not args.manifest:
        print("用法：--manifest <AndroidManifest.xml> [--src <源码根>] [--strict] | --self-test",
              file=sys.stderr)
        return 2
    if not os.path.isfile(args.manifest):
        print("PS-01 manifest 不存在：%s" % args.manifest, file=sys.stderr)
        return 1

    errs, warns = check_manifest(args.manifest)
    e2, w2 = check_sources(args.src)
    errs += e2
    warns += w2

    for w in warns:
        print("WARN  " + w)
    for e in errs:
        print("FAIL  " + e)

    if errs:
        print("\n门禁失败：%d 项红线" % len(errs))
        return 1
    if warns and args.strict:
        print("\n门禁失败（--strict）：%d 项告警升级为硬失败" % len(warns))
        return 1
    print("\n门禁通过%s" % ("（含 %d 项告警）" % len(warns) if warns else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
