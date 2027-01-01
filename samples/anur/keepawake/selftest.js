// 自检：只读探测（自检会话只允许 L0 能力）—— 读一次屏幕超时，确认设置读取链路可用
var timeout = anur.cap("settings.system.read", { key: "screen_off_timeout" });
({
  ok: true,
  checks: [{ name: "读取屏幕超时", state: timeout !== null && timeout !== "null" ? "ok" : "degraded", note: "当前值 " + timeout }]
});
