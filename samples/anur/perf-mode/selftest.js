// 自检：只读探测（自检会话只允许 L0 能力）
var current = anur.cap("settings.global.read", { key: "window_animation_scale" });
({
  ok: true,
  checks: [
    { name: "读取系统设置", state: current !== null ? "ok" : "degraded", note: "当前值 " + current }
  ]
});
