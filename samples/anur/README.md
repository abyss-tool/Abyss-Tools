# anurjs 官方示例模块（ANUR-1）

两个示例展示 ANUR-1 的典型玩法（当前 v1.2.0）：

| 模块 | id | 能力 | 触发 | 说明 |
| --- | --- | --- | --- | --- |
| 一键提速 | `abyss.sample.perfmode` | `settings.global.write`（L1）+ `settings.global.read` | 手动 | 三个动画时长一键写档位值，120 秒自动回滚 |
| 电量播报 | `abyss.sample.battery` | `device.status` / `ui.notify`（全 L0） | 手动 + `interval:30m` | 后台读电量发通知，展示后台只放行 L0 |

## v1.2.0 演示的三项清单能力

- **降级（`fallback`）**：一键提速声明 `{"on": "settings.global.write", "do": "degrade"}`。
  设备上没有 Shizuku / Root 时，宿主照样打开会话，但脚本里 `anur.self.degraded` 为 `true`，
  `anur.self.missing` 是缺的能力标签，`anur.self.degradeReason` 是原因；脚本据此改走演示分支，
  不去写系统设置。
- **参数预设（`instances`）**：一键提速给出「柔和 0.75 / 均衡 0.5 / 急速 0.25」三组预设，
  详情页一键套用并重开会话。
- **模块图标（`icon.png`）**：包根目录的 `icon.png`（96×96，约 1 KB）显示在模块库与详情页；
  没有根图标时也可以在清单 `ui.icon` 里指向包内另一个 PNG。

## 重新打包

```bash
python3 tools/anur_tool.py build --dir samples/anur/perf-mode \
    --key samples/anur/keys/demo.seed --out samples/anur/perf-mode.anur
python3 tools/anur_tool.py build --dir samples/anur/battery-report \
    --key samples/anur/keys/demo.seed --out samples/anur/battery-report.anur
```

重新打包后必须同步三处，门禁 `tools/validate_anur.py` 会逐一核对：

1. 把新的 `.anur` 拷到 `app/src/main/assets/anur/`；
2. 更新 `feature/anur/.../AnurBuiltinPins.kt` 里 `PINS` 的整包 SHA-256；
3. `IDS` 里的模块 id 不变时不用动。

图标由 `python3 tools/anur_icons.py` 生成（纯标准库、可复现；`--check` 不靠肉眼核对尺寸、配色与位置）。

内置包随 APK 分发：首启时装好；应用升级带来更高版本的示例时，已装的旧版本会被升级
（用户同意过的 L1 能力与停用状态都保留），用户自己侧载了更新版本的除外。

## 密钥说明

`keys/demo.seed` 是**公开的演示密钥**，仓库里任何人都能复算 —— 它只用来让示例
可以复现打包与验签链路。真实模块作者必须自己生成密钥并保管私钥；
演示密钥签出的包不应当被任何认真的发行渠道信任。
