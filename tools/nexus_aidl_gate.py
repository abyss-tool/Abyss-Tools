#!/usr/bin/env python3
"""nexus_aidl_gate.py —— 归墟 AIDL 契约唯一性与方法/字段清单门禁（N-NXS-003 §6 / D-6）。

背景：`core/linux-runtime` 已有 13 份 AIDL，且文档登记「主壳保留逐字副本、
两份需人工同步」的缺陷。归墟新增契约前先立门禁，防止第三份漂移源。
AIDL 与 Parcelable 数据类统一落在 `core/linux-runtime/src/main/aidl`（本仓
AIDL 唯一白名单目录，N-LANG-001 §3.1）；:app 侧只保留映射与实现：
  A-1  契约文件唯一：`INexusRuntime.aidl` / `NexusSessionGrantData.aidl` /
       `NexusCapabilityData.aidl` / `CallerIdentityData.aidl` /
       `NexusRuntimeInfoData.aidl` / `NexusExecResultData.aidl` 各只允许一份
       （按 basename 全仓查重）。
  A-2  方法清单：`INexusRuntime` 必须声明 getRuntimeInfo / issueGrant /
       revokeGrant / isAlive / exec / readExecOutput 六个方法
       （exec 与 readExecOutput 是归墟执行通道，脱离 Shizuku 的关键）。
  A-3  字段清单：五个 Parcelable 数据类的字段顺序必须与契约一致
       （grantId / certDigest / uid / packageName / capabilities /
       issuedAtEpochMs / ttlMs / execId / exitCode 等）。
  A-4  禁止反射替代契约：归墟包内不得出现 DexClassLoader/PathClassLoader。

用法：
  python3 tools/nexus_aidl_gate.py
  python3 tools/nexus_aidl_gate.py --self-test
退出码：0 通过 / 1 违规 / 2 环境错误。
"""

from __future__ import annotations

import re
import sys
import tempfile
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
AIDL_ROOT = ROOT / "core/linux-runtime/src/main/aidl/com/abyss/tools/nexus"
KOTLIN_ROOT = ROOT / "core/linux-runtime/src/main/kotlin/com/abyss/tools/nexus"
APP_NEXUS_ROOT = ROOT / "app/src/main/kotlin/com/abyss/tools/nexus"

EXPECTED_FILES = (
    "INexusRuntime.aidl",
    "NexusSessionGrantData.aidl",
    "NexusCapabilityData.aidl",
    "CallerIdentityData.aidl",
    "NexusRuntimeInfoData.aidl",
    "NexusExecResultData.aidl",
)
REQUIRED_METHODS = ("getRuntimeInfo", "issueGrant", "revokeGrant", "isAlive", "exec", "readExecOutput", "shutdown")
FORBIDDEN_REFLECTION = re.compile(r"\b(?:DexClassLoader|PathClassLoader)\b")

FIELD_CONTRACTS = {
    "CallerIdentityData": ["uid", "packageName", "certDigest"],
    "NexusCapabilityData": ["capabilities"],
    "NexusSessionGrantData": [
        "grantId", "certDigest", "uid", "packageName",
        "capabilities", "issuedAtEpochMs", "ttlMs",
    ],
    "NexusRuntimeInfoData": ["pid", "uid", "niceName", "alive", "phase", "capabilities"],
    "NexusExecResultData": [
        "execId", "exitCode", "stdout", "stderr", "stdoutLength", "stderrLength",
        "truncated", "timedOut", "streamAbandoned",
    ],
}


def check_aidl_unique() -> list[str]:
    errors: list[str] = []
    for name in EXPECTED_FILES:
        path = AIDL_ROOT / name
        if not path.exists():
            try:
                rel = str(path.relative_to(ROOT))
            except ValueError:
                rel = path.name
            errors.append(f"缺少契约文件：{rel}")
    counter: Counter[str] = Counter()
    for path in ROOT.rglob("*.aidl"):
        if ".git" in path.parts or "build" in path.parts:
            continue
        counter[path.name] += 1
    for name, count in counter.items():
        if name in EXPECTED_FILES and count > 1:
            errors.append(f"AIDL 契约 {name} 出现 {count} 份（A-1 唯一性）")
    return errors


def parse_methods(interface_text: str) -> list[str]:
    body = re.search(r"interface\s+INexusRuntime\s*\{(.*)\}", interface_text, re.S)
    if not body:
        return []
    return re.findall(r"\b(\w+)\s*\(", body.group(1))


def check_methods(interface_text: str) -> list[str]:
    methods = parse_methods(interface_text)
    missing = [m for m in REQUIRED_METHODS if m not in methods]
    return [f"INexusRuntime 缺少方法 {m}（A-2）" for m in missing]


def parse_data_class_fields(text: str, class_name: str) -> list[str]:
    m = re.search(rf"data class {class_name}\s*\((.*?)\)\s*:", text, re.S)
    if not m:
        return []
    return re.findall(r"val\s+(\w+)\s*:", m.group(1))


def check_fields(kotlin_text: str) -> list[str]:
    errors: list[str] = []
    for class_name, expected in FIELD_CONTRACTS.items():
        actual = parse_data_class_fields(kotlin_text, class_name)
        if actual != expected:
            errors.append(
                f"{class_name} 字段顺序不符（A-3）：期望 {expected}，实际 {actual}",
            )
    return errors


def check_no_reflection(kotlin_text: str) -> list[str]:
    if FORBIDDEN_REFLECTION.search(kotlin_text):
        return ["归墟包内不得用 DexClassLoader/PathClassLoader 替代 AIDL 契约（A-4）"]
    return []


def run_checks() -> list[str]:
    errors: list[str] = []
    errors += check_aidl_unique()
    interface_path = AIDL_ROOT / "INexusRuntime.aidl"
    interface_text = interface_path.read_text(encoding="utf-8") if interface_path.exists() else ""
    errors += check_methods(interface_text)
    kotlin_texts = []
    for kt in KOTLIN_ROOT.glob("*.kt"):
        kotlin_texts.append(kt.read_text(encoding="utf-8"))
    kotlin_all = "\n".join(kotlin_texts)
    errors += check_fields(kotlin_all)
    errors += check_no_reflection(kotlin_all)
    app_texts = [kt.read_text(encoding="utf-8") for kt in APP_NEXUS_ROOT.glob("*.kt")]
    errors += check_no_reflection("\n".join(app_texts))
    return errors


def self_test() -> int:
    failed = 0

    def check(desc: str, ok: bool, detail: str = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    good_interface = """
interface INexusRuntime {
    NexusRuntimeInfoData getRuntimeInfo();
    NexusSessionGrantData issueGrant(in CallerIdentityData caller, in NexusCapabilityData required);
    void revokeGrant(String grantId);
    boolean isAlive();
    NexusExecResultData exec(in NexusSessionGrantData grant, String command, long timeoutMs, int maxStreamBytes);
    String readExecOutput(String execId, int stream, int offset);
    void shutdown();
}
"""
    check("七方法齐全通过", not check_methods(good_interface), str(check_methods(good_interface)))
    check("缺执行方法必须被拒", bool(check_methods("interface INexusRuntime { boolean isAlive(); void exec(); }")))
    check("缺方法必须被拒", bool(check_methods("interface INexusRuntime { boolean isAlive(); }")))

    good_fields = """
data class CallerIdentityData(
    val uid: Int,
    val packageName: String,
    val certDigest: String,
) : Parcelable
data class NexusCapabilityData(
    val capabilities: IntArray,
) : Parcelable
data class NexusSessionGrantData(
    val grantId: String,
    val certDigest: String,
    val uid: Int,
    val packageName: String,
    val capabilities: IntArray,
    val issuedAtEpochMs: Long,
    val ttlMs: Long,
) : Parcelable
data class NexusRuntimeInfoData(
    val pid: Int,
    val uid: Int,
    val niceName: String,
    val alive: Boolean,
    val phase: String,
    val capabilities: IntArray,
) : Parcelable
data class NexusExecResultData(
    val execId: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val stdoutLength: Int,
    val stderrLength: Int,
    val truncated: Boolean,
    val timedOut: Boolean,
    val streamAbandoned: Boolean,
) : Parcelable
"""
    check("grant 字段顺序通过", not check_fields(good_fields), str(check_fields(good_fields)))
    bad_fields = good_fields.replace("val ttlMs: Long,", "val ttl: Long,")
    check("字段漂移必须被拒", bool(check_fields(bad_fields)))

    check("反射替代契约必须被拒", bool(check_no_reflection("val x = DexClassLoader(...)")))
    check("无反射通过", not check_no_reflection("val x = 1"))

    with tempfile.TemporaryDirectory() as td:
        global AIDL_ROOT
        old = AIDL_ROOT
        try:
            AIDL_ROOT = Path(td)
            (Path(td) / "INexusRuntime.aidl").write_text(
                good_interface, encoding="utf-8",
            )
            (Path(td) / "NexusSessionGrantData.aidl").write_text(
                "parcelable NexusSessionGrantData;", encoding="utf-8",
            )
            check("契约缺失必须被拒", bool(check_aidl_unique()))
        finally:
            AIDL_ROOT = old

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— nexus_aidl_gate 自测失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ nexus_aidl_gate 全部夹具符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    errors = run_checks()
    if errors:
        print("::error::nexus_aidl_gate 发现以下问题：", file=sys.stderr)
        for e in errors:
            print(f"  · {e}", file=sys.stderr)
        return 1
    print("✅ nexus_aidl_gate 通过：契约唯一 / 六方法齐全 / 字段顺序一致 / 无反射替代")
    return 0


if __name__ == "__main__":
    sys.exit(main())
