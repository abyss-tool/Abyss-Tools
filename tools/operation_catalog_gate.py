#!/usr/bin/env python3
"""operation_catalog_gate.py —— P11-B 操作目录与放行面冻结门禁（第 38 步）。

为什么需要它（N-RTB-001 FR-019/020 / P11-A 架构规格 §1.2 不变式 I-1 与
准入规格 §0「全局不变式」）：
  P11 起多模式后端扩容——操作目录、能力矩阵、后端视图都会长。这套门禁把
  「扩容不越权」钉进 CI：SPI 八方法零漂移、放行消费点零漂移、目录命令零
  运行时拼串、执行能力面实现零越线、daemon 解耦锚点在位。任何一行变化都
  必须改本门禁的冻结表 —— 显式评审动作，不允许无声漂移。

规则（每条 = 一组冻结表 + 扫描器）：
  P1 SPI 八方法冻结 —— `PrivilegeBackend` 接口方法名集合必须与
     `SPI_FROZEN_METHODS` 完全一致（增删改即红；`OperationCapableBackend`
     必须是独立接口，不得混入 SPI 定义文件）。
  P2 放行消费点冻结 —— 生产源集 `.allows(` 调用点（注释/字符串剥离后）
     必须与 `ALLOWS_FROZEN_SITES` 逐文件一致：新增未登记即红，已登记
     消失也红（僵尸表项）。P11-A 文档口径「19 处消费点」= 审计宽口径
     （含 KDoc 公式引用等）；本门禁冻结的是 **13 处真实代码调用点 / 8 文件**
     （2026-12-31 精确对账：blank 非代码后逐点统计——见 P11-B 实施记录）。
  P3 目录零拼串 —— `core/privilege` 登记目录内 `FixedCommand("…")` 与
     `commands =` 命令字面量不得含 `$`（模板插值）/ 反引号 / 分号拼接 ——
     固定命令模板的唯一形态是常量字面量（FR-019「零运行时拼串」）。
  P4 执行能力面实现冻结 —— 生产源集 `: OperationCapableBackend` 实现类
     必须在 `OCB_IMPL_ALLOWLIST`（P11-B = 空：执行面接线属 P11-D，逐条评审
     后才可扩表）。
  P5 daemon 解耦锚点 —— `AbyssApplication.kt` 必须包含
     `ShellAvailabilityPolicy.collectionReady(`（死锁② D2-2 合流锚点），
     且不得出现旧形态 `shellAvailability = nexusRuntime.state`（单布尔回归
     即红）。
  P6 目录 ↔ 静态矩阵双源 —— 生产源集登记的全部 operationId 必须出现在
     《P11_后端能力矩阵正式版.md》（代码里藏着矩阵没有的操作 = 红；运行时
     双源一致由 :core:privilege StaticMatrixConsistencyTest 单测钉死，
     本门禁覆盖 CI 的 Python 面与「源集新操作未同步文档」形态）。

退出码：0 = 通过；1 = 存在违规；2 = 运行环境错误。
用法：
  python3 tools/operation_catalog_gate.py             # 校验（local_gate 第 38 步）
  python3 tools/operation_catalog_gate.py --self-test # 门禁自测（坏输入必须被拒）
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# ── P1：SPI 八方法冻结表（N-RTB-001 FR-001；P2-B/P4 定稿，P11 不改）──────────
SPI_FILE = ROOT / "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/PrivilegeBackend.kt"
SPI_FROZEN_METHODS = (
    "metadata",
    "checkCompatibility",
    "requiredCapabilities",
    "status",
    "requestAuthorization",
    "verifyGrantedCapabilities",
    "revokeAuthorization",
    "closeSession",
)
SPI_METHOD_RE = re.compile(r"^\s*(?:suspend\s+)?fun\s+([a-zA-Z][a-zA-Z0-9_]*)\s*\(", re.M)

# ── P2：放行消费点冻结表（2026-12-31 P11-B 基线精确对账）──────────────────────
# 文件 → 生产代码中 `.allows(` 调用点数（注释/字符串剥离后统计）。
# 增删调用点 = 显式改本表 + 评审记录（P11-E selector 消费 grant 轴时须登记）。
ALLOWS_FROZEN_SITES: dict[str, int] = {
    "app/src/main/kotlin/com/abyss/tools/nexus/NexusShellAdapter.kt": 1,
    # 2027-01-01 评审：取消工具页「以受限模式进入」门禁后，两个应用外壳的路由层不再调用
    # `.allows(`（工具页一律直达，缺少特权通道时由功能页与执行流水给出输出提示），销记两条。
    "core/common/src/main/kotlin/com/abyss/tools/core/common/WorkbenchState.kt": 1,
    "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem/component/PrivilegeChip.kt": 2,
    "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/NexusGrantIssuer.kt": 1,
    "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/PrivilegeClient.kt": 1,
    # 同上：ToolScreen 的「以受限模式进入」按钮（第 3 处消费点）随门禁一并取消，冻结数 3 → 2。
    "feature/navhub/src/main/kotlin/com/abyss/tools/feature/navhub/NavHubScreen.kt": 2,
}
# 生产源集根枚举（对齐 nexus_invariant_gate._production_roots 约定：分组目录
# 下逐模块 <group>/<module>/src/main + app/src/main；不存在的目录不进扫描面，
# fail-closed 由冻结表自身锚定——表内文件扫不到即僵尸登记报错）。
PRODUCTION_GROUPS = ("core", "feature", "vendor", "plugin-sdk")
ALLOWS_RE = re.compile(r"\.allows\s*\(")
TAG_ALLOWS = "<N-RTB-001>"

# ── P3：目录命令零拼串（FR-019；backend/ 登记目录）───────────────────────────
OPS_SCAN_ROOT = ROOT / "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend"
FIXED_COMMAND_RE = re.compile(r'FixedCommand\s*\(\s*"((?:[^"\\]|\\.)*)"')
COMMANDS_LITERAL_RE = re.compile(r'command\s*=\s*"((?:[^"\\]|\\.)*)"')
FORBIDDEN_IN_COMMAND = ("$", "`", ";")

# ── P4：OperationCapableBackend 生产实现冻结表（P11-B = 空——P11-D 扩表）──────
OCB_IMPL_ALLOWLIST: set[str] = set()
OCB_IMPL_RE = re.compile(r"[:>,]\s*OperationCapableBackend\b")

# ── P5：daemon 解耦锚点（死锁② D2-2）──────────────────────────────────────────
APP_FILE = ROOT / "app/src/main/kotlin/com/abyss/tools/AbyssApplication.kt"
DECOUPLE_ANCHOR = "ShellAvailabilityPolicy.collectionReady("
OLD_SHELL_AVAILABILITY_RE = re.compile(r"shellAvailability\s*=\s*nexusRuntime\.state\s*$", re.M)

# ── P6：目录 ↔ 静态矩阵双源（operationId 登记面 ⊆ 矩阵文档）──────────────────
MATRIX_DOC = ROOT / "docs/implementation/P11/P11_后端能力矩阵正式版.md"
OPERATION_ID_DECL_RE = re.compile(r'operationId\s*=\s*"([a-z0-9]+(?:-[a-z0-9]+)*)"')
OPS_ID_SCAN_ROOTS = (
    "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/ops",
    "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/rootsu",
)


def _blank_non_code(text: str) -> str:
    """把注释与字符串字面量替换为等长空白（保留行结构）—— 只查真正的代码。"""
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


# ── 检查器（root 参数化——self-test 可指向合成树）──────────────────────────────


def check_spi_frozen(root: Path) -> list[str]:
    """P1：SPI 八方法零漂移 + 扩展接口不混入。"""
    errors: list[str] = []
    spi = root / SPI_FILE.relative_to(ROOT)
    if not spi.is_file():
        return [f"P1 扫描面退化：缺少 {spi}"]
    code = _blank_non_code(spi.read_text(encoding="utf-8"))
    # 只取 interface PrivilegeBackend { … } 块内的方法名
    m = re.search(r"interface\s+PrivilegeBackend\b[^\{]*\{", code)
    if not m:
        return ["P1 扫描面退化：PrivilegeBackend.kt 中找不到 interface PrivilegeBackend 定义"]
    body = code[m.end(): code.find("\n}", m.end())]
    names = {mm.group(1) for mm in SPI_METHOD_RE.finditer(body)}
    expected = set(SPI_FROZEN_METHODS)
    if names != expected:
        for extra in sorted(names - expected):
            errors.append(f"P1 SPI 出现新方法「{extra}」——八方法契约（FR-001）零修改；扩面须独立接口并过评审（P1/<N-RTB-001>）")
        for missing in sorted(expected - names):
            errors.append(f"P1 SPI 方法「{missing}」消失——方法集合不得缺项（FR-001）")
    if re.search(r"\bOperationCapableBackend\b", body):
        errors.append("P1 OperationCapableBackend 混入 SPI 定义——扩展能力面必须是独立接口（FR-020，不进八方法）")
    return errors


def _production_roots(root: Path) -> tuple[Path, ...]:
    """枚举真实存在的生产源集根（对齐 nexus_invariant_gate 同名约定）。"""
    roots = [root / "app/src/main"] if (root / "app/src/main").is_dir() else []
    for group in PRODUCTION_GROUPS:
        base = root / group
        if base.is_dir():
            roots += [p for p in sorted(base.glob("*/src/main")) if p.is_dir()]
    return tuple(roots)


def check_allows_consumers(root: Path, frozen: dict[str, int] | None = None) -> list[str]:
    """P2：放行消费点逐文件冻结。"""
    table = dict(ALLOWS_FROZEN_SITES if frozen is None else frozen)
    errors: list[str] = []
    actual: dict[str, int] = {}
    for base in _production_roots(root):
        if not base.is_dir():
            errors.append(f"P2 扫描面退化：根不存在 {base}")
            continue
        for f in base.rglob("*.kt"):
            if any(part in f.parts for part in ("build", ".gradle", ".git")) or "/src/test/" in f.as_posix():
                continue
            code = _blank_non_code(f.read_text(encoding="utf-8"))
            cnt = len(ALLOWS_RE.findall(code))
            if cnt:
                actual[f.relative_to(root).as_posix()] = cnt
    for rel, cnt in sorted(actual.items()):
        want = table.get(rel)
        if want is None:
            errors.append(
                f"P2 新增 .allows( 消费点未登记：{rel}（{cnt} 处）——放行唯一走快照 allows；"
                f"新增消费必须改 ALLOWS_FROZEN_SITES 冻结表并附 {TAG_ALLOWS} 评审记录"
            )
        elif cnt != want:
            errors.append(
                f"P2 消费点数漂移：{rel} 冻结 {want} 处，实际 {cnt} 处——增删消费点是显式评审动作（{TAG_ALLOWS}）"
            )
    for rel in sorted(set(table) - set(actual)):
        errors.append(
            f"P2 僵尸登记：{rel} 已无 .allows( 调用点——消费点消失同样要评审与销记（{TAG_ALLOWS}）"
        )
    if not actual and not table:
        errors.append("P2 扫描面为空：生产源集一个 .allows( 消费点都没扫到——fail-closed 拒绝")
    return errors


def check_catalog_no_interpolation(root: Path) -> list[str]:
    """P3：目录命令模板零运行时拼串。"""
    errors: list[str] = []
    base = root / OPS_SCAN_ROOT.relative_to(ROOT)
    if not base.is_dir():
        return [f"P3 扫描面退化：缺少 {base}"]
    for f in sorted(base.rglob("*.kt")):
        text = f.read_text(encoding="utf-8")
        for m in FIXED_COMMAND_RE.finditer(text):
            cmd = m.group(1)
            for bad in FORBIDDEN_IN_COMMAND:
                if bad in cmd:
                    errors.append(
                        f"P3 目录命令含拼串字符「{bad}」：{f.relative_to(root)}:「{cmd}」"
                        "——固定命令模板只许常量字面量（FR-019 零运行时拼串）"
                    )
        for m in COMMANDS_LITERAL_RE.finditer(text):
            cmd = m.group(1)
            if not cmd:  # commands = listOf(...) 形态跳过（非字面量单命令）
                continue
            for bad in FORBIDDEN_IN_COMMAND:
                if bad in cmd:
                    errors.append(
                        f"P3 命令字面量含拼串字符「{bad}」：{f.relative_to(root)}:「{cmd}」（FR-019）"
                    )
    return errors


def check_ocb_impl_allowlist(root: Path, allowlist: set[str] | None = None) -> list[str]:
    """P4：OperationCapableBackend 生产实现冻结（P11-B = 零）。"""
    allowed = OCB_IMPL_ALLOWLIST if allowlist is None else allowlist
    errors: list[str] = []
    for base in _production_roots(root):
        for f in base.rglob("*.kt"):
            if any(part in f.parts for part in ("build", ".gradle", ".git")) or "/src/test/" in f.as_posix():
                continue
            rel = f.relative_to(root).as_posix()
            code = _blank_non_code(f.read_text(encoding="utf-8"))
            if OCB_IMPL_RE.search(code) and rel not in allowed:
                errors.append(
                    f"P4 OperationCapableBackend 实现越线：{rel}——P11-B 执行面零接线；"
                    "P11-D 起逐后端评审后扩 OCB_IMPL_ALLOWLIST"
                )
    return errors


def check_shell_availability_decoupled(root: Path) -> list[str]:
    """P5：daemon 解耦锚点在位 + 旧单布尔形态禁入。"""
    errors: list[str] = []
    app = root / APP_FILE.relative_to(ROOT)
    if not app.is_file():
        return [f"P5 扫描面退化：缺少 {app}"]
    text = app.read_text(encoding="utf-8")
    if DECOUPLE_ANCHOR not in text:
        errors.append(
            "P5 daemon 解耦锚点缺失：AbyssApplication 须以 ShellAvailabilityPolicy.collectionReady("
            " 合流 daemon 就绪 ∧ 任一 shell 通道 S2∧S3（死锁② D2-2）"
        )
    if OLD_SHELL_AVAILABILITY_RE.search(text):
        errors.append(
            "P5 旧形态回归：shellAvailability 直接绑定 nexusRuntime.state（单布尔代理 daemon）"
            "——死锁② 已解耦，禁止回潮"
        )
    return errors


def check_catalog_ids_in_matrix_doc(root: Path) -> list[str]:
    """P6：源集登记的 operationId ⊆ 静态矩阵文档。"""
    errors: list[str] = []
    doc = root / MATRIX_DOC.relative_to(ROOT)
    if not doc.is_file():
        return [f"P6 扫描面退化：缺少 {doc}"]
    doc_text = doc.read_text(encoding="utf-8")
    ids: set[str] = set()
    for scan in OPS_ID_SCAN_ROOTS:
        base = root / scan
        if not base.is_dir():
            errors.append(f"P6 扫描面退化：缺少 {scan}")
            continue
        for f in sorted(base.rglob("*.kt")):
            for m in OPERATION_ID_DECL_RE.finditer(f.read_text(encoding="utf-8")):
                ids.add(m.group(1))
    if not ids:
        errors.append("P6 扫描面为空：登记目录一个 operationId 都没扫到——fail-closed 拒绝")
    for op_id in sorted(ids):
        if f"`{op_id}`" not in doc_text:
            errors.append(
                f"P6 目录操作「{op_id}」未出现在《P11_后端能力矩阵正式版.md》——"
                "代码与静态矩阵双源一致是验收硬条件（架构规格 §7.4），扩表必须同步矩阵"
            )
    return errors


# ── 入口 ─────────────────────────────────────────────────────────────────────


def run_all(root: Path) -> list[str]:
    errors: list[str] = []
    errors += check_spi_frozen(root)
    errors += check_allows_consumers(root)
    errors += check_catalog_no_interpolation(root)
    errors += check_ocb_impl_allowlist(root)
    errors += check_shell_availability_decoupled(root)
    errors += check_catalog_ids_in_matrix_doc(root)
    return errors


def _self_test() -> int:
    """门禁自测：每条规则的坏输入必须被拒、好输入必须通过。"""
    failures: list[str] = []

    def check(label: str, errors: list[str], expect_bad: bool) -> None:
        if expect_bad and not errors:
            failures.append(f"自测失败：{label} —— 坏输入未被拒（规则失灵）")
        if not expect_bad and errors:
            failures.append(f"自测失败：{label} —— 好输入被误拒：{errors[:2]}")

    with tempfile.TemporaryDirectory() as td:
        base = Path(td)

        def write(rel: str, text: str) -> None:
            p = base / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")

        # ── 好基线（与冻结表一致的最小合成树）──────────────────────────────
        # 分组目录在位（空组不进扫描面；fail-closed 由冻结表锚定）
        for d in ("feature", "vendor", "plugin-sdk"):
            (base / d).mkdir(parents=True, exist_ok=True)
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/PrivilegeBackend.kt",
            "interface PrivilegeBackend {\n"
            "    fun metadata(): BackendMetadata\n"
            "    fun checkCompatibility(p: DeviceProfile, v: CompatVerdict): Boolean\n"
            "    fun requiredCapabilities(): Set<NexusCapability>\n"
            "    fun status(): BackendStatus\n"
            "    suspend fun requestAuthorization(): Result<AuthorizationHandle>\n"
            "    suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation>\n"
            "    suspend fun revokeAuthorization(): Result<Unit>\n"
            "    suspend fun closeSession(): Result<Unit>\n"
            "}\n",
        )
        write(
            "app/src/main/kotlin/com/abyss/tools/nexus/NexusShellAdapter.kt",
            "val ok = grant.allows(capabilities)\n",
        )
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/rootsu/RootOperation.kt",
            'enum class RootOperation {\n    IDENTITY_PROBE(operationId = "identity-probe")\n}\n',
        )
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/ops/OperationCatalog.kt",
            'val spec = BackendOperationSpec(operationId = "identity-probe",\n'
            '    commands = listOf(FixedCommand("id", "读回")))\n',
        )
        write(
            "docs/implementation/P11/P11_后端能力矩阵正式版.md",
            "| `identity-probe` | NORMAL_APP/ROOT_SU | ✅ | 🔶 | ⛔ | ⛔ | 🔶 | B |\n",
        )
        write(
            "app/src/main/kotlin/com/abyss/tools/AbyssApplication.kt",
            "val flow = combine(daemon, channel) { d, s ->\n"
            "    ShellAvailabilityPolicy.collectionReady(d, s)\n"
            "}\n"
            "shellAvailability = flow\n",
        )
        good_allows = {"app/src/main/kotlin/com/abyss/tools/nexus/NexusShellAdapter.kt": 1}
        check("P1 好基线", check_spi_frozen(base), expect_bad=False)
        check("P2 好基线", check_allows_consumers(base, good_allows), expect_bad=False)
        check("P3 好基线", check_catalog_no_interpolation(base), expect_bad=False)
        check("P4 好基线", check_ocb_impl_allowlist(base), expect_bad=False)
        check("P5 好基线", check_shell_availability_decoupled(base), expect_bad=False)
        check("P6 好基线", check_catalog_ids_in_matrix_doc(base), expect_bad=False)

        # ── 坏输入逐规则拒 ─────────────────────────────────────────────────
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/PrivilegeBackend.kt",
            "interface PrivilegeBackend {\n"
            "    fun metadata(): BackendMetadata\n"
            "    fun checkCompatibility(p: DeviceProfile, v: CompatVerdict): Boolean\n"
            "    fun requiredCapabilities(): Set<NexusCapability>\n"
            "    fun status(): BackendStatus\n"
            "    suspend fun requestAuthorization(): Result<AuthorizationHandle>\n"
            "    suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation>\n"
            "    suspend fun revokeAuthorization(): Result<Unit>\n"
            "    suspend fun closeSession(): Result<Unit>\n"
            "    fun ninthMethod(): Int\n"
            "}\n",
        )
        check("P1 SPI 第九方法必须被拒", check_spi_frozen(base), expect_bad=True)

        # 坏例二：扩展能力面混入 SPI 定义体（FR-020 独立接口纪律——藏在
        # interface PrivilegeBackend { } 内部的嵌套接口必须被拒）
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/PrivilegeBackend.kt",
            "interface PrivilegeBackend {\n"
            "    fun metadata(): BackendMetadata\n"
            "    fun checkCompatibility(p: DeviceProfile, v: CompatVerdict): Boolean\n"
            "    fun requiredCapabilities(): Set<NexusCapability>\n"
            "    fun status(): BackendStatus\n"
            "    suspend fun requestAuthorization(): Result<AuthorizationHandle>\n"
            "    suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation>\n"
            "    suspend fun revokeAuthorization(): Result<Unit>\n"
            "    suspend fun closeSession(): Result<Unit>\n"
            "    interface OperationCapableBackend : PrivilegeBackend\n"
            "}\n",
        )
        check("P1 OCB 混入 SPI 体必须被拒", check_spi_frozen(base), expect_bad=True)
        # 恢复八方法好基线（后续坏例不再动 SPI 文件）
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/PrivilegeBackend.kt",
            "interface PrivilegeBackend {\n"
            "    fun metadata(): BackendMetadata\n"
            "    fun checkCompatibility(p: DeviceProfile, v: CompatVerdict): Boolean\n"
            "    fun requiredCapabilities(): Set<NexusCapability>\n"
            "    fun status(): BackendStatus\n"
            "    suspend fun requestAuthorization(): Result<AuthorizationHandle>\n"
            "    suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation>\n"
            "    suspend fun revokeAuthorization(): Result<Unit>\n"
            "    suspend fun closeSession(): Result<Unit>\n"
            "}\n",
        )
        write(
            "app/src/main/kotlin/com/abyss/tools/nexus/NexusShellAdapter.kt",
            "val a = grant.allows(caps)\nval b = snapshot.allows(caps)\n",
        )
        check("P2 消费点新增必须被拒", check_allows_consumers(base, good_allows), expect_bad=True)
        write(
            "app/src/main/kotlin/com/abyss/tools/nexus/NexusShellAdapter.kt",
            "// 仅注释提及 .allows( 不算消费点\n",
        )
        check("P2 消费点消失（僵尸登记）必须被拒", check_allows_consumers(base, good_allows), expect_bad=True)
        write(
            "app/src/main/kotlin/com/abyss/tools/nexus/NexusShellAdapter.kt",
            "val ok = grant.allows(capabilities)\n",
        )

        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/ops/OperationCatalog.kt",
            'val s = BackendOperationSpec(operationId = "identity-probe",\n'
            '    commands = listOf(FixedCommand("id; " + extra, "注入"), FixedCommand("echo $x", "插值")))\n',
        )
        check("P3 命令拼串必须被拒", check_catalog_no_interpolation(base), expect_bad=True)
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/ops/OperationCatalog.kt",
            'val spec = BackendOperationSpec(operationId = "identity-probe",\n'
            '    commands = listOf(FixedCommand("id", "读回")))\n',
        )

        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/ops/Evil.kt",
            "class EvilBackend : PrivilegeBackend, OperationCapableBackend {}\n",
        )
        check("P4 执行面越线必须被拒", check_ocb_impl_allowlist(base), expect_bad=True)
        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/ops/Evil.kt",
            "",
        )

        write(
            "app/src/main/kotlin/com/abyss/tools/AbyssApplication.kt",
            "shellAvailability = nexusRuntime.state\n",
        )
        check("P5 旧单布尔形态必须被拒", check_shell_availability_decoupled(base), expect_bad=True)
        write(
            "app/src/main/kotlin/com/abyss/tools/AbyssApplication.kt",
            "val flow = combine(a, b) { d, s -> ShellAvailabilityPolicy.collectionReady(d, s) }\n",
        )

        write(
            "core/privilege/src/main/kotlin/com/abyss/tools/core/privilege/backend/rootsu/RootOperation.kt",
            'enum class RootOperation {\n    IDENTITY_PROBE(operationId = "hidden-op")\n}\n',
        )
        check("P6 矩阵外隐藏操作必须被拒", check_catalog_ids_in_matrix_doc(base), expect_bad=True)

    if failures:
        for f in failures:
            print(f"  ✗ {f}", file=sys.stderr)
        print(f"自测失败：{len(failures)} 项", file=sys.stderr)
        return 1
    print("operation_catalog_gate 自测通过：6 组规则坏输入全拒 / 好基线全过")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description="P11 操作目录与放行面冻结门禁")
    ap.add_argument("--self-test", action="store_true", help="跑内置自测（坏输入必须被拒）")
    ap.add_argument("--root", default=str(ROOT), help="仓库根（自测 / 离线校验用）")
    args = ap.parse_args()

    if args.self_test:
        return _self_test()

    errors = run_all(Path(args.root))
    if errors:
        print(f"✗ operation_catalog_gate：{len(errors)} 处违规", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1
    print("✓ operation_catalog_gate：SPI 八方法 / 放行消费点 / 目录零拼串 / 执行面冻结 / daemon 解耦 / 双源一致 全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
