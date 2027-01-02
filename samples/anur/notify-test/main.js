// 通知测试：发一条测试通知，可选带一次双击震动（全部 L0，不改动任何设置）
// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
var SCENES = { plain: ["只发通知", false], haptic: ["通知加双击震动", true] };

// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }

anur.ui.render([
  { type: "select", param: "scene", label: "场景" },
  { type: "button", label: "发送测试通知", action: "send" },
  { type: "note", text: "用来确认通知权限与通道正常，不改动任何设置" }
]);

anur.action("send", function () {
  var key = anur.self.params.scene || "plain";
  var scene = SCENES[key] || SCENES.plain;
  try {
    anur.notify("深渊工具 · 通知测试", "如果你看到这条通知，说明通道正常（" + scene[0] + "）");
    if (scene[1]) anur.cap("ui.haptic", { pattern: "double" });
    anur.ui.toast("已发送：" + scene[0]);
    return "sent:" + key;
  } catch (e) {
    anur.ui.toast("发送失败：" + reason(e));
    return "error";
  }
});
