// 自检：只读探测（自检会话只允许 L0 能力）—— 不发网络请求，只确认 https 校验口径在位
var rejected = false;
try {
  anur.cap("net.fetch", { url: "http://example.invalid/", maxBytes: 256 });
} catch (e) {
  rejected = true;
}
({
  ok: true,
  checks: [{ name: "拒绝非 https 请求", state: rejected ? "ok" : "degraded", note: rejected ? "http 被拒" : "http 未被拒" }]
});
