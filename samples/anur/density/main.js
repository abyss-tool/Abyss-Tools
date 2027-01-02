// 显示密度：用 wm density 改 DPI 档位（写系统状态 → 宿主登记回滚票，30 分钟自动恢复为设备默认值）
// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
var SIZES = { small: [560, "小（内容多）"], normal: [480, "标准"], large: [400, "大"], xlarge: [320, "特大"] };
var DEGRADED = anur.self.degraded === true;

// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }

var view = { note: DEGRADED ? "演示模式：" + anur.self.degradeReason : "改密度会让界面短暂重排；30 分钟后恢复设备默认密度" };

function card() {
  anur.ui.render([
    { type: "select", param: "size", label: "显示大小" },
    { type: "button", label: "应用（30 分钟后恢复）", action: "apply" },
    { type: "note", bind: "{note}" }
  ]);
  anur.ui.state(view);
}

card();

anur.action("apply", function () {
  var key = anur.self.params.size || "large";
  var pick = SIZES[key] || SIZES.large;
  if (DEGRADED) {
    anur.ui.toast("演示模式：不会改显示密度");
    view.note = "演示模式（" + anur.self.degradeReason + "）：没有改显示密度";
    card();
    return "demo:" + key;
  }
  try {
    anur.cap("display.density", { dpi: pick[0] });
    view.note = "已应用「" + pick[1] + "」（" + pick[0] + " dpi）· 写系统状态（L1），30 分钟后恢复";
    anur.ui.toast("显示密度已改为 " + pick[0] + " dpi，30 分钟后恢复");
    card();
    return "done:" + pick[0];
  } catch (e) {
    anur.ui.toast("修改失败：" + reason(e));
    view.note = "修改失败：" + reason(e);
    card();
    return "error";
  }
});
