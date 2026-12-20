#!/usr/bin/env python3
"""statusbar_scope_gate.py —— 状态栏能力边界门禁（N-SBAR-001 / ADR-021）。

ADR-021 把「把覆盖层宣称为修改了系统状态栏」列为最大风险：那属于虚假宣传，
并直接撞上 SHL-009 生效态断言与诚实标注纪律。本门禁守住三条边界：

  S1 诚实文案：core/statusbar 与 feature/statusbar 的 src/main .kt 的代码与字符串行
     里不得出现「修改 / 接管 / 定制系统状态栏」类**肯定**表述；带否定语义的行放行
     （「非系统状态栏修改」「不修改系统状态栏」），整行注释不扫（那是讨论区）。
  S2 厂商素材零打包：feature/statusbar/src/main/res 的文件名与文本不得出现
     OEM / 厂商特征串（vivo / oppo / originos / coloros / huawei / xiaomi /
     miui / harmonyos / emui / ios / iphone / apple / samsung / oneui）——
     仿制只取视觉语言，不打包厂商素材。
  S3 红线组件：feature/statusbar/src/main/AndroidManifest.xml 不得出现
     BOOT_COMPLETED（N-CMP-002：不注册开机自启）与 BIND_ACCESSIBILITY_SERVICE
     （N-ACC-001：零无障碍依赖）。

fail-closed：扫描面缺失（模块目录不存在 / 文件读不到）按违规处理，绝不空跑通过。

用法：
  python3 tools/statusbar_scope_gate.py             # 正式校验
  python3 tools/statusbar_scope_gate.py --self-test  # 自测（坏夹具必须被拒）
退出码：0 = 通过；1 = 存在违规；2 = 用法错误。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCAN_KT = (
    ROOT / "core" / "statusbar" / "src" / "main",
    ROOT / "feature" / "statusbar" / "src" / "main",
)
FEATURE_MAIN = ROOT / "feature" / "statusbar" / "src" / "main"

# 肯定式宣称（任意命中即候选违规，再由否定词放行）
CLAIM_RE = re.compile(
    r"(?:修改|改动|接管|替换|定制|重写)了?\s*[「\"']?(?:系统级?)?状态栏"
    r"|(?:系统级?)?状态栏(?:修改|定制|接管)"
)
# 否定语义：同行出现即放行（诚实声明本身就写成「非系统状态栏修改」）
NEGATIONS = (
    "非系统状态栏", "不是系统状态栏", "不属于系统状态栏", "不做系统状态栏",
    "不修改", "不改动", "不改", "不做", "不接管", "不替换", "没有", "绝不", "禁止", "不得",
    "不可达", "无法", "≠", "不是", "而非", "排除",
)
VENDOR_RE = re.compile(
    r"vivo|oppo|originos|coloros|huawei|xiaomi|miui|harmonyos|emui"
    r"|(?<![a-z])ios(?![a-z])|iphone|apple|samsung|one\s?ui",
    re.IGNORECASE,
)


def is_comment_line(line: str) -> bool:
    """整行注释（KDoc / 行注释）：讨论「禁止冒称」的说明文字不是用户可见文案。"""
    stripped = line.strip()
    return stripped.startswith(("//", "*", "/*"))


def copy_violations(text: str, where: str) -> list[str]:
    """S1：逐行判定「把覆盖层说成系统状态栏修改」（只看代码与字符串行）。"""
    out: list[str] = []
    for lineno, line in enumerate(text.splitlines(), 1):
        if is_comment_line(line):
            continue
        if not CLAIM_RE.search(line):
            continue
        if any(negation in line for negation in NEGATIONS):
            continue
        out.append(f"S1 {where}:{lineno} 把覆盖层说成系统状态栏修改：{line.strip()[:64]}")
    return out


def vendor_name_violations(name: str, where: str) -> list[str]:
    """S2a：资源文件名不得含厂商特征串。"""
    hit = VENDOR_RE.search(name)
    return [f"S2 {where}: 文件名含厂商特征串「{hit.group(0)}」（仿制只取视觉语言，不打包厂商素材）"] if hit else []


def vendor_text_violations(text: str, where: str) -> list[str]:
    """S2b：资源文本内容不得含厂商特征串。"""
    hit = VENDOR_RE.search(text)
    return [f"S2 {where}: 文本含厂商特征串「{hit.group(0)}」"] if hit else []


def manifest_violations(xml: str, where: str) -> list[str]:
    """S3：开机自启与无障碍服务是本功能的红线组件。"""
    out: list[str] = []
    if "BOOT_COMPLETED" in xml:
        out.append(f"S3 {where}: 出现 BOOT_COMPLETED（N-CMP-002：不注册开机自启）")
    if "BIND_ACCESSIBILITY_SERVICE" in xml:
        out.append(f"S3 {where}: 出现 BIND_ACCESSIBILITY_SERVICE（N-ACC-001：零无障碍依赖）")
    return out


def _read(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError):
        # 二进制 / 读不到：按「不可判定」处理（fail-closed），由调用方记违规
        return ""


def check() -> list[str]:
    violations: list[str] = []
    for base in SCAN_KT:
        if not base.is_dir():
            violations.append(f"扫描面缺失：{base.relative_to(ROOT)}（模块被删或改名须同步改本门禁）")
            continue
        for kt in sorted(base.rglob("*.kt")):
            violations += copy_violations(_read(kt), str(kt.relative_to(ROOT)))
    res = FEATURE_MAIN / "res"
    if not res.is_dir():
        violations.append(f"扫描面缺失：{res.relative_to(ROOT)}")
    else:
        for path in sorted(p for p in res.rglob("*") if p.is_file()):
            rel = str(path.relative_to(ROOT))
            violations += vendor_name_violations(path.name, rel)
            if path.suffix.lower() in (".xml", ".txt", ".json"):
                text = _read(path)
                if not text:
                    violations.append(f"S2 {rel}: 资源文本读不到（不可判定，fail-closed）")
                violations += vendor_text_violations(text, rel)
    manifest = FEATURE_MAIN / "AndroidManifest.xml"
    xml = _read(manifest) if manifest.is_file() else ""
    if not xml:
        violations.append(f"扫描面缺失：{manifest.relative_to(ROOT)}（或为空）")
    else:
        violations += manifest_violations(xml, str(manifest.relative_to(ROOT)))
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

    # S1：肯定宣称必须被拒，否定声明必须放行
    check_case("S1「修改系统状态栏」被拒", len(copy_violations("val a = \"本功能修改系统状态栏图标\"", "x.kt")) == 1)
    check_case("S1「接管系统状态栏」被拒", len(copy_violations("label = \"接管系统状态栏\"", "x.kt")) == 1)
    check_case("S1「定制了系统级状态栏」被拒", len(copy_violations("s = \"定制了系统级状态栏的电池样式\"", "x.kt")) == 1)
    check_case("S1「非系统状态栏修改」放行", copy_violations("// 仅本应用覆盖层，非系统状态栏修改", "x.kt") == [])
    check_case("S1「不修改系统状态栏」放行", copy_violations(" * 不修改系统状态栏、不 Root、不 Xposed", "x.kt") == [])
    check_case("S1 无宣称放行", copy_violations("val title = \"状态栏调整\"", "x.kt") == [])
    check_case("S1 注释里的「禁止冒称」讨论不算文案", copy_violations(" * 防止主题包冒称「修改了系统状态栏」", "x.kt") == [])

    # S2：厂商特征串必须被拒
    check_case("S2 vivo 文件名被拒", len(vendor_name_violations("ic_vivo_battery.png", "r")) == 1)
    check_case("S2 iOS 文件名被拒", len(vendor_name_violations("preset_ios.xml", "r")) == 1)
    check_case("S2 自家文件名放行", vendor_name_violations("ic_stat_abyss.xml", "r") == [])
    check_case("S2 厂商文案被拒", len(vendor_text_violations("<string>仿 OPPO 皮肤</string>", "r")) == 1)
    check_case("S2 自家文案放行", vendor_text_violations("<string>状态栏</string>", "r") == [])
    check_case("S2 版本号不被误伤", vendor_name_violations("widget_v2.xml", "r") == [])

    # S3：红线组件必须被拒
    check_case("S3 BOOT_COMPLETED 被拒", len(manifest_violations("<action android:name=\"android.intent.action.BOOT_COMPLETED\" />", "m")) == 1)
    check_case("S3 无障碍服务被拒", len(manifest_violations("android:permission=\"android.permission.BIND_ACCESSIBILITY_SERVICE\"", "m")) == 1)
    check_case("S3 干净清单放行", manifest_violations("<service android:name=\".S\" android:exported=\"false\" />", "m") == [])

    if failed:
        print(f"[self-test] ✗ {failed} 例不符 —— statusbar_scope_gate 门禁回归失败", file=sys.stderr)
        return 1
    print("[self-test] ✓ statusbar_scope_gate 全部夹具符合预期")
    return 0


def main(argv: list[str]) -> int:
    if argv == ["--self-test"]:
        return self_test()
    if argv:
        print("用法: python3 tools/statusbar_scope_gate.py [--self-test]", file=sys.stderr)
        return 2
    violations = check()
    if violations:
        print(f"statusbar_scope_gate：{len(violations)} 处违反状态栏能力边界（N-SBAR-001 / ADR-021）", file=sys.stderr)
        for violation in violations:
            print(f"  · {violation}", file=sys.stderr)
        return 1
    print("statusbar_scope_gate：通过（诚实文案 / 零厂商素材 / 零开机自启与无障碍）")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
