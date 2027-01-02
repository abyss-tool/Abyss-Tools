# anurjs 官方示例模块（ANUR-1）

六个官方模块展示 ANUR-1 的典型玩法。前两个（v1.2.0）首启自动装机、开箱即玩；后四个（v1.0.0，2027-01-02）
**随包但不自动装** —— 在「脚本 → 模块仓库」里点「安装（无需下载）」才装（字节就在 APK 里，不经网络）：

| 模块 | id | 能力 | 触发 | 说明 | 装机 |
| --- | --- | --- | --- | --- | --- |
| 一键提速 | `abyss.sample.perfmode` | `settings.global.write`（L1）+ `settings.global.read` | 手动 | 三个动画时长一键写档位值，120 秒自动回滚 | 首启自动 |
| 电量播报 | `abyss.sample.battery` | `device.status` / `ui.notify`（全 L0） | 手动 + `interval:30m` | 后台读电量发通知，展示后台只放行 L0 | 首启自动 |
| 音量预设 | `abyss.sample.volume` | `media.volume`（L1） | 手动 | 会议 / 外出 / 夜间三组预设，三路音量一次写好，30 分钟自动恢复 | 仓库页签自选 |
| 临时不息屏 | `abyss.sample.keepawake` | `settings.system.write`（L1）+ `settings.system.read` | 手动 | 把屏幕超时临时改为 10 / 30 / 60 分钟，1 小时后恢复原值 | 仓库页签自选 |
| 连通性检测 | `abyss.sample.netcheck` | `net.fetch`（L0） | 手动 | 对 GitHub / 百度 / Google 204 各发一次 HTTPS GET，显示可达与耗时；失败给人话 | 仓库页签自选 |
| 电量伪装 | `abyss.sample.batteryspoof` | `device.battery`（L1）+ `device.status` | 手动 | 用 dumpsys battery 伪装电量耗尽 / 低电量 / 拔电 / 充满 / 充电中，10 分钟自动恢复 | 仓库页签自选 |
| 提示音与震动试听 | `abyss.sample.hinttone` | `media.tone` / `ui.haptic`（全 L0） | 手动 | 下拉选提示音、滑时长播放；五种震动强度；连播按键音。只播放，不改任何系统状态 | 仓库页签自选 |
| 猜数字 | `abyss.sample.guess` | `ui.toast`（L0） | 手动 | 你想一个 1~100 的数，模块二分法来猜（最多 7 次）；进度存在模块自己的键值存储里 | 仓库页签自选 |
| 开发者状态速查 | `abyss.sample.devstate` | `settings.global.read` / `settings.secure.read`（全 L0） | 手动 | 只读 USB 调试 / 无线调试 / 开发者选项 / 充电常亮 / 省电模式 / 位置信息 / 开机次数；没有 Shizuku / Root 时走演示模式 | 仓库页签自选 |
| 应用版本速查 | `abyss.sample.appinfo` | `pkg.info`（L0） | 手动 | 查常见应用装没装、版本名 / 版本号 / 目标 SDK；只读，不改动任何应用 | 仓库页签自选 |
| 充电常亮 | `abyss.sample.stayon` | `settings.global.write`（L1）+ `settings.global.read` | 手动 | 把 `stay_on_while_plugged_in` 写成交流电 / USB / 任何电源，1 小时后恢复原值 | 仓库页签自选 |
| 显示密度 | `abyss.sample.density` | `display.density`（L1） | 手动 | 四档 DPI（560 / 480 / 400 / 320），30 分钟后恢复设备默认密度；没有 Shizuku / Root 时走演示模式 | 仓库页签自选 |
| 应用统计 | `abyss.sample.appcount` | `pkg.list`（L0） | 手动 | 统计第三方 / 系统 / 全部应用个数并列出前几个，只读 | 仓库页签自选 |
| 通知测试 | `abyss.sample.notifytest` | `ui.notify` / `ui.haptic`（全 L0） | 手动 | 发一条测试通知（可选带双击震动），用来确认通知权限与通道正常 | 仓库页签自选 |
| 久坐提醒 | `abyss.sample.sedentary` | `ui.notify` / `ui.haptic`（全 L0） | 手动 + `interval:60m` | 每 60 分钟后台提醒起来活动一下，展示后台只放行 L0 | 仓库页签自选 |
| 公网 IP 查询 | `abyss.sample.netip` | `net.fetch`（L0） | 手动 | 向 api.ipify.org / ifconfig.me 各发一次 HTTPS GET，谁先返回用谁；失败给人话 | 仓库页签自选 |

「装机」一列对应 `AnurBuiltinPins`：`IDS`（首启自动）与 `OPT_IN_IDS`（自选）都在 `PINS` 固定表里，
按整包哈希走内置信任；差别只在首启要不要替用户装。后四个里三个带 L1 写能力，自选才装是刻意的。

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
for m in perf-mode battery-report volume keepawake netcheck battery-spoof; do
  python3 tools/anur_tool.py build --dir samples/anur/$m \
      --key samples/anur/keys/demo.seed --out samples/anur/$m.anur
done
```

重新打包后必须同步三处，门禁 `tools/validate_anur.py` 会逐一核对：

1. 把新的 `.anur` 拷到 `app/src/main/assets/anur/`；
2. 更新 `feature/anur/.../AnurBuiltinPins.kt` 里 `PINS` 的整包 SHA-256；
3. `IDS` / `OPT_IN_IDS` 里的模块 id 不变时不用动。

图标由 `python3 tools/anur_icons.py` 生成（纯标准库、可复现；`--check` 不靠肉眼核对尺寸、配色与位置）。

内置包随 APK 分发：`IDS` 里的两个首启装好；应用升级带来更高版本的示例时，已装的旧版本会被升级
（用户同意过的 L1 能力与停用状态都保留），用户自己侧载了更新版本的除外。`OPT_IN_IDS` 里的四个
不自动装（用户没装就不动）；用户装过之后，应用升级带来更高版本时与首启自动的那两个走同一套升级规则。

## 密钥说明

`keys/demo.seed` 是**公开的演示密钥**，仓库里任何人都能复算 —— 它只用来让示例
可以复现打包与验签链路。真实模块作者必须自己生成密钥并保管私钥；
演示密钥签出的包不应当被任何认真的发行渠道信任。
