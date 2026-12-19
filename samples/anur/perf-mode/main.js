// 一键提速：把三个动画时长统一写为档位值（写系统状态 → 宿主登记回滚票，120 秒自动恢复）
var KEYS = ["window_animation_scale", "transition_animation_scale", "animator_duration_scale"];

// 清单声明了 fallback：写设置的能力在这台设备上不可用时（没有 Shizuku / Root），
// 宿主以「降级模式」打开本会话 —— anur.self.degraded 为 true，missing 是缺的能力，
// degradeReason 是给人看的原因。降级模式下不去写设置，改为演示：卡片照常渲染。
var DEGRADED = anur.self.degraded === true;

// 入口顶层：会话打开时把当前档位发布成状态，清单卡片的状态行才有值可显示
anur.ui.state({ scale: anur.self.params.scale });

function showCard(scale, note) {
  // 重渲的卡片保留档位下拉与按钮：换一档还能接着点
  anur.ui.render([
    { type: "status", "label": "窗口动画", "bind": "{window}" },
    { type: "status", "label": "过渡动画", "bind": "{transition}" },
    { type: "status", "label": "动画时长", "bind": "{animator}" },
    { type: "progress", "label": "档位", "bind": "{percent}" },
    { type: "select", "param": "scale", "label": "动画档位" },
    { type: "button", "label": "一键提速", "action": "quick" },
    { type: "note", "text": note }
  ]);
  anur.ui.state({ window: scale, transition: scale, animator: scale, percent: Math.round(scale * 100) });
}

anur.action("quick", function (a) {
  var scale = a.scale || anur.self.params.scale || "0.5";
  if (DEGRADED) {
    anur.ui.toast("演示模式：不会修改系统设置");
    showCard(scale, "演示模式（" + anur.self.degradeReason + "）：没有写入任何设置");
    return "demo:" + scale;
  }
  KEYS.forEach(function (key) {
    anur.cap("settings.global.write", { key: key, value: scale });
  });
  anur.ui.toast("动画已调到 " + scale + "，稍后自动恢复");
  showCard(scale, "写系统设置（L1）· 已登记回滚票，120 秒自动恢复");
  return "done:" + scale;
});

anur.action("peek", function () {
  return KEYS.map(function (key) {
    return key + "=" + anur.cap("settings.global.read", { key: key });
  }).join(" ");
});
