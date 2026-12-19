// 自检：只读探测（L0）
var s = anur.cap("device.status", {});
({ ok: true, checks: [{ name: "电量可读", state: s ? "ok" : "fail" }] });
