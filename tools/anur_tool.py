#!/usr/bin/env python3
"""anur_tool.py —— ANUR-1 模块包工具（FEAT-048）。

三个子命令：
  keygen   生成演示密钥对（seed 十六进制 + 公钥 Base64）
  build    把一个模块目录打包成 .anur（manifest.json 首条目 + STORED，
           哈希清单按路径排序，Ed25519 签名覆盖 manifest || 0x00 || hashes）
  verify   校验一个 .anur：ZIP 注释、路径安全、哈希清单、作者签名

与宿主 Kotlin 实现（AnurZip / AnurHashes / AnurPackageVerifier）刻意双实现：
工具侧的 bug 只会让「打出来的包」被宿主拒收，不会破坏宿主的防线。

用法：
  python3 tools/anur_tool.py keygen --out samples/anur/keys --name demo
  python3 tools/anur_tool.py build --dir samples/anur/perf-mode \\
      --key samples/anur/keys/demo.seed --out samples/anur/perf-mode.anur
  python3 tools/anur_tool.py verify --pkg samples/anur/perf-mode.anur
  python3 tools/anur_tool.py --self-test
"""

import argparse
import base64
import hashlib
import json
import re
import secrets
import sys
import zipfile
from pathlib import Path

ZIP_COMMENT = b"ANUR/1"
MANIFEST_ENTRY = "manifest.json"
HASHES_ENTRY = "META-INF/hashes.sha256"
SIG_ENTRY = "META-INF/sig.ed25519"
KEY_PREFIX = "ed25519:"

# ── RFC 8032 Ed25519（纯标准库实现，参考实现移植）─────────────────────────
# 门禁纪律是「Python stdlib 即可」，所以这里不引 cryptography —— 代码与
# RFC 8032 附录 A 的参考实现逐行同构；签名是确定性的，与任何合规实现
# （cryptography / Kotlin eddsa / OpenSSH）产出完全一致的字节。

_P = 2**255 - 19
_Q = 2**252 + 27742317777372353535851937790883648493


def _inv(x: int) -> int:
    return pow(x, _P - 2, _P)


_D = -121665 * _inv(121666) % _P


def _recover_x(y: int, sign: int):
    if y >= _P:
        return None
    x2 = (y * y - 1) * _inv(_D * y * y + 1)
    if x2 == 0:
        return None if sign else 0
    x = pow(x2, (_P + 3) // 8, _P)
    if (x * x - x2) % _P != 0:
        x = x * pow(2, (_P - 1) // 4, _P) % _P
    if (x * x - x2) % _P != 0:
        return None
    if (x & 1) != sign:
        x = _P - x
    return x


_GY = 4 * _inv(5) % _P
_G = (_recover_x(_GY, 0), _GY)


def _point_add(P, Q):
    x1, y1 = P
    x2, y2 = Q
    return (
        (x1 * y2 + x2 * y1) * _inv(1 + _D * x1 * x2 * y1 * y2) % _P,
        (y1 * y2 + x1 * x2) * _inv(1 - _D * x1 * x2 * y1 * y2) % _P,
    )


def _point_mul(s: int, P):
    Q = (0, 1)
    while s > 0:
        if s & 1:
            Q = _point_add(Q, P)
        P = _point_add(P, P)
        s >>= 1
    return Q


def _point_compress(P) -> bytes:
    return (P[1] | ((P[0] & 1) << 255)).to_bytes(32, "little")


def _point_decompress(b: bytes):
    if len(b) != 32:
        return None
    y = int.from_bytes(b, "little")
    sign = y >> 255
    y &= (1 << 255) - 1
    x = _recover_x(y, sign)
    return None if x is None else (x, y)


def _secret_expand(secret: bytes):
    h = hashlib.sha512(secret).digest()
    a = int.from_bytes(h[:32], "little")
    a &= (1 << 254) - 8
    a |= 1 << 254
    return a, h[32:]


class ToolError(Exception):
    """人话错误（直接给命令行用户看）。"""


def seed_hex(seed: bytes) -> str:
    return seed.hex()


def public_key_b64(seed: bytes) -> str:
    a, _ = _secret_expand(seed)
    return base64.b64encode(_point_compress(_point_mul(a, _G))).decode()


def load_seed(path: Path) -> bytes:
    text = path.read_text(encoding="utf-8").strip()
    if len(text) != 64 or re.fullmatch(r"[0-9a-fA-F]{64}", text) is None:
        raise ToolError(f"密钥文件 {path} 应为 32 字节的十六进制 seed（64 个字符）")
    return bytes.fromhex(text)


def sign(seed: bytes, payload: bytes) -> bytes:
    a, prefix = _secret_expand(seed)
    a_bytes = _point_compress(_point_mul(a, _G))
    r = int.from_bytes(hashlib.sha512(prefix + payload).digest(), "little") % _Q
    r_point = _point_mul(r, _G)
    r_bytes = _point_compress(r_point)
    h = int.from_bytes(hashlib.sha512(r_bytes + a_bytes + payload).digest(), "little") % _Q
    s = (r + h * a) % _Q
    return r_bytes + s.to_bytes(32, "little")


def verify_sig(seed: bytes, signature: bytes, payload: bytes) -> bool:
    return verify_public(base64.b64decode(public_key_b64(seed)), signature, payload)


def verify_public(public: bytes, signature: bytes, payload: bytes) -> bool:
    if len(public) != 32 or len(signature) != 64:
        return False
    a_point = _point_decompress(public)
    if a_point is None:
        return False
    r_point = _point_decompress(signature[:32])
    if r_point is None:
        return False
    s = int.from_bytes(signature[32:], "little")
    if s >= _Q:
        return False
    h = int.from_bytes(hashlib.sha512(signature[:32] + public + payload).digest(), "little") % _Q
    left = _point_mul(s, _G)
    right = _point_add(r_point, _point_mul(h, a_point))
    if (left[0] - right[0]) % _P == 0 and (left[1] - right[1]) % _P == 0:
        return True
    if (left[0] + right[0]) % _P == 0 and (left[1] + right[1]) % _P == 0:
        return True
    return False


# 与宿主 AnurSpec 同源的白名单（根目录 / 白名单目录 / 白名单扩展名）
ALLOWED_ROOT = {MANIFEST_ENTRY, "icon.png"}
ALLOWED_DIRS = {"libs", "actions", "webui", "META-INF"}
ALLOWED_EXTS = {
    ".js", ".json", ".html", ".css", ".png", ".jpg", ".jpeg", ".webp", ".svg",
    ".gif", ".ico", ".txt", ".md", ".woff", ".woff2", ".ttf", ".otf", ".map",
}
TAG_PATTERN = re.compile(r"^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*){1,3}$")
ID_PATTERN = re.compile(r"^[a-z0-9_.]{3,255}$")


def cmd_keygen(args) -> int:
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    seed = secrets.token_bytes(32)
    (out_dir / f"{args.name}.seed").write_text(seed_hex(seed) + "\n", encoding="utf-8")
    (out_dir / f"{args.name}.public.b64").write_text(public_key_b64(seed) + "\n", encoding="utf-8")
    print(f"已生成演示密钥对：{out_dir}/{args.name}.seed（私钥）/ {args.name}.public.b64（公钥）")
    print("清单写法：" + KEY_PREFIX + public_key_b64(seed))
    return 0


def safe_name(name: str) -> bool:
    if not name or len(name) > 128 or name.startswith("/") or "\\" in name or ":" in name:
        return False
    if name in (HASHES_ENTRY, SIG_ENTRY):
        return True  # 宿主特设条目（签名与哈希清单本身）
    if name.endswith("/") or "//" in name or name.split("/")[-1] == "":
        return False
    parts = name.split("/")
    if any(p in ("", ".", "..") or p.startswith(".") for p in parts):
        return False
    if parts[0] in ALLOWED_ROOT:
        return True
    if parts[0] in ALLOWED_DIRS and len(parts) > 1:
        return all(Path(p).suffix.lower() in ALLOWED_EXTS for p in parts[1:])
    return len(parts) == 1 and Path(name).suffix.lower() in ALLOWED_EXTS


def collect(dir_path: Path) -> dict:
    files = {}
    for path in sorted(dir_path.rglob("*")):
        if not path.is_file():
            continue
        rel = path.relative_to(dir_path).as_posix()
        if rel in (HASHES_ENTRY, SIG_ENTRY) or rel.endswith(".anur"):
            continue
        if not safe_name(rel):
            raise ToolError(f"包内路径不合规：{rel}")
        files[rel] = path.read_bytes()
    if MANIFEST_ENTRY not in files:
        raise ToolError(f"缺少 {MANIFEST_ENTRY}")
    return files


def check_manifest(files: dict) -> str:
    manifest = json.loads(files[MANIFEST_ENTRY].decode("utf-8"))
    if manifest.get("spec") != 1:
        raise ToolError("spec 必须为 1")
    if not ID_PATTERN.match(manifest.get("id", "")) or ".." in manifest.get("id", ""):
        raise ToolError(f"模块 id 不合法：{manifest.get('id')}")
    author_key = manifest.get("author", {}).get("key", "")
    if not author_key.startswith(KEY_PREFIX) or len(author_key) != len(KEY_PREFIX) + 44:
        raise ToolError("author.key 必须是 ed25519: 加 43 字符 Base64")
    for tag in manifest.get("capabilities", []):
        if not TAG_PATTERN.match(tag) or len(tag) > 32:
            raise ToolError(f"能力标签不合法：{tag}")
    entry = manifest.get("entry", "")
    if entry not in files or not entry.endswith(".js"):
        raise ToolError(f"入口文件 {entry} 不在包里或不是 .js")
    return author_key


def cmd_build(args) -> int:
    dir_path = Path(args.dir)
    out = Path(args.out)
    files = collect(dir_path)
    author_key = check_manifest(files)
    seed = load_seed(Path(args.key))
    if author_key != KEY_PREFIX + public_key_b64(seed):
        raise ToolError("清单里的 author.key 与签名密钥不是一对 —— 拒绝冒名打包")

    manifest_bytes = files[MANIFEST_ENTRY]
    hashes_text = "".join(
        f"{hashlib.sha256(files[name]).hexdigest()}  {name}\n" for name in sorted(files)
    ).encode("utf-8")
    signature = sign(seed, manifest_bytes + b"\x00" + hashes_text)

    with zipfile.ZipFile(out, "w") as zf:
        zf.comment = ZIP_COMMENT

        def entry(name: str, stored: bool) -> zipfile.ZipInfo:
            # 固定 1980-01-01 + 显式常规文件位：构建可复现，宿主 unixType 检查也过
            info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            return info

        zf.writestr(entry(MANIFEST_ENTRY, stored=True), manifest_bytes)
        for name in sorted(n for n in files if n != MANIFEST_ENTRY):
            zf.writestr(entry(name, stored=False), files[name])
        zf.writestr(entry(HASHES_ENTRY, stored=False), hashes_text)
        zf.writestr(entry(SIG_ENTRY, stored=False), signature)
    print(f"已打包 {out}（{len(files)} 个文件 + 哈希清单 + 签名）")
    return 0


def verify_package(pkg_path: Path) -> str:
    """校验 .anur；返回模块 id，任何问题抛 [ToolError]。"""
    with zipfile.ZipFile(pkg_path) as zf:
        if zf.comment != ZIP_COMMENT:
            raise ToolError("ZIP 注释必须是 ANUR/1")
        names = zf.namelist()
        if MANIFEST_ENTRY not in names or HASHES_ENTRY not in names or SIG_ENTRY not in names:
            raise ToolError("缺少 manifest.json / hashes.sha256 / sig.ed25519 之一")
        if names[0] != MANIFEST_ENTRY:
            raise ToolError("manifest.json 必须是首条目")
        for info in zf.infolist():
            if info.filename.endswith("/"):
                raise ToolError(f"不允许目录条目：{info.filename}")
            if not safe_name(info.filename):
                raise ToolError(f"包内路径不合规：{info.filename}")
        listed = {}
        for line in zf.read(HASHES_ENTRY).decode("utf-8").splitlines():
            digest, _, name = line.partition("  ")
            if len(digest) != 64 or not name:
                raise ToolError(f"哈希清单行格式错误：{line[:60]}")
            if name in listed:
                raise ToolError(f"哈希清单里 {name} 出现多次")
            listed[name] = digest
        payload_files = [n for n in names if not n.startswith("META-INF/")]
        for name in payload_files:
            if name not in listed:
                raise ToolError(f"{name} 没有列进哈希清单")
            actual = hashlib.sha256(zf.read(name)).hexdigest()
            if actual != listed[name]:
                raise ToolError(f"{name} 哈希不符")
        for name in listed:
            if name not in payload_files:
                raise ToolError(f"哈希清单列了包里没有的文件：{name}")
        manifest_bytes = zf.read(MANIFEST_ENTRY)
        author_key = check_manifest({n: zf.read(n) for n in payload_files})
        signature = zf.read(SIG_ENTRY)
        expected_payload = manifest_bytes + b"\x00" + zf.read(HASHES_ENTRY)
        public = base64.b64decode(author_key[len(KEY_PREFIX):])
        if not verify_public(public, signature, expected_payload):
            raise ToolError("签名校验失败：签名与清单 / 哈希清单不符")
        return json.loads(manifest_bytes.decode("utf-8"))["id"]


def cmd_verify(args) -> int:
    module_id = verify_package(Path(args.pkg))
    print(f"✓ {args.pkg} 校验通过（模块 {module_id}）")
    return 0


def self_test() -> int:
    """门禁自测基线：坏夹具必须被拒（build 与 verify 两侧都要真的拦）。"""
    import tempfile

    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        seed = secrets.token_bytes(32)
        other = secrets.token_bytes(32)
        key = KEY_PREFIX + public_key_b64(seed)
        module_dir = tmp_path / "m"
        (module_dir / "actions").mkdir(parents=True)
        (module_dir / MANIFEST_ENTRY).write_text(
            json.dumps({
                "spec": 1, "id": "com.example.selftest", "name": "自测", "version": "1.0.0",
                "kind": "toy", "runtime": "rhino", "entry": "main.js",
                "capabilities": ["ui.toast"], "triggers": ["manual"],
                "author": {"name": "自测", "key": key},
            }, ensure_ascii=False),
            encoding="utf-8",
        )
        (module_dir / "main.js").write_text("anur.log('self-test');", encoding="utf-8")
        (module_dir / "actions" / "quick.js").write_text("({ ok: true });", encoding="utf-8")
        (tmp_path / "k.seed").write_text(seed_hex(seed) + "\n", encoding="utf-8")
        (tmp_path / "bad.seed").write_text(seed_hex(other) + "\n", encoding="utf-8")

        good = tmp_path / "good.anur"
        args = argparse.Namespace(dir=str(module_dir), key=str(tmp_path / "k.seed"), out=str(good))
        cmd_build(args)
        assert verify_package(good) == "com.example.selftest", "好包必须校验通过"

        # 坏夹具 1：冒名打包（清单公钥与签名密钥不是一对）
        try:
            cmd_build(argparse.Namespace(dir=str(module_dir), key=str(tmp_path / "bad.seed"), out=str(tmp_path / "x.anur")))
            raise AssertionError("冒名打包没有被拒绝")
        except ToolError:
            pass

        # 坏夹具 2：内容被改（哈希不符）
        tampered = tmp_path / "tampered.anur"
        with zipfile.ZipFile(good) as src, zipfile.ZipFile(tampered, "w") as dst:
            dst.comment = src.comment
            for info in src.infolist():
                data = src.read(info.filename)
                if info.filename == "main.js":
                    data = b"anur.log('evil');"
                dst.writestr(info, data)
        try:
            verify_package(tampered)
            raise AssertionError("篡改包没有被拒绝")
        except ToolError:
            pass

        # 坏夹具 3：路径穿越
        traversal = tmp_path / "traversal.anur"
        with zipfile.ZipFile(good) as src, zipfile.ZipFile(traversal, "w") as dst:
            dst.comment = src.comment
            for info in src.infolist():
                dst.writestr(info, src.read(info.filename))
            dst.writestr("../evil.js", b"x")
        try:
            verify_package(traversal)
            raise AssertionError("路径穿越没有被拒绝")
        except ToolError:
            pass
    print("✓ anur_tool --self-test 通过（好包通过 / 冒名、篡改、穿越均被拒）")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="ANUR-1 模块包工具")
    parser.add_argument("--self-test", action="store_true", help="自测：坏夹具必须被拒")
    sub = parser.add_subparsers(dest="cmd")
    keygen = sub.add_parser("keygen")
    keygen.add_argument("--out", required=True)
    keygen.add_argument("--name", default="demo")
    build = sub.add_parser("build")
    build.add_argument("--dir", required=True)
    build.add_argument("--key", required=True)
    build.add_argument("--out", required=True)
    verify = sub.add_parser("verify")
    verify.add_argument("--pkg", required=True)
    args = parser.parse_args()

    try:
        if getattr(args, "self_test", False):
            return self_test()
        if args.cmd == "keygen":
            return cmd_keygen(args)
        if args.cmd == "build":
            return cmd_build(args)
        if args.cmd == "verify":
            return cmd_verify(args)
    except ToolError as e:
        print(f"✗ {e}", file=sys.stderr)
        return 1
    parser.print_help()
    return 2


if __name__ == "__main__":
    sys.exit(main())
