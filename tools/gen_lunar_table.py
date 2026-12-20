#!/usr/bin/env python3
"""gen_lunar_table.py —— 由官方对照表派生农历换算年表（N-SBAR-001，可复现）。

属数据表生成器而非门禁：缺省只做全量重放校验，加 --write 才写回仓库。

数据源：香港天文台《公历与农历日期对照表》逐日文本
  https://www.hko.gov.hk/en/gts/time/calendar/text/files/T<year>e.txt （1901–2100）
  农历日期（朔日）是客观事实，不属于任何实现；本脚本只做「官方逐日表 → 紧凑年表」
  的机械换算，不引入任何第三方代码或数据表。

年表编码（每农历年一个 16 位值）：
  bit 0–3   闰月月份（0 = 无闰月）
  bit 4–15  十二个月的大小（1 = 30 天），月份 m 对应 bit (16 - m)
  bit 16    闰月为大月（30 天）
农历 1901 年正月初一 = 1901-02-19；1901 年初仍属农历 1900 年十一、十二月，
该年只登记这两个月的大小（bit 4、5），供年初日期换算。

产出（加 --write 才写回仓库，缺省只校验）：
  1. core/statusbar/.../ClockCalendar.kt 的 TABLE（1900–2099 共 200 项）；
  2. core/statusbar/src/test/resources/statusbar/lunar_golden.txt：
     1901-01-01 起每 53 天一采样（官方逐日表即事实源），供单测逐条比对。

用法：python3 -I tools/gen_lunar_table.py [--cache DIR] [--write]
（非门禁脚本：不参与 local_gate 第 7 步 --self-test 基线；缺省只校验不写回）
"""
from __future__ import annotations

import argparse
import datetime as dt
import re
import sys
import time
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
TABLE_REL = REPO / "core/statusbar/src/main/kotlin/com/abyss/tools/core/statusbar/ClockCalendar.kt"
GOLDEN = REPO / "core/statusbar/src/test/resources/statusbar/lunar_golden.txt"
BASE_URL = "https://www.hko.gov.hk/en/gts/time/calendar/text/files/T{}e.txt"
FIRST_GREG, LAST_GREG = 1901, 2100
FIRST_LUNAR, LAST_LUNAR = 1901, 2099
ORDINALS = ["1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th", "10th", "11th", "12th"]
WEEKDAYS = "Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday"
LINE = re.compile(rf"^(\d{{4}})/(\d{{1,2}})/(\d{{1,2}})\s+(.*?)\s+(?:{WEEKDAYS})\b")
# 早期年份文件写「Lunar month」（小写 m），近年写「Lunar Month」—— 大小写不敏感
MONTH_START = re.compile(rf"^({'|'.join(ORDINALS)}) Lunar Month(\s*\(Leap\))?$", re.IGNORECASE)
DAY_ONLY = re.compile(r"^\d{1,2}$")
MIN_DATE, MAX_DATE = dt.date(1901, 1, 1), dt.date(2099, 12, 31)
# 农历 1900 年十一月初一：由 1901-01-01 的「十一月十一」回推（须与 ClockCalendar.kt 常量同值）
PARTIAL_MONTH11_START = dt.date(1900, 12, 22)


def fetch(year: int, cache: Path) -> str:
    path = cache / f"T{year}e.txt"
    if not path.exists():
        with urllib.request.urlopen(BASE_URL.format(year), timeout=60) as resp:  # 固定官方域
            path.write_bytes(resp.read())
        time.sleep(0.15)  # 对官方站点礼貌限速
    return path.read_text(encoding="utf-8", errors="replace").replace("\r", "")


def parse_file(text: str, state: list):
    """一年文件 → [(date, lunar_month, lunar_day, leap)]（逐日）。

    文件从公历 1 月 1 日起，此时仍处在上一农历年的十一 / 十二月（无「月首」行），
    故月份状态须跨文件延续（[state] = [month, leap, day] 原地更新）。
    """
    rows = []
    month, leap, day = state
    for raw in text.splitlines():
        m = LINE.match(raw.strip())
        if not m:
            continue
        date = dt.date(int(m.group(1)), int(m.group(2)), int(m.group(3)))
        lunar = m.group(4).strip()
        start = MONTH_START.match(lunar)
        if start:
            month, leap, day = ORDINALS.index(start.group(1)) + 1, bool(start.group(2)), 1
        elif DAY_ONLY.match(lunar) and month is not None:
            day = int(lunar)
        else:
            continue
        rows.append((date, month, day, leap))
        state[:] = [month, leap, day]
    return rows


def build(cache: Path):
    daily: dict[dt.date, tuple[int, int, int, bool]] = {}
    # 首文件起始状态：1901-01-01 为农历 1900 年十一月十一（次年表内「十二月初一 = 1901-01-20」可反向印证）
    state = [11, False, 0]
    for year in range(FIRST_GREG, LAST_GREG + 1):
        for date, month, day, leap in parse_file(fetch(year, cache), state):
            daily[date] = (year, month, day, leap)
    assert len(daily) == (max(daily) - min(daily)).days + 1, "官方逐日表不连续"

    # 农历年归属：正月初一（含）至下个正月初一（不含）
    cny = {daily[d][0]: d for d in daily if daily[d][1] == 1 and daily[d][2] == 1 and not daily[d][3]}
    base = cny[FIRST_LUNAR]
    lunar_year = {}
    for date, (_, month, day, leap) in daily.items():
        lunar_year[date] = 1900 if date < base else max(y for y in cny if cny[y] <= date)

    # 月首序列（官方表用「重复月序」标记闰月：如 2020-04-23 与 2020-05-23 均为 4th Lunar Month）
    firsts = sorted(
        (date, lunar_year[date], month)
        for date, (_, month, day, _) in daily.items() if day == 1
    )
    month_start: dict[tuple[int, int, bool], dt.date] = {}
    for index, (date, lunar, month) in enumerate(firsts):
        leap = index > 0 and firsts[index - 1][1] == lunar and firsts[index - 1][2] == month
        month_start[(lunar, month, leap)] = date

    leap_first_date = [
        (firsts[index][0], index > 0 and firsts[index - 1][1] == firsts[index][1] and firsts[index - 1][2] == firsts[index][2])
        for index in range(len(firsts))
    ]
    # 每一天的闰月标记：沿用所属月的首日标记
    leap_by_date: dict[dt.date, bool] = {}
    for index, (start, leap) in enumerate(leap_first_date):
        end = leap_first_date[index + 1][0] if index + 1 < len(leap_first_date) else max(daily) + dt.timedelta(days=1)
        offset = 0
        while start + dt.timedelta(days=offset) < end:
            leap_by_date[start + dt.timedelta(days=offset)] = leap
            offset += 1

    table: dict[int, int] = {}
    for y in range(FIRST_LUNAR, LAST_LUNAR + 1):
        starts = sorted((d, m, lp) for (yy, m, lp), d in month_start.items() if yy == y)
        assert len(starts) == 13 if any(lp for _, _, lp in starts) else len(starts) == 12, (y, starts)
        ends = [s[0] for s in starts[1:]] + [month_start[(y + 1, 1, False)]]
        info = 0
        leap_month = next((m for (_, m, lp) in starts if lp), 0)
        lengths = {(m, lp): (end - start).days for (start, m, lp), end in zip(starts, ends)}
        for m in range(1, 13):
            if lengths[(m, False)] == 30:
                info |= 0x10000 >> m
        if leap_month and lengths[(leap_month, True)] == 30:
            info |= 0x10000
        table[y] = info | leap_month

    # 农历 1900 年只补全年初两个月：11 月初一等距回推，12 月初一取自表
    first = min(daily)
    assert first == MIN_DATE and lunar_year[first] == 1900
    start11 = first - dt.timedelta(days=daily[first][2] - 1)
    assert start11 == PARTIAL_MONTH11_START, f"农历 1900 年十一月初一 {start11} 与常量不符"
    start12 = month_start[(1900, 12, False)]
    table[1900] = ((1 << 4) if (start12 - start11).days == 30 else 0) | ((1 << 3) if (base - start12).days == 30 else 0) | 8

    return daily, table, cny, lunar_year, leap_by_date


def year_length(info: int) -> int:
    leap_month = info & 0xF
    return 348 + sum(1 for m in range(1, 13) if info & (0x10000 >> m)) + \
        ((30 if info & 0x10000 else 29) if leap_month else 0)


def replay(date: dt.date, table: dict[int, int]) -> tuple[int, int, int, bool]:
    """按年表重放（与 Kotlin LunarCalendar.of 同一算法）。"""
    base = dt.date(1901, 2, 19)
    if date < base:
        info = table[1900]
        offset = (date - PARTIAL_MONTH11_START).days
        len11 = 30 if info & (1 << 4) else 29
        return (1900, 11, offset + 1, False) if offset < len11 else (1900, 12, offset - len11 + 1, False)
    y, cur = 1901, base
    while (date - cur).days >= year_length(table[y]):
        cur += dt.timedelta(days=year_length(table[y]))
        y += 1
    info = table[y]
    leap_month = info & 0xF
    offset = (date - cur).days
    for m in range(1, 13):
        length = 30 if info & (0x10000 >> m) else 29
        if offset < length:
            return (y, m, offset + 1, False)
        offset -= length
        if leap_month == m:
            leap_length = 30 if info & 0x10000 else 29
            if offset < leap_length:
                return (y, m, offset + 1, True)
            offset -= leap_length
    raise AssertionError(f"{date} 无法落位")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--cache", default="/tmp/hko-lunar", help="官方文本缓存目录（可离线复跑）")
    ap.add_argument("--write", action="store_true", help="写回仓库（年表 + 黄金样本）")
    args = ap.parse_args()
    cache = Path(args.cache)
    cache.mkdir(parents=True, exist_ok=True)
    daily, table, cny, lunar_year, leap_by_date = build(cache)
    print(f"官方逐日表 {len(daily)} 天；农历年表 {min(table)}–{max(table)}（{len(table)} 项）", file=sys.stderr)
    leap_months = {y: info & 0xF for y, info in table.items() if y >= 1901 and info & 0xF}
    print(f"闰月年份数 {len(leap_months)}；近例 {[(y, leap_months[y]) for y in (2020, 2023, 2025, 2028, 2031)]}", file=sys.stderr)

    for date in sorted(daily):
        if date > MAX_DATE:
            break
        got = replay(date, table)
        official = (lunar_year[date], daily[date][1], daily[date][2], leap_by_date.get(date, False))
        if got != official:
            raise SystemExit(f"自检失败：{date} 官方 {official} 重放 {got}")
    print("自检通过：年表重放与官方逐日表逐日一致", file=sys.stderr)

    if not args.write:
        return 0
    years = sorted(table)
    rows = []
    for index in range(0, len(years), 10):
        chunk = years[index:index + 10]
        rows.append("        " + ", ".join(f"0x{table[y]:04x}" for y in chunk) + f", // 农历 {chunk[0]}–{chunk[-1]}")
    text = TABLE_REL.read_text(encoding="utf-8")
    head, rest = text.split("    private val TABLE = intArrayOf(\n", 1)
    _, tail = rest.split("\n    )\n", 1)
    TABLE_REL.write_text(head + "    private val TABLE = intArrayOf(\n" + "\n".join(rows) + "\n    )\n" + tail, encoding="utf-8")
    GOLDEN.parent.mkdir(parents=True, exist_ok=True)
    samples = [d for d in sorted(daily) if d <= MAX_DATE and (d - MIN_DATE).days % 53 == 0]
    lines = [
        "# N-SBAR-001 农历换算黄金样本：公历日期 农历年 月 日 闰(1/0)",
        "# 数据源：香港天文台《公历与农历日期对照表》逐日文本（1901–2100），1901-01-01 起每 53 天一采样",
        "# 由 scripts/gen_lunar_table.py 生成，与 ClockCalendar.kt 的年表同源；任一不符即单测红",
    ]
    lines += [f"{d.isoformat()} {lunar_year[d]} {daily[d][1]} {daily[d][2]} {1 if leap_by_date.get(d, False) else 0}" for d in samples]
    GOLDEN.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"已写回 ClockCalendar.kt 年表与黄金样本（{len(samples)} 条）", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
