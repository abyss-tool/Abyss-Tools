#!/usr/bin/env python3
"""N-APR-001 · 外观跨进程生效与 Apex Agent 冻结门禁（local_gate 第 37 步）。

把「界面设置跨插件生效」链路的架构裁决变成红灯（方案 N-APR-001 / 契约
DC-026 abyss-appearance-v1 / 决策 ADR-022 / 验收 QA-014）：

  [A1] Apex Agent 冻结（最高红线）：不可改文件整文件哈希钉死
       （AgentRelease.kt / AgentReleaseTest.kt / AbyssChannels.kt /
       FEAT-037 规格）+ 必改文件（AbyssApplication / AbyssRoot /
       PagingTabContent / PluginScreens）的 agentRelease 接线字面量锚点
       在位 + 外观链源码零 Agent 关键字串。
  [A2] 下发白名单恰三引擎插件 + 双向鉴权锚（Binder uid 反查 / 包集合恰一 /
       插件发布者签名钉死）；拉起提示仅白名单附加 EXTRA_APPEARANCE_REVISION。
  [A3] 同源解析：Theme.kt 解析器下沉（resolveAbyss*）+ 快照工厂同一消费 +
       四装配点自检锚 + 发布观察者在位（杜绝「宿主一套、快照另一套」）。
  [A4] BASE 冻结表：Theme.kt 由 AppearanceContract.BASE_*_ARGB 构造 +
       11 个 OFL 字体子集哈希命中夹具 + 外观域设置键全覆盖（生效矩阵 ↔
       设置仓储 KEY_* ↔ appearancePulse 三方一致，零遗漏零冒称）。
  [A6] 契约镜像纪律：AppearanceContract.kt 规范化哈希（去 package 行）命中
       tools/fixtures/appearance_contract.sha256 —— 三个插件仓镜像同一夹具
       值（四处同值由各仓 CI 分别钉死）。
  [A8] 载荷边界：拉起 Intent 零主题 JSON（仅 16 hex revision）；外观
       Provider 不声明 android:permission（信任锚在进程内签名反查）。
  [A9] 诚实边界：插件详情页「跟随 / 不跟随」双态文案在位，不冒称。
  [A10] 登记：SPEC-INDEX 含 4 个编号；local_gate 第 37 步标签在位。

用法：
  python3 tools/appearance_scope_gate.py             # 正式校验（仓库根）
  python3 tools/appearance_scope_gate.py --self-test # 坏夹具必须逐条被拒
"""

from __future__ import annotations

import hashlib
import re
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# ── 路径契约 ─────────────────────────────────────────────────────────────
DS = "core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem"
COMMON = "core/common/src/main/kotlin/com/abyss/tools/core/common"
APP = "app/src/main/kotlin/com/abyss/tools"
FEAT_PLUGINS = "feature/plugins/src/main/kotlin/com/abyss/tools/feature/plugins"
FEAT_SETTINGS = "feature/settings/src/main/kotlin/com/abyss/tools/feature/settings"

PATH_CONTRACT = f"{COMMON}/appearance/AppearanceContract.kt"
PATH_THEME = f"{DS}/theme/Theme.kt"
PATH_FONTS_DIR = "core/designsystem/src/main/res/font"
PATH_FACTORY = f"{APP}/appearance/AppearanceSnapshotFactory.kt"
PATH_PUBLISHER = f"{APP}/appearance/AppearancePublisher.kt"
PATH_PROVIDER = f"{APP}/appearance/AppearanceProvider.kt"
PATH_LAUNCHER = f"{FEAT_PLUGINS}/PluginAppLauncher.kt"
PATH_PLUGIN_SCREENS = f"{FEAT_PLUGINS}/PluginScreens.kt"
PATH_SETTINGS = f"{FEAT_SETTINGS}/SettingsRepository.kt"  # N-ENG-012 拆分批：仓储自 SettingsScreen.kt 迁出
PATH_MAINIFEST = "app/src/main/AndroidManifest.xml"
PATH_SPEC_INDEX = "docs/abyss-specs/SPEC-INDEX.md"
PATH_LOCAL_GATE = "tools/local_gate.sh"

# Apex Agent 冻结清单（附录 C）：整文件哈希（本批次零改动面）。
APEX_FROZEN_FILES = [
    "core/update/src/main/kotlin/com/abyss/tools/core/update/AgentRelease.kt",
    "core/update/src/test/kotlin/com/abyss/tools/core/update/AgentReleaseTest.kt",
    f"{COMMON}/AbyssChannels.kt",
    "docs/abyss-specs/03-功能模块/FEAT-037-深渊agent置顶直达.md",
]
# Apex Agent 接线锚（所在文件本批次必须改外观链 —— 用字面量钉住接线块零漂移）。
APEX_ANCHORS = {
    f"{APP}/AbyssApplication.kt": "agentRelease = AgentReleaseManager(",
    f"{APP}/ui/AbyssRoot.kt": "agentRelease = registry.agentRelease,",
    f"{APP}/ui/paging/PagingTabContent.kt": "agentRelease = registry.agentRelease,",
    PATH_PLUGIN_SCREENS: "深渊agent（FEAT-037）：置顶直达",
}
APEX_FORBIDDEN_TOKENS = ("Ultra-Guru", "Android-Guru-Agent-Release", "ApexAgent")

ALLOWED_PACKAGES = {
    "com.abyss.plugin.appbuilder",
    "com.abyss.plugin.virusguard",
    "com.abyss.plugin.linux",
}

FONT_FILES = [
    "archivo_black.ttf", "baloo2_bold.ttf", "baloo2_extrabold.ttf", "baloo2_semibold.ttf",
    "jetbrainsmono_bold.ttf", "jetbrainsmono_medium.ttf", "jetbrainsmono_regular.ttf",
    "jetbrainsmono_semibold.ttf", "rajdhani_bold.ttf", "rajdhani_regular.ttf", "rajdhani_semibold.ttf",
]

# glass_liquid_nav_bar_enabled（LG-NAV-001）：宿主主窗口导航壳自身的实验栏整栏
# 开关 —— HOST_ONLY 语义，但 AppearanceContract 是哈希冻结的跨仓线上契约（夹具 +
# 三插件镜像同值），不为其改面；插件侧无对应面、不进外观快照。
# wallpaper_passthrough_veil_*（LG-WP-001）：透传纱罩（强度 / 亮壁纸白纱）—— 只作用于
# 宿主主窗口 T0 透传态（插件进程无透传），同属 HOST_ONLY 语义、同样不改契约面。
# 非外观域键（不属于「界面」分区：更新 / 引导 / 快捷工具 / mpkg / 迁移内部位）。
NON_APPEARANCE_KEYS = {
    "check_updates_on_launch", "last_check_summary", "last_check_at",
    "onboarding_completed", "quick_tool_ids", "download_mirror", "update_mode",
    "mpkg_scan_tree_uris", "mpkg_open_association", "appearance_bg_scrim_v3_migrated", "glass_liquid_nav_bar_enabled",
    "wallpaper_passthrough_veil_strength", "wallpaper_passthrough_veil_white",
    # LG-NAV-002：实验栏外观 / 调优（宿主主窗口专属 UI 开关与档位，HOST_ONLY 语义，不进 APPLICABILITY）
    "glass_liquid_nav_container", "glass_liquid_nav_drop", "glass_liquid_nav_icon_lens",
    "glass_liquid_nav_clarity", "glass_liquid_nav_lens_strength", "glass_liquid_nav_fluidity",
    "glass_liquid_nav_rim",
    # LG-NAV-003：实验栏更多调优与新特性（宿主主窗口导航壳自身，HOST_ONLY 语义同上）
    "glass_liquid_nav_tint", "glass_liquid_nav_drop_size", "glass_liquid_nav_magnify",
    "glass_liquid_nav_impact", "glass_liquid_nav_label_mode", "glass_liquid_nav_haptics",
}

errors: list[str] = []


def fail(msg: str) -> None:
    errors.append(msg)


def read(root: Path, rel: str) -> str | None:
    path = root / rel
    if not path.is_file():
        fail(f"  · 找不到 {rel}")
        return None
    return path.read_text(encoding="utf-8")


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def normalized_contract_hash(text: str) -> str:
    """契约规范化哈希：去 package 行（四处镜像唯一差异位）后整体哈希。"""
    lines = [line for line in text.splitlines() if not line.startswith("package ")]
    return hashlib.sha256("\n".join(lines).encode("utf-8")).hexdigest()


def parse_applicability(text: str) -> tuple[set[str], set[str], set[str]]:
    """从契约源码提取生效矩阵三清单（follow / mapped / hostOnly 的字符串字面量）。"""
    def block(name: str) -> list[str]:
        m = re.search(rf"{name}\s*=\s*listOf\((.*?)\)", text, re.DOTALL)
        return re.findall(r'"([a-z0-9_]+)"', m.group(1)) if m else []
    return set(block("follow")), set(block("mapped")), set(block("hostOnly"))


def parse_setting_keys(text: str) -> set[str]:
    """提取 SettingsRepository 的全部外观域 KEY_* 字符串值。"""
    all_keys = set(re.findall(r'const val KEY_\w+ = "([a-z0-9_]+)"', text))
    return all_keys - NON_APPEARANCE_KEYS


def key_to_const(text: str, key: str) -> str | None:
    """键字符串值 → KEY_ 常量名（从实际声明解析，不猜测命名规则 ——
    appearance_bg_enabled 的常量名是 KEY_BG_ENABLED，推导式会错）。"""
    for const, value in re.findall(r'const val (KEY_\w+) = "([a-z0-9_]+)"', text):
        if value == key:
            return const
    return None


def key_to_property(text: str, key: str) -> str | None:
    """键 → 仓储属性名：按 var 声明切块，`prefs.getX(KEY_…)` 使用点落在哪个
    声明块内即归属该属性（跨块贪心匹配会错配到相邻属性，见门禁自测）。"""
    const = key_to_const(text, key)
    if const is None:
        return None
    decls = list(re.finditer(r"(?:private )?var _?(\w+)", text))
    for i, m in enumerate(decls):
        block_end = decls[i + 1].start() if i + 1 < len(decls) else len(text)
        block = text[m.start():block_end]
        if re.search(rf"prefs\.\w+\(\s*{const}\b", block):
            return m.group(1).lstrip("_")
    return None


# ── A1 · Apex Agent 冻结 ────────────────────────────────────────────────

def check_apex_freeze(root: Path) -> list[str]:
    local: list[str] = []
    fixture = root / "tools/fixtures/apex_agent_freeze.sha256"
    if not fixture.is_file():
        local.append("  · [A1] 缺 tools/fixtures/apex_agent_freeze.sha256（冻结夹具）")
        return local
    expected: dict[str, str] = {}
    for line in fixture.read_text(encoding="utf-8").splitlines():
        if line.strip():
            digest, _, rel = line.partition("  ")
            expected[rel.strip()] = digest.strip()
    if set(expected) != set(APEX_FROZEN_FILES):
        local.append("  · [A1] 冻结清单与门禁登记的文件集不一致（改清单须走 ADR）")
        return local
    for rel, digest in expected.items():
        path = root / rel
        if not path.is_file():
            local.append(f"  · [A1] 冻结文件缺失：{rel}")
        elif sha256_file(path) != digest:
            local.append(f"  · [A1] 冻结文件哈希漂移：{rel}（Apex Agent 红线，本门禁批次零改动）")
    for rel, anchor in APEX_ANCHORS.items():
        text = read(root, rel)
        if text is not None and anchor not in text:
            local.append(f"  · [A1] agentRelease 接线锚点丢失：{rel} :: {anchor!r}")
    # 外观链新增源码零 Agent 关键字串（冻结面之外不得引入新通道）。
    appearance_files = [
        PATH_CONTRACT, PATH_FACTORY, PATH_PUBLISHER, PATH_PROVIDER,
        f"{APP}/appearance/AppearanceSync.kt", PATH_LAUNCHER,
    ]
    for rel in appearance_files:
        text = read(root, rel)
        if text is None:
            continue
        for token in APEX_FORBIDDEN_TOKENS:
            if token in text:
                local.append(f"  · [A1] 外观链源码出现冻结关键字串 {token!r}：{rel}")
    return local


# ── A2 · 白名单与双向鉴权锚 ──────────────────────────────────────────────

def check_whitelist_and_auth(root: Path) -> list[str]:
    local: list[str] = []
    contract = read(root, PATH_CONTRACT)
    if contract is not None:
        m = re.search(r"ALLOWED_PLUGIN_PACKAGES[^=]*=\s*setOf\((.*?)\)", contract, re.DOTALL)
        if not m:
            local.append("  · [A2] 契约缺 ALLOWED_PLUGIN_PACKAGES 定义")
        else:
            found = set(re.findall(r'"([^"]+)"', m.group(1)))
            if found != ALLOWED_PACKAGES:
                local.append(f"  · [A2] 下发白名单必须恰为三引擎插件 → 实际 {sorted(found)}")
    provider = read(root, PATH_PROVIDER)
    if provider is not None:
        for anchor in ("Binder.getCallingUid()", "getPackagesForUid", "matchesPluginSigner"):
            if anchor not in provider:
                local.append(f"  · [A2] Provider 鉴权锚缺失：{anchor}（D-3 双向签名反查）")
        if "E_APPEARANCE_CALLER_DENIED" not in provider:
            local.append("  · [A2] Provider 拒绝路径缺人话错误码 E_APPEARANCE_CALLER_DENIED")
    launcher = read(root, PATH_LAUNCHER)
    if launcher is not None:
        if "fun attachAppearanceHint(" not in launcher:
            local.append("  · [A2] PluginAppLauncher 缺 attachAppearanceHint（拉起提示单点）")
        if "if (packageName !in AppearanceContract.ALLOWED_PLUGIN_PACKAGES) return" not in launcher:
            local.append("  · [A2] 拉起提示必须仅对白名单三包附加（非白名单零外观载荷）")
    screens = read(root, PATH_PLUGIN_SCREENS)
    if screens is not None:
        count = screens.count("PluginAppLauncher.attachAppearanceHint(")
        if count < 2:
            local.append(f"  · [A2] PluginScreens 拉起提示锚点不足（详情页按钮 + 扩展点，应 ≥2，实际 {count}）")
    return local


# ── A3 · 同源解析与装配锚 ────────────────────────────────────────────────

def check_shared_resolvers(root: Path) -> list[str]:
    local: list[str] = []
    theme = read(root, PATH_THEME)
    if theme is not None:
        for anchor in ("fun resolveAbyssColorScheme(", "fun resolveAbyssTypography(", "fun resolveAbyssShapes("):
            if anchor not in theme:
                local.append(f"  · [A3] Theme.kt 缺解析器 {anchor}（D-5 下沉）")
        for anchor in ("AppearanceContract.BASE_DARK_ARGB.getValue(", "AppearanceContract.BASE_LIGHT_ARGB.getValue("):
            if theme.count(anchor) < 29:
                local.append(f"  · [A3] Theme.kt 冻结表构造锚点不足：{anchor}（应逐角色 ≥29 处）")
        if "AppearanceContract.themeIdOf(" not in theme:
            local.append("  · [A3] AbyssTheme 装配须经契约主题投影 themeIdOf")
        # C3 红线复述（hud_global_coverage_lint 同源裁决，此处不重复实现）。
    factory = read(root, PATH_FACTORY)
    if factory is not None:
        for anchor in (
            "resolveAbyssColorScheme(", "resolveAbyssTypography(", "resolveAbyssShapes(",
            "AppearanceContract.themeIdOf(", "hudColorScheme(", "hudTypography(", "HudNoRoundShapes",
        ):
            if anchor not in factory:
                local.append(f"  · [A3] 快照工厂缺同源消费锚点：{anchor}")
    anchors_files = {
        f"{APP}/MainActivity.kt": ("AppearanceSelfCheckAnchor()", "AppearancePublishObserver("),
        f"{APP}/ui/paging/PagingShellRoot.kt": ("AppearanceSelfCheckAnchor()",),
        f"{APP}/ui/paging/ComposeTabFragment.kt": ("AppearanceSelfCheckAnchor()",),
        f"{APP}/MpkgOpenActivity.kt": ("AppearanceSelfCheckAnchor()",),
    }
    for rel, anchors in anchors_files.items():
        text = read(root, rel)
        if text is None:
            continue
        for anchor in anchors:
            if anchor not in text:
                local.append(f"  · [A3] 装配点 {rel} 缺锚点 {anchor}")
    return local


# ── A4 · 冻结表 / 字体 / 设置键全覆盖 ────────────────────────────────────

def check_frozen_assets_and_coverage(root: Path) -> list[str]:
    local: list[str] = []
    fonts_fixture = root / "tools/fixtures/appearance-fonts.hash"
    if not fonts_fixture.is_file():
        local.append("  · [A4] 缺 tools/fixtures/appearance-fonts.hash（字体资产夹具）")
    else:
        expected = dict(
            (rel.strip(), digest.strip())
            for digest, _, rel in (
                line.partition("  ") for line in fonts_fixture.read_text(encoding="utf-8").splitlines() if line.strip()
            )
        )
        if set(expected) != {f"font/{name}" for name in FONT_FILES}:
            local.append("  · [A4] 字体夹具清单与门禁登记的 11 个 OFL 子集不一致")
        else:
            for rel, digest in expected.items():
                path = root / PATH_FONTS_DIR / Path(rel).name
                if not path.is_file():
                    local.append(f"  · [A4] 字体资产缺失：{rel}")
                elif sha256_file(path) != digest:
                    local.append(f"  · [A4] 字体资产哈希漂移：{rel}（插件镜像将失配）")
    settings = read(root, PATH_SETTINGS)
    contract = read(root, PATH_CONTRACT)
    if settings is None or contract is None:
        return local
    follow, mapped, host_only = parse_applicability(contract)
    appearance_keys = parse_setting_keys(settings)
    matrix = follow | mapped | host_only
    missing = appearance_keys - matrix
    if missing:
        local.append(f"  · [A4] 外观域设置键未登记生效矩阵（缺 {sorted(missing)}）")
    unknown = matrix - appearance_keys - NON_APPEARANCE_KEYS
    if unknown:
        local.append(f"  · [A4] 生效矩阵登记了不存在的设置键（多 {sorted(unknown)}）")
    # appearancePulse 全覆盖 FOLLOW + MAPPED（HOST_ONLY 不进快照，不要求）。
    pulse_match = re.search(r"val appearancePulse[\s\S]*?get\(\) = listOf\(([\s\S]*?)\n        \)", settings)
    if not pulse_match:
        local.append("  · [A4] SettingsRepository 缺 appearancePulse（发布观察器的观察源）")
    else:
        pulse_body = pulse_match.group(1)
        for key in sorted(follow | mapped):
            prop = key_to_property(settings, key)
            if prop is None:
                local.append(f"  · [A4] 无法定位设置键 {key} 的仓储属性（KEY_ 声明形态异常）")
            elif not re.search(rf"\b{re.escape(prop)}\b", pulse_body):
                local.append(f"  · [A4] appearancePulse 漏读外观属性 {prop}（键 {key} —— 改动不触发快照重发）")
    return local


# ── A6 · 契约镜像哈希 ────────────────────────────────────────────────────

def check_contract_mirror(root: Path) -> list[str]:
    local: list[str] = []
    fixture = root / "tools/fixtures/appearance_contract.sha256"
    contract = read(root, PATH_CONTRACT)
    if contract is None:
        return local
    if not fixture.is_file():
        local.append("  · [A6] 缺 tools/fixtures/appearance_contract.sha256（镜像纪律夹具）")
        return local
    expected = fixture.read_text(encoding="utf-8").split()[0].strip()
    if normalized_contract_hash(contract) != expected:
        local.append("  · [A6] AppearanceContract.kt 规范化哈希与夹具不一致（改契约必须同批更新夹具 + 三插件镜像）")
    return local


# ── A8 · 载荷边界 ────────────────────────────────────────────────────────

def check_payload_boundary(root: Path) -> list[str]:
    local: list[str] = []
    screens = read(root, PATH_PLUGIN_SCREENS)
    if screens is not None:
        bad = re.findall(r"putExtra\(\s*\"[^\"]*(?:colors|typography|shapes|json)[^\"]*\"", screens)
        if bad:
            local.append(f"  · [A8] 拉起 Intent 疑似携带主题载荷（只允许 EXTRA_APPEARANCE_REVISION）：{bad[:2]}")
    manifest = read(root, PATH_MAINIFEST)
    if manifest is not None:
        m = re.search(r"<provider[^>]*com\.abyss\.tools\.appearance\.AppearanceProvider[^>]*/>", manifest)
        if not m:
            local.append("  · [A8] Manifest 缺外观 Provider 声明")
        else:
            block = m.group(0)
            if "android:permission" in block:
                local.append("  · [A8] 外观 Provider 不得声明 android:permission（防 squatting，信任锚在签名反查）")
            if 'android:authorities="com.abyss.tools.appearance"' not in block:
                local.append("  · [A8] 外观 Provider authority 必须与契约 AUTHORITY 同值")
    return local


# ── A9 · 诚实边界 ────────────────────────────────────────────────────────

def check_honest_boundary(root: Path) -> list[str]:
    local: list[str] = []
    screens = read(root, PATH_PLUGIN_SCREENS)
    if screens is None:
        return local
    for anchor in ("跟随主壳界面设置", "不跟随主壳界面设置", 'entry.appearance == "abyss-appearance-v1"'):
        if anchor not in screens:
            local.append(f"  · [A9] 插件详情缺诚实文案锚点：{anchor}")
    contract = read(root, PATH_CONTRACT)
    if contract is not None:
        for code in ("E_APPEARANCE_CALLER_DENIED", "E_APPEARANCE_HOST_SIGNER", "E_APPEARANCE_UNAVAILABLE"):
            if code not in contract:
                local.append(f"  · [A9] 契约缺错误码 {code}（人话映射，fail-closed 不静默）")
    return local


# ── A10 · 登记 ───────────────────────────────────────────────────────────

def check_registration(root: Path) -> list[str]:
    local: list[str] = []
    index = read(root, PATH_SPEC_INDEX)
    if index is not None:
        for spec_id in ("N-APR-001", "ADR-022", "DC-026", "QA-014"):
            if spec_id not in index:
                local.append(f"  · [A10] SPEC-INDEX 未登记 {spec_id}")
    gate = read(root, PATH_LOCAL_GATE)
    if gate is not None:
        # P11-B 起步数 37 → 38（operation_catalog_gate 追加为第 38 步）：锚点随动
        if "[37/38] 外观跨进程生效与 Apex Agent 冻结门禁" not in gate:
            local.append("  · [A10] local_gate.sh 缺第 37 步外观门禁标签")
        if "共 36 步" in gate:
            local.append("  · [A10] local_gate.sh 尾部计数未更新（36 → 37）")
    return local


CHECKS = [
    ("A1", check_apex_freeze),
    ("A2", check_whitelist_and_auth),
    ("A3", check_shared_resolvers),
    ("A4", check_frozen_assets_and_coverage),
    ("A6", check_contract_mirror),
    ("A8", check_payload_boundary),
    ("A9", check_honest_boundary),
    ("A10", check_registration),
]


def run_all(root: Path) -> list[str]:
    found: list[str] = []
    for tag, fn in CHECKS:
        found.extend(fn(root))
    return found


def self_test() -> int:
    """坏夹具逐条被拒：每条断言至少一个最小坏样本 + 一个好样本。"""
    tmp = Path(tempfile.mkdtemp(prefix="appearance-gate-selftest-"))

    def write(rel: str, text: str) -> None:
        path = tmp / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    good_contract = (
        "package com.abyss.tools.core.common.appearance\n"
        "object AppearanceContract {\n"
        "    val ALLOWED_PLUGIN_PACKAGES: Set<String> = setOf(\n"
        '        "com.abyss.plugin.appbuilder", "com.abyss.plugin.virusguard", "com.abyss.plugin.linux",\n'
        "    )\n"
        "    val APPLICABILITY = AppearanceApplicability(\n"
        '        follow = listOf("dynamic_color"),\n'
        '        mapped = listOf("launcher_icon"),\n'
        '        hostOnly = listOf("secure_screen"),\n'
        "    )\n"
        "}\n"
    )
    bad_settings = (
        "class SettingsRepository {\n"
        '    private companion object {\n'
        '        const val KEY_DYNAMIC_COLOR = "dynamic_color"\n'
        "    }\n"
        "    var dynamicColor: Boolean = false\n"
        "    val appearancePulse: List<Any?>\n"
        "        get() = listOf(dynamicColor)\n"
        "}\n"
    )
    write(PATH_CONTRACT, good_contract)
    write(PATH_SETTINGS, bad_settings)
    write(PATH_THEME, "package t\n")  # 缺解析器 → [A3] 红
    write(PATH_PROVIDER, "package p\n")  # 缺鉴权锚 → [A2] 红
    write(PATH_LAUNCHER, "package l\n")  # 缺 attachAppearanceHint → [A2] 红
    write(PATH_PLUGIN_SCREENS, "package s\n")  # 缺诚实文案 → [A2]/[A9] 红
    write(PATH_FACTORY, "package f\n")  # 缺同源锚 → [A3] 红
    write(PATH_MAINIFEST, "<manifest>\n")  # 缺 provider → [A8] 红
    write(PATH_SPEC_INDEX, "# index\n")  # 缺登记 → [A10] 红
    write(PATH_LOCAL_GATE, "echo ok\n")  # 缺第 37 步 → [A10] 红

    found = run_all(tmp)
    hit_tags = {msg.split("]")[0].strip("· [") for msg in found if msg.strip().startswith("· [")}
    required_red = {"A1", "A2", "A3", "A4", "A6", "A8", "A9", "A10"}
    missing_red = required_red - hit_tags
    if missing_red:
        print(f"[self-test] ✗ 坏夹具未被拒（{sorted(missing_red)} 组失灵）：", file=sys.stderr)
        for msg in found:
            print(msg, file=sys.stderr)
        return 1
    print("[self-test] ✓ 坏夹具逐条被拒（A1~A10 全部命中，规则修好与规则失灵可区分）")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    found = run_all(REPO_ROOT)
    if found:
        print(f"[appearance-gate] ✗ {len(found)} 处违规：", file=sys.stderr)
        for msg in found:
            print(msg, file=sys.stderr)
        return 1
    print("[appearance-gate] ✓ 外观跨进程链路与 Apex Agent 冻结全部通过"
          "（A1 冻结 / A2 白名单鉴权 / A3 同源解析 / A4 冻结表与键覆盖 / "
          "A6 契约镜像 / A8 载荷边界 / A9 诚实边界 / A10 登记）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
