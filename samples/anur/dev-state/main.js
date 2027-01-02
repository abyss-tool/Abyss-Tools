// 开发者状态速查：只读几项常用开关（全部是 L0 的 settings.*.read），分两个按钮各查一组，
// 避免一个动作里串行做太多事（单次动作预算 3 秒）。
var DEGRADED = anur.self.degraded === true;
var LOCATION = { "0": "已关闭", "1": "仅设备", "2": "省电", "3": "高精度" };

// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }
function readSetting(ns, key) {
  try {
    return anur.cap(ns, { key: key });
  } catch (e) {
    anur.ui.toast("读 " + key + " 失败：" + reason(e));
    return null;
  }
}
function onOff(v) {
  if (v == null || v === "" || v === "null") return "未设置";
  return (v === "1" || v === "true") ? "已开启" : "已关闭";
}
var view = { adb: "点按钮查询", adbwifi: "点按钮查询", devopts: "点按钮查询", stayon: "点按钮查询",
             saver: "点按钮查询", location: "点按钮查询", boots: "点按钮查询",
             updated: DEGRADED ? "演示模式：" + anur.self.degradeReason : "点按钮读取当前值，只读不改" };

function card() {
  anur.ui.render([
    { type: "status", label: "USB 调试", bind: "{adb}" },
    { type: "status", label: "无线调试", bind: "{adbwifi}" },
    { type: "status", label: "开发者选项", bind: "{devopts}" },
    { type: "status", label: "充电时屏幕常亮", bind: "{stayon}" },
    { type: "status", label: "省电模式", bind: "{saver}" },
    { type: "status", label: "位置信息", bind: "{location}" },
    { type: "status", label: "累计开机次数", bind: "{boots}" },
    { type: "row", items: [
      { type: "button", label: "查调试选项", action: "dev_options" },
      { type: "button", label: "查电源与位置", action: "power_and_location" }
    ] },
    { type: "note", bind: "{updated}" }
  ]);
  anur.ui.state(view);
}
card();

anur.action("dev_options", function () {
  view.adb = onOff(readSetting("settings.global.read", "adb_enabled"));
  view.adbwifi = onOff(readSetting("settings.global.read", "adb_wifi_enabled"));
  view.devopts = onOff(readSetting("settings.global.read", "development_settings_enabled"));
  view.updated = "调试选项已刷新（只读）";
  card();
  return "ok";
});

anur.action("power_and_location", function () {
  var stay = readSetting("settings.global.read", "stay_on_while_plugged_in");
  view.stayon = (stay == null || stay === "" || stay === "null" || stay === "0") ? "已关闭" : "已开启（" + stay + "）";
  view.saver = onOff(readSetting("settings.global.read", "low_power"));
  var loc = readSetting("settings.secure.read", "location_mode");
  view.location = (loc == null || loc === "" || loc === "null") ? "未设置" : (LOCATION[loc] || loc);
  var boots = readSetting("settings.global.read", "boot_count");
  view.boots = (boots == null || boots === "" || boots === "null") ? "读不到" : boots + " 次";
  view.updated = "电源与位置已刷新（只读）";
  card();
  return "ok";
});
