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
  I-9  授权点唯一（ADR-020 D-4 / V-004、V-006）：
       (a) `SessionGrantIssuer` 的每次签发（issue / issueInternal，含续签）都必须显式
           携带授权点凭证 `authorization =` —— 不允许绕过授权点直接签发会话令牌；
       (b) `SessionGrantIssuer` 在生产源集的每个构造点都必须装配授权点桥
           `hostGrantGate =`；
       (c) 宿主装配处必须把归墟取权口径与双读窗口判定接到授权点桥
           （`HostGrantGate(` + `authority =` + `dualReadWindowOpen =`）；
       (d) 扫描面自检：(a)(b)(e) 扫全部生产源集（app、core/<模块>、feature/<模块>、
           vendor/<模块>、plugin-sdk/<模块>）；扫描面缺根或为空一律判失败，
           不允许「目录不存在就跳过」式的静默漏扫；
       (e) 生产代码不得使用未装配形态的授权点桥 `HostGrantGate.unassembled()`
           （唯一例外：`SessionGrantIssuer` 的默认参数，只为单测与未迁移调用方保留）。
  I-10 功能页注入面（V-007 调用图唯一 / 接线迁移）：
       (a) `app/.../ui/**` 下功能页的 `ShellGateway` 注入零直连 —— 不得再出现
           `registry.shellGateway` / `ServiceRegistry.shellGateway`，一律经归墟门面
           `registry.nexusShellGateway`；
       (b) 两个壳文件（`AbyssRoot.kt` / `ui/paging/PagingTabContent.kt`）各至少 1 处
           `gateway = registry.nexusShellGateway` —— 防止「把参数删了骗过门禁」；
       (c) 生产代码里对取权客户端的 `.request(` 调用只允许落在归墟实现目录
           （`app/.../nexus`、`core/privilege`）—— 唯一取权入口不在调用图上扩散
           （句法级代理：按 `xxxClient.request(` 形态识别，非完整类型推导）；
       (d) 扫描面自检：`ui/` 下一个 Kotlin 文件都没扫到、或壳文件缺失，一律判失败。
  I-11 后台门面注入（终局，ADR-024）：`feature/<模块>/src/main` 里零
       `ShizukuShellGateway()` / `ShizukuShellGateway.shared` 直连 —— 后台组件（Receiver /
       Service）一律经 `core:shell` 的 `ShellGatewayHub.gateway()` 取宿主装配的「内置优先」
       门面；同时正向要求宿主 `app/` 必须调用 `ShellGatewayHub.install`（否则后台组件
       静默回落 Shizuku，「内置特权为主」在后台失效）。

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
DEVICE_SRC = ROOT / "core/device/src/main"  # N-DPR-001 FR-009：:core:device 同款纯 JVM 边界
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

# I-9：会话令牌签发调用点（接收者.issue / .issueInternal；定义行无前导点，不匹配）
SESSION_ISSUE_CALL_RE = re.compile(r"\.\s*(issue|issueInternal)\s*\(")
SESSION_ISSUER_CTOR_RE = re.compile(r"\bSessionGrantIssuer\s*\(")
# 生产源集根：会话令牌的签发调用与 SessionGrantIssuer 的构造可能出现在任何依赖
# core:plugin 的模块里，所以全仓生产源集都扫（测试源集不扫）。
# 模块目录形如 core/<模块>/src/main、feature/<模块>/src/main，外加以 app/src/main ——
# 按分组目录拼成 core/src/main 是不存在的路径，必须逐个模块枚举。
PRODUCTION_GROUPS = ("core", "feature", "vendor", "plugin-sdk")
# 扫描面自检（fail-closed）：这些根必须落在扫描面里。路径拼写或目录结构一旦变化，
# 「目录不存在就跳过」会让门禁静默退化成只扫 app —— 比没有门禁更危险。
REQUIRED_PRODUCTION_ROOTS = ("app/src/main", "core/plugin/src/main", "core/linux-runtime/src/main")


def _production_roots(root: Path = ROOT) -> tuple[str, ...]:
    """枚举真实存在的生产源集根；不存在的目录不进扫描面，由必需根自检负责报错。"""
    roots = ["app/src/main"] if (root / "app/src/main").is_dir() else []
    for group in PRODUCTION_GROUPS:
        base = root / group
        if base.is_dir():
            roots += sorted(str(p.relative_to(root)) for p in base.glob("*/src/main") if p.is_dir())
    return tuple(roots)

# 归墟 grant 签发器（NexusGrantIssuer）的调用形态与 SessionGrantIssuer 相同（.issue(...)，
# 但它不走授权点桥），检查会话令牌签发调用时排除这两个目录。
NEXUS_GRANT_ISSUER_DIRS = ("core/privilege/src/main", "app/src/main/kotlin/com/abyss/tools/nexus")

# I-12（N-RTB-001 FR-004，P2-B）：权限后端边界——
#   (1) PrivilegeBackend 实现类只许出现在登记目录 core/privilege/.../backend/；
#   (2) feature 层禁止直连后端 / 注册表（对齐 I-10 模式；装配在 :app）；
#   (3) Track B 研究目录（backend/research/）零可执行：Runtime.exec / ProcessBuilder /
#       /system/bin/ 载荷路径出现即红（A-003）。
BACKEND_DIR = "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend"
BACKEND_IMPL_RE = re.compile(r"[:>]\s*PrivilegeBackend\b")
# feature 禁直连：类型名（PrivilegeBackend / BackendRegistry）与成员访问名
#（backendRegistry——ServiceRegistry 成员，小写 b 开头）双形态都要拦
BACKEND_DIRECT_RE = re.compile(r"\b(?:PrivilegeBackend|BackendRegistry|backendRegistry)\b")
EXECUTABLE_RE = re.compile(r"\bRuntime\s*\.\s*getRuntime\s*\(|\bProcessBuilder\s*\(|/system/bin/")
# 生产装配里不得使用「未装配」形态的授权点桥（它没有取权口径、窗口恒开）。
# 唯一例外：SessionGrantIssuer 构造函数里 hostGrantGate 的默认参数 —— 只为既有单测与尚未
# 迁移的调用方保持原行为；每个生产构造点都必须显式装配，由 I-9(b) 逐点强制。
# 同一文件里的第二处、或别的写法，一律拒绝。
UNASSEMBLED_GATE_RE = re.compile(r"\bHostGrantGate\s*\.\s*unassembled\s*\(")
UNASSEMBLED_GATE_ALLOWED_LINES = {
    "core/plugin/src/main/kotlin/com/abyss/tools/core/plugin/SessionGrantIssuer.kt": re.compile(
        r"^\s*private\s+val\s+hostGrantGate\s*:\s*HostGrantGate\s*=\s*HostGrantGate\s*\.\s*unassembled\s*\(\s*\)\s*,?\s*$"
    ),
}
SERVICE_REGISTRY = ROOT / "app/src/main/kotlin/com/abyss/tools/AbyssApplication.kt"

# ── I-10：功能页 ShellGateway 注入面（接线迁移：49+ 处直连 → 归墟门面）────────
UI_ROOT = ROOT / "app/src/main/kotlin/com/abyss/tools/ui"
# 双壳：主壳导航壳 + 连续画布分页壳（N-UI-016），必须成对接线、缺一即判扫描面退化
EXPECTED_SHELLS = ("AbyssRoot.kt", "paging/PagingTabContent.kt")
LEGACY_GATEWAY_RE = re.compile(r"\b(?:registry|ServiceRegistry)\s*\.\s*shellGateway\b")
NEXUS_INJECT_RE = re.compile(r"\bgateway\s*=\s*registry\.nexusShellGateway\b")
# 取权调用图：生产代码里对取权客户端的 .request( 调用只允许落在归墟实现目录
PRIVILEGE_REQUEST_RE = re.compile(r"\b\w*[cC]lient\s*\.\s*request\s*\(")
PRIVILEGE_REQUEST_ALLOWED_DIRS = ("app/src/main/kotlin/com/abyss/tools/nexus", "core/privilege/src/main")

# ── I-11：后台门面注入（终局：零直连，ADR-024）────────────────────────
# feature 模块不能反向依赖 :app，后台组件（Receiver / Service）一律经 core:shell 的
# ShellGatewayHub.gateway() 取宿主装配的归墟门面；宿主必须在 app/ 里调用 install。
DIRECT_CTOR_RE = re.compile(r"\bShizukuShellGateway\s*\(\s*\)")
DIRECT_SHARED_RE = re.compile(r"\bShizukuShellGateway\s*\.\s*shared\b")
# Kotlin 尾随 lambda 写法 `install { … }` 没有括号，两种形态都认
HUB_INSTALL_RE = re.compile(r"\bShellGatewayHub\s*\.\s*install\s*(?:\(|\{)")
FEATURE_GROUP = "feature"

# ── I-13：su 执行面单落点（P11-C F-4）+ su 路径枚举唯一实现（F-5）─────────
# F-4 安全验收条件（登记表 §4）：全仓生产源码 Runtime.exec/ProcessBuilder 的
# su 用法仅存在于 RootShellGateway（受引擎指挥）一处。规则为**调用点全局
# 白名单**（与参数写法无关——`val b="su"; ProcessBuilder(b,…)` 间接写法同拒，
# 方案审查轮 M5）；F-5：su 的 PATH 枚举实现唯一（SuLocator——探测面与执行
# 面同源）。
PROCESS_SPAWN_RE = re.compile(r"\b(?:Runtime\s*\.\s*getRuntime\s*\(\s*\)\s*\.\s*exec|ProcessBuilder\s*\()")
# 两个合法落点：RootShellGateway（su 执行面，受引擎指挥）与 NexusExecEngine（归墟常驻服务内的
# 执行通道：只在 abyss_nexusd 进程里、grant 校验通过之后以 sh -c 起子进程，不经 su）。
PROCESS_SPAWN_ALLOWED = {
    "core/shell/src/main/kotlin/com/abyss/tools/core/shell/RootShellGateway.kt",
    "core/shell/src/main/kotlin/com/abyss/tools/core/shell/NexusExecEngine.kt",
}
SU_PATH_ENUM_RE = re.compile(r'File\s*\(\s*\w+\s*,\s*"su"\s*\)')
SU_PATH_ENUM_ALLOWED = {"core/shell/src/main/kotlin/com/abyss/tools/core/shell/SuLocator.kt"}


def _blank_non_code(text: str) -> str:
    """把注释与字符串字面量替换为等长空白（保留偏移，行号不变）—— 只检查真正的代码。"""
    out = list(text)
    n = len(text)

    def blank(start: int, end: int) -> None:
        for j in range(max(0, start), min(end, n)):
            if out[j] != "\n":
                out[j] = " "

    i = 0
    while i < n:
        if text.startswith("//", i):
            end = text.find("\n", i)
            end = n if end < 0 else end
            blank(i, end)
            i = end
        elif text.startswith("/*", i):
            end = text.find("*/", i + 2)
            end = n if end < 0 else end + 2
            blank(i, end)
            i = end
        elif text.startswith('"""', i):
            end = text.find('"""', i + 3)
            end = n if end < 0 else end + 3
            blank(i, end)
            i = end
        elif text[i] == "'":
            # 字符字面量：'"'、'('、'\'' 等不能被当成代码
            j = i + 1
            if j < n and text[j] == "\\":
                j += 2
            else:
                j += 1
            blank(i, min(j + 1, n))
            i = min(j + 1, n)
        elif text[i] == '"':
            j = i + 1
            while j < n and text[j] != '"' and text[j] != "\n":
                if text[j] == "\\":
                    j += 1
                j += 1
            blank(i + 1, min(j, n))
            i = j + 1
        else:
            i += 1
    return "".join(out)


def _line_of(text: str, offset: int) -> int:
    return text.count("\n", 0, offset) + 1


def _call_body(text: str, open_paren: int) -> str:
    """从左括号起截到配对的右括号（忽略字符串与注释里的括号；未闭合返回已截部分）。"""
    depth = 0
    in_str = False
    in_line_comment = False
    i = open_paren
    while i < len(text):
        ch = text[i]
        if in_line_comment:
            if ch == "\n":
                in_line_comment = False
        elif in_str:
            if ch == "\\":
                i += 1
            elif ch == '"':
                in_str = False
        elif ch == "/" and text.startswith("//", i):
            in_line_comment = True
        elif ch == '"':
            in_str = True
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return text[open_paren:i + 1]
        i += 1
    return text[open_paren:]


def check_session_issue_calls(text: str, rel: str) -> list[str]:
    """I-9(a)：每处会话令牌签发调用都必须携带 `authorization =`。"""
    errors: list[str] = []
    code = _blank_non_code(text)
    for m in SESSION_ISSUE_CALL_RE.finditer(code):
        body = _call_body(code, m.end() - 1)
        if not re.search(r"\bauthorization\s*=", body):
            errors.append(
                f"{rel}:{_line_of(text, m.start())} 会话令牌签发未携带授权点凭证 "
                f"`authorization =`（I-9 / V-004：签发前必须经 HostGrantGate 裁决）"
            )
    return errors


def check_session_issuer_ctor(text: str, rel: str) -> list[str]:
    """I-9(b)：生产源集里 SessionGrantIssuer 的构造点必须装配 `hostGrantGate =`。"""
    errors: list[str] = []
    code = _blank_non_code(text)
    for m in SESSION_ISSUER_CTOR_RE.finditer(code):
        line_start = code.rfind("\n", 0, m.start()) + 1
        prefix = code[line_start:m.start()]
        if re.search(r"\bclass\s+$", prefix):
            continue  # 类定义本身（匹配点紧跟在 `class ` 之后），不是构造
        body = _call_body(code, m.end() - 1)
        if not re.search(r"\bhostGrantGate\s*=", body):
            errors.append(
                f"{rel}:{_line_of(text, m.start())} SessionGrantIssuer 构造未装配授权点桥 "
                f"`hostGrantGate =`（I-9：未装配的签发器只能走旧授权点）"
            )
    return errors


def check_authority_wiring(text: str, rel: str) -> list[str]:
    """I-9(c)：宿主装配处把取权口径与双读窗口判定接到授权点桥。"""
    errors: list[str] = []
    for needle, label in (
        ("HostGrantGate(", "授权点桥 HostGrantGate("),
        ("authority =", "取权口径 authority ="),
        ("dualReadWindowOpen =", "双读窗口判定 dualReadWindowOpen ="),
    ):
        if needle not in text:
            errors.append(f"{rel} 缺少 {label}（I-9 / ADR-020 D-4 授权点未接线）")
    return errors


def check_unassembled_gate(code: str, rel: str) -> list[str]:
    """I-9(e)：生产代码不得使用未装配形态的授权点桥（code 须已经过 _blank_non_code）。"""
    errors: list[str] = []
    allowed_line = UNASSEMBLED_GATE_ALLOWED_LINES.get(rel)
    for m in UNASSEMBLED_GATE_RE.finditer(code):
        line_start = code.rfind("\n", 0, m.start()) + 1
        line_end = code.find("\n", m.end())
        line = code[line_start:len(code) if line_end < 0 else line_end]
        if allowed_line is not None and allowed_line.match(line):
            continue
        errors.append(
            f"{rel}:{_line_of(code, m.start())} 生产代码不得使用未装配的授权点桥 "
            f"HostGrantGate.unassembled()（I-9：必须接入归墟取权口径与双读窗口判定）"
        )
    return errors


def _is_under(rel: str, dirs: tuple[str, ...]) -> bool:
    return any(rel == d or rel.startswith(d + "/") for d in dirs)


def check_production_sources(root: Path = ROOT) -> list[str]:
    """I-9(a)(b)(d)(e)：扫全部生产源集；扫描面自身不完整即判失败。"""
    errors: list[str] = []
    roots = _production_roots(root)
    for rel in REQUIRED_PRODUCTION_ROOTS:
        if rel not in roots:
            errors.append(
                f"生产源集扫描面缺少 {rel}（I-9 扫描面退化：路径拼写或目录结构变化后门禁会静默漏扫）"
            )
    scanned = 0
    for rel_root in roots:
        for kt in sorted((root / rel_root).rglob("*.kt")):
            scanned += 1
            rel = str(kt.relative_to(root))
            text = kt.read_text(encoding="utf-8")
            if not _is_under(rel, NEXUS_GRANT_ISSUER_DIRS):
                errors += check_session_issue_calls(text, rel)
            errors += check_session_issuer_ctor(text, rel)
            errors += check_unassembled_gate(_blank_non_code(text), rel)
    if scanned == 0:
        errors.append("生产源集一个 Kotlin 文件都没扫到（I-9 扫描面为空）")
    return errors


def check_authority_point() -> list[str]:
    errors: list[str] = []
    errors += check_production_sources()
    if SERVICE_REGISTRY.exists():
        # 只看代码，不看注释：注释里出现关键字不算接线
        errors += check_authority_wiring(
            _blank_non_code(SERVICE_REGISTRY.read_text(encoding="utf-8")),
            str(SERVICE_REGISTRY.relative_to(ROOT)),
        )
    else:
        errors.append("找不到宿主装配文件 ServiceRegistry（app/.../AbyssApplication.kt）")
    return errors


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
    # :core:device 同款纯 JVM 边界（N-DPR-001 FR-009；I-4 扫描面扩展）
    if DEVICE_SRC.exists():
        for kt in DEVICE_SRC.rglob("*.kt"):
            text = kt.read_text(encoding="utf-8")
            if ANDROID_IMPORT_RE.search(text):
                rel = str(kt.relative_to(ROOT))
                errors.append(f"{rel} 含 android/androidx import（破坏 :core:device 纯 JVM 边界，N-DPR-001 FR-009）")
        if list(DEVICE_SRC.rglob("*.aidl")):
            errors.append(":core:device 内不得有 AIDL 生成物")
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


def check_ui_injection(root: Path = ROOT) -> list[str]:
    """I-10(a)(b)(d)：功能页注入只认归墟门面；扫描面退化即 fail-closed。"""
    errors: list[str] = []
    ui = root / "app/src/main/kotlin/com/abyss/tools/ui"
    for want in EXPECTED_SHELLS:
        if not (ui / want).is_file():
            errors.append(f"I-10 扫描面退化：缺少壳文件 ui/{want}")
    kt = sorted(ui.rglob("*.kt")) if ui.is_dir() else []
    if not kt:
        errors.append("I-10 扫描面为空：ui/ 下一个 Kotlin 文件都没扫到")
        return errors
    nexus_hits: dict[str, int] = {}
    for path in kt:
        text = path.read_text(encoding="utf-8")
        code = _blank_non_code(text)
        rel = str(path.relative_to(root))
        for m in LEGACY_GATEWAY_RE.finditer(code):
            errors.append(
                f"{rel}:{_line_of(code, m.start())} 功能页直连 registry.shellGateway"
                "（I-10 / V-007：功能页注入必须改 registry.nexusShellGateway）"
            )
        hits = len(NEXUS_INJECT_RE.findall(code))
        if hits:
            nexus_hits[rel] = hits
    for want in EXPECTED_SHELLS:
        if (ui / want).is_file() and not any(rel.endswith("/" + want) for rel in nexus_hits):
            errors.append(
                f"I-10 正向要求失败：ui/{want} 没有一处 gateway = registry.nexusShellGateway"
                "（功能页必须经归墟门面取权，不允许删参数绕过）"
            )
    return errors


def check_privilege_request_calls(root: Path = ROOT) -> list[str]:
    """I-10(c)：取权客户端的 .request( 调用只许落在归墟实现目录（扫描面同 I-9）。"""
    errors: list[str] = []
    scanned = 0
    for rel_root in _production_roots(root):
        for kt in sorted((root / rel_root).rglob("*.kt")):
            rel = str(kt.relative_to(root))
            if _is_under(rel, PRIVILEGE_REQUEST_ALLOWED_DIRS):
                continue
            code = _blank_non_code(kt.read_text(encoding="utf-8"))
            scanned += 1
            for m in PRIVILEGE_REQUEST_RE.finditer(code):
                errors.append(
                    f"{rel}:{_line_of(code, m.start())} 在归墟实现目录之外调用取权客户端 request"
                    "（I-10 / V-007：取权只经 PrivilegeClient，且只在 NexusShellAdapter / 归墟实现内）"
                )
    if scanned == 0:
        errors.append("生产源集一个 Kotlin 文件都没扫到（I-10 取权调用图扫描面为空）")
    return errors


def _background_hits(text: str, rel: str) -> dict[tuple[str, str], list[int]]:
    """后台直连命中：{(路径, 形态): [行号…]}（注释 / 字符串里的字面量不计）。"""
    code = _blank_non_code(text)
    hits: dict[tuple[str, str], list[int]] = {}
    for regex, form in ((DIRECT_CTOR_RE, "ShizukuShellGateway()"), (DIRECT_SHARED_RE, "ShizukuShellGateway.shared")):
        for m in regex.finditer(code):
            hits.setdefault((rel, form), []).append(_line_of(code, m.start()))
    return hits


def check_background_direct_sites(root: Path = ROOT) -> list[str]:
    """I-11：feature 后台门面注入 —— 任何 ShizukuShellGateway 直连都判失败。"""
    errors: list[str] = []
    base = root / FEATURE_GROUP
    modules = sorted(p for p in base.glob("*/src/main") if p.is_dir()) if base.is_dir() else []
    if not modules:
        return ["I-11 扫描面退化：feature/<模块>/src/main 一个模块目录都没扫到"]
    for module in modules:
        for kt in sorted(module.rglob("*.kt")):
            for (rel, form), lines in _background_hits(kt.read_text(encoding="utf-8"), str(kt.relative_to(root))).items():
                for line in lines:
                    errors.append(
                        f"{rel}:{line} 后台直连 {form}"
                        "（I-11 / ADR-024：feature 后台组件不得直连 ShizukuShellGateway，"
                        "须经 ShellGatewayHub.gateway() 取宿主注入的归墟门面）"
                    )
    return errors


def check_background_hub_installed(root: Path = ROOT) -> list[str]:
    """I-11 正向要求：宿主必须装配 ShellGatewayHub，否则后台组件静默回落 Shizuku。"""
    app_main = root / "app/src/main"
    files = sorted(app_main.rglob("*.kt")) if app_main.is_dir() else []
    if not files:
        return ["I-11 扫描面退化：app/src/main 一个 Kotlin 文件都没扫到"]
    for kt in files:
        if HUB_INSTALL_RE.search(_blank_non_code(kt.read_text(encoding="utf-8"))):
            return []
    return ["I-11 宿主未装配 ShellGatewayHub.install：后台组件会静默回落 Shizuku 直连（内置特权为主在后台失效）"]

def check_backend_boundary(root: Path = ROOT) -> list[str]:
    """I-12：权限后端边界（N-RTB-001 FR-004，P2-B）。"""
    errors: list[str] = []
    for rel in _production_roots(root):
        for kt in (root / rel).rglob("*.kt"):
            text = kt.read_text(encoding="utf-8")
            rel_path = str(kt.relative_to(root))
            # (1) 实现类只许在登记目录（backend/ 含 backend/research/）
            if BACKEND_IMPL_RE.search(text) and not rel_path.startswith(BACKEND_DIR):
                errors.append(
                    f"{rel_path}:{_first_line(text, BACKEND_IMPL_RE)}: "
                    "PrivilegeBackend 实现类只许出现在 core/privilege/.../backend/（I-12 / N-RTB-001 FR-004）"
                )
            # (2) feature 层禁直连后端 / 注册表（装配在 :app，对齐 I-10 模式；
            #     注释里的提及不计——I-11 同款豁免口径）
            if rel.startswith("feature/"):
                code_lines = [
                    (i, ln) for i, ln in enumerate(text.splitlines(), start=1)
                    if BACKEND_DIRECT_RE.search(ln) and not ln.strip().startswith("//")
                ]
                for i, _ in code_lines:
                    errors.append(
                        f"{rel_path}:{i}: "
                        "feature 层禁止直连 PrivilegeBackend / BackendRegistry（I-12 / N-RTB-001 FR-004）"
                    )
            # (3) Track B 研究目录零可执行（A-003）
            if rel_path.startswith(BACKEND_DIR + "/research") and EXECUTABLE_RE.search(text):
                errors.append(
                    f"{rel_path}:{_first_line(text, EXECUTABLE_RE)}: "
                    "Track B 研究目录出现可执行面（Runtime.exec / ProcessBuilder / 载荷路径）——零可执行纪律（I-12 / A-003）"
                )
    return errors


def _first_line(text: str, pattern: re.Pattern) -> int:
    for i, line in enumerate(text.splitlines(), start=1):
        if pattern.search(line):
            return i
    return 1


def check_su_execution_surface(root: Path = ROOT) -> list[str]:
    """I-13：进程执行调用点全局白名单（su 执行单落点）+ su PATH 枚举唯一实现。"""
    errors: list[str] = []
    seen_spawn: set[str] = set()
    for rel_root in _production_roots(root):
        for kt in sorted((root / rel_root).rglob("*.kt")):
            if any(part in kt.parts for part in ("build", ".gradle", ".git")):
                continue
            rel_path = str(kt.relative_to(root))
            code = _blank_non_code(kt.read_text(encoding="utf-8"))
            if PROCESS_SPAWN_RE.search(code):
                seen_spawn.add(rel_path)
                if rel_path not in PROCESS_SPAWN_ALLOWED:
                    errors.append(
                        f"{rel_path}: I-13 进程执行调用点越线 —— Runtime.exec/ProcessBuilder "
                        "只允许出现在 core/shell/.../RootShellGateway.kt（F-4：su 执行面单落点，"
                        "受引擎指挥；旁路恢复即红——含间接写法：变量携带 su 同样命中本规则）"
                    )
            # F-5 唯一性按**原文**匹配（"su" 是字符串字面量——_blank_non_code 会
            # 抹掉字符串内容；注释里提及同命中属 fail-closed 方向，重述注释即可）
            raw = kt.read_text(encoding="utf-8")
            for m in SU_PATH_ENUM_RE.finditer(raw):
                if rel_path not in SU_PATH_ENUM_ALLOWED:
                    errors.append(
                        f"{rel_path}:{_line_of(raw, m.start())} I-13 su PATH 枚举越线：su 路径"
                        "定位唯一实现是 core/shell/.../SuLocator.kt（F-5：探测面与执行面同源，"
                        "第二实现即红）"
                    )
    if not seen_spawn:
        errors.append("I-13 扫描面为空：生产源集一个进程执行调用点都没扫到——fail-closed 拒绝")
    for allowed in sorted(PROCESS_SPAWN_ALLOWED - seen_spawn):
        errors.append(f"I-13 僵尸白名单：{allowed} 的进程执行调用点消失——须同步 PROCESS_SPAWN_ALLOWED 表")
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
    errors += check_authority_point()
    errors += check_ui_injection()
    errors += check_privilege_request_calls()
    errors += check_background_direct_sites()
    errors += check_background_hub_installed()
    errors += check_backend_boundary()
    errors += check_su_execution_surface()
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

    # I-9 授权点唯一：坏输入必须被拒，好输入必须通过
    good_issue = """
        val grant = grantIssuer.issue(
            callerPackage = pkg,
            callerSignerSha256 = signer,
            capability = cap,
            sessionId = sessionId,
            authorization = authorization,
        )
        issuer.issueInternal(pkg, signer, cap, sessionId, requesterId, authorization = auth)
    """
    check("I-9 携带凭证的签发通过", not check_session_issue_calls(good_issue, "Good.kt"))
    bare_issue = """
        val grant = grantIssuer.issue(
            callerPackage = pkg,
            callerSignerSha256 = signer,
            capability = cap,
            sessionId = sessionId,
        )
    """
    check("I-9 裸签发必须被拒", any("I-9" in e for e in check_session_issue_calls(bare_issue, "Bad.kt")))
    bare_internal = "issuer.issueInternal(pkg, signer, cap, sessionId, requesterId)"
    check("I-9 裸内部签发必须被拒", bool(check_session_issue_calls(bare_internal, "Bad.kt")))
    commented_issue = "// val g = issuer.issue(pkg, signer, cap, id)\nval x = 1"
    check("I-9 注释里的签发不计", not check_session_issue_calls(commented_issue, "Ok.kt"))
    nested_issue = "issuer.issue(f(1, 2), g(3), cap, id, authorization = auth)"
    check("I-9 嵌套括号的签发调用通过", not check_session_issue_calls(nested_issue, "Ok.kt"))

    good_ctor = "val issuer = SessionGrantIssuer(clock = { now }, hostGrantGate = gate)"
    check("I-9 装配授权点桥的构造通过", not check_session_issuer_ctor(good_ctor, "Good.kt"))
    bare_ctor = "val issuer = SessionGrantIssuer(clock = { now })"
    check("I-9 未装配授权点桥的构造必须被拒", bool(check_session_issuer_ctor(bare_ctor, "Bad.kt")))
    class_def = "class SessionGrantIssuer(\n    private val clock: () -> Long,\n)"
    check("I-9 类定义本身不计", not check_session_issuer_ctor(class_def, "Issuer.kt"))

    good_wiring = "HostGrantGate(authority = a, dualReadWindowOpen = { true })"
    check("I-9 授权点接线完整通过", not check_authority_wiring(good_wiring, "App.kt"))
    check("I-9 缺取权口径必须被拒", bool(check_authority_wiring("HostGrantGate(dualReadWindowOpen = { true })", "App.kt")))
    check("I-9 缺窗口判定必须被拒", bool(check_authority_wiring("HostGrantGate(authority = a)", "App.kt")))
    check(
        "I-9 注释里的关键字不算接线",
        bool(check_authority_wiring(_blank_non_code("// HostGrantGate(authority = a)"), "App.kt")),
    )
    # Kotlin：val q = '"'  （字符字面量里含双引号），下一行是一次裸签发
    char_literal = "val q = '\"'\nval g = issuer.issue(pkg, signer, cap, id)"
    check("I-9 字符字面量里的引号不干扰识别", bool(check_session_issue_calls(_blank_non_code(char_literal), "Bad.kt")))
    check("I-9 注释里的未装配桥不算使用", not check_unassembled_gate(_blank_non_code("// HostGrantGate.unassembled()"), "Ok.kt"))
    check(
        "I-9 生产代码使用未装配的桥必须被拒",
        any("unassembled" in e for e in check_unassembled_gate(_blank_non_code("val g = HostGrantGate.unassembled()"), "App.kt")),
    )

    # 扫描面：模块目录形如 core/<模块>/src/main —— 按分组目录拼 core/src/main 一个文件都扫不到
    with tempfile.TemporaryDirectory() as td:
        d = Path(td)
        (d / "core/plugin/src/main").mkdir(parents=True)
        (d / "core/plugin/src/main/Bare.kt").write_text(bare_issue, encoding="utf-8")
        (d / "core/privilege/src/main").mkdir(parents=True)
        (d / "core/privilege/src/main/Nexus.kt").write_text(
            "val g = nexusIssuer.issue(caller, caps)\n", encoding="utf-8"
        )
        (d / "app/src/main").mkdir(parents=True)
        (d / "app/src/main/App.kt").write_text("val x = 1\n", encoding="utf-8")
        (d / "feature/shizukukit/src/main").mkdir(parents=True)
        (d / "feature/shizukukit/src/main/Gate.kt").write_text(
            "val g = HostGrantGate.unassembled()\n", encoding="utf-8"
        )
        (d / "core/linux-runtime/src/main").mkdir(parents=True)
        issuer_rel = next(iter(UNASSEMBLED_GATE_ALLOWED_LINES))
        issuer = d / issuer_rel
        issuer.parent.mkdir(parents=True)
        issuer.write_text(
            "class SessionGrantIssuer(\n"
            "    private val clock: () -> Long = System::currentTimeMillis,\n"
            "    private val hostGrantGate: HostGrantGate = HostGrantGate.unassembled(),\n"
            ")\n"
            "fun helper() = HostGrantGate.unassembled()\n",
            encoding="utf-8",
        )
        errors = check_production_sources(d)
        check(
            "I-9 嵌套模块目录（core/<模块>/src/main）必须被扫到",
            any("core/plugin/src/main/Bare.kt" in e and "I-9" in e for e in errors),
            str(errors),
        )
        check(
            "I-9 归墟 grant 签发器的调用不计",
            not any("Nexus.kt" in e for e in errors),
            str(errors),
        )
        check(
            "I-9 feature 模块里的未装配桥必须被拒",
            any("feature/shizukukit/src/main/Gate.kt" in e and "unassembled" in e for e in errors),
            str(errors),
        )
        check(
            "I-9 签发器默认参数放行、同文件第二处使用必须被拒",
            len([e for e in errors if issuer_rel in e and "unassembled" in e]) == 1
            and f"{issuer_rel}:5 " in next(e for e in errors if issuer_rel in e and "unassembled" in e),
            str(errors),
        )
        check(
            "I-9 签发器默认参数在别的文件里必须被拒",
            bool(check_unassembled_gate(_blank_non_code("    private val hostGrantGate: HostGrantGate = HostGrantGate.unassembled(),"), "Other.kt")),
        )
        # 扫描面退化：三个必需根全部缺席，外加「一个文件都没扫到」
        for wrong_root in (d / "app", d / "app" / "src" / "main"):
            degraded = check_production_sources(wrong_root)
            check(
                f"I-9 扫描面退化必须 fail-closed（{wrong_root.relative_to(d)}）",
                sum("扫描面缺少" in e for e in degraded) == len(REQUIRED_PRODUCTION_ROOTS)
                and sum("扫描面为空" in e for e in degraded) == 1,
                str(degraded),
            )

    # ── I-10 功能页注入面 / I-11 后台直连登记制：坏输入必须被拒，好输入必须通过 ──
    with tempfile.TemporaryDirectory() as td:
        d = Path(td)
        ui = d / "app/src/main/kotlin/com/abyss/tools/ui"
        (ui / "paging").mkdir(parents=True)
        (ui / "AbyssRoot.kt").write_text(
            "TerminalScreen(gateway = registry.nexusShellGateway)\n", encoding="utf-8"
        )
        (ui / "paging/PagingTabContent.kt").write_text(
            "LogcatScreen(gateway = registry.nexusShellGateway)\n", encoding="utf-8"
        )
        check("I-10 归墟门面注入通过", not check_ui_injection(d), str(check_ui_injection(d)))

        legacy = "TerminalScreen(gateway = registry.shellGateway)\n"
        (ui / "AbyssRoot.kt").write_text(legacy, encoding="utf-8")
        bad = check_ui_injection(d)
        check(
            "I-10 旧直连必须被拒",
            any("AbyssRoot.kt:1 " in e and "I-10" in e for e in bad),
            str(bad),
        )
        check("I-10 旧直连时取权不被绕过放行", bool(check_ui_injection(d)))
        qualified = "Screen(gateway = ServiceRegistry.shellGateway)\n"
        (ui / "AbyssRoot.kt").write_text(qualified, encoding="utf-8")
        check(
            "I-10 全限定写法的旧直连必须被拒",
            any("I-10" in e for e in check_ui_injection(d)),
            str(check_ui_injection(d)),
        )
        commented = (
            "// 回滚锚点：改回 gateway = registry.shellGateway 即直连\n"
            "val note = \"gateway = registry.shellGateway\"\n"
            "Screen(gateway = registry.nexusShellGateway)\n"
        )
        (ui / "AbyssRoot.kt").write_text(commented, encoding="utf-8")
        check("I-10 注释 / 字符串里的旧直连不计", not check_ui_injection(d), str(check_ui_injection(d)))

        # 删参数骗过门禁：壳文件里一处 nexusShellGateway 都没有
        (ui / "AbyssRoot.kt").write_text("TerminalScreen()\n", encoding="utf-8")
        dodge = check_ui_injection(d)
        check(
            "I-10 删参数骗过门禁必须被拒",
            any("正向要求失败" in e and "AbyssRoot.kt" in e for e in dodge),
            str(dodge),
        )
        # 扫描面退化：ui/ 整个目录缺失
        broken = d / "broken"
        (broken / "app/src/main/kotlin").mkdir(parents=True)
        degraded = check_ui_injection(broken)
        check(
            "I-10 扫描面退化必须 fail-closed",
            sum("扫描面退化" in e for e in degraded) == len(EXPECTED_SHELLS)
            and sum("扫描面为空" in e for e in degraded) == 1,
            str(degraded),
        )

        # I-10(c) 取权调用图：归墟实现目录之外不得调用取权客户端
        call_tree = d / "calls"
        nexus_dir = call_tree / "app/src/main/kotlin/com/abyss/tools/nexus"
        nexus_dir.mkdir(parents=True)
        (nexus_dir / "NexusShellAdapter.kt").write_text(
            "val grant = client.request(caps, caller)\n", encoding="utf-8"
        )
        (nexus_dir.parent / "AbyssApplication.kt").write_text(
            "val gateway = ShellGateway { Result.success(ShellResult(0, "", "")) }\n", encoding="utf-8"
        )
        check(
            "I-10 归墟实现目录内的取权调用通过",
            not check_privilege_request_calls(call_tree),
            str(check_privilege_request_calls(call_tree)),
        )
        stray = call_tree / "feature/terminal/src/main/kotlin/com/abyss/tools/feature/terminal"
        stray.mkdir(parents=True)
        (stray / "TerminalScreen.kt").write_text(
            "val grant = ServiceRegistry.privilegeClient.request(caps, caller)\n", encoding="utf-8"
        )
        leaked = check_privilege_request_calls(call_tree)
        check(
            "I-10 取权调用扩散到功能页必须被拒",
            any("TerminalScreen.kt:1 " in e and "I-10" in e for e in leaked),
            str(leaked),
        )
        (stray / "TerminalScreen.kt").write_text(
            "// client.request(caps, caller) 只在门面里\nval ok = channelClient.fetch()\n", encoding="utf-8"
        )
        check("I-10 注释里的取权调用不计", not check_privilege_request_calls(call_tree), str(check_privilege_request_calls(call_tree)))
        # 扫描面退化：传错根（app/ 下找不到 app/src/main）→ 一个文件都扫不到
        check(
            "I-10 取权调用图扫描面退化必须 fail-closed",
            any("扫描面为空" in e for e in check_privilege_request_calls(call_tree / "app")),
            str(check_privilege_request_calls(call_tree / "app")),
        )

        # I-11 后台门面注入（临时目录里的相对路径与真实仓库同构）
        feature = d / "feature/blueprint/src/main/kotlin/com/abyss/tools/feature/blueprint"
        feature.mkdir(parents=True)
        (feature / "ScheduleAlarmReceiver.kt").write_text(
            "val gateway = ShellGatewayHub.gateway()\n", encoding="utf-8"
        )
        check(
            "I-11 经 ShellGatewayHub 取门面放行",
            not any("ScheduleAlarmReceiver" in e for e in check_background_direct_sites(d)),
            str(check_background_direct_sites(d)),
        )
        (feature / "ExtraReceiver.kt").write_text(
            "val runner = ActionRunner(ShizukuShellGateway())\n", encoding="utf-8"
        )
        direct_ctor = check_background_direct_sites(d)
        check(
            "I-11 构造直连必须被拒",
            any("ExtraReceiver.kt:1 " in e and "ShizukuShellGateway()" in e for e in direct_ctor),
            str(direct_ctor),
        )
        (feature / "ExtraReceiver.kt").write_text(
            "private val a = ShizukuShellGateway.shared\nprivate val b = ShizukuShellGateway.shared\n", encoding="utf-8"
        )
        direct_shared = check_background_direct_sites(d)
        check(
            "I-11 共享实例直连逐处被拒",
            len([e for e in direct_shared if "ExtraReceiver.kt:" in e]) == 2
            and any("ExtraReceiver.kt:2 " in e for e in direct_shared),
            str(direct_shared),
        )
        (feature / "ExtraReceiver.kt").write_text(
            "// 历史写法 ShizukuShellGateway() 已迁走\nval runner = ShellGatewayHub.gateway()\n", encoding="utf-8"
        )
        check(
            "I-11 注释里的直连不计",
            not any("ExtraReceiver.kt" in e for e in check_background_direct_sites(d)),
            str(check_background_direct_sites(d)),
        )
        app_main = d / "app/src/main/kotlin/com/abyss/tools"
        app_main.mkdir(parents=True, exist_ok=True)
        (app_main / "AbyssApplication.kt").write_text(
            "// ShellGatewayHub.install 只出现在注释里\nval registry = nexusFacade\n", encoding="utf-8"
        )
        missing = check_background_hub_installed(d)
        check(
            "I-11 宿主未装配 ShellGatewayHub 必须被拒",
            any("未装配 ShellGatewayHub.install" in e for e in missing),
            str(missing),
        )
        (app_main / "AbyssApplication.kt").write_text(
            "ShellGatewayHub.install { nexusFacade }\n", encoding="utf-8"
        )
        check(
            "I-11 宿主尾随 lambda 装配通过",
            not check_background_hub_installed(d),
            str(check_background_hub_installed(d)),
        )
        (app_main / "AbyssApplication.kt").write_text(
            "ShellGatewayHub.install(factory = { nexusFacade })\n", encoding="utf-8"
        )
        check(
            "I-11 宿主括号装配通过",
            not check_background_hub_installed(d),
            str(check_background_hub_installed(d)),
        )
        (d / "feature").rename(d / "feature-moved")
        check(
            "I-11 扫描面退化必须 fail-closed",
            any("扫描面退化" in e for e in check_background_direct_sites(d)),
            str(check_background_direct_sites(d)),
        )
        (d / "app").rename(d / "app-moved")
        check(
            "I-11 宿主扫描面退化必须 fail-closed",
            any("扫描面退化" in e for e in check_background_hub_installed(d)),
            str(check_background_hub_installed(d)),
        )

        # I-13 su 执行面单落点 + su PATH 枚举唯一实现（P11-C F-4/F-5）
        gateway_dir = d / "core/shell/src/main/kotlin/com/abyss/tools/core/shell"
        gateway_dir.mkdir(parents=True, exist_ok=True)
        (gateway_dir / "RootShellGateway.kt").write_text(
            'val process = ProcessBuilder(su, "-c", command).start()\n', encoding="utf-8"
        )
        (gateway_dir / "SuLocator.kt").write_text(
            'val candidate = File(dir, "su")\n', encoding="utf-8"
        )
        (gateway_dir / "NexusExecEngine.kt").write_text(
            'val process = ProcessBuilder("sh", "-c", wrapped).start()\n', encoding="utf-8"
        )
        check(
            "I-13 白名单基线通过（RootShellGateway / NexusExecEngine 执行 + SuLocator 枚举唯一）",
            not check_su_execution_surface(d),
            str(check_su_execution_surface(d)),
        )
        evil_starter = d / "app/src/main/kotlin/com/abyss/tools/nexus/EvilStarter.kt"
        evil_starter.parent.mkdir(parents=True, exist_ok=True)
        # 间接写法（方案审查轮 M5 坏例）：变量携带 su——调用点全局白名单同拒
        evil_starter.write_text(
            'val b = "su"\nval p = ProcessBuilder(b, "-c", cmd).start()\n', encoding="utf-8"
        )
        check(
            "I-13 间接写法的执行调用点必须被拒",
            any("EvilStarter.kt" in e and "I-13" in e for e in check_su_execution_surface(d)),
            str(check_su_execution_surface(d)),
        )
        evil_starter.write_text(
            'val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))\n', encoding="utf-8"
        )
        check(
            "I-13 Runtime.exec 旁路恢复必须被拒",
            any("EvilStarter.kt" in e and "I-13" in e for e in check_su_execution_surface(d)),
            str(check_su_execution_surface(d)),
        )
        evil_starter.unlink()
        dup = d / "app/src/main/kotlin/com/abyss/tools/backend/DupLocator.kt"
        dup.parent.mkdir(parents=True, exist_ok=True)
        dup.write_text('val f = File(dir, "su")\n', encoding="utf-8")
        check(
            "I-13 su PATH 枚举第二实现必须被拒",
            any("DupLocator.kt" in e and "PATH 枚举越线" in e for e in check_su_execution_surface(d)),
            str(check_su_execution_surface(d)),
        )
        dup.unlink()
        (gateway_dir / "RootShellGateway.kt").unlink()
        check(
            "I-13 白名单条目消失按僵尸登记报错",
            any("僵尸白名单" in e for e in check_su_execution_surface(d)),
            str(check_su_execution_surface(d)),
        )
        (gateway_dir / "RootShellGateway.kt").write_text(
            'val process = ProcessBuilder(su, "-c", command).start()\n', encoding="utf-8"
        )
        # 测试源集豁免：src/test 不在生产扫描面
        test_kt = d / "core/shell/src/test/kotlin/T.kt"
        test_kt.parent.mkdir(parents=True, exist_ok=True)
        test_kt.write_text('val p = Runtime.getRuntime().exec("su")\n', encoding="utf-8")
        check(
            "I-13 测试源集执行调用不计",
            not check_su_execution_surface(d),
            str(check_su_execution_surface(d)),
        )

        # I-12 权限后端边界（N-RTB-001 FR-004，P2-B）
        backend = d / BACKEND_DIR
        backend.mkdir(parents=True)
        (backend / "RootSuBackend.kt").write_text(
            "class RootSuBackend : PrivilegeBackend {\n", encoding="utf-8"
        )
        check(
            "I-12 登记目录内的实现类通过",
            not any("RootSuBackend" in e for e in check_backend_boundary(d)),
            str(check_backend_boundary(d)),
        )
        stray_backend = d / "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/StrayBackend.kt"
        stray_backend.write_text("class StrayBackend : PrivilegeBackend {\n", encoding="utf-8")
        check(
            "I-12 登记目录外的实现类必须被拒",
            any("StrayBackend.kt" in e and "I-12" in e for e in check_backend_boundary(d)),
            str(check_backend_boundary(d)),
        )
        stray_backend.unlink()
        feature_kit = d / "feature/shizukukit/src/main/kotlin/com/abyss/tools/feature/shizukukit/Kit.kt"
        feature_kit.parent.mkdir(parents=True)
        feature_kit.write_text("val b = ServiceRegistry.backendRegistry.find(\"x\")\n", encoding="utf-8")
        check(
            "I-12 feature 层直连注册表必须被拒",
            any("Kit.kt" in e and "I-12" in e for e in check_backend_boundary(d)),
            str(check_backend_boundary(d)),
        )
        feature_kit.write_text("// 历史写法 ServiceRegistry.backendRegistry 已迁走\nval ok = 1\n", encoding="utf-8")
        check(
            "I-12 注释里的提及不计",
            not any("Kit.kt" in e for e in check_backend_boundary(d)),
            str(check_backend_boundary(d)),
        )
        research_dir = backend / "research"
        research_dir.mkdir(parents=True, exist_ok=True)
        research = research_dir / "Payload.kt"
        research.write_text("val p = ProcessBuilder(\"su\")\n", encoding="utf-8")
        check(
            "I-12 Track B 研究目录出现可执行面必须被拒",
            any("Payload.kt" in e and "I-12" in e for e in check_backend_boundary(d)),
            str(check_backend_boundary(d)),
        )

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
    print("✅ nexus_invariant_gate 通过：Provider/入口/纯JVM/SDK/净室/作用域/模块登记/授权点唯一/功能页注入面/后台门面注入全部符合")
    return 0


if __name__ == "__main__":
    sys.exit(main())
