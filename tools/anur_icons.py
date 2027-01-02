#!/usr/bin/env python3
"""anur_icons.py —— 官方示例模块的图标生成与自检（FEAT-048）。

    python3 tools/anur_icons.py            生成 samples/anur/*/icon.png
    python3 tools/anur_icons.py --check    不靠肉眼核对图标：尺寸、配色、图形位置、体积

一键提速：墨色圆底 + 琥珀色闪电；电量播报：墨色圆底 + 绿色电池；音量预设：蓝色喇叭；
临时不息屏：紫色月牙；连通性检测：青色地球；电量伪装：琥珀色「电池 + 闪电」；
提示音与震动试听：粉色铃铛；猜数字：金色问号；开发者状态速查：青柠色终端；应用版本速查：天蓝色信息圆。
4×4 超采样做抗锯齿，输出 96×96 的 RGB PNG（约 1 KB，远低于 256 KiB 的包内图标上限）。
纯标准库、可复现：同一份代码任何时候打出来的字节完全相同，固定哈希表才不会漂。
"""

from __future__ import annotations

import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

SIZE = 96
SS = 4  # 超采样倍数

INK = (24, 26, 32)
BACK = (247, 247, 245)
AMBER = (255, 179, 0)
GREEN = (84, 200, 110)
BLUE = (64, 140, 255)
VIOLET = (150, 110, 255)
TEAL = (30, 170, 190)
PINK = (255, 112, 140)    # 提示音与震动试听
GOLD = (255, 205, 70)     # 猜数字
LIME = (150, 220, 80)     # 开发者状态速查
SKY = (110, 200, 255)     # 应用版本速查
CORAL = (255, 110, 80)    # 充电常亮
MINT = (80, 220, 170)     # 显示密度
INDIGO = (130, 150, 255)  # 应用统计
LAVENDER = (200, 150, 255)  # 通知测试
APRICOT = (255, 190, 110)  # 久坐提醒
STEEL = (140, 170, 210)   # 公网 IP 查询
BOLT = [(54, 18), (28, 52), (44, 52), (38, 78), (66, 42), (50, 42)]
# 音量：喇叭箱体 + 锥体
SPEAKER = [(24, 36), (38, 36), (52, 24), (52, 72), (38, 60), (24, 60)]

TARGETS = (
    ("samples/anur/perf-mode/icon.png", "bolt"),
    ("samples/anur/battery-report/icon.png", "battery"),
    ("samples/anur/volume/icon.png", "speaker"),
    ("samples/anur/keepawake/icon.png", "moon"),
    ("samples/anur/netcheck/icon.png", "globe"),
    ("samples/anur/battery-spoof/icon.png", "boltbattery"),
    ("samples/anur/hint-tone/icon.png", "bell"),
    ("samples/anur/guess-number/icon.png", "question"),
    ("samples/anur/dev-state/icon.png", "terminal"),
    ("samples/anur/app-info/icon.png", "info"),
    ("samples/anur/stay-on/icon.png", "plug"),
    ("samples/anur/density/icon.png", "grid"),
    ("samples/anur/app-count/icon.png", "stack"),
    ("samples/anur/notify-test/icon.png", "envelope"),
    ("samples/anur/sedentary/icon.png", "clock"),
    ("samples/anur/net-ip/icon.png", "pin"),
)


# ── 画图 ──────────────────────────────────────────────────────────────────


def png_chunk(kind: bytes, payload: bytes) -> bytes:
    body = kind + payload
    return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)


def encode_png(pixels: list[list[tuple[int, int, int]]]) -> bytes:
    raw = bytearray()
    for row in pixels:
        raw.append(0)  # filter type 0（None）
        for r, g, b in row:
            raw += bytes((r, g, b))
    header = struct.pack(">IIBBBBB", SIZE, SIZE, 8, 2, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + png_chunk(b"IHDR", header)
        + png_chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + png_chunk(b"IEND", b"")
    )


def mix(a: tuple[int, int, int], b: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def in_circle(x: float, y: float, r: float = 46.0) -> bool:
    return (x - SIZE / 2) ** 2 + (y - SIZE / 2) ** 2 <= r * r


def in_polygon(x: float, y: float, points: list[tuple[float, float]]) -> bool:
    inside = False
    n = len(points)
    for i in range(n):
        x1, y1 = points[i]
        x2, y2 = points[(i + 1) % n]
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
            inside = not inside
    return inside


def in_rounded_rect(x: float, y: float, left: float, top: float, right: float, bottom: float, radius: float) -> bool:
    if not (left <= x <= right and top <= y <= bottom):
        return False
    cx = min(max(x, left + radius), right - radius)
    cy = min(max(y, top + radius), bottom - radius)
    return (x - cx) ** 2 + (y - cy) ** 2 <= radius * radius


def coverage(inside) -> float:
    hits = 0
    for sy in range(SS):
        for sx in range(SS):
            if inside((sx + 0.5) / SS, (sy + 0.5) / SS):
                hits += 1
    return hits / (SS * SS)


def shape_of(name: str):
    if name == "bolt":
        return lambda x, y: in_polygon(x, y, BOLT), AMBER

    def speaker(x: float, y: float) -> bool:
        # 喇叭箱体 + 锥体 + 两道声波
        cone = in_polygon(x, y, SPEAKER)
        wave1 = in_rounded_rect(x, y, 58, 40, 63, 56, 2)
        wave2 = in_rounded_rect(x, y, 68, 32, 73, 64, 2)
        return cone or wave1 or wave2

    if name == "speaker":
        return speaker, BLUE

    def moon(x: float, y: float) -> bool:
        # 月牙：大圆减去偏移的圆
        return in_circle(x, y, 24) and not in_circle(x + 11, y - 3, 21)

    if name == "moon":
        return moon, VIOLET

    def globe(x: float, y: float) -> bool:
        # 地球：外圈 + 赤道横条 + 经线竖条
        ring = in_circle(x, y, 25) and not in_circle(x, y, 21)
        equator = in_rounded_rect(x, y, 23, 46, 73, 50, 1)
        meridian = in_rounded_rect(x, y, 46, 23, 50, 73, 1)
        return ring or equator or meridian

    if name == "globe":
        return globe, TEAL

    def battery(x: float, y: float) -> bool:
        # 外壳（描边）+ 电量条 + 正极小凸起
        shell = in_rounded_rect(x, y, 22, 32, 70, 64, 6)
        hollow = in_rounded_rect(x, y, 27, 37, 65, 59, 3)
        level = in_rounded_rect(x, y, 27, 44, 61, 59, 3)
        nub = in_rounded_rect(x, y, 70, 42, 75, 54, 2)
        return (shell and not hollow) or level or nub

    def boltbattery(x: float, y: float) -> bool:
        # 电池外壳（只有描边）+ 正极 + 内嵌闪电：表示「伪装的电量」
        shell = in_rounded_rect(x, y, 22, 32, 70, 64, 6)
        hollow = in_rounded_rect(x, y, 27, 37, 65, 59, 3)
        nub = in_rounded_rect(x, y, 70, 42, 75, 54, 2)
        bolt = in_polygon(x, y, [(52, 40), (38, 56), (47, 56), (43, 66), (58, 50), (49, 50)])
        return (shell and not hollow) or nub or bolt

    if name == "boltbattery":
        return boltbattery, AMBER

    def bell(x: float, y: float) -> bool:
        # 铃铛：钟形主体 + 顶部小柄 + 下面的铃舌，再并两道短振动线
        body = in_polygon(x, y, [(48, 22), (40, 28), (35, 40), (34, 54), (28, 62), (68, 62), (62, 54), (61, 40), (56, 28)])
        knob = (x - 48) ** 2 + (y - 21) ** 2 <= 4 * 4
        clapper = (x - 48) ** 2 + (y - 69) ** 2 <= 5 * 5
        return body or knob or clapper
    if name == "bell":
        return bell, PINK
    def question(x: float, y: float) -> bool:
        # 问号：缺了左下角的一圈弧 + 中间竖笔 + 下面的点
        arc = in_circle(x, y, 22) and not in_circle(x, y, 15) and not (x < 50 and y > 48)
        stem = in_rounded_rect(x, y, 45, 46, 51, 62, 2)
        dot = (x - 48) ** 2 + (y - 71) ** 2 <= 5 * 5
        return arc or stem or dot
    if name == "question":
        return question, GOLD
    def terminal(x: float, y: float) -> bool:
        # 终端：描边方框 + 大于号 + 下划线
        shell = in_rounded_rect(x, y, 20, 30, 76, 66, 7)
        hollow = in_rounded_rect(x, y, 25, 35, 71, 61, 4)
        chevron = in_polygon(x, y, [(32, 41), (41, 48), (32, 55), (35, 55), (44, 48), (35, 41)])
        underscore = in_rounded_rect(x, y, 48, 53, 62, 57, 1)
        return (shell and not hollow) or chevron or underscore
    if name == "terminal":
        return terminal, LIME
    def info(x: float, y: float) -> bool:
        # 信息：描边圆 + 上面的点 + 中间的竖笔
        ring = in_circle(x, y, 24) and not in_circle(x, y, 19)
        dot = (x - 48) ** 2 + (y - 35) ** 2 <= 4 * 4
        bar = in_rounded_rect(x, y, 45, 43, 51, 62, 3)
        return ring or dot or bar
    if name == "info":
        return info, SKY
    def plug(x: float, y: float) -> bool:
        # 插头：两根插脚 + 本体 + 线
        prong1 = in_rounded_rect(x, y, 36, 24, 41, 42, 2)
        prong2 = in_rounded_rect(x, y, 55, 24, 60, 42, 2)
        body = in_rounded_rect(x, y, 31, 40, 65, 62, 6)
        cable = in_rounded_rect(x, y, 45, 62, 51, 74, 2)
        return prong1 or prong2 or body or cable
    if name == "plug":
        return plug, CORAL
    def grid(x: float, y: float) -> bool:
        # 3×3 圆点阵：表示密度档位
        for cx in (32, 48, 64):
            for cy in (32, 48, 64):
                if (x - cx) ** 2 + (y - cy) ** 2 <= 5 * 5:
                    return True
        return False
    if name == "grid":
        return grid, MINT
    def stack(x: float, y: float) -> bool:
        # 三层描边方块：表示应用列表
        for top, bottom in ((26, 40), (41, 55), (56, 70)):
            if in_rounded_rect(x, y, 26, top, 70, bottom, 4) and not in_rounded_rect(x, y, 31, top + 5, 65, bottom - 5, 2):
                return True
        return False
    if name == "stack":
        return stack, INDIGO
    def envelope(x: float, y: float) -> bool:
        # 信封：描边方框 + 盖口折线
        shell = in_rounded_rect(x, y, 22, 30, 74, 66, 5)
        hollow = in_rounded_rect(x, y, 27, 35, 69, 61, 3)
        flap = in_polygon(x, y, [(24, 33), (48, 52), (72, 33), (72, 39), (48, 59), (24, 39)]) and not in_polygon(x, y, [(30, 36), (48, 51), (66, 36), (48, 45)])
        return (shell and not hollow) or flap
    if name == "envelope":
        return envelope, LAVENDER
    def clock(x: float, y: float) -> bool:
        # 时钟：描边圆 + 时针与分针
        ring = in_circle(x, y, 24) and not in_circle(x, y, 19)
        hour = in_rounded_rect(x, y, 45, 44, 51, 56, 2)
        minute = in_rounded_rect(x, y, 46, 45, 62, 51, 2)
        return ring or hour or minute
    if name == "clock":
        return clock, APRICOT
    def pin(x: float, y: float) -> bool:
        # 定位针：带孔的圆 + 向下的尖
        head = (x - 48) ** 2 + (y - 40) ** 2 <= 16 * 16 and not ((x - 48) ** 2 + (y - 40) ** 2 <= 6 * 6)
        tip = in_polygon(x, y, [(35, 48), (61, 48), (48, 76)])
        return head or tip
    if name == "pin":
        return pin, STEEL
    return battery, GREEN


def render(shape, color: tuple[int, int, int]) -> list[list[tuple[int, int, int]]]:
    pixels = []
    for py in range(SIZE):
        row = []
        for px in range(SIZE):
            disc = coverage(lambda dx, dy: in_circle(px + dx, py + dy))
            base = mix(BACK, INK, disc)
            if disc > 0:
                glyph = coverage(lambda dx, dy: in_circle(px + dx, py + dy) and shape(px + dx, py + dy))
                if glyph > 0:
                    # 圆外的部分按圆的覆盖率折算，边缘不会出色边
                    base = mix(base, color, min(glyph, disc))
            row.append(base)
        pixels.append(row)
    return pixels


# ── 解码与自检 ─────────────────────────────────────────────────────────────


def decode_png(data: bytes):
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "PNG 签名不对"
    assert data[12:16] == b"IHDR", "首块必须是 IHDR"
    width, height, depth, color = struct.unpack(">IIBB", data[16:26])
    assert (depth, color) == (8, 2), "只支持 8 位 RGB"
    at, idat = 8, b""
    while at < len(data):
        (n,) = struct.unpack(">I", data[at : at + 4])
        if data[at + 4 : at + 8] == b"IDAT":
            idat += data[at + 8 : at + 8 + n]
        at += 12 + n
    assert data[-12:] == b"\x00\x00\x00\x00IEND\xaeB`\x82", "IEND 结尾不对"
    raw = zlib.decompress(idat)
    stride = width * 3
    rows, prev = [], bytearray(stride)
    for y in range(height):
        f = raw[y * (stride + 1)]
        line = bytearray(raw[y * (stride + 1) + 1 : (y + 1) * (stride + 1)])
        for i in range(stride):
            a = line[i - 3] if i >= 3 else 0
            up = prev[i]
            c = prev[i - 3] if i >= 3 else 0
            if f == 1:
                line[i] = (line[i] + a) & 255
            elif f == 2:
                line[i] = (line[i] + up) & 255
            elif f == 3:
                line[i] = (line[i] + (a + up) // 2) & 255
            elif f == 4:
                pa, pb, pc = abs(up - c), abs(a - c), abs(a + up - 2 * c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else up if pb <= pc else c)) & 255
        rows.append(line)
        prev = line
    return width, height, rows


def near(px, color, tol: int = 24) -> bool:
    return all(abs(px[i] - color[i]) <= tol for i in range(3))


def check(rel: str, shape_name: str, data: bytes) -> list[str]:
    shape, color = shape_of(shape_name)
    width, height, rows = decode_png(data)
    ink_n = glyph_n = 0
    glyph_xs, glyph_ys = [], []
    for y, row in enumerate(rows):
        for x in range(width):
            px = (row[x * 3], row[x * 3 + 1], row[x * 3 + 2])
            if near(px, INK):
                ink_n += 1
            if near(px, color):
                glyph_n += 1
                glyph_xs.append(x)
                glyph_ys.append(y)
    corners = [tuple(rows[y][x * 3 : x * 3 + 3]) for x, y in ((0, 0), (width - 1, 0), (0, height - 1), (width - 1, height - 1))]
    checks = {
        "96×96": (width, height) == (SIZE, SIZE),
        "四角是浅底色": all(near(c, BACK) for c in corners),
        "圆底约占七成面积": 0.60 < (ink_n + glyph_n) / (width * height) < 0.80,
        "图形像素够多": glyph_n > 400,
        "图形在圆底中央": 20 <= min(glyph_xs) and max(glyph_xs) <= 76 and 12 <= min(glyph_ys) and max(glyph_ys) <= 84,
        "体积远低于 256 KiB": len(data) < 32 * 1024,
        "与当前代码重新生成的字节一致": encode_png(render(shape, color)) == data,
    }
    return [f"{rel}：{name} 不成立" for name, ok in checks.items() if not ok]


def main() -> int:
    if "--check" in sys.argv:
        problems = []
        for rel, shape_name in TARGETS:
            problems += check(rel, shape_name, (ROOT / rel).read_bytes())
        if problems:
            for p in problems:
                print(f"  ✗ {p}")
            return 1
        print(f"✓ anur_icons --check 通过（{len(TARGETS)} 个图标）")
        return 0
    for rel, shape_name in TARGETS:
        shape, color = shape_of(shape_name)
        data = encode_png(render(shape, color))
        (ROOT / rel).write_bytes(data)
        print(f"  ✓ {rel}（{len(data)} 字节）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
