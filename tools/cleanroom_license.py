#!/usr/bin/env python3
"""cleanroom_license · FG-2 净室字节扫描的许可证据模块（由 cleanroom_bytescan.py 拆出，N-ENG-012 文件长度纪律）。

两部分：
  1) 许可家族判定 classify_license(name, url) → (family, spdx)：GPL 家族 / 弱著佐权 / 宽松 / UNCLASSIFIED（fail-closed）；
  2) 许可证据解析：init script 向仓库取得的 POM 索引（PomIndex，SHA-256 与路径校验，被拒不回退缓存）→
     Maven 父 POM（≤3 级）/ KMP 根 POM → 构件内嵌 LICENSE → 证据表 → UNCLASSIFIED。

纯函数 + 只读文件访问；不依赖 Gradle，不写任何文件。
"""
from __future__ import annotations

import hashlib
import json
import re
import zipfile
from pathlib import Path
from typing import TYPE_CHECKING, Dict, Optional, Tuple

if TYPE_CHECKING:  # 仅类型标注；运行时不导入，避免循环
    from cleanroom_bytescan import Artifact

__all__ = ["GPL_PATTERNS", "WEAK_COPYLEFT_PATTERNS", "PERMISSIVE_PATTERNS", "SPDX_CANON", "classify_license",
           "PomIndex", "find_pom", "pom_set_digest", "load_pom_index", "pom_licenses", "pom_parent",
           "embedded_license", "FAMILY_SEVERITY", "pick_license", "resolve_license"]


def sha256_bytes(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


# ── 许可家族判定 ─────────────────────────────────────────────────────────────
GPL_PATTERNS = [
    r"\bGPL-?[23]\.0\b", r"\bLGPL-?[23]\.[0-9]\b", r"\bAGPL-?[13]\.0\b",
    r"\bGNU (Lesser |Affero )?General Public License\b",
    r"licenses/(lgpl|gpl|agpl)", r"opensource\.org/licenses/(GPL|LGPL|AGPL)",
    r"gnu\.org/licenses/(old-)?(lgpl|gpl|agpl)",
]
WEAK_COPYLEFT_PATTERNS = [
    r"\bMPL-?[12](\.0|\.1)?\b", r"Mozilla Public License", r"\bCDDL\b", r"Common Development",
    r"\bEPL-?[12](\.0)?\b", r"Eclipse Public License", r"\bCPL\b", r"Common Public License",
]
PERMISSIVE_PATTERNS = [
    r"\bApache(\s+Software)?\s+Licen[sc]e\b", r"Apache-2\.0", r"http://www\.apache\.org/licenses/LICENSE-2\.0",
    r"\bMIT\b", r"\bBSD(-| )?([23])?-Clause\b", r"\bBSD\b(?!.*GNU)(?![- ]4)",
    r"\bISC\b", r"\b0BSD\b", r"\bCC0\b", r"\bCC-BY-(?!SA|NC|ND)(\d\.\d)?\b", r"Public Domain", r"public domain",
    # 注：CC-BY-SA（共享性）/ CC-BY-NC（非商业）/ CC-BY-ND（禁改）都不是宽松许可——
    # 故意不列入任何家族，落到 UNCLASSIFIED（fail-closed：计入风险字节、CI 红灯、须人工裁决）。
    r"\bOFL-?1\.1\b", r"SIL Open Font License", r"Unicode-DFS", r"\bUnlicense\b",
    r"\bZlib\b", r"\bBSL-?1\.0\b", r"Boost Software License", r"\bPython-2\.0\b",
]
# 显式 SPDX 标识（fallback 表 / POM <name> 直接给 SPDX 时命中）
SPDX_CANON = {
    "Apache-2.0": "PERMISSIVE", "MIT": "PERMISSIVE", "BSD-2-Clause": "PERMISSIVE",
    "BSD-3-Clause": "PERMISSIVE", "ISC": "PERMISSIVE", "0BSD": "PERMISSIVE", "CC0-1.0": "PERMISSIVE",
    "CC-BY-4.0": "PERMISSIVE", "OFL-1.1": "PERMISSIVE", "Unicode-DFS-2016": "PERMISSIVE",
    "Unlicense": "PERMISSIVE", "Zlib": "PERMISSIVE", "BSL-1.0": "PERMISSIVE",
    "MPL-1.0": "WEAK_COPYLEFT", "MPL-1.1": "WEAK_COPYLEFT", "MPL-2.0": "WEAK_COPYLEFT",
    "CDDL-1.0": "WEAK_COPYLEFT", "CDDL-1.1": "WEAK_COPYLEFT", "EPL-1.0": "WEAK_COPYLEFT",
    "EPL-2.0": "WEAK_COPYLEFT", "CPL-1.0": "WEAK_COPYLEFT",
    "GPL-2.0": "GPL_FAMILY", "GPL-2.0-only": "GPL_FAMILY", "GPL-2.0-or-later": "GPL_FAMILY",
    "GPL-3.0": "GPL_FAMILY", "GPL-3.0-only": "GPL_FAMILY", "GPL-3.0-or-later": "GPL_FAMILY",
    "LGPL-2.0": "GPL_FAMILY", "LGPL-2.1": "GPL_FAMILY", "LGPL-3.0": "GPL_FAMILY",
    "AGPL-3.0": "GPL_FAMILY", "AGPL-1.0": "GPL_FAMILY",
}


def classify_license(name: str, url: str = "") -> Tuple[str, str]:
    """返回 (family, matched_label)。family ∈ GPL_FAMILY / WEAK_COPYLEFT / PERMISSIVE / UNCLASSIFIED。"""
    text = f"{name} {url}".strip()
    low = text.lower()
    # 最先判著佐权：文本含 GPL / LGPL / AGPL 字样（含「MIT and GPL」双许可、GPLv2 + exception 词形）
    # 一律按 GPL 家族处理（fail-closed）——不得被后面的 MIT/Apache 宽松匹配抢先放行
    if re.search(r"\b(GPL|LGPL|AGPL)v?[0-9.]*\b|\bGPL\b", text, re.I):
        return "GPL_FAMILY", "GPL"
    if re.search(r"\bBSD[- ]4(-Clause)?\b|\b4-Clause BSD\b|advertising clause", text, re.I):
        return "UNCLASSIFIED", "bsd-4-clause"  # 广告条款须人工裁决
    for pat in GPL_PATTERNS:
        if re.search(pat, text, re.I):
            spdx = "LGPL" if ("lesser" in low or "lgpl" in low) else ("AGPL" if ("affero" in low or "agpl" in low) else "GPL")
            return "GPL_FAMILY", spdx
    for spdx, fam in SPDX_CANON.items():
        if fam == "WEAK_COPYLEFT" and re.search(r"(?<![A-Za-z0-9-])" + re.escape(spdx) + r"(?![A-Za-z0-9.])", text, re.I):
            return "WEAK_COPYLEFT", spdx
    for pat in WEAK_COPYLEFT_PATTERNS:
        if re.search(pat, text, re.I):
            return "WEAK_COPYLEFT", "MPL/CDDL/EPL"
    for spdx, fam in SPDX_CANON.items():
        if fam == "PERMISSIVE" and re.search(r"(?<![A-Za-z0-9-])" + re.escape(spdx) + r"(?![A-Za-z0-9.])", text, re.I):
            return "PERMISSIVE", spdx
    if re.search(r"\bCC-(BY|ZERO)[A-Z-]*-(SA|NC|ND)\b|ShareAlike|NonCommercial|NoDeriv", text, re.I) \
            and not re.search(r"^CC0\b", text.strip(), re.I):
        return "UNCLASSIFIED", "cc-restrictive"
    for pat in PERMISSIVE_PATTERNS:
        if re.search(pat, text, re.I):
            return "PERMISSIVE", "Apache-2.0/MIT/BSD-family"
    return "UNCLASSIFIED", "unclassified"


# ── 许可解析 ────────────────────────────────────────────────────────────────
class PomIndex:
    """许可证据 POM 索引（classpath JSON abyss-runtime-classpath-v2 的 poms: {gav: {sha256, file}}）。

    POM 由 init script 向仓库逐个取得并落在 JSON 同目录的 poms/ 下。读取时逐条校验：
    sha256 必须是 64 位十六进制且与文件内容相符；file 必须是 poms/ 下的相对路径（无 `..`、非符号链接）。
    校验失败的条目进 `rejected`（带原因）——**不回退 Gradle 缓存**（缓存副本不能冒充被拒的证据），
    并使判定 FAIL。索引里没有记录的坐标（v1 导出、父 / 根 POM 抓取失败）才允许回退缓存，来源单独计为
    `*-cache`。SHA-256 钉住的是「JSON 记录 ↔ 证据文件」的自洽；POM 内容本身的真实性由基线漂移与
    GPL 家族判定兜底（同时改文件与 JSON 的 SHA 会表现为漂移 → FAIL）。
    """

    def __init__(self, classpath_json: Path):
        self.index: Dict[str, Path] = {}
        self.digests: Dict[str, str] = {}
        self.rejected: Dict[str, str] = {}
        self.schema = ""
        self.declared = 0
        self.poms_dir_is_symlink = False
        try:
            data = json.loads(classpath_json.read_text(encoding="utf-8"))
        except FileNotFoundError:
            return  # classpath JSON 本身缺席由 run_scan 的前置解析报错；这里保持「空索引」语义
        except (OSError, ValueError) as e:
            raise ValueError(f"POM 索引所在 classpath JSON 不可解析：{classpath_json}（{e}）") from e
        self.schema = data.get("schema", "")
        base = classpath_json.parent.resolve()
        poms_dir = base / "poms"
        raw_index = data.get("poms") or {}
        if not isinstance(raw_index, dict):
            # 容器类型错误：整份索引作废（fail-closed，人话错误——第五轮复审 F5-4/F5-10）
            self.rejected["<poms>"] = "poms index must be a JSON object"
            self.declared = 1
            return
        # poms/ 本身是符号链接 → 整份索引不采信（N1 已在写入侧堵住，这里做纵深防御——F5-5）
        self.poms_dir_is_symlink = poms_dir.is_symlink()
        for gav, rec in raw_index.items():
            self.declared += 1
            if not isinstance(gav, str) or not isinstance(rec, dict) or not rec.get("file"):
                self.rejected[gav] = "record without file"
                continue
            rel = rec["file"]
            if not isinstance(rel, str):
                self.rejected[gav] = "record without file"
                continue
            # 只接受 init script 的命名约定 poms/<sha256>.xml（扁平、无 `.` 段、无子目录——F5-5）
            sha = rec.get("sha256", "")
            if not isinstance(sha, str) or not re.fullmatch(r"[0-9a-f]{64}", sha):
                self.rejected[gav] = "sha256 missing or malformed"
                continue
            if rel != f"poms/{sha}.xml" or rel.startswith("/") or "\\" in rel:
                self.rejected[gav] = "file must be poms/<sha256>.xml (flat, relative)"
                continue
            path = base / rel
            if self.poms_dir_is_symlink or path.is_symlink() or not path.is_file() or poms_dir.resolve() not in path.resolve().parents:
                self.rejected[gav] = "missing file / symlink / outside poms/"
                continue
            if sha256_bytes(path.read_bytes()) != sha:
                self.rejected[gav] = "sha256 mismatch"
                continue
            # 索引键 ↔ POM 自身坐标绑定（groupId/artifactId/version，缺省继承 <parent>——F5-6）
            coords = pom_coordinates(path)
            if coords is None:
                self.rejected[gav] = "pom unparsable"
                continue
            if f"{coords[0]}:{coords[1]}:{coords[2]}" != gav:
                self.rejected[gav] = f"pom coordinates mismatch ({'/'.join(coords)})"
                continue
            self.index[gav] = path
            self.digests[gav] = sha


def pom_coordinates(pom_path: Path) -> Optional[Tuple[str, str, str]]:
    """读 POM 自身坐标 (groupId, artifactId, version)；groupId / version 缺省时按 Maven 语义继承 <parent>。"""
    import xml.etree.ElementTree as ET
    try:
        root = ET.parse(pom_path).getroot()
    except (ET.ParseError, OSError):
        return None

    def local(tag: str) -> str:
        return tag.rsplit("}", 1)[-1]

    def child(elem, name):
        for c in elem:
            if local(c.tag) == name:
                return (c.text or "").strip()
        return None

    parent = next((c for c in root if local(c.tag) == "parent"), None)
    group = child(root, "groupId") or (child(parent, "groupId") if parent is not None else None)
    version = child(root, "version") or (child(parent, "version") if parent is not None else None)
    artifact = child(root, "artifactId")
    if not (group and artifact and version):
        return None
    return group, artifact, version


def find_pom(pom_index: "PomIndex", gradle_cache: Path, group: str, name: str, version: str) -> Tuple[Optional[Path], str]:
    """POM 定位 → (路径, 来源)。来源 index = init script 取得的证据文件；cache = Gradle 缓存（仅索引无记录时）；
    被拒 = None（不回退）。"""
    gav = f"{group}:{name}:{version}"
    if gav in pom_index.index:
        return pom_index.index[gav], "index"
    if gav in pom_index.rejected:
        return None, "rejected"
    d = gradle_cache / group / name / version
    if d.is_dir():
        cands = sorted(d.rglob(f"{name}-{version}.pom"))
        if cands:
            return cands[0], "cache"
    return None, "absent"


def pom_set_digest(digests: Dict[str, str]) -> str:
    """POM 证据集合指纹：对 (gav, sha256) 排序后逐行哈希——入库摘要可据此钉住「看的是哪些 POM」。"""
    if not digests:
        return ""
    lines = "\n".join(f"{g} {digests[g]}" for g in sorted(digests))
    return hashlib.sha256(lines.encode("utf-8")).hexdigest()


def load_pom_index(classpath_json: Path) -> PomIndex:
    return PomIndex(classpath_json)


def pom_licenses(pom: Path) -> list:
    try:
        txt = pom.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return []
    out = []
    for m in re.finditer(r"<license>(.*?)</license>", txt, re.S):
        block = m.group(1)
        n = re.search(r"<name>(.*?)</name>", block, re.S)
        u = re.search(r"<url>(.*?)</url>", block, re.S)
        out.append({"name": (n.group(1).strip() if n else ""), "url": (u.group(1).strip() if u else "")})
    return out


def pom_parent(pom: Path) -> Optional[Tuple[str, str, str]]:
    txt = pom.read_text(encoding="utf-8", errors="replace")
    m = re.search(r"<parent>(.*?)</parent>", txt, re.S)
    if not m:
        return None
    blk = m.group(1)
    def tag(t):
        mm = re.search(rf"<{t}>(.*?)</{t}>", blk, re.S)
        return mm.group(1).strip() if mm else None
    g, n, v = tag("groupId"), tag("artifactId"), tag("version")
    return (g, n, v) if g and n and v else None


def embedded_license(art: Artifact) -> list:
    """构件文件内自带的许可 / NOTICE 文本（META-INF/LICENSE*、顶层 LICENSE*）→ [(entry, sha256, head_text)]。"""
    out = []
    try:
        with art.open() as z:
            for n in z.namelist():
                base = n.rsplit("/", 1)[-1].upper()
                if n.endswith("/") or not base.startswith(("LICENSE", "NOTICE", "LICENCE", "COPYING")):
                    continue
                if not (n.startswith("META-INF/") or "/" not in n):
                    continue
                data = z.read(n)
                out.append((n, sha256_bytes(data), data[:4096].decode("utf-8", "replace")))
    except (zipfile.BadZipFile, OSError):
        pass
    return out


FAMILY_SEVERITY = {"UNCLASSIFIED": 4, "GPL_FAMILY": 3, "WEAK_COPYLEFT": 2, "PERMISSIVE": 1}


def pick_license(lic: list, evidence: str) -> tuple:
    """多许可 POM：逐条分类，取最严格者（GPL / 未分类 > 弱著佐权 > 宽松）——不得只看第一条（复审 P3-14）。"""
    best = None
    for entry in lic:
        fam, spdx = classify_license(entry["name"], entry["url"])
        if best is None or FAMILY_SEVERITY[fam] > FAMILY_SEVERITY[best[2]]:
            best = (entry["name"], entry["url"], fam, spdx)
    return best[0], best[1], best[2], best[3], evidence


def resolve_license(art: Artifact, pom_index: PomIndex, gradle_cache: Path, fallback: dict) -> None:
    """许可证据优先级：自身 POM → 父 POM（Maven 继承，最多 3 级）→ KMP 根模块 POM → 构件内嵌 LICENSE → 证据表 → UNCLASSIFIED。"""
    pom, src = find_pom(pom_index, gradle_cache, art.group, art.name, art.version)
    lic = pom_licenses(pom) if pom else []
    if lic:
        art.license_name, art.license_url, art.license_family, art.license_spdx, art.license_evidence = \
            pick_license(lic, f"POM <licenses> ({pom.name})" + (f"，{len(lic)} 项取最严格" if len(lic) > 1 else ""))
        art.license_source = "pom" if src == "index" else "pom-cache"
        return
    # 父 POM（Maven 许可继承）
    seen = {art.gav}
    cur = pom
    for _ in range(3):
        par = pom_parent(cur) if cur else None
        if not par or ":".join(par) in seen:
            break
        seen.add(":".join(par))
        pp, psrc = find_pom(pom_index, gradle_cache, *par)
        if not pp:
            break
        lic = pom_licenses(pp)
        if lic:
            art.license_name, art.license_url, art.license_family, art.license_spdx, art.license_evidence = \
                pick_license(lic, f"POM <parent> {':'.join(par)} <licenses> ({pp.name})")
            art.license_source = "parent-pom" if psrc == "index" else "parent-pom-cache"
            return
        cur = pp
    for suffix in ("-android", "-jvm", "-java8"):
        if art.name.endswith(suffix):
            rp, rsrc = find_pom(pom_index, gradle_cache, art.group, art.name[: -len(suffix)], art.version)
            lic = pom_licenses(rp) if rp else []
            if lic:
                art.license_name, art.license_url, art.license_family, art.license_spdx, art.license_evidence = \
                    pick_license(lic, f"POM <licenses> of {rp.name}")
                art.license_source = "kmp-root-pom" if rsrc == "index" else "kmp-root-pom-cache"
                return
    # 构件内嵌 LICENSE / NOTICE（比 POM 更贴近二进制本体）
    for entry, digest, head in embedded_license(art):
        fam, spdx = classify_license(head, "")
        if fam != "UNCLASSIFIED":
            art.license_name = spdx
            art.license_url = ""
            art.license_family, art.license_spdx = fam, spdx
            art.license_evidence = f"embedded {entry} (sha256 {digest[:12]})"
            art.license_source = "embedded"
            return
    for rule in fallback.get("rules", []):
        if rule.get("gav") == art.gav or (rule.get("group") == art.group and rule.get("name") in (None, art.name)):
            art.license_name = rule["license"]
            art.license_url = rule.get("url", "")
            art.license_source = "fallback"
            # 证据表只提供「许可名 + 来源」，家族一律由许可文本推导——表里不允许直写 family（防绕过）
            fam, spdx = classify_license(rule["license"], rule.get("url", ""))
            if fam == "UNCLASSIFIED":
                art.license_family = "UNCLASSIFIED"
                art.license_evidence = f"fallback table entry for {art.gav} does not name a recognizable license"
                return
            art.license_family, art.license_spdx = fam, spdx
            art.license_evidence = f"fallback table: {rule.get('evidence', '')}（POM 无许可段：{pom.name if pom else '无 POM'}）"
            return
    art.license_family = "UNCLASSIFIED"
    art.license_source = "none"
    art.license_evidence = f"POM 无许可段（{pom.name if pom else '无 POM'}）且无证据表规则"
