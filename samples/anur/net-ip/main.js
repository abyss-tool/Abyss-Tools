// 公网 IP 查询：向两个公共服务各发一次 HTTPS GET，谁先返回用谁（只读 net.fetch，L0）
// 规则：参数名与动作名只能用小写字母 / 数字 / _（宿主装载时校验）
var SOURCES = [
  { name: "api.ipify.org", url: "https://api.ipify.org?format=json", json: true },
  { name: "ifconfig.me", url: "https://ifconfig.me/ip", json: false }
];

// 宿主拒绝能力调用时抛出的是字符串（不是 Error），两种形态都要能取到原因
function reason(e) { return (e && e.message) ? e.message : String(e); }

var view = { ip: "点按钮查询", source: "-" };

function card() {
  anur.ui.render([
    { type: "status", label: "公网 IP", bind: "{ip}" },
    { type: "status", label: "来源", bind: "{source}" },
    { type: "button", label: "查询", action: "lookup" },
    { type: "note", text: "向第三方服务发一次查询请求；只发送查询本身，不带任何设备信息" }
  ]);
  anur.ui.state(view);
}

card();

anur.action("lookup", function () {
  for (var i = 0; i < SOURCES.length; i++) {
    var s = SOURCES[i];
    try {
      var body = anur.http.get(s.url);
      var ip = "";
      if (s.json && body) {
        var parsed = JSON.parse(body);
        ip = parsed && parsed.ip ? String(parsed.ip) : "";
      } else {
        ip = String(body || "").replace(/\s+/g, "");
      }
      if (ip) {
        view.ip = ip;
        view.source = s.name;
        card();
        return ip;
      }
    } catch (e) {
      anur.ui.toast(s.name + " 失败：" + reason(e));
    }
  }
  view.ip = "查询失败";
  view.source = "两个服务都没有返回";
  card();
  return "error";
});
