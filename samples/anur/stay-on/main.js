// 充电常亮：把 stay_on_while_plugged_in 写成 交流电 / USB / 任何电源（写系统状态 → 宿主登记回滚票，1 小时自动恢复原值）
// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
var SCOPES = { ac: ["1", "交流电"], usb: ["2", "USB"], all: ["7", "任何电源"] };
var KEY = "stay_on_while_plugged_in";
var DEGRADED = anur.self.degraded === true;

// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }

var view = {
  current: "未读取",
  note: DEGRADED ? "演示模式：" + anur.self.degradeReason : "只影响充电时的屏幕超时，不动其他设置"
};

function card() {
  anur.ui.render([
    { type: "status", "label": "当前设置", "bind": "{current}" },
    { type: "select", param: "scope", label: "常亮范围" },
    { type: "button", label: "开启（1 小时后恢复）", action: "enable" },
    { type: "note", bind: "{note}" }
  ]);
  anur.ui.state(view);
}

function describe(v) {
  if (v == null || v === "" || v === "null") return "未设置（充电时不常亮）";
  if (v === "1") return "交流电";
  if (v === "2") return "USB";
  if (v === "7") return "任何电源";
  return String(v);
}

card();

anur.action("enable", function () {
  var scope = anur.self.params.scope || "all";
  var pick = SCOPES[scope] || SCOPES.all;
  if (DEGRADED) {
    anur.ui.toast("演示模式：不会修改设置");
    view.note = "演示模式（" + anur.self.degradeReason + "）：没有写入任何设置";
    card();
    return "demo:" + scope;
  }
  try {
    anur.cap("settings.global.write", { key: KEY, value: pick[0] });
    view.current = describe(anur.cap("settings.global.read", { key: KEY }));
    view.note = "已写入：" + pick[1] + " · 写系统状态（L1），已登记回滚票，1 小时后恢复原值";
    anur.ui.toast("充电时常亮已开启（" + pick[1] + "），1 小时后恢复");
    card();
    return "done:" + scope;
  } catch (e) {
    anur.ui.toast("写入失败：" + reason(e));
    view.note = "写入失败：" + reason(e);
    card();
    return "error";
  }
});
