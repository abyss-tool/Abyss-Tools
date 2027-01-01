// 音量预设：把铃声 / 媒体 / 闹钟三路音量一次写成预设值（写系统状态 → 宿主登记回滚票，30 分钟自动恢复）
var PRESETS = {
  meeting: { name: "会议", ring: 0, media: 0, alarm: 10 },
  outdoor: { name: "外出", ring: 15, media: 10, alarm: 15 },
  night: { name: "夜间", ring: 0, media: 5, alarm: 25 }
};
var STREAMS = ["ring", "media", "alarm"];

// 清单声明了 fallback：media.volume 在这台设备上不可用（没有 Shizuku / Root，或系统低于 Android 9）时，
// 宿主以降级模式打开会话 —— 不去写音量，改为演示，卡片照常渲染。
var DEGRADED = anur.self.degraded === true;

function presetOf(key) {
  return PRESETS[key] || PRESETS.outdoor;
}

function showCard(key, note) {
  var p = presetOf(key);
  // 重渲的卡片保留预设下拉与按钮：换一档还能接着点
  anur.ui.render([
    { type: "status", "label": "预设", "bind": "{presetName}" },
    { type: "status", "label": "铃声", "bind": "{ring}" },
    { type: "status", "label": "媒体", "bind": "{media}" },
    { type: "status", "label": "闹钟", "bind": "{alarm}" },
    { type: "select", "param": "preset", "label": "预设" },
    { type: "button", "label": "套用预设", "action": "apply" },
    { type: "note", "text": note }
  ]);
  anur.ui.state({ presetName: p.name, ring: p.ring, media: p.media, alarm: p.alarm });
}

// 入口顶层：会话打开时按当前参数显示预设（卡片的状态行才有值可显示）
showCard(anur.self.params.preset, DEGRADED ? "演示模式（" + anur.self.degradeReason + "）：不会改音量" : "选预设后点按钮，30 分钟后自动恢复");

anur.action("apply", function () {
  var key = anur.self.params.preset || "outdoor";
  var p = presetOf(key);
  if (DEGRADED) {
    anur.ui.toast("演示模式：不会修改音量");
    showCard(key, "演示模式（" + anur.self.degradeReason + "）：没有写入任何音量");
    return "demo:" + key;
  }
  STREAMS.forEach(function (stream) {
    anur.cap("media.volume", { stream: stream, level: p[stream] });
  });
  anur.ui.toast("已切到「" + p.name + "」，30 分钟后自动恢复");
  showCard(key, "写系统状态（L1）· 已登记回滚票，30 分钟自动恢复");
  return "done:" + key;
});
