import os
import re

from make_vcdiff import HONEST_REASONS as HONEST_SKIP_REASONS  # 诚实跳过原因单点

API = "https://api.github.com"
RELEASE_REPO = os.environ.get("ABYSS_RELEASE_REPO", "abyss-tool/Abyss-Tools-Release")
TOKEN = os.environ.get("RELEASE_TOKEN", "")
# 显式整包交付（delivery_mode=full）同样是一种「已解释的无差分」
REASON_DELIVERY_FULL = "delivery-mode-full"
HONEST_SKIP_REASONS = HONEST_SKIP_REASONS | {REASON_DELIVERY_FULL}

# ── N-UPD-006 热索引滚动窗口（R3）──────────────────────────────────────
INDEX_WINDOW_TAGS = 8          # 保留最近多少个「目标版本」的腿（= 差分基座窗口 N）
MAX_INDEX_BYTES = 32 * 1024    # patches.json 体积上限（每次检查更新全量拉取）
INDEX_ARCHIVE_DIR = "patches/archive"
TAG_RE = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)$")



CHUNK_SIZE = 2 * 1024 * 1024  # N-UPD-004 §5.5：分片口径常量（v3 客户端实验下线后停读，字段保留为通道元数据）
MAX_AGGREGATES = 8            # §11：聚合窗口上限（防组合爆炸）
