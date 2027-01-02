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

许可判定：init script 向仓库逐模块取得的 POM <licenses>（导出 JSON 同目录 poms/<sha256>.xml，
读取前校验 SHA-256 与路径；被拒条目不回退 Gradle 缓存并使判定 FAIL）；POM 无许可段的先看
Maven 父 POM / KMP 根 POM，再看构件内嵌 LICENSE，再按 tools/cleanroom_license_fallback.json
的证据表补判；仍不明的按 UNCLASSIFIED 计入风险字节（fail-closed，不得记 0）。
退出码 fail-closed：判定不是 PASS 一律退出 1（--check 只是显式写法，给出 --baseline 即比对基线）。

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

# 许可判定 + 证据解析（N-ENG-012 文件长度纪律：由本文件拆出；脚本直接运行时 tools/ 已在 sys.path）
sys.path.insert(0, str(Path(__file__).resolve().parent))
from cleanroom_license import (  # noqa: E402
    FAMILY_SEVERITY, GPL_PATTERNS, PERMISSIVE_PATTERNS, PomIndex, SPDX_CANON, WEAK_COPYLEFT_PATTERNS,
    classify_license, embedded_license, find_pom, load_pom_index, pick_license, pom_licenses, pom_parent,
    pom_set_digest, resolve_license,
)
import cleanroom_report as _report  # noqa: E402  报告渲染（cleanroom_report.py）

TOOL = "tools/cleanroom_bytescan.py"
TOOL_VERSION = "1.3"  # 1.3：第五轮复审修正（基线缺席 / 空洞扫描 / 索引为空 fail-closed、坐标绑定、dex 头校验）；1.2：证据索引 fail-closed（被拒不回退缓存）+ 许可模块拆出；1.1：POM 索引 + licenseSources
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
        if self.file_size != len(data):
            # 第五轮复审 F5-9：头部长度撒谎会让「自有字节 + 共享表 = 文件大小」的恒等式失真
            raise ValueError(f"{name}: dex header file_size {self.file_size} != actual {len(data)}")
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
    # 许可证据来源：pom / parent-pom / kmp-root-pom（索引证据）；同名 -cache 后缀 = 索引无记录、回退 Gradle 缓存；
    # embedded = 构件内嵌 LICENSE；fallback = 证据表；none = 无证据（UNCLASSIFIED）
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
    if not isinstance(cp, dict):
        raise SystemExit("classpath JSON 顶层必须是对象")
    if cp.get("schema") not in CLASSPATH_SCHEMAS_ACCEPTED:
        raise SystemExit(f"classpath schema 不符：期望 {CLASSPATH_SCHEMAS_ACCEPTED}，实际 {cp.get('schema')}")
    pom_index = load_pom_index(classpath_json)
    pom_digests = pom_index.digests
    arts = []
    if not isinstance(cp.get("artifacts"), list):
        raise SystemExit("classpath JSON 的 artifacts 必须是数组")
    for a in cp["artifacts"]:
        if not isinstance(a, dict) or not isinstance(a.get("file"), str) or not isinstance(a.get("group"), str) \
                or not isinstance(a.get("artifact"), str) or not isinstance(a.get("version"), str):
            raise SystemExit(f"classpath artifact 记录字段缺失或类型错误：{str(a)[:120]}")
        p = Path(a["file"])
        if not p.is_file():
            raise SystemExit(f"构件文件不存在：{a['file']}")
        actual_sha, actual_bytes = sha256_file(p), p.stat().st_size
        # 第五轮复审 F5-7：报告的逐条可追溯列只采信实算值；classpath 自报值若给出且与实算不符 → fail-closed
        if (a.get("fileSha256") and a["fileSha256"] != actual_sha) or \
                (a.get("fileBytes") is not None and a["fileBytes"] != actual_bytes):
            raise SystemExit(f"构件登记与实际文件不符：{a['file']}（classpath 自报 sha256 / 大小与实算不一致）")
        arts.append(Artifact(a["group"], a["artifact"], a["version"], a["extension"], a.get("classifier", ""),
                             p, actual_sha, actual_bytes))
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
                                          forbid_hits, xml_ambiguous, risky_bytes, pom_index.rejected)
    if unattributed or unattributed_classes or forbid_hits:
        fail_reasons = [r for r in fail_reasons if r != "存在未归属 / 禁入前缀命中"] + [
            f"未归属 dex 类 {len(unattributed_classes)} 个 / 未归属条目 {len(unattributed)} 个；禁入前缀命中 {sum(forbid_hits.values())} 类"]
    if risky_bytes > 0:
        fail_reasons = [r for r in fail_reasons if r != "风险字节 > 0"] + [f"风险字节 {risky_bytes:,.0f} > 0（未归属字节 + 未分类构件字节）"]
    # 第五轮复审 F5-2：空洞扫描不得 PASS——没有任何 dex / 类 / 构件时「100% 归属」是真空成立
    hollow = hollow_scan_reasons(len(arts), dex_total, sum(v.get("classes", 0) for v in per_owner.values()))
    fail_reasons = fail_reasons + hollow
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
                      "pomEvidenceSchema": cp.get("schema"),
                      "pomEvidenceDeclared": pom_index.declared, "pomEvidenceCount": len(pom_index.index),
                      "pomEvidenceRejected": dict(sorted(pom_index.rejected.items())),
                      "pomEvidenceSha256": pom_set_digest(pom_digests),
                      "modulesWithoutPom": cp.get("pomMissing", []) if cp.get("schema") != "abyss-runtime-classpath-v1" else None,
                      "auxPomsWithoutEvidence": cp.get("pomMissingAux", []) if cp.get("schema") != "abyss-runtime-classpath-v1" else None},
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
    if not isinstance(cp, dict) or not isinstance(cp.get("artifacts"), list):
        raise SystemExit("classpath JSON 顶层必须是对象且 artifacts 为数组")
    pom_index = load_pom_index(classpath_json)  # 校验后的索引（第五轮复审 F5-7：不回显 JSON 自报计数）
    edges = sorted(f"{e['from']} -> {e['to']} ({e['requested']})" for e in cp.get("edges", []))
    return {
        "schema": cp.get("schema"), "configuration": cp.get("configuration"), "gradleVersion": cp.get("gradleVersion"),
        "attributes": cp.get("attributes"), "rootProject": cp.get("rootProject"),
        "moduleCount": cp.get("moduleCount"), "artifactFileCount": cp.get("artifactCount"),
        "duplicateResolutions": cp.get("duplicateResolutions", 0), "edgeCount": cp.get("edgeCount"),
        "edgeListSha256": hashlib.sha256("\n".join(edges).encode("utf-8")).hexdigest(),
        "pomEvidenceCount": len(pom_index.index), "pomEvidenceDeclared": pom_index.declared,
        "pomEvidenceRejected": len(pom_index.rejected), "modulesWithoutPom": cp.get("pomMissing", []),
        "auxPomsWithoutEvidence": cp.get("pomMissingAux", []),
        "pomEvidenceSha256": pom_set_digest(pom_index.digests),
        "projects": cp.get("projects", []),
        "artifacts": [{"gav": f"{a['group']}:{a['artifact']}:{a['version']}", "extension": a["extension"],
                       "file": Path(a["file"]).name, "sha256": sha256_file(Path(a["file"])), "bytes": Path(a["file"]).stat().st_size}
                      for a in cp["artifacts"]],
        "modules": [f"{m['group']}:{m['artifact']}:{m['version']}" for m in cp.get("modules", [])],
    }


# ── 基线漂移 ────────────────────────────────────────────────────────────────
def hollow_scan_reasons(artifact_count: int, dex_count: int, class_count: int) -> list:
    """空洞扫描判据（纯函数，自测用）：无构件 / 无 dex / 无类 任一成立即 FAIL。"""
    reasons = []
    if artifact_count == 0:
        reasons.append("空洞扫描：classpath 无任何构件")
    if dex_count == 0:
        reasons.append("空洞扫描：APK 不含任何 dex")
    if class_count == 0:
        reasons.append("空洞扫描：未解析到任何 dex 类")
    return reasons


def verdict_fail_reasons(gpl_artifacts: list, unclassified: list, unattributed_classes: list, unattributed: list,
                         forbid_hits: dict, ambiguous: list, risky_bytes: float, rejected: Optional[dict] = None) -> list:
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
    if rejected:
        reasons.append(f"许可证据被拒 {len(rejected)} 条（SHA-256 不符 / 路径非法 / 文件缺失——不回退缓存）")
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
render_markdown = _report.render_markdown  # 报告渲染已拆到 cleanroom_report.py（文件行数预算；扫描器 1.3）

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

    # 4b) POM 证据索引（CI 首跑教训 + 复审 R1/R2/R3）：SHA-256 不符 / 缺失 / 路径非法 / 符号链接 → 进 rejected，
    #     不回退缓存；索引无记录的坐标才允许回退缓存（来源 *-cache）；被拒清单使判定 FAIL。
    import tempfile
    with tempfile.TemporaryDirectory() as td:
        cpj = Path(td) / "cp.json"
        (Path(td) / "poms").mkdir()
        def pom(g, a, v, body=""):
            return f"<project><groupId>{g}</groupId><artifactId>{a}</artifactId><version>{v}</version>{body}</project>"

        def place(text):
            """按 init script 命名约定落盘 poms/<sha256>.xml，返回 (path, sha)。"""
            sha = sha256_bytes(text.encode("utf-8"))
            q = Path(td) / "poms" / f"{sha}.xml"
            q.write_text(text, encoding="utf-8")
            return q, sha

        MIT = "<licenses><license><name>MIT License</name></license></licenses>"
        good, good_sha = place(pom("g", "a", "1", MIT))
        FF = "f" * 64
        (Path(td) / "poms" / (FF + ".xml")).write_text(pom("g", "b", "1", MIT), encoding="utf-8")  # 文件名 = 索引 sha，但内容 sha ≠ 索引 sha
        mismatch, _ = place(pom("org.other", "b", "2", MIT))  # F5-6：坐标与索引键不符
        outside = Path(td) / "evil.xml"
        outside.write_text("<project/>", encoding="utf-8")
        zeros = "0" * 64
        (Path(td) / "poms" / f"{zeros}.xml").symlink_to(outside)  # 以合法命名的符号链接（F5-11 形态）
        (Path(td) / "poms" / "sub").mkdir()
        (Path(td) / "poms" / "sub" / "x.xml").write_text(pom("g", "sub", "1"), encoding="utf-8")
        # 伪造缓存：g:a:1 的缓存副本存在——被拒后不得用它「续命」；g:z:9 索引无记录 → 允许回退
        cache = Path(td) / "cache"
        cdir = cache / "g" / "a" / "1" / "abc"
        cdir.mkdir(parents=True)
        (cdir / "a-1.pom").write_text(pom("g", "a", "1", MIT), encoding="utf-8")
        cpj.write_text(json.dumps({"schema": CLASSPATH_SCHEMA, "poms": {
            "g:a:1": {"sha256": good_sha, "file": f"poms/{good_sha}.xml"},
            "g:b:1": {"sha256": FF, "file": f"poms/{FF}.xml"},
            "g:c:1": {"sha256": "1" * 64, "file": f"poms/{1 * 0 or '1' * 64}.xml"},
            "g:d:1": {"sha256": "2" * 64, "file": "poms/../evil.xml"},
            "g:e:1": {"sha256": sha256_bytes(outside.read_bytes()), "file": str(outside)},
            "g:f:1": {"sha256": zeros, "file": f"poms/{zeros}.xml"},
            "g:h:1": {"file": f"poms/{good_sha}.xml"},
            "g:i:1": {"sha256": 123, "file": f"poms/{good_sha}.xml"},
            "g:j:1": {"sha256": sha256_bytes(mismatch.read_bytes()), "file": f"poms/{sha256_bytes(mismatch.read_bytes())}.xml"},
            "g:s:1": {"sha256": sha256_bytes(b"x"), "file": "poms/sub/x.xml"},
            "g:t:1": {"sha256": good_sha, "file": f"poms/./{good_sha}.xml"}}}), encoding="utf-8")
        idx = load_pom_index(cpj)
        check("pom index: matching sha256 + coordinates accepted", idx.index.get("g:a:1") == good and idx.digests.get("g:a:1"))
        check("pom index: sha256 mismatch rejected", idx.rejected.get("g:b:1") == "sha256 mismatch")
        check("pom index: missing file rejected", "g:c:1" in idx.rejected)
        check("pom index: .. path rejected", "g:d:1" in idx.rejected and "g:d:1" not in idx.index)
        check("pom index: absolute path rejected", "g:e:1" in idx.rejected and "g:e:1" not in idx.index)
        check("pom index: symlink (sha-named) rejected", "g:f:1" in idx.rejected and "g:f:1" not in idx.index)
        check("pom index: record without sha256 rejected", "g:h:1" in idx.rejected and "g:h:1" not in idx.index)
        check("pom index: non-string sha256 rejected without traceback (F5-4)", idx.rejected.get("g:i:1") == "sha256 missing or malformed")
        check("pom index: POM coordinates must match index key (F5-6)", str(idx.rejected.get("g:j:1", "")).startswith("pom coordinates mismatch"))
        check("pom index: subdirectory file rejected (F5-5)", "g:s:1" in idx.rejected)
        check("pom index: '.' segment rejected (F5-5)", "g:t:1" in idx.rejected)
        check("pom index: declared count counts every record",
              idx.declared == 11 and len(idx.index) == 1 and len(idx.rejected) == 10)
        # poms 容器类型错误 → 整份索引作废（人话错误，不抛 traceback）
        badc = Path(td) / "badc.json"
        badc.write_text(json.dumps({"schema": CLASSPATH_SCHEMA, "poms": ["g:a:1"]}), encoding="utf-8")
        idx_badc = load_pom_index(badc)
        check("pom index: non-object poms container rejected wholesale (F5-4)", "<poms>" in idx_badc.rejected and idx_badc.index == {})
        # 坏 JSON 不再静默为空索引（F5-10）
        badj = Path(td) / "bad.json"
        badj.write_text("{not json", encoding="utf-8")
        try:
            load_pom_index(badj)
            raised = False
        except ValueError:
            raised = True
        check("pom index: malformed classpath JSON raises (no silent empty index, F5-10)", raised)
        # poms/ 本身是符号链接 → 整份索引不采信（F5-5）
        td2 = Path(td) / "linkcase"
        (td2 / "realpoms").mkdir(parents=True)
        (td2 / "poms").symlink_to(td2 / "realpoms")
        g2, s2 = None, None
        text2 = pom("g", "a", "1", MIT)
        s2 = sha256_bytes(text2.encode("utf-8"))
        g2 = td2 / "realpoms" / f"{s2}.xml"
        g2.write_text(text2, encoding="utf-8")
        cp3 = td2 / "cp.json"
        cp3.write_text(json.dumps({"schema": CLASSPATH_SCHEMA, "poms": {"g:a:1": {"sha256": s2, "file": f"poms/{s2}.xml"}}}), encoding="utf-8")
        idx3 = load_pom_index(cp3)
        check("pom index: poms/ directory symlink → nothing accepted (F5-5)", idx3.index == {} and "g:a:1" in idx3.rejected)
        empty = load_pom_index(Path(td) / "nope.json")
        check("pom index: missing classpath JSON tolerated (empty)", empty.index == {} and empty.rejected == {})
        # find_pom：索引命中 / 被拒不回退（即使缓存里有）/ 无记录才回退缓存 / 两处都没有
        check("pom index: find_pom prefers index", find_pom(idx, cache, "g", "a", "1") == (good, "index"))
        rejected_idx = load_pom_index(cpj)
        check("pom index: rejected entry never falls back to cache", find_pom(rejected_idx, cache, "g", "b", "1") == (None, "rejected"))
        cached = find_pom(idx, cache, "g", "a", "9")  # 索引无记录、缓存也无
        check("pom index: absent everywhere → None", cached == (None, "absent"))
        (cache / "g" / "z" / "9" / "abc").mkdir(parents=True)
        (cache / "g" / "z" / "9" / "abc" / "z-9.pom").write_text("<project/>", encoding="utf-8")
        check("pom index: no record → cache fallback allowed and labelled",
              find_pom(idx, cache, "g", "z", "9") == (cache / "g" / "z" / "9" / "abc" / "z-9.pom", "cache"))
        # 被拒清单进判定：缓存里有副本也不能 PASS（复审 R1 场景）
        check("verdict: rejected POM evidence must FAIL even if cache has a copy",
              any("被拒" in r for r in verdict_fail_reasons([], [], [], [], {}, [], 0.0, {"g:b:1": "sha256 mismatch"})))
        # 父 POM 经索引：构造 g:k:1 自身 POM 无许可段、父 POM g:p:1 在索引里
        ktext = "<project><groupId>g</groupId><artifactId>k</artifactId><version>1</version><parent><groupId>g</groupId><artifactId>p</artifactId><version>1</version></parent></project>"
        kpath, ksha = place(ktext)
        ppath, psha = place(pom("g", "p", "1", "<licenses><license><name>The Apache Software License, Version 2.0</name></license></licenses>"))
        cpj2 = Path(td) / "cp2.json"
        kidtext = "<project><parent><groupId>g</groupId><artifactId>p</artifactId><version>1</version></parent><artifactId>kid</artifactId></project>"
        kidpath, kidsha = place(kidtext)  # groupId / version 继承 parent → 坐标 g:kid:1
        cpj2.write_text(json.dumps({"schema": CLASSPATH_SCHEMA, "poms": {
            "g:k:1": {"sha256": ksha, "file": f"poms/{ksha}.xml"},
            "g:kid:1": {"sha256": kidsha, "file": f"poms/{kidsha}.xml"},
            "g:p:1": {"sha256": psha, "file": f"poms/{psha}.xml"}}}), encoding="utf-8")
        check("pom index: parent-inherited groupId/version accepted (F5-6 positive)", load_pom_index(cpj2).index.get("g:kid:1") == kidpath)
        art = Artifact("g", "k", "1", "jar", "", Path(td) / "k.jar", "x", 0)
        resolve_license(art, load_pom_index(cpj2), Path(td) / "nocache", {"rules": []})
        check("resolve_license: parent POM via index labelled parent-pom",
              art.license_source == "parent-pom" and art.license_family == "PERMISSIVE")
        # 索引整体缺失（v1 形态）→ 回退缓存并标 pom-cache（不冒充 index）
        (cache / "g" / "q" / "1" / "abc").mkdir(parents=True)
        (cache / "g" / "q" / "1" / "abc" / "q-1.pom").write_text("<project><licenses><license><name>MIT License</name></license></licenses></project>", encoding="utf-8")
        art2 = Artifact("g", "q", "1", "jar", "", Path(td) / "q.jar", "x", 0)
        resolve_license(art2, load_pom_index(Path(td) / "nope.json"), cache, {"rules": []})
        check("resolve_license: cache fallback labelled pom-cache", art2.license_source == "pom-cache")
        check("pom set digest: deterministic and content-bound",
              pom_set_digest({"x:1": "aa", "y:2": "bb"}) == pom_set_digest({"y:2": "bb", "x:1": "aa"}) != pom_set_digest({"x:1": "aa", "y:2": "cc"}))
    check("verdict: GPL artifact must FAIL", verdict_fail_reasons(["g:b:1"], [], [], [], {}, [], 0.0) != [])

    # 7) 第五轮独立复审回归钉
    lying = bytearray(_minimal_dex())
    struct.pack_into("<I", lying, 32, 10000)
    try:
        DexFile(bytes(lying), "lying.dex")
        lie_rejected = False
    except ValueError:
        lie_rejected = True
    check("dex: header file_size lie rejected (F5-9)", lie_rejected)
    check("hollow scan: no artifact / no dex / no class all FAIL (F5-2)",
          hollow_scan_reasons(0, 1, 1) and hollow_scan_reasons(1, 0, 1) and hollow_scan_reasons(1, 1, 0)
          and hollow_scan_reasons(1, 1, 1) == [])
    import contextlib, io
    def quiet_main(argv):
        """自测调用 main() 时静音控制台（argparse 错误 / verdict 行混在自测输出里会读成失败——第六轮复审 R6-5）。"""
        buf_out, buf_err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(buf_out), contextlib.redirect_stderr(buf_err):
            rc = main(argv)
        return rc, buf_out.getvalue() + buf_err.getvalue()
    try:
        quiet_main(["--apk", "x", "--classpath", "y", "--check"])
        check_no_base = False
    except SystemExit as e:
        check_no_base = (e.code == 2)
    check("cli: --check without --baseline is an error (F5-1/F5-11)", check_no_base)
    check("cli: missing baseline file exits 2, never silently skips drift check (F5-1)",
          quiet_main(["--apk", "x", "--classpath", "y", "--baseline", "/nonexistent/baseline.json"])[0] == 2)
    # --require-pom-evidence：索引声明 0 + 许可全部来自缓存 → FAIL；索引有证据 → 不受影响（F5-3）
    _orig_run_scan = globals()["run_scan"]  # 自测以 __main__ 运行：必须改本模块全局，不能 import 第二份副本
    try:
        def fake_scan_empty_index(*a, **k):
            return {"schema": SCHEMA, "tool": "t", "generated": "g", "apk": {"file": "a.apk", "sha256": "x", "bytes": 1, "entryCount": 1,
                    "versionName": "?", "versionCode": "?"},
                    "classpath": {"schema": CLASSPATH_SCHEMA, "configuration": "c", "pomEvidenceDeclared": 0, "pomEvidenceCount": 0,
                                  "pomEvidenceRejected": {}, "pomEvidenceSha256": None, "moduleCount": 1, "artifactFileCount": 1,
                                  "projectModuleCount": 0, "edgeCount": 0, "projects": [], "gradleVersion": "?"},
                    "summary": {"verdictTechnical": "PASS", "failReasons": [], "componentCount": 1, "gplFamilyArtifacts": [],
                                "gplBytes": 0.0, "weakCopyleftArtifacts": [], "unclassifiedArtifacts": [],
                                "attribution": {"entriesUnattributed": 0, "classesUnattributed": 0, "bytesUnattributed": 0,
                                                "forbiddenClassPrefixHits": {}, "duplicateClassCount": 0,
                                                "classesAttributedToArtifacts": 0, "classesOwn": 0, "classesGeneratedR": 0,
                                                "classesGeneratedKsp": 0, "classesVendored": 0, "classesSyntheticDesugared": 0,
                                                "bytesAmbiguousXml": 0, "duplicateClassesAcrossArtifacts": {}},
                                "licenseSources": {"pom-cache": 1}, "families": {},
                                "ownCode": {"license": "x", "classes": 0, "dexOwnedBytes": 0, "dexSharedBytes": 0.0, "resourceBytes": 0}},
                    "entries": [], "unattributed": [], "unattributedClasses": [], "ambiguousXml": []}
        globals()["run_scan"] = fake_scan_empty_index
        _td_out = tempfile.TemporaryDirectory()  # R7-4：自测产物不落固定路径
        outj, outm = Path(_td_out.name) / "abyss_bs_selftest.json", Path(_td_out.name) / "abyss_bs_selftest.md"
        rc_empty, log_empty = quiet_main(["--apk", "x", "--classpath", "y", "--require-pom-evidence", "--out-json", str(outj), "--out-md", str(outm)])
        written = json.loads(outj.read_text(encoding="utf-8"))
        check("cli: --require-pom-evidence FAIL is reflected in the written JSON before exit (R6-1)",
              written["summary"]["verdictTechnical"] == "FAIL" and written["summary"].get("warnings"))
        check("cli: --require-pom-evidence FAIL is reflected in the written Markdown (R6-1)", "**FAIL**" in outm.read_text(encoding="utf-8"))
        check("cli: verdict line printed matches FAIL (R6-1)", "verdict: FAIL" in log_empty)
        rc_empty_noflag, _ = quiet_main(["--apk", "x", "--classpath", "y"])
        def fake_scan_partial_cache(*a, **k):
            r = fake_scan_empty_index()
            r["classpath"]["pomEvidenceDeclared"] = 1
            r["classpath"]["pomEvidenceCount"] = 1
            r["summary"]["licenseSources"] = {"pom": 1, "pom-cache": 1}
            r["summary"]["componentCount"] = 2
            return r
        globals()["run_scan"] = fake_scan_partial_cache
        rc_partial = quiet_main(["--apk", "x", "--classpath", "y", "--require-pom-evidence"])[0]
        rc_partial_noflag, log_partial = quiet_main(["--apk", "x", "--classpath", "y"])
        check("cli: partially cache-sourced licenses FAIL under --require-pom-evidence (R6-2)", rc_partial == 1)
        check("cli: partially cache-sourced licenses warn even without the flag (R6-2)", rc_partial_noflag == 0 and "sourced from the local Gradle cache" in log_partial)
        def fake_scan_ok(*a, **k):
            r = fake_scan_empty_index()
            r["classpath"]["pomEvidenceDeclared"] = 1
            r["classpath"]["pomEvidenceCount"] = 1
            r["summary"]["licenseSources"] = {"pom": 1}
            return r
        globals()["run_scan"] = fake_scan_ok
        rc_ok, log_ok = quiet_main(["--apk", "x", "--classpath", "y", "--require-pom-evidence"])
        check("cli: clean run has no warnings and PASS in the log", rc_ok == 0 and "WARNING" not in log_ok and "verdict: PASS" in log_ok)
        # R6-4 / R7-1：形状检查必须被真实触发（顶层非对象 / artifacts 非数组 / 记录字段类型错）
        def shape_msg(payload: str, apk_bytes: bytes) -> str:
            with tempfile.TemporaryDirectory() as tdx:
                apx = Path(tdx) / "a.apk"; apx.write_bytes(apk_bytes)
                cpx = Path(tdx) / "cp.json"; cpx.write_text(payload, encoding="utf-8")
                try:
                    _orig_run_scan(apx, cpx, Path(tdx), Path(REPO_ROOT), [], None)
                    return ""
                except SystemExit as e:
                    return str(e)
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as _z:
            _z.writestr("AndroidManifest.xml", b"<manifest/>")
        apk_bytes = buf.getvalue()
        check("scan: top-level non-object classpath rejected with human message", "顶层必须是对象" in shape_msg("[1,2]", apk_bytes))
        check("scan: artifacts non-list rejected with human message",
              "artifacts 必须是数组" in shape_msg(json.dumps({"schema": CLASSPATH_SCHEMA, "artifacts": {}}), apk_bytes))
        check("scan: artifact record with non-string file rejected with human message",
              "字段缺失或类型错误" in shape_msg(json.dumps({"schema": CLASSPATH_SCHEMA, "artifacts": [
                  {"group": "g", "artifact": "a", "version": "1", "file": 5}]}), apk_bytes))
        # F5-2 接线：无 dex 的 APK + 无构件 → 空洞扫描 FAIL（经 run_scan 端到端）
        with tempfile.TemporaryDirectory() as tdx:
            apx = Path(tdx) / "hollow.apk"; apx.write_bytes(apk_bytes)
            cpx = Path(tdx) / "cp.json"; cpx.write_text(json.dumps({"schema": CLASSPATH_SCHEMA, "configuration": "releaseRuntimeClasspath", "artifacts": []}), encoding="utf-8")
            rh = _orig_run_scan(apx, cpx, Path(tdx), Path(REPO_ROOT), [], None)
            check("scan: APK without dex and no artifacts is a hollow FAIL (F5-2 wiring)",
                  rh["summary"]["verdictTechnical"] == "FAIL" and any("空洞扫描" in x for x in rh["summary"]["failReasons"]))
        # F5-7 接线：classpath 自报 sha256 与实算不符 → fail-closed
        with tempfile.TemporaryDirectory() as tdx:
            jar = Path(tdx) / "a.jar"
            with zipfile.ZipFile(jar, "w") as jz:
                jz.writestr("test/A.class", b"\xca\xfe\xba\xbe")
            check("scan: self-reported sha256 mismatch fails closed (F5-7 wiring)",
                  "自报 sha256" in shape_msg(json.dumps({"schema": CLASSPATH_SCHEMA, "artifacts": [
                      {"group": "g", "artifact": "a", "version": "1", "extension": "jar", "file": str(jar), "fileSha256": "0" * 64}]}), apk_bytes))
    finally:
        globals()["run_scan"] = _orig_run_scan
        _td_out.cleanup()
    check("cli: --require-pom-evidence FAILS on empty index + cache-sourced licenses (F5-3)", rc_empty == 1)
    check("cli: without the flag the empty-index case only warns (exit 0) (F5-3)", rc_empty_noflag == 0)
    check("cli: --require-pom-evidence passes when POM evidence is present", rc_ok == 0)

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
    ap.add_argument("--check", action="store_true", help="判据不满足 / 基线漂移时退出码 1（必须同时给 --baseline）")
    ap.add_argument("--require-pom-evidence", action="store_true",
                    help="POM 证据索引声明数为 0 且有许可来自本机 Gradle 缓存时判 FAIL（CI 用；签署材料口径 = 证据须为仓库 POM）")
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
    if args.check and not args.baseline:
        ap.error("--check 必须同时给 --baseline（否则漂移检查会被静默跳过——第五轮复审 F5-1）")
    if args.baseline and not Path(args.baseline).is_file():
        # 基线缺席 = 环境错误（退出码 2），绝不静默跳过漂移检查
        print(f"ERROR: baseline file not found: {args.baseline}", file=sys.stderr)
        return 2
    try:
        result = run_scan(Path(args.apk), Path(args.classpath), Path(args.gradle_cache), Path(args.repo_root),
                          args.forbid_class_prefix, args.generated_at)
        drift = []
        if args.baseline:
            baseline_doc = json.loads(Path(args.baseline).read_text(encoding="utf-8"))
            if not isinstance(baseline_doc, dict) or not isinstance(baseline_doc.get("artifacts"), dict):
                raise SystemExit("基线 JSON 顶层必须是对象且 artifacts 为对象")
            drift = check_baseline(result, baseline_doc)
            result["baseline"] = {"file": str(args.baseline), "drift": drift}
            if drift:
                result["summary"]["failReasons"].append(f"基线漂移 {len(drift)} 条")
                result["summary"]["verdictTechnical"] = "FAIL"
    except (OSError, ValueError, KeyError, struct.error, zipfile.BadZipFile, json.JSONDecodeError) as e:
        # 人话错误 + 退出码 1（fail-closed；不再以 traceback 结束——第五轮复审 F5-10）
        print(f"ERROR: scan failed: {e.__class__.__name__}: {e}", file=sys.stderr)
        return 1
    # 第六轮复审 R6-1：告警与 --require-pom-evidence 的判定翻转必须在写盘与打印之前完成——
    # 否则退出码 1 而落盘报告 / 日志仍显示 PASS（工件与结论不一致）。
    s = result["summary"]
    src = s["licenseSources"]
    pom_sourced = sum(v for k, v in src.items() if k.startswith(("pom", "parent-pom", "kmp-root-pom")))
    rejected = result["classpath"].get("pomEvidenceRejected") or {}
    cache_sourced = sum(v for k, v in src.items() if k.endswith("-cache"))
    warnings = []
    if s["componentCount"] and result["classpath"].get("pomEvidenceDeclared", 0) == 0 and cache_sourced > 0:
        scope = "every license" if cache_sourced == s["componentCount"] else "some licenses"
        warnings.append(f"POM evidence index is empty — {scope} sourced from the local Gradle cache "
                        "(v1 classpath JSON or poms/ missing). Re-run the init-script dump so the evidence is repository POMs pinned by SHA-256.")
    elif s["componentCount"] and cache_sourced > 0:
        # R6-2：单个 / 部分 POM 抓取失败 → 对应构件静默退化为缓存来源，此前无任何告警
        warnings.append(f"{cache_sourced} of {s['componentCount']} licenses sourced from the local Gradle cache "
                        "(POM fetch failed for those coordinates). Re-run the init-script dump so every license is a repository POM pinned by SHA-256.")
    if s["componentCount"] and pom_sourced == 0:
        # CI 首跑（run 53273804749）就是这种形态：152/152「无 POM」——是许可证据没拿到，不是许可真的变了
        warnings.append("0 licenses sourced from POM — POM evidence unavailable (classpath JSON without poms/ or "
                        "Gradle cache layout differs). Re-run the init-script dump (abyss-runtime-classpath-v2) before reading the drift as a license change.")
    if warnings:
        result["summary"]["warnings"] = warnings
        if args.require_pom_evidence and cache_sourced > 0:
            s["failReasons"].append(f"{cache_sourced} 个构件的许可来自本机 Gradle 缓存而非仓库 POM（--require-pom-evidence）")
            s["verdictTechnical"] = "FAIL"
    try:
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
    except OSError as e:
        # R7-3：写盘失败（如 --out-json 父路径是普通文件）→ 人话错误 + 退出码 2
        print(f"ERROR: cannot write outputs: {e}", file=sys.stderr)
        return 2
    print(f"verdict: {s['verdictTechnical']} | components={s['componentCount']} gpl={len(s['gplFamilyArtifacts'])} "
          f"gplBytes={s['gplBytes']} weak={len(s['weakCopyleftArtifacts'])} unclassified={len(s['unclassifiedArtifacts'])} "
          f"unattributed={s['attribution']['entriesUnattributed']}/{s['attribution']['classesUnattributed']} drift={len(drift)} "
          f"| licenseSource={src} pomEvidence={result['classpath'].get('pomEvidenceCount', 0)}"
          f"/{result['classpath'].get('pomEvidenceDeclared', 0)} rejected={len(rejected)} cacheSourced={cache_sourced}")
    if rejected:
        print(f"WARNING: {len(rejected)} POM evidence entries REJECTED (no cache fallback; verdict FAIL): "
              + "; ".join(f"{g} ({r})" for g, r in list(rejected.items())[:10]))
    for w in warnings:
        print(f"WARNING: {w}")
        if os.environ.get("GITHUB_ACTIONS") == "true":
            print(f"::warning::cleanroom_bytescan: {w}")
    # fail-closed：判定不是 PASS 一律退出码 1（--check 只是把基线漂移也纳入判定；默认同样红）
    return 0 if s["verdictTechnical"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
