// 应用版本速查：查几个常见应用装没装、是什么版本（只读 pkg.info，L0，不改动任何应用）。
var APPS = {
  "微信": "com.tencent.mm",
  "QQ": "com.tencent.mobileqq",
  "淘宝": "com.taobao.taobao",
  "支付宝": "com.eg.android.AlipayGphone",
  "抖音": "com.ss.android.ugc.aweme",
  "哔哩哔哩": "tv.danmaku.bili",
  "高德地图": "com.autonavi.minimap",
  "百度地图": "com.baidu.BaiduMap",
  "Chrome": "com.android.chrome",
  "YouTube": "com.google.android.youtube"
};
var DEGRADED = anur.self.degraded === true;

// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }

var view = { installed: "点按钮查询", version: "-", code: "-", sdk: "-",
             note: DEGRADED ? "演示模式：" + anur.self.degradeReason : "只读查询，不改动任何应用" };
function card() {
  anur.ui.render([
    { type: "select", param: "app", label: "应用" },
    { type: "button", label: "查询版本", action: "lookup" },
    { type: "status", label: "安装状态", bind: "{installed}" },
    { type: "status", label: "版本名", bind: "{version}" },
    { type: "status", label: "版本号", bind: "{code}" },
    { type: "status", label: "目标 SDK", bind: "{sdk}" },
    { type: "note", bind: "{note}" }
  ]);
  anur.ui.state(view);
}
card();

anur.action("lookup", function () {
  var label = anur.self.params.app || "微信";
  var pkg = APPS[label];
  var info;
  try {
    info = anur.cap("pkg.info", { package: pkg });
  } catch (e) {
    anur.ui.toast("查询失败：" + reason(e));
    view.note = label + "：查询失败，" + reason(e);
    card();
    return "error";
  }
  if (!info || typeof info !== "object" || !info.installed) {
    view.installed = "未安装";
    view.version = "-";
    view.code = "-";
    view.sdk = "-";
    view.note = label + "（" + pkg + "）没有装在这台设备上";
  } else {
    view.installed = "已安装";
    view.version = info.versionName || "-";
    view.code = (info.versionCode == null ? "-" : String(info.versionCode));
    view.sdk = (info.targetSdk == null ? "-" : String(info.targetSdk));
    view.note = label + "（" + pkg + "）";
  }
  card();
  return view.installed;
});
