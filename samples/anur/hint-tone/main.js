// 提示音与震动试听：全部是 L0 能力（media.tone / ui.haptic），只播放，不改任何系统状态。
var TONE_NAMES = { beep: "提示音", ack: "确认音", nack: "错误音", prompt: "询问音", dtmf1: "按键 1", dtmf5: "按键 5", dtmf9: "按键 9" };
var PATTERN_NAMES = { light: "轻", medium: "中", heavy: "重", tick: "轻点", double: "双击" };
var KEYPAD = ["dtmf1", "dtmf2", "dtmf3", "dtmf4", "dtmf5"];

// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }
function num(text, fallback) { var n = parseInt(text, 10); return isNaN(n) ? fallback : n; }

anur.ui.render([
  { type: "select", param: "tone", label: "提示音" },
  { type: "slider", param: "duration", label: "时长" },
  { type: "button", label: "播放提示音", action: "play_tone" },
  { type: "select", param: "pattern", label: "震动强度" },
  { type: "button", label: "震动一下", action: "haptic" },
  { type: "button", label: "连播按键音 1-5", action: "keypad" },
  { type: "note", text: "全部是 L0 能力：只播放，不改任何系统状态" }
]);

anur.action("play_tone", function () {
  var tone = anur.self.params.tone || "beep";
  var ms = num(anur.self.params.duration, 300);
  try {
    anur.cap("media.tone", { tone: tone, durationMs: ms });
  } catch (e) {
    anur.ui.toast("播放失败：" + reason(e));
    return "error";
  }
  return TONE_NAMES[tone] || tone;
});

anur.action("haptic", function () {
  var pattern = anur.self.params.pattern || "medium";
  try {
    anur.cap("ui.haptic", { pattern: pattern });
  } catch (e) {
    anur.ui.toast("震动失败：" + reason(e));
    return "error";
  }
  return "震动：" + (PATTERN_NAMES[pattern] || pattern);
});

anur.action("keypad", function () {
  // 五个按键音各 120 毫秒；再多会碰到单次动作 3 秒的预算
  var played = 0;
  for (var i = 0; i < KEYPAD.length; i++) {
    try {
      anur.cap("media.tone", { tone: KEYPAD[i], durationMs: 120 });
      played++;
    } catch (e) {
      anur.ui.toast("播到第 " + (i + 1) + " 个时失败：" + reason(e));
      break;
    }
  }
  return "连播 " + played + " 个";
});
