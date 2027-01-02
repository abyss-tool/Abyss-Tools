// 猜数字：你想一个 1~100 的整数，模块用二分法来猜（最多 7 次）。
// 只用 L0 的 ui.toast；进度存在模块自己的键值存储里，关掉再打开能接着猜。
var LO = 1, HI = 100;

function read() {
  var lo = anur.store.get("lo"), hi = anur.store.get("hi"), count = anur.store.get("count");
  if (lo == null || hi == null || count == null) return { lo: LO, hi: HI, count: 0 };
  return { lo: parseInt(lo, 10), hi: parseInt(hi, 10), count: parseInt(count, 10) };
}
function save(s) {
  anur.store.set("lo", String(s.lo));
  anur.store.set("hi", String(s.hi));
  anur.store.set("count", String(s.count));
}
function guessOf(s) { return Math.floor((s.lo + s.hi) / 2); }
function broken(s) { return s.lo > s.hi; }
function show(s, noteText) {
  var range = broken(s) ? "对不上了，点重新开始" : s.lo + " ~ " + s.hi;
  anur.ui.render([
    { type: "status", label: "我猜", bind: "{guess}" },
    { type: "status", label: "剩余范围", bind: "{range}" },
    { type: "status", label: "已猜几次", bind: "{count}" },
    { type: "row", items: [
      { type: "button", label: "大了", action: "too_big" },
      { type: "button", label: "小了", action: "too_small" },
      { type: "button", label: "对了", action: "correct" }
    ] },
    { type: "button", label: "重新开始", action: "restart" },
    { type: "note", text: noteText }
  ]);
  anur.ui.state({ guess: broken(s) ? "?" : guessOf(s), range: range, count: s.count });
}

var start = read();
show(start, start.count === 0 ? "想一个 1 到 100 的整数，别告诉我，看我几次猜中" : "接着上次继续");

anur.action("too_big", function () {
  var s = read();
  if (!broken(s)) { s.hi = guessOf(s) - 1; s.count++; save(s); }
  show(s, broken(s) ? "前后回答对不上了，点重新开始再来" : "往小猜");
  return String(guessOf(s));
});
anur.action("too_small", function () {
  var s = read();
  if (!broken(s)) { s.lo = guessOf(s) + 1; s.count++; save(s); }
  show(s, broken(s) ? "前后回答对不上了，点重新开始再来" : "往大猜");
  return String(guessOf(s));
});
anur.action("correct", function () {
  var s = read();
  var times = s.count + 1;
  anur.ui.toast("猜中了！我用了 " + times + " 次");
  show(s, "猜中了，共 " + times + " 次。想好新的数字就点重新开始");
  return "猜中，共 " + times + " 次";
});
anur.action("restart", function () {
  anur.store.del("lo");
  anur.store.del("hi");
  anur.store.del("count");
  var s = { lo: LO, hi: HI, count: 0 };
  show(s, "想好新的数字了？开始吧");
  return "已重置";
});
