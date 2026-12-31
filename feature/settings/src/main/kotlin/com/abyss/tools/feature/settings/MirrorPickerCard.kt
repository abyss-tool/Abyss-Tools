package com.abyss.tools.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.MirrorCatalog
import com.abyss.tools.core.common.MirrorRegion
import com.abyss.tools.core.common.MirrorStrategy
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.update.MirrorLatencyProbe
import com.abyss.tools.core.update.MirrorRouter
import com.abyss.tools.core.update.OkHttpTransport
import com.abyss.tools.core.update.formatMirrorSpeed
import com.abyss.tools.core.update.probeMirrorChannels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 下载通道可选卡（N-UPD-005 · FR-006，更新分区简版）。
 *
 * 与插件中心 [MirrorSection]（feature:plugins）同偏好同路由器 —— 共用
 * `settings.downloadMirror` 与 [MirrorRouter.speedCache] / [MirrorRouter.probeCache]，
 * 选择即刻生效（MirrorRouter 经 provider 闭包实时读取，下一次检查更新 / 下载立即
 * 命中新镜像，无需重启）。**不抽共享组件、不反向依赖 feature:plugins**
 * （避免模块依赖环，§5.4.2 裁决）。
 *
 * 形态（ARC-013 §4.3 同款降级）：默认收起；标题行显示当前镜像 id +
 * 常驻测速按钮；展开 = 自动（吞吐择优）/ 全量镜像 / 直连单选，每行带可见
 * 「国内 / 国外」小标签与实测速度徽章。测速写共享缓存（下载管线同批择优），
 * 测速前清空保活连接与旧缓存，用户切换代理节点后立即反映当前链路。
 *
 * 信任锚不变：镜像域白名单（MirrorCatalog.MIRROR_HOSTS 派生 +
 * FetchHostPolicy 递归还原）与全资产 SHA-256 校验不受本卡影响。
 *
 * @param mirrorRouter 宿主 ServiceRegistry 的共享路由器（探测缓存互通）
 * @param preference   当前偏好（"auto" 或镜像 id）
 * @param onPreference 写回设置存储
 */
@Composable
internal fun MirrorPickerCard(
    mirrorRouter: MirrorRouter,
    preference: String,
    onPreference: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }
    var probes by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    var speeds by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }

    // 进入卡片时若路由器已有新鲜缓存则直接展示（跨页面 / 二次进入免重测）
    LaunchedEffect(Unit) {
        if (mirrorRouter.probeCache.isNotEmpty() || mirrorRouter.speedCache.isNotEmpty()) {
            probes = mirrorRouter.probeCache
            speeds = mirrorRouter.speedCache
        }
    }

    val selectMirror: (String) -> Unit = { id ->
        OkHttpTransport.resetConnections()
        mirrorRouter.invalidateProbe()
        onPreference(id)
    }

    val runProbe: () -> Unit = {
        if (!probing) {
            probing = true
            scope.launch {
                val snapshot = withContext(Dispatchers.IO) {
                    OkHttpTransport.resetConnections()
                    mirrorRouter.invalidateProbe()
                    probeMirrorChannels(MirrorLatencyProbe())
                }
                probes = snapshot.latencyByMirror
                speeds = snapshot.speedByMirror
                mirrorRouter.probeCache = snapshot.latencyByMirror // 共享缓存：下载管线同批择优
                mirrorRouter.speedCache = snapshot.speedByMirror
                probing = false
            }
        }
    }

    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            // ── 标题行：当前镜像 id + 测速按钮 + 折叠开关 ──────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "下载通道",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = currentMirrorLabel(preference),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (probing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.size(6.dp))
                }
                IconButton(onClick = runProbe, enabled = !probing) {
                    Icon(
                        Icons.Rounded.Speed,
                        contentDescription = "测速",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起下载通道" else "展开下载通道",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded) {
                Spacer(Modifier.size(8.dp))

                // ── 自动（吞吐择优）───────────────────────────────────
                MirrorPickRow(
                    title = "自动（吞吐择优）",
                    host = "按实测下载速度排序，失败自动回退",
                    region = null,
                    speedBps = if (speeds.isEmpty()) null else -1L, // -1 = 有数据哨兵
                    latencyMs = null,
                    selected = preference == MIRROR_AUTO,
                    onClick = { selectMirror(MIRROR_AUTO) },
                )

                Spacer(Modifier.size(6.dp))

                // ── 全量镜像 ──────────────────────────────────────────
                MirrorCatalog.all
                    .filter { it.strategy != MirrorStrategy.DIRECT }
                    .forEachIndexed { index, mirror ->
                        MirrorPickRow(
                            title = mirror.label,
                            host = mirror.host,
                            region = mirror.region,
                            speedBps = speeds[mirror.id],
                            latencyMs = probes[mirror.id],
                            selected = preference == mirror.id,
                            onClick = { selectMirror(mirror.id) },
                        )
                        if (index < MirrorCatalog.all.size - 2) Spacer(Modifier.size(6.dp))
                    }

                Spacer(Modifier.size(6.dp))

                // 直连（兜底，永在列）
                MirrorPickRow(
                    title = MirrorCatalog.DIRECT.label,
                    host = "github.com 直连（节点生效后自动重测）",
                    region = MirrorCatalog.DIRECT.region,
                    speedBps = speeds[MirrorCatalog.DIRECT.id],
                    latencyMs = probes[MirrorCatalog.DIRECT.id],
                    selected = preference == MirrorCatalog.DIRECT.id,
                    onClick = { selectMirror(MirrorCatalog.DIRECT.id) },
                )
            }
        }
    }
}

/** 标题行副文本：当前偏好的人话形态（auto / 镜像域名 / 直连）。 */
private fun currentMirrorLabel(preference: String): String = when {
    preference == MIRROR_AUTO -> "当前：自动"
    preference == MirrorCatalog.DIRECT.id -> "当前：GitHub 直连"
    else -> MirrorCatalog.byId(preference)?.let { "当前：${it.host}" } ?: "当前：自动"
}

@Composable
private fun MirrorPickRow(
    title: String,
    host: String,
    region: MirrorRegion?,
    speedBps: Long?,
    latencyMs: Long?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                RadioButton(selected = selected, onClick = onClick)
                Spacer(Modifier.width(4.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium,
                            // N-UI-002 FR-003：信息文字显式取色（onSurface）
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (region != null) {
                            Spacer(Modifier.size(6.dp))
                            LabeledStatusChip(
                                text = region.label,
                                tone = if (region == MirrorRegion.DOMESTIC) ChipTone.INFO else ChipTone.NEUTRAL,
                            )
                        }
                    }
                    Text(
                        text = host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (latencyMs != null) {
                        Text(
                            text = "TTFB ${latencyMs} ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            MirrorSpeedChip(speedBps)
        }
    }
}

/** 速度徽章：可见吞吐文字 + 三态色阶；-1 = 「自动」行的有数据哨兵。 */
@Composable
private fun MirrorSpeedChip(speedBps: Long?) {
    val tone = when {
        speedBps == -1L -> ChipTone.OK
        speedBps == null || speedBps < 0 -> ChipTone.NEUTRAL
        speedBps >= 1_000_000L -> ChipTone.OK
        speedBps >= 200_000L -> ChipTone.WARN
        else -> ChipTone.ERROR
    }
    val text = if (speedBps == -1L) "已就绪" else formatMirrorSpeed(speedBps)
    LabeledStatusChip(text, tone)
}
