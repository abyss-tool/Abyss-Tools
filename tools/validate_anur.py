#!/usr/bin/env python3
"""validate_anur.py —— ANUR-1 官方示例门禁（FEAT-048）。

守住三件事（任何一条不满足即红）：
  1. samples/anur/*.anur 每一个都能通过完整校验（哈希清单 + 作者签名）；
  2. app/src/main/assets/anur/ 里的内置包与 samples 里的字节一致（APK 里
     分发的就是仓库里验证过的那个，不是另一个人另打的一个）；
  3. AnurBuiltinPins.kt 的固定哈希表与实际文件一致（重建示例后必须更新
     固定表 —— 不更新就是「哈希表声称的信任对象已经不存在」）。

自带 --self-test（门禁自测基线）：坏夹具必须被拒。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import anur_tool  # noqa: E402  复用同一套校验实现（单一事实源）

SAMPLES_DIR = ROOT / "samples" / "anur"
ASSETS_DIR = ROOT / "app" / "src" / "main" / "assets" / "anur"
PINS_FILE = ROOT / "feature" / "anur" / "src" / "main" / "kotlin" / "com" / "abyss" / "tools" / "feature" / "anur" / "AnurBuiltinPins.kt"


def load_pins() -> dict:
    """从 AnurBuiltinPins.kt 读回「文件名 → sha256」固定表。"""
    pins: dict[str, str] = {}
    for line in PINS_FILE.read_text(encoding="utf-8").splitlines():
        m = re.search(r'"([\w.-]+\.anur)"\s+to\s+"([0-9a-f]{64})"', line)
        if m:
            pins[m.group(1)] = m.group(2)
    if not pins:
        raise ValueError("AnurBuiltinPins.kt 里一个固定表条目都没找到（格式漂移？）")
    return pins


def sha256(path: Path) -> str:
    import hashlib
    return hashlib.sha256(path.read_bytes()).hexdigest()


def validate(verbose: bool = True) -> list[str]:
    problems: list[str] = []
    samples = sorted(p for p in SAMPLES_DIR.glob("*.anur"))
    if not samples:
        return ["samples/anur/ 下一个官方示例都没有"]

    for pkg in samples:
        try:
            module_id = anur_tool.verify_package(pkg)
            if verbose:
                print(f"  ✓ {pkg.name}（{module_id}）哈希清单 + 签名通过")
        except anur_tool.ToolError as e:
            problems.append(f"{pkg.relative_to(ROOT)}：{e}")

    for pkg in samples:
        asset = ASSETS_DIR / pkg.name
        if not asset.is_file():
            problems.append(f"内置资产缺 {pkg.name}（APK 里没有它）")
        elif asset.read_bytes() != pkg.read_bytes():
            problems.append(f"内置资产 {pkg.name} 与 samples 里的版本不一致（重新拷贝）")

    try:
        pins = load_pins()
    except ValueError as e:
        return [str(e)]
    for pkg in samples:
        actual = sha256(pkg)
        if pkg.name not in pins:
            problems.append(f"{pkg.name} 不在 AnurBuiltinPins 固定表里（内置信任不会命中）")
        elif pins[pkg.name] != actual:
            problems.append(f"{pkg.name} 的固定表哈希过期：表里 {pins[pkg.name][:16]}…，实际 {actual[:16]}…")
    for name in pins:
        if not (SAMPLES_DIR / name).is_file():
            problems.append(f"固定表里的 {name} 在 samples/anur/ 找不到")

    if verbose:
        print(f"✓ ANUR-1 官方示例门禁通过（{len(samples)} 个示例，固定表 {len(pins)} 项一致）")
    return problems


def self_test() -> int:
    """门禁自测：篡改夹具必须被 validate 拒绝（临时目录里做，不动真文件）。"""
    import tempfile

    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
        from cryptography.hazmat.primitives.serialization import Encoding, PrivateFormat, NoEncryption
        private = Ed25519PrivateKey.generate()
        seed = private.private_bytes(Encoding.Raw, PrivateFormat.Raw, NoEncryption())
        (tmp_path / "k.seed").write_text(seed.hex() + "\n", encoding="utf-8")
        module_dir = tmp_path / "m"
        module_dir.mkdir()
        (module_dir / "manifest.json").write_text(
            '{"spec":1,"id":"com.example.vtest","name":"v","version":"1.0.0","kind":"toy",'
            '"runtime":"rhino","entry":"main.js","capabilities":["ui.toast"],"triggers":["manual"],'
            f'"author":{{"name":"v","key":"ed25519:{anur_tool.public_key_b64(seed)}"}}}}',
            encoding="utf-8",
        )
        (module_dir / "main.js").write_text("anur.log('v');", encoding="utf-8")
        good = tmp_path / "good.anur"
        anur_tool.cmd_build(argparse_dir(str(module_dir), str(tmp_path / "k.seed"), str(good)))
        try:
            anur_tool.verify_package(good)
        except anur_tool.ToolError as e:
            raise AssertionError(f"好包必须通过校验：{e}")

        # 篡改 main.js 内容 → 哈希必须不符
        import zipfile
        bad = tmp_path / "bad.anur"
        with zipfile.ZipFile(good) as src, zipfile.ZipFile(bad, "w") as dst:
            dst.comment = src.comment
            for info in src.infolist():
                data = src.read(info.filename)
                if info.filename == "main.js":
                    data = b"anur.log('tampered');"
                dst.writestr(info, data)
        try:
            anur_tool.verify_package(bad)
            raise AssertionError("篡改包没有被拒绝（校验失灵）")
        except anur_tool.ToolError:
            pass
    print("✓ validate_anur --self-test 通过（好包通过 / 篡改被拒）")
    return 0


def argparse_dir(d: str, key: str, out: str):
    import argparse
    return argparse.Namespace(dir=d, key=key, out=out)


def main() -> int:
    if "--self-test" in sys.argv:
        try:
            return self_test()
        except AssertionError as e:
            print(f"✗ {e}", file=sys.stderr)
            return 1
    print("[validate-anur] ANUR-1 官方示例门禁（FEAT-048）")
    problems = validate()
    if problems:
        for p in problems:
            print(f"  ✗ {p}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
