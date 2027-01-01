#!/usr/bin/env python3
"""statusbar_overlap_gate.py —— 状态栏重叠裁决门禁（N-SBAR-002 / ADR-021 决策 11）。

N-SBAR-002 之前，状态栏调整的覆盖层「挂上即画、挂上即算已生效」：没有运行时几何
裁决、没有读回断言，用户一开时钟 / 电量或导入主题包就与系统状态栏叠成双份。修复
把链路改成「先裁决 → 只画在安全空档 → 挂窗后读回」。本门禁守住六条不变式，防止
后续改动（尤其是基于旧 main 的分支合并时整体盖回）把它们悄悄改回去：

  O1 诚实文案（扩到 feature/disguise）：信号伪装模块的代码与字符串行不得出现
     「修改 / 接管 / 替换系统状态栏」类**肯定**表述；否定语义放行，整行注释不扫
     （词表与 statusbar_scope_gate.py S1 同源，core/statusbar 与 feature/statusbar
     已由 S1 覆盖）。
  O2 单活登记：状态栏区域的覆盖层窗口（引用 status_bar_height 且构造
     TYPE_APPLICATION_OVERLAY 的文件）全仓只允许两处，且必须经单活闸门 ——
     状态栏侧走 StatusBarOverlapGuard，伪装侧直接登记 OverlayOwnerGate；
     出现第三处即红（须先过闸门并同步本门禁）。
  O3 裁决归口：BarRenderer 不得直接读契约开关（contract.features /
     contract.iconHiding / maskSystemIcons）决定绘制，也不得回退到 MASK_SLOTS
     估算直画；落位与遮罩只认 OverlapDecision。
  O4 几何读回：OVERLAY_BAR 的 VerifiedAction 的 verify 必须是几何读回
     （StatusBarOverlapGuard.verifyOverlap），rollback 必须摘窗清所有权
     （StatusBarOverlapGuard.endAttach）。「挂上」不等于「不重叠」。
  O5 常量同源：契约版本 / 单活所有者数 / 几何有效期边界 / 旧键清单与 TokenBounds
     同源；overlay_owner / geometry_cache / overlap_reasons 三个非契约槽位不得
     出现在编解码路径里。
  O6 自测：--self-test 覆盖以上全部规则（local_gate 第 7 步基线自动纳入）。

fail-closed：扫描面缺失（模块被删 / 改名、文件读不到）按违规处理，绝不空跑通过。

用法：
  python3 tools/statusbar_overlap_gate.py             # 正式校验
  python3 tools/statusbar_overlap_gate.py --self-test  # 自测（坏夹具必须被拒）
退出码：0 = 通过；1 = 存在违规；2 = 用法错误。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from statusbar_scope_gate import CLAIM_RE, NEGATIONS, is_comment_line  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
CORE_KT = Path("core/statusbar/src/main/kotlin/com/abyss/tools/core/statusbar")
FEATURE_KT = Path("feature/statusbar/src/main/kotlin/com/abyss/tools/feature/statusbar")
DISGUISE_KT = Path("feature/disguise/src/main/kotlin/com/abyss/tools/feature/disguise")

CONTRACT = CORE_KT / "StatusBarContract.kt"
RESOLVER = CORE_KT / "OverlapResolver.kt"
GEOMETRY = CORE_KT / "BarGeometry.kt"
RENDERER = FEATURE_KT / "BarRenderer.kt"
CONTROLLER = FEATURE_KT / "StatusBarLaunchController.kt"
GUARD = FEATURE_KT / "StatusBarOverlapGuard.kt"
SERVICE = FEATURE_KT / "StatusBarOverlayService.kt"
SIGNAL = DISGUISE_KT / "SignalOverlayService.kt"
DISGUISE_GRADLE = Path("feature/disguise/build.gradle.kts")

# 状态栏区域的覆盖层窗口：O2 的白名单（新增一处须先过单活闸门并同步本清单）
STATUS_BAR_OVERLAYS = {
    str(SERVICE): ("StatusBarOverlapGuard", "状态栏调整覆盖层须经守卫闸门"),
    str(SIGNAL): ("OverlayOwnerGate", "信号显示伪装覆盖层须登记单活所有权"),
}

RENDERER_FORBIDDEN = (
    (re.compile(r"contract\.features\b"), "直接读 contract.features 决定绘制"),
    (re.compile(r"contract\.iconHiding\b"), "直接读 contract.iconHiding 决定绘制"),
    (re.compile(r"\.iconHiding\b"), "直接读 iconHiding 配置决定绘制"),
    (re.compile(r"maskSystemIcons"), "沿用旧的「遮罩本机像素」直画开关"),
    (re.compile(r"\bMASK_SLOTS\b"), "回退到 MASK_SLOTS 估算直画遮罩"),
    (re.compile(r"\bICON_MASK_DP\b"), "回退到 ICON_MASK_DP 估算槽位"),
)
RENDERER_REQUIRED = (
    (re.compile(r"decision:\s*OverlapDecision\b"), "draw 接 OverlapDecision"),
    (re.compile(r"decision\.maskRects"), "遮罩只画裁决给出的矩形"),
    (re.compile(r"forbidden\s*=\s*decision\.forbidden"), "落位只进裁决给出的禁区之外"),
)
# 非契约槽位：只能作为 pref 键存在 feature 侧，不得成为契约字段或 JSON 键
NON_CONTRACT_SLOTS = ("overlay_owner", "geometry_cache", "overlap_reasons")
NON_CONTRACT_SLOT_RE = re.compile(
    r'(?:"(?:overlay_owner|geometry_cache|overlap_reasons)"|\b(?:val|var)\s+(?:overlay_owner|geometry_cache|overlap_reasons)\b)'
)


def _read(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError):
        # 二进制 / 读不到：按「不可判定」处理（fail-closed），由调用方记违规
        return ""


def claim_violations(text: str, where: str) -> list[str]:
    """O1：逐行判定「把覆盖层说成系统状态栏修改」。"""
    out: list[str] = []
    for lineno, line in enumerate(text.splitlines(), 1):
        if is_comment_line(line):
            continue
        if not CLAIM_RE.search(line):
            continue
        if any(negation in line for negation in NEGATIONS):
            continue
        out.append(f"O1 {where}:{lineno} 把覆盖层说成系统状态栏修改：{line.strip()[:64]}")
    return out


def owner_violations(overlay_files: dict[str, str]) -> list[str]:
    """O2：状态栏区域覆盖层只允许两处，且必须经单活闸门。入参：相对路径 → 文本。"""
    out: list[str] = []
    allowed = {path: gate for path, (gate, _) in STATUS_BAR_OVERLAYS.items()}
    for path, text in overlay_files.items():
        gate = allowed.get(path)
        if gate is None:
            out.append(f"O2 {path}: 出现第三处状态栏区域覆盖层窗口（引用 status_bar_height 且构造 TYPE_APPLICATION_OVERLAY），须先过单活闸门并同步本门禁")
            continue
        if gate not in text:
            out.append(f"O2 {path}: {STATUS_BAR_OVERLAYS[path][1]}，但全文未出现 {gate}")
    for path, (_, why) in STATUS_BAR_OVERLAYS.items():
        if path not in overlay_files:
            out.append(f"O2 扫描面缺失：{path} 不再是状态栏区域覆盖层（{why}；被删或改名须同步本门禁）")
    return out


def owner_detail_violations(signal_text: str, service_text: str, gradle_text: str) -> list[str]:
    """O2 细则：伪装侧抢占登记 + 摘窗释放；状态栏侧挂窗前过闸门；模块依赖登记。"""
    out: list[str] = []
    for pattern, why in (
        (r"OverlayOwnerGate\.revoke\(\s*OverlayOwnerState\.SIGNAL_DISGUISE\s*\)", "挂窗前未先请对方让贤"),
        (r"OverlayOwnerGate\.tryClaim\(\s*OverlayOwnerState\.SIGNAL_DISGUISE", "挂窗前未登记信号伪装所有权"),
        (r"OverlayOwnerGate\.release\(\s*OverlayOwnerState\.SIGNAL_DISGUISE", "摘窗未释放所有权"),
    ):
        if not re.search(pattern, signal_text):
            out.append(f"O2 {SIGNAL}: {why}（N-SBAR-002 R0）")
    if "StatusBarOverlapGuard.beginAttach(" not in service_text:
        out.append(f"O2 {SERVICE}: 挂窗前未过 StatusBarOverlapGuard.beginAttach 闸门")
    if 'project(":core:statusbar")' not in gradle_text:
        out.append(f"O2 {DISGUISE_GRADLE}: 未声明对 :core:statusbar 的依赖（单活闸门须是进程内唯一真值）")
    return out


def renderer_violations(text: str, where: str) -> list[str]:
    """O3：渲染器只认 OverlapDecision，不直接读契约开关决定绘制。"""
    out: list[str] = []
    for lineno, raw in enumerate(text.splitlines(), 1):
        if is_comment_line(raw):
            continue
        for pattern, why in RENDERER_FORBIDDEN:
            if pattern.search(raw):
                out.append(f"O3 {where}:{lineno} {why}：{raw.strip()[:64]}")
    for pattern, why in RENDERER_REQUIRED:
        if not pattern.search(text):
            out.append(f"O3 {where}: 缺少「{why}」")
    return out


def readback_violations(text: str, where: str) -> list[str]:
    """O4：覆盖层动作的 verify 是几何读回，rollback 摘窗清所有权。"""
    out: list[str] = []
    if "VerifiedAction(" not in text:
        out.append(f"O4 {where}: 不再以 VerifiedAction 承载覆盖层")
    if not re.search(r"verify\s*=\s*\{\s*StatusBarOverlapGuard\.verifyOverlap\(", text):
        out.append(f"O4 {where}: OVERLAY_BAR 的 verify 不是几何读回 StatusBarOverlapGuard.verifyOverlap（挂上 ≠ 不重叠）")
    if not re.search(r"rollback\s*=\s*\{[^}]*?StatusBarOverlapGuard\.endAttach\(", text, re.DOTALL):
        out.append(f"O4 {where}: rollback 未摘窗清所有权 StatusBarOverlapGuard.endAttach")
    return out


def constant_violations(contract: str, resolver: str, geometry: str, codec_text: str) -> list[str]:
    """O5：契约常量同源，非契约槽位不进编解码路径（契约模型与编解码在同一文件）。"""
    out: list[str] = []
    for pattern, why in (
        (r"const val STATUS_BAR_CONTRACT_MAJOR = 1\b", "契约主版本须为 1（旧文档按不兼容拒绝）"),
        (r'const val STATUS_BAR_CONTRACT_VERSION = "1\.1\.0"', "契约版本须为 1.1.0（DC-023）"),
        (r"const val OVERLAY_OWNERS = 1\b", "状态栏覆盖层只能单活"),
        (r"val maxOverlayOwners:\s*Int\s*=\s*1\b", "maxOverlayOwners 默认须为 1"),
        (r"overlap\.maxOverlayOwners != TokenBounds\.OVERLAY_OWNERS", "校验须与 TokenBounds.OVERLAY_OWNERS 同源"),
        (r"const val GEOMETRY_TTL_MS_MIN = 0L\b", "几何有效期下界须为 0"),
        (r"const val GEOMETRY_TTL_MS_MAX = 10_000L\b", "几何有效期上界须为 10000"),
        (r"val geometryTtlMs:\s*Long\s*=\s*1_500\b", "geometryTtlMs 默认须为 1500"),
        (r"TokenBounds\.GEOMETRY_TTL_MS_MIN\b", "校验须引用 TokenBounds.GEOMETRY_TTL_MS_MIN"),
        (r"TokenBounds\.GEOMETRY_TTL_MS_MAX\b", "校验须引用 TokenBounds.GEOMETRY_TTL_MS_MAX"),
        (r'val TOP_KEYS = LEGACY_TOP_KEYS \+ "overlap"', "第 11 个顶层键须是 overlap"),
    ):
        if not re.search(pattern, contract):
            out.append(f"O5 {CONTRACT}: {why}")
    legacy = re.search(r"LEGACY_TOP_KEYS = listOf\((.*?)\)", contract, re.DOTALL)
    if not legacy or len(re.findall(r'"(\w+)"', legacy.group(1))) != 10:
        out.append(f"O5 {CONTRACT}: 旧版（1.0.x）顶层键须恰为 10 个（迁移桥识别依据）")
    for pattern, why in (
        (r"object OverlayOwnerGate\b", "单活闸门须在纯 JVM 内核"),
        (r"fun tryClaim\(", "闸门缺 tryClaim"),
        (r"fun revoke\(requester:\s*OverlayOwnerState\)", "闸门缺带发起方的 revoke"),
        (r"fun release\(who:\s*OverlayOwnerState\)", "闸门缺 release"),
    ):
        if not re.search(pattern, resolver):
            out.append(f"O5 {RESOLVER}: {why}")
    if not re.search(r"fun fingerprintOf\(", geometry):
        out.append(f"O5 {GEOMETRY}: 缺几何指纹 fingerprintOf")
    hit = NON_CONTRACT_SLOT_RE.search(codec_text)
    if hit:
        out.append(f"O5 {CONTRACT}: 非契约槽位 {hit.group(0)} 出现在编解码路径（不得进导入导出 / 回滚）")
    return out


def check() -> list[str]:
    violations: list[str] = []

    # O1 诚实文案：feature/disguise
    if not (ROOT / DISGUISE_KT).is_dir():
        violations.append(f"扫描面缺失：{DISGUISE_KT}（模块被删或改名须同步改本门禁）")
    else:
        for kt in sorted((ROOT / DISGUISE_KT).rglob("*.kt")):
            violations += claim_violations(_read(kt), str(kt.relative_to(ROOT)))

    # O2 单活登记：全仓 feature/ 下「状态栏区域覆盖层」
    features = ROOT / "feature"
    if not features.is_dir():
        violations.append("扫描面缺失：feature/（模块布局变更须同步改本门禁）")
    else:
        overlays: dict[str, str] = {}
        for kt in sorted(features.rglob("*.kt")):
            rel = str(kt.relative_to(ROOT))
            if "/build/" in kt.as_posix():
                continue
            text = _read(kt)
            if "TYPE_APPLICATION_OVERLAY" not in text:
                continue
            if rel in STATUS_BAR_OVERLAYS or "status_bar_height" in text:
                overlays[rel] = text
        violations += owner_violations(overlays)
    signal, service, gradle = _read(ROOT / SIGNAL), _read(ROOT / SERVICE), _read(ROOT / DISGUISE_GRADLE)
    if not signal:
        violations.append(f"O2 扫描面缺失：{SIGNAL}（或读不到）")
    if not service:
        violations.append(f"O2 扫描面缺失：{SERVICE}（或读不到）")
    if not gradle:
        violations.append(f"O2 扫描面缺失：{DISGUISE_GRADLE}（或读不到）")
    if signal and service and gradle:
        violations += owner_detail_violations(signal, service, gradle)

    # O3 裁决归口 / O4 几何读回
    for path, rule, fn in ((RENDERER, "O3", renderer_violations), (CONTROLLER, "O4", readback_violations)):
        text = _read(ROOT / path)
        if not text:
            violations.append(f"{rule} 扫描面缺失：{path}（或读不到）")
            continue
        violations += fn(text, str(path))
    if "fun verifyOverlap(" not in _read(ROOT / GUARD):
        violations.append(f"O4 扫描面缺失：{GUARD} 缺 fun verifyOverlap(（或读不到）")

    # O5 常量同源
    contract, resolver, geometry = _read(ROOT / CONTRACT), _read(ROOT / RESOLVER), _read(ROOT / GEOMETRY)
    for path, text in ((CONTRACT, contract), (RESOLVER, resolver), (GEOMETRY, geometry)):
        if not text:
            violations.append(f"O5 扫描面缺失：{path.relative_to(ROOT)}（或读不到）")
    if contract and resolver and geometry:
        violations += constant_violations(contract, resolver, geometry, contract)
    return violations


def self_test() -> int:
    failed = 0

    def check_case(desc: str, ok: bool, detail: object = "") -> None:
        nonlocal failed
        if ok:
            print(f"[self-test] ✓ {desc}")
        else:
            failed += 1
            print(f"[self-test] ✗ {desc} {detail}", file=sys.stderr)

    # O1：肯定宣称必须被拒，否定声明 / 注释放行
    check_case("O1「修改了系统状态栏」被拒", len(claim_violations('val a = "本功能修改了系统状态栏的图标排布"', "x.kt")) == 1)
    check_case("O1「替换系统状态栏」被拒", len(claim_violations('s = "替换系统状态栏的信号显示"', "x.kt")) == 1)
    check_case("O1「非系统状态栏修改」放行", claim_violations('body = "仅本应用覆盖层像素，非系统状态栏修改"', "x.kt") == [])
    check_case("O1 注释里的「禁止冒称」讨论不算文案", claim_violations(" * 防止冒称「修改了系统状态栏」", "x.kt") == [])

    # O2：两处状态栏区域覆盖层必须登记；第三处必须被拒
    good = {str(SERVICE): "StatusBarOverlapGuard.beginAttach(", str(SIGNAL): "OverlayOwnerGate.tryClaim("}
    check_case("O2 两处覆盖层各自经闸门放行", owner_violations(good) == [])
    check_case("O2 伪装侧未登记所有权被拒", len(owner_violations({str(SERVICE): "StatusBarOverlapGuard.beginAttach(", str(SIGNAL): "addView("})) == 1)
    check_case("O2 状态栏侧未过守卫闸门被拒", len(owner_violations({str(SERVICE): "addView(", str(SIGNAL): "OverlayOwnerGate.tryClaim("})) == 1)
    third = dict(good, **{"feature/x/src/main/kotlin/com/x/ThirdBarService.kt": "TYPE_APPLICATION_OVERLAY"})
    check_case("O2 第三处状态栏区域覆盖层被拒", len(owner_violations(third)) == 1 and "第三处" in owner_violations(third)[0])
    missing = {str(SIGNAL): "OverlayOwnerGate.tryClaim("}
    check_case("O2 白名单文件不再是覆盖层 = 扫描面缺失被拒", len(owner_violations(missing)) == 1 and "扫描面缺失" in owner_violations(missing)[0])
    signal_ok = "OverlayOwnerGate.revoke(OverlayOwnerState.SIGNAL_DISGUISE)\nOverlayOwnerGate.tryClaim(OverlayOwnerState.SIGNAL_DISGUISE)\nOverlayOwnerGate.release(OverlayOwnerState.SIGNAL_DISGUISE)"
    service_ok = "StatusBarOverlapGuard.beginAttach(this, current, metrics)"
    gradle_ok = 'implementation(project(":core:statusbar"))'
    check_case("O2 细则齐备放行", owner_detail_violations(signal_ok, service_ok, gradle_ok) == [])
    check_case("O2 细则：摘窗不释放所有权被拒", len(owner_detail_violations(signal_ok.replace("OverlayOwnerGate.release(OverlayOwnerState.SIGNAL_DISGUISE)", ""), service_ok, gradle_ok)) == 1)
    check_case("O2 细则：未声明内核依赖被拒", len(owner_detail_violations(signal_ok, service_ok, "")) == 1)

    # O3：渲染器只认裁决
    renderer_ok = "fun draw(decision: OverlapDecision) { drawMask(canvas, decision.maskRects); forbidden = decision.forbidden }"
    check_case("O3 只认裁决的渲染器放行", renderer_violations(renderer_ok, "BarRenderer.kt") == [])
    check_case("O3 直接读 contract.features 被拒", len(renderer_violations(renderer_ok + " if (contract.features.battery) {}", "BarRenderer.kt")) == 1)
    check_case("O3 直接读 contract.iconHiding 被拒", len(renderer_violations(renderer_ok + " val m = contract.iconHiding.mode", "BarRenderer.kt")) >= 1)
    check_case("O3 间接读 iconHiding 被拒", len(renderer_violations(renderer_ok + " val m = spec.iconHiding.mode", "BarRenderer.kt")) == 1)
    check_case("O3 回退 MASK_SLOTS 被拒", len(renderer_violations(renderer_ok + " MASK_SLOTS.indexOf(icon)", "BarRenderer.kt")) == 1)
    check_case("O3 不接裁决被拒", len(renderer_violations("fun draw(contract: StatusBarContract) {}", "BarRenderer.kt")) >= 3)
    check_case("O3 注释里的旧口径讨论不算违规", renderer_violations(renderer_ok + "\n // 不再像旧版那样直接读 contract.features 与 MASK_SLOTS", "BarRenderer.kt") == [])

    # O4：几何读回
    action_ok = ("VerifiedAction(\n id = A,\n apply = { ensureEngine() },\n"
                 " verify = { StatusBarOverlapGuard.verifyOverlap(context, contract) },\n"
                 " rollback = {\n  StatusBarOverlapGuard.endAttach(context, reason)\n },\n)")
    check_case("O4 几何读回动作放行", readback_violations(action_ok, "C.kt") == [])
    check_case("O4 verify 不是几何读回被拒", len(readback_violations(action_ok.replace("StatusBarOverlapGuard.verifyOverlap(", "true //"), "C.kt")) == 1)
    check_case("O4 rollback 不摘窗被拒", len(readback_violations(action_ok.replace("StatusBarOverlapGuard.endAttach(context, reason)", "Unit"), "C.kt")) == 1)
    check_case("O4 不用 VerifiedAction 被拒", len(readback_violations("fun attach() {}", "C.kt")) == 3)

    # O5：常量同源
    contract_ok = (
        'const val STATUS_BAR_CONTRACT_MAJOR = 1\nconst val STATUS_BAR_CONTRACT_VERSION = "1.1.0"\n'
        "const val OVERLAY_OWNERS = 1\nconst val GEOMETRY_TTL_MS_MIN = 0L\nconst val GEOMETRY_TTL_MS_MAX = 10_000L\n"
        "val geometryTtlMs: Long = 1_500\nval maxOverlayOwners: Int = 1\n"
        "if (overlap.maxOverlayOwners != TokenBounds.OVERLAY_OWNERS) bad()\n"
        "if (it < TokenBounds.GEOMETRY_TTL_MS_MIN || it > TokenBounds.GEOMETRY_TTL_MS_MAX) bad()\n"
        'val TOP_KEYS = LEGACY_TOP_KEYS + "overlap"\n'
        'private val LEGACY_TOP_KEYS = listOf("schema", "version", "preset", "features", "tokens", "lyrics", "icon", "customText", "iconHiding", "launch")'
    )
    resolver_ok = "object OverlayOwnerGate {\n fun tryClaim(who: OverlayOwnerState) = Unit\n fun revoke(requester: OverlayOwnerState) = true\n fun release(who: OverlayOwnerState) = true\n}"
    geometry_ok = "object BarGeometry { fun fingerprintOf(facts: PlatformFacts) = \"\" }"
    check_case("O5 常量同源放行", constant_violations(contract_ok, resolver_ok, geometry_ok, "fun encode(contract) = encodeToDocument(contract)") == [])
    check_case("O5 主版本漂移被拒", len(constant_violations(contract_ok.replace("STATUS_BAR_CONTRACT_MAJOR = 1", "STATUS_BAR_CONTRACT_MAJOR = 2"), resolver_ok, geometry_ok, "")) == 1)
    check_case("O5 单活所有者数被改被拒", len(constant_violations(contract_ok.replace("val maxOverlayOwners: Int = 1", "val maxOverlayOwners: Int = 2"), resolver_ok, geometry_ok, "")) == 1)
    check_case("O5 几何有效期上界漂移被拒", len(constant_violations(contract_ok.replace("GEOMETRY_TTL_MS_MAX = 10_000L", "GEOMETRY_TTL_MS_MAX = 60_000L"), resolver_ok, geometry_ok, "")) == 1)
    check_case("O5 旧键清单不再是 10 个被拒", len(constant_violations(contract_ok.replace('"launch")', '"launch", "overlap")'), resolver_ok, geometry_ok, "")) == 1)
    check_case("O5 闸门缺带发起方的 revoke 被拒", len(constant_violations(contract_ok, resolver_ok.replace("revoke(requester: OverlayOwnerState)", "revoke()"), geometry_ok, "")) == 1)
    check_case("O5 非契约槽位成为契约字段被拒", len(constant_violations(contract_ok, resolver_ok, geometry_ok, "@Serializable data class overlap(val overlay_owner: String)")) == 1)
    check_case("O5 非契约槽位成为 JSON 键被拒", len(constant_violations(contract_ok, resolver_ok, geometry_ok, 'obj["geometry_cache"]')) == 1)
    check_case("O5 诊断串里的槽位名不算契约", constant_violations(contract_ok, resolver_ok, geometry_ok, 'detail = "R0 overlay_owner=NONE"') == [])

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— statusbar_overlap_gate 门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ statusbar_overlap_gate 全部夹具符合预期")
    return 0


def main(argv: list[str]) -> int:
    if argv == ["--self-test"]:
        return self_test()
    if argv:
        print("用法: python3 tools/statusbar_overlap_gate.py [--self-test]", file=sys.stderr)
        return 2
    violations = check()
    if violations:
        print(f"statusbar_overlap_gate：{len(violations)} 处违反状态栏重叠裁决不变式（N-SBAR-002 / ADR-021 决策 11）", file=sys.stderr)
        for violation in violations:
            print(f"  · {violation}", file=sys.stderr)
        return 1
    print("statusbar_overlap_gate：通过（诚实文案 / 单活登记 / 裁决归口 / 几何读回 / 常量同源）")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
