package com.abyss.tools.feature.plugins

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
 * 下载镜像分区（v0.12.196：实测吞吐 + 国内 / 国外小标签）。
 *
 * 插件中心首屏分区：
 *  - 「自动（吞吐择优）」与全量镜像单选；每行带可见「国内 / 国外」小标签；
 *  - 「测速」经 [probeMirrorChannels] 对真实资产路径发有界 GET 样本，实测
 *    **下载吞吐（KB/s / MB/s）** 与 TTFB，写共享 [MirrorRouter.speedCache]
 *    与 [MirrorRouter.probeCache]（下载管线同批择优）；测速前清空保活连接
 *    与旧缓存，用户开 / 关节点后立即反映当前链路；
 *  - 速度徽章用 [LabeledStatusChip] 显示可见文字（旧 StatusChip 仅 8dp
 *    圆点、结果肉眼不可见 —— 用户感知「测速无效」）。
 *
 * 选择即刻持久化（settings.downloadMirror），MirrorRouter 经 provider
 * 闭包实时读取 —— 后续所有下载立即走新偏好，无需重启。
 *
 * N-UI-001 D-01：分区本体以 `Column(spacedBy 8dp)` 逐行堆叠 —— 此前
 * SectionHeader 与各 MirrorRow 平铺直调，若父容器是 Box（外层
 * entranceStagger 包裹盒），全部子项默认叠在左上角形成截图重影；
 * 补 Column 后无论父容器语义如何，每行独立占位。
 *
 * ARC-013 §4.3：镜像区降级为**可折叠次级分区**（默认收起）—— 把首屏
 * 还给置顶卡与插件生态；标题行整体点击切换，测速按钮常驻可预热。
 *
 * @param mirrorRouter  宿主 ServiceRegistry 的共享路由器（探测缓存互通）
 * @param preference    当前偏好（"auto" 或镜像 id）
 * @param onPreference  写回设置存储
 */
@Composable
fun MirrorSection(
    mirrorRouter: MirrorRouter,
    preference: String,
    onPreference: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }
    var probes by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    var speeds by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }

    // 进入分区时若路由器已有新鲜缓存则直接展示（跨页面 / 二次进入免重测）
    LaunchedEffect(Unit) {
        if (mirrorRouter.probeCache.isNotEmpty() || mirrorRouter.speedCache.isNotEmpty()) {
            probes = mirrorRouter.probeCache
            speeds = mirrorRouter.speedCache
        }
    }

    val selectMirror: (String) -> Unit = { id ->
        // 切换通道即作废旧链路的连接与测速缓存，下一次下载 / 测速走当前网络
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

    // ARC-013 §4.3：默认收起；状态经 rememberSaveable 过转场 / 旋转存活
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // ── 分区标题行：整体点击折叠 / 展开，测速按钮常驻 ──────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable { expanded = !expanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "下载通道",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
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
            // ── 自动（吞吐择优）───────────────────────────────────────
            MirrorRow(
                title = "自动（吞吐择优）",
                host = "按实测下载速度排序 · 失败自动回退",
                region = null,
                speedBps = if (speeds.isEmpty()) null else -1L, // -1 = 「有数据」哨兵
                latencyMs = null,
                selected = preference == MIRROR_AUTO,
                onClick = { selectMirror(MIRROR_AUTO) },
            )

            // ── 全量镜像 ──────────────────────────────────────────────
            MirrorCatalog.all
                .filter { it.strategy != MirrorStrategy.DIRECT }
                .forEach { mirror ->
                    MirrorRow(
                        title = mirror.label,
                        host = mirror.host,
                        region = mirror.region,
                        speedBps = speeds[mirror.id],
                        latencyMs = probes[mirror.id],
                        selected = preference == mirror.id,
                        onClick = { selectMirror(mirror.id) },
                    )
                }

            // 直连（兜底，永在列）
            MirrorRow(
                title = MirrorCatalog.DIRECT.label,
                host = "github.com 直连（不经反代 · 节点生效后自动重测）",
                region = MirrorCatalog.DIRECT.region,
                speedBps = speeds[MirrorCatalog.DIRECT.id],
                latencyMs = probes[MirrorCatalog.DIRECT.id],
                selected = preference == MirrorCatalog.DIRECT.id,
                onClick = { selectMirror(MirrorCatalog.DIRECT.id) },
            )
        }
    }
}

@Composable
private fun MirrorRow(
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
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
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
                            // N-UI-001 D-03：信息文字显式取色 —— 深色 / Mono 档下
                            // LocalContentColor 缺省为纯黑，黑底黑字近乎不可见。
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
                        style = MaterialTheme.typography.bodySmall,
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
