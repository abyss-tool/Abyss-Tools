// 自检：只读探测（自检会话只允许 L0 能力）。本模块唯一的 L0 能力是 ui.toast，这里只确认沙箱可用。
({
  ok: true,
  checks: [{ name: "脚本沙箱", state: typeof anur === "object" ? "ok" : "degraded", note: "anur 宿主对象" + (typeof anur === "object" ? "可用" : "缺失") }]
});
