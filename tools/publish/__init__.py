"""publish 包 —— P8-B 拆分产物（N-ENG-012 台账销记批）。

原 tools/publish_release.py（1,712 行）按职责拆为：
  constants.py     通道常量（窗口 / 体积上限 / 汇总上限 —— validate_patch_channel 对账面）
  channel_model.py 通道状态纯函数（索引窗口 / 归档 / changelog / channelHealth / skipReason）
  notes_model.py   发布说明与交付模式门禁（fail-closed 裁决，先于任何网络写）
  github_io.py     GitHub API 副作用面（api / contents / 上传字节流 / 回读自验）—— mock 面
  sequence.py      发布执行序列（Release/资产编排 → 通道预检 → 清单装配签名 → 写后自检 → 镜像）
  self_test.py     自测基线（纯函数夹具 + 本地 HTTP 夹具 + 发布全链路内存仿真 + 边界用例）

门面 tools/publish_release.py 保留 CLI（argparse 逐字未动）、main() 与常量再导出，
工作流调用 `python3 tools/publish_release.py …` 与全部参数、退出码、产物格式不变。
"""
import sys
from pathlib import Path

_TOOLS = str(Path(__file__).resolve().parent.parent)
if _TOOLS not in sys.path:
    sys.path.insert(0, _TOOLS)  # 兄弟模块（minisign_py / validate_release_notes / …）以 tools/ 为根导入
