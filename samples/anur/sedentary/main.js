// 久坐提醒：每 60 分钟后台发一条通知并轻震（全部 L0，后台触发只放行 L0）
// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
function remind() {
  anur.notify("久坐提醒", "已经坐了一会儿，起来活动一下");
  try {
    anur.cap("ui.haptic", { pattern: "light" });
  } catch (e) {
    // 没有震动马达或被拒绝，都不影响通知本身
  }
  return "reminded";
}

anur.ui.render([
  { type: "status", label: "提醒间隔", bind: "{interval}" },
  { type: "button", label: "现在提醒我", action: "remind" },
  { type: "note", text: "每 60 分钟后台提醒一次：起来活动一下（后台只放行 L0）" }
]);
anur.ui.state({ interval: "60 分钟" });

anur.action("remind", function () {
  remind();
  anur.ui.toast("已提醒");
  return "reminded";
});

// 入口顶层：会话打开 / 间隔触发时各执行一次（与电量播报同一写法）
remind();
