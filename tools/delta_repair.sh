#!/usr/bin/env bash
#
# N-UPD-006 · 差分补发：对通道现值最新版补发差分腿（不重发 APK、不动 changelog）。
#
# 适用场景：
#   · auto-release.yml 发布后可达性门禁 BROKEN 且差分腿曾出现未解释失败
#     （网络 / API 瞬时错误）—— 同一作业内自动补发一次（FR-003）；
#   · delta_repair.yml（workflow_dispatch）人工 / 事后补发。
#
# 步骤：
#   1. 读发布仓 version.json：目标 tag 必须等于通道现值（旧版差分无用户可受益）；
#   2. 下载已发布的整包 APK，sha256 必须等于通道登记值（绝不基于未确认字节补发）；
#   3. tools/delta_legs.py 以 patch 硬门禁生成直达 + 聚合腿（体积门禁拒绝即失败，
#      不冒充成功）；
#   4. tools/publish_release.py --repair-delta 上传差分资产并重签
#      version.json / patches.json（写后自检含 channelHealth 入边对账）。
#
# 用法：RELEASE_TOKEN=<发布仓 PAT> bash tools/delta_repair.sh <tag> <version_code> <seed_file> <pubkey_file>
# 退出码：0 = 补发完成；非 0 = 任一步失败（fail-closed，通道保持补发前的自洽状态）。
set -euo pipefail

TAG="${1:?用法: delta_repair.sh <tag> <version_code> <seed_file> <pubkey_file>}"
VERSION_CODE="${2:?缺 version_code}"
SEED_FILE="${3:?缺清单签名 seed 文件}"
PUBKEY_FILE="${4:?缺清单公钥文件}"
RELEASE_REPO="${ABYSS_RELEASE_REPO:-abyss-tool/Abyss-Tools-Release}"
: "${RELEASE_TOKEN:?RELEASE_TOKEN 未设置（读通道 / 上传差分资产需要发布仓 PAT）}"

WORK="$(mktemp -d -t abyss-delta-repair-XXXXXX)"
trap 'rm -rf "$WORK"' EXIT

echo "[delta-repair] 读取通道现值（$RELEASE_REPO）"
CHANNEL_JSON="$(curl -fsSL --max-time 30 \
  -H "Authorization: Bearer $RELEASE_TOKEN" \
  -H "Accept: application/vnd.github.raw" \
  "https://api.github.com/repos/$RELEASE_REPO/contents/version.json?ref=main")"
CHANNEL_TAG="$(echo "$CHANNEL_JSON" | jq -r '.tag // empty')"
APK_SHA="$(echo "$CHANNEL_JSON" | jq -r '.download.sha256 // empty')"
APK_URL="$(echo "$CHANNEL_JSON" | jq -r '.download.url // empty')"
if [ "$CHANNEL_TAG" != "$TAG" ]; then
  echo "::error::补发只针对通道现值：--tag $TAG ≠ 通道 $CHANNEL_TAG"
  exit 1
fi
if [ -z "$APK_SHA" ] || [ -z "$APK_URL" ]; then
  echo "::error::通道未登记整包摘要 / 下载地址 —— 拒绝在未确认基线上补发"
  exit 1
fi

echo "[delta-repair] 下载已发布整包并核对摘要"
curl -fsSL --max-time 900 -o "$WORK/target.apk" "$APK_URL"
echo "$APK_SHA  $WORK/target.apk" | sha256sum -c - >/dev/null \
  || { echo "::error::整包 APK 摘要与通道登记不符 —— 拒绝补发（fail-closed）"; exit 1; }

echo "[delta-repair] 生成差分腿（patch 硬门禁）"
python3 tools/delta_legs.py \
  --target "$WORK/target.apk" \
  --to-tag "$TAG" \
  --out-dir "$WORK/legs" \
  --delivery-mode patch \
  --github-output "$WORK/legs.outputs"
# patch 模式退出 0 即直达腿就绪：产物路径固定（见 delta_legs.py 模块头）
[ -f "$WORK/legs/patch.vcdiff" ] && [ -f "$WORK/legs/patch-meta.json" ] \
  || { echo "::error::delta_legs 未产出直达腿"; exit 1; }
# 聚合腿诚实跳过汇总（补发同样要能解释窗口内不可达基座）；逐行解析，不 source
AGGREGATE_SKIPS="$(grep -E '^aggregate_skips=' "$WORK/legs.outputs" | tail -1 | cut -d= -f2- || true)"
REPAIR_ARGS=()
if [ -n "$AGGREGATE_SKIPS" ]; then
  REPAIR_ARGS+=(--aggregate-skips "$AGGREGATE_SKIPS")
fi

echo "[delta-repair] 上传差分资产并重签清单（--repair-delta）"
python3 tools/publish_release.py \
  --repair-delta \
  --tag "$TAG" \
  --version-code "$VERSION_CODE" \
  --channel stable \
  --delivery-mode patch \
  --require-patch \
  --patch-file "$WORK/legs/patch.vcdiff" \
  --patch-meta "$WORK/legs/patch-meta.json" \
  --extra-patch-list "$WORK/legs/extras.list" \
  "${REPAIR_ARGS[@]}" \
  --seed-file "$SEED_FILE" \
  --pubkey-file "$PUBKEY_FILE"
echo "[delta-repair] ✓ 补发完成：$TAG"
