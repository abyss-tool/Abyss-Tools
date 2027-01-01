package com.abyss.tools.feature.settings

import androidx.compose.foundation.clickable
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
import com.abyss.tools.core.update.formatMirrorSpeed
import com.abyss.tools.core.update.probeMirrorChannels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 下载通道可选卡（更新分区简版，与插件中心 MirrorSection 同口径）。
 *
 *  - 收起态显示当前通道与实测最快镜像；
 *  - 展开后自动行置顶、镜像按实测吞吐降序，国内 / 国外紧凑小标签 +
 *    可见速度徽章（区分「未测速 / 不可达」），TTFB 合并进副文本减少行高；
 *  - 测速写共享缓存并重置保活连接 / 失败冷却，开节点后立刻反映当前链路。
 *
 * 不抽共享组件、不反向依赖 feature:plugins（避免模块依赖环）。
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
        mirrorRouter.invalidateProbe()
        onPreference(id)
    }

    val runProbe: () -> Unit = {
        if (!probing) {
            probing = true
            scope.launch {
                val snapshot = withContext(Dispatchers.IO) {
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

    val fastest = speeds.entries
        .filter { it.value != null && it.key != MIRROR_AUTO }
        .maxByOrNull { it.value!! }
        ?.let { entry -> MirrorCatalog.byId(entry.key) to entry.value!! }

    // DIRECT 恒在列，并与反代一起按实测吞吐降序（未测 / 不可达殿后）
    val ordered = MirrorCatalog.all
        .sortedByDescending { speeds[it.id] ?: Long.MIN_VALUE }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            // ── 标题行：当前通道摘要 + 测速按钮 + 折叠开关 ──────────────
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
                        text = buildString {
                            append("当前：")
                            append(
                                when (preference) {
                                    MIRROR_AUTO -> "自动（吞吐择优）"
                                    MirrorCatalog.DIRECT.id -> MirrorCatalog.DIRECT.label
                                    else -> MirrorCatalog.byId(preference)?.label ?: "自动（吞吐择优）"
                                },
                            )
                            if (preference == MIRROR_AUTO && fastest != null) {
                                append(" · 最快 ${fastest.first?.label} ${formatMirrorSpeed(fastest.second)}")
                            }
                        },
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
                Text(
                    text = "挂节点后点测速重选最快通道",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))

                // ── 自动（吞吐择优）───────────────────────────────────
                MirrorPickRow(
                    title = "自动（吞吐择优）",
                    detail = if (fastest != null) {
                        "实测最快：${fastest.first?.label} ${formatMirrorSpeed(fastest.second)}"
                    } else {
                        "按实测下载速度排序，失败自动回退"
                    },
                    region = null,
                    speedBps = if (speeds.isEmpty()) null else -1L, // -1 = 有数据哨兵
                    measured = speeds.isNotEmpty(),
                    latencyMs = null,
                    selected = preference == MIRROR_AUTO,
                    onClick = { selectMirror(MIRROR_AUTO) },
                )

                Spacer(Modifier.size(6.dp))

                // ── 全量镜像 + 直连（实测速度降序）──────────────────────
                ordered.forEach { mirror ->
                    MirrorPickRow(
                        title = mirror.label,
                        detail = if (mirror.strategy == MirrorStrategy.DIRECT) {
                            "github.com 直连（不经反代）"
                        } else {
                            mirror.host
                        },
                        region = mirror.region,
                        speedBps = speeds[mirror.id],
                        measured = speeds.containsKey(mirror.id),
                        latencyMs = probes[mirror.id],
                        selected = preference == mirror.id,
                        onClick = { selectMirror(mirror.id) },
                    )
                    Spacer(Modifier.size(6.dp))
                }
            }
        }
    }
}

@Composable
private fun MirrorPickRow(
    title: String,
    detail: String,
    region: MirrorRegion?,
    speedBps: Long?,
    measured: Boolean,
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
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
                        RegionTag(region)
                    }
                }
                Text(
                    text = if (latencyMs != null) "$detail · TTFB ${latencyMs} ms" else detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(8.dp))
            MirrorSpeedChip(speedBps, measured)
        }
    }
}

/** 国内 / 国外小标签：无圆点的紧凑色块。 */
@Composable
private fun RegionTag(region: MirrorRegion) {
    val domestic = region == MirrorRegion.DOMESTIC
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (domestic) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
        },
        contentColor = if (domestic) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Text(
            text = region.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (domestic) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/** 速度徽章：可见吞吐文字 + 三态色阶；区分「不可达」与「未测速」。 */
@Composable
private fun MirrorSpeedChip(speedBps: Long?, measured: Boolean) {
    val tone = when {
        speedBps == -1L -> ChipTone.OK
        !measured -> ChipTone.NEUTRAL
        speedBps == null -> ChipTone.ERROR
        speedBps >= 1_000_000L -> ChipTone.OK
        speedBps >= 200_000L -> ChipTone.WARN
        else -> ChipTone.ERROR
    }
    val text = when {
        speedBps == -1L -> "已就绪"
        !measured -> "未测速"
        speedBps == null -> "不可达"
        else -> formatMirrorSpeed(speedBps)
    }
    LabeledStatusChip(text, tone)
}
