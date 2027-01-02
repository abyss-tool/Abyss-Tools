#!/usr/bin/env python3
"""nexus_device_acceptance.py —— 归墟引擎真机验收执行器（QA-009 §4，T-01～T-08）。

定位：把 QA-009 的「真机矩阵（待执行）」变成**可执行、可留证**的验收流程。
本地沙箱没有设备，因此脚本只做两件事：
  1. `--self-test`：纯函数自测（命令构造 / 输出解析 / 判据聚合），不碰 adb；
  2. `--execute --serial <serial>`：在真实设备上跑可自动化的用例，产出
     Markdown + JSON 证据（默认 `build/nexus-acceptance/`），并把需要人工
     配合的用例如实标 `MANUAL`，绝不假装通过。

安全与纪律：
  - 默认 **dry-run**：没有 `--execute` 绝不执行 adb；没有 `--serial` 绝不猜设备。
  - 启动命令镜像 `NexusStartSpec.shellCommand()`：保留 `BOOTCLASSPATH`、
    只 unset `CLASSPATH`；T-07 才是「清空 BOOTCLASSPATH」的坏输入夹具。
  - **就绪判据（ADR-027，2027-01-02 修订）**：常驻服务不再挂 ServiceManager，改以
    `pidof abyss_nexusd` 的活进程集合 + `NEXUS: ready pid=… uid=…` 日志行判定，且日志 pid
    必须仍在活进程集合内；后台拉起形态与宿主 `NexusStarter.wirelessStartShell` 一致
    （顶层 shell 派生 `setsid`/`nohup … </dev/null >/dev/null 2>&1 &`，adb shell 会话立即返回）。
  - 证据里**不记录命令明文**：`-Djava.class.path=<apk>` 一律脱敏成 `<apk>`
    （N-NXS-002 FR-010 / V-020 口径）。
  - 所有 adb 调用都走参数数组，绝不过 shell；远程命令只做本仓自己的
    `abyss_nexusd` 生命周期，不触碰其它进程。

用法：
  python3 tools/nexus_device_acceptance.py --list
  python3 tools/nexus_device_acceptance.py                       # dry-run 计划
  python3 tools/nexus_device_acceptance.py --execute --serial <serial>
  python3 tools/nexus_device_acceptance.py --execute --serial <serial> --allow-manual
  python3 tools/nexus_device_acceptance.py --self-test

退出码：0 = 通过（MANUAL 已用 --allow-manual 豁免）；1 = FAIL；
2 = 仍有 MANUAL 待人工；3 = 环境/参数错误（无 adb / 无设备 / 无 apk）。
"""

from __future__ import annotations

import argparse
import json
import re
import shlex
import subprocess
import sys
import time
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path

SERVICE_NAME = "abyss_nexus"
NICE_NAME = "abyss_nexusd"
MAIN_CLASS = "com.abyss.tools.nexus.NexusMain"
APP_PROCESS = "/system/bin/app_process"
DEFAULT_PACKAGE = "com.abyss.tools"
LOG_TAG = "NEXUS"

PASS = "PASS"
FAIL = "FAIL"
MANUAL = "MANUAL"
SKIP = "SKIP"

# ADR-027（2027-01-02）起常驻服务不再挂 ServiceManager（SELinux 拒绝 shell 域 addService），
# Binder 经宿主 NexusBinderProvider 交接——就绪判据改为「abyss_nexusd 进程存在 + ready 日志行」，
# `service check abyss_nexus` 已恒为 not found，保留常量只为历史报告可读。
READY_RE = re.compile(r"ready\s+pid=(\d+)\s+uid=(\d+)")
CLASSPATH_RE = re.compile(r"-Djava\.class\.path=(\S+)")


# ── 纯函数（可自测）────────────────────────────────────────────────


def build_command(apk: str, *, drop_boot: bool = False) -> str:
    """构造 app_process 启动命令（镜像 NexusStartSpec.shellCommand）。

    drop_boot=True 时追加 `-u BOOTCLASSPATH`，用于 T-07 坏输入夹具。
    """
    if not apk or not apk.strip():
        raise ValueError("apk 路径为空")
    tokens = [
        APP_PROCESS,
        f"-Djava.class.path={apk.strip()}",
        "/system/bin",
        f"--nice-name={NICE_NAME}",
        MAIN_CLASS,
    ]
    unset = ["CLASSPATH"] + (["BOOTCLASSPATH"] if drop_boot else [])
    # 与 NexusStartSpec.shellCommand() 同形：env / -u 不加引号，其余 token 单引号包裹。
    head = "env " + " ".join(f"-u {name}" for name in unset) + " "
    return head + " ".join(shlex.quote(t) for t in tokens)


def redact_command(command: str) -> str:
    """证据脱敏：APK 路径替换成 <apk>，不外泄设备路径细节。"""
    return CLASSPATH_RE.sub("-Djava.class.path=<apk>", command)


def parse_proc_status_uid(output: str) -> int | None:
    """`/proc/<pid>/status` 的 `Uid:\t<real>\t<effective>\t...` 行 → real uid；解析不出返回 None（fail-closed）。"""
    for line in (output or "").splitlines():
        if line.startswith("Uid:"):
            toks = line.split()
            if len(toks) >= 2 and toks[1].isdigit():
                return int(toks[1])
    return None


def parse_pidof_output(output: str) -> list[int]:
    """`pidof abyss_nexusd` 输出 → pid 列表（空白分隔的正整数；无输出 / 非数字 → []，fail-closed）。"""
    pids: list[int] = []
    for tok in (output or "").split():
        if tok.isdigit() and int(tok) > 0:
            pids.append(int(tok))
    return sorted(set(pids))


def launch_command(command: str, *, su: bool) -> str:
    """与宿主 `NexusStarter.wirelessStartShell` 同形态的设备端启动命令（ADR-027 §1）：
    由顶层 shell 直接派生后台作业，重定向只落在后台作业上（`</dev/null` 显式关闭 stdin），
    顶层 shell 不等待、adb shell 会话立即结束；优先 setsid，无则 nohup。"""
    inner = f"su -c {shlex.quote(command)}" if su else command
    job = f"sh -c {shlex.quote(inner)} </dev/null >/dev/null 2>&1 &"
    return (
        "if command -v setsid >/dev/null 2>&1; then\n"
        f"  setsid {job}\n"
        "else\n"
        f"  nohup {job}\n"
        "fi"
    )


def parse_ready_logcat(line: str) -> tuple[int, int] | None:
    """NexusMain 的 `ready pid=... uid=...` 日志解析。"""
    m = READY_RE.search(line or "")
    if not m:
        return None
    return int(m.group(1)), int(m.group(2))


def parse_proc_environ(raw: bytes) -> dict[str, str]:
    """/proc/<pid>/environ（NUL 分隔）解析；坏行忽略，不猜。"""
    env: dict[str, str] = {}
    for item in (raw or b"").split(b"\x00"):
        if not item:
            continue
        text = item.decode("utf-8", "replace")
        if "=" not in text:
            continue
        key, _, value = text.partition("=")
        if key:
            env[key] = value
    return env


def bootenv_verdict(env: dict[str, str]) -> tuple[bool, list[str]]:
    """BOOTCLASSPATH 继承判据：非空 BOOTCLASSPATH 且无 CLASSPATH。"""
    problems: list[str] = []
    if not env.get("BOOTCLASSPATH", "").strip():
        problems.append("BOOTCLASSPATH 缺失或为空")
    if "CLASSPATH" in env:
        problems.append("CLASSPATH 未 unset")
    return not problems, problems


def aggregate(statuses: dict[str, str]) -> int:
    """退出码：FAIL=1 > MANUAL=2 > 其它=0（SKIP 不阻塞）。"""
    values = set(statuses.values())
    if FAIL in values:
        return 1
    if MANUAL in values:
        return 2
    return 0


def render_markdown(
    *,
    device: dict[str, str],
    checks: list["CheckResult"],
    started_at: str,
) -> str:
    lines = [
        "# 归墟引擎真机验收证据",
        "",
        f"- 生成时间：{started_at}",
        f"- 设备：{device.get('serial', '-')} · SDK {device.get('sdk', '-')} · "
        f"shell uid {device.get('uid', '-')}",
        f"- 版本：{device.get('release', '-')} / {device.get('fingerprint', '-')}",
        "",
        "| 用例 | 结论 | 证据 |",
        "|---|---|---|",
    ]
    for c in checks:
        evidence = "<br>".join(c.evidence) if c.evidence else "—"
        lines.append(f"| {c.check_id} {c.title} | {c.status} | {evidence} |")
    lines += ["", "> MANUAL 项需人工执行后回填；未执行前不得改为通过。"]
    return "\n".join(lines) + "\n"


def render_json(
    *,
    device: dict[str, str],
    checks: list["CheckResult"],
    started_at: str,
    exit_code: int,
) -> str:
    return json.dumps(
        {
            "startedAt": started_at,
            "device": device,
            "checks": [
                {"id": c.check_id, "title": c.title, "status": c.status, "evidence": c.evidence}
                for c in checks
            ],
            "exitCode": exit_code,
        },
        ensure_ascii=False,
        indent=2,
    ) + "\n"


def self_test() -> int:
    cases: list[tuple[str, bool]] = []

    def case(name: str, ok: bool) -> None:
        cases.append((name, ok))
        if not ok:
            print(f"  ✗ {name}")

    cmd = build_command("/data/app/base.apk")
    case("命令保留 CLASSPATH unset", "env -u CLASSPATH" in cmd)
    case("命令不 unset BOOTCLASSPATH", "BOOTCLASSPATH" not in cmd)
    case("命令带 nice-name", f"--nice-name={NICE_NAME}" in cmd)
    case("命令带主类", MAIN_CLASS in cmd)
    case("命令带 apk", "-Djava.class.path=/data/app/base.apk" in cmd)

    bad = build_command("/data/app/base.apk", drop_boot=True)
    case("T-07 夹具清空 BOOTCLASSPATH", "-u BOOTCLASSPATH" in bad)

    tricky = "/data/app/a b'c.apk"
    quoted = build_command(tricky)
    case("路径含空格引号可往返", shlex.split(quoted)[-4] == f"-Djava.class.path={tricky}")


    case("ready 日志解析", parse_ready_logcat("I/NEXUS: ready pid=123 uid=2000") == (123, 2000))
    # ADR-027 后就绪探测：abyss_nexusd 进程集合（替代 service check）
    case("pidof 单 pid", parse_pidof_output("12345\n") == [12345])
    case("pidof 多 pid 去重排序", parse_pidof_output("77 12 77") == [12, 77])
    case("pidof 无输出 → []", parse_pidof_output("") == [])
    case("/proc status Uid 解析 real uid", parse_proc_status_uid("Name:\tabyss_nexusd\nUid:\t2000\t2000\t2000\t2000\n") == 2000)
    case("/proc status 无 Uid 行 → None", parse_proc_status_uid("Name:\tx\n") is None)
    case("pidof 垃圾输出不当作 pid", parse_pidof_output("abc 0 -5 2.5") == [])
    # ADR-027 §1 启动命令形态：顶层 shell 派生后台作业、stdin 显式关闭、setsid 优先
    _lc = launch_command("env -u CLASSPATH /system/bin/app_process x", su=False)
    case("启动命令：setsid / nohup 双分支", "if command -v setsid" in _lc and "  setsid sh -c" in _lc and "  nohup sh -c" in _lc)
    case("启动命令：stdin 显式关闭 + 后台作业", "</dev/null >/dev/null 2>&1 &" in _lc and _lc.rstrip().endswith("fi"))
    case("启动命令：不带 adb shell 前缀（设备端直跑）", not _lc.startswith("adb "))
    case("启动命令：su 路径包在 sh -c 内", "su -c " in launch_command("id", su=True))
    case("ready 坏日志返回 None", parse_ready_logcat("I/NEXUS: publish failed") is None)

    env = parse_proc_environ(b"BOOTCLASSPATH=/x\x00CLASSPATH=/y\x00OTHER=z\x00")
    case("environ 解析", env == {"BOOTCLASSPATH": "/x", "CLASSPATH": "/y", "OTHER": "z"})
    case("environ 坏行忽略", parse_proc_environ(b"NOEQUAL\x00") == {})
    ok, why = bootenv_verdict(env)
    case("BOOTCLASSPATH 继承但 CLASSPATH 未清 → 拒绝", not ok and any("CLASSPATH" in w for w in why))
    ok2, _ = bootenv_verdict({"BOOTCLASSPATH": "/x"})
    case("仅 BOOTCLASSPATH 继承 → 通过", ok2)
    ok3, why3 = bootenv_verdict({"BOOTCLASSPATH": ""})
    case("空 BOOTCLASSPATH → 拒绝", not ok3 and any("缺失" in w for w in why3))

    red = redact_command(cmd)
    case("证据脱敏 APK 路径", "-Djava.class.path=<apk>" in red and "/data/app/base.apk" not in red)
    case("证据保留命令骨架", "app_process" in red)

    case("聚合 FAIL 优先", aggregate({"a": PASS, "b": FAIL}) == 1)
    case("聚合 MANUAL 待办", aggregate({"a": PASS, "b": MANUAL}) == 2)
    case("聚合 SKIP 不阻塞", aggregate({"a": SKIP, "b": PASS}) == 0)
    case("聚合全绿", aggregate({"a": PASS}) == 0)

    md = render_markdown(
        device={"serial": "X", "sdk": "33", "uid": "2000", "release": "13", "fingerprint": "fp"},
        checks=[CheckResult("T-01", "无线调试启动", PASS, ["service found"])],
        started_at="2026-12-13T00:00:00Z",
    )
    case("报告含用例与结论", "T-01" in md and "PASS" in md)
    js = render_json(
        device={"serial": "X"},
        checks=[CheckResult("T-01", "x", PASS, [])],
        started_at="t",
        exit_code=0,
    )
    case("报告 JSON 可解析", json.loads(js)["exitCode"] == 0)

    try:
        build_command("")
        case("空 apk 路径必须报错", False)
    except ValueError:
        case("空 apk 路径必须报错", True)

    passed = sum(1 for _, ok in cases if ok)
    print(f"[self-test] ✓ {passed}/{len(cases)} 例符合预期（命令 / 解析 / 判据 / 证据 / 聚合）")
    return 0 if passed == len(cases) else 1


# ── 设备执行（只在 --execute 时调用）──────────────────────────────


@dataclass
class CheckResult:
    check_id: str
    title: str
    status: str
    evidence: list[str] = field(default_factory=list)


class AdbError(RuntimeError):
    pass


class Device:
    def __init__(self, serial: str, timeout: int):
        self.serial = serial
        self.timeout = timeout
        self.pre_launch_pids: set[int] = set()  # 拉起前已存在的 abyss_nexusd pid（就绪探测排除）

    def run(self, args: list[str], *, timeout: int | None = None, binary: bool = False):
        argv = ["adb", "-s", self.serial, *args]
        try:
            proc = subprocess.run(
                argv,
                capture_output=True,
                timeout=timeout or self.timeout,
                check=False,
            )
        except FileNotFoundError as e:
            raise AdbError("未找到 adb，请安装 Android platform-tools") from e
        except subprocess.TimeoutExpired as e:
            raise AdbError(f"adb 超时：{' '.join(args[:2])}") from e
        out = proc.stdout if binary else proc.stdout.decode("utf-8", "replace")
        err = proc.stderr if binary else proc.stderr.decode("utf-8", "replace")
        return proc.returncode, out, err

    def shell(self, remote: str, *, timeout: int | None = None, su: bool = False):
        args = ["shell", *(["su", "-c", remote] if su else [remote])]
        return self.run(args, timeout=timeout)

    def shell_binary(self, remote: str, *, su: bool = False):
        args = ["shell", *(["su", "-c", remote] if su else [remote])]
        return self.run(args, timeout=10, binary=True)

    def getprop(self, name: str) -> str:
        _, out, _ = self.run(["shell", "getprop", name], timeout=10)
        return out.strip()

    def uid(self) -> int | None:
        _, out, _ = self.run(["shell", "id", "-u"], timeout=10)
        try:
            return int(out.strip())
        except ValueError:
            return None

    def has_su(self) -> bool:
        try:
            rc, out, _ = self.shell("id -u", su=True, timeout=10)
            return rc == 0 and out.strip() == "0"
        except AdbError:
            return False

    def stop_service(self, *, su: bool) -> None:
        """只回收本仓自己的 abyss_nexusd（名字唯一，不误伤其它进程）。"""
        for use_su in ({su, False} if su else {False}):
            try:
                self.shell(f"pkill -x {NICE_NAME}", su=use_su, timeout=10)
            except AdbError:
                continue

    def daemon_pids(self) -> list[int] | None:
        """活着的 abyss_nexusd pid 列表；adb 失败返回 None（fail-closed，不等于「不存在」）。"""
        try:
            _, out, _ = self.shell(f"pidof {NICE_NAME}", timeout=10)
        except AdbError:
            return None
        return parse_pidof_output(out)

    def service_present(self) -> bool | None:
        """ADR-027 后的就绪探测：abyss_nexusd 进程存在（替代 ServiceManager 注册检查）。"""
        pids = self.daemon_pids()
        return None if pids is None else bool(pids)

    def wait_ready(self, timeout: int) -> tuple[bool | None, int | None, int | None]:
        """返回 (进程存在, ready 日志 pid, 进程 real uid)。就绪 = 日志 pid 是**本次拉起后新出现**的活进程，
        且其 /proc/<pid>/status 的 real uid 可读（不信任日志自报的 uid——复审 P2-6）。"""
        def probe() -> tuple[bool | None, int | None, int | None]:
            pids = self.daemon_pids()
            present = None if pids is None else bool(pids)
            pid, _log_uid = self.read_ready_identity()
            if pid is not None and (pids is None or pid not in pids or pid in self.pre_launch_pids):
                # 日志里的 ready 行来自已退出的旧进程 / 拉起前就存在的进程（宿主再拉起、残留）——不算就绪
                pid = None
            uid = self.read_proc_uid(pid) if pid is not None else None
            if pid is not None and uid is None:
                pid = None  # 读不到 uid 就不判就绪（fail-closed）
            return present, pid, uid

        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            present, pid, uid = probe()
            if present is True and pid is not None:
                return True, pid, uid
            time.sleep(0.5)
        return probe()

    def read_proc_uid(self, pid: int | None) -> int | None:
        if pid is None:
            return None
        try:
            _, out, _ = self.shell(f"cat /proc/{int(pid)}/status", timeout=10)
        except AdbError:
            return None
        return parse_proc_status_uid(out)

    def read_ready_identity(self) -> tuple[int | None, int | None]:
        try:
            _, out, _ = self.shell(f"logcat -d -s {LOG_TAG}:I", timeout=10)
        except AdbError:
            return None, None
        for line in reversed(out.splitlines()):
            parsed = parse_ready_logcat(line)
            if parsed:
                return parsed
        return None, None

    def clear_logcat(self) -> None:
        try:
            self.run(["logcat", "-c"], timeout=10)
        except AdbError:
            pass

    def read_environ(self, pid: int, *, su: bool) -> dict[str, str]:
        for use_su in (su, False):
            try:
                _, raw, _ = self.shell_binary(f"cat /proc/{pid}/environ", su=use_su)
            except AdbError:
                continue
            if raw:
                return parse_proc_environ(raw)
        return {}

    def logcat_tail(self, limit: int = 40) -> list[str]:
        try:
            _, out, _ = self.shell(f"logcat -d -s {LOG_TAG}:I", timeout=10)
        except AdbError:
            return []
        lines = [ln for ln in out.splitlines() if ln.strip()]
        return lines[-limit:]


def start_background(device: Device, command: str, *, su: bool) -> None:
    """后台拉起 app_process（adb shell 会等前台命令，必须 &）。
    先回收旧进程并记下拉起前的 pid 集合（通常为空），就绪探测只认之后新出现的 pid。"""
    device.stop_service(su=su)
    device.pre_launch_pids = set(device.daemon_pids() or [])
    device.clear_logcat()
    device.shell(launch_command(command, su=su), timeout=10)


def check_t01(device: Device, apk: str, timeout: int) -> CheckResult:
    c = CheckResult("T-01", "无线调试 · shell 启动", FAIL)
    if device.uid() != 2000:
        c.status = SKIP
        c.evidence = [f"adb shell uid={device.uid()}（需 2000）"]
        return c
    command = build_command(apk)
    start_background(device, command, su=False)
    present, pid, uid = device.wait_ready(timeout)
    c.evidence = [
        f"abyss_nexusd 进程存在 → {present}（ADR-027：不再挂 ServiceManager）",
        f"ready pid={pid} uid={uid}",
        f"命令骨架：{redact_command(command)}",
    ]
    if present is True and uid == 2000:
        c.status = PASS
    else:
        c.evidence += device.logcat_tail(10)
    device.stop_service(su=False)
    return c


def check_t02(device: Device, apk: str, timeout: int) -> CheckResult:
    c = CheckResult("T-02", "Root · su 启动", SKIP)
    if not device.has_su():
        c.evidence = ["设备无 su（或拒绝授权），本用例不适用"]
        return c
    command = build_command(apk)
    start_background(device, command, su=True)
    present, pid, uid = device.wait_ready(timeout)
    c.status = FAIL
    c.evidence = [
        f"abyss_nexusd 进程存在 → {present}（ADR-027：不再挂 ServiceManager）",
        f"ready pid={pid} uid={uid}",
        f"命令骨架：{redact_command(command)}",
    ]
    if present is True and uid == 0:
        c.status = PASS
    else:
        c.evidence += device.logcat_tail(10)
    device.stop_service(su=True)
    return c


def check_t03(device: Device, apk: str, timeout: int) -> CheckResult:
    c = CheckResult("T-03", "BOOTCLASSPATH 继承", MANUAL)
    start_background(device, build_command(apk), su=False)
    present, pid, uid = device.wait_ready(timeout)
    if present is not True or pid is None:
        c.status = FAIL
        c.evidence = [f"服务未就绪：service={present} pid={pid}"] + device.logcat_tail(8)
        device.stop_service(su=False)
        return c
    env = device.read_environ(pid, su=device.has_su())
    if not env:
        c.evidence = [
            f"pid={pid}，但 /proc/{pid}/environ 不可读（需 root 或同 uid）",
            "请在已 root 设备重跑，或人工执行 cat /proc/<pid>/environ",
        ]
        device.stop_service(su=False)
        return c
    ok, problems = bootenv_verdict(env)
    c.status = PASS if ok else FAIL
    c.evidence = [
        f"BOOTCLASSPATH={'非空' if env.get('BOOTCLASSPATH') else '空'}",
        f"CLASSPATH={'存在' if 'CLASSPATH' in env else '已 unset'}",
        *(problems or ["继承合规"]),
    ]
    device.stop_service(su=False)
    return c


def check_t07(device: Device, apk: str, timeout: int) -> CheckResult:
    c = CheckResult("T-07", "清空 BOOTCLASSPATH 必须拒绝", FAIL)
    command = build_command(apk, drop_boot=True)
    start_background(device, command, su=False)
    present, pid, _ = device.wait_ready(min(timeout, 8))
    c.evidence = [f"abyss_nexusd 进程存在 → {present}（ADR-027：不再挂 ServiceManager）", f"ready pid={pid}"]
    if present is True or pid is not None:
        c.evidence += ["坏输入竟然发布了 Binder —— 违反 fail-closed"] + device.logcat_tail(10)
    else:
        c.status = PASS
        c.evidence += ["未发布 Binder、无 ready 日志（符合 EnvMissing 语义）"]
        c.evidence += device.logcat_tail(6)
    device.stop_service(su=False)
    return c


def manual_check(check_id: str, title: str, steps: list[str]) -> CheckResult:
    return CheckResult(check_id, title, MANUAL, steps)


def run_acceptance(args: argparse.Namespace) -> int:
    device = Device(args.serial, args.timeout)
    started_at = datetime.now(timezone.utc).isoformat()
    apk = args.apk
    if not apk:
        _, out, _ = device.run(["shell", "pm", "path", args.package], timeout=15)
        apk = next((ln.removeprefix("package:") for ln in out.splitlines() if ln.startswith("package:")), "")
    if not apk:
        print(f"[env] 无法解析 {args.package} 的 APK 路径（是否已安装？可用 --apk 指定）", file=sys.stderr)
        return 3

    sdk = device.getprop("ro.build.version.sdk")
    device_info = {
        "serial": args.serial,
        "sdk": sdk or "-",
        "release": device.getprop("ro.build.version.release") or "-",
        "fingerprint": device.getprop("ro.build.fingerprint") or "-",
        "uid": str(device.uid() or "-"),
        "package": args.package,
        "apk": "<apk>",
    }
    print(f"[env] {device_info['serial']} · SDK {device_info['sdk']} · uid {device_info['uid']}")

    selected = {s.strip() for s in (args.only or "").split(",") if s.strip()}
    checks: list[CheckResult] = []

    def want(check_id: str) -> bool:
        return not selected or check_id in selected

    if want("T-01"):
        checks.append(check_t01(device, apk, args.timeout))
    if want("T-02"):
        checks.append(check_t02(device, apk, args.timeout))
    if want("T-03"):
        checks.append(check_t03(device, apk, args.timeout))
    if want("T-04"):
        checks.append(
            manual_check(
                "T-04",
                "端到端取权",
                [
                    "打开 Shizuku 工具箱 → 归墟引擎，确认相位 Ready",
                    "进入任一需特权的功能完成取权，观察人话提示",
                    "回控制台核对审计事件新增且不含命令明文",
                ],
            )
        )
    if want("T-05"):
        checks.append(
            manual_check(
                "T-05",
                "吊销后重连",
                [
                    "记录一次取权的 grantId（宿主调试日志）",
                    "宿主吊销该 grant，再发起一次取权",
                    "确认旧 binder 不被复用、拒绝原因明确",
                ],
            )
        )
    if want("T-06"):
        checks.append(
            manual_check(
                "T-06",
                "旧插件 fail-closed",
                [
                    "安装旧版插件（不带 PrivilegeClient）",
                    "触发需要特权的动作",
                    "确认提示升级、不静默成功",
                ],
            )
        )
    if want("T-07"):
        checks.append(check_t07(device, apk, args.timeout))
    if want("T-08"):
        checks.append(
            manual_check(
                "T-08",
                "follow / persist 未实测不声明",
                [
                    "控制台 Provider 行确认 ABYSS_NEXUS 只标 BASELINE_CAPS",
                    "nexus_invariant_gate.py 已在 CI 守卫（本脚本不重复静态断言）",
                    "真机未验证前，能力位不得出现 follow / persist",
                ],
            )
        )

    # 证据附件：NEXUS 日志尾（不含用户终端输入）
    tail = device.logcat_tail(20)
    if tail:
        for c in checks:
            if c.status in (FAIL, MANUAL):
                c.evidence = c.evidence + [f"logcat: {ln}" for ln in tail[:5]]

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "report.md").write_text(
        render_markdown(device=device_info, checks=checks, started_at=started_at),
        encoding="utf-8",
    )
    exit_code = aggregate({c.check_id: c.status for c in checks})
    if args.allow_manual:
        exit_code = 1 if any(c.status == FAIL for c in checks) else 0
    (out_dir / "report.json").write_text(
        render_json(device=device_info, checks=checks, started_at=started_at, exit_code=exit_code),
        encoding="utf-8",
    )

    print()
    for c in checks:
        print(f"[{c.status}] {c.check_id} {c.title}")
        for ln in c.evidence[:3]:
            print(f"    {ln}")
    print(f"\n证据已写入 {out_dir/'report.md'} 与 report.json；退出码 {exit_code}")
    return exit_code


def list_matrix() -> int:
    rows = [
        ("T-01", "无线调试 · shell 启动", "自动", "adb shell uid=2000"),
        ("T-02", "Root · su 启动", "自动", "设备有 su"),
        ("T-03", "BOOTCLASSPATH 继承", "自动（需同 uid/root 读 environ）", "T-01 启动后"),
        ("T-04", "端到端取权", "MANUAL", "应用内操作 + 审计核对"),
        ("T-05", "吊销后重连", "MANUAL", "宿主 grant 生命周期"),
        ("T-06", "旧插件 fail-closed", "MANUAL", "旧版插件"),
        ("T-07", "清空 BOOTCLASSPATH", "自动", "坏输入夹具"),
        ("T-08", "follow / persist 不声明", "MANUAL + 静态门禁", "控制台核对"),
    ]
    print("用例\t结论方式\t前置")
    for r in rows:
        print("\t".join(r))
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="归墟引擎真机验收执行器（QA-009 §4）")
    parser.add_argument("--self-test", action="store_true", help="纯函数自测，不碰 adb")
    parser.add_argument("--list", action="store_true", help="只列用例矩阵")
    parser.add_argument("--execute", action="store_true", help="真正执行 adb（默认 dry-run）")
    parser.add_argument("--serial", help="adb -s 设备序列号")
    parser.add_argument("--package", default=DEFAULT_PACKAGE, help=f"包名（默认 {DEFAULT_PACKAGE}）")
    parser.add_argument("--apk", help="APK 路径（默认 pm path 解析）")
    parser.add_argument("--out-dir", default="build/nexus-acceptance", help="证据输出目录")
    parser.add_argument("--timeout", type=int, default=25, help="Binder 就绪等待秒数")
    parser.add_argument("--only", help="只跑指定用例，逗号分隔，如 T-01,T-07")
    parser.add_argument("--allow-manual", action="store_true", help="MANUAL 不阻塞退出码")
    args = parser.parse_args()

    if args.self_test:
        return self_test()
    if args.list:
        return list_matrix()
    if not args.execute:
        print("dry-run：未执行任何 adb 命令。加 --execute --serial <serial> 才会跑；--list 查看矩阵。")
        return 0
    if not args.serial:
        print("参数错误：--execute 必须同时提供 --serial <serial>", file=sys.stderr)
        return 3
    try:
        return run_acceptance(args)
    except AdbError as e:
        print(f"[env] {e}", file=sys.stderr)
        return 3


if __name__ == "__main__":
    sys.exit(main())
