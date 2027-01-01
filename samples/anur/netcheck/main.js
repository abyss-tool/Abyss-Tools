// 连通性检测：对三个常用站点各发一次 HTTPS GET（L0），记录耗时与结果；只测「通不通」，不传任何设备信息
var TARGETS = {
  github: { name: "GitHub", url: "https://github.com/" },
  baidu: { name: "百度", url: "https://www.baidu.com/" },
  google: { name: "Google 204", url: "https://www.google.com/generate_204" }
};
var results = { github: "未测试", baidu: "未测试", google: "未测试" };

function render() {
  // 重渲的卡片保留三个按钮：点一个测一个
  anur.ui.render([
    { type: "status", "label": "GitHub", "bind": "{github}" },
    { type: "status", "label": "百度", "bind": "{baidu}" },
    { type: "status", "label": "Google 204", "bind": "{google}" },
    { type: "row", "items": [
      { type: "button", "label": "测 GitHub", "action": "github" },
      { type: "button", "label": "测百度", "action": "baidu" },
      { type: "button", "label": "测 Google", "action": "google" }
    ] },
    { type: "note", "text": "每个按钮只测一个站点（单次动作 3 秒上限），只发 HTTPS GET" }
  ]);
  anur.ui.state(results);
}

// 入口顶层：会话打开时显示三个「未测试」
render();

function probe(key) {
  var t = TARGETS[key];
  var started = Date.now();
  var text;
  try {
    anur.cap("net.fetch", { url: t.url, maxBytes: 512 });
    text = "可达 " + (Date.now() - started) + " ms";
    anur.ui.toast(t.name + "：" + text);
  } catch (e) {
    // 宿主拒绝时抛出的可能是字符串（网关拒绝）也可能是 Error（网络栈），两种都取到原因
    var reason = e && e.message ? e.message : e;
    text = "失败：" + (reason ? String(reason).slice(0, 40) : "网络错误");
    anur.ui.toast(t.name + " " + text);
  }
  results[key] = text;
  render();
  return key + "=" + text;
}

anur.action("github", function () { return probe("github"); });
anur.action("baidu", function () { return probe("baidu"); });
anur.action("google", function () { return probe("google"); });
