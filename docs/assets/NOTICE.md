# docs/assets 来源与再生

README 用到的图片资产，全部为**文本矢量（SVG）**，可 diff、可 review；除注明外均不含脚本、不含外部引用。

| 文件 | 来源 | 许可 | 再生方式 |
| --- | --- | --- | --- |
| `readme-hero.svg` | 本项目自绘（深渊之门：同心环 + 12 根辐射尖刺 + 像素核心） | 与本项目同许可 | 手写 SVG |
| `stack.svg` | [tandpfun/skill-icons](https://github.com/tandpfun/skill-icons) 渲染 | MIT | `curl "https://skillicons.dev/icons?i=kotlin,java,androidstudio,gradle,githubactions,git,github,jetbrains&theme=dark&perline=8" -o stack.svg` |
| `typing.svg` | [DenverCoder1/readme-typing-svg](https://github.com/DenverCoder1/readme-typing-svg) 生成后入库 | MIT | 见下一节命令 |
| `typing-light.svg` | 同上，仅把主色换成 `#0E7490`（浅色主题下的对比度） | MIT | 同命令，改 `color=` 参数 |
| `metrics.repository.svg` | [lowlighter/metrics](https://github.com/lowlighter/metrics)（`template: repository`）生成后入库 | MIT | `.github/workflows/readme-metrics.yml` 每日自动重生成（`output_action: commit`） |
| `snake-dark.svg` / `snake-light.svg` | [Platane/snk](https://github.com/Platane/snk) 生成后入库 | MIT | `.github/workflows/readme-snake.yml` 每周自动重生成 |
| `footer-wave.svg` | 本项目自绘（等价于 [kyechan99/capsule-render](https://github.com/kyechan99/capsule-render) 的 waving 页脚；其 Vercel 端点在部分网络下不可达，故不入运行时依赖） | 与本项目同许可 | 手写 SVG |

## typing.svg 再生

```bash
curl -sS "https://readme-typing-svg.demolab.com?font=JetBrains+Mono&weight=500&size=18\
&pause=1200&color=4FD8EB&center=true&vCenter=true&width=780&height=44\
&lines=liquid%20glass%20M3%20%C2%B7%20mass%20built-in-ization\
;patch-based%20hot%20updates%20%C2%B7%20API%2026%E2%80%9328\
;contract%20first%20%C2%B7%20gate%20before%20merge" -o docs/assets/typing.svg
```

> 生成物自带 base64 内嵌字体与 SMIL 动画，独立成立；即使某天外链服务下线，仓库里的这张也不会失效。
