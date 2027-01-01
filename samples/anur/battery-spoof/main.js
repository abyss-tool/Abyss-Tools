// 电量伪装：用 dumpsys battery 把电量 / 供电状态伪装成选定形态（写系统状态 → 宿主登记回滚票，10 分钟后自动恢复）
var MODES = {
  empty: "电量耗尽（5%）",
  low: "低电量（15%）",
  unplug: "拔掉电源",
  full: "电量满（充电中）",
  charging: "充电中"
};
var DEGRADED = anur.self.degraded === true;

function modeOf() {
  var m = anur.self.params.mode;
  return MODES[m] ? m : "low";
}

function showCard(note) {
  var s = anur.cap("device.status", {});
  var level = s && s.levelPercent !== undefined ? s.levelPercent : "?";
  anur.ui.render([
    { type: "status", "label": "真实电量", "bind": "{level}" },
    { type: "status", "label": "伪装成", "bind": "{modeName}" },
    { type: "select", "param": "mode", "label": "伪装成" },
    { type: "button", "label": "开始伪装", "action": "spoof" },
    { type: "note", "text": note }
  ]);
  anur.ui.state({ level: level + "%", modeName: MODES[modeOf()] });
}

// 入口顶层：会话打开时读一次真实电量显示出来
showCard(DEGRADED ? "演示模式（" + anur.self.degradeReason + "）：不会伪装电量" : "选形态后点按钮，10 分钟后自动恢复");

anur.action("spoof", function () {
  var mode = modeOf();
  if (DEGRADED) {
    anur.ui.toast("演示模式：不会伪装电量");
    showCard("演示模式（" + anur.self.degradeReason + "）：没有写入任何状态");
    return "demo:" + mode;
  }
  anur.cap("device.battery", { mode: mode });
  anur.ui.toast("已伪装为「" + MODES[mode] + "」，10 分钟后自动恢复");
  showCard("写系统状态（L1）· 已登记回滚票，10 分钟自动恢复");
  return "done:" + mode;
});
