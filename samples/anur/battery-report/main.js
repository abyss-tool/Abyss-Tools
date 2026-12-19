// 电量播报：读 dumpsys battery（L0 只读），渲染卡片 + 发通知；间隔触发时入口整体再跑一遍
function report() {
  var s = anur.cap("device.status", {});
  var level = s && s.levelPercent !== undefined ? s.levelPercent : -1;
  var charging = s && s.status === 2;
  // 重渲的卡片保留按钮：点一下再播报一次
  anur.ui.render([
    { type: "status", "label": "电量", "bind": "{level}" },
    { type: "status", "label": "供电", "bind": "{source}" },
    { type: "progress", "label": "电量", "bind": "{level}" },
    { type: "button", "label": "立即播报", "action": "report" },
    { type: "note", "text": "dumpsys battery 只读解析，不写任何状态" }
  ]);
  anur.ui.state({ level: level, source: charging ? "充电中" : "电池" });
  return level;
}

anur.action("report", function () { return report() + "%"; });

// 入口顶层逻辑：会话打开 / 间隔触发时各执行一次
anur.notify("电量播报", "当前电量 " + report() + "%");
