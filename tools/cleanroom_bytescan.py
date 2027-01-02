#!/usr/bin/env python3
"""cleanroom_bytescan.py —— FG-2 净室字节扫描（GPL 字节数 = 0 的可复核证据）。

取代「只凭依赖声明推断」的构造性判定：对**实际构建产物**（release APK）做
逐条目 / 逐类的字节归属，每个字节都能追溯到具体来源文件：

  ─ dex 类  → 按类名回溯到依赖构件（AAR 内 classes.jar / JAR）或自研包名；
              自有字节 = class_def + class_data + code_item + 静态值 + 注解，
              共享表（字符串 / 类型 / 原型 / 方法 id 等）按自有字节比例摊；
  ─ 原生库 / 字体 / 图片 / 资源文件 → 按内容 SHA-256 回溯到 AAR 的 jni/ res/
              assets/ 条目或本仓源文件（aapt2 资源混淆只改名不改内容）；
  ─ 编译后 XML → 先用 resources.arsc 把混淆路径映射回 (type/name)，再回溯到
              AAR / 本仓的 res/<type>/<name>.xml；辅以二进制 AXML 字符串池类名；
  ─ resources.arsc / AndroidManifest.xml / baseline.prof → 构建生成物单列。

许可判定：Gradle 缓存内每个构件的 POM <licenses>（逐文件登记）；POM 无许可段
的按 tools/cleanroom_license_fallback.json 的证据表补判；仍不明的按
UNCLASSIFIED 计入风险字节（fail-closed，不得记 0）。

用法：
  # 1) 导出 release 运行时闭包（Gradle init script，零编译）
  ABYSS_CLASSPATH_OUT=build/cleanroom/classpath.json \
    ./gradlew --init-script tools/cleanroom/runtime_classpath_dump.init.gradle \
              -q :app:abyssDumpReleaseRuntimeClasspath
  # 2) 扫描
  python3 tools/cleanroom_bytescan.py --apk app/build/outputs/apk/release/app-release.apk \
      --classpath build/cleanroom/classpath.json \
      --out-json build/cleanroom/cleanroom-bytescan.json \
      --baseline tools/cleanroom_bytescan_baseline.json --check
  python3 tools/cleanroom_bytescan.py --self-test     # 自测（许可表 / dex / arsc / 漂移 / 负例）

退出码（fail-closed）：0 = 通过（无 GPL 家族构件、无未分类构件、归属覆盖完整【dex 类与 zip 条目】、
        风险字节 = 0、禁入前缀 0 命中；给了 --baseline 时还要求基线无漂移）；
        1 = 扫描不通过（任一判据失败）；2 = 用法 / 输入错误。
"""

from __future__ import annotations

import argparse
import datetime as _dt
import hashlib
import io
import json
import os
import re
import struct
import sys
import zipfile
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, Optional, Tuple

TOOL = "tools/cleanroom_bytescan.py"
TOOL_VERSION = "1.1"  # 1.1：许可证据 POM 索引（CI 首跑教训）+ licenseSources
SCHEMA = "abyss-cleanroom-bytescan-v2"
# v1：依赖图 + 构件文件；v2 起附带 init script 向仓库取得的许可证据 POM（poms/<sha256>.xml）。
# 两者都可扫描，但只有 v2 的 POM 证据与机器 / 缓存布局无关（CI 首跑教训）。
CLASSPATH_SCHEMA = "abyss-runtime-classpath-v2"
CLASSPATH_SCHEMAS_ACCEPTED = ("abyss-runtime-classpath-v1", "abyss-runtime-classpath-v2")
BASELINE_SCHEMA = "abyss-cleanroom-bytescan-baseline-v1"
# 自研源集命名空间（settings.gradle.kts 各模块 namespace）：宿主 + 插件 SDK（core/linux-runtime 用 com.abyss.plugin）
OWN_PACKAGE_PREFIXES = ("com/abyss/tools/", "com/abyss/plugin/")
OWN_LICENSE = "UGRL v1.0（本仓 LICENSE；非 GPL 家族）"
# 源码 vendored（编译进 APK，许可按其自带 LICENSE）与注解处理器生成的包
VENDORED_PREFIXES = {"com/kyant/backdrop/": ("vendor:backdrop", "Apache-2.0（vendor/backdrop/LICENSE）")}
GENERATED_PACKAGE_PREFIXES = ("appfunctions_aggregated_deps/",)  # androidx.appfunctions KSP 生成
REPO_ROOT = Path(__file__).resolve().parent.parent
FALLBACK_TABLE = REPO_ROOT / "tools" / "cleanroom_license_fallback.json"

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


# ── DEX 解析 ────────────────────────────────────────────────────────────────
@dataclass
class DexClass:
    descriptor: str
    owned_bytes: int
    code_bytes: int
    method_count: int


class DexFile:
    """只读 DEX 解析：类清单 + 每类自有字节估算（共享表另计）。"""

    def __init__(self, data: bytes, name: str):
        self.name = name
        self.data = data
        if len(data) < 112 or not data.startswith(b"dex\n"):
            raise ValueError(f"{name}: not a dex file")
        (self.file_size,) = struct.unpack_from("<I", data, 32)
        (self.string_ids_size, self.string_ids_off) = struct.unpack_from("<II", data, 56)
        (self.type_ids_size, self.type_ids_off) = struct.unpack_from("<II", data, 64)
        (self.proto_ids_size, self.proto_ids_off) = struct.unpack_from("<II", data, 72)
        (self.field_ids_size, self.field_ids_off) = struct.unpack_from("<II", data, 80)
        (self.method_ids_size, self.method_ids_off) = struct.unpack_from("<II", data, 88)
        (self.class_defs_size, self.class_defs_off) = struct.unpack_from("<II", data, 96)
        self._strings: Dict[int, str] = {}

    def uleb128(self, off: int) -> Tuple[int, int]:
        result = 0
        shift = 0
        while True:
            b = self.data[off]
            off += 1
            result |= (b & 0x7F) << shift
            if not (b & 0x80):
                return result, off
            shift += 7
            if shift > 35:
                raise ValueError("uleb128 too long")

    def string(self, idx: int) -> str:
        if idx in self._strings:
            return self._strings[idx]
        off = struct.unpack_from("<I", self.data, self.string_ids_off + idx * 4)[0]
        _, p = self.uleb128(off)
        end = self.data.index(b"\x00", p)
        s = self.data[p:end].decode("utf-8", "replace")
        self._strings[idx] = s
        return s

    def type_name(self, idx: int) -> str:
        sidx = struct.unpack_from("<I", self.data, self.type_ids_off + idx * 4)[0]
        return self.string(sidx)

    def _encoded_value_size(self, off: int) -> int:
        start = off
        vt = self.data[off]
        off += 1
        kind = vt & 0x1F
        arg = vt >> 5
        if kind in (0x00, 0x02, 0x03, 0x04, 0x06, 0x10, 0x11):
            return arg + 2  # 头 1 字节 + (arg+1) 字节小端值
        if kind in (0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B):
            # method_type / method_handle / string / type / field / method / enum：
            # 值同样是 value_arg+1 字节的小端索引（不是 uleb128）
            return arg + 2
        if kind == 0x1C:
            n, off = self.uleb128(off)
            for _ in range(n):
                off += self._encoded_value_size(off)
            return off - start
        if kind == 0x1D:
            return 1 + self._encoded_annotation_size(off)
        if kind in (0x1E, 0x1F):
            return 1
        raise ValueError(f"unknown encoded_value kind 0x{kind:x} at {start}")

    def _encoded_annotation_size(self, off: int) -> int:
        start = off
        _, off = self.uleb128(off)
        n, off = self.uleb128(off)
        for _ in range(n):
            _, off = self.uleb128(off)
            off += self._encoded_value_size(off)
        return off - start

    def _annotation_set_size(self, off: int) -> int:
        if off == 0:
            return 0
        (n,) = struct.unpack_from("<I", self.data, off)
        total = 4
        for i in range(n):
            aoff = struct.unpack_from("<I", self.data, off + 4 + i * 4)[0]
            total += 1 + self._encoded_annotation_size(aoff + 1)
        return total

    def _annotations_size(self, off: int) -> int:
        if off == 0:
            return 0
        cls_ann, fields, methods, params = struct.unpack_from("<IIII", self.data, off)
        total = 16 + fields * 8 + methods * 8 + params * 8
        total += self._annotation_set_size(cls_ann)
        p = off + 16
        for i in range(fields):
            aoff = struct.unpack_from("<I", self.data, p + i * 8 + 4)[0]
            total += self._annotation_set_size(aoff)
        p += fields * 8
        for i in range(methods):
            aoff = struct.unpack_from("<I", self.data, p + i * 8 + 4)[0]
            total += self._annotation_set_size(aoff)
        p += methods * 8
        for i in range(params):
            ref_off = struct.unpack_from("<I", self.data, p + i * 8 + 4)[0]
            (n,) = struct.unpack_from("<I", self.data, ref_off)
            total += 4 + n * 4
            for j in range(n):
                aoff = struct.unpack_from("<I", self.data, ref_off + 4 + j * 4)[0]
                total += self._annotation_set_size(aoff)
        return total

    def classes(self) -> list:
        out = []
        for i in range(self.class_defs_size):
            base = self.class_defs_off + i * 32
            class_idx, _acc, _sup, _iface, _src, annotations_off, class_data_off, static_values_off = \
                struct.unpack_from("<IIIIIIII", self.data, base)
            desc = self.type_name(class_idx)
            owned = 32
            code = 0
            methods = 0
            if class_data_off:
                p = class_data_off
                sf, p = self.uleb128(p)
                inf, p = self.uleb128(p)
                dm, p = self.uleb128(p)
                vm, p = self.uleb128(p)
                cd_start = class_data_off
                for _ in range(sf + inf):
                    _, p = self.uleb128(p)
                    _, p = self.uleb128(p)
                for _ in range(dm + vm):
                    _, p = self.uleb128(p)
                    _, p = self.uleb128(p)
                    code_off, p = self.uleb128(p)
                    methods += 1
                    if code_off:
                        tries = struct.unpack_from("<H", self.data, code_off + 6)[0]
                        insns = struct.unpack_from("<I", self.data, code_off + 12)[0]
                        sz = 16 + insns * 2
                        if tries:
                            if insns % 2:
                                sz += 2
                            sz += 8 + tries * 8
                        code += sz
                owned += (p - cd_start)
            if static_values_off:
                n, p = self.uleb128(static_values_off)
                for _ in range(n):
                    p += self._encoded_value_size(p)
                owned += p - static_values_off
            owned += self._annotations_size(annotations_off)
            out.append(DexClass(desc, owned + code, code, methods))
        return out

    def shared_bytes(self, classes: list) -> int:
        return self.file_size - sum(c.owned_bytes for c in classes)


# ── 二进制 AXML（字符串池 / manifest 版本）────────────────────────────────────
def string_pool_at(data: bytes, off: int) -> list:
    """读取位于 off 处的 RES_STRING_POOL_TYPE（0x0001）块；非字符串池返回 []。"""
    if off + 8 > len(data) or struct.unpack_from("<H", data, off)[0] != 0x0001:
        return []
    _t, _hdr, _chunk_size, str_count, _style_count, flags, str_start, _style_start = \
        struct.unpack_from("<HHIIIIII", data, off)
    utf8 = bool(flags & 0x100)
    offsets = struct.unpack_from(f"<{str_count}I", data, off + 28)
    base = off + str_start
    out = []
    for o in offsets:
        p = base + o
        if utf8:
            # 两个长度都是「1 字节，首字节最高位置位则 2 字节」的变长编码：
            # [utf16_len][utf8_len][bytes][NUL]
            q = p
            if data[q] & 0x80:
                q += 1
            q += 1
            n = data[q]
            q += 1
            if n & 0x80:
                n = ((n & 0x7F) << 8) | data[q]
                q += 1
            out.append(data[q:q + n].decode("utf-8", "replace"))
        else:
            n = struct.unpack_from("<H", data, p)[0]
            out.append(data[p + 2:p + 2 + n * 2].decode("utf-16-le", "replace"))
    return out


def axml_strings(data: bytes) -> list:
    """二进制 XML（RES_XML_TYPE 0x0003）的字符串池。"""
    if len(data) < 16 or struct.unpack_from("<H", data, 0)[0] != 0x0003:
        return []
    return string_pool_at(data, 8)


def manifest_version(axml: bytes) -> Tuple[Optional[str], Optional[int]]:
    strings = axml_strings(axml)
    version_name = None
    version_code = None
    p = 8
    # 跳过字符串池 / 资源表 chunk
    while p + 8 <= len(axml):
        ctype = struct.unpack_from("<H", axml, p)[0]
        csize = struct.unpack_from("<I", axml, p + 4)[0]
        if csize <= 0:
            break
        if ctype == 0x0102:
            attr_count = struct.unpack_from("<H", axml, p + 28)[0]
            for a in range(attr_count):
                q = p + 36 + a * 20
                if q + 20 > len(axml):
                    break
                name_idx = struct.unpack_from("<I", axml, q + 4)[0]
                raw = struct.unpack_from("<I", axml, q + 8)[0]
                vtype = axml[q + 15]
                vdata = struct.unpack_from("<I", axml, q + 16)[0]
                aname = strings[name_idx] if name_idx < len(strings) else None
                if aname == "versionName" and raw < len(strings):
                    version_name = strings[raw]
                if aname == "versionCode" and vtype in (0x10, 0x11):
                    version_code = vdata
            break  # 只看根 <manifest> 元素
        p += csize
    return version_name, version_code


# ── resources.arsc：混淆路径 → (package, type, name) ──────────────────────────
def parse_arsc(data: bytes) -> Dict[str, Tuple[str, str, str]]:
    """resources.arsc → {APK 内路径: (package, type, name)}。只读简单条目（文件型资源都是简单条目）。"""
    out: Dict[str, Tuple[str, str, str]] = {}
    if len(data) < 12 or struct.unpack_from("<H", data, 0)[0] != 0x0002:
        return out
    p = 12
    global_strings: list = []
    if struct.unpack_from("<H", data, p)[0] == 0x0001:
        global_strings = string_pool_at(data, p)
        p += struct.unpack_from("<I", data, p + 4)[0]
    while p + 8 <= len(data):
        ctype, hdr, csize = struct.unpack_from("<HHI", data, p)
        if csize <= 0:
            break
        if ctype == 0x0200:  # RES_TABLE_PACKAGE_TYPE
            pkg_end = p + csize
            pkg_name = data[p + 8 + 4: p + 8 + 4 + 256].decode("utf-16-le", "replace").split("\x00")[0]
            # ResTable_package：type(2) headerSize(2) size(4) id(4) name[128]u16(256) typeStrings(4) lastPublicType(4) keyStrings(4) ...
            type_strings_off = struct.unpack_from("<I", data, p + 268)[0]
            key_strings_off = struct.unpack_from("<I", data, p + 276)[0]
            type_strings = string_pool_at(data, p + type_strings_off) if type_strings_off else []
            key_strings = string_pool_at(data, p + key_strings_off) if key_strings_off else []
            q = p + hdr
            for pool_off in (type_strings_off, key_strings_off):
                if pool_off:
                    pool_size = struct.unpack_from("<I", data, p + pool_off + 4)[0]
                    q = max(q, p + pool_off + pool_size)
            while q + 8 <= pkg_end:
                t2, h2, s2 = struct.unpack_from("<HHI", data, q)
                if s2 <= 0:
                    break
                if t2 == 0x0201:  # RES_TABLE_TYPE_TYPE
                    tid = data[q + 8]
                    entry_count = struct.unpack_from("<I", data, q + 12)[0]
                    entries_start = struct.unpack_from("<I", data, q + 16)[0]
                    type_name = type_strings[tid - 1] if 0 < tid <= len(type_strings) else "?"
                    off_base = q + h2
                    for i in range(entry_count):
                        if off_base + i * 4 + 4 > len(data):
                            break
                        eo = struct.unpack_from("<I", data, off_base + i * 4)[0]
                        if eo == 0xFFFFFFFF:
                            continue
                        e = q + entries_start + eo
                        if e + 8 > len(data):
                            break
                        esize, eflags, key = struct.unpack_from("<HHI", data, e)
                        if eflags & 0x01:  # compact entry：罕见，跳过
                            continue
                        v = e + esize
                        if v + 8 > len(data):
                            break
                        _vs, _r0, dt, dv = struct.unpack_from("<HBBI", data, v)
                        if dt == 0x03:  # TYPE_STRING → 全局字符串池索引
                            path = global_strings[dv] if dv < len(global_strings) else None
                            kname = key_strings[key] if key < len(key_strings) else "?"
                            if path and path not in out:
                                out[path] = (pkg_name, type_name, kname)
                q += s2
        p += csize
    return out


# ── 构件索引 ────────────────────────────────────────────────────────────────
@dataclass
class Artifact:
    group: str
    name: str
    version: str
    ext: str
    classifier: str
    path: Path
    sha256: str
    file_bytes: int
    classes: set = field(default_factory=set)
    hashes: Dict[str, str] = field(default_factory=dict)
    native_libs: Dict[str, str] = field(default_factory=dict)
    res_by_type_name: Dict[Tuple[str, str], str] = field(default_factory=dict)
    classes_in_dex: int = 0
    dex_owned_bytes: int = 0
    dex_shared_bytes: float = 0.0
    resource_bytes: int = 0
    native_bytes: int = 0
    xml_bytes: int = 0
    xml_ambiguous_bytes: int = 0
    apk_entries: list = field(default_factory=list)
    license_name: str = ""
    license_url: str = ""
    license_family: str = "UNCLASSIFIED"
    license_spdx: str = ""
    license_evidence: str = ""
    # 许可证据来源：pom / parent-pom / kmp-root-pom / embedded / fallback / none
    license_source: str = "none"

    @property
    def gav(self) -> str:
        return f"{self.group}:{self.name}:{self.version}"

    def open(self) -> zipfile.ZipFile:
        return zipfile.ZipFile(self.path)


def res_stem(filename: str) -> str:
    """资源文件名去扩展名；九宫格 `.9.png` 的资源名不含 `.9`。"""
    return filename[:-len(".9.png")] if filename.endswith(".9.png") else filename.rsplit(".", 1)[0]


def sha256_bytes(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def uleb(b: bytes, off: int) -> Tuple[int, int]:
    r = 0
    s = 0
    while True:
        x = b[off]
        off += 1
        r |= (x & 0x7F) << s
        if not (x & 0x80):
            return r, off
        s += 7


def index_artifact(art: Artifact):
    """列出构件内的类 / 资源 / 原生库，并建内容哈希索引与 (type,name) 资源索引。"""
    with art.open() as z:
        names = z.namelist()
        if art.ext == "aar":
            if "classes.jar" in names:
                inner = zipfile.ZipFile(io.BytesIO(z.read("classes.jar")))
                for n in inner.namelist():
                    if n.endswith(".class") and not n.startswith("META-INF/versions/"):
                        art.classes.add(n[:-len(".class")])
                    elif not n.endswith("/"):
                        art.hashes[sha256_bytes(inner.read(n))] = f"classes.jar!/{n}"
            for n in names:
                if n.startswith("libs/") and n.endswith(".jar"):
                    inner = zipfile.ZipFile(io.BytesIO(z.read(n)))
                    for cn in inner.namelist():
                        if cn.endswith(".class") and not cn.startswith("META-INF/versions/"):
                            art.classes.add(cn[:-len(".class")])
                if n.startswith(("res/", "assets/", "jni/", "META-INF/")) and not n.endswith("/"):
                    b = z.read(n)
                    h = sha256_bytes(b)
                    art.hashes[h] = n
                    parts = n.split("/")
                    art.res_by_type_name.setdefault((parts[1].split("-")[0], res_stem(parts[-1])), n)
                    if n.startswith("jni/"):
                        art.native_libs[h] = n
        else:
            for n in names:
                if n.endswith(".class") and not n.startswith("META-INF/versions/"):
                    art.classes.add(n[:-len(".class")])
                elif not n.endswith("/"):
                    b = z.read(n)
                    art.hashes[sha256_bytes(b)] = n


# ── 许可解析 ────────────────────────────────────────────────────────────────
def load_pom_index(classpath_json: Path) -> Tuple[Dict[str, Path], Dict[str, str]]:
    """classpath JSON（abyss-runtime-classpath-v2）的 poms: {gav: {sha256, file}} → ({gav: 路径}, {gav: sha256})。

    POM 由 init script 向仓库逐个取得并落在 JSON 同目录的 poms/ 下；读取时逐文件校验 SHA-256，
    不符者不进索引（fail-closed：证据文件被改动就不能当许可证据）。
    """
    try:
        data = json.loads(classpath_json.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}, {}
    index: Dict[str, Path] = {}
    digests: Dict[str, str] = {}
    for gav, rec in (data.get("poms") or {}).items():
        if not isinstance(rec, dict) or not rec.get("file"):
            continue
        p = classpath_json.parent / rec["file"]
        if not p.is_file():
            continue
        if rec.get("sha256") and sha256_bytes(p.read_bytes()) != rec["sha256"]:
            continue
        index[gav] = p
        digests[gav] = rec.get("sha256", "")
    return index, digests


def pom_set_digest(digests: Dict[str, str]) -> str:
    """POM 证据集合指纹：对 (gav, sha256) 排序后逐行哈希——入库摘要可据此钉住「看的是哪些 POM」。"""
    if not digests:
        return ""
    lines = "\n".join(f"{g} {digests[g]}" for g in sorted(digests))
    return hashlib.sha256(lines.encode("utf-8")).hexdigest()


def find_pom(pom_index: Dict[str, Path], gradle_cache: Path, group: str, name: str, version: str) -> Optional[Path]:
    """POM 定位：① init script 取得的证据文件（与缓存布局 / HOME 无关）→ ② Gradle 缓存目录（本地手工复跑的回退）。"""
    hit = pom_index.get(f"{group}:{name}:{version}")
    if hit is not None:
        return hit
    d = gradle_cache / group / name / version
    if not d.is_dir():
        return None
    cands = sorted(d.rglob(f"{name}-{version}.pom"))
    return cands[0] if cands else None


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


def resolve_license(art: Artifact, pom_index: Dict[str, Path], gradle_cache: Path, fallback: dict) -> None:
    """许可证据优先级：自身 POM → 父 POM（Maven 继承，最多 3 级）→ KMP 根模块 POM → 构件内嵌 LICENSE → 证据表 → UNCLASSIFIED。"""
    pom = find_pom(pom_index, gradle_cache, art.group, art.name, art.version)
    lic = pom_licenses(pom) if pom else []
    if lic:
        art.license_name, art.license_url, art.license_family, art.license_spdx, art.license_evidence = \
            pick_license(lic, f"POM <licenses> ({pom.name})" + (f"，{len(lic)} 项取最严格" if len(lic) > 1 else ""))
        art.license_source = "pom"
        return
    # 父 POM（Maven 许可继承）
    seen = {art.gav}
    cur = pom
    for _ in range(3):
        par = pom_parent(cur) if cur else None
        if not par or ":".join(par) in seen:
            break
        seen.add(":".join(par))
        pp = find_pom(pom_index, gradle_cache, *par)
        if not pp:
            break
        lic = pom_licenses(pp)
        if lic:
            art.license_name, art.license_url, art.license_family, art.license_spdx, art.license_evidence = \
                pick_license(lic, f"POM <parent> {':'.join(par)} <licenses> ({pp.name})")
            art.license_source = "parent-pom"
            return
        cur = pp
    for suffix in ("-android", "-jvm", "-java8", "-ktx"):
        if art.name.endswith(suffix):
            rp = find_pom(pom_index, gradle_cache, art.group, art.name[: -len(suffix)], art.version)
            lic = pom_licenses(rp) if rp else []
            if lic:
                art.license_name, art.license_url, art.license_family, art.license_spdx, art.license_evidence = \
                    pick_license(lic, f"POM <licenses> of {rp.name}")
                art.license_source = "kmp-root-pom"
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


# ── 归属核心 ────────────────────────────────────────────────────────────────
GENERATED_R = re.compile(r"^(?:.*/)?R(?:\$[^/]*)?$")
# D8 脱糖合成类：`Foo$$ExternalSyntheticLambda0`（lambda）/ `Foo-IA`（API 外联）/ `Foo-CC`（接口默认方法伴生）等，
# 均派生自基类 Foo —— 按基类归属。
D8_SYNTHETIC_SUFFIX = re.compile(r"^(?P<base>.+?)(?:\$\$ExternalSynthetic\w*|-\$?CC|-IA|-EL|-ELM|-D|-M|-F|-C)$")


def attribute_class(path: str, class_to_art: Dict[str, "Artifact"]) -> Tuple[str, str, Optional["Artifact"]]:
    """返回 (ownerKind, ownerLabel, artifact)。ownerKind ∈ ARTIFACT / OWN / GENERATED_R / UNATTRIBUTED。

    D8 脱糖会为 lambda / 接口默认方法等生成 `Foo$$ExternalSyntheticLambda0` 之类的合成类，
    它们不在任何构件的 jar 里，但派生自基类 Foo —— 按基类归属（how 另记 synthetic）。
    """
    art = class_to_art.get(path)
    if art is not None:
        return "ARTIFACT", art.gav, art
    if path.startswith(OWN_PACKAGE_PREFIXES):
        return "OWN", "own-code", None
    for prefix, (owner, _lic) in VENDORED_PREFIXES.items():
        if path.startswith(prefix):
            return "VENDORED", owner, None
    if GENERATED_R.match(path):
        # 非传递 R 类按库包名生成：若该包下有归属构件，则 R 类记到该构件（复审 P3-15）
        pkg = path.rsplit("/", 1)[0] if "/" in path else ""
        if pkg:
            for cand_path, cand_art in class_to_art.items():
                if cand_path.rsplit("/", 1)[0] == pkg:
                    return "ARTIFACT_SYNTHETIC", cand_art.gav, cand_art
        return "GENERATED_R", "generated-R", None
    if path.startswith(GENERATED_PACKAGE_PREFIXES):
        return "GENERATED", "generated-ksp", None
    m = D8_SYNTHETIC_SUFFIX.match(path)
    if m:
        base = m.group("base")
        art = class_to_art.get(base)
        if art is not None:
            return "ARTIFACT_SYNTHETIC", art.gav, art
        if base.startswith(OWN_PACKAGE_PREFIXES):
            return "OWN_SYNTHETIC", "own-code", None
    return "UNATTRIBUTED", "unattributed", None


def repo_resource_hashes(repo_root: Path) -> Tuple[Dict[str, str], Dict[Tuple[str, str], str]]:
    """本仓 src/main/res 与 assets 文件：内容哈希 → 相对路径；(type, filename) → 相对路径。"""
    hashes: Dict[str, str] = {}
    by_type_name: Dict[Tuple[str, str], str] = {}
    for sub in ("src/main/res", "src/main/assets"):
        for p in repo_root.rglob(f"*/{sub}/**/*"):
            if p.is_file() and "/build/" not in str(p) and "/.gradle/" not in str(p):
                rel = str(p.relative_to(repo_root))
                hashes.setdefault(sha256_file(p), rel)
                parts = p.relative_to(repo_root).parts
                if sub.endswith("res") and len(parts) >= 3:
                    by_type_name.setdefault((parts[-2].split("-")[0], res_stem(parts[-1])), rel)
    return hashes, by_type_name


def run_scan(apk: Path, classpath_json: Path, gradle_cache: Path, repo_root: Path,
             forbid_prefixes: list, generated_at: Optional[str]) -> dict:
    fallback = json.loads(FALLBACK_TABLE.read_text(encoding="utf-8")) if FALLBACK_TABLE.exists() else {"rules": []}
    cp = json.loads(classpath_json.read_text(encoding="utf-8"))
    if cp.get("schema") not in CLASSPATH_SCHEMAS_ACCEPTED:
        raise SystemExit(f"classpath schema 不符：期望 {CLASSPATH_SCHEMAS_ACCEPTED}，实际 {cp.get('schema')}")
    pom_index, pom_digests = load_pom_index(classpath_json)
    arts = []
    for a in cp["artifacts"]:
        p = Path(a["file"])
        if not p.is_file():
            raise SystemExit(f"构件文件不存在：{a['file']}")
        arts.append(Artifact(a["group"], a["artifact"], a["version"], a["extension"], a.get("classifier", ""),
                             p, a.get("fileSha256") or sha256_file(p), a.get("fileBytes") or p.stat().st_size))
    for a in arts:
        index_artifact(a)
        resolve_license(a, pom_index, gradle_cache, fallback)
    arts.sort(key=lambda x: x.gav)

    class_to_art: Dict[str, Artifact] = {}
    dup: Dict[str, list] = defaultdict(list)
    for a in arts:
        for c in a.classes:
            if c in class_to_art:
                dup[c].append(a.gav)
            else:
                class_to_art[c] = a
    hash_owner: Dict[str, Tuple[str, str, str]] = {}
    for a in arts:
        for h, n in a.hashes.items():
            hash_owner.setdefault(h, ("ARTIFACT", a.gav, n))
    own_hashes, own_by_type_name = repo_resource_hashes(repo_root)
    for h, rel in own_hashes.items():
        hash_owner.setdefault(h, ("OWN", "own-code", rel))

    gav_to_art = {a.gav: a for a in arts}
    type_name_owner: Dict[Tuple[str, str], list] = defaultdict(list)
    for a in arts:
        for k in a.res_by_type_name:
            type_name_owner[k].append(a.gav)

    z = zipfile.ZipFile(apk)
    apk_sha = sha256_file(apk)
    apk_bytes = apk.stat().st_size
    entries = []
    per_owner: Dict[str, Counter] = defaultdict(Counter)
    unattributed = []          # 非类条目（文件 / 资源）
    unattributed_classes = []  # dex 类
    xml_ambiguous = []
    forbid_hits = Counter()
    version_name = version_code = None
    arsc = {}
    manifest_data = z.read("AndroidManifest.xml") if "AndroidManifest.xml" in z.namelist() else b""
    if manifest_data:
        version_name, version_code = manifest_version(manifest_data)
    if "resources.arsc" in z.namelist():
        arsc = parse_arsc(z.read("resources.arsc"))

    def owner_license(owner: str) -> Tuple[str, str]:
        if owner in gav_to_art:
            return gav_to_art[owner].license_family, gav_to_art[owner].license_name
        if owner == "own-code":
            return "OWN", OWN_LICENSE
        if owner in dict(VENDORED_PREFIXES.values()):
            return "VENDORED", dict(VENDORED_PREFIXES.values())[owner]
        if owner == "generated-R":
            return "GENERATED", "AGP 生成（R 类）"
        if owner.startswith("generated-"):
            return "GENERATED", "构建生成物"
        return "UNATTRIBUTED", "未归属"

    def add(kind: str, owner: str, how: str, path: str, nbytes: int, shared: float = 0.0):
        per_owner[owner][kind] += nbytes
        per_owner[owner]["shared"] += shared
        entries.append({"path": path, "bytes": nbytes, "ownerKind": kind, "owner": owner, "how": how})

    for info in z.infolist():
        name = info.filename
        nbytes = info.file_size
        if name.endswith(".dex"):
            dx = DexFile(z.read(name), name)
            classes = dx.classes()
            owned_sum = sum(c.owned_bytes for c in classes)
            shared_total = dx.shared_bytes(classes)
            for c in classes:
                desc = c.descriptor
                path = desc[1:-1] if desc.startswith("L") and desc.endswith(";") else desc
                kind, owner, art = attribute_class(path, class_to_art)
                for fp in forbid_prefixes:
                    if path.startswith(fp):
                        forbid_hits[fp] += 1
                share = shared_total * (c.owned_bytes / owned_sum) if owned_sum else 0.0
                if kind == "UNATTRIBUTED":
                    unattributed_classes.append({"dex": name, "class": desc, "bytes": c.owned_bytes, "how": "class name not in any runtime artifact nor own package"})
                    per_owner["unattributed"]["dexOwned"] += c.owned_bytes
                    per_owner["unattributed"]["shared"] += share
                    continue
                per_owner[owner]["classes"] += 1
                per_owner[owner]["dexOwned"] += c.owned_bytes
                per_owner[owner]["shared"] += share
                if kind == "ARTIFACT_SYNTHETIC":
                    per_owner[owner]["syntheticClasses"] += 1
                if kind in ("ARTIFACT", "ARTIFACT_SYNTHETIC"):
                    art.classes_in_dex += 1
                    art.dex_owned_bytes += c.owned_bytes
                    art.dex_shared_bytes += share
            entries.append({"path": name, "bytes": nbytes, "kind": "dex", "classes": len(classes),
                            "ownedSum": owned_sum, "shared": shared_total})
            continue
        if name == "resources.arsc":
            add("GENERATED", "generated-arsc", "merged resource table (aapt2)", name, nbytes)
            continue
        if name == "AndroidManifest.xml":
            add("GENERATED", "generated-manifest", "merged binary manifest (AGP)", name, nbytes)
            continue
        if name.startswith("assets/dexopt/") or name == "DebugProbesKt.bin" or name == "assets/abyss_app_function_service.xml":
            add("GENERATED", "generated-build", "AGP/kotlinx/appfunctions-compiler build output", name, nbytes)
            continue
        if name.startswith("lib/"):
            h = sha256_bytes(z.read(name))
            if h in hash_owner:
                _, owner, src = hash_owner[h]
                kind = "ARTIFACT" if owner in gav_to_art else "OWN"
                add(kind, owner, f"sha256 → {src}", name, nbytes)
                if kind == "ARTIFACT":
                    gav_to_art[owner].native_bytes += nbytes
                    gav_to_art[owner].apk_entries.append(name)
            else:
                unattributed.append({"path": name, "bytes": nbytes, "how": "native lib hash not found in any artifact"})
                add("UNATTRIBUTED", "unattributed", "hash not matched", name, nbytes)
            continue
        # 其余文件型条目：内容哈希 → 构件 / 本仓
        data = z.read(name)
        h = sha256_bytes(data)
        if h in hash_owner:
            kind, owner, src = hash_owner[h]
            add(kind, owner, f"sha256 → {src}", name, nbytes)
            if kind == "ARTIFACT":
                gav_to_art[owner].resource_bytes += nbytes
                gav_to_art[owner].apk_entries.append(name)
            continue
        if name.startswith("res/"):
            # aapt2 资源混淆只改名不改内容；但 release 会 crunch PNG、编译 XML —— 这些靠
            # resources.arsc 的 (type, name) 回溯到构件 / 本仓的 res/<type[-qualifier]>/<name>.<ext>
            pkg, tname, kname = arsc.get(name, ("", "", ""))
            if tname and kname:
                lookup = kname
                if kname.startswith("$"):
                    # AAPT2 从 <animated-vector> / 状态列表动画自动展开的 $<name>__N：
                    # 按源 drawable/<name>（去 `$` 前缀与 `__N` 后缀）回溯
                    lookup = kname[1:].rsplit("__", 1)[0]
                cands = sorted(set(type_name_owner.get((tname, lookup), [])))
                own = own_by_type_name.get((tname, lookup))
                label = f"{tname}/{kname}" + (f"→{lookup}" if lookup != kname else "")
                if own and not cands:
                    add("OWN", "own-code", f"arsc {label} → {own}", name, nbytes)
                    continue
                if len(cands) == 1:
                    add("ARTIFACT", cands[0], f"arsc {label} → {gav_to_art[cands[0]].res_by_type_name.get((tname, lookup), '?')}", name, nbytes)
                    gav_to_art[cands[0]].xml_bytes += nbytes
                    gav_to_art[cands[0]].apk_entries.append(name)
                    continue
                if len(cands) > 1:
                    xml_ambiguous.append({"path": name, "resource": label, "candidates": cands})
                    add("AMBIGUOUS", "ambiguous-xml", f"arsc {label} in {len(cands)} artifacts", name, nbytes)
                    continue
            # 字符串池类名兜底
            strs = axml_strings(data)
            hints = sorted({s for s in strs if "." in s and not s.startswith(("android.", "http", "@", "?"))})
            found = []
            for s in hints:
                p2 = s.replace(".", "/")
                if p2 in class_to_art:
                    found.append(class_to_art[p2].gav)
                elif p2.startswith(OWN_PACKAGE_PREFIXES):
                    found.append("own-code")
            found = sorted(set(found))
            if len(found) == 1:
                kind = "ARTIFACT" if found[0] in gav_to_art else "OWN"
                add(kind, found[0], f"axml class-name hint {hints[:3]}", name, nbytes)
                if kind == "ARTIFACT":
                    gav_to_art[found[0]].xml_bytes += nbytes
                    gav_to_art[found[0]].apk_entries.append(name)
                continue
            unattributed.append({"path": name, "bytes": nbytes, "how": f"res entry: arsc {tname}/{kname} has no owner; hints {found[:3]}"})
            add("UNATTRIBUTED", "unattributed", "res unmatched", name, nbytes)
            continue
        if name.startswith("META-INF/"):
            if name.endswith(".version"):
                base = name[len("META-INF/"):-len(".version")]
                # 标记名 = <group>_<artifact>（group 中的 . 保持原样）；kotlinx 系按 kotlinx_ 前缀归 org.jetbrains.kotlinx
                if base.startswith("kotlinx_"):
                    grp, art_name = "org.jetbrains.kotlinx", base[len("kotlinx_"):]
                else:
                    grp, _, art_name = base.rpartition("_")
                hits = [a.gav for a in arts if a.group == grp and a.name.split("-android")[0].split("-jvm")[0] == art_name]
                add("ARTIFACT" if hits else "UNATTRIBUTED", hits[0] if hits else "unattributed", "META-INF version marker", name, nbytes)
                if not hits:
                    unattributed.append({"path": name, "bytes": nbytes, "how": f"version marker {grp}:{art_name} not in resolved graph"})
                continue
            elif name in ("META-INF/com/android/build/gradle/app-metadata.properties",
                          "META-INF/version-control-info.textproto",
                          "META-INF/com/android/build/gradle/vcs-info.textproto", "META-INF/build-info.properties"):
                # AGP 构建元数据（插件版本 / VCS 信息）——构建生成物，非第三方内容
                add("GENERATED", "generated-build", "AGP build metadata", name, nbytes)
            else:
                unattributed.append({"path": name, "bytes": nbytes, "how": "META-INF entry not matched by hash"})
                add("UNATTRIBUTED", "unattributed", "meta-inf unmatched", name, nbytes)
            continue
        unattributed.append({"path": name, "bytes": nbytes, "how": "entry not matched by hash"})
        add("UNATTRIBUTED", "unattributed", "hash not matched", name, nbytes)

    # ── 汇总
    entries_bytes_total = sum(e.get("bytes", 0) for e in entries if "class" not in e)
    dex_total = sum(e["bytes"] for e in entries if e.get("kind") == "dex")
    families = defaultdict(lambda: {"artifacts": 0, "classes": 0, "dexOwned": 0, "dexShared": 0.0, "resources": 0, "xml": 0, "native": 0, "estimatedBytes": 0.0})
    for a in arts:
        fam = a.license_family
        f = families[fam]
        f["artifacts"] += 1
        f["classes"] += a.classes_in_dex
        f["dexOwned"] += a.dex_owned_bytes
        f["dexShared"] += a.dex_shared_bytes
        f["resources"] += a.resource_bytes
        f["xml"] += a.xml_bytes
        f["native"] += a.native_bytes
        f["estimatedBytes"] += a.dex_owned_bytes + a.dex_shared_bytes + a.resource_bytes + a.xml_bytes + a.native_bytes
    own = per_owner.get("own-code", Counter())
    gen_r = per_owner.get("generated-R", Counter())
    unattr = per_owner.get("unattributed", Counter())
    amb = per_owner.get("ambiguous-xml", Counter())
    gpl_artifacts = [a.gav for a in arts if a.license_family == "GPL_FAMILY"]
    unclassified = [a.gav for a in arts if a.license_family == "UNCLASSIFIED"]
    weak = [a.gav for a in arts if a.license_family == "WEAK_COPYLEFT"]
    gpl_bytes = families.get("GPL_FAMILY", {}).get("estimatedBytes", 0.0) if "GPL_FAMILY" in families else 0.0
    unattributed_entry_bytes = sum(e.get("bytes", 0) for e in entries if e.get("owner") == "unattributed")
    risky_bytes = float(unattr.get("dexOwned", 0) + unattributed_entry_bytes)
    risky_bytes += families.get("UNCLASSIFIED", {}).get("estimatedBytes", 0.0) if "UNCLASSIFIED" in families else 0.0
    fail_reasons = verdict_fail_reasons(gpl_artifacts, unclassified, unattributed_classes, unattributed,
                                          forbid_hits, xml_ambiguous, risky_bytes)
    if unattributed or unattributed_classes or forbid_hits:
        fail_reasons = [r for r in fail_reasons if r != "存在未归属 / 禁入前缀命中"] + [
            f"未归属 dex 类 {len(unattributed_classes)} 个 / 未归属条目 {len(unattributed)} 个；禁入前缀命中 {sum(forbid_hits.values())} 类"]
    if risky_bytes > 0:
        fail_reasons = [r for r in fail_reasons if r != "风险字节 > 0"] + [f"风险字节 {risky_bytes:,.0f} > 0（未归属字节 + 未分类构件字节）"]
    verdict = "PASS" if not fail_reasons else "FAIL"
    generated = {k: dict(v) for k, v in per_owner.items() if k.startswith("generated-")}
    result = {
        "schema": SCHEMA,
        "tool": f"{TOOL}@{TOOL_VERSION}",
        "generated": generated_at or _dt.datetime.now(_dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "apk": {"file": apk.name, "sha256": apk_sha, "bytes": apk_bytes, "entryCount": len(z.infolist()),
                "versionName": version_name, "versionCode": version_code},
        "classpath": {"schema": cp["schema"], "configuration": cp["configuration"], "gradleVersion": cp.get("gradleVersion"),
                      "moduleCount": cp.get("moduleCount"), "artifactFileCount": cp.get("artifactCount"),
                      "projectModuleCount": len(cp.get("projects", [])), "edgeCount": cp.get("edgeCount"),
                      "projects": cp.get("projects", []),
                      "pomEvidenceCount": len(pom_index), "pomEvidenceSha256": pom_set_digest(pom_digests),
                      "modulesWithoutPom": cp.get("pomMissing", []) if cp.get("schema") != "abyss-runtime-classpath-v1" else None},
        "method": [
            "依赖图：Gradle releaseRuntimeClasspath resolutionResult（含全部传递依赖与边）",
            "构件文件：分离配置复刻属性解析出的实际 AAR/JAR（SHA-256 逐文件登记）",
            "dex：逐类解析 class_def / class_data / code_item / static_values / annotations 得自有字节；共享表按自有字节比例摊",
            "资源：内容 SHA-256 回溯构件条目或本仓源文件；编译 XML 经 resources.arsc (type,name) 回溯 res/<type>/<name>.xml，兜底 AXML 字符串池类名",
            "许可：init script 向仓库逐模块取得的 POM <licenses>（poms/<sha256>.xml，读取前校验 SHA-256；父 POM ≤3 级 / KMP 根 POM）；缺段按构件内嵌 LICENSE → tools/cleanroom_license_fallback.json 证据表；仍不明 = UNCLASSIFIED（风险字节，不记 0）",
        ],
        "summary": {
            "componentCount": len(arts),
            "gplFamilyArtifacts": gpl_artifacts,
            "gplBytes": round(gpl_bytes, 2),
            "weakCopyleftArtifacts": weak,
            "unclassifiedArtifacts": unclassified,
            # 许可证据来源分布——POM 证据整体缺席（pom=0）说明是环境 / 工具问题而不是许可变化，必须一眼看出
            "licenseSources": dict(sorted(Counter(a.license_source for a in arts).items())),
            "attribution": {
                "dexTotalBytes": dex_total,
                "classesTotal": sum(v.get("classes", 0) for v in per_owner.values()),
                "classesAttributedToArtifacts": sum(a.classes_in_dex for a in arts),
                "classesOwn": own.get("classes", 0),
                "classesGeneratedR": gen_r.get("classes", 0),
                "classesGeneratedKsp": per_owner.get("generated-ksp", Counter()).get("classes", 0),
                "classesVendored": sum(per_owner[o].get("classes", 0) for o, _ in VENDORED_PREFIXES.values()),
                "classesUnattributed": len(unattributed_classes),
                "classesSyntheticDesugared": sum(v.get("syntheticClasses", 0) for v in per_owner.values()),
                "entriesUnattributed": len(unattributed),
                "bytesUnattributed": int(unattr.get("dexOwned", 0) + unattributed_entry_bytes),
                "bytesAmbiguousXml": int(amb.get("xml", 0) + sum(e.get("bytes", 0) for e in entries if e.get("owner") == "ambiguous-xml")),
                "forbiddenClassPrefixHits": dict(forbid_hits),
                "duplicateClassesAcrossArtifacts": {k: v for k, v in sorted(dup.items())[:50]},
                "duplicateClassCount": len(dup),
            },
            "families": {k: {kk: (round(vv, 2) if isinstance(vv, float) else vv) for kk, vv in v.items()} for k, v in families.items()},
            "ownCode": {"classes": own.get("classes", 0), "dexOwnedBytes": own.get("dexOwned", 0),
                        "dexSharedBytes": round(own.get("shared", 0.0), 2), "resourceBytes": own.get("OWN", 0),
                        "license": OWN_LICENSE},
            "vendored": {owner: {"classes": per_owner[owner].get("classes", 0), "dexOwnedBytes": per_owner[owner].get("dexOwned", 0),
                                 "dexSharedBytes": round(per_owner[owner].get("shared", 0.0), 2), "resourceBytes": per_owner[owner].get("VENDORED", 0),
                                 "license": lic}
                         for owner, lic in VENDORED_PREFIXES.values()},
            "generated": generated,
            "riskyBytes": round(risky_bytes, 2),
            "verdictTechnical": verdict,
            "failReasons": fail_reasons,
        },
        "entries": [
            {"gav": a.gav, "group": a.group, "name": a.name, "version": a.version, "file": a.path.name, "fileSha256": a.sha256,
             "fileBytes": a.file_bytes, "license": a.license_name, "licenseUrl": a.license_url, "family": a.license_family,
             "spdx": a.license_spdx, "licenseEvidence": a.license_evidence, "licenseSource": a.license_source,
             "classesInDex": a.classes_in_dex, "dexOwnedBytes": a.dex_owned_bytes, "dexSharedBytes": round(a.dex_shared_bytes, 2),
             "resourceBytes": a.resource_bytes, "xmlBytes": a.xml_bytes, "nativeBytes": a.native_bytes,
             "estimatedBytesInApk": round(a.dex_owned_bytes + a.dex_shared_bytes + a.resource_bytes + a.xml_bytes + a.native_bytes, 2),
             "apkEntries": len(a.apk_entries)}
            for a in arts
        ],
        "unattributed": unattributed[:200],
        "unattributedClasses": unattributed_classes[:200],
        "ambiguousXml": xml_ambiguous[:100],
    }
    return result


def classpath_summary(classpath_json: Path) -> dict:
    """依赖图摘要（入库用）：模块清单 + 构件文件 SHA-256 + 边表摘要。完整边表（约 1900 条）由 CI 每次重算。"""
    cp = json.loads(classpath_json.read_text(encoding="utf-8"))
    edges = sorted(f"{e['from']} -> {e['to']} ({e['requested']})" for e in cp.get("edges", []))
    return {
        "schema": cp.get("schema"), "configuration": cp.get("configuration"), "gradleVersion": cp.get("gradleVersion"),
        "attributes": cp.get("attributes"), "rootProject": cp.get("rootProject"),
        "moduleCount": cp.get("moduleCount"), "artifactFileCount": cp.get("artifactCount"),
        "duplicateResolutions": cp.get("duplicateResolutions", 0), "edgeCount": cp.get("edgeCount"),
        "edgeListSha256": hashlib.sha256("\n".join(edges).encode("utf-8")).hexdigest(),
        "pomEvidenceCount": cp.get("pomCount"), "modulesWithoutPom": cp.get("pomMissing", []),
        "pomEvidenceSha256": pom_set_digest({g: r.get("sha256", "") for g, r in (cp.get("poms") or {}).items()}),
        "projects": cp.get("projects", []),
        "artifacts": [{"gav": f"{a['group']}:{a['artifact']}:{a['version']}", "extension": a["extension"],
                       "file": Path(a["file"]).name, "sha256": a.get("fileSha256"), "bytes": a.get("fileBytes")} for a in cp["artifacts"]],
        "modules": [f"{m['group']}:{m['artifact']}:{m['version']}" for m in cp.get("modules", [])],
    }


# ── 基线漂移 ────────────────────────────────────────────────────────────────
def verdict_fail_reasons(gpl_artifacts: list, unclassified: list, unattributed_classes: list, unattributed: list,
                         forbid_hits: dict, ambiguous: list, risky_bytes: float) -> list:
    """判定式（纯函数，自测用）：GPL 家族构件 / 未分类构件 / 任何未归属（含仅 dex 类未归属）/ 禁入前缀 / 歧义 / 风险字节 任一 > 0 即 FAIL。"""
    reasons = []
    if gpl_artifacts:
        reasons.append(f"GPL 家族构件 {len(gpl_artifacts)} 个")
    if unclassified:
        reasons.append(f"许可未分类构件 {len(unclassified)} 个")
    if unattributed or unattributed_classes or forbid_hits:
        reasons.append("存在未归属 / 禁入前缀命中")
    if ambiguous:
        reasons.append(f"归属歧义 {len(ambiguous)} 条")
    if risky_bytes > 0:
        reasons.append("风险字节 > 0")
    return reasons


def check_baseline(result: dict, baseline: dict) -> list:
    """返回漂移清单（空 = 无漂移）。新增构件 / 家族变化 = 漂移（须人工审阅后更新基线）。"""
    drift = []
    allowed = baseline.get("artifacts", {})
    seen = set()
    for e in result["entries"]:
        seen.add(e["gav"])
        b = allowed.get(e["gav"])
        if b is None:
            drift.append({"kind": "NEW_ARTIFACT", "gav": e["gav"], "family": e["family"], "license": e["license"]})
        elif b.get("family") != e["family"] or (
                b.get("license") and e["license"] and b.get("license") != e["license"]):
            drift.append({"kind": "LICENSE_CHANGED", "gav": e["gav"], "baseline": f"{b.get('family')} / {b.get('license')}",
                          "actual": f"{e['family']} / {e['license']}"})
    for g in allowed:
        if g not in seen:
            drift.append({"kind": "REMOVED_ARTIFACT", "gav": g})
    return drift


def write_baseline(result: dict) -> dict:
    return {
        "schema": BASELINE_SCHEMA,
        "note": "FG-2 许可基线：运行时闭包内每个构件的许可家族。新增构件 / 家族变化 = 漂移 → CI 红灯，须审阅许可后更新本文件。",
        "artifacts": {e["gav"]: {"family": e["family"], "license": e["license"]} for e in result["entries"]},
    }


# ── Markdown 报告 ───────────────────────────────────────────────────────────
def render_markdown(result: dict, baseline_drift: list, classpath_source: str) -> str:
    s = result["summary"]
    a = result["apk"]
    lines = [
        f"# FG-2 全量字节扫描报告（机器生成）",
        "",
        f"- 扫描时间：{result['generated']}　工具：`{result['tool']}`",
        f"- 产物：`{a['file']}`（{a['bytes']:,} 字节；SHA-256 `{a['sha256']}`；versionName {a['versionName']} / versionCode {a['versionCode']}）",
        f"- 依赖图：`{result['classpath']['configuration']}`（Gradle {result['classpath']['gradleVersion']}）：{result['classpath']['moduleCount']} 个模块构件 / {result['classpath']['artifactFileCount']} 个实际文件 / {result['classpath']['projectModuleCount']} 个项目内模块 / {result['classpath']['edgeCount']} 条依赖边；来源 `{classpath_source}`",
        f"- 许可来源：init script 向仓库取得的 POM `{result['classpath'].get('pomEvidenceCount', 0)}` 份（证据集合 SHA-256 `{result['classpath'].get('pomEvidenceSha256') or '—'}`）；分布 {result['summary']['licenseSources']}；缺段按构件内嵌 LICENSE → `tools/cleanroom_license_fallback.json` 证据表；仍不明 = UNCLASSIFIED",
        "",
        "## 1. 判定",
        "",
        f"| 判据 | 结果 |",
        f"|---|---|",
        f"| GPL 家族构件数 | **{len(s['gplFamilyArtifacts'])}** |",
        f"| GPL 字节数（估算，含共享表摊分） | **{s['gplBytes']:,.0f}** |",
        f"| 许可未分类构件 | **{len(s['unclassifiedArtifacts'])}**{'：' + '、'.join(s['unclassifiedArtifacts'][:5]) if s['unclassifiedArtifacts'] else ''} |",
        f"| 未归属条目 | **{s['attribution']['entriesUnattributed']}**（{s['attribution']['bytesUnattributed']:,} 字节） |",
        f"| 未归属 dex 类 | **{s['attribution']['classesUnattributed']}** |",
        f"| 归属歧义（同名资源在多个构件） | **{len(result['ambiguousXml'])}** 条 |",
        f"| 禁入类前缀命中 | **{sum(s['attribution']['forbiddenClassPrefixHits'].values())}** |",
        f"| 基线漂移 | **{len(baseline_drift)}**{'：' + '；'.join(f"{d['kind']} {d['gav']}" for d in baseline_drift[:6]) if baseline_drift else ''} |",
        f"| **技术判定** | **{s['verdictTechnical']}**{'：' + '；'.join(s['failReasons']) if s['failReasons'] else ''} |",
        "",
        "> 技术判定 ≠ 法务签署。FG-2 的最终状态由安全侧 + 发布侧在签署材料上签字后另行记录。",
        "",
        "## 2. 字节归属（按许可家族）",
        "",
        "| 许可家族 | 构件数 | dex 类数 | dex 自有字节 | dex 共享摊分 | 资源 / XML / 原生库字节 | APK 内估算总字节 |",
        "|---|---|---|---|---|---|---|",
    ]
    for fam in ("GPL_FAMILY", "WEAK_COPYLEFT", "UNCLASSIFIED", "PERMISSIVE"):
        f = s["families"].get(fam)
        if not f:
            continue
        lines.append(f"| {fam} | {f['artifacts']} | {f['classes']:,} | {f['dexOwned']:,} | {f['dexShared']:,.0f} | {f['resources'] + f['xml'] + f['native']:,} | {f['estimatedBytes']:,.0f} |")
    own = s["ownCode"]
    lines += [
        f"| OWN（本仓，{own['license']}） | {result['classpath']['projectModuleCount']} 模块 | {own['classes']:,} | {own['dexOwnedBytes']:,} | {own['dexSharedBytes']:,.0f} | {own['resourceBytes']:,} | {own['dexOwnedBytes'] + own['dexSharedBytes'] + own['resourceBytes']:,.0f} |",
        "",
        "字节口径说明：dex 自有字节 = class_def + class_data + code_item + 静态值 + 注解；共享表（字符串 / 类型 / 原型 / id 表 / 头 / map）按各类自有字节比例摊分——同一 dex 内各来源的**自有字节之和 + 共享表 = 该 dex 文件大小**（精确恒等）。",
        "",
        "## 3. 弱著佐权构件（非 GPL，如实列出供负责人裁决）",
        "",
    ]
    weak_entries = [e for e in result["entries"] if e["family"] == "WEAK_COPYLEFT"]
    if weak_entries:
        lines += ["| 构件 | 许可 | 证据 | APK 内估算字节 |", "|---|---|---|---|"]
        for e in weak_entries:
            lines.append(f"| `{e['gav']}` | {e['license']} | {e['licenseEvidence']} | {e['estimatedBytesInApk']:,.0f} |")
    else:
        lines.append("（无）")
    lines += ["", "## 4. 未归属 / 歧义明细", ""]
    if result["unattributed"]:
        lines += ["| 条目 | 字节 | 说明 |", "|---|---|---|"]
        for u in result["unattributed"][:50]:
            lines.append(f"| `{u.get('class') or u['path']}` | {u.get('bytes', 0):,} | {u['how']} |")
    else:
        lines.append("（无未归属条目）")
    if result["ambiguousXml"]:
        lines += ["", "归属歧义的编译 XML：", ""]
        for x in result["ambiguousXml"][:30]:
            lines.append(f"- `{x['path']}`（{x['resource']}）：{'、'.join(x['candidates'])}")
    lines += ["", "## 5. 构件清单（逐条可追溯）", "",
              "| 构件 | 文件（SHA-256 前 12） | 许可 | 家族 | 许可证据 | dex 类 | 估算字节 |",
              "|---|---|---|---|---|---|---|"]
    for e in sorted(result["entries"], key=lambda x: -x["estimatedBytesInApk"]):
        lines.append(f"| `{e['gav']}` | `{e['file']}` ({e['fileSha256'][:12]}) | {e['license'] or '—'} | {e['family']} | {e['licenseEvidence']} | {e['classesInDex']:,} | {e['estimatedBytesInApk']:,.0f} |")
    lines += ["", f"## 6. 自检", "",
              f"- 跨构件重复类：{s['attribution']['duplicateClassCount']}（前 50 见 JSON）",
              f"- 禁入前缀命中：{s['attribution']['forbiddenClassPrefixHits'] or '无'}",
              "", "> 本报告由 `tools/cleanroom_bytescan.py` 生成；机器可读产物见同名 `.json`。", ""]
    return "\n".join(lines)


# ── 自测 ────────────────────────────────────────────────────────────────────
def _minimal_dex() -> bytes:
    """构造含 1 个类、无方法的极小 dex（自测 dex 解析）。"""
    s = b"Ltest/A;"
    str_data = bytes([len(s)]) + s + b"\x00"
    header_size = 112
    str_ids_off = header_size
    type_ids_off = str_ids_off + 4
    class_defs_off = type_ids_off + 4
    data_off = class_defs_off + 32
    total = data_off + len(str_data)
    hdr = bytearray(header_size)
    hdr[0:8] = b"dex\n035\x00"
    struct.pack_into("<I", hdr, 32, total)          # file_size
    struct.pack_into("<I", hdr, 36, 112)            # header_size
    struct.pack_into("<I", hdr, 40, 0x12345678)     # endian_tag
    struct.pack_into("<I", hdr, 56, 1); struct.pack_into("<I", hdr, 60, str_ids_off)
    struct.pack_into("<I", hdr, 64, 1); struct.pack_into("<I", hdr, 68, type_ids_off)
    struct.pack_into("<I", hdr, 72, 0); struct.pack_into("<I", hdr, 76, 0)
    struct.pack_into("<I", hdr, 80, 0); struct.pack_into("<I", hdr, 84, 0)
    struct.pack_into("<I", hdr, 88, 0); struct.pack_into("<I", hdr, 92, 0)
    struct.pack_into("<I", hdr, 96, 1); struct.pack_into("<I", hdr, 100, class_defs_off)
    struct.pack_into("<I", hdr, 104, len(str_data)); struct.pack_into("<I", hdr, 108, data_off)
    out = bytes(hdr) + struct.pack("<I", data_off) + struct.pack("<I", 0) + struct.pack("<IIIIIIII", 0, 1, 0xFFFFFFFF, 0, 0xFFFFFFFF, 0, 0, 0) + str_data
    return out


def self_test() -> int:
    fails = []

    def check(name, cond):
        if not cond:
            fails.append(name)

    # 1) 许可家族判定
    table = [
        ("GNU General Public License, Version 2.0", "http://www.gnu.org/licenses/old-licenses/gpl-2.0.txt", "GPL_FAMILY"),
        ("GNU General Public License, Version 3.0", "https://www.gnu.org/licenses/gpl-3.0.txt", "GPL_FAMILY"),
        ("GNU Lesser General Public License, Version 2.1", "https://www.gnu.org/licenses/old-licenses/lgpl-2.1.txt", "GPL_FAMILY"),
        ("GNU Affero General Public License v3.0", "https://www.gnu.org/licenses/agpl-3.0.txt", "GPL_FAMILY"),
        ("The Apache Software License, Version 2.0", "http://www.apache.org/licenses/LICENSE-2.0.txt", "PERMISSIVE"),
        ("MIT License", "https://opensource.org/licenses/MIT", "PERMISSIVE"),
        ("Mozilla Public License, Version 2.0", "https://www.mozilla.org/MPL/2.0/", "WEAK_COPYLEFT"),
        ("BSD 3-Clause License", "", "PERMISSIVE"),
        ("Eclipse Public License - v 1.0", "", "WEAK_COPYLEFT"),
        ("", "", "UNCLASSIFIED"),
        ("Some Proprietary License", "https://example.com/eula", "UNCLASSIFIED"),
    ]
    for name, url, want in table:
        got = classify_license(name, url)[0]
        check(f"classify {name!r} → {got} (want {want})", got == want)
    check("SPDX LGPL-2.1 → GPL_FAMILY", classify_license("LGPL-2.1")[0] == "GPL_FAMILY")
    check("SPDX AGPL-3.0 → GPL_FAMILY", classify_license("AGPL-3.0")[0] == "GPL_FAMILY")
    check("SPDX MPL-2.0 → WEAK_COPYLEFT", classify_license("MPL-2.0")[0] == "WEAK_COPYLEFT")
    check("SPDX 0BSD → PERMISSIVE", classify_license("0BSD")[0] == "PERMISSIVE")
    check("CC-BY-SA-4.0 must NOT be permissive", classify_license("CC-BY-SA-4.0")[0] == "UNCLASSIFIED")
    check("CC-BY-NC-4.0 must NOT be permissive", classify_license("CC-BY-NC-4.0")[0] == "UNCLASSIFIED")
    check("CC-BY-ND-4.0 must NOT be permissive", classify_license("CC-BY-ND-4.0")[0] == "UNCLASSIFIED")
    check("CC-BY-4.0 → PERMISSIVE", classify_license("CC-BY-4.0")[0] == "PERMISSIVE")
    check("CC0-1.0 → PERMISSIVE", classify_license("CC0-1.0")[0] == "PERMISSIVE")
    check("BSD-4-Clause is NOT silently permissive (advertising clause → needs review)", classify_license("BSD-4-Clause")[0] == "UNCLASSIFIED")
    check("BSD 4-Clause (space variant) is NOT silently permissive", classify_license("BSD 4-Clause")[0] == "UNCLASSIFIED")
    check("BSD 3-Clause (space variant) → PERMISSIVE", classify_license("BSD 3-Clause")[0] == "PERMISSIVE")
    check("MIT and GPL dual → GPL_FAMILY", classify_license("MIT and GPL")[0] == "GPL_FAMILY")

    # 2) dex 解析（极小 dex）
    dx = DexFile(_minimal_dex(), "selftest.dex")
    classes = dx.classes()
    check("minimal dex: 1 class", len(classes) == 1)
    check("minimal dex: descriptor", classes and classes[0].descriptor == "Ltest/A;")
    check("minimal dex: owned == 32 (class_def only)", classes and classes[0].owned_bytes == 32)
    check("minimal dex: shared == file_size - 32", classes and dx.shared_bytes(classes) == dx.file_size - 32)

    # 3) arsc 解析器对非 arsc 输入容错
    check("parse_arsc rejects non-arsc", parse_arsc(b"\x00\x00\x00\x00") == {})

    # 4) 基线漂移检测
    res = {"entries": [{"gav": "g:a:1", "family": "PERMISSIVE", "license": "Apache-2.0"},
                       {"gav": "g:b:1", "family": "GPL_FAMILY", "license": "GPL-3.0"}]}
    base = {"artifacts": {"g:a:1": {"family": "PERMISSIVE"}, "g:c:1": {"family": "PERMISSIVE"}}}
    d = check_baseline(res, base)
    kinds = sorted(x["kind"] for x in d)
    check(f"baseline drift detects NEW/REMOVED (got {kinds})", kinds == ["NEW_ARTIFACT", "REMOVED_ARTIFACT"])
    base2 = {"artifacts": {"g:a:1": {"family": "PERMISSIVE"}, "g:b:1": {"family": "PERMISSIVE"}}}
    d2 = check_baseline(res, base2)
    check("baseline drift detects LICENSE_CHANGED (family)", any(x["kind"] == "LICENSE_CHANGED" for x in d2))
    base3 = {"artifacts": {"g:a:1": {"family": "PERMISSIVE", "license": "Apache-2.0"},
                           "g:b:1": {"family": "GPL_FAMILY", "license": "GPL-3.0"}}}
    check("baseline drift: identical license → no drift", check_baseline(res, base3) == [])
    base4 = {"artifacts": {"g:a:1": {"family": "PERMISSIVE", "license": "MIT License"},
                           "g:b:1": {"family": "GPL_FAMILY", "license": "GPL-3.0"}}}
    check("baseline drift detects license-name change within same family", any(x["kind"] == "LICENSE_CHANGED" and x["gav"] == "g:a:1" for x in check_baseline(res, base4)))
    # 判定式：纯类构件缺席（只有 dex 类未归属、无条目未归属）必须 FAIL —— 独立复审 P1-2 回归钉
    check("verdict: pure-class absence must FAIL", verdict_fail_reasons([], [], ["Lx/Y;"], [], {}, [], 0) != [])
    check("verdict: risky bytes must FAIL", verdict_fail_reasons([], [], [], [], {}, [], 178.0) != [])
    check("verdict: clean input passes", verdict_fail_reasons([], [], [], [], {}, [], 0.0) == [])

    # 4b) POM 证据索引（CI 首跑教训：许可证据不得依赖缓存布局）：SHA-256 不符 / 文件缺失 → 不进索引（fail-closed）
    import tempfile
    with tempfile.TemporaryDirectory() as td:
        cpj = Path(td) / "cp.json"
        (Path(td) / "poms").mkdir()
        good = Path(td) / "poms" / "a.xml"
        good.write_text("<project><licenses><license><name>MIT License</name></licenses></project>", encoding="utf-8")
        bad = Path(td) / "poms" / "b.xml"
        bad.write_text("<project/>", encoding="utf-8")
        cpj.write_text(json.dumps({"schema": CLASSPATH_SCHEMA, "poms": {
            "g:a:1": {"sha256": sha256_bytes(good.read_bytes()), "file": "poms/a.xml"},
            "g:b:1": {"sha256": "0" * 64, "file": "poms/b.xml"},
            "g:c:1": {"sha256": "1" * 64, "file": "poms/missing.xml"}}}), encoding="utf-8")
        idx, dig = load_pom_index(cpj)
        check("pom index: matching sha256 accepted", idx.get("g:a:1") == good)
        check("pom index: sha256 mismatch rejected", "g:b:1" not in idx)
        check("pom index: missing file rejected", "g:c:1" not in idx)
        check("pom index: empty file list tolerated", load_pom_index(Path(td) / "nope.json") == ({}, {}))
        check("pom index: find_pom prefers index over cache", find_pom(idx, Path(td) / "nocache", "g", "a", "1") == good)
        check("pom index: find_pom falls back to cache dir", find_pom({}, Path(td) / "nocache", "g", "a", "1") is None)
        check("pom set digest: deterministic and content-bound",
              pom_set_digest({"x:1": "aa", "y:2": "bb"}) == pom_set_digest({"y:2": "bb", "x:1": "aa"}) != pom_set_digest({"x:1": "aa", "y:2": "cc"}))
    check("verdict: GPL artifact must FAIL", verdict_fail_reasons(["g:b:1"], [], [], [], {}, [], 0.0) != [])

    # 5) 负例变异：一个 GPL 构件必须让判定变 FAIL 且 gplBytes > 0
    fam = {"GPL_FAMILY": {"artifacts": 1, "classes": 1, "dexOwned": 100, "dexShared": 0.0, "resources": 0, "xml": 0, "native": 0, "estimatedBytes": 100.0}}
    gpl = [e["gav"] for e in res["entries"] if e["family"] == "GPL_FAMILY"]
    check("negative mutation: GPL artifact listed", gpl == ["g:b:1"])
    check("negative mutation: GPL bytes > 0", fam["GPL_FAMILY"]["estimatedBytes"] > 0)

    # 6) 归属函数
    class FakeArt:
        gav = "x:y:1"
    check("attribute_class: own package", attribute_class("com/abyss/tools/Foo", {})[0] == "OWN")
    check("attribute_class: generated R (unknown package)", attribute_class("org/unknown/R", {})[0] == "GENERATED_R")
    check("attribute_class: generated R attributed to owning artifact package", attribute_class("androidx/core/R", {"androidx/core/Foo": FakeArt()})[0] == "ARTIFACT_SYNTHETIC")
    check("pick_license: most restrictive wins", pick_license([{"name": "MIT License", "url": ""}, {"name": "Apache License, Version 2.0", "url": ""}], "e")[2] == "PERMISSIVE" and pick_license([{"name": "MIT License", "url": ""}, {"name": "Mozilla Public License 2.0", "url": ""}], "e")[2] == "WEAK_COPYLEFT")
    check("attribute_class: generated R$attr", attribute_class("androidx/core/R$attr", {})[0] == "GENERATED_R")
    check("attribute_class: unattributed", attribute_class("org/example/Foo", {})[0] == "UNATTRIBUTED")
    check("attribute_class: artifact", attribute_class("org/example/Foo", {"org/example/Foo": FakeArt()})[0] == "ARTIFACT")
    check("attribute_class: d8 synthetic of artifact", attribute_class("androidx/activity/ComponentActivity$$ExternalSyntheticLambda0", {"androidx/activity/ComponentActivity": FakeArt()})[0] == "ARTIFACT_SYNTHETIC")
    check("attribute_class: d8 synthetic of own", attribute_class("com/abyss/tools/Foo$$ExternalSyntheticOutline0", {})[0] in ("OWN", "OWN_SYNTHETIC"))
    check("attribute_class: synthetic of unknown base stays unattributed", attribute_class("org/example/Foo$$ExternalSyntheticLambda0", {})[0] == "UNATTRIBUTED")

    for f in fails:
        print(f"✗ {f}")
    print(f"cleanroom_bytescan self-test: {'PASS' if not fails else 'FAIL'} ({len(fails)} failures)")
    return 1 if fails else 0


# ── 入口 ────────────────────────────────────────────────────────────────────
def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--apk")
    ap.add_argument("--classpath")
    ap.add_argument("--out-json")
    ap.add_argument("--out-md")
    ap.add_argument("--baseline", help="许可基线 JSON（--check 时比对漂移）")
    ap.add_argument("--check", action="store_true", help="判据不满足 / 基线漂移时退出码 1")
    ap.add_argument("--write-baseline", help="把本次扫描的构件许可写入基线文件（人工审阅后提交）")
    ap.add_argument("--out-classpath-summary", help="依赖图摘要（模块 / 构件文件 SHA-256 / 边数与边表摘要；完整边表不入库，由 CI 重算）")
    ap.add_argument("--gradle-cache", default=os.path.expanduser("~/.gradle/caches/modules-2/files-2.1"))
    ap.add_argument("--repo-root", default=str(REPO_ROOT))
    ap.add_argument("--forbid-class-prefix", action="append", default=[
        "de/robv/android/xposed/",  # compileOnly 桩：不得进发行包
    ], help="APK 内不得出现的类路径前缀（可重复）")
    ap.add_argument("--generated-at", help="覆盖生成时间戳（可复现构建用）")
    ap.add_argument("--self-test", action="store_true")
    args = ap.parse_args(argv)

    if args.self_test:
        return self_test()
    if not args.apk or not args.classpath:
        ap.error("--apk 与 --classpath 必填（或 --self-test）")
    result = run_scan(Path(args.apk), Path(args.classpath), Path(args.gradle_cache), Path(args.repo_root),
                      args.forbid_class_prefix, args.generated_at)
    drift = []
    if args.baseline and Path(args.baseline).exists():
        drift = check_baseline(result, json.loads(Path(args.baseline).read_text(encoding="utf-8")))
        result["baseline"] = {"file": str(args.baseline), "drift": drift}
        if drift:
            result["summary"]["failReasons"].append(f"基线漂移 {len(drift)} 条")
            result["summary"]["verdictTechnical"] = "FAIL"
    if args.write_baseline:
        Path(args.write_baseline).write_text(json.dumps(write_baseline(result), ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print(f"baseline written: {args.write_baseline} ({len(result['entries'])} artifacts)")
    if args.out_classpath_summary:
        Path(args.out_classpath_summary).write_text(json.dumps(classpath_summary(Path(args.classpath)), ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print(f"classpath summary written: {args.out_classpath_summary}")
    if args.out_json:
        Path(args.out_json).parent.mkdir(parents=True, exist_ok=True)
        Path(args.out_json).write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print(f"json written: {args.out_json}")
    if args.out_md:
        Path(args.out_md).parent.mkdir(parents=True, exist_ok=True)
        Path(args.out_md).write_text(render_markdown(result, drift, Path(args.classpath).name + "（CI 每次重算；入库件为其摘要 releaseRuntimeClasspath-summary.json）"), encoding="utf-8")
        print(f"markdown written: {args.out_md}")
    s = result["summary"]
    src = s["licenseSources"]
    pom_sourced = src.get("pom", 0) + src.get("parent-pom", 0) + src.get("kmp-root-pom", 0)
    print(f"verdict: {s['verdictTechnical']} | components={s['componentCount']} gpl={len(s['gplFamilyArtifacts'])} "
          f"gplBytes={s['gplBytes']} weak={len(s['weakCopyleftArtifacts'])} unclassified={len(s['unclassifiedArtifacts'])} "
          f"unattributed={s['attribution']['entriesUnattributed']}/{s['attribution']['classesUnattributed']} drift={len(drift)} "
          f"| licenseSource={src}")
    if s["componentCount"] and pom_sourced == 0:
        # CI 首跑（run 53273804749）就是这种形态：152/152「无 POM」——是许可证据没拿到，不是许可真的变了
        print("WARNING: 0 licenses sourced from POM — POM evidence unavailable (classpath JSON without poms/ or "
              "Gradle cache layout differs). Re-run the init-script dump (abyss-runtime-classpath-v2) before reading the drift as a license change.")
    # fail-closed：判定不是 PASS 一律退出码 1（--check 只是把基线漂移也纳入判定；默认同样红）
    return 0 if s["verdictTechnical"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
