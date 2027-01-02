// 应用统计：列出已安装应用并计数（只读 pkg.list，L0，不改动任何应用）
// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }

var view = { third: "统计中", system: "-", total: "-", sample: "" };

function card() {
  anur.ui.render([
    { type: "status", label: "第三方应用", bind: "{third}" },
    { type: "status", label: "系统应用", bind: "{system}" },
    { type: "status", label: "全部应用", bind: "{total}" },
    { type: "text", bind: "{sample}" },
    { type: "button", label: "重新统计", action: "count" },
    { type: "note", text: "只读 cmd package list，不改动任何应用" }
  ]);
  anur.ui.state(view);
}

function count() {
  try {
    var third = anur.cap("pkg.list", { thirdParty: true }) || [];
    var all = anur.cap("pkg.list", { thirdParty: false }) || [];
    view.third = third.length + " 个";
    view.total = all.length + " 个";
    view.system = (all.length - third.length) + " 个";
    var names = [];
    for (var i = 0; i < third.length && i < 6; i++) names.push(third[i]);
    view.sample = "前几个：" + names.join("、") + (third.length > 6 ? " 等" : "");
  } catch (e) {
    anur.ui.toast("统计失败：" + reason(e));
    view.third = "统计失败";
    view.sample = reason(e);
  }
  card();
  return view.third;
}

count();
anur.action("count", function () { return count(); });
