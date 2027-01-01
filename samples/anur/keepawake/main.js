// 临时不息屏：把「屏幕超时」临时改成选定的分钟数（写系统状态 → 宿主登记回滚票，1 小时后恢复原值）
var KEY = "screen_off_timeout";
var DEGRADED = anur.self.degraded === true;

function minutesOf() {
  var m = parseInt(anur.self.params.minutes, 10);
  return isNaN(m) ? 30 : m;
}

// 毫秒 → 人话（30 秒 / 2 分钟 / 30 分钟）
function describe(ms) {
  if (ms === null || ms === undefined || ms === "" || ms === "null") return "读不到";
  var n = parseInt(ms, 10);
  if (isNaN(n) || n < 0) return "读不到";
  if (n < 60000) return Math.round(n / 1000) + " 秒";
  return Math.round(n / 60000) + " 分钟";
}

function showCard(note) {
  var current = anur.cap("settings.system.read", { key: KEY });
  anur.ui.render([
    { type: "status", "label": "当前息屏", "bind": "{current}" },
    { type: "status", "label": "临时改为", "bind": "{target}" },
    { type: "select", "param": "minutes", "label": "息屏时长" },
    { type: "button", "label": "临时不息屏", "action": "apply" },
    { type: "note", "text": note }
  ]);
  anur.ui.state({ current: describe(current), target: minutesOf() + " 分钟" });
}

// 入口顶层：会话打开时读一次当前值显示出来
showCard(DEGRADED ? "演示模式（" + anur.self.degradeReason + "）：不会修改设置" : "把息屏时长临时改长，1 小时后恢复原值");

anur.action("apply", function () {
  var minutes = minutesOf();
  if (DEGRADED) {
    anur.ui.toast("演示模式：不会修改系统设置");
    showCard("演示模式（" + anur.self.degradeReason + "）：没有写入任何设置");
    return "demo:" + minutes;
  }
  anur.cap("settings.system.write", { key: KEY, value: String(minutes * 60000) });
  anur.ui.toast("息屏时长临时改为 " + minutes + " 分钟，1 小时后恢复");
  showCard("写系统状态（L1）· 已登记回滚票，1 小时后恢复");
  return "done:" + minutes;
});
