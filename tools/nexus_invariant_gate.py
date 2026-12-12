#!/usr/bin/env python3
"""nexus_invariant_gate.py —— 归墟引擎静态不变式门禁（N-NXS-002 / ADR-020）。

校验项（每项对应一条 V 用例）：
  I-1  放行纪律：`PrivilegeSnapshot.allows` 仍是唯一放行入口；代码中不得出现
       「活跃 Provider」硬判定标识符（activeProvider / isActiveProvider /
       currentProviderId / isNexusActive）。
  I-2  取权入口唯一：`interface PrivilegeClient` 全仓只定义一次，且
       `NexusGrantIssuer` 只有一个实现类（授权动作 = 1）。
  I-3  Provider：`ProviderId` 恰 7 项，含 `ABYSS_NEXUS("归墟引擎")`；
       能力面只标 `BASELINE_CAPS`，不得与 FOLLOW_STARTUP/PERSISTENT_CONFIG
       同行虚标（Q-25）。
  I-4  纯 JVM：`:core:privilege` 源集内零 `import android.` / `androidx.`，
       零 AIDL 生成物。
  I-5  targetSdk 钉 28：AppInfo 与 app/build.gradle.kts 同源。
  I-6  净室：仓库内无 busybox / resetprop / libamiru / libcallsite /
       libshizuposed / libpine 等上游二进制或 XStealth 符号（代码源集）。
  I-7  作用域：`HookScope.DEFAULT_FORBID` 必含 system_server / zygote / :remote。
  I-8  模块登记：settings.gradle.kts 恰一次 include(":core:privilege")。

用法：
  python3 tools/nexus_invariant_gate.py             # 正式校验
  python3 tools/nexus_invariant_gate.py --self-test # 门禁自测（坏输入必须被拒）
退出码：0 通过 / 1 存在违规 / 2 运行环境错误。
"""

from __future__ import annotations

import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PROVIDER = ROOT / "core/shell/src/main/kotlin/com/abyss/tools/core/shell/PrivilegedProvider.kt"
SETTINGS = ROOT / "settings.gradle.kts"
PRIVILEGE_SRC = ROOT / "core/privilege/src/main"
APPINFO = ROOT / "core/common/src/main/kotlin/com/abyss/tools/core/common/AppInfo.kt"
APP_GRADLE = ROOT / "app/build.gradle.kts"
HOOK_POLICY = ROOT / "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/NexusHookPolicy.kt"

ACTIVE_PROVIDER_RE = re.compile(
    r"\b(?:activeProvider|isActiveProvider|currentProviderId|isNexusActive)\b"
)
ENUM_ENTRY_RE = re.compile(r"\b[A-Z][A-Z0-9_]*\s*\(\s*\"[^\"]+\"")
ANDROID_IMPORT_RE = re.compile(r"^\s*import\s+(?:android|androidx)\.", re.MULTILINE)
TARGET_SDK_RE = re.compile(r"TARGET_SDK:\s*Int\s*=\s*(\d+)")
GRADLE_TARGET_RE = re.compile(r"\btargetSdk\s*=\s*(\d+)")
FORBIDDEN_BINARIES = (
    "busybox", "resetprop", "libamiru", "libcallsite", "libshizuposed", "libpine",
)
UPSTREAM_SYMBOL_RE = re.compile(r"XStealth", re.IGNORECASE)


def check_provider_enum(text: str) -> list[str]:
    errors: list[str] = []
    m = re.search(r"enum class ProviderId\(.*?\)\s*\{(.*?)\n\}", text, re.S)
    if not m:
        return ["PrivilegedProvider.kt: 找不到 ProviderId 枚举体"]
    body = m.group(1)
    entries = ENUM_ENTRY_RE.findall(body)
    if len(entries) != 7:
        errors.append(f"ProviderId 应为 7 项，实际 {len(entries)}（V-001）")
    if "ABYSS_NEXUS(\"归墟引擎\")" not in body:
        errors.append("ProviderId 缺少 ABYSS_NEXUS(\"归墟引擎\")（V-001）")
    caps_line = next(
        (ln for ln in text.splitlines() if "ProviderId.ABYSS_NEXUS to" in ln),
        "",
    )
    if "BASELINE_CAPS" not in caps_line:
        errors.append("ABYSS_NEXUS 未标 BASELINE_CAPS（V-001）")
    if "FOLLOW_STARTUP" in caps_line or "PERSISTENT_CONFIG" in caps_line:
        errors.append("ABYSS_NEXUS 能力位虚标 FOLLOW_STARTUP/PERSISTENT_CONFIG（Q-25）")
    return errors


def check_settings(text: str) -> list[str]:
    count = text.count('include(":core:privilege")')
    if count != 1:
        return [f"settings.gradle.kts 应恰一次 include(\":core:privilege\")，实际 {count}"]
    return []


def check_privilege_pure() -> list[str]:
    errors: list[str] = []
    if not PRIVILEGE_SRC.exists():
        return [":core:privilege 源集缺失"]
    for kt in PRIVILEGE_SRC.rglob("*.kt"):
        text = kt.read_text(encoding="utf-8")
        if ANDROID_IMPORT_RE.search(text):
            try:
                rel = str(kt.relative_to(ROOT))
            except ValueError:
                rel = kt.name
            errors.append(f"{rel} 含 android/androidx import（破坏纯 JVM 边界）")
    if list(PRIVILEGE_SRC.rglob("*.aidl")):
        errors.append(":core:privilege 内不得有 AIDL 生成物")
    return errors


def check_sdk_pins() -> list[str]:
    errors: list[str] = []
    appinfo = APPINFO.read_text(encoding="utf-8")
    gradle = APP_GRADLE.read_text(encoding="utf-8")
    m = TARGET_SDK_RE.search(appinfo)
    if not m or m.group(1) != "28":
        errors.append("AppInfo.TARGET_SDK 必须为 28（I-5 / ADR-003）")
    g = GRADLE_TARGET_RE.search(gradle)
    if not g or g.group(1) != "28":
        errors.append("app/build.gradle.kts targetSdk 必须为 28（I-5 / ADR-003）")
    return errors


def check_hook_scope() -> list[str]:
    text = HOOK_POLICY.read_text(encoding="utf-8") if HOOK_POLICY.exists() else ""
    missing = [p for p in ("system_server", "zygote", ":remote") if f'"{p}"' not in text]
    return [f"HookScope.DEFAULT_FORBID 缺少 {p}（V-014）" for p in missing]


def check_cleanroom() -> list[str]:
    errors: list[str] = []
    for path in ROOT.rglob("*"):
        if not path.is_file() or ".git" in path.parts or "build" in path.parts:
            continue
        name = path.name.lower()
        if any(name.startswith(b) for b in FORBIDDEN_BINARIES):
            errors.append(f"发现上游二进制/可执行：{path.relative_to(ROOT)}（I-6 / FG-2）")
    for base in ("app", "core", "feature"):
        for path in (ROOT / base).rglob("*.kt"):
            if "/build/" in str(path):
                continue
            if UPSTREAM_SYMBOL_RE.search(path.read_text(encoding="utf-8")):
                errors.append(f"代码中出现 XStealth 符号：{path.relative_to(ROOT)}（V-021）")
    return errors


def check_interfaces() -> list[str]:
    errors: list[str] = []
    interface_defs: list[str] = []
    issuer_defs: list[str] = []
    for base in ("app", "core", "feature"):
        for path in (ROOT / base).rglob("*.kt"):
            if "/build/" in str(path):
                continue
            text = path.read_text(encoding="utf-8")
            if re.search(r"\binterface\s+PrivilegeClient\b", text):
                interface_defs.append(str(path.relative_to(ROOT)))
            if re.search(r"\bclass\s+NexusGrantIssuer\b", text):
                issuer_defs.append(str(path.relative_to(ROOT)))
            if ACTIVE_PROVIDER_RE.search(text):
                errors.append(f"{path.relative_to(ROOT)} 出现「活跃 Provider」硬判定标识符（V-003）")
    if len(interface_defs) != 1:
        errors.append(f"PrivilegeClient 接口应只定义一次，实际 {len(interface_defs)}：{interface_defs}")
    if len(issuer_defs) != 1:
        errors.append(f"NexusGrantIssuer 应只定义一次（授权动作=1），实际 {len(issuer_defs)}：{issuer_defs}")
    return errors


def run_checks() -> list[str]:
    errors: list[str] = []
    errors += check_provider_enum(PROVIDER.read_text(encoding="utf-8"))
    errors += check_settings(SETTINGS.read_text(encoding="utf-8"))
    errors += check_privilege_pure()
    errors += check_sdk_pins()
    errors += check_hook_scope()
    errors += check_cleanroom()
    errors += check_interfaces()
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

    good = """
enum class ProviderId(val displayName: String) {
    SHIZUKU("Shizuku"),
    STELLAR("Stellar"),
    SHEVERY("Shevery"),
    AXMANAGER("AxManager"),
    SHIZUKU_PLUS("Shizuku+"),
    SUI("Sui"),
    ABYSS_NEXUS("归墟引擎"),
}
ProviderId.ABYSS_NEXUS to BASELINE_CAPS,
"""
    check("七变体通过", not check_provider_enum(good), str(check_provider_enum(good)))

    six = good.replace("    ABYSS_NEXUS(\"归墟引擎\"),\n", "")
    check("六变体必须被拒", any("7 项" in e for e in check_provider_enum(six)))

    fake = good
    fake_caps = fake.replace(
        "ProviderId.ABYSS_NEXUS to BASELINE_CAPS",
        "ProviderId.ABYSS_NEXUS to BASELINE_CAPS + ProviderCapability.FOLLOW_STARTUP",
    )
    check("能力位虚标必须被拒", any("虚标" in e for e in check_provider_enum(fake_caps)))

    check("settings 单次登记通过", not check_settings('include(":core:privilege")'))
    check("settings 缺登记必须被拒", bool(check_settings("")))
    check("settings 重复登记必须被拒", bool(check_settings('include(":core:privilege")\ninclude(":core:privilege")')))

    with tempfile.TemporaryDirectory() as td:
        d = Path(td)
        (d / "Bad.kt").write_text("import android.content.Context\n", encoding="utf-8")
        global PRIVILEGE_SRC
        old = PRIVILEGE_SRC
        try:
            PRIVILEGE_SRC = d
            check("纯 JVM 边界坏 import 必须被拒", bool(check_privilege_pure()))
        finally:
            PRIVILEGE_SRC = old

    check("targetSdk 28 通过", not check_sdk_pins())
    check("活跃 Provider 标识符必须被拒", bool(ACTIVE_PROVIDER_RE.search("val isActiveProvider = true")))

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— nexus_invariant_gate 自测失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ nexus_invariant_gate 全部夹具符合预期")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    errors = run_checks()
    if errors:
        print("::error::nexus_invariant_gate 发现以下问题：", file=sys.stderr)
        for e in errors:
            print(f"  · {e}", file=sys.stderr)
        return 1
    print("✅ nexus_invariant_gate 通过：Provider/入口/纯JVM/SDK/净室/作用域/模块登记全部符合")
    return 0


if __name__ == "__main__":
    sys.exit(main())
