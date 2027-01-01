// 自检：只读探测（自检会话只允许 L0 能力）—— 读一次真实电量，确认 dumpsys battery 解析可用
var s = anur.cap("device.status", {});
({
  ok: true,
  checks: [{ name: "读取电量状态", state: s && s.levelPercent !== undefined ? "ok" : "degraded", note: "当前 " + (s && s.levelPercent) + "%" }]
});
