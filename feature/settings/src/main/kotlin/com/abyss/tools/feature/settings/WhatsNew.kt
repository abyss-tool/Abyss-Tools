// 更新后首启序列：作者公告（文字 + 配图 + 附件）→「下一步」→ 更新日志 → 完成。
// 每版只展示一次（WhatsNewStore 记账）；设置 → 更新 可复看、可清除已读。
package com.abyss.tools.feature.settings

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.update.Announcement
import com.abyss.tools.core.update.AnnouncementIndex
import com.abyss.tools.core.update.AnnouncementRepository
import com.abyss.tools.core.update.ChangelogEntry
import com.abyss.tools.core.update.ChangelogManifest
import com.abyss.tools.core.update.UpdateManager
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/** 首启触发器：版本变化 → 拉公告 + 更新日志 → 弹序列。 */
@Composable
fun WhatsNewHost(
    store: WhatsNewStore,
    announcements: AnnouncementRepository,
    updateManager: UpdateManager,
    currentVersion: String,
) {
    var show by remember { mutableStateOf(false) }
    var index by remember { mutableStateOf<AnnouncementIndex?>(null) }
    var changelog by remember { mutableStateOf<ChangelogManifest?>(null) }
    LaunchedEffect(currentVersion) {
        if (!store.needsIntro(currentVersion)) return@LaunchedEffect
        announcements.fetch().onSuccess { index = it }
        updateManager.fetchChangelog().onSuccess { changelog = it }
        show = true
    }
    if (show) {
        val unseen = index?.let { store.unseen(it.announcements) } ?: emptyList()
        val previous = store.lastSeenVersion
        val entries = changelogForTransition(changelog, previous)
        WhatsNewFlow(
            announcements = unseen,
            changelog = entries,
            resolvePath = { announcements.resolve(it) },
            onDone = {
                // 公告与日志都拉取失败（离线）时不记已读 —— 下次启动再试，避免漏看
                if (index != null || changelog != null) {
                    store.recordSeen(currentVersion, unseen.map { it.id })
                }
                show = false
            },
        )
    }
}

/** 过渡日志：无上一版本 → 只展示最新一条；否则展示上一版本之后的全部条目。 */
internal fun changelogForTransition(manifest: ChangelogManifest?, previousVersion: String?): List<ChangelogEntry> {
    val history = manifest?.history.orEmpty()
    if (history.isEmpty()) return manifest?.latest?.let { listOf(it) } ?: emptyList()
    if (previousVersion == null) return listOf(history.first())
    val cut = history.indexOfFirst { it.versionName == previousVersion }
    return if (cut <= 0) listOf(history.first()) else history.take(cut)
}

/** 公告 → 更新日志 的分步弹层（M3 精致：大标题 / 分隔线 / 胶囊日期 / 底部主按钮）。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewFlow(
    announcements: List<Announcement>,
    changelog: List<ChangelogEntry>,
    resolvePath: (String) -> String,
    onDone: () -> Unit,
) {
    // 步骤：0..announcements.size-1 = 公告；最后一步 = 更新日志
    var step by remember { mutableStateOf(0) }
    val total = announcements.size + 1
    val isChangelogStep = step >= announcements.size
    HudModalBottomSheet(onDismissRequest = onDone) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (isChangelogStep) "更新日志" else "作者公告",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (isChangelogStep) {
                ChangelogPage(changelog)
            } else {
                AnnouncementPage(announcements[step], resolvePath)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${step + 1} / $total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (step > 0) {
                    TextButton(onClick = { step-- }) { Text("上一步", color = MaterialTheme.colorScheme.primary) }
                }
                Button(onClick = { if (step + 1 >= total) onDone() else step++ }) {
                    Text(
                        text = if (step + 1 >= total) "完成" else "下一步",
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangelogPage(entries: List<ChangelogEntry>) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (entries.isEmpty()) {
            item {
                Text(
                    text = "本版本暂无更新日志",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(entries.size, key = { entries[it].versionName + (entries[it].date ?: "") }) { i ->
            val entry = entries[i]
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = entry.title ?: "v${entry.versionName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    entry.date?.let {
                        StatusChip(text = it, tone = ChipTone.NEUTRAL)
                    }
                }
                entry.notes.forEach { note ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "•", color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementPage(announcement: Announcement, resolvePath: (String) -> String) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = announcement.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        announcement.date?.let {
            StatusChip(text = it, tone = ChipTone.INFO)
        }
        if (announcement.images.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(announcement.images.size, key = { announcement.images[it] }) { i ->
                    val bitmap by produceRemoteImage(resolvePath(announcement.images[i]))
                    bitmap?.let {
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            modifier = Modifier
                                .widthIn(max = 280.dp)
                                .height(160.dp)
                                .clip(MaterialTheme.shapes.medium),
                        )
                    }
                }
            }
        }
        Text(
            text = announcement.body.ifBlank { "（作者没有写下内容）" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (announcement.files.isNotEmpty()) {
            Text(
                text = "附件",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            announcement.files.forEach { file ->
                ListRowCard(
                    icon = AbyssIcons.icon("folder_zip"),
                    title = file.name + if (file.sizeBytes > 0) "（${file.sizeBytes / 1024} KB）" else "",
                    onClick = { uriHandler.openUri(resolvePath(file.path)) },
                )
            }
        }
    }
}

/** 设置 → 更新：作者公告 / 本次更新内容 / 清除已读。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun WhatsNewSettingsCard(
    settings: SettingsRepository,
    announcements: AnnouncementRepository,
    updateManager: UpdateManager,
) {
    val scope = rememberCoroutineScope()
    var index by remember { mutableStateOf<AnnouncementIndex?>(null) }
    var changelog by remember { mutableStateOf<ChangelogManifest?>(null) }
    var replay by remember { mutableStateOf(false) }
    var listOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Announcement?>(null) }
    val load: () -> Unit = {
        scope.launch {
            announcements.fetch().onSuccess { index = it }
            updateManager.fetchChangelog().onSuccess { changelog = it }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ListRowCard(
            icon = AbyssIcons.icon("theater"),
            title = "作者公告",
            badge = {
                StatusChip(
                    text = when {
                        index == null -> "未加载"
                        settings.whatsNew.unseen(index?.announcements.orEmpty()).isEmpty() -> "全部已读"
                        else -> "有新公告"
                    },
                    tone = if (settings.whatsNew.unseen(index?.announcements.orEmpty()).isEmpty()) ChipTone.NEUTRAL else ChipTone.INFO,
                )
            },
            onClick = {
                if (index == null) load()
                listOpen = true
            },
        )
        ListRowCard(
            icon = AbyssIcons.icon("history"),
            title = "本次更新内容",
            onClick = {
                if (index == null || changelog == null) load()
                replay = true
            },
        )
        ListRowCard(
            icon = AbyssIcons.icon("restore"),
            title = "清除已读记录",
            badge = {
                StatusChip(
                    text = settings.whatsNew.lastSeenVersion?.let { "已读至 v$it" } ?: "尚无记录",
                    tone = ChipTone.NEUTRAL,
                )
            },
            onClick = { settings.whatsNew.clear() },
        )
    }
    if (listOpen) {
        val list = index?.announcements.orEmpty()
        HudModalBottomSheet(onDismissRequest = { listOpen = false }) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(
                        text = "作者公告（${list.size}）",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                items(list.size, key = { list[it].id }) { i ->
                    ListRowCard(
                        icon = AbyssIcons.icon("theater"),
                        title = list[i].title,
                        badge = { list[i].date?.let { StatusChip(text = it, tone = ChipTone.NEUTRAL) } },
                        onClick = { detail = list[i] },
                    )
                }
            }
        }
    }
    val detailItem = detail
    if (detailItem != null) {
        WhatsNewFlow(
            announcements = listOf(detailItem),
            changelog = emptyList(),
            resolvePath = { announcements.resolve(it) },
            onDone = {
                detail = null
                settings.whatsNew.recordSeen(settings.whatsNew.lastSeenVersion ?: com.abyss.tools.core.common.AppInfo.VERSION_NAME, listOf(detailItem.id))
            },
        )
    }
    if (replay) {
        WhatsNewFlow(
            announcements = settings.whatsNew.unseen(index?.announcements.orEmpty()),
            changelog = changelogForTransition(changelog, null),
            resolvePath = { announcements.resolve(it) },
            onDone = {
                replay = false
                settings.whatsNew.recordSeen(
                    com.abyss.tools.core.common.AppInfo.VERSION_NAME,
                    settings.whatsNew.unseen(index?.announcements.orEmpty()).map { it.id },
                )
            },
        )
    }
}

/** 公告配图：仅允许白名单主机的 https raw 地址（index 被篡改也不越权拉图）。 */
@Composable
private fun produceRemoteImage(url: String): androidx.compose.runtime.State<ImageBitmap?> =
    produceState<ImageBitmap?>(initialValue = null, key1 = url) {
        value = if (!url.startsWith(com.abyss.tools.core.common.AbyssServiceChannels.ANNOUNCEMENTS_RAW_BASE + "/")) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    val client = okhttp3.OkHttpClient.Builder().build()
                    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (response.isSuccessful) BitmapFactory.decodeStream(response.body?.byteStream())?.asImageBitmap() else null
                    }
                } catch (e: Exception) {
                    // 配图加载失败不阻断公告阅读（文字 / 附件仍可见）
                    null
                }
            }
        }
    }
