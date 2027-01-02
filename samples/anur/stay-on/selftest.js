// 自检：只读探测（自检会话只允许 L0 能力）。这里只确认沙箱可用，不做任何别的事。
({
  ok: true,
  checks: [{ name: "脚本沙箱", state: typeof anur === "object" ? "ok" : "degraded", note: "anur 宿主对象" + (typeof anur === "object" ? "可用" : "缺失") }]
});
