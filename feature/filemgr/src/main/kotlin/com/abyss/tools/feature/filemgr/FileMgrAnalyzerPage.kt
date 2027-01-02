package com.abyss.tools.feature.filemgr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.AbyssSpacing

/**
 * 存储分析页（C2-4）：以活动栏当前位置为源，列出大文件 Top 50（最小体积可选）与
 * 当前目录占用 Top 30；点击条目跳到其所在父目录。两块各走 UiState 三态。
 * SAF 通道明示「暂不支持」（引擎返回不可重试的错误态）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnalyzerPage(state: FileMgrState, controller: FileMgrController) {
    val paneIndex = state.activePane
    LaunchedEffect(Unit) {
        controller.scanLargeFiles(paneIndex, state.largeFileMinBytes)
        controller.scanDirSizes(paneIndex)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = AbyssSpacing.XXXL),
    ) {
        item {
            SectionHeader(title = "存储分析")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(ChipTone.NEUTRAL.container.copy(alpha = 0.45f))
                    .padding(14.dp),
            ) {
                Text(
                    text = "分析位置：${state.analyzerSourceLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = "以活动栏当前位置为源，切换目录后重进本页刷新",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionHeader(title = "大文件 Top ${FmAnalyzer.LARGE_LIMIT}")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FmAnalyzer.MIN_BYTES_TIERS.forEach { bytes ->
                    FilterChip(
                        selected = state.largeFileMinBytes == bytes,
                        onClick = { controller.scanLargeFiles(paneIndex, bytes) },
                        label = { Text(text = "${FmAnalyzer.tierLabel(bytes)} 以上") },
                    )
                }
            }
            Spacer(Modifier.size(6.dp))
        }
        renderAnalyzerState(
            uiState = state.largeFiles,
            loading = "正在扫描大文件",
            emptyTitle = "没有大文件",
            emptyMessage = "该位置没有超过 ${FmAnalyzer.tierLabel(state.largeFileMinBytes)} 的文件",
            onRetry = { controller.scanLargeFiles(paneIndex, state.largeFileMinBytes) },
            key = { it.path },
        ) { entry, maxBytes ->
            AnalyzerRowView(entry, maxBytes, controller)
        }
        item {
            Spacer(Modifier.size(12.dp))
            SectionHeader(title = "目录占用 Top ${FmAnalyzer.DIR_LIMIT}")
            Spacer(Modifier.size(6.dp))
        }
        renderAnalyzerState(
            uiState = state.dirSizes,
            loading = "正在统计目录占用",
            emptyTitle = "暂无子目录",
            emptyMessage = "当前位置没有可统计的子项",
            onRetry = { controller.scanDirSizes(paneIndex) },
            key = { it.path },
        ) { entry, maxBytes ->
            AnalyzerRowView(entry, maxBytes, controller)
        }
    }
}

/** UiState 三态 → LazyColumn 条目（Loading / Error 可重试 / Empty / Data 列表）。 */
private fun LazyListScope.renderAnalyzerState(
    uiState: UiState<List<AnalyzerRow>>?,
    loading: String,
    emptyTitle: String,
    emptyMessage: String,
    onRetry: () -> Unit,
    key: (AnalyzerRow) -> String,
    row: @Composable (AnalyzerRow, Long) -> Unit,
) {
    when (uiState) {
        null, UiState.Loading -> item { LoadingState(message = loading) }
        is UiState.Error -> item {
            ErrorState(message = uiState.message, onRetry = if (uiState.retryable) onRetry else null)
        }
        is UiState.Data -> {
            if (uiState.value.isEmpty()) {
                item { EmptyState(title = emptyTitle, message = emptyMessage) }
            } else {
                val maxBytes = uiState.value.maxOfOrNull { it.sizeBytes } ?: 0L
                items(uiState.value, key = key) { entry -> row(entry, maxBytes) }
            }
        }
    }
}

@Composable
private fun AnalyzerRowView(row: AnalyzerRow, maxBytes: Long, controller: FileMgrController) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable { controller.openAnalyzerRow(row) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AbyssIcons.icon(if (row.isDir) "folder" else "extension"),
            contentDescription = if (row.isDir) "目录" else "文件",
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            if (maxBytes > 0) {
                Spacer(Modifier.size(4.dp))
                RatioBar(ratio = row.sizeBytes.toFloat() / maxBytes.toFloat())
            }
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = FsBytes.format(row.sizeBytes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** 体积占比细条（相对本列表最大值；纯主题色，不硬编码 token）。 */
@Composable
private fun RatioBar(ratio: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(ratio.coerceIn(0f, 1f))
                .height(4.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}
