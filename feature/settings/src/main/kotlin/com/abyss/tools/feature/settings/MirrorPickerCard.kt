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
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.MirrorCatalog
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.update.MirrorLatencyProbe
import com.abyss.tools.core.update.MirrorRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 下载通道可选卡（N-UPD-005 · FR-006，更新分区简版）。
 *
 * 与插件中心 [MirrorSection]（feature:plugins）同偏好同路由器 —— 共用
 * `settings.downloadMirror` 与 [MirrorRouter.probeCache]，选择即刻生效
 * （MirrorRouter 经 provider 闭包实时读取，下一次检查更新 / 下载立即
 * 命中新镜像，无需重启）。**不抽共享组件、不反向依赖 feature:plugins**
 * （避免模块依赖环，§5.4.2 裁决）。
 *
 * 形态（ARC-013 §4.3 同款降级）：默认收起；标题行显示当前镜像 id +
 * 常驻测速按钮；展开 = 自动（延迟择优）/ 全量镜像 / 直连单选。
 * 测速 = [MirrorLatencyProbe] 双形态实测（RELEASE 用真实 APK 资产路径、
 * RAW 用 [AbyssChannels.PLUGIN_INDEX_JSON]），结果写共享 probeCache
 * （下载管线同批择优）。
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

    // 进入卡片时若路由器已有新鲜缓存则直接展示（跨页面 / 二次进入免重测）
    LaunchedEffect(Unit) {
        if (mirrorRouter.probeCache.isNotEmpty()) probes = mirrorRouter.probeCache
    }

    val runProbe: () -> Unit = {
        if (!probing) {
            probing = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val probe = MirrorLatencyProbe()
                    // Release 资产路径（APK 下载真实链路）+ raw 文本路径
                    // （索引 / 清单）双形态实测；镜像各取其服务形态的值。
                    val byRelease = probe.probeAll(RELEASE_PROBE_URL)
                        .associate { it.mirror.id to it.latencyMs }
                    val byRaw = probe.probeAll(AbyssChannels.PLUGIN_INDEX_JSON)
                        .associate { it.mirror.id to it.latencyMs }
                    buildMap {
                        putAll(byRelease)
                        byRaw.forEach { (id, latency) ->
                            if (latency != null && (id !in this || this[id] == null)) {
                                put(id, latency)
                            }
                        }
                    }
                }
                probes = result
                mirrorRouter.probeCache = result // 共享缓存：下载管线同批择优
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

                // ── 自动（延迟择优）───────────────────────────────────
                MirrorPickRow(
                    title = "自动（延迟择优）",
                    host = "按实测延迟排序，失败自动回退",
                    latency = if (probes.isEmpty()) null else -1L, // -1 = 有数据哨兵
                    selected = preference == MIRROR_AUTO,
                    onClick = { onPreference(MIRROR_AUTO) },
                )

                Spacer(Modifier.size(6.dp))

                // ── 全量镜像 ──────────────────────────────────────────
                MirrorCatalog.all
                    .filter { it.strategy != com.abyss.tools.core.common.MirrorStrategy.DIRECT }
                    .forEachIndexed { index, mirror ->
                        MirrorPickRow(
                            title = mirror.label,
                            host = mirror.host,
                            latency = probes[mirror.id],
                            selected = preference == mirror.id,
                            onClick = { onPreference(mirror.id) },
                        )
                        if (index < MirrorCatalog.all.size - 2) Spacer(Modifier.size(6.dp))
                    }

                Spacer(Modifier.size(6.dp))

                // 直连（兜底，永在列）
                MirrorPickRow(
                    title = MirrorCatalog.DIRECT.label,
                    host = "github.com 直连",
                    latency = probes[MirrorCatalog.DIRECT.id],
                    selected = preference == MirrorCatalog.DIRECT.id,
                    onClick = { onPreference(MirrorCatalog.DIRECT.id) },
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
    latency: Long?,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = onClick)
                Spacer(Modifier.width(4.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        // N-UI-002 FR-003：信息文字显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Text(
                        text = host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            MirrorLatencyChip(latency)
        }
    }
}

/** 延迟徽章：三态色阶 + 未测态；-1 = 「自动」行的有数据哨兵。 */
@Composable
private fun MirrorLatencyChip(latency: Long?) {
    val text = when {
        latency == null -> "未测速"
        latency == -1L -> "已就绪"
        latency < 300 -> "${latency} ms"
        latency < 1_000 -> "${latency} ms"
        else -> "${latency / 1000.0} s"
    }
    val tone = when {
        latency == null -> ChipTone.NEUTRAL
        latency == -1L -> ChipTone.OK
        latency < 300 -> ChipTone.OK
        latency < 1_000 -> ChipTone.WARN
        else -> ChipTone.ERROR
    }
    StatusChip(text, tone)
}

/** 探测用的真实资产路径（Release 形态：一个真实存在的 APK 资产）。 */
private const val RELEASE_PROBE_URL =
    "https://github.com/abyss-tool/Abyss-Tools-Release/releases/download/v0.3.0/abyss-tools-v0.3.0.apk"
