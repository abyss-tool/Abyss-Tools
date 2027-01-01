#!/usr/bin/env python3
"""P11 矩阵文档生成器（原路线图顺延项 ④——「生成脚本与单测同源」落地）。

事实源链路（三段，任一漂移都有确定红灯位置）：

    运行时（OperationCatalog + 后端元数据）
      ↔ 夹具 core/privilege/src/test/resources/backend-matrix-source.json
        （`BackendMatrixSourceOfTruthTest` 钉死；再生成 =
         `ABYSS_WRITE_MATRIX_FIXTURE=1 ./gradlew :core:privilege:test --tests '*BackendMatrixSourceOfTruthTest*'`）
      ↔ 文档 docs/implementation/P11/P11_后端能力矩阵正式版.md 的生成区
        （本脚本钉死；`--check` 比对不写入，`--self-test` 门禁自回归）

用法：
  python3 tools/gen_backend_matrix.py             # 重写文档生成区
  python3 tools/gen_backend_matrix.py --check     # 只比对（漂移 exit 1）
  python3 tools/gen_backend_matrix.py --self-test  # 生成器自身回归夹具

生成区纪律：文档中 `<!-- gen:matrix:begin -->` … `<!-- gen:matrix:end -->` 之间
全部由本脚本维护，手工改动会被下次生成覆盖；语义分析、验证状态分层（A/B/U/E）
与排除面表格**不生成**（属设计判断，人工维护并另行评审）。
"""

import json
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
FIXTURE = REPO_ROOT / "core/privilege/src/test/resources/backend-matrix-source.json"
DOC = REPO_ROOT / "docs/implementation/P11/P11_后端能力矩阵正式版.md"
BEGIN_MARK = "<!-- gen:matrix:begin -->"
END_MARK = "<!-- gen:matrix:end -->"

TRACK_LABELS = {
    "TEMPORARY_ROOT_RESEARCH": "临时提权研究（登记）",
    "EXISTING_ROOT": "既有 Root 接入",
    "SHELL_CHANNEL": "Shell 通道",
    "POLICY_DELEGATION": "策略委托",
}
VERIFICATION_LABELS = {
    "THEORETICAL": "📝 登记态（THEORETICAL）",
    "UNKNOWN": "📝 不可核实（UNKNOWN）",
    "VERIFIED": "✅ 已核实（VERIFIED）",
    "MEASURED": "✅ 实测（MEASURED）",
    "DECLARED": "🔶 声明（DECLARED）",
    "INFERRED": "🔶 推断（INFERRED）",
}


def load_fixture() -> dict:
    if not FIXTURE.is_file():
        print(f"gen_backend_matrix: 夹具不存在：{FIXTURE}", file=sys.stderr)
        raise SystemExit(2)
    return json.loads(FIXTURE.read_text(encoding="utf-8"))


def render(fixture: dict) -> str:
    lines: list[str] = []
    lines.append("### 0.5 注册表与操作目录（生成区 · 与运行时同源）")
    lines.append("")
    lines.append(
        "> 本节由 `tools/gen_backend_matrix.py` 从 `backend-matrix-source.json` 夹具生成（运行时事实源快照），"
        "`BackendMatrixSourceOfTruthTest` 钉死夹具 ↔ 运行时一致；手工编辑会被覆盖。"
        "语义分析与验证状态分层见下方各节（人工维护）。"
        "再生成：`ABYSS_WRITE_MATRIX_FIXTURE=1 ./gradlew :core:privilege:test --tests '*BackendMatrixSourceOfTruthTest*'` 后运行本脚本。"
    )
    lines.append("")
    lines.append("#### 已注册后端（生产注册序）")
    lines.append("")
    lines.append("| # | backendId | 轨道 | 显示名 | 验证状态 |")
    lines.append("|---|---|---|---|---|")
    for i, b in enumerate(fixture["backends"], 1):
        track = TRACK_LABELS.get(b["track"], b["track"])
        ver = VERIFICATION_LABELS.get(b["verificationStatus"], b["verificationStatus"])
        lines.append(f"| {i} | `{b['id']}` | {track} | {b['displayName']} | {ver} |")
    lines.append("")
    lines.append("#### 操作目录（`OperationCatalog.createDefault()` 全集）")
    lines.append("")
    # 注意：本表 operationId 不加反引号——StaticMatrixConsistencyTest 按「首个含 `operationId`（反引号）的行」
    # 定位 §3 手工矩阵的操作行（含六轴标记）；生成表排在 §3 之前，若也用反引号会抢匹配导致双源测试红。
    lines.append("| operationId | 类别 | 通道 | minElevation | 档案门 | 幂等性 | 确认门 | 参数 | 命令模板数 | 断言协议 |")
    lines.append("|---|---|---|---|---|---|---|---|---|---|")
    for op in fixture["operations"]:
        params = "、".join(op["params"]) if op["params"] else "—"
        lines.append(
            f"| {op['operationId']} | {op['category']} | {op['channelType']} | {op['minElevation']} "
            f"| {op['archiveGate']} | {op['idempotency']} | {'必选' if op['userConfirmationRequired'] else '—'} "
            f"| {params} | {len(op['commands'])} | {op['assertionProtocol']} |"
        )
    lines.append("")
    lines.append(
        "固定命令模板与断言要求逐字段见夹具（`commands[].template / purpose`、`assertionRequiredElevation`）——"
        "目录零运行时拼串（operation_catalog_gate 守卫），扩表须逐条评审后经再生成流程同步本表。"
    )
    lines.append("")
    return "\n".join(lines)


def replace_doc(doc_text: str, generated: str) -> str:
    if BEGIN_MARK not in doc_text or END_MARK not in doc_text:
        print("gen_backend_matrix: 文档生成区标记缺失（begin/end）", file=sys.stderr)
        raise SystemExit(2)
    head, rest = doc_text.split(BEGIN_MARK, 1)
    _, tail = rest.split(END_MARK, 1)
    return head + BEGIN_MARK + "\n" + generated + END_MARK + tail


def main(argv: list[str]) -> int:
    if "--self-test" in argv:
        return self_test()
    fixture = load_fixture()
    generated = render(fixture)
    if "--check" in argv:
        current = DOC.read_text(encoding="utf-8")
        expected = replace_doc(current, generated)
        if current != expected:
            print("gen_backend_matrix: 文档生成区与夹具不一致（重生成：python3 tools/gen_backend_matrix.py）", file=sys.stderr)
            return 1
        print("gen_backend_matrix: 文档生成区与夹具一致 ✓")
        return 0
    current = DOC.read_text(encoding="utf-8")
    DOC.write_text(replace_doc(current, generated), encoding="utf-8")
    print("gen_backend_matrix: 生成区已重写（docs/implementation/P11/P11_后端能力矩阵正式版.md）")
    return 0


def self_test() -> int:
    """生成器自身回归（纯函数面：渲染 / 标记替换 / 漂移检出）。"""
    failed = 0

    def check(name: str, cond: bool) -> None:
        nonlocal failed
        print(("[self-test] ✓ " if cond else "[self-test] ✗ ") + name)
        if not cond:
            failed += 1

    fx = {
        "fixtureVersion": 1,
        "backends": [
            {"id": "root-su", "version": "1.0.0", "track": "EXISTING_ROOT", "displayName": "既有 Root 接入（ROOT_SU）", "verificationStatus": "MEASURED"},
            {"id": "research-ghostlock", "version": "0.1.0", "track": "TEMPORARY_ROOT_RESEARCH", "displayName": "GhostLock 路线（研究登记）", "verificationStatus": "THEORETICAL"},
        ],
        "operations": [
            {
                "operationId": "identity-probe", "displayName": "Root 身份验证（只读）", "category": "IDENTITY_DIAGNOSIS",
                "channelType": "ROOT_SU", "minElevation": "NORMAL_APP", "archiveGate": "REQUIRED", "idempotency": "READ_ONLY",
                "userConfirmationRequired": True, "params": [], "commands": [{"template": "id", "purpose": "身份读回"}],
                "assertionProtocol": "SU_THREE_SEGMENT", "assertionRequiredElevation": "ROOT_UID",
            },
        ],
    }
    out = render(fx)
    check("后端表含注册序两行", "`root-su`" in out and "research-ghostlock" in out and out.index("root-su") < out.index("research-ghostlock"))
    check("轨道与验证状态译成人话", "既有 Root 接入" in out and "登记态（THEORETICAL）" in out and "实测（MEASURED）" in out)
    check("操作表六轴字段齐", "REQUIRED" in out and "READ_ONLY" in out and "SU_THREE_SEGMENT" in out and "必选" in out)
    doc = f"# t\n\n{BEGIN_MARK}\nold\n{END_MARK}\ntail"
    replaced = replace_doc(doc, out)
    check("生成区替换保留区外内容", replaced.startswith("# t\n\n" + BEGIN_MARK) and replaced.endswith(END_MARK + "\ntail"))
    check("旧内容被清除", "old" not in replaced.split(END_MARK)[0])
    try:
        replace_doc("no marks", out)
        check("缺标记 fail-closed", False)
    except SystemExit:
        check("缺标记 fail-closed", True)
    print("[self-test] ✗ 例 0 个 —— gen_backend_matrix 门禁回归失败" if failed else "[self-test] ✓ gen_backend_matrix 全部夹具符合预期", file=sys.stderr if failed else sys.stdout)
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
