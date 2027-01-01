// 更新后首启序列：作者公告（文字 + 配图 + 附件）→「下一步」→ 更新日志 → 完成。
// 每版只展示一次（WhatsNewStore 记账）；设置 → 更新 可复看、可清除已读。
// #504：latest+history 合并；关闭 ≠ 记已读；返回键 = 上一步；附件限主机；配图降采样 + 上限；离线跳过。
package com.abyss.tools.feature.settings

import android.graphics.Bitmap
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.update.Announcement
import com.abyss.tools.core.update.AnnouncementIndex
import com.abyss.tools.core.update.AnnouncementRepository
import com.abyss.tools.core.update.ChangelogEntry
import com.abyss.tools.core.update.ChangelogManifest
import com.abyss.tools.core.update.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** 安全打开外链：无浏览器 / 异常时不崩溃，返回 false 由调用方提示。 */
internal fun safeOpenUri(handler: androidx.compose.ui.platform.UriHandler, url: String): Boolean = try {
    handler.openUri(url)
    true
} catch (e: Exception) {
    // 无浏览器 ROM / 非法地址：提示而非崩溃
    false
}

/** 首启触发器：版本变化 → 拉公告 + 更新日志 → 弹序列（两份都拉不到则本次不弹）。 */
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
        // #504：离线（两份清单都没有）不弹空序列，下次启动再试
        if (index != null || changelog != null) show = true
    }
    if (show) {
        val unseen = index?.let { store.unseen(it.announcements, currentVersion) } ?: emptyList()
        val entries = changelogForTransition(changelog, store.lastSeenVersion)
        WhatsNewFlow(
            announcements = unseen,
            changelog = entries,
            resolvePath = { announcements.resolve(it) },
            onDone = {
                store.recordSeen(currentVersion, unseen.map { it.id })
                show = false
            },
            onDismiss = { show = false },
        )
    }
}

/**
 * 过渡日志（#504）：latest = 当前版本必含；有上一版本时再追加 history 中位于其后的条目。
 * history 为「最新在前」（validate_manifests 断言 latest > history[*]）。
 */
internal fun changelogForTransition(manifest: ChangelogManifest?, previousVersion: String?): List<ChangelogEntry> {
    val latest = manifest?.latest
    val history = manifest?.history.orEmpty()
    val cut = if (previousVersion == null) 0 else history.indexOfFirst { it.versionName == previousVersion }.let { if (it < 0) 0 else it }
    return listOfNotNull(latest) + history.take(cut)
}

/** 公告 → 更新日志 的分步弹层。关闭（返回 / 下滑）不记已读；返回键在有上一步时回退。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewFlow(
    announcements: List<Announcement>,
    changelog: List<ChangelogEntry>,
    resolvePath: (String) -> String,
    onDone: () -> Unit,
    onDismiss: () -> Unit = onDone,
) {
    var step by remember { mutableStateOf(0) }
    val hasChangelog = changelog.isNotEmpty()
    val total = announcements.size + (if (hasChangelog) 1 else 0)
    val isChangelogStep = step >= announcements.size
    HudModalBottomSheet(onDismissRequest = { if (step > 0) step-- else onDismiss() }) {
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
            // 列表在弹层打开期间缩短（两个宿主同时存在）→ 不越界，直接关闭
            LaunchedEffect(step, announcements.size) {
                if (!isChangelogStep && announcements.getOrNull(step) == null) onDismiss()
            }
            val announcement = announcements.getOrNull(step)
            when {
                isChangelogStep -> ChangelogPage(changelog)
                announcement != null -> AnnouncementPage(announcement, resolvePath)
                else -> Spacer(Modifier.size(0.dp))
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
        items(entries.size, key = { entries[it].versionName + (entries[it].date ?: "") }) { i ->
            val entry = entries[i]
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = entry.title ?: "v${entry.versionName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    entry.date?.let { StatusChip(text = it, tone = ChipTone.NEUTRAL) }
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
    var openFailed by remember { mutableStateOf(false) }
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
        announcement.date?.let { StatusChip(text = it, tone = ChipTone.INFO) }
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
            Text(text = "附件", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            announcement.files.forEach { file ->
                ListRowCard(
                    icon = AbyssIcons.icon("folder_zip"),
                    title = file.name + if (file.sizeBytes > 0) "（${file.sizeBytes / 1024} KB）" else "",
                    onClick = { openFailed = !safeOpenUri(uriHandler, resolvePath(file.path)) },
                )
            }
            if (openFailed) {
                Text(
                    text = "没有可打开链接的应用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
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
    val version = AppInfo.VERSION_NAME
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
    val unseenNow = settings.whatsNew.unseen(index?.announcements.orEmpty(), version)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ListRowCard(
            icon = AbyssIcons.icon("theater"),
            title = "作者公告",
            badge = {
                StatusChip(
                    text = when {
                        index == null -> "未加载"
                        unseenNow.isEmpty() -> "全部已读"
                        else -> "有新公告"
                    },
                    tone = if (unseenNow.isEmpty()) ChipTone.NEUTRAL else ChipTone.INFO,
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
        // 单条公告：只有公告一步（无日志步），完成只记该条 id，不触碰版本已读（首启引导不被跳过）
        WhatsNewFlow(
            announcements = listOf(detailItem),
            changelog = emptyList(),
            resolvePath = { announcements.resolve(it) },
            onDone = {
                detail = null
                settings.whatsNew.markSeenIds(listOf(detailItem.id))
            },
            onDismiss = { detail = null },
        )
    }
    if (replay) {
        WhatsNewFlow(
            announcements = unseenNow,
            changelog = changelogForTransition(changelog, null),
            resolvePath = { announcements.resolve(it) },
            onDone = {
                replay = false
                settings.whatsNew.markSeenIds(unseenNow.map { it.id })
            },
            onDismiss = { replay = false },
        )
    }
}

/** 配图：仅允许白名单主机的 https raw 地址；降采样 + 5MB 上限 + 任何失败不阻断阅读。 */
@Composable
private fun produceRemoteImage(url: String): androidx.compose.runtime.State<ImageBitmap?> {
    val client = remember { OkHttpClient.Builder().build() }
    return produceState<ImageBitmap?>(initialValue = null, key1 = url) {
        value = if (!url.startsWith(com.abyss.tools.core.common.AbyssServiceChannels.ANNOUNCEMENTS_RAW_BASE + "/")) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        val bytes = if (response.isSuccessful) response.body?.bytes() else null
                        decodeSampled(bytes)
                    }
                } catch (t: Throwable) {
                    // OOM / 网络 / 解码失败都不阻断公告阅读（文字 / 附件仍可见）
                    null
                }
            }
        }
    }
}

private const val IMAGE_MAX_BYTES: Int = 5 * 1024 * 1024
private const val IMAGE_TARGET_EDGE: Int = 1280

private fun decodeSampled(bytes: ByteArray?): ImageBitmap? {
    if (bytes == null || bytes.isEmpty() || bytes.size > IMAGE_MAX_BYTES) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > IMAGE_TARGET_EDGE * 2 || bounds.outHeight / sample > IMAGE_TARGET_EDGE * 2) sample *= 2
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val scale = IMAGE_TARGET_EDGE.toFloat() / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    return scaled.asImageBitmap()
}
